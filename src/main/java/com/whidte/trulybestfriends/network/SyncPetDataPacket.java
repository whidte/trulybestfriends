package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.trulybestfriends;
import io.netty.buffer.Unpooled;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Map;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 服务端 → 客户端：把宠物数据推送给客户端。
 *
 * 三种模式：
 *  - FULL_LIST：每个数据包含一个完整的宠物快照
 *  - UPDATE：   单个宠物的 NBT 更新（对选中宠物定期发送，或在变化时发送）
 *  - DELETE：   某个宠物已被移除（文件被删除 / 宠物永久丢失）
 *
 * 这取代了 TrulyScreen.refreshSelectedFromDisk 和 PetDataLoader.loadAll 中的
 * 客户端磁盘轮询，修复了多人游戏下的正确性（客户端无法读取服务端存档），
 * 并消除了单人游戏下的磁盘 I/O 争用。
 */
public class SyncPetDataPacket implements CustomPacketPayload {
    public static final Type<SyncPetDataPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(trulybestfriends.MODID, "sync_pet_data"));
    public static final StreamCodec<FriendlyByteBuf, SyncPetDataPacket> STREAM_CODEC = StreamCodec.of((buf, packet) -> encode(packet, buf), SyncPetDataPacket::decode);
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    public static final int MODE_FULL_LIST = 0;
    public static final int MODE_UPDATE = 1;
    public static final int MODE_DELETE = 2;
    /** 当逻辑数据包超过传输上限时使用的纯传输模式。 */
    public static final int MODE_FRAGMENT = 3;
    public static final int MAX_FULL_LIST_ENTRIES = 64;
    /** 单个自定义数据包的最大编码数据包大小（30 KiB）。 */
    public static final int MAX_PACKET_BYTES = 30 * 1024;
    /* 为分片头和自定义数据包外层预留空间。 */
    private static final int WIRE_OVERHEAD_RESERVE_BYTES = 256;
    private static final int MAX_LOGICAL_PACKET_BYTES = MAX_PACKET_BYTES - WIRE_OVERHEAD_RESERVE_BYTES;
    private static final int MAX_FRAGMENT_CHUNK_BYTES = MAX_LOGICAL_PACKET_BYTES;
    private static final int MAX_FRAGMENT_COUNT = 4096;
    private static final long FRAGMENT_TIMEOUT_MILLIS = 30_000L;
    private static final Map<UUID, FragmentAccumulator> CLIENT_FRAGMENTS = new ConcurrentHashMap<>();

    private final int mode;
    private final UUID petUuid;          // 由 UPDATE / DELETE 使用；FULL_LIST 时为 null
    private final CompoundTag petNbt;    // 由 FULL_LIST（包装后）/ UPDATE 使用；DELETE 时为 null
    private final ListTag fullList;      // 仅由 FULL_LIST 使用；其他情况为 null
    private final long serverTime;
    private final boolean firstBatch;
    private final boolean lastBatch;
    private final UUID fragmentId;
    private final int originalMode;
    private final int fragmentIndex;
    private final int fragmentCount;
    private final byte[] fragmentData;

    // --- 构造函数 ---

    private SyncPetDataPacket(int mode, UUID petUuid, CompoundTag petNbt, ListTag fullList, long serverTime,
                              boolean firstBatch, boolean lastBatch) {
        this(mode, petUuid, petNbt, fullList, serverTime, firstBatch, lastBatch,
                null, -1, -1, -1, null);
    }

    private SyncPetDataPacket(int mode, UUID petUuid, CompoundTag petNbt, ListTag fullList, long serverTime,
                              boolean firstBatch, boolean lastBatch, UUID fragmentId, int originalMode,
                              int fragmentIndex, int fragmentCount, byte[] fragmentData) {
        this.mode = mode;
        this.petUuid = petUuid;
        this.petNbt = petNbt;
        this.fullList = fullList;
        this.serverTime = serverTime;
        this.firstBatch = firstBatch;
        this.lastBatch = lastBatch;
        this.fragmentId = fragmentId;
        this.originalMode = originalMode;
        this.fragmentIndex = fragmentIndex;
        this.fragmentCount = fragmentCount;
        this.fragmentData = fragmentData;
    }

    /** 把完整快照按条目数与线缆字节预算贪心合包发送，减少小快照的包数量。 */
    public static List<SyncPetDataPacket> fullListBatches(ListTag list) {
        List<SyncPetDataPacket> packets = new ArrayList<>();
        if (list.isEmpty()) {
            packets.add(fullListBatch(new ListTag(), true, true));
            return packets;
        }

        List<ListTag> batches = new ArrayList<>();
        ListTag current = new ListTag();
        long currentBytes = HOLDER_OVERHEAD_UPPER_BOUND;
        for (int i = 0; i < list.size(); i++) {
            Tag entry = list.get(i);
            long entryBytes = nbtSizeUpperBound(entry);
            boolean overflowsBytes = entryBytes == Long.MAX_VALUE
                    || currentBytes + entryBytes > MAX_LOGICAL_PACKET_BYTES;
            if (!current.isEmpty() && (current.size() >= MAX_FULL_LIST_ENTRIES || overflowsBytes)) {
                batches.add(current);
                current = new ListTag();
                currentBytes = HOLDER_OVERHEAD_UPPER_BOUND;
            }
            current.add(entry);
            currentBytes = (entryBytes == Long.MAX_VALUE || currentBytes == Long.MAX_VALUE)
                    ? Long.MAX_VALUE : currentBytes + entryBytes;
        }
        if (!current.isEmpty()) batches.add(current);

        for (int i = 0; i < batches.size(); i++) {
            packets.add(fullListBatch(batches.get(i), i == 0, i == batches.size() - 1));
        }
        return packets;
    }

    private static SyncPetDataPacket fullListBatch(ListTag list, boolean firstBatch, boolean lastBatch) {
        if (list.size() > MAX_FULL_LIST_ENTRIES) {
            throw new IllegalArgumentException("Full-list batch exceeds " + MAX_FULL_LIST_ENTRIES + " entries");
        }
        return new SyncPetDataPacket(MODE_FULL_LIST, null, null, list, System.currentTimeMillis(),
                firstBatch, lastBatch);
    }

    /** 单个宠物更新。 */
    public static SyncPetDataPacket update(UUID uuid, CompoundTag nbt) {
        return new SyncPetDataPacket(MODE_UPDATE, uuid, nbt, null, System.currentTimeMillis(), true, true);
    }

    /** 宠物删除通知。 */
    public static SyncPetDataPacket delete(UUID uuid) {
        return new SyncPetDataPacket(MODE_DELETE, uuid, null, null, System.currentTimeMillis(), true, true);
    }

    /** 清理同步追踪记录并向客户端推送删除通知。 */
    static void forgetAndDelete(ServerPlayer player, UUID petUuid) {
        PetSyncTracker.forgetPet(player.getUUID(), petUuid);
        sendToPlayer(player, delete(petUuid));
    }

    /**
     * 发送一个逻辑数据包，必要时拆分其编码形式。
     * 该数据包的所有服务端发送方都必须使用此方法。
     */
    public static void sendToPlayer(ServerPlayer player, SyncPetDataPacket packet) {
        for (SyncPetDataPacket wirePacket : packet.splitForWire()) {
            PacketDistributor.sendToPlayer(player, wirePacket);
        }
    }

    /** 返回此数据包本身，或拆分为足够小、可上线传输的有序分片。 */
    static List<SyncPetDataPacket> splitForWire(SyncPetDataPacket packet) {
        return packet.splitForWire();
    }

    /** FULL_LIST / UPDATE 外层 holder 与包头的保守余量。 */
    private static final long HOLDER_OVERHEAD_UPPER_BOUND = 128L;

    /**
     * NBT 负载字节数的保守上界，保证不小于真实序列化长度。
     *
     * <p>用于让 {@link #splitForWire()} 快速判定"肯定放得下"，从而省掉一次仅
     * 为量尺寸而做的完整编码。遇到未知标签类型时返回 {@link Long#MAX_VALUE}，
     * 强制调用方回退到精确编码路径，因此不可能漏判超大包。</p>
     */
    private static long nbtSizeUpperBound(Tag tag) {
        if (tag == null) return 0L;
        return switch (tag.getId()) {
            case Tag.TAG_END -> 1L;
            case Tag.TAG_BYTE -> 2L;                        // 类型 1 + 数据 1
            case Tag.TAG_SHORT -> 3L;
            case Tag.TAG_INT, Tag.TAG_FLOAT -> 5L;
            case Tag.TAG_LONG, Tag.TAG_DOUBLE -> 9L;
            case Tag.TAG_BYTE_ARRAY -> 6L + ((ByteArrayTag) tag).size();
            // 长度前缀 2 + UTF-8 每字符最多 3 字节（增补字符按代理对计，同样 3 字节/字符）
            case Tag.TAG_STRING -> 4L + 3L * ((StringTag) tag).getAsString().length();
            case Tag.TAG_LIST -> {
                long total = 5L;                            // 元素类型 1 + 计数 4
                for (Tag element : (ListTag) tag) {
                    total += nbtSizeUpperBound(element);
                }
                yield total;
            }
            case Tag.TAG_COMPOUND -> {
                CompoundTag compound = (CompoundTag) tag;
                long total = 1L;
                for (String key : compound.getAllKeys()) {
                    // 类型 1 + 名称长度 2 + 名称（每字符最多 3 字节）
                    total += 3L + 3L * key.length() + nbtSizeUpperBound(compound.get(key));
                }
                yield total;
            }
            case Tag.TAG_INT_ARRAY -> 6L + 4L * ((IntArrayTag) tag).size();
            case Tag.TAG_LONG_ARRAY -> 6L + 8L * ((LongArrayTag) tag).size();
            default -> Long.MAX_VALUE;                      // 未知类型：强制走精确编码
        };
    }

    /** 本数据包 NBT 负载的保守上界，不含固定包头（由 WIRE_OVERHEAD_RESERVE_BYTES 覆盖）。 */
    private long payloadSizeUpperBound() {
        long bound = nbtSizeUpperBound(mode == MODE_FULL_LIST ? fullList : petNbt);
        return bound == Long.MAX_VALUE ? Long.MAX_VALUE : bound + HOLDER_OVERHEAD_UPPER_BOUND;
    }

    private List<SyncPetDataPacket> splitForWire() {
        if (mode == MODE_FRAGMENT) {
            return List.of(this);
        }
        // 绝大多数数据包远小于上限。先用保守上界快速判定，只有上界超限时才真正编码，
        // 因此"跳过分片"的结论不会漏掉任何超大包，结果与原来完全一致。
        if (payloadSizeUpperBound() <= MAX_LOGICAL_PACKET_BYTES) {
            return List.of(this);
        }
        byte[] encoded = encodeLogical(this);
        if (encoded.length <= MAX_LOGICAL_PACKET_BYTES) {
            return List.of(this);
        }

        int count = (encoded.length + MAX_FRAGMENT_CHUNK_BYTES - 1) / MAX_FRAGMENT_CHUNK_BYTES;
        if (count > MAX_FRAGMENT_COUNT) {
            throw new IllegalArgumentException("Sync packet requires too many fragments: " + count);
        }

        UUID id = UUID.randomUUID();
        List<SyncPetDataPacket> fragments = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            int start = index * MAX_FRAGMENT_CHUNK_BYTES;
            int end = Math.min(start + MAX_FRAGMENT_CHUNK_BYTES, encoded.length);
            byte[] chunk = java.util.Arrays.copyOfRange(encoded, start, end);
            fragments.add(new SyncPetDataPacket(MODE_FRAGMENT, null, null, null, 0L,
                    false, false, id, mode, index, count, chunk));
        }
        return fragments;
    }

    private static byte[] encodeLogical(SyncPetDataPacket packet) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            encode(packet, buffer);
            byte[] bytes = new byte[buffer.readableBytes()];
            buffer.getBytes(buffer.readerIndex(), bytes);
            return bytes;
        } finally {
            buffer.release();
        }
    }

    // --- 编解码器 ---

    public static void encode(SyncPetDataPacket packet, FriendlyByteBuf buf) {
        buf.writeVarInt(packet.mode);
        switch (packet.mode) {
            case MODE_FULL_LIST -> {
                // writeNbt 期望接收 CompoundTag；把 ListTag 包装进一个 holder。
                CompoundTag holder = new CompoundTag();
                holder.put("List", packet.fullList);
                holder.putLong("ServerTime", packet.serverTime);
                holder.putBoolean("FirstBatch", packet.firstBatch);
                holder.putBoolean("LastBatch", packet.lastBatch);
                buf.writeNbt(holder);
            }
            case MODE_UPDATE -> {
                buf.writeUUID(packet.petUuid);
                CompoundTag holder = new CompoundTag();
                holder.put("NBT", packet.petNbt);
                holder.putLong("ServerTime", packet.serverTime);
                buf.writeNbt(holder);
            }
            case MODE_DELETE -> {
                buf.writeUUID(packet.petUuid);
                buf.writeLong(packet.serverTime);
            }
            case MODE_FRAGMENT -> {
                buf.writeUUID(packet.fragmentId);
                buf.writeVarInt(packet.originalMode);
                buf.writeVarInt(packet.fragmentIndex);
                buf.writeVarInt(packet.fragmentCount);
                buf.writeByteArray(packet.fragmentData);
            }
            default -> throw new IllegalArgumentException("Unknown mode: " + packet.mode);
        }
    }

    public static SyncPetDataPacket decode(FriendlyByteBuf buf) {
        return decode(buf, null);
    }

    private static SyncPetDataPacket decode(FriendlyByteBuf buf, NbtAccounter accounter) {
        int mode = buf.readVarInt();
        return switch (mode) {
            case MODE_FULL_LIST -> {
                Tag tag = accounter != null ? buf.readNbt(accounter) : buf.readNbt();
                ListTag list = new ListTag();
                long serverTime = System.currentTimeMillis();
                boolean firstBatch = true;
                boolean lastBatch = true;
                if (tag instanceof CompoundTag ct) {
                    if (ct.contains("List")) list = ct.getList("List", Tag.TAG_COMPOUND);
                    if (ct.contains("ServerTime")) serverTime = ct.getLong("ServerTime");
                    if (ct.contains("FirstBatch")) firstBatch = ct.getBoolean("FirstBatch");
                    if (ct.contains("LastBatch")) lastBatch = ct.getBoolean("LastBatch");
                }
                yield new SyncPetDataPacket(MODE_FULL_LIST, null, null, list, serverTime,
                        firstBatch, lastBatch);
            }
            case MODE_UPDATE -> {
                UUID uuid = buf.readUUID();
                Tag tag = accounter != null ? buf.readNbt(accounter) : buf.readNbt();
                CompoundTag nbt = new CompoundTag();
                long serverTime = System.currentTimeMillis();
                if (tag instanceof CompoundTag ct) {
                    if (ct.contains("NBT")) {
                        nbt = ct.getCompound("NBT");
                        if (ct.contains("ServerTime")) serverTime = ct.getLong("ServerTime");
                    } else {
                        nbt = ct;
                    }
                }
                yield new SyncPetDataPacket(MODE_UPDATE, uuid, nbt, null, serverTime, true, true);
            }
            case MODE_DELETE -> {
                UUID uuid = buf.readUUID();
                long serverTime = buf.readLong();
                yield new SyncPetDataPacket(MODE_DELETE, uuid, null, null, serverTime, true, true);
            }
            case MODE_FRAGMENT -> {
                UUID fragmentId = buf.readUUID();
                int originalMode = buf.readVarInt();
                int fragmentIndex = buf.readVarInt();
                int fragmentCount = buf.readVarInt();
                if (originalMode < MODE_FULL_LIST || originalMode > MODE_DELETE
                        || fragmentCount <= 0 || fragmentCount > MAX_FRAGMENT_COUNT
                        || fragmentIndex < 0 || fragmentIndex >= fragmentCount) {
                    throw new IllegalArgumentException("Invalid sync packet fragment metadata");
                }
                byte[] data = buf.readByteArray(MAX_FRAGMENT_CHUNK_BYTES);
                yield new SyncPetDataPacket(MODE_FRAGMENT, null, null, null, 0L,
                        false, false, fragmentId, originalMode, fragmentIndex, fragmentCount, data);
            }
            default -> throw new IllegalArgumentException("Unknown mode: " + mode);
        };
    }

    // --- 分片组装（由仅客户端的处理器使用）---

    public static SyncPetDataPacket collectFragment(SyncPetDataPacket packet) {
        long now = System.currentTimeMillis();
        CLIENT_FRAGMENTS.entrySet().removeIf(entry ->
                now - entry.getValue().lastUpdatedMillis > FRAGMENT_TIMEOUT_MILLIS);
        FragmentAccumulator accumulator = CLIENT_FRAGMENTS.compute(packet.fragmentId, (id, existing) -> {
            if (existing == null || existing.count != packet.fragmentCount
                    || existing.originalMode != packet.originalMode) {
                return new FragmentAccumulator(packet.originalMode, packet.fragmentCount);
            }
            return existing;
        });
        if (!accumulator.add(packet.fragmentIndex, packet.fragmentData)) {
            CLIENT_FRAGMENTS.remove(packet.fragmentId, accumulator);
            return null;
        }
        if (!accumulator.complete()) return null;

        CLIENT_FRAGMENTS.remove(packet.fragmentId, accumulator);
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(accumulator.join()));
        try {
            SyncPetDataPacket complete = decode(buffer, NbtAccounter.unlimitedHeap());
            if (complete.mode != packet.originalMode) return null;
            return complete;
        } catch (RuntimeException e) {
            trulybestfriends.LOGGER.warn("Failed to decode reassembled sync packet {}", packet.fragmentId, e);
            return null;
        } finally {
            buffer.release();
        }
    }

    private static final class FragmentAccumulator {
        private final int originalMode;
        private final int count;
        private final byte[][] chunks;
        private int received;
        private int totalBytes;
        private volatile long lastUpdatedMillis = System.currentTimeMillis();

        private FragmentAccumulator(int originalMode, int count) {
            this.originalMode = originalMode;
            this.count = count;
            this.chunks = new byte[count][];
        }

        private synchronized boolean add(int index, byte[] data) {
            if (index < 0 || index >= count || data == null || data.length > MAX_FRAGMENT_CHUNK_BYTES) {
                return false;
            }
            if (chunks[index] == null) {
                chunks[index] = data;
                received++;
                totalBytes += data.length;
            }
            lastUpdatedMillis = System.currentTimeMillis();
            return true;
        }

        private synchronized boolean complete() {
            return received == count;
        }

        private synchronized byte[] join() {
            byte[] result = new byte[totalBytes];
            int offset = 0;
            for (byte[] chunk : chunks) {
                System.arraycopy(chunk, 0, result, offset, chunk.length);
                offset += chunk.length;
            }
            return result;
        }
    }

    // --- 访问器 ---

    public int getMode() { return mode; }
    public UUID getPetUuid() { return petUuid; }
    public CompoundTag getPetNbt() { return petNbt; }
    public ListTag getFullList() { return fullList; }
    public long getServerTime() { return serverTime; }
    public boolean isFirstBatch() { return firstBatch; }
    public boolean isLastBatch() { return lastBatch; }
    public boolean isFragment() { return mode == MODE_FRAGMENT; }
}

package com.whidte.trulybestfriends.network;

import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.ShortTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 追踪实际发送给每个玩家的最后一份宠物 NBT（使用无分配 64 位结构哈希去重）。 */
public final class PetSyncTracker {
    private static final Map<UUID, Map<UUID, Long>> LAST_SENT_FINGERPRINTS = new ConcurrentHashMap<>();

    private PetSyncTracker() {}

    /** 全列表请求会开启一个全新的客户端界面，因此会替换其基线。 */
    public static void replaceFullSnapshot(UUID playerUuid, Map<UUID, CompoundTag> snapshot) {
        Map<UUID, Long> fingerprints = new ConcurrentHashMap<>();
        snapshot.forEach((petUuid, nbt) -> fingerprints.put(petUuid, fingerprint(nbt)));
        LAST_SENT_FINGERPRINTS.put(playerUuid, fingerprints);
    }

    /** 记录候选内容，仅当它与此前的数据包不同时才返回 true。 */
    public static boolean shouldSendUpdate(UUID playerUuid, UUID petUuid, CompoundTag candidate) {
        long candidateFingerprint = fingerprint(candidate);
        Long previous = LAST_SENT_FINGERPRINTS
                .computeIfAbsent(playerUuid, ignored -> new ConcurrentHashMap<>())
                .put(petUuid, candidateFingerprint);
        return previous == null || previous.longValue() != candidateFingerprint;
    }

    public static void forgetPet(UUID playerUuid, UUID petUuid) {
        Map<UUID, Long> playerCache = LAST_SENT_FINGERPRINTS.get(playerUuid);
        if (playerCache != null) playerCache.remove(petUuid);
    }

    /** 从所有玩家的已发送指纹缓存中移除指定宠物。 */
    public static void forgetPetAll(UUID petUuid) {
        if (petUuid == null) return;
        LAST_SENT_FINGERPRINTS.values().forEach(playerCache -> playerCache.remove(petUuid));
    }

    public static void clearPlayer(UUID playerUuid) {
        LAST_SENT_FINGERPRINTS.remove(playerUuid);
    }

    public static void clearAll() {
        LAST_SENT_FINGERPRINTS.clear();
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }

    private static long hashString(long seed, String value) {
        long h = seed ^ value.length();
        for (int i = 0; i < value.length(); i++) {
            h = h * 0x100000001b3L ^ value.charAt(i);
        }
        return mix64(h);
    }

    private static long fingerprint(Tag tag) {
        if (tag == null) return 0L;
        long h = mix64(tag.getId() * 0x9e3779b97f4a7c15L);
        return switch (tag.getId()) {
            case Tag.TAG_BYTE -> mix64(h ^ ((ByteTag) tag).getAsByte());
            case Tag.TAG_SHORT -> mix64(h ^ ((ShortTag) tag).getAsShort());
            case Tag.TAG_INT -> mix64(h ^ ((IntTag) tag).getAsInt());
            case Tag.TAG_LONG -> mix64(h ^ ((LongTag) tag).getAsLong());
            case Tag.TAG_FLOAT -> mix64(h ^ Float.floatToRawIntBits(((FloatTag) tag).getAsFloat()));
            case Tag.TAG_DOUBLE -> mix64(h ^ Double.doubleToRawLongBits(((DoubleTag) tag).getAsDouble()));
            case Tag.TAG_STRING -> hashString(h, ((StringTag) tag).getAsString());
            case Tag.TAG_BYTE_ARRAY -> {
                byte[] data = ((ByteArrayTag) tag).getAsByteArray();
                long a = h ^ data.length;
                for (byte b : data) a = a * 0x100000001b3L ^ (b & 0xFFL);
                yield mix64(a);
            }
            case Tag.TAG_INT_ARRAY -> {
                int[] data = ((IntArrayTag) tag).getAsIntArray();
                long a = h ^ data.length;
                for (int v : data) a = a * 0x100000001b3L ^ v;
                yield mix64(a);
            }
            case Tag.TAG_LONG_ARRAY -> {
                long[] data = ((LongArrayTag) tag).getAsLongArray();
                long a = h ^ data.length;
                for (long v : data) a = a * 0x100000001b3L ^ mix64(v);
                yield mix64(a);
            }
            case Tag.TAG_LIST -> {
                ListTag list = (ListTag) tag;
                long l = h ^ list.size();
                for (Tag element : list) {
                    l = mix64(l * 31L + fingerprint(element));
                }
                yield l;
            }
            case Tag.TAG_COMPOUND -> {
                CompoundTag compound = (CompoundTag) tag;
                long xor = 0L;
                long sum = 0L;
                for (String key : compound.getAllKeys()) {
                    long entryHash = mix64(hashString(0L, key) ^ fingerprint(compound.get(key)));
                    xor ^= entryHash;
                    sum += entryHash;
                }
                yield mix64(h ^ xor ^ mix64(sum + compound.size()));
            }
            default -> h;
        };
    }
}

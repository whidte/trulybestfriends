package com.whidte.trulybestfriends.network;

import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class PetGuiNbtSmokeTest {
    private PetGuiNbtSmokeTest() {}

    public static void main(String[] args) {
        testClientNbtFiltering();
        testFullListBatching();
        testPacketFragmentation();
        testDirectSummonPacketCodecs();
        testUnchangedUpdateDeduplication();
        testShoulderEntityLookup();
        testAbsorptionHelper();
        System.out.println("PetGuiNbtSmokeTest: passed");
    }

    private static void testDirectSummonPacketCodecs() {
        UUID petUuid = UUID.randomUUID();
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            DirectTeleportPetToPlayerPacket.encode(new DirectTeleportPetToPlayerPacket(petUuid), buffer);
            require(petUuid.equals(DirectTeleportPetToPlayerPacket.decode(buffer).petUuid()),
                    "direct teleport packet lost the pet UUID");

            buffer.clear();
            ReleaseRecalledPetPacket.encode(new ReleaseRecalledPetPacket(petUuid), buffer);
            require(petUuid.equals(ReleaseRecalledPetPacket.decode(buffer).petUuid()),
                    "release recalled pet packet lost the pet UUID");
        } finally {
            buffer.release();
        }
    }

    private static void testAbsorptionHelper() {
        require(PetIOUtil.absorptionFrom(null) == 0.0f, "null NBT absorption should be 0");
        require(PetIOUtil.absorptionFrom(new CompoundTag()) == 0.0f, "missing absorption should be 0");

        CompoundTag tag = new CompoundTag();
        tag.putFloat("AbsorptionAmount", 6.5f);
        require(PetIOUtil.absorptionFrom(tag) == 6.5f, "positive absorption was not read");

        tag.putFloat("AbsorptionAmount", -2.0f);
        require(PetIOUtil.absorptionFrom(tag) == 0.0f, "negative absorption should be clamped to 0");

        tag.putFloat("AbsorptionAmount", Float.NaN);
        require(PetIOUtil.absorptionFrom(tag) == 0.0f, "NaN absorption should be 0");

        tag.putFloat("AbsorptionAmount", Float.POSITIVE_INFINITY);
        require(PetIOUtil.absorptionFrom(tag) == 0.0f, "infinite absorption should be 0");
    }

    private static void testShoulderEntityLookup() {
        UUID leftUuid = UUID.randomUUID();
        UUID rightUuid = UUID.randomUUID();
        CompoundTag left = new CompoundTag();
        left.putUUID("UUID", leftUuid);
        CompoundTag right = new CompoundTag();
        right.putUUID("UUID", rightUuid);

        require(PetIOUtil.findShoulderEntity(left, right, leftUuid) == left,
                "left shoulder pet was not found");
        require(PetIOUtil.findShoulderEntity(left, right, rightUuid) == right,
                "right shoulder pet was not found");
        require(PetIOUtil.findShoulderEntity(left, right, UUID.randomUUID()) == null,
                "unrelated UUID matched a shoulder pet");
        require(PetIOUtil.findShoulderEntity(new CompoundTag(), new CompoundTag(), leftUuid) == null,
                "empty shoulder matched a pet");
    }

    private static void testClientNbtFiltering() {
        CompoundTag storedNbt = new CompoundTag();
        storedNbt.putString("EntityType", "minecraft:donkey");
        storedNbt.putFloat("Health", 20.0f);
        storedNbt.putFloat("AbsorptionAmount", 6.5f);
        storedNbt.putFloat("MaxHealth", 30.0f);
        storedNbt.putInt("Priority", 3);
        storedNbt.putBoolean("Rideable", true);
        storedNbt.putInt("Variant", 769);
        storedNbt.putString("variant", "minecraft:calico");
        storedNbt.putString("Type", "red");
        storedNbt.putByte("CollarColor", (byte) 14);
        storedNbt.putString("ModSkin", "ice_dragon_blue");
        storedNbt.putUUID("Owner", UUID.randomUUID());
        storedNbt.put("ArmorItem", largeCompound("VisualHorseArmor"));
        storedNbt.put("Passengers", largeList("PassengerData"));
        storedNbt.put("Items", largeList("InventoryData"));
        storedNbt.put("Inventory", largeList("AlternateInventoryData"));
        storedNbt.putInt("TBF_ChestSize", 17);
        storedNbt.put("TBF_ChestItems", largeList("ContainerBackupData"));
        storedNbt.putInt("TBF_ItemHandlerSize", 23);
        storedNbt.put("TBF_ItemHandlerItems", largeList("BackupInventoryData"));
        storedNbt.put("ForgeCaps", largeCompound("ForgeCapabilityData"));
        storedNbt.put("CuriosInventory", largeCompound("CuriosData"));

        CompoundTag clientNbt = RequestPetDataPacket.toClientNbt(storedNbt);

        require("minecraft:donkey".equals(clientNbt.getString("EntityType")),
                "entity type was not copied");
        require(clientNbt.getFloat("Health") == 20.0f, "health was not copied");
        require(clientNbt.getFloat("AbsorptionAmount") == 6.5f, "absorption amount was not copied");
        require(clientNbt.getFloat("MaxHealth") == 30.0f, "max health was not copied");
        require(clientNbt.getInt("Priority") == 3, "priority was not copied");
        require(clientNbt.getBoolean("Rideable"), "rideable UI state was not copied");
        require(clientNbt.getInt("Variant") == 769, "numeric texture variant was not copied");
        require("minecraft:calico".equals(clientNbt.getString("variant")),
                "resource-location texture variant was not copied");
        require("red".equals(clientNbt.getString("Type")), "entity texture type was not copied");
        require(clientNbt.getByte("CollarColor") == 14, "collar color was not copied");
        require("ice_dragon_blue".equals(clientNbt.getString("ModSkin")),
                "modded scalar skin field was not copied");
        require(clientNbt.hasUUID("Owner"), "tame owner UUID was not copied");
        require(clientNbt.contains("ArmorItem"), "visual horse armor was not copied");
        require(!clientNbt.contains("Passengers"), "passenger entity tree leaked into client sync");
        require(!clientNbt.contains("Items"), "vanilla inventory leaked into client sync");
        require(!clientNbt.contains("Inventory"), "alternate inventory leaked into client sync");
        require(!clientNbt.contains("TBF_ChestSize"), "container backup size leaked into client sync");
        require(!clientNbt.contains("TBF_ChestItems"), "container backup leaked into client sync");
        require(!clientNbt.contains("TBF_ItemHandlerSize"), "item handler backup size leaked into client sync");
        require(!clientNbt.contains("TBF_ItemHandlerItems"), "item handler backup leaked into client sync");
        require(clientNbt.contains("ForgeCaps"), "Forge capabilities were not copied");
        require(clientNbt.contains("CuriosInventory"), "Curios data was not copied");
        require(storedNbt.contains("Items"), "creating GUI NBT modified the stored snapshot");
        require(storedNbt.contains("Inventory"), "filtering modified the alternate stored inventory");
        require(storedNbt.contains("TBF_ChestItems"), "filtering modified the stored container backup");
        require(storedNbt.contains("TBF_ItemHandlerItems"), "filtering modified the stored item handler backup");
        require(storedNbt.contains("Passengers"), "filtering modified the stored snapshot");
    }

    private static void testFullListBatching() {
        requireBatchSizes(0, 0);
        requireBatchSizes(33, 33);
        List<SyncPetDataPacket> packets = requireBatchSizes(70, 64, 6);

        require(packets.get(0).isFirstBatch(), "first packet was not marked as the first batch");
        require(!packets.get(0).isLastBatch(), "first packet was incorrectly marked as the last batch");
        SyncPetDataPacket lastPacket = packets.get(packets.size() - 1);
        require(!lastPacket.isFirstBatch(), "last packet was incorrectly marked as the first batch");
        require(lastPacket.isLastBatch(), "last packet was not marked as the last batch");

        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            SyncPetDataPacket.encode(packets.get(0), buffer);
            SyncPetDataPacket decoded = SyncPetDataPacket.decode(buffer);
            require(decoded.getFullList().size() == 64, "codec changed the batch size");
            require(decoded.isFirstBatch() && !decoded.isLastBatch(),
                    "codec changed the first-batch markers");
        } finally {
            buffer.release();
        }
    }

    private static void testUnchangedUpdateDeduplication() {
        UUID playerUuid = UUID.randomUUID();
        UUID petUuid = UUID.randomUUID();
        CompoundTag baseline = new CompoundTag();
        baseline.putFloat("Health", 20.0f);

        PetSyncTracker.clearAll();
        PetSyncTracker.replaceFullSnapshot(playerUuid, Map.of(petUuid, baseline));
        require(!PetSyncTracker.shouldSendUpdate(playerUuid, petUuid, baseline.copy()),
                "unchanged NBT was not deduplicated");

        CompoundTag changed = baseline.copy();
        changed.putFloat("Health", 19.0f);
        require(PetSyncTracker.shouldSendUpdate(playerUuid, petUuid, changed),
                "changed NBT was incorrectly deduplicated");
        require(!PetSyncTracker.shouldSendUpdate(playerUuid, petUuid, changed.copy()),
                "repeated changed NBT was sent twice");

        PetSyncTracker.clearPlayer(playerUuid);
        require(PetSyncTracker.shouldSendUpdate(playerUuid, petUuid, changed),
                "clearing a player did not clear its sync baseline");
        PetSyncTracker.clearAll();
    }

    private static void testPacketFragmentation() {
        UUID petUuid = UUID.randomUUID();
        CompoundTag large = new CompoundTag();
        for (int i = 0; i < 8; i++) {
            large.putString("LargeField" + i, "x".repeat(16_000));
        }

        SyncPetDataPacket logical = SyncPetDataPacket.update(petUuid, large);
        List<SyncPetDataPacket> fragments = SyncPetDataPacket.splitForWire(logical);
        require(fragments.size() > 1, "large update was not fragmented");

        SyncPetDataPacket assembled = null;
        for (SyncPetDataPacket fragment : fragments) {
            FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                SyncPetDataPacket.encode(fragment, buffer);
                require(buffer.readableBytes() <= SyncPetDataPacket.MAX_PACKET_BYTES,
                        "fragment exceeded the packet size limit");
                SyncPetDataPacket decoded = SyncPetDataPacket.decode(buffer);
                require(decoded.isFragment(), "fragment codec lost fragment mode");
                assembled = SyncPetDataPacket.collectFragment(decoded);
            } finally {
                buffer.release();
            }
        }

        require(assembled != null, "fragments did not reassemble");
        require(assembled.getMode() == SyncPetDataPacket.MODE_UPDATE,
                "reassembled packet changed mode");
        require(petUuid.equals(assembled.getPetUuid()), "reassembled packet changed UUID");
        require(large.equals(assembled.getPetNbt()), "reassembled packet changed NBT");
    }

    private static List<SyncPetDataPacket> requireSingleEntryPackets(int entryCount) {
        int[] expectedSizes = new int[entryCount];
        java.util.Arrays.fill(expectedSizes, 1);
        return requireBatchSizes(entryCount, expectedSizes);
    }

    private static List<SyncPetDataPacket> requireBatchSizes(int entryCount, int... expectedSizes) {
        ListTag entries = new ListTag();
        for (int i = 0; i < entryCount; i++) {
            CompoundTag entry = new CompoundTag();
            entry.putInt("Index", i);
            entries.add(entry);
        }

        List<SyncPetDataPacket> packets = SyncPetDataPacket.fullListBatches(entries);
        int expectedPacketCount = expectedSizes.length == 0 ? 1 : expectedSizes.length;
        require(packets.size() == expectedPacketCount,
                "unexpected packet count for " + entryCount + " entries: " + packets.size());
        for (int i = 0; i < expectedSizes.length; i++) {
            require(packets.get(i).getFullList().size() == expectedSizes[i],
                    "unexpected batch size at index " + i + " for " + entryCount + " entries");
            require(packets.get(i).getFullList().size() <= SyncPetDataPacket.MAX_FULL_LIST_ENTRIES,
                    "packet contained more than one pet");
        }
        if (expectedSizes.length == 0) {
            require(packets.get(0).getFullList().isEmpty(), "empty snapshot contained entries");
            require(packets.get(0).isFirstBatch() && packets.get(0).isLastBatch(),
                    "empty snapshot was not a complete single batch");
        }
        return packets;
    }

    private static ListTag largeList(String marker) {
        ListTag list = new ListTag();
        list.add(largeCompound(marker));
        return list;
    }

    private static CompoundTag largeCompound(String marker) {
        CompoundTag tag = new CompoundTag();
        tag.putString("Marker", marker.repeat(1024));
        return tag;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}

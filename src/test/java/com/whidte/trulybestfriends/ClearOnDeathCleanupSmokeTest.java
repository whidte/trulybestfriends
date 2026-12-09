package com.whidte.trulybestfriends;

import com.whidte.trulybestfriends.compat.FtbTeamsCompat;
import com.whidte.trulybestfriends.network.NbtFileIO;
import com.whidte.trulybestfriends.network.PetSyncTracker;
import com.whidte.trulybestfriends.network.PetTeamData;
import com.whidte.trulybestfriends.network.SyncPetDataPacket;
import com.whidte.trulybestfriends.network.TeamDataPacket;
import com.whidte.trulybestfriends.tab.SummonWheelData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class ClearOnDeathCleanupSmokeTest {
    private ClearOnDeathCleanupSmokeTest() {}

    public static void main(String[] args) throws Exception {
        testSyncLivingStateGuard();
        testOnLivingDeathRunsAtLowestPriority();
        testClearStorageCachesAndClientPayloads();
        testRemovePetAndGetUpdatedReturnsNullWhenUnchanged();
        System.out.println("ClearOnDeathCleanupSmokeTest: 4/4 passed");
    }

    private static void testSyncLivingStateGuard() {
        require(PetClearOnDeath.shouldSyncLivingState(true, false),
                "alive non-dying pet must be eligible for sync");
        require(!PetClearOnDeath.shouldSyncLivingState(true, true),
                "dying pet during death animation must not be synced or re-registered");
        require(!PetClearOnDeath.shouldSyncLivingState(false, false),
                "removed/dead pet must not be synced");
        require(!PetClearOnDeath.shouldSyncLivingState(false, true),
                "dead and dying pet must not be synced");
    }

    private static void testOnLivingDeathRunsAtLowestPriority() throws Exception {
        // 使用 initialize = false 加载主类元数据，避免纯单测环境触发 Forge SimpleChannel 静态初始化
        Class<?> mainClass = Class.forName(
                "com.whidte.trulybestfriends.trulybestfriends",
                false,
                ClearOnDeathCleanupSmokeTest.class.getClassLoader());
        Method method = mainClass.getDeclaredMethod("onLivingDeath", LivingDeathEvent.class);
        SubscribeEvent annotation = method.getAnnotation(SubscribeEvent.class);
        require(annotation != null, "onLivingDeath must carry @SubscribeEvent");
        require(annotation.priority() == EventPriority.LOWEST,
                "onLivingDeath must use EventPriority.LOWEST so canceled deaths from other mods are respected");
        require(!annotation.receiveCanceled(),
                "onLivingDeath must not process canceled LivingDeathEvent");
    }

    @SuppressWarnings("unchecked")
    private static void testClearStorageCachesAndClientPayloads() throws Exception {
        Path modDir = Files.createTempDirectory("tbf-clear-on-death-");
        UUID ownerA = UUID.randomUUID();
        UUID ownerB = UUID.randomUUID();
        UUID dyingPet = UUID.randomUUID();
        UUID keepPet = UUID.randomUUID();

        Path ownerADir = modDir.resolve(ownerA.toString());
        Path ownerBDir = modDir.resolve(ownerB.toString());
        Files.createDirectories(ownerADir);
        Files.createDirectories(ownerBDir);
        int previousCapacity = Config.maxPendingSummons;
        Config.maxPendingSummons = 6;

        try {
            // 准备两个主人目录下的快照文件（模拟曾易主留下的旧文件 + 当前主人文件 + 保留宠物）
            CompoundTag petSnapshot = new CompoundTag();
            petSnapshot.putString("EntityType", "touhou_little_maid:maid");
            petSnapshot.putFloat("Health", 20.0F);
            TbfOwnerTag.write(petSnapshot, ownerA);
            NbtFileIO.writeCompressed(petSnapshot, ownerADir.resolve(dyingPet + ".nbt").toFile());
            NbtFileIO.writeCompressed(petSnapshot, ownerBDir.resolve(dyingPet + ".nbt").toFile());

            CompoundTag keepSnapshot = new CompoundTag();
            keepSnapshot.putString("EntityType", "minecraft:wolf");
            keepSnapshot.putFloat("Health", 20.0F);
            TbfOwnerTag.write(keepSnapshot, ownerA);
            NbtFileIO.writeCompressed(keepSnapshot, ownerADir.resolve(keepPet + ".nbt").toFile());

            // 两个主人的 team.nbt 都包含 dyingPet，ownerA 还包含 keepPet
            PetTeamData.setMember(ownerADir, "white", 1, dyingPet);
            PetTeamData.setMember(ownerADir, "white", 2, keepPet);
            PetTeamData.setMember(ownerBDir, "red", 1, dyingPet);

            // 准备 pets_index.nbt（包含普通索引和强制追踪白名单）
            CompoundTag indexTag = new CompoundTag();
            CompoundTag playerTag = new CompoundTag();
            CompoundTag maidTag = new CompoundTag();
            maidTag.put(dyingPet.toString(), new CompoundTag());
            CompoundTag wolfTag = new CompoundTag();
            wolfTag.put(keepPet.toString(), new CompoundTag());
            playerTag.put("touhou_little_maid:maid", maidTag);
            playerTag.put("minecraft:wolf", wolfTag);
            indexTag.put("PlayerA", playerTag);
            ForcedTrackingWhitelist.put(indexTag, dyingPet, ownerA);
            File indexFile = modDir.resolve("pets_index.nbt").toFile();
            NbtFileIO.writeCompressed(indexTag, indexFile);

            // 预填内存索引缓存、PetSnapshotOwners、FtbTeamsCompat 与 PetSyncTracker
            Map<String, List<UUID>> indexCache = new HashMap<>();
            indexCache.put("touhou_little_maid:maid", new ArrayList<>(List.of(dyingPet)));
            indexCache.put("minecraft:wolf", new ArrayList<>(List.of(keepPet)));
            PetSnapshotOwners.reload(modDir);

            Map<Object, UUID> ftbStoredOwners = (Map<Object, UUID>) staticField(FtbTeamsCompat.class, "STORED_OWNERS");
            ftbStoredOwners.put(newFtbOwnerCacheKey(modDir, dyingPet), ownerA);
            ftbStoredOwners.put(newFtbOwnerCacheKey(modDir, keepPet), ownerA);

            PetSyncTracker.replaceFullSnapshot(ownerA, Map.of(dyingPet, petSnapshot, keepPet, keepSnapshot));
            PetSyncTracker.replaceFullSnapshot(ownerB, Map.of(dyingPet, petSnapshot));
            require(!PetSyncTracker.shouldSendUpdate(ownerA, dyingPet, petSnapshot),
                    "baseline PetSyncTracker for ownerA should suppress identical snapshot");
            require(!PetSyncTracker.shouldSendUpdate(ownerB, dyingPet, petSnapshot),
                    "baseline PetSyncTracker for ownerB should suppress identical snapshot");

            // 预填客户端召唤轮盘缓存，模拟死亡前的客户端状态
            SummonWheelData.clear();
            ListTag initialList = new ListTag();
            initialList.add(wheelEntry(dyingPet, petSnapshot));
            initialList.add(wheelEntry(keepPet, keepSnapshot));
            for (SyncPetDataPacket batch : SyncPetDataPacket.fullListBatches(initialList)) {
                SummonWheelData.applySyncPacket(batch);
            }
            SummonWheelData.applyTeamData(new TeamDataPacket(PetTeamData.teamData(ownerADir)));

            // 执行 clear-on-death 磁盘与共享缓存清理
            Set<UUID> affectedOwners = new LinkedHashSet<>();
            affectedOwners.add(ownerA);
            Map<UUID, CompoundTag> updatedTeams = new LinkedHashMap<>();
            PetClearOnDeath.clearSharedCaches(dyingPet);
            PetClearOnDeath.deletePetFiles(modDir, dyingPet, affectedOwners, updatedTeams);
            PetClearOnDeath.removePetFromIndexFile(modDir, dyingPet, indexCache);

            // 验证磁盘清理（所有主人目录 + 索引 + 队伍）
            require(!Files.exists(ownerADir.resolve(dyingPet + ".nbt")), "ownerA pet NBT was not deleted");
            require(!Files.exists(ownerBDir.resolve(dyingPet + ".nbt")), "foreign ownerB pet NBT was not deleted");
            require(Files.exists(ownerADir.resolve(keepPet + ".nbt")), "unrelated pet NBT was deleted");

            CompoundTag savedIndex = NbtFileIO.readCompressed(indexFile);
            require(!savedIndex.getCompound("PlayerA").contains("touhou_little_maid:maid"),
                    "cleared pet remained in pets_index.nbt");
            require(savedIndex.getCompound("PlayerA").getCompound("minecraft:wolf").contains(keepPet.toString()),
                    "unrelated pet disappeared from pets_index.nbt");
            require(!ForcedTrackingWhitelist.readAll(savedIndex).containsKey(dyingPet),
                    "forced tracking entry for cleared pet was not removed");

            require(PetTeamData.memberUuids(PetTeamData.teamData(ownerADir), "white").equals(List.of(keepPet)),
                    "cleared pet remained in ownerA team.nbt");
            require(PetTeamData.memberUuids(PetTeamData.teamData(ownerBDir), "red").isEmpty(),
                    "cleared pet remained in ownerB team.nbt");

            // 验证通知目标与更新后队伍数据
            require(affectedOwners.contains(ownerA) && affectedOwners.contains(ownerB),
                    "both affected owners should be scheduled for client DELETE notification");
            require(updatedTeams.containsKey(ownerA) && updatedTeams.containsKey(ownerB),
                    "both modified teams should be returned for client TeamDataPacket push");
            require(PetTeamData.memberUuids(updatedTeams.get(ownerA), "white").equals(List.of(keepPet)),
                    "returned ownerA team snapshot still contains cleared pet");

            // 验证共享缓存与索引缓存清理
            require(!indexCache.containsKey("touhou_little_maid:maid"), "indexCache not cleaned");
            require(indexCache.getOrDefault("minecraft:wolf", List.of()).contains(keepPet),
                    "unrelated indexCache entry was removed");
            require(PetSnapshotOwners.ownerOf(dyingPet) == null, "PetSnapshotOwners not cleaned");
            require(ownerA.equals(PetSnapshotOwners.ownerOf(keepPet)), "unrelated PetSnapshotOwners entry removed");
            require(ftbStoredOwners.size() == 1, "FtbTeamsCompat cache not cleaned for dyingPet");
            require(PetSyncTracker.shouldSendUpdate(ownerA, dyingPet, petSnapshot),
                    "PetSyncTracker was not cleared for ownerA");
            require(PetSyncTracker.shouldSendUpdate(ownerB, dyingPet, petSnapshot),
                    "PetSyncTracker was not cleared for ownerB");

            // 验证客户端收到推送包后轮盘快照与编队缓存同步清除
            SummonWheelData.applySyncPacket(SyncPetDataPacket.delete(dyingPet));
            SummonWheelData.applyTeamData(new TeamDataPacket(updatedTeams.get(ownerA)));
            Method wheelPetNbt = SummonWheelData.class.getDeclaredMethod("petNbt", UUID.class);
            wheelPetNbt.setAccessible(true);
            require(wheelPetNbt.invoke(null, dyingPet) == null, "SummonWheelData still holds cleared pet NBT");
            require(wheelPetNbt.invoke(null, keepPet) != null, "SummonWheelData lost unrelated pet NBT");
            Method wheelTeamSlots = SummonWheelData.class.getDeclaredMethod("teamSlots", String.class);
            wheelTeamSlots.setAccessible(true);
            Map<Integer, UUID> whiteSlots = (Map<Integer, UUID>) wheelTeamSlots.invoke(null, "white");
            require(!whiteSlots.containsValue(dyingPet) && whiteSlots.containsValue(keepPet),
                    "SummonWheelData team slots were not updated after TeamDataPacket");
        } finally {
            Config.maxPendingSummons = previousCapacity;
            PetSyncTracker.clearAll();
            PetSnapshotOwners.clear();
            FtbTeamsCompat.clear();
            SummonWheelData.clear();
            deleteRecursively(modDir);
        }
    }

    private static void testRemovePetAndGetUpdatedReturnsNullWhenUnchanged() throws Exception {
        Path ownerDir = Files.createTempDirectory("tbf-team-unchanged-");
        UUID existingPet = UUID.randomUUID();
        UUID unrelatedPet = UUID.randomUUID();
        try {
            NbtFileIO.writeCompressed(new CompoundTag(), ownerDir.resolve(existingPet + ".nbt").toFile());
            PetTeamData.setMember(ownerDir, "white", 1, existingPet);
            CompoundTag updated = PetTeamData.removePetAndGetUpdated(ownerDir, unrelatedPet);
            require(updated == null, "removePetAndGetUpdated should return null when pet was not in any team");
        } finally {
            deleteRecursively(ownerDir);
        }
    }

    private static CompoundTag wheelEntry(UUID uuid, CompoundTag nbt) {
        CompoundTag entry = new CompoundTag();
        entry.putUUID("UUID", uuid);
        entry.put("NBT", nbt.copy());
        return entry;
    }

    private static Object staticField(Class<?> owner, String name) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }

    private static Object newFtbOwnerCacheKey(Path modDir, UUID petUuid) throws Exception {
        Class<?> keyClass = Class.forName("com.whidte.trulybestfriends.compat.FtbTeamsCompat$OwnerCacheKey");
        Constructor<?> ctor = keyClass.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        return ctor.newInstance(modDir.toAbsolutePath().normalize(), petUuid);
    }

    private static void deleteRecursively(Path root) throws Exception {
        if (!Files.exists(root)) return;
        try (var walk = Files.walk(root)) {
            for (Path path : walk.sorted((a, b) -> b.compareTo(a)).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}

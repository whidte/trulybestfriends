package com.whidte.trulybestfriends;

import com.mojang.logging.LogUtils;
import com.whidte.trulybestfriends.compat.FtbTeamsCompat;
import com.whidte.trulybestfriends.network.NbtFileIO;
import com.whidte.trulybestfriends.network.PetSyncTracker;
import com.whidte.trulybestfriends.network.PetTeamData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.slf4j.Logger;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * clear-on-death 死亡清理与存活同步守卫的纯逻辑辅助类。
 * 不依赖主类网络通道初始化，便于无 Minecraft 运行时的冒烟测试直接验证。
 */
public final class PetClearOnDeath {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String PETS_INDEX_FILE = "pets_index.nbt";

    private PetClearOnDeath() {}

    /**
     * 实体是否处于允许被扫描、同步或自动注册的存活状态。
     * 正在播放死亡动画（{@code deadOrDying == true}）或已移除的实体不得再被扫描写回，
     * 否则 {@code clearOnDeathWhitelist} 实体会在死后 20 tick 内被重新注册为血量为 0 的残留记录。
     */
    public static boolean shouldSyncLivingState(boolean alive, boolean deadOrDying) {
        return alive && !deadOrDying;
    }

    /** 清理不依赖主类实例的跨模块静态缓存。 */
    public static void clearSharedCaches(UUID petUUID) {
        PetSnapshotOwners.remove(petUUID);
        FtbTeamsCompat.forgetPet(petUUID);
        PetSyncTracker.forgetPetAll(petUUID);
    }

    /** 从所有主人目录删除指定宠物的 NBT 快照与编队成员记录，并收集受影响的主人与更新后的队伍数据。 */
    public static void deletePetFiles(Path modDir, UUID petUUID,
                                      Set<UUID> affectedOwners,
                                      Map<UUID, CompoundTag> updatedTeams) throws IOException {
        PetSnapshotOwners.remove(petUUID);
        if (!Files.exists(modDir)) return;
        String fileName = petUUID + ".nbt";
        try (var entries = Files.list(modDir)) {
            for (Path ownerDir : entries.filter(Files::isDirectory).toList()) {
                boolean deletedFile = Files.deleteIfExists(ownerDir.resolve(fileName));
                CompoundTag updatedTeam = removePetFromTeam(ownerDir, petUUID);
                if (deletedFile || updatedTeam != null) {
                    UUID dirOwner = parseOwnerDirUuid(ownerDir);
                    if (dirOwner != null) {
                        if (affectedOwners != null) affectedOwners.add(dirOwner);
                        if (updatedTeam != null && updatedTeams != null) {
                            updatedTeams.put(dirOwner, updatedTeam);
                        }
                    }
                }
            }
        }
    }

    /** 从 pets_index.nbt 磁盘文件及内存索引缓存中移除指定宠物的追踪与强制归属记录。 */
    public static void removePetFromIndexFile(Path modDir, UUID petUUID,
                                              Map<String, List<UUID>> indexCache) throws IOException {
        removePetFromIndexCache(petUUID, indexCache);
        File indexFile = modDir.resolve(PETS_INDEX_FILE).toFile();
        if (!indexFile.exists()) return;

        CompoundTag indexTag = NbtFileIO.readCompressed(indexFile);
        boolean changed = removePetIndexEntry(indexTag, petUUID, indexCache);
        changed |= ForcedTrackingWhitelist.remove(indexTag, petUUID);
        if (changed) {
            NbtFileIO.writeCompressed(indexTag, indexFile);
        }
    }

    /** 从内存索引缓存中彻底移除指定宠物，并清理空类型桶。 */
    public static void removePetFromIndexCache(UUID petUUID, Map<String, List<UUID>> indexCache) {
        if (indexCache == null) return;
        indexCache.values().forEach(uuids -> uuids.remove(petUUID));
        indexCache.entrySet().removeIf(entry -> entry.getValue().isEmpty());
    }

    /** 从索引 NBT 中移除指定宠物，并同步剔除内存索引缓存条目。 */
    public static boolean removePetIndexEntry(CompoundTag indexTag, UUID petUUID,
                                              Map<String, List<UUID>> indexCache) {
        String uuid = petUUID.toString();
        boolean changed = false;
        for (String playerName : new ArrayList<>(indexTag.getAllKeys())) {
            if (PetIndexBlacklist.KEY.equals(playerName)
                    || ForcedTrackingWhitelist.KEY.equals(playerName)) continue;
            if (!indexTag.contains(playerName, Tag.TAG_COMPOUND)) continue;
            CompoundTag playerTag = indexTag.getCompound(playerName);
            for (String typeKey : new ArrayList<>(playerTag.getAllKeys())) {
                if (!playerTag.contains(typeKey, Tag.TAG_COMPOUND)) continue;
                CompoundTag typeTag = playerTag.getCompound(typeKey);
                if (typeTag.contains(uuid, Tag.TAG_COMPOUND)) {
                    typeTag.remove(uuid);
                    changed = true;
                    if (indexCache != null) {
                        List<UUID> cached = indexCache.get(typeKey);
                        if (cached != null) cached.remove(petUUID);
                    }
                }
                if (typeTag.isEmpty()) playerTag.remove(typeKey);
                else playerTag.put(typeKey, typeTag);
            }
            if (playerTag.isEmpty()) indexTag.remove(playerName);
            else indexTag.put(playerName, playerTag);
        }
        return changed;
    }

    private static UUID parseOwnerDirUuid(Path ownerDir) {
        Path fileName = ownerDir.getFileName();
        if (fileName == null) return null;
        try {
            return UUID.fromString(fileName.toString());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static CompoundTag removePetFromTeam(Path ownerDir, UUID petUUID) {
        try {
            return PetTeamData.removePetAndGetUpdated(ownerDir, petUUID);
        } catch (IOException e) {
            LOGGER.warn("Failed to remove pet {} from team data in {}: {}",
                    petUUID, ownerDir, e.getMessage());
            return null;
        }
    }
}

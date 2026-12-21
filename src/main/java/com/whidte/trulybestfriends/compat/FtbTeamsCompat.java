package com.whidte.trulybestfriends.compat;

import com.whidte.trulybestfriends.trulybestfriends;
import com.whidte.trulybestfriends.network.PetIOUtil;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.ModList;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 可选的 FTB Teams 联盟桥接，用于本模组追踪的实体。 */
public final class FtbTeamsCompat {
    private static final boolean LOADED = ModList.get() != null && ModList.get().isLoaded("ftbteams");
    private static final Map<OwnerCacheKey, UUID> STORED_OWNERS = new ConcurrentHashMap<>();
    private static final Set<OwnerCacheKey> MISSING_TRACKED_PETS = ConcurrentHashMap.newKeySet();
    private static final Set<Path> LOADED_WORLDS = ConcurrentHashMap.newKeySet();
    private static volatile MinecraftServer cachedServer;
    private static volatile Path cachedModDir;

    private FtbTeamsCompat() {}

    /** 在保存或注册宠物时同步更新主人缓存，避免 isAlliedTo 路径触发磁盘探测。 */
    public static void rememberPet(Path modDir, UUID petUUID, UUID ownerUUID) {
        if (!LOADED || modDir == null || petUUID == null || ownerUUID == null) return;
        OwnerCacheKey key = new OwnerCacheKey(modDir.toAbsolutePath().normalize(), petUUID);
        STORED_OWNERS.put(key, ownerUUID);
        MISSING_TRACKED_PETS.remove(key);
    }

    /** 从 FTB Teams 主人缓存中移除指定宠物（宠物被删除或 clearOnDeath 清理时调用）。 */
    public static void forgetPet(UUID petUUID) {
        if (petUUID == null) return;
        STORED_OWNERS.keySet().removeIf(key -> petUUID.equals(key.petUUID()));
        MISSING_TRACKED_PETS.removeIf(key -> petUUID.equals(key.petUUID()));
    }

    /** 服务端停止时清空静态缓存，避免跨存档残留。 */
    public static void clear() {
        STORED_OWNERS.clear();
        MISSING_TRACKED_PETS.clear();
        LOADED_WORLDS.clear();
        cachedServer = null;
        cachedModDir = null;
    }

    public static boolean areAllied(Entity first, Entity second) {
        if (!LOADED || second == null || first.level().isClientSide()) return false;

        UUID firstPetOwner = recordedPetOwner(first);
        UUID secondPetOwner = recordedPetOwner(second);
        if (firstPetOwner == null && secondPetOwner == null) return false;

        UUID firstOwner = allianceIdentity(first, firstPetOwner);
        UUID secondOwner = allianceIdentity(second, secondPetOwner);
        if (firstOwner == null || secondOwner == null) return false;
        if (firstOwner.equals(secondOwner)) return true;
        return Loaded.arePlayersAllied(firstOwner, secondOwner);
    }

    private static UUID allianceIdentity(Entity entity, UUID recordedOwner) {
        if (entity instanceof Player) return entity.getUUID();
        return recordedOwner;
    }

    private static UUID recordedPetOwner(Entity entity) {
        if (!(entity instanceof LivingEntity) || entity instanceof Player) return null;

        if (entity instanceof OwnableEntity ownable) {
            UUID ownableOwner = ownable.getOwnerUUID();
            if (ownableOwner != null) return ownableOwner;
        }

        UUID storedOwner = findStoredOwner(entity);
        if (storedOwner != null) return storedOwner;
        if (!trulybestfriends.isTrackedPet(entity.getUUID())) return null;
        return trulybestfriends.getCompatOwnerUUID(entity);
    }

    private static Path resolveModDir(ServerLevel level) {
        MinecraftServer server = level.getServer();
        if (server == cachedServer) {
            Path modDir = cachedModDir;
            if (modDir != null) return modDir;
        }
        Path modDir = PetIOUtil.getModDir(level).toAbsolutePath().normalize();
        cachedServer = server;
        cachedModDir = modDir;
        return modDir;
    }

    private static UUID findStoredOwner(Entity entity) {
        if (!(entity.level() instanceof ServerLevel level)) return null;
        Path modDir = resolveModDir(level);
        UUID petUUID = entity.getUUID();
        loadWorldOwners(modDir);

        OwnerCacheKey cacheKey = new OwnerCacheKey(modDir, petUUID);
        UUID cachedOwner = STORED_OWNERS.get(cacheKey);
        if (cachedOwner != null) {
            return cachedOwner;
        }
        if (!trulybestfriends.isTrackedPet(petUUID) || MISSING_TRACKED_PETS.contains(cacheKey)) {
            return null;
        }
        UUID scanned = scanStoredOwner(modDir, petUUID, cacheKey);
        if (scanned == null) {
            MISSING_TRACKED_PETS.add(cacheKey);
        }
        return scanned;
    }

    private static void loadWorldOwners(Path modDir) {
        if (!LOADED_WORLDS.add(modDir) || !Files.isDirectory(modDir)) return;

        try (var ownerDirs = Files.list(modDir)) {
            for (Path ownerDir : ownerDirs.filter(Files::isDirectory).toList()) {
                UUID ownerUUID = ownerUuid(ownerDir);
                if (ownerUUID == null) continue;
                try (var petFiles = Files.list(ownerDir)) {
                    for (Path path : petFiles.filter(Files::isRegularFile).toList()) {
                        String fileName = path.getFileName().toString();
                        if (!PetIOUtil.isPetDataFileName(fileName)) continue;
                        try {
                            UUID petUUID = UUID.fromString(fileName.substring(0, fileName.length() - 4));
                            STORED_OWNERS.put(new OwnerCacheKey(modDir, petUUID), ownerUUID);
                        } catch (IllegalArgumentException ignored) {}
                    }
                } catch (IOException e) {
                    trulybestfriends.LOGGER.warn("Failed to scan FTB Teams pet owners in {}: {}",
                            ownerDir, e.getMessage());
                }
            }
        } catch (IOException e) {
            trulybestfriends.LOGGER.warn("Failed to load FTB Teams pet owner cache from {}: {}",
                    modDir, e.getMessage());
        }
    }

    private static UUID scanStoredOwner(Path modDir, UUID petUUID, OwnerCacheKey cacheKey) {
        if (!Files.isDirectory(modDir)) return null;
        try (var ownerDirs = Files.list(modDir)) {
            for (Path ownerDir : ownerDirs.filter(Files::isDirectory).toList()) {
                UUID ownerUUID = ownerUuid(ownerDir);
                if (ownerUUID == null) continue;
                if (!Files.isRegularFile(PetIOUtil.getOwnerDir(modDir, ownerUUID).resolve(petUUID + ".nbt"))) continue;
                STORED_OWNERS.put(cacheKey, ownerUUID);
                return ownerUUID;
            }
        } catch (IOException e) {
            trulybestfriends.LOGGER.warn("Failed to resolve stored owner for tracked entity {}: {}",
                    petUUID, e.getMessage());
        }
        return null;
    }

    private static UUID ownerUuid(Path ownerDir) {
        try {
            return UUID.fromString(ownerDir.getFileName().toString());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static final class Loaded {
        private static boolean arePlayersAllied(UUID first, UUID second) {
            FTBTeamsAPI.API api = FTBTeamsAPI.api();
            if (api == null || !api.isManagerLoaded()) return false;
            var manager = api.getManager();
            return manager.getTeamForPlayerID(first)
                    .map(team -> team.getRankForPlayer(second).isAllyOrBetter())
                    .orElse(false)
                    || manager.getTeamForPlayerID(second)
                    .map(team -> team.getRankForPlayer(first).isAllyOrBetter())
                    .orElse(false);
        }
    }

    private record OwnerCacheKey(Path modDir, UUID petUUID) {}
}

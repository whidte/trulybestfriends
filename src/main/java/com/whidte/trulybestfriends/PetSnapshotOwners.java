package com.whidte.trulybestfriends;

import com.mojang.logging.LogUtils;
import com.whidte.trulybestfriends.network.PetIOUtil;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 从磁盘快照的存放目录反推宠物归属：{@code <玩家UUID>/<宠物UUID>.nbt} 这一层结构本身
 * 就是「这只宠物属于谁」的记录。
 *
 * <p>无主友好生物的认领（手动注册物品右击 / 骑乘）不改写生物自身的 NBT
 * —— {@code setOwnerUUID} 只对带 Owner 字段的 {@link net.minecraft.world.entity.OwnableEntity}
 * 生效，而悦灵这类生物根本没有该字段。认领时照常落盘快照，归属就落在这个目录名里，
 * {@link trulybestfriends#getCompatOwnerUUID} 在实体自己说不清归属时才查这里。</p>
 *
 * <p>映射只在启动时扫一次盘（几百个文件名），之后由写入 / 删除宠物数据的路径增量维护，
 * 所以热路径上只是一次 {@link Map} 查询。取消追踪会把快照文件删掉，归属随之消失，
 * 这只生物重新变成无主、可以再次被认领。</p>
 */
final class PetSnapshotOwners {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<UUID, UUID> OWNERS = new ConcurrentHashMap<>();
    private static final Map<UUID, Set<UUID>> BY_OWNER = new ConcurrentHashMap<>();

    private PetSnapshotOwners() {}

    /** 扫一遍数据目录重建映射；随宠物索引一起载入一次。 */
    static void reload(Path modDir) {
        OWNERS.clear();
        BY_OWNER.clear();
        if (modDir == null || !Files.isDirectory(modDir)) return;
        try (var dirs = Files.list(modDir)) {
            for (Path ownerDir : dirs.filter(Files::isDirectory).toList()) {
                UUID ownerUUID = TbfOwnerTag.parse(ownerDir.getFileName().toString());
                if (ownerUUID == null) continue; // 不是玩家目录，跳过。
                indexOwnerDir(ownerDir, ownerUUID);
            }
        } catch (IOException e) {
            LOGGER.warn("Failed to scan pet snapshot owners: {}", e.getMessage());
        }
    }

    private static void indexOwnerDir(Path ownerDir, UUID ownerUUID) {
        try (var files = Files.list(ownerDir)) {
            for (Path file : files.toList()) {
                String fileName = file.getFileName().toString();
                if (!PetIOUtil.isPetDataFileName(fileName)) continue;
                UUID petUUID = TbfOwnerTag.parse(fileName.substring(0, fileName.length() - 4));
                if (petUUID != null) put(petUUID, ownerUUID);
            }
        } catch (IOException e) {
            LOGGER.warn("Failed to scan pet snapshot dir {}: {}", ownerDir, e.getMessage());
        }
    }

    /** 快照落在谁名下；没有快照时返回 {@code null}。 */
    static UUID ownerOf(UUID petUUID) {
        return petUUID == null ? null : OWNERS.get(petUUID);
    }

    /** 该玩家名下已记录的快照宠物 UUID 集合（只读视图，可能为空）。 */
    static Set<UUID> uuidsForOwner(UUID ownerUUID) {
        if (ownerUUID == null) return Set.of();
        Set<UUID> set = BY_OWNER.get(ownerUUID);
        return set == null ? Set.of() : set;
    }

    /** 快照落盘后更新映射（归属变更时会被新主人覆盖）。 */
    static void put(UUID petUUID, UUID ownerUUID) {
        if (petUUID == null || ownerUUID == null) return;
        UUID previousOwner = OWNERS.put(petUUID, ownerUUID);
        if (previousOwner != null && !previousOwner.equals(ownerUUID)) {
            removeFromOwnerBucket(previousOwner, petUUID);
        }
        BY_OWNER.computeIfAbsent(ownerUUID, ignored -> ConcurrentHashMap.newKeySet()).add(petUUID);
    }

    /** 快照被删除后清掉映射。 */
    static void remove(UUID petUUID) {
        if (petUUID == null) return;
        UUID ownerUUID = OWNERS.remove(petUUID);
        if (ownerUUID != null) removeFromOwnerBucket(ownerUUID, petUUID);
    }

    private static void removeFromOwnerBucket(UUID ownerUUID, UUID petUUID) {
        BY_OWNER.computeIfPresent(ownerUUID, (ignored, set) -> {
            set.remove(petUUID);
            return set.isEmpty() ? null : set;
        });
    }

    static void removeAll(Set<UUID> petUUIDs) {
        if (petUUIDs != null) petUUIDs.forEach(PetSnapshotOwners::remove);
    }

    static void clear() {
        OWNERS.clear();
        BY_OWNER.clear();
    }
}

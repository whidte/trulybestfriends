package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 范围收回时的骑乘绑定组工具：
 * 在宠物 NBT 中以极简临时字段记录所属绑定组、父级坐骑及同乘座位序号，
 * 用于在收回期间展示分组、一键解绑，以及释放时按拓扑顺序整组恢复骑乘关系。
 */
public final class BoundRecallGroup {

    public static final String TAG_GROUP_ID = "TBF_BoundGroup";
    public static final String TAG_VEHICLE = "TBF_BoundVehicle";
    public static final String TAG_SEAT_INDEX = "TBF_BoundSeat";

    private BoundRecallGroup() {}

    public record TreeNode(Entity entity, @Nullable UUID parentUuid, int seatIndex) {}

    public record BoundMember(UUID uuid, File file, CompoundTag nbt, @Nullable UUID vehicleUuid, int seatIndex) {}

    public static boolean isBoundRecalled(@Nullable CompoundTag nbt) {
        return nbt != null && nbt.getBoolean("Recalled") && nbt.hasUUID(TAG_GROUP_ID);
    }

    @Nullable
    public static UUID getGroupId(@Nullable CompoundTag nbt) {
        return nbt != null && nbt.hasUUID(TAG_GROUP_ID) ? nbt.getUUID(TAG_GROUP_ID) : null;
    }

    @Nullable
    public static UUID getVehicleUuid(@Nullable CompoundTag nbt) {
        return nbt != null && nbt.hasUUID(TAG_VEHICLE) ? nbt.getUUID(TAG_VEHICLE) : null;
    }

    public static int getSeatIndex(@Nullable CompoundTag nbt) {
        return nbt != null && nbt.contains(TAG_SEAT_INDEX) ? nbt.getInt(TAG_SEAT_INDEX) : 0;
    }

    public static void writeTags(CompoundTag nbt, UUID groupId, @Nullable UUID vehicleUuid, int seatIndex) {
        if (nbt == null || groupId == null) return;
        nbt.putUUID(TAG_GROUP_ID, groupId);
        if (vehicleUuid != null) {
            nbt.putUUID(TAG_VEHICLE, vehicleUuid);
            nbt.putInt(TAG_SEAT_INDEX, Math.max(0, seatIndex));
        } else {
            nbt.remove(TAG_VEHICLE);
            nbt.remove(TAG_SEAT_INDEX);
        }
    }

    public static void clearTags(@Nullable CompoundTag nbt) {
        if (nbt == null) return;
        nbt.remove(TAG_GROUP_ID);
        nbt.remove(TAG_VEHICLE);
        nbt.remove(TAG_SEAT_INDEX);
    }

    /** 先序收集从 {@code root} 出发的整棵骑乘树，并保留每个子节点在父级乘客列表中的精确座位顺序。 */
    public static List<TreeNode> collectRidingTree(Entity root) {
        List<TreeNode> result = new ArrayList<>();
        if (root == null) return result;
        Set<UUID> visited = new HashSet<>();
        collectTreeRecursive(root, null, 0, visited, result);
        return result;
    }

    private static void collectTreeRecursive(Entity current, @Nullable UUID parentUuid, int seatIndex,
                                             Set<UUID> visited, List<TreeNode> out) {
        if (!visited.add(current.getUUID())) return;
        out.add(new TreeNode(current, parentUuid, seatIndex));
        List<Entity> passengers = current.getPassengers();
        for (int i = 0; i < passengers.size(); i++) {
            Entity passenger = passengers.get(i);
            collectTreeRecursive(passenger, current.getUUID(), i, visited, out);
        }
    }

    /** 按拓扑顺序（根节点优先，同级按座位序号升序）收集客户端缓存中的同组宠物 UUID。 */
    public static List<UUID> collectSortedGroupUuids(Map<UUID, CompoundTag> petNbtCache, @Nullable UUID groupId) {
        if (petNbtCache == null || groupId == null) return List.of();
        List<MemberMeta> items = new ArrayList<>();
        for (var entry : petNbtCache.entrySet()) {
            CompoundTag nbt = entry.getValue();
            if (isBoundRecalled(nbt) && groupId.equals(getGroupId(nbt))) {
                items.add(new MemberMeta(entry.getKey(), getVehicleUuid(nbt), getSeatIndex(nbt)));
            }
        }
        return sortMetas(items);
    }

    private record MemberMeta(UUID uuid, @Nullable UUID vehicleUuid, int seatIndex) {}

    private static List<UUID> sortMetas(List<MemberMeta> items) {
        if (items.size() <= 1) {
            return items.isEmpty() ? List.of() : List.of(items.get(0).uuid());
        }
        Set<UUID> inGroup = new HashSet<>();
        for (MemberMeta m : items) inGroup.add(m.uuid());

        List<MemberMeta> roots = new ArrayList<>();
        Map<UUID, List<MemberMeta>> children = new HashMap<>();
        for (MemberMeta m : items) {
            if (m.vehicleUuid() == null || !inGroup.contains(m.vehicleUuid())) {
                roots.add(m);
            } else {
                children.computeIfAbsent(m.vehicleUuid(), k -> new ArrayList<>()).add(m);
            }
        }
        Comparator<MemberMeta> order = Comparator.comparingInt(MemberMeta::seatIndex)
                .thenComparing(MemberMeta::uuid);
        roots.sort(Comparator.comparing(MemberMeta::uuid));
        for (List<MemberMeta> list : children.values()) list.sort(order);

        List<UUID> sorted = new ArrayList<>(items.size());
        Set<UUID> visited = new HashSet<>();
        Deque<UUID> stack = new ArrayDeque<>();
        for (int i = roots.size() - 1; i >= 0; i--) {
            stack.push(roots.get(i).uuid());
        }
        while (!stack.isEmpty()) {
            UUID cur = stack.pop();
            if (!visited.add(cur)) continue;
            sorted.add(cur);
            List<MemberMeta> kids = children.get(cur);
            if (kids != null) {
                for (int i = kids.size() - 1; i >= 0; i--) {
                    stack.push(kids.get(i).uuid());
                }
            }
        }
        for (MemberMeta m : items) {
            if (visited.add(m.uuid())) sorted.add(m.uuid());
        }
        return sorted;
    }

    public static List<BoundMember> loadGroupMembers(Path ownerDir, UUID groupId) {
        List<BoundMember> members = new ArrayList<>();
        if (ownerDir == null || groupId == null || !Files.isDirectory(ownerDir)) return members;
        File[] files = ownerDir.toFile().listFiles((d, n) -> PetIOUtil.isPetDataFileName(n));
        if (files == null) return members;
        for (File file : files) {
            try {
                String name = file.getName();
                UUID uuid = UUID.fromString(name.substring(0, name.length() - 4));
                CompoundTag nbt = NbtFileIO.readCompressed(file);
                if (isBoundRecalled(nbt) && groupId.equals(getGroupId(nbt))) {
                    members.add(new BoundMember(uuid, file, nbt, getVehicleUuid(nbt), getSeatIndex(nbt)));
                }
            } catch (Exception ignored) {
            }
        }
        return members;
    }

    public static List<BoundMember> sortTopologically(List<BoundMember> members) {
        if (members.size() <= 1) return new ArrayList<>(members);
        Map<UUID, BoundMember> byId = new LinkedHashMap<>();
        List<MemberMeta> metas = new ArrayList<>(members.size());
        for (BoundMember m : members) {
            byId.put(m.uuid(), m);
            metas.add(new MemberMeta(m.uuid(), m.vehicleUuid(), m.seatIndex()));
        }
        List<UUID> order = sortMetas(metas);
        List<BoundMember> sorted = new ArrayList<>(members.size());
        for (UUID id : order) {
            BoundMember member = byId.get(id);
            if (member != null) sorted.add(member);
        }
        return sorted;
    }

    /** 解除某只已绑定收回宠物所属整组的绑定关系，保留其 {@code Recalled} 状态。 */
    public static boolean unbindGroup(@Nullable ServerPlayer player, @Nullable UUID anyPetUuid) {
        if (player == null || anyPetUuid == null) return false;
        trulybestfriends.flushPendingPetSaves(player.getUUID());
        File nbtFile = PetIOUtil.getOwnerDir(player).resolve(anyPetUuid + ".nbt").toFile();
        if (!nbtFile.exists()) return false;
        try {
            CompoundTag nbt = NbtFileIO.readCompressed(nbtFile);
            UUID groupId = getGroupId(nbt);
            if (groupId == null) return false;
            return unbindGroupById(player, groupId);
        } catch (IOException e) {
            trulybestfriends.LOGGER.error("Failed to read pet NBT for unbind {}: {}", anyPetUuid, e.getMessage());
            return false;
        }
    }

    /** 根据绑定组 ID 解除组内全部宠物的绑定状态并同步至客户端。 */
    public static boolean unbindGroupById(@Nullable ServerPlayer player, @Nullable UUID groupId) {
        if (player == null || groupId == null) return false;
        ServerLevel level = player.serverLevel();
        List<BoundMember> members = loadGroupMembers(PetIOUtil.getOwnerDir(player), groupId);
        if (members.isEmpty()) return false;

        boolean changed = false;
        for (BoundMember member : members) {
            CompoundTag nbt = member.nbt();
            clearTags(nbt);
            try {
                PetIOUtil.writePetState(member.file(), nbt, level, member.uuid());
                RequestPetDataPacket.syncStoredPetToPlayer(player, member.uuid());
                changed = true;
            } catch (IOException e) {
                trulybestfriends.LOGGER.error("Failed to unbind pet {}: {}", member.uuid(), e.getMessage());
            }
        }
        return changed;
    }

    /** 释放整个已绑定收回的骑乘宠物组：按拓扑与座位顺序召唤全部成员，并恢复嵌套/同乘骑乘状态。 */
    public static boolean releaseBoundGroup(ServerPlayer player, UUID triggerPetUuid, ServerLevel level) {
        Path ownerDir = PetIOUtil.getOwnerDir(player);
        File triggerFile = ownerDir.resolve(triggerPetUuid + ".nbt").toFile();
        if (!triggerFile.exists()) return true;

        CompoundTag triggerNbt;
        try {
            triggerNbt = NbtFileIO.readCompressed(triggerFile);
        } catch (IOException e) {
            trulybestfriends.LOGGER.error("Failed to read bound pet NBT for release: {}", e.getMessage());
            return false;
        }

        UUID groupId = getGroupId(triggerNbt);
        if (groupId == null) return false;

        List<BoundMember> members = sortTopologically(loadGroupMembers(ownerDir, groupId));
        if (members.isEmpty()) return false;

        for (BoundMember member : members) {
            if (trulybestfriends.isPendingRemoval(player.getUUID(), member.uuid())) {
                PetWarningPacket.send(player, 2, triggerPetUuid);
                return true;
            }
        }

        Map<UUID, Entity> spawned = new HashMap<>();
        Map<UUID, CompoundTag> backups = new LinkedHashMap<>();
        List<BoundMember> failed = new ArrayList<>();
        boolean deadCleaned = false;

        for (BoundMember member : members) {
            CompoundTag nbt = member.nbt();
            backups.put(member.uuid(), nbt.copy());

            if (PetDeathState.isDeadSnapshot(nbt)) {
                nbt.remove("Recalled");
                clearTags(nbt);
                try {
                    PetIOUtil.writePetState(member.file(), nbt, level, member.uuid());
                    RequestPetDataPacket.syncStoredPetToPlayer(player, member.uuid());
                    deadCleaned = true;
                } catch (IOException e) {
                    trulybestfriends.LOGGER.error("Failed to clear recalled dead bound pet {}: {}",
                            member.uuid(), e.getMessage());
                    failed.add(member);
                }
                continue;
            }

            nbt.remove("Recalled");
            clearTags(nbt);
            try {
                PetIOUtil.writePetState(member.file(), nbt, level, member.uuid());
            } catch (IOException e) {
                trulybestfriends.LOGGER.error("Failed to clear recalled state for bound pet {}: {}",
                        member.uuid(), e.getMessage());
                failed.add(member);
                continue;
            }

            Entity parent = member.vehicleUuid() != null ? spawned.get(member.vehicleUuid()) : null;
            UUID ownerHint = PetIOUtil.ownerFromPetFile(member.file());
            if (ownerHint == null) ownerHint = player.getUUID();
            Vec3 preferredPos = parent != null ? parent.position() : null;
            Entity restored = TeleportPetToPlayerPacket.summonEntityFromDisk(
                    nbt, member.uuid(), player, level, ownerHint, preferredPos);

            if (restored != null) {
                spawned.put(member.uuid(), restored);
                if (parent != null && restored != parent) {
                    restored.moveTo(parent.getX(), parent.getY(), parent.getZ(), restored.getYRot(), restored.getXRot());
                    restored.startRiding(parent, true);
                }
                RequestPetDataPacket.syncStoredPetToPlayer(player, member.uuid());
            } else {
                failed.add(member);
            }
        }

        if (spawned.isEmpty() && !deadCleaned) {
            for (var entry : backups.entrySet()) {
                File f = ownerDir.resolve(entry.getKey() + ".nbt").toFile();
                try {
                    PetIOUtil.writePetState(f, entry.getValue(), level, entry.getKey());
                } catch (IOException rollbackError) {
                    trulybestfriends.LOGGER.error("Failed to roll back bound pet {}: {}",
                            entry.getKey(), rollbackError.getMessage());
                }
            }
            return false;
        }

        for (BoundMember missed : failed) {
            CompoundTag rollback = backups.get(missed.uuid());
            if (rollback == null) continue;
            clearTags(rollback);
            try {
                PetIOUtil.writePetState(missed.file(), rollback, level, missed.uuid());
                RequestPetDataPacket.syncStoredPetToPlayer(player, missed.uuid());
            } catch (IOException rollbackError) {
                trulybestfriends.LOGGER.error("Failed to preserve failed bound member {}: {}",
                        missed.uuid(), rollbackError.getMessage());
            }
        }

        player.playNotifySound(SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.5f, 1.0f);
        return true;
    }
}

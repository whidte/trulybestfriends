package com.whidte.trulybestfriends.tab;

import com.whidte.trulybestfriends.compat.ModularGolemsCompat;
import com.whidte.trulybestfriends.network.PetTeamData;
import com.whidte.trulybestfriends.network.SyncPetDataPacket;
import com.whidte.trulybestfriends.network.TeamDataPacket;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** 宠物界面关闭时召唤轮盘所需客户端快照。 */
public final class SummonWheelData {
    private static final Map<UUID, CompoundTag> PETS = new LinkedHashMap<>();
    private static Map<UUID, CompoundTag> pendingFullList;
    private static CompoundTag teamData = new CompoundTag();

    private SummonWheelData() {}

    public static void applySyncPacket(SyncPetDataPacket packet) {
        switch (packet.getMode()) {
            case SyncPetDataPacket.MODE_FULL_LIST -> {
                if (packet.isFirstBatch() || pendingFullList == null) {
                    pendingFullList = new LinkedHashMap<>();
                }
                for (Tag raw : packet.getFullList()) {
                    if (raw instanceof CompoundTag entry && entry.hasUUID("UUID")) {
                        pendingFullList.put(entry.getUUID("UUID"), entry.getCompound("NBT").copy());
                    }
                }
                if (packet.isLastBatch()) {
                    PETS.clear();
                    PETS.putAll(pendingFullList);
                    pendingFullList = null;
                }
            }
            case SyncPetDataPacket.MODE_UPDATE -> {
                UUID uuid = packet.getPetUuid();
                CompoundTag merged = PETS.containsKey(uuid) ? PETS.get(uuid).copy() : new CompoundTag();
                CompoundTag update = packet.getPetNbt();
                for (String key : update.getAllKeys()) merged.put(key, update.get(key).copy());
                PETS.put(uuid, merged);
            }
            case SyncPetDataPacket.MODE_DELETE -> PETS.remove(packet.getPetUuid());
        }
    }

    public static void applyTeamData(TeamDataPacket packet) {
        teamData = packet.teamData().copy();
    }

    /** 断开连接时丢弃客户端快照，避免跨服务器残留过期宠物数据。 */
    public static void clear() {
        PETS.clear();
        pendingFullList = null;
        teamData = new CompoundTag();
    }

    static CompoundTag petNbt(UUID uuid) {
        return PETS.get(uuid);
    }

    static boolean isSummonable(UUID uuid) {
        CompoundTag nbt = PETS.get(uuid);
        if (nbt == null || nbt.contains("Health") && nbt.getFloat("Health") <= 0.0F) return false;
        if (nbt.getBoolean("Recalled") || ModularGolemsCompat.isItemForm(nbt)) return true;
        // “丢失”仅表示实体当前未加载——它可能位于未加载的区块中，
        // 服务端可以强制加载并召唤它，就像宠物界面的召唤按钮那样。
        // 因此只保留数据完整性检查。
        return nbt.contains("Pos")
                && nbt.contains("Dimension");
    }

    static Map<Integer, UUID> selectedTeamSlots() {
        return teamSlots(selectedTeamColor());
    }

    /** 编队标签页中当前选中的队伍颜色。 */
    public static String selectedTeamColor() {
        String color = teamData.getString("SelectedTeam");
        if (!PetTeamData.TEAM_COLORS.contains(color)) color = PetTeamData.TEAM_COLORS.get(0);
        return color;
    }

    static Map<Integer, UUID> teamSlots(String color) {
        Map<Integer, UUID> result = new LinkedHashMap<>();
        CompoundTag teams = teamData.contains("Teams", Tag.TAG_COMPOUND)
                ? teamData.getCompound("Teams") : new CompoundTag();
        ListTag members = teams.getCompound(color).getList("Members", Tag.TAG_COMPOUND);
        for (Tag raw : members) {
            CompoundTag member = (CompoundTag) raw;
            if (member.hasUUID("UUID")) result.put(member.getInt("Slot"), member.getUUID("UUID"));
        }
        return result;
    }

    /** 将持久化的上次召唤（队伍颜色 + 槽位）解析为宠物 UUID，否则返回 null。 */
    public static UUID resolveLastSummon() {
        CompoundTag lastSummon = teamData.contains("LastSummon", Tag.TAG_COMPOUND)
                ? teamData.getCompound("LastSummon") : null;
        if (lastSummon == null) return null;
        String color = lastSummon.getString("Color");
        int slot = lastSummon.getInt("Slot");
        if (!PetTeamData.TEAM_COLORS.contains(color) || slot < 1) return null;
        return teamSlots(color).get(slot);
    }
}

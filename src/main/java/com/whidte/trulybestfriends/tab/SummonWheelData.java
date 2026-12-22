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
    private static final Map<String, Map<Integer, UUID>> CACHED_TEAM_SLOTS = new LinkedHashMap<>();
    private static final Map<String, Integer> CACHED_AREA_RECALL_SLOTS = new LinkedHashMap<>();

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
        CACHED_TEAM_SLOTS.clear();
        CACHED_TEAM_SLOTS.putAll(parseTeamSlots(teamData));
        CACHED_AREA_RECALL_SLOTS.clear();
        CACHED_AREA_RECALL_SLOTS.putAll(parseAreaRecallSlots(teamData, CACHED_TEAM_SLOTS));
    }

    static Map<String, Integer> parseAreaRecallSlots(CompoundTag data, Map<String, Map<Integer, UUID>> parsedMembers) {
        Map<String, Integer> rebuilt = new LinkedHashMap<>();
        CompoundTag teams = data.contains("Teams", Tag.TAG_COMPOUND)
                ? data.getCompound("Teams") : new CompoundTag();
        for (String color : PetTeamData.TEAM_COLORS) {
            CompoundTag teamTag = teams.getCompound(color);
            int raw = teamTag.contains(PetTeamData.AREA_RECALL_SLOT_TAG, Tag.TAG_INT)
                    ? teamTag.getInt(PetTeamData.AREA_RECALL_SLOT_TAG)
                    : PetTeamData.DEFAULT_AREA_RECALL_SLOT;
            Map<Integer, UUID> members = parsedMembers.getOrDefault(color, Map.of());
            rebuilt.put(color, PetTeamData.resolveAreaRecallSlot(raw, members.keySet()));
        }
        return rebuilt;
    }

    static Map<String, Map<Integer, UUID>> parseTeamSlots(CompoundTag data) {
        Map<String, Map<Integer, UUID>> rebuilt = new LinkedHashMap<>();
        CompoundTag teams = data.contains("Teams", Tag.TAG_COMPOUND)
                ? data.getCompound("Teams") : new CompoundTag();
        for (String color : PetTeamData.TEAM_COLORS) {
            Map<Integer, UUID> result = new LinkedHashMap<>();
            ListTag members = teams.getCompound(color).getList("Members", Tag.TAG_COMPOUND);
            for (Tag raw : members) {
                CompoundTag member = (CompoundTag) raw;
                if (member.hasUUID("UUID")) result.put(member.getInt("Slot"), member.getUUID("UUID"));
            }
            rebuilt.put(color, result);
        }
        return rebuilt;
    }

    /** 断开连接时丢弃客户端快照，避免跨服务器残留过期宠物数据。 */
    public static void clear() {
        PETS.clear();
        pendingFullList = null;
        teamData = new CompoundTag();
        CACHED_TEAM_SLOTS.clear();
        CACHED_AREA_RECALL_SLOTS.clear();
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
        Map<Integer, UUID> cached = CACHED_TEAM_SLOTS.get(color);
        return cached != null ? cached : Map.of();
    }

    static int selectedTeamAreaRecallSlot() {
        return teamAreaRecallSlot(selectedTeamColor());
    }

    static int teamAreaRecallSlot(String color) {
        Map<Integer, UUID> members = teamSlots(color);
        int raw = CACHED_AREA_RECALL_SLOTS.getOrDefault(color, PetTeamData.DEFAULT_AREA_RECALL_SLOT);
        return PetTeamData.resolveAreaRecallSlot(raw, members.keySet());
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

package com.whidte.trulybestfriends.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/** 客户端 → 服务端：在阵型队伍中分配、移动或移除宠物。 */
public record SetTeamMemberPacket(int action, int colorIndex, int slot, int fromSlot, UUID petUuid)
        implements CustomPacketPayload {
    private static final UUID ZERO_UUID = new UUID(0L, 0L);
    public static final Type<SetTeamMemberPacket> TYPE = PacketSupport.type("set_team_member");
    public static final StreamCodec<FriendlyByteBuf, SetTeamMemberPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeVarInt(packet.action);
                buf.writeVarInt(packet.colorIndex);
                buf.writeVarInt(packet.slot);
                buf.writeVarInt(packet.fromSlot);
                buf.writeUUID(packet.petUuid == null ? ZERO_UUID : packet.petUuid);
            },
            buf -> {
                int action = buf.readVarInt();
                int colorIndex = buf.readVarInt();
                int slot = buf.readVarInt();
                int fromSlot = buf.readVarInt();
                UUID petUuid = buf.readUUID();
                return new SetTeamMemberPacket(action, colorIndex, slot, fromSlot,
                        ZERO_UUID.equals(petUuid) ? null : petUuid);
            });

    public static final int ACTION_ASSIGN = 0;
    public static final int ACTION_MOVE = 1;
    public static final int ACTION_REMOVE = 2;
    public static final int ACTION_SELECT = 3;

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static SetTeamMemberPacket assign(int colorIndex, int slot, UUID petUuid) {
        return new SetTeamMemberPacket(ACTION_ASSIGN, colorIndex, slot, -1, petUuid);
    }

    public static SetTeamMemberPacket move(int colorIndex, int fromSlot, int toSlot) {
        return new SetTeamMemberPacket(ACTION_MOVE, colorIndex, toSlot, fromSlot, null);
    }

    public static SetTeamMemberPacket remove(int colorIndex, UUID petUuid) {
        return new SetTeamMemberPacket(ACTION_REMOVE, colorIndex, -1, -1, petUuid);
    }

    public static SetTeamMemberPacket select(int colorIndex) {
        return new SetTeamMemberPacket(ACTION_SELECT, colorIndex, -1, -1, null);
    }

    public static void handle(SetTeamMemberPacket packet, IPayloadContext context) {
        TeamDataPacket.handleAndReply(context, "update", ownerDir -> {
            String color = PetTeamData.colorAt(packet.colorIndex);
            return switch (packet.action) {
                case ACTION_ASSIGN -> PetTeamData.setMember(ownerDir, color, packet.slot, packet.petUuid);
                case ACTION_MOVE -> PetTeamData.moveMember(ownerDir, color, packet.fromSlot, packet.slot);
                case ACTION_REMOVE -> PetTeamData.removeMember(ownerDir, color, packet.petUuid);
                case ACTION_SELECT -> PetTeamData.setSelectedTeam(ownerDir, color);
                default -> PetTeamData.teamData(ownerDir);
            };
        });
    }
}

package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.Config;
import com.whidte.trulybestfriends.compat.ModularGolemsCompat;
import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.Consumer;

public record RecallPetPacket(UUID petUuid) implements CustomPacketPayload {
    public static final Type<RecallPetPacket> TYPE = PacketSupport.type("recall_pet");
    public static final StreamCodec<FriendlyByteBuf, RecallPetPacket> STREAM_CODEC = PacketSupport
            .uuidCodec(RecallPetPacket::petUuid, RecallPetPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(RecallPetPacket packet, IPayloadContext context) {
        handle(packet, context, true);
    }

    static void handleWithoutRideSwap(UUID petUuid, IPayloadContext context) {
        handle(new RecallPetPacket(petUuid), context, false);
    }

    private static void handle(RecallPetPacket packet, IPayloadContext context, boolean allowRideSwap) {
        PacketSupport.onServer(context, player -> {
            ServerLevel playerLevel = player.serverLevel();

            // 情况 1：宠物存活于玩家当前所在维度
            Entity entity = playerLevel.getEntity(packet.petUuid);
            if (entity instanceof PartEntity<?>)
                return;
            if (entity instanceof LivingEntity living && living.isAlive()) {
                recallLoadedPet(player, living, playerLevel, playerLevel);
                return;
            }
            if (entity != null)
                return;

            // 先检查肩上
            CompoundTag shoulderNbt = PetIOUtil.getShoulderEntity(player, packet.petUuid);
            if (shoulderNbt != null) {
                if (PetIOUtil.recallShoulderPet(player, packet.petUuid, shoulderNbt, playerLevel)) {
                    player.playNotifySound(SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.5f, 1.0f);
                }
                return;
            }

            File nbtFile = PetIOUtil.getOwnerDir(player).resolve(packet.petUuid + ".nbt").toFile();
            if (!nbtFile.exists())
                return;

            CompoundTag nbt;
            try {
                nbt = NbtFileIO.readCompressed(nbtFile);
            } catch (IOException e) {
                trulybestfriends.LOGGER.error("Failed to read pet NBT for recall: {}", e.getMessage());
                return;
            }

            if (ModularGolemsCompat.handleItemFormSummon(
                    player, packet.petUuid, nbt, nbtFile, playerLevel, false)) {
                return;
            }

            // SUMMON 路径：已收回至磁盘 -> 释放回世界
            if (nbt.getBoolean("Recalled")) {
                if (trulybestfriends.isPendingRemoval(player.getUUID(), packet.petUuid)) {
                    PetWarningPacket.send(player, 2, packet.petUuid);
                    return;
                }
                if (!BoundRecallGroup.isBoundRecalled(nbt)
                        && allowRideSwap && !PetDeathState.isDeadSnapshot(nbt)
                        && TeleportPetToPlayerPacket.trySwapRecalledPet(
                                player, packet.petUuid, nbt, nbtFile, playerLevel)) {
                    return;
                }
                if (!releaseRecalledPet(player, packet.petUuid, playerLevel)) {
                    PetWarningPacket.send(player, 3, packet.petUuid);
                }
                return;
            }

            if (PetDeathState.isDeadSnapshot(nbt))
                return;
            ServerLevel resolved = PetIOUtil.getLevel(player.server, nbt.getString("Dimension"));
            ServerLevel petLevel = resolved != null ? resolved : playerLevel;

            // 情况 2：宠物存活于其存储的维度
            Entity petEntity = petLevel.getEntity(packet.petUuid);
            if (petEntity instanceof LivingEntity living && living.isAlive()) {
                recallLoadedPet(player, living, petLevel, playerLevel);
                return;
            }

            if (ModularGolemsCompat.isGolemSnapshot(nbt)
                    && ModularGolemsCompat.trySummonItemFormGolem(
                            player, packet.petUuid, nbt, nbtFile, playerLevel)) {
                return;
            }

            // 情况 3：区块已加载但找不到实体
            var storedChunk = PetIOUtil.getStoredChunk(nbt);
            if (storedChunk == null)
                return;
            int cx = storedChunk.x, cz = storedChunk.z;
            if (petLevel.hasChunk(cx, cz)) {
                trulybestfriends.LOGGER.debug("Recall: pet {} not found in loaded chunk {},{}", packet.petUuid, cx, cz);
                PetWarningPacket.send(player, 3, packet.petUuid);
                return;
            }

            // 情况 4：区块未加载 -> 范围校验后排队移除
            if (Config.recallRange >= 0 && petLevel == playerLevel && nbt.contains("Pos")) {
                var posList = nbt.getList("Pos", 6);
                if (posList.size() >= 3
                        && player.distanceToSqr(posList.getDouble(0), posList.getDouble(1),
                                posList.getDouble(2)) > Config.recallRange * Config.recallRange) {
                    return;
                }
            }

            trulybestfriends.flushPendingPetSaves(player.getUUID());
            int status = queueOfflineRecall(player, packet.petUuid, nbtFile, nbt, petLevel, cx, cz, true);
            if (status == 0) {
                player.playNotifySound(SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.5f, 1.0f);
            } else if (status == 2) {
                PetWarningPacket.send(player, 2, packet.petUuid);
            }
        });
    }

    private static void recallLoadedPet(ServerPlayer player, LivingEntity living,
            ServerLevel petLevel, ServerLevel playerLevel) {
        if (!trulybestfriends.isTrackedPet(living.getUUID())
                || !trulybestfriends.isOwnedBy(living, player.getUUID()))
            return;
        if (Config.recallRange >= 0 && petLevel == playerLevel && living.distanceTo(player) > Config.recallRange) {
            return;
        }
        living.ejectPassengers();
        living.stopRiding();
        ModularGolemsCompat.prepareForDiscard(living, player);
        if (savePetToDisk(player.getUUID(), living, petLevel)) {
            living.playSound(SoundEvents.ENDERMAN_TELEPORT, 0.5f, 1.0f);
            living.discard();
        }
    }

    /** 排队离线收回：0 = 成功，1 = 写盘失败，2 = 队列已满（已回滚）。 */
    static int queueOfflineRecall(ServerPlayer player, UUID petUuid, File nbtFile, CompoundTag nbt,
            ServerLevel level, int cx, int cz, boolean updateIndex) {
        nbt.putBoolean("Recalled", true);
        try {
            PetIOUtil.writePetState(nbtFile, nbt, level, petUuid, updateIndex);
        } catch (IOException e) {
            trulybestfriends.LOGGER.error("Failed to write Recalled flag for {}: {}", petUuid, e.getMessage());
            return 1;
        }
        if (trulybestfriends.queuePendingRemoval(player.getUUID(), petUuid, level, cx, cz))
            return 0;
        nbt.remove("Recalled");
        try {
            PetIOUtil.writePetState(nbtFile, nbt, level, petUuid, updateIndex);
        } catch (IOException rollbackError) {
            trulybestfriends.LOGGER.error("Failed to roll back queued recall for {}: {}",
                    petUuid, rollbackError.getMessage(), rollbackError);
        }
        return 2;
    }

    public static boolean savePetToDisk(UUID playerUuid, LivingEntity pet, ServerLevel level) {
        return savePetToDisk(playerUuid, pet, level, true, true);
    }

    static boolean savePetToDisk(UUID playerUuid, LivingEntity pet, ServerLevel level, boolean recalled) {
        return savePetToDisk(playerUuid, pet, level, recalled, true);
    }

    public static boolean savePetToDisk(UUID playerUuid, LivingEntity pet, ServerLevel level,
            boolean recalled, boolean updateIndex) {
        return savePetToDisk(playerUuid, pet, level, recalled, updateIndex, null);
    }

    static boolean saveBoundPetToDisk(UUID playerUuid, LivingEntity pet, ServerLevel level,
            UUID groupId, @Nullable UUID vehicleUuid, int seatIndex) {
        return savePetToDisk(playerUuid, pet, level, true, true,
                nbt -> BoundRecallGroup.writeTags(nbt, groupId, vehicleUuid, seatIndex));
    }

    private static boolean savePetToDisk(UUID playerUuid, LivingEntity pet, ServerLevel level,
            boolean recalled, boolean updateIndex,
            @Nullable Consumer<CompoundTag> customizer) {
        try {
            Path ownerDir = PetIOUtil.getOwnerDir(level, playerUuid);
            Files.createDirectories(ownerDir);
            File nbtFile = ownerDir.resolve(pet.getUUID() + ".nbt").toFile();
            CompoundTag nbt = PetEntitySnapshot.capture(pet, playerUuid, level);
            if (customizer != null)
                customizer.accept(nbt);
            PetIOUtil.writePetSnapshot(nbtFile, nbt, recalled);
            if (updateIndex)
                trulybestfriends.updatePetRecalledState(level, pet.getUUID(), recalled);
            return true;
        } catch (IOException | RuntimeException e) {
            trulybestfriends.LOGGER.error("Failed to save pet {}: {}", pet.getUUID(), e.getMessage(), e);
            return false;
        }
    }

    /** 把一只已收回的宠物释放回世界。 */
    public static boolean releaseRecalledPet(ServerPlayer player, UUID petUuid, ServerLevel level) {
        File nbtFile = PetIOUtil.getOwnerDir(player).resolve(petUuid + ".nbt").toFile();
        if (!nbtFile.exists())
            return true;

        CompoundTag nbt;
        try {
            nbt = NbtFileIO.readCompressed(nbtFile);
        } catch (IOException e) {
            trulybestfriends.LOGGER.error("Failed to read pet NBT for release: {}", e.getMessage());
            return false;
        }

        if (!nbt.getBoolean("Recalled") || ModularGolemsCompat.isItemForm(nbt))
            return true;
        if (BoundRecallGroup.isBoundRecalled(nbt)) {
            return BoundRecallGroup.releaseBoundGroup(player, petUuid, level);
        }

        CompoundTag recalledSnapshot = nbt.copy();
        nbt.remove("Recalled");
        if (!PetIOUtil.tryWritePetState(nbtFile, nbt, level, petUuid, "clear Recalled flag"))
            return false;
        if (PetDeathState.isDeadSnapshot(nbt))
            return true;

        if (TeleportPetToPlayerPacket.summonFromDisk(nbt, petUuid, player, level,
                PetIOUtil.ownerHintFor(nbtFile, player))) {
            Entity restored = level.getEntity(petUuid);
            if (restored instanceof LivingEntity living) {
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
                        new com.whidte.trulybestfriends.api.PetRestoredEvent(
                                level, player.getUUID(), petUuid, living,
                                com.whidte.trulybestfriends.api.PetRestoredEvent.RestoreReason.SUMMON_RECALL));
            }
            player.playNotifySound(SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.5f, 1.0f);
            return true;
        }
        PetIOUtil.tryWritePetState(nbtFile, recalledSnapshot, level, petUuid, "roll back recalled state");
        return false;
    }
}

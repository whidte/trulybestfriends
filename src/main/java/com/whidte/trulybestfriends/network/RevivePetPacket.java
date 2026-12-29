package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.compat.PlayerInventoryScanner;

import com.whidte.trulybestfriends.Config;
import com.whidte.trulybestfriends.ReviveCostResolver;
import com.whidte.trulybestfriends.ReviveProtection;
import com.whidte.trulybestfriends.compat.ModularGolemsCompat;
import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/** 客户端 -> 服务端：从玩家背包中消耗物品并复活一只死亡宠物。 */
public record RevivePetPacket(UUID petUuid) {
    private static final byte TOTEM_ACTIVATION_EVENT = 35;
    private static final int REVIVE_INVULNERABILITY_TICKS = 20;

    public static void encode(RevivePetPacket packet, FriendlyByteBuf buf) {
        buf.writeUUID(packet.petUuid);
    }

    public static RevivePetPacket decode(FriendlyByteBuf buf) {
        return new RevivePetPacket(buf.readUUID());
    }

    public static void handle(RevivePetPacket packet, Supplier<NetworkEvent.Context> ctx) {
        PacketSupport.onServer(ctx, player -> revivePet(player, packet.petUuid, false));
    }

    public static boolean revivePet(ServerPlayer player, UUID petUuid, boolean free) {
        ServerLevel level = player.serverLevel();
        trulybestfriends.flushPendingPetSaves(player.getUUID());

        File nbtFile = PetIOUtil.getOwnerDir(player).resolve(petUuid + ".nbt").toFile();
        if (!nbtFile.exists()) return false;

        try {
            CompoundTag nbt = NbtFileIO.readCompressed(nbtFile);
            if (!PetDeathState.isDeadSnapshot(nbt)) return false;

            if (Config.isNoReviveEntity(nbt.getString("EntityType"))) {
                player.sendSystemMessage(net.minecraft.network.chat.Component
                        .translatable("trulybestfriends.revive.not_revivable")
                        .withStyle(net.minecraft.ChatFormatting.RED));
                return false;
            }

            if (!free && PetDeathState.isReviveLocked(nbt)) {
                player.sendSystemMessage(net.minecraft.network.chat.Component
                        .translatable("trulybestfriends.revive.locked")
                        .withStyle(net.minecraft.ChatFormatting.RED));
                return false;
            }

            long now = System.currentTimeMillis();
            long reviveCooldownMs = Config.reviveCooldownSeconds * 1000L;
            Long deathTime = trulybestfriends.getPetDeathTime(petUuid);
            if (!free && reviveCooldownMs > 0 && deathTime != null && now - deathTime < reviveCooldownMs) {
                return false;
            }

            ReviveCostResolver.ReviveCost cost = Config.resolveReviveCost(nbt);
            if (!free && !player.isCreative() && !hasItems(player, cost)) return false;
            CompoundTag deadSnapshot = nbt.copy();

            nbt.putString("Dimension", level.dimension().location().toString());
            writeSafePosNearPlayer(nbt, player, level);

            ModularGolemsCompat.syncSnapshotHealth(nbt, 1.0f);
            nbt.remove("Recalled");
            nbt.remove(ModularGolemsCompat.ITEM_FORM_TAG);
            nbt.remove(ModularGolemsCompat.RECYCLE_REVIVABLE_TAG);
            PetDeathState.clear(nbt);
            PetDeathState.setReviveLocked(nbt, false);
            nbt.remove("DeathTime");
            nbt.remove("HurtTime");
            nbt.putBoolean("NoAI", false);
            applyTotemEffects(nbt);

            PetIOUtil.writePetState(nbtFile, nbt, level, petUuid);
            if (!TeleportPetToPlayerPacket.summonFromDisk(nbt, petUuid, player, level,
                    PetIOUtil.ownerHintFor(nbtFile, player))) {
                PetIOUtil.tryWritePetState(nbtFile, deadSnapshot, level, petUuid, "roll back revive");
                return false;
            }
            discardLoadedCopiesOutside(player.server, petUuid, level);
            if (!free && !player.isCreative()) consumeItems(player, cost);
            trulybestfriends.clearPetDeathTime(petUuid);
            ModularGolemsCompat.invalidateCache(petUuid);
            completeRevive(level, petUuid);
            return true;
        } catch (IOException e) {
            trulybestfriends.LOGGER.error("Failed to revive pet: {}", e.getMessage());
            return false;
        }
    }

    /** 计算玩家附近的安全位置，并将其写入宠物的 NBT Pos 列表。 */
    private static void writeSafePosNearPlayer(CompoundTag nbt, ServerPlayer player, ServerLevel level) {
        Entity tempEntity = null;
        String typeKey = nbt.getString("EntityType");
        if (!typeKey.isEmpty()) {
            EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.tryParse(typeKey));
            if (type != null) tempEntity = type.create(level);
        }
        Vec3 safePosition = PetIOUtil.findSafeOrPlayerPos(level, player, tempEntity);
        if (tempEntity != null) tempEntity.discard();
        PetIOUtil.writePosList(nbt, safePosition.x, safePosition.y, safePosition.z);
    }

    private static MobEffectInstance[] createTotemEffects() {
        return new MobEffectInstance[] {
                new MobEffectInstance(MobEffects.REGENERATION, 900, 1),
                new MobEffectInstance(MobEffects.ABSORPTION, 100, 1),
                new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 800, 0)
        };
    }

    /** 把原版不死图腾的状态效果写入宠物的 NBT。 */
    static void applyTotemEffects(CompoundTag nbt) {
        ListTag activeEffects = new ListTag();
        for (MobEffectInstance effect : createTotemEffects()) {
            activeEffects.add(effect.save(new CompoundTag()));
        }
        replaceActiveEffects(nbt, activeEffects);
    }

    static void replaceActiveEffects(CompoundTag nbt, ListTag activeEffects) {
        nbt.remove("ActiveEffects");
        nbt.put("ActiveEffects", activeEffects);
    }

    private static void completeRevive(ServerLevel level, UUID petUuid) {
        Entity revived = level.getEntity(petUuid);
        if (revived instanceof LivingEntity living) {
            living.removeAllEffects();
            for (MobEffectInstance effect : createTotemEffects()) {
                living.addEffect(effect);
            }
            ReviveProtection.grant(living, REVIVE_INVULNERABILITY_TICKS);
            level.broadcastEntityEvent(living, TOTEM_ACTIVATION_EVENT);
            UUID ownerUuid = trulybestfriends.getCompatOwnerUUID(living);
            if (ownerUuid != null) {
                net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(
                        new com.whidte.trulybestfriends.api.PetRestoredEvent(
                                level, ownerUuid, petUuid, living,
                                com.whidte.trulybestfriends.api.PetRestoredEvent.RestoreReason.REVIVE));
            }
        } else {
            trulybestfriends.LOGGER.warn("Revived pet {} was not available for post-revive protection", petUuid);
        }
    }

    public static final String HAS_REVIVE_ITEMS_TAG = "TBF_HasReviveItems";

    public static boolean hasReviveItems(ServerPlayer player, @Nullable CompoundTag nbt) {
        return hasReviveItems(player, nbt, null);
    }

    public static boolean hasReviveItems(
            ServerPlayer player, @Nullable CompoundTag nbt, @Nullable Map<String, Integer> itemCountCache) {
        if (player.isCreative()) return true;
        ReviveCostResolver.ReviveCost cost = Config.resolveReviveCost(nbt);
        if (cost.isFree()) return true;
        Item item = resolveItem(cost.itemId());
        if (item == null) return false;
        if (itemCountCache != null) {
            int required = cost.count();
            int owned = itemCountCache.computeIfAbsent(cost.itemId(),
                    id -> PlayerInventoryScanner.countMatchingItems(player, stack -> stack.is(item), required));
            return owned >= required;
        }
        return PlayerInventoryScanner.hasMatchingItems(player, stack -> stack.is(item), cost.count());
    }

    @Nullable
    private static Item resolveItem(@Nullable String itemId) {
        if (itemId == null || itemId.isBlank()) return null;
        ResourceLocation id = ResourceLocation.tryParse(itemId);
        if (id == null) return null;
        Item item = ForgeRegistries.ITEMS.getValue(id);
        return item == null || item == Items.AIR ? null : item;
    }

    private static boolean hasItems(ServerPlayer player, ReviveCostResolver.ReviveCost cost) {
        if (cost.isFree()) return true;
        Item item = resolveItem(cost.itemId());
        return item != null && PlayerInventoryScanner.hasMatchingItems(player, stack -> stack.is(item), cost.count());
    }

    private static boolean consumeItems(ServerPlayer player, ReviveCostResolver.ReviveCost cost) {
        if (cost.isFree()) return true;
        Item item = resolveItem(cost.itemId());
        return item != null && PlayerInventoryScanner.consumeMatchingItems(player, stack -> stack.is(item), cost.count());
    }

    private static void discardLoadedCopiesOutside(MinecraftServer server, UUID petUuid, ServerLevel targetLevel) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level == targetLevel) continue;
            Entity duplicate = level.getEntity(petUuid);
            if (duplicate != null) duplicate.discard();
        }
    }
}

package com.whidte.trulybestfriends;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 加强 AI（默认关闭）：每 20 tick 将玩家 16 格内的非坐下、未被骑乘控向的已追踪宠物
 * 的仇恨目标切换为：
 * <ol>
 *   <li>16 格内最近 5 秒对主人造成伤害的目标（多个取距主人最近）；</li>
 *   <li>若不存在，则为 16 格内当前仇恨对象为主人玩家的目标（多个取距主人最近）；</li>
 *   <li>若仍不存在，则保留宠物原有仇恨不清空。</li>
 * </ol>
 */
public final class EnhancedPetAi {
    static final int TICK_INTERVAL = 20;
    static final double RANGE = 16.0;
    static final double RANGE_SQR = RANGE * RANGE;
    static final long HURT_MEMORY_MS = 5000L;

    private static final Map<UUID, Map<UUID, Long>> OWNER_RECENT_ATTACKERS = new HashMap<>();
    private static int tickCounter;

    private EnhancedPetAi() {}

    public record TargetCandidate<T>(T target, boolean hurtOwnerRecently, boolean targetingOwner, double distanceSqr) {}

    static void recordHurt(Map<UUID, Map<UUID, Long>> store, UUID ownerUuid, UUID attackerUuid, long nowMs) {
        store.computeIfAbsent(ownerUuid, k -> new HashMap<>()).put(attackerUuid, nowMs);
    }

    static void pruneExpired(Map<UUID, Long> attackers, long nowMs) {
        attackers.entrySet().removeIf(entry -> nowMs - entry.getValue() > HURT_MEMORY_MS);
    }

    @Nullable
    static <T> T selectTarget(List<TargetCandidate<T>> candidates) {
        T bestHurt = null;
        double bestHurtDist = Double.POSITIVE_INFINITY;
        T bestTargeting = null;
        double bestTargetingDist = Double.POSITIVE_INFINITY;
        for (TargetCandidate<T> c : candidates) {
            if (c.hurtOwnerRecently() && c.distanceSqr() < bestHurtDist) {
                bestHurt = c.target();
                bestHurtDist = c.distanceSqr();
            } else if (c.targetingOwner() && c.distanceSqr() < bestTargetingDist) {
                bestTargeting = c.target();
                bestTargetingDist = c.distanceSqr();
            }
        }
        return bestHurt != null ? bestHurt : bestTargeting;
    }

    public static void onPlayerDamaged(ServerPlayer player, DamageSource source, float damageAmount) {
        if (!Config.enhancedPetAi || damageAmount <= 0.0f || source == null) return;
        Entity raw = source.getEntity();
        if (!(raw instanceof LivingEntity attacker) || !attacker.isAlive() || isAlliedTarget(player, attacker)) return;
        recordHurt(OWNER_RECENT_ATTACKERS, player.getUUID(), attacker.getUUID(), System.currentTimeMillis());
    }

    public static void tick(MinecraftServer server) {
        if (!Config.enhancedPetAi) {
            if (!OWNER_RECENT_ATTACKERS.isEmpty()) OWNER_RECENT_ATTACKERS.clear();
            tickCounter = 0;
            return;
        }
        if (++tickCounter < TICK_INTERVAL) return;
        tickCounter = 0;

        long now = System.currentTimeMillis();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID ownerUuid = player.getUUID();
            Map<UUID, Long> recent = OWNER_RECENT_ATTACKERS.get(ownerUuid);
            if (recent != null) {
                pruneExpired(recent, now);
                if (recent.isEmpty()) {
                    OWNER_RECENT_ATTACKERS.remove(ownerUuid);
                    recent = null;
                }
            }
            if (!player.isAlive() || player.isSpectator()) continue;

            ServerLevel level = player.serverLevel();
            AABB box = AABB.ofSize(player.position(), RANGE * 2, RANGE * 2, RANGE * 2);
            List<Mob> eligiblePets = new ArrayList<>();
            List<TargetCandidate<LivingEntity>> candidates = new ArrayList<>();

            for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box)) {
                if (!entity.isAlive() || entity == player) continue;
                double distSqr = entity.distanceToSqr(player);
                if (distSqr > RANGE_SQR) continue;

                if (entity instanceof Mob mob
                        && trulybestfriends.isTrackedPet(mob.getUUID())
                        && trulybestfriends.isOwnedBy(mob, ownerUuid)) {
                    boolean sitting = mob instanceof TamableAnimal ta && ta.isOrderedToSit();
                    boolean playerRiding = mob.getControllingPassenger() instanceof Player;
                    if (!sitting && !playerRiding) eligiblePets.add(mob);
                    continue;
                }

                boolean hurtRecently = recent != null && recent.containsKey(entity.getUUID());
                boolean targetingOwner = entity instanceof Mob mob && mob.getTarget() == player;
                if (!hurtRecently && !targetingOwner) continue;
                if (isAlliedTarget(player, entity)) continue;
                candidates.add(new TargetCandidate<>(entity, hurtRecently, targetingOwner, distSqr));
            }

            if (eligiblePets.isEmpty() || candidates.isEmpty()) continue;
            LivingEntity target = selectTarget(candidates);
            if (target == null) continue;
            for (Mob pet : eligiblePets) {
                if (pet != target && pet.getTarget() != target) {
                    pet.setTarget(target);
                }
            }
        }
    }

    private static boolean isAlliedTarget(ServerPlayer owner, LivingEntity candidate) {
        if (candidate == owner) return true;
        if (candidate instanceof Player p && (p.isCreative() || p.isSpectator())) return true;
        if (owner.isAlliedTo(candidate)) return true;
        return trulybestfriends.isOwnedBy(candidate, owner.getUUID());
    }

    public static void onPlayerLogout(UUID playerUuid) {
        OWNER_RECENT_ATTACKERS.remove(playerUuid);
    }

    public static void clear() {
        OWNER_RECENT_ATTACKERS.clear();
        tickCounter = 0;
    }
}

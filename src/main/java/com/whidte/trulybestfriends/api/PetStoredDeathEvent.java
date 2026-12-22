package com.whidte.trulybestfriends.api;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * 宠物被 TBF 拦截致命伤并写入死亡快照后触发（Fabric Event）。
 *
 * <p>这类死亡不会经过 {@code ServerLivingEntityEvents.AFTER_DEATH}（TBF 会直接 cancel 掉 {@code die}），
 * 因此第三方玩法需要这个事件才能对「TBF 记录里的死亡」做出反应，例如掉落复活道具；
 * 若想接管复活，可调用 {@link TrulyBestFriendsApi#setReviveLocked}。</p>
 *
 * <p>事件在宠物实体被 {@code discard()} 之前发出，实体仍然可读（NBT、位置、类型）。</p>
 */
public class PetStoredDeathEvent {
    @FunctionalInterface
    public interface Listener {
        void onPetStoredDeath(PetStoredDeathEvent event);
    }

    public static final Event<Listener> EVENT = EventFactory.createArrayBacked(
            Listener.class,
            listeners -> event -> {
                for (Listener listener : listeners) {
                    listener.onPetStoredDeath(event);
                }
            });

    private final UUID petUuid;
    private final LivingEntity pet;
    private final UUID ownerUuid;
    private final ServerPlayer owner;
    private final ServerLevel level;
    private final Vec3 position;
    private final DamageSource source;

    public PetStoredDeathEvent(UUID petUuid, LivingEntity pet, UUID ownerUuid, ServerPlayer owner,
                               ServerLevel level, Vec3 position, DamageSource source) {
        this.petUuid = petUuid;
        this.pet = pet;
        this.ownerUuid = ownerUuid;
        this.owner = owner;
        this.level = level;
        this.position = position;
        this.source = source;
    }

    public UUID getPetUuid() {
        return this.petUuid;
    }

    /** 已死亡但尚未被移除的宠物实体。不要把它重新加回世界。 */
    public LivingEntity getPet() {
        return this.pet;
    }

    public UUID getOwnerUuid() {
        return this.ownerUuid;
    }

    /** 主人是否在线；离线时为 {@code null}。 */
    public ServerPlayer getOwner() {
        return this.owner;
    }

    public ServerLevel getLevel() {
        return this.level;
    }

    /** 宠物死亡时的位置。 */
    public Vec3 getPosition() {
        return this.position;
    }

    /** 导致死亡的伤害来源；由未覆写 {@code die} 的兜底路径触发时可能为 {@code null}。 */
    public DamageSource getSource() {
        return this.source;
    }
}

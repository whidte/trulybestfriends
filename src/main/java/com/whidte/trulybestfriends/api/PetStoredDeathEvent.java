package com.whidte.trulybestfriends.api;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.Event;

import java.util.UUID;

/**
 * 宠物被 TBF 拦截致命伤并写入死亡快照后触发。
 *
 * <p>事件在宠物实体被 {@code discard()} 之前发出，实体仍然可读（NBT、位置、类型）。</p>
 */
public class PetStoredDeathEvent extends Event {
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

    public LivingEntity getPet() {
        return this.pet;
    }

    public UUID getOwnerUuid() {
        return this.ownerUuid;
    }

    public ServerPlayer getOwner() {
        return this.owner;
    }

    public ServerLevel getLevel() {
        return this.level;
    }

    public Vec3 getPosition() {
        return this.position;
    }

    public DamageSource getSource() {
        return this.source;
    }
}

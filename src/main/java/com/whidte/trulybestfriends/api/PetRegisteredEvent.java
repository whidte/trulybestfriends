package com.whidte.trulybestfriends.api;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.eventbus.api.Event;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Fired on the Forge event bus when a pet snapshot is persisted to disk for a player.
 * {@code firstTime} is {@code true} when the snapshot file did not previously exist.
 */
public class PetRegisteredEvent extends Event {
    private final ServerLevel level;
    private final UUID ownerUuid;
    private final UUID petUuid;
    private final @Nullable LivingEntity entity;
    private final CompoundTag snapshot;
    private final boolean firstTime;

    public PetRegisteredEvent(ServerLevel level, UUID ownerUuid, UUID petUuid,
                              @Nullable LivingEntity entity, CompoundTag snapshot, boolean firstTime) {
        this.level = level;
        this.ownerUuid = ownerUuid;
        this.petUuid = petUuid;
        this.entity = entity;
        this.snapshot = snapshot;
        this.firstTime = firstTime;
    }

    public ServerLevel getLevel() {
        return level;
    }

    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public UUID getPetUuid() {
        return petUuid;
    }

    @Nullable
    public LivingEntity getEntity() {
        return entity;
    }

    public CompoundTag getSnapshot() {
        return snapshot;
    }

    public boolean isFirstTime() {
        return firstTime;
    }
}

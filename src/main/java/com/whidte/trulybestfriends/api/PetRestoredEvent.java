package com.whidte.trulybestfriends.api;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.eventbus.api.Event;

import java.util.UUID;

/**
 * Fired on the Forge event bus when a tracked pet entity enters or is restored into a {@link ServerLevel}.
 */
public class PetRestoredEvent extends Event {
    public enum RestoreReason {
        SUMMON_RECALL,
        REVIVE,
        CHUNK_LOAD
    }

    private final ServerLevel level;
    private final UUID ownerUuid;
    private final UUID petUuid;
    private final LivingEntity entity;
    private final RestoreReason reason;

    public PetRestoredEvent(ServerLevel level, UUID ownerUuid, UUID petUuid,
                            LivingEntity entity, RestoreReason reason) {
        this.level = level;
        this.ownerUuid = ownerUuid;
        this.petUuid = petUuid;
        this.entity = entity;
        this.reason = reason;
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

    public LivingEntity getEntity() {
        return entity;
    }

    public RestoreReason getReason() {
        return reason;
    }
}

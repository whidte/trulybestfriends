package com.whidte.trulybestfriends.api;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.Event;

import java.util.UUID;

/**
 * Fired on the Forge event bus while constructing the client-facing NBT payload for a pet.
 * Listeners may inject lightweight addon fields into {@link #getClientNbt()}.
 */
public class PetClientNbtBuildEvent extends Event {
    private final ServerPlayer viewer;
    private final UUID petUuid;
    private final CompoundTag sourceSnapshot;
    private final CompoundTag clientNbt;

    public PetClientNbtBuildEvent(ServerPlayer viewer, UUID petUuid,
                                  CompoundTag sourceSnapshot, CompoundTag clientNbt) {
        this.viewer = viewer;
        this.petUuid = petUuid;
        this.sourceSnapshot = sourceSnapshot;
        this.clientNbt = clientNbt;
    }

    public ServerPlayer getViewer() {
        return viewer;
    }

    public UUID getPetUuid() {
        return petUuid;
    }

    public CompoundTag getSourceSnapshot() {
        return sourceSnapshot;
    }

    public CompoundTag getClientNbt() {
        return clientNbt;
    }
}

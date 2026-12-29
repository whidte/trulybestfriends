package com.whidte.trulybestfriends.api;

import net.minecraft.nbt.CompoundTag;

import java.util.UUID;

/**
 * Immutable view of a registered pet record owned by a player.
 */
public record PetRecord(
        UUID petUuid,
        CompoundTag snapshot,
        int priority,
        boolean recalled,
        boolean dead,
        long registeredAt
) {
}

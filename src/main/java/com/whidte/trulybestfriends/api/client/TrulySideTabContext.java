package com.whidte.trulybestfriends.api.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Rendering and input context passed to {@link TrulySideTabExtension}.
 */
public record TrulySideTabContext(
        Screen screen,
        Font font,
        boolean fullscreen,
        int areaX,
        int areaY,
        int areaW,
        int areaH,
        @Nullable UUID selectedPetUuid,
        @Nullable CompoundTag selectedPetNbt,
        @Nullable LivingEntity previewEntity
) {
}

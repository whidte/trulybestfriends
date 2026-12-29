package com.whidte.trulybestfriends.api.client;

import net.minecraft.client.gui.Font;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Context passed to {@link PetAttributeRowOverlay} for each attribute row rendered in {@code PetDetailsSidebar}.
 */
public record PetAttributeRowContext(
        ResourceLocation attributeId,
        UUID petUuid,
        CompoundTag petNbt,
        @Nullable LivingEntity previewEntity,
        Font font,
        int rowX,
        int rowY,
        int rowW,
        int rowH,
        boolean rowHovered,
        boolean embedded
) {
}

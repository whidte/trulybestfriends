package com.whidte.trulybestfriends.api.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Extension point for drawing inline widgets (e.g. a training '+' button) on attribute rows
 * inside {@code PetDetailsSidebar} in both compact and fullscreen modes.
 */
public interface PetAttributeRowOverlay {
    default boolean forceShowZeroAttribute(ResourceLocation attributeId) {
        return false;
    }

    int reservedRightWidth(PetAttributeRowContext ctx);

    void renderOverlay(PetAttributeRowContext ctx, GuiGraphics graphics, int mouseX, int mouseY);

    boolean mouseClicked(PetAttributeRowContext ctx, double mouseX, double mouseY, int button);

    @Nullable
    List<Component> getTooltip(PetAttributeRowContext ctx, int mouseX, int mouseY);
}

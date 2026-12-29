package com.whidte.trulybestfriends.api.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Extension point for registering an additional side tab on {@code TrulyScreen}.
 */
public interface TrulySideTabExtension {
    ResourceLocation id();

    Component tooltip();

    void renderIcon(GuiGraphics graphics, int x, int y, boolean selected);

    default int preferredFullscreenHeight(int availableLeftHeight) {
        return Math.min(136, Math.max(104, availableLeftHeight - 72));
    }

    default void onOpened(TrulySideTabContext ctx) {}

    default void onSelectionChanged(@Nullable UUID petUuid, @Nullable CompoundTag petNbt) {}

    void renderContent(TrulySideTabContext ctx, GuiGraphics graphics, int mouseX, int mouseY, float partialTick);

    default void renderTooltip(TrulySideTabContext ctx, GuiGraphics graphics, int mouseX, int mouseY) {}

    default boolean mouseClicked(TrulySideTabContext ctx, double mouseX, double mouseY, int button) {
        return false;
    }

    default boolean mouseReleased(TrulySideTabContext ctx, double mouseX, double mouseY, int button) {
        return false;
    }

    default boolean mouseDragged(TrulySideTabContext ctx, double mouseX, double mouseY, int button,
                                 double dragX, double dragY) {
        return false;
    }

    default boolean mouseScrolled(TrulySideTabContext ctx, double mouseX, double mouseY, double delta) {
        return false;
    }
}

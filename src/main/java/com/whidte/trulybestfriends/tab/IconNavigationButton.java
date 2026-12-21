package com.whidte.trulybestfriends.tab;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.function.BooleanSupplier;

/** 通用的图标开关按钮，复用渲染、悬停边框和延迟悬浮提示行为。 */
class IconNavigationButton extends TabWidget {
    private final int iconSize;
    private final ResourceLocation hoverBorder;
    private final BooleanSupplier state;
    private final ResourceLocation onIcon;
    private final ResourceLocation offIcon;
    private final String onKey;
    private final String offKey;
    private final Runnable onToggle;
    private final HoverDelay hoverDelay = new HoverDelay();

    IconNavigationButton(int x, int y, int size, ResourceLocation hoverBorder, TrulyScreen screen,
                         BooleanSupplier state, ResourceLocation onIcon, ResourceLocation offIcon,
                         String onKey, String offKey, Runnable onToggle) {
        super(x, y, size, size, screen, Component.translatable(state.getAsBoolean() ? onKey : offKey));
        this.iconSize = size;
        this.hoverBorder = hoverBorder;
        this.state = state;
        this.onIcon = onIcon;
        this.offIcon = offIcon;
        this.onKey = onKey;
        this.offKey = offKey;
        this.onToggle = onToggle;
    }

    @Override
    public void renderWidget(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int iconX = getX() + (width - iconSize) / 2;
        int iconY = getY() + (height - iconSize) / 2;
        blitIcon(graphics, state.getAsBoolean() ? onIcon : offIcon, iconX, iconY);
        if (isHovered()) blitIcon(graphics, hoverBorder, iconX, iconY);
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        onToggle.run();
        setMessage(Component.translatable(state.getAsBoolean() ? onKey : offKey));
    }

    @Override
    void renderTooltip(@NotNull GuiGraphics graphics, int mouseX, int mouseY) {
        if (hoverDelay.isReady(visible && isHovered() ? this : null)) {
            graphics.renderTooltip(screen.font(), getMessage(), mouseX, mouseY);
        }
    }

    private void blitIcon(GuiGraphics graphics, ResourceLocation texture, int x, int y) {
        graphics.blit(texture, x, y, iconSize, iconSize,
                0, 0, iconSize, iconSize, iconSize, iconSize);
    }
}

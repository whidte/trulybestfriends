package com.whidte.trulybestfriends.tab;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/** 群体/单项模式导航按钮对共用的渲染和延迟悬浮提示行为。 */
abstract class IconNavigationButton extends AbstractWidget {
    protected final TrulyScreen screen;
    /** 图标在按钮内绘制的边长，同时作为源贴图的边长（按 1:1 绘制，不缩放）。 */
    private final int iconSize;
    /** 悬停高亮边框贴图，尺寸必须与 iconSize 一致。 */
    private final ResourceLocation hoverBorder;
    private final HoverDelay hoverDelay = new HoverDelay();

    IconNavigationButton(int x, int y, int size, int iconSize, ResourceLocation hoverBorder,
                         TrulyScreen screen, Component label) {
        super(x, y, size, size, label);
        this.screen = screen;
        this.iconSize = iconSize;
        this.hoverBorder = hoverBorder;
    }

    @Override
    public void renderWidget(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int iconX = getX() + (width - iconSize) / 2;
        int iconY = getY() + (height - iconSize) / 2;
        blitIcon(graphics, currentIcon(), iconX, iconY);
        if (isHovered()) blitIcon(graphics, hoverBorder, iconX, iconY);
    }

    /** 当前应绘制的图标。 */
    protected abstract ResourceLocation currentIcon();

    void renderTooltip(@NotNull GuiGraphics graphics, int mouseX, int mouseY) {
        if (hoverDelay.isReady(visible && isHovered() ? this : null)) {
            graphics.renderTooltip(screen.font(), getMessage(), mouseX, mouseY);
        }
    }

    private void blitIcon(GuiGraphics graphics, ResourceLocation texture, int x, int y) {
        graphics.blit(texture, x, y, iconSize, iconSize,
                0, 0, iconSize, iconSize, iconSize, iconSize);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narration) {
        defaultButtonNarrationText(narration);
    }
}

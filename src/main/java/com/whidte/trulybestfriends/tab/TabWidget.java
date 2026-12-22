package com.whidte.trulybestfriends.tab;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

import static com.whidte.trulybestfriends.tab.TrulyConstants.WIDGET_BUTTON;

/** 宠物标签页自定义控件共用的轻量基类。 */
abstract class TabWidget extends AbstractWidget {
    protected final TrulyScreen screen;

    protected TabWidget(int x, int y, int width, int height, TrulyScreen screen, Component message) {
        super(x, y, width, height, message);
        this.screen = screen;
    }

    protected void blitWidgetFrame(GuiGraphics graphics, int frameV) {
        graphics.blit(WIDGET_BUTTON, getX(), getY(), 0, frameV, width, height, 256, 256);
    }

    protected boolean isPointInside(double mouseX, double mouseY) {
        return rectContains(mouseX, mouseY, getX(), getY(), width, height);
    }

    static boolean rectContains(double px, double py, int x, int y, int w, int h) {
        return px >= x && px < x + w && py >= y && py < y + h;
    }

    void renderTooltip(@NotNull GuiGraphics graphics, int mouseX, int mouseY) {
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narration) {
        defaultButtonNarrationText(narration);
    }
}

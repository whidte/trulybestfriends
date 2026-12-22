package com.whidte.trulybestfriends.tab;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.NotNull;

import java.util.List;

import static com.whidte.trulybestfriends.tab.TrulyConstants.WIDGETS_TEXTURE;

/** 全屏模式工具栏上的列表列数点击/滚轮切换按钮（* = 自动，最小 3，最大不超过窗口容量）。 */
final class GridColumnsButton extends TabWidget {
    private final HoverDelay hoverDelay = new HoverDelay();

    GridColumnsButton(int x, int y, int width, int height, TrulyScreen screen) {
        super(x, y, width, height, screen, Component.empty());
    }

    private int effectiveColumns() {
        int maxCols = screen.autoMaxColumns();
        int raw = PetDetailsSidebar.getFullscreenGridCols();
        if (raw <= 0 || maxCols < 3) {
            return 0;
        }
        return Mth.clamp(raw, 3, maxCols);
    }

    @Override
    protected void renderWidget(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        boolean hovered = isPointInside(mouseX, mouseY);
        int textureY = hovered ? 86 : 66;
        int middleWidth = width - 10;
        graphics.blit(WIDGETS_TEXTURE, getX(), getY(), 5, height, 0, textureY, 5, 20, 256, 256);
        RenderHelper.tileBlitH(graphics, WIDGETS_TEXTURE, getX() + 5, getY(),
                middleWidth, height, 5, textureY, 190, 20, 256, 256);
        graphics.blit(WIDGETS_TEXTURE, getX() + 5 + middleWidth, getY(),
                5, height, 195, textureY, 5, 20, 256, 256);

        int effective = effectiveColumns();
        String label = effective == 0 ? "*" : Integer.toString(effective);
        var font = screen.font();
        int textX = getX() + (width - font.width(label)) / 2;
        int textY = getY() + 2;
        graphics.drawString(font, label, textX, textY, hovered ? 0xFFFF55 : 0xFFFFFF, false);
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        int maxCols = screen.autoMaxColumns();
        if (maxCols < 3) {
            return;
        }
        int effective = effectiveColumns();
        int next = effective == 0 ? 3 : (effective < maxCols ? effective + 1 : 0);
        screen.applyGridColumnsChange(next);
    }

    boolean handleScroll(double mouseX, double mouseY, double verticalDelta) {
        if (!visible || !isPointInside(mouseX, mouseY)) {
            return false;
        }
        int maxCols = screen.autoMaxColumns();
        if (maxCols < 3) {
            return true;
        }
        int raw = PetDetailsSidebar.getFullscreenGridCols();
        int effective = effectiveColumns();
        int next;
        if (verticalDelta > 0) {
            next = effective == 0 ? 3 : Math.min(maxCols, effective + 1);
        } else if (verticalDelta < 0) {
            next = (effective == 0 || effective <= 3) ? 0 : effective - 1;
        } else {
            return true;
        }
        if (next != raw) {
            playDownSound(Minecraft.getInstance().getSoundManager());
            screen.applyGridColumnsChange(next);
        }
        return true;
    }

    @Override
    void renderTooltip(@NotNull GuiGraphics graphics, int mouseX, int mouseY) {
        if (hoverDelay.isReady(visible && isPointInside(mouseX, mouseY) ? this : null)) {
            graphics.renderComponentTooltip(screen.font(), List.of(
                    Component.translatable("trulybestfriends.grid.columns.tooltip"),
                    Component.translatable("trulybestfriends.grid.columns.scroll_hint")
                            .withStyle(ChatFormatting.GRAY)
            ), mouseX, mouseY);
        }
    }
}

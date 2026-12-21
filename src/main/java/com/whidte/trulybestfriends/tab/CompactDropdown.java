package com.whidte.trulybestfriends.tab;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

import static com.whidte.trulybestfriends.tab.TrulyConstants.WIDGETS_TEXTURE;

/** 通用的紧凑下拉选择器，支持可选的滚动条与超长标签跑马灯。 */
class CompactDropdown<T> extends TabWidget {
    private static final int OPTION_HEIGHT = 10;
    private static final int TEXT_INSET_X = 3;
    private static final int ARROW_RESERVED_WIDTH = 10;
    private static final int SCROLLBAR_WIDTH = 4;
    private static final long MARQUEE_PAUSE_MILLIS = 800L;
    private static final double MARQUEE_MILLIS_PER_PIXEL = 30.0;

    private final List<T> options;
    private final Component[] optionLabels;
    private final long[] optionPhases;
    private final int maxVisibleRows;
    private final boolean marquee;
    private final Consumer<T> selectionHandler;
    private T selected;
    private long selectedPhase;
    private boolean expanded;
    private boolean draggingScrollbar;
    private int scrollOffset;

    CompactDropdown(int x, int y, int width, int height, TrulyScreen screen,
                    List<T> options, T selected, int maxVisibleRows, boolean marquee,
                    Function<T, Component> labelProvider,
                    Consumer<T> selectionHandler) {
        super(x, y, width, height, screen, labelProvider.apply(selected));
        this.options = List.copyOf(options);
        this.maxVisibleRows = maxVisibleRows;
        this.marquee = marquee;
        this.selectionHandler = selectionHandler;
        this.optionLabels = new Component[this.options.size()];
        this.optionPhases = new long[this.options.size()];
        for (int i = 0; i < this.options.size(); i++) {
            Component label = labelProvider.apply(this.options.get(i));
            this.optionLabels[i] = label;
            this.optionPhases[i] = marquee ? marqueePhase(label) : 0L;
        }
        this.selected = selected;
        this.selectedPhase = marquee ? marqueePhase(getMessage()) : 0L;
    }

    void collapse() {
        expanded = false;
        draggingScrollbar = false;
    }

    @Override
    protected void renderWidget(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int textureY = isPointInside(mouseX, mouseY) ? 86 : 66;
        int middleWidth = width - 10;
        graphics.blit(WIDGETS_TEXTURE, getX(), getY(), 5, height, 0, textureY, 5, 20, 256, 256);
        RenderHelper.tileBlitH(graphics, WIDGETS_TEXTURE, getX() + 5, getY(),
                middleWidth, height, 5, textureY, 190, 20, 256, 256);
        graphics.blit(WIDGETS_TEXTURE, getX() + 5 + middleWidth, getY(),
                5, height, 195, textureY, 5, 20, 256, 256);
        renderLabel(graphics, getMessage(), selectedPhase, getX() + TEXT_INSET_X, getY() + 2,
                Math.max(0, width - TEXT_INSET_X - ARROW_RESERVED_WIDTH));
        renderArrow(graphics);
        if (expanded) renderOptions(graphics, mouseX, mouseY);
    }

    private void renderArrow(GuiGraphics graphics) {
        int centerX = getX() + width - 6;
        int startY = getY() + 4 + (expanded ? 2 : 0);
        int direction = expanded ? -1 : 1;
        for (int halfWidth = 2, row = 0; halfWidth >= 0; halfWidth--, row++) {
            int y = startY + row * direction;
            graphics.fill(centerX - halfWidth, y, centerX + halfWidth + 1, y + 1, 0xFFFFFFFF);
        }
    }

    private void renderOptions(GuiGraphics graphics, int mouseX, int mouseY) {
        int popupY = popupY();
        int popupHeight = popupHeight();
        graphics.fill(getX(), popupY, getX() + width, popupY + popupHeight, 0xF0101010);
        graphics.renderOutline(getX(), popupY, width, popupHeight, 0xFF808080);

        int rows = visibleRows();
        boolean scrollable = isScrollable();
        int textWidth = Math.max(0, width - (scrollable ? SCROLLBAR_WIDTH + 5 : 5));
        int optionRight = getX() + width - (scrollable ? SCROLLBAR_WIDTH + 1 : 1);
        for (int row = 0; row < rows; row++) {
            int optionIndex = scrollOffset + row;
            if (optionIndex >= options.size()) break;
            int rowY = popupY + 1 + row * OPTION_HEIGHT;
            if (Objects.equals(options.get(optionIndex), selected)) {
                graphics.fill(getX() + 1, rowY, getX() + width - 1, rowY + OPTION_HEIGHT, 0x60404040);
            }
            if (rectContains(mouseX, mouseY, getX() + 1, rowY, optionRight - getX() - 1, OPTION_HEIGHT)) {
                graphics.fill(getX() + 1, rowY, getX() + width - 1, rowY + OPTION_HEIGHT, 0x60FFFFFF);
            }
            renderLabel(graphics, optionLabels[optionIndex], optionPhases[optionIndex],
                    getX() + TEXT_INSET_X, rowY + 1, textWidth);
        }
        if (scrollable) renderScrollbar(graphics);
    }

    private void renderLabel(GuiGraphics graphics, Component label, long phase, int x, int y, int maxWidth) {
        int textWidth = screen.font().width(label);
        if (textWidth <= maxWidth) {
            graphics.drawString(screen.font(), label, x, y, 0xFFFFFF, false);
            return;
        }
        int offset = marquee ? marqueeOffset(textWidth, phase, maxWidth) : 0;
        RenderHelper.withScissor(graphics, x, y, x + maxWidth, y + screen.font().lineHeight,
                () -> graphics.drawString(screen.font(), label, x - offset, y, 0xFFFFFF, false));
    }

    private int marqueeOffset(int textWidth, long phase, int maxWidth) {
        int overflow = textWidth - maxWidth;
        if (overflow <= 0) return 0;
        long scrollMillis = Math.round(overflow * MARQUEE_MILLIS_PER_PIXEL);
        long halfCycle = MARQUEE_PAUSE_MILLIS + scrollMillis;
        long time = Math.floorMod(Util.getMillis() + phase, 2 * halfCycle);
        double offset;
        if (time < MARQUEE_PAUSE_MILLIS) {
            offset = 0.0;
        } else if (time < halfCycle) {
            offset = (time - MARQUEE_PAUSE_MILLIS) * overflow / (double) scrollMillis;
        } else if (time < halfCycle + MARQUEE_PAUSE_MILLIS) {
            offset = overflow;
        } else {
            offset = (2 * halfCycle - time) * overflow / (double) scrollMillis;
        }
        return (int) Math.round(offset);
    }

    private static long marqueePhase(Component label) {
        return Integer.toUnsignedLong(label.getString().hashCode()) % 500_000L;
    }

    private void renderScrollbar(GuiGraphics graphics) {
        int trackX = getX() + width - SCROLLBAR_WIDTH - 1;
        int trackY = popupY() + 1;
        int trackHeight = popupHeight() - 2;
        graphics.fill(trackX, trackY, trackX + SCROLLBAR_WIDTH, trackY + trackHeight, 0xFF202020);
        int thumbHeight = scrollbarThumbHeight(trackHeight);
        int maxScroll = maxScroll();
        int thumbY = trackY + (trackHeight - thumbHeight) * scrollOffset / maxScroll;
        graphics.fill(trackX, thumbY, trackX + SCROLLBAR_WIDTH, thumbY + thumbHeight, 0xFFA0A0A0);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!visible || !active || button != 0) return false;
        if (isPointInside(mouseX, mouseY)) {
            playDownSound(Minecraft.getInstance().getSoundManager());
            expanded = !expanded;
            if (expanded && isScrollable()) ensureSelectedVisible();
            return true;
        }
        if (!expanded || !isOverPopup(mouseX, mouseY)) {
            collapse();
            return false;
        }
        if (isScrollable() && mouseX >= getX() + width - SCROLLBAR_WIDTH - 1) {
            draggingScrollbar = true;
            setScrollFromMouse(mouseY);
            return true;
        }
        int row = (int) ((mouseY - popupY() - 1) / OPTION_HEIGHT);
        int optionIndex = scrollOffset + row;
        if (row >= 0 && optionIndex < options.size()) {
            playDownSound(Minecraft.getInstance().getSoundManager());
            selected = options.get(optionIndex);
            setMessage(optionLabels[optionIndex]);
            selectedPhase = optionPhases[optionIndex];
            collapse();
            selectionHandler.accept(selected);
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double verticalDelta) {
        if (!expanded || !isOverPopup(mouseX, mouseY) || !isScrollable()) return false;
        setScrollOffset(scrollOffset + (verticalDelta > 0 ? -1 : 1));
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (!draggingScrollbar || button != 0) return false;
        setScrollFromMouse(mouseY);
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (!draggingScrollbar || button != 0) return false;
        draggingScrollbar = false;
        return true;
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return visible && (isPointInside(mouseX, mouseY) || expanded && isOverPopup(mouseX, mouseY));
    }

    private void ensureSelectedVisible() {
        int selectedIndex = options.indexOf(selected);
        int visibleRows = visibleRows();
        if (selectedIndex < scrollOffset) scrollOffset = selectedIndex;
        if (selectedIndex >= scrollOffset + visibleRows) scrollOffset = selectedIndex - visibleRows + 1;
        setScrollOffset(scrollOffset);
    }

    private void setScrollFromMouse(double mouseY) {
        int trackY = popupY() + 1;
        int trackHeight = popupHeight() - 2;
        int thumbHeight = scrollbarThumbHeight(trackHeight);
        int travel = trackHeight - thumbHeight;
        if (travel <= 0) return;
        double ratio = (mouseY - trackY - thumbHeight / 2.0) / travel;
        setScrollOffset((int) Math.round(ratio * maxScroll()));
    }

    private int scrollbarThumbHeight(int trackHeight) {
        return Math.max(8, trackHeight * visibleRows() / options.size());
    }

    private void setScrollOffset(int value) {
        scrollOffset = Mth.clamp(value, 0, maxScroll());
    }

    private boolean isOverPopup(double mouseX, double mouseY) {
        return rectContains(mouseX, mouseY, getX(), popupY(), width, popupHeight());
    }

    private boolean isScrollable() {
        return options.size() > maxVisibleRows;
    }

    private int visibleRows() {
        return Math.min(options.size(), maxVisibleRows);
    }

    private int maxScroll() {
        return Math.max(0, options.size() - visibleRows());
    }

    private int popupY() {
        return getY() + height;
    }

    private int popupHeight() {
        return visibleRows() * OPTION_HEIGHT + 2;
    }
}

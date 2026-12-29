package com.whidte.trulybestfriends.tab;

import com.whidte.trulybestfriends.Config;
import com.whidte.trulybestfriends.api.client.PetAttributeRowContext;
import com.whidte.trulybestfriends.api.client.PetAttributeRowOverlay;
import com.whidte.trulybestfriends.api.client.TrulyBestFriendsClientApi;
import com.whidte.trulybestfriends.compat.L2AttributeTooltipCompat;
import com.whidte.trulybestfriends.compat.ModularGolemsCompat;
import com.whidte.trulybestfriends.compat.SableCompat;
import com.whidte.trulybestfriends.compat.XaeroWaypointCompat;
import com.whidte.trulybestfriends.network.BoundRecallGroup;
import com.whidte.trulybestfriends.network.PetEntitySnapshot;
import com.whidte.trulybestfriends.network.PetIOUtil;
import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PlayerRideableJumping;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import java.util.UUID;

import static com.whidte.trulybestfriends.tab.TrulyConstants.*;

/** 宠物详情面板：支持紧凑模式村民风格侧边栏与全屏模式左栏内嵌合并列表。 */
final class PetDetailsSidebar {
    private static final int ROW_HEIGHT = 14;
    private static final int TWO_LINE_ROW_HEIGHT = 24;
    private static final int ITEM_ROW_HEIGHT = 20;
    private static final int SECOND_LINE_OFFSET_Y = 13;
    private static final String STATE_FILE_NAME = "trulybestfriends-client.properties";
    private static final String STATE_KEY = "detailsSidebarOpen";
    private static final String FULLSCREEN_KEY = "fullscreenMode";
    private static final String FULLSCREEN_GRID_COLS_KEY = "fullscreenGridCols";

    private static boolean stateLoaded;
    private static boolean persistedOpen;
    private static boolean persistedFullscreen;
    private static int persistedGridCols;

    private int scrollPixels;
    private boolean draggingScrollbar;
    private UUID lastPetUuid;
    private int lastMaxScroll;

    // 统一的渲染区域几何状态（供滚动/点击/拖拽复用）
    private int lastAreaX;
    private int lastAreaY;
    private int lastAreaW = DETAILS_SIDEBAR_WIDTH;
    private int lastAreaH = COMPACT_HEIGHT;
    private int lastContentX;
    private int lastContentY;
    private int lastContentW = DETAILS_SIDEBAR_CONTENT_W;
    private int lastContentH = DETAILS_SIDEBAR_CONTENT_H;
    private int lastBarX;
    private int lastBarY;
    private int lastBarH = DETAILS_SIDEBAR_SCROLLBAR_H;

    private @Nullable List<Component> hoveredTooltip;
    private UUID cachedLayoutUuid;
    private CompoundTag cachedLayoutNbt;
    private LivingEntity cachedLayoutPreview;
    private boolean cachedLayoutShowAttr;
    private boolean cachedLayoutEmbedded;
    private int cachedLayoutMaxTextW = -1;
    private boolean cachedLayoutOnShoulder;
    private @Nullable String cachedLayoutWarningKey;
    private boolean cachedLayoutCreative;
    private boolean cachedLayoutXaero;
    private int cachedLayoutNbtRevision = -1;
    private int cachedLayoutRevision;
    private List<LaidOutRow> cachedLaidOut = List.of();
    private int cachedTotalHeight;
    private int cachedTooltipRow = -1;
    private boolean cachedTooltipShift;
    private int cachedTooltipLayoutRevision = -1;

    boolean isOpen() {
        ensureLoaded();
        return persistedOpen;
    }

    void toggle() {
        ensureLoaded();
        persistedOpen = !persistedOpen;
        if (!persistedOpen) {
            draggingScrollbar = false;
            hoveredTooltip = null;
            cachedTooltipRow = -1;
        }
        saveState();
    }

    static boolean isFullscreen() {
        ensureLoaded();
        return persistedFullscreen;
    }

    static void setFullscreen(boolean fullscreen) {
        ensureLoaded();
        if (persistedFullscreen == fullscreen) return;
        persistedFullscreen = fullscreen;
        saveState();
    }

    static int getFullscreenGridCols() {
        ensureLoaded();
        return persistedGridCols;
    }

    static void setFullscreenGridCols(int cols) {
        ensureLoaded();
        int normalized = cols <= 0 ? 0 : Math.max(3, cols);
        if (persistedGridCols == normalized) return;
        persistedGridCols = normalized;
        saveState();
    }

    void resetHover() {
        hoveredTooltip = null;
        cachedTooltipRow = -1;
    }

    @Nullable
    private static Path stateFile() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.gameDirectory != null
                ? mc.gameDirectory.toPath().resolve("config").resolve(STATE_FILE_NAME)
                : null;
    }

    private static Properties loadProps(Path file) {
        Properties props = new Properties();
        if (Files.isRegularFile(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                props.load(in);
            } catch (IOException e) {
                trulybestfriends.LOGGER.warn("Failed to read client sidebar state: {}", e.toString());
            }
        }
        return props;
    }

    private static void ensureLoaded() {
        if (stateLoaded) return;
        stateLoaded = true;
        Path file = stateFile();
        if (file == null) return;
        Properties props = loadProps(file);
        persistedOpen = Boolean.parseBoolean(props.getProperty(STATE_KEY, "false"));
        persistedFullscreen = Boolean.parseBoolean(props.getProperty(FULLSCREEN_KEY, "false"));
        persistedGridCols = parseNonNegativeInt(props.getProperty(FULLSCREEN_GRID_COLS_KEY, "0"));
        if (persistedGridCols > 0 && persistedGridCols < 3) persistedGridCols = 3;
    }

    private static int parseNonNegativeInt(String raw) {
        try {
            return Math.max(0, Integer.parseInt(raw.trim()));
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static void saveState() {
        Path file = stateFile();
        if (file == null) return;
        Properties props = loadProps(file);
        props.setProperty(STATE_KEY, Boolean.toString(persistedOpen));
        props.setProperty(FULLSCREEN_KEY, Boolean.toString(persistedFullscreen));
        props.setProperty(FULLSCREEN_GRID_COLS_KEY, Integer.toString(persistedGridCols));
        try {
            Path parent = file.getParent();
            if (parent != null) Files.createDirectories(parent);
            try (OutputStream out = Files.newOutputStream(file)) {
                props.store(out, "Truly Best Friends client preferences");
            }
        } catch (IOException e) {
            trulybestfriends.LOGGER.warn("Failed to save client sidebar state: {}", e.toString());
        }
    }

    /** 紧凑模式：村民 276 风格的左侧滑出详情栏（100×166）。 */
    void render(GuiGraphics g, Font font, Minecraft mc, int panelLeft, int panelTop, int panelHeight,
            int mouseX, int mouseY, @Nullable UUID petUuid, @Nullable CompoundTag nbt,
            @Nullable LivingEntity previewEntity, int nbtRevision) {
        int sidebarX = panelLeft - DETAILS_SIDEBAR_WIDTH;
        g.blit(VILLAGER_TEXTURE, sidebarX, panelTop,
                DETAILS_SIDEBAR_BG_WIDTH, panelHeight,
                0.0F, 0.0F, DETAILS_SIDEBAR_BG_WIDTH, panelHeight, 512, 256);

        // 左上角预留给 10×10 全屏按钮，标题在右侧剩余宽度内居中。
        Component title = Component.translatable("trulybestfriends.sidebar.title");
        int titleAreaLeft = sidebarX + 16;
        int titleAreaRight = sidebarX + DETAILS_SIDEBAR_CONTENT_X + DETAILS_SIDEBAR_CONTENT_W;
        int titleX = titleAreaLeft + Math.max(0, (titleAreaRight - titleAreaLeft - font.width(title)) / 2);
        RenderHelper.drawString(g, font, title, titleX, panelTop + 6, 0x404040);

        int contentX = sidebarX + DETAILS_SIDEBAR_CONTENT_X;
        int contentY = panelTop + DETAILS_SIDEBAR_CONTENT_Y;
        int barX = sidebarX + DETAILS_SIDEBAR_SCROLLBAR_X;
        int barY = panelTop + DETAILS_SIDEBAR_SCROLLBAR_Y;

        storeGeometry(sidebarX, panelTop, DETAILS_SIDEBAR_WIDTH, panelHeight,
                contentX, contentY, DETAILS_SIDEBAR_CONTENT_W, DETAILS_SIDEBAR_CONTENT_H,
                barX, barY, DETAILS_SIDEBAR_SCROLLBAR_H);

        renderRows(g, font, mc, null, false, mouseX, mouseY, petUuid, nbt, previewEntity, nbtRevision,
                contentX + 1, contentY, contentX + DETAILS_SIDEBAR_CONTENT_W - 1,
                contentY + DETAILS_SIDEBAR_CONTENT_H, barX, barY, DETAILS_SIDEBAR_SCROLLBAR_H);
    }

    /** 全屏模式：内嵌于左栏底部的九宫格可滚动合并详情列表（去除重复字段，保留全部交互）。 */
    void renderEmbedded(GuiGraphics g, Font font, Minecraft mc, TrulyScreen screen,
            int boxX, int boxY, int boxW, int boxH,
            int mouseX, int mouseY, @Nullable UUID petUuid, @Nullable CompoundTag nbt,
            @Nullable LivingEntity previewEntity) {
        g.blitSprite(INSET_BG_SPRITE, boxX, boxY, boxW, boxH);

        int barX = boxX + boxW - 2 - SCROLLBAR_WIDTH;
        int barY = boxY + 2;
        int barH = Math.max(SCROLLBAR_THUMB_HEIGHT, boxH - 4);
        g.fill(barX, barY, barX + SCROLLBAR_WIDTH, barY + barH, 0xFF8B8B8B);

        int contentX = boxX + 2;
        int contentY = boxY + 2;
        int contentW = Math.max(16, barX - contentX - 2);
        int contentH = Math.max(16, boxH - 4);

        storeGeometry(boxX, boxY, boxW, boxH, contentX, contentY, contentW, contentH, barX, barY, barH);

        int nbtRevision = screen != null ? screen.nbtCacheRevision() : 0;
        renderRows(g, font, mc, screen, true, mouseX, mouseY, petUuid, nbt, previewEntity, nbtRevision,
                contentX, contentY, contentX + contentW, contentY + contentH, barX, barY, barH);
    }

    private void storeGeometry(int areaX, int areaY, int areaW, int areaH,
            int contentX, int contentY, int contentW, int contentH,
            int barX, int barY, int barH) {
        this.lastAreaX = areaX;
        this.lastAreaY = areaY;
        this.lastAreaW = areaW;
        this.lastAreaH = areaH;
        this.lastContentX = contentX;
        this.lastContentY = contentY;
        this.lastContentW = contentW;
        this.lastContentH = contentH;
        this.lastBarX = barX;
        this.lastBarY = barY;
        this.lastBarH = barH;
    }

    private void renderRows(GuiGraphics g, Font font, Minecraft mc, @Nullable TrulyScreen screen,
            boolean embedded, int mouseX, int mouseY,
            @Nullable UUID petUuid, @Nullable CompoundTag nbt, @Nullable LivingEntity previewEntity,
            int nbtRevision,
            int clipLeft, int clipTop, int clipRight, int clipBottom,
            int barX, int barY, int barH) {
        if (!Objects.equals(lastPetUuid, petUuid)) {
            lastPetUuid = petUuid;
            scrollPixels = 0;
            draggingScrollbar = false;
        }

        int clipW = Math.max(1, clipRight - clipLeft);
        int clipH = Math.max(1, clipBottom - clipTop);
        int textX = clipLeft + 2;
        int maxTextW = Math.max(12, clipW - 4);
        boolean showAttrBreakdown = L2AttributeTooltipCompat.isLoaded();

        boolean onShoulder = embedded && screen != null && petUuid != null && screen.isPetOnShoulder(petUuid);
        String warningKey = null;
        if (embedded && screen != null && screen.warningText != null
                && System.currentTimeMillis() < screen.warningUntil
                && petUuid != null && petUuid.equals(screen.warningUuid)) {
            warningKey = screen.warningText.getString();
        }
        boolean isCreative = embedded && mc.player != null && mc.player.isCreative();
        String dimForXaero = nbt != null && nbt.contains("Dimension") ? nbt.getString("Dimension") : "";
        boolean xaeroReady = embedded && screen != null && !isCreative && !dimForXaero.isEmpty()
                && XaeroWaypointCompat.isAvailable() && screen.hasXaeroWorldCached(dimForXaero);

        if (!Objects.equals(cachedLayoutUuid, petUuid)
                || cachedLayoutNbt != nbt
                || cachedLayoutPreview != previewEntity
                || cachedLayoutShowAttr != showAttrBreakdown
                || cachedLayoutEmbedded != embedded
                || cachedLayoutMaxTextW != maxTextW
                || cachedLayoutOnShoulder != onShoulder
                || !Objects.equals(cachedLayoutWarningKey, warningKey)
                || cachedLayoutCreative != isCreative
                || cachedLayoutXaero != xaeroReady
                || cachedLayoutNbtRevision != nbtRevision) {
            List<StatRow> rows = nbt != null
                    ? (embedded
                            ? collectMergedRows(mc, screen, nbt, previewEntity, showAttrBreakdown,
                                    onShoulder, isCreative, xaeroReady)
                            : collectRows(mc, nbt, previewEntity, showAttrBreakdown))
                    : List.of();
            List<LaidOutRow> laidOut = new ArrayList<>(rows.size());
            int totalH = 0;
            for (StatRow row : rows) {
                if (row.reviveItem() != null) {
                    laidOut.add(new LaidOutRow(row, false, ITEM_ROW_HEIGHT,
                            row.label(), row.label(), row.value(), 0, 0, 0));
                    totalH += ITEM_ROW_HEIGHT;
                    continue;
                }
                Component labelLine;
                Component valueLine;
                Component singleLine;
                if (row.standalone()) {
                    labelLine = row.value();
                    valueLine = Component.empty();
                    singleLine = row.value();
                } else {
                    labelLine = row.label().copy().withStyle(ChatFormatting.GRAY);
                    valueLine = row.value();
                    singleLine = Component.empty()
                            .append(labelLine)
                            .append(Component.literal(": ").withStyle(ChatFormatting.GRAY))
                            .append(valueLine);
                }
                int singleW = font.width(singleLine);
                boolean twoLine = !row.standalone() && singleW > maxTextW;
                int labelW = twoLine ? font.width(labelLine) : 0;
                int valueW = twoLine ? font.width(valueLine) : 0;
                int h = twoLine ? TWO_LINE_ROW_HEIGHT : ROW_HEIGHT;
                laidOut.add(new LaidOutRow(row, twoLine, h, singleLine, labelLine, valueLine, singleW, labelW, valueW));
                totalH += h;
            }
            cachedLayoutUuid = petUuid;
            cachedLayoutNbt = nbt;
            cachedLayoutPreview = previewEntity;
            cachedLayoutShowAttr = showAttrBreakdown;
            cachedLayoutEmbedded = embedded;
            cachedLayoutMaxTextW = maxTextW;
            cachedLayoutOnShoulder = onShoulder;
            cachedLayoutWarningKey = warningKey;
            cachedLayoutCreative = isCreative;
            cachedLayoutXaero = xaeroReady;
            cachedLayoutNbtRevision = nbtRevision;
            cachedLaidOut = laidOut;
            cachedTotalHeight = totalH;
            cachedLayoutRevision++;
            cachedTooltipRow = -1;
        }

        List<LaidOutRow> laidOut = cachedLaidOut;
        lastMaxScroll = Math.max(0, cachedTotalHeight - clipH);
        scrollPixels = Mth.clamp(scrollPixels, 0, lastMaxScroll);

        boolean inContentArea = !draggingScrollbar
                && mouseX >= clipLeft && mouseX < clipRight
                && mouseY >= clipTop && mouseY < clipBottom;
        int newHoverAttrRow = -1;
        List<Component> dynamicTooltip = null;

        g.enableScissor(clipLeft, clipTop, clipRight, clipBottom);
        try {
            int curY = clipTop - scrollPixels;
            for (int i = 0; i < laidOut.size(); i++) {
                LaidOutRow item = laidOut.get(i);
                int rowY = curY;
                int rowH = item.height();
                curY += rowH;
                if (rowY + rowH <= clipTop || rowY >= clipBottom) continue;

                StatRow row = item.row();
                boolean rowBandHovered = inContentArea && mouseY >= rowY && mouseY < rowY + rowH - 1;

                if (row.reviveItem() != null) {
                    g.fill(clipLeft, rowY, clipRight, rowY + rowH - 1,
                            (i & 1) == 0 ? 0x30000000 : 0x18000000);
                    Component label = row.label().copy().append(": ").withStyle(ChatFormatting.GRAY);
                    int rx = textX;
                    g.drawString(font, label, rx, rowY + 6, 0xFFFFFF, true);
                    rx += font.width(label) + 1;
                    ItemStack icon = new ItemStack(row.reviveItem(), 1);
                    RenderHelper.ReviveCostStatus status = RenderHelper.checkReviveCostStatus(
                            mc.player, nbt, row.reviveItem(), row.reviveCount());
                    int slotY = rowY + 1;
                    RenderHelper.renderCostSlot(g, font, icon, row.reviveCount(), rx, slotY, status.enough());
                    if (inContentArea && mouseX >= rx && mouseX < rx + RenderHelper.COST_SLOT_SIZE
                            && mouseY >= slotY && mouseY < slotY + RenderHelper.COST_SLOT_SIZE) {
                        dynamicTooltip = RenderHelper.buildCostSlotTooltip(
                                icon, status.owned(), row.reviveCount(), status.enough());
                    }
                    continue;
                }

                int scroll1 = 0;
                int scroll2 = 0;
                boolean textHovered;
                if (!item.twoLine()) {
                    scroll1 = item.singleWidth() > maxTextW
                            ? RenderHelper.scrollingOffset(item.singleWidth() - maxTextW + 12) : 0;
                    textHovered = rowBandHovered
                            && isOverTextX(mouseX, textX - scroll1, item.singleWidth(), clipLeft, clipRight);
                } else {
                    scroll1 = scrollOffsetFor(item.labelWidth(), maxTextW);
                    scroll2 = scrollOffsetFor(item.valueWidth(), maxTextW);
                    int splitY = rowY + SECOND_LINE_OFFSET_Y - 1;
                    boolean line1Hovered = mouseY >= rowY && mouseY < splitY
                            && isOverTextX(mouseX, textX - scroll1, item.labelWidth(), clipLeft, clipRight);
                    boolean line2Hovered = mouseY >= splitY && mouseY < rowY + rowH - 1
                            && isOverTextX(mouseX, textX - scroll2, item.valueWidth(), clipLeft, clipRight);
                    textHovered = rowBandHovered && (line1Hovered || line2Hovered);
                }

                boolean isAttrHover = showAttrBreakdown
                        && row.attrDescriptionId() != null
                        && row.breakdown() != null
                        && textHovered;
                boolean isActionHover = row.action() != null && rowBandHovered;
                boolean isBoundHover = row.boundTooltip() && rowBandHovered;
                boolean hovered = isAttrHover || isActionHover || isBoundHover;

                PetAttributeRowContext overlayCtx = null;
                int reservedRight = 0;
                List<PetAttributeRowOverlay> overlays = TrulyBestFriendsClientApi.getAttributeRowOverlays();
                if (!overlays.isEmpty() && row.attributeId() != null && petUuid != null && nbt != null) {
                    overlayCtx = new PetAttributeRowContext(
                            row.attributeId(), petUuid, nbt, previewEntity, font,
                            clipLeft, rowY, clipW, rowH - 1, rowBandHovered, embedded);
                    for (PetAttributeRowOverlay overlay : overlays) {
                        reservedRight = Math.max(reservedRight, overlay.reservedRightWidth(overlayCtx));
                    }
                }

                g.fill(clipLeft, rowY, clipRight, rowY + rowH - 1,
                        hovered ? 0x50000000 : ((i & 1) == 0 ? 0x30000000 : 0x18000000));

                if (isAttrHover) {
                    newHoverAttrRow = i;
                } else if (isActionHover && row.hoverTooltip() != null) {
                    dynamicTooltip = List.of(row.hoverTooltip());
                } else if (isBoundHover && screen != null && nbt != null) {
                    List<Component> names = screen.getBoundGroupDisplayNames(BoundRecallGroup.getGroupId(nbt));
                    if (!names.isEmpty()) dynamicTooltip = names;
                }

                int textColor = isActionHover ? 0xFFAA00 : row.color();
                if (reservedRight > 0) {
                    g.enableScissor(clipLeft, rowY, Math.max(clipLeft, clipRight - reservedRight), rowY + rowH);
                }
                if (!item.twoLine()) {
                    g.drawString(font, item.singleLine(), textX - scroll1, rowY + 3, textColor, true);
                } else {
                    g.drawString(font, item.labelLine(), textX - scroll1, rowY + 3, 0xFFFFFF, true);
                    g.drawString(font, item.valueLine(), textX - scroll2, rowY + SECOND_LINE_OFFSET_Y, textColor, true);
                }
                if (reservedRight > 0) {
                    g.disableScissor();
                }

                if (overlayCtx != null) {
                    for (PetAttributeRowOverlay overlay : overlays) {
                        overlay.renderOverlay(overlayCtx, g, mouseX, mouseY);
                        List<Component> overlayTip = overlay.getTooltip(overlayCtx, mouseX, mouseY);
                        if (overlayTip != null && !overlayTip.isEmpty()) {
                            dynamicTooltip = overlayTip;
                        }
                    }
                }
            }
        } finally {
            g.disableScissor();
        }

        if (dynamicTooltip != null) {
            hoveredTooltip = dynamicTooltip;
            cachedTooltipRow = -1;
        } else if (newHoverAttrRow < 0) {
            hoveredTooltip = null;
            cachedTooltipRow = -1;
        } else {
            boolean shiftDown = Screen.hasShiftDown();
            if (newHoverAttrRow != cachedTooltipRow
                    || shiftDown != cachedTooltipShift
                    || cachedLayoutRevision != cachedTooltipLayoutRevision) {
                StatRow row = laidOut.get(newHoverAttrRow).row();
                hoveredTooltip = L2AttributeTooltipCompat.buildTooltip(
                        row.attrDescriptionId(), row.breakdown(), shiftDown);
                cachedTooltipRow = newHoverAttrRow;
                cachedTooltipShift = shiftDown;
                cachedTooltipLayoutRevision = cachedLayoutRevision;
            }
        }

        RenderHelper.renderVillagerScrollbar(g, barX, barY, barH, scrollPixels, lastMaxScroll);
    }

    private static int scrollOffsetFor(int textW, int maxTextW) {
        return textW > maxTextW ? RenderHelper.scrollingOffset(textW - maxTextW + 12) : 0;
    }

    private static boolean isOverTextX(int mouseX, int drawX, int textW, int clipLeft, int clipRight) {
        int visLeft = Math.max(clipLeft, drawX);
        int visRight = Math.min(clipRight, drawX + textW);
        return mouseX >= visLeft && mouseX < visRight;
    }

    void renderTooltip(GuiGraphics g, Font font, int mouseX, int mouseY) {
        if (hoveredTooltip != null && !hoveredTooltip.isEmpty()) {
            g.renderComponentTooltip(font, hoveredTooltip, mouseX, mouseY);
        }
    }

    boolean mouseScrolled(double mx, double my, double verticalDelta) {
        if (mx < lastAreaX || mx >= lastAreaX + lastAreaW || my < lastAreaY || my >= lastAreaY + lastAreaH)
            return false;
        if (lastMaxScroll <= 0)
            return true;
        scrollPixels = Mth.clamp(scrollPixels - (verticalDelta > 0 ? ROW_HEIGHT : -ROW_HEIGHT), 0, lastMaxScroll);
        return true;
    }

    boolean mouseClicked(double mx, double my, int button) {
        if (button != 0)
            return false;
        if (lastMaxScroll > 0
                && mx >= lastBarX && mx < lastBarX + SCROLLBAR_WIDTH
                && my >= lastBarY && my < lastBarY + lastBarH) {
            int thumbY = RenderHelper.villagerThumbY(lastBarY, lastBarH, scrollPixels, lastMaxScroll);
            if (my >= thumbY && my < thumbY + SCROLLBAR_THUMB_HEIGHT) {
                draggingScrollbar = true;
                return true;
            }
            scrollPixels = Mth.clamp(
                    scrollPixels + (my < thumbY ? -lastContentH : lastContentH),
                    0, lastMaxScroll);
            return true;
        }
        // 属性行覆盖层点击（紧凑与全屏模式通用）与内嵌交互行点击
        if (mx >= lastContentX && mx < lastContentX + lastContentW
                && my >= lastContentY && my < lastContentY + lastContentH) {
            List<PetAttributeRowOverlay> overlays = TrulyBestFriendsClientApi.getAttributeRowOverlays();
            Font font = Minecraft.getInstance().font;
            int curY = lastContentY - scrollPixels;
            for (LaidOutRow item : cachedLaidOut) {
                int rowY = curY;
                int rowH = item.height();
                curY += rowH;
                if (my >= rowY && my < rowY + rowH - 1) {
                    StatRow row = item.row();
                    if (!overlays.isEmpty() && row.attributeId() != null && cachedLayoutUuid != null && cachedLayoutNbt != null) {
                        PetAttributeRowContext overlayCtx = new PetAttributeRowContext(
                                row.attributeId(), cachedLayoutUuid, cachedLayoutNbt, cachedLayoutPreview,
                                font, lastContentX, rowY, lastContentW, rowH - 1, true, cachedLayoutEmbedded);
                        for (PetAttributeRowOverlay overlay : overlays) {
                            if (overlay.mouseClicked(overlayCtx, mx, my, button)) {
                                return true;
                            }
                        }
                    }
                    if (cachedLayoutEmbedded) {
                        Runnable action = row.action();
                        if (action != null) {
                            action.run();
                            return true;
                        }
                    }
                    break;
                }
            }
        }
        return false;
    }

    boolean mouseDragged(double my) {
        if (!draggingScrollbar || lastMaxScroll <= 0)
            return false;
        float progress = RenderHelper.villagerDragProgress(my, lastBarY, lastBarH);
        scrollPixels = Math.round(progress * lastMaxScroll);
        return true;
    }

    boolean mouseReleased(int button) {
        if (button == 0 && draggingScrollbar) {
            draggingScrollbar = false;
            return true;
        }
        return false;
    }

    private static List<StatRow> collectRows(Minecraft mc, CompoundTag nbt, @Nullable LivingEntity preview,
            boolean includeBreakdowns) {
        List<StatRow> rows = new ArrayList<>();
        rows.add(row("name", PetDataLoader.displayName(mc, nbt)));
        if (PetDataLoader.customName(mc, nbt) != null) {
            rows.add(row("species", PetDataLoader.speciesName(nbt)));
        }

        boolean hiddenPos = nbt.getBoolean("Recalled") || ModularGolemsCompat.isItemForm(nbt);
        if (!hiddenPos) {
            rows.add(row("dimension", dimensionDisplayName(nbt.getString("Dimension"))));
            if (nbt.contains("Pos", Tag.TAG_LIST)) {
                ListTag pos = nbt.getList("Pos", Tag.TAG_DOUBLE);
                if (pos.size() >= 3) {
                    rows.add(literalRow("pos_x", Integer.toString((int) Math.round(pos.getDouble(0)))));
                    rows.add(literalRow("pos_y", Integer.toString((int) Math.round(pos.getDouble(1)))));
                    rows.add(literalRow("pos_z", Integer.toString((int) Math.round(pos.getDouble(2)))));
                }
            }
        }

        appendAttributeRows(rows, nbt, preview, includeBreakdowns);
        return rows;
    }

    private static List<StatRow> collectMergedRows(Minecraft mc, @Nullable TrulyScreen screen,
            CompoundTag nbt, @Nullable LivingEntity preview, boolean includeBreakdowns,
            boolean onShoulder, boolean isCreative, boolean xaeroReady) {
        List<StatRow> rows = new ArrayList<>();
        rows.add(row("name", PetDataLoader.displayName(mc, nbt)));
        if (PetDataLoader.customName(mc, nbt) != null) {
            rows.add(row("species", PetDataLoader.speciesName(nbt)));
        }

        boolean dead = isDeadNbt(nbt);
        boolean isItemForm = ModularGolemsCompat.isItemForm(nbt);
        boolean isRecalled = nbt.getBoolean("Recalled");
        boolean isRecycledInSpace = ModularGolemsCompat.isRecycleRevivable(nbt) && !isItemForm;
        boolean isBoundRecalled = isRecalled && !isItemForm && BoundRecallGroup.isBoundRecalled(nbt);
        boolean canConvertToItem = (isRecalled || isRecycledInSpace) && !isItemForm
                && ModularGolemsCompat.isLoaded() && ModularGolemsCompat.isGolemSnapshot(nbt);
        boolean hiddenPos = isItemForm || isRecalled || isRecycledInSpace;

        if (dead) {
            if (Config.isNoReviveEntity(nbt.getString("EntityType"))) {
                rows.add(row("status", Component.translatable("trulybestfriends.revive.not_revivable")
                        .withStyle(ChatFormatting.RED)));
            } else {
                rows.add(row("status", Component.translatable("trulybestfriends.action.dead")
                        .withStyle(ChatFormatting.RED)));
                var cost = Config.resolveReviveCost(nbt);
                if (!cost.isFree()) {
                    Item item = resolveReviveItem(cost);
                    if (item != null) {
                        rows.add(new StatRow(
                                Component.translatable("trulybestfriends.sidebar.revive_cost"),
                                Component.empty(),
                                null, null, null, 0xFFFFFF, false, item, cost.count(), false, null, null));
                    }
                }
            }
        } else if (onShoulder) {
            rows.add(row("status", Component.translatable("trulybestfriends.shoulder.on_shoulder")
                    .withStyle(ChatFormatting.GREEN)));
        } else if (hiddenPos) {
            String statusKey = isItemForm
                    ? "trulybestfriends.coords.recalled_as_item"
                    : (isBoundRecalled ? "trulybestfriends.coords.bound_recalled" : "trulybestfriends.coords.recalled");
            rows.add(new StatRow(
                    Component.translatable("trulybestfriends.sidebar.status"),
                    Component.translatable(statusKey).withStyle(ChatFormatting.LIGHT_PURPLE),
                    null, null, null, 0xFFFFFF, false, null, 0, isBoundRecalled, null, null));
            if (screen != null && screen.warningText != null
                    && System.currentTimeMillis() < screen.warningUntil
                    && screen.getSelectedUuid() != null
                    && screen.getSelectedUuid().equals(screen.warningUuid)) {
                rows.add(standaloneRow(screen.warningText.copy().withStyle(ChatFormatting.YELLOW), null, null));
            }
            if (isBoundRecalled && screen != null) {
                rows.add(standaloneRow(
                        Component.translatable("trulybestfriends.coords.unbind_bound_recalled")
                                .withStyle(ChatFormatting.GOLD),
                        screen::unbindSelectedBoundPet, null));
            }
            if (canConvertToItem && screen != null) {
                rows.add(standaloneRow(
                        Component.translatable("trulybestfriends.coords.convert_golem_to_item")
                                .withStyle(ChatFormatting.GOLD),
                        screen::convertSelectedGolemToItem, null));
            }
        } else {
            rows.add(row("status", Component.translatable("trulybestfriends.sidebar.status.alive")
                    .withStyle(ChatFormatting.GREEN)));
            if (screen != null && screen.warningText != null
                    && System.currentTimeMillis() < screen.warningUntil
                    && screen.getSelectedUuid() != null
                    && screen.getSelectedUuid().equals(screen.warningUuid)) {
                rows.add(standaloneRow(screen.warningText.copy().withStyle(ChatFormatting.RED), null, null));
            }
            String dimKey = nbt.contains("Dimension") ? nbt.getString("Dimension") : "";
            rows.add(row("dimension", dimensionDisplayName(dimKey)));
            if (nbt.contains("Pos", Tag.TAG_LIST)) {
                ListTag pos = nbt.getList("Pos", Tag.TAG_DOUBLE);
                if (pos.size() >= 3) {
                    int px = (int) Math.round(pos.getDouble(0));
                    int py = (int) Math.round(pos.getDouble(1));
                    int pz = (int) Math.round(pos.getDouble(2));
                    UUID subLevelId = SableCompat.readSubLevelId(nbt);
                    Runnable coordAction = null;
                    Component coordTooltip = null;
                    if (screen != null && !dimKey.isEmpty()) {
                        if (isCreative) {
                            coordAction = () -> screen.teleportToSelectedPet(dimKey, px, py, pz, subLevelId);
                            coordTooltip = Component.translatable("trulybestfriends.teleport.hint");
                        } else if (xaeroReady) {
                            coordAction = () -> screen.createPetWaypointFor(dimKey, px, py, pz, subLevelId);
                            coordTooltip = Component.translatable("trulybestfriends.waypoint.hint");
                        }
                    }
                    rows.add(new StatRow(
                            Component.translatable("trulybestfriends.sidebar.coords"),
                            Component.literal(px + " " + py + " " + pz)
                                    .withStyle(coordAction != null ? ChatFormatting.YELLOW : ChatFormatting.WHITE),
                            null, null, null, 0xFFFFFF, false, null, 0, false, coordAction, coordTooltip));
                }
            }
        }

        appendAttributeRows(rows, nbt, preview, includeBreakdowns);
        return rows;
    }

    private static void appendAttributeRows(List<StatRow> rows, CompoundTag nbt, @Nullable LivingEntity preview,
            boolean includeBreakdowns) {
        double currentHp = nbt.contains("Health")
                ? PetIOUtil.healthFrom(nbt)
                : (preview != null ? Math.max(0.0, preview.getHealth()) : 0.0);
        Double maxAttr = resolveOptionalAttr(nbt, preview, "max_health", Attributes.MAX_HEALTH, "generic.max_health");
        double maxHp = maxAttr != null && maxAttr > 0.0 ? maxAttr : PetIOUtil.maxHealthFrom(nbt);
        L2AttributeTooltipCompat.AttributeBreakdown healthBreakdown = includeBreakdowns
                ? L2AttributeTooltipCompat.resolve(nbt, preview, "max_health", Attributes.MAX_HEALTH, maxHp,
                        "generic.max_health")
                : null;
        rows.add(attrRow(Attributes.MAX_HEALTH.value().getDescriptionId(),
                net.minecraft.resources.ResourceLocation.withDefaultNamespace("generic.max_health"),
                Component.literal(formatStat(currentHp) + " / " + formatStat(maxHp)),
                healthBreakdown));

        if (currentHp > 0.0) {
            double absorption = nbt.contains("AbsorptionAmount", Tag.TAG_ANY_NUMERIC)
                    ? PetIOUtil.absorptionFrom(nbt)
                    : (preview != null ? Math.max(0.0, preview.getAbsorptionAmount()) : 0.0);
            String formattedAbsorption = formatStat(absorption);
            if (!"0".equals(formattedAbsorption)) {
                rows.add(new StatRow(
                        Component.translatable(MobEffects.ABSORPTION.value().getDescriptionId()),
                        Component.literal(formattedAbsorption).withStyle(ChatFormatting.YELLOW),
                        null, null, null, 0xFFFFFF, false, null, 0, false, null, null));
            }
        }

        addNonZeroStat(rows, includeBreakdowns, nbt, preview, "armor", Attributes.ARMOR, "generic.armor");
        addNonZeroStat(rows, includeBreakdowns, nbt, preview, "armor_toughness", Attributes.ARMOR_TOUGHNESS,
                "generic.armor_toughness");
        addNonZeroStat(rows, includeBreakdowns, nbt, preview, "movement_speed", Attributes.MOVEMENT_SPEED,
                "generic.movement_speed");
        addNonZeroStat(rows, includeBreakdowns, nbt, preview, "flying_speed", Attributes.FLYING_SPEED,
                "generic.flying_speed");
        addNonZeroStat(rows, includeBreakdowns, nbt, preview, "attack_damage", Attributes.ATTACK_DAMAGE,
                "generic.attack_damage");
        addNonZeroStat(rows, includeBreakdowns, nbt, preview, "jump_strength", Attributes.JUMP_STRENGTH,
                resolveJumpStrength(nbt, preview), "generic.jump_strength", "horse.jump_strength");
    }

    private static void addNonZeroStat(List<StatRow> rows, boolean includeBreakdowns,
            CompoundTag nbt, @Nullable LivingEntity preview,
            String key, Holder<Attribute> attr, String... nbtNames) {
        addNonZeroStat(rows, includeBreakdowns, nbt, preview, key, attr,
                resolveOptionalAttr(nbt, preview, key, attr, nbtNames), nbtNames);
    }

    private static void addNonZeroStat(List<StatRow> rows, boolean includeBreakdowns,
            CompoundTag nbt, @Nullable LivingEntity preview,
            String key, Holder<Attribute> attr, @Nullable Double value,
            String... nbtNames) {
        net.minecraft.resources.ResourceLocation attrId =
                net.minecraft.resources.ResourceLocation.withDefaultNamespace("generic." + key);
        boolean forceZero = TrulyBestFriendsClientApi.shouldForceShowZeroAttribute(attrId);
        if (value == null) {
            if (!forceZero) return;
            value = 0.0;
        }
        String formatted = formatStat(value);
        if (forceZero || !"0".equals(formatted)) {
            L2AttributeTooltipCompat.AttributeBreakdown breakdown = includeBreakdowns
                    ? L2AttributeTooltipCompat.resolve(nbt, preview, key, attr, value, nbtNames)
                    : null;
            rows.add(attrRow(attr.value().getDescriptionId(), attrId, Component.literal(formatted), breakdown));
        }
    }

    private static StatRow row(String key, Component value) {
        return new StatRow(Component.translatable("trulybestfriends.sidebar." + key), value,
                null, null, null, 0xFFFFFF, false, null, 0, false, null, null);
    }

    private static StatRow literalRow(String key, String value) {
        return row(key, Component.literal(value));
    }

    private static StatRow standaloneRow(Component text, @Nullable Runnable action, @Nullable Component hoverTooltip) {
        return new StatRow(Component.empty(), text, null, null, null, 0xFFFFFF, true, null, 0, false, action, hoverTooltip);
    }

    private static StatRow attrRow(String attrDescriptionId,
            @Nullable net.minecraft.resources.ResourceLocation attributeId,
            Component value,
            @Nullable L2AttributeTooltipCompat.AttributeBreakdown breakdown) {
        return new StatRow(Component.translatable(attrDescriptionId), value,
                attrDescriptionId, attributeId, breakdown, 0xFFFFFF, false, null, 0, false, null, null);
    }

    @Nullable
    private static Double readSnapshotAttr(CompoundTag nbt, String snapKey) {
        if (nbt.contains(PetEntitySnapshot.ATTRIBUTE_SNAPSHOT_TAG, Tag.TAG_COMPOUND)) {
            CompoundTag snap = nbt.getCompound(PetEntitySnapshot.ATTRIBUTE_SNAPSHOT_TAG);
            if (snap.contains(snapKey, Tag.TAG_ANY_NUMERIC)) {
                return snap.getDouble(snapKey);
            }
        }
        return null;
    }

    @Nullable
    private static Double resolveOptionalAttr(CompoundTag nbt, @Nullable LivingEntity preview,
            String snapKey, Holder<Attribute> attr, String... nbtNames) {
        Double snapped = readSnapshotAttr(nbt, snapKey);
        if (snapped != null) return snapped;
        if (preview != null && preview.getAttributes().hasAttribute(attr)) {
            return preview.getAttributeValue(attr);
        }
        return resolveNbtAttr(nbt, nbtNames);
    }

    @Nullable
    private static Double resolveJumpStrength(CompoundTag nbt, @Nullable LivingEntity preview) {
        Double snapped = readSnapshotAttr(nbt, "jump_strength");
        if (snapped != null) return snapped;
        Double raw = resolveNbtAttr(nbt, "generic.jump_strength", "horse.jump_strength");
        if (raw != null) {
            return preview != null && preview.getAttributes().hasAttribute(Attributes.JUMP_STRENGTH)
                    ? preview.getAttributeValue(Attributes.JUMP_STRENGTH)
                    : raw;
        }
        if (preview instanceof PlayerRideableJumping
                && preview.getAttributes().hasAttribute(Attributes.JUMP_STRENGTH)) {
            return preview.getAttributeValue(Attributes.JUMP_STRENGTH);
        }
        return null;
    }

    @Nullable
    private static Double resolveNbtAttr(CompoundTag nbt, String... names) {
        L2AttributeTooltipCompat.AttributeBreakdown b = L2AttributeTooltipCompat.readFromVanillaNbt(nbt, names);
        return b != null ? b.base() : null;
    }

    private static String formatStat(double value) {
        if (!Double.isFinite(value)) return "0";
        double rounded = Math.round(value * 1000.0) / 1000.0;
        if (Math.abs(rounded) < 1e-9) return "0";
        return BigDecimal.valueOf(rounded).stripTrailingZeros().toPlainString();
    }

    private record StatRow(Component label, Component value,
            @Nullable String attrDescriptionId,
            @Nullable net.minecraft.resources.ResourceLocation attributeId,
            @Nullable L2AttributeTooltipCompat.AttributeBreakdown breakdown,
            int color, boolean standalone,
            @Nullable Item reviveItem, int reviveCount,
            boolean boundTooltip,
            @Nullable Runnable action,
            @Nullable Component hoverTooltip) {
    }

    private record LaidOutRow(StatRow row, boolean twoLine, int height,
            Component singleLine, Component labelLine, Component valueLine,
            int singleWidth, int labelWidth, int valueWidth) {
    }
}

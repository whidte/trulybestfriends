package com.whidte.trulybestfriends.tab;

import com.whidte.trulybestfriends.Config;
import com.whidte.trulybestfriends.compat.L2AttributeTooltipCompat;
import com.whidte.trulybestfriends.compat.ModularGolemsCompat;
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
import net.minecraft.world.entity.ai.attributes.Attributes;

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

/** 仿村民 276 左侧栏风格的宠物 NBT 与属性详情侧边栏（100×166）。 */
final class PetDetailsSidebar {
    private static final int ROW_HEIGHT = 14;
    private static final int TWO_LINE_ROW_HEIGHT = 24;
    private static final int SECOND_LINE_OFFSET_Y = 13;
    private static final String STATE_FILE_NAME = "trulybestfriends-client.properties";
    private static final String STATE_KEY = "detailsSidebarOpen";

    private static boolean stateLoaded;
    private static boolean persistedOpen;

    private int scrollPixels;
    private boolean draggingScrollbar;
    private UUID lastPetUuid;
    private int lastPanelHeight = 166;
    private int lastMaxScroll;
    private @Nullable List<Component> hoveredTooltip;
    private UUID cachedLayoutUuid;
    private CompoundTag cachedLayoutNbt;
    private LivingEntity cachedLayoutPreview;
    private boolean cachedLayoutShowAttr;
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
        saveState(persistedOpen);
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
        persistedOpen = Boolean.parseBoolean(loadProps(file).getProperty(STATE_KEY, "false"));
    }

    private static void saveState(boolean open) {
        Path file = stateFile();
        if (file == null) return;
        Properties props = loadProps(file);
        props.setProperty(STATE_KEY, Boolean.toString(open));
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

    void render(GuiGraphics g, Font font, Minecraft mc, int panelLeft, int panelTop, int panelHeight,
            int mouseX, int mouseY, @Nullable UUID petUuid, @Nullable CompoundTag nbt,
            @Nullable LivingEntity previewEntity) {
        lastPanelHeight = panelHeight;
        if (!Objects.equals(lastPetUuid, petUuid)) {
            lastPetUuid = petUuid;
            scrollPixels = 0;
            draggingScrollbar = false;
        }
        int sidebarX = panelLeft - DETAILS_SIDEBAR_WIDTH;
        g.blit(VILLAGER_TEXTURE, sidebarX, panelTop,
                DETAILS_SIDEBAR_BG_WIDTH, panelHeight,
                0.0F, 0.0F, DETAILS_SIDEBAR_BG_WIDTH, panelHeight, 512, 256);

        Component title = Component.translatable("trulybestfriends.sidebar.title");
        int titleX = sidebarX + DETAILS_SIDEBAR_CONTENT_X
                + (DETAILS_SIDEBAR_CONTENT_W - font.width(title)) / 2;
        RenderHelper.drawString(g, font, title, titleX, panelTop + 6, 0x404040);

        boolean showAttrBreakdown = L2AttributeTooltipCompat.isLoaded();
        int maxTextW = DETAILS_SIDEBAR_CONTENT_W - 6;
        if (!Objects.equals(cachedLayoutUuid, petUuid)
                || cachedLayoutNbt != nbt
                || cachedLayoutPreview != previewEntity
                || cachedLayoutShowAttr != showAttrBreakdown) {
            List<StatRow> rows = nbt != null ? collectRows(mc, nbt, previewEntity, showAttrBreakdown) : List.of();
            List<LaidOutRow> laidOut = new ArrayList<>(rows.size());
            int totalH = 0;
            for (StatRow row : rows) {
                Component labelLine = row.label().copy().withStyle(ChatFormatting.GRAY);
                Component valueLine = row.value().copy().withStyle(ChatFormatting.WHITE);
                Component singleLine = Component.empty()
                        .append(labelLine)
                        .append(Component.literal(": ").withStyle(ChatFormatting.GRAY))
                        .append(valueLine);
                int singleW = font.width(singleLine);
                boolean twoLine = singleW > maxTextW;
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
            cachedLaidOut = laidOut;
            cachedTotalHeight = totalH;
            cachedLayoutRevision++;
            cachedTooltipRow = -1;
        }
        List<LaidOutRow> laidOut = cachedLaidOut;
        lastMaxScroll = Math.max(0, cachedTotalHeight - DETAILS_SIDEBAR_CONTENT_H);
        scrollPixels = Mth.clamp(scrollPixels, 0, lastMaxScroll);

        int contentX = sidebarX + DETAILS_SIDEBAR_CONTENT_X;
        int contentY = panelTop + DETAILS_SIDEBAR_CONTENT_Y;
        int clipLeft = contentX + 1;
        int clipRight = contentX + DETAILS_SIDEBAR_CONTENT_W - 1;
        int textX = contentX + 3;
        boolean inContentArea = showAttrBreakdown && !draggingScrollbar
                && mouseX >= clipLeft && mouseX < clipRight
                && mouseY >= contentY && mouseY < contentY + DETAILS_SIDEBAR_CONTENT_H;
        int newHoverRow = -1;
        g.enableScissor(clipLeft, contentY, clipRight, contentY + DETAILS_SIDEBAR_CONTENT_H);
        try {
            int curY = contentY - scrollPixels;
            for (int i = 0; i < laidOut.size(); i++) {
                LaidOutRow item = laidOut.get(i);
                int rowY = curY;
                int rowH = item.height();
                curY += rowH;
                if (rowY + rowH <= contentY || rowY >= contentY + DETAILS_SIDEBAR_CONTENT_H)
                    continue;
                StatRow row = item.row();

                int scroll1 = 0;
                int scroll2 = 0;
                boolean textHovered;
                if (!item.twoLine()) {
                    textHovered = mouseY >= rowY && mouseY < rowY + rowH - 1
                            && isOverTextX(mouseX, textX, item.singleWidth(), clipLeft, clipRight);
                } else {
                    scroll1 = scrollOffsetFor(item.labelWidth(), maxTextW);
                    scroll2 = scrollOffsetFor(item.valueWidth(), maxTextW);
                    int splitY = rowY + SECOND_LINE_OFFSET_Y - 1;
                    boolean line1Hovered = mouseY >= rowY && mouseY < splitY
                            && isOverTextX(mouseX, textX - scroll1, item.labelWidth(), clipLeft, clipRight);
                    boolean line2Hovered = mouseY >= splitY && mouseY < rowY + rowH - 1
                            && isOverTextX(mouseX, textX - scroll2, item.valueWidth(), clipLeft, clipRight);
                    textHovered = line1Hovered || line2Hovered;
                }

                boolean hovered = inContentArea
                        && row.attrDescriptionId() != null
                        && row.breakdown() != null
                        && textHovered;
                g.fill(clipLeft, rowY, clipRight, rowY + rowH - 1,
                        hovered ? 0x50000000 : ((i & 1) == 0 ? 0x30000000 : 0x18000000));
                if (hovered) {
                    newHoverRow = i;
                }
                if (!item.twoLine()) {
                    g.drawString(font, item.singleLine(), textX, rowY + 3, 0xFFFFFF, true);
                } else {
                    g.drawString(font, item.labelLine(), textX - scroll1, rowY + 3, 0xFFFFFF, true);
                    g.drawString(font, item.valueLine(), textX - scroll2, rowY + SECOND_LINE_OFFSET_Y, 0xFFFFFF, true);
                }
            }
        } finally {
            g.disableScissor();
        }
        if (newHoverRow < 0) {
            hoveredTooltip = null;
            cachedTooltipRow = -1;
        } else {
            boolean shiftDown = Screen.hasShiftDown();
            if (newHoverRow != cachedTooltipRow
                    || shiftDown != cachedTooltipShift
                    || cachedLayoutRevision != cachedTooltipLayoutRevision) {
                StatRow row = laidOut.get(newHoverRow).row();
                hoveredTooltip = L2AttributeTooltipCompat.buildTooltip(
                        row.attrDescriptionId(), row.breakdown(), shiftDown);
                cachedTooltipRow = newHoverRow;
                cachedTooltipShift = shiftDown;
                cachedTooltipLayoutRevision = cachedLayoutRevision;
            }
        }

        renderScrollbar(g, sidebarX, panelTop);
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

    private void renderScrollbar(GuiGraphics g, int sidebarX, int panelTop) {
        RenderHelper.renderVillagerScrollbar(g, sidebarX + DETAILS_SIDEBAR_SCROLLBAR_X,
                panelTop + DETAILS_SIDEBAR_SCROLLBAR_Y, DETAILS_SIDEBAR_SCROLLBAR_H,
                scrollPixels, lastMaxScroll);
    }

    boolean mouseScrolled(double mx, double my, double verticalDelta, int panelLeft, int panelTop) {
        int sidebarX = panelLeft - DETAILS_SIDEBAR_WIDTH;
        if (mx < sidebarX || mx >= panelLeft || my < panelTop || my >= panelTop + lastPanelHeight)
            return false;
        if (lastMaxScroll <= 0)
            return true;
        scrollPixels = Mth.clamp(scrollPixels - (verticalDelta > 0 ? ROW_HEIGHT : -ROW_HEIGHT), 0, lastMaxScroll);
        return true;
    }

    boolean mouseClicked(double mx, double my, int button, int panelLeft, int panelTop) {
        if (button != 0 || lastMaxScroll <= 0)
            return false;
        int barX = panelLeft - DETAILS_SIDEBAR_WIDTH + DETAILS_SIDEBAR_SCROLLBAR_X;
        int barY = panelTop + DETAILS_SIDEBAR_SCROLLBAR_Y;
        if (mx < barX || mx >= barX + SCROLLBAR_WIDTH
                || my < barY || my >= barY + DETAILS_SIDEBAR_SCROLLBAR_H) {
            return false;
        }
        int thumbY = RenderHelper.villagerThumbY(barY, DETAILS_SIDEBAR_SCROLLBAR_H, scrollPixels, lastMaxScroll);
        if (my >= thumbY && my < thumbY + SCROLLBAR_THUMB_HEIGHT) {
            draggingScrollbar = true;
            return true;
        }
        scrollPixels = Mth.clamp(
                scrollPixels + (my < thumbY ? -DETAILS_SIDEBAR_CONTENT_H : DETAILS_SIDEBAR_CONTENT_H),
                0, lastMaxScroll);
        return true;
    }

    boolean mouseDragged(double my, int panelTop) {
        if (!draggingScrollbar || lastMaxScroll <= 0)
            return false;
        float progress = RenderHelper.villagerDragProgress(
                my, panelTop + DETAILS_SIDEBAR_SCROLLBAR_Y, DETAILS_SIDEBAR_SCROLLBAR_H);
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
                Component.literal(formatStat(currentHp) + " / " + formatStat(maxHp)),
                healthBreakdown));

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
        return rows;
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
        if (value == null)
            return;
        String formatted = formatStat(value);
        if (!"0".equals(formatted)) {
            L2AttributeTooltipCompat.AttributeBreakdown breakdown = includeBreakdowns
                    ? L2AttributeTooltipCompat.resolve(nbt, preview, key, attr, value, nbtNames)
                    : null;
            rows.add(attrRow(attr.value().getDescriptionId(), Component.literal(formatted), breakdown));
        }
    }

    private static StatRow row(String key, Component value) {
        return new StatRow(Component.translatable("trulybestfriends.sidebar." + key), value, null, null);
    }

    private static StatRow literalRow(String key, String value) {
        return row(key, Component.literal(value));
    }

    private static StatRow attrRow(String attrDescriptionId, Component value,
            @Nullable L2AttributeTooltipCompat.AttributeBreakdown breakdown) {
        return new StatRow(Component.translatable(attrDescriptionId), value,
                attrDescriptionId, breakdown);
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
        if (!Double.isFinite(value))
            return "0";
        double rounded = Math.round(value * 1000.0) / 1000.0;
        if (Math.abs(rounded) < 1e-9)
            return "0";
        return BigDecimal.valueOf(rounded).stripTrailingZeros().toPlainString();
    }

    private record StatRow(Component label, Component value,
            @Nullable String attrDescriptionId,
            @Nullable L2AttributeTooltipCompat.AttributeBreakdown breakdown) {
    }

    private record LaidOutRow(StatRow row, boolean twoLine, int height,
            Component singleLine, Component labelLine, Component valueLine,
            int singleWidth, int labelWidth, int valueWidth) {
    }
}

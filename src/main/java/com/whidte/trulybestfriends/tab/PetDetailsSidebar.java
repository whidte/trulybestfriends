package com.whidte.trulybestfriends.tab;

import com.whidte.trulybestfriends.Config;
import com.whidte.trulybestfriends.compat.ModularGolemsCompat;
import com.whidte.trulybestfriends.network.PetEntitySnapshot;
import com.whidte.trulybestfriends.network.PetIOUtil;
import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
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
    private static final String STATE_FILE_NAME = "trulybestfriends-client.properties";
    private static final String STATE_KEY = "detailsSidebarOpen";

    private static boolean stateLoaded;
    private static boolean persistedOpen;

    private int scrollPixels;
    private boolean draggingScrollbar;
    private UUID lastPetUuid;
    private int lastMaxScroll;

    boolean isOpen() {
        ensureLoaded();
        return persistedOpen;
    }

    void toggle() {
        ensureLoaded();
        persistedOpen = !persistedOpen;
        if (!persistedOpen) draggingScrollbar = false;
        saveState(persistedOpen);
    }

    @Nullable
    private static Path stateFile() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.gameDirectory != null
                ? mc.gameDirectory.toPath().resolve("config").resolve(STATE_FILE_NAME)
                : null;
    }

    private static void ensureLoaded() {
        if (stateLoaded) return;
        stateLoaded = true;
        Path file = stateFile();
        if (file == null || !Files.isRegularFile(file)) return;
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            props.load(in);
            persistedOpen = Boolean.parseBoolean(props.getProperty(STATE_KEY, "false"));
        } catch (IOException e) {
            trulybestfriends.LOGGER.warn("Failed to load client sidebar state: {}", e.toString());
        }
    }

    private static void saveState(boolean open) {
        Path file = stateFile();
        if (file == null) return;
        Properties props = new Properties();
        if (Files.isRegularFile(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                props.load(in);
            } catch (IOException e) {
                trulybestfriends.LOGGER.warn("Failed to read existing client sidebar state: {}", e.toString());
            }
        }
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
                @Nullable UUID petUuid, @Nullable CompoundTag nbt, @Nullable LivingEntity previewEntity) {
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

        List<StatRow> rows = nbt != null ? collectRows(mc, nbt, previewEntity) : List.of();
        int totalH = rows.size() * ROW_HEIGHT;
        lastMaxScroll = Math.max(0, totalH - DETAILS_SIDEBAR_CONTENT_H);
        scrollPixels = Mth.clamp(scrollPixels, 0, lastMaxScroll);

        int contentX = sidebarX + DETAILS_SIDEBAR_CONTENT_X;
        int contentY = panelTop + DETAILS_SIDEBAR_CONTENT_Y;
        g.flush();
        g.enableScissor(contentX, contentY,
                contentX + DETAILS_SIDEBAR_CONTENT_W, contentY + DETAILS_SIDEBAR_CONTENT_H);
        try {
            int maxTextW = DETAILS_SIDEBAR_CONTENT_W - 6;
            for (int i = 0; i < rows.size(); i++) {
                int rowY = contentY + i * ROW_HEIGHT - scrollPixels;
                if (rowY + ROW_HEIGHT <= contentY || rowY >= contentY + DETAILS_SIDEBAR_CONTENT_H) continue;
                g.fill(contentX + 1, rowY, contentX + DETAILS_SIDEBAR_CONTENT_W - 1, rowY + ROW_HEIGHT - 1,
                        (i & 1) == 0 ? 0x30000000 : 0x18000000);
                StatRow row = rows.get(i);
                Component line = Component.empty()
                        .append(row.label().copy().withStyle(ChatFormatting.GRAY))
                        .append(Component.literal(": ").withStyle(ChatFormatting.GRAY))
                        .append(row.value().copy().withStyle(ChatFormatting.WHITE));
                int textW = font.width(line);
                int hScroll = textW > maxTextW ? RenderHelper.scrollingOffset(textW - maxTextW + 12) : 0;
                g.drawString(font, line, contentX + 3 - hScroll, rowY + 3, 0xFFFFFF, true);
            }
            g.flush();
        } finally {
            g.disableScissor();
        }

        renderScrollbar(g, sidebarX, panelTop);
    }

    private void renderScrollbar(GuiGraphics g, int sidebarX, int panelTop) {
        int barX = sidebarX + DETAILS_SIDEBAR_SCROLLBAR_X;
        int thumbY = panelTop + DETAILS_SIDEBAR_SCROLLBAR_Y;
        boolean canScroll = lastMaxScroll > 0;
        if (canScroll) {
            float ratio = (float) scrollPixels / lastMaxScroll;
            thumbY += (int) ((DETAILS_SIDEBAR_SCROLLBAR_H - SCROLLBAR_THUMB_HEIGHT) * ratio);
        }
        g.blitSprite(canScroll ? SCROLLBAR_THUMB : SCROLLBAR_THUMB_DISABLED,
                barX, thumbY, SCROLLBAR_WIDTH, SCROLLBAR_THUMB_HEIGHT);
    }

    boolean mouseScrolled(double mx, double my, double verticalDelta, int panelLeft, int panelTop) {
        int sidebarX = panelLeft - DETAILS_SIDEBAR_WIDTH;
        if (mx < sidebarX || mx >= panelLeft || my < panelTop || my >= panelTop + 166) return false;
        if (lastMaxScroll <= 0) return true;
        scrollPixels = Mth.clamp(scrollPixels - (verticalDelta > 0 ? ROW_HEIGHT : -ROW_HEIGHT), 0, lastMaxScroll);
        return true;
    }

    boolean mouseClicked(double mx, double my, int button, int panelLeft, int panelTop) {
        if (button != 0 || lastMaxScroll <= 0) return false;
        int barX = panelLeft - DETAILS_SIDEBAR_WIDTH + DETAILS_SIDEBAR_SCROLLBAR_X;
        int barY = panelTop + DETAILS_SIDEBAR_SCROLLBAR_Y;
        if (mx < barX || mx >= barX + SCROLLBAR_WIDTH
                || my < barY || my >= barY + DETAILS_SIDEBAR_SCROLLBAR_H) {
            return false;
        }
        int thumbY = barY + (int) ((DETAILS_SIDEBAR_SCROLLBAR_H - SCROLLBAR_THUMB_HEIGHT)
                * ((float) scrollPixels / lastMaxScroll));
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
        if (!draggingScrollbar || lastMaxScroll <= 0) return false;
        int barY = panelTop + DETAILS_SIDEBAR_SCROLLBAR_Y;
        int maxThumbY = DETAILS_SIDEBAR_SCROLLBAR_H - SCROLLBAR_THUMB_HEIGHT;
        if (maxThumbY > 0) {
            float progress = Mth.clamp(((float) my - barY - SCROLLBAR_THUMB_HEIGHT / 2f) / maxThumbY, 0f, 1f);
            scrollPixels = Math.round(progress * lastMaxScroll);
        }
        return true;
    }

    boolean mouseReleased(int button) {
        if (button == 0 && draggingScrollbar) {
            draggingScrollbar = false;
            return true;
        }
        return false;
    }

    private static List<StatRow> collectRows(Minecraft mc, CompoundTag nbt, @Nullable LivingEntity preview) {
        List<StatRow> rows = new ArrayList<>();
        rows.add(row("name", PetDataLoader.displayName(mc, nbt)));
        if (PetDataLoader.customName(mc, nbt) != null) {
            rows.add(row("species", PetDataLoader.speciesName(nbt)));
        }

        boolean hiddenPos = nbt.getBoolean("Recalled") || ModularGolemsCompat.isItemForm(nbt);
        if (!hiddenPos) {
            String dimKey = nbt.getString("Dimension");
            Component dimVal;
            if (!dimKey.isEmpty()) {
                String name = Config.getDimensionDisplayName(dimKey);
                dimVal = Component.literal(name != null ? name : dimKey);
            } else {
                dimVal = Component.translatable("trulybestfriends.location.unknown");
            }
            rows.add(row("dimension", dimVal));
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
        rows.add(literalRow("health", formatStat(currentHp) + " / " + formatStat(maxHp)));

        addNonZeroStat(rows, "armor", resolveOptionalAttr(
                nbt, preview, "armor", Attributes.ARMOR, "generic.armor"));
        addNonZeroStat(rows, "armor_toughness", resolveOptionalAttr(
                nbt, preview, "armor_toughness", Attributes.ARMOR_TOUGHNESS, "generic.armor_toughness"));
        addNonZeroStat(rows, "movement_speed", resolveOptionalAttr(
                nbt, preview, "movement_speed", Attributes.MOVEMENT_SPEED, "generic.movement_speed"));
        addNonZeroStat(rows, "flying_speed", resolveOptionalAttr(
                nbt, preview, "flying_speed", Attributes.FLYING_SPEED, "generic.flying_speed"));
        addNonZeroStat(rows, "attack_damage", resolveOptionalAttr(
                nbt, preview, "attack_damage", Attributes.ATTACK_DAMAGE, "generic.attack_damage"));
        addNonZeroStat(rows, "jump_strength", resolveJumpStrength(nbt, preview));
        return rows;
    }

    private static void addNonZeroStat(List<StatRow> rows, String key, @Nullable Double value) {
        if (value == null) return;
        String formatted = formatStat(value);
        if (!"0".equals(formatted)) {
            rows.add(literalRow(key, formatted));
        }
    }

    private static StatRow row(String key, Component value) {
        return new StatRow(Component.translatable("trulybestfriends.sidebar." + key), value);
    }

    private static StatRow literalRow(String key, String value) {
        return row(key, Component.literal(value));
    }

    @Nullable
    private static Double resolveOptionalAttr(CompoundTag nbt, @Nullable LivingEntity preview,
                                              String snapKey, Holder<Attribute> attr, String... nbtNames) {
        if (nbt.contains(PetEntitySnapshot.ATTRIBUTE_SNAPSHOT_TAG, Tag.TAG_COMPOUND)) {
            CompoundTag snap = nbt.getCompound(PetEntitySnapshot.ATTRIBUTE_SNAPSHOT_TAG);
            if (snap.contains(snapKey, Tag.TAG_ANY_NUMERIC)) {
                return snap.getDouble(snapKey);
            }
        }
        if (preview != null && preview.getAttributes().hasAttribute(attr)) {
            return preview.getAttributeValue(attr);
        }
        return resolveNbtAttr(nbt, nbtNames);
    }

    @Nullable
    private static Double resolveJumpStrength(CompoundTag nbt, @Nullable LivingEntity preview) {
        if (nbt.contains(PetEntitySnapshot.ATTRIBUTE_SNAPSHOT_TAG, Tag.TAG_COMPOUND)) {
            CompoundTag snap = nbt.getCompound(PetEntitySnapshot.ATTRIBUTE_SNAPSHOT_TAG);
            if (snap.contains("jump_strength", Tag.TAG_ANY_NUMERIC)) {
                return snap.getDouble("jump_strength");
            }
        }
        Double raw = resolveNbtAttr(nbt, "generic.jump_strength", "horse.jump_strength");
        if (raw != null) {
            return preview != null && preview.getAttributes().hasAttribute(Attributes.JUMP_STRENGTH)
                    ? preview.getAttributeValue(Attributes.JUMP_STRENGTH) : raw;
        }
        if (preview instanceof PlayerRideableJumping
                && preview.getAttributes().hasAttribute(Attributes.JUMP_STRENGTH)) {
            return preview.getAttributeValue(Attributes.JUMP_STRENGTH);
        }
        return null;
    }

    @Nullable
    private static Double resolveNbtAttr(CompoundTag nbt, String... names) {
        if (nbt.contains("attributes", Tag.TAG_LIST)) {
            for (Tag raw : nbt.getList("attributes", Tag.TAG_COMPOUND)) {
                CompoundTag tag = (CompoundTag) raw;
                if (matchesAttrName(tag.getString("id"), names)) return tag.getDouble("base");
            }
        }
        if (nbt.contains("Attributes", Tag.TAG_LIST)) {
            for (Tag raw : nbt.getList("Attributes", Tag.TAG_COMPOUND)) {
                CompoundTag tag = (CompoundTag) raw;
                if (matchesAttrName(tag.getString("Name"), names)) return tag.getDouble("Base");
            }
        }
        return null;
    }

    private static boolean matchesAttrName(String id, String... names) {
        for (String name : names) {
            if (name.equals(id) || ("minecraft:" + name).equals(id)) return true;
        }
        return false;
    }

    private static String formatStat(double value) {
        if (!Double.isFinite(value)) return "0";
        double rounded = Math.round(value * 1000.0) / 1000.0;
        if (Math.abs(rounded) < 1e-9) return "0";
        return BigDecimal.valueOf(rounded).stripTrailingZeros().toPlainString();
    }

    private record StatRow(Component label, Component value) {}
}

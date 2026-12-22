package com.whidte.trulybestfriends.tab;

import com.whidte.trulybestfriends.compat.JadeCompat;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Vector2ic;

import org.jetbrains.annotations.Nullable;
import java.util.Locale;
import java.util.function.BiConsumer;

final class PetHealthTooltip {
    private static final int MAX_HEARTS_PER_ROW = 10, MAX_ICON_HEARTS = 20, HEART_STEP_X = 8, ROW_HEIGHT = 10;
    private static final int PREVIEW_GAP = 4, LINE_HEIGHT = 10, LINE_GAP = 2;
    private static final ResourceLocation HEART_CONTAINER = ResourceLocation.withDefaultNamespace("hud/heart/container");
    private static final ResourceLocation HEART_FULL = ResourceLocation.withDefaultNamespace("hud/heart/full");
    private static final ResourceLocation HEART_HALF = ResourceLocation.withDefaultNamespace("hud/heart/half");

    private PetHealthTooltip() {}

    static void renderJade(GuiGraphics g, int mouseX, int mouseY,
                           @Nullable LivingEntity previewEntity, JadeCompat.Content jadeContent) {
        renderBox(g, mouseX, mouseY, previewEntity, jadeContent.width(), jadeContent.height(),
                (cx, cy) -> jadeContent.render(g, cx, cy));
    }

    static void renderFallback(GuiGraphics g, Font font, int mouseX, int mouseY,
                               @Nullable LivingEntity previewEntity, Component petName, Component modName,
                               float currentHealth, float maxHealth) {
        float health = Math.max(0f, currentHealth);
        float max = Math.max(1f, maxHealth);
        int totalHearts = Math.max(1, Mth.ceil(max / 2.0f));
        String compactLabel = totalHearts > MAX_ICON_HEARTS ? compactText(health, max) : null;

        int heartsH = compactLabel != null ? ROW_HEIGHT
                : ((totalHearts + MAX_HEARTS_PER_ROW - 1) / MAX_HEARTS_PER_ROW) * ROW_HEIGHT;
        int heartsW = compactLabel != null ? 11 + font.width(compactLabel)
                : Math.min(totalHearts, MAX_HEARTS_PER_ROW) * HEART_STEP_X + 1;

        int rightW = Math.max(heartsW, Math.max(font.width(petName), font.width(modName)));
        int rightH = LINE_HEIGHT + LINE_GAP + heartsH + LINE_GAP + LINE_HEIGHT;

        renderBox(g, mouseX, mouseY, previewEntity, rightW, rightH, (cx, cy) -> {
            g.drawString(font, petName, cx, cy, 0xFFFFFFFF, true);
            int hy = cy + LINE_HEIGHT + LINE_GAP;
            renderHearts(font, cx, hy, g, health, totalHearts, compactLabel);
            g.drawString(font, modName, cx, hy + heartsH + LINE_GAP, 0xFFFFFFFF, true);
        });
    }

    private static void renderBox(GuiGraphics g, int mouseX, int mouseY, @Nullable LivingEntity previewEntity,
                                  int rightW, int rightH, BiConsumer<Integer, Integer> contentRenderer) {
        int width = (previewEntity != null ? PetEntry.LIST_PREVIEW_WIDTH + PREVIEW_GAP : 0) + rightW;
        int height = Math.max(previewEntity != null ? PetEntry.LIST_PREVIEW_HEIGHT : 0, rightH);
        if (width <= 0 || height <= 0) return;

        Vector2ic pos = DefaultTooltipPositioner.INSTANCE.positionTooltip(
                g.guiWidth(), g.guiHeight(), mouseX, mouseY, width, height);
        int rx = pos.x(), ry = pos.y();

        g.pose().pushPose();
        try {
            g.drawManaged(() -> TooltipRenderUtil.renderTooltipBackground(g, rx, ry, width, height, 400));
            g.pose().translate(0.0F, 0.0F, 400.0F);
            if (previewEntity != null) {
                PetEntry.renderListPreview(g, previewEntity, rx,
                        ry + Math.max(0, (height - PetEntry.LIST_PREVIEW_HEIGHT) / 2));
            }
            int contentX = previewEntity != null ? rx + PetEntry.LIST_PREVIEW_WIDTH + PREVIEW_GAP : rx;
            int contentY = ry + Math.max(0, (height - rightH) / 2);
            contentRenderer.accept(contentX, contentY);
        } finally {
            g.pose().popPose();
        }
    }

    private static void renderHearts(Font font, int x, int y, GuiGraphics g,
                                     float currentHealth, int totalHearts, @Nullable String compactLabel) {
        if (compactLabel != null) {
            g.blitSprite(HEART_CONTAINER, x, y, 9, 9);
            if (currentHealth > 0f) g.blitSprite(HEART_FULL, x, y, 9, 9);
            g.drawString(font, compactLabel, x + 11, y + 1, currentHealth <= 0f ? 0xFFFF5555 : 0xFFFFFFFF, true);
            return;
        }
        int halfHearts = currentHealth <= 0f ? 0 : Mth.ceil(currentHealth);
        for (int i = 0; i < totalHearts; i++) {
            int hx = x + (i % MAX_HEARTS_PER_ROW) * HEART_STEP_X;
            int hy = y + (i / MAX_HEARTS_PER_ROW) * ROW_HEIGHT;
            g.blitSprite(HEART_CONTAINER, hx, hy, 9, 9);
            if (halfHearts >= (i + 1) * 2) g.blitSprite(HEART_FULL, hx, hy, 9, 9);
            else if (halfHearts == i * 2 + 1) g.blitSprite(HEART_HALF, hx, hy, 9, 9);
        }
    }

    private static String compactText(float currentHealth, float maxHealth) {
        return "×" + formatHealth(currentHealth) + " / " + formatHealth(maxHealth);
    }

    private static String formatHealth(float value) {
        return Math.abs(value - Math.round(value)) < 0.05f
                ? Integer.toString(Math.round(value))
                : String.format(Locale.ROOT, "%.1f", value);
    }
}

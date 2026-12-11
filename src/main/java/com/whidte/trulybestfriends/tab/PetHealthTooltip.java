package com.whidte.trulybestfriends.tab;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import org.jetbrains.annotations.NotNull;

import javax.annotation.Nullable;
import java.util.Locale;

public record PetHealthTooltip(float currentHealth, float maxHealth) implements TooltipComponent {
    private static final int MAX_HEARTS_PER_ROW = 10, MAX_ICON_HEARTS = 20, HEART_STEP_X = 8, ROW_HEIGHT = 10;
    private static final ResourceLocation HEART_CONTAINER = ResourceLocation.withDefaultNamespace("hud/heart/container");
    private static final ResourceLocation HEART_FULL = ResourceLocation.withDefaultNamespace("hud/heart/full");
    private static final ResourceLocation HEART_HALF = ResourceLocation.withDefaultNamespace("hud/heart/half");

    static boolean isCompact(float maxHealth) {
        return Mth.ceil(Math.max(1f, maxHealth) / 2.0f) > MAX_ICON_HEARTS;
    }

    static String compactText(float currentHealth, float maxHealth) {
        return "×" + formatHealth(Math.max(0f, currentHealth)) + " / " + formatHealth(Math.max(1f, maxHealth));
    }

    private static String formatHealth(float value) {
        return Math.abs(value - Math.round(value)) < 0.05f
                ? Integer.toString(Math.round(value))
                : String.format(Locale.ROOT, "%.1f", value);
    }

    public static final class Client implements ClientTooltipComponent {
        private final float currentHealth;
        private final int totalHearts;
        @Nullable
        private final String compactLabel;

        public Client(PetHealthTooltip data) {
            this.currentHealth = Math.max(0f, data.currentHealth());
            float max = Math.max(1f, data.maxHealth());
            this.totalHearts = Math.max(1, Mth.ceil(max / 2.0f));
            this.compactLabel = isCompact(max) ? compactText(this.currentHealth, max) : null;
        }

        @Override
        public int getHeight() {
            return compactLabel != null ? ROW_HEIGHT
                    : ((totalHearts + MAX_HEARTS_PER_ROW - 1) / MAX_HEARTS_PER_ROW) * ROW_HEIGHT;
        }

        @Override
        public int getWidth(@NotNull Font font) {
            return compactLabel != null ? 11 + font.width(compactLabel)
                    : Math.min(totalHearts, MAX_HEARTS_PER_ROW) * HEART_STEP_X + 1;
        }

        @Override
        public void renderImage(@NotNull Font font, int x, int y, @NotNull GuiGraphics g) {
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
    }
}

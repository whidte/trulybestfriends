package com.whidte.trulybestfriends.tab;

import com.whidte.trulybestfriends.api.client.TrulySideTabExtension;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import javax.annotation.Nullable;

import static com.whidte.trulybestfriends.tab.TrulyConstants.WORLD_IN_A_BOTTLE_ICON;
import static com.whidte.trulybestfriends.tab.TrulyConstants.guiTexture;

class SideTabButton extends TabWidget {
    static final int TAB_WIDTH = 28;
    static final int TAB_HEIGHT = 24;
    static final int TAB_STEP = TAB_HEIGHT + 1;

    private static final ResourceLocation SELECTED_FIRST = guiTexture("side_tab/side_first_sel");
    private static final ResourceLocation SELECTED_LAST = guiTexture("side_tab/side_last_sel");
    private static final ResourceLocation IDLE_FIRST = guiTexture("side_tab/side_first");
    private static final ResourceLocation IDLE_LAST = guiTexture("side_tab/side_last");

    private final boolean squadPage;
    private final boolean lastTab;
    private final @Nullable TrulySideTabExtension customTab;
    private boolean renderingBehindPanel;

    SideTabButton(int x, int y, TrulyScreen screen, boolean squadPage, boolean lastTab) {
        this(x, y, screen, squadPage, lastTab, null);
    }

    SideTabButton(int x, int y, TrulyScreen screen, boolean squadPage, boolean lastTab,
                  @Nullable TrulySideTabExtension customTab) {
        super(x, y, TAB_WIDTH, TAB_HEIGHT, screen,
                customTab != null
                        ? customTab.tooltip()
                        : Component.translatable(squadPage ? "tab.trulybestfriends.squad" : "tab.trulybestfriends.pets"));
        this.squadPage = squadPage;
        this.lastTab = lastTab;
        this.customTab = customTab;
    }

    private boolean isCurrentPage() {
        if (customTab != null) {
            return customTab.id().equals(screen.getActiveCustomTabId());
        }
        return screen.getActiveCustomTabId() == null && screen.isSquadMode() == squadPage;
    }

    @Override
    protected void renderWidget(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (!isCurrentPage() && !renderingBehindPanel) return;
        ResourceLocation texture = lastTab
                ? (isCurrentPage() ? SELECTED_LAST : IDLE_LAST)
                : (isCurrentPage() ? SELECTED_FIRST : IDLE_FIRST);
        graphics.blit(texture, getX(), getY(), 0, 0, TAB_WIDTH, TAB_HEIGHT, TAB_WIDTH, TAB_HEIGHT);
        if (customTab != null) {
            customTab.renderIcon(graphics, getX() + 6, getY() + 4, isCurrentPage());
        } else if (squadPage) {
            graphics.renderFakeItem(TeamBanners.forColor(SummonWheelData.selectedTeamColor()),
                    getX() + 6, getY() + 4);
        } else {
            graphics.blit(WORLD_IN_A_BOTTLE_ICON, getX() + 6, getY() + 4, 0, 0, 16, 16, 16, 16);
        }
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        if (isCurrentPage()) return;
        if (customTab != null) {
            Minecraft.getInstance().setScreen(new TrulyScreen(getMessage(), screen.getSelectedUuid(), false, customTab.id()));
        } else {
            Minecraft.getInstance().setScreen(new TrulyScreen(getMessage(), screen.getSelectedUuid(), squadPage));
        }
    }

    void renderBehindPanel(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (isCurrentPage()) return;
        renderingBehindPanel = true;
        try {
            renderWidget(graphics, mouseX, mouseY, partialTick);
        } finally {
            renderingBehindPanel = false;
        }
    }

    @Override
    void renderTooltip(@NotNull GuiGraphics graphics, int mouseX, int mouseY) {
        if (visible && isHovered()) {
            graphics.renderTooltip(screen.font(), getMessage(), mouseX, mouseY);
        }
    }
}

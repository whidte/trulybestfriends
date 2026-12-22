package com.whidte.trulybestfriends.tab;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import static com.whidte.trulybestfriends.tab.TrulyConstants.WORLD_IN_A_BOTTLE_ICON;
import static com.whidte.trulybestfriends.tab.TrulyConstants.guiTexture;

class SideTabButton extends TabWidget {
    /** 贴图尺寸，与 L2Tabs 3.0.6 的 {@code DefaultTabs.RIGHT} 一致（28x24）。 */
    static final int TAB_WIDTH = 28;
    static final int TAB_HEIGHT = 24;
    /** 竖排步进：与 L2Tabs 3.0.6 的 {@code TabType#getY} 一致（{@code height + 1}），
     *  两个标签之间只留 1px 缝 —— 之前用 28（3.0.5 的控件高度）会撑出 4px 的空隙。 */
    static final int TAB_STEP = TAB_HEIGHT + 1;

    private static final ResourceLocation SELECTED_FIRST = guiTexture("side_tab/side_first_sel");
    private static final ResourceLocation SELECTED_LAST = guiTexture("side_tab/side_last_sel");
    private static final ResourceLocation IDLE_FIRST = guiTexture("side_tab/side_first");
    private static final ResourceLocation IDLE_LAST = guiTexture("side_tab/side_last");

    private final boolean squadPage;
    /** 是否为本列最后一个标签（竖排里靠下的那个），决定用末片还是首片。 */
    private final boolean lastTab;

    SideTabButton(int x, int y, TrulyScreen screen, boolean squadPage, boolean lastTab) {
        super(x, y, TAB_WIDTH, TAB_HEIGHT, screen,
                Component.translatable(squadPage ? "tab.trulybestfriends.squad" : "tab.trulybestfriends.pets"));
        this.squadPage = squadPage;
        this.lastTab = lastTab;
    }

    /** 当前界面是不是本标签对应的那一页。 */
    private boolean isCurrentPage() {
        return screen.isSquadMode() == squadPage;
    }

    @Override
    protected void renderWidget(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // 未选中态已经在面板之前画过了，控件层这一遍必须跳过，否则会盖到面板上。
        if (!isCurrentPage() && !renderingBehindPanel) return;
        // L2Tabs 的侧标签只有「选中 / 未选中」两态，没有悬停变体，这里保持一样。
        ResourceLocation texture = lastTab
                ? (isCurrentPage() ? SELECTED_LAST : IDLE_LAST)
                : (isCurrentPage() ? SELECTED_FIRST : IDLE_FIRST);
        graphics.blit(texture, getX(), getY(), 0, 0, TAB_WIDTH, TAB_HEIGHT, TAB_WIDTH, TAB_HEIGHT);
        if (squadPage) {
            // 队伍页：当前队伍的旗帜。偏移与 1.21.1 的 TabType#drawIcon RIGHT 分支一致（x+6 / y+5）。
            graphics.renderFakeItem(TeamBanners.forColor(SummonWheelData.selectedTeamColor()),
                    getX() + 6, getY() + 4);
        } else {
            // 单项页：与世界瓶同一张 16x16 贴图，位置同上。
            graphics.blit(WORLD_IN_A_BOTTLE_ICON, getX() + 6, getY() + 4, 0, 0, 16, 16, 16, 16);
        }
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        // 点当前页不做任何事，省掉一次无谓的界面重建。
        if (isCurrentPage()) return;
        Minecraft.getInstance().setScreen(new TrulyScreen(getMessage(), screen.getSelectedUuid(), squadPage));
    }

    /** 正在由 {@link #renderBehindPanel} 绘制（此时控件层那一次要跳过）。 */
    private boolean renderingBehindPanel;

    /**
     * 未选中态：在面板背景（empty.png）绘制**之前**调用，面板会盖住它贴着边缘的那一截，
     * 看起来像是从界面背后伸出来的。选中态不走这里 —— 它要贴合边缘，走正常的控件渲染。
     */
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

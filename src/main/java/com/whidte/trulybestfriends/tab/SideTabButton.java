package com.whidte.trulybestfriends.tab;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * 界面右侧竖排的页面标签（单项 / 队伍）。**两个分支共用这一份实现，不经过 L2Tabs 的标签栏。**
 *
 * <p>原因：1.21.1 的 L2Tabs 3.0.5 虽然有 {@code TabType.RIGHT}，但它的贴图是 32x28 分片、
 * 首片左上角缺一格，而且基类只在选中时才画背景（未选中的标签会"看不见但仍可点"）；
 * 1.20.1 的 L2Tabs 0.3.3 更是连侧标签能力都没有（{@code TabType} 枚举里只有 {@code ABOVE}）。
 * 与其和两个版本的库行为较劲，不如两分支都自己画，外观与行为完全一致。</p>
 *
 * <p>贴图是 L2Tabs 3.0.6 的 {@code right/{des,sel}_{0,2}}（随模组打包，28x24）：
 * 首片第 0 行透明、第 1 行起就是白色高亮，白边把左上角整个包住 —— 也就是傀儡装配在
 * 1.21.1 上的那个观感。位置：{@code x = 界面宽 - 4}、{@code y = 28 × 序号}，
 * 图标在 {@code x+6 / y+4}。</p>
 *
 * <p>图标：单项页用世界瓶那张 16x16 贴图（与召唤动画同一个资源），队伍页用当前选中的队伍旗帜。</p>
 */
class SideTabButton extends AbstractWidget {
    /** 贴图尺寸，与 L2Tabs 3.0.6 的 {@code DefaultTabs.RIGHT} 一致（28x24）。 */
    static final int TAB_WIDTH = 28;
    static final int TAB_HEIGHT = 24;
    /** 竖排步进：与 L2Tabs 3.0.6 的 {@code TabType#getY} 一致（{@code height + 1}），
     *  两个标签之间只留 1px 缝 —— 之前用 28（3.0.5 的控件高度）会撑出 4px 的空隙。 */
    static final int TAB_STEP = TAB_HEIGHT + 1;

    /**
     * 贴图取自傀儡装配的 {@code textures/gui/tabs.png}（28x24 的右侧标签切片），
     * 它的首片左上角是闭合的：白色高亮行从最左边开始，不会像 L2Tabs 的首片那样缺一格描边。
     * 分片规则一样是「第一个用首片、最后一个用末片」。
     */
    private static final ResourceLocation SELECTED_FIRST = tab("side_first_sel");
    private static final ResourceLocation SELECTED_LAST = tab("side_last_sel");
    private static final ResourceLocation IDLE_FIRST = tab("side_first");
    private static final ResourceLocation IDLE_LAST = tab("side_last");

    /** 单项页标签的图标，与世界瓶（召唤动画）用的是同一张 16x16 贴图。 */
    private static final ResourceLocation WORLD_IN_A_BOTTLE =
            ResourceLocation.fromNamespaceAndPath("truly_best_friends", "textures/gui/world_in_a_bottle.png");

    private final TrulyScreen screen;
    private final boolean squadPage;
    /** 是否为本列最后一个标签（竖排里靠下的那个），决定用末片还是首片。 */
    private final boolean lastTab;

    SideTabButton(int x, int y, TrulyScreen screen, boolean squadPage, boolean lastTab) {
        super(x, y, TAB_WIDTH, TAB_HEIGHT,
                Component.translatable(squadPage ? "tab.trulybestfriends.squad" : "tab.trulybestfriends.pets"));
        this.screen = screen;
        this.squadPage = squadPage;
        this.lastTab = lastTab;
    }

    private static ResourceLocation tab(String name) {
        return ResourceLocation.fromNamespaceAndPath("truly_best_friends", "textures/gui/side_tab/" + name + ".png");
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
            graphics.blit(WORLD_IN_A_BOTTLE, getX() + 6, getY() + 4, 0, 0, 16, 16, 16, 16);
        }
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        // 点当前页不做任何事，省掉一次无谓的界面重建。
        if (isCurrentPage()) return;
        Minecraft.getInstance().setScreen(new TrulyScreen(getMessage(), null, squadPage));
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

    void renderTooltip(@NotNull GuiGraphics graphics, int mouseX, int mouseY) {
        if (visible && isHovered()) {
            graphics.renderTooltip(screen.font(), getMessage(), mouseX, mouseY);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narration) {
        defaultButtonNarrationText(narration);
    }
}

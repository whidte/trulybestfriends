package com.whidte.trulybestfriends.tab;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.NotNull;

import static com.whidte.trulybestfriends.tab.TrulyConstants.*;

/** 选择八支带颜色标识的宠物队伍中哪一支处于激活状态。 */
class TeamSelectorButton extends AbstractWidget {

    private static final int ICON_SIZE = 16;
    /** 「鼠标离开面板就收起」判定的外扩余量（GUI 像素）。
     *  面板只有 58x63，3x3 网格几乎贴边（右 2px、下 1px），留一点余量可以吸收
     *  鼠标抖动与轻微过冲，同时仍然完全是「离开就收起」。 */
    private static final int COLLAPSE_MARGIN = 6;
    private static final int[] CELL_TEAMS = {
            1, 0, 4,
            2, -1, 5,
            3, 7, 6
    };
    private static final ItemStack[] TEAM_BANNERS = {
            new ItemStack(Items.WHITE_BANNER),
            new ItemStack(Items.PURPLE_BANNER),
            new ItemStack(Items.RED_BANNER),
            new ItemStack(Items.BLUE_BANNER),
            new ItemStack(Items.GREEN_BANNER),
            new ItemStack(Items.BLACK_BANNER),
            new ItemStack(Items.ORANGE_BANNER),
            new ItemStack(Items.YELLOW_BANNER)
    };
    private static final String[] TEAM_NAMES = {
            "trulybestfriends.team.white",
            "trulybestfriends.team.purple",
            "trulybestfriends.team.red",
            "trulybestfriends.team.blue",
            "trulybestfriends.team.green",
            "trulybestfriends.team.black",
            "trulybestfriends.team.orange",
            "trulybestfriends.team.yellow"
    };

    private final TrulyScreen screen;
    private final HoverDelay hoverDelay = new HoverDelay();
    private boolean expanded;
    private int hoveredTeam = -1;

    TeamSelectorButton(int x, int y, TrulyScreen screen) {
        super(x, y, TEAM_SELECTOR_BUTTON_SIZE, TEAM_SELECTOR_BUTTON_SIZE,
                TEAM_BANNERS[screen.selectedTeamIndex()].getHoverName());
        this.screen = screen;
    }

    @Override
    protected void renderWidget(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // 渲染这一层只做表现：悬停高亮与 tooltip 跟着渲染坐标走。
        // 「鼠标离开面板就收起」的判定不放在这里，而是交给光标事件，见
        // onMouseMoved：渲染用的鼠标坐标可能比紧随其后的点击坐标旧一帧
        // （GameRenderer 读的是 MouseHandler.xpos()，而 Minecraft.runTick 里的
        // window.updateDisplay() 在这一帧渲染之后才轮询事件）。在这里收面板会
        // 抢在点击之前把面板关掉，那次点击随即落进 mouseClicked 的 !expanded
        // 分支（该分支要求点中按钮本身），表现就是「点旗帜没反应」。
        hoveredTeam = teamAt(mouseX, mouseY);
        if (expanded) {
            int panelX = panelX();
            int panelY = panelY();
            graphics.blit(TEAM_SELECTOR_BACKGROUND, panelX, panelY,
                    0, 0, TEAM_SELECTOR_PANEL_WIDTH, TEAM_SELECTOR_PANEL_HEIGHT,
                    TEAM_SELECTOR_PANEL_WIDTH, TEAM_SELECTOR_PANEL_HEIGHT);

            for (int cell = 0; cell < CELL_TEAMS.length; cell++) {
                int team = CELL_TEAMS[cell];
                if (team < 0) continue;
                int column = cell % 3;
                int row = cell / 3;
                int slotX = panelX + TEAM_SELECTOR_GRID_X + column * TEAM_SELECTOR_CELL_WIDTH;
                int slotY = panelY + TEAM_SELECTOR_GRID_Y + row * TEAM_SELECTOR_CELL_HEIGHT;
                if (team == screen.selectedTeamIndex()) {
                    graphics.blit(PLACEHOLDER,
                            slotX, slotY,
                            18, 18,
                            0, 0,
                            18, 18,
                            18, 18);
                }
                graphics.renderItem(TEAM_BANNERS[team],
                        slotX + 1, slotY + 1);
            }

            int hoveredCell = cellAt(mouseX, mouseY);
            if (hoveredCell >= 0 && CELL_TEAMS[hoveredCell] >= 0
                    && CELL_TEAMS[hoveredCell] != screen.selectedTeamIndex()) {
                renderSlotHighlight(graphics,
                        panelX + TEAM_SELECTOR_GRID_X + 1 + (hoveredCell % 3) * TEAM_SELECTOR_CELL_WIDTH,
                        panelY + TEAM_SELECTOR_GRID_Y + 1 + (hoveredCell / 3) * TEAM_SELECTOR_CELL_HEIGHT);
            }
        }

        boolean centerHovered = mouseX >= getX() && mouseX < getX() + width
                && mouseY >= getY() && mouseY < getY() + height;
        int frameV = !active ? TEAM_SELECTOR_FRAME_DISABLED_V
                : centerHovered ? TEAM_SELECTOR_FRAME_HOVERED_V : TEAM_SELECTOR_FRAME_NORMAL_V;
        graphics.blit(WIDGET_BUTTON, getX(), getY(), 0, frameV, width, height, 256, 256);
        graphics.renderItem(TEAM_BANNERS[screen.selectedTeamIndex()],
                getX() + (width - ICON_SIZE) / 2,
                getY() + (height - ICON_SIZE) / 2);
        if (!expanded) {
            graphics.drawCenteredString(screen.font(),
                    Component.translatable("trulybestfriends.team_selector.current"),
                    getX() + width / 2, getY() - 10, 0xFFFFFF);
        }
    }

    void renderTooltip(@NotNull GuiGraphics graphics, int mouseX, int mouseY) {
        Integer hoverTarget = visible && hoveredTeam >= 0 ? hoveredTeam : null;
        if (hoverDelay.isReady(hoverTarget)) {
            graphics.renderTooltip(screen.font(), Component.translatable(TEAM_NAMES[hoveredTeam]), mouseX, mouseY);
        }
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        if (!visible) return false;
        if (expanded) {
            return isInsidePanel(mouseX, mouseY);
        }
        return super.isMouseOver(mouseX, mouseY);
    }

    private boolean isInsidePanel(double mouseX, double mouseY) {
        return isInsidePanel(mouseX, mouseY, 0);
    }

    /** 面板矩形内的判定，{@code margin} 为正时向外扩大该像素数。 */
    private boolean isInsidePanel(double mouseX, double mouseY, int margin) {
        return mouseX >= panelX() - margin && mouseX < panelX() + TEAM_SELECTOR_PANEL_WIDTH + margin
                && mouseY >= panelY() - margin && mouseY < panelY() + TEAM_SELECTOR_PANEL_HEIGHT + margin;
    }

    private boolean isInsideButton(double mouseX, double mouseY) {
        return mouseX >= getX() && mouseX < getX() + width
                && mouseY >= getY() && mouseY < getY() + height;
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        if (!expanded) {
            expanded = true;
            return;
        }

        int team = optionTeamAt(mouseX, mouseY);
        if (team >= 0) {
            screen.selectTeam(team);
            setMessage(TEAM_BANNERS[team].getHoverName());
        }
        expanded = false;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!active || !visible || button != 0) return false;
        if (!expanded) {
            if (!isInsideButton(mouseX, mouseY)) return false;
            onClick(mouseX, mouseY);
            return true;
        }
        if (!isInsidePanel(mouseX, mouseY)) return false;
        onClick(mouseX, mouseY);
        return true;
    }

    /**
     * 由 {@link TrulyScreen#mouseMoved} 转发：光标移到面板外就收起面板。
     *
     * <p>必须由光标事件驱动，不能放进 {@link #renderWidget}：渲染用的鼠标坐标
     * 取自上一轮事件轮询，可能比紧接着到达的点击坐标旧一帧，于是渲染帧会抢在
     * 点击之前把面板收掉，那次点击随即被 {@link #mouseClicked} 的 !expanded
     * 分支吞掉（该分支只认按钮本身），表现就是「点旗帜没反应」。</p>
     *
     * <p>光标事件与点击事件同源同序，所以「点击落在面板内」必然意味着最近一次
     * 光标事件也在面板内，两边不会互相打架；判定还外扩了
     * {@link #COLLAPSE_MARGIN} 像素，用来吸收抖动与轻微过冲。</p>
     *
     * <p>拖拽期间 {@code MouseHandler} 走的是 mouseDragged，因此把宠物拖进编队
     * 槽位的过程中不会因为光标离开面板而收起面板。</p>
     */
    void onMouseMoved(double mouseX, double mouseY) {
        if (!expanded) return;
        if (isInsidePanel(mouseX, mouseY, COLLAPSE_MARGIN)) return;
        collapse();
    }

    boolean isExpanded() {
        return expanded;
    }

    void collapse() {
        expanded = false;
    }

    private int teamAt(double mouseX, double mouseY) {
        if (mouseX >= getX() && mouseX < getX() + width
                && mouseY >= getY() && mouseY < getY() + height) {
            return screen.selectedTeamIndex();
        }
        return expanded ? optionTeamAt(mouseX, mouseY) : -1;
    }

    private int optionTeamAt(double mouseX, double mouseY) {
        int cell = cellAt(mouseX, mouseY);
        return cell >= 0 ? CELL_TEAMS[cell] : -1;
    }

    private int cellAt(double mouseX, double mouseY) {
        int relativeX = (int) Math.floor(mouseX) - panelX() - TEAM_SELECTOR_GRID_X;
        int relativeY = (int) Math.floor(mouseY) - panelY() - TEAM_SELECTOR_GRID_Y;
        if (relativeX < 0 || relativeX >= TEAM_SELECTOR_CELL_WIDTH * 3
                || relativeY < 0 || relativeY >= TEAM_SELECTOR_CELL_HEIGHT * 3) {
            return -1;
        }
        int column = relativeX / TEAM_SELECTOR_CELL_WIDTH;
        int row = relativeY / TEAM_SELECTOR_CELL_HEIGHT;
        return row * 3 + column;
    }

    /** 叠加在悬停旗帜上的原版容器界面槽位高亮。 */
    private void renderSlotHighlight(GuiGraphics graphics, int x, int y) {
        RenderSystem.disableDepthTest();
        RenderSystem.colorMask(true, true, true, false);
        graphics.fillGradient(x, y, x + 16, y + 16, -2130706433, -2130706433);
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.enableDepthTest();
    }

    private int panelX() {
        return getX() - TEAM_SELECTOR_GRID_X - TEAM_SELECTOR_CELL_WIDTH;
    }

    private int panelY() {
        return getY() - TEAM_SELECTOR_GRID_Y - TEAM_SELECTOR_CELL_HEIGHT;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narration) {
        defaultButtonNarrationText(narration);
    }
}

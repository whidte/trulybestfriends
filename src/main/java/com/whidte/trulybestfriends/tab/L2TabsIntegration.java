package com.whidte.trulybestfriends.tab;

import com.whidte.trulybestfriends.trulybestfriends;
import dev.xkmc.l2core.init.reg.simple.Reg;
import dev.xkmc.l2core.init.reg.simple.SR;
import dev.xkmc.l2core.init.reg.simple.Val;
import dev.xkmc.l2tabs.init.L2Tabs;
import dev.xkmc.l2tabs.tabs.core.FloatingButton;
import dev.xkmc.l2tabs.tabs.core.TabBase;
import dev.xkmc.l2tabs.tabs.core.TabManager;
import dev.xkmc.l2tabs.tabs.core.TabToken;
import dev.xkmc.l2tabs.tabs.core.TabType;
import dev.xkmc.l2tabs.tabs.inventory.InvTabData;
import dev.xkmc.l2tabs.tabs.inventory.ScreenWrapper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Items;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 隔离的 L2Tabs 集成层，现在只负责**顶部标签栏的「宠物」入口**。
 *
 * <p>侧标签（单项 / 队伍）已经改成自绘（{@link SideTabButton}），不再托管给 L2Tabs。
 * 原因：L2Tabs 3.0.5 的 {@code TabType.RIGHT} 贴图是 32x28 分片、首片左上角缺一格，
 * 而且基类只在选中时才画背景；换成 3.0.6 又得连带升级依赖。自绘之后两个分支共用同一份
 * 绘制代码与同一套贴图，外观、点击行为、悬浮提示都能保证一致，也不受运行时库版本影响。</p>
 */
public final class L2TabsIntegration {
    private static final Reg REG = new Reg(trulybestfriends.MODID);
    private static final SR<TabToken<?, ?>> TAB_REG = SR.of(REG, L2Tabs.TABS.reg());

    /** 顶部标签栏里的「宠物」入口。 */
    public static final Val<TabToken<InvTabData, TrulyTab>> TRULY_TAB = TAB_REG.reg(
            "pets", () -> L2Tabs.GROUP.registerTab(
                    () -> TrulyTab::new,
                    Component.translatable("tab.trulybestfriends.pets")));

    private L2TabsIntegration() {}

    /** 在 NeoForge 注册表仍处于开放状态时强制进行静态注册。 */
    public static void register() {}

    public static void validateRegistration() {
        if (TRULY_TAB.get() == null) {
            throw new IllegalStateException("The Truly Best Friends L2Tabs token was not registered");
        }
    }

    /** 顶部标签栏（背包 / 属性 / 饰品 / 宠物），沿用 L2Tabs 自己的分组。
     *  全屏模式下默认与小窗保持相同的左右相对位置（居中），仅在标签数量超出小窗容量时向左右对称拓展。 */
    public static TabManager<InvTabData> createTabManager(TrulyScreen screen) {
        int maxBaseX = Math.max(screen.leftPos, screen.leftPos + screen.imageWidth - TrulyConstants.COMPACT_WIDTH);
        int compactBaseX = screen.isFullscreenMode()
                ? Mth.clamp((screen.width - TrulyConstants.COMPACT_WIDTH) / 2, screen.leftPos, maxBaseX)
                : screen.leftPos;
        TabManager<InvTabData> manager = new TabManager<>(
                new ScreenWrapper(compactBaseX, screen.topPos, TrulyConstants.COMPACT_WIDTH, TrulyConstants.COMPACT_HEIGHT, screen),
                new InvTabData());

        List<TabBase<?, ?>> tabs = new ArrayList<>();
        List<FloatingButton> flipButtons = new ArrayList<>(2);
        manager.init((AbstractWidget widget) -> {
            if (widget instanceof TabBase<?, ?> tab) {
                tabs.add(tab);
            } else if (widget instanceof FloatingButton fb) {
                flipButtons.add(fb);
            }
            screen.addWidgetPublic(widget);
        }, TRULY_TAB.get());

        if (screen.isFullscreenMode()) {
            layoutFullscreenTabs(screen, manager, tabs, flipButtons);
        }

        screen.tabManager = manager;
        return manager;
    }

    private static void layoutFullscreenTabs(TrulyScreen screen, TabManager<InvTabData> manager,
                                             List<TabBase<?, ?>> tabs, List<FloatingButton> flipButtons) {
        int tabStep = TabType.ABOVE.width;
        int tabYOffset = TabType.ABOVE.getTabY(screen.imageHeight, 0);
        int compactCap = Math.max(1, L2Tabs.GROUP.max() - 1);
        if (tabs.size() <= compactCap) {
            return;
        }

        int maxSlots = Math.max(compactCap + 1, screen.imageWidth / tabStep);
        FloatingButton leftBtn = flipButtons.size() >= 1 ? flipButtons.get(0) : null;
        FloatingButton rightBtn = flipButtons.size() >= 2 ? flipButtons.get(1) : null;

        if (tabs.size() <= maxSlots) {
            int totalW = tabs.size() * tabStep;
            int startX = Mth.clamp((screen.width - totalW) / 2,
                    screen.leftPos, Math.max(screen.leftPos, screen.leftPos + screen.imageWidth - totalW));
            for (int i = 0; i < tabs.size(); i++) {
                TabBase<?, ?> tab = tabs.get(i);
                tab.page = 0;
                tab.setXRef(() -> startX, i * tabStep);
                tab.setYRef(() -> screen.topPos, tabYOffset);
                tab.visible = true;
            }
            manager.tabPage = 0;
            setMaxPages(manager, 1);
            if (leftBtn != null) leftBtn.visible = false;
            if (rightBtn != null) rightBtn.visible = false;
            return;
        }

        int totalW = maxSlots * tabStep;
        int startX = Mth.clamp((screen.width - totalW) / 2,
                screen.leftPos, Math.max(screen.leftPos, screen.leftPos + screen.imageWidth - totalW));
        int slot = 0;
        int curPage = 0;
        for (int i = 0; i < tabs.size(); i++) {
            if (i > 0 && slot == 0) {
                slot++;
            }
            TabBase<?, ?> tab = tabs.get(i);
            tab.page = curPage;
            tab.setXRef(() -> startX, slot * tabStep);
            tab.setYRef(() -> screen.topPos, tabYOffset);
            if (tab.token == manager.selected) {
                manager.tabPage = curPage;
            }
            slot++;
            if (slot == maxSlots - 1) {
                slot = 0;
                curPage++;
            }
        }
        int totalPages = slot == 0 ? curPage : curPage + 1;
        if (leftBtn != null) {
            leftBtn.setXRef(() -> startX, 3);
            leftBtn.setYRef(() -> screen.topPos, -23);
        }
        if (rightBtn != null) {
            rightBtn.setXRef(() -> startX, (maxSlots - 1) * tabStep + 3);
            rightBtn.setYRef(() -> screen.topPos, -23);
        }
        setMaxPages(manager, totalPages);
        updateVisibility(manager, tabs, leftBtn, rightBtn, totalPages);
    }

    private static void setMaxPages(TabManager<?> manager, int maxPages) {
        try {
            Field f = TabManager.class.getDeclaredField("maxPages");
            f.setAccessible(true);
            f.setInt(manager, maxPages);
        } catch (ReflectiveOperationException ignored) {
        }
    }

    private static void updateVisibility(TabManager<?> manager, List<TabBase<?, ?>> tabs,
                                         FloatingButton leftBtn, FloatingButton rightBtn, int totalPages) {
        try {
            Method m = TabManager.class.getDeclaredMethod("updateVisibility");
            m.setAccessible(true);
            m.invoke(manager);
        } catch (ReflectiveOperationException ignored) {
            for (TabBase<?, ?> tab : tabs) {
                tab.visible = tab.page == manager.tabPage;
            }
            if (leftBtn != null) leftBtn.visible = manager.tabPage > 0;
            if (rightBtn != null) rightBtn.visible = manager.tabPage < totalPages - 1;
        }
    }

    /** 顶部「宠物」入口，点击回到单项页。 */
    public static final class TrulyTab extends TabBase<InvTabData, TrulyTab> {
        public TrulyTab(int index, TabToken<InvTabData, TrulyTab> token,
                        TabManager<InvTabData> manager, Component title) {
            super(index, token, manager, title);
        }

        @Override
        public void onTabClicked() {
            UUID selected = Minecraft.getInstance().screen instanceof TrulyScreen ts
                    ? ts.getSelectedUuid() : null;
            Minecraft.getInstance().setScreen(new TrulyScreen(getMessage(), selected, false));
        }

        @Override
        protected void renderIcon(GuiGraphics graphics) {
            graphics.renderItem(Items.LEAD.getDefaultInstance(), getX() + 5, getY() + 8);
        }
    }
}

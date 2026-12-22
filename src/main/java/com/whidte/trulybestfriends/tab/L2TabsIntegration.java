package com.whidte.trulybestfriends.tab;

import dev.xkmc.l2tabs.tabs.core.BaseTab;
import dev.xkmc.l2tabs.tabs.core.FloatingButton;
import dev.xkmc.l2tabs.tabs.core.TabManager;
import dev.xkmc.l2tabs.tabs.core.TabRegistry;
import dev.xkmc.l2tabs.tabs.core.TabToken;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 隔离的 L2Tabs 集成层。
 * 仅在运行时存在 L2Tabs 时通过 Class.forName 加载。
 * 不存在时，模组通过按键绑定正常工作。
 */
public class L2TabsIntegration {

    public static TabToken<TrulyTabL2> TRULY_TAB;

    public static void register() {
        TRULY_TAB = TabRegistry.registerTab(500, TrulyTabL2::new,
                () -> Items.LEAD,
                Component.translatable("tab.trulybestfriends.pets"));
    }

    /**
     * 为 TrulyScreen 创建并初始化 TabManager，使 L2Tabs
     * 标签栏（物品栏、属性、饰品等）显示在宠物面板之上。
     * 全屏模式下默认与小窗保持相同的左右相对位置（居中），仅在标签数量超出小窗容量时向左右对称拓展。
     */
    public static TabManager createTabManager(TrulyScreen screen) {
        TabManager manager = new TabManager(screen);
        List<BaseTab<?>> tabs = new ArrayList<>();
        List<FloatingButton> flipButtons = new ArrayList<>(2);
        manager.init((AbstractWidget widget) -> {
            if (widget instanceof BaseTab<?> tab) {
                tabs.add(tab);
            } else if (widget instanceof FloatingButton fb) {
                flipButtons.add(fb);
            }
            screen.addWidgetPublic(widget);
        }, TRULY_TAB);

        if (screen.isFullscreenMode()) {
            layoutFullscreenTabs(screen, manager, tabs, flipButtons);
        }

        screen.tabManager = manager;
        return manager;
    }

    private static void layoutFullscreenTabs(TrulyScreen screen, TabManager manager,
                                             List<BaseTab<?>> tabs, List<FloatingButton> flipButtons) {
        final int tabStep = 26;
        final int tabYOffset = -28;
        final int compactCap = 6;
        FloatingButton leftBtn = flipButtons.size() >= 1 ? flipButtons.get(0) : null;
        FloatingButton rightBtn = flipButtons.size() >= 2 ? flipButtons.get(1) : null;

        if (tabs.size() <= compactCap) {
            int maxBaseX = Math.max(screen.leftPos, screen.leftPos + screen.imageWidth - TrulyConstants.COMPACT_WIDTH);
            int compactBaseX = Mth.clamp((screen.width - TrulyConstants.COMPACT_WIDTH) / 2, screen.leftPos, maxBaseX);
            for (int i = 0; i < tabs.size(); i++) {
                BaseTab<?> tab = tabs.get(i);
                tab.setXRef(() -> compactBaseX, i * tabStep);
                tab.setYRef(() -> screen.topPos, tabYOffset);
            }
            if (leftBtn != null) {
                leftBtn.setXRef(() -> compactBaseX, 3);
                leftBtn.setYRef(() -> screen.topPos, -23);
            }
            if (rightBtn != null) {
                rightBtn.setXRef(() -> compactBaseX, 159);
                rightBtn.setYRef(() -> screen.topPos, -23);
            }
            return;
        }

        int maxSlots = Math.max(compactCap + 1, screen.imageWidth / tabStep);
        if (tabs.size() <= maxSlots) {
            int totalW = tabs.size() * tabStep;
            int startX = Mth.clamp((screen.width - totalW) / 2,
                    screen.leftPos, Math.max(screen.leftPos, screen.leftPos + screen.imageWidth - totalW));
            for (int i = 0; i < tabs.size(); i++) {
                BaseTab<?> tab = tabs.get(i);
                tab.page = 0;
                tab.setXRef(() -> startX, i * tabStep);
                tab.setYRef(() -> screen.topPos, tabYOffset);
                tab.visible = true;
            }
            manager.tabPage = 0;
            manager.maxPages = 1;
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
            BaseTab<?> tab = tabs.get(i);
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
        manager.maxPages = totalPages;
        updateVisibility(manager, tabs, leftBtn, rightBtn, totalPages);
    }

    private static void updateVisibility(TabManager manager, List<BaseTab<?>> tabs,
                                         FloatingButton leftBtn, FloatingButton rightBtn, int totalPages) {
        try {
            Method m = TabManager.class.getDeclaredMethod("updateVisibility");
            m.setAccessible(true);
            m.invoke(manager);
        } catch (ReflectiveOperationException ignored) {
            for (BaseTab<?> tab : tabs) {
                tab.visible = tab.page == manager.tabPage;
            }
            if (leftBtn != null) leftBtn.visible = manager.tabPage > 0;
            if (rightBtn != null) rightBtn.visible = manager.tabPage < totalPages - 1;
        }
    }

    public static class TrulyTabL2 extends BaseTab<TrulyTabL2> {

        public TrulyTabL2(TabToken<TrulyTabL2> token, TabManager manager, ItemStack stack, Component title) {
            super(token, manager, stack, title);
        }

        @Override
        public void onTabClicked() {
            UUID selected = Minecraft.getInstance().screen instanceof TrulyScreen ts
                    ? ts.getSelectedUuid() : null;
            Minecraft.getInstance().setScreen(new TrulyScreen(this.getMessage(), selected, false));
        }
    }
}

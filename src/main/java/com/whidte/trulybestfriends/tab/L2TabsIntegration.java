package com.whidte.trulybestfriends.tab;

import com.whidte.trulybestfriends.trulybestfriends;
import dev.xkmc.l2core.init.reg.simple.Reg;
import dev.xkmc.l2core.init.reg.simple.SR;
import dev.xkmc.l2core.init.reg.simple.Val;
import dev.xkmc.l2tabs.init.L2Tabs;
import dev.xkmc.l2tabs.tabs.core.TabBase;
import dev.xkmc.l2tabs.tabs.core.TabManager;
import dev.xkmc.l2tabs.tabs.core.TabToken;
import dev.xkmc.l2tabs.tabs.inventory.InvTabData;
import dev.xkmc.l2tabs.tabs.inventory.ScreenWrapper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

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

    /** 顶部标签栏（背包 / 属性 / 饰品 / 宠物），沿用 L2Tabs 自己的分组。 */
    public static TabManager<InvTabData> createTabManager(TrulyScreen screen) {
        TabManager<InvTabData> manager = new TabManager<>(ScreenWrapper.of(screen), new InvTabData());
        manager.init(screen::addWidgetPublic, TRULY_TAB.get());
        screen.tabManager = manager;
        return manager;
    }

    /** 顶部「宠物」入口，点击回到单项页。 */
    public static final class TrulyTab extends TabBase<InvTabData, TrulyTab> {
        public TrulyTab(int index, TabToken<InvTabData, TrulyTab> token,
                        TabManager<InvTabData> manager, Component title) {
            super(index, token, manager, title);
        }

        @Override
        public void onTabClicked() {
            Minecraft.getInstance().setScreen(new TrulyScreen(getMessage(), null, false));
        }

        @Override
        protected void renderIcon(GuiGraphics graphics) {
            graphics.renderItem(Items.LEAD.getDefaultInstance(), getX() + 5, getY() + 8);
        }
    }
}

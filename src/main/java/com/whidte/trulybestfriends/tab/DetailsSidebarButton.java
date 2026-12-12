package com.whidte.trulybestfriends.tab;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import static com.whidte.trulybestfriends.tab.TrulyConstants.*;

/** 列表控制栏左侧的详情侧边栏开关按钮，外观尺寸与排序开关一致。 */
class DetailsSidebarButton extends IconNavigationButton {
    DetailsSidebarButton(int x, int y, TrulyScreen screen) {
        super(x, y, DETAILS_BUTTON_SIZE, DETAILS_BUTTON_SIZE, BORDER_10, screen, label(screen.isDetailsSidebarOpen()));
    }

    private static Component label(boolean open) {
        return Component.translatable(open
                ? "trulybestfriends.sidebar.close"
                : "trulybestfriends.sidebar.open");
    }

    @Override
    protected ResourceLocation currentIcon() {
        return screen.isDetailsSidebarOpen() ? SIDEBAR_CLOSE_ICON : SIDEBAR_OPEN_ICON;
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        screen.toggleDetailsSidebar();
        setMessage(label(screen.isDetailsSidebarOpen()));
    }
}

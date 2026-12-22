package com.whidte.trulybestfriends.tab;

import com.whidte.trulybestfriends.network.PetTeamData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 八支队伍各自使用的旗帜物品。
 *
 * <p>队伍选择面板与右侧「队伍」标签页图标共用同一份映射，
 * 顺序与 {@link PetTeamData#TEAM_COLORS} 一一对应。</p>
 */
final class TeamBanners {
    private static final ItemStack[] BANNERS = {
            new ItemStack(Items.WHITE_BANNER),
            new ItemStack(Items.PURPLE_BANNER),
            new ItemStack(Items.RED_BANNER),
            new ItemStack(Items.BLUE_BANNER),
            new ItemStack(Items.GREEN_BANNER),
            new ItemStack(Items.BLACK_BANNER),
            new ItemStack(Items.ORANGE_BANNER),
            new ItemStack(Items.YELLOW_BANNER)
    };

    private TeamBanners() {}

    /** 按队伍序号取旗帜；越界时回退到第一支队伍，与 {@link PetTeamData#TEAM_COLORS} 的兜底一致。 */
    static ItemStack forIndex(int index) {
        if (index < 0 || index >= BANNERS.length) return BANNERS[0];
        return BANNERS[index];
    }

    /** 按队伍颜色名取旗帜；未知颜色回退到第一支队伍。 */
    static ItemStack forColor(String color) {
        int index = PetTeamData.TEAM_COLORS.indexOf(color);
        return forIndex(index);
    }
}

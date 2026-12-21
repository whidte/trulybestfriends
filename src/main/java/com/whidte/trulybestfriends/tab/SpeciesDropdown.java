package com.whidte.trulybestfriends.tab;

import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/** 紧凑的物种选择器，其尺寸保证不会超出下方列表面板。 */
final class SpeciesDropdown extends CompactDropdown<String> {
    /** 展开列表变为可滚动之前最多显示的物种数量。 */
    static final int MAX_VISIBLE_SPECIES = 6;

    SpeciesDropdown(int x, int y, int width, int height, TrulyScreen screen,
                    List<String> options, String selected,
                    Function<String, Component> labelProvider,
                    Consumer<String> selectionHandler) {
        super(x, y, width, height, screen, options, selected, MAX_VISIBLE_SPECIES + 1, true,
                labelProvider, selectionHandler);
    }

    static int visibleOptionCount(int optionCount) {
        return Math.min(optionCount, MAX_VISIBLE_SPECIES + 1);
    }

    static int maxScrollOffset(int optionCount) {
        return Math.max(0, optionCount - visibleOptionCount(optionCount));
    }
}

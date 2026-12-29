package com.whidte.trulybestfriends.api.client;

import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Client-side registry for Truly Best Friends Forever GUI extensions.
 */
public final class TrulyBestFriendsClientApi {
    private static final CopyOnWriteArrayList<TrulySideTabExtension> SIDE_TABS = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<PetAttributeRowOverlay> ROW_OVERLAYS = new CopyOnWriteArrayList<>();
    private static final Set<String> NON_VISUAL_KEYS = ConcurrentHashMap.newKeySet();

    private TrulyBestFriendsClientApi() {
    }

    public static void registerSideTab(TrulySideTabExtension tab) {
        if (tab == null || tab.id() == null) return;
        SIDE_TABS.removeIf(existing -> existing.id().equals(tab.id()));
        SIDE_TABS.add(tab);
    }

    public static List<TrulySideTabExtension> getSideTabs() {
        return Collections.unmodifiableList(SIDE_TABS);
    }

    @Nullable
    public static TrulySideTabExtension findSideTab(@Nullable ResourceLocation id) {
        if (id == null) return null;
        for (TrulySideTabExtension tab : SIDE_TABS) {
            if (id.equals(tab.id())) return tab;
        }
        return null;
    }

    public static void registerAttributeRowOverlay(PetAttributeRowOverlay overlay) {
        if (overlay == null) return;
        ROW_OVERLAYS.addIfAbsent(overlay);
    }

    public static List<PetAttributeRowOverlay> getAttributeRowOverlays() {
        return Collections.unmodifiableList(ROW_OVERLAYS);
    }

    public static boolean shouldForceShowZeroAttribute(ResourceLocation attributeId) {
        if (attributeId == null) return false;
        for (PetAttributeRowOverlay overlay : ROW_OVERLAYS) {
            if (overlay.forceShowZeroAttribute(attributeId)) return true;
        }
        return false;
    }

    public static void registerNonVisualUpdateKey(String nbtKey) {
        if (nbtKey != null && !nbtKey.isEmpty()) {
            NON_VISUAL_KEYS.add(nbtKey);
        }
    }

    public static boolean isNonVisualUpdateKey(String nbtKey) {
        return nbtKey != null && NON_VISUAL_KEYS.contains(nbtKey);
    }
}

package com.whidte.trulybestfriends.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Jade（11.13.3+）可选客户端兼容层（Forge 1.20.1）：反射调用 Jade 原生实体提示收集与渲染管线。
 */
public final class JadeCompat {
    private static final String JADE = "snownee.jade.";

    private static volatile boolean initialized;
    private static boolean loaded;

    private static Constructor<?> builderCtor, tooltipCtor, rendererCtor;
    private static Method builderLevelMethod, builderPlayerMethod, builderEntityMethod, builderHitMethod,
            builderServerDataMethod, builderServerConnectedMethod, builderShowDetailsMethod, builderBuildMethod,
            registrationInstanceMethod, getAccessorHandlerMethod, handlerGatherComponentsMethod, handlerGetIconMethod,
            tooltipSizeMethod, setCurrentUidMethod, providerGetUidMethod,
            themeHelperGetMethod, themeHelperThemeMethod,
            rendererSetPaddingFromThemeMethod, rendererSetIconMethod, rendererRecalculateSizeMethod,
            rendererGetSizeMethod, rendererDrawMethod,
            mutableGetMethod, mutableSetMethod, overlayDrawTooltipBoxMethod,
            wailaConfigGetMethod, wailaConfigGetOverlayMethod, overlayConfigGetSquareMethod;
    private static Class<?> entityAccessorClass;
    private static Object elementHelperInstance, overlayThemeMutableObj;

    private static final Map<UUID, CachedRenderer> RENDERER_CACHE = new HashMap<>();

    private JadeCompat() {}

    private static Class<?> cls(String suffix) throws ClassNotFoundException {
        return Class.forName(JADE + suffix);
    }

    private static void init() {
        if (initialized) return;
        synchronized (JadeCompat.class) {
            if (initialized) return;
            initialized = true;
            try {
                if (ModList.get() == null || !ModList.get().isLoaded("jade")) return;
            } catch (Throwable ignored) {
                return;
            }
            try {
                Class<?> builderCls = cls("impl.EntityAccessorImpl$Builder");
                builderCtor = builderCls.getConstructor();
                builderLevelMethod = builderCls.getMethod("level", Level.class);
                builderPlayerMethod = builderCls.getMethod("player", Player.class);
                builderEntityMethod = builderCls.getMethod("entity", Supplier.class);
                builderHitMethod = builderCls.getMethod("hit", Supplier.class);
                builderServerDataMethod = builderCls.getMethod("serverData", CompoundTag.class);
                builderServerConnectedMethod = builderCls.getMethod("serverConnected", boolean.class);
                builderShowDetailsMethod = builderCls.getMethod("showDetails", boolean.class);
                builderBuildMethod = builderCls.getMethod("build");

                entityAccessorClass = cls("api.EntityAccessor");
                Class<?> regCls = cls("impl.WailaClientRegistration");
                registrationInstanceMethod = regCls.getMethod("instance");
                getAccessorHandlerMethod = regCls.getMethod("getAccessorHandler", Class.class);

                Class<?> handlerCls = cls("api.Accessor$ClientHandler");
                Class<?> accessorCls = cls("api.Accessor");
                handlerGatherComponentsMethod = handlerCls.getMethod("gatherComponents", accessorCls, Function.class);
                handlerGetIconMethod = handlerCls.getMethod("getIcon", accessorCls);

                Class<?> tooltipCls = cls("impl.Tooltip");
                tooltipCtor = tooltipCls.getConstructor();
                tooltipSizeMethod = tooltipCls.getMethod("size");

                Class<?> elemHelperCls = cls("impl.ui.ElementHelper");
                elementHelperInstance = elemHelperCls.getField("INSTANCE").get(null);
                setCurrentUidMethod = elemHelperCls.getMethod("setCurrentUid", ResourceLocation.class);
                providerGetUidMethod = cls("api.IJadeProvider").getMethod("getUid");

                Class<?> themeHelperCls = cls("api.theme.IThemeHelper");
                themeHelperGetMethod = themeHelperCls.getMethod("get");
                themeHelperThemeMethod = themeHelperCls.getMethod("theme");

                Class<?> rendererCls = cls("overlay.TooltipRenderer");
                rendererCtor = rendererCls.getConstructor(tooltipCls, boolean.class);
                rendererSetPaddingFromThemeMethod = rendererCls.getMethod("setPaddingFromTheme", cls("api.theme.Theme"));
                rendererSetIconMethod = rendererCls.getMethod("setIcon", cls("api.ui.IElement"));
                rendererRecalculateSizeMethod = rendererCls.getMethod("recalculateSize");
                rendererGetSizeMethod = rendererCls.getMethod("getSize");
                rendererDrawMethod = rendererCls.getMethod("draw", GuiGraphics.class);

                Class<?> overlayCls = cls("overlay.OverlayRenderer");
                overlayThemeMutableObj = overlayCls.getField("theme").get(null);
                mutableGetMethod = overlayThemeMutableObj.getClass().getMethod("getValue");
                mutableSetMethod = overlayThemeMutableObj.getClass().getMethod("setValue", Object.class);
                overlayDrawTooltipBoxMethod = overlayCls.getMethod("drawTooltipBox",
                        GuiGraphics.class, int.class, int.class, int.class, int.class, float.class, boolean.class, rendererCls);

                try {
                    Class<?> wailaConfigCls = cls("api.config.IWailaConfig");
                    wailaConfigGetMethod = wailaConfigCls.getMethod("get");
                    wailaConfigGetOverlayMethod = wailaConfigCls.getMethod("getOverlay");
                    overlayConfigGetSquareMethod = cls("api.config.IWailaConfig$IConfigOverlay").getMethod("getSquare");
                } catch (Throwable ignored) {
                    wailaConfigGetMethod = null;
                }

                loaded = true;
                trulybestfriends.LOGGER.info("JadeCompat: Jade detected, native squad tooltip enabled.");
            } catch (Throwable e) {
                loaded = false;
                trulybestfriends.LOGGER.warn("JadeCompat: failed to initialize Jade reflection hooks: {}", e.toString());
            }
        }
    }

    public static boolean isLoaded() {
        init();
        return loaded;
    }

    public static void clearCache() {
        RENDERER_CACHE.clear();
    }

    /** 为指定宠物构建并渲染 Jade 原生悬浮提示框；未安装 Jade 或构建失败时返回 {@code false}。 */
    public static boolean renderEntityTooltip(
            GuiGraphics g, UUID petUuid, @Nullable LivingEntity previewEntity, @Nullable CompoundTag nbt,
            int mouseX, int mouseY, int screenWidth, int screenHeight) {
        if (!isLoaded() || petUuid == null || previewEntity == null) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return false;

        boolean shiftDown = Screen.hasShiftDown();
        try {
            CachedRenderer cached = RENDERER_CACHE.get(petUuid);
            if (cached == null || cached.nbtRef != nbt || cached.shiftDown != shiftDown) {
                cached = buildRenderer(mc, previewEntity, nbt, shiftDown);
                RENDERER_CACHE.put(petUuid, cached);
            }
            if (cached.renderer == null) return false;

            Vec2 size = (Vec2) rendererGetSizeMethod.invoke(cached.renderer);
            if (size == null || size.x <= 0f || size.y <= 0f) return false;

            int w = Mth.ceil(size.x), h = Mth.ceil(size.y);
            int rx = mouseX + 12 + w + 4 > screenWidth ? mouseX - 12 - w : mouseX + 12;
            rx = Mth.clamp(rx, 4, Math.max(4, screenWidth - w - 4));
            int ry = Mth.clamp(mouseY - 12, 4, Math.max(4, screenHeight - h - 4));

            boolean square = isSquareOverlay();
            Object previousTheme = mutableGetMethod.invoke(overlayThemeMutableObj);
            g.pose().pushPose();
            try {
                if (cached.theme != null) mutableSetMethod.invoke(overlayThemeMutableObj, cached.theme);
                g.pose().translate(rx, ry, 400.0F);
                RenderSystem.enableBlend();
                overlayDrawTooltipBoxMethod.invoke(null, g, 0, 0, w, h, 1.0F, square, cached.renderer);
                RenderSystem.enableBlend();
                rendererDrawMethod.invoke(cached.renderer, g);
                g.flush();
            } finally {
                mutableSetMethod.invoke(overlayThemeMutableObj, previousTheme);
                g.pose().popPose();
            }
            return true;
        } catch (Throwable e) {
            trulybestfriends.LOGGER.debug("JadeCompat.renderEntityTooltip failed: {}", e.toString());
            return false;
        }
    }

    private static CachedRenderer buildRenderer(Minecraft mc, LivingEntity previewEntity,
                                                @Nullable CompoundTag nbt, boolean shiftDown) throws Throwable {
        Object handler = getAccessorHandlerMethod.invoke(registrationInstanceMethod.invoke(null), entityAccessorClass);
        if (handler == null) return new CachedRenderer(nbt, shiftDown, null, null);

        Object builder = builderCtor.newInstance();
        builderLevelMethod.invoke(builder, mc.level);
        builderPlayerMethod.invoke(builder, mc.player);
        builderEntityMethod.invoke(builder, (Supplier<LivingEntity>) () -> previewEntity);
        builderHitMethod.invoke(builder, (Supplier<EntityHitResult>) () -> new EntityHitResult(previewEntity));
        builderServerDataMethod.invoke(builder, nbt != null ? nbt.copy() : new CompoundTag());
        builderServerConnectedMethod.invoke(builder, true);
        builderShowDetailsMethod.invoke(builder, shiftDown);
        Object accessor = builderBuildMethod.invoke(builder);

        Object tooltip = tooltipCtor.newInstance();
        Function<Object, Object> collector = provider -> {
            if (provider == null) return null;
            try {
                setCurrentUidMethod.invoke(elementHelperInstance, providerGetUidMethod.invoke(provider));
                return tooltip;
            } catch (Throwable t) {
                throw new RuntimeException(t);
            }
        };
        handlerGatherComponentsMethod.invoke(handler, accessor, collector);
        if ((int) tooltipSizeMethod.invoke(tooltip) <= 0) return new CachedRenderer(nbt, shiftDown, null, null);

        Object theme = themeHelperThemeMethod.invoke(themeHelperGetMethod.invoke(null));
        Object renderer = rendererCtor.newInstance(tooltip, true);
        rendererSetPaddingFromThemeMethod.invoke(renderer, theme);
        Object icon = handlerGetIconMethod.invoke(handler, accessor);
        if (icon != null) rendererSetIconMethod.invoke(renderer, icon);
        rendererRecalculateSizeMethod.invoke(renderer);
        return new CachedRenderer(nbt, shiftDown, renderer, theme);
    }

    private static boolean isSquareOverlay() {
        if (wailaConfigGetMethod == null) return false;
        try {
            Object cfg = wailaConfigGetMethod.invoke(null);
            return (boolean) overlayConfigGetSquareMethod.invoke(wailaConfigGetOverlayMethod.invoke(cfg));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private record CachedRenderer(@Nullable CompoundTag nbtRef, boolean shiftDown,
                                  @Nullable Object renderer, @Nullable Object theme) {}
}

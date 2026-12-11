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
import net.neoforged.fml.ModList;

import javax.annotation.Nullable;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Jade（15.10.4+）可选客户端兼容层（NeoForge 1.21.1）：反射调用 Jade 原生实体提示收集与渲染管线。
 */
public final class JadeCompat {
    private static final String JADE = "snownee.jade.";

    private static volatile boolean initialized;
    private static boolean loaded;

    private static Constructor<?> builderCtor, tooltipCtor, boxElementCtor;
    private static Method builderLevelMethod, builderPlayerMethod, builderEntityMethod, builderHitMethod,
            builderServerDataMethod, builderServerConnectedMethod, builderShowDetailsMethod, builderBuildMethod,
            registrationInstanceMethod, getAccessorHandlerMethod, handlerGatherComponentsMethod, handlerGetIconMethod,
            tooltipSizeMethod, setCurrentUidMethod, providerGetUidMethod,
            themeHelperGetMethod, themeHelperThemeMethod, boxSetThemeIconMethod, boxGetSizeMethod, boxRenderMethod;
    private static Class<?> entityAccessorClass;
    private static Object elementHelperInstance;
    private static Field themeTooltipStyleField;

    private static final Map<UUID, CachedBox> BOX_CACHE = new HashMap<>();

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

                Class<?> handlerCls = cls("api.AccessorClientHandler");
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
                Class<?> themeCls = cls("api.theme.Theme");
                themeTooltipStyleField = themeCls.getField("tooltipStyle");

                Class<?> boxCls = cls("impl.ui.BoxElement");
                boxElementCtor = boxCls.getConstructor(tooltipCls, cls("api.ui.BoxStyle"));
                boxSetThemeIconMethod = boxCls.getMethod("setThemeIcon", cls("api.ui.IElement"), themeCls);
                boxGetSizeMethod = boxCls.getMethod("getSize");
                boxRenderMethod = boxCls.getMethod("render", GuiGraphics.class, float.class, float.class, float.class, float.class);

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
        BOX_CACHE.clear();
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
            CachedBox cached = BOX_CACHE.get(petUuid);
            Object box;
            if (cached != null && cached.nbtRef == nbt && cached.shiftDown == shiftDown) {
                box = cached.box;
            } else {
                box = buildBoxElement(mc, previewEntity, nbt, shiftDown);
                BOX_CACHE.put(petUuid, new CachedBox(nbt, shiftDown, box));
            }
            if (box == null) return false;

            Vec2 size = (Vec2) boxGetSizeMethod.invoke(box);
            if (size == null || size.x <= 0f || size.y <= 0f) return false;

            int w = Mth.ceil(size.x), h = Mth.ceil(size.y);
            int rx = mouseX + 12 + w + 4 > screenWidth ? mouseX - 12 - w : mouseX + 12;
            rx = Mth.clamp(rx, 4, Math.max(4, screenWidth - w - 4));
            int ry = Mth.clamp(mouseY - 12, 4, Math.max(4, screenHeight - h - 4));

            g.pose().pushPose();
            try {
                g.pose().translate(rx, ry, 400.0F);
                RenderSystem.enableBlend();
                boxRenderMethod.invoke(box, g, 0.0F, 0.0F, size.x, size.y);
                g.flush();
            } finally {
                g.pose().popPose();
            }
            return true;
        } catch (Throwable e) {
            trulybestfriends.LOGGER.debug("JadeCompat.renderEntityTooltip failed: {}", e.toString());
            return false;
        }
    }

    @Nullable
    private static Object buildBoxElement(Minecraft mc, LivingEntity previewEntity,
                                        @Nullable CompoundTag nbt, boolean shiftDown) throws Throwable {
        Object handler = getAccessorHandlerMethod.invoke(registrationInstanceMethod.invoke(null), entityAccessorClass);
        if (handler == null) return null;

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
        if ((int) tooltipSizeMethod.invoke(tooltip) <= 0) return null;

        Object theme = themeHelperThemeMethod.invoke(themeHelperGetMethod.invoke(null));
        Object box = boxElementCtor.newInstance(tooltip, themeTooltipStyleField.get(theme));
        Object icon = handlerGetIconMethod.invoke(handler, accessor);
        if (icon != null) boxSetThemeIconMethod.invoke(box, icon, theme);
        return box;
    }

    private record CachedBox(@Nullable CompoundTag nbtRef, boolean shiftDown, @Nullable Object box) {}
}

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
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Jade（15.10.4+）可选客户端兼容层（NeoForge 1.21.1）：
 * 仅收集并渲染 Jade 的纯实体信息内容，不使用 Jade 自身的背景框、透明度或左侧图标。
 */
public final class JadeCompat {
    private static final String JADE = "snownee.jade.";

    private static volatile boolean initialized;
    private static boolean loaded;

    private static Constructor<?> builderCtor, tooltipCtor, boxElementCtor;
    private static Method builderLevelMethod, builderPlayerMethod, builderEntityMethod, builderHitMethod,
            builderServerDataMethod, builderServerConnectedMethod, builderShowDetailsMethod, builderBuildMethod,
            registrationInstanceMethod, getAccessorHandlerMethod, handlerGatherComponentsMethod,
            tooltipSizeMethod, setCurrentUidMethod, providerGetUidMethod,
            boxSetPaddingMethod, boxGetCachedSizeMethod, boxRenderMethod;
    private static Class<?> entityAccessorClass;
    private static Object elementHelperInstance, transparentBoxStyle;
    private static Object[] screenDirections;

    private static final Map<UUID, CachedContent> CONTENT_CACHE = new HashMap<>();

    private JadeCompat() {}

    public record Content(Object box, Vec2 size) {
        public int width() { return Mth.ceil(size.x); }
        public int height() { return Mth.ceil(size.y); }

        public void render(GuiGraphics g, int x, int y) {
            g.pose().pushPose();
            try {
                g.pose().translate(x, y, 0.0F);
                RenderSystem.enableBlend();
                boxRenderMethod.invoke(box, g, 0.0F, 0.0F, size.x, size.y);
                g.flush();
            } catch (Throwable e) {
                trulybestfriends.LOGGER.debug("JadeCompat.Content.render failed: {}", e.toString());
            } finally {
                g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
                g.pose().popPose();
            }
        }
    }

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

                Class<?> tooltipCls = cls("impl.Tooltip");
                tooltipCtor = tooltipCls.getConstructor();
                tooltipSizeMethod = tooltipCls.getMethod("size");

                Class<?> elemHelperCls = cls("impl.ui.ElementHelper");
                elementHelperInstance = elemHelperCls.getField("INSTANCE").get(null);
                setCurrentUidMethod = elemHelperCls.getMethod("setCurrentUid", ResourceLocation.class);
                providerGetUidMethod = cls("api.IJadeProvider").getMethod("getUid");

                Class<?> boxStyleCls = cls("api.ui.BoxStyle");
                transparentBoxStyle = boxStyleCls.getMethod("getTransparent").invoke(null);
                Class<?> screenDirectionCls = cls("api.ui.ScreenDirection");
                screenDirections = screenDirectionCls.getEnumConstants();

                Class<?> boxCls = cls("impl.ui.BoxElement");
                boxElementCtor = boxCls.getConstructor(tooltipCls, boxStyleCls);
                boxSetPaddingMethod = boxCls.getMethod("setPadding", screenDirectionCls, int.class);
                boxGetCachedSizeMethod = boxCls.getMethod("getCachedSize");
                boxRenderMethod = boxCls.getMethod("render", GuiGraphics.class, float.class, float.class, float.class, float.class);

                loaded = true;
                trulybestfriends.LOGGER.info("JadeCompat: Jade detected, info-only squad tooltip enabled.");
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
        CONTENT_CACHE.clear();
    }

    /** 为指定宠物收集并构建 Jade 纯信息内容（无背景、无图标）；未安装 Jade 或构建失败时返回 {@code null}。 */
    @Nullable
    public static Content getEntityContent(UUID petUuid, @Nullable LivingEntity previewEntity, @Nullable CompoundTag nbt) {
        if (!isLoaded() || petUuid == null || previewEntity == null) return null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return null;

        boolean shiftDown = Screen.hasShiftDown();
        try {
            CachedContent cached = CONTENT_CACHE.get(petUuid);
            if (cached != null && cached.nbtRef == nbt && cached.shiftDown == shiftDown) {
                return cached.content;
            }
            Content content = buildContent(mc, previewEntity, nbt, shiftDown);
            CONTENT_CACHE.put(petUuid, new CachedContent(nbt, shiftDown, content));
            return content;
        } catch (Throwable e) {
            trulybestfriends.LOGGER.debug("JadeCompat.getEntityContent failed: {}", e.toString());
            return null;
        }
    }

    @Nullable
    private static Content buildContent(Minecraft mc, LivingEntity previewEntity,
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

        Object box = boxElementCtor.newInstance(tooltip, transparentBoxStyle);
        if (screenDirections != null) {
            for (Object dir : screenDirections) {
                boxSetPaddingMethod.invoke(box, dir, 0);
            }
        }
        Vec2 size = (Vec2) boxGetCachedSizeMethod.invoke(box);
        if (size == null || size.x <= 0f || size.y <= 0f) return null;
        return new Content(box, size);
    }

    private record CachedContent(@Nullable CompoundTag nbtRef, boolean shiftDown, @Nullable Content content) {}
}

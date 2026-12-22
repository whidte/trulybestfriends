package com.whidte.trulybestfriends.compat;

import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Xaero's World Map 反射桥（兼容 xaeroworldmap 1.47.0，1.20.1 与 1.21.1 一致）：
 * 打开地图并定位到目标维度的原始方块坐标 (x, z)。
 *
 * <p>关键约束：相机坐标本身就是当前显示维度的方块坐标，绝不可再除 {@code playerDimDiv}；
 * 定位前需关闭 static 的 {@code attachedCamera} 并将 {@code shouldResetCameraPos} 置 false，
 * 同时对齐 {@code prevPlayerDimDiv}，防止异步切维完成后首帧 render 把相机拽回玩家。</p>
 */
public final class XaeroWorldMapCompat {

    private static final int SETTLE_ATTEMPTS = 3;
    private static final long HOP_TIMEOUT_MS = 5000L;
    private static final AtomicBoolean WARNED = new AtomicBoolean(false);

    private static boolean resolved;
    private static boolean available;

    private static Method methodGetCurrentSession, methodGetMapProcessor, methodGetMapWorld;
    private static Method methodGetWorldDimensionTypeRegistry, methodCheckForWorldUpdate;
    private static Method methodGetCurrentDimension, methodGetCurrentDimensionId, methodSetCustomDimension;
    private static Method methodCalculateDimDiv;
    private static Constructor<?> guiMapConstructor;
    private static Field fieldCameraX, fieldCameraZ, fieldShouldResetCameraPos;
    private static Field fieldPrevPlayerDimDiv, fieldAttachedCamera;

    private static Object hopScreen;
    private static ResourceKey<Level> hopDimension;
    private static int hopX, hopZ, hopAttemptsLeft;
    private static long hopDeadline;

    private XaeroWorldMapCompat() {
    }

    /** 打开世界地图并切到 {@code dimension} 维度，使画面中心落在该维度的方块坐标 (x, z)。 */
    public static boolean openAt(ResourceKey<Level> dimension, int x, int z) {
        resolve();
        if (!available || dimension == null) return false;

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) return false;

        try {
            MapContext ctx = currentMapContext();
            if (ctx == null) return false;

            // 必须在 new GuiMap 之前通过 setCustomDimensionId + checkForWorldUpdate 触发切维，
            // 否则 GuiMap#init 会基于旧维度初始化并覆盖切换状态。
            boolean sameDimension = dimension.equals(minecraft.level.dimension());
            methodSetCustomDimension.invoke(ctx.world(), sameDimension ? null : dimension);
            methodCheckForWorldUpdate.invoke(ctx.processor());

            Entity cameraEntity = minecraft.getCameraEntity() != null ? minecraft.getCameraEntity() : minecraft.player;
            Object guiMap = guiMapConstructor.newInstance(null, null, ctx.processor(), cameraEntity);
            if (guiMap == null) return false;
            minecraft.setScreen((Screen) guiMap);

            if (dimension.equals(methodGetCurrentDimensionId.invoke(ctx.world()))) {
                applyCamera(guiMap, ctx.world(), x, z, playerScaling(ctx.processor(), ctx.world()));
            }
            // 同维度防首帧比例修正，跨维度等待异步切维完成后再居中。
            hopScreen = guiMap;
            hopDimension = dimension;
            hopX = x;
            hopZ = z;
            hopAttemptsLeft = SETTLE_ATTEMPTS;
            hopDeadline = System.currentTimeMillis() + HOP_TIMEOUT_MS;
            return true;
        } catch (Throwable t) {
            warnOnce("openAt", t);
            return false;
        }
    }

    /** 每 tick 守候异步切维，直到目标维度就绪且相机连续 {@link #SETTLE_ATTEMPTS} tick 稳定。 */
    public static void tick() {
        if (hopScreen == null) return;

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null || minecraft.screen != hopScreen) {
            clear();
            return;
        }
        if (System.currentTimeMillis() > hopDeadline) {
            trulybestfriends.LOGGER.debug("世界地图跳转超时，放弃定位：维度={}", hopDimension);
            clear();
            return;
        }

        try {
            MapContext ctx = currentMapContext();
            if (ctx == null) {
                clear();
                return;
            }
            if (!hopDimension.equals(methodGetCurrentDimensionId.invoke(ctx.world()))) return;

            double dimDiv = playerScaling(ctx.processor(), ctx.world());
            if (cameraIsSettled(hopScreen, hopX, hopZ, dimDiv)) {
                if (--hopAttemptsLeft <= 0) clear();
            } else {
                applyCamera(hopScreen, ctx.world(), hopX, hopZ, dimDiv);
                hopAttemptsLeft = SETTLE_ATTEMPTS;
            }
        } catch (Throwable t) {
            warnOnce("hopTick", t);
            clear();
        }
    }

    /** 断开连接时清理待完成的跳转状态。 */
    public static void clear() {
        hopScreen = null;
        hopDimension = null;
        hopAttemptsLeft = 0;
        hopDeadline = 0L;
    }

    private record MapContext(Object processor, Object world) {
    }

    private static MapContext currentMapContext() throws ReflectiveOperationException {
        Object session = methodGetCurrentSession.invoke(null);
        Object processor = session == null ? null : methodGetMapProcessor.invoke(session);
        Object world = processor == null ? null : methodGetMapWorld.invoke(processor);
        return world == null ? null : new MapContext(processor, world);
    }

    private static void applyCamera(Object guiMap, Object mapWorld, int x, int z, double dimDiv)
            throws ReflectiveOperationException {
        if (fieldAttachedCamera != null) {
            try {
                fieldAttachedCamera.setBoolean(null, false);
            } catch (Throwable t) {
                warnOnce("detachCamera", t);
            }
        }
        fieldCameraX.setDouble(guiMap, x);
        fieldCameraZ.setDouble(guiMap, z);
        fieldShouldResetCameraPos.setBoolean(guiMap, false);
        if (fieldPrevPlayerDimDiv != null) {
            fieldPrevPlayerDimDiv.setDouble(guiMap, dimDiv);
        }
        Minecraft minecraft = Minecraft.getInstance();
        trulybestfriends.LOGGER.debug(
                "世界地图定位：路径点=({}, {}) 相机=({}, {}) 玩家维度={} 地图显示维度={}",
                x, z, x, z,
                minecraft.level == null ? null : minecraft.level.dimension().location(),
                methodGetCurrentDimensionId.invoke(mapWorld));
    }

    private static double playerScaling(Object mapProcessor, Object mapWorld) {
        try {
            Object mapDimension = methodGetCurrentDimension.invoke(mapWorld);
            Object registry = methodGetWorldDimensionTypeRegistry.invoke(mapProcessor);
            Minecraft minecraft = Minecraft.getInstance();
            if (mapDimension == null || registry == null || minecraft.level == null) return 1.0;
            double dimDiv = (Double) methodCalculateDimDiv.invoke(
                    mapDimension, registry, minecraft.level.dimensionType());
            return Double.isFinite(dimDiv) && dimDiv != 0.0 ? dimDiv : 1.0;
        } catch (Throwable t) {
            warnOnce("dimDiv", t);
            return 1.0;
        }
    }

    private static boolean cameraIsSettled(Object guiMap, int x, int z, double dimDiv) {
        try {
            if (Math.abs(fieldCameraX.getDouble(guiMap) - x) > 1.0e-6) return false;
            if (Math.abs(fieldCameraZ.getDouble(guiMap) - z) > 1.0e-6) return false;
            return fieldPrevPlayerDimDiv == null
                    || Math.abs(fieldPrevPlayerDimDiv.getDouble(guiMap) - dimDiv) <= 1.0e-9;
        } catch (Throwable t) {
            return true;
        }
    }

    private static synchronized void resolve() {
        if (resolved) return;
        resolved = true;
        try {
            Class<?> sessionClass = Class.forName("xaero.map.WorldMapSession");
            methodGetCurrentSession = sessionClass.getMethod("getCurrentSession");
            methodGetMapProcessor = sessionClass.getMethod("getMapProcessor");

            Class<?> processorClass = Class.forName("xaero.map.MapProcessor");
            methodGetMapWorld = processorClass.getMethod("getMapWorld");
            methodGetWorldDimensionTypeRegistry = processorClass.getMethod("getWorldDimensionTypeRegistry");
            methodCheckForWorldUpdate = processorClass.getMethod("checkForWorldUpdate");

            Class<?> mapWorldClass = Class.forName("xaero.map.world.MapWorld");
            methodGetCurrentDimension = mapWorldClass.getMethod("getCurrentDimension");
            methodGetCurrentDimensionId = mapWorldClass.getMethod("getCurrentDimensionId");
            methodSetCustomDimension = mapWorldClass.getMethod("setCustomDimensionId", ResourceKey.class);

            methodCalculateDimDiv = Class.forName("xaero.map.world.MapDimension")
                    .getMethod("calculateDimDiv", Registry.class, DimensionType.class);

            Class<?> guiMapClass = Class.forName("xaero.map.gui.GuiMap");
            guiMapConstructor = guiMapClass.getConstructor(Screen.class, Screen.class, processorClass, Entity.class);
            fieldCameraX = CompatReflect.declaredField(guiMapClass, "cameraX");
            fieldCameraZ = CompatReflect.declaredField(guiMapClass, "cameraZ");
            fieldShouldResetCameraPos = CompatReflect.declaredField(guiMapClass, "shouldResetCameraPos");
            fieldPrevPlayerDimDiv = CompatReflect.optDeclaredField(guiMapClass, "prevPlayerDimDiv");
            fieldAttachedCamera = CompatReflect.optDeclaredField(guiMapClass, "attachedCamera");

            available = true;
        } catch (Throwable t) {
            available = false;
            trulybestfriends.LOGGER.info("Xaero's World Map 接口不可用，创建路径点后不会自动打开地图：{}", t.toString());
        }
    }

    private static void warnOnce(String operation, Throwable cause) {
        CompatReflect.warnOnce(WARNED,
                "Xaero's World Map 调用失败（{}）：{}。本次会话内不再尝试。",
                operation, cause);
    }
}

package com.whidte.trulybestfriends.compat;

import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Xaero's Minimap 临时路径点的反射桥（1.20.1 与 1.21.1 的 xaerominimap 26.6.0 签名一致）。
 * 所有反射失败均收敛为 null / false，解析结果仅在首次调用时缓存一次。
 */
public final class XaeroWaypointCompat {

    private static final String COLOR_ENUM_NAME = "LIGHT_BLUE";
    private static final String DEFAULT_WAYPOINT_SET = "gui.xaero_default";

    private static boolean resolved;
    private static boolean available;

    private static Field fMinimap;
    private static Method mGetSession, mGetWorldManager, mGetCurrentWorld,
            mGetCurrentRootContainer, mGetRootContainers, mGetAllWorldsIterable,
            mGetCurrentSet, mGetSet, mAddSet, mGetDimId, mAdd, mRemove;
    private static boolean addWithFlag;
    private static Constructor<?> waypointCtor;
    private static Object colorValue, purposeValue;
    private static final AtomicBoolean warned = new AtomicBoolean(false);

    private XaeroWaypointCompat() {}

    /** 是否装了小地图且内部签名对得上。 */
    public static boolean isAvailable() {
        resolve();
        return available;
    }

    /** 小地图中是否已存在目标维度的 MinimapWorld。 */
    public static boolean hasWorldForDimension(String dimensionKey) {
        if (!isAvailable()) return false;
        try {
            return worldForDimension(dimensionKey) != null;
        } catch (Throwable t) {
            warnOnce("hasWorld", t);
            return false;
        }
    }

    /** 在指定维度坐标处创建临时路径点，失败返回 null。 */
    public static Handle createTemporaryWaypoint(String name, int x, int y, int z, String dimensionKey) {
        if (!isAvailable()) return null;
        try {
            Object world = worldForDimension(dimensionKey);
            if (world == null) return null;
            ResourceKey<Level> typedDimension = dimKeyOf(world);
            Object waypointSet = typedDimension != null ? waypointSetOf(world) : null;
            if (waypointSet == null) return null;

            String safeName = name == null || name.isBlank() ? "Pet" : name;
            Object waypoint = waypointCtor.newInstance(
                    x, y, z, safeName, initialsOf(safeName), colorValue, purposeValue, true, true);
            if (waypoint == null) return null;

            if (addWithFlag) mAdd.invoke(waypointSet, waypoint, Boolean.TRUE);
            else mAdd.invoke(waypointSet, waypoint);
            return new Handle(waypointSet, waypoint, dimensionKey, typedDimension, x, y, z);
        } catch (Throwable t) {
            warnOnce("create", t);
            return null;
        }
    }

    /** 删除句柄对应的路径点。 */
    public static void remove(Handle handle) {
        if (handle == null || !isAvailable() || mRemove == null) return;
        try {
            mRemove.invoke(handle.waypointSet, handle.waypoint);
        } catch (Throwable t) {
            warnOnce("remove", t);
        }
    }

    /** 已创建路径点的句柄，保持内部 Xaero 对象私有。 */
    public static final class Handle {
        private final Object waypointSet;
        private final Object waypoint;
        private final String dimensionKey;
        private final ResourceKey<Level> dimension;
        private final int x, y, z;

        private Handle(Object waypointSet, Object waypoint, String dimensionKey,
                       ResourceKey<Level> dimension, int x, int y, int z) {
            this.waypointSet = waypointSet;
            this.waypoint = waypoint;
            this.dimensionKey = dimensionKey;
            this.dimension = dimension;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        public String getDimensionKey() { return dimensionKey; }
        public ResourceKey<Level> getDimension() { return dimension; }
        public int getX() { return x; }
        public int getY() { return y; }
        public int getZ() { return z; }
    }

    private static synchronized void resolve() {
        if (resolved) return;
        resolved = true;
        try {
            fMinimap = Class.forName("xaero.hud.minimap.BuiltInHudModules").getField("MINIMAP");
            mGetSession = Class.forName("xaero.hud.module.HudModule").getMethod("getCurrentSession");
            mGetWorldManager = Class.forName("xaero.hud.minimap.module.MinimapSession").getMethod("getWorldManager");

            Class<?> wmCls = Class.forName("xaero.hud.minimap.world.MinimapWorldManager");
            mGetCurrentWorld = wmCls.getMethod("getCurrentWorld");
            mGetCurrentRootContainer = wmCls.getMethod("getCurrentRootContainer");
            mGetRootContainers = wmCls.getMethod("getRootContainers");

            mGetAllWorldsIterable = Class.forName("xaero.hud.minimap.world.container.MinimapWorldContainer")
                    .getMethod("getAllWorldsIterable");

            Class<?> worldCls = Class.forName("xaero.hud.minimap.world.MinimapWorld");
            mGetCurrentSet = worldCls.getMethod("getCurrentWaypointSet");
            mGetDimId = worldCls.getMethod("getDimId");
            mGetSet = worldCls.getMethod("getWaypointSet", String.class);
            mAddSet = worldCls.getMethod("addWaypointSet", String.class);

            Class<?> colorCls = Class.forName("xaero.hud.minimap.waypoint.WaypointColor");
            colorValue = colorCls.getField(COLOR_ENUM_NAME).get(null);
            Class<?> purposeCls = Class.forName("xaero.hud.minimap.waypoint.WaypointPurpose");
            purposeValue = purposeCls.getField("NORMAL").get(null);

            Class<?> wpCls = Class.forName("xaero.common.minimap.waypoints.Waypoint");
            waypointCtor = wpCls.getConstructor(int.class, int.class, int.class, String.class, String.class,
                    colorCls, purposeCls, boolean.class, boolean.class);

            Class<?> setCls = Class.forName("xaero.hud.minimap.waypoint.set.WaypointSet");
            try {
                mAdd = setCls.getMethod("add", wpCls, boolean.class);
                addWithFlag = true;
            } catch (NoSuchMethodException ignored) {
                mAdd = setCls.getMethod("add", wpCls);
                addWithFlag = false;
            }
            mRemove = setCls.getMethod("remove", wpCls);
            available = true;
        } catch (Throwable t) {
            available = false;
            trulybestfriends.LOGGER.info(
                    "Xaero's Minimap 路径点接口不可用，创建临时路径点功能关闭：{}", t.toString());
        }
    }

    private static Object worldManager() throws ReflectiveOperationException {
        Object module = fMinimap.get(null);
        Object session = module == null ? null : mGetSession.invoke(module);
        return session == null ? null : mGetWorldManager.invoke(session);
    }

    /** 优先当前世界与当前存档根容器，避免多存档下命中错误世界。 */
    private static Object worldForDimension(String dimensionKey) throws ReflectiveOperationException {
        if (dimensionKey == null || dimensionKey.isEmpty()) return null;
        Object wm = worldManager();
        if (wm == null) return null;

        Object current = mGetCurrentWorld.invoke(wm);
        if (current != null && dimensionKey.equals(dimensionOf(current))) return current;

        Object currentRoot = mGetCurrentRootContainer.invoke(wm);
        Object found = firstWorldMatching(currentRoot, dimensionKey);
        if (found != null) return found;

        if (mGetRootContainers.invoke(wm) instanceof Iterable<?> roots) {
            for (Object root : roots) {
                if (root == null || root.equals(currentRoot)) continue;
                if ((found = firstWorldMatching(root, dimensionKey)) != null) return found;
            }
        }
        return null;
    }

    private static Object firstWorldMatching(Object container, String dimensionKey)
            throws ReflectiveOperationException {
        if (container != null && mGetAllWorldsIterable.invoke(container) instanceof Iterable<?> worlds) {
            for (Object world : worlds) {
                if (world != null && dimensionKey.equals(dimensionOf(world))) return world;
            }
        }
        return null;
    }

    private static Object waypointSetOf(Object world) throws ReflectiveOperationException {
        Object set = mGetCurrentSet.invoke(world);
        if (set != null) return set;
        set = mGetSet.invoke(world, DEFAULT_WAYPOINT_SET);
        if (set != null) return set;
        mAddSet.invoke(world, DEFAULT_WAYPOINT_SET);
        return mGetSet.invoke(world, DEFAULT_WAYPOINT_SET);
    }

    @SuppressWarnings("unchecked")
    private static ResourceKey<Level> dimKeyOf(Object world) throws ReflectiveOperationException {
        return mGetDimId.invoke(world) instanceof ResourceKey<?> key ? (ResourceKey<Level>) key : null;
    }

    private static String dimensionOf(Object world) {
        try {
            ResourceKey<Level> key = dimKeyOf(world);
            return key != null ? key.location().toString() : null;
        } catch (Throwable t) {
            warnOnce("dimensionOf", t);
            return null;
        }
    }

    private static String initialsOf(String name) {
        String trimmed = name.strip();
        if (trimmed.isEmpty()) return "P";
        int firstCp = trimmed.codePointAt(0);
        if (firstCp > 0x2E7F) return new String(Character.toChars(firstCp));
        int end = Math.min(trimmed.length(), 2);
        int safeEnd = Character.isHighSurrogate(trimmed.charAt(end - 1)) ? end - 1 : end;
        return trimmed.substring(0, Math.max(1, safeEnd)).toUpperCase(Locale.ROOT);
    }

    private static void warnOnce(String operation, Throwable cause) {
        CompatReflect.warnOnce(warned,
                "Xaero's Minimap 路径点调用失败（{}）：{}。该功能本次会话内将保持关闭。",
                operation, cause);
    }
}

package com.whidte.trulybestfriends.compat;

import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;

/**
 * Xaero's Minimap 临时路径点的反射桥。
 *
 * <p>Xaero 没有提供 Java API，这里直接调用按字节码核对过的内部签名（1.20.1 与 1.21.1 的
 * xaerominimap 26.6.0 用 javap 验过，签名一致）：</p>
 *
 * <pre>
 * xaero.hud.minimap.BuiltInHudModules.MINIMAP                 (public static field)
 *   → xaero.hud.module.HudModule#getCurrentSession()
 *   → xaero.hud.minimap.module.MinimapSession#getWorldManager()
 *   → xaero.hud.minimap.world.MinimapWorldManager#getCurrentWorld() / #getCurrentRootContainer()
 *                / #getRootContainers()
 *   → xaero.hud.minimap.world.MinimapWorld#getCurrentWaypointSet() / #getDimId()
 *                / #getWaypointSet(String) / #addWaypointSet(String)
 *   → xaero.hud.minimap.world.container.MinimapWorldContainer#getAllWorldsIterable()
 *   → xaero.hud.minimap.waypoint.set.WaypointSet#add(Waypoint, boolean) / #remove(Waypoint)
 *
 * xaero.common.minimap.waypoints.Waypoint(int x, int y, int z, String name, String initials,
 *         WaypointColor color, WaypointPurpose purpose, boolean temporary, boolean yIncluded)
 * </pre>
 *
 * <p><b>跨维度</b>：路径点挂在「某个维度自己的 {@code MinimapWorld}」上，{@code getCurrentWorld()}
 * 只给得出玩家当前那个。目标维度是别的时候，要顺着容器树翻出维度匹配的世界（详见
 * {@link #worldForDimension}）。</p>
 *
 * <p><b>路径点数据只存在于 Xaero's Minimap</b>。Xaero's World Map 的路径点界面依赖小地图提供的
 * {@code xaero.hud.minimap.waypoint.*}（它的 mods.toml 里 xaerominimap 是可选依赖），所以只装
 * 世界地图时本类会判定不可用，功能自动关闭。</p>
 *
 * <p>所有反射失败都收敛成 null / false：版本漂移时只是功能失效，不会崩游戏。类与成员只在首次
 * 调用时解析一次。</p>
 */
public final class XaeroWaypointCompat {

    /** 临时路径点的图标颜色。Xaero 的枚举名，改这里即可换色。 */
    private static final String COLOR_ENUM_NAME = "LIGHT_BLUE";

    /** 世界默认路径点集的名字，Xaero 的原始常量值。 */
    private static final String DEFAULT_WAYPOINT_SET = "gui.xaero_default";

    private static boolean resolved;
    private static boolean available;

    private static Field fieldMinimap;
    private static Method methodGetSession;
    private static Method methodGetWorldManager;
    private static Method methodGetCurrentWorld;
    private static Method methodGetCurrentRootContainer;
    private static Method methodGetRootContainers;
    private static Method methodGetAllWorldsIterable;
    private static Method methodGetCurrentWaypointSet;
    private static Method methodGetWaypointSet;
    private static Method methodAddWaypointSet;
    private static Method methodGetDimId;
    private static Constructor<?> waypointConstructor;
    private static Method methodAddWithFlag;
    private static Method methodAddPlain;
    private static Method methodRemove;
    private static Object colorValue;
    private static Object purposeValue;

    private XaeroWaypointCompat() {
    }

    /** 是否装了小地图且内部签名对得上。结果缓存，只解析一次。 */
    public static boolean isAvailable() {
        resolve();
        return available;
    }

    /**
     * 小地图里是否已经存在该维度的世界（可以往里放路径点）。
     *
     * <p>路径点挂在某个维度的 {@code MinimapWorld} 上，而 Xaero 只为「去过的维度」建世界。
     * 找不到世界就没地方放点，调用方据此决定要不要给出点击提示。</p>
     */
    public static boolean hasWorldForDimension(String dimensionKey) {
        resolve();
        if (!available) return false;
        try {
            return worldForDimension(dimensionKey) != null;
        } catch (Throwable t) {
            warnOnce("hasWorld", t);
            return false;
        }
    }

    /**
     * 在宠物所在位置创建一个以 {@code name} 命名的临时路径点。
     *
     * <p>临时标志为 true：Xaero 不会把它写进磁盘，退出游戏自然消失，这一点由 Xaero 自己保证
     * （官方 1.14.4 v1.18.5.3 更新日志：Temporary waypoints are not kept on game restart）。</p>
     *
     * <p>目标维度与玩家所在维度不同时，会去找那个维度自己的 {@code MinimapWorld}
     * （见 {@link #worldForDimension}），而不是往当前维度的集合里塞。</p>
     *
     * @return 成功返回句柄，供 {@link #remove(Handle)} 使用；维度没有容器 / API 不匹配时返回 null
     */
    public static Handle createTemporaryWaypoint(String name, int x, int y, int z, String dimensionKey) {
        resolve();
        if (!available) return null;
        try {
            Object world = worldForDimension(dimensionKey);
            if (world == null) return null;

            Object dimensionId = methodGetDimId.invoke(world);
            if (!(dimensionId instanceof ResourceKey<?> dimensionKeyValue)) return null;
            @SuppressWarnings("unchecked")
            ResourceKey<Level> typedDimension = (ResourceKey<Level>) dimensionKeyValue;

            Object waypointSet = waypointSetOf(world);
            if (waypointSet == null) return null;

            String safeName = name == null || name.isBlank() ? "Pet" : name;
            Object waypoint = waypointConstructor.newInstance(
                    x, y, z, safeName, initialsOf(safeName),
                    colorValue, purposeValue, true, true);
            if (waypoint == null) return null;

            if (methodAddWithFlag != null) {
                methodAddWithFlag.invoke(waypointSet, waypoint, Boolean.TRUE);
            } else if (methodAddPlain != null) {
                methodAddPlain.invoke(waypointSet, waypoint);
            } else {
                return null;
            }
            return new Handle(waypointSet, waypoint, dimensionKey, typedDimension, x, y, z);
        } catch (Throwable t) {
            warnOnce("create", t);
            return null;
        }
    }

    /** 删除句柄对应的路径点。失败静默（对象可能已随会话一起销毁）。 */
    public static void remove(Handle handle) {
        if (handle == null) return;
        resolve();
        if (!available || methodRemove == null) return;
        try {
            methodRemove.invoke(handle.waypointSet, handle.waypoint);
        } catch (Throwable t) {
            warnOnce("remove", t);
        }
    }

    /** 已创建路径点的句柄。坐标与维度对调用方可见，内部的 Xaero 对象保持私有。 */
    public static final class Handle {
        private final Object waypointSet;
        private final Object waypoint;
        private final String dimensionKey;
        private final ResourceKey<Level> dimension;
        private final int x;
        private final int y;
        private final int z;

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

        /** 维度键的字符串形式（如 {@code minecraft:the_nether}），用于跟玩家维度比较。 */
        public String getDimensionKey() {
            return dimensionKey;
        }

        /**
         * 维度键的对象形式。世界地图要的是 {@code ResourceKey}，而这里直接拿的是 Xaero
         * 自己那份实例，免去字符串反解析（1.20.1 与 1.21.1 的 ResourceLocation 构造方式不同）。
         */
        public ResourceKey<Level> getDimension() {
            return dimension;
        }

        public int getX() {
            return x;
        }

        public int getY() {
            return y;
        }

        public int getZ() {
            return z;
        }
    }

    // ============================
    //        内部实现
    // ============================

    private static synchronized void resolve() {
        if (resolved) return;
        resolved = true;
        try {
            Class<?> builtInModules = Class.forName("xaero.hud.minimap.BuiltInHudModules");
            fieldMinimap = builtInModules.getField("MINIMAP");

            Class<?> hudModule = Class.forName("xaero.hud.module.HudModule");
            methodGetSession = hudModule.getMethod("getCurrentSession");

            Class<?> sessionClass = Class.forName("xaero.hud.minimap.module.MinimapSession");
            methodGetWorldManager = sessionClass.getMethod("getWorldManager");

            Class<?> worldManagerClass = Class.forName("xaero.hud.minimap.world.MinimapWorldManager");
            methodGetCurrentWorld = worldManagerClass.getMethod("getCurrentWorld");
            methodGetCurrentRootContainer = worldManagerClass.getMethod("getCurrentRootContainer");
            methodGetRootContainers = worldManagerClass.getMethod("getRootContainers");

            Class<?> containerClass = Class.forName("xaero.hud.minimap.world.container.MinimapWorldContainer");
            methodGetAllWorldsIterable = containerClass.getMethod("getAllWorldsIterable");

            Class<?> worldClass = Class.forName("xaero.hud.minimap.world.MinimapWorld");
            methodGetCurrentWaypointSet = worldClass.getMethod("getCurrentWaypointSet");
            methodGetDimId = worldClass.getMethod("getDimId");
            methodGetWaypointSet = worldClass.getMethod("getWaypointSet", String.class);
            methodAddWaypointSet = worldClass.getMethod("addWaypointSet", String.class);

            Class<?> colorClass = Class.forName("xaero.hud.minimap.waypoint.WaypointColor");
            colorValue = colorClass.getField(COLOR_ENUM_NAME).get(null);

            Class<?> purposeClass = Class.forName("xaero.hud.minimap.waypoint.WaypointPurpose");
            purposeValue = purposeClass.getField("NORMAL").get(null);

            Class<?> waypointClass = Class.forName("xaero.common.minimap.waypoints.Waypoint");
            waypointConstructor = waypointClass.getConstructor(
                    int.class, int.class, int.class,
                    String.class, String.class,
                    colorClass, purposeClass,
                    boolean.class, boolean.class);

            Class<?> waypointSetClass = Class.forName("xaero.hud.minimap.waypoint.set.WaypointSet");
            try {
                methodAddWithFlag = waypointSetClass.getMethod("add", waypointClass, boolean.class);
            } catch (NoSuchMethodException ignored) {
                // 老版本只有单参数重载，下面兜底。
            }
            if (methodAddWithFlag == null) {
                methodAddPlain = waypointSetClass.getMethod("add", waypointClass);
            }
            methodRemove = waypointSetClass.getMethod("remove", waypointClass);

            available = true;
        } catch (Throwable t) {
            available = false;
            trulybestfriends.LOGGER.info(
                    "Xaero's Minimap 路径点接口不可用，创建临时路径点功能关闭：{}", t.toString());
        }
    }

    private static Object worldManager() throws ReflectiveOperationException {
        Object module = fieldMinimap.get(null);
        if (module == null) return null;
        Object session = methodGetSession.invoke(module);
        if (session == null) return null;
        return methodGetWorldManager.invoke(session);
    }

    private static Object currentWorld() throws ReflectiveOperationException {
        Object worldManager = worldManager();
        return worldManager == null ? null : methodGetCurrentWorld.invoke(worldManager);
    }

    /**
     * 找到目标维度对应的 {@code MinimapWorld}，没有就返回 null。
     *
     * <p>玩家就在那个维度时直接拿 {@code getCurrentWorld()}——它一定是「当前世界实例」，
     * 多存档时不会挑错。否则按下述顺序找：</p>
     *
     * <p><b>注意容器层级</b>：Xaero 的<b>根容器是按存档/服务器</b>划分的（路径形如
     * {@code <存档>/dim%minecraft$the_nether/<世界>}），维度容器是它下面以 {@code dim%} 开头的
     * 子容器。所以「根容器的维度」这个概念不存在（{@code getEquivalentDimKey()} 在根容器上恒为
     * null），只能翻到世界这一层用 {@code getDimId()} 比对。{@code getAllWorldsIterable()}
     * 会递归拼上所有子容器的世界，一次遍历就够。</p>
     */
    private static Object worldForDimension(String dimensionKey) throws ReflectiveOperationException {
        if (dimensionKey == null || dimensionKey.isEmpty()) return null;

        Object current = currentWorld();
        if (current != null && dimensionKey.equals(dimensionOf(current))) {
            return current;
        }

        Object worldManager = worldManager();
        if (worldManager == null) return null;

        // 先只在当前存档的容器树里找，免得命中另一个存档里同维度的世界。
        Object currentRoot = methodGetCurrentRootContainer.invoke(worldManager);
        Object found = firstWorldMatching(currentRoot, dimensionKey);
        if (found != null) return found;

        // 当前存档里没有（例如还没进过那个维度）：退而在所有容器树里找。
        Object roots = methodGetRootContainers.invoke(worldManager);
        if (!(roots instanceof Iterable<?> iterable)) return null;
        for (Object root : iterable) {
            if (root == null || root.equals(currentRoot)) continue;
            found = firstWorldMatching(root, dimensionKey);
            if (found != null) return found;
        }
        return null;
    }

    /** 在给定容器（含其所有子容器）里找第一个维度匹配的世界。 */
    private static Object firstWorldMatching(Object container, String dimensionKey)
            throws ReflectiveOperationException {
        if (container == null) return null;
        Object worlds = methodGetAllWorldsIterable.invoke(container);
        if (!(worlds instanceof Iterable<?> iterable)) return null;
        for (Object world : iterable) {
            if (world == null) continue;
            if (dimensionKey.equals(dimensionOf(world))) return world;
        }
        return null;
    }

    /**
     * 取世界里用来放点的路径点集。
     *
     * <p>{@code getCurrentWaypointSet()} 只是 {@code waypointSets.get(currentWaypointSetId)} 的
     * 简单查表，非当前维度的世界可能还没有任何集合（返回 null），所以依次退到「默认集合」和
     * 「新建默认集合」。</p>
     */
    private static Object waypointSetOf(Object world) throws ReflectiveOperationException {
        Object set = methodGetCurrentWaypointSet.invoke(world);
        if (set != null) return set;
        if (methodGetWaypointSet == null) return null;

        set = methodGetWaypointSet.invoke(world, DEFAULT_WAYPOINT_SET);
        if (set != null) return set;
        if (methodAddWaypointSet == null) return null;

        // addWaypointSet(String) 只往 map 里 put，不改 currentWaypointSetId，所以建完还要再查一次。
        methodAddWaypointSet.invoke(world, DEFAULT_WAYPOINT_SET);
        return methodGetWaypointSet.invoke(world, DEFAULT_WAYPOINT_SET);
    }

    /** 玩家当前所在维度键，没有进入世界或 API 不可用时返回 null。 */
    public static String currentDimensionKey() {
        resolve();
        if (!available) return null;
        try {
            Object world = currentWorld();
            return world == null ? null : dimensionOf(world);
        } catch (Throwable t) {
            warnOnce("dimension", t);
            return null;
        }
    }

    /** 从 MinimapWorld 取维度键。{@code getDimId()} 返回 ResourceKey&lt;Level&gt;。 */
    private static String dimensionOf(Object world) {
        try {
            Object dimensionId = methodGetDimId.invoke(world);
            if (dimensionId instanceof ResourceKey<?> key) {
                return key.location().toString();
            }
            return null;
        } catch (Throwable t) {
            warnOnce("dimensionOf", t);
            return null;
        }
    }

    /**
     * 取名字的首字母作为小地图上的缩写。
     * Xaero 的 initials 只显示 1~3 个字符，中文名取一个字，英文名取前两个字母。
     */
    private static String initialsOf(String name) {
        String trimmed = name.strip();
        if (trimmed.isEmpty()) return "P";
        int firstCodePoint = trimmed.codePointAt(0);
        if (firstCodePoint > 0x2E7F) {
            return new String(Character.toChars(firstCodePoint));
        }
        int end = Math.min(trimmed.length(), 2);
        int safeEnd = Character.isHighSurrogate(trimmed.charAt(end - 1)) ? end - 1 : end;
        return trimmed.substring(0, Math.max(1, safeEnd)).toUpperCase(Locale.ROOT);
    }

    /** 反射异常只在首次出现时打一条日志，避免每帧刷屏。 */
    private static void warnOnce(String operation, Throwable cause) {
        if (warned.compareAndSet(false, true)) {
            trulybestfriends.LOGGER.warn(
                    "Xaero's Minimap 路径点调用失败（{}）：{}。该功能本次会话内将保持关闭。",
                    operation, cause.toString());
        }
    }

    private static final java.util.concurrent.atomic.AtomicBoolean warned =
            new java.util.concurrent.atomic.AtomicBoolean(false);
}

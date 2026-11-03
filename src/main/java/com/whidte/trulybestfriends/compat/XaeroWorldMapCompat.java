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
 * Xaero's World Map 的反射桥：打开世界地图并把画面中心移到指定坐标。
 *
 * <p>签名按 xaeroworldmap 1.47.0 的 javap 结果核对，1.20.1 与 1.21.1 **完全一致**：</p>
 *
 * <pre>
 * xaero.map.WorldMapSession.getCurrentSession()          (public static)
 *   → #getMapProcessor()
 *   → xaero.map.MapProcessor#getMapWorld() / #getWorldDimensionTypeRegistry()
 *                           / #checkForWorldUpdate()
 *   → xaero.map.world.MapWorld#getCurrentDimensionId() / #getCurrentDimension()
 *                              / #setCustomDimensionId(ResourceKey)
 *   → xaero.map.world.MapDimension#calculateDimDiv(Registry, DimensionType)
 *
 * new xaero.map.gui.GuiMap(Screen parent, Screen, MapProcessor, Entity cameraEntity)
 * </pre>
 *
 * <p><b>相机坐标就是「地图当前显示维度」的方块坐标，不用再除任何比例。</b> 三条直接证据：</p>
 * <ul>
 *   <li>{@code GuiMap#render} 里鼠标换算 {@code mousePosX = 屏幕上偏移 / scale + cameraX}，
 *       紧接着就 {@code floor(mousePosX)} 当成方块坐标用（另按 {@code calculateDimScale} 换算成
 *       主世界等价坐标显示）；</li>
 *   <li>Xaero 自己的「跳转到坐标」{@code activateHopToCoords} 把玩家输入的整数直接塞进
 *       {@code cameraDestination}，而玩家输入的就是当前维度 F3 里的方块坐标；</li>
 *   <li>路径点/玩家渲染统一用 {@code 坐标 / playerDimDiv} 换算到相机空间，其中
 *       {@code playerDimDiv = calculateDimDiv(显示维度, 那个坐标所属维度类型)}——
 *       比例的除法只发生在「把别的维度的坐标搬进当前显示维度」这一步，相机本身是方块坐标。</li>
 * </ul>
 *
 * <p>所以：同维度时 {@code playerDimDiv = 1}，写方块坐标就对；<b>跨维度时也不能再除一次</b>，
 * {@code x / playerDimDiv} 会让画面偏到 8 倍（或 1/8）之外——这正是「同维度能居中、跨维度不行」的
 * 全部原因。</p>
 *
 * <p>另外 {@code shouldResetCameraPos} 为真时 render 会把相机强行拉回玩家（构造器里就是 true），
 * 所以写完相机必须把它置 false，否则第一帧就被覆盖。目的地字段
 * {@code cameraDestination / cameraDestinationAnimX/Z} 不用管：我们每次都是新建一个 {@code GuiMap}，
 * 它们本来就是 null。</p>
 *
 * <p><b>还有一个 static 的 {@code attachedCamera}</b>（地图的「相机跟随玩家」开关）：它为真时
 * render 同样是每帧把相机重置到玩家，而且会跨多次开图保留。所以每次跳转前都要先置 false，
 * 这也是 Xaero 自己的 {@code activateHopToCoords()} 做的事。</p>
 *
 * <p>所有反射失败都收敛成 false：没装世界地图或版本漂移时只是不跳转，不影响路径点本身。</p>
 */
public final class XaeroWorldMapCompat {

    private static boolean resolved;
    private static boolean available;

    private static Method methodGetCurrentSession;
    private static Method methodGetMapProcessor;
    private static Method methodGetMapWorld;
    private static Method methodGetWorldDimensionTypeRegistry;
    private static Method methodGetCurrentDimension;
    private static Method methodGetCurrentDimensionId;
    private static Method methodSetCustomDimension;
    private static Method methodCheckForWorldUpdate;
    private static Method methodCalculateDimDiv;
    private static Constructor<?> guiMapConstructor;
    private static Field fieldCameraX;
    private static Field fieldCameraZ;
    private static Field fieldPrevPlayerDimDiv;
    private static Field fieldShouldResetCameraPos;
    private static Field fieldAttachedCamera;

    /** 相机写好后连续这么多 tick 都没被 render 推走，就认为稳住了、不再盯。 */
    private static final int SETTLE_ATTEMPTS = 3;
    /** 等维度切过去的上限：地图要读存档、扫区域，慢起来是秒级的，超时就放弃跳转。 */
    private static final long HOP_TIMEOUT_MS = 5000L;

    /** 待完成的跳转：地图实例、目标维度、目标坐标。 */
    private static Object hopScreen;
    private static ResourceKey<Level> hopDimension;
    private static int hopX;
    private static int hopZ;
    private static int hopAttemptsLeft;
    private static long hopDeadline;

    private static final AtomicBoolean WARNED = new AtomicBoolean(false);

    private XaeroWorldMapCompat() {
    }

    /**
     * 打开世界地图，把画面切到 {@code dimension} 维度，并让画面中心落在该维度的方块坐标 (x, z)。
     *
     * <p>只在装了 Xaero's World Map 时生效；调用方应确保玩家已在世界中。跨维度也支持：世界地图
     * 本来就能显示玩家不在的维度，这里只是替玩家点一下它的维度下拉框。</p>
     *
     * <p>切维度用的是 {@code setCustomDimensionId} + {@code checkForWorldUpdate}——Xaero 自己
     * 维度下拉框点一下做的就是这两句。别改成 {@code setFutureDimensionId + switchToFutureUnsynced}：
     * {@code MapProcessor} 每次 {@code changeWorld} 都会把 {@code futureDimensionId} 重算成
     * {@code getPotentialDimId()}（自定义维度，没设就是玩家所在维度），绕过去的状态会被覆盖掉，
     * 顺便也丢掉了它自己创建并初始化 {@code MapDimension} 的那一步。</p>
     *
     * <p>副作用和官方下拉框一样：地图会一直停在这个维度，直到玩家自己切回（下拉框里带
     * {@code (auto)} 的那项就是玩家所在维度）。</p>
     *
     * @param dimension 目标维度，取自路径点句柄（避免字符串反解析）
     * @return 是否成功打开；失败时调用方无需处理，界面保持原样
     */
    public static boolean openAt(ResourceKey<Level> dimension, int x, int z) {
        resolve();
        if (!available) return false;

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) return false;
        if (dimension == null) return false;

        try {
            Object session = methodGetCurrentSession.invoke(null);
            if (session == null) return false;
            Object mapProcessor = methodGetMapProcessor.invoke(session);
            if (mapProcessor == null) return false;
            Object mapWorld = methodGetMapWorld.invoke(mapProcessor);
            if (mapWorld == null) return false;

            // 必须在 new GuiMap 之前设：GuiMap#init 会记下当前维度/未来维度，作为「维度变了要重新
            // 初始化」的判断依据。维度本身是 MapProcessor 自己的线程异步切过去的（要读存档、扫区域），
            // 切换完成前这次 setScreen 看到的地图还停在旧维度。
            boolean sameDimension = dimension.equals(minecraft.level.dimension());
            methodSetCustomDimension.invoke(mapWorld, sameDimension ? null : dimension);
            methodCheckForWorldUpdate.invoke(mapProcessor);

            Entity cameraEntity = minecraft.getCameraEntity() != null
                    ? minecraft.getCameraEntity()
                    : minecraft.player;
            Object guiMap = guiMapConstructor.newInstance(null, null, mapProcessor, cameraEntity);
            if (guiMap == null) return false;
            minecraft.setScreen((Screen) guiMap);

            // 读一次「地图此刻真的在显示哪个维度」——比上面那次判断晚了几毫秒，切换够快的话
            // 已经切完了，那就一次写好，开图即居中。
            boolean showingTarget = dimension.equals(methodGetCurrentDimensionId.invoke(mapWorld));
            if (showingTarget) {
                applyCamera(guiMap, mapProcessor, mapWorld, x, z);
            }
            // 两种情况都要留个短窗口盯着：同维度时防 render 那一帧的比例修正，跨维度时等它切过来。
            // 跨维度且还没切完就先不动相机，让地图按默认行为跟着玩家，免得画面甩到一个
            // 「按旧维度算出来的」莫名位置。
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

    /**
     * 每 tick 收尾跨维度的跳转：等地图真的切到目标维度后，把相机写上去并守住几 tick。
     *
     * <p>为什么要补写：维度切换是 MapProcessor 线程异步做的。切完那一帧 render 里有一段
     * 「{@code prevPlayerDimDiv} 变了就把相机按玩家位移平移」的修正会把刚写好的相机推走。
     * 所以切完之后再写，并且顺手把 {@code prevPlayerDimDiv} 对齐，那段修正就不会触发。</p>
     *
     * <p>不按固定次数收尾，而是看「相机是不是真的还在那儿」：写了之后如果被修正推走，就再写一次并把
     * 次数补回来；连续几次都稳住了才收手，免得玩家刚想拖动地图又被拽回去。</p>
     *
     * <p>玩家提前关掉地图、退出世界、或者等了 {@link #HOP_TIMEOUT_MS} 还没切过去，都直接放弃，
     * 不做任何补救——地图停在哪儿就哪儿，路径点本身早就建好了。</p>
     */
    public static void tick() {
        if (hopScreen == null) return;

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null
                || minecraft.screen != hopScreen) {
            resetHop();
            return;
        }
        if (System.currentTimeMillis() > hopDeadline) {
            trulybestfriends.LOGGER.debug(
                    "世界地图跳转超时，放弃定位：维度={}（地图可能还没建好该维度的数据）", hopDimension);
            resetHop();
            return;
        }

        try {
            Object session = methodGetCurrentSession.invoke(null);
            Object mapProcessor = session == null ? null : methodGetMapProcessor.invoke(session);
            Object mapWorld = mapProcessor == null ? null : methodGetMapWorld.invoke(mapProcessor);
            if (mapWorld == null) {
                resetHop();
                return;
            }

            // 还没切过去就继续等：地图初始化时自己会读一次自定义维度（MapProcessor 里
            // 「mainWorld 变了就 checkForWorldUpdate」那条路），这里不必再催。
            if (!hopDimension.equals(methodGetCurrentDimensionId.invoke(mapWorld))) return;

            double dimDiv = playerScaling(mapProcessor, mapWorld);
            if (cameraIsSettled(hopScreen, hopX, hopZ, dimDiv)) {
                if (--hopAttemptsLeft <= 0) resetHop();
            } else {
                applyCamera(hopScreen, mapProcessor, mapWorld, hopX, hopZ);
                hopAttemptsLeft = SETTLE_ATTEMPTS;
            }
        } catch (Throwable t) {
            warnOnce("hopTick", t);
            resetHop();
        }
    }

    /** 断开连接时清掉待完成的跳转，避免握着一个已经作废的界面实例。 */
    public static void clear() {
        resetHop();
    }

    // ============================
    //        内部实现
    // ============================

    /**
     * 把相机写到最后已知位置 (x, z)——**原始方块坐标，不做任何比例换算**。
     *
     * <p>{@code cameraX/cameraZ} 就是「地图当前显示维度」的方块坐标（见类注释里的三条证据）。
     * 宠物在这张地图显示的维度里，它的方块坐标直接就是相机坐标；再除一次
     * {@code calculateDimDiv} 就会偏到 8 倍或 1/8 之外，且只有跨维度才会偏——因为同维度时它是 1。</p>
     *
     * <p>{@code prevPlayerDimDiv} 要一起对齐成 render 那边算出来的值：render 里
     * {@code else if (prevPlayerDimDiv != 0 && playerDimDiv != prevPlayerDimDiv)} 那段会在比例
     * 变化时按玩家位移平移相机（目的是「玩家在屏幕上的位置不动」），而我们刚把相机挪到目标点，
     * 它一平移就偏了。预先写成同一个值，它判定「比例没变」，这段就不触发。
     * 这一点在「维度刚切完的那一帧」尤其重要。</p>
     */
    private static void applyCamera(Object guiMap, Object mapProcessor, Object mapWorld, int x, int z)
            throws ReflectiveOperationException {
        // 先退出「相机跟随玩家」模式，否则 render 每帧都把 cameraX/cameraZ 拉回玩家位置，
        // 下面两行白写（这正是 Xaero 自己的「跳转到坐标」在移动相机前做的那一步）。
        detachCamera();
        fieldCameraX.setDouble(guiMap, x);
        fieldCameraZ.setDouble(guiMap, z);
        fieldShouldResetCameraPos.setBoolean(guiMap, false);
        if (fieldPrevPlayerDimDiv != null) {
            fieldPrevPlayerDimDiv.setDouble(guiMap, playerScaling(mapProcessor, mapWorld));
        }
        // debug 日志留一行，出问题时能直接看出相机写到了哪儿、地图当时在显示哪个维度。
        Minecraft minecraft = Minecraft.getInstance();
        trulybestfriends.LOGGER.debug(
                "世界地图定位：路径点=({}, {}) 相机=({}, {}) 玩家维度={} 地图显示维度={}",
                x, z, x, z,
                minecraft.level == null ? null : minecraft.level.dimension().location(),
                methodGetCurrentDimensionId.invoke(mapWorld));
    }

    /**
     * render 每帧算的 {@code playerDimDiv}：地图显示维度的坐标比例 ÷ 玩家维度 coordinateScale。
     *
     * <p><b>只用来对齐 {@code prevPlayerDimDiv}</b>，不再参与相机坐标计算——相机是方块坐标。</p>
     */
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

    /** 相机此刻是否已经停在 (x, z)，且 {@code prevPlayerDimDiv} 也已经对齐。 */
    private static boolean cameraIsSettled(Object guiMap, int x, int z, double dimDiv) {
        try {
            if (Math.abs(fieldCameraX.getDouble(guiMap) - x) > 1.0e-6) return false;
            if (Math.abs(fieldCameraZ.getDouble(guiMap) - z) > 1.0e-6) return false;
            if (fieldPrevPlayerDimDiv != null
                    && Math.abs(fieldPrevPlayerDimDiv.getDouble(guiMap) - dimDiv) > 1.0e-9) {
                return false;
            }
            return true;
        } catch (Throwable t) {
            return true;
        }
    }

    private static void resetHop() {
        hopScreen = null;
        hopDimension = null;
        hopAttemptsLeft = 0;
        hopDeadline = 0L;
    }

    /**
     * 关掉世界地图的「相机跟随玩家」（{@code GuiMap.attachedCamera}，是个 static 字段）。
     *
     * <p>它开着的时候 {@code GuiMap#render} 每帧都走
     * {@code if (shouldResetCameraPos || attachedCamera) { cameraX = 玩家X / dimDiv; ... }}，
     * 我们刚写进去的 cameraX/cameraZ 立刻被覆盖——表现就是「地图打开了，但画面没挪到路径点」。
     * Xaero 自己的 {@code activateHopToCoords()}（跳转到坐标）在设置目标前也会
     * {@code attachedCamera = false}，这里照抄那一步。</p>
     *
     * <p>字段是 static，会跨多次开图保留，所以必须每次跳转前都清一次。副作用是把玩家的
     * 「跟随玩家」开关关掉——与 Xaero 官方跳转的行为一致。</p>
     */
    private static void detachCamera() {
        if (fieldAttachedCamera == null) return;
        try {
            fieldAttachedCamera.setBoolean(null, false);
        } catch (Throwable t) {
            warnOnce("detachCamera", t);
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

            Class<?> mapDimensionClass = Class.forName("xaero.map.world.MapDimension");
            methodCalculateDimDiv = mapDimensionClass.getMethod(
                    "calculateDimDiv", Registry.class, DimensionType.class);

            Class<?> guiMapClass = Class.forName("xaero.map.gui.GuiMap");
            guiMapConstructor = guiMapClass.getConstructor(
                    Screen.class, Screen.class, processorClass, Entity.class);
            fieldCameraX = accessibleField(guiMapClass, "cameraX");
            fieldCameraZ = accessibleField(guiMapClass, "cameraZ");
            fieldShouldResetCameraPos = accessibleField(guiMapClass, "shouldResetCameraPos");
            fieldPrevPlayerDimDiv = optionalField(guiMapClass, "prevPlayerDimDiv");
            fieldAttachedCamera = optionalField(guiMapClass, "attachedCamera");

            available = true;
        } catch (Throwable t) {
            available = false;
            trulybestfriends.LOGGER.info(
                    "Xaero's World Map 接口不可用，创建路径点后不会自动打开地图：{}", t.toString());
        }
    }

    private static Field accessibleField(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    /** 非必需字段：老版本可能没有，缺失时跳过即可。 */
    private static Field optionalField(Class<?> owner, String name) {
        try {
            return accessibleField(owner, name);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void warnOnce(String operation, Throwable cause) {
        if (WARNED.compareAndSet(false, true)) {
            trulybestfriends.LOGGER.warn(
                    "Xaero's World Map 调用失败（{}）：{}。本次会话内不再尝试。",
                    operation, cause.toString());
        }
    }
}

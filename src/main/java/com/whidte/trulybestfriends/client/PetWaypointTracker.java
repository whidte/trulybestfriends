package com.whidte.trulybestfriends.client;

import com.whidte.trulybestfriends.compat.XaeroWaypointCompat;
import net.minecraft.client.Minecraft;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * 宠物临时路径点的生命周期管理（纯客户端，全部在渲染线程上跑）。
 *
 * <p>消失方式：</p>
 * <ol>
 *   <li><b>退出游戏</b>——路径点带 temporary 标志，Xaero 不写盘，重启自然没有，本类不需要做事；</li>
 *   <li><b>玩家进入 10 格内</b>——每 tick 用原版 {@code distanceToSqr} 判定，命中即删；</li>
 *   <li><b>同一只宠物再次创建</b>——{@link #register} 先删掉旧句柄再记新的，一只宠物最多一个点；</li>
 *   <li><b>宠物被召唤 / 传送到玩家身边</b>——{@link #dismiss}，见下；</li>
 *   <li><b>宠物被收回（含区域收回）</b>——{@link #dismiss} / {@link #dismissWithin}。</li>
 * </ol>
 *
 * <p>第 4、5 条必须由调用方显式通知：10 格判定算的是「玩家 ↔ 路径点」，而召唤 / 收回挪的是宠物，
 * 路径点本身没动，距离一点没变，靠 tick 永远等不到。</p>
 *
 * <p>跨维度的路径点不参与第 2 条：玩家和它不在同一空间，算距离没有意义（而且换维度后距离可能
 * 恰好落进 10 格内，会误删）。维度键对不上就直接跳过。</p>
 *
 * <p>断线时只清表、不回调 Xaero：{@code LoggingOut} 阶段小地图会话已在销毁，再去操作它的
 * {@code WaypointSet} 只会抛异常。</p>
 */
public final class PetWaypointTracker {

    /** 自动消失的距离：10 格。与需求里的「10 米」对应（MC 一格 = 一米）。 */
    private static final double DISMISS_DISTANCE = 10.0;

    private static final Map<UUID, Tracked> ACTIVE = new HashMap<>();

    private PetWaypointTracker() {
    }

    /**
     * 登记一个新建的路径点。同一只宠物已有路径点时先删旧的。
     *
     * @param petUuid        宠物 UUID，作为「一只宠物一个点」的键
     * @param handle         已创建成功的 Xaero 句柄
     * @param checkProximity 是否参与 10 格自动消失。宠物在 Sable 子级里时坐标是子级本地坐标，
     *                       与世界坐标不同空间，距离判定会误判，调用方应传 false
     */
    public static void register(UUID petUuid, XaeroWaypointCompat.Handle handle, boolean checkProximity) {
        if (petUuid == null || handle == null) return;
        // 先清旧的：一只宠物最多留一个点。
        dismiss(petUuid);
        ACTIVE.put(petUuid, new Tracked(handle, checkProximity));
    }

    /**
     * 立刻删掉某只宠物的路径点。宠物被召唤到玩家身边、或者被收回磁盘时由调用方触发。
     *
     * <p>没建过点（表里没有这条）时什么都不做，所以可以在每个召唤 / 收回入口无脑调用，不必先判断。</p>
     */
    public static void dismiss(UUID petUuid) {
        if (petUuid == null) return;
        Tracked tracked = ACTIVE.remove(petUuid);
        if (tracked != null) {
            XaeroWaypointCompat.remove(tracked.handle);
        }
    }

    /** 每客户端 tick 调用一次：清掉玩家已走到 10 格内的路径点。 */
    public static void tick() {
        dismissWithin(DISMISS_DISTANCE);
    }

    /**
     * 把玩家身边 {@code range} 格内的路径点一次性删掉——区域收回用。
     *
     * <p>区域收回在服务端是按「宠物位置 ↔ 玩家」的距离筛的，客户端不知道最终收回了哪几只，
     * 所以这里用同样的距离口径近似：路径点记的就是宠物的最后已知位置，在场宠物的两者基本重合。
     * 跨维度的点不受影响（服务端也只收当前维度的）。</p>
     */
    public static void dismissWithin(double range) {
        if (ACTIVE.isEmpty() || range <= 0) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) return;
        String dimension = XaeroWaypointCompat.currentDimensionKey();
        if (dimension == null) return;
        double rangeSqr = range * range;

        Iterator<Map.Entry<UUID, Tracked>> iterator = ACTIVE.entrySet().iterator();
        while (iterator.hasNext()) {
            Tracked tracked = iterator.next().getValue();
            if (!tracked.checkProximity) continue;
            XaeroWaypointCompat.Handle handle = tracked.handle;
            // 玩家不在这个路径点的维度里就跳过：距离跨维度没有意义，硬算会误删。
            if (!dimension.equals(handle.getDimensionKey())) continue;
            // 用原版方法而不是手算 dx*dx+dy*dy+dz*dz：Sable 对这几个方法做了 @Overwrite，
            // 手算会绕过它的坐标投影。
            double distanceSqr = minecraft.player.distanceToSqr(
                    handle.getX() + 0.5,
                    handle.getY() + 0.5,
                    handle.getZ() + 0.5);
            if (distanceSqr <= rangeSqr) {
                XaeroWaypointCompat.remove(handle);
                iterator.remove();
            }
        }
    }

    /** 断线 / 离开世界时丢弃全部句柄（不回调 Xaero，会话已经销毁）。 */
    public static void clear() {
        ACTIVE.clear();
    }

    private static final class Tracked {
        private final XaeroWaypointCompat.Handle handle;
        private final boolean checkProximity;

        private Tracked(XaeroWaypointCompat.Handle handle, boolean checkProximity) {
            this.handle = handle;
            this.checkProximity = checkProximity;
        }
    }
}

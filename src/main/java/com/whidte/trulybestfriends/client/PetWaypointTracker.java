package com.whidte.trulybestfriends.client;

import com.whidte.trulybestfriends.compat.XaeroWaypointCompat;
import net.minecraft.client.Minecraft;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 宠物临时路径点的客户端生命周期管理：
 * 同一只宠物仅保留一个路径点；玩家进入 10 格内、主动召唤/传送/收回或区域收回时清理；
 * 断线时仅清表不回调已销毁的小地图会话。
 */
public final class PetWaypointTracker {

    private static final double DISMISS_DISTANCE = 10.0;
    private static final Map<UUID, Tracked> ACTIVE = new HashMap<>();

    private PetWaypointTracker() {}

    /** 登记新建路径点；checkProximity 在 Sable 子级中应传 false。 */
    public static void register(UUID petUuid, XaeroWaypointCompat.Handle handle, boolean checkProximity) {
        if (petUuid == null || handle == null) return;
        dismiss(petUuid);
        ACTIVE.put(petUuid, new Tracked(handle, checkProximity));
    }

    /** 立即移除某只宠物的路径点。 */
    public static void dismiss(UUID petUuid) {
        if (petUuid == null) return;
        Tracked tracked = ACTIVE.remove(petUuid);
        if (tracked != null) XaeroWaypointCompat.remove(tracked.handle);
    }

    public static void tick() {
        dismissWithin(DISMISS_DISTANCE);
    }

    /** 清理玩家同维度下距其 range 格内的路径点（使用原版 distanceToSqr 以兼容 Sable）。 */
    public static void dismissWithin(double range) {
        if (ACTIVE.isEmpty() || range <= 0) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.player.level() == null) return;
        String dimension = minecraft.player.level().dimension().location().toString();
        double rangeSqr = range * range;

        ACTIVE.values().removeIf(tracked -> {
            if (!tracked.checkProximity) return false;
            XaeroWaypointCompat.Handle handle = tracked.handle;
            if (!dimension.equals(handle.getDimensionKey())) return false;
            if (minecraft.player.distanceToSqr(
                    handle.getX() + 0.5, handle.getY() + 0.5, handle.getZ() + 0.5) <= rangeSqr) {
                XaeroWaypointCompat.remove(handle);
                return true;
            }
            return false;
        });
    }

    /** 断线 / 离开世界时丢弃全部句柄。 */
    public static void clear() {
        ACTIVE.clear();
    }

    private record Tracked(XaeroWaypointCompat.Handle handle, boolean checkProximity) {}
}

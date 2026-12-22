package com.whidte.trulybestfriends.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 按住群体收回键时，用末影人同款紫色粒子在玩家周围勾勒出收回半径。
 *
 * <p>固定按客户端 tick（20 Hz）投放，脱离渲染帧率，并用可变 {@link BlockPos.MutableBlockPos}
 * 做垂直碰撞查找，避免每帧多次射线检测与临时对象分配。</p>
 */
public final class AreaRecallRangeRenderer {
    /** 圆周上的基准采样点数（对应当前最小半径）。 */
    private static final int BASE_SAMPLE_COUNT = 32;
    /** 采样点数上限，避免大半径时光是粒子就拖慢帧率。 */
    private static final int MAX_SAMPLE_COUNT = 192;
    /** 每个客户端 tick 投放到世界中的粒子数（固定 20 Hz）。 */
    private static final int PARTICLES_PER_TICK = 12;
    /** 向下寻找地表的最远距离（方块）。 */
    private static final int SURFACE_SEARCH_DEPTH = 6;
    /** 超过该距离的粒子不投放，交给渲染距离自然裁剪。 */
    private static final double MAX_PARTICLE_DISTANCE_SQR = 64.0D * 64.0D;

    private static final BlockPos.MutableBlockPos SEARCH_POS = new BlockPos.MutableBlockPos();
    private static int cursor;

    private AreaRecallRangeRenderer() {}

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        double range;
        if (AreaRecallKeyHandler.isHolding()) {
            range = AreaRecallKeyHandler.currentRange();
        } else if (minecraft.screen instanceof com.whidte.trulybestfriends.tab.SummonWheelScreen wheel
                && wheel.isAreaRecallSelected()) {
            range = wheel.currentAreaRecallRange();
        } else {
            return;
        }

        ClientLevel level = minecraft.level;
        Player player = minecraft.player;
        if (level == null || player == null) return;
        int samples = Math.min(MAX_SAMPLE_COUNT,
                Math.max(BASE_SAMPLE_COUNT, (int) Math.round(range * 12.0D)));
        double playerX = player.getX();
        double playerY = player.getY();
        double playerZ = player.getZ();

        for (int i = 0; i < PARTICLES_PER_TICK; i++) {
            double angle = 2.0D * Math.PI * cursor / samples;
            cursor = (cursor + 1) % samples;
            spawnAt(level, playerX, playerY, playerZ, range, angle);
        }
    }

    private static void spawnAt(ClientLevel level, double playerX, double playerY, double playerZ,
                                double range, double angle) {
        double x = playerX + Math.cos(angle) * range;
        double z = playerZ + Math.sin(angle) * range;
        double y = surfaceY(level, x, playerY, z);
        double dx = x - playerX;
        double dy = y - playerY;
        double dz = z - playerZ;
        if (dx * dx + dy * dy + dz * dz > MAX_PARTICLE_DISTANCE_SQR) return;
        level.addParticle(ModParticleTypes.SHORT_PORTAL.get(), x, y + 0.1D, z,
                0.0D, 0.0D, 0.0D);
    }

    /** 使用可变方块坐标向下寻找首个碰撞表面；找不到时退回玩家脚下。 */
    private static double surfaceY(ClientLevel level, double x, double startY, double z) {
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        int by = Mth.floor(startY);
        for (int offset = 0; offset <= SURFACE_SEARCH_DEPTH; offset++) {
            SEARCH_POS.set(bx, by - offset, bz);
            BlockState state = level.getBlockState(SEARCH_POS);
            if (state.isAir()) continue;
            VoxelShape shape = state.getCollisionShape(level, SEARCH_POS);
            if (!shape.isEmpty()) {
                return (by - offset) + shape.max(Direction.Axis.Y);
            }
        }
        return startY;
    }
}

package com.whidte.trulybestfriends.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.whidte.trulybestfriends.Config;
import com.whidte.trulybestfriends.network.AreaRecallPacket;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import com.whidte.trulybestfriends.trulybestfriends;
import org.lwjgl.glfw.GLFW;

/**
 * 用于群体收回的毫秒级按住状态：轻点按默认半径收回，
 * 按住则浮出瓶子动画并可用滚轮调节收回半径。
 */
public final class AreaRecallKeyHandler {
    /** 短于该时长视为轻点，直接按默认半径收回。 */
    private static final long HOLD_START_MILLIS = 300L;
    private static final int BOTTLE_SIZE = 16;
    /** 半径数字相对瓶子左侧的间距（GUI 像素）。 */
    private static final int NUMBER_GAP = 3;
    private static final ResourceLocation ABSORPTION_BOTTLE = ResourceLocation.fromNamespaceAndPath(
            "truly_best_friends", "textures/gui/absorption_bottle.png");

    public static final KeyMapping AREA_RECALL_KEY = new KeyMapping(
            "key.trulybestfriends.area_recall",
            InputConstants.UNKNOWN.getValue(),
            "key.categories.trulybestfriends");

    private static final Component[] RANGE_LABELS = buildRangeLabels();

    private static Component[] buildRangeLabels() {
        Component[] labels = new Component[17];
        for (int i = 1; i <= 16; i++) {
            labels[i] = Component.literal(Integer.toString(i));
        }
        return labels;
    }

    private enum State { IDLE, HOLDING }

    private static State state = State.IDLE;
    private static long pressStartMillis;
    private static int recallRange = Config.areaRecallDefaultRange;
    private static java.util.UUID activePlayerUuid;
    private static net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> activeDimension;
    private static boolean keyHeld;

    private AreaRecallKeyHandler() {}

    /** 断开连接时清空仅客户端持有的按键与范围缓存。 */
    public static void clear() {
        state = State.IDLE;
        pressStartMillis = 0L;
        recallRange = Mth.clamp(Config.areaRecallDefaultRange, 1, 16);
        activePlayerUuid = null;
        activeDimension = null;
        keyHeld = false;
    }

    /** 当本处理器接管了该事件时返回 true（调用方应取消该事件）。 */
    public static boolean onKeyInput(int keyCode, int scanCode, int action) {
        if (!AREA_RECALL_KEY.matches(keyCode, scanCode)) return false;
        return handleAction(action);
    }

    /** 处理绑定到鼠标按键时的按下与松开。 */
    public static boolean onMouseInput(int button, int action) {
        if (!AREA_RECALL_KEY.matchesMouse(button)) return false;
        return handleAction(action);
    }

    private static boolean handleAction(int action) {
        if (action == GLFW.GLFW_PRESS) {
            keyHeld = true;
            if (state == State.IDLE && SummonKeyHandler.canStartHold(Minecraft.getInstance())) {
                beginPress();
                return true;
            }
            return false;
        }
        if (action == GLFW.GLFW_RELEASE) {
            keyHeld = false;
            if (state == State.HOLDING) {
                releaseKey();
                return true;
            }
        }
        return false;
    }

    private static void beginPress() {
        refreshPlayer(Minecraft.getInstance().player);
        // 每次按下都回到配置的默认半径，只有按住期间滚动滚轮才会改变它。
        recallRange = Mth.clamp(Config.areaRecallDefaultRange, 1, 16);
        pressStartMillis = Util.getMillis();
        state = State.HOLDING;
    }

    private static void releaseKey() {
        long heldMillis = Util.getMillis() - pressStartMillis;
        state = State.IDLE;
        // 轻点：按默认半径收回；按住：按滚轮调好的半径收回。
        sendAreaRecall(heldMillis < HOLD_START_MILLIS
                ? Mth.clamp(Config.areaRecallDefaultRange, 1, 16) : recallRange);
    }

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            clear();
            return;
        }
        refreshPlayer(minecraft.player);
        if (state == State.HOLDING && (minecraft.screen != null || !keyHeld)) {
            state = State.IDLE;
        }
    }

    /** 按住期间接管移动输入，避免松开前角色移动。 */
    public static void applyMovementInput(Input input) {
        if (state == State.HOLDING) SummonKeyHandler.applyHeldMovementInput(input);
    }

    /** 按住状态下滚动滚轮调节收回半径。 */
    public static boolean onMouseScroll(double verticalDelta) {
        if (state != State.HOLDING) return false;
        if (verticalDelta == 0.0D) return false;
        recallRange = Mth.clamp(recallRange + (verticalDelta > 0.0D ? 1 : -1), 1, 16);
        return true;
    }

    /** 渲染屏幕右侧的瓶子贴图，以及其左侧的当前半径数字。 */
    public static void renderBottle(GuiGraphics graphics) {
        if (state != State.HOLDING) return;
        int x = SummonKeyHandler.bottleX(graphics, BOTTLE_SIZE);
        int y = SummonKeyHandler.bottleY(graphics, BOTTLE_SIZE);
        graphics.blit(ABSORPTION_BOTTLE, x, y, 0, 0, BOTTLE_SIZE, BOTTLE_SIZE, BOTTLE_SIZE, BOTTLE_SIZE);
        renderRangeNumber(graphics, x, y);
    }

    /** 半径数字紧贴瓶子左侧，末影人粒子同款的紫红色。 */
    private static void renderRangeNumber(GuiGraphics graphics, int bottleX, int bottleY) {
        Component text = RANGE_LABELS[Mth.clamp(recallRange, 1, 16)];
        var font = Minecraft.getInstance().font;
        int textWidth = font.width(text);
        graphics.drawString(font, text, bottleX - NUMBER_GAP - textWidth,
                bottleY + (BOTTLE_SIZE - font.lineHeight) / 2, 0xB762D1, true);
    }

    private static void sendAreaRecall(int range) {
        // 与 ActionButton 的 Shift 点击同一条路：先把身边这个半径内的临时点清掉，再发包。
        PetWaypointTracker.dismissWithin(range);
        trulybestfriends.CHANNEL.sendToServer(new AreaRecallPacket(Mth.clamp(range, 1, 16)));
    }

    /** 当前是否处于按住状态（供范围粒子渲染读取）。 */
    public static boolean isHolding() {
        return state == State.HOLDING;
    }

    /** 当前正在调节的半径。 */
    public static int currentRange() {
        return recallRange;
    }

    private static void refreshPlayer(LocalPlayer player) {
        java.util.UUID uuid = player.getUUID();
        net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim = player.level() == null
                ? null : player.level().dimension();
        if (!uuid.equals(activePlayerUuid) || dim != activeDimension) {
            activePlayerUuid = uuid;
            activeDimension = dim;
            keyHeld = false;
            state = State.IDLE;
        }
    }
}

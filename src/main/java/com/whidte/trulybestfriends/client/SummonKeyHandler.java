package com.whidte.trulybestfriends.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.math.Axis;
import com.whidte.trulybestfriends.Config;
import com.whidte.trulybestfriends.network.PetTeamData;
import com.whidte.trulybestfriends.network.RequestPetDataPacket;
import com.whidte.trulybestfriends.network.RequestTeamDataPacket;
import com.whidte.trulybestfriends.network.SetLastSummonPacket;
import com.whidte.trulybestfriends.network.SummonPetPacket;
import com.whidte.trulybestfriends.tab.SummonWheelData;
import com.whidte.trulybestfriends.tab.SummonWheelScreen;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.Input;
import net.minecraft.resources.ResourceLocation;
import com.whidte.trulybestfriends.trulybestfriends;
import org.lwjgl.glfw.GLFW;

import java.util.UUID;

/** 用于重复召唤、瓶子切换与径向选择的毫秒级按住状态。 */
public final class SummonKeyHandler {
    private static final long ROTATION_START_MILLIS = 300L;
    private static final long RELEASE_TEXTURE_MILLIS = 390L;
    private static final long WHEEL_START_MILLIS = 400L;
    private static final int BOTTLE_SIZE = 16;
    private static final ResourceLocation WORLD_IN_A_BOTTLE = ResourceLocation.fromNamespaceAndPath(
            "truly_best_friends", "textures/gui/world_in_a_bottle.png");
    private static final ResourceLocation RELEASE_BOTTLE = ResourceLocation.fromNamespaceAndPath(
            "truly_best_friends", "textures/gui/release_bottle.png");

    public static final KeyMapping SUMMON_KEY = new KeyMapping(
            "key.trulybestfriends.summon_wheel",
            InputConstants.UNKNOWN.getValue(),
            "key.categories.trulybestfriends");

    private enum State { IDLE, HOLDING, WHEEL }

    private static State state = State.IDLE;
    private static long pressStartMillis;
    private static UUID lastSummonedPet;
    private static UUID activePlayer;
    private static SummonWheelScreen activeWheel;
    private static boolean keyHeld;
    private static boolean snapshotsRequested;

    private SummonKeyHandler() {}

    /** 断开连接时清空仅客户端持有的按键与上次召唤缓存，避免跨服务器泄露状态。 */
    public static void clear() {
        state = State.IDLE;
        pressStartMillis = 0L;
        lastSummonedPet = null;
        activePlayer = null;
        activeWheel = null;
        keyHeld = false;
        snapshotsRequested = false;
    }

    /** 当本处理器接管了该事件时返回 true（调用方应取消该事件）。 */
    public static boolean onKeyInput(int keyCode, int scanCode, int action) {
        if (!matchesKey(keyCode, scanCode)) return false;
        return handleAction(action);
    }

    /** 处理绑定到鼠标按键时的按下与松开。 */
    public static boolean onMouseInput(int button, int action) {
        if (!matchesMouse(button)) return false;
        return handleAction(action);
    }

    private static boolean handleAction(int action) {
        if (action == GLFW.GLFW_PRESS) {
            keyHeld = true;
            if (state == State.IDLE && canStartHold(Minecraft.getInstance())) {
                beginPress();
                return true;
            }
            return false;
        }
        if (action == GLFW.GLFW_RELEASE) {
            keyHeld = false;
            if (state == State.HOLDING || state == State.WHEEL) {
                releaseKey();
                return true;
            }
        }
        return false;
    }

    static boolean canStartHold(Minecraft minecraft) {
        return minecraft.player != null
                && minecraft.getConnection() != null
                && minecraft.screen == null;
    }

    private static void beginPress() {
        Minecraft minecraft = Minecraft.getInstance();
        refreshPlayer(minecraft.player.getUUID());
        snapshotsRequested = false;
        if (lastSummonedPet == null) {
            lastSummonedPet = SummonWheelData.resolveLastSummon();
        }
        if (!ClientEvents.isTabKeySharedWithSummon() && lastSummonedPet == null) {
            openWheel();
        } else {
            pressStartMillis = Util.getMillis();
            state = State.HOLDING;
        }
    }

    private static void releaseKey() {
        if (state == State.HOLDING) {
            long heldMillis = Util.getMillis() - pressStartMillis;
            state = State.IDLE;
            snapshotsRequested = false;
            if (heldMillis < ROTATION_START_MILLIS) {
                if (ClientEvents.isTabKeySharedWithSummon()) {
                    ClientEvents.openPetTab();
                } else if (lastSummonedPet != null) {
                    sendSummon(lastSummonedPet);
                }
            }
        } else if (state == State.WHEEL) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.screen instanceof SummonWheelScreen wheel) wheel.finishSelection();
            else state = State.IDLE;
        }
    }

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            clear();
            return;
        }
        refreshPlayer(minecraft.player.getUUID());
        if (state == State.HOLDING && minecraft.screen != null) {
            state = State.IDLE;
        }
        if (state == State.WHEEL && !(minecraft.screen instanceof SummonWheelScreen)) {
            activeWheel = null;
            state = State.IDLE;
        }
        if (state == State.HOLDING
                && keyHeld
                && !snapshotsRequested
                && Util.getMillis() - pressStartMillis >= ROTATION_START_MILLIS) {
            snapshotsRequested = true;
            requestSnapshots();
        }
        if (state == State.HOLDING
                && keyHeld
                && Util.getMillis() - pressStartMillis >= WHEEL_START_MILLIS) {
            openWheel();
        } else if (state == State.WHEEL && !keyHeld
                && minecraft.screen instanceof SummonWheelScreen wheel) {
            wheel.finishSelection();
        }
    }

    public static void applyMovementInput(Input input) {
        if (state == State.HOLDING || state == State.WHEEL) applyHeldMovementInput(input);
    }

    static void applyHeldMovementInput(Input input) {
        Minecraft minecraft = Minecraft.getInstance();
        boolean up = isMovementKeyDown(minecraft.options.keyUp);
        boolean down = isMovementKeyDown(minecraft.options.keyDown);
        boolean left = isMovementKeyDown(minecraft.options.keyLeft);
        boolean right = isMovementKeyDown(minecraft.options.keyRight);
        input.up = up;
        input.down = down;
        input.left = left;
        input.right = right;
        input.forwardImpulse = movementImpulse(up, down);
        input.leftImpulse = movementImpulse(left, right);
        input.jumping = isMovementKeyDown(minecraft.options.keyJump);
    }

    static int bottleX(GuiGraphics graphics, int size) {
        return Math.max(0, graphics.guiWidth() - Config.summonBottleRightOffset - size);
    }

    static int bottleY(GuiGraphics graphics, int size) {
        return Math.max(0, Math.min(graphics.guiHeight() - size,
                (graphics.guiHeight() - size) / 2 + Config.summonBottleVerticalOffset));
    }

    private static float movementImpulse(boolean positive, boolean negative) {
        return positive == negative ? 0.0F : positive ? 1.0F : -1.0F;
    }

    private static boolean isMovementKeyDown(KeyMapping keyMapping) {
        InputConstants.Key key = ((com.whidte.trulybestfriends.mixin.KeyMappingAccessor) keyMapping).trulybestfriends$getKey();
        long window = Minecraft.getInstance().getWindow().getWindow();
        if (key.getType() == InputConstants.Type.KEYSYM) {
            return InputConstants.isKeyDown(window, key.getValue());
        }
        if (key.getType() == InputConstants.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
        }
        return keyMapping.isDown();
    }

    public static void renderBottle(GuiGraphics graphics) {
        if (state != State.HOLDING && state != State.WHEEL) return;
        long heldMillis = Util.getMillis() - pressStartMillis;
        boolean wheel = state == State.WHEEL;
        if (state == State.HOLDING && !keyHeld && heldMillis >= WHEEL_START_MILLIS) {
            return;
        }
        int x = bottleX(graphics, BOTTLE_SIZE);
        int y = bottleY(graphics, BOTTLE_SIZE);
        float rotation;
        ResourceLocation texture;
        if (wheel || heldMillis >= RELEASE_TEXTURE_MILLIS) {
            rotation = 0.0F;
            texture = RELEASE_BOTTLE;
        } else {
            rotation = heldMillis < ROTATION_START_MILLIS
                    ? 0.0F
                    : 180.0F * (heldMillis - ROTATION_START_MILLIS)
                    / (RELEASE_TEXTURE_MILLIS - ROTATION_START_MILLIS);
            texture = WORLD_IN_A_BOTTLE;
        }

        graphics.pose().pushPose();
        try {
            graphics.pose().translate(x + BOTTLE_SIZE / 2.0F, y + BOTTLE_SIZE / 2.0F, 0.0F);
            graphics.pose().mulPose(Axis.ZP.rotationDegrees(-rotation));
            graphics.pose().translate(-BOTTLE_SIZE / 2.0F, -BOTTLE_SIZE / 2.0F, 0.0F);
            graphics.blit(texture, 0, 0, 0, 0, BOTTLE_SIZE, BOTTLE_SIZE, BOTTLE_SIZE, BOTTLE_SIZE);
        } finally {
            graphics.pose().popPose();
        }
    }

    private static void openWheel() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.getConnection() == null
                || minecraft.screen != null) {
            state = State.IDLE;
            return;
        }
        if (!snapshotsRequested) {
            snapshotsRequested = true;
            requestSnapshots();
        }
        SummonWheelScreen wheel = new SummonWheelScreen();
        activeWheel = wheel;
        state = State.WHEEL;
        minecraft.setScreen(wheel);
    }

    private static void requestSnapshots() {
        trulybestfriends.CHANNEL.sendToServer(RequestPetDataPacket.requestFullList());
        trulybestfriends.CHANNEL.sendToServer(new RequestTeamDataPacket());
    }

    public static void rememberSummon(UUID petUuid) {
        Minecraft minecraft = Minecraft.getInstance();
        if (petUuid != null && minecraft.player != null) {
            activePlayer = minecraft.player.getUUID();
            lastSummonedPet = petUuid;
        }
    }

    private static void sendSummon(UUID petUuid) {
        rememberSummon(petUuid);
        // 轮盘召唤一定会把宠物挪到玩家身边（服务端按 Recalled 分流成「放出」或「传送」），
        // 原来标在旧位置的临时点就此作废。
        PetWaypointTracker.dismiss(petUuid);
        trulybestfriends.CHANNEL.sendToServer(new SummonPetPacket(petUuid));
    }

    public static boolean matchesKey(int keyCode, int scanCode) {
        return SUMMON_KEY.matches(keyCode, scanCode);
    }

    public static boolean matchesMouse(int button) {
        return SUMMON_KEY.matchesMouse(button);
    }

    public static void completeWheel(SummonWheelScreen wheel, UUID selectedPet, int selectedSlot) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen == wheel) minecraft.setScreen(null);
        if (activeWheel == wheel) activeWheel = null;
        state = State.IDLE;
        snapshotsRequested = false;
        if (selectedPet != null) {
            sendSummon(selectedPet);
            if (selectedSlot >= 1) {
                int colorIndex = PetTeamData.TEAM_COLORS.indexOf(SummonWheelData.selectedTeamColor());
                trulybestfriends.CHANNEL.sendToServer(new SetLastSummonPacket(colorIndex, selectedSlot));
            }
        }
    }

    public static void wheelRemoved(SummonWheelScreen wheel) {
        if (activeWheel == wheel) {
            activeWheel = null;
            if (state == State.WHEEL) state = State.IDLE;
        } else if (state == State.WHEEL && Minecraft.getInstance().screen != wheel) {
            state = State.IDLE;
        }
    }

    private static void refreshPlayer(UUID playerUuid) {
        if (!playerUuid.equals(activePlayer)) {
            activePlayer = playerUuid;
            lastSummonedPet = null;
            activeWheel = null;
            keyHeld = false;
            state = State.IDLE;
        }
    }
}

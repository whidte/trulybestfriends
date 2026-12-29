package com.whidte.trulybestfriends.tab;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.whidte.trulybestfriends.Config;
import com.whidte.trulybestfriends.client.PetWaypointTracker;
import com.whidte.trulybestfriends.client.SummonKeyHandler;
import com.whidte.trulybestfriends.network.AreaRecallPacket;
import com.whidte.trulybestfriends.network.PetTeamData;
import com.whidte.trulybestfriends.network.SummonTeamPacket;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.Map;
import java.util.UUID;

import static com.whidte.trulybestfriends.tab.RenderHelper.renderDefaultPreview;
import static com.whidte.trulybestfriends.tab.RenderHelper.withBlend;
import static com.whidte.trulybestfriends.tab.RenderHelper.withScissor;
import static com.whidte.trulybestfriends.tab.TrulyConstants.ABSORPTION_BOTTLE_ICON;
import static com.whidte.trulybestfriends.tab.TrulyConstants.BASE_SCALE;
import static com.whidte.trulybestfriends.tab.TrulyConstants.LIST_ENTRY_SCALE_RATIO;
import static com.whidte.trulybestfriends.tab.TrulyConstants.RELEASE_BOTTLE_ICON;
import static com.whidte.trulybestfriends.tab.TrulyConstants.WORLD_IN_A_BOTTLE_ICON;
import static com.whidte.trulybestfriends.tab.TrulyConstants.guiTexture;

/** 用于当前编队队伍八名成员的按住选择式轮盘界面。 */
public final class SummonWheelScreen extends Screen {
    private static final ResourceLocation WHEEL = guiTexture("wheel");
    private static final ResourceLocation POINTER = guiTexture("wheel_pointer");
    private static final ResourceLocation IMPERIAL_ORDER = guiTexture("imperial_order");
    private static final ResourceLocation RADIAL_BACKGROUND = guiTexture("radial_background");
    private static final int WHEEL_SIZE = 100;
    /**
     * 未选中方向的压暗系数。0.35 会让外圈在夜晚与洞穴地形上几乎看不见，
     * 0.62 又让选中段与未选中段分辨不出来，取中间值。
     */
    private static final float POINTER_DIM = 0.50F;
    /** 未选中槽位宠物的亮度系数：保证可辨识度，同时与选中状态（1.0）拉开明暗差异。 */
    private static final float UNSELECTED_PET_BRIGHTNESS = 0.60F;
    private static final int RADIAL_BACKGROUND_TEXTURE_SIZE = 128;
    private static final int IMPERIAL_ORDER_SIZE = 50;
    private static final int BOTTLE_ICON_SIZE = 16;
    private static final int SLOT_SIZE = 40;
    private static final int DEAD_ZONE_RADIUS = 18;
    /**
     * 中心宠物名的缩放。原生字形行高 9px，0.75 之后约 6.75px：比全尺寸小一档，中文仍能辨认，
     * 又和下方 0.5 倍的提示文字拉开层次。
     */
    private static final float CENTER_NAME_SCALE = 0.75F;
    /**
     * 名字遮挡框的宽度（屏幕像素）：中心徽记边长 50 左右各内缩 3px，即 44。
     */
    private static final int CENTER_NAME_MAX_WIDTH = 44;
    /**
     * 名字的最大宽度，单位是**字体单位**（即未缩放时的像素），由屏宽除以缩放反推：
     * 44 / 0.75 ≈ 58.7，取 58，渲染后 43.5px。
     */
    private static final int CENTER_NAME_MAX_TEXT_WIDTH = (int) (CENTER_NAME_MAX_WIDTH / CENTER_NAME_SCALE);
    /** 名字块顶边相对轮盘中心的下移量。缩到 0.75 后底边仍在 cy+11，与下方提示文字齐平。 */
    private static final int CENTER_NAME_Y_OFFSET = 4;
    private static final long CENTER_NAME_SCROLL_START_WAIT_MS = 1000L;
    private static final long CENTER_NAME_SCROLL_MOVE_MS = 4000L;
    private static final long CENTER_NAME_SCROLL_END_WAIT_MS = 1000L;
    private static final long CENTER_NAME_SCROLL_CYCLE_MS = CENTER_NAME_SCROLL_START_WAIT_MS
            + CENTER_NAME_SCROLL_MOVE_MS + CENTER_NAME_SCROLL_END_WAIT_MS;
    /**
     * 取消提示相对轮盘中心的下移量。八个宠物槽外移后，下方槽的下沿到 85，
     * 这里必须一起下移，否则文字会压到槽上。
     */
    private static final int CANCEL_TEXT_Y_OFFSET = 89;
    private static final int[] DIRECTION_SLOTS = {1, 5, 6, 7, 8, 4, 3, 2};
    /**
     * 八个方向的宠物槽中心相对轮盘中心的偏移，从「上」起顺时针。
     * 轴向 65 / 对角 53（原 62 / 50，各向外推 3）：外推后轴向槽的内沿落在 oct_d 45、
     * 对角槽的内角落在 oct_d 46.7，都让开了外环的环带（40.4~43.4），槽不再被环压住。
     */
    private static final int[][] SLOT_OFFSETS = {
            {0, -65}, {53, -53}, {65, 0}, {53, 53},
            {0, 65}, {-53, 53}, {-65, 0}, {-53, -53}
    };
    /**
     * 八个方向各自在 100×100 贴图空间里的重绘范围，顺序与 {@link #DIRECTION_SLOTS} 一致。
     * 每块必须覆盖该方向（含其外圈节点）的全部像素、且不含任何相邻方向的像素：
     * 八边形在顶点处是 45° 折角，框放宽一点就会顺带点亮邻边的一截。
     * 这组值由开发期脚本 analyze_clips.py 按贴图反推并验证（自身覆盖 100%、越界 0）。
     */
    private static final int[][] POINTER_CLIPS = {
            {33, 5, 67, 12}, {68, 7, 93, 32}, {88, 33, 95, 67}, {68, 68, 93, 93},
            {33, 88, 67, 95}, {7, 68, 32, 93}, {5, 33, 12, 67}, {7, 7, 32, 32}
    };

    private final PreviewEntityCache previewCache = new PreviewEntityCache();
    private final KeyMapping[] movementKeys;
    private final boolean[] movementKeysHeldOnOpen;
    /**
     * 上一次推给原版的物理按下状态，用来把同步改成「边沿触发」。
     * 界面打开时原版不再更新 KeyMapping，这些键只能由本类自己轮询 GLFW；
     * 而潜行 / 疾跑在本版本是 ToggleKeyMapping：玩家开启「切换潜行 / 切换疾跑」后，
     * {@code setDown(true)} 的语义是翻转（{@code setDown(!isDown())}）而不是置位，
     * 每 tick 无脑推一次原始状态会让它每秒翻转二十次。
     * 因此只在 true↔false 变化的那一下推一次：普通映射本就幂等，切换型映射正好
     * 对应「一次按下 = 一次翻转、松开不动作」。
     */
    private final boolean[] movementKeysRawDown;
    /**
     * 打开界面前的按键冲突上下文，关闭时还原。
     * NeoForge 在 {@code Options.setForgeKeybindProperties()} 里把 keyUp / keyJump / keyShift /
     * keySprint 这些移动类按键统统设成 {@code KeyConflictContext.IN_GAME}，而它的
     * {@code isActive()} 就是「当前没有界面打开」。{@code KeyMapping.isDown()} 是
     * {@code isDown && isConflictContextAndModifierActive()}，所以界面一打开，无论 isDown
     * 字段是什么，这两个键的 isDown() 都恒为 false —— 只把状态写进映射没有任何效果。
     * 界面前进 / 跳跃之所以还能用，是因为它们由 MovementInputUpdateEvent 直接写进 Input。
     */
    private final IKeyConflictContext shiftConflictContext;
    private final IKeyConflictContext sprintConflictContext;
    private int selectedDirection = -1;
    private int activeAreaRecallSlot;
    private int areaRecallRange = Mth.clamp(Config.areaRecallDefaultRange, 1, 16);
    private UUID centerNamePet;
    private long centerNameScrollStartMillis;
    private boolean completed;

    public boolean isAreaRecallSelected() {
        return !completed && selectedDirection >= 0 && activeAreaRecallSlot > 0
                && DIRECTION_SLOTS[selectedDirection] == activeAreaRecallSlot;
    }

    public int currentAreaRecallRange() {
        return areaRecallRange;
    }

    public SummonWheelScreen() {
        super(Component.translatable("key.trulybestfriends.summon_wheel"));
        Minecraft minecraft = Minecraft.getInstance();
        // 潜行与疾跑也必须纳入：KeyboardHandler 只在 screen == null 时才把按下的键写进
        // KeyMapping，界面一打开这两个键就再也不会被置位，潜行与疾跑会彻底失效。
        movementKeys = new KeyMapping[]{
                minecraft.options.keyUp, minecraft.options.keyDown,
                minecraft.options.keyLeft, minecraft.options.keyRight,
                minecraft.options.keyJump,
                minecraft.options.keyShift, minecraft.options.keySprint
        };
        movementKeysHeldOnOpen = new boolean[movementKeys.length];
        movementKeysRawDown = new boolean[movementKeys.length];
        shiftConflictContext = minecraft.options.keyShift.getKeyConflictContext();
        sprintConflictContext = minecraft.options.keySprint.getKeyConflictContext();
        long window = minecraft.getWindow().getWindow();
        for (int i = 0; i < movementKeys.length; i++) {
            movementKeysHeldOnOpen[i] = movementKeys[i].isDown();
            movementKeysRawDown[i] = isPhysicallyDown(window, movementKeys[i]);
        }
    }

    @Override
    protected void init() {
        super.init();
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.playSound(SoundEvents.BOOK_PAGE_TURN, 1.0F, 1.0F);
        }
        // Minecraft.setScreen 会先 KeyMapping.releaseAll() 把所有映射清零，所以要把打开
        // 瞬间仍按住的键补回去。已经仍是按下的不能再推：切换型映射的 release() 内部
        // setDown(false) 不生效、状态本来就保留着，重复置位等于把它反向切掉。
        // 另外这两个键必须先换掉冲突上下文，否则 isDown() 恒为 false，见 shiftConflictContext。
        if (minecraft != null) {
            minecraft.options.keyShift.setKeyConflictContext(KeyConflictContext.UNIVERSAL);
            minecraft.options.keySprint.setKeyConflictContext(KeyConflictContext.UNIVERSAL);
        }
        for (int i = 0; i < movementKeys.length; i++) {
            if (movementKeysHeldOnOpen[i] && !movementKeys[i].isDown()) {
                movementKeysRawDown[i] = true;
                movementKeys[i].setDown(true);
            }
        }
        syncMovementKeys();
    }

    @Override
    public void tick() {
        super.tick();
        syncMovementKeys();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderWheelBackground(graphics);
        int centerX = width / 2;
        int centerY = height / 2;
        Map<Integer, UUID> members = SummonWheelData.selectedTeamSlots();
        activeAreaRecallSlot = SummonWheelData.selectedTeamAreaRecallSlot();
        selectedDirection = directionAt(mouseX - centerX, mouseY - centerY, members, activeAreaRecallSlot);

        for (int direction = 0; direction < DIRECTION_SLOTS.length; direction++) {
            int slot = DIRECTION_SLOTS[direction];
            UUID uuid = members.get(slot);
            int slotX = centerX + SLOT_OFFSETS[direction][0] - SLOT_SIZE / 2;
            int slotY = centerY + SLOT_OFFSETS[direction][1] - SLOT_SIZE / 2;
            if (uuid != null) {
                LivingEntity entity = previewEntity(uuid);
                if (entity != null) {
                    if (direction == selectedDirection) {
                        graphics.renderOutline(slotX, slotY, SLOT_SIZE, SLOT_SIZE, 0xFFFFFFFF);
                    }
                    float brightness = direction == selectedDirection ? 1.0F : UNSELECTED_PET_BRIGHTNESS;
                    RenderSystem.setShaderColor(brightness, brightness, brightness, 1.0F);
                    try {
                        renderPet(graphics, slotX, slotY, entity);
                    } finally {
                        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
                    }
                }
            } else if (activeAreaRecallSlot > 0 && slot == activeAreaRecallSlot) {
                if (direction == selectedDirection) {
                    graphics.renderOutline(slotX, slotY, SLOT_SIZE, SLOT_SIZE, 0xFFFFFFFF);
                }
                float brightness = direction == selectedDirection ? 1.0F : UNSELECTED_PET_BRIGHTNESS;
                RenderSystem.setShaderColor(brightness, brightness, brightness, 1.0F);
                try {
                    withBlend(() -> graphics.blit(ABSORPTION_BOTTLE_ICON,
                            slotX + (SLOT_SIZE - BOTTLE_ICON_SIZE) / 2, slotY + (SLOT_SIZE - BOTTLE_ICON_SIZE) / 2,
                            0, 0, BOTTLE_ICON_SIZE, BOTTLE_ICON_SIZE, BOTTLE_ICON_SIZE, BOTTLE_ICON_SIZE));
                } finally {
                    RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
                }
            }
        }

        int wheelX = centerX - WHEEL_SIZE / 2;
        int wheelY = centerY - WHEEL_SIZE / 2;
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 100.0F);
        try {
            // 这三层贴图都带 alpha（wheel_pointer 的方形节点斜面是 40% / 50% 的半透明高光与阴影）。
            // 1.21.1 的 GuiGraphics.innerBlit(ResourceLocation, ...) 是立即绘制、不经过 RenderType，
            // 也不自己开关混合（1.20.1 的同名方法会自行 enable/disable），混合状态完全取决于此处的
            // 全局设置；而 position_tex 着色器只丢弃 a==0 的像素，其余 alpha 在未开混合时被当成
            // 不透明 ⇒ 斜面会显示成实心白块与实心黑块。
            withBlend(() -> {
                graphics.blit(IMPERIAL_ORDER,
                        centerX - IMPERIAL_ORDER_SIZE / 2, centerY - IMPERIAL_ORDER_SIZE / 2,
                        0, 0, IMPERIAL_ORDER_SIZE, IMPERIAL_ORDER_SIZE,
                        IMPERIAL_ORDER_SIZE, IMPERIAL_ORDER_SIZE);
                RenderSystem.setShaderColor(POINTER_DIM, POINTER_DIM, POINTER_DIM, 1.0F);
                try {
                    graphics.blit(POINTER, wheelX, wheelY, 0, 0,
                            WHEEL_SIZE, WHEEL_SIZE, WHEEL_SIZE, WHEEL_SIZE);
                } finally {
                    RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
                }
                if (selectedDirection >= 0) {
                    int[] clip = POINTER_CLIPS[selectedDirection];
                    withScissor(graphics, wheelX + clip[0], wheelY + clip[1],
                            wheelX + clip[2], wheelY + clip[3],
                            () -> graphics.blit(POINTER, wheelX, wheelY, 0, 0,
                                    WHEEL_SIZE, WHEEL_SIZE, WHEEL_SIZE, WHEEL_SIZE));
                }
                graphics.blit(WHEEL, wheelX, wheelY, 0, 0,
                        WHEEL_SIZE, WHEEL_SIZE, WHEEL_SIZE, WHEEL_SIZE);
            });
            if (selectedDirection >= 0) {
                if (isAreaRecallSelected()) {
                    withBlend(() -> graphics.blit(ABSORPTION_BOTTLE_ICON,
                            centerX - BOTTLE_ICON_SIZE / 2, centerY - BOTTLE_ICON_SIZE / 2 - 10,
                            0, 0, BOTTLE_ICON_SIZE, BOTTLE_ICON_SIZE,
                            BOTTLE_ICON_SIZE, BOTTLE_ICON_SIZE));
                    renderAreaRecallCenterLabel(graphics, centerX, centerY);
                    renderHalfSizeCentered(graphics,
                            Component.translatable("trulybestfriends.wheel.release_area_recall"),
                            centerX, centerY + 11, 0x4A4238);
                } else {
                    UUID selected = members.get(DIRECTION_SLOTS[selectedDirection]);
                    if (selected != null) {
                        LivingEntity entity = previewEntity(selected);
                        if (entity != null) {
                            renderPet(graphics, centerX - SLOT_SIZE / 2,
                                    centerY - SLOT_SIZE / 2 - 10, entity);
                        }
                        renderCenterName(graphics, petName(selected), centerX, centerY, selected);
                        renderHalfSizeCentered(graphics,
                                Component.translatable("trulybestfriends.wheel.release_summon"),
                                centerX, centerY + 11, 0x4A4238);
                    }
                }
            } else {
                boolean bottleHovered = isOverBottle(mouseX, mouseY);
                graphics.blit(bottleHovered ? RELEASE_BOTTLE_ICON : WORLD_IN_A_BOTTLE_ICON,
                        centerX - BOTTLE_ICON_SIZE / 2, centerY - BOTTLE_ICON_SIZE / 2 - 10,
                        0, 0, BOTTLE_ICON_SIZE, BOTTLE_ICON_SIZE,
                        BOTTLE_ICON_SIZE, BOTTLE_ICON_SIZE);
                renderHalfSizeCentered(graphics,
                        Component.translatable(bottleHovered
                                ? "trulybestfriends.wheel.summon_team"
                                : "trulybestfriends.wheel.select_pet"),
                        centerX, centerY + 11, 0x4A4238);
            }
            renderHalfSizeCentered(graphics,
                    Component.translatable("trulybestfriends.wheel.cancel"),
                    centerX, centerY + CANCEL_TEXT_Y_OFFSET, 0xFFFFFF);
        } finally {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            graphics.pose().popPose();
        }
    }

    /** 径向底图按 1:1 绘制（128×128），只在中心垫一层柔光，不做放大。 */
    private void renderWheelBackground(GuiGraphics graphics) {
        int centerX = width / 2;
        int centerY = height / 2;
        int left = centerX - RADIAL_BACKGROUND_TEXTURE_SIZE / 2;
        int top = centerY - RADIAL_BACKGROUND_TEXTURE_SIZE / 2;
        withBlend(() -> graphics.blit(RADIAL_BACKGROUND, left, top, 0, 0,
                RADIAL_BACKGROUND_TEXTURE_SIZE, RADIAL_BACKGROUND_TEXTURE_SIZE,
                RADIAL_BACKGROUND_TEXTURE_SIZE, RADIAL_BACKGROUND_TEXTURE_SIZE));
    }

    private int directionAt(double dx, double dy, Map<Integer, UUID> members, int areaRecallSlot) {
        if (dx * dx + dy * dy < DEAD_ZONE_RADIUS * DEAD_ZONE_RADIUS) return -1;
        double clockwiseFromNorth = Math.atan2(dx, -dy);
        int direction = Math.floorMod((int) Math.floor(
                (clockwiseFromNorth + Math.PI / 8.0) / (Math.PI / 4.0)), 8);
        int slot = DIRECTION_SLOTS[direction];
        return (members.containsKey(slot) || (areaRecallSlot > 0 && slot == areaRecallSlot)) ? direction : -1;
    }

    private void renderAreaRecallCenterLabel(GuiGraphics graphics, int centerX, int centerY) {
        Component label = Component.translatable("trulybestfriends.wheel.area_recall_label", areaRecallRange);
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(centerX, centerY + CENTER_NAME_Y_OFFSET, 0.0F);
            graphics.pose().scale(CENTER_NAME_SCALE, CENTER_NAME_SCALE, 1.0F);
            graphics.drawString(font, label, -font.width(label) / 2, 0, 0x5A1A7A, false);
        } finally {
            graphics.pose().popPose();
        }
    }

    /** 与宠物列表一致的显示名称：存在 CustomName 时使用它，否则使用实体类型名称。 */
    private Component petName(UUID uuid) {
        CompoundTag nbt = SummonWheelData.petNbt(uuid);
        return nbt == null ? Component.empty() : PetDataLoader.displayName(minecraft, nbt);
    }

    /** 轮盘中心处采用宠物列表风格的名称渲染：按 {@link #CENTER_NAME_SCALE} 缩小，过长时横向滚动。 */
    private void renderCenterName(GuiGraphics graphics, Component name, int centerX, int centerY, UUID petUuid) {
        if (!petUuid.equals(centerNamePet)) {
            centerNamePet = petUuid;
            centerNameScrollStartMillis = System.currentTimeMillis();
        }
        int textWidth = font.width(name);
        int boxWidth = Math.round(CENTER_NAME_MAX_TEXT_WIDTH * CENTER_NAME_SCALE);
        int boxHeight = Math.round(font.lineHeight * CENTER_NAME_SCALE);
        int boxX = centerX - boxWidth / 2;
        int boxY = centerY + CENTER_NAME_Y_OFFSET;
        graphics.enableScissor(boxX, boxY - 1, boxX + boxWidth, boxY + boxHeight + 1);
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(boxX, boxY, 0.0F);
            graphics.pose().scale(CENTER_NAME_SCALE, CENTER_NAME_SCALE, 1.0F);
            if (textWidth <= CENTER_NAME_MAX_TEXT_WIDTH) {
                graphics.drawString(font, name, (CENTER_NAME_MAX_TEXT_WIDTH - textWidth) / 2, 0, 0x1F1A14, false);
            } else {
                int overflow = textWidth - CENTER_NAME_MAX_TEXT_WIDTH;
                long elapsed = Math.floorMod(System.currentTimeMillis() - centerNameScrollStartMillis,
                        CENTER_NAME_SCROLL_CYCLE_MS);
                long movingElapsed = elapsed - CENTER_NAME_SCROLL_START_WAIT_MS;
                int scrollOffset = movingElapsed <= 0 ? 0
                        : movingElapsed >= CENTER_NAME_SCROLL_MOVE_MS ? overflow
                        : (int) (overflow * movingElapsed / (float) CENTER_NAME_SCROLL_MOVE_MS);
                graphics.drawString(font, name, -scrollOffset, 0, 0x1F1A14, false);
            }
        } finally {
            graphics.pose().popPose();
            graphics.disableScissor();
        }
    }

    /** 半尺寸居中提示文字（通过 pose 缩放 0.5 倍）。 */
    private void renderHalfSizeCentered(GuiGraphics graphics, Component text, int centerX, int y, int color) {
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(centerX, y, 0.0F);
            graphics.pose().scale(0.5F, 0.5F, 1.0F);
            graphics.drawString(font, text, -font.width(text) / 2, 0, color, false);
        } finally {
            graphics.pose().popPose();
        }
    }

    private LivingEntity previewEntity(UUID uuid) {
        return previewCache.get(minecraft != null ? minecraft.level : null, uuid, SummonWheelData.petNbt(uuid));
    }

    private static void renderPet(GuiGraphics graphics, int x, int y, LivingEntity pet) {
        withScissor(graphics, x, y, x + SLOT_SIZE, y + SLOT_SIZE,
                () -> renderDefaultPreview(graphics, x + SLOT_SIZE / 2, y + 30,
                        BASE_SCALE * LIST_ENTRY_SCALE_RATIO, pet, false));
    }

    public void finishSelection() {
        if (completed) return;
        if (isAreaRecallSelected()) {
            completed = true;
            PetWaypointTracker.dismissWithin(areaRecallRange);
            PacketDistributor.sendToServer(new AreaRecallPacket(areaRecallRange));
            SummonKeyHandler.completeWheel(this, null, -1);
            return;
        }
        completed = true;
        Map<Integer, UUID> members = SummonWheelData.selectedTeamSlots();
        UUID selected = selectedDirection >= 0 ? members.get(DIRECTION_SLOTS[selectedDirection]) : null;
        int slot = selected != null ? DIRECTION_SLOTS[selectedDirection] : -1;
        if (selected != null && !SummonWheelData.isSummonable(selected)) selected = null;
        SummonKeyHandler.completeWheel(this, selected, slot);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalDelta, double verticalDelta) {
        if (isAreaRecallSelected() && verticalDelta != 0.0D) {
            areaRecallRange = Mth.clamp(areaRecallRange + (verticalDelta > 0.0D ? 1 : -1), 1, 16);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalDelta, verticalDelta);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 1) {
            completed = true;
            SummonKeyHandler.completeWheel(this, null, -1);
            return true;
        }
        if (button == 0) {
            if (selectedDirection >= 0) {
                finishSelection();
                return true;
            }
            if (isOverBottle(mouseX, mouseY)) {
                completed = true;
                int colorIndex = PetTeamData.TEAM_COLORS.indexOf(SummonWheelData.selectedTeamColor());
                PacketDistributor.sendToServer(new SummonTeamPacket(colorIndex));
                SummonKeyHandler.completeWheel(this, null, -1);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (SummonKeyHandler.matchesMouse(button)) {
            finishSelection();
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private boolean isOverBottle(double mouseX, double mouseY) {
        int centerX = width / 2;
        int centerY = height / 2;
        return mouseX >= centerX - BOTTLE_ICON_SIZE / 2 && mouseX < centerX + BOTTLE_ICON_SIZE / 2
                && mouseY >= centerY - BOTTLE_ICON_SIZE / 2 - 10
                && mouseY < centerY + BOTTLE_ICON_SIZE / 2 - 10;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        setMovementKeyState(keyCode, scanCode, true);
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        setMovementKeyState(keyCode, scanCode, false);
        if (SummonKeyHandler.matchesKey(keyCode, scanCode)) {
            finishSelection();
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    private void setMovementKeyState(int keyCode, int scanCode, boolean down) {
        for (int i = 0; i < movementKeys.length; i++) {
            if (movementKeys[i].matches(keyCode, scanCode)) pushKeyState(i, down);
        }
    }

    /** 只在物理状态真正变化的那一下推给原版，见 {@link #movementKeysRawDown} 的说明。 */
    private void pushKeyState(int index, boolean down) {
        if (movementKeysRawDown[index] == down) return;
        movementKeysRawDown[index] = down;
        movementKeys[index].setDown(down);
    }

    private void syncMovementKeys() {
        if (minecraft == null) return;
        long window = minecraft.getWindow().getWindow();
        for (int i = 0; i < movementKeys.length; i++) {
            pushKeyState(i, isPhysicallyDown(window, movementKeys[i]));
        }
    }

    /**
     * 直接读 GLFW 的原始按键状态：界面打开时原版不会再更新 KeyMapping，只能自己轮询。
     * 改键不影响这里，{@link KeyMapping#getKey()} 拿到的始终是当前绑定；键鼠两种绑定
     * 类型都覆盖，其余类型（SCANCODE 等模组注册的键）退回映射自身状态。
     */
    private static boolean isPhysicallyDown(long window, KeyMapping keyMapping) {
        InputConstants.Key key = keyMapping.getKey();
        if (key.getType() == InputConstants.Type.KEYSYM) {
            return InputConstants.isKeyDown(window, key.getValue());
        }
        if (key.getType() == InputConstants.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
        }
        return keyMapping.isDown();
    }

    @Override
    public void onClose() {
        if (!completed) {
            completed = true;
            SummonKeyHandler.completeWheel(this, null, -1);
        }
    }

    @Override
    public void removed() {
        if (minecraft != null) {
            minecraft.options.keyShift.setKeyConflictContext(shiftConflictContext);
            minecraft.options.keySprint.setKeyConflictContext(sprintConflictContext);
        }
        previewCache.clear();
        SummonKeyHandler.wheelRemoved(this);
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

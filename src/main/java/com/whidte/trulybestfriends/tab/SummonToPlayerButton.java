package com.whidte.trulybestfriends.tab;

import com.whidte.trulybestfriends.Config;
import com.whidte.trulybestfriends.ReviveCostResolver;
import com.whidte.trulybestfriends.client.PetWaypointTracker;
import com.whidte.trulybestfriends.client.SummonKeyHandler;
import com.whidte.trulybestfriends.compat.PlayerInventoryScanner;
import com.whidte.trulybestfriends.network.DirectTeleportPetToPlayerPacket;
import com.whidte.trulybestfriends.network.RecallPetPacket;
import com.whidte.trulybestfriends.network.ReleaseRecalledPetPacket;
import com.whidte.trulybestfriends.network.RevivePetPacket;
import com.whidte.trulybestfriends.network.TeleportPetToPlayerPacket;
import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;
import java.util.UUID;

import static com.whidte.trulybestfriends.tab.TrulyConstants.*;
import static com.whidte.trulybestfriends.tab.RenderHelper.*;

/**
 * 左下角按钮。普通模式：召唤已收回的宠物。死亡模式：复活已死亡的宠物（消耗物品）。
 * 通过 10 参数 blit 缩放 widgets.png 中的纹理区域至 20px 高度。
 */
class SummonToPlayerButton extends TabWidget {
    private static final int TEX_W = 256;
    private static final int TEX_H = 256;
    private static final int SRC_CAP = 5;
    private static final int SRC_MID = 190;
    private static final int SRC_H = 20;
    private static final int COLOR_DISABLED = 0x555555;
    private static final int COLOR_NORMAL = 0xFFFFFF;
    private static final int COLOR_HOVERED = 0xFFFF55;
    private static final int COLOR_REVIVE_OK = 0x55FF55;

    private long lastClickTick;
    private UUID cachedReviveUuid;
    private CompoundTag cachedReviveNbt;
    private int cachedReviveInvChanges = -1;
    private int cachedReviveCheckSecond = -1;
    private boolean cachedHasReviveItems;

    public SummonToPlayerButton(int x, int y, int width, TrulyScreen screen) {
        super(x, y, width, SRC_H, screen, Component.empty());
    }

    /** 白名单或全局自然死亡下的实体无法通过本模组复活。 */
    private boolean isPetNotRevivable() {
        CompoundTag nbt = screen.getSelectedNbt();
        return nbt != null && Config.isNoReviveEntity(nbt.getString("EntityType"));
    }

    private boolean isPetOnShoulder() {
        java.util.UUID uuid = screen.getSelectedUuid();
        return uuid != null && screen.isPetOnShoulder(uuid);
    }

    /** 检查收回/召唤冷却（Config.recallCooldownMs），与 ActionButton 共用 */
    private boolean isRecallCooldownActive() {
        java.util.UUID uuid = screen.getSelectedUuid();
        if (uuid == null) return true;
        long last = screen.cooldowns.getOrDefault(uuid, 0L);
        return System.currentTimeMillis() - last < Config.recallCooldownMs;
    }

    private long getReviveCooldownRemainingMs() {
        CompoundTag nbt = screen.getSelectedNbt();
        if (nbt == null || Config.reviveCooldownSeconds <= 0 || !nbt.contains("LastDeathTime")) return 0;
        long remaining = nbt.getLong("LastDeathTime") + Config.reviveCooldownSeconds * 1000L - screen.currentServerTimeMillis();
        return Math.max(0, remaining);
    }

    /** 检查本地玩家背包中是否有足够的复活物品。创造模式玩家或免费复活始终通过。 */
    private boolean hasReviveItems() {
        var player = screen.getMinecraft().player;
        if (player == null) return false;
        UUID uuid = screen.getSelectedUuid();
        CompoundTag nbt = screen.getSelectedNbt();
        int invChanges = player.getInventory().getTimesChanged();
        int checkSecond = player.tickCount / 20;
        if (Objects.equals(cachedReviveUuid, uuid)
                && cachedReviveNbt == nbt
                && cachedReviveInvChanges == invChanges
                && cachedReviveCheckSecond == checkSecond) {
            return cachedHasReviveItems;
        }
        ReviveCostResolver.ReviveCost cost = Config.resolveReviveCost(nbt);
        boolean result;
        if (cost.isFree() || player.isCreative()) {
            result = true;
        } else {
            var item = resolveReviveItem(cost);
            result = item != null && (PlayerInventoryScanner.hasMatchingItems(player, stack -> stack.is(item), cost.count())
                    || (nbt != null && nbt.getBoolean(RevivePetPacket.HAS_REVIVE_ITEMS_TAG)));
        }
        cachedReviveUuid = uuid;
        cachedReviveNbt = nbt;
        cachedReviveInvChanges = invChanges;
        cachedReviveCheckSecond = checkSecond;
        cachedHasReviveItems = result;
        return result;
    }

    @Override
    public void renderWidget(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (!screen.hasSelection()) return;

        boolean dead = screen.isSelectedPetDead();
        boolean onShoulder = isPetOnShoulder();
        boolean recalled = screen.isSelectedPetRecalled();
        boolean itemForm = screen.isSelectedPetItemForm();
        boolean cooldown = screen.isButtonCooldownActive(lastClickTick);
        boolean recallCooldown = isRecallCooldownActive();
        boolean notRevivable = dead && isPetNotRevivable();
        boolean hasItems = !dead || notRevivable || hasReviveItems();
        long reviveCooldownRemainingMs = dead ? getReviveCooldownRemainingMs() : 0;
        boolean reviveCooldown = reviveCooldownRemainingMs > 0;

        if (notRevivable) {
            this.active = false;
        } else if (dead) {
            this.active = hasItems && !cooldown && !reviveCooldown;
        } else if (recalled || itemForm) {
            this.active = !recallCooldown;
        } else {
            this.active = !onShoulder && !cooldown;
        }

        int v = !this.active ? 46 : (isHovered() ? 86 : 66);

        int midW = width - SRC_CAP * 2;
        ResourceLocation tex = WIDGETS_TEXTURE;

        g.blit(tex, getX(), getY(), SRC_CAP, SRC_H, 0, v, SRC_CAP, SRC_H, TEX_W, TEX_H);
        tileBlitH(g, tex, getX() + SRC_CAP, getY(), midW, SRC_H, SRC_CAP, v, SRC_MID, SRC_H, TEX_W, TEX_H);
        g.blit(tex, getX() + SRC_CAP + midW, getY(), SRC_CAP, SRC_H, 195, v, SRC_CAP, SRC_H, TEX_W, TEX_H);

        Component label;
        if (notRevivable) {
            label = Component.translatable("trulybestfriends.revive.not_revivable");
        } else if (dead && reviveCooldown) {
            label = Component.translatable("trulybestfriends.revive.cooldown", (reviveCooldownRemainingMs + 999) / 1000);
        } else if (dead) {
            label = Component.translatable("trulybestfriends.revive.label");
        } else if (screen.canSwapToSelectedPet() && !Screen.hasShiftDown()) {
            label = Component.translatable("trulybestfriends.ride_swap.label");
        } else {
            label = Component.translatable("trulybestfriends.summon_to_player.label");
        }

        int color = !this.active ? COLOR_DISABLED
                : (dead ? COLOR_REVIVE_OK : (isHovered() ? COLOR_HOVERED : COLOR_NORMAL));

        var font = screen.font();
        int maxTextWidth = width - 2;
        var lines = font.split(label, maxTextWidth);
        int totalHeight = lines.size() * font.lineHeight;
        int lineY = getY() + (height - totalHeight) / 2;
        for (var line : lines) {
            int textX = getX() + (width - font.width(line)) / 2;
            g.drawString(font, line, textX, lineY, color);
            lineY += font.lineHeight;
        }
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        if (!screen.hasSelection()) return;
        boolean directTeleport = Screen.hasShiftDown() && screen.canSwapToSelectedPet();

        if (screen.isSelectedPetDead()) {
            // 白名单中的实体类型无法复活
            if (isPetNotRevivable()) return;
            if (screen.isButtonCooldownActive(lastClickTick)) return;
            if (getReviveCooldownRemainingMs() > 0) return;
            if (!hasReviveItems()) return;
            lastClickTick = screen.currentGameTick();
            // 乐观更新：立即在缓存中把宠物标记为存活并设置 1 点生命值
            CompoundTag nbt = screen.getSelectedNbt();
            if (nbt != null) {
                nbt.putFloat("Health", 1.0f);
                nbt.remove("Recalled");
                nbt.remove("TBF_State");
                nbt.remove("DeathTime");
                nbt.remove("HurtTime");
                screen.markNbtCacheMutated();
            }
            trulybestfriends.CHANNEL.sendToServer(new RevivePetPacket(screen.getSelectedUuid()));
            return;
        }

        // 已收回或已收回为物品的宠物：通过 RecallPetPacket / ReleaseRecalledPetPacket 释放，
        // 受 Config.recallCooldownMs 约束
        boolean recalled = screen.isSelectedPetRecalled();
        if (recalled || screen.isSelectedPetItemForm()) {
            if (isRecallCooldownActive()) return;
            long now = System.currentTimeMillis();
            java.util.UUID uuid = screen.getSelectedUuid();
            if (uuid != null) {
                screen.cooldowns.put(uuid, now);
            }
            // 乐观更新：仅在磁盘存储状态时清除 Recalled 标记
            if (recalled) {
                screen.clearOptimisticBoundRecalled(uuid, true);
                CompoundTag nbt = screen.getSelectedNbt();
                if (nbt != null) {
                    nbt.remove("Recalled");
                    screen.markNbtCacheMutated();
                }
            }
            // 召唤放出后宠物落在玩家身边，旧位置的临时点作废。
            PetWaypointTracker.dismiss(screen.getSelectedUuid());
            trulybestfriends.CHANNEL.sendToServer(directTeleport
                    ? new ReleaseRecalledPetPacket(screen.getSelectedUuid())
                    : new RecallPetPacket(screen.getSelectedUuid()));
            // 未加载（“丢失”）的宠物也可以召唤，因此始终刷新快速召唤。
            SummonKeyHandler.rememberSummon(screen.getSelectedUuid());
            return;
        }

        if (isPetOnShoulder() || screen.isButtonCooldownActive(lastClickTick)) return;
        lastClickTick = screen.currentGameTick();
        // 宠物在世界上：这一下是把它传送到玩家身边，旧位置的临时点作废。
        PetWaypointTracker.dismiss(screen.getSelectedUuid());
        trulybestfriends.CHANNEL.sendToServer(directTeleport
                ? new DirectTeleportPetToPlayerPacket(screen.getSelectedUuid())
                : new TeleportPetToPlayerPacket(screen.getSelectedUuid()));
        SummonKeyHandler.rememberSummon(screen.getSelectedUuid());
    }
}

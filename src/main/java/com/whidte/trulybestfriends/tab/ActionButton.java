package com.whidte.trulybestfriends.tab;

import net.neoforged.neoforge.network.PacketDistributor;

import com.whidte.trulybestfriends.Config;
import com.whidte.trulybestfriends.client.PetWaypointTracker;
import com.whidte.trulybestfriends.compat.ModularGolemsCompat;
import com.whidte.trulybestfriends.network.AreaRecallPacket;
import com.whidte.trulybestfriends.network.RecallPetPacket;
import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

import static com.whidte.trulybestfriends.tab.TrulyConstants.*;

class ActionButton extends AbstractWidget {
	private static final ResourceLocation ICON_RECALL = ResourceLocation.fromNamespaceAndPath("truly_best_friends", "textures/gui/empty_bottle.png");
	private static final ResourceLocation ICON_SUMMON = ResourceLocation.fromNamespaceAndPath("truly_best_friends", "textures/gui/world_in_a_bottle.png");
	private static final ResourceLocation ICON_AREA_RECALL = ResourceLocation.fromNamespaceAndPath("truly_best_friends", "textures/gui/absorption_bottle.png");
	private static final int ICON_SIZE = 16;

	private final TrulyScreen screen;
	private final HoverDelay hoverDelay = new HoverDelay();

	public ActionButton(int x, int y, TrulyScreen screen) {
		super(x, y, 20, 20, Component.empty());
		this.screen = screen;
	}

	private long getLastClickTime() {
		UUID uuid = screen.getSelectedUuid();
		return uuid != null ? screen.cooldowns.getOrDefault(uuid, 0L) : 0;
	}

	private void setLastClickTime(long time) {
		UUID uuid = screen.getSelectedUuid();
		if (uuid != null) {
			screen.cooldowns.put(uuid, time);
		}
	}

	private Component getDynamicTooltip() {
		if (screen.isSelectedPetDead()) {
			return Component.translatable("trulybestfriends.action.dead").setStyle(Style.EMPTY.withColor(ChatFormatting.RED));
		}
		long remaining = getLastClickTime() + Config.recallCooldownMs - System.currentTimeMillis();
		if (remaining > 0) {
			double secs = remaining / 1000.0;
			return Component.translatable("trulybestfriends.action.cooldown", String.format("%.1f", secs))
					.setStyle(Style.EMPTY.withColor(ChatFormatting.GRAY));
		}
		boolean recalled = screen.isSelectedPetRecalled();
		boolean itemForm = screen.isSelectedPetItemForm();
		if (recalled || itemForm) {
			return Component.translatable(screen.canSwapToSelectedPet()
					? "trulybestfriends.ride_swap.label"
					: "trulybestfriends.action.summon");
		}
		UUID uuid = screen.getSelectedUuid();
		CompoundTag nbt = screen.getSelectedNbt();
		if (Config.recallRange >= 0 && nbt != null && !screen.isPetOnShoulder(uuid) && isOutOfRange(nbt)) {
			return Component.translatable("trulybestfriends.recall.out_of_range")
					.setStyle(Style.EMPTY.withColor(ChatFormatting.RED));
		}
		return Component.translatable("trulybestfriends.action.recall");
	}

	@Override
	public void renderWidget(@NotNull GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
		if (!screen.hasSelection()) return;

		boolean shiftHeld = Screen.hasShiftDown();
		boolean dead = screen.isSelectedPetDead();
		boolean itemForm = screen.isSelectedPetItemForm();
		boolean recalled = screen.isSelectedPetRecalled();
		this.active = shiftHeld || !dead;

		int frameV;
		if (dead && !shiftHeld) {
			frameV = 40;
		} else {
			frameV = isHovered() ? 20 : 0;
		}
		guiGraphics.blit(WIDGET_BUTTON, getX(), getY(), 0, frameV, 20, 20, 256, 256);

		// 居中 16x16 图标
		ResourceLocation icon;
		if (shiftHeld) {
			icon = ICON_AREA_RECALL;
		} else if (recalled || itemForm) {
			icon = ICON_SUMMON;
		} else {
			icon = ICON_RECALL;
		}
		int iconX = getX() + (width - ICON_SIZE) / 2;
		int iconY = getY() + (height - ICON_SIZE) / 2;
		guiGraphics.blit(icon, iconX, iconY, 0, 0, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);

		boolean hovered = mouseX >= getX() && mouseX <= getX() + width
				&& mouseY >= getY() && mouseY <= getY() + height;
		boolean tooltipReady = hoverDelay.isReady(hovered ? this : null);
		if (hovered) {
			if (shiftHeld || tooltipReady) {
				Component tooltip = shiftHeld ? getAreaRecallTooltip() : getDynamicTooltip();
				guiGraphics.renderTooltip(screen.font(), tooltip, mouseX, mouseY);
			}
		}
	}

	@Override
	public void onClick(double mouseX, double mouseY) {
		if (!screen.hasSelection()) return;

		// 按住 Shift：区域收回——忽略冷却和死亡状态
		if (Screen.hasShiftDown()) {
			// 客户端不知道服务端最终收走了哪几只，按同一套距离口径把身边 range 格内的点一起清掉。
			PetWaypointTracker.dismissWithin(screen.areaRecallRange);
			PacketDistributor.sendToServer(new AreaRecallPacket(screen.areaRecallRange));
			return;
		}

		if (screen.isSelectedPetDead()) return;
		long now = System.currentTimeMillis();
		if (now - getLastClickTime() < Config.recallCooldownMs) return;
		UUID uuid = screen.getSelectedUuid();
		CompoundTag nbt = screen.getSelectedNbt();
		boolean currentlyRecalled = nbt != null && nbt.getBoolean("Recalled");
		boolean currentlyItemForm = ModularGolemsCompat.isItemForm(nbt);

		if (!currentlyRecalled && !currentlyItemForm && nbt != null && Config.recallRange >= 0
				&& !screen.isPetOnShoulder(uuid) && isOutOfRange(nbt)) {
			return;
		}

		setLastClickTime(now);
		// 这一下是「召唤」还是「收回」都会让宠物离开原来标的位置（召唤=挪到玩家身边，
		// 收回=进了磁盘），旧位置的临时点都作废，两个方向一并删。
		PetWaypointTracker.dismiss(uuid);
		PacketDistributor.sendToServer(new RecallPetPacket(uuid));

		if (nbt != null && !currentlyItemForm) {
			if (currentlyRecalled) {
				screen.clearOptimisticBoundRecalled(uuid, true);
				nbt.remove("Recalled");
			} else {
				nbt.putBoolean("Recalled", true);
			}
		}
	}

	private boolean isOutOfRange(CompoundTag nbt) {
		var player = screen.getMinecraft().player;
		if (player == null) return true;

		if (nbt.contains("Dimension")) {
			String dim = nbt.getString("Dimension");
			if (!dim.equals(player.level().dimension().location().toString())) return true;
		}

		if (nbt.contains("Pos")) {
			var posList = nbt.getList("Pos", 6);
			if (posList.size() >= 3) {
				// 走 Entity#distanceToSqr(double,double,double)：Sable 用 @Overwrite 把它换成
				// SubLevel 感知的全局空间距离；手算 dx/dy/dz 在坐标位于子级 plot 网格内时会误判。
				// 保留开方的写法以维持与原本完全相同的语义（含 recallRange 为负数时的表现）。
				double distance = Math.sqrt(player.distanceToSqr(
						posList.getDouble(0), posList.getDouble(1), posList.getDouble(2)));
				if (distance > Config.recallRange) return true;
			}
		}

		return false;
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput narration) {
		this.defaultButtonNarrationText(narration);
	}

	private Component getAreaRecallTooltip() {
		return Component.translatable("trulybestfriends.action.area_recall", screen.areaRecallRange);
	}
}

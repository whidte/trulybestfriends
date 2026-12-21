package com.whidte.trulybestfriends.tab;

import com.whidte.trulybestfriends.network.PetIOUtil;
import com.whidte.trulybestfriends.network.SetPriorityPacket;
import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

import static com.whidte.trulybestfriends.tab.RenderHelper.blitNineSlice;
import static com.whidte.trulybestfriends.tab.RenderHelper.renderDefaultPreview;
import static com.whidte.trulybestfriends.tab.RenderHelper.withScissor;
import static com.whidte.trulybestfriends.tab.TrulyConstants.*;

class PetEntry extends TabWidget {
	static final int LIST_PREVIEW_WIDTH = ENTRY_WIDTH - 2;
	static final int LIST_PREVIEW_HEIGHT = ENTRY_HEIGHT - 9 - 2;

	private final int index;

	public PetEntry(int x, int y, int width, int height, Component message, int index, TrulyScreen screen) {
		super(x, y, width, height, screen, message);
		this.index = index;
	}

	boolean isSelected() {
		return screen.selectedPetIndex == index;
	}

	UUID petUuid() {
		return screen.petUuids.get(index);
	}

	@Override
	public void renderWidget(@NotNull GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
		boolean isSelected = isSelected();
		int vOffset = isSelected ? ENTRY_HEIGHT : 0;
		blitNineSlice(guiGraphics, PET_ENTRY, getX(), getY(), width, height,
				0, vOffset, ENTRY_TEXTURE_WIDTH, ENTRY_HEIGHT, ENTRY_SLICE,
				ENTRY_TEXTURE_WIDTH, ENTRY_HEIGHT * 2);

		var font = screen.getMinecraft().font;
		UUID uuid = screen.petUuids.get(index);
		CompoundTag nbt = screen.petNbtCache.get(uuid);
		boolean isDead = isDeadNbt(nbt);
		int textColor = isDead ? 0xFF5555 : (isSelected ? 0xFFFFFF : 0xA0A0A0);
		int textY = getY() + height - 9;

		LivingEntity pet = screen.getPreviewEntity(uuid);
		if (pet != null) {
			renderListPreview(guiGraphics, pet, getX() + 1, getY() + 1);
		}

		int priority = PetIOUtil.clampPriority(
				screen.petPriorities.getOrDefault(uuid, PetIOUtil.DEFAULT_PRIORITY));
		if (priority <= 5 || Screen.hasShiftDown()) {
			int srcU = 198 + (priority - 1) * 8;
			guiGraphics.blit(WIDGETS_TEXTURE, getX() + 1, getY() + 1, srcU, 22, 8, 8, 256, 256);
		}

		int textWidth = font.width(getMessage());
		int availableWidth = width - 6;
		if (textWidth <= availableWidth) {
			guiGraphics.drawString(font, getMessage(), getX() + (width - textWidth) / 2, textY - 1, textColor);
		} else {
			guiGraphics.enableScissor(getX() + 3, getY(), getX() + width - 3, getY() + height);
			try {
				int scrollOffset = RenderHelper.scrollingOffset(textWidth - availableWidth + 12);
				guiGraphics.drawString(font, getMessage(), getX() + 3 - scrollOffset, textY - 1, textColor);
			} finally {
				guiGraphics.disableScissor();
			}
		}
	}

	/** 在指定预览矩形内渲染与宠物列表条目完全一致的模型预览。 */
	static void renderListPreview(GuiGraphics guiGraphics, LivingEntity pet, int boxX, int boxY) {
		int miniX = boxX + LIST_PREVIEW_WIDTH / 2;
		int miniY = boxY + (ENTRY_HEIGHT - 9) / 2 + 6;
		withScissor(guiGraphics, boxX, boxY, boxX + LIST_PREVIEW_WIDTH, boxY + LIST_PREVIEW_HEIGHT,
				() -> renderDefaultPreview(guiGraphics, miniX, miniY, BASE_SCALE * LIST_ENTRY_SCALE_RATIO, pet, false));
	}

	@Override
	public void onClick(double mouseX, double mouseY) {
		if (Screen.hasShiftDown()) {
			UUID uuid = screen.petUuids.get(index);
			int oldPrio = screen.petPriorities.getOrDefault(uuid, 6);
			int newPrio = oldPrio - 1;
			if (newPrio < 1) newPrio = 6;
			screen.petPriorities.put(uuid, newPrio);
			writePriorityToDisk(uuid, newPrio);
			screen.sortNeeded = true;
			return;
		}
		if (screen.selectedPetIndex != index) screen.deletePromptUuid = null;
		screen.selectedPetIndex = index;
		screen.updateButtonVisibility();
		screen.adjustScaleForCurrentPet();
		screen.rotX = DEFAULT_ROT_X;
		screen.rotY = DEFAULT_ROT_Y;
	}

	private void writePriorityToDisk(UUID uuid, int priority) {
		CompoundTag nbt = screen.petNbtCache.get(uuid);
		if (nbt != null) nbt.putInt("Priority", priority);
		trulybestfriends.CHANNEL.sendToServer(new SetPriorityPacket(uuid, priority));
	}
}

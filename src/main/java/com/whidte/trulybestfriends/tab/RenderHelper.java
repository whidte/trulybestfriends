package com.whidte.trulybestfriends.tab;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.whidte.trulybestfriends.compat.PlayerInventoryScanner;
import com.whidte.trulybestfriends.network.RevivePetPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.List;

import static com.whidte.trulybestfriends.tab.TrulyConstants.DEFAULT_ROT_X;
import static com.whidte.trulybestfriends.tab.TrulyConstants.DEFAULT_ROT_Y;

/** 多个标签页界面类共用的底层渲染辅助方法。 */
final class RenderHelper {
	private static final String[] FACING_PART_NAMES = {"head", "neck", "head1", "neck1", "skull", "jaw"};

	private RenderHelper() {}

	static boolean isMultipartPreview(LivingEntity entity) {
		return entity.getScale() > 1.0001f
				|| (entity.getParts() != null && entity.getParts().length > 0);
	}

	static void applyPreviewRotation(LivingEntity entity, boolean multipart,
	                                 float horizontalRotation, float verticalRotation,
	                                 boolean unclampedPitch) {
		if (multipart) {
			entity.yBodyRot = entity.yBodyRotO = 0f;
			entity.setYRot(0f);
			entity.yRotO = entity.yHeadRot = entity.yHeadRotO = 0f;
			return;
		}

		entity.yBodyRot = 180f + horizontalRotation * 20f;
		// 必须同步 yBodyRotO，否则 LivingEntityRenderer 的 rotLerp 会从旧的
		// yBodyRotO（通常为 0）绕到 yBodyRot，得到 ±360° 的差值；
		entity.yBodyRotO = entity.yBodyRot;
		entity.setYRot(180f + horizontalRotation * 40f);
		entity.yRotO = entity.getYRot();
		// 角度先归一化：部分模组模型会把 headPitch 转成弧度后再除以部件数，1460° 会被当成 162°
		// 而不是 20°，导致脖子和头被拧歪。
		float pitch = Mth.wrapDegrees(-verticalRotation * 20f);
		if (unclampedPitch) TrulyConstants.setXRotUnclamped(entity, pitch);
		else entity.setXRot(pitch);
		entity.yHeadRot = entity.yHeadRotO = entity.yBodyRot;
	}

	/**
	 * 在界面中以浮点精度缩放渲染实体，复刻
	 * {@link net.minecraft.client.gui.screens.inventory.InventoryScreen#renderEntityInInventory}
	 * 但接受 float 缩放值而非 int。原版方法内部会把 int 缩放值转为
	 * float，因此本版本只是省去了截断。
	 */
	static void renderEntityInInventory(GuiGraphics g, int x, int y, float scale,
	                                     Quaternionf pose, Quaternionf cameraOrientation,
	                                     LivingEntity entity) {
		g.pose().pushPose();
		EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
		try {
			g.pose().translate((double) x, (double) y, 50.0);
			g.pose().mulPoseMatrix(new Matrix4f().scaling(scale, scale, -scale));
			g.pose().mulPose(pose);
			Lighting.setupForEntityInInventory();
			if (cameraOrientation != null) {
				dispatcher.overrideCameraOrientation(new Quaternionf(cameraOrientation).conjugate());
			}
			dispatcher.setRenderShadow(false);
			RenderSystem.runAsFancy(() ->
					dispatcher.render(entity, 0.0, 0.0, 0.0, 0.0f, 1.0f,
							g.pose(), g.bufferSource(), 15728880));
			g.flush();
		} finally {
			dispatcher.setRenderShadow(true);
			g.pose().popPose();
			Lighting.setupFor3DItems();
		}
	}

	static void withBlend(Runnable renderer) {
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		try {
			renderer.run();
		} finally {
			RenderSystem.disableBlend();
		}
	}

	static void withScissor(GuiGraphics g, int left, int top, int right, int bottom, Runnable renderer) {
		g.enableScissor(left, top, right, bottom);
		try {
			renderer.run();
		} finally {
			g.disableScissor();
		}
	}

	static int villagerThumbY(int barY, int barHeight, int scrollValue, int maxScroll) {
		return maxScroll > 0
				? barY + (int) ((barHeight - TrulyConstants.SCROLLBAR_THUMB_HEIGHT) * ((float) scrollValue / maxScroll))
				: barY;
	}

	static float villagerDragProgress(double mouseY, int barY, int barHeight) {
		int maxThumbY = barHeight - TrulyConstants.SCROLLBAR_THUMB_HEIGHT;
		return maxThumbY > 0
				? Mth.clamp(((float) mouseY - barY - TrulyConstants.SCROLLBAR_THUMB_HEIGHT / 2f) / maxThumbY, 0f, 1f)
				: 0f;
	}

	static void renderVillagerScrollbar(GuiGraphics g, int barX, int barY, int barHeight,
	                                    int scrollValue, int maxScroll) {
		int thumbY = villagerThumbY(barY, barHeight, scrollValue, maxScroll);
		int u = maxScroll > 0 ? 0 : 6;
		g.blit(TrulyConstants.VILLAGER_TEXTURE, barX, thumbY, u, 199,
				TrulyConstants.SCROLLBAR_WIDTH, TrulyConstants.SCROLLBAR_THUMB_HEIGHT, 512, 256);
	}

	private static final Quaternionf MINI_NORMAL_QUAT = new Quaternionf().rotateZ((float) Math.PI)
			.rotateX(DEFAULT_ROT_Y * 20.0f * ((float) Math.PI / 180f));
	private static final Quaternionf MINI_NORMAL_QUAT_PITCH = new Quaternionf()
			.rotateX(DEFAULT_ROT_Y * 20.0f * ((float) Math.PI / 180f));
	private static final Quaternionf MINI_MULTIPART_QUAT_PITCH = new Quaternionf()
			.rotateX(-multipartPitchRadians(DEFAULT_ROT_Y));
	private static final java.util.Map<String, Quaternionf> MINI_MULTIPART_QUATS =
			new java.util.concurrent.ConcurrentHashMap<>();

	/** 使用默认角度渲染宠物预览（列表条目、轮盘槽位、编队槽位与拖动残影共用）。 */
	static void renderDefaultPreview(GuiGraphics g, int x, int y, float baseSize,
	                                 LivingEntity pet, boolean unclampedPitch) {
		float scale = TrulyScreen.computePreviewScale(pet, baseSize);
		boolean multipart = isMultipartPreview(pet);
		Quaternionf quat;
		Quaternionf quatPitch;
		if (multipart) {
			String typeKey = pet.getType().builtInRegistryHolder().key().location().toString();
			quat = MINI_MULTIPART_QUATS.computeIfAbsent(typeKey, ignored ->
					buildMultipartPose(
							detectMultipartYBase(pet) - DEFAULT_ROT_X * 20.0f * ((float) Math.PI / 180f),
							multipartPitchRadians(DEFAULT_ROT_Y)));
			quatPitch = MINI_MULTIPART_QUAT_PITCH;
		} else {
			quat = MINI_NORMAL_QUAT;
			quatPitch = MINI_NORMAL_QUAT_PITCH;
		}
		applyPreviewRotation(pet, multipart, DEFAULT_ROT_X, DEFAULT_ROT_Y, unclampedPitch);
		renderEntityInInventory(g, x, y, scale, quat, quatPitch, pet);
	}

	/** 渲染小型宠物预览（编队槽位 / 拖动残影）。 */
	static void renderMiniPet(GuiGraphics g, int x, int y, float baseSize, LivingEntity pet) {
		renderDefaultPreview(g, x, y, baseSize, pet, true);
	}

	/**
	 * 构建多部件预览姿态，俯仰角位于视图空间。俯仰角必须先于偏航角合成，
	 * 这样垂直拖动在每个水平视角下都能保持相同的屏幕空间轴向。
	 */
	static Quaternionf buildMultipartPose(float yawRadians, float pitchRadians) {
		return new Quaternionf()
				.rotateZ((float) Math.PI)
				.rotateX(pitchRadians)
				.rotateY(yawRadians);
	}

	static float multipartPitchRadians(float verticalRotation) {
		return verticalRotation * 20.0f * ((float) Math.PI / 180.0f);
	}

	// ------------------------------------------------------------------
	//  多部件实体 Y 朝向自动检测
	// ------------------------------------------------------------------

	private static final java.util.Map<String, Float> MULTIPART_Y_BASE_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

	/**
	 * 通过检查多部件实体模型的头部/颈部部件位置，自动检测其 Y 轴基础
	 * 旋转（单位为弧度）。
	 * <p>
	 * Minecraft 的模型约定：-Z 为“前方”（头部所在方向）。
	 * 标准模型（例如末影龙）头部在 -Z → 返回 0。
	 * 非标准模型（例如 Ice &amp; Fire 的龙）头部在 +Z →
	 * 返回 PI，使模型翻转以面向摄像机。
	 * <p>
	 * 结果按实体类型 id 缓存。
	 */
	static float detectMultipartYBase(LivingEntity entity) {
		String typeKey = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType()).toString();
		Float cached = MULTIPART_Y_BASE_CACHE.get(typeKey);
		if (cached != null) return cached;

		float result = detectMultipartYBaseUncached(entity);
		MULTIPART_Y_BASE_CACHE.put(typeKey, result);
		return result;
	}

	@SuppressWarnings("rawtypes")
	private static float detectMultipartYBaseUncached(LivingEntity entity) {
		try {
			EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
			EntityRenderer<?> renderer = dispatcher.getRenderer(entity);
			EntityModel model;
			if (renderer instanceof LivingEntityRenderer livingRenderer) {
				model = livingRenderer.getModel();
			} else {
				model = findFieldValue(renderer, "model", EntityModel.class);
			}
			if (model != null) {
				Float z = findFacingPartZ(model);
				if (z != null && z <= 0) return 0f;
			}
		} catch (Exception ignored) {}
		return (float) Math.PI;
	}

	private static Float findFacingPartZ(EntityModel<?> model) {
		ModelPart root = findFieldValue(model, "root", ModelPart.class);
		if (root != null) {
			for (String name : FACING_PART_NAMES) {
				Float z = findPartLocalZ(root, name);
				if (z != null) return z;
			}
		}
		for (String name : FACING_PART_NAMES) {
			Float z = getModelPartFieldZ(model, name);
			if (z != null) return z;
		}
		return null;
	}

	private static Float getModelPartFieldZ(EntityModel<?> model, String name) {
		ModelPart part = findFieldValue(model, name, ModelPart.class);
		return part != null ? part.z : null;
	}

	private static <T> T findFieldValue(Object target, String name, Class<T> valueType) {
		Class<?> cls = target.getClass();
		while (cls != null && cls != Object.class) {
			try {
				java.lang.reflect.Field f = cls.getDeclaredField(name);
				f.setAccessible(true);
				Object value = f.get(target);
				return valueType.isInstance(value) ? valueType.cast(value) : null;
			} catch (NoSuchFieldException ignored) {
			} catch (Exception ignored) {
				return null;
			}
			cls = cls.getSuperclass();
		}
		return null;
	}

	/**
	 * 在模型层级中查找名为 {@code name} 的子部件，并返回
	 * 其局部 Z 偏移（单位为模型单位，已除以 16）。
	 */
	@SuppressWarnings("unchecked")
	private static Float findPartLocalZ(ModelPart root, String name) {
		if (root.hasChild(name)) {
			ModelPart child = root.getChild(name);
			PoseStack ps = new PoseStack();
			child.translateAndRotate(ps);
			Vector3f pos = new Vector3f();
			ps.last().pose().getTranslation(pos);
			return pos.z();
		}
		try {
			java.lang.reflect.Field f = ModelPart.class.getDeclaredField("children");
			f.setAccessible(true);
			java.util.Map<String, ModelPart> children = (java.util.Map<String, ModelPart>) f.get(root);
			for (ModelPart child : children.values()) {
				Float z = findPartLocalZ(child, name);
				if (z != null) return z;
			}
		} catch (Exception ignored) {}
		return null;
	}

	/** 使用重复的源区域沿水平方向平铺纹理，并遵循目标区域边界。 */
	static void tileBlitH(GuiGraphics g, ResourceLocation tex, int x, int y, int drawW, int drawH,
	                      int u, int v, int srcW, int srcH, int texW, int texH) {
		int drawn = 0;
		while (drawn < drawW) {
			int chunk = Math.min(srcW, drawW - drawn);
			g.blit(tex, x + drawn, y, chunk, drawH, u, v, chunk, srcH, texW, texH);
			drawn += chunk;
		}
	}

	/** 九宫格绘制：四角固定 slice×slice，四条边与中心按目标尺寸拉伸填充。
	 *  <p>目标尺寸与源尺寸一致时退化成一次 blit，不做无谓的九次绘制。</p> */
	static void blitNineSlice(GuiGraphics g, ResourceLocation tex, int x, int y, int w, int h,
	                          int u, int v, int srcW, int srcH, int slice, int texW, int texH) {
		if (w == srcW && h == srcH) {
			g.blit(tex, x, y, w, h, u, v, srcW, srcH, texW, texH);
			return;
		}
		int sw = srcW - slice * 2;
		int sh = srcH - slice * 2;
		int dw = w - slice * 2;
		int dh = h - slice * 2;
		if (dw <= 0 || dh <= 0 || sw <= 0 || sh <= 0) {
			// 目标比两角还窄（或源本身不够切），退回整张拉伸，避免负宽高
			g.blit(tex, x, y, w, h, u, v, srcW, srcH, texW, texH);
			return;
		}
		// 四角：尺寸恒定，永不拉伸
		g.blit(tex, x, y, slice, slice, u, v, slice, slice, texW, texH);
		g.blit(tex, x + w - slice, y, slice, slice, u + srcW - slice, v, slice, slice, texW, texH);
		g.blit(tex, x, y + h - slice, slice, slice, u, v + srcH - slice, slice, slice, texW, texH);
		g.blit(tex, x + w - slice, y + h - slice, slice, slice,
				u + srcW - slice, v + srcH - slice, slice, slice, texW, texH);
		// 上下边：只横向拉伸
		g.blit(tex, x + slice, y, dw, slice, u + slice, v, sw, slice, texW, texH);
		g.blit(tex, x + slice, y + h - slice, dw, slice, u + slice, v + srcH - slice, sw, slice, texW, texH);
		// 左右边：只纵向拉伸
		g.blit(tex, x, y + slice, slice, dh, u, v + slice, slice, sh, texW, texH);
		g.blit(tex, x + w - slice, y + slice, slice, dh, u + srcW - slice, v + slice, slice, sh, texW, texH);
		// 中心：双向拉伸
		g.blit(tex, x + slice, y + slice, dw, dh, u + slice, v + slice, sw, sh, texW, texH);
	}

	/** 使用直接批渲染在 (x, y) 处绘制一个 Component。 */
	static void drawString(GuiGraphics g, Font font, Component text, int x, int y, int color) {
		font.drawInBatch(text.getVisualOrderText(), x, y, color, false,
				g.pose().last().pose(), g.bufferSource(),
				Font.DisplayMode.NORMAL, 0, 15728880);
	}

	/** 绘制一个 Component，当其宽度超过 maxWidth 时水平滚动。 */
	static void drawScrollingString(GuiGraphics g, Font font, Component text, int x, int y, int maxWidth, int color) {
		int textWidth = font.width(text);
		if (textWidth <= maxWidth) {
			drawString(g, font, text, x, y, color);
			return;
		}
		int scrollOffset = scrollingOffset(textWidth - maxWidth + 12);
		drawString(g, font, text, x - scrollOffset, y, color);
	}

	static final int COST_SLOT_SIZE = 18;

	record ReviveCostStatus(int owned, boolean enough) {}

	private static Player cachedCostPlayer;
	private static Item cachedCostItem;
	private static int cachedCostRequired;
	private static boolean cachedCostServerHas;
	private static boolean cachedCostCreative;
	private static int cachedCostInvChanges = -1;
	private static int cachedCostCheckSecond = -1;
	private static ReviveCostStatus cachedCostStatus = new ReviveCostStatus(0, false);

	static ReviveCostStatus checkReviveCostStatus(@Nullable Player player, @Nullable CompoundTag nbt,
			Item item, int requiredCount) {
		if (requiredCount <= 0) {
			return new ReviveCostStatus(0, true);
		}
		boolean creative = player != null && player.isCreative();
		boolean serverHas = nbt != null && nbt.getBoolean(RevivePetPacket.HAS_REVIVE_ITEMS_TAG);
		int invChanges = player != null ? player.getInventory().getTimesChanged() : -1;
		int checkSecond = player != null ? player.tickCount / 20 : -1;
		if (cachedCostPlayer == player
				&& cachedCostItem == item
				&& cachedCostRequired == requiredCount
				&& cachedCostServerHas == serverHas
				&& cachedCostCreative == creative
				&& cachedCostInvChanges == invChanges
				&& cachedCostCheckSecond == checkSecond) {
			return cachedCostStatus;
		}
		int owned = player != null
				? PlayerInventoryScanner.countMatchingItems(player, stack -> stack.is(item), requiredCount)
				: 0;
		boolean enough = creative || owned >= requiredCount || serverHas;
		int displayOwned = (owned < requiredCount && serverHas) ? requiredCount : owned;
		ReviveCostStatus result = new ReviveCostStatus(displayOwned, enough);
		cachedCostPlayer = player;
		cachedCostItem = item;
		cachedCostRequired = requiredCount;
		cachedCostServerHas = serverHas;
		cachedCostCreative = creative;
		cachedCostInvChanges = invChanges;
		cachedCostCheckSecond = checkSecond;
		cachedCostStatus = result;
		return result;
	}

	static void drawOutlineRect(GuiGraphics g, int x, int y, int w, int h, int color) {
		g.fill(x, y, x + w, y + 1, color);
		g.fill(x, y + h - 1, x + w, y + h, color);
		g.fill(x, y, x + 1, y + h, color);
		g.fill(x + w - 1, y, x + w, y + h, color);
	}

	static void renderCostSlot(GuiGraphics g, Font font, ItemStack icon, int requiredCount,
			int sx, int sy, boolean enough) {
		g.blit(TrulyConstants.SQUAD_SLOT, sx, sy, 0, 0, COST_SLOT_SIZE, COST_SLOT_SIZE, 18, 18);
		if (!enough) {
			g.fill(sx + 1, sy + 1, sx + COST_SLOT_SIZE - 1, sy + COST_SLOT_SIZE - 1, 0x55CC2222);
			drawOutlineRect(g, sx, sy, COST_SLOT_SIZE, COST_SLOT_SIZE, 0xFFAA2222);
		}
		g.renderItem(icon, sx + 1, sy + 1);
		String cntStr = String.valueOf(requiredCount);
		g.pose().pushPose();
		g.pose().translate(sx + 17 - font.width(cntStr) * 0.75f, sy + 10, 200);
		g.pose().scale(0.75f, 0.75f, 1.0f);
		g.drawString(font, cntStr, 0, 0, enough ? 0xFFFFFF : 0xFF5555, true);
		g.pose().popPose();
	}

	static List<Component> buildCostSlotTooltip(ItemStack icon, int owned, int requiredCount, boolean enough) {
		return List.of(
				icon.getHoverName(),
				Component.literal(owned + " / " + requiredCount)
						.withStyle(enough ? ChatFormatting.GREEN : ChatFormatting.RED));
	}

	static int scrollingOffset(int overflow) {
		long phase = System.currentTimeMillis() % 8000;
		return phase < 2000 ? 0
				: phase < 6000 ? (int) (overflow * (phase - 2000) / 4000f)
				: overflow;
	}
}

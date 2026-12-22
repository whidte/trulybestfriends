package com.whidte.trulybestfriends.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.whidte.trulybestfriends.compat.XaeroWorldMapCompat;
import com.whidte.trulybestfriends.tab.SummonWheelData;
import com.whidte.trulybestfriends.tab.TrulyScreen;
import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = trulybestfriends.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientEvents {
    private static final KeyMapping OPEN_TAB_KEY = new KeyMapping(
            "key.trulybestfriends.open_tab",
            InputConstants.UNKNOWN.getValue(),
            "key.categories.trulybestfriends"
    );

    private ClientEvents() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, ClientEvents::onKeyInput);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, ClientEvents::onMouseInput);
        MinecraftForge.EVENT_BUS.addListener(ClientEvents::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(ClientEvents::onMovementInputUpdate);
        MinecraftForge.EVENT_BUS.addListener(ClientEvents::onRenderGui);
        MinecraftForge.EVENT_BUS.addListener(ClientEvents::onMouseScroll);
        MinecraftForge.EVENT_BUS.addListener(ClientEvents::onClientLoggingOut);
        event.enqueueWork(() -> {
            if (ModList.get().isLoaded("l2tabs")) {
                try {
                    Class.forName("com.whidte.trulybestfriends.tab.L2TabsIntegration")
                            .getMethod("register")
                            .invoke(null);
                    trulybestfriends.LOGGER.info("L2Tabs detected - inventory tab registered.");
                } catch (Exception e) {
                    trulybestfriends.LOGGER.warn("L2Tabs present but integration failed: {}", e.toString());
                }
            } else {
                trulybestfriends.LOGGER.info("L2Tabs not installed - use keybinding to open pet screen.");
            }
        });
    }

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(OPEN_TAB_KEY);
        event.register(SummonKeyHandler.SUMMON_KEY);
        event.register(AreaRecallKeyHandler.AREA_RECALL_KEY);
    }

    /** 短命末影人粒子只在客户端本地生成，注册提供者即可。 */
    @SubscribeEvent
    public static void onRegisterParticleProviders(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ModParticleTypes.shortPortal(), ShortPortalParticle.Provider::new);
    }

    private static void onKeyInput(InputEvent.Key event) {
        if (AreaRecallKeyHandler.onKeyInput(event.getKey(), event.getScanCode(), event.getAction())) {
            return;
        }
        if (SummonKeyHandler.onKeyInput(event.getKey(), event.getScanCode(), event.getAction())) {
            if (isTabKeySharedWithSummon()) {
                OPEN_TAB_KEY.consumeClick();
            }
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && OPEN_TAB_KEY.consumeClick()
                && !isTabKeySharedWithSummon()) {
            openPetTab();
        }
    }

    private static void onMouseInput(InputEvent.MouseButton.Post event) {
        if (AreaRecallKeyHandler.onMouseInput(event.getButton(), event.getAction())) {
            return;
        }
        if (SummonKeyHandler.onMouseInput(event.getButton(), event.getAction())) {
            if (isTabKeySharedWithSummon()) {
                OPEN_TAB_KEY.consumeClick();
            }
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && OPEN_TAB_KEY.consumeClick()
                && !isTabKeySharedWithSummon()) {
            openPetTab();
        }
    }

    /** 按住群体收回键时，滚轮改为调节收回半径，不再切换快捷栏。 */
    private static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        if (AreaRecallKeyHandler.onMouseScroll(event.getScrollDelta())) {
            event.setCanceled(true);
        }
    }

    /** 当玩家没有打开任何界面时，打开宠物标签页。 */
    public static void openPetTab() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) return;
        minecraft.setScreen(new TrulyScreen(Component.translatable("tab.trulybestfriends.pets")));
    }

    /** 当召唤轮盘按键与宠物标签页按键绑定到同一物理按键时为 true。 */
    public static boolean isTabKeySharedWithSummon() {
        return OPEN_TAB_KEY.same(SummonKeyHandler.SUMMON_KEY);
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            SummonKeyHandler.tick();
            AreaRecallKeyHandler.tick();
            AreaRecallRangeRenderer.tick();
            PetWaypointTracker.tick();
            // 跨维度跳转的收尾：地图切到目标维度后要按新比例再写一次相机。
            XaeroWorldMapCompat.tick();
        }
    }

    /** 断开连接时清空仅客户端持有的静态快照，避免跨服务器残留过期宠物数据。 */
    private static void onClientLoggingOut(
            net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        SummonWheelData.clear();
        TrulyScreen.clearPendingSyncState();
        PetWaypointTracker.clear();
        XaeroWorldMapCompat.clear();
        SummonKeyHandler.clear();
        AreaRecallKeyHandler.clear();
        com.whidte.trulybestfriends.tab.PetDataLoader.clearCache();
    }


    private static void onMovementInputUpdate(MovementInputUpdateEvent event) {
        SummonKeyHandler.applyMovementInput(event.getInput());
        AreaRecallKeyHandler.applyMovementInput(event.getInput());
    }

    private static void onRenderGui(RenderGuiEvent.Post event) {
        SummonKeyHandler.renderBottle(event.getGuiGraphics());
        AreaRecallKeyHandler.renderBottle(event.getGuiGraphics());
    }
}

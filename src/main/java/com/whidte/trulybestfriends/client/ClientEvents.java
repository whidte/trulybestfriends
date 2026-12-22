package com.whidte.trulybestfriends.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.whidte.trulybestfriends.compat.XaeroWorldMapCompat;
import com.whidte.trulybestfriends.network.OpenPetScreenPacket;
import com.whidte.trulybestfriends.network.PacketContext;
import com.whidte.trulybestfriends.network.PetWarningPacket;
import com.whidte.trulybestfriends.network.SyncPetDataPacket;
import com.whidte.trulybestfriends.network.TeamDataPacket;
import com.whidte.trulybestfriends.network.TrulyNetwork;
import com.whidte.trulybestfriends.tab.PetDataLoader;
import com.whidte.trulybestfriends.tab.SummonWheelData;
import com.whidte.trulybestfriends.tab.TrulyScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.particle.v1.ParticleFactoryRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Fabric 1.20.1 client entrypoint and event coordinator. */
public final class ClientEvents implements ClientModInitializer {
    private static final KeyMapping OPEN_TAB_KEY = new KeyMapping(
            "key.trulybestfriends.open_tab",
            InputConstants.UNKNOWN.getValue(),
            "key.categories.trulybestfriends"
    );

    @Override
    public void onInitializeClient() {
        KeyBindingHelper.registerKeyBinding(OPEN_TAB_KEY);
        KeyBindingHelper.registerKeyBinding(SummonKeyHandler.SUMMON_KEY);
        KeyBindingHelper.registerKeyBinding(AreaRecallKeyHandler.AREA_RECALL_KEY);

        ParticleFactoryRegistry.getInstance().register(
                ModParticleTypes.SHORT_PORTAL, ShortPortalParticle.Provider::new);

        TrulyNetwork.initClient();
        TrulyNetwork.registerClientHandler(5,
                (PetWarningPacket packet, PacketContext ctx) -> ClientPacketHandlers.handle(packet, ctx));
        TrulyNetwork.registerClientHandler(9,
                (SyncPetDataPacket packet, PacketContext ctx) -> ClientPacketHandlers.handle(packet, ctx));
        TrulyNetwork.registerClientHandler(15,
                (TeamDataPacket packet, PacketContext ctx) -> ClientPacketHandlers.handle(packet, ctx));
        TrulyNetwork.registerClientHandler(20,
                (OpenPetScreenPacket packet, PacketContext ctx) -> ClientPacketHandlers.handle(packet, ctx));

        ClientTickEvents.END_CLIENT_TICK.register(ClientEvents::onClientTick);
        HudRenderCallback.EVENT.register((graphics, tickDelta) -> {
            SummonKeyHandler.renderBottle(graphics);
            AreaRecallKeyHandler.renderBottle(graphics);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> onClientLoggingOut());
    }

    public static void onKeyInput(int key, int scanCode, int action) {
        if (AreaRecallKeyHandler.onKeyInput(key, scanCode, action)) {
            return;
        }
        if (SummonKeyHandler.onKeyInput(key, scanCode, action)) {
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

    public static void onMouseInput(int button, int action) {
        if (AreaRecallKeyHandler.onMouseInput(button, action)) {
            return;
        }
        if (SummonKeyHandler.onMouseInput(button, action)) {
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

    private static void onClientTick(Minecraft minecraft) {
        SummonKeyHandler.tick();
        AreaRecallKeyHandler.tick();
        AreaRecallRangeRenderer.tick();
        PetWaypointTracker.tick();
        XaeroWorldMapCompat.tick();
    }

    private static void onClientLoggingOut() {
        SummonWheelData.clear();
        TrulyScreen.clearPendingSyncState();
        PetWaypointTracker.clear();
        XaeroWorldMapCompat.clear();
        SummonKeyHandler.clear();
        AreaRecallKeyHandler.clear();
        PetDataLoader.clearCache();
    }

    public static void openPetTab() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) return;
        minecraft.setScreen(new TrulyScreen(Component.translatable("tab.trulybestfriends.pets")));
    }

    public static boolean isTabKeySharedWithSummon() {
        return OPEN_TAB_KEY.same(SummonKeyHandler.SUMMON_KEY);
    }
}

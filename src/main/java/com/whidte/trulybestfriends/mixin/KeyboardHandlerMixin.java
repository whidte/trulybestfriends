package com.whidte.trulybestfriends.mixin;

import com.whidte.trulybestfriends.client.ClientEvents;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Feeds raw keyboard events to ClientEvents (Forge/NeoForge InputEvent.Key equivalent). */
@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
    @Inject(method = "keyPress", at = @At("RETURN"))
    private void trulybestfriends$onKeyPress(long window, int key, int scanCode, int action, int modifiers,
                                             CallbackInfo callback) {
        if (window == Minecraft.getInstance().getWindow().getWindow()) {
            ClientEvents.onKeyInput(key, scanCode, action);
        }
    }
}

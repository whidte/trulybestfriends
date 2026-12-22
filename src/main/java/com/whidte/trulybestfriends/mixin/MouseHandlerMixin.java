package com.whidte.trulybestfriends.mixin;

import com.whidte.trulybestfriends.client.AreaRecallKeyHandler;
import com.whidte.trulybestfriends.client.ClientEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Feeds mouse button and scroll events to ClientEvents / AreaRecallKeyHandler. */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Inject(method = "onPress", at = @At("RETURN"))
    private void trulybestfriends$onMousePress(long window, int button, int action, int modifiers,
                                               CallbackInfo callback) {
        if (window == Minecraft.getInstance().getWindow().getWindow()) {
            ClientEvents.onMouseInput(button, action);
        }
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void trulybestfriends$onMouseScroll(long window, double xOffset, double yOffset,
                                                CallbackInfo callback) {
        if (window == Minecraft.getInstance().getWindow().getWindow()
                && AreaRecallKeyHandler.onMouseScroll(yOffset)) {
            callback.cancel();
        }
    }
}

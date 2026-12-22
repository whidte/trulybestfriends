package com.whidte.trulybestfriends.mixin;

import com.whidte.trulybestfriends.client.AreaRecallKeyHandler;
import com.whidte.trulybestfriends.client.SummonKeyHandler;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Feeds the movement keys through the summon-wheel and area-recall input filters. */
@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin {
    @Inject(method = "tick", at = @At("RETURN"))
    private void trulybestfriends$applyWheelInput(boolean slowDown, float movementMultiplier, CallbackInfo callback) {
        KeyboardInput self = (KeyboardInput) (Object) this;
        SummonKeyHandler.applyMovementInput(self);
        AreaRecallKeyHandler.applyMovementInput(self);
    }
}

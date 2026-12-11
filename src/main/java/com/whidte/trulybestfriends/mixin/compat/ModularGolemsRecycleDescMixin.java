package com.whidte.trulybestfriends.mixin.compat;

import com.whidte.trulybestfriends.compat.ModularGolemsCompat;
import net.minecraft.network.chat.MutableComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Pseudo
@Mixin(targets = "dev.xkmc.modulargolems.content.modifier.base.GolemModifier", remap = false)
public abstract class ModularGolemsRecycleDescMixin {
    @Inject(method = "getDetail", at = @At("HEAD"), cancellable = true, remap = false)
    private void trulybestfriends$overrideRecycleDetail(
            int v, CallbackInfoReturnable<List<MutableComponent>> cir) {
        List<MutableComponent> override = ModularGolemsCompat.overrideRecycleModifierDetail(this);
        if (override != null) {
            cir.setReturnValue(override);
        }
    }
}

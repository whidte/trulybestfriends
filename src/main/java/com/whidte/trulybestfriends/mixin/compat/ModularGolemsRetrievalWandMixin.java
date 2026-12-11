package com.whidte.trulybestfriends.mixin.compat;

import com.whidte.trulybestfriends.compat.ModularGolemsCompat;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.xkmc.modulargolems.content.item.wand.RetrievalWandItem", remap = false)
public abstract class ModularGolemsRetrievalWandMixin {
    @Inject(method = "attemptRetrieve", at = @At("HEAD"), cancellable = true, remap = false)
    private static void trulybestfriends$retrieveToStorage(
            Level level, Player user, @Coerce LivingEntity golem, CallbackInfoReturnable<Boolean> cir) {
        Boolean handled = ModularGolemsCompat.tryRetrieveWithWand(level, user, golem);
        if (handled != null) {
            cir.setReturnValue(handled);
        }
    }
}

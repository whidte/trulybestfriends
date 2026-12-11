package com.whidte.trulybestfriends.mixin.compat;

import com.whidte.trulybestfriends.compat.ModularGolemsCompat;
import net.minecraft.server.level.ServerPlayer;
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
@Mixin(targets = "dev.xkmc.modulargolems.content.item.wand.DispenseWand", remap = false)
public abstract class ModularGolemsDispenseWandMixin {
    @Inject(method = "mountOnto", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private static void trulybestfriends$mountFromStorage(
            ServerPlayer sp, Level level, Player user, @Coerce LivingEntity mount,
            CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue() && ModularGolemsCompat.tryMountRecalledGolem(sp, level, user, mount)) {
            cir.setReturnValue(true);
        }
    }
}

package com.whidte.trulybestfriends.mixin.compat;

import com.whidte.trulybestfriends.compat.ModularGolemsCompat;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity", remap = false)
public abstract class ModularGolemsAbstractGolemMixin {
    @Inject(method = "toItem", at = @At("HEAD"), remap = false)
    private void trulybestfriends$onConvertToItem(LivingEntity player, CallbackInfoReturnable<ItemStack> cir) {
        ModularGolemsCompat.onGolemConvertedToItem((LivingEntity) (Object) this, player);
    }

    public void returnToInventory() {
        if (!ModularGolemsCompat.tryHandleRecycleDeath(this)) {
            ModularGolemsCompat.fallbackReturnToInventory(this);
        }
    }
}

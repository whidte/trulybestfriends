package com.whidte.trulybestfriends.mixin.compat;

import com.whidte.trulybestfriends.compat.ModularGolemsCompat;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Predicate;

@Pseudo
@Mixin(targets = "dev.xkmc.modulargolems.content.item.wand.GolemTransportHandler", remap = false)
public abstract class ModularGolemsTransportMixin {
    @Inject(method = "summonGolemFromPlayer", at = @At("TAIL"), remap = false)
    private static void trulybestfriends$summonFromStorage(
            ServerPlayer player, Predicate<ItemStack> use, CallbackInfo ci) {
        ModularGolemsCompat.summonRecalledGolemsForWand(player, use);
    }
}

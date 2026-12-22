package com.whidte.trulybestfriends.client;

import com.whidte.trulybestfriends.trulybestfriends;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

/** 群体收回范围所用的短命末影人粒子类型（Fabric 1.21.1 版）。 */
public final class ModParticleTypes {
    public static final SimpleParticleType SHORT_PORTAL = FabricParticleTypes.simple(false);
    private static boolean registered;

    private ModParticleTypes() {}

    public static void register() {
        if (registered) return;
        registered = true;
        Registry.register(BuiltInRegistries.PARTICLE_TYPE,
                ResourceLocation.fromNamespaceAndPath(trulybestfriends.MODID, "short_portal"),
                SHORT_PORTAL);
    }

    public static SimpleParticleType shortPortal() {
        return SHORT_PORTAL;
    }
}

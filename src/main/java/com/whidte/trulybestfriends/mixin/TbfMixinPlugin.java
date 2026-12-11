package com.whidte.trulybestfriends.mixin;

import net.minecraftforge.fml.loading.FMLLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/** Mixin 配置插件：仅在检测到 {@code modulargolems} 已加载时启用兼容 Mixin。 */
public class TbfMixinPlugin implements IMixinConfigPlugin {
    private static final String MODULAR_GOLEMS_MIXIN_PREFIX = "com.whidte.trulybestfriends.mixin.compat.ModularGolems";
    private boolean modularGolemsLoaded;

    @Override
    public void onLoad(String mixinPackage) {
        try {
            modularGolemsLoaded = FMLLoader.getLoadingModList() != null
                    && FMLLoader.getLoadingModList().getModFileById("modulargolems") != null;
        } catch (Throwable ignored) {
            modularGolemsLoaded = false;
        }
    }

    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return !mixinClassName.startsWith(MODULAR_GOLEMS_MIXIN_PREFIX) || modularGolemsLoaded;
    }
}

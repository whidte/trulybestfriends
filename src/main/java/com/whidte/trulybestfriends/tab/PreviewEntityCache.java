package com.whidte.trulybestfriends.tab;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** 客户端界面共享的预览实体缓存（按 UUID 懒创建并追踪 NBT 引用变化）。 */
final class PreviewEntityCache {
    private final Map<UUID, LivingEntity> entities = new HashMap<>();
    private final Map<UUID, CompoundTag> nbtRefs = new HashMap<>();
    private final Set<UUID> nonLiving = new HashSet<>();

    @Nullable
    LivingEntity get(@Nullable Level level, UUID uuid, @Nullable CompoundTag nbt) {
        if (level == null || nbt == null) {
            invalidate(uuid);
            return null;
        }
        if (nbtRefs.get(uuid) == nbt) {
            if (nonLiving.contains(uuid)) return null;
            LivingEntity cached = entities.get(uuid);
            if (cached != null) return cached;
        } else {
            invalidate(uuid);
        }
        EntityType<?> type = PetDataLoader.entityType(nbt.getString("EntityType"));
        if (type == null) return null;
        Entity entity = type.create(level);
        if (!(entity instanceof LivingEntity living)) {
            if (entity != null) entity.discard();
            nonLiving.add(uuid);
            nbtRefs.put(uuid, nbt);
            return null;
        }
        try {
            living.load(nbt);
        } catch (Exception e) {
            living.discard();
            return null;
        }
        entities.put(uuid, living);
        nbtRefs.put(uuid, nbt);
        return living;
    }

    void invalidate(UUID uuid) {
        nonLiving.remove(uuid);
        nbtRefs.remove(uuid);
        LivingEntity entity = entities.remove(uuid);
        if (entity != null) TrulyConstants.discardPreviewEntity(entity);
    }

    void invalidateChanged(Map<UUID, CompoundTag> next, Map<UUID, CompoundTag> previous) {
        List<UUID> stale = new ArrayList<>();
        for (UUID uuid : entities.keySet()) {
            if (!next.containsKey(uuid) || !Objects.equals(next.get(uuid), previous.get(uuid))) {
                stale.add(uuid);
            }
        }
        for (UUID uuid : stale) invalidate(uuid);
    }

    void clear() {
        for (LivingEntity entity : entities.values()) {
            TrulyConstants.discardPreviewEntity(entity);
        }
        entities.clear();
        nbtRefs.clear();
        nonLiving.clear();
    }
}

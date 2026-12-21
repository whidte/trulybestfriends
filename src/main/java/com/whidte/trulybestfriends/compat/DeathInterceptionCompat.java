package com.whidte.trulybestfriends.compat;

import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/** 用于拦截模组化死亡流程的保守兼容规则。 */
public final class DeathInterceptionCompat {
    private static final String DIE_METHOD_NAME = resolveDieMethodName();

    private static String resolveDieMethodName() {
        for (String candidate : new String[] { "m_6667_", "die" }) {
            try {
                LivingEntity.class.getMethod(candidate, DamageSource.class);
                return candidate;
            } catch (ReflectiveOperationException | SecurityException ignored) {}
        }
        return null;
    }

    private static final ClassValue<Boolean> USES_BASE_DIE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> entityClass) {
            if (DIE_METHOD_NAME == null) return false;
            try {
                return entityClass.getMethod(DIE_METHOD_NAME, DamageSource.class).getDeclaringClass() == LivingEntity.class;
            } catch (ReflectiveOperationException | SecurityException ignored) {
                return false;
            }
        }
    };

    private DeathInterceptionCompat() {}

    public static boolean tryStoreDirectDieFallback(LivingEntity entity) {
        return isDirectDieInterceptionSafe(entity.getClass())
                && trulybestfriends.tryStoreFatalPet(entity);
    }

    public static boolean isDirectDieInterceptionSafe(Class<?> entityClass) {
        return LivingEntity.class.isAssignableFrom(entityClass) && USES_BASE_DIE.get(entityClass);
    }
}

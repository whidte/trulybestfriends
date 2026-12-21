package com.whidte.trulybestfriends.compat;

import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

/** 可选模组兼容层共享的反射与日志工具（包私有）。 */
final class CompatReflect {
    private CompatReflect() {}

    static boolean isModLoaded(String modId) {
        try {
            ModList list = ModList.get();
            return list != null && list.isLoaded(modId);
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Nullable
    static Class<?> optClass(String className) {
        try { return Class.forName(className); } catch (Throwable ignored) { return null; }
    }

    @Nullable
    static Class<?> firstClass(String... classNames) {
        for (String name : classNames) {
            Class<?> cls = optClass(name);
            if (cls != null) return cls;
        }
        return null;
    }

    @Nullable
    static Method optMethod(@Nullable Class<?> owner, String name, Class<?>... params) {
        if (owner == null) return null;
        try { return owner.getMethod(name, params); } catch (Throwable ignored) { return null; }
    }

    @Nullable
    static Method optMethodAny(@Nullable Class<?> owner, Class<?>[] params, String... names) {
        for (String name : names) {
            Method m = optMethod(owner, name, params);
            if (m != null) return m;
        }
        return null;
    }

    @Nullable
    static Method findMethod(@Nullable Class<?> owner, String name, Class<?>... argTypes) {
        if (owner == null) return null;
        for (Method method : owner.getMethods()) {
            if (!method.getName().equals(name) || method.getParameterCount() != argTypes.length) continue;
            Class<?>[] params = method.getParameterTypes();
            boolean match = true;
            for (int i = 0; i < params.length; i++) {
                if (argTypes[i] != null && !params[i].isAssignableFrom(argTypes[i])) {
                    match = false;
                    break;
                }
            }
            if (match) return method;
        }
        return null;
    }

    @Nullable
    static Method findMethodByArity(@Nullable Class<?> owner, String name, int paramCount) {
        if (owner == null) return null;
        for (Method method : owner.getMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == paramCount) return method;
        }
        return null;
    }

    static Field declaredField(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    @Nullable
    static Field optDeclaredField(@Nullable Class<?> owner, String name) {
        if (owner == null) return null;
        try {
            return declaredField(owner, name);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static void warnOnce(AtomicBoolean flag, String template, String op, Throwable cause) {
        if (flag.compareAndSet(false, true)) {
            trulybestfriends.LOGGER.warn(template, op, cause.toString());
        }
    }
}

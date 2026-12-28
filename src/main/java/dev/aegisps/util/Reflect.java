package dev.aegisps.util;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Minimal reflection helper for the few unavoidable server-internal lookups.
 * No NMS classes are linked at compile time; the plugin is built against the
 * Paper API only.
 */
public final class Reflect {
    private static final Map<MethodKey, Method> METHODS = new ConcurrentHashMap<>();
    private static final Map<FieldKey, Field> FIELDS = new ConcurrentHashMap<>();

    private Reflect() {
    }

    public static Object call(Object target, String methodName) {
        MethodKey key = new MethodKey(target.getClass(), methodName);
        Method method = METHODS.computeIfAbsent(key, k -> {
            Method found = findNoArgMethod(k.type(), k.name());
            found.setAccessible(true);
            return found;
        });
        try {
            return method.invoke(target);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException("Reflective call failed: " + target.getClass().getName()
                    + "#" + methodName, cause);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Reflective call is not accessible: " + target.getClass().getName()
                    + "#" + methodName, e);
        }
    }

    /**
     * Calls the first available no-argument method. Mojang occasionally turns
     * getter-based packet classes into records, renaming accessors such as
     * {@code getCommand()} to {@code command()} and changing collection types.
     */
    public static Object callAny(Object target, String... methodNames) {
        IllegalStateException last = null;
        for (String methodName : methodNames) {
            try {
                return call(target, methodName);
            } catch (IllegalStateException missing) {
                if (missing.getMessage() == null || !missing.getMessage().startsWith("Method not found: ")) {
                    throw missing;
                }
                last = missing;
            }
        }
        if (last != null) {
            throw last;
        }
        throw new IllegalStateException("No accessor name supplied for " + target.getClass().getName());
    }

    public static Object getField(Object target, String fieldName) {
        Field field = field(target.getClass(), fieldName);
        try {
            return field.get(target);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Reflective field read failed: " + target.getClass().getName()
                    + "#" + fieldName, e);
        }
    }

    public static Field field(Class<?> type, String fieldName) {
        return FIELDS.computeIfAbsent(new FieldKey(type, fieldName), k -> {
            for (Class<?> current = k.type(); current != null; current = current.getSuperclass()) {
                try {
                    Field field = current.getDeclaredField(k.name());
                    field.setAccessible(true);
                    return field;
                } catch (NoSuchFieldException ignored) {
                    // continue with the superclass
                }
            }
            throw new IllegalStateException("Field not found: " + k.type().getName() + "#" + k.name());
        });
    }

    private static Method findNoArgMethod(Class<?> type, String name) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                Method method = current.getDeclaredMethod(name);
                if (method.getParameterCount() == 0) {
                    return method;
                }
            } catch (NoSuchMethodException ignored) {
                // continue with the superclass
            }
        }
        throw new IllegalStateException("Method not found: " + type.getName() + "#" + name + "()");
    }

    private record MethodKey(Class<?> type, String name) {
    }

    private record FieldKey(Class<?> type, String name) {
    }
}

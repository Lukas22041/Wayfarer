package wayfarer;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Field access on private or obfuscated members. Starsector blocks java.lang.reflect for mods, so the reflection
 * objects are loaded through the bootstrap class loader, held as Object and used through method handles.
 *
 * Based on Second-in-Command's ReflectionUtils (by Lukas04, with help from Starficz; concepts from lyravega, float,
 * andylizi), reduced to field access.
 */
public final class ReflectionUtils {

    private static final MethodHandle FIELD_GET;
    private static final MethodHandle FIELD_SET;
    private static final MethodHandle FIELD_GET_NAME;
    private static final MethodHandle FIELD_GET_TYPE;
    private static final MethodHandle FIELD_SET_ACCESSIBLE;

    static {
        try {
            Class<?> fieldClass = Class.forName("java.lang.reflect.Field", false, Class.class.getClassLoader());
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            FIELD_GET = lookup.findVirtual(fieldClass, "get", MethodType.methodType(Object.class, Object.class));
            FIELD_SET = lookup.findVirtual(fieldClass, "set", MethodType.methodType(void.class, Object.class, Object.class));
            FIELD_GET_NAME = lookup.findVirtual(fieldClass, "getName", MethodType.methodType(String.class));
            FIELD_GET_TYPE = lookup.findVirtual(fieldClass, "getType", MethodType.methodType(Class.class));
            FIELD_SET_ACCESSIBLE = lookup.findVirtual(fieldClass, "setAccessible", MethodType.methodType(void.class, boolean.class));
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Wayfarer: failed to set up reflection", e);
        }
    }

    private static final Map<FieldKey, ReflectedField> FIELD_CACHE = new HashMap<>();

    private ReflectionUtils() {}

    public static Object get(Object instance, String fieldName) {
        return getField(instance.getClass(), fieldName, null).get(instance);
    }

    public static void set(Object instance, String fieldName, Object value) {
        getField(instance.getClass(), fieldName, null).set(instance, value);
    }

    /**
     * Finds a field declared on clazz or one of its superclasses, by name, by type (exact declared type), or both.
     * Null matches anything. Throws if nothing matches.
     */
    public static ReflectedField getField(Class<?> clazz, String fieldName, Class<?> fieldType) {
        FieldKey key = new FieldKey(clazz, fieldName, fieldType);
        ReflectedField cached = FIELD_CACHE.get(key);
        if (cached != null) return cached;

        try {
            for (Class<?> current = clazz; current != null; current = current.getSuperclass()) {
                Object[] fields = current.getDeclaredFields();
                for (Object field : fields) {
                    if (fieldName != null && !fieldName.equals(FIELD_GET_NAME.invoke(field))) continue;
                    if (fieldType != null && fieldType != FIELD_GET_TYPE.invoke(field)) continue;

                    FIELD_SET_ACCESSIBLE.invoke(field, true);
                    ReflectedField result = new ReflectedField(field);
                    FIELD_CACHE.put(key, result);
                    return result;
                }
            }
        } catch (Throwable e) {
            throw new RuntimeException("Wayfarer: failed to look up field " + fieldName + " in " + clazz.getName(), e);
        }
        throw new RuntimeException("Wayfarer: no field " + fieldName + " (type " + fieldType + ") in " + clazz.getName());
    }

    public static final class   ReflectedField {
        private final Object field;

        private ReflectedField(Object field) {
            this.field = field;
        }

        public Object get(Object instance) {
            try {
                return FIELD_GET.invoke(field, instance);
            } catch (Throwable e) {
                throw new RuntimeException("Wayfarer: failed to read a reflected field", e);
            }
        }

        public void set(Object instance, Object value) {
            try {
                FIELD_SET.invoke(field, instance, value);
            } catch (Throwable e) {
                throw new RuntimeException("Wayfarer: failed to write a reflected field", e);
            }
        }
    }

    private static final class FieldKey {
        private final Class<?> clazz;
        private final String fieldName;
        private final Class<?> fieldType;

        private FieldKey(Class<?> clazz, String fieldName, Class<?> fieldType) {
            this.clazz = clazz;
            this.fieldName = fieldName;
            this.fieldType = fieldType;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof FieldKey)) return false;
            FieldKey other = (FieldKey) o;
            return clazz == other.clazz && Objects.equals(fieldName, other.fieldName) && fieldType == other.fieldType;
        }

        @Override
        public int hashCode() {
            return Objects.hash(clazz, fieldName, fieldType);
        }
    }
}

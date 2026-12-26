package sheep.loader.mixin;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Small Java method-descriptor parser shared by the Mixin translator and mobile runtime. */
public final class MethodDescriptor {
    private MethodDescriptor() {
    }

    public static void validate(String desc) {
        parameterTypes(desc);
    }

    /** Returns the parameter type descriptors, e.g. {@code ["I", "Ljava/lang/String;"]}. */
    public static List<String> parameterTypes(String desc) {
        if (desc == null || desc.isEmpty() || desc.charAt(0) != '(') {
            throw new IllegalArgumentException("invalid method descriptor: " + desc);
        }
        int close = desc.indexOf(')');
        if (close < 0) {
            throw new IllegalArgumentException("invalid method descriptor (missing ')'): " + desc);
        }
        List<String> params = new ArrayList<String>();
        int i = 1;
        while (i < close) {
            int next = endOfFieldType(desc, i, close);
            params.add(desc.substring(i, next));
            i = next;
        }
        if (i != close) {
            throw new IllegalArgumentException("invalid method descriptor: " + desc);
        }
        if (close + 1 >= desc.length()) {
            throw new IllegalArgumentException("invalid method descriptor (missing return type): " + desc);
        }
        int retStart = close + 1;
        if (desc.charAt(retStart) == 'V') {
            if (retStart + 1 != desc.length()) {
                throw new IllegalArgumentException("invalid method descriptor (trailing data): " + desc);
            }
        } else {
            int end = endOfFieldType(desc, retStart, desc.length());
            if (end != desc.length()) {
                throw new IllegalArgumentException("invalid method descriptor (trailing data): " + desc);
            }
        }
        return Collections.unmodifiableList(params);
    }

    public static String returnType(String desc) {
        if (desc == null) {
            throw new IllegalArgumentException("invalid method descriptor: null");
        }
        int close = desc.indexOf(')');
        if (close < 0 || close + 1 >= desc.length()) {
            throw new IllegalArgumentException("invalid method descriptor: " + desc);
        }
        return desc.substring(close + 1);
    }

    private static int endOfFieldType(String desc, int start, int limit) {
        if (start >= limit) {
            throw new IllegalArgumentException("invalid method descriptor: " + desc);
        }
        int i = start;
        while (i < limit && desc.charAt(i) == '[') {
            i++;
        }
        if (i >= limit) {
            throw new IllegalArgumentException("invalid descriptor: " + desc);
        }
        char c = desc.charAt(i);
        switch (c) {
            case 'Z': case 'B': case 'C': case 'S':
            case 'I': case 'J': case 'F': case 'D':
                return i + 1;
            case 'L': {
                int semi = desc.indexOf(';', i);
                if (semi < 0 || semi >= limit || semi == i + 1) {
                    throw new IllegalArgumentException("invalid descriptor: " + desc);
                }
                return semi + 1;
            }
            default:
                throw new IllegalArgumentException("invalid descriptor: " + desc);
        }
    }

    /** Resolves a field/parameter descriptor to a runtime class. */
    public static Class<?> resolveClass(String descriptor, ClassLoader loader) throws ClassNotFoundException {
        if (descriptor == null || descriptor.isEmpty()) {
            throw new ClassNotFoundException("empty descriptor");
        }
        char c = descriptor.charAt(0);
        switch (c) {
            case 'Z': return boolean.class;
            case 'B': return byte.class;
            case 'C': return char.class;
            case 'S': return short.class;
            case 'I': return int.class;
            case 'J': return long.class;
            case 'F': return float.class;
            case 'D': return double.class;
            case 'V': return void.class;
            case 'L': {
                if (!descriptor.endsWith(";") || descriptor.length() <= 2) {
                    throw new ClassNotFoundException("invalid object descriptor: " + descriptor);
                }
                String name = descriptor.substring(1, descriptor.length() - 1).replace('/', '.');
                return Class.forName(name, false, loader);
            }
            case '[': {
                Class<?> element = resolveClass(descriptor.substring(1), loader);
                return Array.newInstance(element, 0).getClass();
            }
            default:
                throw new ClassNotFoundException("invalid descriptor: " + descriptor);
        }
    }
}

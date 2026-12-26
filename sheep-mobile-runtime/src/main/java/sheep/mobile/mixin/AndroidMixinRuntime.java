package sheep.mobile.mixin;

import sheep.loader.log.SheepLog;
import sheep.loader.mixin.AndroidMixinSpec;
import sheep.loader.mixin.AndroidMixinTargets;
import sheep.loader.mixin.MethodDescriptor;
import sheep.loader.mod.ModManifest;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Runtime dispatcher for translated Android Mixin hooks (sheep-hooks.json).
 * The first backend maps supported Mixin injectors onto the existing fixed DEX
 * wrapper events. Every registration/invocation is fail-safe: a bad hook or a
 * throwing handler is logged and isolated from the game and other hooks.
 */
public final class AndroidMixinRuntime {
    private static final Map<String, CopyOnWriteArrayList<BoundHook>> HOOKS =
            new ConcurrentHashMap<String, CopyOnWriteArrayList<BoundHook>>();
    private static final Set<String> WARNED = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    private static final ThreadLocal<Set<String>> ACTIVE = new ThreadLocal<Set<String>>() {
        @Override protected Set<String> initialValue() {
            return new HashSet<String>();
        }
    };

    private static volatile SheepLog log;
    private static volatile int registeredCount;
    private static volatile int failedCount;

    private AndroidMixinRuntime() {
    }

    private static final class BoundHook {
        final String modId;
        final AndroidMixinSpec.Hook spec;
        final Method method;
        final Object receiver;

        BoundHook(String modId, AndroidMixinSpec.Hook spec, Method method, Object receiver) {
            this.modId = modId;
            this.spec = spec;
            this.method = method;
            this.receiver = receiver;
        }
    }

    /** Reads translated Mixin configs from a mod package, binds handler classes and registers hooks. */
    public static int registerMod(ModManifest manifest, ClassLoader loader, SheepLog runtimeLog) {
        if (runtimeLog != null) {
            log = runtimeLog;
        }
        if (manifest == null || !manifest.hasAndroidMixins()) {
            return 0;
        }
        int modRegistered = 0;
        for (String cfg : manifest.androidMixins) {
            try {
                byte[] bytes = readResource(manifest, cfg);
                if (bytes == null) {
                    failedCount++;
                    logError("Mod " + manifest.id + ": translated Mixin config '" + cfg
                            + "' was not found in its code jar", null);
                    continue;
                }
                List<AndroidMixinSpec.Hook> hooks = AndroidMixinSpec.parse(bytes);
                if (hooks.isEmpty()) {
                    failedCount++;
                    logError("Mod " + manifest.id + ": translated Mixin config '" + cfg + "' contains no hooks", null);
                    continue;
                }
                for (AndroidMixinSpec.Hook hook : hooks) {
                    try {
                        BoundHook bound = bind(manifest.id, hook, loader);
                        addHook(bound);
                        modRegistered++;
                        registeredCount++;
                    } catch (Throwable t) {
                        failedCount++;
                        logError("Mod " + manifest.id + ": failed to bind Mixin hook " + hook.id + ": "
                                + t.getClass().getSimpleName() + ": " + t.getMessage(), t);
                    }
                }
            } catch (Throwable t) {
                failedCount++;
                logError("Mod " + manifest.id + ": failed to load translated Mixin config '" + cfg + "': "
                        + t.getClass().getSimpleName() + ": " + t.getMessage(), t);
            }
        }
        return modRegistered;
    }

    private static BoundHook bind(String modId, AndroidMixinSpec.Hook hook, ClassLoader loader) throws Exception {
        Class<?> cls = Class.forName(hook.handlerOwner.replace('/', '.'), true, loader);
        List<String> paramDescs = MethodDescriptor.parameterTypes(hook.handlerDesc);
        Class<?>[] paramTypes = new Class<?>[paramDescs.size()];
        for (int i = 0; i < paramDescs.size(); i++) {
            paramTypes[i] = MethodDescriptor.resolveClass(paramDescs.get(i), loader);
        }
        Method method = cls.getDeclaredMethod(hook.handlerName, paramTypes);
        int modifiers = method.getModifiers();
        Object receiver = null;
        if (!Modifier.isStatic(modifiers)) {
            Constructor<?> ctor = cls.getDeclaredConstructor();
            ctor.setAccessible(true);
            receiver = ctor.newInstance();
        }
        method.setAccessible(true);
        int expected = hook.capturedArgs + (hook.callbackInfo ? 1 : 0);
        if (paramDescs.size() != expected) {
            throw new IllegalStateException("handler descriptor parameter count mismatch");
        }
        if (hook.callbackInfo) {
            Class<?> callbackClass = paramTypes[paramTypes.length - 1];
            if (!CallbackInfo.class.equals(callbackClass)) {
                throw new IllegalStateException("handler callback parameter is not " + CallbackInfo.class.getName());
            }
        }
        return new BoundHook(modId, hook, method, receiver);
    }

    private static String keyOf(BoundHook hook) {
        String phase = AndroidMixinTargets.normalizePhase(hook.spec.phase);
        if (AndroidMixinTargets.PHASE_TAIL.equals(phase)) {
            // Event backend has no separate TAIL trampoline; dispatch at normal return.
            phase = AndroidMixinTargets.PHASE_RETURN;
        }
        return AndroidMixinTargets.key(hook.spec.owner, hook.spec.name, hook.spec.desc) + "@" + phase;
    }

    private static synchronized void addHook(BoundHook hook) {
        String key = keyOf(hook);
        CopyOnWriteArrayList<BoundHook> list = HOOKS.get(key);
        if (list == null) {
            list = new CopyOnWriteArrayList<BoundHook>();
            HOOKS.put(key, list);
        }
        List<BoundHook> sorted = new ArrayList<BoundHook>(list);
        sorted.add(hook);
        Collections.sort(sorted, new Comparator<BoundHook>() {
            @Override
            public int compare(BoundHook a, BoundHook b) {
                int p = Integer.compare(b.spec.priority, a.spec.priority);
                if (p != 0) {
                    return p;
                }
                int m = a.modId.compareTo(b.modId);
                return m != 0 ? m : a.spec.id.compareTo(b.spec.id);
            }
        });
        list.clear();
        list.addAll(sorted);
    }

    /**
     * Dispatches all hooks registered for one fixed Android hook target/phase.
     * Called only by {@code MobileHooks} at the DEX wrapper callback points.
     */
    public static void dispatch(String owner, String name, String desc, String phase, Object target, Object... args) {
        if (HOOKS.isEmpty()) {
            return;
        }
        try {
            String key = AndroidMixinTargets.key(owner, name, desc) + "@" + AndroidMixinTargets.normalizePhase(phase);
            CopyOnWriteArrayList<BoundHook> list = HOOKS.get(key);
            if (list == null || list.isEmpty()) {
                return;
            }
            Set<String> active = ACTIVE.get();
            if (active.contains(key)) {
                return;
            }
            active.add(key);
            try {
                Object[] sharedArgs = args == null ? new Object[0] : args.clone();
                for (BoundHook hook : list) {
                    try {
                        HookContext ctx = new HookContext(hook.modId, hook.spec.id, hook.spec.owner,
                                hook.spec.name, hook.spec.desc, hook.spec.phase, target, sharedArgs);
                        int callCount = hook.spec.capturedArgs + (hook.spec.callbackInfo ? 1 : 0);
                        Object[] callArgs = new Object[callCount];
                        for (int i = 0; i < hook.spec.capturedArgs; i++) {
                            callArgs[i] = i < sharedArgs.length ? sharedArgs[i] : null;
                        }
                        if (hook.spec.callbackInfo) {
                            callArgs[callCount - 1] = new CallbackInfo(ctx);
                        }
                        hook.method.invoke(hook.receiver, callArgs);
                        if (ctx.isCancelled()) {
                            warnOnce(hook, "cancel() ignored by the fixed-hook event backend [" + hook.modId + ":" + hook.spec.id + "]");
                        }
                        if (ctx.hasReturnValue()) {
                            warnOnce(hook, "setReturnValue() ignored by the fixed-hook event backend [" + hook.modId + ":" + hook.spec.id + "]");
                        }
                    } catch (InvocationTargetException e) {
                        Throwable cause = e.getCause() != null ? e.getCause() : e;
                        logError("Mixin hook failed [" + hook.modId + ":" + hook.spec.id + "]: "
                                + cause.getClass().getSimpleName() + ": " + cause.getMessage(), cause);
                    } catch (Throwable t) {
                        logError("Mixin hook failed [" + hook.modId + ":" + hook.spec.id + "]: "
                                + t.getClass().getSimpleName() + ": " + t.getMessage(), t);
                    }
                }
            } finally {
                active.remove(key);
            }
        } catch (Throwable ignored) {
            // Hook dispatch must never break the game.
        }
    }

    public static int registeredHookCount() {
        return registeredCount;
    }

    public static int failedHookCount() {
        return failedCount;
    }

    /** Test/reset helper: clears all registered hooks and diagnostics counters. */
    public static synchronized void clear() {
        HOOKS.clear();
        WARNED.clear();
        ACTIVE.remove();
        registeredCount = 0;
        failedCount = 0;
        log = null;
    }

    private static byte[] readResource(ModManifest manifest, String relativePath) throws IOException {
        for (Path jar : manifest.codeJars) {
            if (!Files.isRegularFile(jar)) {
                continue;
            }
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                ZipEntry entry = zip.getEntry(relativePath);
                if (entry == null || entry.isDirectory()) {
                    continue;
                }
                try (InputStream in = zip.getInputStream(entry)) {
                    return readAll(in);
                }
            }
        }
        if (!manifest.archive && manifest.source != null) {
            Path root = manifest.source.toAbsolutePath().normalize();
            Path file = root.resolve(relativePath).normalize();
            if (file.startsWith(root) && Files.isRegularFile(file)) {
                return Files.readAllBytes(file);
            }
        }
        return null;
    }

    private static byte[] readAll(InputStream in) throws IOException {
        try (InputStream src = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = src.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    private static void warnOnce(BoundHook hook, String message) {
        if (WARNED.add(hook.modId + ":" + hook.spec.id + ":" + message)) {
            SheepLog l = log;
            if (l != null) {
                l.warn(message);
            }
        }
    }

    private static void logError(String message, Throwable t) {
        SheepLog l = log;
        if (l != null) {
            l.error(message, t);
        }
    }
}

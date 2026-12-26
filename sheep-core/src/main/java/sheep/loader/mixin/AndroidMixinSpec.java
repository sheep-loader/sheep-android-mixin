package sheep.loader.mixin;

import sheep.loader.json.Json;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Parsed {@code sheep-hooks.json} contract emitted by the PC-side Mixin
 * translator and consumed by the Android runtime / ModResolver.
 *
 * <p>This is intentionally a deliberately small, validated subset: fixed
 * Android hook targets, HEAD/RETURN/TAIL phases and the read-only event
 * backend. Unsupported features fail with a clear error instead of being
 * silently dropped.</p>
 */
public final class AndroidMixinSpec {
    public static final String FILE_NAME = "sheep-hooks.json";
    public static final int SCHEMA = 1;
    public static final String BACKEND_EVENT = "event";
    public static final String CALLBACK_INFO = "Lsheep/mobile/mixin/CallbackInfo;";
    public static final String CALLBACK_INFO_RETURNABLE = "Lsheep/mobile/mixin/CallbackInfoReturnable;";
    private static final String GENERATOR = "sheep-android-mixin";

    public static final class Hook {
        public final String id;
        public final String owner;
        public final String name;
        public final String desc;
        public final String phase;
        public final int priority;
        public final String backend;
        public final String handlerOwner;
        public final String handlerName;
        public final String handlerDesc;
        public final int capturedArgs;
        public final boolean callbackInfo;
        public final boolean callbackInfoReturnable;

        public Hook(String id, String owner, String name, String desc, String phase, int priority, String backend,
                    String handlerOwner, String handlerName, String handlerDesc, int capturedArgs,
                    boolean callbackInfo, boolean callbackInfoReturnable) {
            this.id = id;
            this.owner = owner;
            this.name = name;
            this.desc = desc;
            this.phase = phase;
            this.priority = priority;
            this.backend = backend;
            this.handlerOwner = handlerOwner;
            this.handlerName = handlerName;
            this.handlerDesc = handlerDesc;
            this.capturedArgs = capturedArgs;
            this.callbackInfo = callbackInfo;
            this.callbackInfoReturnable = callbackInfoReturnable;
        }
    }

    private AndroidMixinSpec() {
    }

    public static List<Hook> parse(byte[] jsonBytes) {
        if (jsonBytes == null) {
            throw new IllegalArgumentException("sheep-hooks.json is missing");
        }
        return parse(new String(jsonBytes, StandardCharsets.UTF_8));
    }

    public static List<Hook> parse(String jsonText) {
        Map<String, Object> root;
        try {
            root = Json.parseObject(jsonText);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid " + FILE_NAME + ": " + e.getMessage());
        }
        Object schemaRaw = root.get("schema");
        if (!(schemaRaw instanceof Number) || ((Number) schemaRaw).intValue() != SCHEMA) {
            throw new IllegalArgumentException(FILE_NAME + " schema must be " + SCHEMA);
        }
        List<Object> rawHooks = Json.asArray(root.get("hooks"));
        if (rawHooks == null) {
            throw new IllegalArgumentException(FILE_NAME + " must contain a 'hooks' array");
        }
        List<Hook> hooks = new ArrayList<Hook>();
        Set<String> ids = new HashSet<String>();
        for (Object raw : rawHooks) {
            Map<String, Object> obj = Json.asObject(raw);
            if (obj == null) {
                throw new IllegalArgumentException(FILE_NAME + " hook entry must be an object");
            }
            String id = requiredString(obj, "id", "hook");
            if (!ids.add(id)) {
                throw new IllegalArgumentException("duplicate hook id in " + FILE_NAME + ": " + id);
            }
            String owner = AndroidMixinTargets.normalizeOwner(requiredString(obj, "owner", id));
            String name = requiredString(obj, "name", id);
            String desc = requiredString(obj, "desc", id);
            MethodDescriptor.validate(desc);
            String phase = AndroidMixinTargets.normalizePhase(requiredString(obj, "phase", id));
            if (!AndroidMixinTargets.isValidPhase(phase)) {
                throw new IllegalArgumentException("hook " + id + " has unsupported phase '" + phase + "'");
            }
            String backend = requiredString(obj, "backend", id);
            if (!BACKEND_EVENT.equals(backend)) {
                throw new IllegalArgumentException("hook " + id + " uses backend '" + backend
                        + "'; this runtime only supports the fixed-hook 'event' backend");
            }
            int priority = 1000;
            Object p = obj.get("priority");
            if (p != null) {
                if (!(p instanceof Number)) {
                    throw new IllegalArgumentException("hook " + id + " priority must be a number");
                }
                priority = ((Number) p).intValue();
            }
            AndroidMixinTargets.Target target = AndroidMixinTargets.find(owner, name, desc);
            if (target == null) {
                throw new IllegalArgumentException("hook " + id + " targets " + owner.replace('/', '.') + "." + name + desc
                        + " which has no fixed Android hook mapping (native ART hook backend is not implemented yet)");
            }
            if (!target.supportsPhase(phase)) {
                throw new IllegalArgumentException("hook " + id + " phase " + phase + " is not available for "
                        + target.display() + " in the fixed-hook event backend");
            }
            Map<String, Object> handler = Json.asObject(obj.get("handler"));
            if (handler == null) {
                throw new IllegalArgumentException("hook " + id + " is missing handler object");
            }
            String hOwner = AndroidMixinTargets.normalizeOwner(requiredString(handler, "owner", id + ".handler"));
            String hName = requiredString(handler, "name", id + ".handler");
            String hDesc = requiredString(handler, "desc", id + ".handler");
            List<String> hParams = MethodDescriptor.parameterTypes(hDesc);
            if (!"V".equals(MethodDescriptor.returnType(hDesc))) {
                throw new IllegalArgumentException("hook " + id + " handler must return void (desc " + hDesc + ")");
            }
            boolean cb = false;
            boolean cbReturnable = false;
            int captured = hParams.size();
            if (!hParams.isEmpty()) {
                String last = hParams.get(hParams.size() - 1);
                if (CALLBACK_INFO.equals(last)) {
                    cb = true;
                    captured--;
                } else if (CALLBACK_INFO_RETURNABLE.equals(last)) {
                    cbReturnable = true;
                    captured--;
                    throw new IllegalArgumentException("hook " + id
                            + " uses CallbackInfoReturnable; return-value overrides require the native ART hook backend"
                            + " (the event backend is read-only)");
                }
            }
            List<String> targetParams = MethodDescriptor.parameterTypes(desc);
            if (captured > targetParams.size()) {
                throw new IllegalArgumentException("hook " + id + " handler captures more arguments than target " + desc);
            }
            for (int i = 0; i < captured; i++) {
                if (!targetParams.get(i).equals(hParams.get(i))) {
                    throw new IllegalArgumentException("hook " + id + " handler parameter " + i + " is "
                            + hParams.get(i) + " but target expects " + targetParams.get(i)
                            + " (handler may capture a prefix of target args followed by CallbackInfo)");
                }
            }
            hooks.add(new Hook(id, owner, name, desc, phase, priority, backend,
                    hOwner, hName, hDesc, captured, cb, cbReturnable));
        }
        return Collections.unmodifiableList(hooks);
    }

    public static String toJson(List<Hook> hooks, List<String> translatedFrom) {
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("schema", Long.valueOf(SCHEMA));
        root.put("generator", GENERATOR);
        root.put("translatedFrom", translatedFrom == null ? new ArrayList<String>() : new ArrayList<String>(translatedFrom));
        List<Object> outHooks = new ArrayList<Object>();
        for (Hook h : hooks) {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("id", h.id);
            m.put("owner", h.owner);
            m.put("name", h.name);
            m.put("desc", h.desc);
            m.put("phase", h.phase);
            m.put("priority", Long.valueOf(h.priority));
            m.put("backend", h.backend);
            Map<String, Object> handler = new LinkedHashMap<String, Object>();
            handler.put("owner", h.handlerOwner);
            handler.put("name", h.handlerName);
            handler.put("desc", h.handlerDesc);
            m.put("handler", handler);
            outHooks.add(m);
        }
        root.put("hooks", outHooks);
        return Json.stringify(root, true);
    }

    private static String requiredString(Map<String, Object> obj, String key, String context) {
        Object value = obj.get(key);
        if (!(value instanceof String) || ((String) value).trim().isEmpty()) {
            throw new IllegalArgumentException(context + " is missing required string field '" + key + "'");
        }
        return ((String) value).trim();
    }
}

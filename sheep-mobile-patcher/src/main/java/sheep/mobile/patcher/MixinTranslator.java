package sheep.mobile.patcher;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.SimpleRemapper;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;
import sheep.loader.json.Json;
import sheep.loader.mixin.AndroidMixinSpec;
import sheep.loader.mixin.AndroidMixinTargets;
import sheep.loader.mixin.MethodDescriptor;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * PC-side Mixin -> Android hook translator (the first phase of the
 * sheep-android-mixin route). It parses the deliberately small supported
 * subset (method-level @Inject HEAD/RETURN/TAIL onto fixed Android hook
 * targets), rewrites Mixin callback classes into plain DEX-loadable handler
 * classes and emits sheep-hooks.json.
 *
 * <p>Unsupported Mixin features fail loudly with an actionable message; this
 * MVP never pretends that mid-method injection or arbitrary ART hooks work.</p>
 */
final class MixinTranslator {
    static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
    static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    static final String AT = "Lorg/spongepowered/asm/mixin/injection/At;";
    static final String SHADOW = "Lorg/spongepowered/asm/mixin/Shadow;";
    static final String OVERWRITE = "Lorg/spongepowered/asm/mixin/Overwrite;";
    static final String CALLBACK_INFO_ORIG = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;";
    static final String CALLBACK_INFO_RETURNABLE_ORIG =
            "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;";
    static final String CALLBACK_INFO_MOBILE = "Lsheep/mobile/mixin/CallbackInfo;";
    static final String CALLBACK_INFO_RETURNABLE_MOBILE = "Lsheep/mobile/mixin/CallbackInfoReturnable;";

    private static final Map<String, String> REMAP = new LinkedHashMap<String, String>();

    static {
        REMAP.put("org/spongepowered/asm/mixin/injection/callback/CallbackInfo",
                "sheep/mobile/mixin/CallbackInfo");
        REMAP.put("org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable",
                "sheep/mobile/mixin/CallbackInfoReturnable");
    }

    static final class Result {
        final byte[] modJson;
        final Map<String, byte[]> resources;
        final Map<String, byte[]> classes;
        final int hookCount;
        final int mixinClassCount;

        Result(byte[] modJson, Map<String, byte[]> resources, Map<String, byte[]> classes,
               int hookCount, int mixinClassCount) {
            this.modJson = modJson;
            this.resources = resources;
            this.classes = classes;
            this.hookCount = hookCount;
            this.mixinClassCount = mixinClassCount;
        }
    }

    private MixinTranslator() {
    }

    /**
     * Returns null when mod.json does not declare any raw Mixin configs.
     */
    static Result translate(byte[] modJsonBytes, Map<String, byte[]> classes,
                            Map<String, byte[]> resources) throws PatchException {
        Map<String, Object> mod;
        try {
            mod = Json.parseObject(new String(modJsonBytes, StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            throw new PatchException("invalid mod.json: " + e.getMessage());
        }
        List<String> configs = new ArrayList<String>();
        collectStrings(mod.get("mixins"), configs, "mod.json mixins");
        if (configs.isEmpty()) {
            return null;
        }
        if (resources.containsKey(AndroidMixinSpec.FILE_NAME) || classes.containsKey(AndroidMixinSpec.FILE_NAME)) {
            throw new PatchException("input jar already contains " + AndroidMixinSpec.FILE_NAME
                    + "; remove it or use an untranslated Mixin jar");
        }

        Map<String, byte[]> outResources = new LinkedHashMap<String, byte[]>(resources);
        Map<String, byte[]> outClasses = new LinkedHashMap<String, byte[]>(classes);
        List<AndroidMixinSpec.Hook> hooks = new ArrayList<AndroidMixinSpec.Hook>();
        Set<String> hookIds = new HashSet<String>();
        Set<String> seenMixinClasses = new HashSet<String>();
        List<String> translatedFrom = new ArrayList<String>();
        int mixinClassCount = 0;

        for (String cfg : configs) {
            byte[] cfgBytes = resources.get(cfg);
            if (cfgBytes == null) {
                throw new PatchException("mixin config '" + cfg + "' was not found at the root of the mod jar");
            }
            Map<String, Object> cfgRoot;
            try {
                cfgRoot = Json.parseObject(new String(cfgBytes, StandardCharsets.UTF_8));
            } catch (RuntimeException e) {
                throw new PatchException("invalid mixin config '" + cfg + "': " + e.getMessage());
            }
            String pkg = Json.asString(cfgRoot.get("package"), "").trim();
            if (pkg.isEmpty()) {
                throw new PatchException("mixin config '" + cfg + "' is missing 'package'");
            }
            LinkedHashSet<String> classNames = new LinkedHashSet<String>();
            collectStrings(cfgRoot.get("mixins"), classNames, cfg + " mixins");
            collectStrings(cfgRoot.get("client"), classNames, cfg + " client");
            collectStrings(cfgRoot.get("server"), classNames, cfg + " server");
            if (classNames.isEmpty()) {
                throw new PatchException("mixin config '" + cfg + "' lists no mixin classes");
            }
            for (String relativeName : classNames) {
                String classPath = pkg.replace('.', '/') + "/" + relativeName.replace('.', '/') + ".class";
                if (!classes.containsKey(classPath)) {
                    throw new PatchException("mixin class " + pkg + "." + relativeName
                            + " declared in " + cfg + " was not found in the mod jar");
                }
                if (!seenMixinClasses.add(classPath)) {
                    throw new PatchException("mixin class " + classPath.replace('/', '.')
                            + " is declared more than once");
                }
                byte[] transformed = translateClass(classPath, classes.get(classPath), hooks, hookIds);
                outClasses.put(classPath, transformed);
                mixinClassCount++;
            }
            outResources.remove(cfg);
            translatedFrom.add(cfg);
        }
        if (hooks.isEmpty()) {
            throw new PatchException("no supported @Inject handlers were found in Mixin configs " + configs);
        }

        mod.remove("mixins");
        mod.put("androidMixins", new ArrayList<String>(Collections.singletonList(AndroidMixinSpec.FILE_NAME)));
        ensureAndroidGame(mod);
        outResources.put(AndroidMixinSpec.FILE_NAME,
                AndroidMixinSpec.toJson(hooks, translatedFrom).getBytes(StandardCharsets.UTF_8));
        byte[] outModJson = Json.stringify(mod, true).getBytes(StandardCharsets.UTF_8);
        return new Result(outModJson, outResources, outClasses, hooks.size(), mixinClassCount);
    }

    private static void ensureAndroidGame(Map<String, Object> mod) {
        List<Object> game = new ArrayList<Object>();
        Object raw = mod.get("game");
        if (raw instanceof String) {
            game.add(raw);
        } else if (raw != null) {
            List<Object> arr = Json.asArray(raw);
            if (arr != null) {
                game.addAll(arr);
            }
        }
        boolean androidCompatible = false;
        for (Object item : game) {
            if (!(item instanceof String)) {
                continue;
            }
            String s = (String) item;
            if ("*".equals(s) || s.startsWith("aoh3-android")) {
                androidCompatible = true;
                break;
            }
        }
        if (!androidCompatible) {
            game.add("aoh3-android-*");
        }
        mod.put("game", game);
    }

    private static byte[] translateClass(String classPath, byte[] classBytes,
                                         List<AndroidMixinSpec.Hook> hooks, Set<String> hookIds)
            throws PatchException {
        ClassNode cn = new ClassNode();
        try {
            new ClassReader(classBytes).accept(cn, 0);
        } catch (RuntimeException e) {
            throw new PatchException("unable to parse mixin class " + classPath.replace('/', '.') + ": " + e.getMessage());
        }
        String displayClass = cn.name.replace('/', '.');
        AnnotationNode mixinAnn = findAnnotation(cn.visibleAnnotations, cn.invisibleAnnotations, MIXIN);
        if (mixinAnn == null) {
            throw new PatchException(displayClass + " is listed in a mixin config but has no @Mixin annotation");
        }
        List<String> targetOwners = resolveTargets(mixinAnn, displayClass);
        int priority = 1000;
        Object rawPriority = annotationValue(mixinAnn, "priority");
        if (rawPriority instanceof Number) {
            priority = ((Number) rawPriority).intValue();
        }

        for (FieldNode field : cn.fields) {
            if (hasAnnotation(field.visibleAnnotations, field.invisibleAnnotations, SHADOW)) {
                throw new PatchException(displayClass + "." + field.name + ": @Shadow fields are not supported by the "
                        + "fixed-hook event backend yet (requires native ART/reflection bridge)");
            }
        }

        List<MethodNode> injectors = new ArrayList<MethodNode>();
        for (MethodNode method : cn.methods) {
            if ("<init>".equals(method.name) || "<clinit>".equals(method.name)) {
                continue;
            }
            List<AnnotationNode> annotations = allAnnotations(method);
            for (AnnotationNode ann : annotations) {
                checkUnsupportedMethodAnnotation(displayClass, method.name, ann.desc);
            }
            if (findAnnotation(method.visibleAnnotations, method.invisibleAnnotations, INJECT) != null) {
                injectors.add(method);
            }
            if ((method.access & Opcodes.ACC_ABSTRACT) != 0) {
                throw new PatchException(displayClass + "." + method.name + method.desc
                        + " is abstract; only concrete @Inject handlers are supported");
            }
        }
        if (injectors.isEmpty()) {
            throw new PatchException(displayClass + " has no supported @Inject handlers");
        }
        boolean needsInstance = false;
        boolean hasNoArgCtor = false;
        for (MethodNode method : cn.methods) {
            if ("<init>".equals(method.name) && "()V".equals(method.desc)) {
                hasNoArgCtor = true;
            }
        }
        for (MethodNode method : injectors) {
            if ((method.access & Opcodes.ACC_STATIC) == 0) {
                needsInstance = true;
            }
        }
        if (needsInstance && !hasNoArgCtor) {
            throw new PatchException(displayClass + " has instance @Inject handlers but no no-arg constructor; "
                    + "the Android handler runtime instantiates handler classes via their no-arg constructor");
        }

        for (MethodNode method : injectors) {
            AnnotationNode inject = findAnnotation(method.visibleAnnotations, method.invisibleAnnotations, INJECT);
            if (Boolean.TRUE.equals(annotationValue(inject, "cancellable"))) {
                throw new PatchException(displayClass + "." + method.name
                        + ": @Inject(cancellable=true) requires the native ART hook backend; "
                        + "the fixed-hook event backend is read-only");
            }
            List<String> selectors = new ArrayList<String>();
            collectStrings(annotationValue(inject, "method"), selectors, displayClass + "." + method.name + " @Inject.method");
            if (selectors.isEmpty()) {
                throw new PatchException(displayClass + "." + method.name + ": @Inject is missing 'method'");
            }
            List<AnnotationNode> ats = annotationNodes(annotationValue(inject, "at"));
            if (ats.size() != 1) {
                throw new PatchException(displayClass + "." + method.name + ": @Inject must have exactly one @At(...) "
                        + "in the fixed-hook event backend");
            }
            String phase = parsePhase(displayClass, method.name, ats.get(0));
            String handlerDesc = remapCallbackDescriptor(method.desc);

            for (String targetOwner : targetOwners) {
                for (String rawSelector : selectors) {
                    String[] parsed = resolveSelector(displayClass, method.name, targetOwner, rawSelector);
                    String targetName = parsed[0];
                    String targetDesc = parsed[1];
                    AndroidMixinTargets.Target target = AndroidMixinTargets.find(targetOwner, targetName, targetDesc);
                    if (target == null) {
                        throw new PatchException(displayClass + "." + method.name + ": no fixed Android hook mapping for "
                                + targetOwner.replace('/', '.') + "." + targetName + targetDesc
                                + "; the native ART hook backend is not implemented yet (MVP supports fixed event hooks listed in docs/MOBILE.md)");
                    }
                    if (!target.supportsPhase(phase)) {
                        throw new PatchException(displayClass + "." + method.name + ": phase " + phase
                                + " is not available for " + target.display() + " in the fixed-hook event backend");
                    }
                    int captured = validateHandlerSignature(displayClass, method, target);
                    boolean hasCallback = handlerHasCallback(method.desc);
                    String hookId = cn.name + "#" + method.name + "->" + target.owner + "." + target.name
                            + target.desc + "@" + phase;
                    if (!hookIds.add(hookId)) {
                        throw new PatchException("duplicate translated hook id " + hookId);
                    }
                    hooks.add(new AndroidMixinSpec.Hook(hookId, target.owner, target.name, target.desc,
                            phase, priority, AndroidMixinSpec.BACKEND_EVENT,
                            cn.name, method.name, handlerDesc, captured, hasCallback, false));
                }
            }
        }

        // Strip all JVM annotation metadata (Mixin annotations and callback types
        // must not leak into the Android DEX) and make the class concrete/public.
        clearAnnotations(cn);
        cn.access = (cn.access & ~(Opcodes.ACC_ABSTRACT | Opcodes.ACC_INTERFACE | Opcodes.ACC_ENUM
                | Opcodes.ACC_ANNOTATION)) | Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER;
        for (MethodNode method : injectors) {
            method.access = (method.access & ~(Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED | Opcodes.ACC_ABSTRACT))
                    | Opcodes.ACC_PUBLIC;
        }
        for (MethodNode method : cn.methods) {
            if ("<init>".equals(method.name)) {
                method.access = (method.access & ~(Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED))
                        | Opcodes.ACC_PUBLIC;
            }
        }
        ClassWriter cw = new ClassWriter(0);
        cn.accept(new ClassRemapper(cw, new SimpleRemapper(REMAP)));
        return cw.toByteArray();
    }

    private static List<String> resolveTargets(AnnotationNode mixin, String displayClass) throws PatchException {
        LinkedHashSet<String> owners = new LinkedHashSet<String>();
        List<String> rawTargets = new ArrayList<String>();
        collectStrings(annotationValue(mixin, "targets"), rawTargets, displayClass + " @Mixin.targets");
        for (String t : rawTargets) {
            String owner = AndroidMixinTargets.normalizeOwner(t);
            if (!owner.isEmpty()) {
                owners.add(owner);
            }
        }
        Object rawValue = annotationValue(mixin, "value");
        List<Object> types = new ArrayList<Object>();
        if (rawValue instanceof Type) {
            types.add(rawValue);
        } else if (rawValue instanceof List) {
            types.addAll((List<?>) rawValue);
        }
        for (Object item : types) {
            if (item instanceof Type && ((Type) item).getSort() == Type.OBJECT) {
                owners.add(((Type) item).getInternalName());
            }
        }
        if (owners.isEmpty()) {
            throw new PatchException(displayClass + ": @Mixin must declare 'targets' or a target class value");
        }
        return new ArrayList<String>(owners);
    }

    private static void checkUnsupportedMethodAnnotation(String cls, String method, String desc) throws PatchException {
        if (OVERWRITE.equals(desc)) {
            throw new PatchException(cls + "." + method + ": @Overwrite requires the native ART overwrite backend "
                    + "(not implemented in this MVP)");
        }
        if (SHADOW.equals(desc)) {
            throw new PatchException(cls + "." + method + ": @Shadow methods are not supported by the fixed-hook "
                    + "event backend yet (requires native ART/reflection bridge)");
        }
        if ("Lorg/spongepowered/asm/mixin/gen/Accessor;".equals(desc)
                || "Lorg/spongepowered/asm/mixin/gen/Invoker;".equals(desc)) {
            throw new PatchException(cls + "." + method + ": @Accessor/@Invoker is not supported by the fixed-hook "
                    + "event backend yet (requires native ART/reflection bridge)");
        }
        if ("Lorg/spongepowered/asm/mixin/injection/Redirect;".equals(desc)
                || "Lorg/spongepowered/asm/mixin/injection/ModifyArg;".equals(desc)
                || "Lorg/spongepowered/asm/mixin/injection/ModifyArgs;".equals(desc)
                || "Lorg/spongepowered/asm/mixin/injection/ModifyVariable;".equals(desc)
                || "Lorg/spongepowered/asm/mixin/injection/ModifyConstant;".equals(desc)) {
            throw new PatchException(cls + "." + method + ": mid-method injector " + desc
                    + " cannot be translated to method-entry hooks; it requires offline DEX weaving / native ART hooks");
        }
    }

    private static String parsePhase(String cls, String method, AnnotationNode at) throws PatchException {
        Object rawValue = annotationValue(at, "value");
        if (!(rawValue instanceof String) || ((String) rawValue).trim().isEmpty()) {
            throw new PatchException(cls + "." + method + ": @At is missing 'value'");
        }
        String value = ((String) rawValue).trim();
        String phase;
        if ("HEAD".equals(value)) {
            phase = AndroidMixinTargets.PHASE_HEAD;
        } else if ("RETURN".equals(value)) {
            phase = AndroidMixinTargets.PHASE_RETURN;
        } else if ("TAIL".equals(value)) {
            phase = AndroidMixinTargets.PHASE_TAIL;
        } else {
            throw new PatchException(cls + "." + method + ": @At(\"" + value + "\") is mid-method/other injection; "
                    + "the fixed-hook event backend only supports HEAD, RETURN and TAIL");
        }
        for (String key : new String[]{"target", "ordinal", "slice", "by"}) {
            Object v = annotationValue(at, key);
            if (v != null) {
                throw new PatchException(cls + "." + method + ": @At(" + value + ") option '" + key
                        + "' is not supported by the fixed-hook event backend");
            }
        }
        Object shift = annotationValue(at, "shift");
        if (shift != null) {
            String name = enumName(shift);
            if (!"BEFORE".equals(name)) {
                throw new PatchException(cls + "." + method + ": @At(" + value + ") shift=" + name
                        + " is not supported by the fixed-hook event backend");
            }
        }
        return phase;
    }

    private static String enumName(Object enumValue) {
        if (enumValue instanceof String[]) {
            String[] parts = (String[]) enumValue;
            return parts.length > 1 ? parts[1] : "";
        }
        return String.valueOf(enumValue);
    }

    private static String[] resolveSelector(String cls, String method, String targetOwner, String raw)
            throws PatchException {
        String selector = raw == null ? "" : raw.trim();
        if (selector.isEmpty()) {
            throw new PatchException(cls + "." + method + ": empty method selector");
        }
        int open = selector.indexOf('(');
        if (open >= 0) {
            String name = selector.substring(0, open).trim();
            String desc = selector.substring(open).trim();
            try {
                MethodDescriptor.validate(desc);
            } catch (IllegalArgumentException e) {
                throw new PatchException(cls + "." + method + ": invalid @Inject method selector '" + selector + "': " + e.getMessage());
            }
            if (name.isEmpty()) {
                throw new PatchException(cls + "." + method + ": invalid @Inject method selector '" + selector + "'");
            }
            return new String[]{name, desc};
        }
        AndroidMixinTargets.Target match = null;
        for (AndroidMixinTargets.Target target : AndroidMixinTargets.all()) {
            if (target.owner.equals(targetOwner) && target.name.equals(selector)) {
                if (match != null) {
                    throw new PatchException(cls + "." + method + ": selector '" + selector
                            + "' is ambiguous; include the full descriptor");
                }
                match = target;
            }
        }
        if (match == null) {
            throw new PatchException(cls + "." + method + ": no fixed Android hook mapping for "
                    + targetOwner.replace('/', '.') + "." + selector
                    + "; the native ART hook backend is not implemented yet (write the full method descriptor "
                    + "for a mapped hook or wait for the ART backend)");
        }
        return new String[]{match.name, match.desc};
    }

    private static int validateHandlerSignature(String cls, MethodNode method, AndroidMixinTargets.Target target)
            throws PatchException {
        if (!"V".equals(MethodDescriptor.returnType(method.desc))) {
            throw new PatchException(cls + "." + method.name + ": @Inject handler must return void (desc " + method.desc + ")");
        }
        List<String> params;
        try {
            params = MethodDescriptor.parameterTypes(method.desc);
        } catch (IllegalArgumentException e) {
            throw new PatchException(cls + "." + method.name + ": invalid handler descriptor " + method.desc);
        }
        int captured = params.size();
        if (!params.isEmpty()) {
            String last = params.get(params.size() - 1);
            if (CALLBACK_INFO_ORIG.equals(last)) {
                captured--;
            } else if (CALLBACK_INFO_RETURNABLE_ORIG.equals(last)) {
                throw new PatchException(cls + "." + method.name + ": CallbackInfoReturnable/setReturnValue requires "
                        + "the native ART hook backend (the fixed-hook event backend is read-only)");
            } else if (last.startsWith("Lorg/spongepowered/asm/mixin/injection/callback/")) {
                throw new PatchException(cls + "." + method.name + ": unsupported callback type " + last);
            }
        }
        List<String> targetParams = MethodDescriptor.parameterTypes(target.desc);
        if (captured > targetParams.size()) {
            throw new PatchException(cls + "." + method.name + ": handler captures " + captured
                    + " args but target " + target.display() + " has " + targetParams.size());
        }
        for (int i = 0; i < captured; i++) {
            if (!targetParams.get(i).equals(params.get(i))) {
                throw new PatchException(cls + "." + method.name + ": handler parameter " + i + " is " + params.get(i)
                        + " but target expects " + targetParams.get(i)
                        + " (capture a prefix of target args followed by CallbackInfo)");
            }
        }
        return captured;
    }

    private static boolean handlerHasCallback(String desc) {
        List<String> params = MethodDescriptor.parameterTypes(desc);
        return !params.isEmpty() && CALLBACK_INFO_ORIG.equals(params.get(params.size() - 1));
    }

    private static String remapCallbackDescriptor(String desc) {
        return desc.replace(CALLBACK_INFO_ORIG, CALLBACK_INFO_MOBILE)
                .replace(CALLBACK_INFO_RETURNABLE_ORIG, CALLBACK_INFO_RETURNABLE_MOBILE);
    }

    private static AnnotationNode findAnnotation(List<AnnotationNode> visible, List<AnnotationNode> invisible,
                                                 String desc) {
        if (visible != null) {
            for (AnnotationNode a : visible) {
                if (desc.equals(a.desc)) {
                    return a;
                }
            }
        }
        if (invisible != null) {
            for (AnnotationNode a : invisible) {
                if (desc.equals(a.desc)) {
                    return a;
                }
            }
        }
        return null;
    }

    private static boolean hasAnnotation(List<AnnotationNode> visible, List<AnnotationNode> invisible, String desc) {
        return findAnnotation(visible, invisible, desc) != null;
    }

    private static List<AnnotationNode> allAnnotations(MethodNode method) {
        List<AnnotationNode> out = new ArrayList<AnnotationNode>();
        if (method.visibleAnnotations != null) {
            out.addAll(method.visibleAnnotations);
        }
        if (method.invisibleAnnotations != null) {
            out.addAll(method.invisibleAnnotations);
        }
        return out;
    }

    private static Object annotationValue(AnnotationNode ann, String key) {
        if (ann == null || ann.values == null) {
            return null;
        }
        for (int i = 0; i + 1 < ann.values.size(); i += 2) {
            if (key.equals(ann.values.get(i))) {
                return ann.values.get(i + 1);
            }
        }
        return null;
    }

    private static List<AnnotationNode> annotationNodes(Object raw) {
        List<AnnotationNode> out = new ArrayList<AnnotationNode>();
        if (raw instanceof AnnotationNode) {
            out.add((AnnotationNode) raw);
        } else if (raw instanceof List) {
            for (Object item : (List<?>) raw) {
                if (item instanceof AnnotationNode) {
                    out.add((AnnotationNode) item);
                }
            }
        }
        return out;
    }

    private static void collectStrings(Object raw, Collection<String> out, String context) throws PatchException {
        if (raw == null) {
            return;
        }
        if (raw instanceof String) {
            String s = ((String) raw).trim();
            if (!s.isEmpty()) {
                out.add(s);
            }
            return;
        }
        if (raw instanceof List) {
            for (Object item : (List<?>) raw) {
                if (!(item instanceof String)) {
                    throw new PatchException(context + " must contain only strings");
                }
                String s = ((String) item).trim();
                if (!s.isEmpty()) {
                    out.add(s);
                }
            }
            return;
        }
        throw new PatchException(context + " must be a string or array of strings");
    }

    private static void clearAnnotations(ClassNode cn) {
        cn.visibleAnnotations = null;
        cn.invisibleAnnotations = null;
        cn.visibleTypeAnnotations = null;
        cn.invisibleTypeAnnotations = null;
        if (cn.fields != null) {
            for (FieldNode field : cn.fields) {
                field.visibleAnnotations = null;
                field.invisibleAnnotations = null;
                field.visibleTypeAnnotations = null;
                field.invisibleTypeAnnotations = null;
            }
        }
        if (cn.methods != null) {
            for (MethodNode method : cn.methods) {
                method.visibleAnnotations = null;
                method.invisibleAnnotations = null;
                method.visibleTypeAnnotations = null;
                method.invisibleTypeAnnotations = null;
                method.visibleParameterAnnotations = null;
                method.invisibleParameterAnnotations = null;
                method.visibleAnnotableParameterCount = 0;
                method.invisibleAnnotableParameterCount = 0;
                method.annotationDefault = null;
            }
        }
    }
}

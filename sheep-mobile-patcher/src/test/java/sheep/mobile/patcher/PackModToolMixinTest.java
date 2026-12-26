package sheep.mobile.patcher;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import sheep.loader.json.Json;
import sheep.loader.mixin.AndroidMixinSpec;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class PackModToolMixinTest {
    @TempDir
    Path tmp;

    private static final String MIXIN_CLASS = "sheep/example/mixin/TestMixin";
    private static final String CLASS_FILE = MIXIN_CLASS + ".class";
    private static final String CONFIG_FILE = "test.mixins.json";

    @Test
    void translatesInjectReturnIntoAndroidDexModWithHooksManifest() throws Exception {
        Path in = tmp.resolve("mixin-mod.jar");
        writeJar(in, true, simpleMixinClass(MIXIN_CLASS, "aoc.kingdoms.lukasz.jakowski.AA_Game",
                "create()V", "RETURN", null, false, null));
        Path out = tmp.resolve("mixin-mod-android.jar");

        String message = PackModTool.convert(in.toFile(), out.toFile());
        assertTrue(message.contains("translated 1 Mixin class"), message);
        assertTrue(message.contains("1 Android hook"), message);

        Map<String, byte[]> entries = readZip(out);
        assertTrue(entries.containsKey("classes.dex"), "DEX output expected");
        assertTrue(entries.containsKey("sheep-hooks.json"), "translated hook manifest expected");
        assertFalse(entries.containsKey(CONFIG_FILE), "raw mixin config should not be shipped");
        for (String name : entries.keySet()) {
            assertFalse(name.endsWith(".class"), "JVM class leaked into DEX mod: " + name);
        }

        Map<String, Object> mod = Json.parseObject(new String(entries.get("mod.json"), StandardCharsets.UTF_8));
        assertFalse(mod.containsKey("mixins"));
        assertEquals(java.util.Collections.singletonList("sheep-hooks.json"), mod.get("androidMixins"));
        List<Object> game = Json.asArray(mod.get("game"));
        assertNotNull(game);
        assertTrue(game.contains("aoh3-win32-*"), game.toString());
        assertTrue(game.contains("aoh3-android-*"), game.toString());

        List<AndroidMixinSpec.Hook> hooks = AndroidMixinSpec.parse(entries.get("sheep-hooks.json"));
        assertEquals(1, hooks.size());
        AndroidMixinSpec.Hook hook = hooks.get(0);
        assertEquals("aoc/kingdoms/lukasz/jakowski/AA_Game", hook.owner);
        assertEquals("create", hook.name);
        assertEquals("()V", hook.desc);
        assertEquals("RETURN", hook.phase);
        assertEquals("event", hook.backend);
        assertEquals(MIXIN_CLASS, hook.handlerOwner);
        assertEquals("onAfter", hook.handlerName);
        assertEquals("(Lsheep/mobile/mixin/CallbackInfo;)V", hook.handlerDesc);
        assertTrue(hook.callbackInfo);
        assertEquals(0, hook.capturedArgs);

        String dexText = new String(entries.get("classes.dex"), StandardCharsets.ISO_8859_1);
        assertTrue(dexText.contains("sheep/mobile/mixin/CallbackInfo"), "CallbackInfo should be remapped in DEX");
        assertFalse(dexText.contains("org/spongepowered/asm/mixin/injection"), "Sponge mixin refs should be stripped");
    }

    @Test
    void translatesHeadWithCapturedPrimitiveArgAndTail() throws Exception {
        Path in = tmp.resolve("mixin-args.jar");
        writeJar(in, true, simpleMixinClass(MIXIN_CLASS, "aoc.kingdoms.lukasz.jakowski.Game_Calendar",
                "nextDays(I)V", "HEAD", "I", true, null));
        Path out = tmp.resolve("mixin-args-android.jar");
        PackModTool.convert(in.toFile(), out.toFile());
        Map<String, byte[]> entries = readZip(out);
        List<AndroidMixinSpec.Hook> hooks = AndroidMixinSpec.parse(entries.get("sheep-hooks.json"));
        assertEquals(1, hooks.size());
        AndroidMixinSpec.Hook hook = hooks.get(0);
        assertEquals("HEAD", hook.phase);
        assertEquals(1, hook.capturedArgs);
        assertTrue(hook.callbackInfo);
        assertEquals("(ILsheep/mobile/mixin/CallbackInfo;)V", hook.handlerDesc);
    }

    @Test
    void rejectsMidMethodInjectionWithActionableError() throws Exception {
        Path in = tmp.resolve("bad-invoke.jar");
        writeJar(in, true, simpleMixinClass(MIXIN_CLASS, "aoc.kingdoms.lukasz.jakowski.AA_Game",
                "create()V", "INVOKE", null, false, null));
        PatchException e = assertThrows(PatchException.class,
                () -> PackModTool.convert(in.toFile(), tmp.resolve("out.jar").toFile()));
        assertTrue(e.getMessage().contains("mid-method") || e.getMessage().contains("HEAD"), e.getMessage());
    }

    @Test
    void rejectsRedirectAndUnmappedTarget() throws Exception {
        Path redirect = tmp.resolve("redirect.jar");
        writeJar(redirect, true, simpleMixinClass(MIXIN_CLASS, "aoc.kingdoms.lukasz.jakowski.AA_Game",
                "create()V", "HEAD", null, false, "Lorg/spongepowered/asm/mixin/injection/Redirect;"));
        PatchException e = assertThrows(PatchException.class,
                () -> PackModTool.convert(redirect.toFile(), tmp.resolve("redirect-out.jar").toFile()));
        assertTrue(e.getMessage().contains("@Redirect") || e.getMessage().contains("mid-method"), e.getMessage());

        Path unmapped = tmp.resolve("unmapped.jar");
        writeJar(unmapped, true, simpleMixinClass(MIXIN_CLASS, "aoc.kingdoms.lukasz.jakowski.AA_Game",
                "unknownMethod()V", "HEAD", null, false, null));
        PatchException e2 = assertThrows(PatchException.class,
                () -> PackModTool.convert(unmapped.toFile(), tmp.resolve("unmapped-out.jar").toFile()));
        assertTrue(e2.getMessage().contains("no fixed Android hook mapping"), e2.getMessage());
    }

    @Test
    void plainNonMixinCodeModStillConverts() throws Exception {
        Path in = tmp.resolve("plain.jar");
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(in.toFile()))) {
            put(zos, "mod.json", "{\"schema\":2,\"id\":\"plain.mod\",\"name\":\"Plain\",\"version\":\"1.0.0\",\"loaderApi\":\"*\",\"game\":[\"aoh3-android-*\"],\"entrypoints\":{\"main\":\"sheep.example.Plain\"}}");
            put(zos, "sheep/example/Plain.class", plainClass("sheep/example/Plain"));
        }
        Path out = tmp.resolve("plain-android.jar");
        String message = PackModTool.convert(in.toFile(), out.toFile());
        assertFalse(message.contains("Mixin"), message);
        Map<String, byte[]> entries = readZip(out);
        assertTrue(entries.containsKey("classes.dex"));
        assertFalse(entries.containsKey("sheep-hooks.json"));
        Map<String, Object> mod = Json.parseObject(new String(entries.get("mod.json"), StandardCharsets.UTF_8));
        assertEquals("plain.mod", mod.get("id"));
        assertFalse(mod.containsKey("androidMixins"));
    }

    // ------------------------------------------------------------------
    // Synthetic JVM class / jar builders
    // ------------------------------------------------------------------

    private static void writeJar(Path jar, boolean withMixinConfig, byte[] mixinClass) throws IOException {
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(jar.toFile()))) {
            put(zos, "mod.json", "{\"schema\":2,\"id\":\"test.mixin\",\"name\":\"Test Mixin\",\"version\":\"1.0.0\",\"loaderApi\":\"^0.9.0\",\"game\":[\"aoh3-win32-*\"],\"mixins\":[\"" + CONFIG_FILE + "\"]}");
            if (withMixinConfig) {
                put(zos, CONFIG_FILE, "{\"package\":\"sheep.example.mixin\",\"mixins\":[\"TestMixin\"]}");
            }
            put(zos, CLASS_FILE, mixinClass);
        }
    }

    private static byte[] simpleMixinClass(String internalName, String targetClass, String selector, String atValue,
                                           String extraArgDesc, boolean callCancel, String extraMethodAnnotation)
            throws IOException {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, internalName, null,
                "java/lang/Object", null);
        AnnotationVisitor mixin = cw.visitAnnotation("Lorg/spongepowered/asm/mixin/Mixin;", false);
        AnnotationVisitor targets = mixin.visitArray("targets");
        targets.visit(null, targetClass);
        targets.visitEnd();
        mixin.visitEnd();

        MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitCode();
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(0, 0);
        init.visitEnd();

        String handlerDesc = extraArgDesc == null
                ? "(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V"
                : "(" + extraArgDesc + "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V";
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PRIVATE, "onAfter", handlerDesc, null, null);
        AnnotationVisitor inject = mv.visitAnnotation("Lorg/spongepowered/asm/mixin/injection/Inject;", true);
        AnnotationVisitor methods = inject.visitArray("method");
        methods.visit(null, selector);
        methods.visitEnd();
        AnnotationVisitor atArray = inject.visitArray("at");
        AnnotationVisitor at = atArray.visitAnnotation(null, "Lorg/spongepowered/asm/mixin/injection/At;");
        at.visit("value", atValue);
        at.visitEnd();
        atArray.visitEnd();
        inject.visitEnd();
        if (extraMethodAnnotation != null) {
            mv.visitAnnotation(extraMethodAnnotation, true).visitEnd();
        }

        mv.visitCode();
        if (callCancel) {
            mv.visitVarInsn(Opcodes.ALOAD, 2);
            mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL,
                    "org/spongepowered/asm/mixin/injection/callback/CallbackInfo", "cancel", "()V", false);
        } else {
            int callbackSlot = extraArgDesc == null ? 1 : 2;
            mv.visitVarInsn(Opcodes.ALOAD, callbackSlot);
            mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL,
                    "org/spongepowered/asm/mixin/injection/callback/CallbackInfo", "isCancelled", "()Z", false);
            mv.visitInsn(Opcodes.POP);
        }
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] plainClass(String internalName) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitCode();
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(0, 0);
        init.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static void put(ZipOutputStream zos, String name, String text) throws IOException {
        put(zos, name, text.getBytes(StandardCharsets.UTF_8));
    }

    private static void put(ZipOutputStream zos, String name, byte[] data) throws IOException {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(data);
        zos.closeEntry();
    }

    private static Map<String, byte[]> readZip(Path file) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<String, byte[]>();
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(file.toFile())) {
            java.util.Enumeration<? extends ZipEntry> en = zip.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (e.isDirectory()) {
                    continue;
                }
                try (InputStream in = zip.getInputStream(e)) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        out.write(buf, 0, n);
                    }
                    entries.put(e.getName(), out.toByteArray());
                }
            }
        }
        return entries;
    }
}

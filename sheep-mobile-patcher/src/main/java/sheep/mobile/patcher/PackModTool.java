package sheep.mobile.patcher;

import com.android.tools.r8.CompilationMode;
import com.android.tools.r8.D8;
import com.android.tools.r8.D8Command;
import com.android.tools.r8.OutputMode;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Converts a JVM code-mod JAR (mod.json + .class) into an Android DEX mod JAR
 * (mod.json + classes.dex). When mod.json declares raw Mixin configs, the JAR
 * is first translated by {@link MixinTranslator} into plain handler classes
 * plus sheep-hooks.json and marked with androidMixins.
 */
public final class PackModTool {
    private PackModTool() {
    }

    public static String convert(File inputJar, File outputJar) throws PatchException {
        if (!inputJar.isFile()) {
            throw new PatchException("input mod jar not found: " + inputJar);
        }
        Path tmp = null;
        try {
            tmp = Files.createTempDirectory("sheep-pack-mod-");
            byte[] modJson = null;
            boolean existingDex = false;
            Map<String, byte[]> classes = new LinkedHashMap<String, byte[]>();
            Map<String, byte[]> resources = new LinkedHashMap<String, byte[]>();
            try (ZipFile zip = new ZipFile(inputJar)) {
                Enumeration<? extends ZipEntry> en = zip.entries();
                while (en.hasMoreElements()) {
                    ZipEntry e = en.nextElement();
                    if (e.isDirectory()) {
                        continue;
                    }
                    String name = e.getName();
                    if (name.equals("mod.json")) {
                        modJson = readAll(zip.getInputStream(e));
                        continue;
                    }
                    if (name.startsWith("classes") && name.endsWith(".dex")) {
                        existingDex = true;
                    }
                    if (name.endsWith(".class")) {
                        classes.put(name, readAll(zip.getInputStream(e)));
                        continue;
                    }
                    if (name.startsWith("META-INF/") && (name.endsWith(".SF") || name.endsWith(".RSA")
                            || name.endsWith(".DSA") || name.equals("META-INF/MANIFEST.MF"))) {
                        continue;
                    }
                    resources.put(name, readAll(zip.getInputStream(e)));
                }
            }
            if (modJson == null) {
                throw new PatchException("not a sheep mod jar: mod.json is missing");
            }
            if (existingDex) {
                throw new PatchException("jar already contains classes*.dex; it is already a DEX mod");
            }
            if (classes.isEmpty()) {
                throw new PatchException("jar has no .class files (data-only jars do not need pack-mod)");
            }

            int classesBefore = classes.size();
            MixinTranslator.Result translated = MixinTranslator.translate(modJson, classes, resources);
            int hookCount = 0;
            int mixinClassCount = 0;
            if (translated != null) {
                modJson = translated.modJson;
                classes = translated.classes;
                resources = translated.resources;
                hookCount = translated.hookCount;
                mixinClassCount = translated.mixinClassCount;
            }

            // D8 only needs the (possibly rewritten) class files; keep resources out of the input jar.
            Path d8Input = tmp.resolve("d8-input.jar");
            try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(d8Input.toFile()))) {
                for (Map.Entry<String, byte[]> c : classes.entrySet()) {
                    put(zos, c.getKey(), c.getValue());
                }
            }
            File dexDir = tmp.resolve("dex").toFile();
            if (!dexDir.mkdirs()) {
                throw new PatchException("unable to create temp dex dir");
            }
            try {
                D8Command.Builder b = D8Command.builder();
                b.addProgramFiles(d8Input);
                b.setOutput(tmp.resolve("dex"), OutputMode.DexIndexed);
                b.setMinApiLevel(26);
                b.setMode(CompilationMode.RELEASE);
                D8.run(b.build());
            } catch (Throwable t) {
                throw new PatchException("D8 failed to convert " + inputJar.getName() + ": " + t.getMessage(), t);
            }
            List<File> dexFiles = new ArrayList<File>();
            for (int i = 1; i <= 20; i++) {
                String n = i == 1 ? "classes.dex" : "classes" + i + ".dex";
                File f = new File(dexDir, n);
                if (f.isFile()) {
                    dexFiles.add(f);
                } else if (i > 1) {
                    break;
                }
            }
            if (dexFiles.isEmpty()) {
                throw new PatchException("D8 produced no classes.dex");
            }
            File out = outputJar != null ? outputJar
                    : new File(inputJar.getParentFile(), inputJar.getName().replaceFirst("\\.jar$", "") + "-android.jar");
            File parent = out.getAbsoluteFile().getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                throw new PatchException("unable to create output directory " + parent);
            }
            try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(out))) {
                put(zos, "mod.json", modJson);
                for (File f : dexFiles) {
                    put(zos, f.getName(), readFile(f));
                }
                for (Map.Entry<String, byte[]> r : resources.entrySet()) {
                    put(zos, r.getKey(), r.getValue());
                }
            }
            StringBuilder msg = new StringBuilder();
            msg.append("Converted ").append(inputJar.getName()).append(" -> ").append(out.getPath())
                    .append(" (").append(dexFiles.size()).append(" dex, ").append(classesBefore).append(" classes, ")
                    .append(out.length()).append(" bytes");
            if (translated != null) {
                msg.append(", translated ").append(mixinClassCount).append(" Mixin class(es) -> ")
                        .append(hookCount).append(" Android hook(s)");
            }
            msg.append(')');
            return msg.toString();
        } catch (PatchException e) {
            throw e;
        } catch (Throwable t) {
            throw new PatchException("pack-mod failed: " + t.getClass().getSimpleName() + ": " + t.getMessage(), t);
        } finally {
            if (tmp != null) {
                deleteTree(tmp);
            }
        }
    }

    private static void put(ZipOutputStream zos, String name, byte[] data) throws IOException {
        ZipEntry e = new ZipEntry(name);
        zos.putNextEntry(e);
        zos.write(data);
        zos.closeEntry();
    }

    private static byte[] readFile(File f) throws IOException {
        return Files.readAllBytes(f.toPath());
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

    private static void deleteTree(Path root) {
        try {
            Files.walk(root).sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }
}

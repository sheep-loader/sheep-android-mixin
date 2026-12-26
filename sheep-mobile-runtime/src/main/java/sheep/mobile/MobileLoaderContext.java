package sheep.mobile;

import sheep.loader.api.LoaderContext;
import sheep.loader.api.LoaderInfo;
import sheep.loader.api.ModInfo;
import sheep.loader.api.SheepLogger;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Per-mod context handed to DEX mod initializers. */
public final class MobileLoaderContext implements LoaderContext, SheepLogger {
    private final SheepMobileRuntime runtime;
    private final ModInfo modInfo;
    private final Path configDir;

    MobileLoaderContext(SheepMobileRuntime runtime, ModInfo modInfo) {
        this.runtime = runtime;
        this.modInfo = modInfo;
        Path dir = runtime.sheepHome().resolve(".sheep").resolve("config").resolve(modInfo.id());
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            runtime.log().warn("Unable to create config dir for " + modInfo.id() + ": " + e.getMessage());
        }
        this.configDir = dir;
    }

    @Override
    public ModInfo mod() {
        return modInfo;
    }

    @Override
    public SheepLogger logger() {
        return this;
    }

    @Override
    public Path configDir() {
        return configDir;
    }

    @Override
    public boolean isMainThread() {
        return runtime.isMainThread();
    }

    @Override
    public byte[] readResource(String relativePath) throws IOException {
        if (relativePath == null) {
            throw new IllegalArgumentException("resource path is required");
        }
        String normalized = relativePath.replace('\\', '/');
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        if (normalized.isEmpty()) {
            return null;
        }
        for (String part : normalized.split("/")) {
            if ("..".equals(part) || ".".equals(part) || part.isEmpty()) {
                throw new IllegalArgumentException("invalid resource path: " + relativePath);
            }
        }
        Path source = modInfo.source();
        if (source == null) {
            return null;
        }
        if (modInfo.archive()) {
            if (!Files.isRegularFile(source)) {
                return null;
            }
            try (ZipFile zip = new ZipFile(source.toFile())) {
                ZipEntry entry = zip.getEntry(normalized);
                if (entry == null || entry.isDirectory()) {
                    return null;
                }
                try (InputStream in = zip.getInputStream(entry)) {
                    return readAll(in);
                }
            }
        }
        if (!Files.isDirectory(source)) {
            return null;
        }
        Path root = source.toAbsolutePath().normalize();
        Path file = root.resolve(normalized).normalize();
        if (!file.startsWith(root) || !Files.isRegularFile(file)) {
            return null;
        }
        return Files.readAllBytes(file);
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    @Override
    public LoaderInfo loader() {
        return runtime.loaderInfo();
    }

    @Override
    public boolean reloadData() {
        return runtime.reloadOverlays();
    }

    @Override
    public void runOnMainThread(Runnable task) {
        runtime.runOnMainThread(task);
    }

    @Override
    public boolean isModLoaded(String id) {
        return runtime.modInfo(id) != null;
    }

    @Override
    public ModInfo modInfo(String id) {
        return runtime.modInfo(id);
    }

    @Override
    public List<ModInfo> loadedMods() {
        return runtime.loadedMods();
    }

    private String prefix() {
        return "[mod:" + modInfo.id() + "] ";
    }

    @Override
    public void info(String message) {
        runtime.log().info(prefix() + message);
    }

    @Override
    public void warn(String message) {
        runtime.log().warn(prefix() + message);
    }

    @Override
    public void error(String message) {
        runtime.log().error(prefix() + message);
    }

    @Override
    public void error(String message, Throwable cause) {
        runtime.log().error(prefix() + message, cause);
    }
}

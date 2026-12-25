package sheep.mobile;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Properties;
import java.util.Set;

/** Optional {@code sheep-mod/sheep-mobile.properties}: safeMode=true / disabledMods=id1,id2. */
public final class MobileModConfig {
    public final boolean safeMode;
    public final Set<String> disabledMods;

    private MobileModConfig(boolean safeMode, Set<String> disabledMods) {
        this.safeMode = safeMode;
        this.disabledMods = disabledMods;
    }

    public static MobileModConfig defaults() {
        return new MobileModConfig(false, new LinkedHashSet<String>());
    }

    public static MobileModConfig load(File modDir) {
        File file = new File(modDir, "sheep-mobile.properties");
        if (!file.isFile()) {
            return defaults();
        }
        Properties p = new Properties();
        try (InputStreamReader in = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            p.load(in);
        } catch (Throwable t) {
            return defaults();
        }
        boolean safe = "true".equalsIgnoreCase(p.getProperty("safeMode", "false").trim())
                || "1".equals(p.getProperty("safeMode", "").trim());
        Set<String> disabled = new LinkedHashSet<String>();
        String raw = p.getProperty("disabledMods", "");
        for (String part : raw.split(",")) {
            String id = part.trim();
            if (!id.isEmpty()) {
                disabled.add(id);
            }
        }
        return new MobileModConfig(safe, disabled);
    }
}

package sheep.mobile.patcher;

import java.io.File;

/** Options for {@link ApkPatcher#patch}. */
public final class PatchOptions {
    public File output;
    public File keystore;
    public String storePass;
    public String keyAlias;
    public String modDir = "/storage/emulated/0/sheep-mod";
    public boolean dryRun;
    public boolean quiet;
}

package sheep.mobile;

import java.io.File;
import java.util.List;

/** Platform services needed by the mobile runtime; AndroidPlatform is the on-device implementation. */
public interface MobilePlatform {
    File modDir();

    boolean hasStoragePermission(Object activity);

    void requestStoragePermission(Object activity);

    void toast(Object activity, String message);

    void logcat(String level, String message);

    /** Loads the given DEX byte arrays and returns a class loader whose parent is {@code parent}. */
    ClassLoader loadDex(String modId, List<byte[]> dexFiles, ClassLoader parent) throws Exception;
}

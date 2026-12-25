package sheep.mobile;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import dalvik.system.InMemoryDexClassLoader;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.List;

/** Android implementation of {@link MobilePlatform} (API 26+). */
public final class AndroidPlatform implements MobilePlatform {
    public static final String TAG = "SheepMobile";
    private static final int REQUEST_STORAGE = 0x5348;

    @Override
    public File modDir() {
        File root = Environment.getExternalStorageDirectory();
        return new File(root, "sheep-mod");
    }

    private static Context context(Object activity) {
        if (activity instanceof Context) {
            return (Context) activity;
        }
        return null;
    }

    @Override
    public boolean hasStoragePermission(Object activity) {
        try {
            int sdk = Build.VERSION.SDK_INT;
            if (sdk >= 30) {
                return Environment.isExternalStorageManager();
            }
            if (sdk >= 23) {
                Context ctx = context(activity);
                if (ctx == null) {
                    return false;
                }
                return ctx.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
                        && ctx.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public void requestStoragePermission(Object activity) {
        try {
            Context ctx = context(activity);
            if (ctx == null) {
                return;
            }
            int sdk = Build.VERSION.SDK_INT;
            if (sdk >= 30) {
                Intent intent;
                try {
                    intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:" + ctx.getPackageName()));
                } catch (Throwable t) {
                    intent = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
                }
                if (!(ctx instanceof Activity)) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                }
                ctx.startActivity(intent);
                toast(ctx, "请在“所有文件访问权限”中允许《历史时代3》访问文件，然后返回游戏");
            } else if (sdk >= 23) {
                if (ctx instanceof Activity) {
                    ((Activity) ctx).requestPermissions(new String[]{
                            android.Manifest.permission.READ_EXTERNAL_STORAGE,
                            android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQUEST_STORAGE);
                }
                toast(ctx, "请允许存储权限；授权后请重新启动游戏以加载 Mod");
            }
        } catch (Throwable t) {
            Log.w(TAG, "Unable to open storage permission screen", t);
            toast(activity, "无法打开存储权限设置，请手动在系统设置中为本游戏开启“所有文件访问权限”");
        }
    }

    @Override
    public void toast(Object activity, final String message) {
        final Context ctx = context(activity);
        if (ctx == null) {
            return;
        }
        try {
            final Context app = ctx.getApplicationContext();
            new Handler(Looper.getMainLooper()).post(new Runnable() {
                @Override public void run() {
                    try {
                        Toast.makeText(app, message, Toast.LENGTH_LONG).show();
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void logcat(String level, String message) {
        try {
            if ("ERROR".equals(level)) {
                Log.e(TAG, message);
            } else if ("WARN".equals(level)) {
                Log.w(TAG, message);
            } else {
                Log.i(TAG, message);
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public ClassLoader loadDex(String modId, List<byte[]> dexFiles, ClassLoader parent) throws Exception {
        ClassLoader chain = parent;
        for (byte[] dex : dexFiles) {
            InMemoryDexClassLoader loader = new InMemoryDexClassLoader(ByteBuffer.wrap(dex), chain);
            chain = loader;
        }
        return chain;
    }
}

package sheep.mobile;

import com.badlogic.gdx.Files;
import com.badlogic.gdx.files.FileHandle;

import java.io.File;

/** Minimal JVM Files implementation rooted at a temp directory (assets for tests). */
final class FakeFiles implements Files {
    final File root;
    Files delegate;

    FakeFiles(File root) {
        this.root = root;
    }

    private FileHandle h(String path) {
        return new FileHandle(new File(root, path));
    }

    @Override public FileHandle getFileHandle(String path, FileType type) {
        return type == FileType.Absolute ? new FileHandle(new File(path)) : h(path);
    }
    @Override public FileHandle classpath(String path) { return h(path); }
    @Override public FileHandle internal(String path) { return h(path); }
    @Override public FileHandle external(String path) { return h(path); }
    @Override public FileHandle absolute(String path) { return new FileHandle(new File(path)); }
    @Override public FileHandle local(String path) { return h(path); }
    @Override public String getExternalStoragePath() { return root.getAbsolutePath(); }
    @Override public boolean isExternalStorageAvailable() { return true; }
    @Override public String getLocalStoragePath() { return root.getAbsolutePath(); }
    @Override public boolean isLocalStorageAvailable() { return true; }
}

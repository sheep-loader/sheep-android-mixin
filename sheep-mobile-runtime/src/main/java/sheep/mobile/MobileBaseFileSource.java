package sheep.mobile;

import com.badlogic.gdx.Files;
import com.badlogic.gdx.files.FileHandle;
import sheep.loader.fs.BaseFileSource;

import java.io.IOException;

/** Reads original game files from the APK assets through the unwrapped libGDX {@link Files}. */
final class MobileBaseFileSource implements BaseFileSource {
    private final Files delegate;

    MobileBaseFileSource(Files delegate) {
        this.delegate = delegate;
    }

    @Override
    public boolean exists(String rel) {
        try {
            return rel != null && delegate.internal(rel).exists();
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public byte[] readAllBytes(String rel) throws IOException {
        try {
            FileHandle h = delegate.internal(rel);
            return h.readBytes();
        } catch (Throwable t) {
            throw new IOException("unable to read asset " + rel + ": " + t.getMessage(), t);
        }
    }
}

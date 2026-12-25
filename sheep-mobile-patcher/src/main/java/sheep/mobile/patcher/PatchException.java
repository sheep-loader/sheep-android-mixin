package sheep.mobile.patcher;

/** User-facing failure with a clear, actionable explanation. */
public final class PatchException extends Exception {
    public PatchException(String message) {
        super(message);
    }

    public PatchException(String message, Throwable cause) {
        super(message, cause);
    }
}

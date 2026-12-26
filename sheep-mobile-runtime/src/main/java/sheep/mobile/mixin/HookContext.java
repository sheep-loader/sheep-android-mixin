package sheep.mobile.mixin;

/**
 * Context passed to translated Mixin handlers. The fixed-hook "event" backend
 * is read-only with respect to the original game method: argument changes are
 * visible to subsequent hooks in the same dispatch chain, but cannot alter
 * the method's real arguments; cancel()/setReturnValue() are recorded and
 * reported as unsupported by the runtime.
 */
public final class HookContext {
    private final String modId;
    private final String hookId;
    private final String owner;
    private final String method;
    private final String desc;
    private final String phase;
    private final Object target;
    private final Object[] args;
    private boolean cancelled;
    private boolean returnValueSet;
    private Object returnValue;

    HookContext(String modId, String hookId, String owner, String method, String desc, String phase,
                Object target, Object[] args) {
        this.modId = modId;
        this.hookId = hookId;
        this.owner = owner;
        this.method = method;
        this.desc = desc;
        this.phase = phase;
        this.target = target;
        this.args = args == null ? new Object[0] : args;
    }

    public String modId() {
        return modId;
    }

    public String hookId() {
        return hookId;
    }

    /** Internal owner name, e.g. {@code aoc/kingdoms/lukasz/jakowski/AA_Game}. */
    public String owner() {
        return owner;
    }

    public String method() {
        return method;
    }

    public String descriptor() {
        return desc;
    }

    /** HEAD, RETURN or TAIL (declared Mixin phase). */
    public String phase() {
        return phase;
    }

    public Object target() {
        return target;
    }

    public boolean hasTarget() {
        return target != null;
    }

    public Object[] args() {
        return args.clone();
    }

    public int argCount() {
        return args.length;
    }

    public Object arg(int index) {
        return index >= 0 && index < args.length ? args[index] : null;
    }

    public void setArg(int index, Object value) {
        if (index < 0 || index >= args.length) {
            throw new IndexOutOfBoundsException("argument index " + index + " (count " + args.length + ")");
        }
        args[index] = value;
    }

    public boolean canCancel() {
        return false;
    }

    public boolean canSetReturnValue() {
        return false;
    }

    public void cancel() {
        cancelled = true;
    }

    public boolean isCancelled() {
        return cancelled;
    }

    public void setReturnValue(Object value) {
        returnValue = value;
        returnValueSet = true;
    }

    public boolean hasReturnValue() {
        return returnValueSet;
    }

    public Object returnValue() {
        return returnValue;
    }
}

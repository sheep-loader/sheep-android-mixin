package sheep.mobile.mixin;

/** Runtime stand-in for SpongePowered Mixin's CallbackInfo in translated handlers. */
public class CallbackInfo {
    private final HookContext context;

    public CallbackInfo(HookContext context) {
        this.context = context;
    }

    protected HookContext context() {
        return context;
    }

    public void cancel() {
        context.cancel();
    }

    public boolean isCancelled() {
        return context.isCancelled();
    }

    public String getId() {
        return context.hookId();
    }
}

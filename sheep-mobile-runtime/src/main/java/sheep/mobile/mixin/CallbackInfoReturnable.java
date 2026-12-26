package sheep.mobile.mixin;

/** Runtime stand-in for Mixin's CallbackInfoReturnable (rejected by the current event backend, kept for API parity). */
public class CallbackInfoReturnable<R> extends CallbackInfo {
    public CallbackInfoReturnable(HookContext context) {
        super(context);
    }

    public void setReturnValue(R value) {
        context().setReturnValue(value);
    }

    @SuppressWarnings("unchecked")
    public R getReturnValue() {
        return (R) context().returnValue();
    }
}

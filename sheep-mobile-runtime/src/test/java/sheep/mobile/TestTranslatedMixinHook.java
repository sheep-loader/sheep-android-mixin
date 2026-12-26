package sheep.mobile;

import sheep.mobile.mixin.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

/** JVM stand-in for a translated Mixin handler class (loaded by the fake platform class loader). */
public final class TestTranslatedMixinHook {
    static final List<String> CALLS = new ArrayList<String>();

    public void onBeforeCreate(CallbackInfo ci) {
        CALLS.add("create:HEAD:" + ci.getId());
    }

    public void onAfterCreateHigh(CallbackInfo ci) {
        CALLS.add("create:RETURN:high");
    }

    public void onAfterCreateLow(CallbackInfo ci) {
        CALLS.add("create:RETURN:low");
    }

    public void onThrowing(CallbackInfo ci) {
        throw new IllegalStateException("handler boom");
    }

    public void onTurnHead(int days, CallbackInfo ci) {
        CALLS.add("turn:HEAD:" + days);
    }

    public void onTurnReturn(int days, CallbackInfo ci) {
        CALLS.add("turn:RETURN:" + days);
    }
}

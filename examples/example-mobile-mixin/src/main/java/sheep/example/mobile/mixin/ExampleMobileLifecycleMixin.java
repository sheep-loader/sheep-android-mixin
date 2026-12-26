package sheep.example.mobile.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sheep.api.SheepApi;

/**
 * Example raw Mixin mod for the Android translation pipeline.
 *
 * <p>This jar is not loadable on Android as-is. Translate it on PC first:</p>
 * <pre>
 *   java -jar sheep-mobile-patcher.jar pack-mod example-mobile-mixin.jar -o example-mobile-mixin-android.jar
 * </pre>
 *
 * <p>The translator maps this method-level {@code @Inject(RETURN)} on
 * {@code AA_Game.create()V} onto the fixed Android hook event backend and
 * emits {@code sheep-hooks.json} + DEX handler classes. The handler avoids
 * desktop-only classes such as {@code SheepRuntime}.</p>
 */
@Mixin(targets = "aoc.kingdoms.lukasz.jakowski.AA_Game")
public abstract class ExampleMobileLifecycleMixin {
    @Inject(method = "create()V", at = @At("RETURN"))
    private void sheep$afterCreate(CallbackInfo ci) {
        try {
            SheepApi.log().info("[example-mobile-mixin] translated @Inject(RETURN) ran after AA_Game.create()");
        } catch (Throwable ignored) {
        }
    }
}

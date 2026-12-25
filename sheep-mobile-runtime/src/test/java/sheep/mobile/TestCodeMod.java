package sheep.mobile;

import sheep.api.SheepApi;
import sheep.api.event.TurnStartEvent;
import sheep.loader.api.LoaderContext;
import sheep.loader.api.ModInitializer;

import java.util.ArrayList;
import java.util.List;

/** JVM stand-in for a DEX mod entrypoint; loaded by the fake platform class loader. */
public final class TestCodeMod implements ModInitializer {
    static final List<String> EVENTS = new ArrayList<String>();
    static volatile String loaderVersion;
    static volatile String modId;
    static volatile int modCount;

    @Override
    public void onLoad(LoaderContext context) {
        modId = context.mod().id();
        loaderVersion = context.loader().loaderVersion();
        modCount = context.loadedMods().size();
        context.logger().info("test code mod loaded");
        SheepApi.events().on(TurnStartEvent.class, new java.util.function.Consumer<TurnStartEvent>() {
            @Override public void accept(TurnStartEvent e) {
                EVENTS.add("turn:" + e.days());
            }
        });
    }
}

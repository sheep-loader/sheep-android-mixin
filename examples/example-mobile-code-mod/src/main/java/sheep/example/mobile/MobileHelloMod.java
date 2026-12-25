package sheep.example.mobile;

import sheep.api.SheepApi;
import sheep.api.event.NewGameStartedEvent;
import sheep.api.event.TurnStartEvent;
import sheep.loader.api.LoaderContext;
import sheep.loader.api.ModInitializer;

/**
 * Example Android DEX code mod. The source compiles against the same sheep-api
 * as desktop mods; convert the JVM jar with {@code sheep-cli mobile pack-mod}.
 * Note: on Android the API is built into the runtime (no "sheep.api" dependency).
 */
public final class MobileHelloMod implements ModInitializer {
    private int turns;

    @Override
    public void onLoad(final LoaderContext loader) {
        loader.logger().info("MobileHelloMod loaded (sheep-api " + SheepApi.API_VERSION + ", loader " + loader.loader().loaderVersion() + ")");
        SheepApi.events().on(NewGameStartedEvent.class, new java.util.function.Consumer<NewGameStartedEvent>() {
            @Override public void accept(NewGameStartedEvent e) {
                loader.logger().info("New game started: scenario='" + e.scenarioTag() + "' playerCiv=" + e.playerCivId());
            }
        });
        SheepApi.events().on(TurnStartEvent.class, new java.util.function.Consumer<TurnStartEvent>() {
            @Override public void accept(TurnStartEvent e) {
                turns++;
                if (turns <= 5 || turns % 50 == 0) {
                    loader.logger().info("Turn " + e.turn() + " started (days=" + e.days() + ", " + e.year() + "-" + e.month() + "-" + e.day() + ")");
                }
            }
        });
    }
}

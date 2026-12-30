[中文](SCRIPTING.md) | [English](SCRIPTING.en.md)

# Sheep Script Mods (JavaScript, 0.9.0)

If you do not want to write Java, you can still make code mods: a script mod is an ordinary data mod (folder or `.jar`) that declares one or more JS files in `mod.json` under `scripts`, runs through the Nashorn engine in the game's bundled JRE 8, and requires no compilation.

> Security model: by default, scripts are trusted code just like Java mods (Nashorn has full access to Java classes). Only install script mods from trusted sources.
> For public/untrusted scripts, set `"scriptSandbox": true` in `mod.json`: the loader enables a Nashorn ClassFilter allowing only `java.lang.String/StringBuilder/Math/Integer/Long/Double/Float/Boolean` and basic `java.util` collection types via `Java.type`, while the `Sheep` facade bindings remain available. The sandbox is not a strong security boundary; it only reduces misuse risk.

## 1. Directory and mod.json

Source examples are in `examples/example-script-mod/` (source repository only; release packages do not include example mods).

```text
my-script-mod/
├─ mod.json
└─ scripts/
   └─ main.js
```

```json
{
  "schema": 2,
  "id": "example.my_script",
  "name": "My Script Mod",
  "version": "1.0.0",
  "loaderApi": "^0.9.0",
  "game": ["aoh3-win32-*"],
  "dependencies": { "sheep.api": "^0.9.0" },
  "scripts": ["scripts/main.js"]
}
```

- `scripts` may be an array of strings or a single string (also compatible with `"script"`); paths are relative to the mod root and must not contain `..` or be absolute.
- The `scripts/` directory is used only by the script runtime and **does not become a game overlay target** (same as `lib/`, `patches/`, `lang/`).
- Scripts execute in mod load order, each with its own `ScriptEngine` and `Sheep` facade.
- Scripts load when `sheep.api` initializes (**before** `LoaderReadyEvent`) and can listen to `loaderReady` / `gameReady` / all typed events.
- If a script fails to load or a listener throws, the error is written to the loader log (prefix `[script:<modId>:<file>]`), that script is disabled, and the game does not crash.
- If the runtime environment has no JavaScript engine (not JRE 8 and no Nashorn), script mods are skipped with a warning in the log and ordinary mods are unaffected; mobile does not support `scripts` / `scriptSandbox` (errors are logged and scripts are skipped, while rules/data/DEX mods still work).

### Nashorn / JRE 8 authoring notes

- The game's bundled JRE 8 uses Nashorn; **write in ES5 style** (`var`, `function`, avoiding syntax or APIs that depend on Node/newer V8); mock tests written with Node cannot replace testing under Nashorn.
- In Nashorn, JS built-in global objects (such as `Boolean`, `String`, `Object`, `Number`) shadow same-named Java classes; when you need Java static fields/methods, write them explicitly as `Java.type('java.lang.Boolean').TRUE`, `java.lang.Boolean.TRUE`, etc., or just use JS `true` / `false`.
- By default scripts have full access to Java classes; for untrusted scripts set `"scriptSandbox": true` (uses a Nashorn ClassFilter allow-list), but it is not a strong security boundary.

## 2. Built-in `Sheep` facade

| Method | Description |
|---|---|
| `Sheep.log(msg)` / `warn(msg)` / `error(msg)` | Write to the loader log with a script prefix |
| `Sheep.modId()` / `scriptId()` | Current mod id / script path |
| `Sheep.on(eventName, fn)` | Subscribe to a typed event; returns a `Subscription` with `.close()`; `eventName` is case-insensitive |
| `Sheep.onHook(hook, fn)` | Subscribe to a raw core hook, `fn(args)` |
| `Sheep.onCancellableHook(hook, fn)` | Subscribe to a cancellable hook, `fn(args)` returning `true` cancels the action |
| `Sheep.scheduleFrames(frames, fn)` | Main-thread delayed frame task, returns a handle with `.cancel()` |
| `Sheep.scheduleSeconds(seconds, fn)` | Delayed task by render time |
| `Sheep.repeatFrames(initial, interval, fn)` / `repeatSeconds(...)` | Repeating task |
| `Sheep.config("config.json")` | Dedicated config file for the current script mod (`sheep-mod/.sheep/config/<modId>/`), returns `ModConfig` (`getInt/getString/getBoolean/set/save/trySave`) |
| `Sheep.actions()` | `Actions` (all methods return `ActionResult`, e.g. `Sheep.actions().addGold(civId, 100).ok()`) |
| `Sheep.content()` | `ContentLookup` (typed content lookup) |
| `Sheep.ui()` | UI API (`toast`, `addOverlay`, `openModManager`, `keybindings`, `menuButtons`, `settings`, etc.) |
| `Sheep.calendar()` / `Sheep.game()` | Calendar / game state |
| `Sheep.playerCivilization()` / `civilizations()` / `civilization(id)` / `provinces()` / `province(id)` / `armies()` / `diplomacy(id)` / `economy(id)` | World access |
| `Sheep.hooks()` / `Sheep.events()` / `Sheep.resources()` | Low-level APIs |
| `Sheep.eventNames()` | Returns an array of all supported event names |

Bound variables also include `modId` and `scriptId`. When you need the unwrapped Java API, use Nashorn's `Java.type('sheep.api.SheepApi')`.

## 3. Supported event names

`loaderReady`, `gameReady`, `frame`, `shutdown`, `dateChanged`, `monthChanged`, `yearChanged`, `turnStart`, `turnEnd`, `economyIncome`, `saveGame`, `loadGame`, `menuOpen`, `menuClose`, `screenOpen`, `screenClose`, `nativeScreenChanged`, `nativeClick`, `nativeRightClick`, `nativeHover`, `warDeclare`, `warDeclared`, `peaceMade`, `diplomacyAction`, `buildingQueue`, `buildingQueued`, `buildingCompleted`, `buildingCanceled`, `buildingDestroyed`, `recruit`, `recruitQueued`, `armyMove`, `armyMoveOrdered`, `provinceOwnerChange`, `provinceControllerChanged`, `technologyResearched`, `researchChanged`, `loanTaken`, `loanRepaid`, `battleStarted`, `battleEnded`, `battleCreated`, `battleUpdate`, `siegeStatus`, `siegeProgress`, `lawAdopted`, `eventDecision`, `eventTrigger`, `eventOutcome`, `aiUpdate`, `aiDecision`, `peaceTreaty`, `scenarioLoaded`, `newGameStarted`, `saveLoaded`, `gameHook`.

Cancellable events (`warDeclare`, `buildingQueue`, `recruit`, `armyMove`, `provinceOwnerChange`, `nativeClick`, `nativeRightClick`, `aiDecision`, `peaceTreaty`, `eventOutcome`) prevent the corresponding game action when `e.cancel()` is called in the callback.

## 4. Examples

```javascript
// Cancel the player declaring war on ZZZ
Sheep.on("warDeclare", function (e) {
    var player = Sheep.playerCivilization();
    if (player !== null && e.attackerCivId() === player.id()) {
        var target = Sheep.civilization(e.defenderCivId());
        if (target !== null && target.tag() === "ZZZ") e.cancel();
    }
});

// Notify the player every turn
Sheep.on("turnStart", function (e) {
    Sheep.ui().toast("Turn " + e.turn() + " year " + e.year());
});

// Run once 3 seconds after startup
Sheep.scheduleSeconds(3, function () {
    var civ = Sheep.playerCivilization();
    if (civ !== null) Sheep.actions().addGold(civ.id(), 100);
});

// Read/save dedicated config
var cfg = Sheep.config("config.json");
if (!cfg.getBoolean("greeted", false)) {
    cfg.set("greeted", true).save();
    Sheep.log("first run");
}

// Listen to AI decisions and prevent a civilization's recruitment step
Sheep.on("aiDecision", function (e) {
    if (e.civId() === 5 && e.decision() === "recruit_army") e.cancel();
});
```

## 5. Debugging

- After startup, `Loaded script mod script <modId>:<file>` in the log (`sheep-mod/.sheep/logs/latest.log`) indicates the script loaded successfully; you can view the log tail in the in-game Mod Manager (F10).
- Before release, it is recommended to validate `mod.json` and dependencies with `sheep-installer.jar check-mod <script-mod>`.
- Script sources currently have no separate minification/obfuscation requirements; restart the game after updating scripts.

## 6. Quotas, isolation, and observability

Each script's `ScriptFacade` has basic resource quotas to prevent a single script from registering unlimited listeners/scheduled tasks or flooding logs:

| Quota | Default | Behavior when exceeded |
|---|---:|---|
| Event/hook subscriptions per script | 512 | New subscriptions throw `IllegalStateException: script listener quota exceeded (...)`; closing a subscription releases the count |
| Cumulative scheduled tasks per script | 512 | New schedules throw `IllegalStateException: script scheduled-task quota exceeded (...)` |
| Log entries per script | 5000 | Subsequent logs are suppressed, with a single `log quota exceeded (...)` warning |
| Failure count / last error | Recorded automatically | `ScriptFacade.errorCount()/lastError()`; `ScriptRuntime.diagnosticsSummary()` summarizes `loaded/active/loadFailures/runtimeErrors/lastLoadError/lastRuntimeError`, and is shown in `SelfTest`'s scripts check |

- Script load failures (file missing, no Nashorn engine, eval failure) are recorded in `loadFailureCount` / `lastLoadError` and remain isolated per script; other scripts and ordinary mods are unaffected.
- **Security boundary note**: `"scriptSandbox": true` is only a Nashorn `ClassFilter` allow-list to reduce misuse risk, not a strong security boundary; scripts run in the same JVM as the game, with no hard CPU-time/heap-memory isolation and no forced termination of infinite loops. Only run scripts from trusted sources or verified with `sign-mod`/`verify-mod`; truly untrusted scripts require separate process/permission isolation, which is currently out of scope.

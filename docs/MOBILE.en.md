[中文](MOBILE.md) | [English](MOBILE.en.md)

# Sheep Mobile (Android Modification Tool + Mobile Runtime) 0.9.0

Sheep Mobile consists of two parts:

1. **Modification tool (the only publicly distributed artifact)**: `sheep-mobile-patcher.jar`, which in a desktop CLI/GUI reads an APK **provided by the user**, locally generates a new APK with the runtime injected, and re-signs it.
2. **Mobile runtime**: compiled into `sheep-mobile-runtime.dex`, embedded in the modification tool, and written into the output APK as `classes2.dex` (or the next `classesN.dex`) when patching.

> Release packages **contain only the tool and runtime**, no APKs, game classes, game assets, or patched finished APKs. The tool never modifies the input APK (the output must be saved separately); use it only with game APKs you legally own.

---

## 1. Quick start

### 1.0 Standalone GUI (0.9.0)

Running directly (with no arguments or with `gui`) opens a standalone Swing GUI; in a headless environment it automatically falls back to CLI usage:

```bash
java -jar sheep-mobile-patcher.jar gui
java -jar sheep-mobile-patcher.jar          # equivalent to gui on a desktop
```

GUI features:

- Select the original APK, output APK, mobile mod directory, and optional keystore/password/alias (leave blank to use the default `~/.sheep/mobile/keystore.p12`);
- **1. Check compatibility**: displays package name/version, PairIP, hook matches, missing items, and modifiability;
- **2. Patch APK & sign**: runs patching and v2 signing on a background thread, then lists the install/permission/mod/log steps;
- **Convert mod JAR -> DEX**: calls `pack-mod` to convert a JVM code mod into a DEX jar;
- **Open key folder**: opens the default signing key directory; the UI hint shows the default key path.
- The original APK is never modified; failure/incompatibility (PairIP still active, already patched, missing required hooks) stops progress and shows the reason in the log area.

### 1.1 Check APK compatibility

```bash
java -jar sheep-mobile-patcher.jar info <game.apk>
# Or after installation via the CLI:
java -jar sheep-mod/.sheep/bin/sheep-cli.jar mobile info <game.apk>
```

Checks include: package name/version, DEX count and class count, PairIP status, whether all 33 hook targets are present, and whether it has already been patched. An APK to be modified must satisfy:

- It is a complete Age of History 3 (`age.of.history3.lukasz.jakowski`) APK (v1.035 verified);
- **PairIP integrity checks have been neutralized** (`SignatureCheck.verifyIntegrity` returns empty, `VMRunner.invoke` returns null). Re-signing an official APK with PairIP still enabled will make it fail to launch, so the tool directly refuses and explains why; it is not responsible for bypassing Google licensing;
- Required hooks `AA_Game.create()V` and `FileManager.loadFile(String)` exist (missing optional hooks are only recorded and do not block patching).

### 1.2 Generate a modified APK

```bash
java -jar sheep-mobile-patcher.jar patch <game.apk> -o <output.apk>
```

Available options:

| Option | Description |
|---|---|
| `-o, --output <apk>` | Output path; defaults to `<input>-sheep.apk`; must not be the same as the input |
| `--ks <keystore>` / `--ks-pass <pw>` / `--key-alias <alias>` | Use an existing keystore; if omitted, uses the tool's default key `~/.sheep/mobile/keystore.p12` (on first run, automatically generates an RSA 2048 self-signed key with `keytool`) |
| `--mod-dir <path>` | Mod directory on the phone, default `/storage/emulated/0/sheep-mod`; a non-default value is written to the APK's `assets/sheep-mobile-dir.txt` |
| `--dry-run` | Check only; do not write output |

The output APK will:

- Rename the 33 target methods to `sheep$orig$<methodName>` and append wrappers of the same name calling `sheep.mobile.MobileHooks`;
- Add the runtime DEX (`classes2.dex`, etc.) and marker `META-INF/sheep-mobile.json`;
- Add `MANAGE_EXTERNAL_STORAGE`, `READ_EXTERNAL_STORAGE(maxSdk=32)`, `WRITE_EXTERNAL_STORAGE(maxSdk=29)`, and `requestLegacyExternalStorage="true"` to `AndroidManifest.xml`;
- Re-sign with APK Signature Scheme v2 using `apksig` (minSdk 26 / Android 8.0+ does not need v1; `apksigner verify` has been verified to pass).

**You must uninstall the old version before installing** (different signing keys; neither the official version nor other testkey-modified versions can be installed over it directly). Uninstalling clears the app's internal saves, so back up/export the saves you need in-game first.

### 1.3 Install and grant permission

1. Transfer the output APK to the phone and install it.
2. On first launch, a prompt appears and jumps to the "All files access" settings page (Android 11+); turn on the switch for Age of History 3 and return to the game. Android 8–10 requests ordinary storage permission.
3. If the game has already started when you return, it will indicate that storage permission has been granted and ask you to restart the game to load mods; reopen it once.
4. Without permission, the loader degrades quietly: the game runs as-is, loads no mods, and does not crash.

### 1.4 Public mod directory

```text
/storage/emulated/0/sheep-mod/
├─ <mod-id>/mod.json                  # data mod folder
├─ <mod-id>/patches/...               # JSON patches
├─ <mod-id>/game/...  map/...  ui/... # overlay files (paths relative to the game root)
├─ <name>.jar                         # DEX code mod (contains mod.json + classes.dex)
├─ sheep-mobile.properties            # optional: safeMode=true / disabledMods=id1,id2
├─ config.json                        # optional: same disabled / order as desktop (compatible)
└─ .sheep/
   ├─ logs/latest.log                 # runtime log
   ├─ cache/overlay/                  # merged temporary files
   └─ config/<mod-id>/                # per-mod config directory
```

- Recognition rules match desktop: under `sheep-mod/`, only **folders containing `mod.json`** and **files strictly ending in `.jar`** are recognized; `xxx.jar.bak`, `xxx.jar.disabled`, etc. are not recognized.
- A data mod's `mod.json` must declare compatibility with the mobile adapter, e.g. `"game": ["aoh3-android-*"]` (or `"*"`); desktop-only mods with `game: ["aoh3-win32-*"]` will not load on the phone.
- Overlays and patches take effect through both `Gdx.files.internal(...)` and `FileManager.loadFile(...)`; resources inside the original APK are read-only and are never written back.

### 1.5 Code mods and pack-mod

Code mods on the phone must be **DEX jars** (`mod.json` + `classes.dex`, optionally `classes2.dex`). An ordinary JVM mod jar compiled from the same `sheep-api` source can be converted with the tool:

```bash
java -jar sheep-mobile-patcher.jar pack-mod <mod.jar> [-o <mod-android.jar>]
```

- Uses the built-in R8/D8 (`--min-api 26`) to convert `.class` files into `classes.dex`, keeps `mod.json` and resources, and removes `.class` files.
- The mobile runtime loads DEX from memory via `InMemoryDexClassLoader` and calls `ModInitializer.onLoad(LoaderContext)` in dependency order.
- The mobile runtime bundles the `sheep-api` 0.9.0 shared baseline; you may keep `"dependencies": {"sheep.api": "^0.9.0"}` in `mod.json` (automatically satisfied by the built-in API version), but **do not** package `sheep/api/*` or `sheep.loader.*` into the mod jar.
- An ordinary JVM jar (only `.class`, no `classes.dex`) gets an error hint to use `use 'sheep mobile pack-mod'` and is skipped.
- Failure to initialize a single code mod only logs an error and skips that mod, without affecting other mods or the game itself.
- `examples/example-mobile-code-mod` in the source repository is a convertible code mod example (generate a DEX jar with `pack-mod`; release packages do not include examples); `examples/example-mobile-data-mod/` is a data mod example (sets `PEACE_TAKE_PROVINCES_FROM_ALLIES` in `GV_Peace.json` to `true`).

The 0.9.0 shared baseline is also available in the mobile runtime: declarative rules (`"rules"` in `mod.json`, no JS needed), `SheepApi.runSelfTest()` (writes `.sheep/reports/selftest-report.json`), `SheepApi.reloadData()` / `LoaderContext.reloadData()` overlay hot reload, `LoaderContext.readResource()` per-mod resource reads, and built-in `sheep.api` included in `SheepApi.mods()`. DEX code classes themselves do not support hot reload.

### 1.6 Mixin → Android runtime hooks (`pack-mod` automatic translation, MVP)

Raw JVM Mixin mods (`mod.json` has `mixins`, jar contains `.class`) still **cannot** run directly on Android ART: `ModResolver.resolveAndroid` rejects them and suggests translating them with PC-side `pack-mod` first. `pack-mod` now automatically detects `mixins` and invokes the `sheep-android-mixin` translator (phase one: fixed-hook `event` backend):

```bash
java -jar sheep-mobile-patcher.jar pack-mod example-mobile-mixin.jar -o example-mobile-mixin-android.jar
```

What the translator does:

- Parses Mixin configs and `@Mixin` classes, accepting only method-level `@Inject` + `@At("HEAD"|"RETURN"|"TAIL")`;
- Rewrites handler classes into ordinary DEX handler classes: removes Mixin annotations, remaps `CallbackInfo` to `sheep.mobile.mixin.CallbackInfo`, and makes classes and handlers reflectively invokable;
- Target methods must match the phone's existing fixed wrapper mapping (`"backend": "event"`);
- Output is still a directly installable DEX jar: `mod.json` removes `mixins`, adds `"androidMixins": ["sheep-hooks.json"]`, and automatically fills in `"game": [..., "aoh3-android-*"]`; the jar contains `classes.dex` and `sheep-hooks.json`, and no longer contains the original Mixin config.

Targets supported by the current fixed event backend (HEAD/RETURN availability is defined by `AndroidMixinTargets`):

| Target method | `HEAD` | `RETURN` / `TAIL` |
|---|---|---|
| `AA_Game.create()V` | ✅ | ✅ |
| `AA_Game.render()V` | — | ✅ |
| `AA_Game.dispose()V` | ✅ | — |
| `FileManager.loadFile(String)` | ✅ | — |
| `Game_Calendar.updateDateNextTurn()V` | — | ✅ |
| `Game_Calendar.nextDays(I)V` | ✅ | ✅ |
| `GameThread.updateNewMonth()V` / `updateNewYear()V` | — | ✅ |
| `SaveGameManager.Save_1()V` | ✅ | ✅ |
| `Menu_LoadSavedGame.loadAction()V` | ✅ | — |
| `MapScenarios.loadScenario_64()V` | — | ✅ |
| `NewGame.initNewGame()V` | — | ✅ |
| `Menu.actionElement(I)V` | ✅ | — |

At runtime, `AndroidMixinRuntime` reads `sheep-hooks.json`, loads and binds handlers using that mod's `InMemoryDexClassLoader` (instance handlers are created once by the runtime), executes by `priority` from high to low, and an exception in a single handler is only logged while later hooks continue without interrupting the game; `TAIL` is equivalent to the normal `RETURN` callback point in the event backend. The event backend is read-only: argument modifications in a handler are visible only to later hooks in the same dispatch chain and do not change the original method arguments; `CallbackInfo.cancel()` logs a warning and is ignored, so it does not prevent the original method from executing.

**Explicitly unsupported by the current MVP (translation fails directly; it will not pretend to work)**:

- `@Overwrite`, `@Redirect`, `@ModifyArg/@ModifyArgs/@ModifyVariable/@ModifyConstant`, and mid-method injections such as `@At("INVOKE"/"FIELD"/"NEW"...)` (requires a future offline DEX weaving or native ART hook backend);
- `@Shadow` fields/methods, `@Accessor`/`@Invoker`;
- `CallbackInfoReturnable.setReturnValue(...)` return-value modification;
- `@Inject(cancellable = true)` (requires a native ART hook backend);
- Arbitrary methods/classes outside the fixed mapping table (native ART hook runtime not yet implemented);
- Loading raw `mixins` configuration directly on the phone.

Example: the source repository's `examples/example-mobile-mixin` (`AA_Game.create()V` RETURN, handler uses the mobile-available `SheepApi.log()`) can be translated with the `pack-mod` command above. `examples/example-mixin-mod` is a desktop-only Mixin example whose handler uses desktop `SheepRuntime`; although it can also produce a translated jar, the mobile runtime does not have that desktop class, so do not install it directly on a phone.

### 1.7 Graphical manager

`sheep-manager` (`java -jar sheep-installer.jar gui`) adds a "Mobile (Android)" tab:

- Select the game APK, output APK, mobile public mod directory, and optional keystore and password;
- One-click "check compatibility / generate modified APK / convert mod jar";
- The modification tool runs in a separate subprocess (default `-Xmx1g`, adjustable with `-Dsheep.mobile.heap=2g`), and results are shown in the tab's log area.

---

## 2. Adapted events (33 wrapper methods)

Same names and parameters as desktop `SheepHooks`, published through `GameHooks` / `sheep-api`:

- Lifecycle: `AA_Game.create/render/dispose` (`GameReadyEvent`, `FrameEvent`, `GameShutdownEvent`)
- Time: `Game_Calendar.updateDateNextTurn`, `GameThread.updateNewMonth/updateNewYear`, `Game_Calendar.nextDays` (`DateChangedEvent`, `MonthChangedEvent`, `YearChangedEvent`, `TurnEndEvent`, `TurnStartEvent`)
- Save/load/scenario: `SaveGameManager.Save_1`, `Menu_LoadSavedGame.loadAction` (inserts a load marker before calling `NewGame.initNewGame`), `MapScenarios.loadScenario_64`, `NewGame.initNewGame` (`SaveGameEvent`, `LoadGameEvent`, `ScenarioLoadedEvent`, `NewGameStartedEvent`, `SaveLoadedEvent`)
- UI: `MenuManager.setViewID/setViewIDWithoutAnimation`, `Menu.actionElement` (`MenuOpenEvent`, `MenuCloseEvent`, `NativeElementClickEvent`, and ScreenId mapping)
- Diplomacy: `DiplomacyManager.declareWar/whitePeace`, 10 `(II)V` diplomacy actions, `addMilitaryAccess` (`WarDeclaredEvent`, `PeaceMadeEvent`, `DiplomacyActionEvent`)
- Province/army: `Province.addBuildingConstruction/addNewBuilding`, `Civilization.recruitArmy/newMove` (`BuildingQueuedEvent`, `BuildingCompletedEvent`, `RecruitQueuedEvent`, `ArmyMoveOrderedEvent`)
- File overlays: `FileManager.loadFile` checks the overlay first
- Mobile-specific: when `AndroidLauncher.onCreate` returns, it calls `MobileHooks.onLauncherCreated(activity)` for permission onboarding

The runtime also calls `SheepApiRuntime.onGameReady/onFrame/onShutdown/onDateChanged/onMonthChanged/onYearChanged`, equivalent to the corresponding desktop Mixin callbacks; `Scheduler.runOnMainThread` drains its queue during the per-frame `render` callback.

**Platform capability matrix (PC vs Android)**

| Capability / Feature | PC | Android | Notes |
|---|---|---|---|
| Data mods / JSON patches / language overlays | ✅ | ✅ | Shared `sheep-core` overlay and language merge pipeline |
| Declarative JSON rules (`rules`) | ✅ | ✅ | On mobile, only events fired by connected hooks take effect; `cancel` is only available for some events |
| Java API code mods | ✅ | ✅ | On Android, convert to a DEX jar with `pack-mod` before loading |
| Script mods (`scripts` / `scriptSandbox`) | ✅ | ❌ | PC JVM Nashorn only; mobile logs an error and skips |
| Mixin / ASM arbitrary bytecode injection | ✅ | ⚠️ | PC Agent + Mixin; Android only supports the fixed-hook `@Inject HEAD/RETURN/TAIL` subset translated by `pack-mod` (section 1.6 MVP); mid-method/Overwrite/Shadow/cancel/return-value modification and arbitrary methods remain unsupported |
| ASM native button injection (`NativeUi.addButton`) | ✅ | ❌ | The shared Scene2D `Ui` API is available on mobile |
| Scene2D custom UI (overlay / screen / settings pages) | ✅ | ⚠️ | Shared API; rendering and input need real-device verification on mobile |
| Native UI bridging / Mod Manager panel | ✅ | ⚠️ | Shared API; native view mapping on mobile needs real-device verification |
| Cancellable events `.cancel()` | ✅ | ⚠️ | Mobile `MobileHooks` does not yet fully wire cancellable wrappers |
| Core hook coverage | ✅ 67 hooks / 22 classes | ⚠️ Fixed 33 DEX wrapper points | New hooks require re-patching the APK / updating the runtime DEX |
| Overlay data hot reload `reloadData()` | ✅ | ✅ | Available on mobile; DEX classes do not support hot reload |
| Script hot reload `reloadScripts()` | ✅ | ❌ | Depends on Nashorn |
| Rule hot reload `reloadRules()` | ✅ | ✅ | Shared `RuleEngine` |
| Built-in self-test `runSelfTest()` | ✅ | ⚠️ | Shared `SelfTest`; real-device verification pending |
| Built-in `sheep.api` dependency | ✅ | ✅ | Android automatically satisfies `dependencies.sheep.api` |
| Steam / Android real-device acceptance | ⚠️ Pending manual acceptance | ⚠️ Pending real-device acceptance | Automated tests pass, but not all interactions are covered |

**Not supported**: loading raw Mixin configs directly, mid-method `@Redirect/@ModifyArg/@At(INVOKE)`, `@Overwrite`, `@Shadow`, `@Accessor/@Invoker`, `CallbackInfoReturnable` return-value modification, `@Inject(cancellable=true)` cancelling the original method, and arbitrary method hooks outside the fixed mapping (ART has no general runtime class transformation; see section 1.6 for the `@Inject HEAD/RETURN/TAIL` subset translated by `pack-mod`; raw `mixins` mods are rejected with a translation hint), Nashorn JavaScript script mods (`scripts` / `scriptSandbox` are desktop JVM only; missing a script engine only logs an error and skips), ASM-generated native button injection (`NativeMenuButtonRegistry` is desktop-only; the normal Scene2D `Ui` API still works), and desktop Steam-related branches (`CFG.isDesktop()` is false on Android, so they would not run anyway). The desktop Mixin that `EconomyIncomeEvent` depends on is not wired on mobile.

---

## 3. Runtime and troubleshooting

- Logs: `/storage/emulated/0/sheep-mod/.sheep/logs/latest.log` (previous run in `previous.log`); you can also use `adb logcat -s SheepMobile` to view key messages.
- Disabling mods: write `disabledMods=mod.a,mod.b` in `sheep-mobile.properties`; safe mode is `safeMode=true` (still initializes the API and writes logs, but loads no mods and installs no overlays).
- Permission not granted: `.sheep/logs` will not be created (the public directory is not writable); check logcat or the "All files access" setting in system settings.
- Modified APK fails to launch:
  1. Confirm the input APK's PairIP has been neutralized (`info` shows `PairIP: neutralized`);
  2. Confirm the old version was uninstalled and the APK signed with the new key is installed;
  3. Use `--dry-run` to view the hook report; if there is no `.sheep/logs` in the output log, check storage permission.
- Runtime failures never crash the game: any exception during startup is caught, logged, and the game enters "vanilla mode without mods".

---

## 4. Building from source (requires Android SDK build-tools and platform android.jar)

Environment variable `ANDROID_HOME` (default `/opt/android-sdk`) or set `D8`, `ANDROID_JAR`, `GDX_JAR` directly.

```bash
# Example build command with CPU and memory limits (2 cores, Maven max heap 1.5G, single thread):
taskset -c 0,1 env MAVEN_OPTS="-Xmx1536m -XX:ActiveProcessorCount=2" \
  mvn -q -T1 -pl sheep-core,sheep-api,sheep-mobile-runtime,sheep-mobile-patcher -am package -DskipTests

# Generate the runtime DEX (requires d8 and android.jar):
bash scripts/build-mobile-runtime.sh

# Run only mobile runtime unit tests:
taskset -c 0,1 env MAVEN_OPTS="-Xmx1g -XX:ActiveProcessorCount=2" \
  mvn -q -T1 -pl sheep-mobile-runtime -am test

# Optional: integration tests against a real APK (slower, repackaging about 780MB):
taskset -c 0,1 env MAVEN_OPTS="-Xmx2g -XX:ActiveProcessorCount=2" \
  mvn -q -T1 -pl sheep-mobile-patcher -am test \
  -Dsheep.test.apk=/path/to/inner.apk
```

`scripts/package.sh` compiles core/api/runtime in sequence → generates the runtime DEX → packages all modules → copies `sheep-mobile-patcher.jar` and docs → runs the release guard. Release packages **contain no example/test mods** (`examples/` stays only in the source repository for development and debugging); when you need examples, convert those in the source repository yourself with `pack-mod`.

The release guard checks: no `.apk`/game classes/game assets in the release package, rejects any `examples/`, `sheep-mobile-patcher.jar` embeds `sheep/mobile/runtime.dex`, and the tool jar must not contain game/engine classes such as `aoc/` or `com/badlogic/`.

---

## 5. Known limitations and risks

- The input APK has only been verified with v1.035 (inner APK of the Xuanxing Chinese localization / ANZ modded release); if newer game versions change class/method signatures, `info` will list missing hooks.
- DEX wrapper methods are rewritten by baksmali/smali; unit and offline validation cover the template and re-disassembly of real APKs, but **have not yet run on a real device**; if the first real-device version shows ART verification errors, please report `latest.log`.
- The runtime DEX is a single DEX (about 0.35 MB), appended via `classesN.dex`, without changing constraints beyond the original `classes.dex` method-count limit.
- Re-signing uses the tool's own key by default (`~/.sheep/mobile/keystore.p12`); keep that file and `keystore.properties`, otherwise future updates generated by the same tool cannot be installed over it.
- The public directory approach relies on the "All files access" permission; Android 11+ users must manually enable it once in system settings. If `--mod-dir` points to another public path, the same permission is required.
- The Mixin translation MVP only uses 13 targets out of the existing fixed 33 DEX wrapper points (`backend: "event"`); it is not a general ART hook: mid-method injection, `@Overwrite`/`@Shadow`, arbitrary methods/constructors, cancelling original methods, and modifying arguments/return values all await a future offline DEX weaving backend and native ART hook runtime; the translator reports errors directly for these cases.
- `AndroidMixinRuntime` has host unit test coverage for registration/dispatch/priority/exception isolation, but translated DEX handlers and reflective binding have not yet been verified on a real Android device. Before release, rebuild `runtime.dex` (`scripts/build-mobile-runtime.sh`) and complete real-device acceptance.

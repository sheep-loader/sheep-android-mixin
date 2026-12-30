[中文](CHANGELOG.md) | [English](CHANGELOG.en.md)

# Changelog

## 0.9.0 — 1.0 readiness: selftest/recovery, mobile GUI, hot reload & mod distribution
- **Self-test & crash recovery**: built-in `SelfTest` (`SelfTest` button in the in-game Mod Manager, `SheepApi.runSelfTest()`) writes `.sheep/reports/selftest-report.json`; the loader counts consecutive init failures (`recovery.json`), writes `recovery-needed` after 2 failures, and `sheep-play`/`sheep-play-debug` scripts automatically launch in safe mode for that run; the installer backs up the previous `.sheep` to `.sheep/backup` before upgrades and adds `rollback`; `doctor`/`report` include recovery/selftest data.
- **Mobile productization**: `sheep-mobile-patcher` now opens a standalone Swing GUI with no arguments or with `gui` (file pickers, compatibility check, patch+sign, mod pack conversion, keystore/key folder); the version line is synced to 0.9.0; docs updated.
- **Mobile baseline sync**: `sheep-core`, `sheep-loader`, `sheep-api`, `sheep-installer` (merged with the mobile tab), adapters, docs and examples in `sheep-loader-android` now match the PC 0.9.0 baseline; the mobile runtime supports built-in `sheep.api` dependencies, declarative JSON rules, `SelfTest`, overlay hot reload and per-mod resource reads (Nashorn scripts, Mixin/ASM and ASM native buttons remain desktop-only); mobile release packages no longer contain `examples/`.
- **Portable launch & dev loop**: `portable [--dry-run]` prepares a cached read-only portable sheep home (no installation in the game dir) and launches via bundled JRE / Wine; the in-game Mod Manager adds load-order Up/Dn, log filter, Self-Test, Reload Data/Scripts; `SHEEP_DEV=1` binds F11 (data reload) / F12 (scripts+rules reload); `SheepApi.reloadData/reloadScripts/reloadRules`; loader `reloadOverlays()` swaps the overlay in `SheepFiles`; `new-mod <dir> --type data|script|code|mixin` scaffolds mods.
- **Mod distribution & signing**: `install-mod <path|url> [--sha256]`, `registry-install <id> [--index]`, `import-workshop` (Steam Workshop `2772750` items with sheep `mod.json`; reports official `mod.txt` items as natively managed), `keygen`, `sign-mod`, `verify-mod` (RSA-2048/SHA256withRSA sidecar `.sheep.sig`, manifest hash + key fingerprint).
- **Declarative rules & script sandbox**: JSON rules (`mod.json` `rules`, `RuleEngine`, conditions/operators/placeholders, action list, cancel flag) are documented in `docs/RULES.en.md` with `examples/example-rules-mod/`; script mods support `"scriptSandbox": true` (Nashorn ClassFilter allow-list); scripts/rules load lazily (no JS engine if there are no scripts).
- **Performance & preflight**: `EventBusImpl.hasListeners` skips `FrameEvent` allocation when unused; `preflight` validates resolved `.json` overlay results; the report includes `workshop.txt`, recovery markers, backup state and the selftest report.
- Samples remain source-repository-only (`examples/`); the release package still ships no example/test mods.
- Real-game/on-device validation for new UI/script/mobile features is still required (see `docs/TESTING.en.md`).

### 0.9.0 revision (2026-12-26/27)
- **Script path consistency**: `examples/example-script-mod`, `new-mod --type script`, and docs now declare `"scripts": ["scripts/main.js"]` (paths are relative to the mod root); `ScriptRuntime` logs a concrete path hint when a script is missing; `docs/SCRIPTING.en.md` documents Nashorn/JRE 8 ES5 and Java-name shadowing caveats.
- **`check-mod` file validation**: validates that declared `scripts` / `rules` files exist inside directory or jar mods, rejects absolute/`..` paths, and checks that rule files are valid JSON with a `rules` array.
- **Linux GUI blank-window workaround**: `InstallerMain` re-executes GUI launches with `_JAVA_AWT_WM_NONREPARENTING=1` when it is missing on Linux; the `sheep-manager.sh` template exports it as well; fixes blank Swing windows on Niri/XWayland.
- **API function table & platform matrix**: synced the HTML/JSON generator and `site/sheep-api/` reference (16-row PC/Android capability matrix, three-build metadata, Hook/Mixin/reflection/missing classification, Java/JS/rules/Android/Mixin templates); added `docs/PLATFORMS.en.md`.
- **Script quotas & observability**: `ScriptFacade` enforces per-script listener (512), scheduled-task (512), and log (5000) quotas; tracks `errorCount()/lastError()`; `ScriptRuntime.diagnosticsSummary()` is included in `SelfTest`'s scripts check.
- **Android Mixin translation MVP (`sheep-android-mixin` phase 1)**: `pack-mod` now auto-detects raw `mixins` jars and translates method-level `@Inject` `HEAD`/`RETURN`/`TAIL` onto fixed Android wrapper targets (`backend: "event"`), rewriting handler classes (`CallbackInfo` remapped to `sheep.mobile.mixin.CallbackInfo`) and emitting `sheep-hooks.json` + `androidMixins` + `aoh3-android-*` compatibility. `AndroidMixinRuntime` loads translated hooks with priority ordering, argument prefix capture, reentrancy guard and exception isolation; `ModResolver.resolveAndroid` accepts validated translated jars and rejects raw Mixin jars with a `pack-mod` hint. Unsupported `@Overwrite`/`@Shadow`/`@Redirect`/mid-method `@At(...)`/`CallbackInfoReturnable`/`cancellable=true`/unmapped targets fail loudly. Added `examples/example-mobile-mixin`, translator/runtime tests, and updated the platform matrix/docs; no APK was rebuilt.

## 0.8.5 — data/script tooling & large-gameplay API completion
- **Script mod runtime (JavaScript / Nashorn)**: mods can declare `scripts` in `mod.json`; `sheep-api` loads scripts before `LoaderReadyEvent`, binds a `Sheep` facade (events incl. cancellable before-events, hooks, scheduling, per-mod config, actions, content, UI, world access), isolates errors per script, and excludes `scripts/` from overlay candidates. New `docs/SCRIPTING.en.md` + source-only `examples/example-script-mod/`.
- **Overlay/JSON-patch preflight hardening**: `OverlayEngine` now records diagnostics for invalid patches, missing bases and failed patch applications; `preflight` reports them and load-order conflicts; `doctor` already surfaces conflict counts; `scripts/` is excluded from directory/archive overlay scans.
- **AI hooks**: `AI_Manager.updateAll()` (`AiUpdateEvent`) and 6 per-civ cancellable decision steps (`AiDecisionEvent`: build_invest, recruit_army, recruit_generals, cores_religion, move_units, reorganize_peace).
- **Battle internals**: `BattleManager.addBattle(Battle)` (`BattleCreatedEvent`) and `Battle.updateBattle()` (`BattleUpdateEvent`) with `BattleView` metadata.
- **Peace treaty terms**: cancellable `PeaceTreatyEvent` before `PeaceTreaty.enforceDemands(boolean)` with `PeaceTreatyView` (war key, civ ids, demanded provinces, gold, war reparations, vassalization, government/religion demands, military access, humiliate, return provinces, scores).
- **Event condition/outcome hooks**: `Event.runTriggers(int)` (`EventTriggerEvent` with event id/civ/passed) and cancellable `EventOption.executeOutcome(int)` (`EventOutcomeEvent`).
- **Native menu injection**: ASM-generated `Button` subclass with Java callback registry; `NativeMenu.addButton(...)` for one-off injection and `NativeUi.addButton(ScreenId, ...)` persistent per-screen buttons injected at safe frame boundaries; callbacks unregistered on removal.
- Core hooks now **67 hooks / 22 target classes** (all three supported builds offline-verified); `GameContractTest` extended for the new gameplay and native-button reflection contracts; new script runtime and native button generation tests.
- No version bump to 0.9/1.0: kept as 0.8.5 while real-game validation continues.

## 0.8.0 — 1.0 hardening (diagnostics & in-game manager)
- **Diagnostic report (`report` / `bugreport`)**: new `java -jar sheep-installer.jar report [--output <zip>]` command and GUI "Export report" button; writes a zip bundle with environment, status, doctor, overlay diagnostics, adapter summary, mod inventory, state/config files and log tails (last 512 KB per log). No game files or signing keys are included.
- **Preflight validation (`preflight`)**: dry-run overlay validation; reports mod resolution errors, unresolved overlay targets and load-order conflicts (targets with contributions from multiple mods). `doctor` now mentions load-order conflicts and points to `preflight`.
- **In-game Mod Manager**: press **F10** (or use main-menu toolbar button **Mod Manager**, or `SheepApi.ui().openModManager()`) to open the built-in overlay showing loader/API/adapter info, installed mods (id/name/version/package/loaded state), toggle mods for the next launch (safely writes `sheep-mod/config.json` while preserving order/extra keys; `sheep.api` is locked enabled), and the latest log tail. Main-menu toolbar now always includes a built-in Mod Manager entry.
- **New `SheepApi` helpers**: `SheepApi.sheepHome()`, `Ui.openModManager()`, `Ui.closeModManager()`, `Ui.isModManagerOpen()`; new `ModManagerData` utility (unit tested).
- **Docs**: added `docs/TESTING.en.md` manual acceptance checklist for 1.0 and this changelog.

## 0.7.1 — release package cleanup
- Removed example/test mods from the PC release package and installer install set; `sheep-mod/` defaults to only `sheep-api.jar`.
- Release guard rejects any `examples/` directory or example jar in the package.

## 0.7.0 — sheep-api overhaul
- Per-mod config (`SheepApi.config(modId, fileName)`), `ModConfig.save()` failure handling + `trySave()`.
- `Actions` return `ActionResult` with validation, main-thread guard and failure logging; fixed `cancelAllRecruits` false success.
- `EventBus` `Dispatch.MAIN_THREAD`, listener argument cloning, `Cancellable` before-events.
- 20 new core hooks (55 total / 16 target classes): cancellable war/building/recruit/army-move/province-owner/menu-click/right-click, plus building cancel/destroy, loans, tech/research, province controller, battle start/end, siege status/progress, law adoption, event decision, hover.
- Typed content wrappers (buildings/tech/events/governments/religions/laws/units/armies/scenarios) with by-id/tag lookups; `ProvinceData5`–`10` + population data.
- Diplomacy vassals/overlord/rivals/defensive pacts/guaranteedBy/relations; Civilization tech/loans/war weariness; Economy loans.
- Per-frame world cache for `Civilization.all` / `Province.all` / `Army.all`; tag/name/key/owner lookups.
- UI: `ScreenIds` covers all 165 Steam `MenuManager` view fields; keybindings, main-menu toolbar buttons, Mod Settings hub/pages, confirm/input dialogs; `NativeUi.enqueue` safe mutation queue; typed `NativeButton`/`NativeText`/`NativeSlider`.
- Per-mod resource reading; `Localization` reads game language; `Scheduler.submit/callOnMainThread` and seconds-based tasks; `TextFormat` locale-stable; `FontManager` stream leak fix.
- libGDX compile baseline 1.10.0 (Steam runtime; compatible with 1.13.0 old builds).
- Offline `GameContractTest` against all three supported builds; 16-class / 55-hook transform tests; `docs/API.en.md` rewrite and `docs/API_COOKBOOK.en.md`.

## 0.6.1 — Steam game.jar support
- `GameTarget` auto-detects Steam `game.jar` (preferred) or legacy `aoh3.exe`; bundled adapter `aoh3-win32-20261219`.
- Installer records `launchFile`; status/doctor/GUI/CLI/launch scripts support `game.jar`; install/uninstall wrappers auto-detect both layouts.

## 0.6.0 and earlier
- PC/mobile split, sheep-core extraction, Mixin 0.15.5, data/asset virtual overlay, JSON patches, language overlay, installer/manager GUI, diagnostics CLI, 0.5.1 API events/actions/content lookup, mobile APK patcher/runtime.

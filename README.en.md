[中文](README.md) | [English](README.en.md)

# Sheep Android Mixin

[![CI](https://github.com/sheep-loader/sheep-android-mixin/actions/workflows/ci.yml/badge.svg)](https://github.com/sheep-loader/sheep-android-mixin/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/sheep-loader/sheep-android-mixin)](https://github.com/sheep-loader/sheep-android-mixin/releases/latest)
[![License](https://img.shields.io/badge/license-GPL--3.0--or--later%20%7C%20Sheep%20Authorized-blue)](LICENSE)

**Android Mixin translation MVP (based on the sheep-loader 0.9.0 Android baseline)**

This repository is the standalone development repository for `sheep-loader-android` and focuses on one goal: **translate JVM Mixin mods on the PC side into hooks that the Android runtime can execute, and let the mobile loader load those translated artifacts.**

- Latest release: [GitHub Releases](https://github.com/sheep-loader/sheep-android-mixin/releases/latest) (assets include `sheep-android-mixin-<version>-translator.jar`, the source zip, and `.sha256` files; the local `release/` directory is only for development builds and is not committed to git)
- Contributing: [CONTRIBUTING.en.md](CONTRIBUTING.en.md) · Security: [SECURITY.en.md](SECURITY.en.md) · Support: [SUPPORT.en.md](SUPPORT.en.md) · Code of Conduct: [CODE_OF_CONDUCT.en.md](CODE_OF_CONDUCT.en.md)

It is not a complete SpongePowered Mixin runtime, nor a general-purpose ART hook engine. It currently implements the first phase, a **fixed-hook event backend**: it only maps common method-level `@Inject` hooks onto existing DEX wrapper points on the phone.

---

## 1. What problem does it solve?

Original Mixin mods are JVM `.class` files plus `@Mixin/@Inject/...`. Android ART cannot load them directly, nor can it run JVM bytecode transformations. This repository works as follows:

```text
Original Mixin mod jar
        │  PC-side pack-mod automatically detects "mixins" in mod.json
        ▼
MixinTranslator parses / validates / rewrites handler classes
        │
        ├─ generates classes.dex
        ├─ generates sheep-hooks.json
        └─ outputs a DEX jar (mod.json carries androidMixins + aoh3-android-*)
        │
        ▼
Mobile sheep-mobile-runtime
  └─ AndroidMixinRuntime reads sheep-hooks.json
        └─ dispatches to translated handlers at existing DEX wrapper callbacks
```

The PC side handles translation and validation; the phone side only recognizes translated artifacts, registers hooks, and dispatches callbacks. It does not parse Mixin `.class` files on the device.

---

## 2. Current support scope

### Supported

- Method-level `@Inject`:
  - `@At("HEAD")`
  - `@At("RETURN")`
  - `@At("TAIL")` (the event backend executes at the normal return point, equivalent to the `RETURN` callback point)
- Handlers may:
  - capture no arguments, or capture a prefix of the target method's arguments;
  - use `CallbackInfo` as the last parameter.
- Target methods must match the fixed Android hook mapping (see the table below); currently **13 target methods** in total.
- Multiple hooks execute by `priority` from high to low (higher priority first).
- An exception thrown by a single handler is isolated and logged; it does not affect later hooks or the game's main flow.
- Translated artifacts pass SemVer checks: `ModResolver.resolveAndroid` validates the target mapping, phase, backend, and handler signature.
- Raw `mixins` mods are still rejected on the phone, with a hint to translate them using `pack-mod` first.

### Fixed mapping targets (`backend: "event"`)

| Target method | HEAD | RETURN / TAIL |
|---|---|---|
| `AA_Game.create()V` | ✅ | ✅ |
| `AA_Game.render()V` | — | ✅ |
| `AA_Game.dispose()V` | ✅ | — |
| `FileManager.loadFile(String)` | ✅ | — |
| `Game_Calendar.updateDateNextTurn()V` | — | ✅ |
| `Game_Calendar.nextDays(I)V` | ✅ | ✅ |
| `GameThread.updateNewMonth()V` | — | ✅ |
| `GameThread.updateNewYear()V` | — | ✅ |
| `SaveGameManager.Save_1()V` | ✅ | ✅ |
| `Menu_LoadSavedGame.loadAction()V` | ✅ | — |
| `MapScenarios.loadScenario_64()V` | — | ✅ |
| `NewGame.initNewGame()V` | — | ✅ |
| `Menu.actionElement(I)V` | ✅ | — |

### Explicitly unsupported (translation fails directly)

- `@Overwrite`
- `@Redirect`
- `@ModifyArg` / `@ModifyArgs` / `@ModifyVariable` / `@ModifyConstant`
- Mid-method `@At("INVOKE"/"FIELD"/"NEW"/...)`
- `@Shadow` fields/methods
- `@Accessor` / `@Invoker`
- `CallbackInfoReturnable` / `setReturnValue(...)` to modify return values
- `@Inject(cancellable = true)` actually cancelling the original method (`CallbackInfo.cancel()` only logs a warning in the event backend and is ignored; it does not prevent the original method)
- Arbitrary methods/classes outside the fixed mapping
- Loading raw `mixins` configuration directly on the phone

These capabilities require a future **native ART hook runtime** or an **offline DEX weaving backend**; the current version does not pretend to support them.

---

## 3. Quick start

### 3.1 Build

Requires JDK 17 (compiling to Java 8 bytecode), the Maven Wrapper (`./mvnw`); packaging/generating the runtime DEX also requires the Android SDK (`d8`, `android.jar`) and the libGDX dependency (`com.badlogicgames.gdx:gdx:1.12.1`).

```bash
# Run tests (including translator, runtime hooks, ModResolver, etc.)
./mvnw -q -B test

# Check whether the API site matches the latest generated output
python3 scripts/generate-api-html.py --check

# Full packaging: generate runtime.dex, translator.jar, source zip and .sha256 into release/
bash scripts/package.sh

# Build only the patcher tool (produces sheep-mobile-patcher/target/sheep-mobile-patcher.jar)
./mvnw -q -B -T1 -pl sheep-mobile-patcher,examples/example-mobile-mixin -am package -DskipTests

# Regenerate runtime.dex with the embedded patcher if needed (not committed to git by default)
bash scripts/build-mobile-runtime.sh
```

Releases are executed by `.github/workflows/release.yml` when a `v*` tag is pushed or manually triggered: it runs tests, validates the site, packages, and uploads `release/sheep-android-mixin-<version>-translator.jar` (plus `.sha256`) and the source zip to the GitHub Release; CI runs the same tests and packaging checks on every push/PR.

> `sheep-mobile-patcher/src/main/resources/sheep/mobile/runtime.dex` is a build artifact (ignored by `.gitignore`).
> If you only run `mvn package` without running `scripts/build-mobile-runtime.sh`, make sure this file exists or is generated by the packaging script; otherwise the mobile runtime will not contain the latest `AndroidMixinRuntime` and hook dispatch logic.

### 3.2 Translate a Mixin mod

```bash
java -jar sheep-mobile-patcher/target/sheep-mobile-patcher.jar \
  pack-mod examples/example-mobile-mixin/target/example-mobile-mixin.jar \
  -o example-mobile-mixin-android.jar
```

The real example project lives in `examples/example-mobile-mixin/` (`AA_Game.create()V` RETURN → outputs 1 Android hook).

Structure of the translated jar:

```text
example-mobile-mixin-android.jar
├─ mod.json            # removes mixins; adds androidMixins:["sheep-hooks.json"]; fills in aoh3-android-* for game
├─ classes.dex         # rewritten handler classes (CallbackInfo remapped to a runtime-compatible class)
└─ sheep-hooks.json    # target method / phase / priority / backend / handler info
```

### 3.3 Install on a phone

1. Use a game APK that has been patched with the Sheep Mobile runtime (requires the 0.9.0 baseline runtime; this repository contains no APK, game files, or assets).
2. Put the translated jar into the public mod directory:

```text
/storage/emulated/0/sheep-mod/
```

3. Launch the game; the log should show:

```text
Registered N translated Android Mixin hook(s) for mod <modId>
```

If the jar is still a raw Mixin jar (`mod.json` has `mixins` and no `androidMixins`), `ModResolver.resolveAndroid` rejects it and suggests translating it with `pack-mod` first.

---

### 3.4 Download release packages

Download `sheep-android-mixin-<version>-translator.jar` and its `.sha256` from [GitHub Releases](https://github.com/sheep-loader/sheep-android-mixin/releases/latest), verify it, then run `java -jar sheep-android-mixin-<version>-translator.jar ...` directly (the commands are the same as for `sheep-mobile-patcher.jar` above).

---

## 4. Project structure

| Path | Purpose |
|---|---|
| `sheep-core` | Shared core; adds shared Android Mixin contracts: `AndroidMixinTargets`, `AndroidMixinSpec`, `MethodDescriptor`; Android `ModResolver` validates translated artifacts |
| `sheep-loader` | PC-side agent/loader (shared baseline) |
| `sheep-api` | Public event/action/UI/rule/script API (shared baseline) |
| `sheep-installer` | PC installer/CLI (shared baseline) |
| `sheep-mobile-runtime` | Android runtime; adds `sheep.mobile.mixin` (`AndroidMixinRuntime`, `HookContext`, `CallbackInfo` compatibility class) and the `MobileHooks` dispatch point |
| `sheep-mobile-patcher` | PC-side tool; adds `MixinTranslator`, and `PackModTool` automatically detects Mixin mods and generates DEX + `sheep-hooks.json` |
| `examples/example-mobile-mixin` | Minimal Mixin example that can be translated by `pack-mod` |
| `docs/MOBILE.en.md` | Mobile tool/runtime documentation; section 1.6 covers Mixin translation in this repository |
| `docs/PLATFORMS.en.md` | PC/Android capability matrix |
| `CONTRIBUTING.en.md` | Contributing and core/roadmap change notification requirements |

---

## 5. Validation status

- `mvn test` passes (covering translator output, `sheep-hooks.json` validation, `AndroidMixinRuntime` dispatch/priority/exception isolation, raw Mixin rejection hints; real APK integration tests are skipped by default).
- `examples/example-mobile-mixin` was tested with `pack-mod`: it successfully generated 1 DEX class, 1 Android hook, and `sheep-hooks.json`.
- Reflection binding and on-device interaction of translated DEX handlers have not yet been accepted on a real Android device; before real-device testing, do not publish artifacts from this repository as a complete Mixin replacement.

---

## 6. Known limitations and roadmap

The current phase (Phase 1) only implements:

- Fixed-hook event backend
- Method-level `@Inject HEAD/RETURN/TAIL`
- Argument prefix capture, `CallbackInfo` (read-only)

Future work can proceed along these technical paths:

1. Offline DEX weaving backend supporting mid-method `@Redirect/@ModifyArg/@At(INVOKE)`;
2. Native ART hook runtime supporting arbitrary methods, `@Overwrite`, `@Shadow`, cancelling original methods, and modifying return values/arguments;
3. Real-device compatibility verification and more fixed-hook mappings.

---

## 7. License and boundaries

- This repository inherits `LICENSE`, `LICENSE-CLOSED-SOURCE.md`, and third-party dependency licenses; closed-source distribution must comply with the corresponding authorization.
- It contains no Age of History 3 game files, game classes, game assets, or APKs.
- It contains and depends on no code or plugin API from Team Rainfall / Finality Framework.
- Original Mixin sources still use SpongePowered Mixin annotation syntax; the translator only parses the required annotation metadata and generates standalone handler classes.

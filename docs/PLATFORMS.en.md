[中文](PLATFORMS.md) | [English](PLATFORMS.en.md)

# Platform Capability Matrix (PC vs Android)

This table helps avoid writing mods from PC documentation that cannot run on mobile. The "Platform Capability Matrix" on the function table webpage `site/sheep-api/index.html` stays synchronized with this table.

| Capability / Feature | PC | Android | Notes |
|---|---|---|---|
| Data mods / JSON patches / language overlays | ✅ | ✅ | Shared `sheep-core` overlay and language merge pipeline |
| Declarative JSON rules (`rules`) | ✅ | ✅ | On mobile, only events fired by connected hooks take effect; `cancel` is only available for some events |
| Java API code mods | ✅ | ✅ | On Android, convert to a DEX jar with `pack-mod` before loading |
| Script mods (`scripts` / `scriptSandbox`) | ✅ | ❌ | PC JVM Nashorn only; mobile logs an error and skips |
| Mixin / ASM arbitrary bytecode injection | ✅ | ⚠️ | PC Agent + Mixin; Android only supports the fixed-hook `@Inject HEAD/RETURN/TAIL` subset translated by `pack-mod` (MVP; no mid-method/Overwrite/Shadow/cancel/return-value modification/arbitrary methods) |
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

> The Android modification tool and runtime live in this repository (`sheep-mobile-patcher` / `sheep-mobile-runtime`); the PC release package only contains the desktop loader. See section 1.6 of `docs/MOBILE.en.md` for the Mixin translation flow and supported targets; translated DEX handlers have not yet been verified on a real Android device.

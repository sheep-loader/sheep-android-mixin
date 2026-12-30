[中文](API.md) | [English](API.en.md)

# Sheep API 0.9.0

> **Android (0.9.0)**: the mobile runtime bundles this API (shared baseline with PC 0.9.0, including declarative rules, `SelfTest`, overlay hot reload, per-mod resource reads, and the built-in `sheep.api` dependency) and `sheep.loader.*`; events and accessors/actions are bridged through DEX hooks. The mobile side does not support Mixin/ASM runtime bytecode (including ASM-generated native buttons) or Nashorn scripts (`scripts` / `scriptSandbox` are desktop-only). PC-side `pack-mod` can automatically translate the method-level `@Inject HEAD/RETURN/TAIL` Mixin subset onto existing fixed hooks (MVP; mid-method/`@Overwrite`/`@Shadow`/cancellation/return-value modification/arbitrary methods remain unsupported, see section 1.6 of `docs/MOBILE.en.md`). Code mod sources still compile against this API, then convert to a DEX jar using `sheep-cli mobile pack-mod`; `game` in `mod.json` should be `aoh3-android-*`, and `"dependencies": {"sheep.api": "^0.9.0"}` may be declared (automatically satisfied at runtime). **See [PLATFORMS.en.md](PLATFORMS.en.md) for the platform capability matrix**; the function table webpage is at `site/sheep-api/index.html`; see `docs/MOBILE.en.md` for details.

`sheep-api` uses a three-layer structure similar to Fabric:

```text
sheep-loader (Agent)     loader core, unified class loading, SpongePowered Mixin, version adaptation, data overrides, core hooks
Mod Mixins               any mod can directly use @Mixin to modify game bytecode
sheep-api (mod)          ordinary mod, id sheep.api: events, game access, actions, content lookup, UI API
```

`sheep-api.jar` is automatically copied by the installer to `sheep-mod/sheep-api.jar`, and participates in dependency resolution and load order like an ordinary mod. Mods using the API declare in `mod.json`:

```json
"dependencies": { "sheep.api": "^0.9.0" }
```

---

## 1. Loader entrypoint and Mixin

### 1.1 `ModInitializer` (`sheep.loader.api`)

```java
public final class MyMod implements sheep.loader.api.ModInitializer {
    @Override
    public void onLoad(sheep.loader.api.LoaderContext ctx) throws Exception {
        ctx.logger().info("loading " + ctx.mod().id());
        ctx.runOnMainThread(() -> { ... });
    }
}
```

`mod.json`:

```json
{
  "schema": 2,
  "id": "example.my_mod",
  "version": "1.0.0",
  "loaderApi": "^0.9.0",
  "game": ["aoh3-win32-*"],
  "dependencies": { "sheep.api": "^0.9.0" },
  "entrypoints": { "main": "com.example.MyMod" },
  "mixins": ["example.my_mod.mixins.json"]
}
```

`LoaderContext` provides: `mod()`, `logger()`, `configDir()` (dedicated directory `sheep-mod/.sheep/config/<modId>/`), `loader()`, `isMainThread()`, `runOnMainThread()`, `isModLoaded(id)`, `modInfo(id)`, `readResource(relativePath)` / `hasResource(relativePath)` (read-only access to resources inside this mod's jar/directory, avoiding resource name conflicts between mods).

Load order: parse/validate mods → append code mod jars to the system class loader → start Mixin and register all Mixin configs → register the composite Transformer (core hooks → Mixin) → execute all `ModInitializer.onLoad` in load order → build data/resource overlay layers.

- Entrypoints execute only after Mixin configs and entrypoint classes are registered; Mixin config or initialization failure aborts startup with the mod and logs it (no half-loaded execution).
- `game` in `mod.json` supports exact adapter IDs, `*`, and prefix wildcards (such as `aoh3-win32-*`).

### 1.2 Low-level Mixin mod

No dependency on `sheep-api` is needed: declare `mixins` in `mod.json` and put the Mixin config at the jar root:

```json
{
  "required": true,
  "minVersion": "0.8",
  "package": "com.example.mixin",
  "compatibilityLevel": "JAVA_8",
  "mixins": ["ExampleLifecycleMixin"],
  "injectors": { "defaultRequire": 1 }
}
```

Supports SpongePowered Mixin 0.15.5 + Mixin 0.8.7 annotations (`@Inject`, `@Redirect`, `@ModifyArg`, `@ModifyVariable`, `@Overwrite`, `@Accessor`, `@Invoker`, etc.). Class names such as `AA_Game`, `Game_Calendar`, `MenuManager`, and `Game` in current builds are unobfuscated, so no refmap is needed.

---

## 2. sheep-api core

Entry class: `sheep.api.SheepApiMod`. After initialization, the following are available:

| API | Description |
|---|---|
| `SheepApi.events()` | Typed synchronous event bus; `on(type, listener)`, `on(type, priority, listener)`, `on(type, Dispatch.MAIN_THREAD, listener)`, `on(type, priority, dispatch, listener)`, `post(event)`; listener exceptions are isolated (removed after 5 consecutive failures) |
| `SheepApi.scheduler()` | `runOnMainThread(task)`, `submit(Callable)` / `callOnMainThread(Callable)` returning `Future`, `runLater(frames, task)`, `repeat(delay, interval, task)`, `runLaterSeconds(seconds, task)`, `repeatSeconds(...)`, `Cancellable.cancel()`, `clear()` |
| `SheepApi.configDir()` / `SheepApi.config(file)` | `sheep.api`'s own config directory/file (kept for compatibility) |
| `SheepApi.configDir(modId)` / `SheepApi.config(modId, file)` | **Per-mod isolated** config directory/file: `sheep-mod/.sheep/config/<modId>/<file>`; `modId` is validated against path traversal |
| `SheepApi.sheepHome()` | Mod root directory (usually `<gameDir>/sheep-mod`) |
| `SheepApi.isMainThread()` | Whether the current thread is the main thread |
| `SheepApi.ui()` | UI registry (see below) |
| `SheepApi.calendar()` | Calendar: `turn()`, `day()`, `month()`, `year()`, `hour()`, `gameSpeed()`, `nextDays(int)` |
| `SheepApi.game()` | `GameState`: `inMainMenu()`, `inGame()`, `currentViewId()`, `scenarioId()`, `difficultyId()`, `sandbox()`, `spectatorMode()`, `fogOfWar()`, `playerCivId()` |
| `SheepApi.playerCivilization()` / `civilizations()` / `civilization(id)` | Civilization handles; `Civilization.findByTag(tag)` / `findByName(name)` |
| `SheepApi.provinces()` / `province(id)` | Province handles; `Province.ownedBy(civId)` / `controlledBy(civId)` |
| `SheepApi.actions()` | Action API; all return `ActionResult` (see 2.3) |
| `SheepApi.hooks()` | Raw core hook subscriptions: `on(hook, listener)`, `onCancellable(hook, listener)`, `onAny(listener)`; argument arrays are copied before being passed to listeners |
| `SheepApi.content()` | Content lookup/typed wrappers (see 2.5) |
| `SheepApi.armies()` / `armiesOf(id)` / `playerArmies()` | Army lookup; `Army.findByKey(key)` |
| `SheepApi.diplomacy(civId)` / `atWar(a,b)` / `allied(a,b)` / `economy(civId)` | Diplomacy/economy reads |
| `SheepApi.resources()` | Classpath / overlay / **per-mod isolated** resource reads: `readModBytes(modId, path)`, `readModUtf8`, `modResourceExists` |
| `SheepApi.mods()` / `modInfo(id)` / `log()` | Loaded mod list/metadata and logger |
| `Localization` (`sheep.api.i18n`) | Programmatic translation registration, locale lookup (forced value → `sheep.locale` → game `SettingsManager.LANGUAGE_TAG`/`LanguageManager` → JVM locale), and `{0}` argument formatting |
| Language overlays (data layer) | A mod's `lang/*.properties` are merged by key into the game's `game/languages/Bundle*.properties`; see `LANGUAGE_FORMAT.en.md` for the format |

### 2.1 Events

`EventBus` executes synchronously on the firing thread by default; `Dispatch.MAIN_THREAD` posts listeners to the main-thread queue when fired from a non-main thread. Event arguments are copied so listeners cannot pollute each other.

#### Lifecycle and time

| Event | Trigger | Thread / Notes |
|---|---|---|
| `LoaderReadyEvent` | sheep-api initialization completes | Before the game window is created |
| `GameReadyEvent` | Mixin `AA_Game.create()V` RETURN | Main thread |
| `FrameEvent(frame)` | Mixin `AA_Game.render()V` RETURN | Main thread, every frame |
| `GameShutdownEvent` | Mixin `AA_Game.dispose()V` HEAD | On shutdown |
| `DateChangedEvent(turn, day, month, year)` | Mixin `Game_Calendar.updateDateNextTurn()V` RETURN | After the date advances |
| `MonthChangedEvent(turn)` / `YearChangedEvent(turn)` | Mixin `GameThread.updateNewMonth/Year()V` RETURN | After monthly/yearly updates |
| `TurnEndEvent(days, turn, day, month, year)` | Core hook `Game_Calendar.nextDays` HEAD | Game thread, before turn advancement |
| `TurnStartEvent(...)` | Core hook `Game_Calendar.nextDays` RETURN | Game thread, after turn advancement |
| `EconomyIncomeEvent(civId, income)` | Mixin `Game.getIncomeFromEconomy(I)F` RETURN | **Writable**: `setIncome()` / `multiply()` |
| `SaveGameEvent(before)` / `LoadGameEvent(before)` | Core hook `Save_1` / `loadAction` | Before/after save/load |
| `ScenarioLoadedEvent(tag)` / `NewGameStartedEvent(tag, playerCivId)` / `SaveLoadedEvent(tag, playerCivId, saveKey)` | Core hook | Scenario/new game/save load complete |

#### UI events

| Event | Description |
|---|---|
| `ScreenOpenEvent(id)` / `ScreenCloseEvent(id)` | Custom replacement screen activated/exited (main thread) |
| `NativeScreenChangedEvent(viewId, screenId)` | Native view ID changed; `screenId=null` when unmapped |
| `MenuOpenEvent(screen, viewId)` / `MenuCloseEvent(screen, viewId)` | Native menu switched |
| `NativeElementClickEvent(rawMenu, rawElement, index, text, type)` | **Cancellable**: `element()` returns `NativeElement`; `cancel()` prevents vanilla click handling |
| `NativeElementRightClickEvent(...)` | **Cancellable**: before the vanilla right-click action |
| `NativeElementHoverEvent(rawMenuManager, rawElement, text, type)` | When the hovered vanilla element changes (`element()==null` on leave) |

#### Cancellable (before) events

Implement `Cancellable` (`isCancelled()` / `cancel()`); after a client calls `cancel()`, the core hook returns early and prevents the original game method from executing:

| Event | Hook / game method | Fields |
|---|---|---|
| `WarDeclareEvent` | `DiplomacyManager.declareWar(int,int,boolean,List,boolean)` ENTRY | `attackerCivId()`, `defenderCivId()` |
| `BuildingQueueEvent` | `Province.addBuildingConstruction(int,int)` ENTRY | `provinceId()`, `building()`, `buildingId()` |
| `RecruitEvent` | `Civilization.recruitArmy(ArmyRecruit)` ENTRY | `civId()`, `provinceId()`, `unitId()`, `armyId()` |
| `ArmyMoveEvent` | `Civilization.newMove(int,int,String,int,boolean)` ENTRY | `civId()`, `fromProvinceId()`, `toProvinceId()`, `armyKey()`, `arg4()`, `arg5()` |
| `ProvinceOwnerChangeEvent` | `Province.setCivID_RemoveOldAddNewToCiv(int)` ENTRY | `provinceId()`, `oldCivId()`, `newCivId()` |
| `NativeElementClickEvent` | `Menu.actionElement(int)` ENTRY | Same as above |
| `NativeElementRightClickEvent` | `Menu.actionElementPPM(int)` ENTRY | Same as above |
| `AiDecisionEvent` | `AI_Manager.update_BuildInvest/update_RecruitArmy/update_RecruitGenerals/update_CoresReligion/update_MoveUnits/update_ReorganizeArmiesAtPeace(int)` ENTRY | `civId()`, `decision()`; cancelling skips that AI step |
| `PeaceTreatyEvent` | `PeaceTreaty.enforceDemands(boolean)` ENTRY | `treaty()` (`PeaceTreatyView`), `flag()`; cancelling skips enforcing the treaty |
| `EventOutcomeEvent` | `EventOption.executeOutcome(int)` ENTRY | `civId()`, `optionName()`, `rawOption()`; cancelling skips that option outcome |

#### Gameplay notification events

| Event | Trigger | Fields |
|---|---|---|
| `WarDeclaredEvent` | `declareWar` returns true | `attackerCivId()`, `defenderCivId()` |
| `PeaceMadeEvent` | `whitePeace` returns true | `warKey()` |
| `DiplomacyActionEvent` | Diplomatic treaty/alliance/access/guarantee/vassal | `action()`, `civA()`, `civB()` |
| `BuildingQueuedEvent` / `BuildingCompletedEvent` | Construction queued / building completed | `provinceId()`, `building()`, `buildingId()` |
| `BuildingCanceledEvent` | `cancelBuildingConstruction` succeeds | `provinceId()`, `arg1()`, `building()`, `buildingId()` |
| `BuildingDestroyedEvent` | `destroyBuilding` returns | `provinceId()`, `building()`, `buildingId()` |
| `RecruitQueuedEvent` | `recruitArmy` succeeds | `civId()`, `provinceId()`, `unitId()`, `armyId()` |
| `ArmyMoveOrderedEvent` | `newMove` succeeds | `civId()`, `fromProvinceId()`, `toProvinceId()`, `armyKey()`, `arg4()`, `arg5()` |
| `ProvinceControllerChangedEvent` | `Province.setOccupiedByCivID(int)` ENTRY | `provinceId()`, `oldCivId()`, `newCivId()` |
| `TechnologyResearchedEvent` | `Civilization.setTechnologyResearched(int,boolean)` RETURN | `civId()`, `techId()`, `researched()` |
| `ResearchChangedEvent` | `Civilization.setActiveTechResearch(int)` RETURN | `civId()`, `techId()` |
| `LoanTakenEvent` | `Civilization.takeLoan()` succeeds | `civId()` |
| `LoanRepaidEvent` | `Civilization.repayLoan(int)` succeeds | `civId()`, `loanIndex()` |
| `BattleStartedEvent` / `BattleEndedEvent` | `Province.startBattle()` ENTRY / `updateArmy_BattleSummary(String)` RETURN | `provinceId()`; the end event also has `armyKey()` |
| `SiegeStatusEvent` / `SiegeProgressEvent` | `ProvinceData4.setIsUnderSiege_Just(boolean)` ENTRY / `setSiegeProgress(float)` RETURN | `provinceId()`, `underSiege()` / `progress()` |
| `LawAdoptedEvent` | `LawsManager.adoptReform(int,int,int)` succeeds | `civId()`, `lawId()`, `optionId()` |
| `EventDecisionEvent` | `EventsManager.takeEventDecision(int,int,int,int)` ENTRY | `civId()`, `eventType()`, `eventId()`, `optionIndex()` |
| `EventTriggerEvent` | `Event.runTriggers(int)` RETURN | `eventId()`, `civId()`, `passed()`, `rawEvent()` |
| `AiUpdateEvent` | `AI_Manager.updateAll()` ENTRY | `rawAiManager()` (AI update batch begins) |
| `BattleCreatedEvent` | `BattleManager.addBattle(Battle)` ENTRY | `battle()` (`BattleView`: `key()/provinceId()/round()/battleWidth()`), `rawBattle()` |
| `BattleUpdateEvent` | `Battle.updateBattle()` ENTRY | Same as above; fires on every battle update tick |
| `GameHookEvent(hook, args)` | Broadcast for every core hook | `hook()`, `args()` (copy), `arg/ intArg/ longArg/ floatArg/ doubleArg/ booleanArg/ stringArg` |

Core hook name constants are also provided in `sheep.api.hook.Hooks`; `SheepApi.hooks().onAny` can observe all hooks and their raw arguments (arguments are copies).

### 2.2 Civilization/province/army/diplomacy/economy access

`Civilization`:

- Static: `find(id)`, `findByTag(tag)`, `findByName(name)`, `all()` (per-frame snapshot), `player()`
- Basic: `id()`, `name()`, `tag()`, `gold()`, `legacy()`, `manpower()`, `maxManpower()`, `monthlyIncome()`, `monthlyExpenses()`, `armyMaintenance()`, `regiments()`, `provinceCount()`, `provinces()`, `capitalProvinceId()`, `stabilityLost()`, `isAlive()`, `governmentId()`, `diplomacyPoints()`, `regimentsLimit()`, `researchPerMonth()`, `balance()`, `capital()`, `diplomacy()`, `economy()`, `atWarWith()`, `allies()`, `isAtWarWith(id)`, `isAlliedWith(id)`
- 0.9.0 technology/loans/war weariness: `researchedTechnologyCount()`, `hasTechnology(techId)`, `activeResearchId()`, `researchProgress(techId)`, `researchLevel()`, `warWeariness()`, `loansCost()`, `loanCount()`, `loans()`, `loan(index)` (`LoanInfo`)
- Mutation: `addGold(float)`, `setGold(float)`, `addManpower(double)`, `setManpower(double)`, `addDiplomacyPoints(float)`, `unwrap()`

`Province`:

- Static: `find(id)`, `all()` (per-frame snapshot), `ownedBy(civId)`, `controlledBy(civId)`
- Instance: `id()`, `ownerCivId()`, `occupiedByCivId()`, `wastelandLevel()`, `isWasteland()`, `income()`, `maintenance()`, `population()`, `baseDevelopment()`, `baseGrowthRate()`, `isCapital()`, `buildingsCount()`, `constructionCount()`, `devastation()`, `loot()`, `taxEfficiency()`, `manpowerEfficiency()`, `isUnderSiege()`, `siegeProgress()`, `name()`, `terrainId()`, `resourceId()`, `levelOfPort()`, `isSea()`, `isOccupied()`, `controllerCivId()`, `neighbors()`, `armies()`, `unwrapProvince()`
- 0.9.0 full data layer: `data()`, `data2()` … `data10()`, `populationData()`, `rawData(index)` (1–10, 11 for population data, corresponding to `lProvincesData` … `lProvincesData10`, `lProvincesPopulation`)
- Mutation: `setTaxEfficiency(float)`, `setDevastation(float)`, `setLoot(float)`

`Army`: `all()` (per-frame snapshot), `findByKey(key)`, `inProvince(id)`, `ofCiv(civId)`, `playerArmies()`, `key()`, `civId()`, `provinceId()`, `morale()`, `regiments()`, `inMovement()`, `inBattle()`, `inRetreat()`, `unwrap()`.

`Diplomacy`: `of(civId)`, `relationTo(id)`, `isAtWarWith(id)`, `isAlliedWith(id)`, `haveTruce/haveNonAggressionPact/haveMilitaryAccess/haveGuarantee/haveGuaranteeByCivID/haveDefensivePact/isRival(id)`, `atWarWith()`, `allies()`, `truces()`, `nonAggressionPacts()`, `militaryAccessPartners()`, `guarantees()`, `guaranteedBy()`, `defensivePacts()`, `rivals()`, `improvingRelations()`, `damagingRelations()`, `vassals()` (`VassalInfo`: `civId()/tributeLevel()/manpowerLevel()/canDeclareWar()/libertyDesire()`), `vassalCivIds()`, `overlordCivId()`, `isVassal()`; static `atWar(a,b)`, `allied(a,b)`, `relation(a,b)`.

`Economy`: `of(civId)`, `income()`, `expenses()`, `balance()`, `treasury()`, `armyMaintenance()`, `loansCost()`, `loansCount()`, `loans()`.

All world lookups (`Civilization.all`, `Province.all`, `Army.all`) use a per-frame snapshot cache and are automatically invalidated on lifecycle events (GameReady/Scenario/NewGame/SaveLoad/Shutdown); repeated calls within the same frame do not repeat reflection or allocations.

### 2.3 Action API (0.9.0: `ActionResult`)

All methods of `SheepApi.actions()` return `sheep.api.action.ActionResult`: `ok()`/`isSuccess()`, `action()`, `reason()`, `error()`, `toString()`. Failure reasons (unknown id, not on the main thread, game rejected, method missing, underlying exception) are logged to the mod log; **call only on the main thread**, otherwise a failure is returned instead of corrupting game state.

Provided actions:

- Time: `setGameSpeed(float)` (automatically clamped to `GAME_SPEED_MIN..MAX`), `pauseGame()`, `resumeGame()`, `advanceDays(int)`
- Economy/province: `addGold/setGold/addManpower`, `setTaxEfficiency/setDevastation/setLoot`, `addBuildingConstruction(provinceId, building, buildingId)`, `cancelBuildingConstruction(provinceId, arg1, building, buildingId)`, `completeBuilding`, `destroyBuilding`, `setProvinceOwner`, `setProvinceController`, `setWasteland`
- Diplomacy: `declareWar`, `makePeace`, `addAlliance/removeAlliance`, `addTruce/removeTruce`, `addNonAggressionPact/removeNonAggressionPact`, `addMilitaryAccess/removeMilitaryAccess`, `addGuarantee/removeGuarantee`, `addVassal/removeVassal`, `setRelation`, `setVassalTributeLevel`, `setVassalManpowerLevel`, `setVassalCanDeclareWar`
- Military: `recruitArmy(provinceId, unitId, armyId, toArmyKey)`, `moveArmy(civId, from, to, armyKey, arg4, arg5)` / `moveArmy(armyKey, toProvinceId)`, `disbandArmy(armyKey)`, `cancelAllRecruits(civId)`, `moveCapital`
- Internal affairs/technology/loans: `setGovernmentId`, `setStabilityLost`, `setActiveResearch(civId, techId)`, `takeLoan(civId)`, `repayLoan(civId, loanIndex)`, `setWarWeariness(civId, value)`

### 2.4 Raw arbitrary access and generic hooks

```java
Object gameThread = Raw.gameThread();
boolean playing = (Boolean) Raw.get(gameThread, "play");
Raw.set(gameThread, "play", Boolean.FALSE);

Object val = Raw.callStatic(Raw.CALENDAR, "getCurrentDate");
Object recruit = Raw.create("aoc.kingdoms.lukasz.map.army.ArmyRecruit", 1, 2, 3, "");

Hooks.Subscription sub = SheepApi.hooks().onAny((hook, args) -> { ... });
Hooks.Subscription cancel = SheepApi.hooks().onCancellable(Hooks.WAR_DECLARE_BEFORE, (hook, args) -> {
    return true; // cancel war declaration
});
```

- `Raw` throws an `IllegalStateException` with the target/arguments on failure; use `getStaticSafe`, `callStaticSafe`, `callSafe` for fault-tolerant access.
- `Raw` and `GameReflect` automatically search superclass members and support primitive/wrapper argument matching.
- `GameHookEvent` broadcasts every core hook automatically; both `args()` and the arrays received by `Hooks` listeners are copies.

### 2.5 Typed content lookup

`SheepApi.content()` (`ContentLookup`):

- Raw tables: `buildings()`, `technologies()`, `events()`, `eventsScenario()`, `eventsGlobal()`, `eventsSiege()`, `eventsGlobalScenario()`, `eventsSiegeScenario()`, `civilizations()`, `provinces()`, `provinceData()`…`provinceData10()`, `provincePopulation()`, `laws()`, `unitTypes()`, `armiesRaw()`, `governmentsRaw()`, `religionsRaw()`, `scenariosRaw()`, generic `list(className, field)` / `map` / `object` / `field` / `call`.
- Typed wrappers and lookup by id/tag:
  - `buildingTypes()` / `buildingById(int)` → `BuildingType` (`id()`, `name()`, `names()`, `groupId()`, `costGold()`, `maintenanceCost()`, `constructionTime()`, `requiredTechIds()`, `requiredGovernmentId()`, `requiredReligionId()`, `raw()`)
  - `technologyTypes()` / `technologyById(int)` → `TechnologyType` (`index()`, `gameId()`, `name()`, `researchCost()`, `requiredTech()`, `requiredTech2()`, `repeatable()`, `unlocksNukes()`)
  - `eventDefinitions()` / `eventById(String)` → `EventDefinition` (`id()`, `title()`, `description()`, `missionDescription()`, `popUp()`, `onceOnly()`, `showInMissions()`, `options()`)
  - `governments()` / `governmentById(int)` → `GovernmentType` (`id()`, `name()`, `extraTag()`, `groupId()`, `requiredTechnology()`, `tribal()`, `cityState()`)
  - `religions()` / `religionById(int)` → `ReligionType` (`id()`, `name()`, `icon()`, `groupId()`, `tribal()`)
  - `lawTypes()` / `lawById(int)` → `LawType` (`id()`, `title()`, `lawNames()`)
  - `unitTypeList()` / `unitTypeById(int)` → `UnitType`; `armyTypes()` / `armyType(group, index)` → `ArmyType` (`name()`, `imageId()`, `unitLevel()`, `attack()`, `defense()`, `movementSpeed()`, `cost()`, `maintenanceCost()`, `recruitmentTime()`, `requiredTechId()`)
  - `scenarios()` / `scenarioByTag(String)` → `ScenarioInfo` (`tag()`, `name()`, `author()`, `civs()`, `age()`, `year()`, `month()`, `day()`, `campaign()`)
- All wrapper classes extend `ContentObject`: `raw()`, `field(name)`, `intField`, `floatField`, `doubleField`, `booleanField`, `stringField`, `call`, `callSafe`, usable to read fields not directly exposed.

---

## 3. UI API (`sheep.api.ui`)

Built on the game's bundled libGDX Scene2D (1.10.0 in the Steam build, 1.13.0 in 2024 builds; the API uses 1.10.0 as its compile baseline); logical viewport **1920×1080** (`FitViewport`).

### 3.1 HUD / overlays / modal layer

- `UiLayer`: `HUD` → `WINDOW` → `MODAL` → `TOOLTIP` → `DEBUG`.
- `addOverlay(id, layer, UiOverlay)`, `removeOverlay(id)`, `hasOverlay(id)`, `overlayIds()`; when a `MODAL` layer overlay exists, vanilla input is blocked.
- `UiKit` widgets: `label`, `mutedLabel`, `title`, `button`, `column`, `panel`, `textField`, `checkBox`, `progressBar`, `slider`, `selectBox`, `scrollPane`, `window`, `skin`, `theme`, `color`.
- Dialogs: `showModalDialog(title, message, okText, onOk)`, `showConfirmDialog(title, message, okText, cancelText, onOk, onCancel)`, `showInputDialog(title, message, initialText, hint, okText, Consumer<String> onSubmit)`, all returning an overlay id.
- `toast(message)` / `toast(message, frames)` auto-dismissing notifications.
- `UiTheme` colors/padding/fonts: `background`, `panel`, `panelBorder`, `text`, `mutedText`, `accent`, `button`, `buttonHover`, `buttonPressed`, `danger`, `pad`, `fontPath`, `fontSize`, `useDefaultCjkFont(size)`, `useFont(path,size)` (effective when set before the first UI frame).
- `FontManager`: `loadFont`, `loadFontHandle`, `loadDefaultCjkFont`, `loadClasspathFont` (cache hits no longer leak streams).

### 3.2 Full screen replacement and complete ScreenIds

- `Ui.screens()`: `replace(ScreenId, UiScreenFactory|UiScreen)`, `restore(id)`, `isReplaced(id)`.
- `ScreenIds` now maps **all 165 public int view fields of Steam `MenuManager`**, and provides dynamic lookup via `ScreenIds.byNativeField("FIELD")`; new fields missing from older 2024 builds are safely ignored at runtime.
- When a replacement screen is active, Mixin suppresses vanilla rendering/input; `UiScreen.captureAllInput()` controls whether all input is captured; after the replacement is cancelled, the vanilla screen is restored.

### 3.3 Safe vanilla UI bridging

- `NativeUi.currentScreen()`, `activeMenus()`, `topMenu()`, `allElements()`.
- **Safe mutation queue (0.9.0)**: `NativeUi.enqueue(Runnable)` defers modifications to native menus/elements to the next frame boundary (main thread), avoiding modifying lists during vanilla rendering/iteration; `NativeUi.queuedMutations()` shows the pending count. It is recommended to put all `NativeMenu.add/remove/clear` and element text/layout modifications inside `enqueue`.
- `NativeMenu`: `unwrap()`, `isVisible()/setVisible()`, `size()`, `element(i)`, `elements()`, `set(i, raw)`, `add(raw)`, `remove(i)`, `clear()`.
- `NativeElement`: `unwrap()`, `type()`, `x/y/width/height`, `setPosition`, `setSize`, `isVisible/setVisible`, `isClickable/setClickable`, `text/setText`, `textToDraw()`, `setText2`, `isHovered`, `current/setCurrent`, `checkboxState/setCheckboxState`, `click()`, `rightClick()`, `value1/value2`, `setMin/setMax/updateSlider`, `updateHovered()`, `rawField/setRawField/hasNativeMethod`.
- Typed wrappers: `NativeElement.wrap(raw)` returns `NativeButton` (`isCheckboxButton()`, `setCheckbox(boolean)`), `NativeText` (`textToDraw()`), `NativeSlider` (`value1/value2`, `setMin/setMax/updateSlider`).
- Events: `NativeElementClickEvent` (cancellable), `NativeElementRightClickEvent` (cancellable), `NativeElementHoverEvent`.
- **Native menu button injection (0.9.0)**:
  - Persistent registration: `NativeUi.Registration reg = NativeUi.addButton(ScreenIds.MAIN_MENU, "mymod.menu", "My Button", x, y, width, height, () -> { ... });`; the button is implemented by an ASM-generated `Button` subclass at runtime, injected into the top native menu via `NativeUi.enqueue` when the target native screen opens; `reg.close()` / `NativeUi.removeButton(id)` unregisters it and removes it from the current menu.
  - Manual injection: `NativeMenu menu = NativeUi.topMenu(); menu.addButton("My Button", x, y, width, height, () -> {...});` (call on the main thread, or inside `NativeUi.enqueue(...)`).
  - Coordinates/sizes use the game's native menu pixel space; the default font is `CFG.FONT_BOLD` and the default height is `CFG.BUTTON_HEIGHT` (passing 0 or a negative width/height uses defaults). Callbacks execute on the main thread.

### 3.4 Keybindings, main menu buttons, and Mod Settings pages (0.9.0)

```java
// Global keybindings (fired on the main thread; use com.badlogic.gdx.Input.Keys constants)
Ui.keybindings().bind(Input.Keys.F8, () -> Ui.toast("F8 pressed"));
Keybindings.Binding binding = Ui.keybindings().bind("mymod.toggleHud", Input.Keys.F9, () -> { ... });
binding.close();

// Main menu toolbar button (shown only in the vanilla main menu)
Ui.menuButtons().add("mymod.about", "My Mod", () -> Ui.toast("Hello from My Mod"));

// Mod Settings page: automatically appears in the "Mod Settings" hub on the main menu toolbar
Ui.settings().register("com.example.mymod", "My Mod Settings", new SettingsPage() {
    @Override public Actor createActor(UiContext ctx) {
        Table panel = ctx.kit().panel();
        ModConfig cfg = SheepApi.config("com.example.mymod", "config.json");
        CheckBox box = ctx.kit().checkBox("Enable feature", cfg.getBoolean("enabled", true), v -> {
            cfg.set("enabled", v).save();
        });
        panel.add(box).left();
        return panel;
    }
});
Ui.settings().open(); // open the settings hub directly (main thread)
```

- `Keybindings`: `bind(keyCode, action)`, `bind(id, keyCode, action)`, `unbind(keyCode)`, `unbind(id)`, `clear()`, `boundKeys()`.
- `MenuButtons`: `add(id, label, onClick)`, `remove(id)`, `ids()`; returns a closable subscription.
- `ModSettings`: `register(modId, title, SettingsPage)`, `unregister(modId)`, `modIds()`, `open()`; calls `SettingsPage.dispose()` when a page closes/is replaced.

### 3.5 In-game Mod Manager (0.9.0)

- Press **F10**, click the **Mod Manager** button in the **Sheep** toolbar at the bottom-left of the main menu, or call `SheepApi.ui().openModManager()` to open the built-in management panel.
- The panel shows loader/API/adapter versions, the `sheep-mod` path, currently installed mods (id, version, name, source package, loaded state), and recent lines from `latest.log`.
- Mods can be checked/unchecked directly (`sheep.api` is locked enabled); changes are written to the `disabled` array in `sheep-mod/config.json` while preserving `order` and other keys, **taking effect on the next launch**. `Ui.closeModManager()` / `Ui.isModManagerOpen()` provide programmatic control.
- The main menu **Sheep** toolbar always includes the built-in Mod Manager button, along with registered `Ui.menuButtons()` and `Ui.settings()` entries.
- 0.9.0 enhancements: each mod has **Up/Dn** buttons to adjust load order (written to `config.json.order`); the log area has a filter box (filters `latest.log` by text); and there is a **Self-Test** button that runs built-in self-tests and writes `.sheep/reports/selftest-report.json`; **Reload Data** / **Reload Scripts** hot-reload overlays and scripts/rules (in development mode `SHEEP_DEV=1`, these are also bound to F11/F12).
- `SheepApi` additions: `runSelfTest()`, `reloadData()`, `reloadScripts()`, `reloadRules()`, `isDevMode()`; `LoaderContext` additions: `reloadData()` / `isDevMode()` (default implementations, compatible with old loaders).

---

### 3.6 Script mods (JavaScript, 0.9.0)

- Declare `"scripts": ["scripts/main.js"]` in `mod.json` (paths relative to the mod root), and put script files under the mod's `scripts/` directory; `sheep-api` loads them at initialization (before `LoaderReadyEvent`) using Nashorn from JRE 8 (the mobile side does not support scripts).
- Scripts are bound to the `Sheep` facade: `Sheep.on(eventName, fn)`, `onHook`, `onCancellableHook`, `scheduleFrames/Seconds`, `repeatFrames/Seconds`, `config`, `actions()`, `content()`, `ui()`, `playerCivilization()`, etc.; supports all typed event names and cancelling via `e.cancel()`.
- The script `scripts/` directory does not count as an overlay target; script loading/listener exceptions are logged as `[script:<modId>:<file>]` and that script is disabled without affecting ordinary mods.
- For full documentation, event name lists, and examples, see [SCRIPTING.en.md](SCRIPTING.en.md); source examples live in the repository's `examples/example-script-mod/` (not included in release packages).
- 0.9.0: the JS engine is not started when there are no script mods (lazy loading); `"scriptSandbox": true` enables a Nashorn ClassFilter allow-list sandbox; `SheepApi.reloadScripts()` hot-reloads scripts (old listeners are released).
- **Declarative JSON rules (0.9.0)**: `"rules": ["rules/main.json"]` in `mod.json` is loaded by `RuleEngine` and supports event names, field conditions (`eq/ne/gt/gte/lt/lte/contains/in/truthy`), `chance`, `cancel`, and actions such as `addGold/setRelation/declareWar/toast/log`; see [RULES.en.md](RULES.en.md) for the format and `examples/example-rules-mod/` for a source example.

---

## 4. Config, resources, localization

- **Per-mod config**: `SheepApi.config(modId, "config.json")` or `ModConfig.load(ctx.configDir(), "config.json")`; `ModConfig` supports `getString/getInt/getLong/getDouble/getBoolean/set/save/trySave`. `save()` now throws `IllegalStateException` on I/O failure (`trySave()` returns false) instead of silently losing config.
- **Per-mod resources**: `ctx.readResource(path)` (`LoaderContext`) or `SheepApi.resources().readModBytes(modId, path)` / `readModUtf8` / `modResourceExists`; absolute paths and `..` are rejected. Old classpath read interfaces remain, but use the per-mod interfaces for resources with the same name across mods.
- **Localization**: `Localization.currentLocale()` automatically detects the game's current language (`SettingsManager.LANGUAGE_TAG` / the game `LanguageManager`'s bundle locale), and can be overridden with `setLocale` or `-Dsheep.locale`; `register(locale,key,value)`, `registerAll(locale,map)`, `format(key,args...)`.
- **Text formatting**: `TextFormat.number(double)` consistently uses `Locale.ROOT` and a ThreadLocal `DecimalFormat`; `compact(double)` remains stable.

---

## 5. Example mods and documentation

- Release packages **do not include** example/test mods, and the installer does not install them; the following examples live only in the source repository's `examples/` modules for development and testing:
  - `examples/example-code-mod` (depends on `sheep.api`): uses per-mod `config.json`, logs lifecycle/economy/cancellable war-declaration events, adds a custom HUD overlay; when `SHEEP_EXAMPLE_CUSTOM_MENU=1` is set, enables an experimental custom main menu replacement.
  - `examples/example-mixin-mod` (does not depend on `sheep.api`): desktop-only Mixin mod.
  - `examples/example-mobile-mixin`: Android Mixin subset example that can be translated automatically by `pack-mod` (`AA_Game.create()V` RETURN).
  - `examples/example-data-mod`: overlay JSON patch example.
- Common task snippets are in [API_COOKBOOK.en.md](API_COOKBOOK.en.md).

---

## 6. Offline validation

- `HookTransformerTest` performs ASM transformations on the **22 target classes** of the three supported builds (2024-10-21 / 2024-10-25 `aoh3.exe` and 2026-12-19 Steam `game.jar`) and validates them with `CheckClassAdapter`.
- `AdapterGeneratorTest` verifies that all **22 target classes / 67 hooks** of the three builds are matched.
- `GameContractTest` uses ASM to read class files from the three builds and verifies all hardcoded class/field/method signatures in the API exist (including all `ScreenIds` fields, content table classes, Diplomacy/Vassal, technology/loans, battle/siege/law/event decision, etc.).
- All of the above are offline static checks; they **do not automatically launch the game**; real-device interaction is still verified manually by users. See [TESTING.en.md](TESTING.en.md) for the full checklist.
- `sheep-installer.jar report` (or GUI "Export report") generates a diagnostic zip containing environment/status/doctor/overlay/mod inventory/log tails/adapter summary; since 0.9.0 it also includes `workshop.txt`, recovery state (`recovery.json`/`recovery-needed`), backup state, and `reports/selftest-report.json`. `preflight` dry-runs overlays, checks load-order conflicts and JSON overlay result syntax, and outputs OverlayEngine diagnostics.
- 0.9.0 toolchain: `new-mod`, `install-mod`, `registry-install`, `import-workshop`, `keygen`, `sign-mod`, `verify-mod`, `portable`, `rollback`. See `README.en.md` for details.

## 7. Known limitations

- `Actions` and some read methods still call game methods via reflection; when game updates change signatures, adapters or the API need updating, and `GameContractTest` catches signature drift early.
- Events currently cover lifecycle, time, economy, diplomacy, construction, recruitment, movement, province ownership/control, technology, loans, battle creation/update/start/end, siege status/progress, laws, event decisions/triggers/outcomes, AI updates and 6 AI decision steps, and before peace treaty enforcement; battle unit internal damage resolution, more AI sub-decisions, and per-item event condition evaluation can still be added via Mixin/future hooks.
- Native UI settings pages are still custom Scene2D toolbars/settings hubs; native button injection supports `Button` subclasses (`NativeUi.addButton` / `NativeMenu.addButton`), while other native controls (checkboxes/sliders/text fields) are still best handled with custom Scene2D overlays or Mixin extensions. Native element operations should still use `NativeUi.enqueue` to run at main-thread frame boundaries.
- Hot reload covers data/language overlays, scripts, and declarative rules (`reloadData`/`reloadScripts`); Java class bytecode and Mixin do not support runtime hot replacement and require restarting the game.

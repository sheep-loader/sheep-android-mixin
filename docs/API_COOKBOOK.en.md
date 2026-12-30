[中文](API_COOKBOOK.md) | [English](API_COOKBOOK.en.md)

# Sheep API Cookbook (0.9.0)

All snippets below assume the mod depends on `"sheep.api": "^0.9.0"` in `mod.json` and registers in `ModInitializer.onLoad(LoaderContext ctx)`.

## 1. Per-mod isolated config

```java
ModConfig cfg = SheepApi.config(ctx.mod().id(), "config.json");
boolean enabled = cfg.getBoolean("enabled", true);
if (!cfg.data().containsKey("enabled")) {
    cfg.set("enabled", true).set("interval", 120).save();
}
```

- The file is located at `sheep-mod/.sheep/config/<modId>/config.json`.
- `SheepApi.config("config.json")` is only for `sheep.api`'s own config; other mods should not use it.
- `save()` throws `IllegalStateException` on failure; use `trySave()` if you do not want to handle exceptions.

## 2. Reading this mod's resources (no longer conflicts with other mods)

```java
byte[] icon = ctx.readResource("assets/icon.png");       // this mod's jar/directory only
String json = new String(ctx.readResource("data/table.json"), StandardCharsets.UTF_8);

// Or read a specific mod via ResourceManager (including public resources of other mods)
String other = SheepApi.resources().readModUtf8("some.other.mod", "lang/en.properties");
```

## 3. Cancellable events (before hooks)

```java
SheepApi.events().on(WarDeclareEvent.class, e -> {
    if (e.attackerCivId() == SheepApi.game().playerCivId()
            && SheepApi.civilization(e.defenderCivId()).tag().equals("ZZZ")) {
        e.cancel(); // prevent this war declaration
        SheepApi.ui().toast("Alliance treaty forbids this war");
    }
});

SheepApi.events().on(BuildingQueueEvent.class, e -> {
    if (!allowed(e.provinceId(), e.building())) e.cancel();
});
SheepApi.events().on(RecruitEvent.class, e -> { if (e.unitId() == 99) e.cancel(); });
SheepApi.events().on(ArmyMoveEvent.class, e -> { if (forbidden(e)) e.cancel(); });
SheepApi.events().on(ProvinceOwnerChangeEvent.class, e -> { if (locked(e.provinceId())) e.cancel(); });
SheepApi.events().on(NativeElementClickEvent.class, e -> {
    if ("Quit".equals(e.text())) e.cancel();
});
```

## 4. Listening to gameplay events

```java
SheepApi.events().on(BattleStartedEvent.class, e -> log("battle in " + e.provinceId()));
SheepApi.events().on(SiegeProgressEvent.class, e -> log("siege " + e.progress()));
SheepApi.events().on(TechnologyResearchedEvent.class, e -> log("tech " + e.techId()));
SheepApi.events().on(LawAdoptedEvent.class, e -> log("law " + e.lawId()));
SheepApi.events().on(EventDecisionEvent.class, e -> log("option " + e.optionIndex()));
SheepApi.events().on(LoanTakenEvent.class, e -> log("loan civ=" + e.civId()));

// Use Dispatch.MAIN_THREAD to switch game-thread events back to the main thread (e.g. for UI changes)
SheepApi.events().on(TurnEndEvent.class, Dispatch.MAIN_THREAD, e -> {
    SheepApi.ui().toast("Turn end: " + e.year() + "-" + e.month() + "-" + e.day());
});

// Generic observation of any current/future core hook
SheepApi.hooks().onAny((hook, args) -> { ... });
Hooks.Subscription cancelSub = SheepApi.hooks().onCancellable(Hooks.WAR_DECLARE_BEFORE, (hook, args) -> {
    return shouldVeto(args);
});
```

## 5. Action API and error handling

```java
ActionResult r = SheepApi.actions().addGold(playerId, 500f);
if (!r.ok()) {
    SheepApi.log().warn("addGold failed: " + r.reason());
}
SheepApi.actions().takeLoan(playerId).reason();
SheepApi.actions().setActiveResearch(playerId, 12);
SheepApi.actions().declareWar(a, b).ok();
SheepApi.actions().setVassalTributeLevel(lord, vassal, 2);
```

- All actions must be called on the main thread; otherwise they return `ok=false, reason="must be called on the game main thread"`.
- `cancelAllRecruits` now returns `ok=true` only when the game method call actually succeeds.

## 6. Main-thread scheduling

```java
// Post from a background thread and wait for the result (do not block the game thread waiting for the main thread)
Future<Integer> f = SheepApi.scheduler().callOnMainThread(() -> SheepApi.provinces().size());
// Execute immediately on the main thread
int n = SheepApi.scheduler().submit(() -> SheepApi.provinces().size()).get();

SheepApi.scheduler().runLaterSeconds(2.5, () -> SheepApi.ui().toast("2.5s later"));
SheepApi.scheduler().repeatSeconds(1.0, 5.0, this::pollSomething);
```

## 7. Typed content lookup

```java
ContentLookup content = SheepApi.content();

BuildingType farm = content.buildingById(3);
if (farm != null) log(farm.name() + " cost lvl0=" + farm.costGold()[0]);

TechnologyType tech = content.technologyById(7);
TechnologyType byIndex = content.technologyTypes().get(7);
log(tech.name() + " cost=" + tech.researchCost());

EventDefinition ev = content.eventById("my_event_id");
for (ScenarioInfo s : content.scenarios()) {
    if ("1440".equals(s.tag())) log(s.name() + " by " + s.author());
}
GovernmentType gov = content.governmentById(SheepApi.playerCivilization().governmentId());
ReligionType rel = content.religionById(0);
LawType law = content.lawById(1);
ArmyType unit = content.armyType(0, 0);
```

`ContentObject` also provides `field(name)`, `intField/floatField/booleanField/stringField`, `call/callSafe` for accessing unwrapped fields.

## 8. Civilization / province / diplomacy / army

```java
Civilization civ = SheepApi.playerCivilization();
civ.warWeariness();
civ.hasTechnology(4);
civ.loans().size();
for (LoanInfo loan : civ.loans()) log(loan.remainingValue() + " due turn " + loan.expiresTurn());

Province p = SheepApi.province(10);
Object raw5 = p.data5();          // ProvinceData5..10 + populationData()
for (Province mine : Province.ownedBy(civ.id())) { ... }

Diplomacy d = civ.diplomacy();
for (VassalInfo v : d.vassals()) log(v.civId() + " tribute=" + v.tributeLevel());
int lord = d.overlordCivId();
d.rivals(); d.defensivePacts(); d.guaranteedBy();

Army army = Army.findByKey("some-key");
if (army != null) SheepApi.actions().moveArmy(army.key(), 42);
```

## 9. UI: keybindings, buttons, settings pages, dialogs

```java
Ui ui = SheepApi.ui();

ui.keybindings().bind(Input.Keys.F8, () -> ui.toast("F8"));
ui.menuButtons().add("mymod.about", "My Mod", () -> ui.toast("Hello!"));

ui.settings().register(ctx.mod().id(), "My Mod Settings", new SettingsPage() {
    @Override public Actor createActor(UiContext c) {
        ModConfig cfg = SheepApi.config(ctx.mod().id(), "config.json");
        Table panel = c.kit().panel();
        panel.add(c.kit().title("My Mod")).left().row();
        panel.add(c.kit().checkBox("Enabled", cfg.getBoolean("enabled", true), v ->
                cfg.set("enabled", v).save())).left().row();
        panel.add(c.kit().button("Reset", () -> {
            c.kit().showConfirmDialog("Reset", "Restore defaults?", "Reset", "Cancel",
                    () -> { cfg.set("enabled", true).save(); },
                    null);
        })).left().row();
        return panel;
    }
});
```

> `UiKit`/`UiContext` are only available after the first UI frame; obtain them via `ctx.kit()` in `UiOverlay.createActor`, `SettingsPage.createActor`, or a main-thread callback after `GameReadyEvent`.

## 10. Safe modification of vanilla UI

```java
NativeUi.enqueue(() -> {
    NativeMenu menu = NativeUi.topMenu();
    if (menu == null) return;
    for (NativeElement el : menu.elements()) {
        if (el.text().contains("Continue")) el.setText("Continue [mod]");
    }
});

NativeUi.enqueue(() -> {
    // NativeMenu.add/remove/set/clear can also go here
});

SheepApi.events().on(NativeElementHoverEvent.class, e -> {
    if (!e.isNone()) log("hover " + e.text());
});
SheepApi.events().on(NativeElementRightClickEvent.class, e -> {
    if ("Province".equals(e.text())) e.cancel();
});
```

Do not modify native lists/elements directly during game rendering or inside the vanilla `actionElement` iteration; `NativeUi.enqueue` defers execution to the next frame's `UiRuntime.onFrame` (a safe main-thread boundary).

## 11. Localization

```java
Localization.register("cn_sp", "mymod.greet", "Greetings, {0}!");
Localization.register("mymod.greet", "Hello, {0}!");
String msg = Localization.format("mymod.greet", civ.name());
String locale = Localization.currentLocale(); // automatically reads the game's current language
```

## 12. Large gameplay hooks: AI / battles / peace treaties / events (0.9.0)

```java
// Prevent a civilization's AI recruitment step
SheepApi.events().on(AiDecisionEvent.class, e -> {
    if (e.civId() == 5 && "recruit_army".equals(e.decision())) e.cancel();
});

// AI batch starts
SheepApi.events().on(AiUpdateEvent.class, e -> log("AI update starts"));

// Battle creation and per-tick updates
SheepApi.events().on(BattleCreatedEvent.class, e -> {
    BattleView b = e.battle();
    log("battle created in province " + b.provinceId() + " key=" + b.key());
});
SheepApi.events().on(BattleUpdateEvent.class, e -> {
    if (e.battle().round() == 3) { ... }
});

// Inspect/veto before a peace treaty is enforced
SheepApi.events().on(PeaceTreatyEvent.class, e -> {
    PeaceTreatyView t = e.treaty();
    if (t.vassalization() && t.civB() == SheepApi.game().playerCivId()) e.cancel();
});

// Event trigger evaluation result / before an option outcome executes
SheepApi.events().on(EventTriggerEvent.class, e -> {
    log("event " + e.eventId() + " passed=" + e.passed());
});
SheepApi.events().on(EventOutcomeEvent.class, e -> {
    if ("forbidden_option".equals(e.optionName())) e.cancel();
});
```

## 13. Native menu button injection (0.9.0)

```java
// Persistent button: injected into the top native menu every time the main menu opens
NativeUi.Registration reg = NativeUi.addButton(
        ScreenIds.MAIN_MENU, "mymod.menu",
        "My Mod Panel", 40, 980, 320, 48,
        () -> SheepApi.ui().toast("Native button clicked"));
// When no longer needed
reg.close(); // or NativeUi.removeButton("mymod.menu")

// Immediately add a button to the current top native menu (main thread; using NativeUi.enqueue is recommended)
NativeUi.enqueue(() -> {
    NativeMenu menu = NativeUi.topMenu();
    if (menu != null) {
        menu.addButton("Quick Action", 1600, 40, 260, 44, () -> { ... });
    }
});
```

Coordinates/width/height are in the game's native menu pixel coordinates; passing 0 for width/height uses defaults. The generated button is a `Button` subclass, and callbacks execute on the main thread.

## 14. Script mods (JavaScript)

```json
{
  "schema": 2,
  "id": "example.my_script",
  "version": "1.0.0",
  "loaderApi": "^0.9.0",
  "game": ["aoh3-win32-*"],
  "dependencies": { "sheep.api": "^0.9.0" },
  "scripts": ["scripts/main.js"]
}
```

`scripts/main.js`:

```javascript
Sheep.on("warDeclare", function (e) {
    var p = Sheep.playerCivilization();
    if (p !== null && e.attackerCivId() === p.id()) e.cancel();
});
Sheep.scheduleSeconds(2, function () { Sheep.ui().toast("2s later"); });
```

See [SCRIPTING.en.md](SCRIPTING.en.md) for complete event names, `Sheep` facade methods, and security notes.

## 15. Self-test, hot reload, and declarative rules (0.9.0)

```java
// Run the built-in self-test (writes sheep-mod/.sheep/reports/selftest-report.json)
SelfTest.Result result = SheepApi.runSelfTest();
result.ok();
result.reportPath();

// Hot reload in development mode (-Dsheep.dev=true / SHEEP_DEV=1)
SheepApi.reloadData();     // rebuild JSON/language/file overlays
SheepApi.reloadScripts();  // release old scripts/rules and reload
SheepApi.reloadRules();    // reload only declarative rules
```

Declarative rules (no Java/JS needed; see [RULES.en.md](RULES.en.md) for details):

```json
{
  "rules": [
    {
      "id": "reward-player",
      "on": "turnStart",
      "when": { "turn": { "gte": 10 } },
      "do": [
        { "action": "log", "message": "turn {event.turn} year {event.year}" },
        { "action": "addGold", "civ": "$player", "amount": 50 }
      ]
    },
    {
      "id": "stop-ai-recruit",
      "on": "aiDecision",
      "when": { "civId": 5, "decision": "recruit_army" },
      "cancel": true,
      "do": []
    }
  ]
}
```

Script sandbox: add `"scriptSandbox": true` to `mod.json`; `Java.type` in scripts only allows basic `java.lang` types and basic `java.util` collections, while the `Sheep` facade remains available as usual.

## 16. Using Mixin directly (optional)

When you need to modify bytecode not covered by the API, you can still provide a Mixin config in the same mod; the `sheep-api` event system and Mixin can coexist. See section 1.2 of `docs/API.en.md`.

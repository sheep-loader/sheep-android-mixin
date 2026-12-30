[中文](RULES.md) | [English](RULES.en.md)

# Sheep Declarative Rules (JSON, 0.9.0)

If you do not want to write Java or JavaScript, you can still implement gameplay changes with JSON rules: a rules mod is an ordinary data mod that declares `rules` in `mod.json`; `sheep-api` reuses the event bus and registers listeners before `LoaderReadyEvent`.

Source examples are in `examples/example-rules-mod/` (source repository only; release packages do not include example mods).

## 1. mod.json

```json
{
  "schema": 2,
  "id": "example.my_rules",
  "version": "1.0.0",
  "loaderApi": "^0.9.0",
  "game": ["aoh3-win32-*"],
  "dependencies": { "sheep.api": "^0.9.0" },
  "rules": ["rules/main.json"]
}
```

- `rules` (or `ruleFiles`) is an array of rule files or a single string; paths are relative to the mod root, and absolute paths and `..` are rejected.
- Rule files, like script files, do not become overlay targets; placing them under `rules/` is recommended.
- Rules are loaded in mod load order; an exception in a single rule/action only logs a `[rules:<mod>:<file>]` line and does not affect other rules or mods.

## 2. Rule file format

```json
{
  "rules": [
    {
      "id": "reward-player",
      "on": "turnStart",
      "chance": 1.0,
      "cancel": false,
      "when": {
        "turn": { "gte": 10 },
        "civId": [1, 2, 3],
        "decision": { "contains": "recruit" }
      },
      "do": [
        { "action": "log", "message": "turn {event.turn} year {event.year}" },
        { "action": "toast", "message": "Turn {event.turn}: reward!" },
        { "action": "addGold", "civ": "$player", "amount": 100 },
        { "action": "setRelation", "civA": "$event.civA", "civB": "$event.civB", "value": 10 }
      ]
    }
  ]
}
```

Fields:

| Field | Description |
|---|---|
| `id` | Rule name (for logs) |
| `on` | Event name, matching the event names in [SCRIPTING.en.md](SCRIPTING.en.md) (case-insensitive), e.g. `turnStart`, `warDeclare`, `buildingQueue`, `battleCreated`, `aiDecision`, `peaceTreaty` |
| `when` | Optional, conditions on event object fields; all fields must match. Fields are read via the event's getter (such as `civId()`) or a same-named field via reflection |
| `chance` | Optional, probability 0–1 (default 1.0) |
| `cancel` | Optional; when `true` and the event implements `Cancellable`, calls `cancel()` to prevent the game action (only effective for cancellable events) |
| `do` | Action array, executed in order (see below) |

### `when` condition syntax

- Scalar: equality (numbers compared numerically, booleans compared as case-insensitive strings, others compared as strings).
- Array: actual value equals any item in the array.
- Object operators: `eq`, `ne`, `gt`, `gte`, `lt`, `lte`, `contains` (string contains or list contains), `in`, `truthy`.
- Examples: `{"turn": {"gte": 10, "lt": 50}}`, `{"decision": "recruit_army"}`, `{"decision": ["recruit_army", "move_units"]}`.

### Value placeholders

Action parameters support:

- Numeric/string/boolean constants;
- `$player`: current player civilization id;
- `$event.<getter>`: read from the current event, e.g. `$event.civId`, `$event.provinceId`, `$event.attackerCivId`;
- `{event.<getter>}` in text is replaced (for `log`/`warn`/`toast` messages).

## 3. Supported actions

All game actions execute through `SheepApi.actions()` (main thread, return `ActionResult`, failures log a warning):

- Log/UI: `log`, `warn`, `toast` (parameter `message`)
- Economy: `addGold` / `setGold` / `addManpower` (`civ`, `amount`)
- Province: `setTaxEfficiency` / `setDevastation` / `setLoot` (`province`, `value`), `addBuildingConstruction` (`province`, `building`, `buildingId`)
- Diplomacy: `declareWar` (`attacker`, `defender`), `makePeace` (`warKey`), `addAlliance`/`removeAlliance`/`addTruce`/`removeTruce`/`addNonAggressionPact`/`addMilitaryAccess`/`addGuarantee` (`civA`, `civB`), `addVassal` (`lord`, `vassal`), `setRelation` (`civA`, `civB`, `value`)
- Technology/loans/war weariness/time: `setActiveResearch` (`civ`, `tech`), `takeLoan` (`civ`), `repayLoan` (`civ`, `index`), `setWarWeariness` (`civ`, `value`), `setGameSpeed` (`value`), `advanceDays` (`days`), `pauseGame`, `resumeGame`

Unknown actions log a warning and are skipped.

## 4. Example: cancelling a player war declaration against a tag

```json
{
  "rules": [
    {
      "id": "no-war-on-zzz",
      "on": "warDeclare",
      "when": { "attackerCivId": "$player" },
      "cancel": true,
      "do": [
        { "action": "toast", "message": "Treaty forbids this war" }
      ]
    }
  ]
}
```

> Limitation: condition value placeholders only support exact field comparison with `$player` and `$event.*`; for more complex logic use JavaScript script mods (`docs/SCRIPTING.en.md`) or the Java API.

## 5. Debugging and hot reload

- `sheep-installer.jar check-mod <rules-mod>` validates `mod.json` and dependencies.
- Startup log prefix `[rules:<modId>:<file>]` shows load counts, errors, and action failures.
- In the in-game Mod Manager (F10), **Reload Scripts** reloads both scripts and rules; `SheepApi.reloadRules()` reloads only rules.

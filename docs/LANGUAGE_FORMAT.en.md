[中文](LANGUAGE_FORMAT.md) | [English](LANGUAGE_FORMAT.en.md)

# Language Overlay Format (0.5.1)

Game languages are read by libGDX `I18NBundle` from `game/languages/Bundle*.properties` (UTF-8 `key = value` text). Version 0.2.1 added **partial language overlays merged by key**, so mods no longer need to copy entire language files.

## 1. Placement

Create a `lang/` directory in the mod package (`<mod>/lang/` for directory mods, `lang/` at the jar root for JAR mods) and put `.properties` files inside:

```text
<mod>/
├─ mod.json
└─ lang/
   ├─ default.properties          # → game/languages/Bundle.properties (English base bundle)
   ├─ cn_sp.properties            # → game/languages/Bundle_cn_sp.properties
   ├─ de.properties               # → game/languages/Bundle_de.properties
   ├─ civilizations/
   │  ├─ default.properties       # → game/languages/civilizations/Bundle.properties
   │  └─ cn_sp.properties         # → game/languages/civilizations/Bundle_cn_sp.properties
   └─ loading/
      ├─ default.properties       # → game/languages/loading/Bundle.properties
      └─ ja.properties            # → game/languages/loading/Bundle_ja.properties
```

Path mapping rules (paths relative to `lang/`):

| File under `lang/` | Target virtual path |
|---|---|
| `default.properties`, `en.properties`, `Bundle.properties` | `game/languages/Bundle.properties` |
| `cn_sp.properties` | `game/languages/Bundle_cn_sp.properties` |
| `Bundle_xx.properties` | `game/languages/Bundle_xx.properties` (same filename) |
| `civilizations/<code>.properties` | `game/languages/civilizations/Bundle_<code>.properties` |
| `loading/<code>.properties` | `game/languages/loading/Bundle_<code>.properties` |

- `<code>` may only contain `[A-Za-z0-9_]+`; the three names `default`, `en`, and `Bundle` (in any of the subdirectories above) all map to that directory's `Bundle.properties`.
- Only the `lang/` top level and the two subdirectories `civilizations/` and `loading/` are supported; other paths are ignored with a warning.
- `lang/` itself is not exposed at the game root; it is only an overlay entry point recognized by the loader.
- Existing game language codes can be found in `game/languages/Languages.txt` and `Bundle_*.properties` (such as `cn_sp`, `cn_tr`, `de`, `ja`, `ko`, `ru`, `sp`, `ptbr`, etc.).
- To add a brand-new language pack: provide `lang/<new-code>.properties` (if there is no base file, a complete bundle is generated directly), and handle the game's language selection list (currently requires overriding `game/languages/Languages.txt` or a future API; merely placing the bundle file will not make it appear in the language selection menu automatically).

## 2. File format

Standard `.properties` format (consistent with the game):

```properties
# Comment line
NewGame = New Game (Sheep language overlay)
SheepLangDemo = The language overlay works!
```

- Separate key and value with `=` (key must not be empty).
- Write Chinese and other characters directly in UTF-8; no `\uXXXX` escaping is needed (`\uXXXX`-style escapes may also be kept as-is).
- Lines starting with `#` or `!` are comments; blank lines are ignored.
- Values may span multiple lines: lines after the key line, before a blank line/comment/next `key =` line, without `=` are treated as continuation lines of that key (matching the style of the game's bundled bundles).
- Keys not present in mod files continue to use vanilla values.
- Only write entries that need to be changed or added; there is no need to copy the entire vanilla language file.

## 3. Merge rules

- Load order follows mod load order (low → high priority); each mod's `lang/` overlays are applied in sequence to the same target file.
- For each mod's overlay:
  - Keys already present in the base file: replace their value (including duplicate occurrences of the same key in the base file); any continuation lines belonging to that key are replaced as well;
  - Keys not present in the base file: append to the end of the file (with the `# Language overrides (Sheep loader)` group comment);
  - Higher-priority mods override lower-priority mods' changes to the same key; changes to different keys stack.
- Untouched vanilla lines, comments, blank lines, and line-ending style (CRLF/LF) are preserved.
- `lang/` overlays share the same composition pipeline with full-file overrides/JSON patches, applied in mod order; direct full-file overrides of `game/languages/Bundle_*.properties` still work (they replace the whole file and no longer merge with the base language).
- Merged results are generated on demand at startup under `sheep-mod/.sheep/cache/overlay/merged/game/languages/...`; original language files are not modified.
- This is a **data overlay** and requires no Mixin/code; pure data mods can use it.

## 4. Example

The source repository example module `examples/example-data-mod` (not included in release packages; build it yourself) contains:

- `lang/default.properties`: overrides `NewGame` and adds `SheepLangDemo`
- `lang/cn_sp.properties`: provides Simplified Chinese versions of the same `NewGame` and `SheepLangDemo` overrides

After building it and manually placing it in `sheep-mod/`, launching the game should change the "New Game" button text in the English and Simplified Chinese menus to the overlay text added for each locale, and the log should contain:

```text
Registered language overlay from sheep.example.data: example-data-mod.jar!lang/default.properties -> game/languages/Bundle.properties
Registered language overlay from sheep.example.data: example-data-mod.jar!lang/cn_sp.properties -> game/languages/Bundle_cn_sp.properties
```

## 5. Relationship with the game loading flow

- `LanguageManager` reads the merged bundles in its constructor via `FileManager.loadFile("game/languages/Bundle...")`; the overlay hook in `FileManager.loadFile` returns the merged result.
- Sub-bundles (`game/languages/civilizations/Bundle*`, `game/languages/loading/Bundle*`) use the same mechanism.
- `game/languages/Languages.txt` is not a `.properties` file; modify it using an ordinary full-file override (or a future text patch).
- `settings/` is not modified; the game's currently selected language is still determined by vanilla settings.

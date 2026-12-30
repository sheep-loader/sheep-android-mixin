[中文](PATCH_FORMAT.md) | [English](PATCH_FORMAT.en.md)

# Data Overlay and Patch Format (0.5.1)

## 1. Full-file overrides

Place any file in the mod package following the game root layout (both top-level directories and root files are supported):

```text
game/Governments.json
gfx/flags/custom.png
ui/.../something.png
audio/...
map/...
settings/Settings.txt
saves/...
statistics/...
modsExamples/...
selectedProvinces.txt
steam_appid.txt
jre/...
aoh3.exe
```

- Since 0.5.1, except for `sheep-mod/**` and `.sheep/**` reserved by the loader itself, **all relative file paths** under the game directory can be overlay targets (including `settings/`, `saves/`, `statistics/`, `mods/`, `modsExamples/`, `jre/`, `aoh3.exe`, and root files such as `selectedProvinces.txt`).
- Forbidden paths: `sheep-mod/**`, `.sheep/**`, absolute paths, paths with drive letters, backslash paths, non-canonical paths containing `..` or duplicate `/`.
- Mod metadata is not treated as overlay content: `mod.json`, `lib/`, `patches/`, `lang/`, and directories/files starting with `.` at the root of directory mods; `META-INF/`, `lib/`, `*.class`, and `mod.json` in JAR mods. `patches/` and `lang/` still use their own patch/language channels.
- Root files: placed directly at the mod root for directory mods (e.g. `selectedProvinces.txt`); placed as same-named entries at the jar root for JAR mods.
- Symlinks are ignored and not followed outside the mod directory.
- Full-file overrides work for text and binary; when multiple mods override the same path, the highest in load order wins.
- Original files are not modified; binary or in-JAR resources are written to `.sheep/cache/overlay/` on first use.

## 2. JSON patch files

When multiple mods need to modify the same JSON, use patch files placed under the mod package's `patches/` directory, with filenames ending in `.patch.json`:

```text
patches/game/Governments.json.patch.json
```

Content example:

```json
{
  "target": "game/Governments.json",
  "ops": [
    {
      "op": "set",
      "path": "$.Government[0].Name",
      "value": "Democracy (Sheep Mod)"
    },
    {
      "op": "append",
      "path": "$.Government",
      "value": {
        "Name": "Custom Government",
        "Extra_Tag": "sg",
        "GOV_GROUP_ID": 0
      }
    }
  ]
}
```

Fields:

- `target`: the relative game path being modified; may be any game file except `sheep-mod/**` and `.sheep/**` (including `settings/`, `saves/`, and root files). If omitted, derived from the file's relative path: `patches/<target>.patch.json` → `<target>`, e.g. `patches/selectedProvinces.txt.patch.json` → `selectedProvinces.txt`.
- `ops`: array of operations executed in order; the entire patch file is atomic (if any operation fails, the whole patch does not take effect).
- The config file itself uses lenient JSON, and the output is strict JSON (quoted keys, no comments, no trailing commas).
- The 0.2.1 lenient parser covers all 4638 `.json` data files in the game, including: unquoted keys/strings, single quotes, comments, trailing commas, multi-member objects/arrays omitting commas across lines, `0.1f`/`2.0d` numeric suffixes, and bare string values containing spaces (e.g. `Name: Barclay de Tolly,`).

### Path syntax

- Starts with `$`.
- Object members: `.Name`, `.Government`; use `["weird key"]` when special characters are present (single quotes also work, but escaped quotes are not supported).
- Array index: `[0]` or `.0`.
- Examples: `$`, `$.Government`, `$.Government[0].Name`, `$.Government.0.Name`.

### Operations

| `op` | Semantics |
|---|---|
| `set` | Object member: overwrite if present, add if absent; array index: replace the existing element, index must be valid; `$` replaces the entire root document |
| `remove` | Delete an object member or array element; deleting the root document is not allowed |
| `merge` | Deep merge: recursively merge objects key by key; concatenate arrays onto the end of the old array; replace other values directly; `$` merges the entire root document |
| `append` | Target must be an array; append one element `value` at the end |

`remove` may omit `value`. Patch files with unknown operations or missing `op`/`path` are ignored as a whole during registration and an error is logged.

## 3. Multi-mod composition order

For each overridden or patched virtual path, the composition process is as follows:

1. Take the vanilla base file (if it exists) as the initial content.
2. Iterate over mods contributing to this path in load order from low to high.
3. For each mod: apply full-file overrides first (if provided by this mod), then apply this mod's patch files in registration order.
4. When there are no patches, the highest-priority full-file override takes effect directly without composition.
5. When patches exist, the result is written to `.sheep/cache/overlay/merged/<target>` and provided to the game as a file handle.
6. When a single patch file fails to apply, log the source, target, and failed op, keep the content before that patch and continue; if there is no base content and no full-file override, that target does not take effect and an error is logged.

Note: a higher-priority mod's full-file override **resets** the current content, so it discards patches and overrides from lower-priority mods for that file; this is intentional, predictable semantics. Use patch files instead of full-file copies when you need to stack changes.

## 4. Read paths and priority

- `FileManager.loadFile(String)` requests the loader overlay first at entry; on a hit (full file or merged result) it directly returns a `FileHandle` without entering the vanilla `mods/`/Workshop chain.
- Non-`FileManager` loads (images, audio, fonts, direct `Gdx.files` calls) go through `SheepFiles` + `SheepFileHandle`:
  - Reads prefer the overlay, then vanilla `Gdx.files`;
  - `list()`/`child()` etc. merge vanilla directories and virtual directories;
  - `write*`, `delete`, `mkdirs`, `moveTo` continue to target vanilla destinations.
- Original `mods/` and Steam Workshop files are not rewritten; if the same path exists in both a sheep mod and a vanilla mod, the sheep mod takes priority.

## 5. Limitations

- Only JSON/lenient JSON patches are supported; plain text (such as `Settings.txt`, `.csv`, root `selectedProvinces.txt`) and binary files (including `aoh3.exe`/files under `jre/`) can only use full-file overrides.
- The overlay is a read-only virtual layer: writes by the game itself to `settings/`, `saves/`, etc. still go to real files in the vanilla game directory; if a file is overridden/patched, subsequent reads still prefer the overlay result and are never written back to the mod package.
- Patches operate on arrays by position/index; if game files are reordered, patches may fail and roll back atomically.
- Patch validation happens at startup; no hot reload.
- Output is compact single-line strict JSON; if a game file relies on special syntax not covered by the parser and parsing fails, that patch falls back to the previous content and logs an error.
- Patch files themselves also count as ordinary resources outside code mod jar conflict checks and are not extracted into the game directory.

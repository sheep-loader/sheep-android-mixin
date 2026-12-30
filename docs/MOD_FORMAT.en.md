[中文](MOD_FORMAT.md) | [English](MOD_FORMAT.en.md)

# Mod Format (0.9.0)

> The `scripts/` directory is for JavaScript script mods (see [SCRIPTING.en.md](SCRIPTING.en.md)), and `rules/` can be used for declarative JSON rules (see [RULES.en.md](RULES.en.md)); like `lib/`, `patches/`, and `lang/`, they do not participate in overlay coverage.

## 1. Package forms

Among the direct children of `sheep-mod/`, the following two are recognized as mods:

1. **Directory mod**: `sheep-mod/<folder>/mod.json`; resources are placed at arbitrary relative paths in the same directory following the game root layout (such as `game/`, `gfx/`, `ui/`, `audio/`, `map/`, `settings/`, `saves/`, `statistics/`, `jre/`, or root files such as `selectedProvinces.txt`); `patches/` and `lang/` are reserved patch/language entry points (see `PATCH_FORMAT.en.md`, `LANGUAGE_FORMAT.en.md`); code/Mixin jars go in `lib/*.jar`.
2. **JAR mod**: `sheep-mod/<name>.jar` with `mod.json` at the root; resources are placed as jar root entries following the game root layout; `patches/`, `lang/`, code classes, and Mixin configs are also at the jar root. `META-INF/`, `lib/`, and `*.class` are not used as overlay content.
3. Only **directories** (containing `mod.json`) and **JAR packages** whose filenames end with `.jar` are recognized; files with extra suffixes such as `xxx.jar.xxx`, `xxx.jar.bak`, `xxx.jar.disabled`, `xxx.jar.old` are not recognized as mods (even if they contain `mod.json`). Directories/files starting with `.` (including `.sheep/`) are ignored; `config.json` is not a mod.
4. Ordinary directories without `mod.json` are ignored; `.jar` files without `mod.json` log a warning and are ignored.
5. `.zip` resource packs are not supported in 0.9.0.
6. The installer automatically places `sheep-mod/sheep-api.jar` (id `sheep.api`); it is itself an ordinary mod and can be disabled or replaced.

## 2. `mod.json`

```json
{
  "schema": 2,
  "id": "example.my_mod",
  "name": "My Mod",
  "version": "1.0.0",
  "loaderApi": "^0.9.0",
  "game": ["aoh3-win32-*"],
  "dependencies": {
    "sheep.api": "^0.9.0"
  },
  "loadAfter": ["other.mod"],
  "priority": 0,
  "entrypoints": {
    "main": "com.example.MyMod"
  },
  "mixins": ["example.my_mod.mixins.json"]
}
```

| Field | Required | Description |
|---|---|---|
| `schema` | No | Currently 2; reserved field, unknown values are ignored when parsing |
| `id` | Yes | `[a-z0-9][a-z0-9_.-]{1,63}`, must not contain `..`, globally unique |
| `name` | No | Display name, defaults to the id |
| `version` | Yes | Semantic version, e.g. `1.2.3`, `1.0.0-beta` |
| `loaderApi` | No | Compatible loader API range, default `*`; currently `0.9.0` |
| `game` | No | Default `["*"]`; accepts adapter IDs (`aoh3-win32-20241025`), prefix wildcards (`aoh3-win32-*`), or `*` |
| `dependencies` | No | Required dependencies: `{ "mod.id": ">=1.0.0" }`; mods using sheep-api must declare `"sheep.api": "^0.9.0"` |
| `loadAfter` | No | Affects ordering only; ignored if the target does not exist |
| `priority` | No | Integer, default 0; smaller loads earlier; tie-breaker in Kahn ordering |
| `entrypoints.main` | No | Loader entry class, must implement `sheep.loader.api.ModInitializer`, public no-arg constructor (constructor only needs to be accessible) |
| `mixins` | No | Mixin config filename(s) (string or string array), must be at the code jar root, e.g. `modid.mixins.json` |
| `scripts` | No | JavaScript script paths (string or array), relative to the mod root, normally under `scripts/`; loaded by `sheep-api`'s Nashorn runtime |
| `scriptSandbox` | No | When `true`, enables the ClassFilter allow-list sandbox for scripts (`Java.type` only allows allow-listed classes) |
| `rules` | No | Declarative JSON rule files (string or array), relative to the mod root; see [RULES.en.md](RULES.en.md) for the format |

- Mods with `entrypoints`, `mixins`, or directory mods with `lib/*.jar` are considered "code mods" and go through validation; pure data jars/directories do not enter the system class loader.
- A jar with only Mixin and no entrypoint class is also a valid mod (pure Mixin mod).
- For mods using Mixin directly, it is recommended to pin `game` to supported versions precisely; wildcards are better suited for API-level mods.

### Version range syntax

- `*`: any version; `1.2.3`/`=1.2.3`: exact version.
- `>=1.0.0`, `>1.0`, `<=2.0.0`, `<2.0.0`; comma means AND.
- `^0.9.0`: `>=0.9.0` and `<0.10.0`; `^1.2.3`: `>=1.2.3` and `<2.0.0`.
- `~1.2.3`: `>=1.2.3` and `<1.3.0`.
- Prerelease suffixes are ordered lexicographically; `1.0.0-beta < 1.0.0`.

## 3. Resolution, dependencies, and ordering

Rules are the same as 0.1.0, with added Mixin validation:

1. Remove mods disabled in `config.json`, whose `loaderApi` is unsatisfied, or whose `game` does not match.
2. Required dependencies must exist, be enabled, and satisfy the version; otherwise the mod is disabled and the reason is logged.
3. Dependency edges (dependant → dependency), `loadAfter` edges (target → declarer), `config.order` edges (earlier → later); Kahn topological sort with a `(priority, id)` min-heap tie-breaker.
4. All mods on a cycle and blocked by a cycle are disabled, then dependency checks are repeated.
5. Code mod validation:
   - Entrypoint class exists (when an entrypoint is specified);
   - Mixin config resource exists at the code jar root;
   - Bundling `sheep/loader/**` is forbidden; bundling `sheep/api/**` is forbidden except for `sheep.api` itself;
   - Duplicate classes within a mod, or duplicate class names with an earlier-loaded mod → that mod is disabled and ordering is redone.
6. The final `ordered` list goes from low to high; later entries have higher priority; overlay files, patches, Mixin/entrypoint initialization all follow this order.

Resolution failures do not block other working mods; errors are written to `latest.log`, and `sheep-doctor` lists recent `[ERROR]` lines.

## 4. Unified class loading and Mixin

- At startup, the loader Agent appends each surviving code mod's jar to the **system class loader** (`Instrumentation.appendToSystemClassLoaderSearch`), no longer using separate child class loaders.
- Game classes, `sheep-api` classes, mod classes, and Mixin classes are visible in the same class loader; methods merged into game classes by Mixin can directly reference the mod's own helper classes.
- `sponge-mixin-0.15.5.jar` and `asm*-9.6.jar` in `.sheep/lib/` are appended by the Agent first at startup; the loader jar itself does not contain Mixin/ASM classes.
- Startup order: append mod jars → `MixinBootstrap.init()` → register all Mixin configs → advance to INIT/DEFAULT → register the composite Transformer → run `ModInitializer.onLoad` → build overlays.
- Mixin config example:

```json
{
  "required": true,
  "minVersion": "0.8",
  "package": "com.example.mixin",
  "compatibilityLevel": "JAVA_8",
  "mixins": ["MyGameMixin"],
  "injectors": { "defaultRequire": 1 }
}
```

- Class loading order: loader core hooks (file system wrapper, lifecycle, Steam compatibility) execute first, then Mixin transforms the same bytecode.
- Initialization/transformation failure policy:
  - Mixin config startup failure, Mixin transformation exception, or `ModInitializer` throwing an exception: log the error and abort startup with the mod (avoiding half-applied Mixin);
  - Missing Mixin config reference, missing entrypoint class, duplicate classes, dependency issues: disable the corresponding mod during resolution; other mods continue.
- `onLoad(LoaderContext)` is called on the main thread before the game window is created; do not access game runtime state at this point.

## 5. `config.json`

Path: `sheep-mod/config.json`, optional. If invalid, an error is logged and an empty default config is used.

```json
{
  "disabled": ["example.bad_mod"],
  "order": ["sheep.api", "example.data", "example.hello"]
}
```

## 6. Log keywords

| Log/error | Meaning |
|---|---|
| `Registered Mixin config ... from ...` | A mod's Mixin config was registered |
| `Mixin subsystem ready` | Mixin service and Transformer are available |
| `Mixin transformation failed for ...` | Mixin transformation exception (causes startup to abort) |
| `Mod initializer finished: ...` | Entrypoint initialization completed |
| `Mod initializer failed: ...` | Entrypoint initialization failed (aborts startup) |
| `requires loader API ...` | `loaderApi` does not satisfy the current `0.9.0` |
| `not compatible with game adapter` | `game` does not match the current adapter |
| `mixin config '...' was not found` | The declared Mixin config is not at the code jar root |
| `must not bundle sheep-api classes` | A mod other than `sheep.api` bundled `sheep/api/**` |
| `duplicate class ...` | Class name conflict between code mods (the earlier-loaded mod keeps it) |
| `entrypoint class ... was not found` | Entrypoint class is missing |
| `cycle` | Circular dependency or blocked by one |

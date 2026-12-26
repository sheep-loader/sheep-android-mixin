# Mod 格式（0.5.1）

## 1. 包形式

`sheep-mod/` 的直接子项中，以下两种会被识别为 mod：

1. **目录 mod**：`sheep-mod/<folder>/mod.json`，资源按游戏根目录结构放在同目录的任意相对路径下（如 `game/`、`gfx/`、`ui/`、`audio/`、`map/`、`settings/`、`saves/`、`statistics/`、`jre/` 或根目录文件 `selectedProvinces.txt`）；`patches/`、`lang/` 是保留的补丁/语言入口（见 `PATCH_FORMAT.md`、`LANGUAGE_FORMAT.md`）；代码/Mixin 放在 `lib/*.jar`。
2. **JAR mod**：`sheep-mod/<name>.jar`，根部包含 `mod.json`；资源按游戏根目录结构放在 jar 根部条目；`patches/`、`lang/`、代码类和 Mixin 配置也位于 jar 根部。`META-INF/`、`lib/`、`*.class` 不会作为覆盖内容。
3. 仅识别 **文件夹**（含 `mod.json`）和文件名以 `.jar` 结尾的 **JAR 包**；`xxx.jar.xxx`、`xxx.jar.bak`、`xxx.jar.disabled`、`xxx.jar.old` 等带额外后缀的文件不会被识别为 mod（即使内部含有 `mod.json`）。以 `.` 开头的目录/文件（包括 `.sheep/`）会被忽略；`config.json` 不是 mod。
4. 没有 `mod.json` 的普通目录被忽略；没有 `mod.json` 的 `.jar` 记录 warning 并忽略。
5. `.zip` 资源包不在 0.5.1 支持范围内。
6. 安装器会自动放入 `sheep-mod/sheep-api.jar`（id `sheep.api`）；它本身是普通 mod，可被禁用或替换。

## 2. `mod.json`

```json
{
  "schema": 2,
  "id": "example.my_mod",
  "name": "My Mod",
  "version": "1.0.0",
  "loaderApi": "^0.5.1",
  "game": ["aoh3-win32-*"],
  "dependencies": {
    "sheep.api": "^0.5.1"
  },
  "loadAfter": ["other.mod"],
  "priority": 0,
  "entrypoints": {
    "main": "com.example.MyMod"
  },
  "mixins": ["example.my_mod.mixins.json"]
}
```

| 字段 | 必填 | 说明 |
|---|---|---|
| `schema` | 否 | 目前为 2，保留字段，解析时忽略未知值 |
| `id` | 是 | `[a-z0-9][a-z0-9_.-]{1,63}`，不能包含 `..`，全局唯一 |
| `name` | 否 | 显示名，默认等于 id |
| `version` | 是 | 语义化版本，例如 `1.2.3`、`1.0.0-beta` |
| `loaderApi` | 否 | 兼容的加载器 API 范围，默认 `*`；当前为 `0.5.1` |
| `game` | 否 | 默认 `["*"]`；可写适配器 ID（`aoh3-win32-20241025`）、前缀通配符（`aoh3-win32-*`）或 `*` |
| `dependencies` | 否 | 必需依赖：`{ "mod.id": ">=1.0.0" }`；使用 sheep-api 的 mod 必须写 `"sheep.api": "^0.5.1"` |
| `loadAfter` | 否 | 仅影响顺序；目标不存在时忽略 |
| `priority` | 否 | 整数，默认 0；越小越早加载；Kahn 排序平局决胜项 |
| `entrypoints.main` | 否 | 加载器入口类，必须实现 `sheep.loader.api.ModInitializer`，public 无参构造（构造器可访问即可） |
| `mixins` | 否 | Mixin 配置文件名（字符串或字符串数组），必须位于代码 jar 根部，如 `modid.mixins.json` |

- 有 `entrypoints`、`mixins` 或目录 mod 的 `lib/*.jar` 时视为“代码 mod”并参与校验；纯数据 jar/目录不进入系统类加载器。
- 只写 Mixin、不写入口类的 jar 也是合法 mod（纯 Mixin mod）。
- `game` 字段对直接使用 Mixin 的 mod 建议精确限定受支持版本；通配符更适合 API 级 mod。

### 版本范围语法

- `*`：任意版本；`1.2.3`/`=1.2.3`：精确版本。
- `>=1.0.0`、`>1.0`、`<=2.0.0`、`<2.0.0`；逗号表示 AND。
- `^0.5.1`：`>=0.5.1` 且 `<0.5.1`；`^1.2.3`：`<2.0.0`。
- `~1.2.3`：`>=1.2.3` 且 `<1.3.0`。
- 预发布后缀按字典序处理，`1.0.0-beta < 1.0.0`。

## 3. 解析、依赖与排序

规则与 0.1.0 一致，新增 Mixin 校验：

1. 剔除 `config.json` 中 `disabled`、`loaderApi` 不满足、`game` 不匹配的 mod。
2. 必需依赖必须存在、未禁用且版本满足；否则禁用并记录原因。
3. 依赖边（依赖 → 被依赖）、`loadAfter` 边（目标 → 声明方）、`config.order` 边（前 → 后）；Kahn 拓扑排序，`(priority, id)` 最小堆决胜。
4. 环上及受环阻塞的 mod 全部禁用，重复检查依赖。
5. 代码 mod 校验：
   - 入口类存在（有入口时）；
   - Mixin 配置资源存在于代码 jar 根部；
   - 不允许打包 `sheep/loader/**`；除 `sheep.api` 本身外不允许打包 `sheep/api/**`；
   - 同一 mod 内类重复、或与更早加载的 mod 类名重复 → 该 mod 禁用并重新排序。
6. 最终顺序 `ordered` 从低到高；越靠后优先级越高；覆盖层文件、补丁、Mixin/入口初始化均按此顺序处理。

解析失败不会阻塞其他正常 mod；错误写入 `latest.log`，`sheep-doctor` 会列出最近的 `[ERROR]` 行。

## 4. 统一类加载与 Mixin

- 加载器 Agent 在启动时把每个存活代码 mod 的 jar 追加到**系统类加载器**（`Instrumentation.appendToSystemClassLoaderSearch`），不再使用独立子类加载器。
- 游戏类、`sheep-api` 类、mod 类、Mixin 类在同一个类加载器中可见；Mixin 合并进游戏类的方法可以直接引用 mod 自己的辅助类。
- `.sheep/lib/` 中的 `sponge-mixin-0.15.5.jar` 与 `asm*-9.6.jar` 由 Agent 启动时先追加；加载器 jar 本身不含 Mixin/ASM 类。
- 启动顺序：追加 mod jar → `MixinBootstrap.init()` → 注册全部 Mixin 配置 → 推进 INIT/DEFAULT → 注册复合 Transformer → 运行 `ModInitializer.onLoad` → 构建覆盖层。
- Mixin 配置示例：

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

- 类加载顺序：加载器核心 Hook（文件系统包装、生命周期、Steam 兼容）先执行，然后由 Mixin 变换同一份字节码。
- 初始化/变换失败策略：
  - Mixin 配置启动失败、Mixin 变换异常、`ModInitializer` 抛异常：记录错误并中止带 mod 启动（避免 Mixin 半应用）；
  - Mixin 配置引用缺失、入口类缺失、重复类、依赖问题：解析阶段禁用对应 mod；其他 mod 继续。
- `onLoad(LoaderContext)` 在游戏窗口创建前、主线程调用；此时不要访问游戏运行状态。

## 5. `config.json`

路径：`sheep-mod/config.json`，可选。非法时记录 error 并使用默认空配置。

```json
{
  "disabled": ["example.bad_mod"],
  "order": ["sheep.api", "example.data", "example.hello"]
}
```

## 6. 日志关键字

| 日志/错误 | 含义 |
|---|---|
| `Registered Mixin config ... from ...` | 已注册 mod 的 Mixin 配置 |
| `Mixin subsystem ready` | Mixin 服务与 Transformer 可用 |
| `Mixin transformation failed for ...` | Mixin 变换异常（会导致启动中止） |
| `Mod initializer finished: ...` | 入口初始化完成 |
| `Mod initializer failed: ...` | 入口初始化失败（中止启动） |
| `requires loader API ...` | `loaderApi` 不满足当前 `0.5.1` |
| `not compatible with game adapter` | `game` 不匹配当前适配器 |
| `mixin config '...' was not found` | 声明的 Mixin 配置不在代码 jar 根部 |
| `must not bundle sheep-api classes` | 非 `sheep.api` 的 mod 打包了 `sheep/api/**` |
| `duplicate class ...` | 代码 mod 之间的类名冲突（先加载者占用） |
| `entrypoint class ... was not found` | 入口类缺失 |
| `cycle` | 循环依赖或受其阻塞 |

## 7. Android 手机端 mod（0.9.0）

手机端目录是 `/storage/emulated/0/sheep-mod/`（可在改包时用 `--mod-dir` 改默认值），布局与桌面相同，区别如下：

- **数据 mod**：文件夹 + `mod.json`（`game` 写 `"aoh3-android-*"` 或 `"*"`）+ 覆盖文件/`patches/`/`lang/`，与桌面数据 mod 写法一致；带 `game: ["aoh3-win32-*"]` 的桌面专属 mod 不会在手机加载。
- **代码 mod**：必须是 DEX jar：`mod.json` + `classes.dex`（可多 dex：`classes2.dex`…），由 `java -jar sheep-cli.jar mobile pack-mod <jvm-mod.jar>` 生成；运行时用 `InMemoryDexClassLoader` 加载并调用 `ModInitializer.onLoad`。
- 手机运行时内置 `sheep-api`（id `sheep.api`）与 `sheep.loader.*`：**不要**声明 `dependencies: {"sheep.api": ...}`，不要把 `sheep/api/**`、`sheep/loader/**` 打进 mod jar（桌面代码 mod 示例的依赖声明不可直接照搬到手机）。
- `mod.json` 声明 `mixins` 在手机上会直接报错并被跳过（ART 不支持运行时字节码 Mixin）；`lib/*.jar` 也必须是 DEX jar。
- 安全模式/禁用：`sheep-mobile.properties` 中 `safeMode=true` 或 `disabledMods=a,b`；桌面格式的 `config.json` 同样被读取。
- 日志：`sheep-mod/.sheep/logs/latest.log`。

[中文](README.md) | [English](README.en.md)

# Sheep Android Mixin

[![持续集成](https://github.com/sheep-loader/sheep-android-mixin/actions/workflows/ci.yml/badge.svg)](https://github.com/sheep-loader/sheep-android-mixin/actions/workflows/ci.yml)
[![发布](https://img.shields.io/github/v/release/sheep-loader/sheep-android-mixin)](https://github.com/sheep-loader/sheep-android-mixin/releases/latest)
[![许可证](https://img.shields.io/badge/license-GPL--3.0--or--later%20%7C%20Sheep%20Authorized-blue)](LICENSE)

**Android Mixin 翻译最小可行实现（基于 sheep-loader 0.9.0 Android 基线）**

本仓库是 `sheep-loader-android` 的独立开发仓库，专注一件事：**把 JVM 上的 Mixin Mod 在 PC 侧翻译成 Android 运行时能执行的 Hook，并让手机端加载器加载这些翻译产物。**

- 最新发布：[GitHub 发布页](https://github.com/sheep-loader/sheep-android-mixin/releases/latest)（发布资产 `sheep-android-mixin-<version>-translator.jar`、源码压缩包及 `.sha256`；本地 `release/` 仅用于开发构建，不提交到 git）
- 贡献要求：[CONTRIBUTING.md](CONTRIBUTING.md) · 安全问题：[SECURITY.md](SECURITY.md) · 支持：[SUPPORT.md](SUPPORT.md) · 行为准则：[CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md)

它不是一个完整的 SpongePowered Mixin 运行时，也不是通用 ART Hook 引擎；目前实现的是第一阶段的**固定 Hook 事件后端**：只把常见方法级 `@Inject` 映射到手机端已有的 DEX 包装点。

---

## 1. 它解决什么问题

原始 Mixin Mod 是 JVM `.class` + `@Mixin/@Inject/...`，手机端 ART 不能直接加载，也不能运行 JVM 字节码变换。本仓库的做法是：

```text
原始 Mixin Mod jar
        │  PC 侧 pack-mod 自动识别 mod.json 的 "mixins"
        ▼
MixinTranslator 解析 / 校验 / 改写 handler 类
        │
        ├─ 生成 classes.dex
        ├─ 生成 sheep-hooks.json
        └─ 输出 DEX jar（mod.json 带 androidMixins + aoh3-android-*）
        │
        ▼
手机端 sheep-mobile-runtime
  └─ AndroidMixinRuntime 读取 sheep-hooks.json
        └─ 在现有 DEX 包装点回调时分发到翻译后的 handler
```

PC 端负责翻译和校验，手机端只负责识别已翻译产物、注册 Hook 和分发，不在手机上现场解析 Mixin `.class`。

---

## 2. 当前支持范围

### 支持

- 方法级 `@Inject`：
  - `@At("HEAD")`
  - `@At("RETURN")`
  - `@At("TAIL")`（事件后端在正常返回点执行，等价于 `RETURN` 回调点）
- Handler 可以：
  - 不捕获参数，或捕获目标方法参数的前缀；
  - 最后一个参数使用 `CallbackInfo`。
- 目标方法必须命中固定的 Android Hook 映射（见下表）；当前共 **13 个目标方法**。
- 多 Hook 按 `priority` 从高到低执行（高优先级先执行）。
- 单个 Handler 抛异常会被隔离并写入日志，不会影响后续 Hook 和游戏主流程。
- 翻译产物兼容 SemVer 检查：`ModResolver.resolveAndroid` 会校验目标映射、阶段、Backend 和 Handler 签名。
- 原始 `mixins` Mod 在手机端仍会被拒绝，并提示先用 `pack-mod` 翻译。

### 固定映射目标（`backend: "event"`）

| 目标方法 | HEAD | RETURN / TAIL |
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

### 明确不支持（翻译期直接报错）

- `@Overwrite`
- `@Redirect`
- `@ModifyArg` / `@ModifyArgs` / `@ModifyVariable` / `@ModifyConstant`
- 方法中间注入 `@At("INVOKE"/"FIELD"/"NEW"/...)`
- `@Shadow` 字段/方法
- `@Accessor` / `@Invoker`
- `CallbackInfoReturnable` / `setReturnValue(...)` 改返回值
- `@Inject(cancellable = true)` 真正取消原方法（`CallbackInfo.cancel()` 在事件后端只记录警告并被忽略，不会阻止原方法）
- 固定映射之外的任意方法/任意类
- 在手机端直接加载原始 `mixins` 配置

这些能力需要后续的 **原生 ART Hook 运行时** 或 **离线 DEX 织入后端**；当前版本不会假装支持。

---

## 3. 快速开始

### 3.1 构建

需要 JDK 17（编译目标 Java 8 字节码）、Maven Wrapper（`./mvnw`）；打包/生成运行时 DEX 还需要 Android SDK（`d8`、`android.jar`）和 libGDX 依赖（`com.badlogicgames.gdx:gdx:1.12.1`）。

```bash
# 运行测试（包含翻译器、运行时 Hook、ModResolver 等）
./mvnw -q -B test

# 检查 API 站点是否为最新生成结果
python3 scripts/generate-api-html.py --check

# 完整打包：生成 runtime.dex、translator.jar、源码 zip 与 .sha256 到 release/
bash scripts/package.sh

# 仅构建修改工具（会生成 sheep-mobile-patcher/target/sheep-mobile-patcher.jar）
./mvnw -q -B -T1 -pl sheep-mobile-patcher,examples/example-mobile-mixin -am package -DskipTests

# 如需单独重新生成嵌入 patcher 的 runtime.dex（默认不随 git 提交）
bash scripts/build-mobile-runtime.sh
```

发布由 `.github/workflows/release.yml` 在推送 `v*` 标签或手动触发时执行：运行测试、校验站点、打包并将 `release/sheep-android-mixin-<version>-translator.jar`（及 `.sha256`）与源码压缩包上传到 GitHub 发布页；持续集成在每次推送或拉取请求时运行同一套测试与打包校验。

> `sheep-mobile-patcher/src/main/resources/sheep/mobile/runtime.dex` 是构建产物（被 `.gitignore` 忽略）。
> 如果只运行 `mvn package` 而没运行 `scripts/build-mobile-runtime.sh`，需要先确保该文件存在或通过打包脚本生成，否则手机运行时不会包含最新的 `AndroidMixinRuntime` 和 Hook 分发逻辑。

### 3.2 翻译一个 Mixin Mod

```bash
java -jar sheep-mobile-patcher/target/sheep-mobile-patcher.jar \
  pack-mod examples/example-mobile-mixin/target/example-mobile-mixin.jar \
  -o example-mobile-mixin-android.jar
```

真实示例项目位于 `examples/example-mobile-mixin/`（`AA_Game.create()V` RETURN → 输出 1 个 Android Hook）。

翻译后的 jar 结构：

```text
example-mobile-mixin-android.jar
├─ mod.json            # 移除 mixins；新增 androidMixins:["sheep-hooks.json"]；game 补齐 aoh3-android-*
├─ classes.dex         # 改写后的 Handler 类（CallbackInfo 已重映射为运行时兼容类）
└─ sheep-hooks.json    # 目标方法 / 阶段 / priority / backend / handler 信息
```

### 3.3 安装到手机

1. 使用打了 Sheep Mobile 运行时的游戏 APK（要求包含 0.9.0 基线运行时；本仓库不包含任何 APK、游戏文件或资源）。
2. 把翻译后的 jar 放进公共 mod 目录：

```text
/storage/emulated/0/sheep-mod/
```

3. 启动游戏，日志出现：

```text
Registered N translated Android Mixin hook(s) for mod <modId>
```

如果 jar 仍是原始 Mixin jar（`mod.json` 带 `mixins` 且没有 `androidMixins`），`ModResolver.resolveAndroid` 会拒绝加载并提示先用 `pack-mod` 翻译。

---

### 3.4 下载发布包

从 [GitHub 发布页](https://github.com/sheep-loader/sheep-android-mixin/releases/latest) 下载 `sheep-android-mixin-<version>-translator.jar` 与同名 `.sha256`，校验后直接运行 `java -jar sheep-android-mixin-<version>-translator.jar ...`（命令与上文 `sheep-mobile-patcher.jar` 相同）。

---

## 4. 项目结构

| 路径 | 作用 |
|---|---|
| `sheep-core` | 共享核心；新增 Android Mixin 共享契约：`AndroidMixinTargets`、`AndroidMixinSpec`、`MethodDescriptor`；Android `ModResolver` 校验已翻译产物 |
| `sheep-loader` | PC 端 Agent/加载器（共享基线） |
| `sheep-api` | 公共事件/动作/UI/规则/脚本 API（共享基线） |
| `sheep-installer` | PC 安装器/CLI（共享基线） |
| `sheep-mobile-runtime` | Android 运行时；新增 `sheep.mobile.mixin`（`AndroidMixinRuntime`、`HookContext`、`CallbackInfo` 兼容类）以及 `MobileHooks` 分发点 |
| `sheep-mobile-patcher` | PC 侧工具；新增 `MixinTranslator`，`PackModTool` 自动识别 Mixin 并生成 DEX + `sheep-hooks.json` |
| `examples/example-mobile-mixin` | 可被 `pack-mod` 翻译的最小 Mixin 示例 |
| `docs/MOBILE.md` | 手机端工具/运行时说明；1.6 节为本仓库的 Mixin 翻译说明 |
| `docs/PLATFORMS.md` | PC/Android 能力矩阵 |
| `CONTRIBUTING.md` | 贡献与核心/路线变更通知要求 |

---

## 5. 验证状态

- `mvn test` 通过（覆盖翻译器输出、`sheep-hooks.json` 校验、`AndroidMixinRuntime` 分发/优先级/异常隔离、原始 Mixin 拒绝提示；真实 APK 集成测试默认跳过）。
- 已用 `examples/example-mobile-mixin` 实测 `pack-mod`：成功生成 1 个 DEX 类、1 个 Android Hook、`sheep-hooks.json`。
- 尚未在 Android 真机上完成翻译后 DEX Handler 的反射绑定与实机交互验收；真机测试前请不要把本仓库产物当作完整 Mixin 替代品发布。

---

## 6. 已知限制与后续路线

当前阶段（Phase 1）只实现了：

- 固定 Hook 事件后端
- 方法级 `@Inject HEAD/RETURN/TAIL`
- 参数前缀捕获、`CallbackInfo`（只读）

后续可以按技术路线继续推进：

1. 离线 DEX 织入后端，支持方法中间注入的 `@Redirect/@ModifyArg/@At(INVOKE)`；
2. 原生 ART Hook 运行时，支持任意方法、`@Overwrite`、`@Shadow`、取消原方法和修改返回值/参数；
3. 真机兼容性验证与更多固定 Hook 映射。

---

## 7. 许可证与边界

- 本仓库继承 `LICENSE`、`LICENSE-CLOSED-SOURCE.md` 及第三方依赖许可证；闭源分发需遵守相应授权。
- 不包含任何《Age of History 3》游戏文件、游戏类、游戏资源或 APK。
- 不包含、也不依赖 Team Rainfall / Finality Framework 的代码或插件 API。
- 原始 Mixin 源码仍按 SpongePowered Mixin 注解写法；翻译器只解析所需注解元数据并生成独立 Handler 类。

[中文](CHANGELOG.md) | [English](CHANGELOG.en.md)

# 更新日志

## 0.9.0 — 面向 1.0 就绪：自测/恢复、移动端图形界面、热重载与 mod 分发
- **自测与崩溃恢复**：内置 `SelfTest`（游戏内 Mod 管理器中的 `SelfTest` 按钮、`SheepApi.runSelfTest()`）写入 `.sheep/reports/selftest-report.json`；加载器统计连续初始化失败次数（`recovery.json`），连续失败 2 次后写入 `recovery-needed`，`sheep-play`/`sheep-play-debug` 脚本在该次运行中自动以安全模式启动；安装器在升级前将旧的 `.sheep` 备份到 `.sheep/backup`，并新增 `rollback`；`doctor`/`report` 包含恢复与自测数据。
- **移动端产品化**：`sheep-mobile-patcher` 在无参数或执行 `gui` 时打开独立的 Swing 图形界面（文件选择器、兼容性检查、改包并签名、mod 打包转换、密钥库/密钥目录）；版本行同步到 0.9.0；文档已更新。
- **移动端基线同步**：`sheep-core`、`sheep-loader`、`sheep-api`、`sheep-installer`（合并了移动端页签）、适配器、文档与示例在 `sheep-loader-android` 中现已与 PC 0.9.0 基线一致；移动端运行时支持内置 `sheep.api` 依赖、声明式 JSON 规则、`SelfTest`、overlay 热重载与按 mod 资源读取（Nashorn 脚本、Mixin/ASM 与 ASM 原生按钮仍仅桌面端支持）；移动端发布包不再包含 `examples/`。
- **便携启动与开发循环**：`portable [--dry-run]` 准备缓存的只读便携 sheep 主目录（不在游戏目录中安装），并通过捆绑的 JRE / Wine 启动；游戏内 Mod 管理器新增加载顺序 `Up`/`Dn`、日志筛选、`Self-Test`、`Reload Data`/`Reload Scripts`；`SHEEP_DEV=1` 绑定 F11（重载数据）/ F12（重载脚本与规则）；`SheepApi.reloadData/reloadScripts/reloadRules`；加载器 `reloadOverlays()` 替换 `SheepFiles` 中的 overlay；`new-mod <dir> --type data|script|code|mixin` 生成 mod 脚手架。
- **mod 分发与签名**：`install-mod <path|url> [--sha256]`、`registry-install <id> [--index]`、`import-workshop`（Steam 创意工坊 `2772750` 中包含 sheep `mod.json` 的项目；将官方 `mod.txt` 项目报告为由游戏原生管理）、`keygen`、`sign-mod`、`verify-mod`（RSA-2048/SHA256withRSA 附属签名文件 `.sheep.sig`、清单哈希与密钥指纹）。
- **声明式规则与脚本沙箱**：JSON 规则（`mod.json` 的 `rules`、`RuleEngine`、条件/操作符/占位符、动作列表、取消标志）记录在 `docs/RULES.md` 中，并附 `examples/example-rules-mod/`；脚本 mod 支持 `"scriptSandbox": true`（Nashorn ClassFilter 白名单）；脚本/规则按需加载（没有脚本时不启动 JS 引擎）。
- **性能与预检**：`EventBusImpl.hasListeners` 在无人使用 `FrameEvent` 时跳过其分配；`preflight` 校验解析后的 `.json` overlay 结果；报告包含 `workshop.txt`、恢复标记、备份状态与自测报告。
- 示例仍仅保留在源码仓库（`examples/`）；发布包仍不包含任何示例/测试 mod。
- 新 UI/脚本/移动端功能仍需真实游戏/真机验证（见 `docs/TESTING.md`）。

### 0.9.0 修订（2026-12-26/27）
- **脚本路径一致性**：`examples/example-script-mod`、`new-mod --type script` 与文档现在声明 `"scripts": ["scripts/main.js"]`（路径相对 mod 根目录）；`ScriptRuntime` 在脚本缺失时记录具体路径提示；`docs/SCRIPTING.md` 记录 Nashorn/JRE 8 ES5 以及 Java 名称遮蔽的注意事项。
- **`check-mod` 文件校验**：校验声明的 `scripts` / `rules` 文件存在于目录或 jar mod 中，拒绝绝对路径与 `..` 路径，并检查规则文件是包含 `rules` 数组的有效 JSON。
- **Linux 图形界面空白窗口处理**：`InstallerMain` 在 Linux 上缺少 `_JAVA_AWT_WM_NONREPARENTING=1` 时，启动图形界面会以该环境变量重新执行自身；`sheep-manager.sh` 模板也会导出该变量；修复 Niri/XWayland 上的空白 Swing 窗口。
- **API 函数表与平台矩阵**：同步 HTML/JSON 生成器与 `site/sheep-api/` 参考（16 行 PC/Android 能力矩阵、三种构建元数据、Hook/Mixin/反射/缺失分类、Java/JS/规则/Android/Mixin 模板）；新增 `docs/PLATFORMS.md`。
- **脚本配额与可观测性**：`ScriptFacade` 强制每个脚本的监听器（512）、调度任务（512）与日志（5000）配额；跟踪 `errorCount()/lastError()`；`ScriptRuntime.diagnosticsSummary()` 包含在 `SelfTest` 的脚本检查中。
- **Android Mixin 翻译最小可行实现（sheep-android-mixin 第一阶段）**：`pack-mod` 现在自动识别原始 `mixins` jar，并把方法级 `@Inject` 的 `HEAD`/`RETURN`/`TAIL` 翻译到固定的 Android 包装目标（`backend: "event"`），重写 handler 类（`CallbackInfo` 重映射为 `sheep.mobile.mixin.CallbackInfo`）并生成 `sheep-hooks.json`、`androidMixins` 与 `aoh3-android-*` 兼容声明。`AndroidMixinRuntime` 加载翻译后的 Hook，支持优先级排序、参数前缀捕获、重入保护与异常隔离；`ModResolver.resolveAndroid` 接受通过校验的翻译 jar，并拒绝原始 Mixin jar 且提示使用 `pack-mod`。不支持的 `@Overwrite`/`@Shadow`/`@Redirect`/方法中间 `@At(...)`/`CallbackInfoReturnable`/`cancellable=true`/未映射目标会明确失败。新增 `examples/example-mobile-mixin`、翻译器/运行时测试，并更新平台矩阵与文档；未重新构建 APK。

## 0.8.5 — 数据/脚本工具与大型玩法 API 补全
- **脚本 mod 运行时（JavaScript / Nashorn）**：mod 可在 `mod.json` 中声明 `scripts`；`sheep-api` 在 `LoaderReadyEvent` 之前加载脚本，绑定 `Sheep` 门面（事件（含可取消前置事件）、Hook、调度、按 mod 配置、动作、内容、UI、世界访问），按脚本隔离错误，并将 `scripts/` 排除在 overlay 候选之外。新增 `docs/SCRIPTING.md` 与仅源码的 `examples/example-script-mod/`。
- **overlay/JSON 补丁预检加固**：`OverlayEngine` 现在为无效补丁、缺失基础文件和补丁应用失败记录诊断信息；`preflight` 报告这些信息与加载顺序冲突；`doctor` 已经显示冲突数量；目录/压缩包 overlay 扫描排除 `scripts/`。
- **AI Hook**：`AI_Manager.updateAll()`（`AiUpdateEvent`）以及 6 个按文明的可取消决策步骤（`AiDecisionEvent`：build_invest、recruit_army、recruit_generals、cores_religion、move_units、reorganize_peace）。
- **战斗内部逻辑**：`BattleManager.addBattle(Battle)`（`BattleCreatedEvent`）与 `Battle.updateBattle()`（`BattleUpdateEvent`），带 `BattleView` 元数据。
- **和平条约条款**：在 `PeaceTreaty.enforceDemands(boolean)` 之前提供可取消的 `PeaceTreatyEvent`，带 `PeaceTreatyView`（战争键、文明 id、索要省份、金币、战争赔款、附庸化、政体/宗教要求、军事通行、羞辱、归还省份、分数）。
- **事件条件/结果 Hook**：`Event.runTriggers(int)`（`EventTriggerEvent`，含事件 id/文明/是否通过）与可取消的 `EventOption.executeOutcome(int)`（`EventOutcomeEvent`）。
- **原生菜单注入**：ASM 生成的 `Button` 子类带 Java 回调注册表；`NativeMenu.addButton(...)` 用于一次性注入，`NativeUi.addButton(ScreenId, ...)` 用于在安全帧边界注入的按界面持久按钮；移除时注销回调。
- 核心 Hook 现在共有 **67 条 Hook / 22 个目标类**（三个受支持构建均经离线验证）；`GameContractTest` 扩展了新玩法与原生按钮反射契约；新增脚本运行时与原生按钮生成测试。
- 未将版本提升到 0.9/1.0：在真实游戏验证继续期间保持为 0.8.5。

## 0.8.0 — 面向 1.0 加固（诊断与游戏内管理器）
- **诊断报告（`report` / `bugreport`）**：新增 `java -jar sheep-installer.jar report [--output <zip>]` 命令与 GUI 的“导出报告”按钮；写入 zip 包，包含环境、状态、doctor、overlay 诊断、适配器摘要、mod 清单、状态/配置文件与日志尾部（每个日志最后 512 KB）。不包含游戏文件或签名密钥。
- **预检校验（`preflight`）**：overlay 试运行校验；报告 mod 解析错误、未解析的 overlay 目标与加载顺序冲突（同一目标有多个 mod 提供内容）。`doctor` 现在会提到加载顺序冲突并指向 `preflight`。
- **游戏内 Mod 管理器**：按 **F10**（或使用主菜单工具栏按钮 **Mod Manager**，或 `SheepApi.ui().openModManager()`）打开内置覆盖面板，显示加载器/API/适配器信息、已安装 mod（id/名称/版本/包/加载状态）、为下次启动切换 mod（安全写入 `sheep-mod/config.json`，保留顺序与其他键；`sheep.api` 锁定为启用）以及最新日志尾部。主菜单工具栏现在始终包含内置 Mod Manager 入口。
- **新增 `SheepApi` 辅助接口**：`SheepApi.sheepHome()`、`Ui.openModManager()`、`Ui.closeModManager()`、`Ui.isModManagerOpen()`；新增 `ModManagerData` 工具类（带单元测试）。
- **文档**：新增 `docs/TESTING.md` 的 1.0 手动验收清单与本更新日志。

## 0.7.1 — 发布包清理
- 从 PC 发布包和安装器安装集合中移除示例/测试 mod；`sheep-mod/` 默认只包含 `sheep-api.jar`。
- 发布守卫拒绝发布包中出现任何 `examples/` 目录或示例 jar。

## 0.7.0 — sheep-api 重构
- 按 mod 配置（`SheepApi.config(modId, fileName)`）、`ModConfig.save()` 失败处理与 `trySave()`。
- `Actions` 返回带校验、主线程保护与失败日志的 `ActionResult`；修复 `cancelAllRecruits` 的假成功。
- `EventBus` 支持 `Dispatch.MAIN_THREAD`、监听器参数克隆、`Cancellable` 前置事件。
- 新增 20 条核心 Hook（共 55 条 / 16 个目标类）：可取消的宣战/建造/征兵/军队移动/省份归属/菜单点击/右键，以及建造取消/销毁、贷款、科技/研究、省份控制者、战斗开始/结束、围城状态/进度、法案通过、事件决策、悬停。
- 类型化内容包装（建筑/科技/事件/政体/宗教/法案/单位/军队/剧本）及按 id/tag 查询；`ProvinceData5`–`10` 与人口数据。
- 外交附庸/宗主/竞争者/防御协定/被担保方/关系；文明科技/贷款/厌战度；经济贷款。
- `Civilization.all` / `Province.all` / `Army.all` 按帧世界缓存；tag/name/key/owner 查询。
- UI：`ScreenIds` 覆盖全部 165 个 Steam `MenuManager` 视图字段；快捷键、主菜单工具栏按钮、Mod 设置中心/页面、确认/输入对话框；`NativeUi.enqueue` 安全修改队列；类型化 `NativeButton`/`NativeText`/`NativeSlider`。
- 按 mod 资源读取；`Localization` 读取游戏语言；`Scheduler.submit/callOnMainThread` 与基于秒的任务；`TextFormat` 区域设置稳定；`FontManager` 流泄漏修复。
- libGDX 编译基线为 1.10.0（Steam 运行时；兼容 2024 旧构建中的 1.13.0）。
- 针对三个受支持构建的离线 `GameContractTest`；16 类 / 55 条 Hook 变换测试；重写 `docs/API.md` 与 `docs/API_COOKBOOK.md`。

## 0.6.1 — 支持 Steam game.jar
- `GameTarget` 自动检测 Steam `game.jar`（优先）或旧版 `aoh3.exe`；捆绑适配器 `aoh3-win32-20261219`。
- 安装器记录 `launchFile`；status/doctor/GUI/CLI/启动脚本支持 `game.jar`；安装/卸载包装脚本自动检测两种布局。

## 0.6.0 及更早
- PC/移动端拆分、sheep-core 抽取、Mixin 0.15.5、数据/资源虚拟 overlay、JSON 补丁、语言 overlay、安装器/管理器图形界面、诊断 CLI、0.5.1 API 事件/动作/内容查询、移动端 APK 修改工具/运行时。

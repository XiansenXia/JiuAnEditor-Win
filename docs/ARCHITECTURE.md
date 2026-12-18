# 架构与实现说明

本文档补充说明久安编辑器 Windows 桌面版的模块划分、关键实现与设计取舍，方便二次开发与贡献代码。

## 1. 分层概览

| 层 | 主要文件 | 职责 |
| --- | --- | --- |
| 应用入口 | `Main.kt` | 创建 `AppState`、初始化窗口状态与无边框透明窗口、退出前落盘 |
| 状态中心 | `AppState.kt`、`Settings.kt`、`AppPaths.kt` | 标签页管理、编辑历史、搜索、自动保存、会话与设置持久化 |
| 语言定义 | `EditorLanguage.kt` | 5 种语言、扩展名映射、默认语言与显示名 |
| 编辑器 UI | `ui/CodeEditorView.kt`、`ui/Syntax.kt` | 自绘代码编辑区、语法高亮、选区 / 光标 / 视觉行换算 |
| 应用界面 | `ui/MainScreen.kt`、`ui/Components.kt`、`ui/Design.kt` | 顶栏、标签栏、侧栏文件树、输出面板、状态栏、设计系统 |
| 动效与窗口 | `ui/LiquidMotion.kt` | 液态弹性动效、无边框窗口拖动 |
| 浮层与弹窗 | `ui/CompletionPopup.kt`、`ui/SearchBar.kt`、`ui/Dialogs.kt`、`ui/ToolDialogs.kt`、`ui/FileDialogs.kt` | 补全浮层、搜索条、主题 / 输入 / 工具弹窗、自绘文件选择器 |
| 语言服务 | `Completion.kt`、`format/`、`lua/`、`cpp/`、`doc/`、`translate/` | 补全引擎、格式化器、大纲解析、GG 接口文档读取、翻译 |
| 运行器 | `LanguageRunner.kt`、`run/LuaRunner.kt`、`run/WinRunners.kt` | 内置 LuaJ 运行与外部工具链进程管理 |
| 词法分析 | `src/main/java/.../highlight/LuaLexer.java` | 从 Android 版复用的 Lua 词法分析器 |
| 测试 | `Smoke.kt`、`CompletionSelfTest.kt` | 无界面自检：运行器 / 格式化器 / 补全引擎 |

## 2. 启动与状态流

```mermaid
sequenceDiagram
    participant Main as Main.kt
    participant State as AppState
    participant Disk as %APPDATA%\JiuanEditor
    participant UI as EditorApp

    Main->>State: 创建并 init()
    State->>Disk: 读取 settings.json / session.json / recent.json / api_custom.json
    State->>State: 恢复会话标签，无会话时打开示例工作区
    Main->>UI: Compose Window(Undecorated + transparent)
    UI->>State: 订阅状态（Compose State）
    Note over UI,State: 编辑 / 补全 / 搜索 / 自动保存定时 tick
    Main->>State: 关闭窗口：flushAutoSaveNow + saveSession + persistSettings
```

- 所有标签页、设置、搜索状态集中在 `AppState` 中，Composable 通过读取其 `mutableStateOf` 字段自动重组。
- 自动保存由 `LaunchedEffect` 每 100ms 调用 `autoSaveTick()`；会话快照每 5 秒写入一次。
- `Settings` / `Recent` / `ApiDocStore` 等持久化都采用 JSON（org.json）。

## 3. 自绘代码编辑器

`CodeEditorView` 不使用第三方编辑器控件，而是基于 Compose `BasicText` / `TextLayoutResult` 自行绘制：

- **视觉行与光标**：使用 `getLineForOffset` / `getLineTop` / `getHorizontalPosition` 将字符偏移映射到屏幕坐标，
  同时支持软换行与水平滚动。行号栏按视觉行渲染。
- **当前行高亮**：定位公式为 `textPadTop + layout.getLineTop(visualLine)`。旧实现直接使用
  `layout.getLineTop(cursorLine)`，忽略了编辑区顶部内边距，导致高亮带整体上移；该问题已修复。
- **选区与搜索高亮**：根据字符范围计算矩形并绘制半透明色块；搜索命中单独使用强调色高亮。
- **输入与快捷键**：编辑区 `onPreviewKeyEvent` 统一处理 Tab 缩进、撤销 / 重做、复制行、注释、
  补全触发与搜索等快捷键；输入法合成期间设置 `isComposing`，避免自动保存写入拼音中间态。

## 4. 代码自动补全

`CompletionEngine` 不依赖任何 UI 类型，输入为源码文本与光标位置，输出候选列表：

- **触发**：输入字符、粘贴、`Ctrl+Space`、`Alt+/` 或菜单项。
- **上下文识别**：根据光标前缀识别 `gg.`、`std::`、模块名、普通标识符等场景。
- **候选来源**：
  - GG Lua：资源文件 `api_docs/gg_api.json` 中的 152 项接口用法与入参规则、自定义条目、`composeType`、Lua 关键字与标准库、当前文件符号
  - C / C++：`std::` 成员、当前文件函数 / 结构体 / 变量
  - Python：内置函数与常用标准库模块成员、当前文件定义
  - Java：常用类静态 / 实例成员、当前文件类型与方法
- **UI 呈现**：`CompletionPopup` 显示类型徽标、候选名、签名与文档；根据光标下方剩余空间决定向下或向上弹出，
  并夹在编辑区边界内。
- **自检**：`gradle completionCheck` 运行 44 项断言，覆盖 5 种语言的候选与插入行为。

### GG 接口数据的边界

- `gg_api.json` 只保存**公开文档里的接口名、调用写法与入参规则**（含默认值），供补全与文档中心查阅；
  工程内不保存官方文档译文，也不内置官方示例脚本，界面只提示「参数细节请查阅 GameGuardian 官方文档」。
- 工程内**不包含也不分发 GameGuardian 的任何实现代码、注入逻辑或 API 注册代码**；`gg.*` 在本地运行器里
  只是按文档表登记的同名占位函数，被调用时直接抛出「需要 GameGuardian 环境」的提示。
- 需要维护接口表时，改 JSON 即可，无需改动 Kotlin 代码。

## 5. 自动保存与会话恢复

- 每个标签维护 `lastEditAtMs`、`baselineText`、`dirty` 与输入法合成标记。
- `autoSaveTick()` 每 100ms 检查：
  1. 自动保存开关开启；
  2. 标签已修改且存在磁盘路径；
  3. 当前不处于输入法合成状态；
  4. `now - lastEditAtMs >= autoSaveIntervalMs`（0.2s / 1s / 3s）。
- 满足条件时静默写回原文件并更新保存基线、状态栏「已自动保存 HH:mm:ss」与标签脏标记。
- 写入失败每 5 秒最多提示一次 Toast，不清除脏标记，等待下一次重试。
- 未命名标签不写磁盘，但每 5 秒写入 `session.json`，重启后恢复内容。
- 关闭窗口（标题栏关闭按钮或窗口关闭事件）时立即 `flushAutoSaveNow()` 落盘。

## 6. 无边框窗口与圆角

- `Window(decoration = WindowDecoration.Undecorated(), transparent = true)` 去掉系统标题栏并获得透明背景。
- 根容器 `Surface` 使用 `RoundedCornerShape(16.dp)` 裁剪 + 1dp 描边，形成四角 R 角弧；
  窗口外透明区域由桌面合成显示。
- 顶栏右侧使用 Canvas 自绘最小化 / 最大化·还原 / 关闭按钮（关闭键悬停红底）。
- **拖动**：`Modifier.windowDrag` 位于顶栏最底层，只有空白区域会命中；指针移动超过系统阈值后，
  通过 `MouseInfo` 的屏幕坐标计算窗口位移，避免窗口移动后坐标漂移。
- **缩放**：Compose 1.9 无边框窗口自带 `UndecoratedWindowResizer`，支持四边与四角拖拽。
- **最大化**：系统级最大化会让无边框窗口覆盖任务栏，因此改为读取
  `GraphicsEnvironment.maximumWindowBounds`（工作区边界）并 `setBounds`，同时保存 `restoreBounds` 用于还原。

## 7. 液态动效系统

`ui/LiquidMotion.kt` 提供统一动效原语，全部受 `LocalLiquidMotion`（`settings.liquidMotionEnabled`）控制：

| 原语 | 效果 |
| --- | --- |
| `rememberLiquidScale` | 悬停放大 / 按压缩小，spring 阻尼 0.42 |
| `LiquidEntrance` | 弹窗与 Toast 的缩放 + 上浮 + 透明度入场 |
| `LiquidMenuBody` | 菜单从左上锚点纵向拉伸回弹（`scaleY 0.32 → 1`，`scaleX 0.84 → 1`） |
| `windowDrag` | 顶栏空白区拖动窗口 |

项目不包含任何扫光、极光、高光或流光效果；滑动、缩放、位移均只使用 Compose 内置动画 API。

## 8. 语法高亮与格式化

- **Lua**：复用 `LuaLexer.java`（来自 Android 版）做词法切分；`LuaBlockParser` 用于大纲提取。
- **C / C++ / Python / Java**：`ui/Syntax.kt` 按语言关键字、字符串、注释、数字、类型等规则着色；
  `CppOutline` 提取 C/C++ 函数与结构体大纲。
- **格式化器**：位于 `format/`，统一实现 `LanguageFormatter` 接口：
  - Lua / Python / C / C++：自写轻量 tokenizer + 缩进规则（零额外依赖）
  - Java：基于 JavaParser AST 输出
- 快捷键 `Alt+Shift+F` 调用当前标签对应格式化器；无格式化器时禁用。

## 9. 运行器设计

- `LanguageRunner` 根据 `EditorLanguage` 分派：
  - `GGLUA` → `run/LuaRunner.kt`：在进程内创建 LuaJ `Globals`，重定向 `print`，收集输出；
  - `PYTHON` / `JAVA` / `C` / `CPP` → `run/WinRunners.kt`：生成本地临时源码文件，调用 `py`/`python`、
    `javac`/`java`、`gcc`/`g++`/`clang` 编译运行，收集 stdout / stderr 与退出码。
- 输出面板支持拖动调整高度、清空与停止正在运行的外部进程。
- 未安装工具链时给出中文提示（例如 C/C++ 提示安装 MinGW-w64 / w64devkit / LLVM）。

## 10. 构建与打包

- toolchain：Kotlin 2.2.21、Compose 1.9.3 插件、JVM target 17、Gradle 8.13。
- `fatJar`：把 runtimeClasspath 全部解包进 `JiuanEditor-all.jar`，排除签名文件与 module-info。
- `dist`：
  1. `jlink` 生成运行时镜像，模块包含 `jdk.accessibility`（规避开启辅助功能时 AWT 启动失败）；
  2. `jpackage --type app-image --runtime-image` 生成 `dist/JiuanEditor/JiuanEditor.exe`。
- `.github/workflows/build.yml` 在 `windows-latest` 上运行编译、两项自检与 `gradle dist`，
  并将绿色版压缩包作为 Actions artifact 上传；打 `v*` tag 时自动创建 GitHub Release 并附带压缩包。

## 11. 测试与扩展建议

- 运行 `gradle completionCheck` 检查补全引擎（纯逻辑测试）。
- 运行 `gradle smoke` 检查格式化器与各语言运行器（需要本机 Python / JDK，C/C++ 可选）。
- 新增语言时的扩展点：
  - `EditorLanguage` 增加枚举与扩展名；
  - `format/` 实现对应 `LanguageFormatter`；
  - `ui/Syntax.kt` 增加高亮规则；
  - `Completion.kt` 增加候选项来源与自检断言；
  - `LanguageRunner` / `run/WinRunners.kt` 增加运行命令。
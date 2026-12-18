<div align="center">

# 久安编辑器 · Windows 桌面版

**基于 Kotlin + Compose Multiplatform 的开源跨语言代码编辑器**

面向 GameGuardian Lua 脚本与轻量代码开发的 Windows 桌面编辑器：多标签编辑、语法高亮、
代码自动补全、自动保存、一键格式化，以及 Lua / Python / Java / C / C++ 运行与输出。

![Platform](https://img.shields.io/badge/Platform-Windows%2010%2F11%20x64-0078D6?logo=windows&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2.21-7F52FF?logo=kotlin&logoColor=white)
![Compose](https://img.shields.io/badge/Compose%20Multiplatform-1.9.3-4285F4)
![JDK](https://img.shields.io/badge/JDK-17%2B-orange)
![Version](https://img.shields.io/badge/Version-0.5.120--win-blue)
![License](https://img.shields.io/badge/License-MIT-green)
![Build](https://github.com/XiansenXia/JiuAnEditor-Win/actions/workflows/build.yml/badge.svg)

[功能特性](#功能特性) · [技术架构](#技术架构) · [快速开始](#快速开始) · [快捷键](#快捷键) · [参与贡献](#参与贡献)

</div>

---

## 项目简介

**久安编辑器**最初是一款面向 Android 的轻量代码编辑器（[XiansenXia/JiuAnEditor](https://github.com/XiansenXia/JiuAnEditor)）。
本仓库是其 **Windows 桌面版**的完整开源实现：把 Android 工程中纯 Kotlin/Java 的语言服务模块（格式化器、Lua 运行器、
GG API 数据、大纲解析、日志翻译等）迁移到桌面端，并使用 **Compose Multiplatform Desktop** 重写了整套界面与编辑器。

桌面版保留了对 GameGuardian Lua（`.gglua` / `.lua`）脚本开发的良好支持，同时可用于 Python、Java、C、C++ 的
日常编写、格式化与本地运行。项目采用 MIT 协议开源，欢迎 Issue 与 Pull Request。

> 说明：GameGuardian 的 `gg.*` 是注入到 GameGuardian 运行环境中的 API，桌面端可以直接编辑、高亮、格式化脚本；
> 用内置 LuaJ 执行含 `gg.*` 的脚本时会给出明确的中文提示，需在 GameGuardian 中运行。

## 功能特性

- **多语言编辑**：Lua（GameGuardian Lua，识别 `.gglua` 与 `.lua`）、C、C++、Python、Java 语法高亮；行号、当前行高亮、自动换行、快捷符号栏；语言下拉菜单仅显示语言名，不附带扩展名后缀
- **代码自动补全**：输入或粘贴时自动弹出候选浮层，`Ctrl+Space` / `Alt+/` 或菜单手动触发；`↑↓` 选择、`Enter` / `Tab` 接受（函数自动补全 `()` 并定位光标）、`Esc` 关闭、支持鼠标悬停与点击
  - GG Lua：`gg.*` 官方 API / AGG 扩展的用法与入参规则（来自内置接口文档 JSON）+ 自定义文档 + `composeType`、Lua 关键字与标准库、本文件变量与函数
  - C / C++：`std::` 成员、本文件函数 / 结构体 / 变量
  - Python：内置函数、`math` / `os` / `os.path` / `sys` / `json` / `random` / `time` / `re` 模块成员、本文件定义
  - Java：常用类静态成员与实例方法、本文件类型与方法
- **自动保存**：默认开启，停止输入 1 秒后将有磁盘路径的未保存标签静默写回原文件（可选 0.2 / 1 / 3 秒，设置自动记忆）；状态栏显示「已自动保存 HH:mm:ss」；中文输入法合成拼音期间暂不写盘；写入失败会 Toast 提示并保持未保存状态等待重试；关闭窗口时立即写盘；未命名标签由会话快照每 5 秒保存并在下次启动恢复
- **搜索与替换**：正则、区分大小写、整词匹配、上一个 / 下一个（`F3` / `Shift+F3`）、全部替换，全文命中高亮
- **一键格式化**：Lua / GGLUA、Python、Java（基于 javaparser）、C、C++（`Alt+Shift+F`）
- **多语言运行（F5）**：Lua 使用内置 LuaJ 5.2 解释器；Python / Java / C / C++ 调用本机工具链；输出面板可拖动高度，带「停止」按钮与运行日志
- **GG 脚本工具箱**：Lua / C / C++ 函数大纲（`Ctrl+Shift+O`）、API 文档中心（152 项接口用法与入参规则，纯文档数据，可增删自定义条目）、插入 GG 常驻菜单示例、日志 / 报错翻译、进制转换
- **接口数据的边界**：项目只收录 GG / AGG 的公开接口名与调用写法（入参名、默认值），不含官方文档译文、官方示例脚本，也不含也不分发 GameGuardian 的实现代码或 API 注册代码；本地 Lua 解释器里的 `gg.*` 只是同名空占位，调用即提示需要 GameGuardian 环境；参数语义请在 GameGuardian 官方文档查阅
- **工作区与文件**：资源管理器文件树（新建文件 / 文件夹、重命名、删除、打开文件夹、刷新）、最近文件、会话恢复、多标签与未保存关闭确认
- **自绘文件选择器**：用 Compose 实现的文件 / 文件夹选择器替代系统 AWT / Swing 弹窗，支持快速访问、磁盘根、可编辑路径栏、新建文件夹、仅代码文件筛选、单击选中 / 双击确认
- **桌面级窗口体验**：无边框透明窗口 + 16dp 圆角裁剪（四角平滑 R 角弧、1dp 细描边），顶栏内置最小化 / 最大化·还原 / 关闭按钮；支持顶栏空白区拖动、四边 / 四角缩放；自定义最大化贴合任务栏工作区（不遮挡任务栏），还原回到原位置
- **界面与主题**：默认「晴空蓝」浅色卡片式界面（参考 Argus 的浅灰底 + 白色圆角卡片风格），共 9 套预设主题（晴空蓝、暗夜紫、纯黑 OLED、深海蓝、森林绿、石板灰、米黄纸、浅灰、樱花粉）+ 自定义背景 / 前景 / 强调色；支持字号 12–20、行号 / 换行 / 符号栏开关
- **液态动效**：菜单从触发点弹性纵向生长并回弹、弹窗与 Toast 弹性入场、控件悬停 / 按压弹性缩放；无扫光 / 极光 / 高光等光效；可在「设置 → 液态动画」一键关闭
- **编辑体验**：撤销 / 重做（600 ms 合并、最多 200 步）、复制当前行、切换注释、跳转行、剪贴板复制、Toast 提示、窗口最小尺寸 1060×680
- **当前行高亮修复**：按文本布局的视觉行定位并计入编辑区内边距偏移，自动换行模式下同样准确；行号栏同步高亮当前行号并带左侧强调条

## 技术架构

### 技术栈

| 层次 | 技术 | 说明 |
| --- | --- | --- |
| 开发语言 | **Kotlin 2.2.21**、Java 17 | 应用主体使用 Kotlin；复用 Android 版的 Java Lua 词法分析器 |
| UI 框架 | **Compose Multiplatform Desktop 1.9.3** | Material 3、Material Icons Extended；自绘代码编辑器、浮层、菜单与窗口控制按钮 |
| 运行环境 | JVM 17（构建使用 **JDK 21**） | 打包时通过 `jlink` + `jpackage` 生成自带精简 JRE 的绿色版 |
| Lua 运行 | **LuaJ 3.0.1**（Lua 5.2） | 内置解释器，无外部依赖 |
| Java 格式化 | **JavaParser 3.28.2** | Java 源码解析与格式化 |
| JSON | **org.json 20240303** | 设置、会话、最近文件、自定义 API 文档持久化 |
| 构建 | **Gradle 8.13** | Kotlin JVM + Compose 插件；含自检、胖 Jar、绿色版打包任务 |
| 持续集成 | **GitHub Actions** | Windows 环境自动编译、运行自检并上传绿色版构建产物 |

### 总体架构

```mermaid
flowchart LR
    subgraph UI[Compose Desktop 界面层]
        Main[MainScreen / HeaderBar / TabBar]
        Editor[CodeEditorView<br/>自绘代码编辑区]
        Popup[CompletionPopup / SearchBar / Dialogs]
        Motion[LiquidMotion<br/>弹性动效与窗口拖动]
    end

    State[AppState 状态中心<br/>标签 / 脏标记 / 自动保存 / 会话]

    subgraph Lang[语言服务层]
        Syntax[Syntax + LuaLexer<br/>语法高亮与行列换算]
        Completion[CompletionEngine<br/>代码补全]
        Format[format/*<br/>5 种语言格式化器]
        Outline[lua/LuaBlockParser<br/>cpp/CppOutline]
        Runner[LanguageRunner<br/>run/LuaRunner + WinRunners]
        Docs[doc/ApiDocStore<br/>GG 接口文档读取]
        Translate[translate/Translator]
    end

    Disk[(本地磁盘<br/>工作区文件)]
    Conf[(%APPDATA%\JiuanEditor<br/>settings/session/recent/api_custom)]
    Ext[本机工具链<br/>python / javac / gcc / clang]

    UI --> State
    UI --> Lang
    State --> Disk
    State --> Conf
    Completion --> Docs
    Runner --> Ext
```

### 核心实现说明

1. **自绘代码编辑器（`ui/CodeEditorView.kt`）**
   - 不使用第三方编辑器控件，基于 Compose `TextLayoutResult` 计算视觉行、光标位置、选区与行号，支持自动换行与水平滚动。
   - 当前行高亮使用 `textPadTop + layout.getLineTop(visualLine)` 定位，并按 `layout.getLineForOffset(cursorOffset)` 取视觉行，
     修复了带内边距时高亮整体上移的问题；左侧另绘 2.5dp 强调条，行号栏同步高亮。
   - 撤销 / 重做栈按 600ms 合并输入，最多保留 200 步。

2. **无边框透明圆角窗口（`Main.kt` + `ui/LiquidMotion.kt` + `ui/MainScreen.kt`）**
   - 使用 Compose 1.9 的 `WindowDecoration.Undecorated()` 去掉系统标题栏，并设置 `transparent = true`。
   - 根容器通过 `RoundedCornerShape(16.dp)` 裁剪并绘制 1dp 描边，四角露出桌面形成平滑 R 角弧。
   - 窗口拖动使用屏幕坐标（`MouseInfo`）计算位移，拖动层位于顶栏控件下层，不影响按钮点击；
     四边 / 四角缩放由 Compose 的 `UndecoratedWindowResizer` 提供。
   - 「最大化」不使用系统 `MAXIMIZED_BOTH`（无边框窗口会盖住任务栏），而是通过
     `GraphicsEnvironment.maximumWindowBounds` 贴合工作区，并记录 `restoreBounds` 供还原。

3. **液态动效系统（`ui/LiquidMotion.kt`）**
   - `LocalLiquidMotion` 由设置项 `liquidMotionEnabled` 下发，可全局关闭。
   - `rememberLiquidScale`：基于 `InteractionSource` 的悬停 / 按压缩放，spring 阻尼比 0.42，保留轻微弹性回弹。
   - `LiquidEntrance`：弹窗与 Toast 的缩放入场；`LiquidMenuBody`：菜单从左上锚点纵向拉伸回弹（仅形变，无光效）。
   - 全部动画只使用 Compose 的 `animateFloatAsState` / `spring`，不引入额外依赖。

4. **代码自动补全引擎（`Completion.kt` + `ui/CompletionPopup.kt`）**
   - 引擎与 UI 解耦、不依赖 Compose，可无界面运行；根据光标前缀与上下文决定候选来源并排序。
   - 内置 44 项断言自检（`gradle completionCheck`），覆盖 GG Lua / C / C++ / Python / Java。
   - 浮层锚定在光标右下，空间不足时自动翻到上方并夹在编辑区范围内；支持键盘与鼠标操作。

5. **自动保存（`AppState.kt`）**
   - 每个标签记录 `lastEditAtMs` 与输入法合成状态；`autoSaveTick()` 每 100ms 检查一次，
     满足「有修改、有路径、非合成中、停止输入超过间隔」才写盘。
   - 写入成功后更新保存基线并清除标签红点与标题 `*`；失败按 5 秒限流 Toast 提示。
   - 关闭窗口时执行 `flushAutoSaveNow()` → `saveSession()` → `persistSettings()` 完整退出流程。

6. **语法高亮与格式化（`ui/Syntax.kt` + `format/` + `highlight/`）**
   - Lua 复用 Android 版的 Java `LuaLexer`；C / C++ / Python / Java 使用轻量词法高亮。
   - 格式化器覆盖 Lua（自写 tokenizer，零依赖）、Python、C、C++、Java（JavaParser AST）。

7. **运行器（`LanguageRunner.kt` + `run/`）**
   - Lua 使用内置 LuaJ 进程内执行；其余语言通过 `ProcessBuilder` 调用本机工具链，支持停止与标准输出 / 错误流收集。

8. **持久化与文件选择**
   - 配置目录：`%APPDATA%\JiuanEditor`（`settings.json` / `session.json` / `recent.json` / `api_custom.json`）。
   - 首次启动默认工作区为 `文档\你的代码`，并生成示例文件 `第一行代码.lua`。
   - 文件 / 文件夹对话框全部用 Compose 自绘，不依赖 Swing `JFileChooser`。

9. **打包与分发（`build.gradle`）**
   - `fatJar`：生成 `build/libs/JiuanEditor-all.jar`。
   - `dist`：先 `jlink` 生成精简运行时（含 `jdk.accessibility`，避免开启系统辅助功能时 AWT 报
     `Assistive Technology not found: AccessBridge`），再 `jpackage --runtime-image` 生成
     `dist/JiuanEditor/JiuanEditor.exe` 绿色版。
   - 未启用 Compose 的 MSI/EXE 安装包任务（需要联网下载 WiX 工具集，国内网络容易超时）。

更详细的设计说明见 [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)。

### 项目结构

```text
.
├─ src/main/kotlin/com/miyoshi/editor/
│  ├─ Main.kt / AppPaths.kt / Settings.kt / AppState.kt / EditorLanguage.kt
│  ├─ LanguageRunner.kt / Smoke.kt / Completion.kt / CompletionSelfTest.kt
│  ├─ format/        Lua / Python / C / C++ / Java 格式化器
│  ├─ run/           LuaRunner（LuaJ）、WinRunners（外部工具链）
│  ├─ lua/           LuaBlockParser（Lua 大纲）
│  ├─ cpp/           CppOutline（C/C++ 大纲）
│  ├─ doc/           ApiDocStore（读取接口文档 JSON + 自定义条目）
│  ├─ translate/     Translator（日志 / 报错翻译）
│  └─ ui/            EditorTheme / Design / Syntax / CodeEditorView / Components /
│                    SearchBar / Dialogs / ToolDialogs / FileDialogs / CompletionPopup /
│                    LiquidMotion / MainScreen
├─ src/main/java/com/miyoshi/editor/highlight/   LuaLexer / LuaType / CharSeqReader
├─ src/main/resources/api_docs/gg_api.json       GG/AGG 接口用法与入参规则（纯文档数据，152 项）
├─ src/main/resources/icons/app.png | app.ico     应用图标（窗口 / 任务栏 / exe）
├─ tools/make_icon.ps1                            图标生成脚本（改配色或字形后重跑即可）
├─ docs/ARCHITECTURE.md                          架构与实现细节
├─ .github/workflows/build.yml                   Windows CI 构建与打包
├─ build.gradle / settings.gradle / gradle.properties
├─ CHANGELOG.md
├─ CONTRIBUTING.md
├─ NOTICE.md                                     第三方接口声明
└─ LICENSE（MIT）
```

## 快速开始

### 环境要求

- Windows 10 / 11 x64
- **JDK 21**（需包含 `jlink` 与 `jpackage`，设置 `JAVA_HOME`）
- **Gradle 8.13**（项目未内置 wrapper，可自行安装或使用 IDE 的 Gradle 支持）
- 首次构建需能访问 Maven Central / Google Maven，用于下载 Compose 与依赖
- 运行 Python / Java / C / C++ 需本机已安装对应工具链（见下方[运行器依赖](#运行器依赖)）

### 从源码运行

```bash
git clone https://github.com/XiansenXia/JiuAnEditor-Win.git
cd JiuAnEditor-Win

# 设置 JAVA_HOME 指向 JDK 21 后：
gradle compileKotlin   # 编译
gradle run             # 直接启动编辑器
```

### 构建与自检

```bash
gradle completionCheck  # 补全引擎无界面自检（44 项断言）
gradle smoke            # 无界面自检：5 个格式化器 + Lua/Python/Java/C/C++ 运行器
gradle fatJar           # 生成 build/libs/JiuanEditor-all.jar（单文件胖 jar）
gradle dist             # 生成 dist/JiuanEditor 绿色版（jlink 运行时 + jpackage 启动器）
```

生成后的 `dist/JiuanEditor/JiuanEditor.exe` 为免安装绿色版，内置精简 JRE 21，双击即可运行；
可用 `Compress-Archive -Path dist/JiuanEditor -DestinationPath dist/JiuanEditor-win-x64-0.5.120.zip` 打压缩包分发。

也可以直接运行 `java -jar build/libs/JiuanEditor-all.jar`（需要本机 JDK 21）。

GitHub Actions 会在 Windows 环境自动执行编译、自检与 `gradle dist`，并在 Actions 页面提供
`JiuanEditor-win-x64` 构建产物。

### 运行器依赖

| 语言 | 依赖 | 说明 |
| --- | --- | --- |
| Lua（GameGuardian，识别 `.gglua` / `.lua`） | 无（内置 LuaJ 3.0.1） | `gg.*` 为 GameGuardian 注入 API，桌面端直接调用会给出明确提示 |
| Python | `py` 或 `python` | 本机 Python 3 即可 |
| Java | `javac` + `java` | 需 JDK（`java` / `javac` 在 PATH） |
| C / C++ | `gcc` / `g++` 或 `clang` / `clang++` | 需 MinGW-w64（或 w64devkit、LLVM）并把 `bin` 加入 PATH |

## 快捷键

| 快捷键 | 功能 |
| --- | --- |
| `Ctrl + N` / `Ctrl + O` / `Ctrl + S` / `Ctrl + W` | 新建标签 / 打开文件 / 保存 / 关闭当前标签 |
| `Ctrl + Shift + S` | 另存为 |
| `Ctrl + F` | 查找 / 替换 |
| `F3` / `Shift + F3` | 查找下一个 / 上一个 |
| `Ctrl + G` | 跳转到行 |
| `Ctrl + Space` / `Alt + /` | 手动触发代码补全 |
| `Tab` | 缩进 4 个空格 |
| `Ctrl + D` | 复制当前行到下一行 |
| `Ctrl + /` | 注释 / 取消注释 |
| `Ctrl + Z` / `Ctrl + Y` | 撤销 / 重做 |
| `Ctrl + A` | 全选 |
| `Alt + Shift + F` | 格式化当前文件 |
| `Ctrl + Shift + O` | 函数大纲 |
| `F5` | 运行当前文件 |
| `Esc` | 关闭搜索 / 补全浮层 |

## 主题

- 9 套预设主题：**晴空蓝（默认）**、暗夜紫、纯黑 OLED、深海蓝、森林绿、石板灰、米黄纸、浅灰、樱花粉
- 自定义主题：可单独设置背景色、前景色与强调色
- 字号 12–20、显示行号、自动换行、快捷符号栏等开关均会自动记忆
- 主题与设置在「设置」菜单中实时切换，写入 `settings.json`

## 数据目录

应用数据保存在 `%APPDATA%\JiuanEditor`：

| 文件 | 内容 |
| --- | --- |
| `settings.json` | 语言、字号、主题、自动保存 / 自动补全 / 液态动画开关与间隔等 |
| `session.json` | 当前打开的标签、未命名标签正文、活动标签、光标位置等会话快照 |
| `recent.json` | 最近打开文件列表 |
| `api_custom.json` | 用户自定义的 GG API 文档条目 |

删除该目录可恢复首次启动状态。

## 从 Android 版迁移说明

**已复用 / 移植：**

- 纯 Kotlin / Java 模块：Lua / Python / C / C++ / Java 格式化器、Lua 词法分析器、Lua 运行器、GG API 数据、Lua / C++ 大纲解析、日志翻译
- 编辑能力：多标签、文件树、搜索替换、自动补全、自动保存、主题系统、工具菜单等

**Android 专属、桌面版不包含：**

- 悬浮球 / 悬浮面板（依赖 Android `SYSTEM_ALERT_WINDOW` 前台服务）
- 内存工具（`/proc/<pid>/mem` 读写、root 守护进程）
- 内置 arm64 clang / lld 与 NDK 下载、APK 打包安装
- ELF 清理与混淆、在线更新、云盘、内置 sh 终端

## 已知限制

- 目前仅提供 Windows x64 绿色版，未制作 MSI / EXE 安装包与自定义应用图标
- C / C++ 运行依赖用户自行安装的本机编译器
- Windows 中英文输入法下，部分自动化脚本发送字母时可能被输入法拦截（应用本身支持中文输入）
- 自带翻译功能需要联网访问外部翻译接口，离线时会提示失败

## 参与贡献

欢迎提交 Issue 和 Pull Request：

1. Fork 本仓库并创建分支：`git checkout -b feat/your-feature`
2. 遵循现有代码风格（Kotlin 官方代码风格、4 空格缩进），尽量保持模块边界清晰
3. 涉及补全 / 格式化 / 运行器的改动，请先运行 `gradle completionCheck` 与 `gradle smoke` 并确保通过
4. 在 Pull Request 中说明改动内容、测试方式与相关 Issue 编号

提交 Bug 时建议附上：系统版本、复现步骤、相关日志或截图。也欢迎直接提交功能想法。

## 免责声明

- 本项目仅供学习交流与合法脚本 / 代码开发使用，请勿用于任何违反法律法规或侵犯他人权益的用途。
- 使用本软件产生的一切后果由使用者自行承担。
- GameGuardian 及相关名称归其各自权利人所有，本项目与 GameGuardian 官方无关。
- 本项目不含 GameGuardian / AGG 的实现代码、注入逻辑或 API 注册代码；仅内置接口名与调用写法，详见
  [第三方接口声明](NOTICE.md)。

## 开源协议

本项目基于 [MIT License](LICENSE) 开源。

Copyright © 2026 XiansenXia
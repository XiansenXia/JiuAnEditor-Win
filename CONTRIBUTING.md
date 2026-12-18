# 参与贡献

感谢你愿意改进久安编辑器 Windows 桌面版！提交 Issue 或 Pull Request 前，请先阅读以下约定。

## 提交 Issue

- **Bug 反馈**：请说明系统版本、编辑器版本、复现步骤、期望结果与实际结果；如有日志、报错文本或截图更好。
- **功能建议**：请描述使用场景与期望行为，必要时给出交互草图或参考实现。
- 提交前可以先搜索已有 Issue，避免重复。

## 开发环境

- Windows 10 / 11 x64
- JDK 21（`JAVA_HOME` 指向 JDK 21，需包含 `jlink` / `jpackage`）
- Gradle 8.13
- 首次构建需可访问 Maven Central / Google Maven

## 本地构建与自检

```bash
gradle compileKotlin    # 编译
gradle run              # 启动应用
gradle completionCheck  # 补全引擎自检（44 项断言）
gradle smoke            # 格式化器与语言运行器自检
gradle fatJar           # 生成单文件胖 jar
gradle dist             # 生成 dist/JiuanEditor 绿色版
```

提交 PR 前请确保 `gradle compileKotlin`、`gradle completionCheck` 通过；涉及格式化器 / 运行器的改动请同时运行 `gradle smoke`。

## 代码约定

- Kotlin 使用官方代码风格（4 空格缩进）；Java 文件保持现有格式。
- 业务状态尽量放在 `AppState` / 纯逻辑模块中，Composable 只负责展示与交互。
- 补全、格式化、运行器等纯逻辑优先写成不依赖 UI 的代码，便于用无界面自检覆盖。
- 新增 / 修改用户可见文本时请保持中文表述一致。
- 不要提交 `build/`、`dist/`、`.gradle/`、本地截图或个人配置目录；`.gitignore` 已做默认排除。

## Pull Request 流程

1. Fork 本仓库，从 `main` 创建分支：`git checkout -b feat/your-feature`
2. 完成开发与自检，保持提交信息清晰（建议使用 `feat:` / `fix:` / `docs:` / `refactor:` 前缀）
3. 提交 Pull Request，说明改动内容、关联 Issue 与测试方式

## 开源协议

提交贡献即表示你同意你的代码以 [MIT License](LICENSE) 在本仓库中发布。
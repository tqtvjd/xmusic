# XMusic AI 研发协作总规范

> 本文件是 **XMusic** 项目的最高工程约束，所有在本仓库工作的 AI 与开发者均须严格遵守。

## 1. 项目定位与目标
- **项目名称**：XMusic（包名：`com.xmusic.app`）
- **技术栈**：Kotlin Multiplatform (KMP) + Compose Multiplatform (CMP)
- **V1 目标平台**：Android（`minSdk = 26`、`compileSdk = 37`、`targetSdk = 35`），同时保持 `commonMain` 跨平台兼容，不阻断后续扩展 iOS / Desktop。
- **架构参考**：参考 [`lyswhut/lx-music-mobile`](https://github.com/lyswhut/lx-music-mobile) 的“元数据适配层 + 自定义 JS 音源脚本解析层”解耦设计。

## 2. 语言与沟通规范
- **全中文工作流**：AI 的思考、对话回复、技术文档、代码注释、KDoc、测试描述以及 Git 提交信息（Conventional Commits）**一律使用中文**（专有名词、类名、API 符号保留英文原名）。

## 3. 多模块依赖架构
严格遵循单向依赖，禁止循环依赖或跨 `feature` 引用：

```text
feature:search / feature:player / feature:source
        │
        ▼
core:source  /  core:player
        │
        ▼
core:script  /  core:network
        │
        ▼
   core:model  (纯 Kotlin 领域模型，零 UI/平台/网络依赖)
```

- `composeApp`：负责应用壳入口（`MainActivity`）、导航组装、Koin 依赖注入装配与 Android `MediaSessionService` 注册。

## 4. 核心工程红线
1. **跨平台洁癖**：`commonMain` 中严禁引入 `android.*`、`androidx.*` 或 `java.*`（如 `java.io`、`java.net`、`java.security`），平台能力必须通过接口或 `expect`/`actual` 隔离。
2. **合规与安全边界**：
   - **绝不内置**任何第三方版权破解接口、盗链直链或商业音源脚本；坚持“空壳播放器 + 用户自行导入 LX 自定义源脚本”模式。
   - JS 脚本沙箱（`quickjs-kt`）仅暴露 `globalThis.lx` 白名单 API，禁止本地文件读写；必须强制初始化超时（5s）与单次网络请求超时（15s），异常不得导致主进程崩溃。
3. **UI 零副作用**：Composable 仅接收不可变 `UiState` 与事件回调 lambda，严禁在 Composable 内直接调用 Ktor、Media3 或 `LxScriptEngine`。
4. **UI 风格**：遵循 Material 3 设计规范，Android 12+ 启用动态取色（Dynamic Color），低版本平滑回退至标准 M3 配色，开启 Edge-to-Edge。
5. **版本统一管理**：所有依赖版本统一登记在 `gradle/libs.versions.toml`，子模块禁止写死版本号；新增外部依赖前需先讨论确认。
6. **UI 原型先行**：所有视觉与交互改动必须先在 `docs/ui-prototype/` 完成 HTML 原型并经确认后再同步到 Compose（详见 `.agents/rules/04-ui-html-first.md`）。

## 5. 交付与构建门禁
任何阶段或功能修改完成前，必须执行并全部通过：
- `.\gradlew.bat checkCodeGuardrails`（自动化架构、KMP、并发、性能与安全红线门禁）
- `.\gradlew.bat testDebugUnitTest :core:model:jvmTest`
- `.\gradlew.bat :composeApp:assembleDebug`
- UI 改动需通过原型同步检查（`.githooks/commit-msg`）

### Android 真机直装与验证
- 已获授权安装时，先用 `adb devices -l` 核对目标。单设备执行 `adb install -r composeApp/build/outputs/apk/debug/composeApp-debug.apk`，同时连接真机与模拟器时用 `adb -s <序列号> install -r <APK路径>`，后续命令也指定同一设备。
- 使用同签名 APK 覆盖安装以保留应用数据。PLW110 实测直接安装返回 `Success`，无需手动点击安装。以实际输出和 `adb -s <序列号> shell dumpsys package com.xmusic.app` 中的安装更新时间为准；不要因签名冲突自行卸载或清数据。
- 验证桌面小组件时区分最近任务上滑、普通进程回收和系统强停。记录播放、通知、桌面按钮及进程退出原因，测试结束恢复临时桌面改动。

更多细节规则见 `.agents/rules/`，架构决策见 `docs/DECISIONS.md`，当前进度见 `docs/STATUS.md`，合规边界见 `docs/COMPLIANCE.md`。

## 6. AI 接力
- 接手前先读 `docs/HANDOFF.md`（无需主动读取 `docs/handoff-archive/`）；结束工作前必须更新其中「最近一次交接」一节。
- 发版时按次版本将上一已发布版本的交接记录无损归档至 `docs/handoff-archive/v<major>.<minor>.md`（细则见 `.agents/rules/01-workflow-and-git.md`）。
- `CLAUDE.md`、`GEMINI.md`、`.cursor/rules/xmusic.mdc`、`.github/copilot-instructions.md` 仅为指向本文件的入口，规范内容只在本文件与 `.agents/rules/` 维护。

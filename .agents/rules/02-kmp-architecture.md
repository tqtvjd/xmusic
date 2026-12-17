# KMP 架构、UI 与代码质量规范

## 1. 模块边界与跨平台隔离
- `commonMain` **严禁**出现 `android.*`、`androidx.*` 或 `java.*` 导入（包括 `java.io.*`、`java.net.*`、`java.security.*`）。
- 需要平台能力（如 Android Media3 播放、Dynamic Color 取色、文件读取）时，必须在 `commonMain` 定义清晰接口或 `expect` 声明，在 `androidMain` 提供实现。
- `feature:*` 模块**禁止互相依赖**，页面跳转与跨模块协调通过 `:composeApp` 导航层完成。
- `:core:model` 保持纯 Kotlin（开启 `jvm()` 编译与单测门禁），仅允许依赖 `kotlinx.serialization` 等零平台依赖的纯 KMP 基础库，不引入无用协程依赖。

## 2. 状态管理与 UI 规范（Material 3）
- 采用 **MVI / UDF 单向数据流**：ViewModel 对外暴露只读 `StateFlow<UiState>` 与明确的事件方法（或 `Intent`），Composable 保持无状态与零副作用。
- 严禁在 Composable 函数内部直接发起网络请求、操作播放器或调用 JS 沙箱。
- 视觉风格统一使用 **Material 3**，Android 12（API 31）及以上启用系统动态取色（`dynamicLightColorScheme` / `dynamicDarkColorScheme`），Android 8~11 自动回退到标准 M3 配色，全应用启用 Edge-to-Edge。

## 3. 代码质量与错误处理
- 单文件保持职责单一，建议控制在 **350 行以内**；禁止编写包揽搜索、解析、播控的 God ViewModel。
- 禁止空 `catch {}` 吞异常；所有业务失败统一映射为 `:core:model` 中定义的 `AppError`，并在日志与 UI 层给出清晰中文反馈。
- 为核心公共类、接口与非显而易见的业务逻辑编写简洁中文注释。

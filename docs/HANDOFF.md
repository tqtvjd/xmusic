# AI / 开发者接力指南（HANDOFF）

> 任何 AI 助手（Gemini、Copilot、Cursor、Codex 等）或新开发者接手本项目时，**先读本文件**，再按顺序阅读下列文档。每次结束工作前，**必须更新第 4 节「最近一次交接」**。
>
> 本文件仅保留当前最新版本周期的热数据（目标控制在 200 行以内）；历史版本交接已按次版本无损归档至 [`docs/handoff-archive/`](handoff-archive/)，**新会话接手无需读取归档**，仅在排查特定历史版本问题时按需查阅。

## 1. 阅读顺序
1. [`AGENTS.md`](../AGENTS.md) — 最高工程约束（全中文、模块依赖、红线、门禁）
2. [`.agents/rules/`](../.agents/rules/) — 细则：工作流与 Git、KMP 架构、安全合规、UI 原型先行
3. [`docs/STATUS.md`](STATUS.md) — 当前里程碑与踩坑备忘
4. [`docs/ROADMAP.md`](ROADMAP.md) — 产品目标、现状、优先级与发布条件。实施前查阅[任务与验收契约](IMPLEMENTATION_PLAN.md)
5. [`docs/DECISIONS.md`](DECISIONS.md) — 架构决策记录（不要推翻已定决策，变更须追加 ADR）
6. [`docs/COMPLIANCE.md`](COMPLIANCE.md) — 合规边界
7. 按需：[`docs/UI_DESIGN_SPEC.md`](UI_DESIGN_SPEC.md)、[`docs/ui-prototype/index.html`](ui-prototype/index.html)、[`docs/LX_SPEC_COMPAT.md`](LX_SPEC_COMPAT.md)、[`docs/LOCAL_VERIFY.md`](LOCAL_VERIFY.md)、[TRAE 宝接力说明](EXTERNAL_AI_HANDOFF.md)、[`docs/CODE_QUALITY_REMEDIATION.md`](CODE_QUALITY_REMEDIATION.md)（全项目代码质量审查整改排期与进度看板）

## 2. 环境与首次准备
```powershell
git config core.hooksPath .githooks      # 启用 UI 原型门禁
.\gradlew.bat testDebugUnitTest           # 单测
.\gradlew.bat :composeApp:assembleDebug   # 构建 APK
```
- JDK 17；`local.properties` 需自行配置 `sdk.dir`（不入库）。
- 本地真实音源验证见 `docs/LOCAL_VERIFY.md`，配置放 `_reference/`（已忽略，**禁止提交**）。

## 3. 工作约定（摘要）
- 改 UI：先改 `docs/ui-prototype/` → 用户确认 → 再改 Compose；纯逻辑改动提交信息加 `[skip-proto]`。
- 新增依赖：先与用户确认，登记到 `gradle/libs.versions.toml`。
- 提交：中文 Conventional Commits，原子提交，提交前两条 Gradle 门禁必须通过。
- 完成一个阶段：更新 `docs/STATUS.md`、`docs/ROADMAP.md`，重大决策追加 `docs/DECISIONS.md`。
- 发版归档：每次准备新版本时，将上一已发布版本的交接条目无损迁入 `docs/handoff-archive/v<major>.<minor>.md` 并更新下方归档索引（细则见 [01-workflow-and-git.md](../.agents/rules/01-workflow-and-git.md)）。

## 4. 最近一次交接

### 2027-01-01 Sentry 稳定性问题修复（XMUSIC-J / XMUSIC-H / XMUSIC-K）与 XMUSIC-F 清理

- **重复 Key 崩溃修复（`XMUSIC-J`）**：`SongListViewModel` 在读取本地歌单缓存、首屏拉取与分页合并时统一按 `"${platform.id}_${id}"` 去重；`SongListScreen` 在 `LazyVerticalGrid` 外层通过 `remember(state.items)` 统一去重后再派生 Featured 与网格项；`SwitchSourceDialog` 候选列表改用 `itemsIndexed` 并包含索引键。补充 `DiscoverCacheLifecycleTest` 跨页重复去重回归测试。
- **硬解失败软解回退（`XMUSIC-H`）**：`AudioOnlyMediaComponents.createAudioOnlyRenderersFactory` 开启 `MediaCodecAudioRenderer` 的 `enableDecoderFallback = true`（覆盖初始化阶段回退）；`Media3AudioPlayerEngine.classifyPlaybackErrorCode` 将 `ERROR_CODE_DECODING_FAILED` 归类为 `PlaybackErrorKind.UNSUPPORTED_FORMAT`（保留内部错误日志级别），以便运行中硬解异常时自动驱逐坏缓存并降级/换源兜底。
- **后台播放卡顿超时自愈（`XMUSIC-K`）**：`XMusicPlaybackService` 构建 `ExoPlayer` 时将 `setStuckPlayingDetectionTimeoutMs` 设为 `15_000ms`；`Media3AudioPlayerEngine` 对同一播放窗口首次 `ERROR_CODE_TIMEOUT` 触发单次原位 `seekTo` + `prepare` + 按需 `play` 自愈，并在 `syncPlayerState()` 与异常分支闭环抑制 `STATE_IDLE` 抢跑报错及暂停态误起播。补充 `Media3PlaybackErrorClassificationTest` 回归测试。
- **Sentry 清理**：已将 `v1.4.0+` 早已支持的 `XMUSIC-F`（`utils.crypto.aesEncrypt`）在 Sentry 标记为 `resolved`。

### 2027-01-01 v1.4.2 发版准备与终验通过

- 修复 `feature/mine/.../MineScreen.kt` 中「已缓存歌曲」入口标题未显式指定 `color = colors.onSurface` 导致的深色模式文字配色问题（`5117cec`）。
- 已将 `v1.4.1` 至 `5117cec` 之间的全部核心模块 JVM 化、纯 JVM 压测调优升格、在线元数据边界规范化、展示层解耦及深色模式修复纳入 `v1.4.2`（`versionCode = 10402999`），更新 [`composeApp/build.gradle.kts`](../composeApp/build.gradle.kts) 兜底版本号为 `"1.4.2"`，并将本周期历史交接条目无损归档至 [`docs/handoff-archive/v1.4.md`](handoff-archive/v1.4.md)。
- 已同步编写 [`docs/releases/v1.4.2.md`](releases/v1.4.2.md)、[`docs/releases/v1.4.2-tech.md`](releases/v1.4.2-tech.md) 与 [`docs/STATUS.md`](STATUS.md)。已完成终验门禁：`XMUSIC_RELEASE_VERSION_NAME=1.4.2` 下 `checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:core:source:jvmTest`、`:core:player:jvmTest`、`:tools:playback-bench:test` 与 `:composeApp:assembleDebug`（412 个任务，Debug APK `22,653,363` 字节 / `21.60 MB`，`versionName = "1.4.2"`，`versionCode = 10402999`）全部通过。

### 2026-12-31 沉浸听歌小游戏 H5（已隔离至 feat/immersive-h5）

- 原 `docs/ui-prototype/standalone/immersive.html` 沉浸听歌、音乐泡泡与指尖烟花 H5 实验原型（含 PLW110 5173 转发预览记录）已无损隔离至独立分支 `feat/immersive-h5`（`382a927`），不纳入 `v1.4.0`，留后续版本继续体验与同步 Compose。

## 5. 历史交接归档索引

> 新会话接手**无需读取**以下归档；仅在排查历史版本问题、回溯真机验收数据或审查结论时按需查阅。

| 版本系列 | 覆盖范围 | 日期区间 | 归档文件 |
| :--- | :--- | :--- | :--- |
| **v1.4** | v1.4.0 – v1.4.2 开发周期 | 2026-12-26 – 2027-01-01 | [`docs/handoff-archive/v1.4.md`](handoff-archive/v1.4.md) |
| **v1.3** | v1.3.0 – v1.3.3 | 2026-12-23 – 2026-12-26 | [`docs/handoff-archive/v1.3.md`](handoff-archive/v1.3.md) |
| **v1.2** | v1.2.0 | 2026-12-22 – 2026-12-23 | [`docs/handoff-archive/v1.2.md`](handoff-archive/v1.2.md) |
| **v1.1** | v1.1.0 – v1.1.5 | 2026-12-16 – 2026-12-22 | [`docs/handoff-archive/v1.1.md`](handoff-archive/v1.1.md) |
| **v1.0** | v1.0.0 – v1.0.3 | 2026-12-14 – 2026-12-16 | [`docs/handoff-archive/v1.0.md`](handoff-archive/v1.0.md) |
| **v0.x** | v0.1.0-alpha – v1.0.0 发布前 | 2026-12-11 – 2026-12-14 | [`docs/handoff-archive/v0.x.md`](handoff-archive/v0.x.md) |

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

### 2026-12-31 Release APK 瘦身优化与对抗式审查

- **切断 AppCompat 传递链**：移除 `koin-android` 依赖（[libs.versions.toml](file:///d:/AndroidDev/Proj/XMusic/gradle/libs.versions.toml)、[composeApp/build.gradle.kts](file:///d:/AndroidDev/Proj/XMusic/composeApp/build.gradle.kts)），改在 [XMusicApplication.kt](file:///d:/AndroidDev/Proj/XMusic/composeApp/src/androidMain/kotlin/com/xmusic/app/XMusicApplication.kt) 直接注册 `Context` / `Application` 单例，[AndroidAppModule.kt](file:///d:/AndroidDev/Proj/XMusic/composeApp/src/androidMain/kotlin/com/xmusic/app/di/AndroidAppModule.kt) 改为 `get<Context>()`，[MainActivity.kt](file:///d:/AndroidDev/Proj/XMusic/composeApp/src/androidMain/kotlin/com/xmusic/app/MainActivity.kt) 实现 `KoinComponent`。`androidx.appcompat` 由 132 类降至 4 类（`appcompat-resources` 少量兼容类），`androidx.fragment` 清零，`abc_*` 布局与图片资源大幅裁减。
- **Media3 纯音频管线**：新增 [AudioOnlyMediaComponents.kt](file:///d:/AndroidDev/Proj/XMusic/core/player/src/androidMain/kotlin/com/xmusic/core/player/AudioOnlyMediaComponents.kt) 与 [AudioOnlyMediaComponentsTest.kt](file:///d:/AndroidDev/Proj/XMusic/core/player/src/androidUnitTest/kotlin/com/xmusic/core/player/AudioOnlyMediaComponentsTest.kt)，并在 [XMusicPlaybackService.kt](file:///d:/AndroidDev/Proj/XMusic/core/player/src/androidMain/kotlin/com/xmusic/core/player/XMusicPlaybackService.kt) 改用 `ExoPlayer.Builder(context, renderersFactory, mediaSourceFactory)` 三参构造器彻底断开 `DefaultMediaSourceFactory` 静态引用（保留 `DefaultAudioOffloadSupportProvider` 与 `MetadataRenderer`）。`media3.extractor.mkv` 清零、`extractor.text` 58→2 类、`extractor.ts` 32→5 类、`exoplayer.video` 36→1 类。
- **语言过滤、`.so` 压缩与打包/混淆收紧**：[composeApp/build.gradle.kts](file:///d:/AndroidDev/Proj/XMusic/composeApp/build.gradle.kts) 配置 `localeFilters += listOf("zh", "zh-rCN", "en")`（`resources.arsc` 由 438.7 KB 降至 37.3 KB）、`jniLibs.useLegacyPackaging = true`（`libquickjs.so` 969.2 KB→433.1 KB）、排除 `/META-INF/androidx/**` 与 `/kotlin/**`；[proguard-rules.pro](file:///d:/AndroidDev/Proj/XMusic/composeApp/proguard-rules.pro) 移除过宽的 `com.xmusic.** { *** Companion; }`。
- **对抗式审查与验证**：核查 `usage.txt` 无 `@Serializable` 伴生/序列化器误删；为遵循 Apache-2.0 第三方声明条款，保留 `META-INF/SENTRY_THIRD_PARTY_NOTICES.md`。`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug`、`:composeApp:assembleRelease`（925 任务）全部通过；Release APK 由 5,795,667 字节（5.53 MB）降至 4,454,348 字节（4.25 MB），净减 **1,341,319 字节（1,309.88 KB / -23.14%）**。未实机安装验证。

### 2026-12-31 v1.4.0 发版收口与原子提交准备

- 已将 12-30/31 纳入 `v1.4.0` 的 6 项功能与优化（详情页顶部搜索与评论全屏、新春烟花与滑动优化、迷你播放器无歌手居中、已缓存歌曲/临时片段/自动补全与秒播修复、持久化异源映射缓存与音质前置裁剪）按模块拆分为原子提交入库 `dev`，并将对应交接条目无损归档至 [`docs/handoff-archive/v1.4.md`](handoff-archive/v1.4.md)。
- 已同步更新 [`docs/releases/v1.4.0.md`](releases/v1.4.0.md)、[`docs/releases/v1.4.0-tech.md`](releases/v1.4.0-tech.md) 与 [`docs/STATUS.md`](STATUS.md)。待执行阶段三 `XMUSIC_RELEASE_VERSION_NAME=1.4.0` 全量终验门禁与阶段四合并 `main` 打标发布；同级 `xmusic-skins` 仓库已推 `main`（`ac67a1b`），待在 GitHub Actions 手动触发预打包（`publish_to_index: false`）。

### 2026-12-31 沉浸听歌小游戏 H5（已隔离至 feat/immersive-h5）

- 原 `docs/ui-prototype/standalone/immersive.html` 沉浸听歌、音乐泡泡与指尖烟花 H5 实验原型（含 PLW110 5173 转发预览记录）已无损隔离至独立分支 `feat/immersive-h5`（`382a927`），不纳入 `v1.4.0`，留后续版本继续体验与同步 Compose。

## 5. 历史交接归档索引

> 新会话接手**无需读取**以下归档；仅在排查历史版本问题、回溯真机验收数据或审查结论时按需查阅。

| 版本系列 | 覆盖范围 | 日期区间 | 归档文件 |
| :--- | :--- | :--- | :--- |
| **v1.4** | v1.4.0 开发周期 | 2026-12-26 – 2026-12-31 | [`docs/handoff-archive/v1.4.md`](handoff-archive/v1.4.md) |
| **v1.3** | v1.3.0 – v1.3.3 | 2026-12-23 – 2026-12-26 | [`docs/handoff-archive/v1.3.md`](handoff-archive/v1.3.md) |
| **v1.2** | v1.2.0 | 2026-12-22 – 2026-12-23 | [`docs/handoff-archive/v1.2.md`](handoff-archive/v1.2.md) |
| **v1.1** | v1.1.0 – v1.1.5 | 2026-12-16 – 2026-12-22 | [`docs/handoff-archive/v1.1.md`](handoff-archive/v1.1.md) |
| **v1.0** | v1.0.0 – v1.0.3 | 2026-12-14 – 2026-12-16 | [`docs/handoff-archive/v1.0.md`](handoff-archive/v1.0.md) |
| **v0.x** | v0.1.0-alpha – v1.0.0 发布前 | 2026-12-11 – 2026-12-14 | [`docs/handoff-archive/v0.x.md`](handoff-archive/v0.x.md) |

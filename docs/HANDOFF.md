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

### 2026-12-25 修复 Sentry 生产错误报告（XMUSIC-6 / XMUSIC-4 / XMUSIC-A）及对抗式审查闭环

- **方案一：修复 Sentry 噪音过滤 R8 混淆失效与日志精准分级**（[SentryCrashReporter.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/diagnostics/SentryCrashReporter.kt)、[proguard-rules.pro](../composeApp/proguard-rules.pro)、[Media3AudioPlayerEngine.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/Media3AudioPlayerEngine.kt)）：
  - `SentryNonFatalQuotaGuard` 改为沿父类链匹配噪音异常，并将 `NOISE_CLASS_NAMES` 精准收口为外部网络与 Media3 外部数据源/容器解析异常（`HttpDataSourceException`、`InvalidResponseCodeException`、`UnrecognizedInputFormatException`），在 `proguard-rules.pro` 中以 `-keepnames` 保护对应类名，防止 Release R8 混淆导致守卫失效，同时保留 4000+ 内部解码器/音频轨道故障可正常上报。
  - `Media3AudioPlayerEngine.onPlayerError` 按错误码区分日志级别：2000..3999 外部源 I/O 与容器解析错误降级为 `logger.w`（记入本地诊断与 Breadcrumb），4000+ 内部解码器/音频输出故障保留 `logger.e`。
- **方案二：重构 Android 15/16 后台恢复前台服务策略**（[XMusicPlaybackService.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/XMusicPlaybackService.kt)）：
  - `resolveResumeMediaItems()` 移除入口处 API 35 强行 `beginResumeForeground()` 的逻辑，改为先校验是否存在可恢复曲目（`resumptionProvider != null` 且已注入 `recentTrack` 时非空），无内容时早退并及时执行 `finishResumeForeground()` 与 `stopSelf()`，由 Media3 在真正起播时统一走 `onUpdateNotification` 晋升前台。
  - `beginResumeForeground()`、`onUpdateNotification()`、`resumeInForeground()` 与 `Listener.onForegroundServiceStartNotAllowedException()` 中将 API 31+ 系统后台限制（`ForegroundServiceStartNotAllowedException`）降级为 `Log.w` + Breadcrumb，避免开机/强停后反复上报 Error。
- **方案三：补齐容器不支持单向降级与 403 换源兜底**（[AppError.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/AppError.kt)、[DefaultAudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt)）：
  - 为 `AppError.PlaybackError` 新增 `PlaybackErrorKind`（`GENERIC` / `HTTP_FORBIDDEN` / `UNSUPPORTED_FORMAT`）。
  - 发生 `UNSUPPORTED_FORMAT` 重试时，通过 `fallbackQualityCandidates` 复用 `TrackResolver` 严格单向降级路径（由高到低跳过已失败高音质），绝不反跳回原失败音质；发生 `HTTP_FORBIDDEN` 时，若当前为已换源备选平台且开启自动换源，则排除该平台直接切换下一可用源；原平台 403 则刷新直链重连。
  - 重试前通过 `LoadRequest.cacheToEvict` 在 `resolveJob` 内**同步等待** `evictTrackCache` 完成（1 秒超时保护）后再发起解析，消除异步清理与新流读取的并发竞态。
- **独立对抗式审查闭环（0 P0 + 2 P1 + 4 P2 全部修复）**：
  - **[P1]** 修复异步 `evictTrackCache` 与同步 `loadAndPlayCurrentTrack` 竞态；修复 `UNSUPPORTED_FORMAT` 降级经 `fallbackOrder()` 反跳回原失败音质的问题。
  - **[P2]** 修复 `ACTION_MEDIA_BUTTON` 触发无恢复曲目早退时遗漏 `finishResumeForeground()`/`stopSelf()` 的临时通知空挂问题；兼容仅注入 `resumptionProvider` 场景；精简 `NOISE_CLASS_NAMES` 避免吞掉 4000+ 内部解码器异常；补齐不反跳、evict 严格时序、唯一备选平台 403 收口等单测。
- **验证与状态**：新增 [Media3PlaybackErrorClassificationTest.kt](../core/player/src/androidUnitTest/kotlin/com/xmusic/core/player/Media3PlaybackErrorClassificationTest.kt)（4 项）、[PlaybackErrorRecoveryTest.kt](../core/player/src/commonTest/kotlin/com/xmusic/core/player/PlaybackErrorRecoveryTest.kt)（6 项）并扩展 [SentryNonFatalQuotaGuardTest.kt](../composeApp/src/androidUnitTest/kotlin/com/xmusic/app/diagnostics/SentryNonFatalQuotaGuardTest.kt)。运行 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全绿（395 tasks，8 类架构红线全部通过）；当前修改尚未提交。

### 2026-12-25 移除 Claude 入口文件并加入 Git 忽略名单

- 删除仓库中的 `CLAUDE.md`，在 [.gitignore](../.gitignore) 中追加忽略 `CLAUDE.md` 与 `.claude/`，并同步更新 [AGENTS.md](../AGENTS.md) 入口列表与本文件顶部说明；项目开源协议维持 Apache-2.0 不变。

### 2026-12-25 按版本归档历史交接记录并固化规范

- 将 `docs/HANDOFF.md` 此前累计的 1,159 行（约 321 KB）历史交接记录按次版本系列无损迁入 `docs/handoff-archive/`（`v1.3.md`、`v1.2.md`、`v1.1.md`、`v1.0.md`、`v0.x.md`），本文件瘦身至热数据区并附归档索引。
- 在 `.agents/rules/01-workflow-and-git.md` 与 `AGENTS.md` 中固化「交接文档按版本归档规范」，明确以发版为触发点进行滚动归档，新会话默认无需读取归档。

### 2026-12-25 准备 v1.3.2 发布

- 将「我的收藏」全部收藏跨分组搜索/新版排版/多选分组弹窗/公共组件统一与「歌单详情」固定封面圆角面板升级原子提交至 `main`（`80d9da9`），并还原无关的 `.github/workflows/release.yml` 换行符状态。
- 更新无标签构建回退版本为 `1.3.2`，补齐[用户更新说明](releases/v1.3.2.md)和[技术日志](releases/v1.3.2-tech.md)。
- 指定 `XMUSIC_RELEASE_VERSION_NAME=1.3.2` 运行三项门禁全部通过（395 个任务），Debug 包元数据为 `1.3.2` / `10302999`（24,529,864 字节）；复验各平台在线接口契约测试 60 通过 / 0 失败 / 2 跳过。
- 本次仅准备本地提交和附注标签 `v1.3.2`（`7a7aa7c`）。推送 `main` 与 `v1.3.2` 标签会触发 GitHub Actions 签名发布。

### 2026-12-25 「我的收藏」全部收藏跨分组搜索、新版排版、多选分组弹窗与公共组件统一（H5 + Compose 同步及对抗式审查闭环）

- **H5 原型确认与微调**（[docs/ui-prototype/index.html](ui-prototype/index.html)）：
  - 顶栏合并为 `52px` 单行（`←` + `我的收藏` + 无外边框主色选中态 `歌曲 | 歌单` 分段胶囊 + `⋮` 更多菜单收口「导入外部歌单 / 管理收藏分组 / 新建收藏分组」）。
  - 分组条首位新增虚拟分组 `全部 (去重总首数)`、末尾内联 `+ 新建` 胶囊；切分组保留搜索词；单分组搜索支持「其他分组 +K · 搜全部」与 0 匹配「在全部收藏中查看」兜底；歌单 Tab 复用吸顶搜索框。
  - 抽取全局 `.play-all-pill`（对齐排行榜 36px 规格）统一排行榜、歌单详情、我的收藏、试听记录 4 处；「收藏到分组」弹窗升级为多选模式（回显全部所属分组、取消勾选支持移除、全取消切换为「移除收藏」）。
- **公共组件抽取与升级**（`core:designsystem`）：
  - 新增 [XMusicPlayAllButton.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/XMusicPlayAllButton.kt) 并统一替换 [LeaderboardScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/LeaderboardScreen.kt)、[SongListDetailScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListDetailScreen.kt)、[FavoritesScreen.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/FavoritesScreen.kt)、[ListeningHistoryScreen.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/ListeningHistoryScreen.kt) 共 4 处。
  - 升级 [XMusicInlineSearchBar.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/XMusicInlineSearchBar.kt) 为圆角胶囊版（Draw 阶段延迟聚焦边框、搜索收起键盘清焦点、未聚焦点清空不强弹键盘），收藏页与播放队列共用；[XMusicTrackRow.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/XMusicTrackRow.kt) 新增限宽 `extraTag` 支持「全部收藏」视图轻标所属分组。
- **Compose 同步与多选分组弹窗**：
  - 新增 [AllFavoritesHelper.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/AllFavoritesHelper.kt) 与单测 [AllFavoritesHelperTest.kt](../feature/mine/src/commonTest/kotlin/com/xmusic/feature/mine/AllFavoritesHelperTest.kt)（5 项），重构 [FavoritesScreen.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/FavoritesScreen.kt)、[FavoriteSortComponents.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/FavoriteSortComponents.kt)、[FavoriteCategoryPickerSheet.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/FavoriteCategoryPickerSheet.kt) 与 [App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt)（我的大卡片曲目数改为全量去重总数）。
- **独立对抗式审查闭环（0 P0 + 5 P1 + 5 P2 全部修复）**：
  - **[P1]** 修复大列表异步排序吸顶锚定提前消费竞态（改为按目标 `(sortBy, sortOrder)` + 索引就绪校验）；为 `XMusicTrackRow` 的 `extraTag` 限制最大宽度 `108dp` 防挤没歌手/专辑；顶栏适配 `<372dp` 窄屏与大字号，列表动作条改用 `FlowRow` + 48dp 热区防截断；单次 `remember(categories)` 派生全量条目/标签/计数消除击键重复去重；多选弹窗裁剪失效分组 ID、改为 `heightIn` 防大字号裁切。
  - **[P2]** 带搜索词切入空分组保留搜索栏防隐形残留；拆分歌曲/歌单 Tab 独立 `LazyListState`；多选弹窗新建输入框补齐键盘 `ImeAction.Done` 回车提交；`XMusicInlineSearchBar` 搜索后清焦点且未聚焦点清空不强弹键盘；单分组 0 匹配时隐藏动作条重复「搜全部」胶囊（H5 与 Compose 同步）。
- **歌单详情固定封面 + 上滑圆角面板遮盖（H5 & Compose 双端同步 + 真机实测通过）**（[SongListDetailScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListDetailScreen.kt) & [docs/ui-prototype/index.html](ui-prototype/index.html)）：
  - **三层重构**：移除原 `HeroBottomArchShape`，改为 Layer 1 固定沉浸封面底层（不随列表上滑，文案区随上滑柔和淡暗，简介展开按钮视觉留在底层、透明热区位于滚动占位层防截流与漂移）+ Layer 2 透明滚动层携带实底圆角内容面板整体上滑遮盖（播放全部顶距收紧为 `12.dp`，顶部圆角随滑动后半程从 `20.dp` 平滑归零至 `0.dp`）+ Layer 3 顶栏与吸顶播放全部栏永远在最顶层。
  - **顶栏跟手渐现与零抖动吸顶**：上滑 `10%` 行程即提前开始渐现，经 `≥ 140dp` 行程随滑动距离 0 延迟平滑过渡至 100% 不透明；`showStickyPlayAll` 按 `actions` 项真实屏幕偏移 `offset <= topBarBottomPx` 像素级接管，消除原 `topPadding` 错位、高度差与重播动画闪烁。
- **验证与状态**：`.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（395 tasks，8 类架构红线全绿）；H5 `<script>` 语法校验通过。已覆盖安装至 PLW110 真机（`3B65BF01YNJ00000`）复验：固定封面不动 + 面板圆角上滑遮盖 + 简介展开/收起正常无位移无箭头漂移 + 圆角归零无缝吸顶零抖动，跨吸顶滑动 117 帧 `50th = 14ms`、`90th = 28ms`、`GPU 99th = 5ms`，零崩溃日志。已随 `80d9da9` 提交。

## 5. 历史交接归档索引

> 新会话接手**无需读取**以下归档；仅在排查历史版本问题、回溯真机验收数据或审查结论时按需查阅。

| 版本系列 | 覆盖范围 | 日期区间 | 归档文件 |
| :--- | :--- | :--- | :--- |
| **v1.3** | v1.3.0 – v1.3.1 | 2026-12-23 – 2026-12-24 | [`docs/handoff-archive/v1.3.md`](handoff-archive/v1.3.md) |
| **v1.2** | v1.2.0 | 2026-12-22 – 2026-12-23 | [`docs/handoff-archive/v1.2.md`](handoff-archive/v1.2.md) |
| **v1.1** | v1.1.0 – v1.1.5 | 2026-12-16 – 2026-12-22 | [`docs/handoff-archive/v1.1.md`](handoff-archive/v1.1.md) |
| **v1.0** | v1.0.0 – v1.0.3 | 2026-12-14 – 2026-12-16 | [`docs/handoff-archive/v1.0.md`](handoff-archive/v1.0.md) |
| **v0.x** | v0.1.0-alpha – v1.0.0 发布前 | 2026-12-11 – 2026-12-14 | [`docs/handoff-archive/v0.x.md`](handoff-archive/v0.x.md) |

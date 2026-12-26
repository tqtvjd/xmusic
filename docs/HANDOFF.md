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

### 2026-12-26 「我的收藏」全部视图删除/撤销、批量移除、清理重复歌曲与封面单字平台角标（H5 + Compose 同步及对抗式审查闭环）

- **H5 原型先行更新与首帧加载修复**（[docs/ui-prototype/](ui-prototype/)）：
  - 在 `docs/ui-prototype/src/styles/components.css`、`TrackRow.js`、`tracks.js` 新增无背景纯白粗体 + 柔和外侧深色描边的封面左下角单字平台角标（`.cover-platform-badge`，与 `MusicPlatform.resolveCompactChar` 对齐）；在 `Toast.js` 与 `player.css` 升级 `showProtoToast` 支持 4.5s 带「撤销」按钮的交互。
  - 在 `AnchoredMenu.js`、`favorites.js`、`favorites-manage.js`、`favorites.css` 完成「全部视图单曲 `⋮` 取消收藏（单分组直删+撤销、多分组弹出确认并提供调整分组）」「全部视图批量移除（支持带搜索结果作用域）」「顶栏 `⋮` 清理重复歌曲（按归一化歌名/歌手扫描、建议保留推荐、智能勾选/清空、点击封面独立试听、移除后撤销）」。
  - 在 `docs/ui-prototype/index.html` 与 `main.js` 增加内联 `proto-loading` 遮罩态，待 CSS 与路由初始化完成后再平滑显示主体，修复首页与刷新首帧 FOUC 闪烁。
- **Compose 1:1 同步**：
  - **设计系统**（[PlatformDisplayName.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/theme/PlatformDisplayName.kt)、[XMusicTrackRow.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/XMusicTrackRow.kt)）：新增 `MusicPlatform.localizedCompactChar()` 与 `XMusicCoverPlatformCornerBadge`（双层 `Text` 实现柔和描边、关闭冗余朗读、限制大字号放大），`XMusicTrackRow` 新增 `showCoverPlatformBadge` 与 `removeFromCategoryLabel` 参数。
  - **逻辑与编辑状态**（[FavoriteDedupeHelper.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/FavoriteDedupeHelper.kt)、[FavoriteTrackEdit.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/FavoriteTrackEdit.kt)）：抽离纯 Kotlin 归一化去重扫描、音质与分组数优先推荐策略、跨分组位置快照/还原映射与时长格式化；扩展 `FavoriteTrackEdit.Selection`（`isAllScope` / `searchQuery` / `scopedTracks`）与 `FavoriteTrackEdit.Dedupe`。
  - **存储与页面接线**（[UserPreferencesStorage.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/storage/UserPreferencesStorage.kt)、[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt)、[FavoritesScreen.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/FavoritesScreen.kt)）：新增原子 `removeTracksFromAllCategories` 与幂等保序 `restoreTracksToCategories`；在 `FavoritesScreen` 完整同步单曲直删撤销、多分组确认弹窗、全部视图批量移除、顶栏「清理重复歌曲」与 `FavoriteDedupeEditor`。
- **独立对抗式审查闭环（0 P0 + 3 P1 + 6 P2 全部修复）**：
  - **[P1]** 补齐编辑态（全部视图批量移除 / 清理重复）对外部 `categories` 变更的实时过滤与刷新；`removeTracksFromAllCategories` / `restoreTracksToCategories` 无实际变更时返回 `false` 防止误报与无效撤销条；为 `FavoriteDedupeEditor` 补齐 `notice` 内联错误提示。
  - **[P2]** 修复 H5 批量撤销未按分组下标升序排序导致的位置偏移并补充空曲目保护；Compose 端补充撤销失败提示、窄屏 `FlowRow` 弹窗按钮、封面试听 `48.dp` 热区、无障碍语义屏蔽及多层末尾括号正则归一化。
- **验证与状态**：新增 [FavoriteDedupeHelperTest.kt](../feature/mine/src/commonTest/kotlin/com/xmusic/feature/mine/FavoriteDedupeHelperTest.kt)（5 项）并扩展 [FavoriteManagementTest.kt](../composeApp/src/commonTest/kotlin/com/xmusic/app/storage/FavoriteManagementTest.kt)（跨分组移除与幂等保序撤销）；执行 `npm --prefix docs/ui-prototype run build`（59 modules，477ms）与 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（395 tasks，8 类架构红线全绿）；已提交至 `main`。

### 2026-12-25 H5 原型工程化重构（Vite + 原生 JS/CSS 模块化拆分 + 进阶改造与对抗式审查闭环）

- **工程化与目录重构**（[docs/ui-prototype/README.md](ui-prototype/README.md)、[package.json](ui-prototype/package.json)、[vite.config.js](ui-prototype/vite.config.js)）：
  - 将原 14,508 行（685 KB）单文件 `docs/ui-prototype/index.html` 无损拆分为 Vite + 原生 ES Modules / CSS 小型项目，`index.html` 瘦身至 614 行纯骨架入口，`.gitignore` 追加忽略 `docs/ui-prototype/node_modules/` 与 `docs/ui-prototype/dist/`。
  - **公有层与 1:1 组件细拆**：`src/styles/`（`tokens.css` 补齐与 `core:designsystem` `XMusicColors`/`XMusicTokens`/`XMusicTypography` 1:1 映射注释且零改原有变量值）；`src/components/` 细拆为 `TrackRow.js`、`PlayAllButton.js`、`InlineSearchBar.js`、`Dialog.js`、`AnchoredMenu.js`、`Toast.js`、`icons.js`、`common.js`，并内置完整「组件画廊」（`Gallery.js` / `Gallery.css`，覆盖 5 个顶部分类 Tab + 12 类组件矩阵：Token、PlayAllButton、通用按钮与分类漏斗、CoverImage、滑动 Tab 与分段胶囊、平台选择器与尖角浮层、InlineSearchBar、徽章与芯片、TrackRow、M3 Switch/设置行/音质卡片、骨架屏/空态/错误重试/网络横幅、Toast/Dialog/AnchoredMenu/BottomSheet）；底层抽离 `src/core/utils.js`、`src/core/registry.js` 与 `src/state/favorite-utils.js`。
  - **页面独立内聚与 CSS 强隔离**：9 个页面 CSS 使用原生 CSS Nesting 精确包裹至各自页面/弹窗容器（零误伤顶层浮层与祖先主题选择器）；3 个大页面按子页/功能域继续细拆（`settings/` 拆为 8 个文件、`favorites/` 拆为 5 个文件、`player/` 拆为 6 个文件）。
  - **通用直达路由**：`src/state/router.js` 升级支持 `?page=<name>` 与 `#/<name>` 直达任意 22 个一级/二级/三级页与组件画廊（兼容 `?preview=`）。
- **清理与归档**：删除 8 个旧跳转/对比壳及 3 个过期专题页（`favorites-management.html`、`playback-widget-4x2.html`、`wave-motion.html`）；将桌面小组件（`playback-widget.html`）与 3 个文档附件（`playback-accessibility` / `playback-lifecycle` / `playback-product-flow`）归档至 `docs/ui-prototype/standalone/` 并同步更新 `docs/*.md` 引用与 [.agents/rules/04-ui-html-first.md](../.agents/rules/04-ui-html-first.md)。
- **独立对抗式审查与回归闭环（5 P0 + 3 P1 + 2 P2 全部修复）**：
  - 修复 `mine.js` 内联事件未插值 `RECENT_LIMIT`、`Gallery.js` 未同步 Chrome 与虚拟曲目 ID 崩溃、`.search-input`/`.search-source-backdrop`/`.fav-group-tag` 错包作用域、`src/components/` 4 组双向循环依赖、`router.js` 本地备份状态遗漏/路由别名补齐，以及 `registerGlobals` 晚于 `applyPageRoute` 导致 `?page=webdav` 报错。
  - **控制台瘦身与限高对齐**（[index.html](ui-prototype/index.html)、[console.css](ui-prototype/src/styles/console.css)）：移除右侧快捷栏非 UI 说明文字与冗长 caption，去重页面跳转入口，将低频调试项收进 3 个默认折叠的 `<details class="ctrl-fold">`，并限制 `.console` 最大高度（`min(915px, calc(100dvh - 40px))`）独立滚动，默认一屏即可对齐左侧手机视口全览。
  - **最终验证**：`npm --prefix docs/ui-prototype run build` 零警告通过（58 modules，484ms）；42 个 JS 模块 Tarjan 强连通分量检测 **0 循环依赖**；浏览器回归验证 `?page=gallery`（曲目/菜单/深色/Dialog/返回恢复）、`?page=mine`（最近播放全部）、`?page=discover`（平台下拉外部关闭）、`?page=webdav` 与精简控制台折叠/主题/画廊交互全部通过，控制台 **0 报错**；当前修改尚未提交。

### 2026-12-25 修复逐字歌词高亮滞后问题及对抗式审查闭环

- **全屏歌词页混合调度实时切行与首帧零空窗**（[PlayerLyricsSection.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerLyricsSection.kt)）：
  - 播放态下将活跃行推导（`findActiveLyricIndex`）纳入本地时钟驱动循环，不再等待上游 `Media3AudioPlayerEngine` 每 500ms 一次的轮询推送，消除切行 0~500ms 滞后；
  - 升级为**按需满帧 + 精准休眠混合调度**：逐字演唱窗口内以 `withFrameMillis` 满帧率驱动染色，普通逐行 LRC、前奏、间奏或行间停顿期通过 `computeIdleSleepMs` 按 2.0x 倍速安全余量休眠至下一事件前（上限 250ms，临近切行提前 36ms 切回满帧），兼顾 ≤16ms 切行精度与极低功耗；
  - `KaraokeFullLyricText` 以普通引用 `TextLayoutHolder` 替换 `mutableStateOf<TextLayoutResult?>`，同帧 Layout 完成即可在 Draw 阶段读取排版结果，消除切行首帧空窗与二次重组。
- **补齐逐字解析器 `[offset:±ms]` 支持**（[KaraokeLyricParser.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/KaraokeLyricParser.kt)）：
  - 在 `parseKrc`、`parseYrcLines`、`parseQrcLines` 中统一解析头部 `[offset:±ms]` 标签，并同步平移每行 `timeMs`、`endTimeMs` 与词元 `startMs`，与 `LrcParser` 语义保持一致。
- **跨平台逐字升级时间轴刚性自动对齐**（[KaraokeLyricUpgradeMatcher.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/KaraokeLyricUpgradeMatcher.kt)、[DefaultMusicSourceRepository.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/DefaultMusicSourceRepository.kt)）：
  - 新增 `analyzeTimelineAlignment` 与 `alignKaraokeUpgrade`：区分兼容校验（中位数 ≤ 1500ms、残差 ≤ 600ms）与刚性自动平移门槛（偏差 ≥ 250ms、匹配行数 ≥ 3 且残差 ≤ 250ms），消除跨平台固定前奏差的同时避免被粗糙人工 LRC 拉偏精准逐字轴。
- **对抗式审查闭环（0 P0 + 2 P1 + 3 P2 + 1 性能优化全部修复）**：
  - **[P1]** 修复点击当前同一行重唱时 `reachedTarget` 瞬间误解除接管导致的进度闪跳（改为按 `abs(posMs - targetPositionMs) <= 350ms` 判定）；修复切行后 500ms 内暂停/缓冲瞬间回退到上游滞后旧行号的闪烁（通过 `PauseSyncSnapshotHolder` 在上游快照未更新前保持当前实时行号）。
  - **[P2]** 修复负 `[offset]` 与负平移钳制到 0ms 时词元 `durationMs` 未同步截断导致词元重叠的问题；修复 `parseYrc`/`parseQrcText` 带 `[offset]` 而辅助轨道不带 `[offset]` 时译文/罗马音匹配丢失的问题；收紧跨平台升级自动平移刚性门槛。
- **验证与状态**：新增 [KaraokeLyricParserTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/KaraokeLyricParserTest.kt)（`[offset]` 解析、负偏移词元截断与译文合并）、[KaraokeLyricUpgradeTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/KaraokeLyricUpgradeTest.kt)（刚性自动对齐与小幅偏差不拉偏）及 [LyricOffsetTest.kt](../feature/player/src/commonTest/kotlin/com/xmusic/feature/player/LyricOffsetTest.kt)（混合调度 `computeIdleSleepMs`）单测；执行 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（395 tasks，8 类架构红线全绿）；已提交至 `main`。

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

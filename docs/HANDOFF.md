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

### 元数据全链路异常保护补齐与永久对抗回归

- **解析器原始 JSON 防丢弃保护**：为 KW/KG/WY/TX/MG 五平台全部搜索、歌单列表、歌单详情与排行榜解析器接入 `MetadataNormalizer.checkedParsedPage`，统一基于原始 JSON 数组长度计算 `rawCount`、`total` 与 `hasMore`，禁止 `mapNotNull` 提前丢弃坏记录后返回空结果并误覆盖正常缓存；`WyMetadataProvider.getSongListDetail` 补全空列表拦截。
- **规范化、分页与缓存链路补齐**：`MetadataNormalizer.tracks` 补齐 `.distinctBy { it.id }` 防止同页重复曲目键冲突；`DiscoverMetadata.nextAvailablePage` 区分首屏合法空结果与跨页异常空页尾；`DefaultMusicSourceRepository.coverCache` 读取接入 `MetadataNormalizer.cover` 校验；KW 解析器补充结构化 `Track.artistRefs`（保留 `&` 边界，防止含斜杠歌手名错位）。
- **永久回归与全量门禁**：新增 `MetadataAdversarialRegressionTest`（4 组原始 JSON 端到端及 6 项对抗场景永久回归）并在 `DiscoverCacheLifecycleTest` 补充缓存防覆盖用例；修正 6 项旧单测中未遵守 `id == "${platform.id}_$songMid"` 契约的假数据；`checkCodeGuardrails`、`:core:model:jvmTest`、`:core:source:jvmTest`、`testDebugUnitTest` 与 `:composeApp:assembleDebug` 全部通过（未做真机验证）。

### 元数据对抗复审（仅审查，未修复）

- 6 项临时 JVM 测试复现歌单键重复、全无效榜单返回成功、中间页过滤后提前结束、曲目标识冲突未拦截、换源缓存保留负时长、含斜杠歌手名被拆分造成编号错位。优先处理重复键和错误空榜覆盖缓存。未在真机触发崩溃或实际串播。
- 已移除临时测试并恢复原有门禁，音源 JVM 测试强制重跑通过。复现补丁和失败报告保存在本地 `build/reports/metadata-review/`，构建清理会移除，未提交。

### 在线元数据规范化与展示层解耦

- 见 [ADR-008](DECISIONS.md)。仓库注册适配器时统一包装，校验曲目身份、名称、时长、封面、音质和扩展标识。发现页缓存读取复用规则，异常条目触发刷新。保留短曲、合唱编号空位及未知扩展字段。
- `DiscoverMetadata.kt` 接管整榜分页、歌单摘要合并及平台策略。歌曲行复用模型简称，搜索和发现页面无在线平台枚举分支。保留原平台标签、首屏加载策略和存储格式。
- 代码门禁、Debug 单测、模型和音源 JVM 测试、Debug 打包及原型同步脚本通过。已核对跨入口一致性、异常时长和旧缓存测试报告，未进行真机验证。

### 排行榜、搜索和歌单曲目字段修复

- 小蜗识别 `formats` 的无损标记、歌手及专辑 ID，搜索优先合唱 ID 和专辑图，歌单读取 `albumpic`。榜单缺图沿用播放时按需补全，实测封面接口能返回地址。小枸补齐哈希、音频及专辑 ID 和榜单歌手编号。小企优先完整标题并保留数字评论编号。
- 小咪共用曲目解析，歌单读取 `singerList`、`audioFormats`、秒数和相对封面路径，榜单优先 03 规格封面，搜索缺时长时保留未知。小云抽样未见明显错配。小蜗榜单缓存升级至 v3，小枸、小企、小咪升至 v2。
- `TrackMetadataMappingTest` 五个平台跨入口用例在 Android 和 JVM 均通过，代码门禁、Debug 单测、模型和音源 JVM 测试、Debug 打包通过。小企移动搜索实查空列表，旧搜索有数据，移动响应使用离线样例验证。未做真机点播。

### 小蜗排行榜时长修复与跨平台抽查

- 小蜗飙升榜前 10 条的 `duration` 为 1～10，`song_duration` 为 193～278 秒。排行榜统一改用后者，无效时记为未知，普通歌单沿用 `duration`，播放校验保持不变。小蜗榜单缓存切换到 `kw_v2_` 前缀，旧条目自然淘汰。
- 抽查小蜗热歌榜、小枸／小云／小企飙升榜、小咪热歌榜各前 10 首，时长字段与修复后的解析一致。新增解析和旧缓存重载测试，代码门禁、单元测试、模型 JVM 测试与 Debug 打包均通过，未做真机点播。

### 2027-01-01 核心逻辑跨平台 JVM 化与 Windows 换源压测工具（路线 A）

- **核心模块补齐 `jvm()` 目标与 `jvmCommonMain`**：为 `:core:network`、`:core:script`、`:core:source`、`:core:player` 启用 `jvm()` Target（JVM 17），并建立 `jvmCommonMain` 共享源集，将 `HttpClientFactory`、`PlatformLock`、`PlatformScriptPrimitives`、`ZlibDecompressor` 迁入共享，消除重复实现；保留 `androidUnitTest` 现有发布/契约测试位置不变。
- **轻量流头探测器下沉**：将 HTTP 64 KiB `Range` 预检、跨协议 302 跟随、200 全量流先 `disconnect()` 防阻塞及 `AudioStreamHeaderParser` 判定下沉至 `core:player/src/jvmCommonMain/.../JvmHttpAudioDurationProber.kt`，`AndroidAudioDurationProber` 精简为注入 `MediaMetadataRetriever` 的薄壳；新增 `JvmHttpAudioDurationProberTest`（5 项本地回环 HTTP 实测通过）。
- **独立纯 JVM 换源压测模块 `:tools:playback-bench`**：不打包进 APK，严格维持 `core:source` 与 `core:player` 平级解耦；内置 `HeadlessAudioPlayerEngine` 与单线程 `sessionDispatcher`（对齐 Android 主线程调度模型）、严格对齐 `AppModule.kt` 的 `BenchAssembly`、`BenchMetricsCollector`（过滤 `PREFETCH`，明确拆分 `HEADER` 与 `UNVERIFIED_NO_MMR`，脱敏生成 Markdown/JSON 报表）及 `PlaybackBenchMain`（`suspend fun main` 无 `runBlocking`）。新增 `PlaybackBenchOfflineTest`（慢主源/30s 试听自动换源、`COOLDOWN` 统计、脱敏断言）并通过。
- **对抗式审查与全量门禁**：`checkCodeGuardrails`（8 类红线）、5 个核心模块 `jvmTest` + `:tools:playback-bench:test`、`testDebugUnitTest`、`:composeApp:assembleDebug` 全部通过；核对 `composeApp-debug.apk` 无任何桌面 `.dll`/`.dylib` 或 `:tools:playback-bench` 类混入。
- **Windows 实测驱动的 3 项优化与复测**：在 `JvmHttpAudioDurationProber` 补充通用 `User-Agent`（避免 `Java/17` UA 被 CDN 限速）、实现流头增量解析早停（命中 `FLAC`/`MP3` 头或文本伪装立即断连直通）与 `IOException` 超时容错；修正 `PlaybackBenchMain` 榜单抽样误传 `id` 改为 `bangId`；归口 `runPlaybackBench` 的 `workingDir` 至根工程并支持 `quality` 音质别名（`flac`/`320k`/`128k`）。5 平台 15 首榜单纯冷实测（`PLAYABLE_FIRST`、`flac`）：成功率 `100.0% (15/15)`，探测 P50 由 `57 ms` 降至 `15 ms`（P90 `111 ms` → `42 ms`，`HEADER=15/15`），端到端 P90 由 `3946 ms` 降至 `2849 ms`（Max `9184 ms` → `4951 ms`）。
- **可配置换源时序与同曲 A/B 调优升格**：抽出 `TrackResolveTimingPolicy` 并为 `:tools:playback-bench` 增加同曲 A/B 对比（`abVariants`）。Windows 5 平台 15 首同曲对照中，`B_fast_400_1100`（`400/1100/3000 ms`）相比现网基线 `800/1800/4000 ms` 在成功率保持 `100.0%`、换源率保持 `60.0%`、候选均值微降（`1.80` → `1.73`）的前提下，端到端 P50 降至 `748 ms`（`-230 ms`）、P90 降至 `1841 ms`（`-562 ms`）、Max 降至 `2246 ms`（`-1986 ms`）。已将 `400/1100/3000 ms` 升格为 `TrackResolveTimingPolicy` 与 `TrackResolver` 生产默认值并同步 `AutoSwitchSourcePlaybackTest` 4 处虚拟时钟断言。

### 2027-01-01 v1.4.1 发版准备与终验通过

- 已将 `v1.4.0` 至 `23ecbdd` 之间的全部优化提交纳入 `v1.4.1`（`versionCode = 10401999`），更新 [`composeApp/build.gradle.kts`](../composeApp/build.gradle.kts) 兜底版本号为 `"1.4.1"`，并将上一阶段交接条目无损归档至 [`docs/handoff-archive/v1.4.md`](handoff-archive/v1.4.md)。
- 已同步编写 [`docs/releases/v1.4.1.md`](releases/v1.4.1.md)、[`docs/releases/v1.4.1-tech.md`](releases/v1.4.1-tech.md) 与 [`docs/STATUS.md`](STATUS.md)。已完成终验门禁：`XMUSIC_RELEASE_VERSION_NAME=1.4.1` 下 `checkCodeGuardrails`（8 类红线）、`testDebugUnitTest`、`:core:model:jvmTest` 与 `:composeApp:assembleDebug`（322 tasks，Debug APK 22,620,395 字节，`versionName = "1.4.1"`，`versionCode = 10401999`）全部通过；待合并 `main` 打 `v1.4.1` 标签发布。

### 2026-12-31 沉浸听歌小游戏 H5（已隔离至 feat/immersive-h5）

- 原 `docs/ui-prototype/standalone/immersive.html` 沉浸听歌、音乐泡泡与指尖烟花 H5 实验原型（含 PLW110 5173 转发预览记录）已无损隔离至独立分支 `feat/immersive-h5`（`382a927`），不纳入 `v1.4.0`，留后续版本继续体验与同步 Compose。

## 5. 历史交接归档索引

> 新会话接手**无需读取**以下归档；仅在排查历史版本问题、回溯真机验收数据或审查结论时按需查阅。

| 版本系列 | 覆盖范围 | 日期区间 | 归档文件 |
| :--- | :--- | :--- | :--- |
| **v1.4** | v1.4.0 – v1.4.1 开发周期 | 2026-12-26 – 2027-01-01 | [`docs/handoff-archive/v1.4.md`](handoff-archive/v1.4.md) |
| **v1.3** | v1.3.0 – v1.3.3 | 2026-12-23 – 2026-12-26 | [`docs/handoff-archive/v1.3.md`](handoff-archive/v1.3.md) |
| **v1.2** | v1.2.0 | 2026-12-22 – 2026-12-23 | [`docs/handoff-archive/v1.2.md`](handoff-archive/v1.2.md) |
| **v1.1** | v1.1.0 – v1.1.5 | 2026-12-16 – 2026-12-22 | [`docs/handoff-archive/v1.1.md`](handoff-archive/v1.1.md) |
| **v1.0** | v1.0.0 – v1.0.3 | 2026-12-14 – 2026-12-16 | [`docs/handoff-archive/v1.0.md`](handoff-archive/v1.0.md) |
| **v0.x** | v0.1.0-alpha – v1.0.0 发布前 | 2026-12-11 – 2026-12-14 | [`docs/handoff-archive/v0.x.md`](handoff-archive/v0.x.md) |

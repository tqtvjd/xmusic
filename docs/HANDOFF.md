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

### 2026-12-30 全屏播放器与详情页返回

- [导航方案与验收](PLAYER_NAVIGATION.md)已同步 H5 和 Compose。歌单列表按路由保存，全屏子页隐藏迷你栏，普通详情保留。歌手专辑按平台和编号去重，缺编号时按名称回退，每层最多四页。
- PLW110 调试包 09:45:19 同签名覆盖成功。验证歌单第 6～13 首 → 全屏 → 歌手 → 专辑 → 原歌手专辑标签 → 全屏 → 原歌单位置。395 项 Gradle 任务、25 项 H5 测试与 Vite 构建通过。设备随后断开，普通入口交错和多歌手取消仍待真机复测。

### 2026-12-30 皮肤渲染引擎性能优化 Phase 2

- 基于现有未提交的新春 v7 渲染实现，加入 Perfetto 分段、烟花原生线段绘制、三页暗角离线预合成、透明裁边、贴图目标框复用、滚动迟帧让行和缓存预算。未改原型、皮肤协议、动效数量或交互流程。重新生成暗角用 `python scripts/bake_scene_vignette.py`。
- PLW110 调试包同签名覆盖成功，更新时间 03:06:04。三轮发现页烟花绽放 P50 为 1.013 → 0.490 ms，静置 / 滚动应用超时率中位数分别为 17.32% → 10.61% 和 2.78% → 2.48%。局部纹理净省约 424 KiB，进程 Graphics 未下降。三页截图已核对，恢复默认主题和我的页。详见[采样方法、范围与局限](PERFORMANCE_BASELINE.md)。
- 395 项 Gradle 任务构建成功，含红线、单测和调试包。新增 5 项边界测试通过，资源校验和原型脚本按纯逻辑 `[skip-proto]` 通过。下一轮关注冷态超时、跨页 Graphics、播放态及多刷新率。

### 2026-12-30 真机多平台播放 / 换源 / 缓存基准诊断日志与三组对比实测

- **诊断日志补齐（纯逻辑 `[skip-proto]`）**：
  - 在 [TrackResolver.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/TrackResolver.kt)、[ScriptPlayUrlResolver.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/ScriptPlayUrlResolver.kt)、[DefaultAudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt) 与 [DefaultMusicSourceRepository.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/DefaultMusicSourceRepository.kt) 补齐 `[PlaybackPerf]` / `[DiscoverPerf]` 结构化 `key=value` 长期诊断日志（零 `android.*`/`java.*`），覆盖 `LOAD_START`、`CACHE_CHECK`、`URL_RESOLVE`、`PROBE`、`RACE_STAGE`、`RESOLVE_DONE`、`PLAYING_READY`、`PREFETCH_DONE` 与 `DISCOVER_API`。
- **可复用自动化脚本与门禁**：
  - 新增 [playback_benchmark.py](../scripts/playback_benchmark.py)（支持 `--serial`、`--groups auto`、`--analyze-only`、`--self-test`，默认覆盖写入 `build/benchmark/playback/latest-*`），自动读取并恢复设备原始设置与音量。
  - 全量门禁 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug`（395 tasks）及 `--self-test` 全部通过。
- **PLW110 真机三组对比实测（`3B65BF01YNJ00000`，`lastUpdateTime=2026-12-30 00:00:32`，`FLAC` + 当前激活聚合脚本，5 平台歌单/排行榜共 148 次去重起播样本）**：
  - **能播优先**：成功率 `78.0% (32/41)`，端到端 P50 `2766ms` / P90 `13445ms`，换源率 `62.5%`，期望音质达标 `75.0%`，`PREV` 直链缓存命中 `70.0%`，`NEXT` 预加载命中 `25.0%`。
  - **音质优先**：成功率 `78.0% (32/41)`，端到端 P50 `681ms` / P90 `9552ms`，换源率 `59.4%`，期望音质达标 `100.0%`，`PREV` 直链缓存命中 `80.0%`，`NEXT` 预加载命中 `10.0%`。
  - **禁止换源**：成功率 `33.3% (22/66)`，端到端 P50 `1266ms` / P90 `6871ms`，`kw (0/32)` 与 `mg (0/10)` 全败，`wy (8/8)`、`kg (8/8)` 稳定，`tx (6/8)`；验证了当前激活脚本下换源对 `kw`/`mg` 的决定性兜底价值，也暴露出 `tx` 2.5s 宽限期偏紧（触发过早换向 `kg`）及 `mg` 失败单曲 7.3s 拖尾耗时。
  - 注：本次因采集器 TAG 写为 `MusicSourceRepo`（实际为 `DefaultMusicSourceRepo`）未抓到 `[DiscoverPerf]`，脚本已修复，下次复跑即可采集。

### 2026-12-29 新春 v7 首页渲染性能专项

- PLW110 同设备排查发现、排行榜、我的及暂停全屏播放器。静态底图分层，动态批次只订阅一次时钟。Android 帧回调随生命周期移除，雪幕改为平铺采样，烟花复用方向与画笔，移除共享播放器文字的全屏离屏遮罩。动画页静止列表启用有尺寸限制的缓存，滚动时释放。
- 三项 Gradle 门禁及原型同步脚本通过，新增静态图层边界、雪幕轨迹测试。调试包覆盖安装成功，更新时间 22:23:42。新春版我的往返滚动超时率 27.5% → 4.2%，显示间隔 P95 33.26 → 11.58 ms。发现和排行榜滚动收益不稳定，播放态未覆盖，详见[采样口径及结果](PERFORMANCE_BASELINE.md)。省电和关闭动画均验证停帧，已还原系统、默认主题和排行榜。

### 2026-12-29 新春 v7 共享图层与逐阶段对抗审查

- **资产与协议**　将 8 张 SVG、独立唱片和两张挂件切图合并为 12 个新增 WebP，清单共 31 张图。修复内置和目录加载器二次过滤扩展槽位。负例覆盖路径越界、非法动画、非法数值、17 个实例与超量文件。真实资源重新打包通过 AndroidSkinExtractorTest。索引指向 v7，本地 ZIP 为 `build/scene/spring-2027-v7.zip`，未上传 CDN。
- **渲染**　两端读取 `components.scenes.layers`，保留旧预设。审查后限制平铺、分离播放时钟、接入转场和省电变更。补测无春节预设、缺图单页回退和时钟余差。
- **布局与交互**　页头令牌限于一级页，双层雪幕跟随吸顶收藏卡片，独立背景按 Disc、ToolbarEdge、CoverText 布局，音符按四条原型路径和关键帧绘制。检查滚动、唱片避让和切回默认主题，保留默认列表行为。
- **验收**　Gradle 三项通过，H5 测试 22 项通过、构建通过（主块大小告警），使用工作区变更列表执行原型同步脚本通过。PLW110 调试包覆盖安装成功，更新时间 22:02:52。H5 与真机发现、排行、我的、全屏截图在本地 `build/scene/`。默认皮肤及排行榜已恢复。最终发现页连续 100 帧 29.96 fps，88 帧超过系统截止时间，中位耗时 20.96 ms，需继续分析高刷设备帧预算。关闭系统动画、省电模式稳定后各采样 3 秒均为 0 帧，已恢复系统设置。未启动在线播放，播放联动、60 fps 频谱及零分配未做实机证明，未做像素级一致性认证。

### 2026-12-29 聚合脚本识别与同平台封杀策略对抗式审查收紧

- **审查发现与修复**：
  - [ScriptPlayUrlResolver.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/ScriptPlayUrlResolver.kt)：收紧 `isAggregateScript()` 静态关键词（移除极易误伤普通多平台单源脚本的 `"apis"`、`"for ("`、`"for("`、`"forEach"`、`" | "`，改为要求多线路集合特征 `apiList`/`endpoints`/`providers`/`所有API`/`resolve-url` 与多线路调度/冷却特征 `Promise.any`/`Promise.race`/`hedgeDelay`/`totalTimeoutMs`/`cooldown`/`冷却`/`所有API` 同时命中）；收紧运行时动态升级条件，移除宽泛的 `" | "` 匹配，改为仅在 `"所有API"` 或 `result.error.isSourceCooldown()` 时触发，避免普通脚本被误降为单并发串行换源与 8.5s 超时。
  - [TrackResolver.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/TrackResolver.kt)：将 `race()` 内的聚合模式判定由入口快照改为实时读取轻量缓存 `isAggregateNow()`（支持同轮动态生效）；收紧聚合模式下的 `blockPlatform` 条件，仅在冷却（`FailureKind.COOLDOWN`）或线路级故障（`FailureKind.GLOBAL`、`AppError.Timeout`、`AppError.ScriptTimeout`）时屏蔽同平台剩余候选，单曲快速 `UNAVAILABLE`（如无版权）仍允许单并发串行尝试同平台下一版本。
- **单测与验证**：
  - 在 [DefaultMusicSourceRepositoryTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/DefaultMusicSourceRepositoryTest.kt) 新增普通 5 平台单源脚本（含 `apis` 与 `for`/`forEach`）及 `" | "` 单曲报错防误判回归测试；在 [AutoSwitchSourcePlaybackTest.kt](../core/player/src/commonTest/kotlin/com/xmusic/core/player/AutoSwitchSourcePlaybackTest.kt) 新增聚合模式下同平台单曲 `UNAVAILABLE` 串行兜底回归测试。
  - 全量门禁 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（395 tasks，8 类红线全绿）。
  - 真机 `PLW110`（`3B65BF01YNJ00000`）覆盖安装 `com.xmusic.app.debug`（`Success`，`lastUpdateTime=2026-12-29 21:22:18`），媒体音量全程设为 `0` 实测播放排行榜《慢性病 (Live) (flac)》（2829ms 解析成功）与预加载《勘妄 (flac)》（1982ms 解析成功），`MediaSession` 实测进入 `PLAYING(3)`（播至 `28037ms`、缓冲 `100842ms`、`error=null`），随后已暂停。

### 2026-12-29 修复 QuickJS 沙箱回调自取消挂起、僵尸 Promise 及聚合脚本冷却雪崩

- **根因定位（真机对照实验 + 本地 `QuickJsLxScriptEngine` 复现实锤）**：
  - **回调自杀（P0）**：`activeHttpRequests` / `activeTimers` / `activeZlibTasks` 原先直到回调协程彻底结束才移出集合；聚合脚本（如 `pdone` `仓库音源整合`）在 `HEAD -> 200` 校验通过后执行 `built.ctx.abort()` 或 `totalTimer` 执行 `clearTimeout(totalTimer)`，触发宿主 `cancelHttpRequest`/`cancelTimer` 直接 `job.cancel()` 正在执行 `engine.evaluate(...)` 的自身协程，导致 `quickjs-kt` 中断微任务、静默挂死至 8500ms 宿主超时。
  - **僵尸 Promise（P1）**：宿主超时 `abortDispatch` 静默删除 JS 回调不抛错，导致聚合脚本 `pending` 去重表永久锁死。
  - **冷却雪崩（P2）**：`TrackResolver` 候选总超时（`9500ms`）与单音质超时（`8500ms`）预算紧贴，且 `ScriptPlayUrlResolver` 未对同平台全线路冷却错误短路。
- **修复内容**：
  - [LxScriptSession.kt](../core/script/src/commonMain/kotlin/com/xmusic/core/script/LxScriptSession.kt) & [QuickJsLxScriptEngine.kt](../core/script/src/commonMain/kotlin/com/xmusic/core/script/QuickJsLxScriptEngine.kt)：新增 `claimHttpForCallback`/`claimTimerForCallback`/`claimZlibForCallback`（带 `Job` 身份校验原子摘除），进入 `evalMutex` 前摘除自身杜绝回调自杀；新增 `ABORTED_OWNER` 与 `isDispatchPending` 隔离 `abortDispatch` 清理期及 `claim` 后过期派发竞态窗口，阻止衍生孤儿网络请求/定时器。
  - [LxBootstrapScript.kt](../core/script/src/commonMain/kotlin/com/xmusic/core/script/LxBootstrapScript.kt)：`__lxForgetCallbacks` 改向待决 HTTP/Zlib 回调投递取消错误使脚本 `finally` 正常回收 `pending`，并加 `abortingCallbacksDepth` 同步拦截。
  - [ScriptPlayUrlResolver.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/ScriptPlayUrlResolver.kt)、[MusicSourceRepository.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/MusicSourceRepository.kt)、[PlaybackConfig.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/PlaybackConfig.kt)、[DefaultAudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt)、[AppModule.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/di/AppModule.kt) & [TrackResolver.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/TrackResolver.kt)：将 `AppError.isSourceCooldown()` 下沉至 `core:model` 并在单音质及 `TrackResolver` 跨平台解析中短路同平台剩余版本；新增 `isAggregateScriptActive()` 透传至 `TrackResolver`，聚合脚本模式下将备选解析降至单并发（`1` 并发、最多 `5` 候选）、跳过已有在途同平台请求并在单平台失败（非试听/维护）后立即屏蔽该平台剩余版本防连撞，同时将 `ALTERNATIVE_RESOLVE_TIMEOUT_MS` 调整至 `12_000L`。
- **单测与验证**：在 [LxSandboxCompatTest.kt](../core/script/src/commonTest/kotlin/com/xmusic/core/script/LxSandboxCompatTest.kt)、[DefaultMusicSourceRepositoryTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/DefaultMusicSourceRepositoryTest.kt) 与 [AutoSwitchSourcePlaybackTest.kt](../core/player/src/commonTest/kotlin/com/xmusic/core/player/AutoSwitchSourcePlaybackTest.kt) 新增 6 项回归测试；本地真实 `QuickJsLxScriptEngine` 跑聚合脚本从 8558ms 超时恢复至 41ms 成功；`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过。真机 `V2196A`（`10AC4306EZ000ID`）已覆盖安装 `com.xmusic.app.debug` `1.3.3`（`lastUpdateTime=2026-12-29 19:08:19`），激活 `仓库音源整合` 实测《白日梦醒》与《笨小孩》（含 8024ms 脚本兜底超时后换源/回退起播，稳定播过 30 秒且缓冲至 170 秒）均正常进入 `PLAYING(3)`。

### 2026-12-29 统一缓存唯一真相源（ContentMetadata）+ 跨平台缓存命中 + 聚合脚本超时自适应

- **缓存唯一真相源与快速读取**（[AudioCacheManager.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/AudioCacheManager.kt)、[AndroidAudioCacheManager.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/AndroidAudioCacheManager.kt)）：
  - 以 Media3 `SimpleCache.ContentMetadata` 原子存储曲目元数据（`xmusic_track_id`/`xmusic_platform`/`xmusic_quality`/`xmusic_name`/`xmusic_artist`/`xmusic_album`/`xmusic_duration_ms`/`xmusic_origin_keys`）；`cachedDurationMs` 优先内存 O(1) 读取已持久化时长，未命中时测一次后写回；
  - 仅在**同平台同曲目**高音质完整落盘后自动清理同平台旧低音质缓存，**不同平台允许各自保留**（供后续缓存管理页手动清理）。
- **跨平台本地缓存 3 层查找与复用**（[PlaybackConfig.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/PlaybackConfig.kt)、[AppModule.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/di/AppModule.kt)、[TrackResolver.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/TrackResolver.kt)、[DefaultAudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt)）：
  - 注入 `TrackSourceMatcher.matchScore` 至 `PlaybackCollaborators.cachedTrackMatchScore`；在自动换源开启且非手动选源/升音质时，先查自己平台缓存 → 再查 `originTrackKeys` 换源记忆（解决跨平台改名匹配）→ 再按 `TrackSourceMatcher` 打分 + 偏好音质择优命中其他平台完整缓存；`race()` 备选曲目解析前亦优先查本地缓存；
  - `commitReady` 与 L2 实测时长确认时自动写入 `recordTrackMetadata`。
- **聚合脚本超时识别放宽**（[ScriptPlayUrlResolver.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/ScriptPlayUrlResolver.kt)）：扩展 `isAggregateScript` 通用多线路特征，并在运行时捕获多路汇总错误（`"所有API"` / `" | "`）后自适应放宽当前会话超时至 `8500ms`。
- **测试与对抗式审查**：更新并补充 [AudioCachePolicyTest.kt](../core/player/src/androidUnitTest/kotlin/com/xmusic/core/player/AudioCachePolicyTest.kt)、[AutoSwitchSourcePlaybackTest.kt](../core/player/src/commonTest/kotlin/com/xmusic/core/player/AutoSwitchSourcePlaybackTest.kt)、[DefaultMusicSourceRepositoryTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/DefaultMusicSourceRepositoryTest.kt)；完成跨平台边界、锁安全、试听时长防线与回滚保护对抗式审查。

### 2026-12-29 Logo 设计评审

- 新增[五款联想对比稿](ui-prototype/standalone/xmusic-logo-k-o.png)，K 至 O 依次为播放键、四瓣唱片、蝴蝶、音符与无限循环，圆形及单色为概念示意。
- 补充[吉他拨片对比稿](ui-prototype/standalone/xmusic-logo-picks.png)，H、I、J 分别探索分离、旋叠与合并成 X 的轮廓，仅供选型。
- 补充[四叶风车对比稿](ui-prototype/standalone/xmusic-logo-pinwheel.png)，探索圆叶、折纸与流线三种轮廓，尚未定稿。
- 已生成[四款 Logo 对比稿](ui-prototype/standalone/xmusic-logo-concepts.png)，含圆形与单色示意。待用户选定方向，未替换应用资源。
- 对照文档图标与 Android 彩色、单色启动图标，建议优先探索保留红底与白色 X、强化唱片中孔的方案。方向待确认，未改动原型或应用资源。

### 2026-12-29 Android 多皮肤模板换肤架构与全场景高性能接入（Phase 1~5 闭环）

- **Phase 1（声明式协议与共享皮肤包对齐）**：在 [SkinModels.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/SkinModels.kt) 与 [skin-schema.js](ui-prototype/src/skins/skin-schema.js) 扩展 `scenes`（`home` / `ambientOverlay` / `player`）及 `sceneChartHanging` / `sceneMineHanging` 白名单校验（保持 `schemaVersion = 1` 向后兼容）；[skin-renderer.js](ui-prototype/src/skins/skin-renderer.js) 移除 `id === 'spring-2027'` 硬编码改为数据驱动；`spring-2027` 升级至 v6（19 张静态 WebP）；[FestivalSkin.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/theme/FestivalSkin.kt) 与 [SkinDirectoryLoader.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/skin/SkinDirectoryLoader.kt) 透传 `scenes`（不膨胀 `EAGER_DECODE_SLOTS`）。
- **Phase 2（渲染与性能底座）**：新增 `SkinAnimationClock`（30/60fps 节流、生命周期/遮挡/省电/减弱动效门控、50ms `dt` 钳制与零重组相位读取）、`SkinGlowStamp`（64×64 预烘焙软光晕，零逐帧 Shader 重建）、`SkinBitmapPool`（12MB 按需降采样 LRU，切肤经 [AndroidSkinRepository.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/skin/AndroidSkinRepository.kt) 自动回收旧缓存）及 `AmbientParticleOverlay`（42 颗双层参数化粒子，零 `saveLayer`）。
- **Phase 3（首页三页全宽场景与详情飘雪）**：新增 `SkinFireworkDrawer` 与 `HomeSceneLayer`（发现五线谱流光+烟花、榜单悬挂+烟花、我的圆窗+4.8s 轻摆，缺图自动回退经典页头）；升级 [FestivalHeader.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/FestivalHeader.kt) 与 [XMusicSearchTitle.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/XMusicSearchTitle.kt)，在 [App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt) 接入 `LocalSceneMotionGate`，并在 [MineScreen.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/MineScreen.kt) 与 [SongListDetailScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListDetailScreen.kt) 接入双层飘雪。
- **Phase 4（全屏播放器独立纹理与节日动效）**：新增 [PlayerFestivalEffects.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerFestivalEffects.kt)（`PlayerIndependentBackdropDecor` 离屏缓存、`PlayerWarmGlowAmbient` 暖光光尘、`PlayerGoldenPulseRing` 144 柱查找表律动），在 [FullPlayerScreen.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/FullPlayerScreen.kt)、[PlayerArtwork.kt](../feature/player/src/androidMain/kotlin/com/xmusic/feature/player/PlayerArtwork.kt)、[PlayerVinylSection.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerVinylSection.kt) 与 [CoverEffectsButton.android.kt](../feature/player/src/androidMain/kotlin/com/xmusic/feature/player/CoverEffectsButton.android.kt) 接入独立背景互斥、动效文案与收藏 680ms 局部烟花。
- **Phase 5（迷你条三档材质与飘动音符）**：在 [DisplayPreferences.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/DisplayPreferences.kt) 与 [UserPreferencesStorage.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/storage/UserPreferencesStorage.kt) 持久化 `MiniPlayerTexture`（原版纯色/黑胶流光/流动声波）与 `miniFloatingNotes`；新增 [MiniPlayerEffects.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/MiniPlayerEffects.kt) 接入 [MiniPlayerBar.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/MiniPlayerBar.kt) 与 [DisplaySettingsScreen.kt](../feature/settings/src/commonMain/kotlin/com/xmusic/feature/settings/DisplaySettingsScreen.kt)。
- **验证**：H5 构建与 20 项协议/取色测试、Android 单测（含 `SkinModelsTest`、`SkinRenderingBaseTest`、`PlayerFestivalEffectsTest`）、`checkCodeGuardrails`、`:core:model:jvmTest` 与 `:composeApp:assembleDebug` 全部通过。

### 2026-12-29 统一播放复用/预置优先本地缓存、403 保护及高音质缓存自动替换

- **问题根因与全流程修复**：
  - [DefaultAudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt)：新增 `upgradeReusableToCachedIfAvailable` 并在 `prefetchNextTrack`（支持 `REPEAT_ONE` 单曲队列）与 `handleTrackEnded` 中将已完整落盘且通过试听时长校验的复用 `Stream` 升级为 `EnginePlayTarget.Cached`；拆分 `HTTP_FORBIDDEN`（403）与 `UNSUPPORTED_FORMAT` 恢复路径，403 时若本地已有完整有效缓存则保留缓存并直切本地秒播，不再误删缓存并强制在线重解析。
  - [TrackResolver.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/TrackResolver.kt)：放开 `QUALITY_FIRST`（音质优先）模式对本地低音质完整缓存的命中，任何模式下本地存在完整有效缓存即优先秒播（仅手动切换更高音质传入 `preferExactCacheQuality = true` 时精确查找高音质）。
  - [AudioCacheManager.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/AudioCacheManager.kt) & [AndroidAudioCacheManager.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/AndroidAudioCacheManager.kt)：新增 `registerCacheUpgradeReplacement` 与 `AudioCacheWritePolicy.evictSupersededCachesLocked`，手动切高音质或换源至更高音质并完整落盘后自动移除同曲/跨平台旧低音质缓存（不递增 `generation`，失败回滚时不删除）。
- **测试与对抗式审查**：在 [AudioCachePolicyTest.kt](../core/player/src/androidUnitTest/kotlin/com/xmusic/core/player/AudioCachePolicyTest.kt)、[AutoSwitchSourcePlaybackTest.kt](../core/player/src/commonTest/kotlin/com/xmusic/core/player/AutoSwitchSourcePlaybackTest.kt)、[PlaybackErrorRecoveryTest.kt](../core/player/src/commonTest/kotlin/com/xmusic/core/player/PlaybackErrorRecoveryTest.kt) 补齐 6 项回归单测；完成锁安全、试听防线、回滚保护与跨平台洁癖审查。

### 2026-12-29 本地音乐扫描与混排（Stage 1 · H5 交互原型）

- 按 `MediaStore 权限 + SAF 目录双轨` 方案完成 H5 原型，未修改 Compose / Android 源码，待用户确认后进入 Stage 2（KMP/Android 内核）。
- 改动覆盖：[tracks.js](ui-prototype/src/state/mock/tracks.js)（新增 8 首 `LOCAL_TRACKS` 示例曲目及 `findTrackById` 支持）、[store.js](ui-prototype/src/state/store.js)（`localMusic` 双轨与过滤状态）、[icons.js](ui-prototype/src/components/icons.js)、[TrackRow.js](ui-prototype/src/components/TrackRow.js)（失效文件灰态标签）、[AnchoredMenu.js](ui-prototype/src/components/AnchoredMenu.js)（本地曲目隐藏换源并增加「本地文件信息」）、[player.js](ui-prototype/src/pages/player/player.js)（本地曲目跳过无音源检查并显示「本地音乐」标签）、[local-music.js](ui-prototype/src/pages/local-music/local-music.js) & [local-music.css](ui-prototype/src/pages/local-music/local-music.css)（未授权/被拒降级引导、双轨来源摘要、4 分段 Tab、分组子视图、扫描设置弹窗与文件信息弹窗）、[mine.js](ui-prototype/src/pages/mine/mine.js) & [mine.css](ui-prototype/src/pages/mine/mine.css)（我的页入口卡）、[router.js](ui-prototype/src/state/router.js)（`local-music` 路由）、[index.html](ui-prototype/index.html)（控制台快捷跳转与双轨演示按钮）及 [ROADMAP.md](ROADMAP.md) 进度同步。
- 验证：`npm --prefix docs/ui-prototype run build`（100 modules，653ms）与 `node --test docs/ui-prototype/tests/*.test.mjs`（19/19 通过）。

### 2026-12-29 歌手与专辑详情页（H5 原型 + KMP 数据源 + Compose 同步）

- 在 `feat/artist-album-detail` 分支完成歌手/专辑详情页 H5 原型、全平台 `artistIds`/`albumId` 解析与 WY/TX 原生详情接口（其余平台及缺 ID 自动回退搜索聚合），以及 Compose 详情页、多歌手选择器、播放页/歌曲更多菜单入口与对抗审查 16 项问题修复。
- 全量 Gradle 门禁（`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug --rerun-tasks`）及 H5 构建与 19 项测试全部通过。

### 2026-12-29 迷你播放器三档背景预览

- H5 控制台可切换原版纯色、黑胶流光和流动声波。独立入口 `/?preview=mini-texture` 默认模拟播放并显示黑胶流光，普通入口保留原版。待用户确认，未改 Compose。
- Edge 检查切换、暂停恢复、折叠、全屏、减少动效及 320～1150px 布局。原型构建、19 项测试、同步检查与 Gradle 门禁通过。

### 2026-12-29 H5 全屏播放器背景纹理独立

- 灯笼、烟花、祥云移至全屏背景层，按封面最终布局定位。转场只改变透明度，切换歌词沿用原位置。未修改 Compose 或皮肤包。
- Edge 逐帧采样 320、390、430px 视口展开、收起、歌词往返及中途反向，纹理位置和宽度变化均为 0px。Vite 构建、19 项测试、同步检查与 Gradle 门禁通过。

### 2026-12-29 H5 唱片烟花与梅枝灯笼定位

- 春节全屏播放将原贴图中的两朵烟花拆出，按工具栏与光环的间距调节高度、间隔和尺寸。我的页灯笼单独锚定梅枝，裁掉多余挂线，宽度不超过 340px 时缩小灯笼。未修改 Compose 或共享皮肤包。
- Edge 模拟 320、360、390、430px 宽度检查两页，Vite 构建、19 项测试、同步检查和 Gradle 门禁通过。未做真机验证。

### 2026-12-29 H5 灯市与播放页动效

- 新春发现页每盏灯笼独立摆动，烟花随机升空，五线谱流光，生肖羊背后的唱片随模拟播放旋转。全屏播放复用原氛围开关，加入暖光、光尘、模拟频谱和收藏烟花。首页和播放器模板独立启用，未改 Compose 和共享皮肤。
- 预览参数见原型 README。Edge 检查 320、390、430px、暂停、歌词、动效开关、减少动态效果及默认皮肤回退。10 个挂点连续采样 24 次偏移均为 0。H5 构建、19 项测试、同步检查及 Gradle 门禁通过。

### 2026-12-29 H5 收藏吸顶与歌单详情飘雪

- 各皮肤「我的收藏」与页头一起吸顶。新春版通过 Snowfall 复用双层雪幕，歌单详情等待容器和内容入场结束后在封面遮罩下淡入，关闭立即隐藏。未改 Compose 或共享皮肤包。
- Edge 验证 320、390、430px 吸顶、转场、快速返回、减少动效和默认主题收藏入口。H5 构建、19 项测试、同步检查及 Gradle 门禁通过。

### 2026-12-29 H5 春节沉浸页头与飘雪

- 新春三个主页将场景延伸至状态栏，离线横幅展开时恢复分栏。发现和排行榜主体固定，保留闪光和两侧烟花。「我的」保留福字轻摆，双层雪幕在收藏卡片底边淡出，减少动态效果时关闭。
- Edge 320、390、430px 已核对状态栏、按钮命中及默认皮肤回退，另测滚动、打开收藏和减少动效。原型构建、19 项测试、同步检查和 Gradle 门禁通过。仅 H5，未改 Compose 或共享皮肤。

### 2026-12-29 H5 春节三页全宽场景

- 发现页灯市与生肖唱片、排行榜烟花红包、我的圆窗梅枝福字共用 HomeScene。样式和动效在 home-scene.css，skin-renderer 仅为素材完整的新春版启用。其他皮肤沿用原有页头。未改 Compose 或共享皮肤包。
- Edge 复查 320、390、430px 新春和默认主题、按钮命中、减少动效。Vite 构建、19 项测试、同步检查和 Gradle 门禁通过。待用户评审 H5。

### 2026-12-29 春节页头悬挂原型

- H5 新春版排行榜改用双红包、灯笼和烟花，「我的」改用梅枝、灯笼和福字流苏，两页叠加淡窗花。素材暂放在 src/styles，避免进入 Android 共用的 public/skins。待视觉确认再同步。
- Edge 核对 320、390、430px 新春及默认主题。Vite 构建、19 项测试、原型同步检查和 Gradle 三项门禁通过。

### 2026-12-29 春节页头设计讨论

- 建议排行榜用红包折口衔接山形与榜单，「我的」用梅枝悬挂福字，窗花与生肖藏入暗纹。仅为设计建议，待确认，未改原型或 Compose。

### 2026-12-29 播放队列弹窗底色统一

- H5 播放队列与评论弹窗共用主题表面色，取消顶部渐变，保留拖柄及当前歌曲强调色。H5 构建和 19 项测试通过。
- Compose 已定位到 PlayQueueSheet 内容区的 82dp 叠色，待原型确认后移除并复测。

### 2026-12-29 春节皮肤迷你唱片比例和唱针修复

- H5 经确认同步到 Compose。旧版 110×99 合成图仅取中央花纹，复用正圆黑胶与独立金色唱针。花纹随盘转动，唱针保持原比例并置于圆形裁切和精简面板高亮环上方。标准方形贴图保留原渲染路径。
- H5 构建、19 项测试、原型同步、8 类代码检查、Android 单测、模型 JVM 测试及 Debug 构建通过。最终使用独立 Gradle 进程和进程内 Kotlin 编译。PLW110 已覆盖安装 Debug 1.3.3，更新时间 10:31:05。暂停态复核普通、精简、展开面板及全屏往返，恢复新春普通模式发现页。未实测播放中连续旋转。

### 2026-12-29 Android 二级页状态栏与标题栏背景统一

- HTML 原型经用户确认后同步 Compose。设置及子页、音源、同步与备份、收藏、试听记录改用 `secondaryHeader`。背景在状态栏留白之前绘制一次，装饰和控件位于留白之后，避免皮肤渐变在交界处重新起色。首启协议、沉浸详情和全屏播放保留原逻辑。
- 原型构建、皮肤测试 13 项、原型同步脚本、Gradle 代码门禁、Android 单测、模型 JVM 测试与 Debug APK 构建均通过。未安装到真机，建议用渐变皮肤复核设置搜索展开、收藏及音效页。

### 2026-12-29 补齐 LX 协议 4 处边界单元测试并完成对抗式审查

- **加密与 Zlib 边界**（[LxCryptoZlibCompatTest.kt](../core/script/src/commonTest/kotlin/com/xmusic/core/script/LxCryptoZlibCompatTest.kt)）：补充 `PlatformScriptPrimitives.aesEncrypt` 多密钥长度/模式别名/异常参数拦截测试，以及 `zlib` 24 并发超限（>16）受控拒绝与派发取消回收后恢复正常请求测试。
- **脚本歌词兜底边界**（[ScriptLyricAndCoverFallbackTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/ScriptLyricAndCoverFallbackTest.kt)）：补充脚本返回 YRC `lxlyric` 逐字歌词+译文合并测试，以及脚本超时失败不写入负缓存、恢复后可再次命中的回归测试。
- **Ktor 二进制真实 HTTP 通道**（[KtorNetworkHttpClientBinaryTest.kt](../core/network/src/androidUnitTest/kotlin/com/xmusic/core/network/KtorNetworkHttpClientBinaryTest.kt)）：使用 JDK 内置 `HttpServer`（`127.0.0.1:0`）验证 `bodyBytesBase64` 原始字节上传、`binaryResponse` 无损字节下载、`statusMessage` 透传及 `maxResponseBytes` 超限拦截。
- **对抗式审查**：排查了端口/句柄释放、`runTest` 虚拟时间与真实网络超时冲突（改用 `runBlocking` + `Unit` 返回）及空响应体边界。

### 2026-12-28 完成 LX 自定义源阶段 3（`updateAlert` 弹窗）与阶段 4（`lyric`/`pic` 兜底）及对抗式审查闭环

- **引擎与领域模型扩展**（[ScriptModels.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/ScriptModels.kt)、[LxScriptEngine.kt](../core/script/src/commonMain/kotlin/com/xmusic/core/script/LxScriptEngine.kt)、[LxScriptSession.kt](../core/script/src/commonMain/kotlin/com/xmusic/core/script/LxScriptSession.kt)、[QuickJsLxScriptEngine.kt](../core/script/src/commonMain/kotlin/com/xmusic/core/script/QuickJsLxScriptEngine.kt)）：
  - 新增 `ScriptUpdateAlert` 与 `ResolvedScriptLyric`；`QuickJsLxScriptEngine` 暴露 `updateAlerts` 事件流（单次会话限 1 次、1024 字符截断、仅放行 `http/https` 且经沙箱策略校验的公网 `updateUrl`、`healthCheck` 探针禁用全局弹窗）。
  - 抽取通用 `dispatchAction` 实现 `resolveLyric`（支持 `{ lyric, tlyric, rlyric, lxlyric }` 与纯字符串）和 `resolvePic`（强制校验 `http/https`）。
- **歌词与封面脚本兜底**（[DefaultMusicSourceRepository.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/DefaultMusicSourceRepository.kt)）：
  - 内置平台歌词或封面缺失/失败时，若当前脚本声明了 `lyric`/`pic` 能力则向脚本请求兜底；歌词按 `KRC -> YRC -> QRC -> LRC` 解析并复用逐字热升级链路。
- **H5 原型同步 + Compose 1:1 弹窗**（[source.js](ui-prototype/src/pages/settings/source.js)、[SourceUiState.kt](../feature/source/src/commonMain/kotlin/com/xmusic/feature/source/SourceUiState.kt)、[SourceViewModel.kt](../feature/source/src/commonMain/kotlin/com/xmusic/feature/source/SourceViewModel.kt)、[ScriptUpdateAlertDialog.kt](../feature/source/src/commonMain/kotlin/com/xmusic/feature/source/ScriptUpdateAlertDialog.kt)、[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt)、[MainActivity.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/MainActivity.kt)）：
  - 先在 H5 补齐「预览更新提示」M3 弹窗并同步 Compose `ScriptUpdateAlertDialog` 与外部浏览器安全跳转。
- **对抗式审查闭环**：修复 `dispatchAction` 中 `musicUrl` 超时文案变更（[P1]）、`SourceViewModel` 切源/加载期 `updateAlert` 时序竞态（[P1]）以及脚本歌词临时失败时误写负缓存的问题（[P2]）。
- **单测与文档**：扩展 [LxSandboxCompatTest.kt](../core/script/src/commonTest/kotlin/com/xmusic/core/script/LxSandboxCompatTest.kt)、[SourceViewModelTest.kt](../feature/source/src/commonTest/kotlin/com/xmusic/feature/source/SourceViewModelTest.kt) 并新增 [ScriptLyricAndCoverFallbackTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/ScriptLyricAndCoverFallbackTest.kt)，更新 [LX_SPEC_COMPAT.md](LX_SPEC_COMPAT.md)。

### 2026-12-28 全面补齐 LX 自定义源第一批核心协议（crypto / zlib / buffer / request / 事件语义）及对抗式审查

- **KMP 平台加密与 Zlib 原语（零新增依赖）**（[PlatformScriptPrimitives.kt](../core/script/src/commonMain/kotlin/com/xmusic/core/script/PlatformScriptPrimitives.kt)、[PlatformScriptPrimitives.android.kt](../core/script/src/androidMain/kotlin/com/xmusic/core/script/PlatformScriptPrimitives.android.kt)）：
  - 基于 JDK/Android 原生 `SecureRandom`、`javax.crypto.Cipher`、`KeyFactory` 与 `java.util.zip` 实现 `randomBytes`、`aesEncrypt`（`aes-128/192/256-cbc/ecb`）、`rsaEncrypt`（`RSA/ECB/NoPadding`，兼容 X.509 与 PKCS#1 PEM 公钥）与 `zlibDeflate`/`zlibInflate`（带 2 MB 输入上限与 8 MB 解压上限防 Zip Bomb）。
- **沙箱引导脚本与会话调度**（[LxScriptSession.kt](../core/script/src/commonMain/kotlin/com/xmusic/core/script/LxScriptSession.kt)、[LxBootstrapScript.kt](../core/script/src/commonMain/kotlin/com/xmusic/core/script/LxBootstrapScript.kt)、[QuickJsLxScriptEngine.kt](../core/script/src/commonMain/kotlin/com/xmusic/core/script/QuickJsLxScriptEngine.kt)）：
  - `utils.buffer` 补齐 `latin1`/`binary` 单字节编解码与 `ArrayBuffer`/TypedArray 视图；`utils.zlib` 支持异步 Promise 压缩/解压并在派发取消时同步回收；`lx.send` 返回 `Promise.resolve()`、`lx.on` 支持覆盖重注册。
  - `lx.request` 补齐 `options.formData`（`multipart/form-data`）、`options.binary` 二进制响应体（`Uint8Array`）、`resp.statusMessage` 与响应头键名小写化。
- **网络层扩展与对抗式审查闭环**（[NetworkHttpClient.kt](../core/network/src/commonMain/kotlin/com/xmusic/core/network/NetworkHttpClient.kt)、[KtorNetworkHttpClient.kt](../core/network/src/commonMain/kotlin/com/xmusic/core/network/KtorNetworkHttpClient.kt)）：
  - 对抗式审查发现 `formData` 二进制分片经 `String` 过桥会被 UTF-8 二次编码损坏（P1）：新增 `HttpRequestSpec.bodyBytesBase64` 与 Ktor `ByteArray` 请求体路径，JS 侧按原始字节拼接 multipart 后 Base64 过桥，彻底避免二进制损坏。
- **单测与文档**：新增 [LxCryptoZlibCompatTest.kt](../core/script/src/commonTest/kotlin/com/xmusic/core/script/LxCryptoZlibCompatTest.kt)，扩展 [LxSandboxCompatTest.kt](../core/script/src/commonTest/kotlin/com/xmusic/core/script/LxSandboxCompatTest.kt) 与 [HttpRequestSpecTest.kt](../core/network/src/commonTest/kotlin/com/xmusic/core/network/HttpRequestSpecTest.kt)，并更新 [LX_SPEC_COMPAT.md](LX_SPEC_COMPAT.md)。

### 2026-12-28 「我的」收藏入口图形对齐

- 按 H5 既有 mine.css 的 76 × 54 画布校准前后封面，后封只缩放一次。爱心共用 heartAction 路径，按场景强调色填充、表面色描边，有封面时靠右下，空收藏居中。卡片文字和点击逻辑不变。
- 架构门禁、Android 单测、模型 JVM 测试、Debug 构建、原型同步检查、H5 构建和 19 项前端测试通过。PLW110 Debug 1.3.3 安装更新时间 23:34:10。默认和新春普通模式实测双封面布局，已恢复新春发现页。单张、空收藏及精简模式未单独实测。

### 2026-12-28 歌单长简介与评论弹窗背景修复

- H5 原型更新并经确认后同步 Compose。详情遮罩覆盖整个文案区，渐变终点保持固定并向下延续末色。两行简介展开 340 ms、收起 280 ms，文字裁切与箭头共用进度。展开时正文跟随列表，收起同步回顶。修复超长简介末段被遮及新春详情吸顶后状态栏浅底白字。
- 评论弹窗取消头部叠色，保留现有标签和回复卡片层级。PLW110 实测弹窗从拖柄到列表底部五处留白，默认均为 #FFFFFF，新春均为 #FFFCF7。
- 通过 checkCodeGuardrails、testDebugUnitTest、:core:model:jvmTest、:composeApp:assembleDebug、原型同步检查、H5 构建与 19 项前端测试。H5 浏览器预览连接超时。PLW110 覆盖安装 Debug 1.3.3，最后更新 23:14:13。双主题实测跨屏简介、滚动、收起与评论，恢复新春普通模式发现页。未做逐帧性能测量。

### 2026-12-28 Compose 播放器动态深色背景与迷你转场审查

- 按 H5 V5～V7 接入。转场宿主共享封面取色和 680 ms 渐变，覆盖迷你条、精简面板、全屏封面和歌词。默认随封面，新春按清单分区域融合，固定色跳过采样，旧皮肤按区域保留显式材质。补齐取色取消与失败回退、播放器前景和系统栏对比度。
- 修正精简面板进入全屏后丢失返回位置的问题。按入口统一共享封面、标题、进度与按钮的转场时序，处理折叠、手势反向、按钮重叠和系统关闭动画的情况。新增调色与转场引擎回归用例。
- 通过 checkCodeGuardrails、testDebugUnitTest、:core:model:jvmTest、:composeApp:assembleDebug、原型同步检查、H5 构建及 19 项前端测试。
- 已授权在 PLW110 覆盖安装 com.xmusic.app.debug 1.3.3，更新时间 22:45:53。暂停态验证默认与新春、普通与精简四种组合，覆盖歌词、二级页、面板往返、短拖取消及快速返回。已恢复新春普通模式发现页。未实机覆盖连续切歌、封面加载失败、系统动画倍率为零及帧耗时。

### 2026-12-28 修复小云音乐（wy）歌单详情仅返回前 10 首的问题（含对抗式审查闭环）

- **根因**：网易云 `/api/v6/playlist/detail` 未登录时 `playlist.tracks` 仅内嵌前 10 首曲目，其余曲目 ID 在 `playlist.trackIds` 中；此前 `WyDiscoverParser.parsePlaylistDetail` 与 `WyMetadataProvider.getSongListDetail` 未提取 `trackIds` 并补齐缺失曲目，导致歌单广场详情及外部歌单导入均被截断为 10 首。
- **修复与增强**（[WyDiscoverParser.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/wy/WyDiscoverParser.kt)、[WyMetadataProvider.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/wy/WyMetadataProvider.kt)）：
  - `WyDiscoverParser.parsePlaylistDetail` 改为返回 `ParsedPlaylistDetail`（包含 `info`、去重且经正整数校验的 `ids` 以及内嵌 `tracks`），`trackIds` 缺失时安全回退至 `tracks`；
  - `WyMetadataProvider.getSongListDetail` 按 `page` / `limit` 切片 `ids`（防 `Long` 溢出与越界请求）并复用抽离的 `fetchTrackDetailsByIds` 按每批 50 首请求 `/api/v3/song/detail` 补齐缺失曲目，严格保持原始歌单顺序并正确设置 `total` 与 `hasMore`；`completeLeaderboard` 同步复用 `fetchTrackDetailsByIds` 消除重复逻辑。
- **对抗式审查闭环（3 P1 + 2 P2 整改）**：将 `WyDiscoverParser` 统一改为 `JsonArray` / `JsonPrimitive` 安全转型防 `JsonNull` 崩溃；新增 `checkWyCode` 拦截网易云风控 `code != 200`（如 `-460` 空数组静默成功）；收紧 `trackIds` 纯数字正整数校验与去重。
- **单测与验证**（[WyMetadataProviderTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/WyMetadataProviderTest.kt)）：补充 68 首补齐、120 首分页与越界短路、全内嵌免请求、脏数据与风控拦截单测；运行 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug`（395 tasks，8 类代码红线全绿）全部通过。

### 2026-12-28 修复聚合音源脚本（如 pdone allinone）无法播放的沙箱与超时兼容问题

- **纯 Kotlin AES 加密与宿主桥接**（[PureAes.kt](../core/script/src/commonMain/kotlin/com/xmusic/core/script/PureAes.kt)、[QuickJsLxScriptEngine.kt](../core/script/src/commonMain/kotlin/com/xmusic/core/script/QuickJsLxScriptEngine.kt)、[LxBootstrapScript.kt](../core/script/src/commonMain/kotlin/com/xmusic/core/script/LxBootstrapScript.kt)）：
  - 在 `:core:script` 新增零平台依赖的 `PureAes`（支持 `aes-128/192/256-ecb` 与 `aes-128/192/256-cbc` + PKCS#7 填充），通过 `__lxHost.aesEncrypt` 暴露给 `globalThis.lx.utils.crypto.aesEncrypt`，修复网易云官方 EAPI 等依赖 AES 的线路；不支持的加密模式仍触发 `reportUnsupportedApiUsage` 上报。
- **`globalThis.URL` 垫片与并发/Range 探测兼容**（[LxBootstrapScript.kt](../core/script/src/commonMain/kotlin/com/xmusic/core/script/LxBootstrapScript.kt)、[LxScriptSession.kt](../core/script/src/commonMain/kotlin/com/xmusic/core/script/LxScriptSession.kt)、[KtorNetworkHttpClient.kt](../core/network/src/commonMain/kotlin/com/xmusic/core/network/KtorNetworkHttpClient.kt)）：
  - 补齐 `globalThis.URL` 垫片及 `resp.bytes`，修复 HTTPS→HTTP 302 跳转时脚本 `new URL(location, base)` 抛 `ReferenceError` 的问题；
  - 将 `MAX_ACTIVE_HTTP_REQUESTS` 由 `16` 提升至 `32`，避免自动换源与聚合脚本多路对冲叠加触发并发上限；
  - `KtorNetworkHttpClient` 对带 `Range` 头的音频探测请求在遇到忽略 Range 返回整首流时按探测窗口截断读取并主动取消流，避免 2MB 上限误报。
- **聚合脚本动态放宽单音质超时**（[ScriptPlayUrlResolver.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/ScriptPlayUrlResolver.kt)、[TrackResolver.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/TrackResolver.kt)）：
  - 新增 `isAggregateScript` 识别多线路聚合脚本，将其单音质解析超时从 `3_500L` 放宽至 `8_500L`（普通单源脚本保持 `3_500L`），并将 `TrackResolver.ALTERNATIVE_RESOLVE_TIMEOUT_MS` 调整至 `9_500L`。
- **测试与文档**（[PureAesTest.kt](../core/script/src/commonTest/kotlin/com/xmusic/core/script/PureAesTest.kt)、[LxSandboxCompatTest.kt](../core/script/src/commonTest/kotlin/com/xmusic/core/script/LxSandboxCompatTest.kt)、[DefaultMusicSourceRepositoryTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/DefaultMusicSourceRepositoryTest.kt)、[HttpRequestSpecTest.kt](../core/network/src/commonTest/kotlin/com/xmusic/core/network/HttpRequestSpecTest.kt)、[LX_SPEC_COMPAT.md](LX_SPEC_COMPAT.md)）：补齐 AES 标准向量、URL 解析、Range 截断与聚合超时单测。
- **对抗式审查闭环（4 P1 + 2 P2 全部修复）**：收紧 `KtorNetworkHttpClient` `Range` 截断为 `GET` + `200/206` + 媒体 `Content-Type` 防止误截断非媒体响应；`QuickJsLxScriptEngine.aesEncrypt` 前置校验 Base64 入参长度上限并将 `bodyBytes` 改为 UTF-8 字节数；`LxBootstrapScript` `buffer.from` 补齐 `ArrayBuffer`/`ArrayBuffer.isView`、`URL` 补齐端口 `<= 65535` 校验与空相对 URL 保留 query；`ScriptPlayUrlResolver` 按代次缓存 `isAggregateScript` 判定并兼容无引号 `Range` 对象键。

### 2026-12-28 首页顶栏防抖、迷你播放器表面背景修复与歌单详情封面文本/遮罩固定

- **首页 3 个 Tab 顶部标题栏静止 + 内容轻微上移淡入**（[FestivalHeader.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/FestivalHeader.kt)、[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt)、[SongListScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListScreen.kt)、[LeaderboardScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/LeaderboardScreen.kt)、[MineScreen.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/MineScreen.kt)）：
  - 移除 `App.kt` 中主 Tab 外层的 `AnimatedContent` 整页滑动动画，改为直接切换，保证三大首页 `XMusicHomeHeaderContainer` 在切换过程中完全静止不抖动；
  - 新增 `Modifier.homeTabContentEnter()`（220ms `CubicBezierEasing(0.2f, 0f, 0f, 1f)`、`alpha 0.45f -> 1f`、`translationY 6dp -> 0dp`，在 `graphicsLayer` 绘制阶段读取，零重组），分别挂载至发现页 `LazyVerticalGrid`、排行榜 `LazyColumn` 与我的页 `LazyColumn`，对齐 H5 `.tab-content-anim`。
- **修复迷你播放器背景与共享元素脱节**（[PlayerTransitionHost.android.kt](../feature/player/src/androidMain/kotlin/com/xmusic/feature/player/PlayerTransitionHost.android.kt)）：
  - `surfaceAnchor(cornerRadius)` 此前误调用了 `anchor(PlayerSlot.MiniSurface)`，导致附带的空 `drawWithContent { }` 将 `MiniPlayerBar`、`CompactMiniPlayerCapsule` 和 `DockControlPanel` 整个 `Surface` 的背景渐变、边框与投影全部吞掉；已改为仅记录圆角并通过 `onGloballyPositioned` 上报 `PlayerSlot.MiniSurface` 坐标，恢复正常绘制。
- **歌单详情图片区域文本取消入场动画并固定遮罩位置**（[SongListDetailScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListDetailScreen.kt)）：
  - 移除 `DetailImmersiveHero` 与 `DetailDescToggleVisual` 中的遮罩、pills、标题、作者、简介及展开按钮入场延迟/位移/淡入动画（仅保留退场 `isClosing` 85ms 快速清场，并移除 `allowDescReveal` 延迟门控）；
  - 将渐变遮罩固定在顶部 `heroMinHeight` 区域内，超长简介展开后的延伸区域由底部同色纯色层（`scrimBottomColor`）承接，确保展开/收起文字时封面渐变遮罩位置完全不动。
- **验证**：`.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 通过（`BUILD SUCCESSFUL in 2m 10s`，395 tasks，8 类代码红线全绿）。

### 2026-12-28 沉浸式状态栏首页固定顶栏 + 歌单详情/迷你播放器新交互动画（含对抗式审查闭环）

- **沉浸式状态栏与三大首页固定顶栏**（[FestivalHeader.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/FestivalHeader.kt)、[SongListScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListScreen.kt)、[LeaderboardScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/LeaderboardScreen.kt)、[MineScreen.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/MineScreen.kt)、[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt)）：
  - 新增 `XMusicHomeHeaderContainer`，从状态栏顶边连续绘制底色（默认主题 `sceneMist` 渐变至 `background` + `10dp` 弧面，皮肤主题 `header` 材质 + `14dp` 弧面），移除 `App.kt` 主 Tab 外层 `.skinStatusBarsPadding()` 消除状态栏与页头断层；
  - 发现页移除下滑 `54dp` 折叠动画、我的页将标题行移出 `LazyColumn`，三大首页均保持固定标题栏与独立滚动内容区。
- **歌单详情连续路由与底栏平滑联动**（[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt)、[MiniPlayerBar.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/MiniPlayerBar.kt)）：
  - 歌单详情改用单一连续 `detailRouteProgress`（280ms `CubicBezierEasing(0.32f, 0.08f, 0.18f, 1f)`，半途打断按剩余进度反向缩放时长），消除双动画延迟闪烁；
  - 新增 `dockRouteProgress` 同步驱动底栏：普通模式平滑收缩导航并下沉播放条；精简模式统一使用 `MiniPlayerBar(..., compactFoldProvider = ...)` 从 `98dp × 56dp` 连续横向伸缩至全宽 `54dp`（`MiniText` `weight(1f)` 自动拉开、`MiniPlay` 顺滑右移、`MiniNext`/`MiniQueue` 按 `(1 - fold)^2` 展开），左侧玻璃导航等比缩放且隐身禁用触控与语义。
- **迷你播放器 V6 曲面窗口展开动画**（[PlayerTransitionHost.android.kt](../feature/player/src/androidMain/kotlin/com/xmusic/feature/player/PlayerTransitionHost.android.kt)、[MiniPlayerBar.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/MiniPlayerBar.kt)、[DockControlPanel.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/DockControlPanel.kt)）：
  - 新增 `PlayerSlot.MiniSurface`（普通 `27dp` / 精简收起 `28dp` / 展开面板 `24dp`）与 `PlayerFade.DockNav`/`DockShell`，`SurfaceWindowShape` 在绘制阶段按展开进度动态裁剪曲面窗口并叠合 `0.42` 暗幕（完全展开后关闭 `clip`），同步升级 `PlayerFade.Progress` 水平缩放+垂直上浮；
  - 对抗式审查闭环修复 3 项 P1（统一 `MiniPlayerBar` 消除精简模式播放键跳变、等比缩放左胶囊+禁用隐身触摸、`DockControlPanel` 仅展开态上报 `MiniSurface` 防退场竞争）及 P2 半途退回按比例缩时长，全量门禁 `checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 通过。

### 2026-12-28 批次 3：收藏、歌单详情、搜索/试听记录、设置四页最新布局与交互减法同步至 Compose（含对抗式审查闭环）

- **试听记录 & 搜索**（[ListeningHistoryScreen.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/ListeningHistoryScreen.kt)、[SearchScreen.kt](../feature/search/src/commonMain/kotlin/com/xmusic/feature/search/SearchScreen.kt)、[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt)）：
  - 试听记录合并顶栏标题为「试听记录」，移除重复大标题；新增本地歌名/歌手/专辑实时筛选框、结果播放（「播放全部」/「播放结果」）、摘要条、无匹配提示与 `LazyColumn` 卡片化分段圆角；筛选态点击单曲同步以 `filteredTracks` 入队。
  - 搜索页搜索历史超过 4 条默认折叠为 2 列 2 行网格（单行省略防溢出），标题栏新增「展开 (N)」/「收起」按钮并在删除至 `<= 4` 条时自动重置。
- **收藏页 & 分组管理弹窗**（[FavoritesScreen.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/FavoritesScreen.kt)、[FavoriteSortComponents.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/FavoriteSortComponents.kt)、[MineScreen.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/MineScreen.kt)）：
  - 歌曲 Tab 吸顶栏改为单行（左「播放全部/播放匹配」无数量 + 右搜索图标带圆点提示 + 无边框透明排序按钮），搜索框按需展开且收起保留筛选关键词并显示「清除筛选」；「批量移除 / 整理当前分组」移入顶栏更多菜单。
  - 「管理分组」弹窗与 `MineAllGroupsSheet` 在超 6 个分组时自动启用弹窗内「搜索分组」过滤，`MineAllGroupsSheet` 改用 `LazyColumn` 懒加载并限高滚动，每行标注默认分组，管理弹窗底部改为「取消 + 新建分组」。
- **歌单详情页**（[SongListDetailScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListDetailScreen.kt)）：顶栏搜索默认收起并带筛选圆点提示；吸顶栏去掉按钮括号数量并新增 `共 N 首 · 约 M 分钟`（四舍五入，`< 300dp` 自动隐藏时长）；简介默认 2 行截断并在与标题/作者重复时自动隐藏；收紧封面最小高度并底部对齐。
- **设置页**（[SettingsScreen.kt](../feature/settings/src/commonMain/kotlin/com/xmusic/feature/settings/SettingsScreen.kt)）：合并顶栏标题为「设置」并新增实时搜索筛选（收起保留关键词+红底高对比圆点提示）；顶部「显示设置 + 主题皮肤」改版为双列并排卡片（含 3 色主题圆点预览与精简副标题）；按「音源与音质 / 播放与缓存 / 桌面与车载 / 数据与同步 / 关于」5 组拆分并精简行图标与文案。
- **对抗式审查闭环（3 P1 + 3 P2 全部修复）**：补齐试听记录筛选态单曲入队、`MineAllGroupsSheet` `LazyColumn` 限高滚动、设置页红底圆点高对比色、收藏切 Tab 重置搜索展开态、总时长四舍五入、分组标题对齐及清理遗留死代码，并通过 `checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug`（395 tasks 全绿）。

### 2026-12-28 批次 2：V5 底部 Dock、精简双胶囊、展开控制面板与 9 项 `dock*` 皮肤配色同步至 Compose（含对抗式审查闭环）

- **9 项 `dock*` 配色消费与动态对比度兜底**（[DockTokens.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/theme/DockTokens.kt)、[PlayerPaletteAndSkinTest.kt](../core/designsystem/src/commonTest/kotlin/com/xmusic/core/designsystem/theme/PlayerPaletteAndSkinTest.kt)）：新增 `@Immutable XMusicDockTokens`、`resolveDockTokens` 与 `rememberDockTokens()`，完整消费 `light/dark/amoled` 下的 `dockSurface`、`dockInk`、`dockAccent`、`dockLine`、`dockShadow`、`dockTint`、`dockPanelSurface`、`dockSecondaryInk`、`dockHighlight` 与 `miniPlayer.*`；支持 `hasPlayerPalette` 启用时白色前景与动态强调色回退，防止浅色模式深底黑字。
- **独立 54dp 胶囊、精简双胶囊与上方控制面板**（[MiniPlayerBar.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/MiniPlayerBar.kt)、[DockControlPanel.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/DockControlPanel.kt)）：
  - 普通模式 & 二级页升级为 54dp 独立悬浮播放胶囊（115° 渐变缓存、42dp 唱片、44dp 播控触控区）；
  - 精简模式 C 新增右侧 `98dp × 56dp` `CompactMiniPlayerCapsule` 与上方 24dp 圆角 `DockControlPanel`（点击歌名进全屏、收藏/上一首/下一首/队列、44dp 触控进度拖动、下拉跟手位移/速度阈值收起）。
- **共享元素双行轨迹与底栏 Dock 重构**（[PlayerTransitionHost.android.kt](../feature/player/src/androidMain/kotlin/com/xmusic/feature/player/PlayerTransitionHost.android.kt)、[PlayerSharedContent.kt](../feature/player/src/androidMain/kotlin/com/xmusic/feature/player/PlayerSharedContent.kt)、[PlayerArtwork.kt](../feature/player/src/androidMain/kotlin/com/xmusic/feature/player/PlayerArtwork.kt)、[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt)、[MainActivity.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/MainActivity.kt)）：
  - 停靠态文字升级为 V5 双行布局，在绘制阶段插值前景色；精简面板展开时唱片外圈叠加 `miniAccent` 高亮环；
  - `App.kt` 重构为底部柔和渐变托底 + 精简模式 56dp 玻璃导航胶囊/普通模式 52dp 无底板三项导航；`MainActivity` 返回键优先收起展开面板。
- **对抗式审查闭环（1 P0 + 5 P1 + 关键 P2 全部修复）**：移除全屏拦截遮罩，改为 `PointerEventPass.Initial` 不消费触摸透传外部点击收起，并新增发现/排行榜/我的列表向下滚动超 24dp 自动收起；修复停靠态下拉手势放行消除曲名区手势冲突；精简态主动清理隐藏槽位残留锚点坐标；`SharedPlayerButtons` 改在 `Canvas` 绘制阶段读取进度消除 500ms 按钮层重组；`DockControlPanel` 改用 `rememberUpdatedState` + `pointerInput(Unit)` 与 44dp 进度条触控区。
- **全量验证**：`.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug`（395 tasks，8 类代码红线全绿）全部通过。下一步待确认后推进批次 3（收藏、歌单详情、搜索/试听记录、设置四页最新布局与交互减法）。

### 2026-12-28 全屏播放页长按收藏按钮弹出「收藏到分组」弹窗（H5 原型补齐 + Compose 语义对齐）

- **H5 原型补齐**（[index.html](ui-prototype/index.html)、[player.js](ui-prototype/src/pages/player/player.js)、[player.css](ui-prototype/src/pages/player/player.css)）：移除 `#fp-fav-btn`（封面态）与 `#fp-lyrics-fav-btn`（歌词态）内联 `onclick`，新增 `bindFullPlayerFavoriteButton` 统一处理单击 `toggleFav()` 与长按（`450ms`、移动容差 `10px`）触发 `openFavoriteCategoryPicker(state.currentTrackId)`；无论当前是否已收藏均支持长按弹出「收藏到分组」弹窗并回显已有分组供变更，松手不误触单击收藏；同步补充 `aria-label`/`title` 与触屏防选中样式。
- **Compose 端核查与无障碍对齐**（[PlayerVinylSection.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerVinylSection.kt)）：全屏播放页封面态与歌词态共用 `AnimatedFavoriteHeartButton`，已通过 `combinedClickable` 接入 `onToggleFavorite` 与 `onOpenFavoriteCategories`（`FavoriteCategoryPickerSheet`），本轮补充 `role = Role.Button` 与 `onLongClickLabel = "收藏到分组"`。
- **验证**：`npm --prefix docs/ui-prototype run build`（83 modules，592ms）、19 项原型测试（`skin-schema.test.mjs`、`player-palette.test.mjs`）、`.\gradlew.bat --no-daemon checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug`（395 tasks，8 类代码红线全绿）全部通过。

### 2026-12-28 批次 1：三大首页 V4 视觉与 9 张新增新春图槽 1:1 同步至 Compose（含对抗式审查闭环）

- **场景色板与公共图槽消费**（`core:designsystem` [SceneTokens.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/theme/SceneTokens.kt)、[XMusicSearchTitle.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/XMusicSearchTitle.kt)、[XMusicCoverImage.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/XMusicCoverImage.kt)、[XMusicStateViews.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/XMusicStateViews.kt)）：新增 `rememberSceneTokens()` 对齐 `scene.css`；`XMusicSearchTitle` 支持 `headerChart`/`headerLibrary` 并在缺失时回退 `headerLite`；`XMusicCoverImage` 在缺图时按 `placeholderSeed` 稳定选用 `coverA/B/C`；`XMusicEmptyState` 消费 `emptyDecor`。
- **三大首页 V4 同步**：
  - [SongListScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListScreen.kt) & [App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt)：新增首张歌单推荐位海报 `FeaturedPlaylistHeroCard`（支持 `featureDecor`、`ornamentMotion = reveal`、紧凑/纯网格预设及默认主题柔焦光晕、保留 Container Transform 坐标）与「更多歌单 + 列数切换」标题栏；
  - [LeaderboardScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/LeaderboardScreen.kt)：顶栏接入 `headerChart`，新增 `LeaderboardSummaryHeroCard`（支持 `chartDecor` 与 `layout.chartArt = record` 黑胶唱片 / 默认 Top 3 扇形封面）；
  - [MineScreen.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/MineScreen.kt)：顶栏接入 `headerLibrary`，改为单张 `MineFavoriteHeroCard`（`libraryDecor` + 叠放收藏封面），收藏分组支持书脊叠层与首曲封面及「全部」分组弹窗，最近播放标题可点击进试听记录、「播放全部」播放完整记录，空态消费 `emptyDecor`。
- **对抗式审查闭环（2 P0 + 6 P1 + 4 P2 全部修复）**：修复 `SongListScreen` 标题折叠 `headerOffset` 每帧触发全页面重组及瞬间裁切闪烁、`SongListGridCard` 滚动期每帧 `boundsInRoot()` 计算改为点击时按需计算、默认主题柔焦层、动态顶栏高度测量与 `gridOnly` 滚动复位；修复 `LeaderboardSummaryHeroCard` 加载态消失跳动与 `heightIn(min = 112.dp)`；修复 `MineScreen` 最近播放 10 首歌曲同步组合改为 `LazyColumn` `itemsIndexed` 及「全部」分组弹窗。通过 `checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug`。

### 2026-12-28 Phase 3 对抗式审查闭环整改（5 P0 + 5 P1 + 3 P2 全部修复）

- **冷启动与并发竞态（P0-1/2/3、P1-3、P2-2）**：[AndroidSkinRepository.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/skin/AndroidSkinRepository.kt) 修正初始化顺序为先 `loadInstalledLocked()` 再 `cleanOrphansLocked()`（避免重启删光已下载皮肤）；所有公开 `suspend` 方法入口统一 `initJob.join()` 并用 `storageMutex` 保护 `installedRecords` 快照；读取 `bundled.version` 真实版本号且区分 `removable`；`persistInstalledLocked()` 改用 `Files.move(REPLACE_EXISTING, ATOMIC_MOVE)` 原子替换；状态更新改用 `MutableStateFlow.update`。
- **SSRF 与下载/解压安全（P0-4、P1-1/2、P2-1/3）**：[SkinSecurityGuards.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/skin/SkinSecurityGuards.kt) 与 [AndroidSkinDownloader.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/skin/AndroidSkinDownloader.kt) 拦截 `userInfo`/非 443 端口、按字节数组封禁 IPv4/IPv6 全套保留网段（CGNAT/ULA/`::ffff:`/NAT64）并通过 `PinnedIpSslSocketFactory` 固定单次解析 IP 防 DNS Rebinding，同时核对 `Content-Length`；[AndroidSkinExtractor.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/skin/AndroidSkinExtractor.kt) 严格区分平台解码失败与纯 JVM 测试兜底，补齐 `VP8 `/`VP8L` 签名及孤儿图片拦截；抽取 `buildFestivalSkinFromManifest` 消除重复。补充 [SkinSecurityGuardsTest.kt](../composeApp/src/androidUnitTest/kotlin/com/xmusic/app/skin/SkinSecurityGuardsTest.kt) 并升级 [AndroidSkinExtractorTest.kt](../composeApp/src/androidUnitTest/kotlin/com/xmusic/app/skin/AndroidSkinExtractorTest.kt)。
- **预览同步、备份恢复与窄屏 UI（P0-5、P1-4/5）**：[SkinRepository.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/theme/SkinRepository.kt)、[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt) 与 [SkinSettingsScreen.kt](../feature/settings/src/commonMain/kotlin/com/xmusic/feature/settings/SkinSettingsScreen.kt) 暴露 `localPreviewUris` 与 `syncDesiredSkin(skinId)`，优化窄屏主/次操作行防挤压布局，支持整行切换、`Role.Button` 语义与删除二次确认，并将 `refreshIndex()` 移至外层加 30s 冷却节流。

### 2026-12-28 远程皮肤包 Phase 3 落地（Android ZIP 下载解压引擎 + 完整管理 UI + 安全对抗单测）

- **安全下载与流式解压引擎**（`composeApp/src/androidMain/kotlin/com/xmusic/app/skin/`）：
  - [SkinSecurityGuards.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/skin/SkinSecurityGuards.kt) & [AndroidSkinDownloader.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/skin/AndroidSkinDownloader.kt)：HTTPS 协议白名单、禁用自动重定向并校验最多 3 跳 HTTPS + 公网 IP 防 SSRF、`Content-Length` 与写入流 8 MB 硬上限、取消删除 `.part` 并传播 `CancellationException`；
  - [AndroidSkinExtractor.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/skin/AndroidSkinExtractor.kt)：SHA-256 校验、`ZipInputStream` 流式解压（防 Zip Slip、禁止非法目录条目与重名 Entry、50 条目上限、单文件 2 MB / 总计 15 MB 防压缩炸弹）、`SkinManifestValidator` 硬校验、`SkinImageHeaderValidator` 魔数/WebP `ANIM` 动图拦截与 `≤ 2048px / ≤ 2M 像素` 防像素炸弹；
  - [SkinDirectoryLoader.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/skin/SkinDirectoryLoader.kt) & [AndroidSkinRepository.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/skin/AndroidSkinRepository.kt)：全流程落盘 `filesDir/skins/`（无需外部存储权限、同一挂载点原子提交）、全局 `storageMutex` 串行化 `installed.json` 与孤儿清理、按 `skinId` 单飞并发去重、热更新延迟删旧目录、使用中删除先切默认、离线冷启动恢复及 `MissingInstalledSkin` 降级引导。
- **Koin 装配与完整设置 UI**（[AndroidAppModule.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/di/AndroidAppModule.kt)、[MainActivity.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/MainActivity.kt)、[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt)、[SkinSettingsScreen.kt](../feature/settings/src/commonMain/kotlin/com/xmusic/feature/settings/SkinSettingsScreen.kt)）：接入 `SkinRepository` 状态流，补齐下载进度/取消、校验中、更新、删除、失败重试、离线提示及 `MissingSkinBanner` 一键恢复。
- **安全对抗单测与全量门禁**：新增 [AndroidSkinExtractorTest.kt](../composeApp/src/androidUnitTest/kotlin/com/xmusic/app/skin/AndroidSkinExtractorTest.kt)，运行 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过；已暂留 `BundledSkin` 作为内置过渡兜底，后续接入真实 CDN 索引 URL 后可随时移除 APK 内置资源。

### 2026-12-28 Phase 1 & 2 对抗式审查闭环整改（4 P0 + 5 P1 + 4 P2 全部修复）

- **跨端硬校验与模型加固**：在 [SkinModels.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/SkinModels.kt) 新增 `SkinManifestValidator`（校验 `playerPalette`、材质 `angle`/`type`、`layout` 白名单、`coverRatio`）与 `SkinImageHeaderValidator`（拦截 PNG/WebP 伪装及 `VP8X ANIM` 动图），并在 [BundledSkin.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/BundledSkin.kt) 接入；补充 [SkinModelsTest.kt](../core/model/src/commonTest/kotlin/com/xmusic/core/model/SkinModelsTest.kt) 边界用例。
- **全仓可空主题安全化**：将 [FestivalSkin.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/theme/FestivalSkin.kt) 的 `color()` / `brush()` 改为可空返回，逐一清零 `XMusicPlayAllButton`、`XMusicTrackRow`、`CategoryActionButton`、`SongListScreen`、`CoverEffectsButton`、`PlayerSharedContent`、`PlayerVinylSection`、`PlayQueueSheet`、`SettingsScreen` 与 `CommentBottomSheet` 等 10+ 处直接解包或误传键名隐患；[SkinSettingsScreen.kt](../feature/settings/src/commonMain/kotlin/com/xmusic/feature/settings/SkinSettingsScreen.kt) `SkinPreview` 补齐原生渐变与标题兜底。
- **V7 取色引擎与歌词视觉**：[PlayerPaletteEngine.android.kt](../core/designsystem/src/androidMain/kotlin/com/xmusic/core/designsystem/theme/PlayerPaletteEngine.android.kt) 正确传播 `CancellationException`、取消/失败不写负缓存、跳过内置占位图 URI、改用 `Canvas` 居中正方形最近邻采样并回收临时 `Bitmap`，切歌加载期间保留上一次采样防闪回；[PlayerPaletteEngine.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/theme/PlayerPaletteEngine.kt) 改用正数取模 `positiveMod`；[FullPlayerScreen.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/FullPlayerScreen.kt) 补齐 `glow` 径向环境光与歌词页 27% 黑色减光遮罩（240ms）；[MiniPlayerBar.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/MiniPlayerBar.kt) 消除切换时从浅色 `floatingSurface` 闪白。
- **H5 原型状态机与 SVG 清理**：[skin-manager.js](ui-prototype/src/skins/skin-manager.js) 修复 `deleteSkin` 并发 `sequence` 竞态及 `restoreBase()` 先于 `rememberBase()` 执行；[theme-skins.js](ui-prototype/src/pages/settings/theme-skins.js) 缺失主题「下载恢复」自动激活；[skin-schema.js](ui-prototype/src/skins/skin-schema.js) 校验 `minAppVersion` 语义化版本；[index.html](ui-prototype/index.html) `#skin-heart-fill` 改为基于 `--color-primary` 的 `color-mix()`。
- **全量验证**：Node 19 项原型单测、Vite 构建（83 modules）及 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug`（395 tasks，8 类红线）全部通过。

### 2026-12-28 远程皮肤包 Phase 2 落地（领域模型 + 全可空 `FestivalSkin` + V7 取色引擎）

- **领域模型与版本比较**（`core:model` [SkinModels.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/SkinModels.kt)、[SkinModelsTest.kt](../core/model/src/commonTest/kotlin/com/xmusic/core/model/SkinModelsTest.kt)）：新增 `SkinIndex`/`SkinIndexEntry`/`SkinManifest`/`PlayerPalettePolicy`/`SkinInstallState`/`SkinSchemaConstants` 及兼容 `-alpha`/`-beta`/`-rc` 预发布后缀的 `SkinVersionComparator`（纯 Kotlin 零平台依赖）。
- **全可空安全 `FestivalSkin` 与 V7 取色**（`core:designsystem` [FestivalSkin.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/theme/FestivalSkin.kt)、[PlayerPaletteEngine.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/theme/PlayerPaletteEngine.kt)、[PlayerPaletteEngine.android.kt](../core/designsystem/src/androidMain/kotlin/com/xmusic/core/designsystem/theme/PlayerPaletteEngine.android.kt)、[SkinRepository.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/theme/SkinRepository.kt)、[FestivalHeader.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/FestivalHeader.kt)、[PlayerPaletteAndSkinTest.kt](../core/designsystem/src/commonTest/kotlin/com/xmusic/core/designsystem/theme/PlayerPaletteAndSkinTest.kt)）：
  - 重构 `FestivalSkin` 为全可空安全回退模型，新增 `computeOnPrimary` 对比度兜底、`RadialSkinGradient` 半径自适应与 `prefersLightStatusBarIcons`；
  - 逐行对齐 `palette.js` 实现 `sampleCoverRgba` 与 `derivePlayerPalette`，Android 端通过 Coil `size(32, 32).allowHardware(false)` 提取软件位图并做 48 组 LRU 缓存。
- **加载器与 UI 接入**（[BundledSkin.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/BundledSkin.kt)、[MainActivity.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/MainActivity.kt)、[SkinSettingsScreen.kt](../feature/settings/src/commonMain/kotlin/com/xmusic/feature/settings/SkinSettingsScreen.kt)、[MiniPlayerBar.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/MiniPlayerBar.kt)、[FullPlayerScreen.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/FullPlayerScreen.kt)）：`BundledSkin` 改用 `kotlinx.serialization.json` 解析合并后 `version: 5` 清单与 17 个图槽 URI，仅高频核心贴图常驻内存，`preview` 改走 Coil `AsyncImage` 按需加载；迷你条与全屏播放页接入 V7 动态融合渐变（680ms 过渡）。下一步待确认后进入 Phase 3（ZIP 下载与安全解压引擎）。

### 2026-12-28 远程皮肤包 Phase 1 落地（协议对齐 + 正式包合并 + H5 下载状态机原型）

- **正式包合并与协议升级**：将 `spring-2027` 基础包与预览 V5 合并为自包含 `version: 5` 正式包（17 张 WebP 迁入 `public/skins/spring-2027/assets/`，总计 524,905 字节，移除 `public/skin-previews/` 与 `src/skins/previews/`）；升级 `skins.json` 补充 V2 远程字段；升级 `skin-schema.js` 与 `skin-loader.js`（兼容远程索引、19 个颜色角色含 `onPrimary`、17 个图槽含 `preview`、全小写图片路径正则、`coverRatio` 缺失纹理兜底）。
- **样式解耦与原型状态机**：剥离 `skin-components.css` 中的春节红金硬编码，改用基于主题 Token 的 `color-mix()` 派生；在 `skin-manager.js`、`theme-skins.js`、`theme-skins.css` 实现「未下载 / 进度下载与取消 / 校验安装 / 使用与更新 / 删除 / 失败重试 / `MissingInstalledSkin` 恢复引导」状态机，并在桌面控制台增加失败、更新、缺失模拟开关。未改 Android Kotlin 源码，待视觉评审确认后进入 Phase 2。

### 2026-12-28 起草远程皮肤包规范并完成对抗式审查（仅设计文档，待确认）

- 新增 [SKIN_PACKAGE_SPEC.md](SKIN_PACKAGE_SPEC.md)，定义远程索引 `skins.json` V2（`downloadUrl`/`sha256`/`sizeBytes`/`previewUrl`/`minAppVersion`）、自包含 ZIP 清单正式契约（合并 V1 与新春预览 V5、补齐 `onPrimary` 与 `preview` 图槽、剥离 `skin-components.css` 红金硬编码）、Android 安全下载与流式解压管线（HTTPS 重定向/SSRF 防护、防 Zip Slip/Zip Bomb/WebP `ANIM` 动图/像素炸弹、`storageMutex` 原子目录切换）、状态机（含离线启动与 `MissingInstalledSkin` 降级）及 KMP 模块架构与三阶段路线图。
- 经独立只读子代理对照 `skin-schema.js`、`palette.js`、`BundledSkin.kt`、`FestivalSkin.kt`、`DisplayPreferences.kt` 及 `AGENTS.md` 完成对抗式审查，全部 6 P0 + 9 P1 + 4 P2 均已闭环修订入文档。仅新增设计文档与更新交接，未改 H5 原型或 Android 源码。

### 2026-12-28 H5 四页设计减法

- 我的改用单张收藏卡，点最近播放标题进入试听记录，预览最多 10 首，播放全部使用完整记录。4 个分组起显示「全部」，7 个起在已有管理弹窗内检索。收藏歌曲的批量移除、整理移至更多，手动排序仍在排序面板。收藏歌曲、歌单详情与设置的搜索可收起并保留筛选。歌单去重简介、默认两行，窄屏隐藏时长。设置简化分组、图标和说明。共用曲目行减少强调，普通序号位改用播放音柱。未改 Compose、正式皮肤或换肤协议，待确认。
- Edge 默认、新春各测普通 360×800 和精简 320×800，另核对精简深色。14 首历史入队、11 分组检索跳转、收藏收起筛选与进入批量移除、歌单匹配和设置检索通过。Vite、19 项原型测试、原型同步脚本、Gradle 红线、单测及 Debug 构建通过，构建有 SDK XML 版本警告，未测真机。

### 2026-12-28 H5 四页设计对抗式审查

- 复核已有截图与原型交互代码。优先关注最近播放「播放全部」只取前 10 首、收藏分组入口不易发现及收藏搜索收起即清空等问题。建议精简重复的历史入口、详情简介和设置说明，保留主题适配与现有内容空间。仅评审，未改 H5 或 Compose，未新增实测。

### 2026-12-28 H5 收藏、歌单详情、我的与设置布局优化

- 收藏歌曲操作合并为一行，搜索按需展开，歌单搜索常驻。详情头图根据视口与内容调整高度，展示首数和估算总时长，修正演示列表重复拼接。我的支持分组封面与列表切换。设置支持按分类及条目搜索，拆分音源与音质、播放与缓存、桌面与车载。沿用现有换肤协议，设置顶栏复用通用皮肤样式。未改 Compose 或皮肤资源，待确认。
- Edge 在默认、新春各测 360×800 普通、320×800 精简。360px 新春收藏和详情首行起点分别由 269px、365px 变为 197px、301px。检查收藏筛选、歌单切换、详情吸顶与唯一高亮、11 个分组及长名称、设置筛选和主题入口。Vite、19 项原型测试、原型同步脚本、Gradle 红线、单测与 Debug 构建通过。未做真机验证。

### 2026-12-28 H5 搜索与试听记录布局评审

- 试听记录合并顶栏标题，加入本地歌名、歌手、专辑筛选和结果播放。搜索历史超过四条时默认两列两行，可展开和收起。沿用表面、主色与播放按钮材质，未修改皮肤协议、资源或 Compose，待确认。
- Edge 核对默认、新春各 390px 普通和 320px 精简，检查筛选、无匹配禁用、清除恢复和 16 条搜索历史展开。Vite、19 项原型测试、原型同步脚本、Gradle 红线、单测和 Debug 构建通过。未做真机验证。

### 2026-12-28 H5 金羊跟随播放器转场

- 发现页在播放器转场期间保留顶部装饰，复用顶栏透明度 `--surface-header`，避免全屏刚激活时图案提前消失。Edge 验证普通、精简收起及展开入口，取消拖动和返回后均恢复。19 项原型测试、Vite、Gradle 红线、单测与 Debug 构建通过。

### 2026-12-28 H5 首页弹窗保留顶部装饰

- 调整 `skin-components.css`，发现页打开平台菜单、筛选和播放队列时保留顶部金羊，跟随原遮罩虚化，进入全屏仍隐藏。已在 Edge 验证，Vite 构建、19 项原型测试及 Gradle 红线、单测和 Debug 构建通过。未改 Compose 和皮肤包。

### 2026-12-28 对齐小企音乐（tx）歌单广场推荐/分类接口至洛雪现行实现

- **接口与参数对齐**（[TxMetadataProvider.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/tx/TxMetadataProvider.kt)）：
  - 无标签「推荐」从旧版 `playlist.HotRecommendServer / get_hot_recommend` 切换为 `music.playlist.PlaylistSquare / GetRecommendWhole`（通过 `FeedReq.From` / `Size` 支持分页）；
  - 非推荐排序（最热 `category_id=3`、最新 `category_id=2`）及分类标签请求从已废弃的 `playlist.PlayListPlazaServer / get_playlist_by_tag` 切换为 `playlist.PlayListCategoryServer / get_category_content`，并同步修正 `getSongListTags()` 全部分类 ID 至 QQ 音乐 `PlaylistAllCategoriesServer` 现行体系（流行 `3152`、国语 `1`、经典老歌 `59`、KTV金曲 `64`、治愈 `7` 等）；调用解析器时透传钳位后的 `safePage` / `safeLimit`。
- **响应解析与对抗式审查闭环**（[TxDiscoverParser.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/tx/TxDiscoverParser.kt)、[DiscoverParsersTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/DiscoverParsersTest.kt)）：
  - 新增 `FeedRsp.List` 与 `content.v_item` 的统一解析（保留旧响应兜底），补全 `song_cnt`、`cover.medium_url` 空串回退、`JsonNull` 安全防崩、`code != 0` 错误拦截、标题/作者防误删尖括号及 `<br>` 换行解码；
  - 补充推荐流解析、分类广场解析、请求路由及边界防护单测；运行 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（395 个任务，8 类代码红线全绿）。

### 2026-12-28 H5 V7 动态取色与沉浸式播放器

- 仅改原型。普通、精简收起和展开共用封面取色，进出全屏沿用 V6 手势并连续过渡背景，切歌 680ms 调色，歌词额外减光。默认随封面，新春预览版本 5 保留酒红金。新增可选 `playerPalette`，兼容旧材质，正式包与 Compose 等确认后再同步。
- 预览 `/?demoArt=1&page=playlist`，前四首可对照暖棕、松绿、绛红、夜蓝，`demoArt=0` 验证缺图。见原型 README V7。Edge 已核对双主题、三种入口、反向拖动、快速切歌、缺图、减少动态效果与按压稳定性。19 项 Node 测试、Vite 构建及 Gradle 红线、单测和 Debug 构建通过。

### 2026-12-28 修复冷启动/后台播放脚本初始化与系统恢复换源误杀，并补充通知栏加载状态提示

- **统一前置 JS 脚本就绪检查与缓存零阻塞**：
  - 在 `PlaybackPolicyConfig` 注入 `ensureScriptReady = { get<ScriptBootstrapper>().ensureReady() }`（[PlaybackConfig.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/PlaybackConfig.kt)、[AppModule.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/di/AppModule.kt)），并下沉至 [TrackResolver.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/TrackResolver.kt) 本地缓存未命中后的在线解析路径（`resolve` / `resolveStrictCandidates`）：命中本地完整缓存直接秒播，进入在线解析/换源或预取前统一确保激活 JS 脚本就绪且正确传播协程取消异常。
- **修复冷启动系统恢复 `scriptGeneration` 误杀与换源通知缺失**（[SystemResumeDelivery.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/SystemResumeDelivery.kt)、[DefaultAudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt)、[PlaybackSessionState.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/PlaybackSessionState.kt)）：
  - `SystemResumeFacts.canDeliver` 与 `DefaultAudioPlayerController.loadAndPlayCurrentTrack` 均允许冷启动首次从 `null` 初始化为有效代次的合法交付，仅拦截解析期间发生切源/卸载的代次变更；`systemResumeHost.onAccepted` 补齐 `sourceSwitchNotice` 与 `sourceSwitchRevision` 更新，`acceptSystemResume` 对齐同平台跨 ID 换源判定。
- **通知栏与控制中心媒体卡片加载状态提示及边界加固**（[AudioPlayerEngine.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/AudioPlayerEngine.kt)、[XMusicMediaNotificationProvider.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/XMusicMediaNotificationProvider.kt)、[SessionTargetPlayer.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/SessionTargetPlayer.kt)、[XMusicPlaybackService.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/XMusicPlaybackService.kt)、[Media3AudioPlayerEngine.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/Media3AudioPlayerEngine.kt)）：
  - 通知 `subText` 与控制中心待播放卡片歌手栏同步展示 `正在加载音源...`、`正在加载歌曲...` 与 `正在缓冲...`；`resolveResumeMediaItems` 冷启动即建恢复前台通知，加载中点暂停立即清提示，并对 `recoverBuilder` 与 `NotificationManager.notify` 增加 `runCatching` 保护。
- **单元测试与验证**：在 [AutoSwitchSourcePlaybackTest.kt](../core/player/src/commonTest/kotlin/com/xmusic/core/player/AutoSwitchSourcePlaybackTest.kt) 与 [XMusicMediaNotificationProviderTest.kt](../core/player/src/androidUnitTest/kotlin/com/xmusic/core/player/XMusicMediaNotificationProviderTest.kt) 补齐冷启动/系统恢复/缓存零阻塞/暂停清状态/控制中心卡片文案单测；运行 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（395 个任务，8 类代码红线全绿）。

### 2026-12-28 歌曲公开评论区落地（H5 原型 + 5 平台可插拔网关 + Compose 高性能扁平盖楼 + 对抗式审查闭环）

- **H5 原型先行**（[comment-sheet.js](ui-prototype/src/pages/player/comment-sheet.js)、[comment-sheet.css](ui-prototype/src/pages/player/comment-sheet.css)、[index.html](ui-prototype/index.html)、[display.js](ui-prototype/src/pages/settings/display.js)）：完成 BottomSheet 评论弹窗、热门/最新懒加载双 Tab、网易云式两级扁平回复与折叠/展开、图文主评与纯图回复、全屏图片预览（展开/飞回/双击缩放）、切歌防打断提示条、多态降级与显示设置入口开关，并更新 [ROADMAP.md](ROADMAP.md) 收口纯只读边界。
- **领域模型与可插拔 5 平台网关**（[Comment.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/Comment.kt)、[DisplayPreferences.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/DisplayPreferences.kt)、[TrackCommentProvider.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/comment/TrackCommentProvider.kt)、[CommentFormatUtils.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/comment/CommentFormatUtils.kt)）：
  - 在 `core:source/comment/` 实现 `DefaultTrackCommentGateway` 统一出口与 `WyCommentProvider` / `TxCommentProvider` / `KwCommentProvider` / `MgCommentProvider` / `KgCommentProvider` 5 个可插拔适配器（纯 Kotlin RFC 1321 MD5、URL 解码、Howard Hinnant UTC+8 日期格式化与预编译正则表情清洗，严守 KMP `commonMain` 洁癖）；修正网易云 `beReplied` 与酷狗 `pcontent` 父子顺序并补齐 QQ/酷我/酷狗主评及回复图片解析。
  - 在 `composeApp` 新增 [network_security_config.xml](../composeApp/src/androidMain/res/xml/network_security_config.xml) 并在 [AndroidManifest.xml](../composeApp/src/androidMain/AndroidManifest.xml) 引用，显式放行 `m.comment.service.kugou.com` 明文 HTTP。
- **高性能 Compose 评论弹窗与全屏图片预览**（[CommentUiState.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/CommentUiState.kt)、[TrackCommentViewModel.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/TrackCommentViewModel.kt)、[CommentBottomSheet.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/CommentBottomSheet.kt)、[PhotoPreview.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PhotoPreview.kt)、[PhotoPreview.android.kt](../feature/player/src/androidMain/kotlin/com/xmusic/feature/player/PhotoPreview.android.kt)、[FullPlayerScreen.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/FullPlayerScreen.kt)、[DisplaySettingsScreen.kt](../feature/settings/src/commonMain/kotlin/com/xmusic/feature/settings/DisplaySettingsScreen.kt)、[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt)）：
  - `App.kt` 仅通过 `LaunchedEffect(commentTrackKey)` 同步当前曲目，彻底隔离 500ms `positionMs` 进度轮询；
  - `TrackCommentViewModel` 在后台预展平回复为两级扁平 `@Immutable CommentDisplayRow`（`LazyColumn` 使用稳定 `key` + `contentType` + `remember` 回调）；主评与回复均支持展示附图缩略图并点击唤起 `CommentPhotoPreviewDialog`（参考 `JH1/PhotoPreview.kt` 的零重排 `graphicsLayer` + `clipPath` 原路径展开飞回、双击/双指缩放、平移与下拉关闭）。
- **独立对抗式审查闭环（1 P0 + 4 P1 + 6 P2 全部修复）**：
  - **[P0]** `KwCommentProvider` 补齐 `child_comments` 递归深度上限（`MAX_REPLY_DEPTH = 12`）消除 `StackOverflowError` 风险；
  - **[P1]** `TrackCommentViewModel` 拆分 `hotGeneration` / `newGeneration` 独立代次并统一校验 `ensureActive()`；`MgCommentProvider` 校验 `lastId != cursor` 防止重复游标死循环；`CommentBottomSheet` 使用 `remember` 稳定化 `copyComment` 回调；`TxCommentProvider` 调整 `PicEnable = 0` 并补齐 `CompletableDeferred` 在途并发去重；
  - **[P2]** `WyCommentProvider`/`KwCommentProvider`/`KgCommentProvider` 补齐 ID/Hash 格式校验、`booleanOrNull` 解析与点赞数四舍五入对齐 H5 原型；`toggleRepliesExpanded` 仅重算包含目标 `rootId` 的 Tab。
- **专项对抗式审查闭环（4 P0 + 7 P1 + 3 组 P2 全部修复）**：
  - **[P0]** 修复 `TxCommentProvider.resolveNumericSongId` 正常路径误醒 `null` 与取消时 `withLock` 未包 `NonCancellable` 的双重并发缺陷；重写 `decodeUrlComponent` 动态扩容缓冲消除多字节 UTF-8 越界崩溃；`normalizeImageUrl` 强制 `https://` 白名单拦截 `file://`/`javascript:`；`CommentThumbTile` 改用非响应式 `ThumbMetaHolder` + `rememberPhotoBoundsResolver` 实现列表滚动零坐标分配、零重组。
  - **[P1]** `CommentPhotoPreviewDialog` 推迟动画/手势状态至 `drawBehind`/`graphicsLayer`/`drawWithContent` 阶段读取并复用 `Path` 实现零重组；透传缩略图 `placeholderMemoryCacheKey`（缩略图限 `size(256)`）并补齐加载中/失败重试兜底；修复手势回弹 `springBackJob`、多指转单指误触下拉、`pointerInput` 重启与超长图双击自适应；修复 `CommentAvatar` `Int.MIN_VALUE` 取模崩溃、`formatLikesCount` `Long` 防溢出、双 Tab 独立 `LazyListState`、切歌清理 `previewTarget` 与 `WyCommentProvider` 已删 `beReplied` / 空白幽灵评论过滤。
  - **[P2]** 提取回复卡片常量圆角、修复首次失败切 Tab 自动重试与刷新失败保留旧列表、精确统计 `hiddenCount`、隐藏已加载透明头像底层文字，并修复 H5 双 rAF 展开与滚动位置保持；调淡评论分隔线透明度（Compose `alpha = 0.22f/0.24f`、H5 `28%/30%`）并将底部翻页升级为触底自动加载下一页（失败保留点击重试兜底）。
- **按需拉取子回复与第三轮对抗式审查闭环（4 P0 + 6 P1 + 4 P2 全部修复）**：
  - `CommentItem` 新增 `replyTotalCount`/`replyTargetId`，`TrackCommentGateway` 新增 `supportsReplies(track)` 与 `getReplies` 并在 `TxCommentProvider`（`GetReplyCommentList`）、`MgCommentProvider`（`stack/{id}/v1.0`）、`KgCommentProvider`（`getReplyWithLike`）实现分页拉取；[network_security_config.xml](../composeApp/src/androidMain/res/xml/network_security_config.xml) 补充放行 `comment.service.kugou.com`；
  - **[P0]** `TrackCommentViewModel` 引入跨 Tab 共享的 `sessionGeneration` 并以 `try/finally` 清理 `replyJobs` 与 `isLoading`，修复切 Tab 或 `refresh()` 导致子回复 `isLoading` 永久卡死；`CommentBottomSheet` 将 `snapshotFlow` 键改为 `Triple(nearEnd, total, lastVisible)` 并在 `CommentListFooter` 补齐点击加载兜底；`TxCommentProvider.parseSubComment` 移除易变 `SeqNo` 改为 `"sub_$cmId"` 保障预览与远端子回复去重一致；
  - **[P1/P2]** `fetchTab`/`fetchMoreReplies` 增加空页/零新增/游标未变截断防无限翻页；`CommentReplyToggleItemRow` 在已展开且仍有更多/失败态提供独立「收起」按钮（圆角水波纹 + 左侧撑满整行热区）与 `collapseReplies` 缓存收起，0 预览楼层时切换为独立圆角 `REPLY_SHAPE_SINGLE`；`KgCommentProvider` 按 `track.extra["audioId"]` 动态判定 `supportsReplies(track)`，子回复禁用 `pcontent` 翻转并提取 `puser` 为 `replyToUser`；补全 `TxCommentProvider`/`MgCommentProvider` 子回复 `replyToUser` 与点赞数解析；同步修复 H5 [comment-sheet.js](ui-prototype/src/pages/player/comment-sheet.js) 的定时器会话校验、`cloneCommentItem` 深拷贝防污染全局 Mock 与 0 预览回复展开按钮展示。
- **第四轮细节打磨与对抗式审查闭环（1 P1 + 2 P2 修复）**：
  - **QQ 音乐子回复/最新评论翻页游标补全**（[TxCommentProvider.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/comment/TxCommentProvider.kt)）：修复 `getReplies` 与 `getComments(NEW)` 第 2 页起 `LastCommentSeqNo` 写死空串导致重复返回第 1 页并触发 `noProgress` 截断的问题，改为 `"nextPage|lastSeqNo"` 复合游标透传；并在 `Tx/Mg/Kg` `parseRepliesResponse` 统一改用原始数组长度判断 `hasMore`（无 `total` 时），防止过滤空条目提前截断；
  - **ViewModel 预览 > 2 条时二次点击触发远端拉取**（[TrackCommentViewModel.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/TrackCommentViewModel.kt)）：修复 `toggleRepliesExpanded` 中 `prev.isExpanded && hasUnfetchedRemote` 误判 `prev.hasMoreRemote` 导致陷入本地展开↔收起循环的问题；
  - **UI 样式与元信息同步优化**（[CommentBottomSheet.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/CommentBottomSheet.kt)、[comment-sheet.js](ui-prototype/src/pages/player/comment-sheet.js)、[comment-sheet.css](ui-prototype/src/pages/player/comment-sheet.css)）：去掉「IP 属地：」前缀改为 `"刚刚 · 浙江"` 格式并缩小字号（主评 `10.sp`、回复 `9.5.sp`），回复卡片底色柔化为 `onSurface.copy(alpha = 0.035f)`，主评与楼层分隔线柔化为 `0.5.dp` / `alpha = 0.14f/0.12f`；移除评论与回复缩略图边框。
- **第五轮打磨与对抗式审查闭环（2 P1 + 3 P2 修复）**：
  - **修复回复第 3 页停止加载 & 相对时间/当年月日**（[TxCommentProvider.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/comment/TxCommentProvider.kt)、[MgCommentProvider.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/comment/MgCommentProvider.kt)、[KgCommentProvider.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/comment/KgCommentProvider.kt)、[CommentFormatUtils.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/comment/CommentFormatUtils.kt)）：第 1 页空列表保留真实 `0` 计数，后续页 `total <= 0` 回退至 `rawList.size >= limit` 打通第 3 页及以后连续翻页；按 UTC+8 支持 `"刚刚"` / `"N分钟前"` / `"N小时前"` / `"昨天"` / 当年 `"MM-dd"` / 跨年 `"yyyy-MM-dd"`，并补齐日历合法性往返校验与 ISO `T` 兼容。
  - **ViewModel 总数持久化 & 展开后按钮文案优化**（[TrackCommentViewModel.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/TrackCommentViewModel.kt)、[CommentBottomSheet.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/CommentBottomSheet.kt)、[comment-sheet.js](ui-prototype/src/pages/player/comment-sheet.js)）：`ReplyExpansionState` 持久化 `remoteTotalCount` 并仅在当页返回权威总数时触发截断，`showToggleRow` 补齐 `canLoadMoreRemote`；刷新不再继承旧 `totalCount`；展开后继续翻页统一显示「查看更多回复」（未展开仍显示「展开其余 N 条回复」），避免上游 `ReplyCnt` 含已删回复导致数字虚高误导；清理 3 处无用 import。
- **验证与状态**：在 [TrackCommentProvidersTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/comment/TrackCommentProvidersTest.kt) 与 [TrackCommentViewModelTest.kt](../feature/player/src/commonTest/kotlin/com/xmusic/feature/player/TrackCommentViewModelTest.kt) 补齐全部回归单测；`npm --prefix docs/ui-prototype run build`（84 modules，635ms）及 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug`（395 tasks，8 类代码红线全绿）全部通过；已将 Sentry 旧版本 `XMUSIC-6` / `XMUSIC-4` / `XMUSIC-A` 标记为 `resolvedInRelease`（`1.3.3`）；当前修改尚未提交。

### 2026-12-28 迷你播放键按压修复（仅 H5）

- 精简面板的歌名与歌手区域取消按压缩放和底色，保留点击、手势和键盘焦点。播放键仅在原位改变透明度，移除影响定位及切换图标的缩放。Edge 390×844 验证默认和春节的普通、精简收起及展开布局，按下和松开后播放图标与进度环的采样位置及尺寸偏差均为 0px。

### 2026-12-28 V6 迷你与全屏播放转场（仅 H5，待确认）

- 普通及二级页、精简收起、精简展开按实际入口测量锚点。背景、唱片、进度与控件按同一进度过渡，展开面板的歌名、歌手、收藏、切歌、队列和时间从原位交接。歌词下拉使用渐隐遮罩。新增 `player-surface`、`panel-transfer` 和交互守卫，详见 [V6 全屏播放转场](ui-prototype/README.md#v6-全屏播放转场)。未改正式皮肤、协议或 Compose。
- Edge 模拟 320、360、390px 宽度，默认与春节核对三种入口、二级页、歌词返回、切歌与收藏同步、中断反向、不可见控件命中、触摸取消、键盘焦点与减少动效。V5 底栏 112 个采样点通过。尚未验证真机帧率。

### 2026-12-27 迷你与全屏播放转场复审（仅审查）

- Edge 320×660 慢拖观察普通、精简收起及展开三种入口，返回可保留原状态。工具行提前出现并与移动的唱片或歌曲信息重叠，展开面板的歌名未复用作全屏过渡起点。360×780 精简上拖 32px 时，透明的共享队列和顶部收起按钮中心仍可命中。后续优先处理交互守卫、工具行避让和展开面板锚点。本轮未改原型。

### 2026-12-27 V5 底部导航与常驻播放条（仅 H5，待确认）

- 歌单容器与底栏共用 `--dock-progress`，进入 320ms、返回 300ms、深滚返回 220ms，普通二级页 280ms。普通导航随位移淡出，精简导航整组缩放，控件依实际可用空间显现。同步点击区域及 inert，面板支持短距离快甩收回。详见 [底栏说明](ui-prototype/README.md#首页底栏与换肤)。
- Edge 模拟默认 360px、春节 320px 两种布局共 112 个采样点，未出现透明导航命中或图标裁切，唱片与锚点对齐。另测深滚、快速反向、精简面板、收藏、试听记录、深色、纯黑及潮汐测试皮肤的减少动效。未修改 Compose、正式皮肤或换肤协议。

### 2026-12-27 底栏转场复审（仅审查）

- Edge 在 320px 春节预览中采样歌单返回动画。55ms 时普通导航完全透明但三个 Tab 中心均可命中，精简导航文字与图标完全透明但前两项可命中。90ms 时精简导航右侧项局部裁切。建议先同步可见性和交互状态，再调整导航与播控的显隐时序。本轮未改原型。

### 2026-12-27 独立播放胶囊与底部导航（仅 H5，待确认）

- 普通模式采用 54px 胶囊和无底板三项导航，进详情时导航随胶囊下移淡出。精简模式保留横向双胶囊，导航收窄时右侧播放条同步向左展开。两种模式使用同一播放行，覆盖下条记录中的旧高度和材质约定。
- 可选的 `materials.miniPlayer` 也用于应用内播放条与精简面板，`components.miniPlayer` 新增主次前景色。默认使用底栏玻璃配色，春节预览采用酒红渐变与金色进度。详见 [底栏说明](ui-prototype/README.md#首页底栏与换肤)。未改 Compose 和正式皮肤包。
- Edge 核对默认、春节两种布局及详情转场，另测深色、纯黑、潮汐测试主题、快速返回、收藏、试听记录、全屏往返和减少动效。

### 2026-12-27 全局常驻迷你播放器（仅 H5，待确认）

- 首页、歌单详情、收藏和试听记录共用播放行与底栏配色，路由通过 `syncPlayerDock` 提供可见性和精简偏好。普通模式纵向收起 Tab，精简模式从右向左展开，统一落到 52px。进入 320ms、返回 260ms。原有 `materials.miniPlayer` 仅保留桌面歌词浮层用途。详见 [底栏说明](ui-prototype/README.md#首页底栏与换肤)。
- Edge 验证默认和春节两模式进出歌单，逐帧采样唱片与锚点对齐。默认深色、春节纯黑和无插图潮汐测试主题验证快速返回、收藏、试听记录、全屏往返、精简面板和减少动效。设置等仍按原规则隐藏播放条。未同步 Compose 或修改共用皮肤资源。

### 2026-12-27 首页固定底栏与独立控制面板（仅 H5，待确认）

- 普通模式固定双行，精简模式保留 56px 底栏，21px 图标与 13px 文字。点唱片原位展开和收起上方控制面板，支持反向动效、下拉回弹、收藏、上下曲、队列和拖动进度。新增三个可选底栏颜色，见 [换肤说明](ui-prototype/README.md#首页底栏与换肤)。未同步 Compose 或改 Android 共用包。
- Edge 触控模拟下 320、360、412px 原位连续点按均保持当前页，唱片与播放键位置不变。短拉、长拉、进度拖动、外部点按、滚动、队列、切歌与全屏往返通过。默认、新春、潮汐测试主题已检查。减少动态效果时面板动画数为 0，触底收放无位移。Gradle 红线、单测及 Debug 构建通过。后续待确认后再同步。

### 2026-12-27 底栏交互复审（未改原型）

- Edge 触控模拟复测 320、360、412px。精简模式点唱片展开约 100ms 后原位再点，三种宽度均误切「我的」。360px 下播放键横移 135px，唱片横移 234px。切下一首、全屏返回保持展开，触底收放保持列表底部。建议冻结精简导航与右侧唱片、播放键的位置，上方展开曲名、下一首及队列，原位再点唱片收起。未实施。

### 2026-12-27 首页底栏 A / C（仅 H5，待确认）

- 普通导航为单层磨砂底板与细分隔线，常态 103px。精简导航横排 56px，点唱片展开为 100px，点曲名进入全屏，箭头收回。二级页保留独立迷你条。新增 6 个可选配色角色，见 [底栏说明](ui-prototype/README.md#首页底栏与换肤)。未改 Compose 或共用皮肤资源。
- Edge 实测默认、新春、潮汐测试配色，覆盖播放、切歌、队列、展开收起、全屏往返、隐藏迷你条、换肤及深色和纯黑。切换后字号分别为 11px 和 15px，唱片水平锚点偏移 0px。Gradle 红线、单测、Debug 构建通过。待用户确认。

### 2026-12-27 通用设计 V4（仅 H5，待确认）

- 并行升级首页、播放布局和换肤协议，默认采用浅色表面与封面柔焦，春节按页面分配烟花、山峦日出、折枝梅。普通底栏 109px、滚动收至 99px、精简 95px。榜单名次和音柱分开。详情、搜索、收藏与设置保持内容优先。
- [模板协议](ui-prototype/README.md) 增加推荐位、榜单插图与装饰入场预设，限制为白名单。新增图只在 H5 预览目录，未改 Android 共用皮肤、Compose 或安装设备。潮汐用于测试，未加入用户列表。
- Edge 实测默认与新春各 7 个尺寸，歌词距快捷工具栏至少 15px。320px 下检查 21 入口及触底换肤。验证三套主题、纯网格往返 27 个封面锚点、榜单播放、缺失图回退、减少动态效果。Gradle 红线、单测、Debug 构建通过。下一步待用户确认再决定是否同步。

### 2026-12-27 通用模板复审（未改页面）

- Edge 实测两套主题各七种视口。高度 640px 时全屏第二行歌词底部侵入快捷工具栏 28–29px，667px 时仍差 1–2px。优先按可用高度缩放唱片、预留控件空间。320×640 下发现首排歌单标题、我的最近播放曲目均在首屏外。下一轮建议压缩短屏海报、保留榜单播放中曲目的名次、降低二级页装饰密度。仅记录评审，未同步 Compose。

### 2026-12-27 通用主题模板与新春第三版（仅 H5，待确认）

- 默认和新春共用发现歌单海报、榜单唱片摘要、我的收藏与历史入口、底部播放导航、全屏播放和二级页模板。新增可选 `components.scene` 和 `assets.featureDecor`，新春叠加透明烟花山纹。未同步 Compose 或修改 Android 共用包。接入方式见 [原型说明](ui-prototype/README.md)。
- Edge 用相同演示数据比较默认、新春和深色潮汐八页，潮汐仅作测试。320px 下检查 21 个入口及发现页换肤触底，实点歌单、列数、播放与歌词、设置和换肤往返。协议测试 7 项及 Gradle 红线、单测、Debug 构建通过。确认后再决定正式包和原生端同步。

### 2026-12-27 新春主题第二版 H5 预览（待确认）

- 多人协作优化双浮栏、榜单层级、我的快捷入口、缺图与空状态、收藏筛选、设置分组、队列、黑胶光晕、歌词和深色层次。发现页换肤触底保持。新增六张 WebP 和预览差异清单，仅由 H5 校验后加载。未改 Android 共用的内置包和 Compose，详见 [预览说明](ui-prototype/README.md)。
- Edge 320px 走查 21 入口，复核 360/412px、精简导航、浅/深/纯黑、快速切换和缺图降级。发现、收藏、设置、全屏播放切回默认与基准截图逐像素一致，已排除导入、歌单和已有演示封面的占位替换。皮肤测试 6 项、Vite、原型同步、Gradle 红线、单测与 Debug 构建通过，APK 未包含预览图。确认后再评估 Android 同步。

- 新春版视觉评审（仅建议，未实施）。360px 对照节日演示图、普通模拟封面与深色页面，建议优先评估双浮栏遮挡、收藏筛选层级和缺图占位风格。保留真实封面和现有换肤边界。

- H5 切入「我的」时复用发现与排行榜的内容上移动画，数据刷新不重播。Edge 实测默认和新春版三个首页均为 220ms 上移 6px，标题与底栏无位移。原型与 Gradle 门禁通过，未同步 Android。

- H5 新春红底页头与迷你播放条的透明按钮沿用全屏播放页 7% 白色悬停，按下为 13%。玻璃按钮只改变自身底色。Edge 实测悬停、按下、移出复原及默认主题，皮肤测试、Vite、原型同步与 Gradle 门禁通过。未改 Android。

- H5 删除皮肤对底部 Tab 字号的覆盖，普通导航沿用 11px、精简导航沿用 15px。Edge 往返切换默认与新春版，三个标签的字号、行高、字重与字体均保持一致。未改 Android。

- H5 排行榜「全部」文字改为独立元素，纯图标模式消除隐藏文字产生的间距。Edge 默认与新春版在 320、360、412 像素宽度下横纵偏差均为 0，榜单抽屉正常打开。原型与 Gradle 门禁通过，未改 Android。

### H5 首页固定标题与悬浮导航（待确认）

- 三个首页共用吸顶页头，移除整页上浮和发现滚动收起。底栏共用一层玻璃胶囊，取消图标底色，保留精简模式。新春排行榜与我的复用灯笼，首页、搜索及常规二级页统一内容区上圆角。修复搜索返回后来源列表末尾回跳。仅改原型，未同步 Android。
- Edge 320、360、412 像素实测切换、滚动及搜索返回，标题纵坐标一致。皮肤测试、Vite 构建、原型同步检查、Gradle 红线、单测与 Debug 构建通过。

### 2026-12-27 本地 dev 新春换肤与 PLW110 验收

- 以远端 main `7afc30a` 建立 dev，沿用工作区已有 H5 与其他未提交改动，未提交或推送。三角色复核 H5 的 21 个独立入口，调整非当前歌词译文透明度。Android 复用 H5 皮肤目录，接入设置、显示偏好、主页面、子页、迷你条及播放页。入口为「我的 → 设置 → 主题皮肤」。
- 皮肤协议 4 项、Vite 构建、原型同步脚本、红线、Debug 单测、模型 JVM 测试和 Debug 构建通过。APK 内 10 个文件逐字节一致。PLW110（360dp）覆盖安装 `com.xmusic.app.debug` 成功，更新时间 04:37:10，正式版未覆盖。检查切换、重启保留、深色和纯黑、切回默认恢复。已恢复原外观和播放位置。
- 对照 H5 修正发现金羊尺寸、底栏选中态、设置标题和描边、唱片光晕、系统栏明暗、歌词渐隐。真机走查发现、榜单、搜索、我的、详情、收藏、历史、设置、显示、皮肤、音源、音效、后台保护、本地备份、WebDAV、协议正文、队列、封面和歌词。未清数据重走首启，未触发实际播放验证落针。H5 专用组件画廊无 Android 入口。当前仅支持内置新春版，未接远程换肤。

### 2026-12-27 H5 新春版全页扩展（待视觉确认）

- 沿用发现与全屏播放基准。排行榜、搜索、我的及各级覆盖页复用页头材质，内容与弹窗样式集中在 `docs/ui-prototype/src/styles/skin-surfaces.css`。保留详情沉浸封面，修复显示设置换肤丢失滚动位置。仅改 H5 和文档，未同步 Compose。
- 由设计、视觉审查、对抗验收三个角色协作。Edge 走查 21 个入口，抽查 320、360、412 宽度及浅色、深色、纯黑、偏好恢复、缺图与坏包回退。皮肤协议 4 项测试、Vite 构建、原型同步检查、Gradle 红线检查、单测与 Debug 构建通过。预览 `/?demoArt=1&page=skins` 后选择「新春版」。

### 2026-12-27 歌单详情 Container Transform 1:1 同步至 Android Compose

- **彻底替代旧单封面跨层飞行，与 H5 方案 2 完全对齐**：
  - **源坐标捕获**（[SongListScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListScreen.kt)、[SearchScreen.kt](../feature/search/src/commonMain/kotlin/com/xmusic/feature/search/SearchScreen.kt)）：使用普通可变引用 Holder 配合 `onGloballyPositioned` 零重组捕获发现页卡片/封面及搜索结果封面的 `boundsInRoot()`。
  - **根容器双向 Container Transform**（[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt)）：移除 `SharedTransitionLayout` 歌单封面共享元素，新增 `DetailContainerAnchor` 与 `DetailContainerClipShape`，通过 `graphicsLayer` 同步驱动 `scale`、`translation`、`clipPath` 与圆角插值（进场 `320ms` 撑开，退场 `250ms` 精确收拢回原正方形封面并在 `130ms~250ms` 平滑淡出；滚动 `>120dp` 或无锚点入口走 `180ms` 轻缩放淡出）。
  - **详情页适配与退场清场**（[SongListDetailScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListDetailScreen.kt)）：进场 `.detail-body` 与底板第 `0ms` 即处于最终层级就位（消除钻底与黑白闪烁）；退场 `isClosing` 态前 `85~90ms` 将顶栏（含滑动背景）、吸顶播放全部栏、暗幕、Hero 文案与白底面板快速淡出，同时取消封面外框裁切以无抖动释放完整 `1:1` 正方形封面归位，消除底部圆角白条残留。
  - **对抗式审查闭环（0 P0 / 2 P1 / 4 P2 全部修复）**：退场缩拢期间在宿主根层全屏拦截触摸防止误点新卡片触发半路闪现；吸顶播放全部栏同步退场淡出、顶栏滚动底色平滑渐隐；H5 降级退场显式居中缩放并在 `reduceMotion` 分支统一清理 `container-closing`；消除 `App.kt` 冗余非空判断告警并更新过时注释。

### 2026-12-27 H5 歌单详情切换为 Container Transform 卡片容器展开（待确认后同步 Compose）

- **H5 原型（[songlist-detail.css](ui-prototype/src/pages/songlist-detail/songlist-detail.css)、[songlist-detail.js](ui-prototype/src/pages/songlist-detail/songlist-detail.js)）已改为方案 2（卡片容器整体展开）**：
  - 移除单封面跨层飞行（`runSharedRectFlip`）与 `#overlay-detail::before` 伪元素，改为 `runDetailContainerTransform` 直接对 `#overlay-detail` 执行 `transform` + `clip-path` 双向 Container Transform（进场 `320ms` 从发现页/搜索页卡片撑开至全屏；退场 `250ms` 配合 `container-closing` 在前 `85~90ms` 释放 `.detail-hero` 完整 `1:1` 封面并将容器背景与 `.detail-body` 整体淡出，从 `130ms` 起 `120ms` 平滑交叉溶解并精准收拢回正方形源封面 `toCover`，消除底部圆角白条残留；滚动超过 `120px` 后退场走 `180ms` 轻缩放淡出）。
  - `.detail-body` 与 `.detail-hero-backdrop` 从第 0ms 即处于最终层级就位，彻底消除“图片从上层钻入下层”的 Z 轴反转和黑白闪烁；暗幕（`60ms ~ 260ms`）与 Hero 文案/顶栏（`110ms ~ 350ms`）随容器撑开轻柔浮现。
- 本轮仅调整 H5 原型并验证构建通过，暂未改动 Compose 端，待预览确认后再同步。

### 2026-12-27 H5 歌单详情转场按方案 A 调整（待确认后同步 Compose）

- **H5 原型（[songlist-detail.css](ui-prototype/src/pages/songlist-detail/songlist-detail.css)）已按方案 A 调整**：
  - `#overlay-detail::before` 恢复为 `var(--color-bg)`，`.detail-hero-backdrop` 延后至 `220ms` 后静默就位，彻底消除浅色模式下「白 → 黑 → 白」闪烁；
  - `.detail-hero-scrim` 柔和淡入（`100ms ~ 320ms`）贴合飞行封面；`.detail-body` 进场取消垂直位移，仅原位轻柔贴合（`180ms ~ 320ms`），滚动上滑覆盖固定封面的视差与圆角归零吸顶保持不变。
- 本轮仅调整 H5 原型并验证构建通过，暂未改动 Compose 端，待预览确认后再同步。

### 2026-12-26 H5 新春版光轮、唱臂与按钮补光

- 按整页参考图补齐唱片外环两处暖光、收藏渐变及播放与暂停双圈光晕。复用金色唱臂素材，调整纵横比、金属明暗和停放角度。仅改 H5，未同步 Android。
- Edge 检查播放、暂停、收藏与取消收藏、窄屏和往返换肤。保留现有布局、热区及动效。

### 2026-12-26 H5 新春版黑胶唱片区域精修

- 按用户局部参考图更新春节包的透明装饰图和封面缩放系数（0.62，封面约占盘径 42%）。装饰跟随光环定位，左上灯笼避开右侧唱臂。降低黑胶反光，增加香槟金边和暖光，保留氛围开关并将背景音波柔化。
- 金色唱臂加长约 8%，配合转轴和角度校正，播放落在音轨、暂停退出金圈。Edge 已核对 412、360、320 像素宽度和默认皮肤往返。仅 H5，待用户体验确认，未同步 Android。

### 2026-12-26 重构歌单详情进场转场层级与时序（H5 + Compose 同步）

- **底层纯黑无缝延伸**：
  - H5 原型（[songlist-detail.css](ui-prototype/src/pages/songlist-detail/songlist-detail.css)）在 `#overlay-detail::before` 新增纯黑 `#0A0C10` 底层（`z-index: 0`，位于飞行封面 `z-index: 1` 之下），`.detail-hero-scrim` 改用 `inset: 0; height: 100%;` 铺满 Hero 高度并在 `96%` 汇入 `#0A0C10`；
  - Compose 端（[SongListDetailScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListDetailScreen.kt)、[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt)）将外层 `Surface` 底色改为 `DETAIL_HERO_DARK_BASE`（`#0A0C10`），移除外层 `navigationBarsPadding()` 并将 `WindowInsets.navigationBars` 底部高度合并进 `sheet_bottom_pad`，同时 `DETAIL_HERO_SCRIM_BRUSH` 铺满 `DetailImmersiveHero` 高度并在 `0.96f` 汇入纯黑。
- **遮罩先完全显示 + 列表面板短距离整体托起**：
  - 暗幕改为 `30ms ~ 180ms` 完全淡入完毕，顶栏与 Hero 文案在 `110ms ~ 145ms` 切入；列表实底面板延后至 `195ms` 启动（`65ms` 快速转实底 + `220ms` 从下方 `64dp`/`64px` 整体轻快托起到位），消除遮罩与白底重叠及头部延伸割裂感。

### 2026-12-26 H5 春节播放页唱臂修正

- 转轴随黑胶盘面尺寸外移，金色唱臂播放时落在音轨上，暂停时退至光环外。窄屏同步缩放，默认皮肤保持原有几何和动画。未改 Compose 或皮肤包。
- Edge 已核对 412、360、320 像素宽度下的播放与暂停，以及切回默认再切回春节的表现。

### 2026-12-26 H5 主题皮肤 P1–P6 已实施，等待体验确认

- 从「我的 → 设置 → 主题皮肤」或控制台切换默认与新春版。入口 `/?demoArt=1&page=skins` 含独立示例封面和模拟播放状态，`/?page=skins` 保留原始数据。皮肤协议、目录和更新方法见 [原型说明](ui-prototype/README.md)。本轮仅修改 H5 与交接，未实施 Compose 或远程下载安装。
- `public/skins/spring-2027/` 含清单及 8 张 WebP，发现、迷你条和全屏播放共用原组件。皮肤生效时保留基础主题偏好，切回默认移除覆盖。保留工作区原有歌单详情样式及其他未提交变更。
- Vite 构建、4 项协议测试、原型同步脚本、三项 Gradle 门禁通过。Edge 验证设置往返、刷新、播放连续、滚动、歌词、动画、异常包及资源回退。两轮默认恢复检查中发现页 411 个、播放页 493 个元素的被测样式和几何一致。队列图标边缘偶有栅格像素差异，不作所有截图字节一致承诺。

### 春节皮肤精修方向已确认，H5 试点方案待确认

- 本轮仅提方案。拟在设置「外观与显示」新增与显示设置同级的主题皮肤入口，支持默认与新春一键互切。发现和全屏播放先行，皮肤 JSON 与静态资源独立存放，保留原外观偏好。尚未修改 H5 或 Compose。

- 发现、全屏播放两张新效果图保留当前功能分区与入口，允许视觉比例微调。统一考虑分段选中态、半透明控件、卡片边缘、迷你条、唱片与唱臂材质，封面与歌词仅为示例。此前 34 组对照用于核对布局，新图未经实现或成本验证。本轮未改原型和应用代码。

### 2026-12-26 春节换肤视觉评审（未实施）

- 按当前 Vite 原型浅色模式导出 34 组默认版与春节版静态对照，成果在会话附件。保留三项底栏、搜索入口、沉浸式歌单详情及原有显示设置。建议发现独用金羊，其余页复用灯笼或纯色，迷你条与全屏共享播放控件配色。
- 412 × 915 视口下对比 16,430 条元素记录，未见布局差异。仅供评审，未修改原型或应用代码，未做真机交互测试。后续如获授权再按 HTML 先行流程实施。

### 2026-12-26 修复歌词匹配错位问题并预留手动换歌词能力

- **酷狗歌词搜索补全歌手与候选择优**（[KgMetadataProvider.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/kg/KgMetadataProvider.kt)、[KgResponseParser.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/kg/KgResponseParser.kt)）：
  - `KgMetadataProvider.getLyric` 搜索词改为 `"$primaryArtist - ${track.name}"`（无歌手时退回歌名），`timelength` 修正为毫秒 `track.durationMs`。
  - `KgResponseParser.parseLyricCandidateResult` 新增按 `targetTrack` 歌手、歌名、时长接近度与酷狗原始 `score` 的候选择优逻辑（最多检查前 15 条），默认拦截异歌手候选，仅在 `rawScore >= 60` + 歌名一致 + 时长差 `<= 3s` 时允许严格兜底，避免无脑取第 1 条导致同名异歌手错词。
- **跨平台匹配与逐字热升级防错配收紧**（[TrackSourceMatcher.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/TrackSourceMatcher.kt)、[KaraokeLyricUpgradeMatcher.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/KaraokeLyricUpgradeMatcher.kt)）：
  - `TrackSourceMatcher` 对合唱与独唱部分重叠场景：时长差 `> 3s` 降歌手分至 `2`，`strictDurationFilter` 下时长差 `> 6s` 直接拦截（防止如《月亮照山川 - 窝窝/如風》误匹配《月亮照山川 - 窝窝》）；识别 `DJLHN` 等大写 DJ 缩写标签，同属 `REMIX_OR_COVER` 变体且时长差 `> 10s` 时拦截不同混音编曲。
  - `KaraokeLyricUpgradeMatcher.alignKaraokeUpgrade` 消除灰区：当整体偏差 `>= 350ms` 且因残差过大未能触发刚性平移时直接拒绝替换，保留原平台歌词。
- **换源后歌词源自动联动**（[Playback.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/Playback.kt)、[PlaybackSessionState.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/PlaybackSessionState.kt)、[DefaultAudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt)、[LyricController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/LyricController.kt)、[PlayerViewModel.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerViewModel.kt)）：
  - `PlaybackState` 新增 `activeSourceTrack: Track? = null`，在自动换源、手动换源、预加载切歌、回滚及系统恢复路径中全程保留目标平台未经覆写的真实曲目元数据；`LyricController.attach` 与 `PlayerViewModel` 改为监听 `playback.activeSourceTrack ?: playback.currentTrack`，彻底消除换源后音词割裂。
- **预留手动换歌词能力（纯逻辑/仓储/控制器，未改动 UI）**（[Lyric.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/Lyric.kt)、[MusicSourceRepository.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/MusicSourceRepository.kt)、[DefaultMusicSourceRepository.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/DefaultMusicSourceRepository.kt)、[PlayerUiState.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerUiState.kt)）：
  - 新增 `LyricSearchCandidate`、`searchLyricCandidates`（支持按曲目或自定义关键词跨平台与同平台多版本搜词）与 `getLyricDirect`（直拉原始歌词不触发热升级）；`LyricController` 新增 `manualLyricSource`、`applyManualLyric`、`clearManualLyric`（前后台切换保活、切歌自动清空）；`PlayerViewModel` 预留 `searchLyricCandidates`、`selectManualLyricCandidate`（带异步切歌防串台校验）与 `resetManualLyric`。
- **对抗式审查与门禁验证**：扩展 [SourceSafetyRegressionTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/SourceSafetyRegressionTest.kt)、[TrackSourceMatcherTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/TrackSourceMatcherTest.kt)、[KaraokeLyricUpgradeTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/KaraokeLyricUpgradeTest.kt)、[DefaultMusicSourceRepositoryTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/DefaultMusicSourceRepositoryTest.kt)、[LyricControllerAndKaraokeTest.kt](../core/player/src/commonTest/kotlin/com/xmusic/core/player/LyricControllerAndKaraokeTest.kt) 与 [AutoSwitchSourcePlaybackTest.kt](../core/player/src/commonTest/kotlin/com/xmusic/core/player/AutoSwitchSourcePlaybackTest.kt)；运行 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（395 tasks，8 类架构红线全绿）；当前修改尚未提交。

### 2026-12-26 新增 LX 未支持宿主 API 调用检测与 24 小时限频 Sentry 上报

- **跨平台诊断契约**（[CrashReporter.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/CrashReporter.kt)）：在 `CrashReporter` 接口新增带默认空实现的 `recordRateLimitedEvent(...)` 并在 `CompositeCrashReporter` 中分发。
- **脚本沙箱探测桩**（[LxScriptEngine.kt](../core/script/src/commonMain/kotlin/com/xmusic/core/script/LxScriptEngine.kt)、[LxBootstrapScript.kt](../core/script/src/commonMain/kotlin/com/xmusic/core/script/LxBootstrapScript.kt)、[QuickJsLxScriptEngine.kt](../core/script/src/commonMain/kotlin/com/xmusic/core/script/QuickJsLxScriptEngine.kt)）：
  - 在 `globalThis.lx.utils.crypto` 补充 `aesEncrypt`/`rsaEncrypt`、在 `globalThis.lx.utils.zlib` 补充 `inflate`/`deflate` 探测桩，并在 `lx.request`（`options.formData != null`）与 `lx.send(EVENT_NAMES.updateAlert, ...)` 处接入探测。
  - 仅在实际调用时触发本地 `logger.w` 日志与脱敏回调 `onUnsupportedApiUsed`（不采集密钥、明文、URL 或更新文案），仅解构不误报。
- **24 小时持久化限频与 Sentry 聚合上报**（[SentryCrashReporter.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/diagnostics/SentryCrashReporter.kt)、[AppModule.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/di/AppModule.kt)）：
  - 新增 `SentryRateLimitedEventGuard`（基于 `SharedPreferences` 持久化时间戳），同一未支持 API 每 24 小时最多向 Sentry 上报 1 条 `WARNING` 消息（按 `["lx_unsupported_api", api]` 聚合），同时始终记入本地诊断与 Sentry Breadcrumb，严守隐私协议同意与开关门禁。
- **单测与文档**：扩展 [LxSandboxCompatTest.kt](../core/script/src/commonTest/kotlin/com/xmusic/core/script/LxSandboxCompatTest.kt)、[SentryNonFatalQuotaGuardTest.kt](../composeApp/src/androidUnitTest/kotlin/com/xmusic/app/diagnostics/SentryNonFatalQuotaGuardTest.kt) 并更新 [LX_SPEC_COMPAT.md](LX_SPEC_COMPAT.md)。

### 2026-12-26 修复歌单详情打开时转场硬切、Hero 高度跳动与骨架屏闪现，并收紧默认简介为 3 行

- **H5 原型同步**（[songlist-detail.css](ui-prototype/src/pages/songlist-detail/songlist-detail.css)）：
  - 将 `.detail-desc.clamped` 的 `-webkit-line-clamp` 从 `4` 收紧为 `3`。
- **Compose 歌单详情 7 层同构 Z-Order 与原生一体化内容面板重构**（[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt)、[SongListDetailScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListDetailScreen.kt)）：
  - **7 层同构 Z-Order 与迷你播放器层级隔离**：彻底删除 `DetailImmersiveHero` 底部的 `16.dp` 过渡帽盖补丁；在 `App.kt` 中将 `SharedTransitionLayout` 下沉至 `PlayerTransitionHost` 的 `home` 内部并保持 `MiniPlayerBar` 位于其外部上层，保证转场期间 `MiniPlayerBar` 与 `PlayerArtwork` 完整不被遮挡；将 Layer 2 `LazyColumn`（Z4）直接以 `overlayLayerModifier(2.5f)` 纳入转场 Overlay（顶部 `hero_spacer` 全透明，`heroH - 16dp` 以下使用 `fillParentMaxHeight()` 实底圆角面板兜底，延后至 `delay 175ms / 160ms` 淡入上滑避免与飞行封面叠加），同步将暗幕（Z2）设为 `1f`、文案（Z3）设为 `2f`、顶栏（Z5）设为 `3f`。
  - **起始封面圆角平滑收敛**：`App.kt` 在发现页入口按网格列数计算卡片圆角并通过 `initialCoverCorner` 传入 `SongListDetailScreen`；`DetailImmersiveHero` 通过 `remember(heroKey)` 管理的 `Animatable` 在 `230ms` 内将其平滑收敛至 `0.dp`，消除起飞即变直角的生硬感。
  - **简介默认 3 行与展开按钮零下挤**：简介默认折叠行数收紧为 `3` 行，`heroBaseHeight` 调整至 `306.dp` 并在固定 `18.dp` 底部留白与紧凑 `DetailDescToggleVisual` 配合下容纳 3 行简介与展开按钮，彻底消除详情返回挂载展开按钮时白色面板被下挤闪动；`LazyColumn` 顶部 `hero_spacer` 改用 `Modifier.layout` 同步高度并扩大点击热区至 `96×64dp`。
  - **统一纯渐现与骨架屏门控**：暗幕提前至 `delayMillis = 60` 淡入；`DetailPlayAllBar` 改为 `200ms` 纯渐现（移除位移动画）与曲目列表同步；为骨架屏增加 `120L` 延迟门控，避免网络极快时骨架屏一闪而过。
- **验证与状态**：`npm --prefix docs/ui-prototype run build`（59 modules，508ms）与 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug`（395 tasks，8 类代码红线全绿）全部通过；已覆盖安装最新 Debug APK 至真机 `3B65BF01YNJ00000` 并完成 20fps 联网逐帧实测（问题 1/3/4 实测通过，问题 2 因测试机未导入音源脚本未起播待实机带播放条复核），当前修改尚未提交。

### 2026-12-26 准备 v1.3.3 发布

- 将「我的收藏」全部视图删除/撤销、批量移除、清理重复歌曲与封面单字平台角标改动原子提交至 `main`（`4479bb5`），并按发版归档规范将 v1.3.2 交接记录无损归档至 [docs/handoff-archive/v1.3.md](handoff-archive/v1.3.md)。
- 从 v1.3.2 起汇总 6 个提交，更新无标签构建回退版本为 `1.3.3`，补齐[用户更新说明](releases/v1.3.3.md)和[技术日志](releases/v1.3.3-tech.md)。
- 指定 `XMUSIC_RELEASE_VERSION_NAME=1.3.3` 运行三项核心门禁全部通过（395 个任务，8 类代码红线全绿），Debug 包元数据为 `1.3.3` / `10303999`（24,595,400 字节）；复验各平台在线接口契约测试 60 通过 / 0 失败 / 2 跳过（共 62 项）。
- 本次仅准备本地提交和附注标签 `v1.3.3`。推送 `main` 与 `v1.3.3` 标签会触发 GitHub Actions 签名发布。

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

## 5. 历史交接归档索引

> 新会话接手**无需读取**以下归档；仅在排查历史版本问题、回溯真机验收数据或审查结论时按需查阅。

| 版本系列 | 覆盖范围 | 日期区间 | 归档文件 |
| :--- | :--- | :--- | :--- |
| **v1.3** | v1.3.0 – v1.3.2 | 2026-12-23 – 2026-12-25 | [`docs/handoff-archive/v1.3.md`](handoff-archive/v1.3.md) |
| **v1.2** | v1.2.0 | 2026-12-22 – 2026-12-23 | [`docs/handoff-archive/v1.2.md`](handoff-archive/v1.2.md) |
| **v1.1** | v1.1.0 – v1.1.5 | 2026-12-16 – 2026-12-22 | [`docs/handoff-archive/v1.1.md`](handoff-archive/v1.1.md) |
| **v1.0** | v1.0.0 – v1.0.3 | 2026-12-14 – 2026-12-16 | [`docs/handoff-archive/v1.0.md`](handoff-archive/v1.0.md) |
| **v0.x** | v0.1.0-alpha – v1.0.0 发布前 | 2026-12-11 – 2026-12-14 | [`docs/handoff-archive/v0.x.md`](handoff-archive/v0.x.md) |

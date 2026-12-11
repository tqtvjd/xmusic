# AI / 开发者接力指南（HANDOFF）

> 任何 AI 助手（Claude、Gemini、Copilot、Cursor、Codex 等）或新开发者接手本项目时，**先读本文件**，再按顺序阅读下列文档。每次结束工作前，**必须更新第 4 节「最近一次交接」**。

## 1. 阅读顺序
1. [`AGENTS.md`](../AGENTS.md) — 最高工程约束（全中文、模块依赖、红线、门禁）
2. [`.agents/rules/`](../.agents/rules/) — 细则：工作流与 Git、KMP 架构、安全合规、UI 原型先行
3. [`docs/STATUS.md`](STATUS.md) — 当前里程碑与踩坑备忘
4. [`docs/ROADMAP.md`](ROADMAP.md) — 产品目标、现状、优先级与发布条件。实施前查阅[任务与验收契约](IMPLEMENTATION_PLAN.md)
5. [`docs/DECISIONS.md`](DECISIONS.md) — 架构决策记录（不要推翻已定决策，变更须追加 ADR）
6. [`docs/COMPLIANCE.md`](COMPLIANCE.md) — 合规边界
7. 按需：[`docs/UI_DESIGN_SPEC.md`](UI_DESIGN_SPEC.md)、[`docs/ui-prototype/index.html`](ui-prototype/index.html)、[`docs/LX_SPEC_COMPAT.md`](LX_SPEC_COMPAT.md)、[`docs/LOCAL_VERIFY.md`](LOCAL_VERIFY.md)、[TRAE 宝接力说明](EXTERNAL_AI_HANDOFF.md)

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

## 4. 最近一次交接
- **日期**：2026-12-11
- **P2-02 睡眠定时内核**：`core:player` 新增 `SleepTimer`，`SleepTimerPreset` 提供 15 / 30 / 60 分钟与「播完当前曲目」四种预设，`SleepTimerState` 暴露当前预设与预计剩余毫秒。计时基于 `TimeSource.Monotonic`，到期统一走 `AudioPlayerController.pause()`；暂停播放不会中断倒计时；「播完当前曲目」通过 `controller.state` 判定自然结束（`PlaybackStatus.ENDED`、曲目切换或进度回跳），用户手动切歌则跟随新曲目继续等待。重复设置覆盖旧定时，`cancel()` / `reset()` 分别取消与从当前时刻重排。`SleepTimerTest` 新增 9 条回归（三档到期只暂停一次、取消后不到期、暂停中继续计时、重置重算、重复设置覆盖、手动切歌跟随、ENDED 立即暂停、单曲循环重播视为自然结束）。**本轮仅内核，未接入 Koin 与播放页 UI**，入口与剩余时间展示待按 P2-02 契约先在 `docs/ui-prototype/` 确认。
- **P1-05B 发现页首屏缓存生命周期**：新增 `DiscoverCachePolicy`（歌单广场 30 分钟、排行榜 60 分钟新鲜期；每类最多 32 个查询键与 8 MiB 序列化数据）与 `DiscoverCacheIndex`（最近使用顺序 + 淘汰键），并给出统一的缓存键规则。`SongListCacheStorage` / `LeaderboardCacheStorage` 改为带写入时刻的 `loadEntry` / `saveEntry`，旧 `load` / `save` 保留默认实现兜底；`AndroidSongListCacheStorage` / `AndroidLeaderboardCacheStorage` 改为条目 + 索引文件实现，坏记录读取时丢弃。`SongListViewModel` / `LeaderboardViewModel` 按可注入时钟判定新鲜期：新鲜命中零网络请求，`refresh()` 强制回源，同一查询条件已有在途请求时不重复刷新，刷新失败只保留本次条件的旧数据。新增 `DiscoverCacheLifecycleTest` 9 条回归。
- **P2-01 搜索历史持久化与去重**：`feature:search` 新增 `SearchHistoryEntry`、`SearchHistoryStorage`（含 `NoOpSearchHistoryStorage`）与 `SearchHistoryStore`：关键词去首尾空格、按「关键词 + 平台」去重置顶、上限 20 条、一键清空，读取失败或数据损坏回退空列表。`SearchViewModel` 仅在真正提交搜索时 `record`，取消输入不写历史。Android 侧新增 `AndroidSearchHistoryStorage`，以 `[平台标识, 关键词]` 数组的 JSON 存入独立 SharedPreferences。`commonAppModule` 注册 `SearchHistoryStore` 并注入 `SearchViewModel`，`androidAppModule` 绑定 `SearchHistoryStorage`——这是让 Android 持久化 binding 生效的必要改动，不可删。新增 `SearchHistoryStoreTest` 7 条回归，`SearchViewModelTest` 补 2 条提交时机用例。**历史列表展示、点选回填与清除入口的 UI 尚未接入**，按 P2-01 契约先出原型。
- **首启音源引导（已提交）**：确认此前 Compose 只有播放时阻塞式 `PlaybackSourceGuideDialog`，歌单首页无引导卡，音源页空态无行动点。现改为：`SongListScreen` 在歌单首页内嵌可关闭 `SourceGuideCard`，仅当 `sourcesRestored && scripts.isEmpty() && !sourceGuideDismissed` 时显示，关闭状态本次会话内有效；「去导入音源」直接打开自定义音源页并递增 `importHighlightToken`，`SourceScreen` 收到后滚到顶部并将三个导入入口高亮 1.8 秒；音源页空态改用带「去导入音源」按钮的 `XMusicEmptyState`，点击同样触发导入入口高亮。删除阻塞式弹窗及播放拦截，无音源播放时错误条显示「请先在「设置 - 自定义音源」中导入音源。」，已导入但初始化失败仍沿用既有错误条文案。`docs/ui-prototype/index.html` 同步为首页内嵌卡片与空态行动按钮。提交 `423c81c`（原型 + 音源页）、`4538d4d`（首页卡片，因原型在前置提交而带 `[skip-proto]`）、`d234827`（移除弹窗 + 错误文案 + 回归）。`testDebugUnitTest` 与 `:composeApp:assembleDebug` 通过；本轮未做真机视觉验收。
- **音源诊断引擎侧能力（`core:script`）**：新增 `LxScriptDiagnostics` 只读快照（运行代次、初始化耗时、最近解析耗时、已注册能力列表、失败阶段 `INITIALIZATION` / `REQUEST` 与首行原因）与 `LxScriptFailureKind`（超时 / 脚本异常）。`QuickJsLxScriptEngine` 在初始化成功、超时、异常与解析各分支统一写入诊断，写入前校验代次，避免迟到的结果污染新实例；`healthCheck` 在独立沙箱中完成初始化并按需解析样例歌曲，返回分步耗时与能力列表，不切换、不影响当前播放中的脚本。新增 `LxScriptDiagnosticsTest` 6 条回归（耗时、超时与异常归类、重载后代次隔离、健康检查成功与失败均不串扰）。提交 `be12380`。`feature:source` 现有 `SourceViewModel` 诊断界面仍走自己的 `SourceConnectivityProbe`，尚未接入该接口，接入工作归 P1-07。
- **系统音频与权限实机复验**：PLW110（Android 16）15:40–16:20 一轮复验已写入[实机验证记录](P1_ANDROID_AUDIO_VERIFY.md)，提交 `6835bc1`。媒体键分发通路、音频焦点短暂 / 持续 / 允许闪避三类抢占、通知权限允许与拒绝、前台服务后台 65 秒与灭屏 60 秒保活均通过；通知权限拒绝后未再复现 idle 停服。耳机实物线控与蓝牙断开因无配件记阻塞，未用模拟结果代替；最近任务划掉为 ColorOS `o-stop(40)` 强制停止，应用侧无法拦截。测试包 `com.xmusic.focusprobe` 已卸载，设备已恢复。
- **发布标签重置与 Release 免责声明**：因首发三个包缺少免责声明，GitHub Release 已由维护者先行删除，本轮再删除本地与远端标签 `v0.1.0-alpha01/02/03`（`git push origin --delete` + `git tag -d`），当前仓库无任何标签，本地 `git describe` 兜底为 `versionName = 0.0.0-dev`、`versionCode = 1`。约定等代码稳定后在发布提交上重新打 `v0.1.0-alpha01` 再推标签；届时发布工作流的 `run_number` 已为 4，`versionCode` 会从 4 继续递增，不回退到 1，以保证已安装旧包的设备能覆盖升级。`.github/workflows/release.yml` 的发布步骤改为先 heredoc 写入免责声明与分隔线，再用 `gh api repos/$GITHUB_REPOSITORY/releases/generate-notes` 追加自动生成的变更说明，最后以 `--notes-file` 创建 Release（带后缀标签仍为预发布）。已在 Git Bash 本地验证 heredoc 生成内容与空行分隔，未在 CI 实际发版验证。工作流改动已随 `a25d6ab` 提交。
- **后台切歌前台服务崩溃修复（预置队列）**：`AudioPlayerEngine` 新增 `appendToPlaylist`、`appendCachedToPlaylist`、`playNextInPlaylist` 和 `setOnMediaItemChangedListener`。`Media3AudioPlayerEngine` 在解析成功或命中完整缓存后把下一首追加进播放器队列，`onMediaItemTransition` 上报切歌并回收已播放项；`XMusicPlaybackService` 的 `ForwardingPlayer` 在存在预置项时走播放器内部切换，不再重建媒体项。控制器据此同步队列索引、进度与后续预加载，自动切歌不再经过 IDLE，`stopForeground` / `startForegroundService` 的空档随之消失。新增「预置后自动切歌不重建媒体项」「切下一首优先复用预置项」两条回归，全量 `testDebugUnitTest` 与 `:composeApp:assembleDebug` 通过。PLW110（Android 16）灭屏复验：缓存命中路径 85 秒、网络解析路径 75 秒连续切歌均无崩溃、无 `ForegroundServiceStartNotAllowedException`、无 idle 停服，后台媒体卡片连点下一首正常。通知权限被拒时服务无法转前台仍属系统限制，待与降级策略一并评估。
- **P1-03 七项实机验收（PLW110 / Android 16）**：使用本地合成音频与本地验证脚本复跑，结果写入[实机验证记录](P1_ANDROID_AUDIO_VERIFY.md)。用例 1（音源引导跳转）与用例 7 允许通知路径通过；用例 2 错误条基本通过，重试晃动未逐帧确认；用例 4/5/6 当轮因缺实物配件与第二方播放器未能触发音频焦点而记录未执行，已在后续轮次补做并改写结论（见上一条复验）。用例 3 失败并定位到新缺陷：灭屏连续切歌时应用在 `STATE_ENDED` 后 `setMediaItem + prepare` 造成播放器回到 IDLE，Media3 先 `stopForeground`，恢复时在后台 `startForegroundService` 被拒，封面位图异步回调未捕获 `ForegroundServiceStartNotAllowedException` 导致进程致命崩溃（14:47:36，pid 28338）；同源现象在通知权限被拒时表现为 `Failed to start foreground` 后服务被 `Stopping service due to app idle` 停止。修复方向为预置 `addMediaItem` 并用 `onMediaItemTransition` 推进队列以消除 IDLE 空档，或让前台上限贯穿切歌全过程。验证环境已恢复：真实音源 `hei_music聚合源_2` 与服务端脚本还原，`adb reverse` 与本地 HTTP 服务停止，设备端合成音频与截图清理。
- **锁屏与后台播放生命周期修复（阶段一）**：ExoPlayer 启用 `WAKE_MODE_NETWORK`，锁屏休眠时可继续解析下一首。`Media3AudioPlayerEngine` 监听 `MediaController.Listener.onDisconnected` 并指数退避重连，重连后重新注册播放器监听与媒体动作桥接，当前曲目由控制器重新解析续播；待发指令上限 16 条。`onTaskRemoved` 不再因暂停而停止服务，仅在没有媒体项时停止；服务销毁时清理桥接回调。实现 `MediaSession.Callback.onPlaybackResumption`，通过 `PlaybackResumptionProvider` 从播放快照恢复曲目、并按需重新解析直链，提供者在 `XMusicApplication` 注册。播放快照改为仅由播控侧写入，移除 `MainActivity.onStop` 的重复保存。新增重连后重新解析的回归测试，`testDebugUnitTest` 与 `:composeApp:assembleDebug` 通过。真机验证发现 `setWakeMode` 需要 `WAKE_LOCK` 权限，已补入 Manifest；PLW110 实测灭屏播放时 ExoPlayer 持有 `ExoPlayer:WakeLockManager` PARTIAL_WAKE_LOCK，曲目自然结束后自动切到下一首（谢谢一辈子→伞）。强制 `deviceidle force-idle` 会被 ColorOS 以 `am force-stop` 杀掉进程，属 ROM 行为，不作为应用结论；自然 Doze 与长时间锁屏后的控制按钮仍待验。
- **TRAE 宝接力**：TRAE 宝自动选择模型，按 `P1-07` 脚本部分和 `P1-05A` 元数据缓存分别派工。两项使用同一基线的独立副本，按任务编号回交补丁，Codex 统一审查与集成。基线为 `ac44d73` 加当日工作区，接力说明与本地快照已同步。
- **P1 首批实现与验收**：P1-01 直链缓存按脚本运行代次、平台、曲目、请求音质和降级策略隔离，支持 15 分钟有效期、256 项 LRU 和失败/重载后的旧结果隔离。P1-02 沿用原音频缓存键，只有已知长度且完整覆盖的文件才走无上游的只读回退。清理、禁用重开、容量调低与快速切歌有回归，服务先启动时待宿主提供保存的档位再应用缓存策略。PLW110（Android 16）用无联网权限的独立测试包和合成音频通过完整性、只读缺失零上游调用、实际播完和并发清理检查。全量单测 109 项及 Debug APK 构建强制重跑通过。零导入页面沿用原型引导，P1-03 系统音频七项验收另行推进。
- **产品与技术规划**：以 `ac44d73` 及当日工作区评审代码与产品，已更新路线图并新增实施任务与验收契约。首批优先直链缓存的音源会话隔离、音频完整缓存判定，设备就绪后恢复系统音频实机验证。WebDAV 凭据与恢复方案、元数据缓存策略、性能基线、无障碍和日常功能均已拆成编号任务。此轮仅更新规划文档，未派发实施任务。使用 `--rerun-tasks` 重新执行 `testDebugUnitTest` 和 `:composeApp:assembleDebug` 均通过，真机验收与性能采样仍待相应任务。
- **歌词与封面缓存（缓存优先）**：缓存下沉到 `DefaultMusicSourceRepository`，命中即返回且不再发起网络请求，未命中才请求平台并回写。新增 `TrackMetadataCacheStorage` 抽象，Android 用 SharedPreferences + JSON 持久化，歌词 200 条、封面 400 条按最近使用淘汰。封面补全统一走 `AudioPlayerController.updateCurrentTrackMetadata`，同步播放状态、队列与 Media3 通知栏/锁屏元数据。新增仓储层与播放页缓存命中测试，`testDebugUnitTest` 与 `:composeApp:assembleDebug` 通过，未做真机验收。
- **封面与歌词兜底（P0）**：对照洛雪移动版补齐 `getCover`：酷我按 `rid` 请求公开封面接口，酷狗按 `hash/albumId/audioId` 换图，QQ 按专辑 mid 拼图并在无专辑时回退歌手图，网易云走 `api/v3/song/detail`，咪咕走 `resourceinfo.do` 并支持 `img3/img2/img1`。播放页在列表未带封面时异步补取并回填 UI。歌词在单平台返回空时，按歌名与歌手并发搜索其他平台，按名称、歌手、专辑、时长 ±5 秒打分匹配后重试取词。酷狗歌词搜索补上歌名关键词并改用洛雪参数。新增跨平台歌词匹配回归测试，`testDebugUnitTest` 与 `:composeApp:assembleDebug` 通过，未做真机验收；通知栏封面仍使用播放准备时的元数据，本轮未刷新。
- **音源脚本诊断与日志（HTML 与 Android）**：原型已确认。Android 音源卡片分别显示未加载、加载中、加载成功和初始化失败。每个脚本独立记录本次运行中的最近报错，展开可查看可用堆栈。健康检查使用独立沙箱，分别显示初始化和网络结果及实测耗时。初始化失败时跳过网络检查。脚本没有发出请求时，使用兼容的当前曲目、试听记录或收藏尝试解析，仍无请求则显示未检测。PLW110（Android 16）使用独立测试包和三个本地脚本验证了状态隔离、HTTP 200 和实际耗时、未检测分支、初始化失败及堆栈展开，检查未切换当前启用音源。单元测试、常规 Debug 构建和原型同步检查通过。按用户安排暂缓提交。
- **收藏与试听记录空态（HTML 与 Android）**：默认收藏使用爱心图标并说明从全屏播放页收藏歌曲，试听记录使用时钟图标并说明播放后自动记录。自定义分组显示长按爱心添加到该分组的提示，收藏歌单使用自己的空态。Edge 已核对两页 HTML 空态和清空记录后的状态。单元测试、Debug 构建和原型同步检查通过，本轮未做真机验收。
- **歌单广场与详情三态（HTML 与 Android）**：广场使用网格骨架，详情使用曲目列表骨架，两页分别提供无结果与请求失败提示。广场重试保留平台、排序和筛选标签，详情重试保留歌单与来源平台。广场刷新失败时仅保留同一筛选条件的缓存，分页失败在列表底部重试。Edge 已核对 HTML 原型，Android 回归测试覆盖重试条件和空结果。单元测试、Debug 构建和原型同步检查通过，本轮未做真机验收。
- **搜索与排行榜三态（HTML 与 Android）**：已同步加载骨架、无结果与请求失败。搜索平台和关键词可以先编辑后提交，重试与分页沿用上次提交的条件。排行榜重试保留平台和榜单，已有缓存的榜单在刷新失败时继续显示曲目并提示重试。Edge 已核对 HTML 原型，Android 回归测试覆盖原条件重试、空结果和分页。单元测试、Debug 构建及原型同步检查通过。
- **P1 系统音频与权限实机验证（暂缓）**：已准备独立测试 APK 和本地合成音频，七个用例待设备与配件就绪后继续。单元测试和常规 Debug 构建通过。设备条件、验收顺序与待测状态见 [实机验证记录](P1_ANDROID_AUDIO_VERIFY.md)。
- **Android 播放引导和错误条**：应用内主动播放且未导入音源时弹出居中引导，可前往自定义音源。迷你播放条和全屏控制器共用错误条，独立定位在控制区域上方。首次向上滑入，重试出现相同错误时左右轻晃两下，从最后一次失败起 4 秒自动收起，开始播放或切换音源时清除。新增相同错误重试、续时和播放成功清除的回归测试，单元测试、Debug 构建和原型同步检查通过。
  模拟器已验证引导弹窗，以及迷你播放条错误出现、重试续时、收起和控件位置。系统界面反复无响应或断开，未完成全屏错误条和导入跳转的模拟器复核。
- **播放错误条动效和收起时机（HTML 原型）**：错误条首次出现时从下方 8 px 淡入，显示期间再次触发相同错误会轻微左右晃动两下，并从本次失败重新计时。最后一次失败满 4 秒自动收起，成功尝试播放或切换演示音源状态时立即清除。Edge 已验证迷你播放条、全屏控制器、计时和减少动态效果设置。单元测试、Debug 构建和原型同步检查通过。
- **播放错误条定位（HTML 原型）**：错误条独立定位在迷你播放条和全屏控制器上方，入场动画仅作用于错误条。播放器已暂停时，播放失败仅更新提示。Edge 逐帧核对了错误条出现时两处控制器的位置和动画，以及全屏错误条消失时的控制器位置。单元测试、Debug 构建和原型同步检查通过。
- **音源导入页空态（HTML 原型）**：按历史原型恢复「尚未导入任何音源」及上方导入方式说明。Edge 已核对从播放引导跳转后的空态和三种导入入口，单元测试、Debug 构建和原型同步检查通过。
- **播放引导和错误提示（HTML 原型）**：未导入音源时在尝试播放前弹出居中引导，支持取消和跳转至音源导入区。已导入但初始化失败时，在迷你播放条和全屏播放器的控制区域上方显示带感叹号图标的错误提示，保留歌曲信息。Edge 已核对弹出时机、取消后重试、导入跳转、错误显示与恢复播放。单元测试、Debug 构建和原型同步检查通过，等待确认原型。
- **许可协议门禁（Compose 同步）**：`App` 启动先从 `UserPreferencesStorage` 读取 `agreement_accepted_version`，未达到 `AgreementDocument.VERSION` 时仅渲染 `AgreementGateScreen`，不初始化业务 ViewModel/数据；同意后写入 SharedPreferences 并进入主界面，拒绝通过 `MainActivity` 的 `finish()` 退出。设置 → 关于新增「用户许可协议」入口与独立 `AgreementDocumentScreen`（`showAgreementDocument` 由 MainActivity 管理，系统返回与页面返回均可关闭）。协议文案集中在 `composeApp/.../agreement/AgreementDocument.kt`，与 COMPLIANCE 第 4 节、HTML 原型一致；24 小时条款保持用户义务措辞，未加入自动清理。`XMusicIcons.Agreement` 为对应入口图标。`testDebugUnitTest` 与 `:composeApp:assembleDebug` 均通过。
- **合规闭环（原型与协议）**：`docs/ui-prototype/index.html` 新增首启许可协议页（必须同意，拒绝显示退出态）、设置 → 关于「用户许可协议」入口与协议文档页，全部使用 `docs/COMPLIANCE.md` 第 4 节协议草案 v1.0；已在本地 HTTP 预览中验证首启展示、同意进入主界面、关于入口打开与返回。24 小时条款按洛雪 PactModal 口径改为用户义务（“使用者务必在 24 小时内清除版权数据”），未加入强制自动清理逻辑。首启协议与关于入口的 Compose 同步待用户确认原型后进行；`testDebugUnitTest` 与 `:composeApp:assembleDebug` 已通过。
- **封面渐现**：`XMusicCoverImage` 的 `AsyncImage` 改为通过 `ImageRequest` 指定 `crossfade(300)`，封面加载完成后 300ms 交叉淡入，淡入期间底层音符占位自然透出，全部使用该组件的页面统一生效。`testDebugUnitTest` 与 `:composeApp:assembleDebug` 均通过。
- **CI 版本号解析加固**：`composeApp/build.gradle.kts` 的 `git describe` 改为容错读取，在无标签、浅克隆或非 Git 环境下回退到 `versionCode = 1`、`versionName = 0.0.0-dev`，不再导致配置阶段失败。`.github/workflows/ci.yml` 的构建任务 checkout 改为 `fetch-depth: 0`，确保标签可用。已用伪造 `GIT_DIR` 模拟非 Git 环境验证配置阶段通过，`testDebugUnitTest` 与 `:composeApp:assembleDebug` 均通过。
- **Android 设置与缓存弹窗**：按 HTML 原型同步自动播放、本地音频缓存和 WebDAV 入口图标，以及 WebDAV 页的密码显隐、备份和恢复图标。设置、显示设置、自定义音源和 WebDAV 页的返回图标统一为 22 dp，设置条目右箭头为 18 dp。自定义音源空态按原型仅显示文字。缓存设置采用两列三行单选卡片和右上角关闭按钮，保留实时用量、档位设置和清空入口。单元测试、Debug 构建和原型同步检查通过。Android 模拟器已核对设置、显示设置、自定义音源和 WebDAV 页的图标，以及密码显隐。浅色和深色下均核对了缓存弹窗，已验证档位更新、重开后选中状态、右上角关闭和系统返回，并使用空缓存验证了清空入口。
- **缓存弹窗与图标 HTML 原型**：Edge 已验证桌面与移动尺寸、浅色与深色主题、WebDAV 入口和缓存操作。WebDAV 入口云朵内采用并排的单边折线箭头，上箭头向左出头，下箭头向右出头。
- **设置页 HTML 原型**：对照现有 Compose 页面补齐下次进入自动播放、本地音频缓存设置和 WebDAV 同步。缓存采用 128 MB 示例用量，支持更改上限与清空。WebDAV 提供表单、密码显隐、脚本备份开关、模拟连接和备份反馈，以及合并或覆盖恢复弹窗。Edge 已验证桌面和移动尺寸下的设置流程，单元测试、Debug 构建和原型同步检查通过。
- **排行榜分类与酷狗分页修复**：按洛雪移动版 v1.9.4 对齐酷我、酷狗、QQ 音乐、网易云的榜名、栏目 ID 和顺序。QQ 有声榜无音乐曲目详情，暂不展示。酷狗改用洛雪的公开榜单接口，页面以每页 100 首取完后续页并保持顺序，网络红歌榜实测 570 首、TOP500 实测 500 首。网易云按榜单曲目 ID 补齐仅返回预览详情的榜单。逐榜在线验证酷狗 51、酷我 43、网易云 42、QQ 音乐 24、小咪 9 个榜单均返回曲目。酷狗古典榜按曲目哈希去重后为 99 首，网易云黑胶 VIP 爱搜榜可取得 50/52 首详情。新增离线回归覆盖接口、解析和酷狗整榜播放。全量单元测试、Debug 构建和原型同步检查通过，未做真机页面验收。
- **其余平台排行榜核查**：对照洛雪移动版 v1.9.4，并用 XMusic 当前请求验证全部 22 个已配置榜单。网易云 4 榜、QQ 音乐 7 榜均返回曲目且榜名对应。酷我 5 榜均返回曲目，`292` 实为铃声榜，`158` 在当前接口名为「短视频热歌酷我排行榜」，洛雪沿用「抖音热歌榜」。酷狗 6 榜中，`23784` 在现用接口缺少 `songs`，洛雪的 `mobilecdnbj.kugou.com/api/v3/rank/song` 通过 HTTP 返回 100 首，直接改成 HTTPS 存在证书域名不匹配。`31308` 和 `31310` 分别对应内地榜和欧美榜。酷狗现用接口每页返回 30 首，排行榜页面只请求第一页。汽水音乐未注册到应用，洛雪也无对应的平台。此次仅核查并记录结果。
- **设置页版本修复**：Android 入口从已安装软件包读取版本名称，设置页使用该值。基于当前提交和版本修复文件隔离构建并用正式证书签名，已覆盖安装 PLW110。设置页和 Android 应用信息均显示 `0.1.0-alpha02`。安装前后的应用 UID、数据目录和首次安装时间一致，音源及启用状态、试听记录、播放偏好和 WebDAV 配置已核对。单元测试、Debug 与 Release 构建、原型同步检查通过。
- **小咪音乐排行榜**：按洛雪移动端修正榜名与栏目 ID，改用咪咕公开栏目接口并解析 `columnInfo.contents[].objectInfo`。旧接口实测返回 HTTP 200 和 HTML，新接口对保留的 9 个榜单均返回曲目。欧美榜返回业务错误 `302001`，暂不展示。已加入离线回归测试，`testDebugUnitTest` 和 `:composeApp:assembleDebug` 均通过。
- **正式包实机安装**：PLW110 通过 Android 签名轮换从调试签名迁移到正式签名，再覆盖安装 GitHub Release 的 `v0.1.0-alpha02` 原始 APK。已核对安装包 SHA-256、版本号 `2`、应用 UID 与首次安装时间。原音源及启用状态、15 条试听记录和 WebDAV 配置均已保留，冷启动及播放进度推进通过。设置页仍读取 `AppInfo.VERSION` 的固定旧版本号。
- **Android Baseline Profile 评估**：本地 Release APK 已打包依赖库的 `baseline.prof` 和 `baseline.profm`，合计约 6.6 KiB。合并规则包含 Compose 和 Coil，尚无 `com.xmusic` 规则。建议保留现有配置，暂缓自定义 Profile，待首次启动流程稳定后，用真机 Macrobenchmark 对比现状与加入应用规则后的冷启动耗时。GitHub Release APK 手动安装后，由 ProfileInstaller 将规则交给系统后台编译，首启收益尚未实测。单元测试与 Debug 构建门禁通过。
- **Release 优化与实机验证**：已开启 R8 和资源裁剪，移除扩展 Material Icons 依赖并改用 42 个本地矢量图标。补充 QuickJS JNI 对 `kotlin.Unit` 类名的保留规则，修复混淆后的音源初始化失败。正式签名 APK 为 3.94 MB。PLW110 使用与旧包同签名的 Release 实测副本覆盖安装，已验证 URL 导入、JS 初始化与 `musicUrl`、真实搜索返回、退回桌面后继续播放本地合成音频。测试音源已清理，原音源已恢复。单元测试、Debug 和 Release 构建、原型同步检查通过。
- **优化版发布**：`v0.1.0-alpha02` 包含 R8、资源裁剪和本地矢量图标。首发 APK 为 17.16 MB，其中 DEX 占 15.14 MB。优化后本地 Release APK 为 3.94 MB，缩小约 77%。
- **发布配置**：新增 `.github/workflows/release.yml`，推送版本标签后构建、签名并验证 arm64-v8a APK，再发布到 GitHub Releases。带后缀的版本标签发布为预发布。APK 的版本名称来自标签，内部版本号使用发布工作流运行编号。
- **发布验证**：单元测试、Debug 构建、临时密钥签名的 Release 构建和 `apksigner verify` 均在本地通过，已核对 APK 的版本名称和内部版本号。
- **首次发布**：正式签名密钥库和公钥证书已生成并验证，文件保存在仓库之外。发布所需的四项 GitHub Actions Secrets 已由维护者配置。首发标签为 `v0.1.0-alpha01`，发布产物在对应的 GitHub Release 中核对。
- **完成**：同步搜索页平台弹窗与 HTML 原型，修复 `AnimatedVisibility` 的重载解析编译错误。单元测试、Debug APK 构建和原型同步检查通过。已在 PLW110 上覆盖安装并核对版本 `0.1.0-alpha01`（版本号 `1`）。中文 README 已加入 6 张应用截图，图片位于 `docs/screenshots/`。
- **P1 待办**：统一三态页面反馈、音源脚本诊断与日志已同步 Android。系统音频与权限实机验证继续暂缓。
- **已知问题**：`composeApp/.../App.kt:289` 存在重复 label 编译警告（不影响构建）。

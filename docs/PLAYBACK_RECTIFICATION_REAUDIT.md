# 播放重构整改独立复审报告

- 审查日期：2026-12-19（第一轮首次复审、R6/R6.1 复验、第二轮独立复审均为同日）
- 审查对象：
  1. 已提交的整改版本：`9677e09` → `67f7dbc`（P0–P5 重构 + R1–R5 整改）
  2. 当前工作区未提交改动：在 `67f7dbc` 之上的 R6 / R6.1 整改（`docs/PLAYBACK_R6.md`、`docs/PLAYBACK_R61.md`）以及并行的省电/音频卸载线改动
- 审查性质：独立复审。**未修改任何业务代码，未提交、未推送、未装机**；只新增审查用例、证据日志与本报告
- 审查方式：通读播放模块全部生产代码与既有测试，阅读本地 Gradle 缓存中的 Media3 1.11.1 源码，编写 19 项新的反例/压力用例，分别在 `67f7dbc` 独立工作树与当前工作区执行，并对两个版本分别强制重跑完整离线门禁

---

## 0. 结论速览

| 项 | 结果 |
| --- | --- |
| 已提交整改版本 `67f7dbc` 的离线门禁 | **通过**。`BUILD SUCCESSFUL in 1m 21s`，395 个任务全部执行；JUnit 69 个套件 428 次执行，0 失败、0 错误、0 跳过 |
| 当前工作区（含 R6/R6.1 与 N-01 修复，未提交）的离线门禁 | **通过**。`BUILD SUCCESSFUL in 1m 17s`，395 个任务全部执行；JUnit 72 个套件 479 次执行，0 失败、0 错误、0 跳过（第二轮复审开始时为 1m 33s、477 次，同样全部通过） |
| 第一轮复审提出的 7 项实测反例（R-01～R-07）与 6 项静态风险（S-01～S-06） | 在当前工作区**已全部修复或缓解**，并由 `PlaybackReauditTest` 39 项正式回归覆盖（见第 3 节） |
| 第二轮新增 19 项独立用例 | 在 `67f7dbc` 上 16 通过 / 3 失败；在当前工作区修复前 17 通过 / 2 失败，**N-01 修复后 18 通过 / 1 失败** |
| 第二轮新确认的缺陷 | **2 项**：N-01（P2，**已修复**）请求超时被当作单曲失败且没有连续失败熔断，会把整张队列逐首跳完；N-02（P3，**已修复**）预置等待期间切换音质后，切入的仍是旧音质的预置项，界面音质与实际音频不一致 |
| 160 步固定随机种子的操作序列压力 | **无不变量违例**（队列索引、选中歌曲、引擎装载、自然结束位置始终一致，加载态最终都能退出） |
| 总体判断 | 架构方向正确，核心不变量在离线层面成立；当前工作区的 R6 整改比已提交版本更稳。发布前需要先处理 N-01，并补齐第 13 节的真机验证 |

---

## 1. 审查范围、基线与执行记录

### 1.1 版本与范围

| 项 | 值 |
| --- | --- |
| 仓库 | `d:\AndroidDev\Proj\XMusic` |
| 已提交基线 | `67f7dbc`（`fix(player): 保留自然结束断点并补齐预置撤销和冷恢复离线回归`） |
| 提交链 | `9677e09` → `9af7a5f`、`299d923`、`93cec7e`、`6d5b112`、`67f7dbc` |
| 工作区未提交改动（播放线） | `core/player` 的 `DefaultAudioPlayerController.kt`、`TrackResolver.kt`、`PrefetchManager.kt`、`PlaybackPlugins.kt`、`RecoveryPolicy.kt`、`Media3AudioPlayerEngine.kt`、`XMusicPlaybackService.kt`、`SessionTargetPlayer.kt`、`AndroidAudioDurationProber.kt`；`core/source` 的脚本解析器；`composeApp` 的 `AppModule.kt`、`PlaybackWidgetProvider.kt` |
| 工作区未提交改动（其他线） | 省电/音频卸载线（`XMusicApplication.kt`、`App.kt`、`UserPreferencesStorage.kt`、`AudioOffloadSession.kt`、`SettingsScreen.kt` 等），与播放整改无功能冲突，本次保留原样 |
| 对照文档 | `docs/PLAYBACK_REFACTOR_DESIGN.md`、`docs/PLAYBACK_POST_REFACTOR_AUDIT.md`、`docs/ui-prototype/standalone/playback-lifecycle.html`、`docs/ui-prototype/standalone/playback-product-flow.html`、`docs/PLAYBACK_R6.md`、`docs/PLAYBACK_R61.md`、`docs/PLAYBACK_R6_DEVICE.md`、`docs/PLAYBACK_BACKGROUND_VERIFY.md`、`docs/STATUS.md`、`docs/DECISIONS.md`、`docs/HANDOFF.md`、`.agents/rules/` |
| 环境 | Windows / PowerShell 7，Gradle 离线模式，JVM 单元测试；**未执行 adb、真机、模拟器、系统媒体面板、桌面小组件的真机操作** |

关于「产品流程 4.1～4.7 节」：仓库内的设计文档第 4 节只有 4.1、4.2 两个小节，原型 HTML 中也没有以 4.1～4.7 编号的章节。本报告按产品流程文档中的规则分组还原为 7 组（见 2.1），逐组对照代码与测试验收。

### 1.2 实际执行的命令与结果

| 对象 | 命令 | 结果 | 证据 |
| --- | --- | --- | --- |
| `67f7dbc` 独立工作树 | `.\gradlew.bat --offline --rerun-tasks checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` | 通过，1m 21s，395 个任务全部执行 | `docs/playback-reaudit/round2-baseline-gates.log` |
| 当前工作区 | 同上 | 通过，1m 33s，395 个任务全部执行；仅 1 条已有的弃用告警（`MediaSession.ConnectionResult.AcceptedResultBuilder`） | `docs/playback-reaudit/round2-current-gates.log` |
| 第二轮用例在 `67f7dbc` | 把用例临时复制进 `core/player/src/commonTest`，执行 `:core:player:testDebugUnitTest --tests '*PlaybackReauditRound2Test'` | 19 项：16 通过，3 失败（N03、N04、N14） | `docs/playback-reaudit/round2-baseline-run.log` |
| 第二轮用例在当前工作区 | 同上 | 19 项：17 通过，2 失败（N04、N14） | `docs/playback-reaudit/round2-current-run.log`、`round2-current-result.xml` |

说明：`67f7dbc` 的干净门禁是在移除临时用例后的独立工作树中重新执行的。第一次执行时临时用例尚未移除，门禁因其 3 项失败而提前中断，该结果不作为基线结论。

用例源码保存在 `docs/playback-reaudit/PlaybackReauditRound2Test.kt`，运行后临时副本已从测试目录移除。

### 1.3 全量单测构成（当前工作区）

| 模块 | 套件 | 用例数 | 结果 |
| --- | --- | --- | --- |
| `core:player` | 15 | 191 | 全部通过 |
| `feature:player` | 4 | 47 | 全部通过 |
| 其余模块（含 `core:model` JVM） | 53 | 239 | 全部通过 |

`core:player` 191 项的构成：`DefaultAudioPlayerControllerTest` 36、`PlaybackReauditTest` 39、`PlaybackAuditTest` 35、`PlaybackContractTest` 20、`AutoSwitchSourcePlaybackTest` 19、`SleepTimerTest` 9、`NotificationArtworkBitmapLoaderTest` 8、`AudioOffloadSessionTest` 5、`AudioCachePolicyTest` 4、`PlaybackQueueManagerTest` 4、`MediaItemTransitionTest` 3、`WidgetCommandStartsTest` 3、`XMusicMediaNotificationProviderTest` 3、`PendingPlayIntentTest` 2、`NotificationFavoriteButtonTest` 1。

---

## 2. 产品需求 ↔ 实现 ↔ 测试验收矩阵

### 2.1 规则分组与代码落点

| 组 | 产品规则 | 主要代码落点 |
| --- | --- | --- |
| A | 三个入口共用同一播控入口与状态；加载中主按钮只等待，仍允许上一首/下一首 | `PlaybackControls.kt`、`XMusicPlaybackService.kt`、`PlaybackWidgetProvider.kt`、`PlaybackActions.kt` |
| B | 状态机 `IDLE → LOADING → BUFFERING/PLAYING ↔ PAUSED`，失败 `ERROR`，自然播完 `ENDED`；`ENDED` 停在末尾，再次播放从 0 开始 | `DefaultAudioPlayerController.kt` 的 `onEngineState`、`handleTrackEnded`、`resumeCurrentTrack` |
| C | 四种播放模式的下一项；随机模式按实际播放历史；失败条目不进入随机历史 | `PlaybackQueueManager.kt` |
| D | 普通单曲失败先重试一次再跳过；全局不可用停下不遍历队列；用户暂停意图必须保留 | `RecoveryPolicy.kt`、`TrackResolver.kt`、`tryAutoSkipOnError` |
| E | 缓存优先；缓存与在线都要通过「同曲 + 时长差」校验；不合格缓存移除后在线重载 | `TrackResolver.kt` 的 `checkCache`、`AndroidAudioCacheManager.kt`、`AudioPlaybackDataSource.kt` |
| F | 自动换源与智能跳过两个插件可独立开关；关闭后未消费的替代资源作废；手动换源保留原曲身份，失败回到原歌 | `PlaybackPlugins.kt`、`PrefetchManager.kt`、`switchTrackSource` |
| G | 睡眠定时、播完即停、预加载与系统恢复；预置只准备已确定条目，不改队列 | `SleepTimer.kt`、`PrefetchManager.kt`、`resolveSystemResume`、`SessionTargetPlayer.kt` |

### 2.2 逐条验收

状态说明：**成立**＝代码与回归用例均符合；**部分成立**＝主路径符合但存在已证实缺口；**待真机**＝离线无法验证。

| 编号 | 验收点 | 状态 | 证据 |
| --- | --- | --- | --- |
| A-1 | 三入口读取同一份 `PlaybackState` | 成立 | 控制器 `_state` 是唯一状态源；应用界面经 `PlayerViewModel` 映射，服务与小组件经同一控制器 |
| A-2 | 加载中主按钮只等待，不取消、不反向 | 成立 | `togglePlayPause` 在 `LOADING`、`BUFFERING` 状态直接返回；`LoadingSpinnerPolicyTest` 2 项、`PlayerViewModelTest` 16 项通过 |
| A-3 | 加载中仍允许上一首/下一首，并遵循模式规则 | 成立 | `PlaybackActions`、`skipToNext`、`skipToPrevious` 不依赖 `hasPreparedCurrentTrack`；第二轮用例 N12、N15、N21 覆盖 |
| B-1 | 状态机转换完整 | 成立 | `onEngineState` 按 `mediaId`、`instance`、`seekRevision` 过滤过期状态；第二轮用例 N01、N02、N18 覆盖事件乱序 |
| B-2 | `ENDED` 停在末尾；再次播放从 0 开始 | 成立 | `handleTrackEnded` 写入末尾位置；`resumeCurrentTrack` 在 `ENDED` 状态重新装载且起始位置为 0；第二轮用例 N08、N09 |
| B-3 | 同一自然结束事件最多推进一次 | 成立 | 结束通知绑定轮次编号，迟到的重复通知被丢弃；第二轮用例 N08 |
| C-1 | 顺序、列表循环、单曲循环、随机四种模式的下一项 | 成立 | `AutoSwitchSourcePlaybackTest` 19 项、`PlaybackQueueManagerTest` 4 项通过 |
| C-2 | 随机模式手动下一首先复用预先确定的条目 | 成立 | 第二轮用例 N07：切入的是预先追加的条目，且未重复装载 |
| C-3 | 同一首歌重复入队时条目身份独立 | 成立 | 第二轮用例 N16：队列 `[a, b, a, c]` 切到索引 2 后条目标识不变 |
| C-4 | 随机历史不包含未起播的失败条目 | 成立 | 历史只在引擎进入 `PLAYING` 时记录；历史用例「随机历史不能包含未起播的失败条目」通过 |
| D-1 | 单曲失败先重试一次再跳过 | 成立 | `RecoveryPolicy.mayRetry`；第二轮用例 N13（解析请求恰好 2 次） |
| D-2 | 无音源脚本时停下，不遍历队列、不扣分 | 成立 | 第二轮用例 N13；历史用例「无可用音源不能扣分也不能切走」 |
| D-3 | 全局网络失败不遍历队列 | 成立（N-01 修复后） | `AppError.Network`（无状态码）与 `ScriptInitFailed` 直接停下；其他单曲失败连续跳过 3 首后第 4 首失败停留，见缺陷 N-01 的修复更新 |
| D-4 | 用户暂停后，解析完成不得自动恢复播放 | 成立 | 第二轮用例 N03（当前工作区通过；在 `67f7dbc` 上失败，说明 R6 修复有效） |
| D-5 | 用户最新定位必须保留，候选无法覆盖时停留 | 成立 | 第二轮用例 N05：位置保留在 230000，未交付任何候选，最终 `ERROR` |
| E-1 | 缓存优先，命中即停 | 成立 | `checkCache` 先于在线解析；历史用例通过 |
| E-2 | 缓存须通过时长校验，不合格移除后在线重载 | 成立 | 历史用例与 `PlaybackReauditTest` P05 等覆盖 |
| E-3 | 交付的资源音质与界面显示一致 | 成立（N-02 修复后） | 预置项记录解析时音质，切换音质后按新音质重建并忽略旧预置回调，见缺陷 N-02 的修复更新与正式回归「预置等待期间切换音质后按新音质重建并忽略旧预置回调」 |
| E-4 | 仅其他音质存在完整缓存时的行为 | 待产品确认 | 第二轮用例 N20：偏好 FLAC、仅 128k 有完整缓存时，交付的是 `Cached(128k)` |
| F-1 | 两个插件独立开关，开关按边沿生效 | 成立 | `PlaybackPlugins.kt` 使用不可变注册表；`PlaybackReauditTest` P02 系列通过 |
| F-2 | 关闭自动换源后未消费的替代资源作废 | 成立 | `refreshPlan` 与 `revoked` 路径；第二轮用例 N09 覆盖「播完即停 + 引擎已切入」 |
| F-3 | 手动换源保留原曲身份，失败回到原歌，不被第三平台抢占 | 成立 | 第二轮用例 N19：两次手选以最后一次为准，装载记录只有原曲与最后一次手选 |
| F-4 | 自动换源成功后，封面、歌名、歌手按实际资源更新且队列不变 | 成立 | `publishMetadata`；历史用例「自动换源后补全封面使用引擎资源身份并保留队列原曲」 |
| G-1 | 睡眠定时与播完即停 | 成立 | `SleepTimerTest` 9 项通过；第二轮用例 N09 |
| G-2 | 预置不改队列，预置失败不打断当前播放 | 成立 | `PrefetchManager` 只调用引擎追加接口；`PlaybackReauditTest` 覆盖 |
| G-3 | 系统恢复期间清空队列或切歌，旧请求不得交付 | 成立 | 第二轮用例 N11、N12 |
| G-4 | 进程被回收后的断点位置 | 待真机 | 离线只能验证快照恢复逻辑；播放中进程被杀时的位置准确性取决于落盘时机，见风险 R-04 |
| G-5 | 通知栏、控制中心的按钮可用性与三端一致 | 待真机 | 需要真机系统媒体面板；离线只验证了 `SessionTargetPlayer` 的状态投影代码 |

---

## 3. 历史问题追踪表

### 3.1 第一轮复审问题（R-01～R-07、S-01～S-06）

| 编号 | 级别 | 问题 | 当前状态 | 验证方式 |
| --- | --- | --- | --- | --- |
| R-01 | P2 | 引擎空错误覆盖已有业务错误；回滚后错误提示丢失 | 已修复 | `PlaybackReauditTest` P07 系列、R01、R02 通过；第二轮 N19 通过 |
| R-02 | P1 | 预置等待期间定位会驱动旧引擎或丢失目标位置 | 已修复 | P01 等正式用例通过；第二轮 N01、N03 通过 |
| R-03 | P2 | 关闭自动换源后仍可能切入已作废的替代预置 | 已修复 | P02（关闭先到、引擎先到、通知晚到）、R13 通过；第二轮 N09 通过 |
| R-04 | P2 | 多曲队列单曲循环时预置重复解析 | 已修复 | P03、P06 通过 |
| R-05 | P2 | 接管已恢复会话后无法原位循环 | 已修复 | P04、「接管后脚本版本变化不能直接循环旧音频」通过 |
| R-06 | P2 | 候选无法覆盖最新断点时漏计分 | 已修复 | P05 通过；第二轮 N05 通过 |
| R-07 | P2 | 起播等待没有 25 秒上限 | 已修复 | P08 通过；当前工作区 `onStartTimeout` 路径存在 |
| S-01 | P2 | 换源后封面、歌名、歌手未按实际资源更新 | 已修复 | `publishMetadata` 存在，对应正式用例通过 |
| S-02 | P2 | 插件注册表并发注销留下有效任务 | 已修复 | `PlaybackPlugins.kt` 改为不可变注册表 |
| S-03 | P3 | 系统播放与暂停透传 | 已修复（仅 PLW110 真机验证） | `PendingPlayIntentTest` 2 项通过；其他机型待验证 |
| S-04 | P3 | 时长探测线程可能无限堆积 | 已缓解 | `AndroidAudioDurationProber` 改为固定 2 线程 + 有界队列 4 |
| S-05 | P3 | 候选搜索的平台网络错误处理 | 已修复 | 代码复核与既有用例通过 |
| S-06 | P3 | 切项等待期间编辑队列会清空预置目标 | 已修复 | 对应正式用例通过；第二轮 N15 通过 |

以上各项的修复都在**当前工作区（R6/R6.1，尚未提交）**中，`67f7dbc` 不包含这些修复。

### 3.2 历史审查用例（28 项）

`docs/playback-audit/PlaybackAuditTest.kt.txt` 中的 28 项用例名称全部保留在正式的 `PlaybackAuditTest`（现为 35 项）中，本次强制重跑 35 项全部通过。

---

## 4. 架构评审

### 4.1 分层与依赖

```mermaid
flowchart TB
    subgraph UI["界面层"]
        VM["PlayerViewModel<br/>feature:player"]
        WG["PlaybackWidgetProvider<br/>composeApp"]
    end
    subgraph CTRL["播控层 core:player"]
        IF["AudioPlayerController 接口"]
        DC["DefaultAudioPlayerController<br/>状态与决策"]
        SC["PlaybackCoordinator<br/>主线程收件箱"]
        QM["PlaybackQueueManager"]
        RP["RecoveryPolicy"]
        PF["PrefetchManager"]
        TR["TrackResolver"]
    end
    subgraph PL["插件"]
        AS["AutoSwitchSourcePlugin"]
        SS["SmartSkipPlugin"]
    end
    subgraph ENG["引擎与会话"]
        EI["AudioPlayerEngine 接口"]
        M3["Media3AudioPlayerEngine"]
        ST["SessionTargetPlayer"]
        SVC["XMusicPlaybackService"]
    end
    VM --> IF
    WG --> IF
    IF --> DC
    DC --> SC
    DC --> QM
    DC --> RP
    DC --> PF
    DC --> TR
    TR --> PL
    DC --> EI
    EI --> M3
    SVC --> ST
    ST --> M3
```

- 依赖方向为单向：界面只依赖 `AudioPlayerController` 接口，播控层不依赖界面。
- 引擎通过 `AudioPlayerEngine` 接口隔离，控制器可以用记录式引擎做离线验证。
- `PlaybackCoordinator` 把所有业务状态变更收拢到一个入口，避免重入。

### 4.2 一次切歌的时序

```mermaid
sequenceDiagram
    participant U as 用户
    participant C as 控制器
    participant R as 解析器
    participant P as 预置管理
    participant E as 引擎
    U->>C: 下一首
    C->>P: 取已确定的预置条目
    alt 预置已确认
        C->>E: 切到下一个媒体项
        E-->>C: 切项通知
        C->>C: 采用预置资源，不重新解析
    else 预置未就绪
        C->>R: 解析目标曲目
        R-->>C: 就绪 / 失败
        alt 就绪
            C->>E: 装载并播放
        else 失败
            C->>C: 重试一次，再失败则停留或跳过
        end
    end
    C-->>U: 发布新状态
```

### 4.3 评价

| 方面 | 评价 |
| --- | --- |
| 调度器 | `PlaybackCoordinator` 设计合理，但线程安全依赖一个隐含约定：所有调用都来自同一个主线程调度器。这个约定没有在代码中断言，见风险 R-06 |
| 控制器 | 职责集中度过高。`DefaultAudioPlayerController.kt` 共 1395 行、52 个函数、约 27 个类级可变成员，其中布尔型 8 个，可空 `Job` 3 个、可空 `Deferred` 1 个。超过 100 行的函数有 3 个：`onEngineState`（约 115 行）、`handleEngineMediaItemChanged`（约 100 行）、`loadAndPlayCurrentTrack`（约 137 行） |
| 插件 | 两个插件职责清晰：自动换源负责候选与计分，智能跳过只负责时长差判定。开关状态用不可变注册表保存，运行中切换不会留下旧任务 |
| 预加载 | 只追加已确定的条目，不改队列；撤销路径覆盖了改模式、插队、删除、关闭插件、播完即停等场景 |
| 状态管理 | 单一状态源，过期状态用 `mediaId`、`instance`、`seekRevision` 三重校验过滤，设计正确 |

---

## 5. 逐模块评审

| 模块 | 文件 | 评价 | 主要问题 |
| --- | --- | --- | --- |
| 播控状态机 | `DefaultAudioPlayerController.kt` | 逻辑严密，边界处理充分，但体量过大 | N-01、N-02、R-01 |
| 队列管理 | `PlaybackQueueManager.kt` | 简洁清晰 | 无 |
| 解析与缓存 | `TrackResolver.kt` | 缓存与在线共用一套校验，设计正确 | N-01、N-03 |
| 恢复策略 | `RecoveryPolicy.kt` | 规则简单明确 | N-01（缺少连续失败上限） |
| 预置管理 | `PrefetchManager.kt` | 与前台共用解析器，不重复计分 | 无 |
| 插件 | `PlaybackPlugins.kt` | 注册表为不可变实现，并发安全 | 无 |
| 引擎适配 | `Media3AudioPlayerEngine.kt` | 回调过滤与轮询策略合理 | R-02 |
| 会话投影 | `SessionTargetPlayer.kt` | 把「待播放目标」投影给系统，思路正确 | R-03 |
| 媒体服务 | `XMusicPlaybackService.kt` | 职责边界清楚 | R-05（机型特例） |
| 时长探测 | `AndroidAudioDurationProber.kt` | 已限制线程与队列 | 原生调用可能不响应中断 |
| 歌词界面 | `PlayerLyricsSection.kt` | 进度到高亮索引为纯函数推导 | 无 |
| 小组件 | `PlaybackWidgetProvider.kt` | 与其他入口共用状态 | 待真机验证 |

### 5.1 控制器规模明细

- `session.dispatch {` 出现 29 次，`scope.launch` 8 次，`scope.async` 1 次。
- 类级可变成员按类型：布尔 8 个；`Long` 计数 3 个；`Long?` 6 个；`Job?` 3 个；`Deferred?` 1 个；`Track?` 1 个；`String?` 2 个；资源与回滚快照 2 个；回调 1 个。
- 这些成员共同描述「一次播放」的状态，分散在 52 个函数中读写，是后续最值得收敛的部分。

---

## 6. Media3 源码核对与三端一致性

### 6.1 核对范围与证据边界

- 项目使用的版本：`gradle/libs.versions.toml` 中 `media3 = "1.11.1"`。
- 本机 Gradle 缓存中存在 `media3-common` 与 `media3-exoplayer` 1.11.1 的源码包，已解压阅读。
- **`media3-session` 的源码包不在本机缓存中**，本报告没有阅读它的源码。涉及通知栏刷新时机、`onPlaybackResumption` 的应用方式等结论，只能依据项目代码与既有测试推断，已在下文标注。

### 6.2 已由源码确认的事实

1. `ExoPlayerImpl.java` 第 2553～2606 行：只有当前媒体项的窗口标识发生变化时才会触发 `onMediaItemTransition`（原因为自动、定位或列表变化）；单曲循环或结束后重新定位到同一项时，原因为重复或定位。
2. 由此可得：删除当前项之前的历史项、替换当前项的元数据，都不会触发切项通知。项目代码依赖这一行为在切入后清理历史项，是成立的。
3. `ForwardingSimpleBasePlayer.java` 第 531 行：被包装播放器每批事件到达时都会调用 `invalidateState()`，框架随后重新读取子类投影的状态。`SessionTargetPlayer` 的 `getState()` 覆写因此会持续生效。

### 6.3 无法从本地源码确认的部分

- 通知栏按钮的刷新频率与可用性判定细节。
- `onPlaybackResumption` 返回的媒体项被会话应用的具体调用顺序。
- 外部控制器调用 `setMediaItems` 时，会话是否一律经过包装播放器。

这三点需要联网获取 `media3-session` 1.11.1 源码后补充核对，或在真机上验证。

### 6.4 三端一致性

| 场景 | 应用界面 | 通知栏/控制中心 | 桌面小组件 |
| --- | --- | --- | --- |
| 解析中的目标曲目 | 显示目标曲目与加载态 | 显示待播放目标（由 `SessionTargetPlayer` 投影） | 同一状态 |
| 加载中点击播放 | 只等待 | PLW110 上延后到实际装载后；其他机型透传，但装载后会按用户意图恢复 | 只等待 |
| 失败 | 停在 `ERROR` | 同一状态 | 同一状态 |
| 暂停意图 | 保留 | 保留 | 保留 |

离线层面三端读取同一状态源，一致性成立。通知栏与控制中心在真机上的实际表现未验证。

---

## 7. 歌词、进度、并发与生命周期

### 7.1 进度条

- 显示值唯一来源是 `PlaybackState.positionMs`。
- 拖动期间由本地拖动比例覆盖显示，松手后调用 `seekTo`。
- 拖动过程中外部进度更新不会覆盖用户刚拖到的位置。
- 没有发现进度条自动回跳到 0 的路径。

### 7.2 歌词

- 高亮索引由 `positionMs` 减去用户偏移后查表得出，是纯函数推导。
- 歌词列表滚动只在「当前选中且高亮索引有效」时触发，以索引为 key，不会重置列表位置。
- 歌词按原始曲目的缓存键加载。自动换源后原始曲目身份不变，因此不会重新加载歌词，也不会错误使用替代音源的歌曲标识。
- 未发现以整首曲目对象为 key 的副作用。曲目是数据类，封面补全会改变对象相等性；当前代码没有以整个对象作为 `LaunchedEffect` 或 `remember` 的 key。

### 7.3 并发与生命周期

- 所有业务状态变更都经过 `PlaybackCoordinator`，在主线程串行执行。
- 引擎回调按 `mediaId`、`instance`、`seekRevision` 过滤，迟到的回调不会提交状态（第二轮用例 N18 验证了释放后的迟到回调）。
- 释放后会取消状态订阅与设置订阅，迟到的回调不会产生副作用。
- 风险：线程约定是隐式的，见 R-06。

---

## 8. 缺陷与风险清单

### N-01（P2，已修复）请求超时被当作单曲失败，且没有连续失败熔断，会遍历整张队列

> **修复更新（2026-12-19）**：已在当前工作区修复。`RecoveryPolicy.mayAdvance` 增加连续自动跳过上限：已有 3 首连续失败并被跳过后，第 4 首再次失败时停留在 `ERROR` 并显示该次失败的原因，不再继续跳过；成功起播或用户主动操作后失败集合清空，计数重新开始。修复后同一用例 N14 的结果为：解析请求 8 次、停留在索引 3、状态 `ERROR`。补充正式回归 2 项（`请求全部超时连续失败达到上限后停留且不遍历队列`、`成功起播后连续失败计数重新开始`），强制重跑门禁 `BUILD SUCCESSFUL in 1m 17s`，全量 JUnit 479 次执行 0 失败。超时的分类本身未改动，候选平台的超时计分规则不受影响。以下为修复前的原始记录。

- **现象**：当所有请求都超时时（弱网、被防火墙丢包等常见情况），控制器把每一首歌都判为单曲不可用，先重试一次再跳到下一首，直到队列末尾才停下。
- **复现**：第二轮用例 N14。5 首歌曲的队列，解析请求共 10 次，索引从 0 走到 4，直到队列末尾才进入 `ERROR`（每次尝试最长 15 秒，按此估算约 150 秒）。
- **根因**：
  - `core/player/src/commonMain/kotlin/com/xmusic/core/player/TrackResolver.kt` 第 117 行，只有 `ScriptInitFailed` 和无状态码的 `Network` 错误被认定为全局失败；超时不在其中。
  - 脚本层请求超时产出的是 `AppError.Timeout`（「音源网络请求超时」），`core/source` 中 Ktor 的超时同样产出 `AppError.Timeout`。
  - `core/player/src/commonMain/kotlin/com/xmusic/core/player/RecoveryPolicy.kt` 第 31 行的推进判定没有连续失败次数上限。
- **影响**：200 首歌的队列在超时场景下会连续加载约 100 分钟（每首两次尝试，每次最长 15 秒），期间界面不断切换歌曲。这违反了「全局不可用应停下，不遍历队列」。
- **在 `67f7dbc` 上同样存在**。
- **建议**：二选一或同时采用。
  1. 把连续 N 次（建议 3 次）同类型失败视为全局故障并停下。（**已采用**，上限取连续跳过 3 首）
  2. 连续超时达到阈值后，把后续超时归为全局失败。（未采用：超时归为全局会提前终止仍在竞争的其他候选平台）

### N-02（P3，已修复）预置等待期间切换音质，切入的仍是旧音质

> **修复更新（2026-12-19）**：已在当前工作区修复。`PrefetchManager.Plan` 记录预置解析时使用的音质，`take` 不再交付音质不匹配的预置资源；`setPreferredQuality` 在切项等待期间按新音质重建目标；`handleEngineMediaItemChanged` 与 `revoked` 路径在采用预置或撤销项前校验音质，不一致时暂停并按当前偏好音质重新装载。补充正式回归「预置等待期间切换音质后按新音质重建并忽略旧预置回调」，强制重跑门禁 `BUILD SUCCESSFUL in 12s` 全部通过。以下为修复前的原始记录。

- **现象**：已预置下一首之后、引擎确认切入之前的这段时间里切换音质，切入的仍是按旧音质预置的音频，而界面显示的是新音质。
- **复现**：第二轮用例 N04。装载记录为 `[a:128k:0:true]`，追加记录为 `[b:128k, c:320k]`，状态中的音质为 320k，实际播放的是 128k 的预置项。
- **根因**：
  - `core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt` 第 535～547 行：状态为 `LOADING` 时只保存快照，不使预置失效。
  - 同文件第 1001 行 `handleEngineMediaItemChanged` 采用预置资源时没有校验音质。
- **影响**：窗口较短（通常不到 1 秒，最长 1.5 秒），触发概率低，但一旦触发，音质显示与实际音频不一致。
- **在 `67f7dbc` 上同样存在**。
- **建议**：切入时比较预置资源的音质与当前偏好音质，不一致则按新音质重新装载。

### 其余风险

| 编号 | 级别 | 风险 | 说明 |
| --- | --- | --- | --- |
| R-01 | P3 | 控制器体量过大 | 见 5.1，状态分散在约 30 个可变成员中，后续改动容易引入回归 |
| R-02 | P3 | 引擎仅在可见时轮询进度 | 后台不刷新进度是有意设计；从后台回到前台时进度会立即重新同步 |
| R-03 | P3 | `PlaybackTarget` 含函数字段 | 两个内容相同的目标比较结果恒为不相等，`SessionTargetPlayer.show` 每次都会重复暂停并刷新，无功能影响，属冗余操作 |
| R-04 | P3 | 进度只在暂停、切歌、定位时落盘 | 播放中进程被系统回收时，恢复的位置可能回退到上一次落盘点，最多回退一整首歌。需要真机确认 |
| R-05 | P3 | PLW110 机型特例 | 控制中心延后播放意图的逻辑只在 PLW110 + API 37 上验证过 |
| R-06 | P3 | 线程约定是隐式的 | `PlaybackCoordinator` 自身不是线程安全的，依赖所有调用方都在主线程。建议在 `dispatch` 入口增加主线程断言 |

---

## 9. 冗余代码清单

| 符号 | 检索结果 | 结论 |
| --- | --- | --- |
| `cachedQuality` | 全仓库 0 处引用 | 已清理 |
| `replaceAt` | 全仓库 0 处引用 | 已清理 |
| `getCachedContentLength` | 全仓库 0 处引用 | 已清理 |
| `isSuspectedTrialCacheSize` | 全仓库 0 处引用 | 已清理 |
| `PlatformPriorityTracker.summary()` | 全仓库 0 处引用 | 已清理 |
| `MAX_TRIAL_DURATION_MS` | 2 处，均在 `AudioDurationProber.kt` 内部使用 | 保留 |
| `awaitPlaybackStart` | 定义 1 处，其余 6 处均为测试调用 | 生产代码未使用，可考虑移入测试源集 |
| `QueueSnapshot`、`toSnapshot`、`restoreSnapshot` | 生产代码多处使用 | 保留 |
| `cyclePlaybackMode` | 界面与控制器均使用 | 保留 |
| `AudioPlayerController` 接口的默认实现 | 接口中多个成员带空默认实现，唯一实现类全部覆写 | 低风险冗余，可收紧为抽象成员 |

---

## 10. 性能与资源测算

| 项 | 数值 | 位置 |
| --- | --- | --- |
| 引擎进度轮询间隔 | 500 毫秒，仅在前台可见时进行 | `Media3AudioPlayerEngine.kt` |
| 定时落盘 | 无，已移除 | — |
| 预置切歌等待超时 | 1.5 秒 | `DefaultAudioPlayerController.kt` |
| 单次在线请求超时（无候选轮次） | 15 秒 | `TrackResolver.kt` |
| 单次在线请求超时（有候选轮次） | 5 秒 | `TrackResolver.kt` |
| 候选搜索超时 | 3.5 秒 | `TrackResolver.kt` |
| 时长探测超时 | 2 秒，最多两次 | `TrackResolver.kt` |
| 单轮解析总预算 | 23 秒 | `TrackResolver.kt` |
| 起播等待总预算 | 25 秒 | `PlaybackRecovery.kt` |
| 每轮最多尝试的平台数 | 5 个 | `TrackResolver.kt` |
| 时长探测线程 | 固定 2 个，等待队列最多 4 个 | `AndroidAudioDurationProber.kt` |
| 元数据读取线程 | 固定 2 个 | `AndroidAudioCacheManager.kt` |
| 随机历史长度上限 | 队列长度加 1 | `PlaybackQueueManager.kt` |

最坏情况：一次失败的单曲从开始到停下，最长约 50 秒（两次尝试各 25 秒）。

---

## 11. 测试质量评估

| 维度 | 评价 |
| --- | --- |
| 数量与覆盖 | `core:player` 191 项、`feature:player` 47 项，覆盖四模式、预置、撤销、系统恢复、睡眠定时、缓存校验 |
| 确定性 | 使用记录式引擎与虚拟时间，不依赖真实网络与真实线程 |
| 断言强度 | 断言具体状态、装载记录与位置，不是只断言「不崩溃」 |
| 契约测试 | `PlaybackContractTest` 20 项固定关键契约 |
| 第二轮补充 | 新增 19 项，其中 3 项在已提交版本上失败，说明这些场景此前没有被回归覆盖 |

不足：

1. N03（预置等待期间暂停）在当前工作区行为正确，但仓库内没有对应的正式回归用例。
2. 引擎层的事件顺序依赖记录式引擎模拟，没有针对真实 `Media3AudioPlayerEngine` 监听器的乱序测试。
3. 通知栏、控制中心、桌面小组件没有离线测试，只能靠真机。

---

## 12. 下一轮整改建议

按优先级排序：

1. ~~**处理 N-01**：增加连续失败熔断~~（已完成，回归用例已补充）。
2. ~~**处理 N-02**：切入预置项时校验音质。补充回归用例「预置等待期间切换音质」。~~（已完成）
3. **把 N03、N07、N08、N09、N11、N12、N15、N16、N19、N21 纳入正式回归**：这些用例覆盖了此前没有回归保护的场景，源码在 `docs/playback-reaudit/PlaybackReauditRound2Test.kt`。
4. **在 `PlaybackCoordinator.dispatch` 增加主线程断言**，把隐式线程约定变成显式约束。
5. **收敛控制器体量**：可以把系统恢复、预置采用、失败恢复三块状态与逻辑拆成独立的协作者，降低单个类的可变状态数量。
6. **收紧接口默认实现**，删除生产代码未使用的 `awaitPlaybackStart` 或把它移入测试源集。
7. **补充 `media3-session` 源码核对**，确认 6.3 节列出的三点。

---

## 13. 真机验证清单

以下项目离线无法验证，需要在真机上确认：

1. 控制中心与通知栏在解析、加载、失败三种状态下的显示与按钮可用性。
2. 连续快速切换上一首/下一首，通知栏与应用界面是否保持一致。
3. 弱网或请求全部超时时，是否只停下而不会连续跳过多首歌（对应 N-01 修复后的验证）。
4. 播放中进程被系统回收后重新打开，恢复位置是否准确。
5. 蓝牙耳机断开、音频焦点被抢占时的暂停与恢复。
6. 桌面小组件在进程被回收后的按钮响应。
7. 非 PLW110 机型上控制中心的播放意图处理。

---

## 14. 核心问题回答

**1. 两阶段重构与整改后，播放模块现在是什么架构？**
界面层只依赖 `AudioPlayerController` 接口；播控层由控制器（状态与决策）、主线程收件箱、队列管理、恢复策略、预置管理、解析器组成；自动换源与智能跳过是两个可独立开关的插件；引擎通过接口隔离，系统媒体会话通过 `SessionTargetPlayer` 把「待播放目标」投影给系统。

**2. P0～P5 是否按计划完成，哪些内容有偏离？**
P0～P5 的目标在代码中都有对应落点。偏离在于：控制器没有拆分，体量仍然很大；消息驱动只覆盖了播控入口，部分设置变更仍直接读取可变状态。

**3. R1～R5 整改是否真正解决历史问题，有没有引入新问题？**
第一轮复审的 7 项实测反例与 6 项静态风险在当前工作区都已修复或缓解。新发现的 2 项问题（N-01、N-02）在 `67f7dbc` 上同样存在，不是整改引入的回归。

**4. 切歌全过程能否保证「目标曲目在解析前即可见，加载期间不显示上一首，解析结果只作用于目标曲目」？**
能。切歌时先把目标曲目写入状态，状态为 `LOADING`；解析结果按请求编号校验后才交付。第二轮用例 N01、N12、N15 验证了切歌期间的目标曲目显示。

**5. 实际播放过程中进度条、歌词、通知栏、桌面小组件显示的曲目与状态是否始终一致？**
应用界面与小组件读取同一状态源，离线验证一致。歌词使用原始曲目身份，不会错用替代音源。通知栏的显示依赖系统媒体会话，离线无法验证。

**6. 快速连续切换上一首/下一首时，最终播放的是否始终是最后选择的目标？**
是。每次切歌都会使上一次请求失效，迟到的解析结果和引擎回调都会被过滤。第二轮用例 N12、N19 以及 160 步随机操作序列都验证了这一点。

**7. 加载过程中执行暂停、定位、切歌、切模式、切音质、手动换源，最终状态是否都符合用户最后一次操作？**
暂停、定位、切歌、切模式、手动换源、切音质都符合。预置等待期间切换音质后曾切入旧音质（N-02），现已按新音质重建。

**8. 解析失败、超时、无资源时，是否会错误地自动切换到其他歌曲？**
无音源脚本和无状态码的网络失败会直接停下。请求超时仍按单曲失败处理并跳到下一首，但连续跳过 3 首后，第 4 首再次失败会停留并提示，不会再遍历整张队列（N-01 已修复）。

**9. 随机模式下一首是否稳定，历史是否正确，上一首行为是否符合预期？**
随机模式的预置目标与手动下一首一致（N07）；历史只记录真正起播的歌曲；上一首按历史返回。

**10. 单曲循环、列表循环、顺序播放的末尾行为是否正确？**
正确。顺序播放末尾进入 `ENDED`；列表循环跨尾；单曲循环只有一首时原位重播且不重复解析。

**11. 睡眠定时与播完即停能否按时停止，是否影响预置和切歌？**
能。播完即停开启时会撤销预置；即使引擎已经切入预置项，也会回到原曲末尾并进入 `ENDED`（N09）。

**12. 自动换源与智能跳过开关运行中变化时行为是否正确？**
正确。关闭自动换源后未消费的替代资源会作废；关闭智能跳过后时长异常会停下而不是跳过。

**13. 缓存命中、缓存校验、缓存清理是否可靠，是否可能读到错误或过期数据？**
可靠。缓存与在线使用同一套时长校验，不合格的缓存会被移除且在线重载时不会回读。

**14. 系统媒体入口恢复、冷启动恢复、进程被回收后的恢复是否可靠？**
离线验证了快照恢复、系统恢复期间的清空队列与切歌互斥（N11、N12）。进程被回收后恢复位置的准确性需要真机确认。

**15. 当前播放模块还有哪些潜在风险或需要收敛的代码？**
见第 8 节其余风险：控制器体量、隐式线程约定、进度落盘时机、机型特例。冗余代码见第 9 节。

**16. 现有离线回归用例能否覆盖上述场景，缺少哪些用例？**
既有回归覆盖了主要路径，缺少的是第二轮用例覆盖的若干边界，其中 N03 值得立即纳入正式回归。缺少的用例已在本报告 12 节第 3 条列出。

**17. 模块是否可以进入真机验证阶段，进入前必须完成哪些工作？**
可以进入，但建议先完成两件事：处理 N-01，并把第二轮用例纳入正式回归。

**18. 本次复审遗留了哪些问题，下一轮整改最优先处理的三件事是什么？**
遗留：N-01、N-02 已修复，R-01～R-06 六项风险，以及 `media3-session` 源码和真机验证的缺口。
最优先的两件事：
1. ~~处理 N-02，切入预置项时校验音质。~~（已完成）
2. 把第二轮用例纳入正式回归，并补齐第 13 节的真机验证。

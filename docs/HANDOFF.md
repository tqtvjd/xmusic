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

### 2027-01-02 v1.4.3 评论改动整理

- 评论修复、五平台 JVM 在线回归与发版文档分开提交。用户版说明仅列出小蜗预览和小枸翻页变化，技术记录见[评论修复正式签名包](releases/v1.4.3-tech.md#2027-01-02-评论修复正式签名包)。仅本地提交，未推送、打标或发布。

### 2027-01-02 v1.4.3 评论修复包已覆盖 PLW110

- [正式签名包与验证记录](releases/v1.4.3-tech.md#2027-01-02-评论修复正式签名包)对应 10:44:38 的正式版安装。新旧签名一致，设备摘要匹配。队列、试听记录、缓存和偏好保留。小枸短页后可加载第三页，小蜗直接显示三条预览，无标注。恢复原曲 22 秒暂停。未发布。

### 2027-01-02 评论回复修复与五平台在线回归

- PLW110 上 `com.xmusic.app.debug` 覆盖安装成功，更新时间 10:29:37。小蜗前两条热评均直接显示三条预览，没有展开按钮或总数标注。评论适配器 20 项、播放器评论状态 13 项、工程门禁、原型构建与同步检查通过。
- 林俊杰《我还想她》小蜗热评前三条 `child_comment_count` 为 45、34、23，`child_comments` 均仅 3 条。现保留总数，按用户确认的原型直接显示三条，不标注。详情接口要求签名，未实现完整楼内分页。
- 小枸从列表 `childrenid` 补全回复目标，优先读 `comments_num`。热评 478871206 标称 563 条，前三页分别新增 10、9、10 条。PLW110 独立 Debug 包和正式包均实测第二页后仍可加载第三页。
- [在线契约测试](LOCAL_VERIFY.md)已纳入五平台热评、新评和回复。专项 22 项通过，完整契约 77 项通过，仅跳过小咪热搜和联想。小蜗、小云验证内嵌回复，其余三平台验证楼内分页。

### 2027-01-02 v1.4.3 原子提交

- 按歌词偏好测试、离线歌单缓存、系统暂停、换源状态、手动切歌预加载和版本准备拆为六次提交。提交前对完整工作区运行代码门禁、Debug 单测、模型 JVM 测试与 Debug 构建，全部通过。未重新构建签名包或发布。

### 2027-01-02 v1.4.3 手动切歌接管预加载

- 队列点选、歌单起播、搜索插播及上下一首统一经过 `playSelectedTrack`。同队列同条目可直接切入已预置窗口，重建队列只接管有效的解析任务。允许仅封面信息变化，保留音质、脚本有效性及音频元数据校验。
- JVM 先复现点选及重建队列导致同一目标解析两次，再验证修复。播放器、模型、音源和播控工具共 512 项通过，含接管时暂停、快速改选、上一首命中及失效重解。

- 工程门禁和 Debug 构建通过。[PLW110 隔离包复验](PLAYBACK_REGRESSION.md#手动切歌接管预加载)通过，临时包已卸载。现有正式签名候选包未包含本轮修改，发版前需重新构建签名包。

### v1.4.3 手动切歌预加载复用核对

- 只读核对播放逻辑。按下一首可接管匹配条目的在途解析或直接切入已预置项。队列点选走 `playQueue → setQueue`，重建条目 ID 后无法接管旧预取。未改播控行为，未新增实测。

### 2027-01-01 PLW110 正式包复验与换源状态修复

- 真机复现离线异源缓存播放时换源弹窗错误选中队列原曲。按现有 H5 绑定实际音源，保留队列原曲供切回。已补单测，代码门禁、Debug 单测与构建、扩展 JVM、原型同步、在线契约（60 通过、2 跳过）、Release 构建验签通过。R8 仍有 Kotlin 元数据警告。
- 最新正式签名包为 `_reference/release/XMusic-1.4.3-20270101-234851-290-arm64-v8a.apk`，取代 19:03 的候选包。PLW110 23:49:00 同签名覆盖成功，设备摘要与本地一致。换源选中与失败回退、熄屏连切暂停及挂件通过。已恢复 Wi-Fi、原曲暂停 00:22、原歌词设置，临时宿主已撤权卸载，最近播放从 4 条增至 6 条。
- [技术日志](releases/v1.4.3-tech.md)记录剩余限制。正式包悬浮窗受系统限制，新春未开放。未完成真实公网弱网、物理硬解失败和人声延迟测量。未提交、未打标或发布。

### 2027-01-01 v1.4.3 候选包与专项回归

- 相对 v1.4.2 纳入 9ddf51e、f9ded15，专项复验另修复加载时系统暂停被忽略及重复歌单导致离线缓存整批失效。更新版本兜底、[用户说明](releases/v1.4.3.md)、[技术日志](releases/v1.4.3-tech.md)及交接归档。未提交、未合并、未打标发布。
- 显式指定 1.4.3，代码门禁、单测、扩展 JVM、Debug、原型同步、在线契约（60 通过、2 跳过）和 Release 签名验证通过。产物为 `_reference/release/XMusic-1.4.3-20270101-190346-752-arm64-v8a.apk`。R8 有 Kotlin 元数据兼容警告。
- API 36 只读模拟器分开完成正式包覆盖冷启动、隔离包保数据、限速熄屏播控、超时及解码故障注入、重复歌单与语音时间轴回归。未改 PLW110。真实弱网、硬解回退、真人演唱同步、节日皮肤、小组件联动和多候选换源点选仍待补验。

### 2027-01-01 歌词功能合并提交

- 按用户确认的最终方案，将歌词切换动画、全屏上下渐变遮罩、桌面歌词跟随封面取色及全封面对比度保护连同 H5 和回归测试合并为一次提交。以下分阶段记录保留验证过程，取色规则以全封面保护为准。

### 2027-01-01 桌面歌词全封面对比度保护

- H5、设置页与悬浮窗统一将所有封面自动高亮色的相对亮度限制到 0.22–0.29，灰色仍用蓝色，手选色与 260ms 动画不变。量化后 1260 组取色用例通过。PLW110 用临时静音音轨驱动原队列顺切 7 次、快速往返 4 次，紫色 #A45DF0 和橙色 #D17F28 与白字对比度分别为 3.89:1、3.10:1。快切会短暂经过中间色，末首无回跳。
- 临时测试代码和手机测试文件已清理，H5、原型同步、门禁、单测及 Debug 构建通过。正常包覆盖安装并校验哈希，已恢复琥珀金、关闭桌面歌词和临时权限。测试可能新增最近播放记录。

### 2027-01-01 桌面歌词弱彩封面对比度保护

- H5、设置页和悬浮窗统一保护弱彩封面，主色饱和度低于 0.2 或色度低于 0.12 时限制相对亮度到 0.22–0.29，色度低于 0.055 时采用蓝色。新封面加载期间保留当前色，避免闪回预设。原有 260ms 换色和切行动画参数不变。
- PLW110 临时静音音轨驱动原队列连续切歌 7 次（含快速 3 次），灰封面实测 #2F8FEE，末首稳定为 #F4D3B2。鲜艳封面的浅色强调色仍可能接近白色。测试逻辑已移除，H5、原型同步、门禁、单测、Debug 构建通过，正常包覆盖安装并核对哈希。已关闭桌面歌词及临时权限，恢复琥珀金、原曲暂停 00:01。切歌可能留有最近播放记录。

### 2027-01-01 桌面歌词跟随封面强调色

- 设置页和悬浮窗的星形色点共用播放器封面采样及强调色。自动跟随默认关闭，缺图回退手选色，点预设色退出跟随，换色过渡 260ms。保留原歌词动画参数。增加旧配置与回退单测，代码门禁、单测、Debug 构建、原型同步检查通过。
- PLW110 覆盖安装 Debug 包，暂停状态实测设置页和悬浮窗自动色、手动色切换。灰色封面的浅灰蓝与白色未唱字区分偏弱，未实测连续换封面。测试后恢复琥珀金、关闭桌面歌词，系统悬浮窗权限已关闭（AppOps 从默认未授权变为显式拒绝），恢复暂停 00:01。

### 2027-01-01 歌词切换动画同步

- 后续将逐字行切入起始不透明度从 48% 提到 68%，普通行不变，H5 交替模拟两种行。PLW110 没有完整缓存曲目，临时测试包用本地静音 WAV 和原逐字时间轴连续播放 20 秒，观察 3 次自动切行，首字更易辨认，未验证人声同步。系统统计 1230 帧中 14 帧卡顿，P95 16ms。测试逻辑及手机临时文件已清理，门禁、单测、构建通过，已覆盖安装正常 Debug 包并核对哈希，停在歌词页 00:01。

- 全屏歌词列表上下渐变遮罩已对齐 H5，默认主题两端各占视口高度的 12%，节日皮肤各占 6%。PLW110 覆盖安装 com.xmusic.app.debug，设备 APK 与本机 SHA-256 一致。默认主题暂停点行录屏确认两端自然渐隐，当前行稳定在约 42%，逐字行起始偏暗。录屏时 115 帧中 3 帧卡顿。已恢复暂停 00:01。未验自动播放及节日皮肤。

- 按用户 H5 同步唱片页双行预览（220ms）、全屏歌词高亮（340ms）与跟随滚动（420ms）。按实测行高将当前行中心对齐视口 42%，跨屏跳转直接定位。字号与行高直接切换，缩放和透明度在图层完成，避免逐帧重排逐字歌词。
- 桌面歌词增加默认开启的切换动画偏好，只在行号变化时淡入上浮。

### 2027-01-01 Sentry 稳定性问题修复（XMUSIC-J / XMUSIC-H / XMUSIC-K）与 XMUSIC-F 清理

- **重复 Key 崩溃修复（`XMUSIC-J`）**：`SongListViewModel` 在读取本地歌单缓存、首屏拉取与分页合并时统一按 `"${platform.id}_${id}"` 去重；`SongListScreen` 在 `LazyVerticalGrid` 外层通过 `remember(state.items)` 统一去重后再派生 Featured 与网格项；`SwitchSourceDialog` 候选列表改用 `itemsIndexed` 并包含索引键。补充 `DiscoverCacheLifecycleTest` 跨页重复去重回归测试。
- **硬解失败软解回退（`XMUSIC-H`）**：`AudioOnlyMediaComponents.createAudioOnlyRenderersFactory` 开启 `MediaCodecAudioRenderer` 的 `enableDecoderFallback = true`（覆盖初始化阶段回退）；`Media3AudioPlayerEngine.classifyPlaybackErrorCode` 将 `ERROR_CODE_DECODING_FAILED` 归类为 `PlaybackErrorKind.UNSUPPORTED_FORMAT`（保留内部错误日志级别），以便运行中硬解异常时自动驱逐坏缓存并降级/换源兜底。
- **后台播放卡顿超时自愈（`XMUSIC-K`）**：`XMusicPlaybackService` 构建 `ExoPlayer` 时将 `setStuckPlayingDetectionTimeoutMs` 设为 `15_000ms`；`Media3AudioPlayerEngine` 对同一播放窗口首次 `ERROR_CODE_TIMEOUT` 触发单次原位 `seekTo` + `prepare` + 按需 `play` 自愈，并在 `syncPlayerState()` 与异常分支闭环抑制 `STATE_IDLE` 抢跑报错及暂停态误起播。补充 `Media3PlaybackErrorClassificationTest` 回归测试。
- **Sentry 清理**：已将 `v1.4.0+` 早已支持的 `XMUSIC-F`（`utils.crypto.aesEncrypt`）在 Sentry 标记为 `resolved`。

## 5. 历史交接归档索引

> 新会话接手**无需读取**以下归档；仅在排查历史版本问题、回溯真机验收数据或审查结论时按需查阅。

| 版本系列 | 覆盖范围 | 日期区间 | 归档文件 |
| :--- | :--- | :--- | :--- |
| **v1.4** | v1.4.0 – v1.4.3 开发周期 | 2026-12-26 – 2027-01-01 | [`docs/handoff-archive/v1.4.md`](handoff-archive/v1.4.md) |
| **v1.3** | v1.3.0 – v1.3.3 | 2026-12-23 – 2026-12-26 | [`docs/handoff-archive/v1.3.md`](handoff-archive/v1.3.md) |
| **v1.2** | v1.2.0 | 2026-12-22 – 2026-12-23 | [`docs/handoff-archive/v1.2.md`](handoff-archive/v1.2.md) |
| **v1.1** | v1.1.0 – v1.1.5 | 2026-12-16 – 2026-12-22 | [`docs/handoff-archive/v1.1.md`](handoff-archive/v1.1.md) |
| **v1.0** | v1.0.0 – v1.0.3 | 2026-12-14 – 2026-12-16 | [`docs/handoff-archive/v1.0.md`](handoff-archive/v1.0.md) |
| **v0.x** | v0.1.0-alpha – v1.0.0 发布前 | 2026-12-11 – 2026-12-14 | [`docs/handoff-archive/v0.x.md`](handoff-archive/v0.x.md) |

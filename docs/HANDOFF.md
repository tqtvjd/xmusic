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

### 2026-12-31 沙箱扇出识别、聚合并发自适应与轻量流头直通探测

- **前置提交与采样脚本升级**：先将改前工作区提交至本地（`61ab411`），随后升级 `scripts/playback_benchmark.py`（过滤 `scope=PREFETCH` 污染，新增 `LOAD_END` / `EARLY_TIMEOUT` / `COOLDOWN` / 单曲候选均值与 `PROBE` 来源 `HEADER`/`MMR` 统计）并提交（`a8fde9a`）。
- **沙箱运行期多线路识别与无感续等**：`LxScriptSession` 排除 `HEAD` 与 `Range: bytes=0-` 检活后统计同一派发的业务 host 数与总次数（`≥ 2` host 或 `≥ 3` 次置为多上游聚合）；`ScriptPlayUrlResolver` 首曲以 `CoroutineStart.UNDISPATCHED` 分段续等（3.5s 若已观测到多上游则续等至 8.5s），收紧静态关键词并修正 `isExplicitRouteMiss` 大小写归一化。
- **聚合并发放宽与提前收尾修复**：`TrackResolver` 改按总在途 ≤ 3（每平台单并发）控制，主源失败/跳过直启 2 路异平台并发，遇 `FailureKind.COOLDOWN` 自适应退避回 1 路；修复 `EARLY_TIMEOUT` 在跑满 5 备选且 `pendingCandidates` 非空时的漏判。
- **轻量音频头直通探测**：新增纯 Kotlin `AudioStreamHeaderParser`（拦截 HTML/XML/JSON 伪装，支持 FLAC `STREAMINFO` 精确时长与 MP3 ID3v2 跳过/`Xing`/`Info`/`VBRI`/强 CBR 3 帧一致时长估算）；`AndroidAudioDurationProber` 预检升为 `Range: bytes=0-65535` 硬截断读取，命中即跳过 `MediaMetadataRetriever`。
- **门禁与 PLW110 真机对比（`com.xmusic.app.debug`）**：`checkCodeGuardrails`（8 类红线）、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过。PLW110 改前/改后各采样 12 次排行榜起播（均 100% 成功、0 磁盘缓存命中）：探测 P50 由 372 ms 降至 37 ms（P90 408 ms → 45 ms，11/11 走 `HEADER` 跳过 MMR），解析 P50 由 512 ms 降至 171 ms，端到端 P50 由 709 ms 降至 298 ms（P90 5134 ms → 2647 ms，Max 5838 ms → 3710 ms）。
- **多平台纯冷起播专项对照（`com.xmusic.app.debug`，强停并清 `cache/*`）**：使用同口径纯冷脚本覆盖 `tx`/`kw`/`kg` 榜单（改前 16 次、改后 15 次，均 0 磁盘缓存命中，换源率分别为 71.4% 与 66.7%）。改前→改后：起播成功率 `43.8% (7/16)` → `60.0% (9/15)`（`tx` `71.4%` → `100.0%`、`kg` `66.7%` → `100.0%`）；端到端 P50 `5470 ms` → `2506 ms`（P90 `7970 ms` → `6834 ms`）；解析 P50 `5128 ms` → `2325 ms`；探测 P50 `3621 ms` → `98 ms`（11/15 走 `HEADER` 跳过 MMR，4 次安全回退 `MMR`）；单曲候选均值 `3.77` → `1.91`，`cooldown_errors = 0`。
- **对抗审查补强与二次门禁**：对本轮代码进行对抗审查并修正 6 项边界缺陷（`AudioStreamHeaderParser` 收紧 JSON 魔数要求冒号、前置拦截 `ftyp`/`OggS`/`RIFF`/`MThd` 容器并跳过 MP3 伪同步帧继续扫描；`AndroidAudioDurationProber` 读取 200 全量流或满 64 KiB 后先 `disconnect()` 再关流防 OkHttp 阻塞；`TrackResolver` 仅在 `adaptiveRace && !primaryActive && unverifiedPool.isEmpty()` 时放宽备选至 2 路；`LxScriptSession` 仅跟踪 `musicUrl` 派发并防已移除派发的迟到写入且命中后清理字典）。补齐 5 项回归单测并再次全量通过三项门禁与 Debug 构建。工作区改动暂未提交。

### 2026-12-31 V2196A 第三轮无效解析、等待预算与性能日志

- 聚合可播优先模式下，同平台两个版本全档明确无链接后对其他在途来源最多让等待试版本延后 2 秒，重试按版本去重，重新点播可探活。整轮 16 秒后仅当至少两个版本明确无链接、另有单路超时、仅剩低分或零分备选查链已满 9 秒且没有搜索、探活、预检或兜底等保护条件时才提前结束。其他情况保留 23 秒窗口。
- 性能事件只写本地系统日志，区分 FRONT 与 PREFETCH。按 reqId 归并 attempt，PLAYING_READY 的 totalMs 含连续重试，LOAD_END 区分重试、取消和失败。移除曲名、曲目标识、地址和原始报错。对抗审查补上第三版兜底的等待上限及快速起播、预取分离等 6 项测试。
- 938 项单测、8 类门禁、Debug 与 Release 构建通过，在线契约 60 通过、2 跳过。正式包保留 8 类关键日志标记，仍有 Kotlin 元数据兼容提示。V2196A 18:08:32 同签名覆盖 1.4.0（10400999，SHA-256 前缀 41C399C4），安装后哈希及启动通过，初始进程 13659。用户自行实测，暂未验证新包实际起播率和日志输出。

### 2026-12-31 V2196A 第二轮正式包实测分析

- 17:43:09 至 17:50:21，进程 12102，前台请求 2–26 共 25 次，22 起播、3 查找超时，均未整轮重跑。前 23 次 21 次起播，末两次一败一成。起播率 88.0%（上轮 68.4%），但两轮曲目、平台分布和缓存未控制。
- 7 次慢起播平均 6.55 秒，解析占 96.7%。15 次快速起播平台和缓存未知，13 次音频切换间隔均值 2.34 秒，另 2 次缺起点。小枸、小蜗各一次或多次超时，3 次超时均值 19.76 秒。未观察到错版失败，不能确认错版重试实测效果。建议补齐脱敏快速起播、请求来源与分阶段耗时日志。

### 2026-12-31 聚合换源二轮优化与 V2196A 正式包覆盖

- 仅调整聚合脚本可播优先的自动解析。正分且领先原平台的异平台最早 1.8 秒补位，未领先仍保留健康主源 4 秒宽限。慢备选正分等 2.5 秒，其他等 1.5 秒即可异平台补位。低分历史匹配保留兜底，慢历史匹配提前补搜，仍限制每平台单并发、最多两路备选。
- 错版重试按平台和曲目标识排除已确认错版或单路预算耗尽的备选，保留同平台新版本及瞬时故障恢复。对抗审查补充切歌取消、旧映射、同分宽限、跨轮去重等 6 项测试。三项门禁通过，932 项测试通过，在线接口检查 60 通过、2 跳过。
- 正式版 1.4.0（10400999，APK SHA-256 前缀 CA7A3AFC）于 17:43:06 同签名覆盖安装，校验 APK 一致、首次安装时间与应用 ID 不变、冷启动成功。构建仍有 Kotlin 元数据版本兼容提示。待用户实测，17:19 安装的上一版 19 次样本不能算作本轮结果。

### 2026-12-31 V2196A 正式版原位更新与实际播放

- 通过项目签名脚本构建 1.4.0（10400999），原包与新包证书一致，17:19:14 覆盖安装成功。安装后 APK 哈希一致，应用 ID 与首次安装时间未变。构建有 R8 解析 Kotlin 元数据兼容警告，构建、验签和启动通过。
- 安装后前 5 次前台请求 4 次起播，1 次 16.59 秒超时未重跑。3 次明确为在线换源，耗时 9.18、6.06、4.68 秒，另一次系统缓冲至播放约 1.5 秒，缓存状态未知。单独排除后台预取失败。本次日志为 320K，旧样本为 FLAC，不能据此量化成功率提升。
- 截至 17:31:30 共 19 次前台请求（reqId 2–20），13 次起播（68.4%），5 次查找超时均未重跑（14.73–23.08 秒），另 1 次时长不符重试后共 26.03 秒。8 次慢起播中 6 次切至小云 320K，1 次小企同平台 320K，1 次小枸同平台改用 128K。另 5 次快速起播仅有系统状态，无来源或缓存结论。后续重点复核小蜗错版重试及小枸解析超时。

### 2026-12-31 聚合脚本慢源补位与超时重试

- 聚合脚本「可播优先」自动解析保留健康主源 4 秒宽限。备选持续 2.5 秒未完成且没有时长未知兜底时，最多并行两路异平台备选。整轮 23 秒结算可用兜底与已完成平台评分，多平台耗尽单路预算且无更强错误或整轮超时不再重复查找。慢起播摘要保留解析与引擎耗时。
- 对抗复核补回最后一秒窗口，新增 5 项测试。三项门禁通过。V2196A 独立验证包用模拟解析与本地静音 WAV 驱动真实 Media3，慢源补位 7.67 秒起播，22.55 秒返回的候选 23.18 秒起播，全慢 23.10 秒停止。临时包已移除，未覆盖正式版或调试版。线上音源实际成功率尚未测量。

### 2026-12-31 在线播放收尾时补读少量缺失字节

- 针对反复听完仍显示 99% 的情况，`core:player` 在已知长度、请求未限定区间且前缀已覆盖时，关闭在线缓存流前尝试补读最多 64 KiB。沿用原缓存写入策略与连续覆盖判定，离线只读路径不变。
- 三项 Gradle 门禁通过，含新增的分次读取、长度边界和异常测试。未真机复现，待用原音质联网重播旧片段并核实完整缓存及断网播放。弱网下补读可能等待上游响应。

### 2026-12-31 V2196A 播放等待排查

- 只读检查 v1.4.0 发布版 16:32–16:42 日志。10 个请求共 17 轮「查找音频超时」，其中 7 个请求各重试一次，累计约 46 秒。聚合脚本首选 FLAC，37 次单档解析超时，另有 27 次 KW 解析失败，其中 25 次明确三档均无有效链接。失败日志不能推算整体成功率。
- 16:39:07 成功样本从 FLAC 解码器创建完成到 AudioTrack 启动约 95 毫秒，缺少点播至解析成功的耗时。后续可用同曲切换网络与已授权音源分别对照。未修改设备或播放逻辑。

### 2026-12-31 主题皮肤包大小展示与删除按钮对齐 H5 原型

- 同步调整 H5 原型（`docs/ui-prototype/src/pages/settings/theme-skins.js`、`theme-skins.css`）与 Compose `SkinSettingsScreen`：皮肤元信息行去除版本号（如 `v7`），仅展示包大小（如 `731 KB`）并对数字轻微加粗（`600` / `FontWeight.SemiBold` + `tnum`）。
- Compose 端将「删除本地皮肤」与「更新至 vX」按钮对齐 H5 `.skin-actions`，改为右侧并排的 `删除`（透明红色幽灵按钮）与 `更新`，移除底部独立第二行。

### 2026-12-31 v1.4.0 发版收口与终验通过

- 已将 12-30/31 纳入 `v1.4.0` 的全部功能、优化与 `61037be` Release APK 瘦身提交至 `dev`，并将对应交接条目无损归档至 [`docs/handoff-archive/v1.4.md`](handoff-archive/v1.4.md)。
- 已同步更新 [`docs/releases/v1.4.0.md`](releases/v1.4.0.md)、[`docs/releases/v1.4.0-tech.md`](releases/v1.4.0-tech.md) 与 [`docs/STATUS.md`](STATUS.md)。已完成阶段三终验：H5 原型 `vite build`（110 modules）、`XMUSIC_RELEASE_VERSION_NAME=1.4.0` 下 `checkCodeGuardrails`（8 类红线）、`testDebugUnitTest`、`:core:model:jvmTest` 与 `:composeApp:assembleDebug`（Debug APK 22,574,787 字节）全部通过；待阶段四合并 `main` 打 `v1.4.0` 标签发布，同级 `xmusic-skins` 仓库已推 `main`（`ac67a1b`），待在 GitHub Actions 手动触发预打包（`publish_to_index: false`）。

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

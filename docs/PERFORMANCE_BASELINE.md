# P1-06 性能基线采样与验收

当前完成采样设计和汇总脚本的合成数据逻辑验收。设备性能值、候选包基线和 P2-06 优化触发条件等待实测。采样判定沿用 [P1-06 验收契约](IMPLEMENTATION_PLAN.md#p1-06--性能与候选发布基线)。

2026-12-12 在 Android 9 模拟器上验证了采样和汇总能接通。使用隔离 Debug 包、普通首页入口和 `am start -S -W` 的系统初始绘制代理指标，20 次全有效，p50 为 7285 ms，p95 为 9153 ms。原始样本在本地 `build/perf-api28-startup-pilot.jsonl`，包含测试包 SHA-256。首页内容首帧、新版 Android 上的候选包表现及其余性能指标仍待测。该组不触发 P2-06。

2026-12-12 增加 [ADB 采集脚本](../scripts/perf_collect.py)，可自动采集冷启动代理指标及已预置榜单的单轮慢帧样本。合成 ADB 回归验证了冷启动取值、无绘制记录失败、固定滚动操作次序、旧版慢帧字段排除、多份帧统计拒收，以及自动生成的样本接入汇总。现有 Android 9 试跑样本复算一致。新脚本已在 Android 9 隔离 R8 包冒烟，3 次冷启动代理样本均有效，本地原始记录为 `build/perf-api28-collector-smoke.jsonl`。榜单慢帧设备采样和正式指标仍待验证。

同日的 9002 隔离 R8 包已在 Android 9 模拟器的 100 首榜单完成一轮滚动冒烟。三次固定滑动后读取 gfxinfo，16 帧和 16 慢帧，原始记录为 `build/perf-api28-board-smoke.jsonl`。该轮只验证命令能获取帧计数。正式慢帧指标仍需固定榜单和刷新率，并在稳定候选环境采足 20 轮。

同一隔离包随后完成 20 次冷启动绘制代理采样。20 次均有效，p50 为 2383 ms，p95 为 2803 ms，原始记录为 `build/perf-api28-r8-pilot.jsonl`。此组为模拟器采集复验，不能与不同条件的 Debug 试跑直接比较，正式基线与优化触发条件沿用下文。

固定 300 首榜单的第一次冷启脚本共 20 轮，全部在置顶校验环节失败，未记录帧数据。手工对照确认缓存有效，采集器已在冷启动后增加等待，并提供暖态切换标签复位路径。首次原始文件为 `build/perf-api28-synthetic-board.jsonl`。

用户版 Debug 隔离包 `debug-703ce26c` 在同一 300 首榜单上用暖态标签复位跑了 20 轮。17 轮读到有效帧计数，3 轮因系统 UI 树读取失败被拒收（第 8、12、13 轮）。有效记录合计 300 帧，gfxinfo 将 300 帧均标记为慢帧。该模拟器结果用于验证采集链路，正式性能与优化决策仍需稳定候选设备。原始样本和汇总位于 `build/perf-api28-synthetic-board-warm.jsonl`、`build/perf-api28-synthetic-board-warm-report.json`。

同一隔离包用合成曲目 B 完成 20 次暖态起播代理测量，全数有效。主机从发出 ADB 点击计至系统媒体会话报告同曲播放，p50 为 331 ms，p95 为 371 ms。每轮会话先确认暂停及媒体音量为 0，测完回到暂停。该组包含 ADB 输入和轮询开销，Media3 实际开始及候选发行基线仍待独立观测。样本及报告位于 `build/perf-api28-warm-play.jsonl`、`build/perf-api28-warm-play-report.json`。

## 锁定环境与样本

- 记录基线提交、工作区快照标识、候选包 SHA-256、包名、版本、R8 状态、签名验证结果、设备代号、API、系统构建号、刷新率和测试时间。签名与覆盖安装由 F 任务验收。设备代号使用如 `D01` 的人造编号。
- 每个对比组固定设备、包、采样方法、刷新率、联网方式、初始缓存状态和样本。电量、充电与温度状态一并记录，遇到后台任务抢占或热降频时暂停测量并备注。采样期间设备独占。起播前设媒体音量到最低并核对系统回读。
- 固定样本代号 `startup-home-v1`、`synthetic-search-v1`、`synthetic-play-v1`、`synthetic-long-board-v1`、`synthetic-metadata-v1`。搜索固定查询词、平台集合、排序和页码。起播使用本地合成音频、自有 Mock JS 和固定音质。长榜单用固定 300 首条目，固定手势起点、方向、速度和次数。重复取词、封面用同一曲目和两次访问间隔。保留实际夹具的版本或内容摘要。 [现有离线测试目录](../core/source/src/commonTest/kotlin/com/xmusic/core/source) · [本地合成音频流程](P1_ANDROID_AUDIO_VERIFY.md)
- 分组区分冷启、暖启、稳定响应、可控延迟、单平台失败、缓存冷热。离线分析可在同一平台注入固定 +300 ms 延迟或 HTTP 503。可控设备路径需要运行相应隔离构建时，记录包类型和采集点，按各自包标识保存。夹具数据先单独确认请求含义，再用于真机采样。
- 每条主链路每组至少执行 20 次。先预热一遍，再按约定起始状态逐轮执行。冷启前停止测试包，暖启保留进程并重建 Activity，热恢复单列。每组预先指定超时、成功判定及截止窗口，记录退出、崩溃和超时。

## 测量方法

| 指标 | 边界 | 观测点及现有缺口 |
| --- | --- | --- |
| `startup_home_ms` 启动到首页首帧 | 启动操作到真实首页第一帧，固定首启协议和初始导航状态 | 可以用同一录屏时间轴上的触发帧与首页帧，记录帧率。系统初始绘制单独写 `startup_displayed_ms`。 |
| `search_first_ms` 搜索首批可用结果 | 确认提交查询到第一批可互动条目出现 | 使用同一视频时间轴或隔离构建内的同一单调时钟，按本轮请求代号配对。超时或全部失败计为失败。单平台失败但显示可用结果时，按该组预期判定。 |
| `playback_start_ms` 从点击到起播 | 点击到 Media3 为当前测试曲目发出 `isPlaying=true` | 使用播放器监听或同步追踪。系统会话 `PLAYING` 代理需标注方法并单独分组，录屏图标用于初筛。 |
| `script_init_ms`、`url_resolve_ms`、`media_ready_ms` 分段耗时 | 初始化到结果、解析到结果、准备到就绪 | QuickJS 诊断已有初始化和解析耗时。控制器及 Media3 已分别记录解析和缓冲就绪。只匹配本轮测试事件。缓冲就绪用于归因。 |
| `scroll_jank_pct` 长榜单慢帧 | 复位统计后按固定手势滚动，手势与惯性结束立即读统计 | 采用同一系统的 `gfxinfo`，从应用总计取同一组 `Total frames rendered` 和 `Janky frames`。若系统输出缺字段，记录受阻或按相同工具另立组。 |
| `lyric_requests`、`cover_requests`、`cache_bytes` | 固定窗口内的歌词、封面请求次数和结束时的音频缓存字节 | 用 Mock 或自有本地服务计数，用 `AudioCacheManager.getCacheSizeBytes()` 或等价方法读准确字节值。封面元数据、图片下载按不同场景记录。缓存命中无请求可记 0。 |

现有代码入口见 [播放状态与准备耗时](../core/player/src/androidMain/kotlin/com/xmusic/core/player/Media3AudioPlayerEngine.kt)、[音频缓存接口](../core/player/src/commonMain/kotlin/com/xmusic/core/player/AudioCacheManager.kt) 和 [音源诊断](../core/script/src/commonMain/kotlin/com/xmusic/core/script/LxScriptDiagnostics.kt)。本阶段未添加采集事件。现有观测点无法精确对齐时，由集成人协调隔离测试构建中的脱敏计时标记，期间记录缺口。

### 启动与滚动的自动采样

```powershell
$perfDevice = '<设备序列号>'
$perfPackage = '<候选或隔离测试包名>'
$perfBuild = '<关联 APK SHA-256 的构建代号>'
$perfArgs = @('--serial', $perfDevice, '--package', $perfPackage,
    '--device', 'D01', '--evidence', 'emulator', '--build', $perfBuild)

# 预热一轮后，连续采集指定测试包的 20 次系统初始绘制时间。
python scripts/perf_collect.py startup @perfArgs --scenario startup-home-v1-cold `
    --runs 20 | Set-Content -Encoding utf8 build/perf-startup.jsonl

# 测试包打开固定长榜单并置顶后，每次采一轮。按实际分辨率替换示例坐标。
python scripts/perf_collect.py scroll @perfArgs --scenario synthetic-long-board-v1 `
    --start-run 1 --swipe 240 760 240 300 300 --repeat-swipes 2 --settle 1.5 |
    Add-Content -Encoding utf8 build/perf-long-board.jsonl
```

真机组将证据填写为 `device`。脚本先核对设备上的包名，再采指定指标，仅将脱敏设备代号写入样本。`am start -W` 的系统初始显示值入 `startup_displayed_ms`。真实首页首帧由独立观测补齐。滚动模式自动复位统计、执行固定手势、等待惯性结束并读取数字。每轮先将固定榜单恢复到相同起始位置并静置，使用递增 `--start-run` 将 20 轮追加到新文件。采样期间保持目标榜单在前台。无有效绘制时间或慢帧数据的轮次保留失败原因。 [Android 启动指标](https://developer.android.com/topic/performance/issues/launch-time) · [Android dumpsys 性能数据](https://developer.android.com/tools/dumpsys)

#### 隔离模拟器的 300 首榜单与批量采集

暖态采样可在已经显示主导航的隔离包上，用 `--board-reset-tab <我的标签坐标>` 和 `--board-tab <排行榜标签坐标>` 切换页面复位。采集器每轮确认可见的 `合成榜单 001` 和 `300 首` 后再清零统计。暖态与冷启复位单独分组。

使用独立 Debug 包，先完成首启协议，选择小云音乐的第一个排行榜“飙升榜”，然后退出并注入夹具。300 首曲目使用固定的纯文本元数据，缓存时间戳取自目标设备。切换不同设备、分辨率或网络条件时建立独立分组。

```powershell
$perfPackage = 'com.xmusic.app.sessionverify'
$fixtureEpoch = [long](adb -s $perfDevice shell date +%s)
python scripts/perf_board_fixture.py build/xmusic_leaderboard_cache.xml --saved-at-ms ($fixtureEpoch * 1000)
adb -s $perfDevice shell am force-stop $perfPackage
adb -s $perfDevice push build/xmusic_leaderboard_cache.xml /data/local/tmp/xmusic-perf-board.xml
adb -s $perfDevice shell run-as $perfPackage mkdir -p shared_prefs
adb -s $perfDevice shell run-as $perfPackage cp /data/local/tmp/xmusic-perf-board.xml shared_prefs/xmusic_leaderboard_cache.xml
adb -s $perfDevice shell rm -f /data/local/tmp/xmusic-perf-board.xml

$perfArgs = @('--serial', $perfDevice, '--package', $perfPackage,
    '--device', 'D01', '--evidence', 'emulator', '--build', $perfBuild)
python scripts/perf_collect.py scroll @perfArgs --scenario synthetic-long-board-v1 `
    --board-tab 270 1210 --runs 20 --swipe 360 1000 360 520 350 --repeat-swipes 3 --settle 1.5 |
    Set-Content -Encoding utf8 build/perf-long-board.jsonl
python scripts/perf_baseline.py build/perf-long-board.jsonl
```

坐标示例适用于 720 × 1280 的默认模拟器布局，实测前核对标签及列表位置。每轮冷启并进入排行榜，以 UI 树核对首项“合成榜单 001”和“300 首”，将复位和 UI 检查排除在滚动的帧统计之外。榜单缓存 60 分钟内有效，到期后重新注入。固定内容摘要为 `adae8d7552782de9cd55f36cfac4312d720e19f43e6d2de021144f9101e696fe`。合成检查覆盖错误起点被拒收。若设备无法导出 UI 树，保留失败记录，先核对截图中的首项及条数，再使用上方单轮流程另立证据组。 [夹具生成器](../scripts/perf_board_fixture.py)

搜索、起播和缓存继续使用测量表中的同钟事件、播放器监听和本地服务计数。设备缺少这些观测点时登记受阻，合成数据仅验证汇总。

### 结果记录与汇总

每行 UTF-8 JSON 记录一个分组、指标、轮次。分组字段为 `evidence`、`build`、`device`、`scenario`、`metric`、`method`。证据只能是 `device`、`emulator`、`synthetic`。构建标识及设备代号引用本地环境记录。场景编码包含样本、网络、缓存及冷热状态。为测量方法填写统一代号，例如 `video-frame`、`media-session`、`app-monotonic`、`gfxinfo-summary`。

- `run` 使用从 1 开始的轮次，同一分组不可重复。每条记录填 `status`。
- `ok` 的耗时可填同一时钟的 `start_ms` 和 `end_ms`，也可填工具直接报告的 `value`。次数、字节数填整数 `value`。滚动填整数 `janky` 和 `frames`。
- `failed` 表示已执行且无有效结果，例如 `timeout`。 `blocked` 表示无法执行，例如 `device_unavailable`。两者填脱敏的 `reason`。若受阻只登记一次，未执行的其余轮次在报告写明。

```jsonl
{"evidence":"synthetic","build":"example","device":"fixture","scenario":"search-stable","metric":"search_first_ms","method":"virtual-clock","run":1,"status":"ok","start_ms":100,"end_ms":235}
{"evidence":"synthetic","build":"example","device":"fixture","scenario":"search-stable","metric":"search_first_ms","method":"virtual-clock","run":2,"status":"failed","reason":"timeout"}
{"evidence":"synthetic","build":"example","device":"fixture","scenario":"long-board","metric":"scroll_jank_pct","method":"fixture","run":1,"status":"ok","janky":4,"frames":120}
```

```powershell
python scripts/perf_baseline.py _reference/perf/samples.jsonl |
    Set-Content -Encoding utf8 _reference/perf/summary.json
python scripts/perf_baseline.py --self-test
python scripts/perf_collect.py self-test
```

p50/p95 使用成功样本的 nearest-rank 分位数。失败率分母为成功加失败次数。慢帧组同时报告每轮慢帧比例的 p50/p95，以及按帧合计的慢帧率。20 次是尝试数量门槛，成功样本偏少时在报告注明，尤其是 p95。缺数据时保留空值和待验状态。

同条件对比检查 p95 相对变化和按帧合计的百分点变化。若 p95 恶化超过 10% 或慢帧比例增加超过 2 个百分点，复测、归因后交集成人决定发布和 P2-06 范围。首轮设备指标的绝对目标由实测基线决定。

### 随报告归档

| 项目 | 填写结果 |
| --- | --- |
| 构建标识、签名、R8、版本 | <提交、快照、APK SHA-256、验证结论> |
| 环境与配置 | <设备代号、API、系统、刷新率、温度或充电、网络、测试时间> |
| 各组样本及证据 | <样本摘要、起点、窗长、命令、脱敏采样文件位置> |
| 各组统计与结论 | <成功和尝试次数、失败率、受阻、p50/p95、慢帧比的分子与分母> |
| 受阻与解除条件 | <缺失的环境、可复跑命令及预期观测> |

设备采样前先跑脚本自检。自检用可控时钟喂入 20 次稳定样本与 20 次延迟样本，确认 +300 ms 被统计，并覆盖失败分母、受阻分组、跨轮慢帧加权、零请求、重复或逆序事件及非法值。合成数字只用于流程验收。证据使用脱敏代号，采样视频与原始记录留在本地。

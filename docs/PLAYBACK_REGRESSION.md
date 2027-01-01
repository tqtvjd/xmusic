# A · 系统播控与桌面小组件回归

## 手动切歌接管预加载

2027-01-02，PLW110，独立 Debug 包 `com.xmusic.app.claimverify`。使用本地静音 WAV 和测试脚本，B、C 延迟 3 秒返回。按脚本调用序号与 PlaybackPerf 核对解析次数，时长探测和播放器的分段请求分别计入 HTTP 访问。

- A 播放时从队列点 B，前台记录 `prefetchClaimed=true`，预取共 3293 毫秒，接管后等待 1852 毫秒。随后点已就绪的 C，解析耗时 0 毫秒。两次均记录 `prefetchHit=true`，系统会话依次播放 B、C。
- 重启隔离进程，从三首队列播放 A，在 B 预取过程中点收藏列表中的 B。队列更新为四首，B 位于第三项。预取共 3304 毫秒，前台等待 1787 毫秒，系统会话播放 B。
- 各轮目标曲均只有一次脚本解析。搜索插播、上一首、下一首及快速改选由 JVM 覆盖。已移除临时文件、端口映射和隔离包，停止服务。正式包更新时间仍为 2027-01-01 23:49:00。

## PLW110 搜索历史、迷你播放器与挂件设置

2026-12-13，PLW110，ColorOS，Android 16。使用 adb install -r 覆盖安装。首轮验证后增加桌面静默退出提示并重装，最终安装时间 12:52:33，产物 build/XMusic-controls-widget-20261213-arm64-debug.apk，SHA-256 为 8C095F38943C0F5EA03C3F35E73DA9F69B7C582F9FD049A8092F3290F1DF28D9。

- 搜索历史增加一条临时关键词，关闭搜索结果后点击该行删除，原有记录保留，历史文件 SHA-256 与测试前一致。同关键词不同平台由单测覆盖。
- 在“我的”页面点击迷你播放器下一首，曲名变化，系统媒体会话进入 PLAYING，页面未跳转。随后暂停，媒体音量保持 0。
- 两个自启动入口均回退到 XMusic 应用详情，未修改系统权限。该系统的自启动管理活动受签名权限保护。iQOO 直达路径未实测。
- 系统接受两种尺寸的添加请求后 AddItemActivity 立即 finish，未产生挂件。最终版 4×2 请求验证了手动添加提示。通过长按桌面、卡片、全部卡片、插件分别添加 XMusic 4×1 和 4×2，任一单独绑定均显示“已添加”，移除最后一个后恢复“未添加”。测试挂件均已移除。真机为横排 4×1，未覆盖窄屏上下排列。

## 桌面独立播放与暂停指令（2026-12-13，待真机复测）

- 进程回收后，点击残留的暂停按钮应只刷新。看到播放按钮后一次点击即可断点续播。系统已刷新到播放按钮时，首次点击直接续播。
- 同时放置两种尺寸，通知栏起播后点击尚未更新的播放按钮，应继续播放。暂停后点击残留暂停按钮，应保持暂停。
- 升级前序号 2 混用播放和暂停，首次收到该旧指令时只刷新。新版不再读写播放心跳或全局图标标记。进程退出后无法保证桌面立即刷新。

## PLW110 入口校正与单击恢复

以下为旧版实测，旧按钮和心跳行为仅作历史记录。

2026-12-13，Android 16，系统桌面 4×1，媒体音量保持 0。通过 `adb install -r` 同签名覆盖安装，系统记录更新时间 11:43:00。采用媒体会话状态、进度和桌面按钮描述验收，未进行听音判断。

- 11:43:19 上滑后进程退出，系统记录 OTHER KILLS BY SYSTEM，包 stopped=false，桌面仍显示“暂停”。11:43:36.741 点击一次旧按钮，11:43:42.084 播放链接解析完成，11:43:42.344 进入 PLAYING。再次点击后媒体会话 PAUSED、桌面显示“播放”、心跳清空。复测前发现控制器先于 ExoPlayer 报暂停可能造成漏绘，已监听 onIsPlayingChanged。
- 11:44:18 再次上滑，桌面仍显示“暂停”。只点封面打开应用，回桌面已显示“播放”。已移除测试插件，保留安装与用户数据。
- 早期实验中同 UID 观察进程和播放进程均被清理。单独测试的 JobScheduler 任务到期时被 OplusAppStartupManager 拦截。未保留观察进程、校正闹钟或 JobService。播放心跳每 15 秒记录，满 60 秒视为过期。渲染以实时会话为准，心跳不会主动改写桌面缓存。系统强停与上述最近任务上滑应分开验证，iQOO 待现场复测。

## PLW110 真机上滑验证

2026-12-13，使用 `adb install -r` 覆盖安装任务移除修复版，SHA-256 为 `BEB7AF37FC0EB7B184D910D447C960F2FB4FB6FEB5EE168431A2629732596B45`。系统显示安装成功，无需人工确认。媒体音量原为 0，绑定 4×1。无进程时从桌面起播，00:37:25 收到指令，00:37:30 进入 PLAYING。00:38:31 和 00:40:24 两次从最近任务上滑，系统退出记录均为 OTHER KILLS BY SYSTEM、o-kill(40)，包 stopped=false。服务和进程已退出，桌面仍显示暂停。第一次一分钟后点旧按钮能从约 80.6 秒续播。

第二轮上滑前系统闹钟中有 RECHECK_PLAYBACK，距计划时间约 18 秒，窗口 45 秒，上滑后查不到该闹钟。事件日志显示 Activity 进入后台，随后系统直接记录 am_kill 和 am_proc_died。没有证据表明应用在被杀之前成功更新了桌面。模拟器先回调再停服务的测试无法覆盖此时序。这里验证的是 PLW110，不能据此断言 iQOO 系统采取相同机制。

## 最近任务上滑移除

2026-12-13，Android 16 临时只读模拟器、独立包、4×1 和本地合成音频。第一次实际上滑移除任务，后台播放和通知继续，桌面复核后显示暂停按钮。第二次上滑，收到服务回调约 425 ms 后使用 `am stop-app` 模拟厂商清理，进程与服务均退出，桌面显示播放按钮，点击一次从 73053 ms 续播。测试后关闭模拟器及合成服务。未验证 iQOO 的回调时序，若系统跳过回调且拦截广播，桌面仍可能残留旧状态。服务继续播放时主键可能短暂显示播放图标。

## 一行小组件留白复验

本轮在约 70 dp 的一行卡片内使用 13 sp 标题和 36 dp 播放圆面，按钮仍有 48 dp 点击区。浏览器确认标题栏离卡片顶边 3 px、播放圆面离底边 7 px，四格五键的 48 px 区域无溢出。Android 9 在 320 dpi 的 Launcher 上按截图测量播放圆面与卡片边界，点击圆面下方约 3 dp 仍能从 B 的 38 秒断点播放，再按同一位置可暂停。测试音量回读为 0。截图与会话证据在 `build/widget-spacing-final.png`、`build/widget-spacing-playing.txt` 与 `build/widget-spacing-paused.txt`。

## 小组件断点与一行布局修复

小组件的播放按钮使用当前曲目续播入口。起播前的直链解析和媒体准备失败均保留曲目、队列与进度。成功进入播放后回到常规播放策略。普通播放的失败自动切下一首回归仍通过。

Android 9 隔离包以延迟失败夹具重新验证。B 的 38000 ms 和 A/B/C 队列顺序保持一致，临时前台通知释放，重新打开应用仍显示 B 的 38 秒断点。旧两行实例覆盖升级后可直接纵向缩到一行，Launcher 新组件列表标为 4×1。四格宽的新旧两个实例均显示五键，循环和收藏操作同步到两个实例。五键各占 48 dp，宽度低于 240 dp 时收为三键。浏览器原型通过 240、250、180 和 110 px 的布局与按钮边界验证。

本地复跑先执行 `node scripts/candidate-fixture.cjs`，按本页的隔离配置准备 B 的 38000 ms 断点。将合成脚本的成功解析替换为延迟 3500 ms 后拒绝，点击小组件播放，待失败提示出现，比较前后偏好中的 `playback_snapshot` 曲目索引、队列标识和进度，并读 `dumpsys activity services` 确认无临时前台。恢复成功脚本时保持偏好文件原样，切回桌面播放核对同一曲目和断点。截图与快照证据为 `build/widget-fix-failure-screen.png`、`build/widget-fix-after-failure.xml`、`build/widget-fix-after-upgrade-player.png`、`build/widget-fix-final-picker.png`、`build/widget-fix-final-resized.png` 和 `build/widget-fix-fresh.png`。

最终隔离 Debug 包 SHA-256 为 `1B18ADEDD11638BB1383A02CC780AE36FEEAD40875281C217751EE50E5992ABE`。恢复可用音源后，Android 9 从新添加的组件点击播放，系统会话确认 B 从 38000 ms 起播。再分别验证 B → C → B、暂停与曲名详情跳转。原始会话为 `build/widget-fix-retry.txt`、`build/widget-fix-next.txt`、`build/widget-fix-previous.txt`、`build/widget-fix-detail.txt`。播放前及收尾回读媒体音量为 0，隔离包、专用端口与音频服务已清理。

## 当前小组件改版复核

基线为 `a4bce29` 与当前工作区，使用 Android 9 Debug 隔离装置覆盖安装，原桌面实例继续可用。媒体音量回读为 0。新版从无进程状态点击三键布局播放，B 从 38 秒续播，下一首为 C，上一首回到 B。暂停后点击曲名打开 B 全屏页，仍为暂停。横向放到五格可见五键，循环从列表切到单曲，取消默认收藏后自定义分组保留 A 和 C。单测报告为 219 项、0 失败，常规与隔离 Debug 构建通过。

复核发现当前 provider 默认两行并只支持横向缩放。Android 9 Launcher 的四格实例已进入三键分支，五格才展示封面、循环与收藏。两个布局的按钮实际尺寸分别为 44 dp 和 40 dp，先前确认原型要求三键各为 48 dp。截图在本地 `build/widget-review-resize.png` 与 `build/widget-review-wide.png`。本次按审查任务记录结果，未修改现有 Android 小组件实现。

故障夹具延迟 3500 ms 后拒绝每首解析。此前快照为 B、2176 ms。连续点击桌面播放后本轮只观察到一次服务启动编号，不能证明系统实际传入了两条启动请求。超时结束后临时前台通知已移除，桌面显示失败可打开应用，但落盘快照已变为 A、0 ms。小组件的恢复播放沿用控制器的自动切下一首逻辑，原曲目和进度被后续失败尝试覆盖。预期恢复失败保留原快照，打开应用重试时仍定位 B。证据为 `build/widget-review-favorites-after.xml`、`build/widget-review-failure-snapshot.xml`、`build/widget-review-failure-terminal.txt` 和 `build/widget-review-failure.png`。

## 2026-12-12 隔离包重跑结果

包名 `com.xmusic.app.sessionverify`，Debug APK SHA-256 `BA6B41B5417AAE158A3DFDD2879A4DE05EC6CEC5BFCBCA3DF388873D8ADA122D`。Android 9 在媒体音量回读为 0 的条件下完成两条实际入口回归。

- 通知从后台接回：焦点辅助应用持续持有焦点并熄屏等待 65 秒。B 的暂停前后记录均为 83777 ms。释放焦点后，点击通知的播放按钮，系统回报 B 为播放状态、位置 83780 ms。再点通知主体，进入 B 的全屏播放页。文件为 `build/resume-api28-focus-start.txt`、`build/resume-api28-focus-end.txt`、`build/resume-api28-focus-resumed.txt` 和 `build/resume-api28-notification-detail.png`。
- 桌面小组件：Launcher 完成实际绑定。第一次 `am kill` 后系统重启了原媒体服务，系统停止空闲服务后再次 `am kill`，在点击前确认目标包没有进程。点击小组件播放创建新进程，B 从约 99.7 秒恢复。下一首切到 C，上一首回到 B。暂停后点曲名进入 B 的全屏页，系统会话保持暂停。文件为 `build/resume-api28-widget-pid.txt`、`build/resume-api28-widget-before.txt`、`build/resume-api28-widget-cold.txt`、`build/resume-api28-widget-next.txt`、`build/resume-api28-widget-previous.txt` 和 `build/resume-api28-widget-detail.txt`。本组桌面按钮坐标以 `build/resume-api28-widget-bound.png` 为准。
- Android 16：隔离 AVD 能启动，应用进入全屏页并读取本地快照，媒体音量回读为 0。进行起播和通知验证期间模拟器退出，ADB 设备失联。未获得新版成功起播或恢复状态。`build/resume-api36-emulator.log` 和 `build/resume-api36-playing-raw.txt` 保留该轮证据。新版前台准入和跨入口并发仍待补。

日期为 2026-12-12。基线为 `1b74132` 加当日工作区中尚未提交的系统播控与桌面小组件实现。用例使用三个可区分的本地合成曲目 A、B、C，按顺序播放并把 B 暂停在约 38 秒。每次起播前将媒体音量调到最低，核对系统回读。

## 新增逻辑证据

前三项使用现有假音频引擎和挂起式解析器。集成人统一运行全量单测和 Debug 构建并通过，`DefaultAudioPlayerControllerTest` 报告为 20 项、0 失败。此轮未运行 A 的设备用例。

| 用例 | 断言 |
| --- | --- |
| 系统暂停并保存断点 | 直接发出引擎暂停，绕过应用播放按钮。验证暂停立刻新增一次快照，包含整队列、B 的索引和刚取得的进度。新控制器读取快照后仍暂停，明确播放时才从断点准备 B。 |
| 系统直接恢复媒体项 | 应用采纳快照时先不装载或预置媒体。系统引擎发出播放状态后只预置一次 C，后续进度变更不重复预置，自动切歌后控制器同步到 C。 |
| 解析中的重复切换及失败重试 | 对 `togglePlayPause` 连发切换，验证未完成的恢复解析只发起一次。首次解析失败保留断点和错误，重试后在同一断点准备同一曲目。 |

集成人可单跑 `.\gradlew.bat :core:player:testDebugUnitTest --tests "*DefaultAudioPlayerControllerTest"`，再走项目构建门禁。上述用例适用于领域播控层，系统通知、桌面 Intent 和 Android 前台准入各有独立验收项。

### 桌面命令启动编号回归

Android 的 `stopSelf(startId)` 只接受最近一次启动编号。旧实现中，启动 41 进入挂起处理，启动 42 被合并，41 处理失败后仍以 41 请求停止，系统会保留已启动的服务。当前实现仍合并处理期间的小组件命令，并记录最新编号。无正在进行的播放时，处理完毕使用编号 42 清理。如果期间收到系统媒体等其他启动请求，本轮小组件处理不负责停止服务。 [Android Service API](https://developer.android.com/reference/android/app/Service#stopSelfResult(int))

`WidgetCommandStartsTest` 覆盖两条顺序及下一次请求能够重新接管。两项均通过，全量 210 项单测和 Debug 构建通过。单跑 `.\gradlew.bat :core:player:testDebugUnitTest --tests "*WidgetCommandStartsTest"`。服务生命周期与临时通知实际释放仍由下方矩阵复验。

## Android 待验矩阵

每项记录设备、系统版本、包名与基线，并针对合成数据保留开始前后会话状态。可用 `adb shell dumpsys media_session` 观察曲目、位置与暂停状态，用 `adb shell dumpsys activity services <测试包名>` 查看服务前台状态，用 `adb logcat -v threadtime` 核对服务、播放器和音频焦点的时间顺序。采样时去掉账号、地址和真实听歌数据。

| 场景 | 步骤与通过标准 | 现有证据与受阻项 |
| --- | --- | --- |
| 长暂停与持续焦点抢占 | 播放 B 并退到后台，用第三方播放（PLW110 分别用小汽音乐和第三方音乐应用），确认本应用变为暂停。锁屏等待至少 60 秒，不进入应用，直接点系统卡片播放。新版 Android 需核对服务已进入前台后才请求焦点，随后恢复 B 的进度且状态正确。另跑一次普通长暂停作对照。 | Android 9 旧记录覆盖独立焦点应用持续抢占超过 76 秒。API 35／36 实际服务准入、ColorOS、两款第三方独立复验待执行。 |
| 普通进程回收后的系统与桌面恢复 | 进入后台并暂停，普通回收后确认进程已退出。分别用小组件和系统提供的最近媒体卡起播。验证队列仍为 A、B、C，B 断点恢复，前后切歌正确。另行记录划掉最近任务及强制停止，两者由系统策略决定是否还有可用入口。 | 旧记录覆盖 Android 9 小组件回收后续播。新版 Android 系统最近媒体入口和整队列切歌仍待复验。 |
| 冷暖页面跳转与空队列 | 在应用停在其他页及普通回收后，分别点通知主体、小组件封面和歌名。存在 B 时打开它的全屏页，点击本身不应起播；无快照时打开首页。 | Android 9 旧记录验证了现有曲目的通知与小组件跳转。冷暖组合、空队列和新版 Android 待补。 |
| 请求失败、重复指令与临时通知释放 | 在测试包中用延迟和失败的合成解析，让旧桌面按钮仍可触发快速重复点击。确认请求状态与体验一致，拒绝启动时显示打开应用的入口。检查成功后正式媒体通知接管，失败或取消后临时通知清理。 | 静态审查显示冷恢复及桌面命令进处理分支前先尝试前台，暖恢复在 Android 15 起先请求更新前台通知，再调用实际播放；系统是否批准与焦点请求的时间关系待查日志。 |

## 需补设备证据的复现线索

- **桌面命令处理期间的第二条命令**。在隔离包用延迟后失败的合成解析触发播放，挂起时用同一旧按钮再次发送播放。确认只有一次解析、无在途播放时服务和临时通知退出、再次点击能发起新请求。插入系统媒体启动时，确认桌面任务结束后系统请求仍能完成。后发暂停是否要打断挂起解析仍需明确交互契约。
- **相同快照并发恢复**。Media3 的 `onSetMediaItems` 最近项和 `onPlaybackResumption` 都能触发同一个恢复提供者，但前者可只设置媒体项，后者可能承接明确的播放动作。应用比较快照值，值相同的两条请求可能都通过检查。先用挂起的合成解析，在同一入口重复发起，再交叉发起最近项设置和系统播放。逐一放行，并补只取消一路、一路失败的顺序。记录每次提供者调用、媒体项加载、播放状态、位置和临时通知，确认是否重复装载或回退。设备观察前保留两个入口的现有语义。

## 隔离模拟器复跑准备

1. 按 [隔离包与合成音频准备](CANDIDATE_REGRESSION.md) 安装和注入数据。需要固定 B 的 38 秒断点时，先停止隔离包，再把生成偏好中的 `"currentIndex":0,"positionMs":12500` 替换为 `"currentIndex":1,"positionMs":38000`，保留 A、B、C 整队列。启动一次后从应用核对曲目和当前时间。
2. 启动器中长按桌面空白处，打开 Widgets，拖出 XMusic 小组件。保存桌面截图并以 `adb shell dumpsys appwidget` 记录真实绑定。测试从小组件的曲目信息和播放按钮分别进入。通知用 `adb shell cmd statusbar expand-notifications` 展开，先截图识别曲目名称，再点击对应通知的主体或播放按钮。每次播放前设媒体音量为 0 并回读。
3. 回收场景先暂停，再回桌面并执行 `adb shell am kill com.xmusic.app.sessionverify`。仅在 `adb shell pidof com.xmusic.app.sessionverify` 回传为空后记录为进程回收，再触发桌面或系统入口。如果进程仍在，将样本标记为暖恢复。另用调试包的 `run-as` 读取 `shared_prefs/xmusic_user_prefs.xml` 的 `playback_snapshot` 检查实际队列和索引。会话投影的队列条数有平台限制。
4. 失败场景在隔离夹具中断开本地音频服务或使用延迟失败的合成解析，保存完整的 `dumpsys media_session`、`dumpsys activity services com.xmusic.app.sessionverify` 和通知记录。确认没有继续播放，临时服务通知释放后回到可打开当前播放页的状态。恢复服务后从真实入口重试，比较曲目和断点。重复点击需注明第二次点按时控件是否仍可触发。

ADB 命令加 `-s <模拟器序列号>`。会话断言直接读取完整 dumpsys 文件，能识别其他包的同名曲目并隔离会话。

```powershell
python scripts/check_playback_session.py --self-test
adb -s <模拟器> shell dumpsys media_session > build/widget-resumed.txt
python scripts/check_playback_session.py build/widget-resumed.txt --track "播控合成音 B" --state playing --min-ms 38000 --max-ms 47000
```

## 双形态桌面小组件

2026-12-12，4×1 与 4×2 独立注册，按实例读取启动器尺寸。4×1 宽不足 300 dp 且高至少 66 dp 时标题置顶，更矮时优先保留五键，标题可能被截断。五个 48 dp 点击区需要至少 240 dp 宽。4×2 在 Android 12 及以上动态调整封面，低版本使用 80 dp 基准。452×190 为模拟尺寸。

1. 执行 `.\gradlew.bat testDebugUnitTest :composeApp:assembleDebug` 和 `.\gradlew.bat -I scripts/candidate-verify.init.gradle :composeApp:assembleDebug`。只对隔离模拟器操作。启动 `node scripts/candidate-fixture.cjs`，按本地脚本 `build/seed-resume-device.ps1 -Device emulator-5588 -Install -Open` 植入 B 的 38 秒断点，先确认媒体流为 0。
2. 在桌面分别添加两种组件。当前工作区另有临时宿主，可在 build/widget-host 运行 run.ps1 重测布局，依赖本机 SDK 和模拟器。该脚本会安装临时包并授予绑定权限。测试 452×69、452×190、250×72、250×170，再删除首个实例并把大卡改为 340×178。日志 result.txt 先后记录 20、15 个 48×48 dp 按钮。452 宽超出模拟器屏幕，仅检查布局测量。UI 树导出失败后用宿主日志与截图核对。
3. 实测循环和收藏同步，4×2 从 B 38000 ms 播放，4×1 暂停，下一首 C、上一首 B。截图在 build/widget-host/native.png 与 playing.png。结束撤销 local.xmusic.preview 的 appwidget 绑定权限，卸载临时宿主及 com.xmusic.app.sessionverify，移除本轮 tcp:38742 反向映射，停止合成服务。上述 build 文件为本地临时产物，新工作区可用 Launcher 手工添加代替宿主。
4. 真机仍需核对实际占格、长标题省略、封面切换和 TalkBack。未在真机安装或播放。

## 统一播控底层回归

2026-12-12，在 Android 9 x86_64 模拟器使用 `com.xmusic.app.sessionverify`、本地合成音频和真实 Launcher 绑定的 4×1，媒体音量回读为 0。未覆盖用户真机。隔离包、合成音频服务和本次端口映射已清理。

- 普通回收后确认无进程，点击主键，系统媒体会话显示 A 起播位置 12500 ms。播放中对隔离包执行强停，点击桌面原按钮一次，A 从 22226 ms 续播，再按桌面下一首切到 B。这只验证系统仍投递点击时的处理，不代表进程死亡瞬间能刷新视图。
- 桌面切换单曲循环，预置由 B 换成 A。实际点击通知栏下一首，系统会话和小组件均切到 B。桌面暂停后断点与单曲循环模式已写盘。取消 A 的默认收藏，其他分组中的 A 和另一平台的同 ID 曲目保留。
- 使用新曲目 ID 和拒绝解析的合成脚本，恢复失败后仍为 A、12500 ms，临时前台退出，桌面恢复原有五键。换回成功脚本，冷启动可续播。
- 单测覆盖初始化及解析共用时限、超时后丢弃旧任务、后发播放接管、模式预置替换和过期收藏事件。4×2 本轮未单独复测。
- 单独使用 `adb shell media dispatch next` 时，API 28 的 Media3 兼容层因调用包名为空抛出 `IllegalArgumentException`，堆栈位于 `MediaSessionLegacyStub.onMediaButtonEvent`，未进入应用切歌回调。该模拟指令仍失败，已改用实际通知栏按钮验证，实体耳机待验。

## 冷启动脚本与进程回收

2026-12-13，Android 16 API 36 只读模拟器，真实 Launcher 绑定 4×1，独立测试包和本地合成音频，媒体音量为零。实际反馈设备和用户脚本未参与复现。

1. 使用未缓存的歌曲 ID，首次让脚本初始化抛错。保留进程和启用 ID，将脚本换回正常夹具后再次点击。修复前同一进程两次都报尚未初始化，修复后首次失败回到暂停，同一进程第二次加载成功并从 12500 ms 播放。脚本就绪取决于当前会话与激活项匹配，不能用读过配置代替。
2. 播放期间结束隔离进程，系统重建服务时桌面回到播放图标。另让脚本的播放链接请求一直挂起，在加载阶段终止进程并恢复正常脚本。确认无进程后点击旧视图主键一次，起播位置 27012 ms。
3. 重复加载中终止进程且不点击，约 30 秒后系统投递非唤醒校正广播，桌面恢复可用，未启动播放服务。加载中和播放中分别按 30、60 秒申请非精确检查，系统可延后投递。系统设置强停会限制广播和点击，不保证自动恢复。
4. 完整单测、Debug 构建、隔离版构建和 ARM64 APK 签名校验通过。模拟器及临时本地服务已关闭。

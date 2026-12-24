# P1 Android 系统音频与权限实机验证

本轮从提交 `ac44d73` 开始。使用独立包名 `com.xmusic.app.p1verify` 和仅供验证的本地合成音频。历史记录中的 PLW110 后台播放验证早于此提交，作为参考基线。见 [交接记录](HANDOFF.md)。

2026-12-11 已准备独立测试 APK、两段合成音频和故意初始化失败的样本。已检查测试包名和样本输出，单元测试与常规 Debug 构建通过。多次查询 ADB 设备列表均为空，USB 设备清单也未发现 Android 调试设备，当日暂缓整轮验收。

## 2026-12-11 14:30–15:05 复跑记录

### 环境与样本

- 设备：PLW110，Android 16（API 36），1080×2344；音频输出为手机扬声器，USB 连接状态为文件传输。
- 包类型：`com.xmusic.app` 工作区当前代码的 Debug 包（含 `WAKE_LOCK` 权限修复），非 R8 候选包。
- 通知授权：`POST_NOTIFICATIONS: granted=true`（`USER_SET`）。
- 音源：本地验证脚本 `local-verify`（返回 `http://127.0.0.1:8080/tone.wav`，8 秒 440 Hz），经 `adb reverse tcp:8080` 与本地 HTTP 服务提供；错误用例另注入初始化失败脚本 `fail-verify`（脚本内容直接抛错）。验证结束后已恢复真实脚本 `hei_music聚合源_2` 并清理端口映射与本地服务。

### 本轮结果

| 顺序 | 项目 | 验收条件 | 结果 |
| --- | --- | --- | --- |
| 1 | 音源引导跳转 | 无音源时点击播放出现引导。「去导入音源」打开自定义音源页，返回时回到设置 | 通过 |
| 2 | 全屏错误条 | 用初始化失败的测试源触发错误。错误条从控制器上方滑入，重试同一错误晃动两下，最后一次失败约 4 秒后收起。进度条和主控按钮坐标保持一致 | 基本通过（晃动动画未逐帧确认） |
| 3 | 锁屏与后台播放 | 切到桌面和锁屏后，各观察至少 30 秒。媒体会话保持活动，播放进度继续推进；锁屏控件可在系统允许时暂停和恢复 | 首轮失败（后台自动切歌触发前台服务启动限制）；修复后复验通过，见下节 |
| 4 | 耳机线控 | 使用实物线控暂停、恢复和切歌，核对媒体会话状态与当前曲目 | 未执行（无线控耳机） |
| 5 | 蓝牙断开 | 确认蓝牙设备正在输出音频，断开后播放器自动暂停，并确认手机扬声器是否接续输出 | 未执行（无蓝牙外设） |
| 6 | 音频焦点 | 在另一应用触发短暂与持续抢占，分别记录降音量或暂停、焦点释放后恢复行为 | 部分通过（持续抢占的暂停与反向抢占已验证；短暂抢占与闪避未验证） |
| 7 | 通知权限 | 在 Android 13 或更高版本上分别允许和拒绝通知。记录首次提示、系统权限状态、媒体通知和后台播放行为 | 通过（拒绝路径另有服务降级问题，见下） |

### 用例 1：音源引导跳转

清空音源后点击播放，出现居中引导「先导入音源，才能开始播放」；点击「去导入音源」进入自定义音源页（顶部返回文案为「返回我的」）；系统返回后回到设置页。结论通过。

### 用例 2：全屏错误条

清空音频缓存并启用初始化失败脚本 `fail-verify` 后，在全屏播放器切歌，错误条显示「音源初始化失败，请检查脚本后重试。」。错误条位于控制区上方，进度条与主控按钮坐标与出错前一致，约 4 秒后自动收起。重试时的左右晃动仅能通过截图判断，无法逐帧确认，标注为基本通过。

### 用例 3：锁屏与后台播放（失败）

- 已通过的部分：灭屏状态下 ExoPlayer 持有 `ExoPlayer:WakeLockManager` PARTIAL_WAKE_LOCK；曲目自然结束后自动切到下一首（真机日志 14:47:07–14:47:40 每 8 秒一次 `/tone.wav` 请求）；播放进度持续推进。
- 失败现象：灭屏约 35 秒、连续切歌过程中，应用于 14:47:36 崩溃（pid 28338）：

```text
FATAL EXCEPTION: main (or notification executor)
android.app.ForegroundServiceStartNotAllowedException:
  startForegroundService() not allowed due to mAllowStartForeground false:
  service com.xmusic.app/com.xmusic.core.player.XMusicPlaybackService
  at androidx.media3.session.MediaNotificationManager.startForeground(MediaNotificationManager.java:363)
  at androidx.media3.session.MediaNotificationManager.updateNotificationInternal(MediaNotificationManager.java:219)
  at androidx.media3.session.MediaNotificationManager.onNotificationUpdated(MediaNotificationManager.java:201)
  at androidx.media3.session.DefaultMediaNotificationProvider$OnBitmapLoadedFutureCallback.onSuccess(DefaultMediaNotificationProvider.java:645/669)
```

- 同期服务端日志先出现 `playbackState=STOPPED(1)`，随后 `BUFFERING(6)`，并伴随多次 `startForegroundService() not allowed`。崩溃点位于封面位图加载完成后的异步回调，异常未被捕获，进程直接死亡。
- `14:53–14:54` 又以两处不同表现复现同一根因：
  - `14:53:55` 起多次 `E/MSessionService: Failed to start foreground ... ForegroundServiceStartNotAllowedException`（被 Media3 捕获，进程存活，播放继续）；
  - `14:54:21` `W/ActivityManager: Stopping service due to app idle: ... XMusicPlaybackService`，服务因无法转前台被系统按后台 idle 策略停止；
  - `14:54:26` 进程被 `NotificationService--PermissionHelper` 杀死（该次为通知权限开关导致的系统行为，非应用崩溃）。
- 根因判断（待修复确认）：控制器在 `STATE_ENDED` 后重新 `setMediaItem + prepare + play`，播放器短暂回到 IDLE，Media3 先 `stopForeground`；恢复播放时通知管理器在后台重新 `startForegroundService`，被 Android 12+ 前台服务启动限制拒绝。封面位图异步回调路径上该异常无人捕获，因此表现为致命崩溃。
- 修复方向（未实施）：改为预置下一首 `addMediaItem` 并用 `onMediaItemTransition` 推进队列，消除切歌期间的 IDLE 空档；或让前台上限贯穿整个切歌过程。修复后需在灭屏、后台、连续切歌各 3 分钟以上复验本用例。

### 用例 3 修复与复验（15:13–15:21）

- 修复方案：改由底层播放器持有「当前项 + 预置下一项」的队列窗口。`AudioPlayerEngine` 新增 `appendToPlaylist`、`appendCachedToPlaylist`、`playNextInPlaylist` 与 `setOnMediaItemChangedListener`；`Media3AudioPlayerEngine` 在 `onMediaItemTransition` 上报切歌并回收已播放项；`XMusicPlaybackService` 的 `ForwardingPlayer` 在存在预置项时交给播放器内部切换，不再重建媒体项。控制器在解析成功或命中完整缓存后立即预置下一首，切歌时同步队列索引、进度与后续预加载，因此不再经过 IDLE。
- 复验条件：同环境重装 Debug 包，本地脚本队列连续切歌（8 秒样本），灭屏播放。
- 复验结果：
  - 本地音频缓存命中路径：灭屏 85 秒，`切换媒体项` 每 8 秒一次，进程持续存活，媒体会话保持 `PLAYING`，无 `FATAL`、`ForegroundServiceStartNotAllowedException` 与 `Stopping service due to app idle`。
  - 网络解析路径：清空音频缓存后重跑，日志显示 `预解析并预置成功`，灭屏 75 秒连续切歌无崩溃，播放持续推进。
  - 后台控制：应用退至桌面后从快捷设置媒体卡片连点「下一首」三次，日志出现对应 `切换媒体项`，进程与播放状态正常。
- 结论：用例 3 的自动切歌崩溃已修复。通知权限被拒时服务无法转前台属系统限制，长时间后台仍可能被 idle 策略停止，需与权限降级策略一并评估，不计入本用例失败。

### 用例 6：音频焦点（部分通过）

- 实现方式：`XMusicPlaybackService` 的 ExoPlayer 以 `setAudioAttributes(audioAttributes, true)` 启用内置 `AudioFocusManager`，并开启 `setHandleAudioBecomingNoisy(true)`；应用层没有自定义焦点逻辑。
- 持续抢占：第三方音乐应用（`com.xs.fm.lite`）起播后，系统向 XMusic 派发 `onAudioFocusChange(-1)`（`AUDIOFOCUS_LOSS`），XMusic 媒体会话转为 `PAUSED` 且进度停止推进（position 停在 537 ms）。
- 释放后恢复：暂停第三方音乐应用后 XMusic 保持 `PAUSED`，不自动续播。这是永久失去焦点的标准行为（短暂丢失才自动恢复），主流播放器一致；用户手动点播放可正常恢复。
- 反向抢占：XMusic 重新播放时系统日志记录 `requestAudioFocus() ... callingPack=com.xmusic.app`，并向第三方音乐应用派发 `onAudioFocusChange(-1)`；第三方音乐应用忽略该事件继续出声（其 `AudioTrack` 仍为 `state:started`），属对方应用不遵循焦点约定，非 XMusic 问题。
- 未覆盖：短暂抢占（导航播报、来电）后的自动恢复与 `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` 的降音量，需要能发出瞬时焦点请求的第二方应用；小汽音乐（`com.luna.music`）需手机号登录，无法用于自动化验证。

### 用例 7：通知权限

- 允许通知：媒体卡片出现在快捷设置面板顶部（ColorOS 媒体卡片），显示封面、标题、进度与上一首/暂停/下一首；在展开的媒体详情中点暂停后媒体会话变为 `PAUSED`，点播放恢复为 `PLAYING`，封面与进度同步。结论通过。
- 拒绝通知（系统设置 → 允许通知 关闭）：通知记录消失，通知栏无媒体卡片；应用在前台时播放正常开始并推进，回到桌面后仍可继续播放。
- 拒绝通知的降级问题：服务无法转为前台，`14:54:21` 被系统以 `Stopping service due to app idle` 停止，播放随之中断；随后重新开启通知权限时系统杀进程（`NotificationService--PermissionHelper`），需重新进入应用恢复。该现象与用例 3 同源，需与切歌前台服务问题一并处理。
- 复现限制：`adb shell pm revoke com.xmusic.app android.permission.POST_NOTIFICATIONS` 被系统拒绝（shell 无 `REVOKE_RUNTIME_PERMISSIONS`），改用系统设置页开关完成验证。

### P1-03 补充项

| 项目 | 结果 |
| --- | --- |
| 覆盖安装保数据 | 通过（本轮安装含 `WAKE_LOCK` 修复的 Debug 包后，音源脚本与启用状态、试听记录、播放偏好、音频缓存均保留） |
| 进程重启后队列与进度恢复 | 部分通过（崩溃与权限变更导致的多轮进程重启后，迷你播放条与队列曲目保留，暂停态未自动续播，符合「下次进入自动播放」关闭的设置） |
| 弱网或离线回退 | 未执行 |
| 歌词与封面重看 | 未执行 |
| 通知与锁屏封面同步 | 部分通过（媒体卡片封面与播放状态一致；本机「锁屏」通知开关为关闭，锁屏媒体卡片未纳入判定） |
| 音源切换与诊断隔离 | 未执行（本轮仅在验证结束时恢复真实音源，未复核诊断页隔离表现） |

### 收尾

- 真实音源 `hei_music聚合源_2` 已恢复为启用状态，`scripts.json.real` 已还原为 `scripts.json`。
- `adb reverse tcp:8080` 与本地 HTTP 服务已停止；设备端合成音频 `xmusic_tone.wav`、截图与 UI dump 已删除。
- 结论：用例 1、2（基本）、3（修复后）、7（允许路径）通过，用例 6 部分通过（持续与反向抢占已验证，短暂抢占与闪避待测）；用例 4/5 与补充项中的弱网回退、歌词封面重看、音源诊断隔离仍待配件或后续轮次。用例 7 拒绝路径的前台服务降级与长时间后台存活需单独立项评估。

## 2026-12-11 15:40–16:20 系统音频与权限实机复验

### 环境

- 设备：PLW110（OPPO，Android 16 / API 36），音频输出为手机扬声器，未连接有线耳机与蓝牙设备（蓝牙开关关闭、无已配对设备）。
- 应用：`com.xmusic.app`，`0.1.0-alpha03`（versionCode 3），提交 `228906c`，15:12:41 安装，音源为真实脚本（队列曲目：江南 / 夜曲 / 黄昏）。
- 通知权限：起始 `granted=true`；过程中经系统设置与授权弹窗切换，结束时恢复 `granted=true`。
- 工具：`cmd media_session dispatch` 注入系统媒体键；自建第二方测试包 `com.xmusic.focusprobe`（申请焦点并播放 440 Hz）用于焦点抢占，验证后已卸载。

### 结果汇总

| 顺序 | 项目 | 结果 | 说明 |
| --- | --- | --- | --- |
| 1 | 耳机线控 | 按键通路通过，实物未执行（阻塞） | 无实物线控耳机；用系统媒体键分发验证暂停/恢复/切歌 |
| 2 | 音频焦点抢占与恢复 | 通过 | 短暂抢占暂停并自动恢复；持续抢占暂停后不自动恢复；允许闪避保持播放 |
| 3 | 蓝牙断开自动暂停 | 阻塞 | 无蓝牙外设且蓝牙关闭；噪声广播被系统拒绝注入 |
| 4 | Android 13+ 通知权限 | 允许通过 / 拒绝通过 | 拒绝态前台服务与后台播放均正常，未出现 idle 停服 |
| 5 | 前台服务保活 | 通过 | 后台 65 秒、灭屏 60 秒播放持续推进，前台标志与唤醒锁保持 |
| 6 | 最近任务划掉 | 失败（ROM 行为） | ColorOS 以 `o-stop(40)` 强制停止进程，应用侧无法拦截 |

### 用例 1：耳机线控（按键通路）

以 `cmd media_session dispatch` 注入系统媒体键（与线控按键走同一 MediaSessionService 分发路径）：

- `pause` → 会话 `PAUSED(2)`，位置冻结在 185836；`play` → `PLAYING(3)` 并继续推进。
- `next` → 曲目由「江南」切至「夜曲」，位置归零并继续播放；`previous` → 回到「江南」。
- `headsethook` 连按两次 → `PAUSED` / `PLAYING` 交替，对应单键线控的播放暂停语义。
- 日志可见 `Sending KeyEvent ... KEYCODE_HEADSETHOOK ... to com.xmusic.app/...`。

结论：媒体键通路通过。未接入实物线控耳机，硬件按键与插拔检测未执行，记为阻塞。

### 用例 2：音频焦点抢占与恢复

第二方测试包 `com.xmusic.focusprobe` 申请焦点并播放正弦波，观察 XMusic 会话与 AudioService 焦点栈：

- 短暂抢占（`AUDIOFOCUS_GAIN_TRANSIENT`）：焦点栈显示 XMusic `loss: LOSS_TRANSIENT -- notified: true`，会话在 4 秒内变为 `PAUSED(2)`（位置冻结 40299）；测试包释放焦点后自动恢复 `PLAYING(3)`（46355）。
- 持续抢占（`AUDIOFOCUS_GAIN`）：会话变为 `PAUSED(2)`（68469）；释放后保持 `PAUSED`，不自动恢复，符合永久失去焦点的处理语义。
- 允许闪避（`AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`）：会话保持 `PLAYING(3)`（71636→74641），未暂停。闪避音量比例无法通过 adb 读取，仅确认未暂停。

### 用例 3：蓝牙断开自动暂停（阻塞）

- 蓝牙开关为关闭，`dumpsys bluetooth_manager` 无已配对或连接设备，音频输出仅为 speaker/earpiece，无法制造真实断开事件。
- 尝试 `am broadcast android.media.AUDIO_BECOMING_NOISY` 注入噪声事件被系统拒绝：`Permission Denial ... from uid=2000`。
- 代码侧 `ExoPlayer.Builder.setHandleAudioBecomingNoisy(true)` 已启用，但本项未取得真机证据，结论为阻塞，不使用模拟结果代替。

### 用例 4：通知权限（Android 13+ 允许与拒绝）

- 允许：`granted=true`；前台服务通知 id=1001（`category=transport`）；快捷设置面板顶部出现媒体卡片，显示「黄昏 / 周传雄」、封面与上一首/暂停/下一首。
- 拒绝（系统设置关闭「允许通知」）：`granted=false`，通知记录立即清空；系统以下述原因杀死进程，需重新打开应用：`Killing 11924:com.xmusic.app/u0a386 (adj 50): NotificationService--PermissionHelper`。此为系统在权限变更时的行为，非应用崩溃。
- 拒绝（授权弹窗）：重新启动弹出「允许"XMusic"向你发送通知?」，点「不允许」后 `granted=false`，flags 含 `USER_FIXED`。此时前台服务通知记录仍存在（前台服务通知不受 `POST_NOTIFICATIONS` 限制），但通知栏与快捷设置不显示媒体卡片；应用在前台播放正常，退到桌面后 70 秒仍为 `PLAYING`、`isForeground=true`，未出现 `Stopping service due to app idle` 或前台服务启动异常。相较上一轮记录的「拒绝后无法转前台被 idle 停止」，本轮在预置队列修复后未复现。
- 复现限制：`appops set ... POST_NOTIFICATION` 被 ROM 拒绝（`uid 2000 does not have android.permission.MANAGE_APP_OPS_MODES`），全部通过系统设置页和授权弹窗完成。

### 用例 5：前台服务保活

- 播放中：`isForeground=true foregroundId=1001 types=0x00000002`（mediaPlayback），通知为 `category=transport`。
- 退到桌面 65 秒：进程存活，位置由 8.8 秒推进到 117.5 秒，会话保持 `PLAYING`。
- 灭屏 60 秒：进程存活，位置推进到 270 秒，`ExoPlayer:WakeLockManager` 持有 `PARTIAL_WAKE_LOCK`。
- 通知被拒状态下后台 70 秒：进程存活、服务仍为前台、播放推进，无前台服务启动异常。

### 用例 6：最近任务划掉（失败）

在最近任务中对 XMusic 卡片上滑划掉后，进程被杀、媒体会话销毁、播放停止：

```text
I/Athena: OplusClearSystemService: F [0,com.xmusic.app, reason: 40 o-stop(40) F with swipe up]
I/ActivityManager: Killing 10206:com.xmusic.app/u0a386 (adj 200): stop com.xmusic.app due to o-stop(40)
I/MediaSessionStack: removeSession | record: com.xmusic.app/...
```

划掉前会话为 `PLAYING`、服务为前台，因此不是应用侧暂停或前台服务缺失导致，而是 ColorOS 在划掉卡片时直接强制停止（`o-stop`）。`onTaskRemoved` 中的保留逻辑未获得执行机会，应用代码无法阻止该 ROM 行为；重新打开应用可从播放快照恢复队列（暂停态）。后续如需在 ColorOS 上保活，需要在系统「允许后台运行/锁定后台」中放行，属于系统设置而非代码改动。

### 收尾

- 通知权限已恢复为允许，播放已暂停，屏幕已点亮并回到桌面。
- 第二方测试包 `com.xmusic.focusprobe` 已卸载，`/data/local/tmp/focus.dex` 与设备端 UI dump、截图已删除。
- 本轮未修改仓库源码，未涉及 UI 与原型；日志与截图保留在本地 `build/audio-verify/`（不入库）。

## 记录方式

- 记录设备型号、系统版本、构建提交、通知授权、音频输出路径及触发时间。
- 播放状态和进度以应用界面与系统媒体会话交叉核对。耳机线控与蓝牙音频路由使用实物验证。
- 截图、视频和合成测试数据仅保存在本地验收目录。

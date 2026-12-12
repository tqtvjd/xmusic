# B · P2-03 歌词偏移验收

## 2026-12-12 PLW110 真机验证（方案乙）

安装 `composeApp/build/outputs/apk/debug/composeApp-debug.apk`（构建于 16:47，覆盖安装保留原有队列与歌词缓存），媒体音量置 0 后逐项操作。歌词数据来自设备既有缓存：`wy:wy_1334270252`（谢谢一辈子，首行 0 秒，54 行）与 `wy:wy_3460136668`（二十几，首行 1.86 秒，68 行）。

| 验收点 | 结果 | 证据 |
| --- | --- | --- |
| 首行 0 秒曲目上「−」不再置灰 | PASS | 浮层读数为 `0.0 s`，提示为「±0.5s 步进 · 范围 ±10s」，减号 `enabled=true`。`build/plw110-05-popup0.png` |
| 首行 0 秒曲目负向可到 −10.0 s 并置灰 | PASS | 连点 20 次后读数 `−10.0 s`，减号 `enabled=false`，加号仍可用。`build/plw110-06-minus10.png` |
| −10s 下点击首行跳回 0 且高亮首行 | PASS | 进度 `00:00`，首行「作词 : 李安修」高亮；偏移入口描述回读「当前 −10.0 s」。`build/plw110-09-tap-first-line-real.png` |
| 显示时刻为负的行点击后同样高亮该行 | PASS | −10s 下点击「配唱制作人：赵佳霖」（显示时刻 −7s），进度 `00:00` 且该行成为高亮行。`build/plw110-08-tap-first-line.png` |
| 正向 +0.5 步进 | PASS | 归零后点一次加号，读数 `+0.5 s`。`build/plw110-10-plus0.5.png` |
| 正向 +10s 上限与置灰 | PASS | 连点至 `+10.0 s`，加号 `enabled=false`，减号仍可用。`build/plw110-11-plus10.png` |
| 首行非 0 秒曲目负向不再被首行钳制 | PASS | 二十几（首行 1.86 秒）连点减号到 `−10.0 s`，按方案甲会在 −1.5 s 处停住。`build/plw110-18-trackB-minus10.png` |
| 首行非 0 秒曲目在 −10s 下点击首行 | PASS | 进度 `00:00`，首行「作词 Lyrics：魏铼」高亮。`build/plw110-20-trackB-first-line.png` |
| 播放越过下一行后交回播放推导 | PASS | 播放中点「只是被命运使绊」后该行接管高亮（00:17）；播放 5 秒后高亮移到「这都是磨难不是过得惨」（00:22）。`build/plw110-23-pin-playing.png`、`build/plw110-24-release-after-play.png` |
| 调整偏移与切歌结束接管 | 逻辑测试 | `PlayerViewModelTest` 的「点击接管期间调整偏移会结束接管」「切歌会清除点击接管」。 |

本轮验证结束后删除设备上的 `xmusic_lyric_offsets.xml`，避免把验收用的 ±10 秒读数留在真机。

## 复跑方式

在设备已有的歌词缓存上打开全屏播放页，点歌词预览切到歌词页，再点标题行「调节」图标打开浮层。命令 `adb -s <序列号> shell uiautomator dump /sdcard/ui.xml` 可回读读数、提示文案与按钮 `enabled` 状态；截图用 `adb shell screencap -p /sdcard/xm.png` 后 `adb pull`。`PlayerViewModelTest` 覆盖偏移持久化、点击接管区间与接管结束三类行为。

## 历史记录（方案甲，已作废）

2026-12-12 早期曾在 Android 9（API 28）模拟器与隔离 Debug 包 `com.xmusic.app.sessionverify` 上验证「负向下限 = max(−10s, −首行时间)」的方案甲。该方案已被方案乙取代：负方向与正方向同为 ±10 秒自由可调，上述模拟器结论不再适用。

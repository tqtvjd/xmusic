# D · 首启、音源、搜索、播放与恢复的无障碍审查

2026-12-12 用户确认播放控件原型，已同步 Android 全屏播放页。下表保留改动前审查记录，当前实现和验收见文末。真机 TalkBack 的朗读、焦点和手势统一留到设备专项。

2026-12-12，基线为 `1b74132` 加同日工作区。以下来自源码静态审查，暂未观察实际 TalkBack 节点、朗读和触控尺寸。优先级表示修复或复测顺序，实际严重性以设备复现为准。

| 优先级 | 场景与源码证据 | 预期 |
| --- | --- | --- |
| 高 | **纯读屏无法操作进度。** 播放进度画布仅绑定点击与横拖的指针回调。同一列的当前时间与总时长是独立文本，画布未暴露范围、当前值或调整动作。[PlayerControlsSection.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerControlsSection.kt#L76) | 播放进度能获取焦点，读出当前时间和总时长，并通过读屏调整。未知时长时明确状态和动作是否可用。调整结果与现有指针操作一致。 |
| 高 | **首启大字体下协议正文区域可能过小。** 顶部留白固定，正文独占滚动且仅占剩余高度，外部的品牌区与固定高度按钮从同一列扣除。先复现正文和同意、拒绝三者是否仍可操作。[AgreementScreen.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/ui/AgreementScreen.kt#L87) | 放大字体并缩小可用高度后，协议仍可浏览到底，两个决策按钮始终可达，完整文案不裁切。 |
| 中 | **搜索字段没有明确输入标签。** 提示作为相邻节点出现且只在空字段显示，`BasicTextField` 自身没有设置稳定标签。搜索行固定 46 dp、平台入口固定 34 dp，真实命中区域待量测。[SearchScreen.kt](../feature/search/src/commonMain/kotlin/com/xmusic/feature/search/SearchScreen.kt#L128) · [输入区](../feature/search/src/commonMain/kotlin/com/xmusic/feature/search/SearchScreen.kt#L212) | 有无输入都能识别编辑框用途。平台入口播报当前选择，打开与关闭弹层能回到合理焦点，清除及搜索能独立激活。 |
| 中 | **音源激活有两个绑定同一动作的焦点候选。** 整张脚本卡和内部“设为当前”都调用 `onActivate`；需确认合并后 TalkBack 是否会重复停靠，以及加载、启用、失败状态的更新是否能通过焦点感知。[SourceScreen.kt](../feature/source/src/commonMain/kotlin/com/xmusic/feature/source/SourceScreen.kt#L372) · [激活与诊断入口](../feature/source/src/commonMain/kotlin/com/xmusic/feature/source/SourceScreen.kt#L428) | 同一激活动作易识别且只需一次停靠。选中状态可辨，删除和诊断仍有独立焦点。导入失败后文本可被读到，重试入口紧邻错误。 |
| 中 | **播放模式缺少当前模式。** 按钮会根据状态切换图标，读屏描述固定为“播放模式”。全屏和迷你播放的播放／暂停描述已随状态改变，缓冲、暂停与错误的反馈仍需实机核对。[PlayerControlsSection.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerControlsSection.kt#L173) · [MiniPlayerBar.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/MiniPlayerBar.kt#L172) | 读屏能区分顺序、随机、列表循环等当前模式，切换后得到状态反馈。播放、暂停、缓冲和失败的可用动作与实际播放一致。 |
| 中 | **恢复卡片有重复焦点及禁用状态风险。** RemoteViews 给父级、封面、歌名和副标题绑定相同跳转。控件不可用时撤销点击并降透明度，桌面启动器是否播报不可用有待确认。[PlaybackWidgetProvider.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/widget/PlaybackWidgetProvider.kt#L151) | 同一首歌的详情跳转有一个清晰的焦点，触碰封面和歌名仍能进入详情。空队列及恢复失败时，朗读能区分有效入口与不可用的传输按钮。 |

## 可复跑的设备验收

使用隔离测试包与允许的合成音频和音源夹具，媒体音量设到最低并核对回读。分别运行默认字号及最大字号（记录实际字号比例）、默认及较大的显示大小，以及至少一个有效宽度约 320 dp 的窄屏场景。对焦点和朗读使用设备 TalkBack，截图观察布局和裁切。录屏或语义树使用脱敏数据并注明设备、系统、包名、字号、有效宽度和通过项。

1. **首启**：清理隔离测试包的数据，启动后用逐项滑动浏览协议标题、正文和决策按钮。先测拒绝并退出，再重开验证同意后能进入主界面。大字／窄屏下确认正文能够滚动到末尾，两个按钮完整且可用。
2. **音源**：在空配置下尝试播放，依次确认取消、前往导入两个动作及退出弹窗时的焦点。进入音源页并使用合成夹具，分别走一次成功和失败的导入路径。验证能找到激活、删除和诊断，记录加载与失败时的实际朗读和焦点停靠次数。
3. **搜索**：逐项滑动到平台、输入框、搜索按钮和结果。先不输入，再输入并清除一个词，记录字段在两个状态中的名称。通过弹层选平台，验证选中项与退出焦点。搜索历史和可重试错误各走一次，大字时平台与编辑框不遮盖搜索动作。
4. **播放**：从迷你条打开全屏，核对播放、暂停、缓冲、上一首、下一首、播放模式及队列。用 TalkBack 调整进度并观察媒体状态。大字／窄屏下核对迷你条、全屏控制、音质与歌词偏移弹窗能完整操作。测相邻点击目标的实际区域，重点检查源码中视觉尺寸低于 48 dp 的自定义目标。
5. **恢复**：按 [系统播控回归](PLAYBACK_REGRESSION.md#android-待验矩阵) 生成暂停和普通回收场景。用 TalkBack 从通知或桌面小组件完成续播、打开当前详情与返回。记录恢复中、恢复失败、空队列和正常播放四种状态的实际朗读，并检查是否重复停靠及左、右切歌是否被正确标记。

本阶段完成源码审查。上述设备步骤均待执行。若只有模拟器，可先补大字和窄屏截图，真实设备与桌面启动器的朗读、焦点及触控区域保留待验。后续 UI 修复逐项提交 HTML 原型，经确认后同步实现。

补验记录：Android 9 隔离 Debug 包在有效宽度 320 dp、字号 1.6 倍下，协议正文可滚动至底部版本信息，同意和拒绝按钮全程可见。本轮仅观察布局和滚动，按钮激活和 TalkBack 待验。本地截图为 `build/a11y-firstlaunch-initial.png`、`build/a11y-firstlaunch-end.png`。播放进度及播放模式的 [HTML 交互原型](ui-prototype/standalone/playback-accessibility.html)通过浏览器语义树与键盘验证，待用户确认后同步 Android。

## 播放控件 HTML 自动复验

2026-12-12 使用 Node.js 24.22.1、无头 Edge 158.0.4370.61 复验，脚本退出码为 0。脚本启动使用独立临时配置的浏览器，直接读取仓库原型。

- `Tab` 可聚焦时长测试开关、进度滑块、时间显示切换按钮和播放模式按钮，进度滑块有可见焦点样式；焦点顺序为进度滑块 → 时间切换 → 播放模式。
- 方向键调整进度并更新可见时间，`Home` 和 `End` 到达边界，继续调整也保持在边界内。浏览器语义树有滑块名称和时间描述。
- 空格切换到时长未知时，滑块与时间切换按钮在语义树中均为禁用，`Tab` 跳过两者。恢复已知时长后保留在禁用前的进度与当前时间显示模式。
- 时间切换在已知时长下用 `Enter`／空格可切到「剩余时长」（`-mm:ss`，与已播相加恒等于总时长），按钮可访问名称随值与模式更新；未知时长时名称为「总时长未知，不可切换」。
- `Enter` 依次切换列表循环、单曲循环、随机播放和顺序播放，浏览器语义树读到对应模式描述。
- 320 CSS px 宽度、根字号设为 200% 时页面无横向溢出。Android 大字已有首启布局证据，仍待播放页、TalkBack 朗读与手势验证。

在仓库根目录使用 Node.js 24 和已安装的 Edge 复跑。Edge 安装路径不同时，将可执行文件绝对路径作为脚本参数传入。

```powershell
node scripts/check-playback-accessibility.cjs
```

## Android 播放控件实现与复跑

进度控件提供播放进度标签、当前及总时长、范围和系统调整动作。键盘方向键每次调整一秒，Home 和 End 分别跳到起止边界。未知时长显示 `--:--` 并关闭调整动作。播放模式按钮提供当前状态，沿用顺序播放、列表循环、单曲循环、随机播放的循环顺序。

全屏播放页右侧时间新增「总时长 / 剩余时长」切换：语义节点为 48 dp 的独立按钮，`contentDescription = 播放时间`，`stateDescription` 承载当前值与模式（未知时长时为「总时长未知」并 `disabled()`），转场动画与拖动期间用 `invisibleToUser()` 把该节点移出语义树，避免读屏聚焦到不可见控件；语义 `onClick` 保留，TalkBack 双击可切换。该热区不接管指针：进度画布按「拖动优先」分流，仅按下未移动即抬起才切换，因此**进度条右端 48 dp 内的静止点按是切换而非跳转，拖动不受影响**。该手势共存无法在 H5 原型验证（原型进度条无手势），必须在真机回归。

最终构建在 Android 9 模拟器通过默认字号、320 dp／1.6 倍字号及未知时长三组验收。系统节点的范围、说明、调整动作及 48 dp 目标高度正确。已知时长通过系统调整、方向键、Home／End、Tab 进入模式按钮、Enter 与系统点击切换模式、点按和横拖。未知时长通过禁用、无进度范围、无调整动作及跳过键盘焦点检查。另在音量回读为 0 后起播本地合成音，点按进度条跳到约 180 秒且仍为播放状态。测试日志在本地 `build/playback-a11y-default-result.txt`、`build/playback-a11y-narrow-result.txt`、`build/playback-a11y-unknown-result.txt` 和 `build/playback-a11y-playing-seek.txt`。

旧版隔离包在 320 dp／1.6 倍字号会裁切曲目信息。进度触控区扩大到 48 dp 后，默认字号若仍使用固定唱盘尺寸也会裁切歌词预览。全屏页现在优先测量曲目信息和歌词预览，并在剩余空间内按原比例绘制唱盘。默认字号与窄屏截图分别为 `build/playback-a11y-default.png` 和 `build/playback-a11y-narrow.png`，旧包窄屏截图为 `build/playback-a11y-baseline-narrow.png`。

从仓库根目录使用 PowerShell 7、JDK 17 和 Android SDK 35。运行 `.\gradlew.bat -I scripts/candidate-verify.init.gradle :composeApp:assembleDebug` 构建隔离包，运行 `.\scripts\check-playback-accessibility-android.ps1` 构建系统无障碍节点验收包。使用 `adb -s <模拟器> install -r <APK>` 安装隔离包和验收包。验收目标仅为 `com.xmusic.app.sessionverify`。两包使用同一调试证书。

执行 `node scripts/candidate-fixture.cjs` 生成合成偏好。按 [候选包验收单](CANDIDATE_REGRESSION.md) 的隔离夹具注入步骤写入 `build/candidate-fixture-prefs.xml`，将媒体音量设到 0 并回读。已知时长夹具保留 360000 毫秒，未知时长夹具把同一份偏好中的 `"durationMs":360000` 替换为 `"durationMs":0`，每次注入前先停止隔离包。模拟器测试使用 640 × 1138 px、320 dpi 与 1.6 倍字体，宽度折算 320 dp。

```powershell
adb -s <模拟器> shell am instrument -w com.xmusic.verify.accessibility/.PlaybackAccessibilityCheck
adb -s <模拟器> shell am instrument -w -e unknownDuration true com.xmusic.verify.accessibility/.PlaybackAccessibilityCheck
```

输出应明确包含对应场景的“无障碍验收通过”。节点验收将初始画面留在隔离包的 `files/playback-a11y.png`。调整模拟器显示尺寸后，打开当前歌曲页，用 `adb -s <模拟器> exec-out screencap -p` 获取完整画面。结束后恢复模拟器显示尺寸、字号并卸载隔离和验收包。TalkBack 的实际播报、焦点和手势仍按上方设备流程执行。

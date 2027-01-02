# 全屏播放页「总时长 / 剩余时长」切换 · 验收清单

> 需求：全屏播放页右侧时间点击在「总时长 / 剩余时长」间切换；剩余时间 = 总时长 − 当前展示位置，格式 `-mm:ss`；总时长未知时显示 `--:--` 且不可点击；仅在本次进入全屏期间有效，退出重进恢复「总时长」，不持久化；原型与 Compose 两端行为一致。
>
> 编写：测试工程师 · 2027-01-02 · 分支 `trae/agent-15abab9d32ed3dc2`
> 状态（2027-01-02 更新）：冻结版补丁（15 个文件）已在干净工作区 `git apply` 成功，原型侧可执行项已实测；单测 / Gradle 门禁 / 真机因本环境无 JDK、Android SDK、adb 未执行。实测明细见 §9。

## 1. 结论先行

**有条件不通过**：原型侧 1 个 P1 缺陷（BUG-1，退出重进后文本未刷新）、Compose 侧 1 个待真机确认的 P1 风险（BUG-2，快速重进可能残留剩余态）；A/B/C/E 的计算与展示类断言通过，单测与真机未跑。

| 端点 | 现状（改动已核对） | 依据 |
| --- | --- | --- |
| 原型 | `.time-row` 右侧改为 `button.time-toggle`（内嵌 `#fp-time-total` 纯文本节点），48px 热区用 `::after` 补齐；具备按下未移动才切换的手势判定 | [index.html](file:///workspace/xmusic-gak5kya8/docs/ui-prototype/index.html#L276-L283)、[player.css](file:///workspace/xmusic-gak5kya8/docs/ui-prototype/src/pages/player/player.css#L215-L235) |
| 原型 | `formatClockMs`（分钟不封顶）+ `remainingLabel`（总秒 − 已播秒，向上取整）接入 `updatePlaybackUi()`；未知时长 `--:--` 并 `disabled` | [lyrics.js](file:///workspace/xmusic-gak5kya8/docs/ui-prototype/src/pages/player/lyrics.js#L73-L86) |
| 原型 | 复位点仅在全屏入口 `showPlayer()`（`from === 'mini' → 'total'`），**复位后未刷新 DOM** | [player.js](file:///workspace/xmusic-gak5kya8/docs/ui-prototype/src/pages/player/player.js#L486-L489) |
| Compose | 右侧文本由局部 `showRemaining` 派生；语义与 48dp 热区由独立空 `Box` 承载，指针统一由进度画布分流 | [PlayerControlsSection.kt](file:///workspace/xmusic-gak5kya8/feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerControlsSection.kt#L109-L130) |
| Compose | 剩余格式化复用 `formatTimeMs` 单一通路，`remainingTimeMs` 与原型同口径 | [PlayerUiState.kt](file:///workspace/xmusic-gak5kya8/feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerUiState.kt#L38-L52) |
| Compose | `showRemaining` 无显式复位，仅依赖组合销毁 | [PlayerControlsSection.kt](file:///workspace/xmusic-gak5kya8/feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerControlsSection.kt#L109-L111) |

## 2. 需求拆解为可测断言

- **T1** 进入全屏后默认显示总时长（`mm:ss`，与 `formatTimeMs(durationMs)` 一致）。
- **T2** 点击右侧时间在总时长 / 剩余之间切换，一次点击只切换一次。
- **T3** 剩余时间由「总时长 − 当前展示位置」得出，位置变化（播放、拖动、跳转）时同步刷新。
- **T4** 剩余格式为 `-mm:ss`（前导负号，分秒各两位）。
- **T5** 总时长未知（`durationMs <= 0`）时显示 `--:--`，点击无任何响应。
- **T6** 作用域为「本次进入全屏」：退出重进恢复总时长；不写偏好、不跨进程存活。
- **T7** 原型与 Compose 的默认态、切换后文本、未知态、复位时机完全一致。

## 3. 环境前置与验证层级

| 层级 | 执行方式 | 环境要求 | 本云沙箱可执行 |
| --- | --- | --- | --- |
| 原型手测 | `npm --prefix docs/ui-prototype run dev`，浏览器手势与 DevTools 尺寸模拟；改后 `npm --prefix docs/ui-prototype run build` | Node 18+（无需 JDK） | 有条件（可起 dev server，但手势与读屏仍需人眼/人耳判定，不算自动化结果） |
| 单测 | `./gradlew :feature:player:testDebugUnitTest`（`feature:player` 仅有 `androidTarget`，无 `jvmTest`） | JDK 17 + Android SDK | **不可执行**（无 `java`） |
| Gradle 门禁 | `checkCodeGuardrails` / `testDebugUnitTest` / `:core:model:jvmTest` / `:composeApp:assembleDebug` | JDK 17 + Android SDK | **不可执行**（无 `java`） |
| 真机 | `adb devices -l` → `adb -s <序列号> install -r composeApp/build/outputs/apk/debug/composeApp-debug.apk` → `adb -s <序列号> shell dumpsys package com.xmusic.app` 核对更新时间 | PLW110 + adb + 同签名 APK | **不可执行**（无 `adb`） |

> 本沙箱实测环境：`node` / `npm` / `python3` 可用，`java`、`javac`、`adb` 均不存在，`JAVA_HOME`、`ANDROID_HOME` 未设置。**凡单测 / Gradle 门禁 / 真机条目一律需转本机执行，本文不预填任何通过/失败结论。**
>
> 可测性前置：`feature:player` 未引入 Compose UI 测试依赖（`commonTest` 仅 `kotlin("test")` + `coroutines-test`），新增依赖须先确认。因此建议把「剩余时间格式化 + 切换状态迁移」抽为 `commonMain` 纯函数（紧邻 [formatTimeMs](file:///workspace/xmusic-gak5kya8/feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerUiState.kt#L31-L36)），使 B / C / D 组（计算、未知时长、作用域）的核心断言可由单测覆盖，交互手势留给真机。

## 4. 用例清单

### 4.1 A 默认与切换

| ID | 前置条件 | 步骤 | 预期结果 | 层级 |
| --- | --- | --- | --- |
| A1 | 已进全屏，曲目时长已知（269000ms），位置约 107400ms | 1) 从 mini 进入全屏 2) 观察右侧时间 | 显示 `04:29`，无负号；左侧 `01:47`；与真机端同一首曲目下文本逐字相同 | 原型+真机 |
| A2 | 同上 | 连续单击右侧时间 5 次，每次间隔 >300ms | 文本严格交替 `04:29` / `-02:41`；奇数次数为剩余、偶数为总时长；切换瞬间左侧位置、进度条、拇指均不动 | 原型+真机 |
| A3 | 剩余态，正在播放 | 点击切到剩余后播放 5s | 剩余随时间递减（`-02:41` → `-02:36`），1s 一跳，不冻结、不跳格 | 原型+真机 |
| A4 | 暂停态 | 暂停后点击切换 | 立即切换到剩余并按暂停位置计算，不因暂停而停更 | 原型+真机 |
| A5 | 任意态 | 100ms 内快速连点 3 次 | 终态与点击次数奇偶一致；过程中不出现拼接态（如 `04:2-9`）、不闪回默认 | 原型+真机 |
| A6 | 剩余态 | 切换后改播放速度 0.5×/2×、切音质 | 文本格式与计算结果不受影响，仍为 `-mm:ss` | 原型+真机 |

### 4.2 计算与拖动

| ID | 前置条件 | 步骤 | 预期结果 | 层级 |
| --- | --- | --- | --- |
| B1 | 剩余态，269000 / 107400 | 断言剩余 | 剩余 161600ms → 显示 `-02:41`；且「显示位置 + 显示剩余 = 显示总时长」在秒级成立（口径见 §7-1） | 单测+原型 |
| B2 | 剩余态，正在播放 | 按住进度条拇指拖到 25% → 50% → 90%，悬停不松手 | 拖动过程中右侧剩余实时跟随（对应 `displayPosMs`，非播放器实际 position）；松手后文本不跳变 | 原型+真机 |
| B3 | 同上 | 拖动中途把手指拖出热区/系统取消手势 | 位置回退到拖动前，右侧剩余同步回退为拖动前的值，不残留中途值 | 原型+真机 |
| B4 | 任意曲目，剩余态 | 拖动/点击进度条最右端 | 位置 = 总时长，右侧 `-00:00`；不得出现 `-00:01`、`-0-1`、`--:--`、`-60:00` | 单测+原型+真机 |
| B5 | 位置 = 总时长 − 400ms（如 268600） | 观察位置与剩余，并核对三数关系 | 位置 `04:28`；剩余按 §7-1 选定口径给出（`floor` → `-00:00`，`ceil` → `-00:01`），且同一口径在全部取值一致、由单测固化。必须避免的是两端口径混用导致「位置 + 剩余 ≠ 总时长」且时正时负 | 单测（参数化：0 / 1 / 999 / 107400 / 268600 / 269000） |
| B6 | 长音轨：6000000ms（100:00）与 7200000ms（120:00） | 观察两端文本 | Compose 显示 `100:00` / `120:00` 且剩余为 `-100:00` 等；**原型 `formatLyricClock(...).slice(0, 5)` 会把 `100:00.0` 截成 `100:0`**，属两端不一致缺陷（须改原型取值方式） | 原型+单测+真机 |
| B7 | 位置 > 时长（切歌后旧位置残留） | 切到更短曲目瞬间观察 | 剩余被钳到 `-00:00`，不出现负号叠加或负值溢出；进度条同步钳位（Compose 现有 `coerceAtMost` 逻辑） | 单测 |

### 4.3 未知时长

| ID | 前置条件 | 步骤 | 预期结果 | 层级 |
| --- | --- | --- | --- |
| C1 | 曲目已就绪但 `durationMs = 0`（脚本未返回时长 / 直播流 / 解析中） | 进入全屏观察 | 右侧 `--:--`（无负号）；左侧位置正常；进度条拇指置灰禁用（现状语义 `disabled()`）。原型侧现有断言可作为一半基线：[脚本 #L65-L69](file:///workspace/xmusic-gak5kya8/scripts/check-playback-accessibility.cjs#L65-L69) 已校验未知时长时 `#duration` 为 `--:--` | 原型+单测+真机 |
| C2 | 同上 | 点击 `--:--`（含其 48dp 热区、含靠近进度条右端的位置） | 无文本变化、无 toast、无 seek、无涟漪/按压态；不得因误触把播放位置跳到结尾 | 原型+真机 |
| C3 | 未知时长 → 解析完成后已知 | 播放中等待 `durationMs` 由 0 变 269000 | 右侧由 `--:--` 变 `04:29`（默认总时长）；期间若点击过，不得把「切换意图」记忆到已知态 | 单测+真机 |
| C4 | 剩余态 → 切到未知时长曲目 | 切歌 | 右侧必须 `--:--`，不得残留 `-mm:ss`、不得显示 `-00:00`；模式复位为总时长（口径见 §7-3） | 单测+原型+真机 |
| C5 | 未知时长，TalkBack 开启 | 焦点移到时长与进度条 | 时长节点播报 `--:--` 或「总时长未知」，不被读成按钮；进度条维持「当前 x，总时长未知，无法调整」 | 真机 |

### 4.4 作用域与重进重置

| ID | 前置条件 | 步骤 | 预期结果 | 层级 |
| --- | --- | --- | --- |
| D1 | 剩余态 | 返回 mini → 等待动画完全结束（>1s）→ 再进全屏 | 右侧为总时长 `04:29` | 原型+真机 |
| D2 | 剩余态 | 返回 mini 后**在退出动画进行中**（<240ms）立刻再点封面进入 | 仍显示总时长。风险：Compose `showDetail` 在动画期间保持子树组合（[PlayerTransitionHost.android.kt#L366](file:///workspace/xmusic-gak5kya8/feature/player/src/androidMain/kotlin/com/xmusic/feature/player/PlayerTransitionHost.android.kt#L366)、[#L384-L399](file:///workspace/xmusic-gak5kya8/feature/player/src/androidMain/kotlin/com/xmusic/feature/player/PlayerTransitionHost.android.kt#L384-L399)），`remember` 不销毁；原型 `showPlayer()` 在 motion 进行中有提前 return（[player.js#L490](file:///workspace/xmusic-gak5kya8/docs/ui-prototype/src/pages/player/player.js#L485-L497)），复位语句易被跳过 | 原型+真机（必测） |
| D3 | 剩余态 | 全屏折叠到半展开 dock 面板，观察面板时长文字 | 面板（[DockControlPanel.kt#L411](file:///workspace/xmusic-gak5kya8/feature/player/src/commonMain/kotlin/com/xmusic/feature/player/DockControlPanel.kt#L411)）必须显示总时长，不继承全屏剩余态；再从面板展开回全屏，右侧为总时长 | 原型+真机 |
| D4 | 剩余态 | 逐帧录屏面板↔全屏转场 | 转场飞行文本镜像 `#fp-time-total` 的 `textContent`（[panel-transfer.js#L41-L42](file:///workspace/xmusic-gak5kya8/docs/ui-prototype/src/pages/player/panel-transfer.js#L41-L42)、[#L111-L113](file:///workspace/xmusic-gak5kya8/docs/ui-prototype/src/pages/player/panel-transfer.js#L111-L113)），任何一帧都不得出现 `-` 前缀 | 原型 |
| D5 | 剩余态 | 杀进程（`adb shell am force-stop com.xmusic.app`）→ 重启进入全屏；并检查设置页 | 恢复总时长；偏好中无新增开关；重启期间无落盘写入 | 真机 |
| D6 | 剩余态 | 切歌、改主题/皮肤、改字体、切音质后再看 | 口径见 §7-4（建议：同一次进入内保持当前模式，不因切歌复位）；两端必须一致 | 原型+真机 |
| D7 | 剩余态 | 旋转横屏 / 分屏改变尺寸后返回 | 口径见 §7-5；若按「同一次进入」保留，则不得出现格式化异常或重复点击区域 | 真机 |

### 4.5 E TalkBack 与窄屏 / 大字布局

| ID | 前置条件 | 步骤 | 预期结果 | 层级 |
| --- | --- | --- | --- |
| E1 | TalkBack 开启，已知时长 | 右滑遍历焦点 | 时长可被聚焦且被识别为可点击（如「剩余 2 分 41 秒，双击显示总时长」）。**现状 `Row` 使用 `clearAndSetSemantics {}`（[PlayerControlsSection.kt#L160](file:///workspace/xmusic-gak5kya8/feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerControlsSection.kt#L156-L175)），会清空子树语义，必须改造，否则整行读不到** | 真机 |
| E2 | 同上 | 双击激活切换 | 状态切换并播报变化（剩余↔总时长）；进度条播报仍为「共 4 分 29 秒」，不被改写、不抢焦点 | 真机 |
| E3 | 未知时长 | 遍历焦点 | `--:--` 不被读成按钮；朗读「总时长未知」类文案；无「双击激活」提示 | 真机 |
| E4 | 已知时长 | 用 TalkBack 手势滑动与双击 | 焦点顺序为 进度条 → 右侧时长 → 循环模式…；双击只切换不 seek，滑动不触发切换 | 真机 |
| E5 | 320dp 宽（与 a11y 脚本同视口 [check-playback-accessibility.cjs#L40](file:///workspace/xmusic-gak5kya8/scripts/check-playback-accessibility.cjs#L40)） | 剩余态观察时间行 | `01:47` 与 `-04:29` 不换行、不重叠、不被进度条端点压住；右侧保持右对齐，`tabular-nums` 无抖动 | 原型+真机 |
| E6 | Android 字体大小最大档（fontScale 2.0）与 1.3 档 | 剩余态观察 | 时间行不裁切、不与进度条/主控栏重叠、左端位置不被挤出屏；加宽后的 `-mm:ss` 仍在可用宽度内（两端一致地允许左侧压缩或缩短边距，口径见 §7-6）。原型侧可先复用脚本里「根字号 200% 且无横向溢出」的判定（[#L81-L82](file:///workspace/xmusic-gak5kya8/scripts/check-playback-accessibility.cjs#L81-L82)） | 原型（200% 缩放近似）+真机（必测） |
| E7 | 已知时长，剩余态 | 分别点击：时长文本中心、时长文本左边缘外 8dp、进度条轨道中段、轨道最右端 | 文本区点击 = 切换；轨道区点击 = seek；两热区不得互相吞掉（**48dp 进度条热区与右侧文本纵向完全重叠**：[Canvas 48dp](file:///workspace/xmusic-gak5kya8/feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerControlsSection.kt#L177-L202) 覆盖时间行 28–43dp 区间且绘制在后，未处理时右端点按必误触 seek） | 原型+真机 |

## 5. 已知风险点 → 用例映射

| 风险 | 表现 | 覆盖用例 |
| --- | --- | --- |
| 进度条右端 48dp 热区吞掉时间点击 | 点右侧时间变成「跳到结尾」，剩余变 `-00:00`，用户以为切换失效 | **E7**、A2、B4、C2 |
| `-00:00` 出现时机与取整错位 | 结束时闪现 `-00:01`；或位置 + 剩余 ≠ 总时长 | **B4**、**B5**、C4、B7 |
| 动画未结束快速重进 | 退出动画中再进全屏，仍显示上次的剩余态 | **D2**、D1、D4 |
| 补充风险：面板/转场共享节点泄漏 | 折叠到 dock 面板或转场飞行文本出现 `-` | **D3**、**D4** |
| 补充风险：`clearAndSetSemantics` 导致读屏不可达 | TalkBack 完全读不到右侧时间 | **E1**、E2、E4 |
| 补充风险：`slice(0, 5)` 截断 ≥100 分钟 | 原型显示 `100:0`，与 Compose `100:00` 不一致 | **B6** |
| 补充风险：未知↔已知切换残留模式 | 解析完成后仍显示剩余，或切到未知曲目残留 `-mm:ss` | **C3**、**C4** |

## 6. 准入 / 准出

**准入**：原型已改动且 `npm --prefix docs/ui-prototype run build` 通过；Compose 已实现；剩余时间格式化与切换状态已抽为可测纯函数。

**准出（全部满足才算通过）**：
1. 原型手测用例全过，且 T7 的两端文本逐字一致（对比同一位置/时长取值）。
2. 单测用例纳入 `:feature:player:testDebugUnitTest` 并通过（含取整边界参数化）。
3. 四道 Gradle 门禁通过：`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug`。
4. 真机 P0 用例全过：**D2、D5、E1、E6、E7、B5、C1、C2**。
5. 无 P0/P1 缺陷遗留。

**缺陷分级**：P0 阻断 = 误触 seek、退出不重置、TalkBack 不可达、崩溃；P1 = `-00:00` 提前出现/取整错位、面板或转场泄漏 `-`、两端格式不一致；P2 = 文本宽度抖动、读屏文案措辞、动画细节。

## 7. 口径（冻结版实现已确定）

1. **取整**：`ceil`（显示总秒 − 已播秒）。示例值随之更新：位置 107400 → `-02:42`、108000 → `-02:41`；清单原示例（107400 → `-02:41`）按 `floor` 书写，已作废。
2. **结束态**：保留 `-00:00`，不自动切回总时长；a11y 脚本已把该断言固化（[check-playback-accessibility.cjs#L65-L75](file:///workspace/xmusic-gak5kya8/scripts/check-playback-accessibility.cjs#L65-L75)）。
3. **未知时长归属**：保持进入前的模式，未知期间不可点击，恢复已知后回到原模式（与本文原建议「复位」不同，按冻结口径判定）。
4. **切歌**：保持当前模式，不随切歌复位。
5. **重建/旋转**：实现未做特殊处理，仍待真机确认。
6. **窄屏/大字**：实现未引入压缩策略，靠固定 48dp 热区 + 文本右对齐；大字下热区覆盖不足见 OBS-1。
7. **原型未知时长**：已在控制台加入「时长已知 / 未知」fixture（`index.html` 的 `setDurationKnown`），C 组原型可测。

## 8. 覆盖缺口（更新）

- 无障碍门禁脚本的失效路径已由冻结版修正为 `standalone/`，并新增切换、`-00:00`、未知时长 disabled 断言；本次实测通过。
- 原型仍无 `remainingLabel` 的 `node --test` 用例（单测仅落在 Compose 侧 `RemainingTimeFormatTest`）。
- 原型 `.slider-bar` 无手势，B2 / B3 与 E7 的「拖动优先」无法在 H5 验证（实现注释已声明只做真机回归）。
- 单测、Gradle 门禁、真机：本环境无 JDK / Android SDK / adb，全部未执行。

## 9. 执行记录（2027-01-02 · 云沙箱实测）

**环境**：node v22.23.4、npm 10.9.9、python3；浏览器用 `/opt/google/chrome/chrome --no-sandbox --headless=new` 经 CDP 驱动（仓库脚本默认 Windows Edge 路径在此环境不可用，改传包装器）；原型为 `npm ci` + `vite build` 后的 `dist` 静态服务（`127.0.0.1:5199`）。`java` / `javac` / `adb` 不存在。

**补丁应用**：应用前 `git status` 为空（HEAD `310112b`），`git apply --check` 15 个文件全部通过，`git apply` 成功，未手工改写任何片段。

**构建与脚本门禁**

| 项 | 结果 | 说明 |
| --- | --- | --- |
| `npm --prefix docs/ui-prototype run build` | 通过 | 110 modules，dist 产出正常（仅 chunk >500kB 的既有告警） |
| `node --test docs/ui-prototype/tests/*.test.mjs` | 通过 30/30 | 按 README 的 glob 形式调用；目录形式（`tests/`）会 MODULE_NOT_FOUND，属调用方式问题 |
| `sh scripts/check-ui-prototype.sh <文件清单> <提交信息>` | 通过（exit 0） | UI 文件与 `docs/ui-prototype/` 改动同批，门禁放行 |
| `node scripts/check-playback-accessibility.cjs <chrome 包装器>` | 通过 | 320px + 200% 根字号无溢出、Tab 顺序 seek→duration-toggle→mode、Enter/Space 切换、末端 `-00:00`、未知时长 `--:--` 且 toggle `disabled` |

### 9.1 用例结果（原型侧实测）

| 用例 | 结果 | 实测/证据 | 备注 |
| --- | --- | --- | --- |
| A1 | 通过 | 进入全屏：右侧 `04:29`、左侧 `01:48`、`durationDisplayMode=total` | 390×844 视口 |
| A2 | 通过 | 连续 5 次点击：`-02:41` / `04:29` 严格交替 | 首轮首击丢失原因见 OBS-2 |
| A3 | 通过 | 位置 +5s：`-02:41` → `-02:36` | 走同一条 `updatePlaybackUi` |
| A4 | 未执行 | 原型 `togglePlay` 与 `playTrack` 均被 `guardPlayback`（音源守卫）拦截，进不了播放态 | 暂停态切换已由 A2 覆盖 |
| A5 | 通过 | 100ms 内 3 次点按 → `-02:41`（奇数次） | 无拼接态 |
| A6 | 未执行 | 原型无变速/音质切换入口 | 真机项 |
| B1 | 通过 | `remainingLabel(107400)="-02:42"`，与独立按秒换算一致 | 口径为 ceil，示例值已按 §7-1 更新 |
| B2 | 未执行 | H5 进度条无拖动手势 | 真机项 |
| B3 | 未执行 | 同上 | 真机项 |
| B4 | 通过 | 位置推到末端 → `-00:00` | a11y 脚本同断言 |
| B5 | 通过 | 268600 → `-00:01`；与 Compose `remainingTimeMs` 同式 | 两端同口径 |
| B6 | 通过 | `formatClockMs(6000000)="100:00"`、`(7200000)="120:00"` | 原 `slice(0,5)` 截断风险已消除 |
| B7 | 未执行 | 无 JDK，单测未跑；静态：`coerceIn(0, totalSec)` → 最小 `-00:00` | 待单测 |
| C1 | 通过 | 未知时长：`--:--`、`disabled=true`、`aria-label="总时长未知，不可切换"` | |
| C2 | 通过 | 未知时长下点击：文本与模式均无变化 | |
| C3 | 通过（模拟） | `setDurationKnown(true)` 后按新时长刷新，未残留旧文本 | 直播解析完成只能真机复现 |
| C4 | 通过（模拟） | 未知期间保持 `remaining`，恢复后仍为 `remaining` | 按冻结口径，见 OBS-5 |
| C5 | 未执行 | 需真机 TalkBack | |
| D1 | **不通过** | 重进后 `state.durationDisplayMode=total`，但 DOM 仍显示 `-02:41`，直到下一次任何 `updatePlaybackUi` 才变 `04:29` | BUG-1 |
| D2 | **不通过** | 退出 50ms 内重进：同样 state 已复位、DOM 仍为 `-02:41` | BUG-1；Compose 另有 BUG-2 |
| D3 | 通过 | 折叠到 dock 面板：`#dock-duration="04:29"`，全屏残留 `remaining` 不污染面板 | |
| D4 | 通过（结构） | `#fp-time-total[data-total-label]="04:29"`，飞行文本与面板均取该镜像值 | 逐帧录屏未做 |
| D5 | 未执行 | 无 adb，无法杀进程重启验证 | |
| D6 | 通过（状态级模拟） | 剩余态切曲（`currentTrackId` t1→t2、位置归零）：模式仍 `remaining`，文本重算 `-04:29` | 真实 `playTrack` 被音源守卫拦截 |
| D7 | 未执行 | 需真机旋转/分屏 | |
| E1 | 通过（DOM 层） | 节点为 `BUTTON`，`aria-label` 随模式在「总时长 04:29，点击切换为剩余时长」/「剩余时长 …」间更新 | TalkBack 播报待真机 |
| E2 | 未执行 | 需真机 TalkBack | |
| E3 | 通过（DOM 层） | 未知态 `disabled=true`、`aria-label="总时长未知，不可切换"` | |
| E4 | 未执行 | 需真机 TalkBack | |
| E5 | 通过 | 320×650：位置区 x=[24,52]、时长区 x=[268,296]，无重叠、无换行、无横向溢出 | |
| E6 | 部分通过 | 200% 根字号无横向溢出；但 `.time-row` 用 px 字号，原型不随根字号缩放 | 真机 fontScale 必测 |
| E7 | 未执行（原型） | H5 进度条无手势；Compose 侧为静态推导，见 OBS-1 | 真机必测 |

### 9.2 Compose 静态核对（无 JDK，仅代码走查）

| 核对项 | 结论 | 证据 |
| --- | --- | --- |
| 面板转场判定是粗粒度布尔、不逐帧读动画状态 | 通过 | [MiniPlayerBar.kt#L72-L76](file:///workspace/xmusic-gak5kya8/feature/player/src/commonMain/kotlin/com/xmusic/feature/player/MiniPlayerBar.kt#L72-L76) 接口默认 `false`；[PlayerTransitionHost.android.kt#L118-L123](file:///workspace/xmusic-gak5kya8/feature/player/src/androidMain/kotlin/com/xmusic/feature/player/PlayerTransitionHost.android.kt#L118-L123) `get() = dockPanelExpanded && (moving || dragging)`，三个布尔量均在 [publish()](file:///workspace/xmusic-gak5kya8/feature/player/src/androidMain/kotlin/com/xmusic/feature/player/PlayerTransitionHost.android.kt#L243-L248) 里写入；等值写入不触发重组，故无逐帧进度依赖（OBS-6） |
| 飞行中文本宽度不跳变 | 通过 | [PlayerControlsSection.kt#L112-L118](file:///workspace/xmusic-gak5kya8/feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerControlsSection.kt#L112-L118)：`panelTransferring` 期间固定 `formatTimeMs(durationMs)`，切换只发生在转场起止各一次 |
| 该判定不参与语义 | 通过 | 语义块只读 `transitioning` / `canSeek` / `showRemaining` / `remainingMs`，未引用 `panelTransferring`（[#L282-L311](file:///workspace/xmusic-gak5kya8/feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerControlsSection.kt#L282-L311)） |
| 转场期 `invisibleToUser` | 通过 | 同上，`if (transitioning) invisibleToUser() else { … }`；`isTransitioning` 由宿主设为 `moving || dragging`（[#L373-L381](file:///workspace/xmusic-gak5kya8/feature/player/src/androidMain/kotlin/com/xmusic/feature/player/PlayerTransitionHost.android.kt#L373-L381)） |
| `onClick` 保留 | 通过 | `role = Role.Button` + `onClick(label = …)`，仅在 `canSeek` 分支挂载（指针仍由画布分流） |
| `disabled` 仅用于未知时长 | 通过 | 仅 `else disabled()` 一处；全文件无 `clickable(enabled = …)` |
| 剩余格式化只复用 `formatTimeMs` 一套 | 通过 | [PlayerUiState.kt#L38-L52](file:///workspace/xmusic-gak5kya8/feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerUiState.kt#L38-L52)：`formatRemainingTimeMs = "-" + formatTimeMs(remainingTimeMs(...))`，无第二条格式化路径 |

### 9.3 缺陷与观察

| 编号 | 类型 | 严重度 | 现象与复现 | 建议 |
| --- | --- | --- | --- | --- |
| BUG-1 | 原型缺陷 | P1 | 剩余态 → 返回迷你（动画结束）→ 重进全屏：`state.durationDisplayMode` 已复位 `total`，但 `#fp-time-total` 仍显示 `-02:41`；暂停态无 tick 刷新，需任意交互才更新。同现象在退出 50ms 内重进（D2）也复现 | 在 [player.js#L486-L489](file:///workspace/xmusic-gak5kya8/docs/ui-prototype/src/pages/player/player.js#L486-L489) 复位后补一次 `updatePlaybackUi()`（或复位时同步写 DOM），并补 `node --test` 用例 |
| BUG-2 | Compose 风险（待真机确认） | P1 | `showRemaining` 仅靠组合销毁复位，无显式复位；退出动画期间 `showDetail` 仍为真（[PlayerTransitionHost.android.kt#L366](file:///workspace/xmusic-gak5kya8/feature/player/src/androidMain/kotlin/com/xmusic/feature/player/PlayerTransitionHost.android.kt#L366)），子树不销毁，退出动画中重进可能保留上次剩余态；原型已在 `showPlayer` 显式复位，两端行为不一致 | 用 `expanded` 上升沿 `LaunchedEffect` 复位 `showRemaining`，与原型对齐 |
| OBS-1 | Compose 风险（静态推导） | P1 | 切换热区是固定 48dp 的 `TopEnd` Box；`-04:29` 在 11sp 下约 35dp 可被覆盖，但在 fontScale 2.0 下约 70dp 宽、文本底边约 57dp > 48dp，文本左半与下半会落到热区外，点按变成 seek | 热区改为按文本实际宽度包裹（`wrapContentWidth` + 最小 48dp），或大字时同步提高热区高度 |
| OBS-2 | 环境干扰 | — | 用 `openFullPlayer(..., true)` 瞬时进入后立即点击，首次点击被 `.spring-invite`（节日邀请层）吞掉；动画进入后无此现象，与本次需求无关 | 仅记录，不计缺陷 |
| OBS-3 | 覆盖缺口 | — | 原型 `.time-row` 用 px 字号，改成 200% 根字号文本不变，E6 的大字结论只能来自真机 | 原型可改 rem，或 E6 仅记真机 |
| OBS-4 | 覆盖缺口 | — | 原型进度条无拖动手势，B2/B3 与 E7 的「拖动优先」在 H5 不可测（实现注释也已声明） | 真机回归必测 |
| OBS-5 | 口径差异 | P2 | 未知时长期间保持原模式（冻结口径），与本文原 §7-3 建议「复位」相反 | 已按冻结口径判通过，需求文案建议补一句 |
| OBS-6 | 性能 | — | `publish()` 每帧写 `moving/dragging/present` 等布尔，等值写入不产生额外重组；`panelTransferring` 读点不会逐帧失效 | 无需处理 |

### 9.4 阶段判定

- **原型侧**：A 组（除 A6）、B 组计算类（B1/B4/B5/B6）、C 组、E1/E3/E5 通过；**D1/D2 因 BUG-1 不通过**；A4/A6/B2/B3/E7 因 H5 能力缺失未执行。
- **Compose 侧**：7 项静态核对全部通过，但 BUG-2 需真机确认，OBS-1 需在 D/E 组真机用例中重点观察。
- **单测 / Gradle 门禁 / 真机**：本环境无 JDK、Android SDK、adb，全部未执行，不给出通过结论。
- **整体**：有条件不通过（原型侧 1 个 P1 待修，Compose 侧 1 个 P1 待真机确认；单测与真机未跑）。

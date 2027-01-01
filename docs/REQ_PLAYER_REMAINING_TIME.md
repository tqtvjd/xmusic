# 需求说明：播放页时间行支持切换「总时长 / 剩余时长」

- 需求编号：REQ-PLY-001（暂定，待排期）
- 提出角色：产品经理｜交接对象：开发工程师（出实现方案）、代码审查员、测试工程师
- 影响仓库：仅 `xmusic`（`xmusic-skins` 不涉及）
- 涉及范围：`docs/ui-prototype` 播放页原型 + `feature/player` 展示层
- 现状基线：v1.4.2 主干

## 1. 需求背景与要解决的问题

**一句话**：全屏播放页的时间行只固定显示「已播 / 总时长」，用户无法一眼知道「还要听多久」，本次让右侧时间支持一键切换为剩余时长。

现状依据（已核对代码与原型，非推测）：

- Android：时间行在 [PlayerControlsSection.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerControlsSection.kt) 第 153–175 行，左侧 `formatTimeMs(displayPosMs)`、右侧固定 `formatTimeMs(durationMs)`，时长未知时为 `--:--`。
- 原型：[index.html](ui-prototype/index.html) 第 276 行 `.time-row` 只有 `#fp-time-current` / `#fp-time-total` 两个纯文本 `span`，由 [lyrics.js](ui-prototype/src/pages/player/lyrics.js) 第 197–218 行 `updatePlaybackUi()` 每帧写入总时长。
- 应用已支持 0.5x–2.0x 倍速（面向长音频/播客），「按剩余时间安排」是当前缺失的使用诉求。

## 2. 用户场景与目标

| 场景 | 用户动作 | 期望 |
| --- | --- | --- |
| A 通勤听歌 | 看播放页，想判断是否来得及听完这一首 | 一次点击把右侧时间切为 `-02:41`，随时看到还要多久 |
| B 倍速听长音频 | 1.5x 听长播客，需要预估结束时间 | 剩余时长随播放实时递减，不打断播放 |
| C 拖进度条观望 | 拖动进度条试探位置 | 拖动过程中剩余时长随预览位置变化，松手即与跳转结果一致 |
| D 无障碍用户 | 使用 TalkBack 浏览播控区 | 时长切换可聚焦、可朗读当前模式与切换后的含义 |

**目标**：零学习成本（默认行为不变）、一次点击获得剩余时长、不引入任何设置项或新页面。

## 3. 需求描述与明确边界

### 3.1 规则

- **R1 切换**：全屏播放页右侧时长文本可点击，在「总时长」与「剩余时长」两种模式间切换；左侧已播时间在两种模式下都不变。
- **R2 计算与格式**：剩余 = 总时长 − 当前展示位置（播放位置或拖动预览位置），下限 0；时间格式沿用现有 `mm:ss`，剩余模式加 `-` 前缀（如 `-02:41`），播到结尾显示 `-00:00`；沿用 `tabular-nums` 等宽数字，切换不引起横向抖动。
- **R3 未知时长**：总时长不可用时（现有 `canSeek == false`，即 `durationMs <= 0`），右侧保持 `--:--`，点击无反应、无提示、无报错，进度条沿用现有「不可调整」语义。
- **R4 状态作用域**：仅在本次进入全屏播放页期间有效。切歌、暂停/继续、封面态↔歌词态切换、拖动进度条都保持当前模式；收起全屏后重新进入恢复默认「总时长」；不写入设置、不跨进程持久化。
- **R5 复用同一控件**：封面态与歌词态共用这一处时间行，不新增第二处时间展示；触摸热区不小于 48dp×48dp，时间行高度、字号、左右对齐与现有进度条/5 键主控栏布局不变。

### 3.2 本次不做（边界）

- 不改迷你播放条与精简导航展开面板的时间显示（`DockControlPanel.kt` 第 333、411 行保持总时长）。
- 不改系统通知、锁屏、桌面小组件的时间展示。
- 不改 `core:player`、`core:model`、Media3 播放链路；不新增依赖；不涉及 `LxScriptEngine` 与 JS 沙箱。
- 不新增设置开关、不新增皮肤字段或皮肤协议字段；不改 `xmusic-skins`。
- 不修正既有「超过 60 分钟仍按分钟累加」的 `formatTimeMs` 行为（单列议题，避免扩大改动面）。
- 不改队列弹窗、睡眠定时弹窗、音质弹窗等其它浮层；不改播放页导航与 Koin 装配。

## 4. 交互与 UI 原型改动点

原型基座：`docs/ui-prototype/?page=player`（全屏播放页，可用 `?demoArt=1&page=player-cover` 看演示数据）。

1. [index.html](ui-prototype/index.html) 第 276 行 `.time-row`：把 `#fp-time-total` 由纯文本改为可点击元素，视觉仍是 11px 次要色文字、无图标无底色；补充可朗读名称与当前模式（如 `aria-label="剩余时长 02:41，双击切换为总时长"`）。元素 id 保留，避免影响转场锚点测量。
2. [lyrics.js](ui-prototype/src/pages/player/lyrics.js) 第 197–218 行 `updatePlaybackUi()`：写入 `#fp-time-total` 时按当前模式输出总时长或剩余时长；点击切换只翻转模式并立即重绘，不触发 seek、不改播放状态。
3. [player.css](ui-prototype/src/pages/player/player.css) 第 214 行 `.time-row`：为右侧切换元素补足 48px 触摸热区（用 padding/负外边距实现，**行高保持不变**），保留 `font-variant-numeric: tabular-nums`，补焦点可见样式（与播放控件原型一致）。
4. [standalone/playback-accessibility.html](ui-prototype/standalone/playback-accessibility.html) 第 92–93 行：`.times` 仍为 `aria-hidden`，进度条 `aria-valuetext` 仍播报「已播 X，共 Y」；新增的时长切换需在该 fixture 中体现可朗读名称与状态，保持无障碍原型与实现一致。
5. 非回归：`.time-row` 高度不变，[player.js](ui-prototype/src/pages/player/player.js) 第 370 行 `fades.time` 的转场淡入淡出、[panel-transfer.js](ui-prototype/src/pages/player/panel-transfer.js) 第 42 行对 `#fp-time-total` 的锚点测量不得出现位移或跳变。

Compose 落点（仅供定位，不规定实现方式）：`FullPlayerScreen.kt` 第 461 行的 `PlayerControlsSection` 调用处，与 `PlayerControlsSection.kt` 第 153–175 行的时间行。

流程要求：先改原型 → 用户确认 → 再同步 Compose（原型改动须在同一提交或前置提交），并执行 `npm --prefix docs/ui-prototype run build`。

## 5. 验收标准（可直接转用例）

1. **默认与切换**：进入全屏播放页，右侧默认显示总时长 `mm:ss`；点击一次变为 `-mm:ss` 并随播放逐秒递减，再点击恢复 `mm:ss`；全程左侧已播时间显示不受影响。
2. **计算与拖动**：剩余值等于「总时长 − 当前展示位置」，误差不超过 1 秒；按住进度条拖动时剩余值随预览位置实时变化，松手后与跳转结果一致；播放至末尾显示 `-00:00`。
3. **未知时长**：构造总时长不可用的曲目（`durationMs = 0`），右侧显示 `--:--`，点击无视觉变化、无提示、无崩溃，进度条保持不可拖动语义。
4. **作用域**：切换后执行切歌、暂停/继续、封面态↔歌词态切换，模式保持；收起全屏再重新进入，恢复「总时长」；结束进程重启后仍为「总时长」（确认无持久化写入）。
5. **无障碍与布局**：TalkBack 聚焦右侧时长时朗读「总时长 04:29，双击切换为剩余时长」/「剩余 02:41，双击切换为总时长」，进度条节点仍朗读「已播 X，共 Y」并可调；点击热区不小于 48dp×48dp；在 320dp 窄屏与 1.5 倍字体下时间行不换行、不挤压进度条与 5 键主控栏，`.time-row` 高度与改动前一致。

补充回归点：歌词态时间行与封面态为同一控件，只允许存在一处时间展示；拖动/切歌过程中不出现负值、不出现 `-00:00` 之外的异常占位。

## 6. 交接提示

- **开发**：按 §4 先出原型改动与确认，再给 Compose 实现方案；状态尽量留在展示层，避免把纯展示偏好抬进 `PlayerUiState`/ViewModel（若必须上抬，需说明理由并补充对应的 `commonTest`）。
- **代码审查**：确认仅动 `feature:player` 展示层与播放页原型，未新增依赖、未触碰 `core:*` 与 `LxScriptEngine` 沙箱；时间行保持单一来源，未引入跨页面状态泄漏。
- **测试**：§5 五条可直接拆用例，重点覆盖未知时长、拖动预览、重进重置与 TalkBack 朗读四项边界。
- **完成门禁**：`checkCodeGuardrails`、`testDebugUnitTest :core:model:jvmTest`、`:composeApp:assembleDebug`、`npm --prefix docs/ui-prototype run build` 全部通过。

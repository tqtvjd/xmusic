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

### 2027-01-02 全屏播放页右侧时间「总时长 / 剩余时长」切换（原型 + Compose 已同步，未提交）

- 原型：`index.html` 把 `.time-row` 右侧改为 `button.time-toggle`（保留 `#fp-time-current` / `#fp-time-total`，`#fp-time-total` 仍是纯文本，转场克隆与锚点测量依赖它）；`player.css` 用 `::after` 补 48px 热区（`bottom:-13px` 只落在 `.time-row` 的 14px margin 内，不压播放键上沿）；`lyrics.js` 新增 `formatClockMs`（分钟不封顶、去掉 `.slice(0,5)`）、`remainingLabel`、`toggleDurationDisplay`、`setDurationKnown`，并写 `dataset.totalLabel`；`player.js` 仅在 `from === 'mini' && target !== 'mini'` 重置模式；`panel-transfer.js` 的时长克隆改取 `data-total-label`，保证半展开面板与飞行文本恒为总时长。
- Compose：`PlayerControlsSection.kt` 新增 48dp 语义热区（`align(TopEnd)` + `fade(PlayerFade.Toolbar)`，`contentDescription`/`stateDescription`/`onClick` 沿用播放模式范式，未知时长 `disabled()`，转场期间 `invisibleToUser()` 移出语义树），指针仍由进度画布分流：拖动优先跳转，只有按下未移动即抬起才切换；`PlayerUiState.kt` 新增 `remainingTimeMs` / `formatRemainingTimeMs`（以显示总时长减已播，等价剩余向上取整，且只复用 `formatTimeMs`）；`MiniPlayerBar.kt` + `PlayerTransitionHost.android.kt` 新增 `panelTransferring` 粗粒度布尔（`dockPanelExpanded && (moving || dragging)`，不逐帧读动画），只用于稳定可见文案。
- 口径：剩余 `-mm:ss` 且末尾保留 `-00:00`；≥100 分钟显示 `100:00`；切歌保持模式；退出重进恢复总时长；时长由已知变未知时保留模式、显示 `--:--` 且不可点。
- 已知代价（审查已确认）：进度条右端 48dp 内**静止点按是切换而非跳转**，拖动不受影响；H5 原型进度条无手势，该共存逻辑只能真机回归。另 `#dock-elapsed` / `#dock-duration` 仍沿用旧的 `.slice(0,5)` 截断（边界外，未处理）。
- 测试回归修复：**BUG-1** 原型 `showPlayer` 复位 `durationDisplayMode` 后补调 `updatePlaybackUi()`，暂停态（无 tick）退出重进也立即回到总时长；**OBS-1** Compose 热区宽度/高度改为跟随时间文本实测尺寸（下限 48dp，`toggleZoneWidth/Height`，只在测量变化时重组），修正 `fontScale 2.0` 下固定 48dp 盒覆盖不到文本左半/下半导致误 seek 的问题，行高与 `FullDuration` 锚点不变；**OBS-7** 该测量回调移到 `panelTarget` 外侧，避免「紧凑 dock 分栏 + 面板展开」路径下 `placeWithLayer` 逐帧位移触发约 300ms 的逐帧重组（外侧读到未变换的最终布局，转场期间保持稳定，`Rect` 值相等时不会重组）。
- 已知偏差 **BUG-2（待真机 D2 验证）**：Compose 端退出动画未结束即快速重进时，全屏子树未销毁，`showRemaining` 会保留（原型有显式复位）。不为此扩展 `PlayerTransition` 接口，已在 `PlayerControlsSection` 注释与本文件记录，留待真机 D2 验收后决定是否补一个 `expanded` 派生信号。
- 本轮验证：`npm --prefix docs/ui-prototype run build` 通过；`node scripts/check-playback-accessibility.cjs`（脚本路径已修到 `standalone/`，Tab 顺序与切换/未知时长断言已更新）在容器内用 Chrome 并通过临时副本追加 `--no-sandbox` 跑通；另用临时 CDP 冒烟脚本验证原型切换文案、已播+剩余=总时长、`dataset.totalLabel`、未知时长保持模式、迷你→全屏重置均通过；`sh scripts/check-ui-prototype.sh` 显式执行退出码 0。
- **未执行**：本环境无 JDK 17、Android SDK 与 adb，`checkCodeGuardrails`、`testDebugUnitTest`（含新增 `RemainingTimeFormatTest`）、`:composeApp:assembleDebug` 与 PLW110 真机验收（含 TalkBack、进度条右端点按/拖动共存）均未运行，需在具备环境的机器上补跑。

### 2027-01-01 v1.4.2 发版准备与终验通过

- 修复 `feature/mine/.../MineScreen.kt` 中「已缓存歌曲」入口标题未显式指定 `color = colors.onSurface` 导致的深色模式文字配色问题（`5117cec`）。
- 已将 `v1.4.1` 至 `5117cec` 之间的全部核心模块 JVM 化、纯 JVM 压测调优升格、在线元数据边界规范化、展示层解耦及深色模式修复纳入 `v1.4.2`（`versionCode = 10402999`），更新 [`composeApp/build.gradle.kts`](../composeApp/build.gradle.kts) 兜底版本号为 `"1.4.2"`，并将本周期历史交接条目无损归档至 [`docs/handoff-archive/v1.4.md`](handoff-archive/v1.4.md)。
- 已同步编写 [`docs/releases/v1.4.2.md`](releases/v1.4.2.md)、[`docs/releases/v1.4.2-tech.md`](releases/v1.4.2-tech.md) 与 [`docs/STATUS.md`](STATUS.md)。已完成终验门禁：`XMUSIC_RELEASE_VERSION_NAME=1.4.2` 下 `checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:core:source:jvmTest`、`:core:player:jvmTest`、`:tools:playback-bench:test` 与 `:composeApp:assembleDebug`（412 个任务，Debug APK `22,653,363` 字节 / `21.60 MB`，`versionName = "1.4.2"`，`versionCode = 10402999`）全部通过。

### 2026-12-31 沉浸听歌小游戏 H5（已隔离至 feat/immersive-h5）

- 原 `docs/ui-prototype/standalone/immersive.html` 沉浸听歌、音乐泡泡与指尖烟花 H5 实验原型（含 PLW110 5173 转发预览记录）已无损隔离至独立分支 `feat/immersive-h5`（`382a927`），不纳入 `v1.4.0`，留后续版本继续体验与同步 Compose。

## 5. 历史交接归档索引

> 新会话接手**无需读取**以下归档；仅在排查历史版本问题、回溯真机验收数据或审查结论时按需查阅。

| 版本系列 | 覆盖范围 | 日期区间 | 归档文件 |
| :--- | :--- | :--- | :--- |
| **v1.4** | v1.4.0 – v1.4.2 开发周期 | 2026-12-26 – 2027-01-01 | [`docs/handoff-archive/v1.4.md`](handoff-archive/v1.4.md) |
| **v1.3** | v1.3.0 – v1.3.3 | 2026-12-23 – 2026-12-26 | [`docs/handoff-archive/v1.3.md`](handoff-archive/v1.3.md) |
| **v1.2** | v1.2.0 | 2026-12-22 – 2026-12-23 | [`docs/handoff-archive/v1.2.md`](handoff-archive/v1.2.md) |
| **v1.1** | v1.1.0 – v1.1.5 | 2026-12-16 – 2026-12-22 | [`docs/handoff-archive/v1.1.md`](handoff-archive/v1.1.md) |
| **v1.0** | v1.0.0 – v1.0.3 | 2026-12-14 – 2026-12-16 | [`docs/handoff-archive/v1.0.md`](handoff-archive/v1.0.md) |
| **v0.x** | v0.1.0-alpha – v1.0.0 发布前 | 2026-12-11 – 2026-12-14 | [`docs/handoff-archive/v0.x.md`](handoff-archive/v0.x.md) |

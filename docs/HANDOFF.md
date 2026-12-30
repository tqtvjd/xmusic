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

### 2026-12-30 准备 v1.4.0 发布

- 将本地音乐扫描混排、远程皮肤加速索引与渲染优化、春节提醒、前后台保活及全局视觉对齐改动原子提交至 `dev`（`20c394c`），并按发版归档规范将 `v1.3.3` 周期交接记录无损归档至 [`docs/handoff-archive/v1.3.md`](handoff-archive/v1.3.md)、将 `v1.4.0` 开发周期条目无损归档至 [`docs/handoff-archive/v1.4.md`](handoff-archive/v1.4.md)。
- 更新无标签构建回退版本号为 `1.4.0`，同步更新 [`docs/STATUS.md`](STATUS.md) 与 [`docs/ROADMAP.md`](ROADMAP.md)，补齐[用户更新说明](releases/v1.4.0.md)和[技术日志](releases/v1.4.0-tech.md)。
- 指定 `XMUSIC_RELEASE_VERSION_NAME=1.4.0` 运行全量门禁（`checkCodeGuardrails` 8 类红线、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug`，共 395 个任务）全部通过；H5 原型 Vite 构建与 18 项 `skin-schema.test.mjs` 通过；Debug APK 为 25,941,081 字节，版本元数据 `1.4.0` / `10400999`，包内无 `assets/skins` 且保留 `spring_invite.webp`（39,744 字节）。
- 本次仅在 `dev` 分支准备发布内容，暂未合并 `main`、未推送远端、未打 `v1.4.0` 标签；同级 `xmusic-skins` 仓库推送及真机可选补测（公网皮肤拉取与春节提醒、非空本地曲库播放混排、默认主题首张歌单间距与前后台切回）待后续安排。

## 5. 历史交接归档索引

> 新会话接手**无需读取**以下归档；仅在排查历史版本问题、回溯真机验收数据或审查结论时按需查阅。

| 版本系列 | 覆盖范围 | 日期区间 | 归档文件 |
| :--- | :--- | :--- | :--- |
| **v1.4** | v1.4.0 开发周期 | 2026-12-26 – 2026-12-30 | [`docs/handoff-archive/v1.4.md`](handoff-archive/v1.4.md) |
| **v1.3** | v1.3.0 – v1.3.3 | 2026-12-23 – 2026-12-26 | [`docs/handoff-archive/v1.3.md`](handoff-archive/v1.3.md) |
| **v1.2** | v1.2.0 | 2026-12-22 – 2026-12-23 | [`docs/handoff-archive/v1.2.md`](handoff-archive/v1.2.md) |
| **v1.1** | v1.1.0 – v1.1.5 | 2026-12-16 – 2026-12-22 | [`docs/handoff-archive/v1.1.md`](handoff-archive/v1.1.md) |
| **v1.0** | v1.0.0 – v1.0.3 | 2026-12-14 – 2026-12-16 | [`docs/handoff-archive/v1.0.md`](handoff-archive/v1.0.md) |
| **v0.x** | v0.1.0-alpha – v1.0.0 发布前 | 2026-12-11 – 2026-12-14 | [`docs/handoff-archive/v0.x.md`](handoff-archive/v0.x.md) |

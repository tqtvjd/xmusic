# 工作流、语言与 Git 提交规范

## 1. 全中文规范
- AI 思考过程、对用户的回复、技术文档、代码注释及 Git 提交信息必须全部使用**中文**。
- 代码中的标识符、包名、类名、方法名遵循 Kotlin 英文命名规范，不做拼音命名。

## 2. Git 原子提交与 Conventional Commits
- 所有提交信息必须使用中文 Conventional Commits 格式：
  `<type>(<scope>): <中文简述>`
  - `feat`：新功能（如 `feat(script): 实现 globalThis.lx 请求桥接`）
  - `fix`：缺陷修复（如 `fix(player): 修复切歌时进度条回跳问题`）
  - `refactor`：重构（如 `refactor(source): 抽离元数据分页请求公共逻辑`）
  - `test`：补充或修正测试（如 `test(source): 添加小蜗搜索响应离线解析单测`）
  - `docs`：文档或规范更新（如 `docs(status): 更新 Phase 1 进度状态`）
  - `chore`：工程配置、依赖或脚本调整（如 `chore(init): 初始化 KMP 多模块骨架`）
- **平台称呼合规约束**：所有 Git 提交信息、Release 发布说明及面向用户的提示文案中**禁止出现真实第三方音乐平台名称**，统一使用项目平台别名（小云音乐、小企音乐、小蜗音乐、小枸音乐、小咪音乐、小汽音乐）。
- **原子提交原则**：每个独立功能或阶段完成后再提交，禁止将未通过编译/单测的代码提交到主干。
- **提交前门禁**：每次提交前必须确认 `.\gradlew.bat checkCodeGuardrails`、`.\gradlew.bat testDebugUnitTest :core:model:jvmTest` 与 `.\gradlew.bat :composeApp:assembleDebug` 均通过。

## 3. 契约先行与防失忆
- 开发新模块前，先定义好公共接口与领域模型，再实现具体逻辑与 UI。
- 每完成一个 Phase，必须同步更新 `docs/STATUS.md`；涉及重大技术选型变更时，同步追加 `docs/DECISIONS.md`。
- 新增任何第三方库前，必须先在对话中确认，并统一登记到 `gradle/libs.versions.toml`。

## 4. 发版说明与技术日志规范
- **用户版更新说明（`docs/releases/vX.Y.Z.md`）**：直接展示在应用内升级弹窗和 GitHub Release 顶部。
  - 内容须使用**简短白话**，清楚说明「新增了什么、优化了什么、修复了什么问题」，**不要使用技术术语**（如架构名、类名、协议名、依赖名、底层参数等）。
  - 使用 `• ` 开头的圆点条目，每条简洁聚焦用户可感知的变化，便于升级弹窗悬挂缩进排版。
  - 严格遵守平台称呼合规约束，不出现真实第三方音乐平台名称。
- **技术变更日志（`docs/releases/vX.Y.Z-tech.md`）**：每次准备新版本时同步维护一份对应的技术日志，用于记录本次升级的架构调整、模块变更、协议与模型演进、性能/体积数据、审查修复闭环及提交索引，供开发者与后续排查参考。

## 5. 交接文档按版本归档规范
- **热冷分离**：`docs/HANDOFF.md` 第 4 节「最近一次交接」仅保留**当前最新版本周期**的热数据（目标控制在 200 行以内，确保新会话单次读取完整无截断）。
- **发版即归档**：每次准备新版本（或当前周期累计过多条目）时，将上一已发布版本的交接记录无损迁入 `docs/handoff-archive/v<major>.<minor>.md`（同一 `vX.Y.x` 次版本系列共用一个归档文件，按时间倒序前置追加），并同步更新 `docs/HANDOFF.md` 第 5 节「历史交接归档索引」的覆盖范围。
- **知识沉淀**：长期有效的踩坑经验、平台限制与架构约束应及时沉淀至 `.agents/rules/05-engineering-pitfalls.md` 或 `docs/DECISIONS.md`，不要仅停留在交接记录中。
- **按需查阅**：AI 新会话接手只需阅读 `docs/HANDOFF.md`，**无需主动读取 `docs/handoff-archive/`**，仅在排查特定历史版本问题时按需检索。

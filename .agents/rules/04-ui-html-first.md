# UI 原型先行约束规范（HTML-First）

## 1. 唯一 UI 原型源
- 本仓库的唯一 UI 原型真源位于 `docs/ui-prototype/`（已采用 Vite + 原生 JS/CSS 模块化结构，入口为 `docs/ui-prototype/index.html`，公有样式与组件位于 `src/styles/`、`src/components/`，各独立页面位于 `src/pages/<页面名>/`，独立专题页归档于 `standalone/`，详见 `docs/ui-prototype/README.md`）。
- Compose（以及未来扩展的 iOS / Desktop 等其它端）的视觉样式、布局结构、配色、圆角、间距与交互流程，均须以 `docs/ui-prototype/` 为准。
- 本地预览执行 `npm --prefix docs/ui-prototype run dev`，修改后应执行 `npm --prefix docs/ui-prototype run build` 校验模块导入与语法。

## 2. 标准开发流程
1. **先改 HTML 原型**：任何涉及视觉、布局、交互、配色、字体、图标或文案的 UI 改动，必须先在 `docs/ui-prototype/` 中完成原型更新。
2. **用户确认**：在用户确认 HTML 原型效果与交互逻辑后，再同步实现到 Compose（及未来其它端）。
3. **同步提交要求**：同步代码时，必须在**同一提交**或**前置提交**中包含 `docs/ui-prototype/` 的对应改动。
4. **禁止擅自发散**：Compose 代码中不得出现 `docs/ui-prototype/` 中不存在的页面、弹窗、卡片或组件样式；若发现两端存在偏差，必须以 HTML 原型为准修正（或先更新原型并确认）。

## 3. UI 改动判定范围
以下路径或文件名模式视为 UI 改动，触发原型同步约束：
- `feature/**` 与 `composeApp/src/**/ui/**` 下文件名匹配以下模式的 Kotlin 文件：
  - `*Screen.kt`
  - `*Sheet.kt`
  - `*Section.kt`
  - `*Bar.kt`
  - `*Components.kt`
  - `*Theme*.kt`
  - `*Color*.kt`
- `composeApp/src/androidMain/res/**` 下的资源文件

## 4. 纯逻辑修改豁免
- 若对上述 UI 文件的修改**仅涉及纯逻辑**（如状态流调整、事件透传修复、导入优化、注释补充），完全不影响视觉与交互表现，可在 Git 提交信息中加入 `[skip-proto]` 标记并简述原因，以跳过原型同步检查。
- 严禁滥用 `[skip-proto]` 绕过真实的 UI 改动检查。

## 5. 机器门禁
- 仓库通过 `.githooks/commit-msg` 脚本在提交阶段自动校验上述约束。
- 本地启用方式（首次克隆或初始化后执行一次）：
  ```bash
  git config core.hooksPath .githooks
  ```

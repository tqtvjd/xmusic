# 贡献指南（CONTRIBUTING）

感谢你对 **XMusic** 的关注！在提交代码或发起 Pull Request 前，请先阅读并遵守以下工程规范。

---

## 1. 开发环境准备

- **JDK**：OpenJDK 17
- **Android SDK**：`compileSdk = 35`、`minSdk = 26`
- **启用本地 Git 门禁钩子**（克隆仓库后务必执行一次）：
  ```bash
  git config core.hooksPath .githooks
  ```

---

## 2. UI 原型先行规范（HTML-First）

本项目所有视觉、布局、配色与交互改动，必须遵循 [UI 原型先行规范](.agents/rules/04-ui-html-first.md)：
1. 先在 `docs/ui-prototype/` 中更新 HTML 原型；
2. 确认效果后再同步到 Compose（`feature/**`、`composeApp/src/**/ui/**`）；
3. 同一提交或前置提交必须包含 `docs/ui-prototype/` 的同步变更；
4. 若仅修改 UI 文件中的纯逻辑（不影响视觉与交互），请在提交信息中加入 `[skip-proto]` 并简述原因。

---

## 3. Git 提交规范

所有提交信息须使用**中文 Conventional Commits** 格式：

```text
<type>(<scope>): <中文简述>
```

常用 `type`：`feat`、`fix`、`refactor`、`style`、`test`、`docs`、`chore`。

---

## 4. 提交前门禁检查

发起 PR 或合并前，必须确保以下两条命令在本地全部通过：

```bash
.\gradlew.bat testDebugUnitTest
.\gradlew.bat :composeApp:assembleDebug
```

（Linux / macOS 使用 `./gradlew`）

---

## 5. 架构与合规红线

1. **跨平台洁癖**：`commonMain` 严禁引入 `android.*`、`androidx.*` 或 `java.*`，平台能力必须通过接口或 `expect`/`actual` 隔离。
2. **依赖管理**：所有依赖版本统一登记在 `gradle/libs.versions.toml`；新增第三方依赖前请先在 Issue 中讨论确认。
3. **合规红线（一票否决）**：**严禁**向仓库提交任何第三方音源脚本、版权音频直链、破解接口或抓包 Cookie / 密钥。

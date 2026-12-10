# AI / 开发者接力指南（HANDOFF）

> 任何 AI 助手（Claude、Gemini、Copilot、Cursor、Codex 等）或新开发者接手本项目时，**先读本文件**，再按顺序阅读下列文档。每次结束工作前，**必须更新第 4 节「最近一次交接」**。

## 1. 阅读顺序
1. [`AGENTS.md`](../AGENTS.md) — 最高工程约束（全中文、模块依赖、红线、门禁）
2. [`.agents/rules/`](../.agents/rules/) — 细则：工作流与 Git、KMP 架构、安全合规、UI 原型先行
3. [`docs/STATUS.md`](STATUS.md) — 当前里程碑与踩坑备忘
4. [`docs/ROADMAP.md`](ROADMAP.md) — 优先级待办（P0→P3）
5. [`docs/DECISIONS.md`](DECISIONS.md) — 架构决策记录（不要推翻已定决策，变更须追加 ADR）
6. [`docs/COMPLIANCE.md`](COMPLIANCE.md) — 合规边界
7. 按需：[`docs/UI_DESIGN_SPEC.md`](UI_DESIGN_SPEC.md)、[`docs/ui-prototype/index.html`](ui-prototype/index.html)、[`docs/LX_SPEC_COMPAT.md`](LX_SPEC_COMPAT.md)、[`docs/LOCAL_VERIFY.md`](LOCAL_VERIFY.md)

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

## 4. 最近一次交接
- **日期**：2026-12-10
- **Release 优化与实机验证**：已开启 R8 和资源裁剪，移除扩展 Material Icons 依赖并改用 42 个本地矢量图标。补充 QuickJS JNI 对 `kotlin.Unit` 类名的保留规则，修复混淆后的音源初始化失败。正式签名 APK 为 3.94 MB。PLW110 使用与旧包同签名的 Release 实测副本覆盖安装，已验证 URL 导入、JS 初始化与 `musicUrl`、真实搜索返回、退回桌面后继续播放本地合成音频。测试音源已清理，原音源已恢复。单元测试、Debug 和 Release 构建、原型同步检查通过。
- **优化版发布**：`v0.1.0-alpha02` 包含 R8、资源裁剪和本地矢量图标。首发 APK 为 17.16 MB，其中 DEX 占 15.14 MB。优化后本地 Release APK 为 3.94 MB，缩小约 77%。
- **发布配置**：新增 `.github/workflows/release.yml`，推送版本标签后构建、签名并验证 arm64-v8a APK，再发布到 GitHub Releases。带后缀的版本标签发布为预发布。APK 的版本名称来自标签，内部版本号使用发布工作流运行编号。
- **发布验证**：单元测试、Debug 构建、临时密钥签名的 Release 构建和 `apksigner verify` 均在本地通过，已核对 APK 的版本名称和内部版本号。
- **首次发布**：正式签名密钥库和公钥证书已生成并验证，文件保存在仓库之外。发布所需的四项 GitHub Actions Secrets 已由维护者配置。首发标签为 `v0.1.0-alpha01`，发布产物在对应的 GitHub Release 中核对。
- **完成**：同步搜索页平台弹窗与 HTML 原型，修复 `AnimatedVisibility` 的重载解析编译错误。单元测试、Debug APK 构建和原型同步检查通过。已在 PLW110 上覆盖安装并核对版本 `0.1.0-alpha01`（版本号 `1`）。中文 README 已加入 6 张应用截图，图片位于 `docs/screenshots/`。
- **进行中 / 下一步**：ROADMAP P1 —— 首次启动许可协议弹窗与音源引导（先做 HTML 原型）、统一三态页面、系统音频行为实机验证。
- **已知问题**：`composeApp/.../App.kt:289` 存在重复 label 编译警告（不影响构建）。

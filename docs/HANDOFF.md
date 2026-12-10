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
- **日期**：2026-12-11
- **Android 播放引导和错误条**：应用内主动播放且未导入音源时弹出居中引导，可前往自定义音源。迷你播放条和全屏控制器共用错误条，独立定位在控制区域上方。首次向上滑入，重试出现相同错误时左右轻晃两下，从最后一次失败起 4 秒自动收起，开始播放或切换音源时清除。新增相同错误重试、续时和播放成功清除的回归测试，单元测试、Debug 构建和原型同步检查通过。
  模拟器已验证引导弹窗，以及迷你播放条错误出现、重试续时、收起和控件位置。系统界面反复无响应或断开，未完成全屏错误条和导入跳转的模拟器复核。
- **播放错误条动效和收起时机（HTML 原型）**：错误条首次出现时从下方 8 px 淡入，显示期间再次触发相同错误会轻微左右晃动两下，并从本次失败重新计时。最后一次失败满 4 秒自动收起，成功尝试播放或切换演示音源状态时立即清除。Edge 已验证迷你播放条、全屏控制器、计时和减少动态效果设置。单元测试、Debug 构建和原型同步检查通过。
- **播放错误条定位（HTML 原型）**：错误条独立定位在迷你播放条和全屏控制器上方，入场动画仅作用于错误条。播放器已暂停时，播放失败仅更新提示。Edge 逐帧核对了错误条出现时两处控制器的位置和动画，以及全屏错误条消失时的控制器位置。单元测试、Debug 构建和原型同步检查通过。
- **音源导入页空态（HTML 原型）**：按历史原型恢复「尚未导入任何音源」及上方导入方式说明。Edge 已核对从播放引导跳转后的空态和三种导入入口，单元测试、Debug 构建和原型同步检查通过。
- **播放引导和错误提示（HTML 原型）**：未导入音源时在尝试播放前弹出居中引导，支持取消和跳转至音源导入区。已导入但初始化失败时，在迷你播放条和全屏播放器的控制区域上方显示带感叹号图标的错误提示，保留歌曲信息。Edge 已核对弹出时机、取消后重试、导入跳转、错误显示与恢复播放。单元测试、Debug 构建和原型同步检查通过，等待确认原型。
- **许可协议门禁（Compose 同步）**：`App` 启动先从 `UserPreferencesStorage` 读取 `agreement_accepted_version`，未达到 `AgreementDocument.VERSION` 时仅渲染 `AgreementGateScreen`，不初始化业务 ViewModel/数据；同意后写入 SharedPreferences 并进入主界面，拒绝通过 `MainActivity` 的 `finish()` 退出。设置 → 关于新增「用户许可协议」入口与独立 `AgreementDocumentScreen`（`showAgreementDocument` 由 MainActivity 管理，系统返回与页面返回均可关闭）。协议文案集中在 `composeApp/.../agreement/AgreementDocument.kt`，与 COMPLIANCE 第 4 节、HTML 原型一致；24 小时条款保持用户义务措辞，未加入自动清理。`XMusicIcons.Agreement` 为对应入口图标。`testDebugUnitTest` 与 `:composeApp:assembleDebug` 均通过。
- **合规闭环（原型与协议）**：`docs/ui-prototype/index.html` 新增首启许可协议页（必须同意，拒绝显示退出态）、设置 → 关于「用户许可协议」入口与协议文档页，全部使用 `docs/COMPLIANCE.md` 第 4 节协议草案 v1.0；已在本地 HTTP 预览中验证首启展示、同意进入主界面、关于入口打开与返回。24 小时条款按洛雪 PactModal 口径改为用户义务（“使用者务必在 24 小时内清除版权数据”），未加入强制自动清理逻辑。首启协议与关于入口的 Compose 同步待用户确认原型后进行；`testDebugUnitTest` 与 `:composeApp:assembleDebug` 已通过。
- **封面渐现**：`XMusicCoverImage` 的 `AsyncImage` 改为通过 `ImageRequest` 指定 `crossfade(300)`，封面加载完成后 300ms 交叉淡入，淡入期间底层音符占位自然透出，全部使用该组件的页面统一生效。`testDebugUnitTest` 与 `:composeApp:assembleDebug` 均通过。
- **CI 版本号解析加固**：`composeApp/build.gradle.kts` 的 `git describe` 改为容错读取，在无标签、浅克隆或非 Git 环境下回退到 `versionCode = 1`、`versionName = 0.0.0-dev`，不再导致配置阶段失败。`.github/workflows/ci.yml` 的构建任务 checkout 改为 `fetch-depth: 0`，确保标签可用。已用伪造 `GIT_DIR` 模拟非 Git 环境验证配置阶段通过，`testDebugUnitTest` 与 `:composeApp:assembleDebug` 均通过。
- **Android 设置与缓存弹窗**：按 HTML 原型同步自动播放、本地音频缓存和 WebDAV 入口图标，以及 WebDAV 页的密码显隐、备份和恢复图标。设置、显示设置、自定义音源和 WebDAV 页的返回图标统一为 22 dp，设置条目右箭头为 18 dp。自定义音源空态按原型仅显示文字。缓存设置采用两列三行单选卡片和右上角关闭按钮，保留实时用量、档位设置和清空入口。单元测试、Debug 构建和原型同步检查通过。Android 模拟器已核对设置、显示设置、自定义音源和 WebDAV 页的图标，以及密码显隐。浅色和深色下均核对了缓存弹窗，已验证档位更新、重开后选中状态、右上角关闭和系统返回，并使用空缓存验证了清空入口。
- **缓存弹窗与图标 HTML 原型**：Edge 已验证桌面与移动尺寸、浅色与深色主题、WebDAV 入口和缓存操作。WebDAV 入口云朵内采用并排的单边折线箭头，上箭头向左出头，下箭头向右出头。
- **设置页 HTML 原型**：对照现有 Compose 页面补齐下次进入自动播放、本地音频缓存设置和 WebDAV 同步。缓存采用 128 MB 示例用量，支持更改上限与清空。WebDAV 提供表单、密码显隐、脚本备份开关、模拟连接和备份反馈，以及合并或覆盖恢复弹窗。Edge 已验证桌面和移动尺寸下的设置流程，单元测试、Debug 构建和原型同步检查通过。
- **排行榜分类与酷狗分页修复**：按洛雪移动版 v1.9.4 对齐酷我、酷狗、QQ 音乐、网易云的榜名、栏目 ID 和顺序。QQ 有声榜无音乐曲目详情，暂不展示。酷狗改用洛雪的公开榜单接口，页面以每页 100 首取完后续页并保持顺序，网络红歌榜实测 570 首、TOP500 实测 500 首。网易云按榜单曲目 ID 补齐仅返回预览详情的榜单。逐榜在线验证酷狗 51、酷我 43、网易云 42、QQ 音乐 24、小咪 9 个榜单均返回曲目。酷狗古典榜按曲目哈希去重后为 99 首，网易云黑胶 VIP 爱搜榜可取得 50/52 首详情。新增离线回归覆盖接口、解析和酷狗整榜播放。全量单元测试、Debug 构建和原型同步检查通过，未做真机页面验收。
- **其余平台排行榜核查**：对照洛雪移动版 v1.9.4，并用 XMusic 当前请求验证全部 22 个已配置榜单。网易云 4 榜、QQ 音乐 7 榜均返回曲目且榜名对应。酷我 5 榜均返回曲目，`292` 实为铃声榜，`158` 在当前接口名为「短视频热歌酷我排行榜」，洛雪沿用「抖音热歌榜」。酷狗 6 榜中，`23784` 在现用接口缺少 `songs`，洛雪的 `mobilecdnbj.kugou.com/api/v3/rank/song` 通过 HTTP 返回 100 首，直接改成 HTTPS 存在证书域名不匹配。`31308` 和 `31310` 分别对应内地榜和欧美榜。酷狗现用接口每页返回 30 首，排行榜页面只请求第一页。汽水音乐未注册到应用，洛雪也无对应的平台。此次仅核查并记录结果。
- **设置页版本修复**：Android 入口从已安装软件包读取版本名称，设置页使用该值。基于当前提交和版本修复文件隔离构建并用正式证书签名，已覆盖安装 PLW110。设置页和 Android 应用信息均显示 `0.1.0-alpha02`。安装前后的应用 UID、数据目录和首次安装时间一致，音源及启用状态、试听记录、播放偏好和 WebDAV 配置已核对。单元测试、Debug 与 Release 构建、原型同步检查通过。
- **小咪音乐排行榜**：按洛雪移动端修正榜名与栏目 ID，改用咪咕公开栏目接口并解析 `columnInfo.contents[].objectInfo`。旧接口实测返回 HTTP 200 和 HTML，新接口对保留的 9 个榜单均返回曲目。欧美榜返回业务错误 `302001`，暂不展示。已加入离线回归测试，`testDebugUnitTest` 和 `:composeApp:assembleDebug` 均通过。
- **正式包实机安装**：PLW110 通过 Android 签名轮换从调试签名迁移到正式签名，再覆盖安装 GitHub Release 的 `v0.1.0-alpha02` 原始 APK。已核对安装包 SHA-256、版本号 `2`、应用 UID 与首次安装时间。原音源及启用状态、15 条试听记录和 WebDAV 配置均已保留，冷启动及播放进度推进通过。设置页仍读取 `AppInfo.VERSION` 的固定旧版本号。
- **Android Baseline Profile 评估**：本地 Release APK 已打包依赖库的 `baseline.prof` 和 `baseline.profm`，合计约 6.6 KiB。合并规则包含 Compose 和 Coil，尚无 `com.xmusic` 规则。建议保留现有配置，暂缓自定义 Profile，待首次启动流程稳定后，用真机 Macrobenchmark 对比现状与加入应用规则后的冷启动耗时。GitHub Release APK 手动安装后，由 ProfileInstaller 将规则交给系统后台编译，首启收益尚未实测。单元测试与 Debug 构建门禁通过。
- **Release 优化与实机验证**：已开启 R8 和资源裁剪，移除扩展 Material Icons 依赖并改用 42 个本地矢量图标。补充 QuickJS JNI 对 `kotlin.Unit` 类名的保留规则，修复混淆后的音源初始化失败。正式签名 APK 为 3.94 MB。PLW110 使用与旧包同签名的 Release 实测副本覆盖安装，已验证 URL 导入、JS 初始化与 `musicUrl`、真实搜索返回、退回桌面后继续播放本地合成音频。测试音源已清理，原音源已恢复。单元测试、Debug 和 Release 构建、原型同步检查通过。
- **优化版发布**：`v0.1.0-alpha02` 包含 R8、资源裁剪和本地矢量图标。首发 APK 为 17.16 MB，其中 DEX 占 15.14 MB。优化后本地 Release APK 为 3.94 MB，缩小约 77%。
- **发布配置**：新增 `.github/workflows/release.yml`，推送版本标签后构建、签名并验证 arm64-v8a APK，再发布到 GitHub Releases。带后缀的版本标签发布为预发布。APK 的版本名称来自标签，内部版本号使用发布工作流运行编号。
- **发布验证**：单元测试、Debug 构建、临时密钥签名的 Release 构建和 `apksigner verify` 均在本地通过，已核对 APK 的版本名称和内部版本号。
- **首次发布**：正式签名密钥库和公钥证书已生成并验证，文件保存在仓库之外。发布所需的四项 GitHub Actions Secrets 已由维护者配置。首发标签为 `v0.1.0-alpha01`，发布产物在对应的 GitHub Release 中核对。
- **完成**：同步搜索页平台弹窗与 HTML 原型，修复 `AnimatedVisibility` 的重载解析编译错误。单元测试、Debug APK 构建和原型同步检查通过。已在 PLW110 上覆盖安装并核对版本 `0.1.0-alpha01`（版本号 `1`）。中文 README 已加入 6 张应用截图，图片位于 `docs/screenshots/`。
- **下一步建议**：优先领取 ROADMAP P1 的系统音频与权限实机验证，先在真机走通未导入音源引导、导入跳转及全屏错误条，再验证音频焦点、耳机与蓝牙、通知权限和后台保活。统一三态页面反馈可随后推进。
- **已知问题**：`composeApp/.../App.kt:289` 存在重复 label 编译警告（不影响构建）。

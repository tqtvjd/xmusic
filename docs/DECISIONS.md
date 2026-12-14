# XMusic 架构决策记录 (ADR)

本文件记录项目关键技术选型与架构决策，避免后续开发反复推翻已对齐的方案。

---

## ADR-001：选择 KMP + Compose Multiplatform 作为跨平台方案
- **决策**：采用 Kotlin Multiplatform (KMP) + Compose Multiplatform (CMP)，V1 优先交付 Android，同时保持核心层与 UI 层在 `commonMain` 的跨平台兼容性。
- **原因**：
  1. V1 强依赖 Android 后台播放（Media3 `MediaSessionService`）、Material 3 动态取色与 Edge-to-Edge，KMP 在 Android 上零桥接成本。
  2. JS 沙箱（`quickjs-kt`）与网络层（Ktor）可在 `commonMain` 共享，未来扩展 iOS / Desktop 时核心业务与大部分 UI 可直接复用。

## ADR-002：采用方案 A（内置公开元数据适配 + 自定义 JS 脚本解析 `musicUrl`）
- **决策**：参考 `lx-music-mobile`，App 内置各平台公开的搜索/歌词元数据适配层（不含音频直链），用户导入的自定义 JS 脚本仅负责解析 `musicUrl`。
- **原因**：直接兼容社区现有的绝大多数 LX 自定义音源脚本，降低用户使用门槛；同时保持合规边界（App 本身不内置任何音频破解直链）。

## ADR-003：V1 首发元数据平台选择 `kw`（酷我）与 `wy`（网易云）
- **决策**：V1 优先实现 `kw` 与 `wy` 两个平台的搜索与 LRC 歌词元数据适配，跑通全链路后再在 V2 逐步扩展 `tx`、`kg`、`mg`。
- **原因**：控制 V1 复杂度，聚焦先把搜索 → 音源解析 → 后台播放 → 歌词同步闭环打磨稳定。

## ADR-004：选用 `quickjs-kt` 作为跨平台 JS 脚本沙箱引擎
- **决策**：在 `:core:script` 中使用 `io.github.dokar3:quickjs-kt` 运行 LX 自定义源 JS 脚本。
- **原因**：原生支持 KMP（Android / iOS / JVM）、协程友好、内存占用极低、无 UI 容器生命周期隐患，且可直接执行纯 JS 脚本（相比 `Zipline` 仅支持 Kotlin/JS 编译产物更符合兼容需求）。

## ADR-005：Android 播放引擎选用 Jetpack Media3，UI 采用 Material 3 动态取色
- **决策**：`:core:player` 对 `commonMain` 暴露跨平台 `AudioPlayerController` 接口，`androidMain` 使用 Jetpack Media3（`ExoPlayer` + `MediaSessionService`）实现；UI 使用 Material 3 并支持 Android 12+ 动态取色。
- **原因**：Media3 是 Android 官方推荐的后台音频播放与系统媒体通知栏标准方案，稳定且与 Compose 状态流结合自然。

## ADR-006：共享播放指令和恢复规则，保留平台会话适配

2026-12-12。应用壳的 PlaybackControls 统一迷你栏、详情页与桌面的主键和切歌分发，默认收藏继续由用户偏好模块维护。未创建播放器时，模式和收藏读取断点，不因操作偏好启动服务。播放队列、预置替换和请求生命周期由 core:player 管理。系统会话保留 Media3 原生播放、暂停和恢复媒体项协议，手动切歌复用控制器规则，已有预置项按索引定位以免再次触发切歌指令。系统与桌面恢复共享断点装载、缓存选择和 25 秒时限。界面继续观察各自需要的状态投影，桌面仅临时叠加服务启动提示。

## 2026-12-14 · GitHub 正式版更新检测

本地与发布工作流统一由 Gradle 按版本名编码，取消运行编号和单独的编号覆盖。主版本 0–209，次版本和补丁 0–99。每个补丁预留 1000 个编号，alpha、beta、rc 分别以 0、100、200 为基数加序号 1–99，正式版取 999。发布按版本递增，避免重复序号（如 rc1 和 rc01）。旧正式版 v1.0.0 编号 4，旧本地构建编号 1000000，新规则同名版本编号 10000999。

工作流读取 APK 构建元数据生成 update.json，和签名 APK 一同上传。客户端只查询最新正式版附件并限定下载路径。第一阶段由浏览器下载，清单摘要供人工核对，应用不负责安装或校验下载后的文件。

## 2026-12-14 · 清单验签与下载线路

发布工作流在签名 APK 的同一步使用已有发布密钥。Python 生成 UTF-8 JSON 正文，JDK 17 用 SHA256withRSA 对域分隔前缀 `XMusic-update-v1`、一个 LF 和原始正文签名。清单保留旧字段，另附 `signedPayload` 字符串及 Base64 `signature`。客户端只解析通过公钥验签的正文，并核对兼容字段、包名对应的仓库路径和 ABI。轮换发布密钥前，须先向旧客户端分发支持新公钥的版本，并同步更新签名脚本中的公钥摘要。

检查从官方入口开始，慢请求在 1.5 秒和 3 秒时分别并发请求 ghfast.top、gh-proxy.org。镜像与官方遵守相同的验签规则，旧缓存不能提示降级。代理能看到请求的公共资源地址及客户端网络信息。下载线路独立选择，默认 ghfast.top，记住上次选择。验签仅保障清单内容，浏览器负责下载，Android 系统负责安装时的应用签名校验。首次启用验签的版本发布前，旧版未签名清单会被拒绝。

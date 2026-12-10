# XMusic

[English](README.en.md) | 简体中文

基于 **Kotlin Multiplatform (KMP)** 与 **Compose Multiplatform (CMP)** 构建的开源空壳音乐播放器。采用“元数据适配层 + 自定义 JS 音源脚本沙箱”解耦设计，不内置任何音频直链或版权内容，由用户自行导入兼容 `globalThis.lx` v2 规范的自定义音源脚本进行播放。

## 应用截图

| 发现 | 排行榜 | 搜索 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/discover.jpg" alt="发现页" width="220"> | <img src="docs/screenshots/charts.jpg" alt="排行榜页" width="220"> | <img src="docs/screenshots/search.jpg" alt="搜索页" width="220"> |

| 我的 | 设置 | 播放 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/profile.jpg" alt="我的页面" width="220"> | <img src="docs/screenshots/settings.jpg" alt="设置页" width="220"> | <img src="docs/screenshots/player.jpg" alt="播放页" width="220"> |

---

## 核心特性

- **安全沙箱音源扩展**：基于 `quickjs-kt` 运行用户导入的 LX 自定义音源脚本，仅暴露 `globalThis.lx` 白名单 API，禁止本地文件读写，强制 5s 初始化超时与 15s 请求超时熔断。
- **多平台聚合搜索与歌单发现**：支持元数据聚合搜索、歌单广场（标签筛选与排序）、排行榜以及 LRC 歌词解析与点击跳转。
- **后台播放与播控队列**：Android 端基于 Media3 (`MediaSessionService`) 实现后台服务、通知栏播控与队列状态机，支持音质自动降级。
- **个人中心与数据同步**：支持收藏分类管理、播放历史记录，以及基于 WebDAV 的多端数据备份与同步。
- **Material 3 现代设计**：Android 12+ 支持动态取色（Dynamic Color）与 Edge-to-Edge 沉浸体验。

---

## 模块架构

严格遵循单向依赖原则，保持 `commonMain` 跨平台洁癖，便于后续扩展 Desktop / iOS：

```text
feature:search / feature:player / feature:source / feature:discover
        │
        ▼
core:source  /  core:player  /  core:designsystem
        │
        ▼
core:script  /  core:network
        │
        ▼
   core:model  (纯 Kotlin 领域模型，零 UI/平台/网络依赖)
```

---

## 快速构建

### 环境要求
- **JDK**：OpenJDK 17
- **Android SDK**：`minSdk = 26`，`compileSdk = 35`，`targetSdk = 35`
- **构建工具**：Gradle 8.11.1 / AGP 8.8.0 / Kotlin 2.1.20 / Compose Multiplatform 1.7.3

### 本地开发与构建
```bash
# 1. 克隆仓库后启用本地 Git 门禁钩子（UI 原型同步检查）
git config core.hooksPath .githooks

# 2. 运行全量单元测试（Windows）
.\gradlew.bat testDebugUnitTest

# 3. 构建 Debug APK（Windows）
.\gradlew.bat :composeApp:assembleDebug
```

Linux / macOS 请将 `.\gradlew.bat` 替换为 `./gradlew`。

---

## 如何导入音源

1. 启动应用后，进入 **音源管理** 页面。
2. 选择导入您自行准备的、兼容 `globalThis.lx` v2 协议的自定义 JS 音源脚本。
3. 导入并启用后即可在搜索、歌单与排行榜中正常解析播放。

> **重要提示**：本项目**不内置、不提供、不分发**任何音源脚本或音频资源链接。

---

## 免责声明

1. **仅供学习与技术交流**：XMusic 是一个开源的客户端播放器技术演示与学习项目。
2. **不提供版权内容**：本项目不内置、不存储、不分发任何受版权保护的音频文件、直链或破解接口；所有元数据均来自外部公开平台接口，版权归各自平台与权利人所有。
3. **用户自负其责**：用户自行导入的第三方 JS 音源脚本及其产生的一切网络请求与内容访问行为，均由用户自行承担法律责任，与本项目作者及贡献者无关。
4. **版权数据清除**：使用过程中产生的音频缓存等版权数据，本项目不拥有其所有权，请在 24 小时内自行清除。
5. **非商业**：本项目完全免费、无广告，严禁用于任何商业用途或违反当地法律法规的场景。
6. **侵权删除**：若本项目无意中侵犯了您的合法权益，请通过 GitHub Issue 或安全联系渠道告知，我们将在核实后第一时间处理或移除相关内容。

---

更多合规说明见 [docs/COMPLIANCE.md](docs/COMPLIANCE.md)。

## 参与贡献

欢迎阅读 [贡献指南 (CONTRIBUTING.md)](CONTRIBUTING.md) 与 [行为准则 (CODE_OF_CONDUCT.md)](CODE_OF_CONDUCT.md)。

## 开源协议

本项目基于 [Apache License 2.0](LICENSE) 开源，版权归属与引用声明见 [NOTICE](NOTICE)。

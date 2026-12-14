# XMusic

[English](README.en.md) | 简体中文

XMusic 是一款用 Kotlin Multiplatform 和 Compose Multiplatform 构建的开源 Android 音乐播放器。你可以跨平台搜索歌曲、浏览歌单和排行榜。播放时，需要自行导入兼容的 LX 自定义音源脚本。应用不内置音源脚本、音频直链或音乐资源。

### 致敬洛雪音乐

XMusic 的音乐解析设计参考了洛雪音乐（[LX Music](https://github.com/lyswhut/lx-music-mobile)）。我们借鉴了它将歌曲信息查询与播放地址解析分开的思路，并参考了 `globalThis.lx` 自定义音源接口。感谢洛雪音乐作者和社区把这些设计与实践开源，向先驱者致敬。

## 应用截图

以下为 PLW110 真机截图，使用珊瑚红主题和双列歌单布局。

| 歌单 | 排行榜 | 搜索 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/discover.jpg" alt="双列歌单与底部迷你播放器" width="220"> | <img src="docs/screenshots/charts.jpg" alt="排行榜页" width="220"> | <img src="docs/screenshots/search.jpg" alt="聚合搜索结果与音质标识" width="220"> |

| 我的 | 设置 | 播放 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/profile.jpg" alt="我的页面" width="220"> | <img src="docs/screenshots/settings.jpg" alt="设置页" width="220"> | <img src="docs/screenshots/player.jpg" alt="唱片封面与同步歌词" width="220"> |

---

## XMusic 的特色

- **一次搜索，挑选不同版本**。聚合搜索把不同平台的结果放在一起，歌手、专辑和音质标识一目了然。也可以切换到单个平台查找。
- **歌词跟得上，睡前听得完**。点击歌词就能跳到对应段落，遇到歌词偏快或偏慢时可以调整时间偏移。睡眠定时支持播完当前歌曲再暂停。
- **从桌面直接控歌**。Android 后台播放接入 Media3，支持通知栏控制。桌面小组件提供 4×1 紧凑版和 4×2 展开版。
- **按自己的习惯布置界面**。歌单列数和主题色都可以调整，Android 12 及以上还可跟随系统动态取色。
- **自己掌握备份**。通过自己的 WebDAV 服务备份和恢复收藏分组、试听记录与播放偏好。
- **限制脚本权限**。自定义音源在 QuickJS 沙箱内运行，不能直接读写本地文件。脚本初始化限时 5 秒，单次网络请求限时 15 秒。详见 [LX 接口兼容说明](docs/LX_SPEC_COMPAT.md)。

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

1. 打开 **我的 → 设置 → 自定义音源管理**。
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

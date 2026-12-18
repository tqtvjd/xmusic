<div align="center">
  <img src="docs/assets/logo.svg" alt="XMusic Logo" width="96" height="96">
  <h1>XMusic</h1>
  <p>基于 Kotlin Multiplatform 与 Compose Multiplatform 构建的开源 Android 空壳音乐播放器</p>

  <p>
    <a href="https://github.com/tqtvjd/xmusic/releases/latest">
      <img src="https://img.shields.io/github/v/release/tqtvjd/xmusic?label=Release&color=FA2D48" alt="Latest Release">
    </a>
    <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?logo=android&logoColor=white" alt="Android 8.0+">
    <img src="https://img.shields.io/badge/ABI-arm64--v8a-555555" alt="arm64-v8a">
    <a href="LICENSE">
      <img src="https://img.shields.io/github/license/tqtvjd/xmusic?color=blue" alt="Apache-2.0 License">
    </a>
  </p>

  <p>
    简体中文 | <a href="README.en.md">English</a>
  </p>

  <p>
    <a href="#下载与安装">下载安装</a> ·
    <a href="#应用截图">应用截图</a> ·
    <a href="#核心特色">核心特色</a> ·
    <a href="#如何导入音源">导入音源</a> ·
    <a href="#免责声明">免责声明</a>
  </p>

  <p>
    <a href="https://t.me/+H_MtWF-zyYRmOWI1"><img src="docs/assets/telegram.svg" alt="" width="20" height="20" align="absmiddle"> <strong>加入 Telegram 技术交流社群</strong></a>
    <br>
    欢迎来聊聊 XMusic 的开发与使用，分享经验、反馈问题或提出新想法。
  </p>
</div>

---

XMusic 采用“元数据适配层 + 自定义 JS 音源脚本沙箱”解耦设计。你可以跨平台搜索歌曲与歌单、浏览排行榜与推荐歌单；播放时需自行导入兼容 `globalThis.lx` v2 协议的自定义音源脚本。**本应用不内置、不提供、不分发任何音源脚本、音频直链或受版权保护的音乐资源。**

## 致敬洛雪音乐

XMusic 的音乐解析设计参考了洛雪音乐（[LX Music](https://github.com/lyswhut/lx-music-mobile)）。我们借鉴了它将歌曲信息查询与播放地址解析解耦的思路，并兼容 `globalThis.lx` 自定义音源接口。感谢洛雪音乐作者与开源社区的长期沉淀，向先驱者致敬。

---

## 下载与安装

- **正式版下载**：前往 [GitHub Releases](https://github.com/tqtvjd/xmusic/releases/latest) 下载最新的 `xmusic-v*-arm64-v8a.apk`。
- **运行要求**：Android 8.0 及以上（API 26+），当前正式包仅包含 `arm64-v8a` 架构。
- **应用内更新**：内置多线路更新检测（支持加速线路与 GitHub 官方直连），检查更新时自动验证版本清单签名，确保安装包来源可信。

---

## 应用截图

以下为 PLW110 真机截图，使用珊瑚红主题与双列歌单布局。

| 歌单 | 排行榜 | 搜索 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/discover.jpg" alt="双列歌单与底部迷你播放器" width="220"> | <img src="docs/screenshots/charts.jpg" alt="排行榜页" width="220"> | <img src="docs/screenshots/search.jpg" alt="聚合搜索结果与音质标识" width="220"> |

| 我的 | 设置 | 播放 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/profile.jpg" alt="我的页面" width="220"> | <img src="docs/screenshots/settings.jpg" alt="设置页" width="220"> | <img src="docs/screenshots/player.jpg" alt="唱片封面与同步歌词" width="220"> |

---

## 核心特色

- **聚合搜索歌曲与歌单**：支持「歌曲 / 歌单」双分类搜索、自动滚动分页与多平台聚合对比，歌手、专辑与音质标识一目了然，也可切换单平台检索。
- **沉浸播放与精准歌词**：支持点击歌词跳转、歌词时间偏移与对齐方式调整、唱盘双线交织 / 氛围背景音波动效；提供「智能跳过」时长异常曲目与睡眠定时（支持播完当前曲目后暂停）。
- **桌面控歌与后台播控**：基于 Android Media3 实现后台播放与通知栏控制，提供 **4×1 紧凑版** 与 **4×2 展开版** 桌面播放挂件。
- **Material 3 个性化外观**：支持多套主题色、歌单列数自定义与 Edge-to-Edge 沉浸布局，Android 12+ 支持跟随系统动态取色（Dynamic Color）。
- **云端与本地双备份**：支持 **WebDAV** 跨设备同步，也支持 **本地导入与导出**（XMusic `.json` 完整备份及洛雪音乐 `.lxmc` 歌单备份）。
- **安全沙箱与脚本限权**：自定义音源在 `quickjs-kt` 沙箱中运行，仅暴露 `globalThis.lx` 白名单 API，禁止本地文件读写，强制 5 秒初始化超时与 15 秒网络请求超时。详见 [LX 接口兼容说明](docs/LX_SPEC_COMPAT.md)。

---

## 如何导入音源

1. 打开 **我的 → 设置 → 自定义音源管理**。
2. 选择导入您自行准备的、兼容 `globalThis.lx` v2 协议的自定义 JS 音源脚本。
3. 导入并启用后，即可在搜索、歌单与排行榜中正常解析播放。

> **重要提示**：本项目**不内置、不提供、不分发**任何音源脚本或音频资源链接。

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

## 本地构建

### 环境要求
- **JDK**：OpenJDK 17
- **Android SDK**：`minSdk = 26`，`compileSdk = 35`，`targetSdk = 35`
- **构建工具**：Gradle 8.11.1 / AGP 8.8.0 / Kotlin 2.1.20 / Compose Multiplatform 1.7.3

### 常用命令
```bash
# 1. 克隆仓库后启用本地 Git 门禁钩子（UI 原型同步检查）
git config core.hooksPath .githooks

# 2. 运行全量单元测试（Windows）
.\gradlew.bat testDebugUnitTest

# 3. 构建 Debug APK（Windows，也可直接双击 scripts/build-debug.bat）
.\gradlew.bat :composeApp:assembleDebug
```

Linux / macOS 请将 `.\gradlew.bat` 替换为 `./gradlew`。

---

## 免责声明

1. **仅供学习与技术交流**：XMusic 是一个开源的客户端播放器技术演示与学习项目。
2. **不提供版权内容**：本项目不内置、不存储、不分发任何受版权保护的音频文件、直链或破解接口；所有元数据均来自外部公开平台接口，版权归各自平台与权利人所有。
3. **用户自负其责**：用户自行导入的第三方 JS 音源脚本及其产生的一切网络请求与内容访问行为，均由用户自行承担法律责任，与本项目作者及贡献者无关。
4. **版权数据清除**：使用过程中产生的音频缓存等版权数据，本项目不拥有其所有权，请在 24 小时内自行清除。
5. **非商业**：本项目完全免费、无广告，严禁用于任何商业用途或违反当地法律法规的场景。
6. **侵权删除**：若本项目无意中侵犯了您的合法权益，请通过 GitHub Issue 或安全联系渠道告知，我们将在核实后第一时间处理或移除相关内容。

更多合规说明见 [docs/COMPLIANCE.md](docs/COMPLIANCE.md)。

---

## 参与贡献

欢迎阅读 [贡献指南 (CONTRIBUTING.md)](CONTRIBUTING.md) 与 [行为准则 (CODE_OF_CONDUCT.md)](CODE_OF_CONDUCT.md)。

## 开源协议

本项目基于 [Apache License 2.0](LICENSE) 开源，版权归属与引用声明见 [NOTICE](NOTICE)。

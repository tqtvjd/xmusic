# XMusic 项目进度与环境基线

## 环境基线
- **包名**：`com.xmusic.app`
- **Android SDK**：`minSdk = 26`，`compileSdk = 35`，`targetSdk = 35`
- **JDK**：OpenJDK 17
- **构建工具**：Gradle 8.11.1 / AGP 8.8.0 / Kotlin 2.1.20 / Compose Multiplatform 1.7.3

---

## V1 里程碑状态

| 阶段 | 内容 | 状态 | 验收条件 |
| :--- | :--- | :--- | :--- |
| **Phase 0** | 工程骨架、AI 规范、M3 动态取色空壳 | ✅ 已完成 | `testDebugUnitTest` 与 `:composeApp:assembleDebug` 通过 |
| **Phase 1** | `:core:model`、`:core:network`、`:core:script`（`quickjs-kt` + `globalThis.lx` v2） | ✅ 已完成 | Mock LX 脚本 `inited`、`musicUrl`、超时熔断单测通过 |
| **Phase 2** | `:core:source`（`kw`/`wy` 搜索与 LRC 歌词解析） | ✅ 已完成 | 离线 Fixture 单测通过，支持酷我/网易云搜索、歌词与音质降级 |
| **Phase 3** | `:core:player`（Android Media3 + 后台服务 + 队列状态机） | ✅ 已完成 | 队列与播控单测通过，Media3 后台服务与 Manifest 注册就绪 |
| **Phase 4** | `:feature:source`、`:feature:search`、`:feature:player` UI 联调闭环 | ✅ 已完成 | 全量单测与 `:composeApp:assembleDebug` 通过，V1 闭环达成 |
| **Phase 5** | `:feature:discover`（歌单广场/排行榜）、设置导航与 M3 视觉升级 | ✅ 已完成 | 4 Tab 导航、歌单/榜单适配、歌词点击跳转与全量门禁通过 |
| **Phase 6 (P0)** | 开源准备（Apache-2.0、双语 README、协作模板与 GitHub Actions CI） | ✅ 已完成 | 门禁脚本回归、单测与 `:composeApp:assembleDebug` 通过 |
| **Phase 6.5** | 合规闭环（首启许可协议门禁、关于页协议入口、24 小时条款文案） | ✅ 已完成 | 首启未同意不可用、拒绝退出、同意状态持久化；协议文档页可查看与返回；门禁通过 |

---

## 踩坑与注意事项备忘

- `quickjs-kt` `1.0.1`/`1.1.0` 基于 Kotlin 2.3.0 与 compileSdk 36/37 发布；在当前工具链（Kotlin 2.1.20 + compileSdk 35）下锁定为 `1.0.0-alpha13`，后续整体升级工具链时再同步升级。

## P1 首批验收

- 2026-12-11，P1-01 直链缓存隔离和 P1-02 音频缓存完整性验收通过。强制重跑全量单测 109 项，Debug APK 构建通过。P1-02 在 PLW110（Android 16）使用无联网权限的独立包通过专项测试。
- 2026-12-11，P1-03 系统音频与权限在 PLW110（Android 16）完成整轮复验：媒体键通路、音频焦点（短暂 / 持续 / 允许闪避）、通知权限允许与拒绝、前台服务后台与灭屏保活通过；耳机实物线控与蓝牙断开因缺配件记阻塞；最近任务划掉为 ColorOS `o-stop` 强制停止的 ROM 行为，不作为应用侧缺陷。上一轮定位的灭屏自动切歌崩溃已由预置队列修复，灭屏连续切歌复验通过。详见 [实机验证记录](P1_ANDROID_AUDIO_VERIFY.md)。
- 2026-12-11，首启音源引导：未导入音源时点击播放弹出居中引导弹窗，可选择「暂不导入」或跳转到音源页（空态提供「去导入音源」并高亮三个导入入口）；已导入但初始化失败由控制器上方错误条提示。歌单首页不再内嵌引导卡。HTML 原型与 Compose 同步，PLW110 真机与无头浏览器截图验证通过，门禁通过。
- 2026-12-11，`core:script` 补齐引擎侧诊断能力：只读诊断快照（运行代次、初始化与解析耗时、能力列表、失败阶段与首行原因）与独立沙箱 `healthCheck`，新增 6 条回归。`feature:source` 现有诊断界面尚未接入该接口，按 P1-07 继续。
- 候选包覆盖安装及性能采样按 P1-06 推进。详见 [实施任务与验收契约](IMPLEMENTATION_PLAN.md)。

## P1-05B 与 P2 首批验收（内核 / 持久化层）

- 2026-12-11，`P1-05B` 发现页首屏缓存生命周期落地：新增 `DiscoverCachePolicy`（歌单 30 分钟 / 榜单 60 分钟新鲜期，32 键与 8 MiB 双上限）与 LRU 索引 `DiscoverCacheIndex`；`SongListCacheStorage` / `LeaderboardCacheStorage` 增加带写入时刻的 `loadEntry` / `saveEntry`，Android 实现改为条目 + 索引文件。歌单与榜单 ViewModel 新鲜命中零请求、`refresh()` 强制回源、同条件在途去重、失败只留旧数据，`DiscoverCacheLifecycleTest` 9 条回归。`P1-05A`（`core:source` 元数据缓存）未在本次范围内。
- 2026-12-11，`P2-01` 搜索历史持久化与去重落地：`SearchHistoryStore` 负责去首尾空格、按「关键词 + 平台」去重置顶、20 条上限与清空；`SearchViewModel` 仅在提交搜索时写入；`AndroidSearchHistoryStorage` 以 SharedPreferences + JSON 持久化；Koin 已注册并在 `commonAppModule` 注入、`androidAppModule` 完成 Android binding。`SearchHistoryStoreTest` 7 条、`SearchViewModelTest` 5 条通过。历史展示与回填 UI 未接入。
- 2026-12-11，`P2-02` 睡眠定时内核落地：`core:player` 新增 `SleepTimer`，支持 15 / 30 / 60 分钟与「播完当前曲目」，基于单调时钟、到期统一走 `pause()`，`SleepTimerTest` 9 条回归通过。**尚未接入 Koin 与播放页 UI**，进程内状态不持久化。

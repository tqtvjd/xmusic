# XMusic 项目进度与环境基线

2026-12-12，桌面小组件与歌词偏移两项收尾入库并推送。小组件补齐服务端命令通道、系统媒体恢复与 R 类接线后，`1525faf` 与 `d69bf91` 已可独立构建。歌词偏移按方案乙改为双向 ±10 秒自由可调，负方向不再按首行时间钳制；点击歌词会接管高亮直到播放越过下一行，调偏移或切歌时交回播放推导。PLW110 真机逐项通过，全量 210 项单测、Debug 构建与原型门禁通过。 [歌词偏移验收](LYRIC_OFFSET_VERIFY.md) · [进度接力](HANDOFF.md#4-最近一次交接)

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
- 2026-12-11，P1-07 音源诊断已接入。播放引擎快照按脚本及运行代次更新，健康检查使用独立沙箱并保留自己的报错。HTML 确认后同步 Android，Android 9 模拟器截图对照覆盖语法错误导致的初始化失败、实际约 15 秒的播放地址解析超时，以及切到备用源后解析未执行、暂无报错。离线回归覆盖切走再切回、旧回调迟到和调用方初始化超时。全量 178 项单测、Debug APK 构建和原型同步检查通过。
- 候选包覆盖安装及性能采样按 P1-06 推进。详见 [实施任务与验收契约](IMPLEMENTATION_PLAN.md)。

## P1-05B 与 P2 首批验收（内核 / 持久化层）

- 2026-12-11，P2-01、P2-02 与 P1-04A 的 HTTP 交互在 HTML 原型确认后同步 Android。PLW110（Android 16）用独立 Debug 包对照三处截图，实测搜索历史点选回填、复搜、一键清除，定时档位、倒计时、取消与进程重启。睡眠定时选项按平台选择弹窗同步为两列选择卡片。用三段 12 秒合成音频验证曲尾手动切歌不暂停、后台及锁屏自然结束后暂停。固定档位到期由虚拟时钟回归覆盖。WebDAV 取消确认后零鉴权请求，确认后本地连接成功，恢复遇到跨端口 302 时目标服务未收到鉴权请求。
- 2026-12-11，P1-04A 完成 Android Keystore 存储及凭据恢复引导。PLW110 用旧版模拟凭据验证升级后清理明文、原连接成功、密文放置于系统备份排除目录、密文损坏时保留地址和目录，并在重新保存后恢复连接。提示和按钮按用户反馈缩小，HTML 与真机卡片完成截图对照。
- 2026-12-11，P1-04B 完成恢复预检、8 MiB 响应限额、缺省字段兼容和跨文件事务。合并保留本地偏好与同标识脚本，覆盖保留旧备份未提供的字段，空脚本段保留本地脚本。Android 9 模拟器隔离包验证脚本文件不可写、偏好提交失败以及提交前后真实杀进程，分别核对旧数据保留、冷重启回滚和冷重启保留新数据。

- 2026-12-11，`P1-05B` 发现页首屏缓存生命周期落地：新增 `DiscoverCachePolicy`（歌单 30 分钟 / 榜单 60 分钟新鲜期，32 键与 8 MiB 双上限）与 LRU 索引 `DiscoverCacheIndex`；`SongListCacheStorage` / `LeaderboardCacheStorage` 增加带写入时刻的 `loadEntry` / `saveEntry`，Android 实现改为条目 + 索引文件。歌单与榜单 ViewModel 新鲜命中零请求、`refresh()` 强制回源、同条件在途去重、失败只留旧数据，`DiscoverCacheLifecycleTest` 9 条回归。`P1-05A`（`core:source` 元数据缓存）未在本次范围内。
- 2026-12-11，`P1-05A` 实现歌词与封面地址生命周期，保留 200/400 条上限。单测覆盖新鲜命中、过期并发、取消接手、失败重试、短期空结果和平台隔离。独立 Android 包验证旧版缓存迁移、访问顺序淘汰及损坏记录恢复。候选包仍需复核二次播放时的界面与系统封面。
- 2026-12-11，`P2-01` 搜索历史持久化与去重落地：`SearchHistoryStore` 负责去首尾空格、按「关键词 + 平台」去重置顶、20 条上限与清空；`SearchViewModel` 仅在提交搜索时写入；`AndroidSearchHistoryStorage` 以 SharedPreferences + JSON 持久化；Koin 已注册并在 `commonAppModule` 注入、`androidAppModule` 完成 Android binding。`SearchHistoryStoreTest` 7 条、`SearchViewModelTest` 5 条通过。历史展示与回填 UI 未接入。
- 2026-12-11，`P2-02` 睡眠定时内核落地：`core:player` 新增 `SleepTimer`，支持 15 / 30 / 60 分钟与「播完当前曲目」，基于单调时钟、到期统一走 `pause()`，`SleepTimerTest` 9 条回归通过。**尚未接入 Koin 与播放页 UI**，进程内状态不持久化。

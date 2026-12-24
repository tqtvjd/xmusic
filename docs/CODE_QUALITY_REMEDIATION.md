# XMusic 代码质量审查整改排期与执行看板

> 本文档固化 2026-12-16 全项目代码质量深度审查的缺陷清单、分阶段排期、具体落地方案与验收标准。
> **跨会话接力规则**：任何 AI 或开发者接手整改时，直接从下方看板中领取第一个 `[ ]`（未开始）或 `[/]`（进行中）任务，按任务卡片中的文件与验收要求实施，完成后将状态更新为 `[x]`、回填验证结果与日期，并同步更新 [HANDOFF.md](HANDOFF.md)。
> **门禁约定**：每批任务完成后必须通过 `.\gradlew.bat testDebugUnitTest` 与 `.\gradlew.bat :composeApp:assembleDebug`；纯逻辑/安全/性能改动提交信息加 `[skip-proto]`，涉及视觉/交互变更必须先改 `docs/ui-prototype/` 经确认后再同步 Compose。

---

## 总览进度看板

### Phase 1 · 止血（安全漏洞 / 死循环 / 崩溃 / ANR / Release 混淆）
| 状态 | 编号 | 优先级 | 任务标题 | 涉及模块 | 验收测试 / 产物 | 完成记录 |
| :---: | :--- | :---: | :--- | :--- | :--- | :--- |
| [x] | `CQ-1-01` | P0 | 修复 `AndroidAudioCacheManager` 锁定分片淘汰死循环与锁交错 | `core:player` | `AudioCachePolicyTest` 补 locked span 淘汰单测 | 2026-12-16 已完成并通过全量门禁 |
| [x] | `CQ-1-02` | P0 | QuickJS 沙箱加固（内存/栈上限、隐藏 `__lxHost` + `hostToken` 鉴权、并发限流、音频直链 Scheme 校验、响应体上限） | `core:script`, `composeApp` | 新增 `LxSandboxSecurityTest` | 2026-12-16 已完成并通过全量门禁 |
| [x] | `CQ-1-03` | P0 | 修复 `LxBackupCodec` 畸形 JSON 崩溃与导入失败误报成功 | `composeApp` | `LxBackupCodecTest` 补畸形类型与写盘失败测试 | 2026-12-16 已完成并通过全量门禁 |
| [x] | `CQ-1-04` | P0 | 修复 `MainActivity` SAF 主线程读写/OOM 与 `openRelease` Scheme 白名单 | `composeApp`, `core:network` | `UpdateViewModelTest` 补白名单单测 + 异步 IO 改造 | 2026-12-16 已完成并通过全量门禁 |
| [x] | `CQ-1-05` | P0 | 修复桌面小组件封面主线程未捕获异常与全局 `CoroutineExceptionHandler` | `composeApp` | `PlaybackWidget` 异常兜底 + 全局 Handler | 2026-12-16 已完成并通过全量门禁 |
| [x] | `CQ-1-06` | P0 | 补齐 Release 自定义 `proguard-rules.pro`、Release 日志收敛与 `allowBackup` 备份隔离 | `composeApp` | `composeApp/proguard-rules.pro` + `allowBackup=false` | 2026-12-16 已完成并通过全量门禁 |
| [x] | `CQ-1-07` | P0 | 消除 `AndroidUserPreferencesStorage` 主线程同步 `commit()` 阻塞 | `composeApp` | `apply()` 替换主线程 `commit()` + 异常日志留痕 | 2026-12-16 已完成并通过全量门禁 |

### Phase 2 · 性能、功耗与并发稳定
| 状态 | 编号 | 优先级 | 任务标题 | 涉及模块 | 验收测试 / 产物 | 完成记录 |
| :---: | :--- | :---: | :--- | :--- | :--- | :--- |
| [x] | `CQ-2-01` | P0 | 修复 `SongListScreen` 顶层无限骨架动画永久重组 | `core:designsystem`, `feature:discover` | `rememberSkeletonAlphaState` 延迟到 Draw 阶段读值 | 2026-12-16 已完成并通过全量门禁 |
| [x] | `CQ-2-02` | P0 | 播放动效接入生命周期暂停 + 消除转场 Composition 读值与高频对象分配 | `core:designsystem`, `feature:player` | `PlayerTransitionHost` / `XMusicPlaybackWave` / `PlayerArtwork` / `PlayerSharedContent` 优化 | 2026-12-16 已完成并通过全量门禁 |
| [x] | `CQ-2-03` | P0 | 修复发现页缓存命中未取消在途请求导致的跨平台/跨榜单数据污染 | `feature:discover` | `SongListViewModel` / `LeaderboardViewModel` 取消与条件校验 | 2026-12-16 已完成并通过全量门禁 |
| [x] | `CQ-2-04` | P0 | `Media3AudioPlayerEngine` 主线程收敛与 `DefaultAudioPlayerController` `requestId` 防撕裂 | `core:player` | 原子 `isReleased`/`commandGeneration` + `requestId` 校验 | 2026-12-16 已完成并通过全量门禁 |
| [x] | `CQ-2-05` | P0 | `NotificationArtworkBitmapLoader` 线程池拆分、原图回收与缓存生命周期管理 | `core:player` | 3 线程有界池 + 原图 `recycle()` + `decodeBitmap` 兜底 | 2026-12-16 已完成并通过全量门禁 |
| [x] | `CQ-2-06` | P1 | 播放器队列预加载上限、暂停态误触发智能跳过、服务与小组件并发及 `positionMs` 切片修复 | `core:player`, `composeApp` | 预加载限 3 首/10s 超时 + 小组件状态切片 + `FLAG_UPDATE_CURRENT` | 2026-12-16 已完成并通过全量门禁 |
| [x] | `CQ-2-07` | P1 | `core:source` 单平台超时、`TrackMetadataCache` 取消竞态、防 JSON 注入、小枸歌词失败区分与合规参数清理 | `core:source` | `SourceSafetyRegressionTest`（防注入 + 畸形歌词区分）+ 6s 单源超时 + 小枸 `userid/vip` 归零 | 2026-12-16 已完成并通过全量门禁 |
| [x] | `CQ-2-08` | P1 | `core:network` 共享 OkHttp 连接池、Ktor `HttpTimeout`、日志 URL 脱敏、WebDAV 路径校验与同步/更新 `isBusy` 兜底 | `core:network`, `composeApp` | `HttpRequestSpecTest` 补日志脱敏单测 + WebDAV 防 `..` + `try-finally` | 2026-12-16 已完成并通过全量门禁 |
| [x] | `CQ-2-09` | P1 | 前端细节修复（`XMusicSegmentedTabBar`、`PlayerViewModel` 歌词降级、`LyricOffsetStore` 写盘锁、`SourceViewModel` 互斥） | `core:designsystem`, `feature:*` | 扫光延迟读值 + 缓存歌词防清空 + 写盘 `Mutex` + 健康检查取消追踪 | 2026-12-16 已完成并通过全量门禁 |

### Phase 3 · 架构解耦与技术债偿还
| 状态 | 编号 | 优先级 | 任务标题 | 涉及模块 | 验收测试 / 产物 | 完成记录 |
| :---: | :--- | :---: | :--- | :--- | :--- | :--- |
| [x] | `CQ-3-01` | P1 | 解耦 `feature:source` 跨层依赖（移除僵尸依赖与 `QuickJsLxScriptEngine` 具体实现类耦合） | `feature:source`, `composeApp` | `feature:source` 源码零引用 `QuickJsLxScriptEngine`，由 `AppModule` 注入引擎工厂 | 2026-12-16 已完成并通过全量门禁 |
| [x] | `CQ-3-02` | P1 | 净化 `core:model`（移除协程依赖、`PlaybackMode` 注解、`WebDavConfig` 脱敏 `toString`、开启 `jvm()` 门禁） | `core:model` | `:core:model:jvmTest` + `WebDavModelsTest` 全绿 | 2026-12-16 已完成并通过全量门禁 |
| [x] | `CQ-3-03` | P1 | 拆分 `composeApp` 物理模块（新增 `:feature:mine`、`:feature:settings`、`:feature:sync`）并清理 `App.kt` UI 副作用 | `composeApp`, `feature:mine`, `feature:settings`, `feature:sync`, `core:model` | 剥离 18 个文件（约 3,900+ 行）至三个单向无循环依赖的新 Feature 模块，全量 14 模块门禁通过 | 2026-12-16 已完成并通过全量门禁 |
| [x] | `CQ-3-04` | P2 | 构建与冷启动优化（`abiFilters` 移入 `release`、`resetReceiverState` 防冗余 IPC、发现页缓存存储去重） | `composeApp` | Debug 支持 x86_64 模拟器 + 抽取 `AndroidDiscoverCacheStorage<T>` | 2026-12-16 已完成并通过全量门禁 |
| [x] | `CQ-3-05` | P2 | 算法优化、测试基建升级、删除音源二次确认弹窗与 48dp 无障碍热区（原型先行同步 Compose） | 全模块 | `composeApp` 接入 `kotlinx-coroutines-test`、`core:designsystem` 建 `commonTest`、`LrcParser` $O(N+M)$ 双指针、`LxScriptMetaParser` 头注释收紧、HTML 与 Compose 同步删除音源二次确认弹窗、48dp 无障碍热区及平台浮层尖角偏移修复 | 2026-12-16 已完成并通过全量门禁 |

---

## Phase 1 详细落地方案（任务卡片）

### `CQ-1-01` · 修复 `AndroidAudioCacheManager` 锁定分片淘汰死循环与锁交错
- **目标文件**：
  - `core/player/src/androidMain/kotlin/com/xmusic/core/player/AndroidAudioCacheManager.kt`
  - `core/player/src/androidUnitTest/kotlin/com/xmusic/core/player/AudioCachePolicyTest.kt`
- **落地改动**：
  1. 在 `DynamicLruCacheEvictor.evictToLimit(cache, requiredSpace)` 中，不再无限取 `leastRecentlyUsed.first()`：记录本轮已尝试且未能移除的 `CacheSpan`（或遍历按 LRU 排序的快照），当 `cache.removeSpan(candidate)` 调用后 `currentSize` 未减少（或该 span 仍存在于 `leastRecentlyUsed` 中，说明处于 locked 状态）时，跳过该 span 继续尝试下一个；若所有候选均无法移除则立即 `break`。
  2. 避免 `updateMaxCacheSizeBytes` 与 `evictToLimit` 产生不必要的双锁交错：释放 `synchronized(this)` 快照后再调用 `cache.removeSpan(candidate)`，不依赖队首不变假设。
- **验收**：在 `AudioCachePolicyTest` 中新增单测，模拟 `Cache.removeSpan` 对首个/全部 locked span 不触发 `onSpanRemoved` 的场景，验证 `evictToLimit` 跳过 locked span 移除后续可删项，且全部被锁时正常退出不死循环。

### `CQ-1-02` · QuickJS 沙箱加固
- **目标文件**：
  - `core/script/src/commonMain/kotlin/com/xmusic/core/script/LxScriptSession.kt`
  - `core/script/src/commonMain/kotlin/com/xmusic/core/script/QuickJsLxScriptEngine.kt`
  - `core/script/src/commonMain/kotlin/com/xmusic/core/script/LxBootstrapScript.kt`
  - `composeApp/src/commonMain/kotlin/com/xmusic/app/di/AppModule.kt`
  - `core/script/src/commonTest/kotlin/com/xmusic/core/script/LxSandboxSecurityTest.kt`（新增）
- **落地改动**：
  1. **内存与栈上限**：`LxScriptSession` 创建 `QuickJs` 后立即配置 `engine.memoryLimit = 32L * 1024 * 1024`（32 MiB）与 `engine.maxStackSize = 512L * 1024`（512 KiB）。
  2. **`close()` 幂等与 use-after-close 防护**：增加原子状态 `closed = MutableStateFlow(false)`，`close()` 用 `compareAndSet(false, true)` 防重复释放；`evaluateOwned` 进入前检查 `if (closed.value) throw CancellationException("Session closed")`。
  3. **隐藏 `__lxHost` 与冻结全局 API**：`LxBootstrapScript` IIFE 顶部立即 `const host = globalThis.__lxHost; delete globalThis.__lxHost;`；内部桥接回调 `__lxDispatchRequest` / `__lxOnHttpResult` / `__lxOnTimer` / `__lxForgetCallbacks` 使用 `Object.defineProperty(..., { writable: false, configurable: false, enumerable: false })` 锁定；`currentScriptInfo` 改用 `JSON.parse(...)` 安全注入。
  4. **单会话并发限流**：`LxScriptSession` 限制活跃 HTTP 请求 ≤ 16、活跃定时器 ≤ 64，超限时拒绝并返回明确错误/跳过。
  5. **网络与直链安全边界**：
     - `QuickJsLxScriptEngine.handleBridgeHttpRequest` 校验 URL 必须为 `http://` 或 `https://`，方法限制白名单 `GET/POST/HEAD/PUT`，阻断 `localhost` / `127.0.0.1` / `0.0.0.0` / `::1` / `10.*` / `172.16-31.*` / `192.168.*` / `169.254.*` 等环回与私网主机字面量；
     - `parseDispatchResponse` 强校验返回音频 URL 必须以 `http://` 或 `https://` 开头，拒绝 `file://`/`content://` 等本地协议；
     - `AppModule` 为脚本引擎注入独立 `maxResponseBytes = 2 * 1024 * 1024`（2 MiB）的 `NetworkHttpClient`（不复用无上限客户端，防止大响应体 OOM）。
     - 注：彻底的 `JS_SetInterruptHandler` 字节码中断与 OkHttp 级 DNS Rebinding 防护受限于当前 `quickjs-kt` alpha API 能力，本次先将 `evaluate` 隔离或限制并发并记录后续升级跟踪项。
- **验收**：新增 `LxSandboxSecurityTest`，覆盖 `__lxHost` 已被删除、非法 `file://` 直链被拒绝、内网/环回 URL 被拒绝、超限定时器/HTTP 被拦截、`close()` 幂等、深递归受控失败不崩进程。

### `CQ-1-03` · 修复 `LxBackupCodec` 畸形 JSON 崩溃与导入失败误报成功
- **目标文件**：
  - `composeApp/src/commonMain/kotlin/com/xmusic/app/sync/LxBackupCodec.kt`
  - `composeApp/src/commonMain/kotlin/com/xmusic/app/storage/UserPreferencesStorage.kt`
  - `composeApp/src/commonMain/kotlin/com/xmusic/app/sync/LocalBackupViewModel.kt`
  - `composeApp/src/commonTest/kotlin/com/xmusic/app/sync/LxBackupCodecTest.kt`
- **落地改动**：
  1. `LxBackupCodec.parseLxBackup` 全量替换 `.jsonObject` / `.jsonArray` / `.jsonPrimitive` 强转为安全转型 `as? JsonObject` / `as? JsonArray` / `as? JsonPrimitive`，并在入口整体 `runCatching` 统一返回 `AppResult.Failure(AppError.ParseError(...))`。
  2. `UserPreferencesViewModel.mergeImportedFavoriteGroups` 在 `storage.saveFavoriteCollection(...)` 返回 `false` 时返回失败（`AppResult.Failure` 或 `null`），`LocalBackupViewModel` 收到失败时展示保存失败错误，禁止误报“导入完成”。
- **验收**：`LxBackupCodecTest` 补充 `{"type":[],"data":"bad"}`、`{"type":"playListPart_v2","data":{"list":{}}}`、`{"type":"playList_v2","data":{"defaultList":"bad"}}` 等畸形 JSON 用例，验证全部返回 `AppResult.Failure` 而不抛异常。

### `CQ-1-04` · 修复 `MainActivity` SAF 主线程读写/OOM、回调丢失与 `openRelease` Scheme 白名单
- **目标文件**：
  - `composeApp/src/androidMain/kotlin/com/xmusic/app/MainActivity.kt`
  - `core/network/src/commonMain/kotlin/com/xmusic/core/network/ReleaseUpdates.kt`
  - `composeApp/src/commonTest/kotlin/com/xmusic/app/UpdateViewModelTest.kt`
- **落地改动**：
  1. `MainActivity` 中 `filePickerLauncher`、`backupImportLauncher`、`backupExportLauncher` 的全部 `contentResolver.openInputStream/openOutputStream` I/O 移入 `lifecycleScope.launch(Dispatchers.IO)`，完成后切回主线程回调；`filePickerLauncher` 增加 2 MiB 字节上限校验，超限提示错误而非 OOM。
  2. 为 `ReleaseUpdates` / `UpdateRoute` 增加公共校验方法 `isAllowedReleaseDownloadUrl(url: String): Boolean`，强制要求 `https://` 且 host 属于 `UpdateRoute.entries` 允许域名集合（含 `github.com` / `objects.githubusercontent.com` 及配置线路域名）；`MainActivity.openRelease` 调用前强校验，非法 URL 拒绝拉起 `ACTION_VIEW`。
- **验收**：补充单测验证 `https://github.com/...`、`https://ghfast.top/...` 放行，`http://...`、`file://...`、`intent://...`、未知域名均被拒绝。

### `CQ-1-05` · 修复桌面小组件封面主线程未捕获异常与全局 `CoroutineExceptionHandler`
- **目标文件**：
  - `composeApp/src/androidMain/kotlin/com/xmusic/app/widget/PlaybackWidgetProvider.kt`
  - `composeApp/src/androidMain/kotlin/com/xmusic/app/di/AndroidAppModule.kt`
- **落地改动**：
  1. `PlaybackWidgetProvider` 的 `coverJob` 将 Coil 请求与 `toBitmap()` 放入 `withContext(Dispatchers.IO)`，用 `try-catch` 捕获 `Exception`（忽略并重抛 `CancellationException`），失败时记录日志并回退占位图。
  2. `onReceive` 中使用 `context.applicationContext as? XMusicApplication ?: return`，`startForegroundService` 补充捕获 `SecurityException`。
  3. `AndroidAppModule` 为全局 `CoroutineScope` 挂载 `CoroutineExceptionHandler`，统一记录未捕获异常防止击穿主进程。
- **验收**：静态核对异常路径，单测与 Debug 构建通过。

### `CQ-1-06` · 补齐 Release 自定义 `proguard-rules.pro`、Release 日志收敛与 `allowBackup` 备份隔离
- **目标文件**：
  - `composeApp/proguard-rules.pro`（新增）
  - `composeApp/build.gradle.kts`
  - `composeApp/src/androidMain/AndroidManifest.xml`
  - `composeApp/src/androidMain/kotlin/com/xmusic/app/XMusicApplication.kt`
- **落地改动**：
  1. 新增 `composeApp/proguard-rules.pro`：保留 `SourceFile,LineNumberTable`、保活 `AppWidgetProvider`/`BroadcastReceiver`/`Service` 及 `kotlinx.serialization` 相关类、在 Release 剥离 `android.util.Log.v/d`。
  2. `composeApp/build.gradle.kts` 的 `release` buildType 引入 `"proguard-rules.pro"`。
  3. `AndroidManifest.xml` 将 `android:allowBackup` 改为 `false`（应用已提供完整本地备份与 WebDAV 加密同步，避免 `shared_prefs` 和本地脚本经系统自动备份泄漏）；`usesCleartextTraffic` 待 Phase 2 盘点完小蜗/小枸 HTTP 接口与用户自定义直链策略后再收紧，避免误伤现有播放功能。
  4. `XMusicApplication.kt` 中 `Log.d("XMusicWidget", ...)` 改为经 `AppLogger` 输出，消除硬编码 `Log.d`。
- **验收**：`:composeApp:assembleDebug` 通过，规则语法合法。

### `CQ-1-07` · 消除 `AndroidUserPreferencesStorage` 主线程同步 `commit()` 阻塞
- **目标文件**：
  - `composeApp/src/androidMain/kotlin/com/xmusic/app/storage/AndroidUserPreferencesStorage.kt`
- **落地改动**：
  1. `savePlaybackSnapshot` 改用 `apply()`（或专用后台串行写盘队列），避免每次切歌/暂停在主线程阻塞 fsync。
  2. `saveFavoriteCollection` 保留同步返回布尔语义以兼容现有事务与接口契约，但在非关键路径（常规播放快照与普通偏好）避免主线程 `commit()`；并将大 JSON 编码前置异常隔离与日志记录补齐（保留 Phase 3 迁移至异步 DataStore/分文件存储的演进路径）。
- **验收**：现有偏好与恢复事务单测全部通过。

---

## Phase 2 / Phase 3 关键注意事项（留给后续会话）
- **Phase 2 (`CQ-2-01` ~ `CQ-2-09`)**：全部为纯逻辑与性能优化，不改变视觉外观与交互，提交时统一带 `[skip-proto]`。
- **Phase 3 (`CQ-3-05`)**：涉及“删除音源二次确认弹窗”及无障碍热区调整，若改变视觉布局须先同步 `docs/ui-prototype/index.html` 经用户确认后再改 Compose。
- **明文流量 (`usesCleartextTraffic`)**：在 `CQ-2-07` 完成 `core:source` 小蜗/小枸 HTTP 升级评估后，再决定 `network_security_config.xml` 的精确放行策略（是否保留自定义音频直链 HTTP 兼容）。

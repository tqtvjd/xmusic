# AI / 开发者接力指南（HANDOFF）

> 任何 AI 助手（Claude、Gemini、Copilot、Cursor、Codex 等）或新开发者接手本项目时，**先读本文件**，再按顺序阅读下列文档。每次结束工作前，**必须更新第 4 节「最近一次交接」**。

## 1. 阅读顺序
1. [`AGENTS.md`](../AGENTS.md) — 最高工程约束（全中文、模块依赖、红线、门禁）
2. [`.agents/rules/`](../.agents/rules/) — 细则：工作流与 Git、KMP 架构、安全合规、UI 原型先行
3. [`docs/STATUS.md`](STATUS.md) — 当前里程碑与踩坑备忘
4. [`docs/ROADMAP.md`](ROADMAP.md) — 产品目标、现状、优先级与发布条件。实施前查阅[任务与验收契约](IMPLEMENTATION_PLAN.md)
5. [`docs/DECISIONS.md`](DECISIONS.md) — 架构决策记录（不要推翻已定决策，变更须追加 ADR）
6. [`docs/COMPLIANCE.md`](COMPLIANCE.md) — 合规边界
7. 按需：[`docs/UI_DESIGN_SPEC.md`](UI_DESIGN_SPEC.md)、[`docs/ui-prototype/index.html`](ui-prototype/index.html)、[`docs/LX_SPEC_COMPAT.md`](LX_SPEC_COMPAT.md)、[`docs/LOCAL_VERIFY.md`](LOCAL_VERIFY.md)、[TRAE 宝接力说明](EXTERNAL_AI_HANDOFF.md)、[`docs/CODE_QUALITY_REMEDIATION.md`](CODE_QUALITY_REMEDIATION.md)（全项目代码质量审查整改排期与进度看板）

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

### 2026-12-25 准备 v1.3.2 发布

- 将「我的收藏」全部收藏跨分组搜索/新版排版/多选分组弹窗/公共组件统一与「歌单详情」固定封面圆角面板升级原子提交至 `main`（`80d9da9`），并还原无关的 `.github/workflows/release.yml` 换行符状态。
- 更新无标签构建回退版本为 `1.3.2`，补齐[用户更新说明](releases/v1.3.2.md)和[技术日志](releases/v1.3.2-tech.md)。
- 指定 `XMUSIC_RELEASE_VERSION_NAME=1.3.2` 运行三项门禁全部通过（395 个任务），Debug 包元数据为 `1.3.2` / `10302999`（24,529,864 字节）；复验各平台在线接口契约测试 60 通过 / 0 失败 / 2 跳过。
- 本次仅准备本地提交和附注标签 `v1.3.2`。推送 `main` 与 `v1.3.2` 标签会触发 GitHub Actions 签名发布。

### 2026-12-25 「我的收藏」全部收藏跨分组搜索、新版排版、多选分组弹窗与公共组件统一（H5 + Compose 同步及对抗式审查闭环）

- **H5 原型确认与微调**（[docs/ui-prototype/index.html](ui-prototype/index.html)）：
  - 顶栏合并为 `52px` 单行（`←` + `我的收藏` + 无外边框主色选中态 `歌曲 | 歌单` 分段胶囊 + `⋮` 更多菜单收口「导入外部歌单 / 管理收藏分组 / 新建收藏分组」）。
  - 分组条首位新增虚拟分组 `全部 (去重总首数)`、末尾内联 `+ 新建` 胶囊；切分组保留搜索词；单分组搜索支持「其他分组 +K · 搜全部」与 0 匹配「在全部收藏中查看」兜底；歌单 Tab 复用吸顶搜索框。
  - 抽取全局 `.play-all-pill`（对齐排行榜 36px 规格）统一排行榜、歌单详情、我的收藏、试听记录 4 处；「收藏到分组」弹窗升级为多选模式（回显全部所属分组、取消勾选支持移除、全取消切换为「移除收藏」）。
- **公共组件抽取与升级**（`core:designsystem`）：
  - 新增 [XMusicPlayAllButton.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/XMusicPlayAllButton.kt) 并统一替换 [LeaderboardScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/LeaderboardScreen.kt)、[SongListDetailScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListDetailScreen.kt)、[FavoritesScreen.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/FavoritesScreen.kt)、[ListeningHistoryScreen.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/ListeningHistoryScreen.kt) 共 4 处。
  - 升级 [XMusicInlineSearchBar.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/XMusicInlineSearchBar.kt) 为圆角胶囊版（Draw 阶段延迟聚焦边框、搜索收起键盘清焦点、未聚焦点清空不强弹键盘），收藏页与播放队列共用；[XMusicTrackRow.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/XMusicTrackRow.kt) 新增限宽 `extraTag` 支持「全部收藏」视图轻标所属分组。
- **Compose 同步与多选分组弹窗**：
  - 新增 [AllFavoritesHelper.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/AllFavoritesHelper.kt) 与单测 [AllFavoritesHelperTest.kt](../feature/mine/src/commonTest/kotlin/com/xmusic/feature/mine/AllFavoritesHelperTest.kt)（5 项），重构 [FavoritesScreen.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/FavoritesScreen.kt)、[FavoriteSortComponents.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/FavoriteSortComponents.kt)、[FavoriteCategoryPickerSheet.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/FavoriteCategoryPickerSheet.kt) 与 [App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt)（我的大卡片曲目数改为全量去重总数）。
- **独立对抗式审查闭环（0 P0 + 5 P1 + 5 P2 全部修复）**：
  - **[P1]** 修复大列表异步排序吸顶锚定提前消费竞态（改为按目标 `(sortBy, sortOrder)` + 索引就绪校验）；为 `XMusicTrackRow` 的 `extraTag` 限制最大宽度 `108dp` 防挤没歌手/专辑；顶栏适配 `<372dp` 窄屏与大字号，列表动作条改用 `FlowRow` + 48dp 热区防截断；单次 `remember(categories)` 派生全量条目/标签/计数消除击键重复去重；多选弹窗裁剪失效分组 ID、改为 `heightIn` 防大字号裁切。
  - **[P2]** 带搜索词切入空分组保留搜索栏防隐形残留；拆分歌曲/歌单 Tab 独立 `LazyListState`；多选弹窗新建输入框补齐键盘 `ImeAction.Done` 回车提交；`XMusicInlineSearchBar` 搜索后清焦点且未聚焦点清空不强弹键盘；单分组 0 匹配时隐藏动作条重复「搜全部」胶囊（H5 与 Compose 同步）。
- **歌单详情固定封面 + 上滑圆角面板遮盖（H5 & Compose 双端同步 + 真机实测通过）**（[SongListDetailScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListDetailScreen.kt) & [docs/ui-prototype/index.html](ui-prototype/index.html)）：
  - **三层重构**：移除原 `HeroBottomArchShape`，改为 Layer 1 固定沉浸封面底层（不随列表上滑，文案区随上滑柔和淡暗，简介展开按钮视觉留在底层、透明热区位于滚动占位层防截流与漂移）+ Layer 2 透明滚动层携带实底圆角内容面板整体上滑遮盖（播放全部顶距收紧为 `12.dp`，顶部圆角随滑动后半程从 `20.dp` 平滑归零至 `0.dp`）+ Layer 3 顶栏与吸顶播放全部栏永远在最顶层。
  - **顶栏跟手渐现与零抖动吸顶**：上滑 `10%` 行程即提前开始渐现，经 `≥ 140dp` 行程随滑动距离 0 延迟平滑过渡至 100% 不透明；`showStickyPlayAll` 按 `actions` 项真实屏幕偏移 `offset <= topBarBottomPx` 像素级接管，消除原 `topPadding` 错位、高度差与重播动画闪烁。
- **验证与状态**：`.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（395 tasks，8 类架构红线全绿）；H5 `<script>` 语法校验通过。已覆盖安装至 PLW110 真机（`3B65BF01YNJ00000`）复验：固定封面不动 + 面板圆角上滑遮盖 + 简介展开/收起正常无位移无箭头漂移 + 圆角归零无缝吸顶零抖动，跨吸顶滑动 117 帧 `50th = 14ms`、`90th = 28ms`、`GPU 99th = 5ms`，零崩溃日志。未提交。

### 2026-12-24 准备 v1.3.1 发布

- 从 v1.3.0 起汇总 4 个功能与测试提交，更新无标签构建回退版本，补齐[用户更新说明](releases/v1.3.1.md)和[技术日志](releases/v1.3.1-tech.md)。
- 指定 `XMUSIC_RELEASE_VERSION_NAME=1.3.1` 运行三项门禁全部通过（395 个任务），Debug 包元数据为 1.3.1 / 10301999；复验各平台接口契约测试 60 通过 / 0 失败 / 2 跳过。
- 本次仅准备本地提交和附注标签。推送 v1.3.1 标签会触发 GitHub Actions 签名发布。

### 2026-12-24 修复歌单详情展开/收起简介时封面图片位移

- 根因：转场结束后底层歌单卡片的隐藏共享元素锚点仍常驻（`visible=false` 但 entry 仍启用），共享元素匹配状态未复位，详情封面 `sharedElement` 节点被持久锁定在转场期旧 bounds 上；简介展开/收起触发 hero 高度动画时，`matchParentSize` 按冻结的旧尺寸居中放置导致封面图片向下位移并在动画结束后跳回。
- 修复：[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt) 在 `SharedTransitionLayout` 内跟踪共享转场是否结束，结束后按共享元素 API 约定卸下被详情页匹配的底层卡片 `sharedElementWithCallerManagedVisibility` 修饰符以复位匹配状态；返回时卡片锚点自动恢复，进退场共享封面转场不受影响。
- 验证：PLW110 真机安装诊断版实测，展开/收起简介全过程共 26 帧日志 `hero`/`layer1` 高度随 `animateContentSize` 同步变化，`cover` 始终为 `1080x1080 @ (0,0)` 零位移；返回退场封面仍从 `1080x1080` 平滑飞回卡片 `472x472`，再次进场从 `471x471` 平滑放大归位。`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过。

### 2026-12-24 新增本地发布前各平台接口契约测试

- 新增 `core/source/src/androidUnitTest/.../PlatformApiContractTest.kt`，用生产适配器 + 真实 `KtorNetworkHttpClient` 联网验证 TX/KW/KG/WY/MG 的搜索、热搜、联想、歌单搜索/广场/详情、排行榜、歌词、封面；位于测试源集不会进 APK，默认跳过，`-Dxmusic.apiTest=true` 触发，输出 `core/source/build/reports/api-contract/`。
- 首轮基线暴露并修复的存量接口问题：TX 搜索/歌单搜索改用 `DoSearchForQQMusicMobile` + 随机 QIMEI36/searchid 并在空结果时轮换重试；MG 搜索/歌单搜索迁移到 `search_all.do` 新结构（`songResultData` / `songListResultData`），封面兼容 `albumImgs`；KW 联想补全客户端参数并解析 `WORDITEMS`，KW 歌词补 `Referer`；WY 热搜加 `type=1111`；KG 热搜/歌单搜索改 HTTP 避开证书不匹配。
- 本地门禁：`scripts/build-release.ps1` 发布前强制执行接口测试，失败中止，`-Offline` 直接拒绝。按用户要求不接入 GitHub Actions 发布门禁与定时巡检（境外网络与国内环境不一致，无需频繁执行）。
- 针对真实网络抖动的稳定性补充：TX 热搜 `gethotkey.fcg` 随机 500 增加重试；TX 移动搜索被风控返回空列表时增加旧版 `soso/fcgi-bin/search_cp` 兜底；KW 歌词多节点随机 301 增加重试。
- 接口测试实测 60 通过 / 0 失败 / 2 跳过；`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过。未装机验证。

### 2026-12-24 修复小枸音乐歌单详情全部加载失败

- 根因：`mobilecdnbj.kugou.com` 的 HTTPS 返回 CDN 默认证书（`CN=default.chinanetcenter.com`），OkHttp 证书校验必然失败；备用接口 `m.kugou.com/plist/list/{id}?json=true` 会 301 跳转但共享客户端关闭了自动重定向，导致两条链路均失败。
- 修复：`KgMetadataProvider.getSongListDetail` 主接口改为与榜单一致的 HTTP，并为备用接口补上最多 3 跳的手动重定向跟随；新增两条小枸歌单详情单测。
- 门禁：`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过。未装机验证。

### 2026-12-24 v1.3.0 已正式发布

- 已推送 main 和附注标签 v1.3.0，远端均指向 `7b3700c`。[CI](https://github.com/tqtvjd/xmusic/actions/runs/51560236268) 与[签名发布](https://github.com/tqtvjd/xmusic/actions/runs/51560234791) 均成功。
- 已核对[正式版附件](https://github.com/tqtvjd/xmusic/releases/tag/v1.3.0)。update.json 版本为 1.3.0 / 10300999，下载地址、大小（5,301,919 字节）及 SHA-256 与 GitHub 的 arm64-v8a APK 元数据一致。

### 2026-12-24 准备 v1.3.0 发布

- 从 v1.2.0 起汇总 9 个提交，更新无标签构建回退版本，补齐[用户更新说明](releases/v1.3.0.md)和[技术日志](releases/v1.3.0-tech.md)。
- 指定 `XMUSIC_RELEASE_VERSION_NAME=1.3.0` 运行三项门禁全部通过（395 个任务），Debug 包元数据为 1.3.0 / 10300999。蜂窝网络切换仍待插卡验证。
- 本次仅准备本地提交和附注标签。推送 v1.3.0 标签会触发 GitHub Actions 签名发布。

### 2026-12-24 Phase 3 网络提示、认证跳转、弱网降级与移动网络音质真机验收（PLW110）

- **覆盖安装**：`composeApp-debug.apk` 覆盖安装到 PLW110 的 `com.xmusic.app.debug` 成功（`lastUpdateTime=2026-12-24 17:16:47`，`firstInstallTime=2026-12-17 10:53:26`，设备已安装 APK 哈希与本地构建产物一致，应用数据保留）。全程媒体音量保持 0，播放已暂停。
- **网络提示条（通过）**：关闭 Wi-Fi 与移动数据进入离线后，「发现/我的/设置」页顶部均显示红色提示条「当前无网络连接，已缓存歌曲仍可播放」，不遮挡状态栏和页面标题；离线点击未缓存曲目提示「当前无网络连接，仅可播放已缓存歌曲」；恢复 Wi-Fi 后提示条自动消失并触发断点自动续播/换源。
- **Wi-Fi 需认证与「去认证」跳转（通过，模拟认证态）**：设备无可用真实 Portal AP，采用 `adb reverse` + 本地返回 302 的 HTTP 服务 + 临时全局 `http_proxy` 使系统探测命中 302，网络能力进入 `CAPTIVE_PORTAL`。应用顶部显示琥珀色「当前 Wi-Fi 需要登录认证」与「去认证」胶囊；点击后 `ActivityTaskManager` 日志确认 `com.xmusic.app.debug` 发出 `android.settings.WIFI_SETTINGS` 并由 `com.oplus.wirelesssettings` 拉起系统 Wi-Fi 设置（系统随即弹出浏览器 Wi-Fi 登录页）；返回后应用状态正常。临时代理、`captive_portal_*` 与 `http_proxy` 配置已全部清理。
- **弱网降级（通过，延迟代理模拟）**：使用本地可配置延迟代理令应用内 OkHttp/Ktor 请求 RTT≈3.5s，两次慢请求后进入弱网。全屏播放 SQ 无损曲目时展示「网络较慢，建议降低音质」「降低音质」「关闭提示」提示条；点击「降低音质」后音质徽章由 SQ 变为 128k，`playback_snapshot.preferredQuality` 保持 FLAC（默认偏好未变）；切到下一首后徽章恢复 SQ，临时降级自动清除。
- **移动网络音质策略（部分通过）**：设置页弹窗四档选项与说明正常；选择「标准音质 128k」后摘要变为「使用流量时：标准音质 128k」，`mobileNetworkQuality` 持久化为 `STANDARD_128K`，偏好音质仍为无损 FLAC，Wi-Fi 下仍以 SQ 解析播放（策略不影响 Wi-Fi）。**受阻项**：真机双卡槽均为 `ABSENT`（`gsm.sim.state=ABSENT,ABSENT`），无蜂窝默认网络，无法验证计费蜂窝网下实际请求 128k、蜂窝切 Wi-Fi 恢复偏好及蜂窝切网预取刷新；真实弱网/真实 Portal AP 与弱网降级后手动改选音质恢复亦未单独复验，建议插卡后补验。
- **收尾**：已恢复移动网络音质为「跟随偏好音质」、自动换源播放为「能播优先」（原值 null 默认，现显式 `PLAYABLE_FIRST`），清理全部代理与认证探测临时配置，Wi-Fi 验证恢复 `ONLINE`。未修改业务代码。

### 2026-12-24 Phase 3 网络与弱网体验修复及独立对抗式复审

- 已修复上轮 3 个 P1 和 1 个 P2。系统续播分离快照偏好与实际请求音质，交付及接管时校验策略并回填真实档位。临时降级绑定队列项，重试保留，切歌、恢复快照或手动选档清除。切网直接比较计划与有效音质，弱网延迟补预取。按现有 H5 原型将横幅移至整个普通页面栈上方，避让沉浸歌单及全屏播放器。
- 首轮新增的 4 条播放用例修复前全部失败，修复后通过。全量门禁后独立复审发现并修复两处交叉问题：普通解析途中切网须在交付前按新策略重取，临时 320k 与移动 128k 同时生效时取较低档。临时降级重试和系统续播禁止双向回退升档，拒绝返回错误档位的流。
- 本轮永久新增 8 条播放回归和 2 条横幅可见性测试。复审修复后重新运行 `checkCodeGuardrails`、`testDebugUnitTest :core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过，测试报告合计 649 项，失败、错误和跳过均为 0。隔离索引运行 `.githooks/commit-msg` 与 `git diff --check` 通过。
- 本次原子提交以 `18cd503` 为基线，包含 Phase 3 实现、H5 原型、复审修复及永久回归测试。横幅已核对 H5 与 Compose 层级及状态逻辑，待真机验证显示效果、系统认证跳转和真实蜂窝流量。

### 2026-12-24 Phase 3 网络状态与弱网体验独立对抗式审查（待修复）

以 `18cd503` 为基线，审查工作区已有的 H5、Compose、偏好存储和播放链路。原有架构门禁、单测与调试构建通过。以下三项通过复用 `NetworkAwarePlaybackTest` 假引擎与记录音质的离线解析器独立复现，临时测试已移除。只更新交接，未修改业务代码，未做真机验证。

1. **P1 系统续播绕过移动音质**。计费蜂窝网指定 128k、默认 FLAC，普通播放后清空请求记录，调用 `resolveSystemResume()` 实际请求 FLAC。检查 `SystemResumeDelivery.kt:103` 和 `DefaultAudioPlayerController.kt:1176–1190`，快照比对应保留偏好，解析应使用有效策略，接收时回填实际音质。
2. **P1 同曲重试丢失降级**。弱 Wi-Fi 播放 FLAC，降至 128k 进入 PLAYING 后注入网络 ERROR，请求序列为 FLAC → 128k → FLAC。检查控制器第 530、1556、1581 行，临时档位应绑定队列项，重试沿用，切歌或手动改偏好时清除。
3. **P1 切网未刷新预取**。移动指定 128k，Wi-Fi 初始 128k，网络监听启动后把偏好改为 FLAC，播放两首队列并完成预取，再切计费蜂窝网。仍只有两次 FLAC 请求。控制器第 298–307、366–372 行仅在网络事件更新历史音质，应直接比对计划和当前策略。
4. **P2 二级页横幅被覆盖**。静态检查 `App.kt:540–557、907–915`，网络条仅在主 Tab 列内，设置等全屏兄弟层覆盖它，与原型常规二三级页可见约定不符。建议验证设置页断网和需认证两种状态。

### 2026-12-24 Phase 3 网络状态与弱网体验 H5 原型（含独立对抗式审查闭环，待用户确认后同步 Compose）

- **前置原子提交**：已将 Phase 2「弱网被动识别与并发节流」原子提交至 `main`（`18cd503`）。
- **H5 原型改动**（仅改动 [docs/ui-prototype/index.html](ui-prototype/index.html)，严格遵循 UI 原型先行规范）：
  - **离线 / Wi-Fi 需认证顶部轻量提示条**：在状态栏与主视口间新增文档流折叠条 `#network-banner-wrap`（平滑展开零遮挡，主 Tab 与常规二/三级页可见，沉浸式歌单详情/全屏播放与首启协议页自动避让）；无网态展示柔和错误色「当前无网络连接，已缓存歌曲仍可播放」，需认证态展示暖琥珀提示与「去认证」快捷胶囊（兼容浅色/深色/AMOLED 三套主题）。
  - **全屏播放页弱网无损卡顿轻提示条**：`#fp-weak-quality-hint` 仅在弱网 + 无损（`FLAC` / `24bit`）且无播放错误条时展示（「网络较慢，建议切标准音质」+ 「切换标准」+ 36px 触控热区关闭按钮），点击「切换标准」仅临时降级当前曲目为 `128k` 不改动用户默认偏好，切歌或手动改选偏好音质自动恢复。
  - **设置页「移动网络音质」独立档位**：在「音源与播放」分组「偏好音质」下方新增「移动网络音质」入口与卡片单选弹窗（`跟随偏好音质` / `标准音质 128k（推荐）` / `高品音质 320k` / `无损音质 FLAC`，原生 `<button role="radio">` 支持键盘与焦点环）。
  - **演示控制台**：新增「网络状态与弱网体验（Phase 3）」快捷切换组（正常在线 / 无网络连接 / Wi-Fi 需认证 / 弱网无损卡顿 / 移动网络音质设置）。
- **独立对抗式审查闭环（3 P0 + 4 P1 + 3 P2 全部修复）**：
  - **[P0]** 修正 4 处 `showToast` 为原型实际函数 `showProtoToast`；`openQualityDialog` 改选偏好音质同步清除 `weakDowngradedTrackId` 防徽章锁死；修正无损判断 `'FLAC_24BIT'` 为 `'24bit'`。
  - **[P1]** 补齐 `[data-theme="amoled"]` 需认证横幅深色样式；`renderPlaybackNotice()` 联动刷新 `renderWeakQualityHint` 彻底消除错误条与弱网条异步并发重叠；移除双重 `aria-live`、扩大关闭/操作热区、单选卡改为原生 `<button>`；明确沉浸页不展示全局顶栏网络条约定。
  - **[P2]** 补齐 360px 窄屏样式与精简文案、`playTrack` 切歌重置临时降级状态、偏好音质摘要统一复用 `getQualityDisplayLabel` 覆盖 `24bit`。
- **验证与状态**：Node.js `<script>` 语法校验通过且无残留未定义函数。未提交、尚未同步 Android Compose；待用户确认 H5 原型后即可同步 Compose 与领域模型并跑全量门禁。

### 2026-12-24 Phase 2 弱网被动识别与并发节流（含独立对抗式审查闭环）

- **前置原子提交**：已将 Phase 1「底层网络状态监控与播放/换源/预取容错联动」原子提交至 `main`（`3dea250`）。
- **跨平台被动弱网评估器与状态融合**：
  - 新增 [WeakNetworkEstimator.kt](../core/network/src/commonMain/kotlin/com/xmusic/core/network/WeakNetworkEstimator.kt)（纯 Kotlin + `PlatformLock` 线程安全）：零额外流量、零额外权限，聚合 30s 滑动窗内的 HTTP 慢请求（RTT ≥ 3s）/超时与在线流 Rebuffer/实时码率样本，结合 10s 最短保持期、连续健康信号退出、30s 自然老化衰减（弱网态新样本自动续期）与切网/断网 `reset()` 立即清零。
  - [NetworkMonitor.kt](../core/network/src/commonMain/kotlin/com/xmusic/core/network/NetworkMonitor.kt) 与 [AndroidNetworkMonitor.kt](../core/network/src/androidMain/kotlin/com/xmusic/core/network/AndroidNetworkMonitor.kt)：暴露 `weakNetworkEstimator` 并实时将 `isWeakNetwork` 融合至 `NetworkMonitor.status`（离线强制为 `false`，切网/恢复自动 `reset()`），拆分 `started` 与 `callbackRegistered` 保障异常兜底路径可安全释放。
- **实时信号被动观测接入**：
  - [KtorNetworkHttpClient.kt](../core/network/src/commonMain/kotlin/com/xmusic/core/network/KtorNetworkHttpClient.kt)：新增 `onHttpObserved` 耗时与超时观测回调（显式捕获 `TimeoutCancellationException`、`HttpRequestTimeoutException`、`ConnectTimeoutException`、`SocketTimeoutException` 统一上报 `timedOut = true` 并映射为 `AppError.Timeout`，外层取消与响应超限不误报）。
  - [PlaybackServiceHost.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/PlaybackServiceHost.kt)、[XMusicPlaybackService.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/XMusicPlaybackService.kt) 与 [XMusicApplication.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/XMusicApplication.kt)：挂载 `DefaultBandwidthMeter` 监听有效传输（≥ 32KB）实测带宽样本，配合 `Player.Listener` 识别真实在线流 Rebuffer（排除 `xmusic-cache://` 本地缓存、首次起播与主动 seek/切歌 1.5s 缓冲，严禁读取静态初始带宽估值），缓存许可协议同意标志位避免高频回调重复查盘。
- **弱网并发节流与跨源逐字热升级门控**：
  - [TrackMetadataCache.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/TrackMetadataCache.kt)、[DefaultMusicSourceRepository.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/DefaultMusicSourceRepository.kt) 与 [AppModule.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/di/AppModule.kt)：弱网或离线时跳过跨平台逐字歌词并发热升级（落盘原平台 LRC 并 `markStale = true` 标记过期，网络恢复后下次播放既可秒出原词又能静默完成逐字升级而非锁定 7 天），并同步在 `findLyricFromOtherPlatforms` 拦截多平台并发兜底防雪崩（不写负缓存）；播控层 `PrefetchManager` 自动联动弱网跳过下一首预取并在退出弱网时补预取。
- **独立对抗式审查闭环（2 P0 + 3 P1 + 3 P2 全部修复）**：
  - **[P0]** 禁止 Rebuffer 读取 `DefaultBandwidthMeter.bitrateEstimate` 静态初始估值，改为仅采用 `onBandwidthSample` 15s 内有效实测值否则传 `null`；为 `latestBitrateBps` 增加 15s TTL 并在退出/老化时清空，消除双向残留误判。
  - **[P1]** `AndroidNetworkMonitor` 拆分 `started` / `callbackRegistered` 确保兜底分支 `stop()` 可取消 `mergeJob`；`KtorNetworkHttpClient` 补全 Ktor/Socket 超时异常捕获防漏报弱网；`MetadataFetch.markStale` 消除弱网 LRC 锁死 7 天新鲜缓存。
  - **[P2]** 弱网态新来单次慢请求/低带宽 Rebuffer 自动续期 30s 衰减计时；`findLyricFromOtherPlatforms` 弱网节流防雪崩；`XMusicApplication` 缓存协议同意标志位优化高频带宽回调开销。
- **验证与状态**：新增 [WeakNetworkEstimatorTest.kt](../core/network/src/commonTest/kotlin/com/xmusic/core/network/WeakNetworkEstimatorTest.kt)（7 项）并扩充 [KaraokeLyricUpgradeTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/KaraokeLyricUpgradeTest.kt)（弱网跳过 + 恢复网络 `onStale` 秒出原词并静默逐字升级）；`checkCodeGuardrails`（8 类红线全绿）、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks，零新增警告）。未提交、未安装真机。

### 2026-12-24 Phase 1 底层网络状态监控与播放/换源/预取容错联动（含独立对抗式审查闭环）

- **前置原子提交**：已将工作区原有 Sentry P0 修复（XMUSIC-7 同名异歌手歌词错配、XMUSIC-8 #2 手动换源状态与候选剪枝）及 P1 体验优化（收藏分组多维排序、歌单/收藏搜索框及 H5 原型）原子提交至 `main`（`4f176f7`）。
- **跨平台网络状态模型与 Android 监听**：
  - 新增 [NetworkStatus.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/NetworkStatus.kt)（纯 Kotlin 不可变模型：`NetworkAvailability` 区分 `ONLINE` / `NO_INTERNET` / `CAPTIVE_PORTAL` / `OFFLINE`、`NetworkTransport`、`isMetered` 及为 Phase 2 预留的 `isWeakNetwork`）。
  - 新增 [NetworkMonitor.kt](../core/network/src/commonMain/kotlin/com/xmusic/core/network/NetworkMonitor.kt)、[PlatformLock.kt](../core/network/src/commonMain/kotlin/com/xmusic/core/network/PlatformLock.kt)、[PlatformLock.android.kt](../core/network/src/androidMain/kotlin/com/xmusic/core/network/PlatformLock.android.kt) 与 [AndroidNetworkMonitor.kt](../core/network/src/androidMain/kotlin/com/xmusic/core/network/AndroidNetworkMonitor.kt)：基于 `ConnectivityManager.registerDefaultNetworkCallback`（在 [AndroidManifest.xml](../composeApp/src/androidMain/AndroidManifest.xml) 新增普通权限 `ACCESS_NETWORK_STATE`，零动态权限），内置多网卡 `onLost` 归属校验、800ms 切网防抖与 `PlatformLock` + `generation` 跨线程保护。
  - [AndroidAppModule.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/di/AndroidAppModule.kt)、[AppModule.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/di/AppModule.kt)、[XMusicApplication.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/XMusicApplication.kt) 与 [App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt)：按冷启动许可协议门禁装配（仅在已同意许可协议或点击同意回调时调用 `NetworkMonitor.start()`），并通过 `PlaybackCollaborators.networkStatus` 单向注入播控层。
- **播放、自动换源、预取与联网续播容错联动**：
  - [PlaybackConfig.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/PlaybackConfig.kt)、[PlaybackSessionState.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/PlaybackSessionState.kt)、[TrackResolver.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/TrackResolver.kt) 与 [DefaultAudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt)：
    - **断网快失败与缓存兜底**：离线时优先命中完整本地缓存（`QUALITY_FIRST` 亦支持离线回退至已缓存低档音质）；未命中缓存直接短路返回 `FailureKind.NETWORK_OFFLINE`，零脚本请求、零跨平台搜源、免扣 `PlatformPriorityTracker` 健康分、不触发 `RecoveryPolicy` 连续自动跳曲；
    - **已连接但不可用（`NO_INTERNET` / `CAPTIVE_PORTAL`）软策略**：不硬拦截正常请求（防 VPN / 定制 ROM 误判），真实失败后按网络可用性精准细化错误文案、免扣平台健康分且不再执行无效二次在线重试；
    - **联网恢复自动续播**：断网/认证失败（含 800ms 防抖窗口内提前报错并随后确认断网）后保留原断点，稳定恢复 `ONLINE` 1.5s 防抖后自动续播；受「仅限 5 分钟时间窗、任何用户主动操作即取消、防抖期再次掉线即取消」三重守卫约束；
    - **预取节流与补预取**：离线或弱网时跳过下一首网络预取（单曲循环复用除外），恢复在线/退出弱网或暂停后重新进入播放时自动补预取。
- **独立对抗式审查闭环（2 P0 + 5 P1 + 2 P2 全部修复）**：
  - **[P0]** `NetworkStatusDebouncer` 补齐 `PlatformLock` + `generation` 消除回调线程与主线程协程竞态覆写；`NetworkMonitor.start()` 移出 `AppModule` 工厂、收口至协议同意门禁后启动。
  - **[P1]** 补齐 800ms 防抖窗口内提前网络报错的 3s 宽限升级续播；`failPlayback` 同步写回 `pendingRestorePositionMs` 防止 `play()` 丢断点并统一 `resumePosition != null` 细化文案；`onAvailable`/`start()` 妥善处理 `getNetworkCapabilities == null` 防误报离线；`prefetchDeferredByNetwork` 补齐弱网恢复与离线暂停续播的补预取；`CAPTIVE_PORTAL`/`NO_INTERNET` 超时失败跳过无效二次重试。
  - **[P2]** 精简 `AndroidNetworkMonitor.onLost` 重复分支；`refineFailureWithNetwork` 保护 `UNKNOWN_DURATION` 不被覆盖为认证提示。
- **验证与状态**：新增 [NetworkStatusDebouncerTest.kt](../core/network/src/commonTest/kotlin/com/xmusic/core/network/NetworkStatusDebouncerTest.kt)（4 项）、[AndroidNetworkCapabilitiesMappingTest.kt](../core/network/src/androidUnitTest/kotlin/com/xmusic/core/network/AndroidNetworkCapabilitiesMappingTest.kt)（5 项）与 [NetworkAwarePlaybackTest.kt](../core/player/src/commonTest/kotlin/com/xmusic/core/player/NetworkAwarePlaybackTest.kt)（11 项）；`checkCodeGuardrails`（8 类红线全绿）、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks，零新增警告）。未提交、未安装真机。

### 2026-12-24 收藏多维排序 + 收藏吸顶搜索 + 歌单详情默认展开与上滑收起（Android Compose 同步与对抗式审查闭环）

- **收藏多维排序模型与跨平台排序引擎**：
  - [FavoriteModels.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/FavoriteModels.kt)、[DisplayPreferences.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/DisplayPreferences.kt)、[UserPreferencesStorage.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/storage/UserPreferencesStorage.kt) 与 [AndroidUserPreferencesStorage.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/storage/AndroidUserPreferencesStorage.kt)：新增 `FavoriteSortBy`（手动/歌名/歌手/专辑）与 `FavoriteSortOrder`（升序/降序），向后兼容挂入 `DisplayPreferences`（`normalized()` 兜底 `MANUAL -> ASC`、存储 `Json` 开启 `coerceInputValues = true`、`updateDisplay` 无变更免写盘）。
  - 新增 [FavoriteTrackSort.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/FavoriteTrackSort.kt) 与 [FavoriteTrackSort.android.kt](../feature/mine/src/androidMain/kotlin/com/xmusic/feature/mine/FavoriteTrackSort.android.kt)：基于 `android.icu.text.Collator`（`zh-Hans-CN` + `PRIMARY` + `setNumericCollation(true)`，JVM 单测自动回退自然数 + `java.text.Collator`）预计算 `FavoriteTrackSortIndex`，翻转升降序零 `Collator` 重建；空主/次字段无论升降序始终沉底并稳定保序；超过 200 首自动切 `Dispatchers.Default` 异步构建索引防主线程掉帧。
- **收藏页吸顶搜索与排序交互**：
  - [XMusicIcons.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/icon/XMusicIcons.kt) 新增 `SortLines` 与 `AlbumDisc` 图标；新增 [FavoriteSortComponents.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/FavoriteSortComponents.kt) 与更新 [FavoritesScreen.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/FavoritesScreen.kt)、[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt)：移除顶栏搜索按钮，改为 `LazyColumn` 0px 无缝 `stickyHeader` 吸顶工具栏（38dp 胶囊搜索栏 + 排序胶囊按钮，分隔线与聚焦边框在 Draw 阶段延迟读取零滚动重组）+ 元信息条（「恢复手动」）+ `ModalBottomSheet` 排序抽屉（二次点击翻转升降序并在抽屉内即时反馈）；吸顶态切排序锚定 `stickyHeader` 防乱跳；非手动排序进入「调整曲目顺序」自动切回手动并提示；过滤态「播放匹配」与单曲点击队列一致；预计算 `categoryCountByTrack` O(1) 查表。
- **歌单详情默认展开搜索与上滑自动收起**：
  - [SongListDetailScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListDetailScreen.kt)、[SongListViewModel.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListViewModel.kt)、[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt) 与 [MainActivity.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/MainActivity.kt)：顶栏圆角搜索胶囊默认展开且不抢焦点，上滑 `> 120dp`（无词且未聚焦、非滚动后手动展开）自动平滑收起为右侧放大镜露出歌单标题，滑回 `<= 40dp` 自动恢复；抽离 `DetailSearchPill` 通过 `Modifier.layout` / `drawWithContent` / `graphicsLayer` 延迟读值实现 260ms 动画零帧重组；`DetailPlayAllBar` 支持「播放匹配 (N)」、`匹配 M / N 首`、吸顶底线与窄屏防挤压，单曲点播与播放匹配共享过滤队列；系统返回键仅在搜索活跃态拦截，静默默认展开态一键返回。
- **独立对抗式审查闭环（0 P0 + 8 P1 + 4 P2 全部修复）**：
  - 闭环修复 `searchFocused` 残留致返回键死锁与重试后搜索栏卡死、聚焦上滑失焦后不收起、两页过滤队列不一致、收藏吸顶 4dp 露缝、吸顶切排序追随旧 key 乱跳、抽屉内 Snackbar 被遮挡、动画未延迟读值、48dp 热区与大字号/窄屏防裁切、大列表后台排序、快切歌单重置 `listState` 与加载中 `×` 保护、切分组清搜索词及持久化归一化。
- **验证与状态**：新增 [FavoriteTrackSortTest.kt](../feature/mine/src/commonTest/kotlin/com/xmusic/feature/mine/FavoriteTrackSortTest.kt)（5 项）并扩充 [DomainModelsTest.kt](../core/model/src/commonTest/kotlin/com/xmusic/core/model/DomainModelsTest.kt)；`.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（395 tasks，零新增警告）。未提交、未安装真机。

### 2026-12-24 Sentry 用户反馈第一批 P0 修复（XMUSIC-7 / XMUSIC-8 #2）与第二批 H5 原型（XMUSIC-8 #1 / #3）（双线对抗式审查闭环）

- **第一批 P0 修复（纯代码与单测，已完成独立对抗式审查，0 P0 + 3 P1 + 2 P2 全部修复）**：
  - **同名异歌手歌词错配（XMUSIC-7）**：
    - [TrackSourceMatcher.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/TrackSourceMatcher.kt)：`matchScore` 新增 `allowSingerMismatch: Boolean = false`，双方均有歌手且 `singerScore == 0` 时默认拦截返回 `-1`（歌词匹配/逐字升级严禁零歌手分命中，保留未知歌手兜底）；换源场景仅在剥离 `(Single)`/`- Single`/`(单曲)`/`- EP` 后缀后的非单曲同名专辑完全一致且时长差 `≤ 3s` 时允许跨语种艺名兜底。
    - [DefaultMusicSourceRepository.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/DefaultMusicSourceRepository.kt)：`findLyricFromOtherPlatforms` 启用 `strictDurationFilter = true, allowSingerMismatch = false`，移除 `+10` 逐字平台暴力加分，改为按 `score` 降序 → 逐字平台同分倾斜 → 时长差升序排序。
    - 补充 [TrackSourceMatcherTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/TrackSourceMatcherTest.kt) 与 [DefaultMusicSourceRepositoryTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/DefaultMusicSourceRepositoryTest.kt) 回归单测（含四海foresea vs 连诗雅《水星逆行》、单曲后缀防绕过、同歌手高分优先于逐字低分等）。
  - **手动换源“点击后似乎没换”（XMUSIC-8 #2）**：
    - [Playback.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/Playback.kt)、[PlaybackSessionState.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/PlaybackSessionState.kt)、[DefaultAudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt) 与 [FullPlayerScreen.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/FullPlayerScreen.kt)：新增 `PlaybackState.activeSourcePlatform`，全路径（含换源解析等待期 `preserveSwitchedFlag = previous != null` 防闪烁、失败回滚、预置切项、系统恢复、选回原曲不误标 `isSourceSwitched`）准确同步，顶部胶囊改为展示实际播放平台名。
    - [AppModule.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/di/AppModule.kt) 与 [PlayerViewModel.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerViewModel.kt)：抽取 `extractPlayableScriptPlatforms`（校验 `musicUrl` 能力），手动换源候选按当前脚本实际可播放平台剪枝；修复 `PLAYING && error != null` 回滚时进度心跳秒清错误条的问题；[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt) 补齐 `sourceSwitchRevision` Toast 消费与非播放页错误 Toast 兜底。
    - 补充 [AutoSwitchSourcePlaybackTest.kt](../core/player/src/commonTest/kotlin/com/xmusic/core/player/AutoSwitchSourcePlaybackTest.kt) 与 [PlayerViewModelTest.kt](../feature/player/src/commonTest/kotlin/com/xmusic/feature/player/PlayerViewModelTest.kt) 回归单测。
  - **门禁验证**：`.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过。
- **第二批 P1 体验需求 H5 原型（仅改动 [docs/ui-prototype/index.html](ui-prototype/index.html)，已完成独立对抗式审查，0 P0 + 3 P1 + 1 P2 全部修复，待用户确认后同步 Compose）**：
  - **收藏分组多维度排序（XMUSIC-8 #1）**：新增吸顶工具栏排序胶囊按钮与底部抽屉，支持「手动排序（默认）/ 按歌曲名称 / 按歌手名称 / 按专辑名称」及升/降序切换（`zh-Hans-CN` 拼音/数字排序、空字段升降序稳定沉底、吸顶态跨维度切换局部刷新不跳顶、非手动排序进入调整顺序自动切回手动并提示）。
  - **歌单/收藏内部搜索框体验（XMUSIC-8 #3）**：收藏分组采用 `38px` 圆角胶囊搜索栏 0px 无缝吸顶；歌单详情页恢复原顶栏可向左展开的圆角胶囊搜索按钮，默认展开但不抢焦点，列表上滑超 `120px`（无搜索词且未聚焦）自动平滑收起为右侧放大镜以展示歌单标题，滑回 `<= 40px`（非用户主动关闭）自动恢复默认展开，任意位置点击放大镜均可展开并筛选，吸顶「播放全部 / 播放匹配 (N)」条紧贴 `top: 84px`。无头 Edge 浅色/深色及 320px~390px 窄屏实测 0 报错。
- **当前状态**：未提交、未安装真机；待用户确认 H5 原型后可同步 Compose 并一并验证。

### 2026-12-24 小枸 KRC 原生逐字歌词解析与跨平台逐字歌词优先热升级（含对抗式审查闭环）

- **前置提交**：上一阶段 M1「播放音效与听感增强 + 全屏播放页 5 槽位重构」已原子提交至 `main`（`383347c`）。
- **小枸 KRC 原生逐字 + 译文/音译解析**：
  - 新增跨平台 `expect`/`actual` Zlib 解压（[ZlibDecompressor.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/ZlibDecompressor.kt)、[ZlibDecompressor.android.kt](../core/source/src/androidMain/kotlin/com/xmusic/core/source/ZlibDecompressor.android.kt)，内置 `2 MiB` 防 Zip Bomb 限额与 `finally { inflater.end() }` 释放）；
  - [KaraokeLyricParser.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/KaraokeLyricParser.kt)：新增 `decryptKrcBytes`（`krc1` 魔数校验 + 16 字节固定 XOR + Zlib 解压）与 `parseKrc`（按 `lineStart + wordOffset` 解析逐字时间轴、`trimWords` 恒等裁剪、自动提取 `[language:...]` 内 `type=1` 逐行译文与 `type=0` 逐词音译/罗马音）；
  - [KgResponseParser.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/kg/KgResponseParser.kt) 与 [KgMetadataProvider.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/kg/KgMetadataProvider.kt)：优先请求 `fmt=krc`，失败或无有效逐字行时无缝自动回退 `fmt=lrc`。
- **跨平台逐字歌词优先匹配与静默热升级**：
  - 新增 [KaraokeLyricUpgradeMatcher.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/KaraokeLyricUpgradeMatcher.kt) 并复用 [TrackSourceMatcher.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/TrackSourceMatcher.kt) 繁简归一化：严格校验同曲版本、`≤ 3.5s` 时长差以及正文命中行中位时间轴偏差 `≤ 1.5s`，杜绝前奏不同导致的词画错位；
  - [DefaultMusicSourceRepository.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/DefaultMusicSourceRepository.kt)：原平台已是逐字时零额外请求；原平台仅逐行 LRC 时先通过 `onPreliminary` 0 延迟秒出原词，同时在 `3.2s` 总预算内按 `wy`/`kg` 轮转取最高分候选并发拉词并热升级写入缓存；无歌词跨源兜底亦优先倾斜逐字平台。
- **独立对抗式审查闭环（0 P0 + 2 P1 全部修复）**：
  - **[P1]** 接入 `TrackSourceMatcher.normalize` 繁简归一化，避免简繁体歌词跨源校验误拒；
  - **[P1]** 跨源逐字拉词由串行改为各平台轮转选优 + 并发拉词，防止单一慢平台占满超时预算。
- **验证与状态**：新增 [KaraokeLyricUpgradeTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/KaraokeLyricUpgradeTest.kt)（4 项）与 [KrcDecryptTest.kt](../core/source/src/androidUnitTest/kotlin/com/xmusic/core/source/KrcDecryptTest.kt)（1 项端到端 XOR+Zlib 往返）；`checkCodeGuardrails`（8 类红线全绿）、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks，零新增警告）；已覆盖安装至 PLW110（`3B65BF01YNJ00000`，`versionName=1.2.0`，`lastUpdateTime=2026-12-24 09:25:55`）并启动核对无崩溃。未提交。

### 2026-12-23 M1 播放音效与听感增强 + 全屏播放页 5 槽位重构（H5 确认并同步 Android/Compose）

- **H5 原型确认与动效合并**（[docs/ui-prototype/index.html](ui-prototype/index.html)）：
  - 完成「播放音效」三级全屏页（均衡器 8 预设 + 5 段竖向推子柱 + 响度均衡 3 档 + 切歌渐入渐出 4 档 + 省电播放联动提示条），补齐状态栏避让与默认首屏修正；
  - 合并 `wave-motion.html` 实时双线交织环与氛围背景音波至全屏播放页（与黑胶同心、切歌词态与暂停态自动隐匿）；
  - 全屏播放页顶栏减负（歌词态右上角靠右新增收藏按钮）、歌名行回归「歌名/歌手 + 实心红心收藏（点击弹性回弹 + 原大小虚影向左上唱片方向飘飞约 71dp 渐隐）」、进度条正上方新增 5 槽位辅助栏（圆润无直角音效滑竿 `ON`/`OFF`、原装星芒动效向上弹出浮层、去箭头紧贴细边框音质徽章、睡眠定时、更多 `⋮`）及 4 列圆角方砖网格底部弹窗（加入歌单 / 播放倍速 / 桌面歌词 / 蓝牙歌词）。
- **领域模型与持久化**（[PlaybackPreferences.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/PlaybackPreferences.kt)、[UserPreferencesStorage.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/storage/UserPreferencesStorage.kt)）：
  - 新增 `EqualizerPreset`、`LoudnessLevel`、`AudioEffectPreferences`，向后兼容挂入 `PlaybackPreferences.audioEffects`（自动纳入持久化与 WebDAV/本地备份）；新增 [AudioEffectPreferencesTest.kt](../core/model/src/commonTest/kotlin/com/xmusic/core/model/AudioEffectPreferencesTest.kt)。
- **Android 音频引擎**（[AndroidAudioEffectsController.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/AndroidAudioEffectsController.kt)、[AudioCrossfadeController.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/AudioCrossfadeController.kt)、[XMusicPlaybackService.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/XMusicPlaybackService.kt)）：
  - 按需挂载系统 `Equalizer`（对数频率轴插值适配任意硬件频段）与 `LoudnessEnhancer`，关闭即释放原生资源；开启均衡器或响度均衡时自动暂停 `AudioOffload` 保证软件音效管线生效，关闭后自动恢复；
  - 实现单播放器音量包络切歌渐入渐出（按当前倍速换算曲尾触发点、暂停/拖动/关闭无条件恢复 `volume = 1f` 杜绝静音卡死）；新增 [AudioEffectsCurveTest.kt](../core/player/src/androidUnitTest/kotlin/com/xmusic/core/player/AudioEffectsCurveTest.kt)。
- **Compose 界面同步与对抗式审查闭环**：
  - 新增 [AudioEffectsScreen.kt](../feature/settings/src/commonMain/kotlin/com/xmusic/feature/settings/AudioEffectsScreen.kt)、更新 [SettingsScreen.kt](../feature/settings/src/commonMain/kotlin/com/xmusic/feature/settings/SettingsScreen.kt)、[FullPlayerScreen.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/FullPlayerScreen.kt)、[PlayerVinylSection.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerVinylSection.kt)、[AnchoredPopover.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/AnchoredPopover.kt)（新增 `preferAbove` 向上锚定与底边尖角）、[CoverEffectsButton.android.kt](../feature/player/src/androidMain/kotlin/com/xmusic/feature/player/CoverEffectsButton.android.kt)、[XMusicIcons.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/icon/XMusicIcons.kt)、[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt) 与 [MainActivity.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/MainActivity.kt)；
  - 对抗式审查闭环修复：倍速播放下曲尾淡出墙钟换算与 `onPlaybackParametersChanged` 重调度、EQ 滑块本地拖动状态 + 0.5 dB 离散去重防抖避免高频 JSON 写盘、`STATE_READY` 音频通路补挂守卫。
- **验证与状态**：`checkCodeGuardrails`（8 类红线全绿）、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks，零新增警告）；已覆盖安装至 PLW110（`3B65BF01YNJ00000`，`versionName=1.2.0`，`lastUpdateTime=2026-12-23 23:51:10`）。未提交。

### 2026-12-23 设置页新增「后台播放保护」三级页（H5 原型 + Android Compose 同步 + 对抗式审查闭环）

- **H5 原型**（[docs/ui-prototype/index.html](ui-prototype/index.html)）：
  - 在设置页「音源与播放」分组末尾新增「后台播放保护」入口（盾牌对勾双层图标、动态摘要与 `已保护` / `待配置` 状态标签），控制台同步补充快捷跳转按钮。
  - 新增三级侧滑页 `#overlay-bg-protection`，包含顶部状态摘要卡、系统权限与白名单（忽略电池优化、媒体播放通知、允许后台自启动）及防误杀小贴士卡（最近任务加锁、耗电无限制提示 + 「打开应用信息」快捷按钮）。
- **Android Compose 与平台接入**：
  - [XMusicIcons.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/icon/XMusicIcons.kt)：新增 `BackgroundProtection` 图标；[AndroidManifest.xml](../composeApp/src/androidMain/AndroidManifest.xml)：新增 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 权限声明。
  - 新增 [BackgroundProtectionScreen.kt](../feature/settings/src/commonMain/kotlin/com/xmusic/feature/settings/BackgroundProtectionScreen.kt)（纯跨平台 `BackgroundProtectionStatus` 模型与三级页 UI）与单测 [BackgroundProtectionStatusTest.kt](../feature/settings/src/commonTest/kotlin/com/xmusic/feature/settings/BackgroundProtectionStatusTest.kt)（4 项）。
  - 新增 [BackgroundProtectionSettings.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/BackgroundProtectionSettings.kt)：封装 `PowerManager.isIgnoringBatteryOptimizations` + `NotificationManager.areNotificationsEnabled()` 与媒体通知渠道检测、电池优化直达与回退、通知/渠道设置页直达、应用信息页跳转。
  - [SettingsScreen.kt](../feature/settings/src/commonMain/kotlin/com/xmusic/feature/settings/SettingsScreen.kt)、[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt) 与 [MainActivity.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/MainActivity.kt)：接入入口行、三级侧滑转场、`BackHandler` 与实时状态刷新。
- **独立对抗式审查闭环（0 P0 + 5 P1 + 4 P2 全部修复）**：
  - **[P1]** 补齐媒体通知渠道（`default_channel_id` / `xmusic.playback.resumption`）关闭检测并支持直达 `ACTION_CHANNEL_NOTIFICATION_SETTINGS`；电池优化改用 `ActivityResultLauncher` 启动并在 `onWindowFocusChanged(true)` 补刷状态，Android 13+ 通知权限未永久拒绝时优先走运行时弹窗；`showSettings` / `showBackgroundProtection` 等页面栈状态改用 `rememberSaveable` 且 `onCreate` 首帧预读状态消除闪烁；`POST_NOTIFICATIONS` 首启自动弹窗补齐许可协议同意门禁；拆分 `onOpenBackgroundAutoStart` 与挂件 `onOpenAutoStart`，避免后台播放保护页静默开启挂件开机广播自愈。
  - **[P2]** 补齐大字体/窄屏防挤压布局约束（`weight(1f)`、`maxLines = 1`）、对齐 H5 与 Compose 的图标尺寸/按钮高度/副标题字号、`openSourceManagerForImport()` 清理三级页开关、为「已开启」按钮补充无障碍语义。
- **验证与状态**：`checkCodeGuardrails`（8 类红线）、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks，零新增警告）。未提交、未安装真机。

### 2026-12-23 歌单详情页底层主 Tab 常驻保活与掉帧优化（PLW110 真机实测通过）

- **改动内容**（[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt)）：
  - 将原互斥 `AnimatedContent(targetState = detailState.songList != null)` 拆分为**底层主 Tab 树常驻保活 + 上层 `AnimatedVisibility` 歌单详情页叠加层**，消除进出歌单详情页时整棵主 Tab 树（`SongListScreen` 网格、`SearchScreen`、底部导航栏）被销毁并从零重建导致的长帧掉帧。
  - 发现页歌单卡片改用 `Modifier.sharedElementWithCallerManagedVisibility`，仅将**当前点击匹配的 1 张封面**设为 `visible = !isMatchedDetailCover`（其余卡片保持常驻可见、零状态切换与 Lookahead 开销），并在 `searchMounted || hasMainSubOverlay` 时跳过共享锚点；详情页叠加层退场动画与 `230ms` 共享封面飞行同频，底层在详情页覆盖时补充 `clearAndSetSemantics` 隔离无障碍树。
- **独立对抗式审查闭环（0 P0 + 2 P1 + 1 P2 全部修复）**：
  - **[P1]** 底层 `SearchScreen` 保活后直接点歌单进入详情页可能残留输入焦点与软键盘：新增 `LaunchedEffect(detailState.songList != null)` 在进入详情页时主动 `focusManager.clearFocus(force = true)` 与 `keyboardController?.hide()`。
  - **[P1]** 详情页 230ms 退场淡出期间半透明曲目/按钮仍可被误点：在 `!isDetailActive` 时叠加全屏指针拦截层，与 `SearchScreen` 收起保护对齐。
  - **[P2]** `cachedDetailState` 由 `LaunchedEffect` 异步更新改为 `SideEffect` 同步快照，消除快进快退 1 帧旧歌单残留窗口。
- **门禁与 PLW110 真机验证**：
  - `checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks，零新增警告）。
  - 覆盖安装 `com.xmusic.app.debug`（`versionName=1.2.0`，`lastUpdateTime=2026-12-23 19:43:19`）至 PLW110（`3B65BF01YNJ00000`），同口径执行连续 3 次进出歌单详情页 `dumpsys gfxinfo` 实测（Debug 无 R8 包）：
    - **改造前基线**：`Total frames = 199`，`50th = 14ms`，`90th = 89ms`，`95th = 150ms`，`99th = 250ms`
    - **改造后实测**：`Total frames = 226`，`50th = 13ms`，`90th = 65ms`（**-27%**），`95th = 77ms`（**-49%**），`99th = 105ms`（**-58%**），GPU `50th/99th = 5ms/6ms`
  - 截屏核对详情页沉浸式状态栏、封面拱形转场、返回发现页卡片完好无闪烁及底栏/迷你条衔接均正常，logcat 零崩溃 / 零 `AndroidRuntime` 异常。未提交。

### 2026-12-23 清理未使用资源与死代码、修复 MediaButtonReceiver 与小汽入口收口（方案 A）

- **Manifest 修复**：将 [composeApp/src/androidMain/AndroidManifest.xml](../composeApp/src/androidMain/AndroidManifest.xml) 中不存在的 `androidx.media3.session.MediaButtonReceiver` 修正为 `androidx.media.session.MediaButtonReceiver`，消除 Release Lint `MissingClass` 错误并与 `XMusicPlaybackService` 前台恢复逻辑对齐。
- **未使用资源与纯死代码清理**：
  - 删除 [values/playback_widget.xml](../composeApp/src/androidMain/res/values/playback_widget.xml) 与 [values-night/playback_widget.xml](../composeApp/src/androidMain/res/values-night/playback_widget.xml) 中无引用的 `playback_widget_primary_container`。
  - 删除无调用的 `feature/discover/.../DiscoverComponents.kt`（`tabShimmerSweep`）与 [XMusicStateViews.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/XMusicStateViews.kt) 中的 `rememberSkeletonAlpha()`。
- **测试辅助代码迁移至 `commonTest`**：
  - 将 `InMemoryScriptStorage` 从 [ScriptStorage.kt](../feature/source/src/commonMain/kotlin/com/xmusic/feature/source/ScriptStorage.kt) 移至 [InMemoryScriptStorage.kt](../feature/source/src/commonTest/kotlin/com/xmusic/feature/source/InMemoryScriptStorage.kt)。
  - 将 `awaitPlaybackStart` 从 [PlaybackRecovery.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/PlaybackRecovery.kt) 移至 [PlaybackRecoveryTestHelpers.kt](../core/player/src/commonTest/kotlin/com/xmusic/core/player/PlaybackRecoveryTestHelpers.kt)。
  - 保留 `NoOpUserFeedbackReporter` 作为 `core:model` 跨平台契约标准空对象。
- **小汽音乐（QS）方案 A 清理**：
  - 删除未注册的 `core/source/.../qs/QsMetadataProvider.kt`、`QsResponseParser.kt` 及 [MultiPlatformParserTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/MultiPlatformParserTest.kt) 对应单测。
  - 从 [ImportPlaylistDialog.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/ImportPlaylistDialog.kt)、[ExternalPlaylistLinkParser.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/ExternalPlaylistLinkParser.kt) 与 [docs/ui-prototype/index.html](ui-prototype/index.html) 移除小汽歌单导入入口，保留 `MusicPlatform.QS` 枚举以兼容历史备份反序列化。
- **打包裁剪**：在 [composeApp/build.gradle.kts](../composeApp/build.gradle.kts) `packaging.resources.excludes` 安全排除 `DebugProbesKt.bin`、`kotlin-tooling-metadata.json`、`/META-INF/*.version`、`/META-INF/proguard/**`（保留 `publicsuffixes.gz` 与全部开源许可/NOTICE 文件）。
- **验证与状态**：`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug`、`:composeApp:lintVitalRelease` 全部通过（870 tasks）。未提交、未安装真机。

### 2026-12-23 准备 v1.2.0 发版、补齐白话发版说明与技术日志规范

- **合并右上唱臂改版**：将工作区已验证的全屏播放页右上唱臂 Compose 同步改动提交至 `main`（`fd488e0`），纳入 `v1.2.0`。
- **发版说明规范落地**：在 [.agents/rules/01-workflow-and-git.md](../.agents/rules/01-workflow-and-git.md) 新增第 4 节「发版说明与技术日志规范」——面向用户的 `docs/releases/vX.Y.Z.md` 统一使用简短白话、不写技术术语，并同步维护对应的 `docs/releases/vX.Y.Z-tech.md` 技术变更日志。
- **v1.2.0 发版准备**：
  - 更新 [composeApp/build.gradle.kts](../composeApp/build.gradle.kts) 无标签回退版本号为 `1.2.0`（`versionCode = 10200999`）；
  - 新增面向用户的简短白话更新说明 [docs/releases/v1.2.0.md](releases/v1.2.0.md) 与配套技术变更日志 [docs/releases/v1.2.0-tech.md](releases/v1.2.0-tech.md)。
- **验证与状态**：指定 `XMUSIC_RELEASE_VERSION_NAME=1.2.0` 运行 `checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks），核对 Debug `output-metadata.json` 为 `1.2.0` / `10200999`。已创建本地 `main` 提交与附注标签 `v1.2.0`，待用户确认后推送分支与标签触发 GitHub Actions 签名打包发布。

### 2026-12-23 升级弹窗更新日志悬挂缩进排版优化（H5 原型与 Android Compose 已同步）

- **H5 原型**（[docs/ui-prototype/index.html](ui-prototype/index.html)）：
  - `.update-notes` 改为无默认 marker 的纵向 Flex 列表（`gap: 10px`，`max-height: 236px` 独立可滚动，`font-size: 14px`、`line-height: 1.6`），左侧 `5px` 主题色圆点与首行文字垂直居中且左边缘对齐弹窗标题与验签图标，右侧正文整体悬挂缩进左对齐。
  - 将演示版本更新为 `v1.1.5`（当前 `v1.1.4`、`4.9 MB`），填入 5 条多行真实风格更新日志。
- **Android Compose 同步**：
  - 新增 [UpdateChangelogParser.kt](../feature/settings/src/commonMain/kotlin/com/xmusic/feature/settings/UpdateChangelogParser.kt)：`parseUpdateChangelogLines` 剥离常见 `•` / `·` / `- ` / `* ` / `– ` / `— ` 列表前缀，过滤空行与纯符号行，保留普通段落与 `-10dB` 等非列表行，空文本回退「暂无更新说明」。
  - 更新 [UpdateDialog.kt](../feature/settings/src/androidMain/kotlin/com/xmusic/feature/settings/UpdateDialog.kt)：新增 `UpdateChangelogContent`，以 `remember(changelog)` 解析条目，使用 `14.sp / 22.4.sp`、`10.dp` 条目间距、`max = 236.dp` 独立纵向滚动、`Row` + `5.dp` 主题色圆点（随 `LocalDensity.current.fontScale` 自动对齐首行垂直中心）+ `9.dp` 间距 + `Modifier.weight(1f)` 严格对齐 H5 悬挂缩进效果。
- **验证**：新增 [UpdateChangelogParserTest.kt](../feature/settings/src/commonTest/kotlin/com/xmusic/feature/settings/UpdateChangelogParserTest.kt) 2 项单测；`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks，零新增警告）。已提交、未安装真机。

### 2026-12-23 自动换源与多源竞速流水线重构（含流水线文档化与独立对抗式审查闭环修复）

- **流水线架构文档化**：新增 [docs/AUTO_SWITCH_SOURCE_PIPELINE.md](AUTO_SWITCH_SOURCE_PIPELINE.md)，完整记录 5 阶段换源流水线 Mermaid 图、关键参数表及线上排障日志速查清单。
- **核心改造落地**：
  - **召回与零成本预筛**（[TrackSourceMatcher.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/TrackSourceMatcher.kt)、[DefaultMusicSourceRepository.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/DefaultMusicSourceRepository.kt)、[MusicSourceRepository.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/MusicSourceRepository.kt)）：新增 `buildSearchKeywords` 迭代清洗非版本装饰括号/装饰破折号副标题（保留伴奏/Live/DJ 版本词与连字符歌名）并提取主歌手、0 结果纯歌名补搜、繁简归一化与歌手括号英文别名提取、标称时长预筛（仅 `target.durationMs > 32s` 启用且歌词兜底可放宽），单平台保留上限放宽至 `6` 首、默认 `limitPerPlatform = 12`。
  - **脚本平台预剪枝 + Search-Ahead 预搜 + 总配额轮转调度**（[PlaybackPlugins.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/PlaybackPlugins.kt)、[AppModule.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/di/AppModule.kt)、[TrackResolver.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/TrackResolver.kt)）：仅搜当前脚本 `sources` 声明支持的平台（含原平台同曲异 ID）；健康原平台延迟 `800ms` 仅预搜纯元数据（不调脚本），满 `2.5s` 宽限或原平台失败/试听/L2 立即开闸 `0ms` 并发解析；取消按 `platform` 一刀切改为 `(platform, id)` 去重，按 `(平台内顺位 rank 升序 → 平台健康分降序 → 同分原平台第 2 版优先 → 到达顺序)` 轮转出队（并发 3 路、总尝试上限 8 首，单平台独占 5 条候选自动吃满配额）。
  - **高音质可达与音质交集**（[ScriptPlayUrlResolver.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/ScriptPlayUrlResolver.kt)、[TrackResolver.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/TrackResolver.kt)）：`buildQualityCandidates` 增加 `track.availableQualities` 交集与多档 `3.5s` 单档子超时；有损音质（128k/320k）命中 30 秒试听或失效时，在总时间预算内优先向上跳试 `flac` / `flac24bit`。
  - **两段式轻量验链与时长探测**（[AudioDurationProber.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/AudioDurationProber.kt)、[AndroidAudioDurationProber.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/AndroidAudioDurationProber.kt)）：新增 `StreamProbeResult` 与 `probeStream`；第 1 段在独立 4 线程可取消池执行 HTTP `Range: bytes=0-0` 预检（2s 超时、支持 3 跳 `http -> https` 重定向），秒杀 401/403/404/410/5xx、HTML 错误页及低于保守下界的试听短片；第 2 段 `MediaMetadataRetriever` 线程池扩至 4 线程并取消在线 `repeat(2)`。
- **独立对抗式审查闭环（0 P0 + 8 P1 + 3 P2 全部修复）**：
  - **[P1]** 修正 `race()` 批处理排序让 L1 确定可播源（`100_000+`）永不被 `UnverifiedDeadline` 抢占；收紧 `stripDecorativeSuffix` 防止误伤 `Anti-Hero` / `Love - Part 2` / 书名号与保留版本词；预检改为 `suspendCancellableCoroutine` + `disconnect()` 可取消与手动跨协议 302 跟随，且非 `audio/flac` 统一采用 `500KB` 安全下界防误杀脚本虚标 FLAC 的 128k 完整版；`online()` 引入 `TimeSource.Monotonic` 总预算并去重已试音质；`QUALITY_FIRST` 第一阶段不误扣平台分且 `!allowFallback` 按脚本声明音质快筛；精准记账 `commitRoundScore` 不对 L2 放行平台或仍有未试候选的平台扣分；对齐搜源超时（`6.5s`）防掐断补搜。
  - **[P2]** 标称时长硬筛豁免 `target <= 32s` 与异版本且歌词兜底关闭硬筛；改用 `try/finally` 单次 `trySend` 消除 `pending` 双减竞态并清理 `primaryRunning` 死变量；修正繁简表 `'鈞' to '钧'` 与去重并同步文档。
- **单测与门禁验证**：新增/扩充 [TrackSourceMatcherTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/TrackSourceMatcherTest.kt)、[AutoSwitchSourcePlaybackTest.kt](../core/player/src/commonTest/kotlin/com/xmusic/core/player/AutoSwitchSourcePlaybackTest.kt)、[AudioDurationProberPreflightTest.kt](../core/player/src/androidUnitTest/kotlin/com/xmusic/core/player/AudioDurationProberPreflightTest.kt) 并同步 [PlaybackContractTest.kt](../core/player/src/commonTest/kotlin/com/xmusic/core/player/PlaybackContractTest.kt)；`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks，零新增警告）。未提交、未安装真机。

### 2026-12-23 歌词生态进阶：逐字卡拉 OK（YRC/QRC/增强LRC）、罗马音与蓝牙车载 AVRCP 歌词推送（含对抗式审查闭环）

- **前置提交**：上一阶段「桌面悬浮歌词与独立歌词核心下沉」已提交至 `main`（`aff6622`）。
- **逐字卡拉 OK 与罗马音解析**：
  - 新增 [KaraokeLyricParser.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/KaraokeLyricParser.kt)（支持小云 YRC、小企 QRC 明文格式、按相邻时间标签区间切分保留歌词圆括号、首尾空白同步裁剪 `trimWords` 保障 `words == text` 恒等、辅助轨道按解析非空回退合并译文与罗马音）。
  - [LrcParser.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/LrcParser.kt) 补齐 `rawRomajiLrc` 合并与增强 LRC `<mm:ss.xx>` 逐字标签提取；[WyMetadataProvider.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/wy/WyMetadataProvider.kt) 与 [WyResponseParser.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/wy/WyResponseParser.kt) 升级请求参数 `yv=1&rv=1`，优先解析 `yrc`/`ytlrc`/`yromalrc` 并无缝回退标准 LRC。
- **全屏卡拉 OK 逐字染色与罗马音展示**：
  - [AudioPlayerEngine.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/AudioPlayerEngine.kt) 与 [Media3AudioPlayerEngine.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/Media3AudioPlayerEngine.kt) 新增跨平台 `currentEstimatedPositionMs()` 与 `ProgressDemandSource.BLUETOOTH_AVRCP`。
  - [PlayerLyricsSection.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerLyricsSection.kt) 新增 `KaraokeFullLyricText`（`drawWithContent` 逐视觉行精确 `clipRect` 染色，60fps 零重组，接入 `LocalPlaybackWaveVisible` 前后台停帧门控与暂停态 `positionMs` 实时同步）及罗马音渲染；[PlayerLyricPopups.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerLyricPopups.kt) 与 [docs/ui-prototype/index.html](ui-prototype/index.html) 同步新增「显示音译 / 罗马音」开关并补齐弹窗纵向滚动；[DesktopLyricManager.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/overlay/DesktopLyricManager.kt) 同步支持罗马音副行回退与即时刷新。
- **蓝牙车载 AVRCP 歌词推送**：
  - [AudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/AudioPlayerController.kt) 与 [DefaultAudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt) 新增 `overrideSessionDisplayMetadata(trackKey, title, artist)` 统一代理媒体会话临时标题覆写（自动适配换源 `activeResource` ID 且与封面异步补全零冲突）。
  - 新增 [BluetoothLyricBroadcaster.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/bluetooth/BluetoothLyricBroadcaster.kt)（基于 `AudioManager.registerAudioDeviceCallback` 零权限检测蓝牙 A2DP/BLE 音频输出，严格校验 `lyric.trackKey` 防切歌串台，弱网 `BUFFERING` 保稳防闪烁，断开/暂停/关开关自动还原原歌名）；[XMusicIcons.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/icon/XMusicIcons.kt)、[SettingsScreen.kt](../feature/settings/src/commonMain/kotlin/com/xmusic/feature/settings/SettingsScreen.kt)、[docs/ui-prototype/index.html](ui-prototype/index.html) 同步新增「蓝牙车载歌词」设置项；[XMusicApplication.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/XMusicApplication.kt) 合规惰性装配。
- **独立对抗式审查闭环（3 P0 + 5 P1 + 4 P2 共 12 项全部修复）**：全屏折行末字倒退闪烁、蓝牙切歌跨曲目歌词串台、换源歌曲 AVRCP 静默失效、封面补全互踩、YRC/QRC 括号吞字、首尾空白索引偏移、暂停态跳转不刷新、桌面歌词罗马音开关即时刷新、空壳 `ytlrc` 遮蔽 `tlyric`、弱网缓冲闪烁、弹窗大字号裁切与前后台帧循环门控全部修复。
- **验证**：新增 [KaraokeLyricParserTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/KaraokeLyricParserTest.kt) 5 项单测；`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks）。未提交、未安装真机。

### 2026-12-23 桌面悬浮歌词全链路落地（阶段 1~3）与独立对抗式审查闭环修复

- **阶段 1 · 核心层解耦与卡拉 OK 逐字预留**：
  - [Lyric.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/Lyric.kt)：新增 `LyricWord`，为 `LyricLine` 末尾追加可选默认字段 `endTimeMs`、`romaji`、`words` 及 `hasWordTimings` / `LyricData.isWordByWord`，100% 兼容历史缓存 JSON 与位置参数调用。
  - [Playback.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/Playback.kt) 与 [DisplayPreferences.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/DisplayPreferences.kt)：新增跨平台时钟锚点 `PlaybackClockAnchor`（供本地 60fps 渲染帧插值）与桌面歌词配置 `DesktopLyricPreferences`（挂入 `DisplayPreferences` 自动持久化与 WebDAV 兼容）。
  - 下沉独立歌词核心至 `core:player`：[LyricProvider.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/LyricProvider.kt)、[LyricController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/LyricController.kt)、[LyricOffset.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/LyricOffset.kt)、[LyricOffsetStorage.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/LyricOffsetStorage.kt)，删除 `feature:player` 重复副本；`LyricTimeline.resolveLineProgress` 统一支持普通 LRC 与逐字卡拉 OK 字符级进度推导；`LyricController` 升格为 Koin 全局单例并在 [AppModule.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/di/AppModule.kt) 绑定 `AudioPlayerController`，以无锁 `MutableStateFlow<Set<LyricDemandSource>>` 支持多消费者按需门控。
  - [AudioPlayerEngine.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/AudioPlayerEngine.kt) 与 [Media3AudioPlayerEngine.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/Media3AudioPlayerEngine.kt)：升级为多消费者 `ProgressDemandSource`（主线程幂等启停轮询），并维护 `@Volatile clockAnchor`（切歌与断线时同步重置）。
- **阶段 2 & 3 · H5 原型确认 + Android 原生悬浮窗与 Compose 入口同步**：
  - [docs/ui-prototype/index.html](ui-prototype/index.html)：完成桌面歌词入口与四态悬浮窗原型（顶部锚定、向下平滑抽屉展开、单指上下拖拽定位、重置位置）。
  - Android 原生悬浮窗（`composeApp/src/androidMain/kotlin/com/xmusic/app/overlay/`）：[KaraokeLyricLineView.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/overlay/KaraokeLyricLineView.kt)（双层描边 + 代理对安全逐字 `clipRect` 染色 + 长句横向跟随）、[DesktopLyricOverlayView.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/overlay/DesktopLyricOverlayView.kt)（顶部锚定零跳动 + 顶栏固定占位淡入淡出 + `ValueAnimator` 向下抽屉展开 + 单指拖拽 + 4 秒自动收起）、[DesktopLyricManager.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/overlay/DesktopLyricManager.kt)（前后台智能避让、熄屏停帧、锁定穿透 + 静默通知栏解锁）、[DesktopLyricActionReceiver.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/overlay/DesktopLyricActionReceiver.kt)。
  - Compose 入口与权限引导：[PlayerLyricPopups.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerLyricPopups.kt)（「歌词显示」浮层快捷开关）、[SettingsScreen.kt](../feature/settings/src/commonMain/kotlin/com/xmusic/feature/settings/SettingsScreen.kt)（「桌面歌词」设置项与 `DesktopLyricDialog`）、[MainActivity.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/MainActivity.kt)（`ActivityResultContracts` 跨配置变更持久化悬浮窗权限申请）与 [XMusicApplication.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/XMusicApplication.kt)（许可协议门禁惰性装配）。
- **独立对抗式审查闭环（2 P0 + 9 P1 + 4 P2 共 15 项全部修复）**：
  - **[P0]** `DesktopLyricManager` 订阅增加 `distinctUntilChanged` + `isUserDragging` 锁与 `lockNotificationShown` 去重，彻底解决播放中拖动每 500ms 回弹及高频刷通知；`XMusicApplication` 补齐许可协议同意前绝不提前实例化 `DesktopLyricManager`/Media3 的合规门禁。
  - **[P1]** 修复 `onServiceDestroyed` 后因断线 `IDLE` 导致悬浮窗复活、首次静默态顶角按钮吞触摸、暂停态首帧按钮显示为暂停图标、底部展开/横竖屏旋转掉出屏幕（移除 `FLAG_LAYOUT_NO_LIMITS` + `onSizeChanged`/`onConfigurationChanged` 自动钳制）、Android 13+ 通知关闭时锁定提示误导、`pendingEnableDesktopLyric` 跨配置变更丢失、Emoji 代理对测宽劈裂、`LyricController`/`Media3AudioPlayerEngine` 多线程竞态与切歌/断线未重置 `clockAnchor`。
  - **[P2]** 修复同文本切换逐字未解除省略截断、动画取消漏掉 `ViewPropertyAnimator` 与 `cancelled` 守卫、分屏抽屉宽度测量失真、颜色圆点/按钮 44~48dp 触控热区与 TalkBack 无障碍语义、移除冗余进度调用。
- **验证**：新增 [LyricControllerAndKaraokeTest.kt](../core/player/src/commonTest/kotlin/com/xmusic/core/player/LyricControllerAndKaraokeTest.kt) 5 项单测；`checkCodeGuardrails`（8 类红线）、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks，零新增警告）。未提交、未安装真机。

### 2026-12-23 歌单详情页顶栏自上而下与文案区自下而上轻盈进场已同步 Compose（含对抗式审查修复）

- **同步改动**（[docs/ui-prototype/index.html](ui-prototype/index.html)、[SongListDetailScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListDetailScreen.kt)）：
  - **顶栏封面归位后自上而下轻盈淡入**：`DetailImmersiveTopBar` 拆分为外层静态背景（`drawBehind` 延迟读 `barBgState` + `statusBarsPadding()`）与内层动效 `Row`（`graphicsLayer` 驱动 `alpha 0 -> 1`、`translationY -24.dp -> 0`），延迟 `220ms`（待封面归位）后以 `300ms` 强调缓动落位。
  - **搜索按钮与收藏按钮同频出现**：移除搜索按钮原有的独立缩放淡入动画，与返回/收藏按钮随顶栏同步呈现；加载中（`canOpenSearch == false`）仅轻降至 `0.55f` 透明度表达待就绪，曲目加载完成后无缝恢复 `1f` 并保留 50% 圆角左展搜索栏。
  - **头部文案两梯队由下往上轻盈淡入**：第一梯队（播放量/平台胶囊 + 标题）`delay 160ms`、`+10.dp -> 0`、`300ms`；第二梯队（作者 + 简介及展开按钮）`delay 200ms`、`+12.dp -> 0`、`320ms`，与 `delay 180ms` 的底部暗幕时序衔接，避免浅色封面白字先出无暗幕衬底。
- **对抗式审查闭环（2 P1 + 5 P2 + 2 P3 全部修复）**：
  - **[P1]** 顶栏静态背景与位移内容分离，消除极速上滑时实底随 `-24.dp` 上移露缝；搜索胶囊外层宽度改为 `pillWidth.coerceAtLeast(48.dp)` 且仅在 `fullyCollapsed` 时挂载圆形点击态，修复 `260ms` 收起动画被外层 `48.dp` 瞬间裁断。
  - **[P2]** 补齐加载中搜索图标 `0.55f` 待就绪态；收紧暗幕与两梯队文案的时序衔接；`barBgState`、`navTitleAlphaState`、`iconBadgeColorState`、`pillBgState`、`DetailPlayAllBar` 的 `barAlphaState` 全部改为持有 `State` 并在 `drawBehind` / `graphicsLayer` 延迟读取，消除滚动跨阈值逐帧重组；清理无调用方死参数 `titleModifier`/`badgeModifier`；搜索框清空/关闭按钮宽扩至 `44.dp`。
  - **[P3]** 合并胶囊行 `graphicsLayer`、提取文件级 `DETAIL_HERO_SCRIM_BRUSH`、缓存 `remember(density)` 像素换算。
- **真机实测与 Overlay 遮挡根治**（[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt)、[SongListDetailScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListDetailScreen.kt)）：
  - 真机慢放抓帧定位到“封面盖住一切 -> 转场结束啪一下全闪现”的根因：`sharedElement` 飞行期间位于 `SharedTransitionLayout` 最顶层 Overlay，且原 `spring(0.88f, 520f)` 阻尼拖尾达 ~400ms，遮挡了下方所有暗幕、两梯队文案、底部圆角帽与顶栏进场动画。
  - 修复：封面 `boundsTransform` 改为与 H5 一致的强调缓动 `tween(250ms/230ms, CubicBezierEasing(0.2f, 0f, 0f, 1f))`；通过自定义 `HeroBottomArchShape(20.dp)` 对深色底板、共享封面与渐变暗幕直接做**底部透明内凹圆角裁切**，使封面从转场第 `0ms` 起飞即天生呈现 `20dp` 圆角拱形（彻底消除白色圆角叠加白色背景造成的“先直角后切圆角”及任何交叉遮挡，同时精简移除外部临时背景板）；新增 `overlayLayerModifier` 与 `isSharedTransitionActive`，仅在进场阶段将底部暗幕（`2f`）、两梯队文案（`2.5f`，`+12dp/+14dp -> 0`）、顶栏（`3f`，`delay 220ms`，`-28dp -> 0`）置于封面（`0f`）之上；返回退场时自动退出 Overlay，仅留封面干净飞回卡片。
  - `DetailPlayAllBar` 区分流内进场（`animateEntrance = true`，`0 -> 1` 透明度 + `+6.dp -> 0` 轻盈上浮 `280ms` 强调缓动，`topPadding = 0.dp` 紧凑贴合拱形底边）与滚动吸顶（`animateEntrance = false`，无缝接管零闪烁）。
- **验证与状态**：
  - `checkCodeGuardrails`（8 类代码红线全绿）、`:feature:discover:testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（零新增警告）；全量 `testDebugUnitTest` 阶段仅因工作区中另一处未完成的歌词测试迁移（`feature/player/src/commonTest/kotlin/com/xmusic/feature/player/LyricOffsetTest.kt`）编译报错未跑完该模块测试，未改动该文件。
  - 已覆盖安装至 PLW110（`3B65BF01YNJ00000`，`versionName=1.1.5`，`lastUpdateTime=2026-12-23 13:27:49`）并通过 6x 慢放逐帧实测确认：第 0ms 起飞即带 20dp 圆角、全程无直角闪变与交叉遮挡、顶栏/文案/暗幕/「播放全部」按钮分层淡入丝滑衔接（`animator_duration_scale` 已恢复为 `1`）。未提交。

### 2026-12-23 右上唱臂已按确认的 H5 同步 Compose

- Android 的 `PlayerArtwork.kt` 以 272 单位光环缩放右上唱臂，转轴相对圆心偏移 (+131, -96)。`PlayerTonearm.kt` 通过 `LocalTonearmSkin` 提供底座、臂杆、配重、轴心和唱头绘制入口，默认采用主题色轴心和声波。浅阴影用偏移轮廓近似，可关闭。尚无皮肤选择界面。
- `PlayerMotionEngine.kt` 负责 340dp 窄屏分界和转场落针进度。动效测试 7 项通过，架构门禁、全部单测、Debug 构建及原型同步脚本通过。未安装真机，待核对实机视觉。

### 2026-12-23 全屏播放页唱臂（仅 H5，待用户确认）

- 在 `docs/ui-prototype/index.html` 将唱臂移到右上方，保留 XMusic 浅色圆角造型，轴心和唱头声波跟随主题色。SVG 固定底座与旋转组件分离，皮肤可覆盖 `--arm-body`、`--arm-accent` 并替换配重、臂杆、唱头。旋转轴心为 SVG 原点，暂停外旋 20°，宽度不超过 340px 时为 17°。未同步 Compose。
- Playwright 使用原型演示源验证桌面浅色、320×720 浅色与 390×844 深色播放、点击暂停。架构门禁、单测、Debug 构建和原型同步脚本均通过。

### 2026-12-23 歌单详情页顶置宽度适配封面与 4 行平滑展开简介已同步 Compose（含对抗式审查修复）

- **H5 与 Compose 同步改动**（[docs/ui-prototype/index.html](ui-prototype/index.html)、[SongListDetailScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListDetailScreen.kt)）：
  - **宽度适配顶置封面 + 仅标题以下柔和渐现遮罩**：背景封面与渐变暗幕均使用 `Modifier.fillMaxWidth().wrapContentHeight(align = Alignment.Top, unbounded = true).aspectRatio(1f)`，边缘严格顶至状态栏最上方（0dp 裁切、转场无放大畸变、展开/收起时背景图纹丝不动）；遮罩标题以上 `0..32%` 完全透明（保留封面顶部原图通透色彩），仅从 `32%` 向下柔和过渡至 `#0A0C10`；且遮罩与深色底板延后至 `300ms`（共享封面 `320ms` 落位交接时刻）再以 `520ms LinearOutSlowInEasing` 慢柔渐现，彻底消除 Android Overlay 移交瞬间的突然变暗。
  - **顶部锚定 + 默认 4 行折叠、`<br>` 换行解析与平滑展开按钮**：文案区改为顶部固定锚定（`top = statusBarTop + 96.dp`、`Arrangement.Top`），展开/收起时上方胶囊、标题、作者与前 4 行简介纹丝不动；简介新增 `formatSongListDescription`（H5 同步 `formatDetailDesc` + `white-space: pre-line`）将 `<br>`/`<br/>`/`<br />`（不区分大小写）与 `\r\n` 统一转为换行并压缩 3+ 连续空行（补充 `DiscoverViewModelsTest` 单测）；默认 `maxLines = 4`，由 `onTextLayout` 双向检测 `hasVisualOverflow`，超过 4 行时在下方居中显示 `48.dp` 触控热区的深色磨砂向下箭头按钮，点击以 `340ms` `animateContentSize` 平滑展开/收起并旋转箭头 `180°`。
- **对抗式审查闭环（3 P0 + 2 P1 + 3 P2 全部修复）**：
  - 修复 `requiredHeight` 居中溢出导致的顶部裁切 35dp、转场放大畸变与展开下移；
  - `measuredHeroHeightState` 改为在 `derivedStateOf` 内延迟读取，且 8 个动画 `State<Float>` 全部下沉至 `graphicsLayer` 内部读取，消除展开动画与进场动画期间的逐帧整页重组风暴；
  - 移除外层静态 `#0A0C10` 改为随 `scrimAlphaState` 渐现，消除共享转场黑闪与小屏硬接缝；
  - 双向维护 `canExpandDesc` 并补齐展开按钮 `48.dp` 无障碍触控高度。
- **方案 B 流畅性优化与真机帧率实测**：
  - [XMusicCoverImage.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/XMusicCoverImage.kt) 新增 `enableCrossfade`、`memoryCacheKey`、`placeholderMemoryCacheKey`，[SongListScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListScreen.kt) 与 [SongListDetailScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListDetailScreen.kt) 共享封面内存缓存键并关闭详情封面 `crossfade`，实现 0ms 瞬时出图。
  - [App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt) 采用方案 B：仅保留核心封面 `sharedElement`（移除标题/播放量两个 `sharedBounds` 降 Lookahead 开销），切换至高响应物理弹簧 `spring(dampingRatio = 0.88f, stiffness = 520f)`，背景 `fadeOut` 缩至 `120ms`。
  - [SongListDetailScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListDetailScreen.kt) 加入 `220ms` 转场屏障（转场期间不挂载骨架脉冲与曲目列表），移除 10 个并发的逐行入场动画改为列表轻淡入，暗幕收紧至 `delay 200ms + 280ms`；同步更新 [index.html](ui-prototype/index.html) 节奏。
- **验证与 PLW110 实测**：
  - `checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks，零新增警告）；PLW110（`3B65BF01YNJ00000`）覆盖安装 `com.xmusic.app.debug` `1.1.5` 返回 `Success`（`lastUpdateTime=2026-12-23 11:26:14`）。
  - 连续 3 次进出歌单详情页 `dumpsys gfxinfo` 实测（Debug 包）：`Total frames = 199`、`50th = 14ms`、`GPU 50th/99th = 3ms/6ms`（GPU 无压力），但 `90th = 89ms`、`95th = 150ms`、`99th = 250ms`——定位到剩余尖峰源自 `App.kt` 互斥 `AnimatedContent` 每次进出都会完整销毁并从零重建主 Tab 树（`SongListScreen` 网格）叠加 Debug 包无 R8 开销。未提交。

### 2026-12-22 歌单详情页全宽封面沉浸式背景卡、左展搜索栏与播放量胶囊已同步 Compose

- **外部歌单卡片同步**（[SongListScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListScreen.kt)）：
  - 播放量角标移至封面左下角，改为紧贴文本的圆角半透明深色胶囊（`Color(0x75101216)`，`CircleShape`，2/3/4 列自适应内边距与字号）；新增 `titleModifierProvider` 与 `badgeModifierProvider` 暴露标题与播放量共享元素锚点。
- **歌单详情页重构**（[SongListDetailScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListDetailScreen.kt)）：
  - **延伸至沉浸式状态栏（Edge-to-Edge）与完整副标题展示**：移除根容器 `statusBarsPadding()`，全宽封面背景卡最小高 `284.dp + statusBarTop`（随 `fontScale` 与完整简介自然延展，不再截断为 4 行；封面与暗幕 `matchParentSize()` 铺满整卡，并通过 `onSizeChanged` 动态校准顶栏实底与吸顶「播放全部」的滚动阈值），底部叠加 `16.dp` 真实 `20.dp` 顶部圆角过渡帽与下方曲目区无缝衔接。
  - **浅色封面高对比与完整文案安全空间**：多段深色垂直渐变遮罩（`0x8F` → `0x52` → `0x24` → `0x75` → `0xC7` → `0xE6` → `0xF5`）、顶栏图标深色半透明圆底、播放量与平台胶囊深色磨砂底 + 细白边，支持最多 2 行标题（`20.sp/26.sp`）+ 1 行作者 + 完整简介（`12.sp/17.sp`，不设行数截断）。
  - **顶栏向左展开 50% 圆角搜索胶囊**：移除列表上方独立搜索框，改为顶栏内右侧 `36.dp` 圆形按钮平滑向左展开至全宽 `CircleShape` 搜索栏（自动聚焦、有词清空/无词收起、沉浸态与吸顶态配色自适应）。
  - **滚动联动与分阶段呈现**：滚动超过背景卡后顶栏切换实底浮现歌单标题，同时外层吸顶呈现「播放全部」栏并回调恢复常规状态栏文字色；暗幕、平台胶囊、作者、简介错峰柔化淡入，曲目首屏先挂载前 6 首逐行轻盈滑入、`140ms` 后开放余下曲目避免与共享转场抢帧。
- **三元素共享过渡与状态栏联动**（[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt)、[MainActivity.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/MainActivity.kt)）：
  - 在 `SharedTransitionLayout` 中为封面（`sharedElement`，`zIndexInOverlay = 0f`）、歌单标题（`sharedBounds`，`2f`）与播放量胶囊（`sharedBounds`，`3f`）补齐 `320ms` 双向共享过渡；`MainActivity` 接入 `forceDarkStatusBar` 随详情页沉浸/吸顶自动切换状态栏图标明暗。
- **对抗式审查与缺陷修复（5 P1 + 5 P2 + 3 P3 全部闭环）**：
  - **[P1]** `SongListDetailScreen.kt` 分离顶栏实底阈值与吸顶「播放全部」阈值并在吸顶接管时隐藏流内按钮，彻底消除滚动 `216..238dp` 区间双按钮重影重叠；`heroHeight` 接入 `fontScale` 兜底（100% 保持 `284.dp`，130%+ 自动扩展）防止大字号溢出；提升 `searchOpen` 状态至 `MainActivity` `BackHandler`，系统返回键先收起歌单内搜索栏而不误退详情页；增加 `initialRowsAnimated` 与 `initialBatchCompleted` 守卫，消除 `LazyColumn` 回滚重播隐形闪烁与关闭搜索后重跑分批。
  - **[P1]** `App.kt` 为歌单标题共享过渡指定 `ResizeMode.ScaleToBounds(ContentScale.Fit, Alignment.CenterStart)` 消除逐帧重折行，并在 `searchMounted` 时禁用底层发现页共享锚点杜绝幽灵元素飞越搜索页；守卫 `detailState.songList != null && !showFullPlayer && !hasMainSubOverlay` 消除浅色模式退出详情页状态栏延迟恢复。
  - **[P2/P3]** `PlayerControlsSection.kt` 焦点框改为绘于轨道区（`4..30.dp`）永不压字；补齐歌单搜索、换源、`PlayQueueSheet` 清空按钮 `48.dp` 热区与 `SpeedPill`/`QualityPill` 无障碍语义；`PlayQueueSheet` 当前曲目歌手名改为 `onPrimaryContainer.copy(alpha = 0.78f)`；清理 `SongListDetailScreen` 多余 `?.` 编译警告、改用 `dp.toPx()` 位移并同步 `XMusicIcons.Alarm` 与 `PlayerTopBarIconButton` KDoc。
- **门禁与 PLW110 真机验证**：
  - `checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks，零新增警告）。
  - PLW110（`3B65BF01YNJ00000`）覆盖安装 `com.xmusic.app.debug` `1.1.5` 返回 `Success`（`lastUpdateTime=2026-12-23 09:33:21`）。
  - 实机截屏核对全部改动通过（截图位于 `build/verification/{v5_discover,v2_detail_top,v3_detail_search,v4_detail_after_back,v4b_detail_scrolled,v7_queue,v8_queue_sheet,v9_player_lyrics}.png`）：发现页卡片左下角半透明播放量胶囊、亮/暗及 4 行简介歌单沉浸式延伸状态栏与自动反白、顶栏向左展开 50% 圆角搜索胶囊、系统返回键先收搜索、上滑吸顶无双按钮重影、播放队列弹窗红色垃圾桶清空与歌手名显示、全屏播放页封面/歌词上下两排粗细对齐及底部进度条时长间距均正常，logcat 零 `ERROR` / 零崩溃。未提交。

### 2026-12-22 全屏播放页顶栏、底部进度条间距与播放队列弹窗已同步 Compose

- **顶栏图标与字重同步（H5 + Compose 已对齐）**：
  - [docs/ui-prototype/index.html](ui-prototype/index.html)、[XMusicIcons.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/icon/XMusicIcons.kt) 与 [FullPlayerScreen.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/FullPlayerScreen.kt)：
    - 顶栏整体颜色由 `80%` 半透明统一为 `onSurface`（100% 实色），换源图标移除 `0.78` 透明度；
    - `XMusicIcons.SwitchSource` 路径收拢为 `M4 9.2h16l-3.6-3.6M20 14.8H4l3.6 3.6`、`strokeWidth = 2.15f`（`18.dp`）；
    - `XMusicIcons.Alarm` 描边由 `1.45f`（`Butt`）加粗至 `2.05f`（`Round`），尺寸由 `18.dp` 调至 `19.dp`；
    - 收起箭头调至 `22.dp`；「小云音乐」字重提至 `SemiBold`（`14.sp`）；`1.0x` 与 `SQ` 调至 `14.sp / Bold`（`letterSpacing = -0.14.sp`）；`QualityCaret` 调至 `5.5.dp / 1.9.dp`。
- **底部进度条与时长间距修复**：
  - [PlayerControlsSection.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerControlsSection.kt)：将进度条 `Canvas`（保留完整 `48.dp` 触摸热区）与起止时长 `Row` 合并入同一 `Box`，轨道中心改绘于 `18.dp` 处、时长行置于 `padding(top = 28.dp)`，使轨底至时长顶部从原先 `24.dp` 收紧为 `8.dp`（圆点底至时长 `4.dp`），下方留白 `9.dp`（合计约 `14.dp` 至 5 键主控栏），严格对齐 H5 设计。
- **播放队列弹窗同步 H5**：
  - [PlayQueueSheet.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayQueueSheet.kt)：标题改为「播放队列」`18.sp Bold` + `N 首` `13.sp Medium onSurfaceVariant`；右上角搜索按钮补足 `48.dp` 热区与 `20.dp` 图标，删除（清空）按钮由灰底文字胶囊改为透明底红色 `XMusicIcons.DeleteOutline`（`20.dp`）+「清空」（`13.sp Medium error`，最小高度 `44.dp`）；列表项采用 `60.dp` 最小行高、`14.dp` 圆角、当前播放项 `primaryContainer` 底色与 `onPrimaryContainer` 歌名高亮、歌名（`15.sp/20.sp`）与歌手名（`12.sp/16.sp onSurfaceVariant`，空值兜底「未知歌手」）之间补齐 `2.dp` 垂直间距。
- **对抗式审查与缺陷修复（5 P1 + 5 P2 + 3 P3 全部闭环）**：
  - **[P1]** `SongListDetailScreen.kt` 分离顶栏实底阈值与吸顶「播放全部」阈值并在吸顶接管时隐藏流内按钮，彻底消除滚动 `216..238dp` 区间双按钮重影重叠；`heroHeight` 接入 `fontScale` 兜底（100% 保持 `284.dp`，130%+ 自动扩展）防止大字号溢出；提升 `searchOpen` 状态至 `MainActivity` `BackHandler`，系统返回键先收起歌单内搜索栏而不误退详情页；增加 `initialRowsAnimated` 与 `initialBatchCompleted` 守卫，消除 `LazyColumn` 回滚重播隐形闪烁与关闭搜索后重跑分批。
  - **[P1]** `App.kt` 为歌单标题共享过渡指定 `ResizeMode.ScaleToBounds(ContentScale.Fit, Alignment.CenterStart)` 消除逐帧重折行，并在 `searchMounted` 时禁用底层发现页共享锚点杜绝幽灵元素飞越搜索页；守卫 `detailState.songList != null && !showFullPlayer && !hasMainSubOverlay` 消除浅色模式退出详情页状态栏延迟恢复。
  - **[P2/P3]** `PlayerControlsSection.kt` 焦点框改为绘于轨道区（`4..30.dp`）永不压字；补齐歌单搜索、换源、`PlayQueueSheet` 清空按钮 `48.dp` 热区与 `SpeedPill`/`QualityPill` 无障碍语义；`PlayQueueSheet` 当前曲目歌手名改为 `onPrimaryContainer.copy(alpha = 0.78f)`；清理 `SongListDetailScreen` 多余 `?.` 编译警告、改用 `dp.toPx()` 位移并同步 `XMusicIcons.Alarm` 与 `PlayerTopBarIconButton` KDoc。
- **门禁与 PLW110 真机验证**：
  - `checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks，零新增警告）。
  - PLW110（`3B65BF01YNJ00000`）覆盖安装 `com.xmusic.app.debug` `1.1.5` 返回 `Success`（`lastUpdateTime=2026-12-23 09:33:21`）。
  - 实机截屏核对全部改动通过（截图位于 `build/verification/{v5_discover,v2_detail_top,v3_detail_search,v4_detail_after_back,v4b_detail_scrolled,v7_queue,v8_queue_sheet,v9_player_lyrics}.png`）：发现页卡片左下角半透明播放量胶囊、亮/暗及 4 行简介歌单沉浸式延伸状态栏与自动反白、顶栏向左展开 50% 圆角搜索胶囊、系统返回键先收搜索、上滑吸顶无双按钮重影、播放队列弹窗红色垃圾桶清空与歌手名显示、全屏播放页封面/歌词上下两排粗细对齐及底部进度条时长间距均正常，logcat 零 `ERROR` / 零崩溃。未提交。

### 2026-12-22 精简 Sentry 依赖至 `sentry-android-core`（Release 瘦身近 1 MB）

- **改动内容**：
  - [gradle/libs.versions.toml](../gradle/libs.versions.toml) 与 [composeApp/build.gradle.kts](../composeApp/build.gradle.kts)：将 `io.sentry:sentry-android:8.69.1` 替换为 `io.sentry:sentry-android-core:8.69.1`，仅保留 Java/Kotlin 崩溃、ANR（Android 11+ `ApplicationExitInfo` + 低版本 Watchdog）与用户反馈能力，剔除 `sentry-android-ndk` 与 `sentry-android-replay`。
  - [SentryCrashReporter.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/diagnostics/SentryCrashReporter.kt)：同步修正 `SentryNonFatalQuotaGuard` 注释。
- **验证与体积对比**：`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug`、`:composeApp:assembleRelease` 全部通过（925 tasks）。Release APK（`arm64-v8a`）从 `6,132,591 B`（5.85 MiB）降至 `5,138,705 B`（4.90 MiB，净减 **970.6 KB**）：彻底移除 `libsentry.so`（869.8 KB）与 `libsentry-android.so`（19.7 KB），R8 `mapping.txt` 中 Sentry 类从 749 降至 622（`replay` 109 类 + `rrweb` 17 类 + `ndk` 6 类清零），`classes.dex` 压缩体积减少 50.8 KB。未提交、未安装真机。

### 2026-12-22 准备 v1.1.5 发版、真机冒烟、缓存展示口径优化与 README 截图更新

- **PLW110 真机冒烟验证**：针对 `v1.1.4` 之后的 14 个提交（含播放器 P0/P1/P2 重构、换源分级自愈、跨模式队列历史游标与 Sentry 迁移）完成真机冒烟，冷启动与脚本自举、起播切歌、MediaSession/通知栏与小组件同步、退后台媒体键切歌与回前台状态恢复、跨模式上一首按历史回退均通过，应用进程零 `ERROR` / 零崩溃。
- **缓存展示口径与明细拆分（已提交 `10f2e98`）**：冒烟发现设置页「本地音频缓存」副标题展示 `已用 523.0 MB · 上限 512 MB` 易误解为音频缓存超限。[AppCacheCoordinator.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/storage/AppCacheCoordinator.kt) 新增 `CacheUsageSnapshot(audioBytes, otherBytes)` 与 `getCacheUsage()`，[AndroidAppCacheCoordinator.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/storage/AndroidAppCacheCoordinator.kt) 拆分统计音频分片缓存与图片/歌词/发现页元数据缓存；[index.html](ui-prototype/index.html) 与 [SettingsScreen.kt](../feature/settings/src/commonMain/kotlin/com/xmusic/feature/settings/SettingsScreen.kt) 同步为「本地缓存 / 本地缓存设置」并清晰展示 `总计已占用` 与 `音频 · 图片与数据` 明细。PLW110 覆盖安装复核通过（`lastUpdateTime=2026-12-22 19:39:08`）。
- **README 真机截图更新（已提交 `3c4e201`）**：在 PLW110（珊瑚红主题、双列歌单）重新截取并替换 `docs/screenshots/{discover,charts,search,profile,settings,player}.jpg`（原生 `1080×2344` JPEG），同步将 `README.md` / `README.en.md` 首列标题更新为「发现 / Discover」。
- **准备 `v1.1.5` 本地发布**：更新 `composeApp/build.gradle.kts` 无标签回退版本为 `1.1.5`（`versionCode = 10105999`），新增 `docs/releases/v1.1.5.md`；指定 `XMUSIC_RELEASE_VERSION_NAME=1.1.5` 运行全量门禁并核对 Debug `output-metadata.json` 为 `1.1.5` / `10105999`，已创建本地 `main` 提交与附注标签 `v1.1.5`，待用户确认后推送触发 GitHub Actions 签名打包发布。

### 2026-12-22 队列播放历史游标与全模式上一首回退修复

- **根因定位**：原 `PlaybackQueueManager` 仅维护无游标列表 `playedHistory`，存在 3 处缺陷：① 回退上一首起播时 `markPlaying()` 会把当前曲目挪到历史末尾导致历史顺序颠倒（再切模式后上一首跳回刚退出的歌）；② 从随机模式切回顺序/列表循环/单曲循环后 `previousIndex()` 仅按 `index - 1` 忽略真实播放历史；③ 顺序模式停在第 0 首但有历史路径时，`playbackActions` 误禁上一首按钮。
- **修复实现**：
  - [PlaybackQueueManager.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/PlaybackQueueManager.kt) 引入 `historyCursor` 游标模型：`markPlaying()` 在游标命中时不改写历史、前进命中时推进游标、历史中间分叉播放新曲时截断旧前进分支；`previousIndex()` / `selectPrevious()` 在所有模式下优先沿真实播放历史回退，退到历史起点后再按各模式默认规则回退；`rebuildShuffleOrder()` 仅取截至当前游标的历史放前半段；同步维护 `removeAt()`、`setQueue()` 恢复与 `playedIds` 导出。
  - [PlaybackActions.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/PlaybackActions.kt) 新增 `hasHistoryPrevious` 参数并由 `PlaybackState.actions()` 透传；[DefaultAudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt) 在 `markPlaying()` 后同步刷新 `hasPlayedPrevious`。
- **测试与门禁**：`PlaybackQueueManagerTest` 新增 5 项回归用例（回退起播再切模式不颠倒、随机切列表循环/顺序模式按真实历史回退、顺序模式第 0 首有历史可回退、历史中间分叉截断旧分支、退到历史起点继续按模式循环点上一首插头防乒乓死循环）；同步修复 `DefaultAudioPlayerController.enterEngineItem()` 在 `_state.update` 前先 `markPlaying()` 消除预置切项 `hasPlayedPrevious` 滞后一帧。`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks），未提交、未安装真机。

### 2026-12-22 换源策略重构（原源 2.5s 宽限 + L1/L2 分级兜底 + 未验证放行三重自愈）

- **同曲版本一致性校验**：[TrackSourceMatcher.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/TrackSourceMatcher.kt) 拦截原曲与候选的伴奏/纯音乐/卡拉 OK 错配，并压低 DJ/Remix/翻唱/Live 异版本优先级；补充 `TrackSourceMatcherTest` 用例。
- **原源优先与 L1/L2 分级兜底**：[TrackResolver.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/TrackResolver.kt) 的 `Resolution.Ready` 新增 `durationVerified` 区分 L1（时长确定且合格，修复原曲无标称时长但实测 > 32s 被误拒的问题）与 L2（探测时长未知兜底）。健康原平台先宽限 2.5s 再触发跨平台搜源（失败/试听/L2/原平台健康分 < 0 或熔断则立刻搜源），跨平台候选解析限并发 2 路；L1 立即胜出，L2 入兜底池排在 L1 之后放行（不再直接弹“无法确认音频时长”拒播）。新增 `excludedPlatforms` 参数防止运行时重试换回同一坏平台。
- **未验证放行三重自愈清理**：[PlaybackSessionState.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/PlaybackSessionState.kt) 与 [DefaultAudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt) 实现：
  1. Media3 就绪回调真实时长不合格（≤ 32s 试听或与标称差 ≥ 30s）→ 立即暂停、失效直链、`evictTrackCache`、排除坏平台并重新换源；若确认时长合格则解除观察期（此后即使 5s 切走也保留缓存）。
  2. 无头流媒体在未确认总时长状态下播到 ≤ 32s 自然 EOF → 删缓存、排除坏平台并重新换源。
  3. L2 放行且 Media3 仍未确认时长时，听不满 10s 主动切歌 → 静默删缓存与失效直链，不反向换源打断切歌。
- **测试与门禁**：更新 4 项旧策略契约用例并在 `AutoSwitchSourcePlaybackTest` 新增 9 项全链路与对抗式回归单测（补齐预置切项路径 30s 自然 EOF 拦截、连续多平台 L2 实测试听排除与继续换源、同平台备选音质 L1 优于 L2 及短曲/总时长 < 30s 试听判定修复）；`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks），未提交、未安装真机。

### 2026-12-22 Bugly 全量替换为 Sentry 与「我的」页意见反馈（H5 + Compose 已同步）

- **Bugly → Sentry 全量替换**：
  - 依赖与构建：`gradle/libs.versions.toml` 移除 Bugly `4.1.9.7`、接入 `io.sentry:sentry-android:8.69.1`；`composeApp/build.gradle.kts` 切换为读取 `XMUSIC_SENTRY_DSN` / `xmusic.sentry.dsn` 及 `XMUSIC_SENTRY_PROGUARD_UUID`；`AndroidManifest.xml` 禁用 `io.sentry.auto-init`，保持“同意许可协议后再初始化”合规门禁；移除 `proguard-rules.pro` 中的 Bugly 规则、`BuglyCrashReporter.kt` 与 `scripts/tools/buglyqq-upload-symbol.jar`。
  - 跨平台契约与实现：`core:model` 新增 `UserFeedbackReporter` / `FeedbackSubmission` / `FeedbackSubmitResult` / `NoOpUserFeedbackReporter`（补充单测）；`composeApp` 新增 `SentryCrashReporter`（同时实现 `CrashReporter` 与 `UserFeedbackReporter`，关闭 Tracing/默认 PII/自动截图、对瞬时网络异常与 60s 内同类非致命异常节流保护免费额度，支持附带脱敏诊断日志附件与 60s 反馈冷却）；`AndroidAppModule` 完成 DI 替换。
  - CI 与合规：更新 `scripts/upload-symbols.sh` 与 `.github/workflows/release.yml` 切换为 `sentry-cli debug-files proguard upload --uuid`；同步更新 `docs/COMPLIANCE.md`、`AgreementDocument.kt`、`docs/ui-prototype/index.html` 隐私条款为 Sentry（不递增 `AgreementDocument.VERSION`）。
- **「我的」页右上角意见反馈入口与弹窗（用户确认 H5 原型后已同步 Compose）**：
  - `XMusicIcons.Feedback` 同步 H5 线框对话框图标；`MineScreen` 在右上角设置图标左侧增加意见反馈按钮；新增 `feature/mine/.../UserFeedbackDialog.kt`（5–500 字正文与实时计数、选填联系方式、默认勾选“附带脱敏诊断日志”卡片、提交中状态与错误提示）；`App.kt` 注入 `UserFeedbackReporter` 完成提交、60s 冷却与 Toast 反馈闭环。
- **免费版配额守卫收紧**：新增 `SentryNonFatalQuotaGuard`（配齐 `SentryNonFatalQuotaGuardTest` 单测），将 `KtorNetworkHttpClient` / `QuickJsLxScriptEngine` / `LxScriptSession` 及 Media3 `PlaybackException`、Ktor 超时/响应异常等外部依赖失败降级为 Breadcrumb，非致命异常按单进程同 `tag+异常类` 去重且单会话上限 5 条（真崩溃、ANR、用户反馈不受限）；`composeApp/build.gradle.kts` 新增 `xmusic.sentry.enableInDebug`（默认 `false`），Debug 构建默认不消耗线上配额。
- **门禁与真机验证**：`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过；已将 Sentry DSN 写入本地忽略文件 `local.properties`（`xmusic.sentry.dsn`，移除旧 `xmusic.bugly.appId`）。PLW110（`3B65BF01YNJ00000`）覆盖安装 `com.xmusic.app.debug` 1.1.4 返回 `Success`（`lastUpdateTime=2026-12-22 16:48:03`）；logcat 确认 `io.sentry.auto-init read: false` 且 `SentryCrashReporter` 正常初始化；实机截图核对「我的」页右上角图标与反馈弹窗样式与 H5 一致，实际提交测试反馈（附带脱敏日志）弹出「反馈已提交（已附带脱敏日志），感谢建议」Toast，零报错，截图位于 `build/verification/mine-feedback-{entry,dialog,after}.png`。

### 2026-12-22 播放器批次 A+B 收尾改造与专项对抗式审查修复

- **批次 A（接口、缓存与封面收尾）**：
  - `SessionControls` 合并可空 `next/previous/stop` 回调，`XMusicPlaybackService` 优先走 `SessionControls` 并兼容旧回退；清理 `playbackActions()` 废弃的 `hasPlayedPrevious` 参数。
  - `AndroidAudioCacheManager.metadataReaders` 改为有界守护线程池（`ArrayBlockingQueue(4)` + 饱和拒绝兜底 + 取消 `purge()`）；`AndroidDiscoverCacheStorage`（歌单/排行榜缓存）补齐统一 `@Synchronized` 锁、`getCacheSizeBytes()` 与 `clearAll()` 并接入 `AndroidAppCacheCoordinator`。
  - `DefaultAudioPlayerController` 在 `commitReady()` 与 `enterEngineItem()` 补齐原曲无封面时的换源封面兜底，且 `commitReady()` 始终读取最新队列曲目封面防止旧闭包覆盖 `TrackCoverEnricher` 刚补好的封面。
- **批次 B（小组件与契约优化）**：
  - `PlaybackWidgetProvider` 点击暂停且进程内播控活跃时直接进程内暂停，避免拉起前台恢复通知；抽离 `WidgetArtworkLoader` 负责小组件封面加载、居中方图裁切与 5s 冷却重试。
  - `PlayerLyricsSection` 参数收拢为 `@Immutable` 的 `LyricDisplayStyle`（默认 `LEFT`）与 `LyricInteractionCallbacks`，在 `FullPlayerScreen` 中 `remember` 缓存；`TrackSourceFallbackProvider` / `PlatformSearches` / `TrackResolver` 改用显式 `CandidateSearchResult`（`Found` / `Failed` / `Ignored`）替代异常控制流。
- **专项对抗式审查修复**：发现并闭环修复 **3 个 P1、3 个 P2、1 个 P3**（`AndroidDiscoverCacheStorage` 并发加锁、`XMusicPlaybackService.onDestroy` 将 `widgetServiceDestroyed` 移入 `isActive` 保护块与 `setPlayWhenReady` 拦截外部无 `controls` 穿透、`commitReady` 读取最新封面防竞态回退 + `enterEngineItem` 补齐换源封面兜底、`SessionControls` 可空回退、`WidgetArtworkLoader` 失败冷却重试、`FullPlayerScreen` `remember` 缓存）。
- **单测与门禁**：`DefaultAudioPlayerControllerTest` 新增换源封面回填与解析途中封面防覆盖回归用例。`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks），未提交、未安装真机。

### 2026-12-22 P2 对抗式审查与缺陷修复

- 针对 P2 全部改动完成独立对抗式审查，共发现并闭环修复 **1 个 P1、3 个 P2、3 个 P3** 真实问题：
  1. **[P1]** `LyricController` 后台切歌时同步复位 `loadedLyricTrackKey = null`，彻底解决「A → 后台切 B → 后台切回 A → 回前台」歌词永久空白的缺陷。
  2. **[P2]** `LyricController.setDemandActive(false)` 立即取消在途拉词协程并复位已加载键（已完成加载的歌词保持展示不闪白）；后台歌词已清空态直接短路，消除每 500ms 冗余状态拷贝。
  3. **[P2]** `PlayerViewModel.setLyricDemandActive` 与 `retryLoadLyric` 补齐 `syncLyricState()`，消除回前台闪一帧“暂无歌词”及同步状态滞后。
  4. **[P3]** `DefaultAudioPlayerController` 次构造去掉 `collaborators` 默认值避免 3 参重载歧义；`AppModule` 恢复 `get<MusicSourceRepository>()` 延迟求值减少冷启动开销；清理 `PlayerLyricsSection.kt` 与 `App.kt` 残留未用 import。
- `PlayerViewModelTest` 补齐后台切回原歌、拉词在途退后台及同步 loading 态 3 项回归断言。`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks），未提交、未安装真机。

### 2026-12-22 播放器 P2 歌词解耦与播控装配瘦身

- **独立 `LyricController` 与按需加载**：新增 `LyricController` 与 `LyricSessionState`（`feature/player/.../LyricController.kt`），把切歌拉词（SWR）、曲目级时间偏移、点击高亮接管（`LyricHighlightPin`）从 `PlayerViewModel` 完整剥离，支持后续桌面/锁屏歌词复用；新增 `setDemandActive(active)` 并在 `App.kt` 联动 `isAppForeground`，退后台切歌不再盲目触发跨平台搜词，回前台立即按需补拉。
- **拆分 `PlayerLyricsSection.kt`**：将原 946 行单文件按职责拆分为 `PlayerLyricsSection.kt`（歌词列表与顶部入口，约 429 行）、`PlayerLyricPopups.kt`（显示设置浮层、偏移调节浮层与步进矢量按钮）和 `AnchoredPopover.kt`（通用锚定浮层外壳），视觉与交互逻辑完全不变。
- **收拢播控协作者与 DI 装配**：新增 `PlaybackCollaborators` 与 `PlaybackPolicyConfig`（`core/player/.../PlaybackConfig.kt`），为 `DefaultAudioPlayerController` 提供高内聚推荐构造入口并保持向后兼容；`AppModule.kt` 同步切换至新构造并抽出 `createPlatformFallbackProvider` 辅助函数。
- **单测与门禁**：`PlayerViewModelTest` 新增后台切歌不主动拉词、回前台按需补拉回归用例。`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks），未提交、未安装真机。

### 2026-12-22 P0/P1 对抗式审查与缺陷修复

- 针对本轮 P0/P1 全部改动完成独立对抗式审查，共发现并闭环修复 **1 个 P0、5 个 P1、3 个 P2** 真实问题：
  1. **[P0]** `AndroidAppCacheCoordinator.clearAllCaches()` 移除在 Coil `diskCache.clear()` 后的 `imageCacheDir.deleteRecursively()`，避免删除运行中 `DiskLruCache` 父目录导致后续图片写入永久失败。
  2. **[P1]** `XMusicPlaybackService` 拆分 `isInternalCaller()` 与 `MediaActionBridge.controls`，确保外部控制或桥接未就绪时绝不穿透到 `super.seekToNext/Previous/stop/seekTo`。
  3. **[P1]** `XMusicPlaybackService.onDestroy()` 仅在 `activeInstance === this` 保护下清理服务侧桥接，不再抹除长生命周期引擎持有的 `controls` 与切歌回调，消除服务重建/重连窗口期按钮失效。
  4. **[P1]** `AndroidAudioCacheManager.applyLimit()` 关闭缓存同步发射 `clearEvents`；`PlaybackSessionState` 新增 `activeCachedInvalidated` 并在清缓存时作废 `Cached` 活跃资源，彻底阻止单曲循环复用已删除的本地缓存分片。
  5. **[P1]** `SavedScriptBootstrapper` 新增 `readySyncEvents`（`replay = 1`），`SourceViewModel.init` 订阅并在锁内自动同步后台恢复结果，消除引擎就绪但 UI 显示未启用的脱节。
  6. **[P1]** `TrackCoverEnricher` 修复同曲目首次封面补全失败后永久不重试的缺陷，并清理不可达的 `inheritedResolvedCover` 死代码。
  7. **[P2]** `AudioCacheWritePolicy` 新增 `evict(key)` 递增写代数阻止旧试听流回写磁盘；`clearAllCaches()` 联动清理 `TrackMetadataCache` 内存负缓存与通知栏封面 LRU；`AndroidMediaMetadataCacheStorage` 补齐异常 `.tmp` 清理、损坏旧 SP 键删除与淘汰时保护刚写入文件。
- 补充 3 项回归单测（单曲循环清缓存不复用旧分片、封面失败重试、后台恢复同步 UI）。`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks），未提交、未安装真机。

### 2026-12-22 播放器 P1 播控入口收口、服务契约化与统一缓存门面

- **播控入口收口与服务宿主契约**：
  - `PlaybackControls` 补齐 `Action.PAUSE` 与 `seekTo()`，修复 `dispatchAndAwaitStart(controller, action)` 形参与 `active` 不一致的隐患；`XMusicApplication` 小组件暂停与 `App.kt` 启动续播、进度拖动统一收口至 `PlaybackControls`；清理 `PlayerViewModel` 中 4 个已无引用的冗余转发方法；`DefaultAudioPlayerController.togglePlayPause()` 纳入 `session.dispatch` 消除竞态。
  - 新增 `PlaybackServiceHost`（`core/player/.../PlaybackServiceHost.kt`），将 `XMusicPlaybackService.Companion` 的 13 个零散静态字段一次性收拢为单一 `host` 契约；修复 `ForwardingPlayer` 对 `seekToNext` / `seekToPrevious` 未校验 `externalControls()` 与 `actions()` 的不对称问题，并在 `onDestroy()` 中对称清理 `MediaActionBridge.controls`。
- **统一图片加载与通知栏共享缓存**：
  - `XMusicApplication` 统一配置 Coil `SingletonImageLoader`（固定磁盘目录 `cacheDir/image_cache`、100 MiB 上限），并通过 `PlaybackServiceHost.loadArtworkBitmap` 异步回调提供给 `NotificationArtworkBitmapLoader`，使系统通知栏复用 App 内 Coil 内存/磁盘缓存（零 `runBlocking`、零重复走网，失败自动回退 Media3 加载器）。
- **元数据缓存迁出 SP 与统一缓存门面**：
  - `AndroidMediaMetadataCacheStorage` 从单个 `SharedPreferences` XML 迁移至 `cacheDir/media_metadata_cache/{lyrics,covers}/<sha256>.json` 独立文件存储，读命中仅更新文件 `lastModified` 消除全量 XML 重写，并兼容旧 SP 只读平滑迁移。
  - 新增跨平台 `AppCacheCoordinator` 与 Android 实现 `AndroidAppCacheCoordinator`，在设置页统一统计与一键清理音频分片缓存、Coil 图片缓存与媒体元数据缓存；`AudioCacheManager` 新增 `clearEvents` 流，清空音频缓存后 `DefaultAudioPlayerController` 自动作废已预取的 `Cached` 计划并重新预取线上资源。
- **单测与门禁**：`DefaultAudioPlayerControllerTest` 新增清缓存作废预取计划回归测试。`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks），未提交、未安装真机。

### 2026-12-22 播放器 P0 架构解耦与缓存隐患修复

- **封面补全下沉至 `core:player`**：新增 `TrackCoverProvider` 与 `TrackCoverEnricher`（`core/player/.../TrackCoverProvider.kt`），接入 `DefaultAudioPlayerController` 并在切歌、预置切入、快照恢复与清空队列全路径统一触发封面补全，同步刷新队列、播控状态与引擎元数据（通知栏/锁屏/桌面小组件在后台冷启动无 `PlayerViewModel` 场景下也能补全封面）。同步移除 `PlayerViewModel` 中的封面拉取与反向回写 `updateCurrentTrackMetadata` 逻辑。
- **脚本自动恢复下沉，斩断反向依赖**：新增跨平台契约 `ScriptBootstrapper`（`core/script/.../ScriptBootstrapper.kt`）与非 UI 实现 `SavedScriptBootstrapper`（`feature/source/.../SavedScriptBootstrapper.kt`）；`AppModule` 中 `PlayUrlResolver` 改调 `ScriptBootstrapper.ensureReady()`，不再依赖 `SourceViewModel`；`SourceViewModel` 通过注入同一个 `SavedScriptBootstrapper` 共享互斥锁，后台已加载同一脚本时直接复用引擎避免重复初始化。
- **修复两处缓存隐患**：`XMusicPlaybackService.onCreate` 调用 `AndroidAudioCacheManager.getOrCreate` 时提前传入已保存的 `maxCacheSizeBytes`，消除服务先于 Koin 启动时 `limitConfigured == false` 导致缓存读写静默关闭的时序窗口；`DefaultAudioPlayerController.tryHandleDurationMismatch` 检测到 30 秒试听片段时立即调用 `invalidateUrl` 失效直链并异步调用 `audioCacheManager.evictTrackCache` 淘汰刚写入磁盘的脏分片。
- **单测与门禁**：更新 `PlayerViewModelTest`，在 `DefaultAudioPlayerControllerTest` 与 `SourceViewModelTest` 补充 4 项回归用例。`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks），未提交、未安装真机。

### 2026-12-22 切到随机模式保留当前队列已听历史至洗牌前半段

- `PlaybackQueueManager` 新增跨模式队列内播放历史 `playedHistory`：`markPlaying()` 在所有播放模式下均去重保序记录已起播条目，`setPlaybackMode()` 切换播放模式时不清空历史（仅替换/清空队列时重置，`removeAt` 同步移出）。
- 切换到随机模式或重建洗牌序列时，`rebuildShuffleOrder` 将当前队列已听历史保留在洗牌序列前半段、当前曲目紧接其后，仅对未听曲目洗牌；同时通过 `playedIds` 同步快照持久化与冷启动恢复。
- 补充 `PlaybackQueueManagerTest` 与 `DefaultAudioPlayerControllerTest` 单元测试。`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks），未安装真机。

### 2026-12-22 发现页一键清除分类已同步 H5、Compose 和 Android

名称和 × 分区点击，直接清除立即收起 180ms，保留排序。H5 默认启用，`filter-name.html?clear` 保留对照。320px 分隔线左右 2px 验证通过。真机首轮发现连点穿透与「飙升」选中背景滞后，已让吸顶栏参与命中测试，并让分段条在绘制时读取当前布局坐标。PLW110 Debug 覆盖安装成功，更新时间 2026-12-22 10:36:42。UI 监工复审录屏通过，已恢复小咪音乐和默认筛选。Gradle 红线、单测、构建、原型检查通过。

### 2026-12-22 发现页筛选名称收放已同步 H5、Compose 和 Android

默认漏斗在筛选后向左展开为分类名和箭头，展开 220ms、恢复 180ms，分段条同步收放。H5 在 `docs/ui-prototype/filter-name.html` 保留旧版对照。320px 逐帧验证四字、两字与默认切换右缘稳定。真机首轮发现收起时圆底消失，已改为独立绘制并加长交叉淡化。PLW110 覆盖安装 Debug 成功，更新时间 2026-12-22 10:03:48。UI 监工复核小枸音乐五项与经典老歌收放录屏通过，测试后切回原小咪音乐。Gradle 红线、单测、构建及原型门禁通过。

### 2026-12-22 发现和排行榜分类操作图标已同步 H5、Compose 和 Android

用户确认图标版。H5 默认启用，`docs/ui-prototype/category-icons.html` 保留文字版对照。Compose 复用 `CategoryActionButton`，筛选生效时高亮并显示角点。H5 已验证 320px 和 360px。Gradle 红线、单测、Debug 构建和原型门禁通过。PLW110 覆盖安装 `com.xmusic.app.debug` 成功，更新时间 2026-12-22 09:40:24。UI 监工复核真机小枸五分类、华语筛选、排行榜四宫格通过。已恢复原小云音乐和默认筛选。

### 2026-12-21 统一分类、筛选和收藏标签高度，已同步 Android

- 用户确认 30dp 灰底、26dp 选中态并要求其他分类同步。统一配置位于 `XMusicTokens.kt` 的 `XMusicCategoryDefaults`，选中高度由背景高度与上下内边距计算，点击区域至少 36dp。发现、排行榜、搜索结果、筛选、全部榜单及收藏分类已接入。H5 使用相同尺寸，收藏保留选中描边。
- 只读 API 36 模拟器已验证 320dp 浅色的五项排序、灰底边缘点击、筛选抽屉、排行榜、搜索结果和收藏。412dp 深色 115% 字号下修正末项选中背景裁切，按字号调整水平间距并滚动到选中项。原型同步检查、代码门禁、单测和 Debug 构建通过。未在真机安装。

### 2026-12-21 发现与全局搜索已同步 Compose，分类与筛选灰底微调待确认

- 用户确认的三栏导航、标题旁半透明搜索按钮、紧凑历史与搜索页已同步。新配置默认小枸音乐、三列，已保存的平台与列数优先。小枸实际提供第五项「飙升」，原型已补齐。三页共用实测圆心，展开 320ms，收起 280ms，搜索与详情逐层返回，重新进入自动全选旧词。
- UI 监工首轮退回后已修正动画中段色差、输入框位置、键盘收起及查询列表重置。复审通过。只读 API 36 模拟器实测 320dp 五项排序、吸顶标题裁剪、三入口、真实搜索、歌单详情返回及慢速动效。未安装真机。架构门禁、单测、Debug 构建和原型同步检查通过。
- [H5](ui-prototype/discover.html) 分类与筛选高度已获确认，后续同步范围见上方记录。

### 2026-12-21 标题旁圆形搜索入口与双向过渡（仅 H5，待用户确认）

- [发现交互原型](ui-prototype/discover.html) 的发现和排行榜默认小枸音乐，发现页第二行保留推荐、最热、最新、热藏与筛选。三页标题旁的 34px 半透明按钮使用 44px 点击区域，按实际位置展开为搜索框（320ms），返回时收回原位（280ms）。
- UI 监工首轮退回后已修正展开起点偏移、图标越界、返回描边滞留和背景叠加，关键帧复审通过。无头 Edge 验证 412px 浅色、320px 深色、快速折返及减少动态效果。原型同步检查、架构门禁、单测和 Debug 构建通过。未同步 Compose，未做真机验证。

### 2026-12-21 随机模式改用洗牌序列并修复小组件漏传 hasPlayedPrevious

- 洗牌序列：`PlaybackQueueManager` 将随机模式（`PlaybackMode.SHUFFLE`）由“临时随机抽取 + 仅按播放历史回退”改为维护完整洗牌序列（`shuffleOrder`），以当前曲目为起点洗牌，支持上下曲双向循环且单轮不重复；同步适配 `addToQueue`、`insertNext`（插到洗牌序列紧邻下一位）、`insertAndSelect`、`removeAt` 与 `nextAfterFailure`。
- 播控与小组件：`playbackActions` 在随机模式多曲队列下直接开放上一首，三端（播放页、通知栏、桌面小组件）不再因刚切入随机模式而禁用上一首；`DefaultAudioPlayerController` 同步更新 `hasPlayedPrevious` 与删除曲目后的预加载判定；修复 `PlaybackWidgetProvider` 中 `WidgetPlaybackSlice` 漏传 `hasPlayedPrevious` 的 Bug。
- 测试与门禁：补充 `PlaybackQueueManagerTest`、`DefaultAudioPlayerControllerTest` 洗牌序列与切歌测试，更新 `WidgetPlaybackStatusTest` 与 `PlaybackAuditTest`。`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks），未安装真机。

### 2026-12-21 自动换源策略三选一（能播优先/音质优先/禁止换源）与双向音质回退

- 模型与持久化：`AudioQuality` 新增 `fallbackOrder()`（先降后升就近顺序）；`PlaybackPreferences` 新增 `AutoSwitchSourceMode`（`PLAYABLE_FIRST` 默认 / `QUALITY_FIRST` / `DISABLED`），通过 `effectiveAutoSwitchSourceMode` 兼容旧版 `autoSwitchSource` 布尔配置。
- 解析与播控：`ScriptPlayUrlResolver` 改为按 `fallbackOrder()` 双向就近回退；`PlayUrlResolver` 新增带默认实现的 `allowFallback` 重载；`TrackResolver` 支持能播优先（含试听片段 MISMATCH 同平台继续尝试其他音质）、音质优先（两阶段：先跨平台严格偏好音质，全无再回退其他音质）和禁止换源（仅原平台双向回退）。
- UI 同步：`docs/ui-prototype/index.html` 与 `SettingsScreen.kt` 同步将「自动换源播放」改为点击弹出三选一卡片弹窗，副标题展示当前策略。
- 补充 `DefaultMusicSourceRepositoryTest`、`AutoSwitchSourcePlaybackTest` 单元测试。`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks），未安装真机。

### 2026-12-21 搜索结果点击单曲改为插入当前队列播放

- 采用方案 A：搜索结果点击单曲不再替换整份播放队列，改为调用 `AudioPlayerController.playTrackInQueue(track)`（底层 `PlaybackQueueManager.insertAndSelect`）。
- 具体行为：当前队列为空时直接入队并播放；曲目已在队列中时保留原队列顺序，更新元数据并直接定位播放；不在队列中时插入当前曲目下一位并立即播放。排行榜、推荐歌单详情与收藏分组仍保持整表替换播放。
- 补充 `PlaybackQueueManagerTest`、`DefaultAudioPlayerControllerTest`、`SearchViewModelTest` 单元测试。`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks），未安装真机。

### 2026-12-21 发现与全局搜索 H5 原型待用户确认

- 根据用户截图缩小搜索历史标签，视觉高度由 44px 改为 28px，左侧留白 9px，删除按钮宽 26px，图标 14px。仅调整 H5。

- 打开 [发现交互原型](ui-prototype/discover.html) 直接体验，实际实现位于 `index.html?preview=discover`。底栏为发现、排行榜、我的。三页均可通过标题旁的放大镜进入同一个搜索页。示例数据仅供本地演示，可试搜「周杰伦」并切换歌曲、歌单。
- UI 监工首轮退回后，已修正窄屏排序指示器、迷你条文字渐隐和搜索样例匹配，调整歌单封面并通过第二轮复审。无头 Edge 已检查桌面、412px 及 320px 窄屏，覆盖三入口返回、滚动位置、详情返回和 Esc 收起输入。
- 本轮仅改 H5，未改 Compose。待用户确认后再同步，Android 软键盘、系统返回手势与转场仍需真机验证。

### 2026-12-21 全屏播放页定时图标已同步

- 已按参考图调整 fp-sleep-timer 的闹钟轮廓、双斜杠和三点指针，并按用户要求从 21px 缩小至 18px。用户确认后已同步 XMusicIcons.Alarm 与 FullPlayerScreen，图标为 18.dp，保留 48.dp 点击区域、激活色和定时逻辑。

### 2026-12-21 准备 v1.1.4 发版检测与脚本修复

- 完成发版前全量检测，修复 `scripts/build-release.ps1` 在 Windows 下因残留常驻 Gradle Daemon 占用 `classes.dex` 文件句柄导致的 R8 构建失败（构建前自动执行 `gradlew.bat --stop`），并验证完整签名与指纹校验通过（归档 `_reference/release/XMusic-1.1.3-20261221-165128-388-arm64-v8a.apk`）。
- 已更新 `composeApp/build.gradle.kts` 无标签回退版本为 `1.1.4`（`versionCode = 10104999`），新增 `docs/releases/v1.1.4.md`，并整理工作区原子提交计划。指定 `XMUSIC_RELEASE_VERSION_NAME=1.1.4` 运行 `checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（395 tasks，Debug `output-metadata.json` 已核对为 `1.1.4` / `10104999`）。尚未执行 Git 提交、打标签或推送。

### 2026-12-21 我的页面最近播放与分组按压已同步 Compose

- 用户已确认 index.html?preview=mine。MineScreen 与 App 共用最近 10 首作为展示列表和点击播放队列，超过 10 首显示「查看全部 ›」，复用顶部试听记录入口。完整记录页和顶部总数不截断。
- 收藏分组整项可点击，圆角和按压变淡仅作用于封面。RecentPlaybackTest 覆盖 0 至 14 首，代码红线、单测、Debug 构建、原型同步与差异检查通过，未安装真机。

### 2026-12-21 我的页面入口卡片、收藏分组和最近播放空状态已同步

- 用户已确认 index.html?preview=mine-empty。MineScreen 两个入口使用无描边轻投影，收藏分组间距 12.dp，首屏露出两张半。最近播放为空时以主题色绘制唱片与声波，保留有记录时的播放操作。
- 浅色、深色与横滑末尾已在 HTML 原型核对。代码红线、单测及 Debug 构建通过，未安装真机。

### 2026-12-21 我的页面设置图标已同步 Compose

- 用户已确认六齿线框原型。XMusicIcons.Settings 与 index.html 外轮廓一致，描边 1.8，中心圆半径 3.2，两条路径均无填充。保留 MineScreen 原有主题色、点击范围与设置入口。
- 代码红线、单测、Debug 构建、原型同步脚本与差异检查通过，未安装真机。

### 2026-12-21 全屏播放默认开启氛围背景音波

- 已同步 wave-motion.html 和 CoverEffects 默认偏好，氛围背景音波开启、双线交织关闭，双线彩色渐变偏好不变。沿用现有渲染逻辑，保留已存储的动效组合。
- 新建偏好、缺少动效字段的旧配置和全部 8 种组合重建测试通过。代码红线、单测、Debug 构建、原型同步及差异检查通过，未安装真机。

### 2026-12-21 导入结果弹窗及尖角浮层已同步 Compose

- 用户已确认 HTML 原型。外部歌单、本地文件导入结果及 WebDAV 成功消息使用 XMusicResultDialog，确认后清除消息，保留恢复附带的提醒和失败时的歌单输入。导出反馈沿用原样。音源导入并激活后由 Android 显示 Toast，手动启用无冗余提示。
- 音源与曲目共用 XMusicMoreMenu。搜索、平台、歌词和更多菜单统一使用 popupDismissArea，圆角卡片外的尖角和阴影可关闭。分组列表间距 8dp，外部歌单移除额外色调抬升。
- 原型已做 Edge 无头交互检查。checkCodeGuardrails、testDebugUnitTest、:core:model:jvmTest、:composeApp:assembleDebug、原型同步脚本和 git diff --check 通过。SourceViewModelTest 共 8 项通过。未安装真机，待实机复核彩色主题和浮层边界。保留工作区其他未提交改动。

### 2026-12-21 洛雪试听列表合并到 XMusic 试听记录

- 用户选择扩容并保留原记录。历史上限改为 500，选中 default 后按原顺序置前，按平台和曲目 ID 去重。完全匹配的旧试听组同步移除，Android 同次提交历史、收藏分组和扁平收藏。导出需勾选包含试听记录。
- ✅ 13 项编解码测试、checkCodeGuardrails、testDebugUnitTest、:core:model:jvmTest、:composeApp:assembleDebug 通过。PLW110 用 `adb install -r` 覆盖安装，更新时间 13:26:44。
- ✅ 原文件真机导入，`adb shell input tap 383 888` 勾选试听记录，`adb shell input tap 753 1678` 确认。新增 7、去重 122。历史共 107 条且无重复，前 7 条 ID 顺序与样本一致，后 100 条摘要与导入前一致。旧试听组移除，其余 5 组忽略新序列化的空 lxTrialList 字段后摘要一致。截图见 build/verification/xmusic-history-count.png 和 xmusic-history-trial.png。

### 2026-12-21 洛雪内置试听列表还原

- 收藏分组记录 lxTrialList 来源。旧版通过导入分组 ID 结构和固定名称识别。导出将试听分组合并到唯一 default，用户勾选本机记录时按顺序追加去重。旧版曾改名的试听组无法自动识别。
- ✅ 11 项编解码测试及完整门禁、单测和 Debug 构建通过。PLW110 用 `adb install -r` 保留数据更新，安装时间 13:20:31。直接导出已有数据至 Download/XMusicTrialFix.lxmc，`adb pull` 对比原样本，default 的 7 条 ID 和顺序相同，其余 5 个列表与前次导出一致。
- ✅ 用户明确授权覆盖同 ID 列表并保留旧副本。洛雪 1.9.4 选择新文件，`adb shell input tap 873 1339` 确认后显示导入成功。打开我的列表首项内置试听列表，核对 7 条及顺序，旧自建副本仍在，未新增副本。截图见 build/verification/lx-trial.png。

### 2026-12-21 PLW110 真机歌单往返验证

- ✅ 安装。用 `adb devices -l` 核对单机，`adb install -r composeApp/build/outputs/apk/debug/composeApp-debug.apk` 成功，com.xmusic.app.debug 1.1.3 更新时间 13:04:26。校验官方发布包 SHA-256 后首次安装 cn.toside.music.mobile 1.9.4。
- ✅ XMusic 导入。用 `adb push` 复制样本并校验 SHA-256，使用文件选择器，`adb shell input tap 383 888` 勾选试听，`adb shell input tap 753 1678` 合并。新增 129 条，新建 3 组、合并 1 组。
- ✅ XMusic 导出。选择洛雪格式，不附带本机试听历史，导出 Download/xmusic-lx-playlist.lxmc。用 `adb pull` 读取并比对曲目 ID 多重集，原样本 129 条均包含，另有原收藏 3 条。
- ✅ 洛雪列表核验。在设置中选择导出的文件，覆盖确认被自动审批拦截，未能追溯确认操作。后续用 `android layout --flat --no-idle` 与 `adb exec-out screencap -p` 实际核对洛雪我的列表，6 组分别为 3、1、1、7、1、119 条。原试听列表以自建组保留。未授权额外存储权限，未从洛雪再导出逐条比对。播放器显示换源失败，未验证播放。

### 2026-12-21 洛雪移动版歌单双向兼容修复

- LxBackupCodec 支持 playList_v2.data 数组、allData_v2 顶层 playList、单歌单与旧对象格式。导出按移动版列表数组组织，省略空列表以避免覆盖，LocalBackupViewModel 保留已识别格式的解析错误。
- 用户原始 lx_list.lxmc 通过临时单测，解压、解析、导出、压缩再读回，4 个列表（7、2、1、119）中 129 条 Track 逐项相等，跳过 0 条。未提交样本，已清理临时测试。试听列表默认不勾选，确认导入时作为收藏分组。未在洛雪客户端实机回导。
- LxBackupCodecTest 9 项通过，checkCodeGuardrails、testDebugUnitTest、:core:model:jvmTest 和 :composeApp:assembleDebug 均通过。

### 2026-12-21 洛雪移动版歌单导入诊断

- 临时单测读取用户提供的 lx_list.lxmc，Gzip 解压正常。移动版 Backup/actions.ts 将 playList_v2.data 作为数组传给 importNewListData，XMusic 的 LxBackupCodec 强转 JsonObject 失败，误报缺少 data。仅在测试内转换为 loveList、userList、defaultList 后，4 个列表共 129 条解析成功，跳过 0 条。
- 本次仅定位，未改生产代码，未收录原文件，已移除临时测试。后续兼容数组时保留旧对象格式，并核对 allData_v2 顶层 playList 和导出结构。

### 2026-12-20 15:13 三批界面已确认并同步 Android

用户已批准最终 H5，包括叠卡爱心、试听声波、透明播放工具栏和双铃闹钟。已完成三批同步，覆盖安装 PLW110 上的 com.xmusic.app.debug 1.1.3，安装更新时间为 15:13:50。首轮真机发现深色标题对比不足，修正后重新构建、安装并复测。代码红线、单元测试、Debug 构建、原型同步及差异格式检查通过。验收范围见[界面差异清单](UI_PARITY_2026-12-20.md)。以下待确认记录为历史过程。

- H5 全屏播放顶部睡眠定时入口已从月亮换为双铃闹钟，保留原有开启高亮和定时交互。仅改原型，待确认后同步 Android。

- 2026-12-20 第二轮 H5 调整。我的收藏、试听记录改用叠卡爱心与声波图标，移除同心圈。全屏播放顶部改为透明工具栏，音源靠左，其余工具靠右。Edge 已检查浅色、深色、320px 纯黑布局和两个入口及播放工具，构建、测试和原型门禁通过。仍待用户确认，未同步 Android。

### 2026-12-20 三批界面优化待 H5 确认

- 本轮仅调整 `docs/ui-prototype/index.html` 与本交接记录。用户确认前不要同步 Android 或安装真机。
- 从「本轮优化预览」进入 8 个页面。先看图标、点击区域与危险操作确认，再看我的、收藏分组、音源、WebDAV 和显示设置，最后看热搜、队列、播放工具与错误重试。预览使用演示数据，导入与连接均为模拟。
- Edge 已检查浅色、深色和 320px 纯黑窄屏，回归分组增删改、排序和批量移除、搜索、队列、音源、导入取消、播放工具及歌词重试。代码红线、单元测试、Debug 构建及原型同步检查通过。

2026-12-20 · 只读审查 Android 页面、H5 渲染与已有 PLW110 截图，未修改界面。优先项为外部歌单解析中取消不可用（ImportPlaylistDialog.kt 第 105、135、328 行，与 H5 不同）、队列清空误触、收藏分组操作拥挤。图标重点核对换源与排序语义、链条路径、删除图标视觉尺寸、字符图标和关闭按钮。后续若实施，先更新 H5 并请用户确认。

2026-12-20 · 用户已批准 H5 并授权真机安装。同步收藏管理、备份预览、音源导入校验及错误重试样式。PLW110 覆盖安装 com.xmusic.app.debug 1.1.3 成功，更新时间 11:35:55。真机验证范围见 [差异清单](UI_PARITY_2026-12-20.md)，管理与选中截图在本地 build/phone-manage.png、build/phone-selected.png。保留原收藏，未导入脚本或覆盖备份。新增 FavoriteTrackEditTest 两项，代码红线、单测、Debug 构建和原型门禁通过。

2026-12-20 · H5 收藏管理弹窗的批量移除图标从 15px 调至 22px，保持两行等高、文字对齐。已补齐上次清单的 9 项 H5 交互，含备份预览与恢复模式、音源导入启用、播放队列、换源和缓存重试等。控制台新增「局部状态演示」，路径见 [两端差异清单](UI_PARITY_2026-12-20.md)。Edge 交互、代码门禁、单测、Debug 构建及原型检查通过。仅改 H5 和文档，待用户确认后再同步 Android。

2026-12-20 · H5 主原型 index.html 已接入「我的收藏 → 管理」，可用 ?preview=favorites 直达。排序草稿、批量移除、分组删除确认及空态已通过 Edge 交互验证。详见 [两端差异清单](UI_PARITY_2026-12-20.md)。本轮仅改原型与文档，未同步 Android，待用户确认新版样式。代码门禁、单测、Debug 构建及原型检查通过。

2026-12-20 · 为 Media3 收藏按钮增加 SLOT_OVERFLOW 回退并更新测试。checkCodeGuardrails、testDebugUnitTest、:core:model:jvmTest、:composeApp:assembleDebug 通过。PLW110 覆盖安装 1.1.3 Debug（08:58:45），通知四项齐全，展开卡片切歌、收藏切换有效。ColorOS 紧凑卡片和锁屏仍未展示收藏，临时测试 like 操作名无效，已撤回。已恢复原锁屏设置、原曲暂停及收藏状态。截图见本地 build/inspectMedia/notification.png、lock-first.png。

2026-12-20 · 只读核对 PLW110（API 37）上 1.1.2 Debug 暂停状态。通知 7800 仅有上一项、播放、下一项，媒体会话 custom actions 为空，缺少收藏。源码已配置收藏按钮，未修改功能、未安装新版或直接查看锁屏。

2026-12-19 · 已按用户后续授权核验缓存并原子推送 main、v1.1.3，远端均指向 394fbec。1 GB 档为 1,073,741,824 字节，实际淘汰器配合模拟缓存分片检查满额、预留、未知长度、动态降限与单文件超限，临时测试位于 build/Release113CacheBoundaryTest.kt。缓存策略 4 项、播放复审 42 项、边界 1 项全部通过，未真机写满磁盘。GitHub Actions 发布任务 https://github.com/tqtvjd/xmusic/actions/runs/50493194911 已触发，最终发布结果以任务页面为准。

2026-12-19 · 本地准备 v1.1.3（10103999），更新无标签回退版本和 docs/releases/v1.1.3.md。指定 1.1.3 运行 checkCodeGuardrails、testDebugUnitTest、:core:model:jvmTest、:composeApp:assembleDebug 均通过，Debug 元数据已核对。按用户要求停止本地 Release 构建，仅准备本地 main 和附注标签，暂不推送。后续获授权推送标签后由 GitHub Actions 签名打包并发布 APK、update.json。

2026-12-19 · 已按确认方案修复播放页双线交织峰顶折角。原型提取 480 点常量，Android 单色和彩色环同步为 480 点、圆角连接，按和角公式共享预计算表，保留现有逐帧刷新和波形。桌面 JVM 模拟 1008 px、755 帧，同采样点坐标误差小于 0.001 px，双线每帧坐标计算约 9.7 → 2.4 微秒，未含路径渲染。checkCodeGuardrails、testDebugUnitTest、:core:model:jvmTest、:composeApp:assembleDebug 和独立索引 commit-msg 检查通过。未提交、未装机，真机帧耗时待验证。

2026-12-19 · 播放页双线交织峰顶锯齿排查：Android 每圈 180 点折线，HTML 原型为 480 点且圆角连接。按展开宽度 1008 px 模拟，两种采样下峰顶相对弦中点的最大径向偏差约 2.77 / 0.39 px。建议先对齐原型采样数与圆角，再真机复核。本次仅诊断，保留已有逐帧改动，未改 UI、未构建或装机。

2026-12-19 · 恢复播放页双线交织光环与氛围背景音波动画：按用户要求回退到降帧前（`ae88feb`）的逐帧渲染实现，移除 [XMusicPlaybackWave.android.kt](../core/designsystem/src/androidMain/kotlin/com/xmusic/core/designsystem/component/XMusicPlaybackWave.android.kt) 中背景 30fps / 前景 45fps 的限帧常量与阈值判断，恢复每个 vsync 按真实帧间隔推进相位（单帧上限 50ms），仅保留 `LocalPlaybackWaveVisible` 可见性门控。门禁 `checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过。未提交、未装机。

2026-12-19 · 清理拆分审查剩余 P3：`SystemResumeDelivery.Host` 新增轻量 `requestId()`，`finally` 不再构造完整 `facts()` 并修正 KDoc；`LoadRequest.reload` 显式提供 `preserveSwitchedFlag` 参数（默认 false，与现有调用一致）；补强测试——`Ignore` 守卫用例改为去掉守卫即会误重建的输入，新增「重试后资源失效重载恢复为允许缓存兜底」与「撤销目标删除后先按最新队列重选再询问自然结束监听」两项控制器回归。门禁 `checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过。未提交、未装机。

2026-12-19 · 拆分提交 `d654f68` 的对抗式审查修复：`commitReady` 重载请求恢复为不继承 `onlineOnly/alternativesOnly`（缓存交付失败重载显式 `retried=false`），与旧实现一致；撤销目标重选时恢复先 `nextIndex` 后回调 `onNaturalTrackEnded` 的顺序；系统恢复进度按原逻辑钳制非负。门禁 `checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过；PLW110 覆盖安装 `com.xmusic.app.debug` 成功（`lastUpdateTime=2026-12-19 19:17:43`，`versionName=1.1.2`）。

2026-12-19 · 控制器拆分后的第二轮收敛（纯重构，行为不变；未提交、未装机）：
1. **会话状态只读化**：[PlaybackSessionState.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/PlaybackSessionState.kt) 全部字段改为 `private set`，控制器原有 37 处直接赋值全部改为命名意图方法（用户意图 `requestPlay/requestPause/requestResume/requestSeek`、装载与交付 `beginLoad/beginSourceSwitch/bindEngine/markDelivery/...`、场景迁移 `abortLoad/endPlayback/adoptRestoredPosition/acceptSystemResume/...`，含原有方法共 37 个）。`beginLoad` 增加起始位置与失败回退断点两个参数。
2. **切项决策纯函数化**：`EngineItemChangeInput` 去掉 `entryIdAt/nextIndex` 两个 lambda 与 `queueSize`，改由控制器预先算好 `planIndex/revokedIndex`；`mediaId/activeEngineMediaId/transitioned` 收敛为 `leftCurrentItem/transitioned` 两个布尔值（14 个入参）。撤销目标已删除时返回 `Rebuild(followQueue = true)`，由控制器读取队列选下一项，保证随机模式不多消耗随机数。
3. **系统恢复接口收窄**：`SystemResumeDelivery.Host` 由 13 个成员减为 8 个，5 个事实读取合并为 `facts(): SystemResumeFacts`，上下文比对与可交付校验放在 `SystemResumeFacts.belongsTo/canDeliver`。
4. **控制器去重**：`loadAndPlayCurrentTrack` 内三处重复的 `LoadRequest` 重建统一为 `LoadRequest.reload(...)`；`setPreferredQuality` 两个相同的重建分支合并；主文件非空行由约 1235 行降至 1189 行。
5. **验证**：`PlaybackDecompositionTest` 8 项改为经意图方法构造状态；强制重跑门禁 `checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 通过（`BUILD SUCCESSFUL in 1m 18s`，395 个任务，`core:player` 203 项用例零失败）；第二轮独立用例 19/19 通过（证据 `docs/playback-reaudit/converge-*`）。
6. **未下沉部分**：`loadAndPlayCurrentTrack`、失败恢复与回滚仍留在控制器，它们同时联动解析器、恢复策略、预置、引擎与界面状态，下沉需要十余个回调的协作者，收益为负，暂不处理。会话状态类因新增意图方法由约 95 行增至 342 行（含中文 KDoc）。

2026-12-19 · 接手完成 `DefaultAudioPlayerController.kt` 拆分（行为不变，主文件由约 1396 行降至 1239 行，新增 4 个职责单一的 internal 文件）：
1. **状态收拢**：[PlaybackSessionState.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/PlaybackSessionState.kt) 补齐 `resetIdle()`、`beginLoad()`、`commitPrepared()`、`invalidateActive()` 命名迁移并接入控制器；统一清空队列/移除末项的重置路径，修复恢复期间删空队列后新曲目沿用旧断点的问题，补充回归「恢复期间删空队列后新加入的曲目不沿用旧断点」。
2. **引擎状态归约**：新增 [EngineStateReducer.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/EngineStateReducer.kt)，`reduceEngineState(current, engine, session, hasCurrentTrack)` 返回新状态与断点消费标记，不挂起、不触碰引擎。
3. **装载结构化**：`loadAndPlayCurrentTrack` 的 9 个参数收拢为 `LoadRequest`，解析回调拆成 `onResolveFailed(req, failure)` 与 `commitReady(req, ready)`。
4. **系统恢复交付**：新增 [SystemResumeDelivery.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/SystemResumeDelivery.kt)，持有查询任务、交付令牌、交付超时、结束断点四个字段；接受交付与拒绝回退通过 `Host` 回调交回控制器写状态。
5. **切项决策**：新增 [EngineItemChange.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/EngineItemChange.kt)，`decideEngineItemChange` 返回 `Ignore / Rebuild / StopAfterCurrent / Enter`，控制器只负责执行副作用。
6. **单测与门禁**：新增 [PlaybackDecompositionTest.kt](../core/player/src/commonTest/kotlin/com/xmusic/core/player/PlaybackDecompositionTest.kt) 8 项纯函数用例；`checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（`BUILD SUCCESSFUL in 22s`）。未提交、未装机。

2026-12-19 · 修复 N-02（P3）：预置计划记录解析音质，切项等待期间切换音质按新音质重建，切入或采用撤销预置项前校验音质并忽略旧预置回调；补充正式回归「预置等待期间切换音质后按新音质重建并忽略旧预置回调」。门禁 `checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（`BUILD SUCCESSFUL in 12s`）。未提交、未装机。
2026-12-19 · 将 `RecoveryPolicy.MAX_AUTO_SKIPS_IN_A_ROW` 由 2 调整为 3（连续跳过 3 首后第 4 首失败停留并提示），同步更新 `PlaybackReauditTest` 两项回归、`docs/playback-reaudit/PlaybackReauditRound2Test.kt` 的 N14 断言与 `PLAYBACK_RECTIFICATION_REAUDIT.md` 中的上限描述。门禁 `checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug` 全部通过（`BUILD SUCCESSFUL in 12s`）。未提交、未装机。
2026-12-19 · 第二轮独立复审并修复 N-01，见 [复审报告 §8](PLAYBACK_RECTIFICATION_REAUDIT.md)。复审新增 19 项独立用例（`docs/playback-reaudit/PlaybackReauditRound2Test.kt`），确认 2 项缺陷：N-01（P2）请求超时被当作单曲失败且无连续失败上限，会遍历整张队列；N-02（P3）预置等待期间切换音质后切入旧音质预置项。N-01 已修复：`RecoveryPolicy.mayAdvance` 新增连续自动跳过上限（已失败 2 首后第三首失败停留并提示，成功起播或用户主动操作后计数清空），并补充正式回归 2 项。强制重跑门禁 `BUILD SUCCESSFUL in 1m 17s`，全量 JUnit 479 次执行零失败；`PlaybackReauditTest` 41 项通过。N-02 未修复。未提交、未装机。
2026-12-19 · 独立复审复验更新，见 [复审报告 §0](PLAYBACK_RECTIFICATION_REAUDIT.md) 与 `docs/playback-reaudit/`。当前工作区（含 R6/R6.1 整改与原有省电线）强制重跑门禁 `BUILD SUCCESSFUL in 1m 46s`，全量 JUnit 477 次执行零失败、零错误、零跳过；正式 `PlaybackReauditTest` 39 项与 `PlaybackAuditTest` 35 项全部通过，历史 28 项断言比对 DIFF=0。首次复审 7 项反例与 S-01/S-02/S-03/S-05/S-06 均已修复，S-04 有界队列缓解但原生中断仍为残余风险。R6.1 整源维护分类、PLW110 控制中心连切已由正式用例与真机记录复核。其他机型、标准包真实公网慢网、普通后台回收通用复现、系统媒体入口、蓝牙焦点与音频卸载联调仍待验证。仅复验与更新文档，未改业务代码、未提交、未装机。

2026-12-19 · [R6.1 专项整改与真机回归](PLAYBACK_R61.md) 完成。PLW110 API 37 控制中心在缓冲时拦截下一首，已针对已装载且可切歌的目标延后系统播放意图，卡片等待时可显示播放图标。两轮各三次均送达。整源维护停止回退及自动跳曲，原音源实测 77 秒未推进。强制重跑门禁和 477 次测试通过。原包保留数据覆盖安装，14:47:41 更新，设备 APK 哈希一致。原音源、自动换源已恢复，测试脚本和转发已移除，未提交。普通后台回收仍未验证。

2026-12-19 · [R6 真机验收](PLAYBACK_R6_DEVICE.md) 部分通过。PLW110 原包 com.xmusic.app.debug 保留数据覆盖安装，14:29:23 已恢复标准 APK 并核对设备哈希，原音源、开关和桌面已恢复。上滑退出后组件续播成功，强停后先打开应用再播放。临时同包名在线绕缓存构建验证慢响应与自动换源两种顺序。控制中心两轮各点三次仅观察到两次目标变化，直接系统命令三次均生效。原音源维护时一次切歌连续跳过多首。待复核上述差异、普通回收和标准包公网慢网。未保留本轮业务源码改动，未提交。

2026-12-19 · [R6 播放稳定性整改](PLAYBACK_R6.md) 离线验收通过。按会话事件顺序区分预置撤销与已切入播放，修复切项定位、循环复用、回滚提示、断点计分和起播超时，处理复审静态风险。正式复审 37 项、原回归 35 项均通过。强制重跑三项门禁成功，JUnit 共 472 次执行，零失败、错误和跳过。工作区保留原有音频卸载改动，未提交、未装机。下一步待授权做真机验收。

2026-12-19 · 复核播放复审结论。对照归档 XML、用例、控制器与设计约定，建议优先修复 P01 定位归零。P02 需按会话收到开关和切项的先后分别验证，P07 需拆开两个回滚场景，P08 需核实入口如何展示失败回执。仅评估，未改业务代码、未重跑门禁或装机。

2026-12-19 · 播放整改独立复审完成，见 [复审报告与证据](PLAYBACK_RECTIFICATION_REAUDIT.md)（`docs/playback-reaudit/`）。标准门禁、394 项单测与 Debug 构建通过，历史 28 项断言未弱化。独立 26 项复审用例 19 通过、7 项反例失败：预置切换等待期间定位被回调归零、关闭自动换源后已追加替代项仍被自然切入、多曲单曲循环与接管会话后重复解析、不可覆盖断点候选漏计分、换源失败回滚后错误提示被引擎回调清空、25 秒起播时限打断重试且无失败提示。另有自动换源后封面元数据更新被忽略等静态风险。仅离线审查，未改业务代码、未提交、未装机；真机与系统界面项仍待授权验证。

2026-12-19 · R5 离线部分完成。按窗口追踪多次预置撤销，播完保留末尾、显式重播从零开始，脚本切换阻止旧链接交付，缓存读取超时回退。原 28 项加 7 项补充回归通过。真机验收仍待授权。 标准门禁、单测和 Debug 构建通过，未装机。

2026-12-19 · R4 三端共用操作能力与明确回执，系统装载前校验交付权，预置失联回退重建。清理旧缓存和桌面计时路径。第 5 项涉及设备的部分继续待授权。 标准门禁、单测和 Debug 构建通过，未装机。

2026-12-19 · R3 正式接入全部 28 个复现场景，预置结果与引擎追加分离，按条目、脚本及插件有效性接管。自动开关按边沿处理，计分区分失败、未命中和取消。 标准门禁、单测和 Debug 构建通过，未装机。

2026-12-19 · R2 快照兼容稳定条目标识，按实际播放记录随机历史，队列优先提交选择，恢复可取消，Media3 回调校验连接与装载。已接入 23 条复审用例。 标准门禁、单测和 Debug 构建通过，未装机。

2026-12-19 · R1 正式接入 11 条审查用例。解码重试保留指定平台和可回退资源，熔断无候选时探测原平台，独立计时并保留时长异常。 标准门禁、单测和 Debug 构建通过，未装机。

播放重构复审 · [报告和复现用例](PLAYBACK_POST_REFACTOR_AUDIT.md)。ea9760c 原有 393 项及构建通过，独立副本增补 28 项有 22 项未达预期。对比 9677e09 有两项由通过变为失败，分别为手选来源解码出错后第三平台抢占、熔断且无候选时零请求失败。另有未消费预置、恢复暂停、旧进度、重复结束和失败归类等缺口。建议先约束来源与失败决策，再统一会话身份、恢复和插件版本。仅审查，未修改业务源码、未装机、未提交。

2026-12-18 · P5 通知先投影目标，桌面等待时可继续切歌。系统恢复共用解析器，前台可接管预置查询。复验系统面板、焦点、冷恢复与无缝切歌仍需真机授权。 标准门禁、单测和 Debug 构建通过，未装机。

2026-12-18 · P4 按平台并发回传候选，关闭自动换源取消旧候选并隔离评分。四组开关、重试、随机失败去重及全部基线已启用。 标准门禁、单测和 Debug 构建通过，未装机。

2026-12-18 · P3 前台与预置共用 TrackResolver，Android 从缓存分片探测实际时长。自动换源保持原条目，手动失败回到旧音频，单路取消能收敛。 标准门禁、单测和 Debug 构建通过，未装机。

2026-12-18 · P2 下一项单独规划和确认，预置不修改队列，睡眠定时撤销衔接。覆盖四模式首中尾及停止开关共 24 组。 标准门禁、单测和 Debug 构建通过，未装机。

2026-12-18 · P1 主线程收件箱隔离同步重入，恢复确认区分未起播，启用定位、音质、暂停三项契约。系统媒体投影与剩余异步分支随 P3、P5 收口。 标准门禁、单测和 Debug 构建通过，未装机。

2026-12-18 · P0 引擎操作记录与虚拟时间用例已入库，首次执行 102 项中七项复现，临时隔离 P1 至 P4 已知偏差，不以错误行为为通过条件。 标准门禁、单测和 Debug 构建通过，未装机。

2026-12-18 · 用户确认局部消息驱动混合架构，按 P0 至 P5 分阶段实施并独立验证提交，暂不装机。

2026-12-18 · [播放重构设计第 2.4 节](PLAYBACK_REFACTOR_DESIGN.md#24-消息驱动的范围与取舍)补充消息驱动评估。建议单会话串行处理控制命令与异步结果，纯策略直接调用，展示观察只读状态。P0/P1 先处理恢复回执、插队结果与睡眠停止的同步语义。仅更新设计与交接，未改应用代码。

2026-12-18 · 用户确认完整播放流程及四项补充规则。已交付[架构图](PLAYBACK_ARCHITECTURE.svg)和[播放重构设计评审稿](PLAYBACK_REFACTOR_DESIGN.md)，包含会话单一写入、两个可独立热插拔的策略、入口与引擎调度、P0–P5 迁移及验收。设计建议沿用智能跳过只管时长异常的现有开关含义，普通播放失败按已确认流程先重试再跳过。仅修改文档，未改代码、未安装、未实施重构。

2026-12-18 · [播放全流程产品评审稿](ui-prototype/playback-lifecycle.html)及[总图](ui-prototype/playback-lifecycle.png)已与[三入口切歌演示](ui-prototype/playback-product-flow.html)互链。新增起播、冷恢复、四模式、缓存时长差 ≥30 秒重载、并行首个合格胜出、换源保留位置、预加载、重试后跳过及播完保留画面。原型 24 种模式组合及临界时长在 390、810 宽度验证通过。未知时长、取消计分、手动失败与重试次数为建议，详见评审页。先确认产品逻辑，再设计重构框架。未改应用、未装机。

2026-12-18 · [播放产品流程图和三入口演示](ui-prototype/playback-product-flow.html)。用户确认问题是通知栏点下一首后歌名封面滞后。迷你播放器、通知栏和桌面小组件应立即呈现目标曲目，加载中主按钮只显示等待，仍能切歌。纠正此前设想，等待中点击主按钮不触发暂停或取消。原型已通过桌面与窄屏跨入口连切、迟到结果、封面占位、续播、失败重试和预加载命中演示检查。其余规则待产品评审，未设计新框架、修改应用或装机。

2026-12-18 · 已单独提交播放归零修复 `9677e09`，未包含并行的省电工作。[播放架构审查](PLAYBACK_ARCHITECTURE_REVIEW.md)记录 7 个离线复现问题，含换源后误续播、无目标卡加载、单曲循环预置改写当前曲目及解析期间定位丢失。仅审查，未重构。临时用例和 XML 在本机忽略目录 `.gradle/player-review/`，运行 `.\gradlew.bat -I .gradle/player-review/audit.gradle :core:player:testDebugUnitTest --tests '*PlaybackAuditTest*' --no-configuration-cache` 可复现。移除临时测试注入后的标准门禁、全量单测和 Debug 构建通过，未装机。

2026-12-18 · PLW110 息屏外放只读对照。XMusic Debug、小云音乐、小汽音乐、系统音乐的 40–44 秒样本均为 44.1 kHz MIXER，OplusAudioX 启用，均出现 AudioMix，仅小汽未观察到独立应用播放锁。单核 CPU 占比分别为 21.66%、27.53%、37.44%、32.53%。不同曲目、USB 供电，不能据此排名耗电。测试后已暂停，未改代码或系统设置。

2026-12-18 · [Media3 归零链路复核](MEDIA3_TRANSITION_ANALYSIS.md)。核对 1.11.1 源码与 AAR，离线执行控制器判断分支，证实历史跳转索引 1 与本地预测 0 可产生同曲 AUTO 或 SEEK，旧业务层重新预置形成循环。补齐队列改动与真实切歌竞争、手动切歌目标校验、同 ID 循环缓冲归零保护。新增 4 项回归，8 类门禁、全量单测与 Debug 构建通过。未装机，录屏具体触发原因及耗时分布仍缺同期日志。

2026-12-18 · PLW110 扬声器模式下系统音效选择禁用，切换模式未使 OplusAudioX 停用。已复核恢复 OReality 智能模式，调试版后台 44.1 kHz 输出仍为 MIXER，播放已暂停。仅有扬声器且 USB 在供电，无法获得关闭音效后的放电对照。未绕过系统限制。

2026-12-18 · 录屏 344 帧中，2.395、5.109、7.838 秒处歌词和进度一起归零，持续约 103、385、152 毫秒。离线注入当前项重复回调，旧控制器将 116000 毫秒断点写成 0。已按 Media3 窗口索引和业务预置目标校验切项，采用引擎实际进度，手动无缝切歌保持轮询。新增重复通知、睡眠定时、主动归零、单曲循环和切项判定回归，8 类门禁、全量单测和 Debug 构建通过。原录屏缺同步日志，尚不能确认当时具体回调原因。按用户要求仅离线验证，未安装或播放。

2026-12-18 · PLW110 卸载排查确认当前系统音效限制。独立于应用直接查询 Android，MP3/AAC-LC、44.1/48 kHz、双声道、媒体用途下音乐和未指定内容类型共八组均为 direct=4、offload=false。音频策略日志明确指出会话 0 的 OplusAudioX 已启用且不可卸载，Master mono 关闭。未修改播放策略、系统音效或绕过检测，设备临时查询包已移除。未验证关闭该音效后是否还有其他限制。

2026-12-18 · 已完成 1 倍速原调取消强制变速要求、变速时恢复能力检查，保留无缝检测和会话熔断，加入 XMusicOffload 输出初始化、格式能力、卸载与休眠诊断。架构门禁、单测（含卸载 5 项）、Debug 构建及 Release Kotlin 编译通过。PLW110 调试版 22:23:36 覆盖安装，开启省电播放、1 倍速外放 MP3 44.1 kHz，Media3 报告当前格式与输出组合不支持卸载及无缝，初始化卸载为 false，息屏仍为 MIXER。上下曲与暂停正常，保留开关开启。未验证其他路由或实际卸载下的节电收益。

2026-12-18 · PLW110 无线 ADB 断电息屏对照，同一首 MP3 外放，开启、关闭、关闭三组均为 MIXER，单核占比 20.96%、20.93%、20.33%，整机平均采样电流 182、252、191 mA。未观察到卸载，无法归因节电。按用户要求中止第四组并暂停，省电播放保留开启。

2026-12-18 · 已按确认的 H5 在「音源与播放」接入省电播放。PlaybackPreferences.audioOffload 默认关闭，随播放偏好持久化。Debug 与 Release 统一由服务观察偏好，API 33+ 交给 Media3 判断能力，卸载错误仍原地回退，同一会话切换开关不重置熔断。原型同步脚本、架构门禁、单测、Debug 构建、Release Kotlin 编译通过。PLW110 调试版覆盖安装成功（18:07:40），开与关分别重启进程核实，播放中切换保持曲目与进度，桌面后台上下曲和暂停通过。结束时关闭开关并暂停。未安装正式版，未确认真实硬件卸载命中及长时节电效果。

2026-12-18 · 仅 H5 原型新增「设置 → 音源与播放 → 省电播放」，位于偏好音质下方，默认关闭。通过 `?preview=audio-offload` 直达，浏览器已验证开关双向切换和两行副标题显示。等待用户确认后再接入 Android，当前未改变播放器行为。

2026-12-18 · AudioOffloadSession 按播放器实例管理卸载。仅可调试包 API 33+ 请求，由 Media3 按格式、倍速、无缝能力及输出变化选轨，正式版默认关闭。当前卸载初始化或写入错误仅熔断一次，在会话监听前关闭卸载，仍是当前错误和同一媒体项时原地 prepare，不主动播放或换源。3 项新增单测及全量构建门禁通过。PLW110 临时包模拟 5003、5004，分别从 73.36 秒和 82.24 秒附近继续。已移除注入，最终调试包 17:52:45 覆盖安装成功，桌面后台前后切歌、暂停恢复正常，结束已暂停。未验证真实 DSP 命中、蓝牙路由变化、长时息屏及跨机型效果。

2026-12-18 · 复核 Media3 1.11.1 卸载兼容性。选轨时由框架检查格式、倍速和适用的无缝能力，框架可尝试恢复部分可恢复错误。应用尚无卸载专属的会话禁用和原位置重试，不能承诺所有运行时错误自动回退。本轮仅复核，未修改播放代码。

2026-12-18 · 后台播放节电。XMusicPlaybackService 在 Android 12+ 使用 LOCAL 唤醒模式，旧版保留 NETWORK。音频卸载要求支持倍速及适用的无缝衔接，网络缓冲上限改为 90 秒，保留最低缓冲、起播和恢复阈值。Media3AudioPlayerEngine 默认关闭界面轮询，由 Activity 启动时开启。架构门禁、单测和调试构建通过。PLW110 覆盖安装调试版成功（17:32:47），桌面后台恢复、上下曲、暂停正常，播放时未见原 Wi-Fi 锁，暂停后 CPU 锁释放。系统播放键曾命中正式版，已暂停，两版现均暂停。USB 供电下短测，未确认硬件卸载命中，待验证长时息屏、弱网、蓝牙和自然连播功耗。

2026-12-18 · 准备并发布 `v1.1.2`（`versionCode = 10102999`）：更新 [composeApp/build.gradle.kts](../composeApp/build.gradle.kts) 默认版本号为 `1.1.2`，新增 [docs/releases/v1.1.2.md](releases/v1.1.2.md)（涵盖全局搜索热搜榜与实时联想词、单一播放通道架构与切歌封面/进度条修复、持续播放功耗与发热专项治理、许可协议 `v1.1` 与文档社群入口），完成全量门禁、原子提交并推送 `main` 与 `v1.1.2` 标签触发 GitHub Release。

2026-12-18 · 后台播放耗电咨询。静态核对进度轮询与唤醒模式，建议真机分组验证 `WAKE_MODE_LOCAL`、音频卸载及无界面冷启动时的轮询状态。仅补充交接记录，未修改播放逻辑，未实测功耗。

2026-12-18 · 完成持续播放功耗与发热专项治理（退后台零轮询/零 UI 更新、动画限帧与遮挡停帧、移除定时落盘并改为异步合并落盘、预加载节流，零视觉变化）：
1. **退后台彻底停帧与停 UI 更新（`core:player`、`composeApp`）**：[AudioPlayerEngine.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/AudioPlayerEngine.kt) 与 [Media3AudioPlayerEngine.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/Media3AudioPlayerEngine.kt) 新增 `setUiForeground(Boolean)`，[MainActivity.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/MainActivity.kt) 在 `onStart/onStop` 联动驱动：退后台立刻停止 500ms `progressPollingJob` 与所有动画，[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt) 同步暂停 `playerViewModel.state` 收集（退后台零 UI 重组），回前台立即 `syncPlayerState()` 并同步一次状态后恢复。
2. **波形动画限帧与不可见底层停帧（`core:designsystem`、`feature:player`）**：[XMusicTrackRow.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/XMusicTrackRow.kt) 新增 `LocalPlaybackWaveVisible`；[XMusicPlaybackWave.android.kt](../core/designsystem/src/androidMain/kotlin/com/xmusic/core/designsystem/component/XMusicPlaybackWave.android.kt) 接入可见性门控并限帧（背景波浪 30fps、光环/列表波形 ~45fps）；[PlayerTransitionHost.android.kt](../feature/player/src/androidMain/kotlin/com/xmusic/feature/player/PlayerTransitionHost.android.kt) 在全屏播放页展开时暂停底层 `home` 的音波动效，并将黑胶旋转限帧为迷你态 30fps / 全屏态 60fps。
3. **移除定时落盘、异步合并持久化与预加载节流（`core:player`、`composeApp`）**：[DefaultAudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt) 移除播放中 5 秒定时落盘（仅在队列/播放状态显式变化时落盘），新增 `prefetchDelayMs` 并在 [AppModule.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/di/AppModule.kt) 装配为 `2.5s` 延迟（后台预加载收紧为最多 2 候补且仅第 1 顺位跨平台换源），快照落盘通过 `Channel.CONFLATED` 移至后台串行协程；[AndroidAudioDurationProber.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/AndroidAudioDurationProber.kt) 在进入 `setDataSource` 前检查取消/中断标记。
4. **全量门禁**：`.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（未提交 Git）。

2026-12-18 · 落地「单一播放通道」架构重构，根治切歌期间迷你播放器封面反复跳变与播放进度条拉扯问题（纯内核与状态层改动，零 UI 样式变动）：
1. **单一播放通道与唯一引擎出口（`core:player`）**：[DefaultAudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt) 新增唯一底层起播出口 `dispatchToEngine(sessionId, ...)`（凭 `requestId` 令牌放行）；切不同曲目与试听自动换源前立即 `engine.clearUpcoming()` + `engine.pause()` 隔离旧状态；`engineState.collect` 强校验 `mediaId` 丢弃旧曲目残留回调；`handleEngineMediaItemChanged` 在主动切歌解析期（`isResolving`）屏蔽旧队列自动切项，生效时同步递增 `requestId` 并取消在途解析。
2. **Media3 引擎执行闸口（`core:player`）**：[Media3AudioPlayerEngine.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/Media3AudioPlayerEngine.kt) 维护 `expectedMediaId` 并在 `prepareTrack` / `playNextInPlaylist` 入口递增 `commandGeneration`、立即 `stopProgressPolling()`；`syncPlayerState()` 严格过滤非目标曲目的轮询状态，且仅在同一 `mediaId` 缓冲时保留进度，杜绝跨歌进度污染。
3. **封面稳态（`core:player`、`feature:player`）**：[DefaultAudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt) 自动换源合并曲目时优先保留原曲已有封面；[PlayerViewModel.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerViewModel.kt) 在自动换源继承刚解析的封面时直接复用、避免二次重拉闪烁。
4. **静态门禁与单测验证**：[build.gradle.kts](../build.gradle.kts) `checkCodeGuardrails` 新增第 8 类「单一播放通道出口红线」；[AutoSwitchSourcePlaybackTest.kt](../core/player/src/commonTest/kotlin/com/xmusic/core/player/AutoSwitchSourcePlaybackTest.kt) 新增 3 项回归（自动换源保留原封面、旧进度与预置切项拦截、连续快切乱序返回仅起播最终目标）；全量 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（未提交 Git）。

2026-12-18 · 中英文 README 顶部导航下方已同步 Telegram 技术交流社群入口。链接和说明使用各自语言的 HTML 文本，仅共用 [Telegram 小图标](assets/telegram.svg)。
已用本地 Edge 渲染两版导航与社群区块，在 820 像素宽的浅色预览中，图标与链接均正常显示，两版说明均为单行。

2026-12-18 · 根据 [logo.svg](assets/logo.svg) 导出 [logo.png](assets/logo.png)，已核对 256×256 尺寸和透明圆角。仅新增文档图标，未改动应用资源。

2026-12-18 · 完成 P0 第一梯队收口：全局搜索「热搜词 + 实时联想词（Suggest）」全链路落地（H5 原型确认 → KMP 元数据层 → Compose UI → 单测与全量门禁通过）：
1. **模型与公开元数据适配（`core:model`、`core:source`）**：新增 [SearchHotKeyword.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/SearchHotKeyword.kt) 与 [SearchDiscoveryParser.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/SearchDiscoveryParser.kt)；扩展 [MusicMetadataProvider.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/MusicMetadataProvider.kt) 与 [MusicSourceRepository.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/MusicSourceRepository.kt)，在 KW/WY/TX/KG 四个元数据适配器中接入公开热搜与实时联想接口；[DefaultMusicSourceRepository.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/DefaultMusicSourceRepository.kt) 实现 30 分钟热搜内存缓存（`Mutex` 保护）、单平台不支持自动回退与聚合并发合并去重（超时 3.5s/2.2s）。
2. **UI 原型、状态与 Compose 同步（`docs/ui-prototype`、`core:designsystem`、`feature:search`、`composeApp`）**：按已确认的 [index.html](ui-prototype/index.html) 同步落地 [XMusicIcons.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/icon/XMusicIcons.kt)（新增 `NorthWest` / `Refresh`）、[SearchUiState.kt](../feature/search/src/commonMain/kotlin/com/xmusic/feature/search/SearchUiState.kt)、[SearchViewModel.kt](../feature/search/src/commonMain/kotlin/com/xmusic/feature/search/SearchViewModel.kt)（220ms 防抖实时联想、平台切换联动与「换一批」轮换）、[SearchScreen.kt](../feature/search/src/commonMain/kotlin/com/xmusic/feature/search/SearchScreen.kt)（紧凑胶囊流搜索历史、双列序号热门搜索榜、命中高亮实时联想列表与 `↖` 填入编辑）及 [App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt) 接线。
3. **单测与门禁**：新增 [SearchDiscoveryParserTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/SearchDiscoveryParserTest.kt) 并扩展 [SearchViewModelTest.kt](../feature/search/src/commonTest/kotlin/com/xmusic/feature/search/SearchViewModelTest.kt)；全量 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（未提交 Git）。下一步按路线图切入 P1 第 1 步「歌词生态进阶」。

2026-12-18 · 参照现有 H5 双列歌单首页生成羊年春节主题静态效果图，已在会话中展示，待确认。未修改 H5 或应用代码。

2026-12-18 · 按 Bugly 合规指南升级许可协议至 `v1.1` 并补齐非隐私设备/ROM 诊断信息：
1. **许可协议同步升级至 `v1.1`（`VERSION = 2`）**：同步更新 [docs/ui-prototype/index.html](ui-prototype/index.html)、[docs/COMPLIANCE.md](COMPLIANCE.md) 与 [AgreementDocument.kt](../feature/settings/src/commonMain/kotlin/com/xmusic/feature/settings/AgreementDocument.kt)，在「六、隐私与本地数据」中透明披露同意协议后接入腾讯 Bugly SDK 进行脱敏崩溃分析的用途与采集范围，不采集 IMEI/定位/通讯录等敏感信息。
2. **非隐私诊断字段增强**：[BuglyCrashReporter.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/diagnostics/BuglyCrashReporter.kt) 升级设备型号为「厂商 + 型号」，新增纯本地随机匿名安装 UUID（卸载即重置，通过 `setDeviceID`/`setDeviceId` 上报以准确统计影响设备数），并在崩溃回调附随 `os_version`、`rom_display` 及 `battery_opt_ignored`（电池优化白名单状态）。
3. **门禁验证**：全量 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（未提交 Git）。

2026-12-18 · 完成 `v1.1.1` 发版准备（版本说明、默认版本号与全量门禁均已就绪，待确认提交并推送 `v1.1.1` 标签触发 GitHub Release）：
1. 更新 [composeApp/build.gradle.kts](../composeApp/build.gradle.kts) 无标签默认版本号为 `1.1.1`；
2. 新增 [docs/releases/v1.1.1.md](releases/v1.1.1.md) 发布说明（涵盖后台播放稳定性加固与 Media3 `1.11.1`、厂商岛通知适配、换源弹窗与顶栏极简单选重构、可插拔崩溃诊断上报与 CI 符号表自动上传）；
3. 全量门禁 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（未提交 Git，待确认后执行提交与 `v1.1.1` 推送）。

2026-12-18 · 对比 `_reference/release` 四份 arm64-v8a APK（按 ZIP 内实际占用统计）。12/14 14:04 至 12/18 10:30 尚无 Bugly，增加 411,091 字节，其中 DEX 增加 241,274 字节、QuickJS 增加 139,984 字节，绝大部分增量在 12/17 已出现。12/18 12:34 再增加 414,932 字节，含 Bugly 原生库 195,200 字节及 DEX 净增 206,561 字节。缺少匹配的旧版 R8 映射，未按功能分摊 DEX。仅分析现有产物并更新交接，未改源码、未重新构建。

2026-12-18 · 落地可插拔崩溃与诊断上报架构并接入腾讯 Bugly `4.1.9.7`（纯内核与 DI 装配，零 UI 改动，协议同意后延迟初始化）：
1. **跨平台插件契约（`core:model`）**：新增 [CrashReporter.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/CrashReporter.kt)（`CrashReporter` 接口、`NoOpCrashReporter` 空实现与支持多插件并行/幂等初始化/单插件故障隔离的 `CompositeCrashReporter`）及纯 JVM 单测 [CompositeCrashReporterTest.kt](../core/model/src/commonTest/kotlin/com/xmusic/core/model/CompositeCrashReporterTest.kt)。未来切换 Sentry / Cloudflare Worker 只需新增实现并在 `AndroidAppModule` 替换插件列表，业务代码零改动。
2. **Bugly `4.1.9.7` 插件适配器、机型采集与构建注入（`composeApp`）**：[libs.versions.toml](../gradle/libs.versions.toml) 登记 `bugly = "4.1.9.7"`（实测 `arm64-v8a/libBugly_Native.so` 为 `0x10000` 64 KB 对齐，满足 Release 16 KB 要求）；[composeApp/build.gradle.kts](../composeApp/build.gradle.kts) 开启 `buildConfig = true`，从环境变量 `XMUSIC_BUGLY_APP_ID` 或 `local.properties` 的 `xmusic.bugly.appId` 安全注入 `BuildConfig.BUGLY_APP_ID`（未配置自动静默降级）；[proguard-rules.pro](../composeApp/proguard-rules.pro) 补充 Bugly 最小化 `-keep` 规则；新增 [BuglyCrashReporter.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/diagnostics/BuglyCrashReporter.kt)（自动脱敏面包屑、调用 `CrashReport.setDeviceModel(appContext, Build.MODEL)` 上报机型并附随播放状态上下文）。
3. **合规门禁与全链路接入**：[AndroidAppModule.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/di/AndroidAppModule.kt) 装配 `CompositeCrashReporter(listOf(BuglyCrashReporter(...)))` 并接入 `AndroidAppLogger`（W/E 级日志记录脱敏面包屑，非取消异常自动上报非致命错误）；[XMusicApplication.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/XMusicApplication.kt) 与 [App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt) 严格在用户同意 `AgreementDocument.VERSION` 协议后才触发 `crashReporter.initialize()`，并异步写入 Android 11+ 最近一次 `last_process_exit` 上下文；同步补齐 [XMusicPlaybackService.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/XMusicPlaybackService.kt)（前台服务受限/通知异常/协程异常）、[NotificationArtworkBitmapLoader.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/NotificationArtworkBitmapLoader.kt)（封面解码 OOM 与运行时异常）及 [PlaybackWidgetProvider.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/widget/PlaybackWidgetProvider.kt)（小组件启动前台服务受限与 Binder IPC 异常）的非致命上报。
4. **CI 符号表归档与可插拔上传**：[.github/workflows/release.yml](../.github/workflows/release.yml) 透传 `XMUSIC_BUGLY_APP_ID`、将 `mapping.txt` 归档为 90 天 Actions 私有产物，并新增 `continue-on-error: true` 步骤调用 [scripts/upload-symbols.sh](../scripts/upload-symbols.sh)（已内置官方 `scripts/tools/buglyqq-upload-symbol.jar` v3.3.5，按文档传 `-appid/-appkey/-bundleid/-version/-platform/-inputMapping` 并解析日志失败态告警，预留 Sentry 等扩展位，不耦合 Gradle 构建）。
5. **真机与门禁验证**：已在真机 `PLW110` 验证 Bugly `4.1.9.7` 初始化与非致命上报返回 `200 / Success: crash` 并已还原临时触发代码重装干净包；全量 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（未提交 Git）。

2026-12-18 · 完成后台播放防闪退异常兜底、Media3 升级至 `1.11.1` 及轻量级本地崩溃/诊断日志采集内核（零 UI 改动、零新增第三方依赖）：
1. **后台播放与小组件异常兜底（`core:player`、`composeApp`）**：
   - [XMusicPlaybackService.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/XMusicPlaybackService.kt)：为 `serviceScope` 配置 `CoroutineExceptionHandler`；通过 `setListener(MediaSessionService.Listener)` 接入 `onForegroundServiceStartNotAllowedException()`（并在 `onDestroy` 清理）；`onUpdateNotification` 与 `resumeInForeground`（扩展覆盖 Android 12+）统一捕获 `IllegalStateException`/`SecurityException`/`RuntimeException`；`updateFavoriteButton` 补充 `runCatching` 保护。
   - [NotificationArtworkBitmapLoader.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/NotificationArtworkBitmapLoader.kt)：`Futures.catching` 升级为捕获 `Throwable` 以兜底极端 OOM，并在 `toSquareArtwork` 校验非正尺寸输入。
   - [PlaybackWidgetProvider.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/widget/PlaybackWidgetProvider.kt)：为 `AppWidgetManager` IPC 调用（`getAppWidgetIds`/`getAppWidgetOptions`/`updateAppWidget`）补齐单卡级异常兜底，避免后台桌面进程异常或 Binder 限制击穿主线程。
   - [Media3AudioPlayerEngine.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/Media3AudioPlayerEngine.kt) 与 [PlatformPriorityTracker.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/PlatformPriorityTracker.kt)：为 `withControllerOnMain`、`pendingActions` 回放、`syncPlayerState` 及历史媒体项清理补齐异常保护；`PlatformPriorityTracker.summary()` 改为纯只读快照消除日志副作用。
2. **Media3 升级至 `1.11.1`**：[libs.versions.toml](../gradle/libs.versions.toml) 将 `media3` 由 `1.5.1` 升级至 `1.11.1`，吸收 1.5.2~1.11.x 后台前台服务异常处理、`AudioSink`/解码器稳定性修复及 `StuckPlayerDetector` 保护。
3. **轻量级本地崩溃与诊断采集内核（`composeApp`）**：新增 [DiagnosticLogBuffer.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/diagnostics/DiagnosticLogBuffer.kt)（300 条有界内存环形面包屑 + URL query/userinfo 与凭证脱敏）、[CrashDiagnosticsManager.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/diagnostics/CrashDiagnosticsManager.kt)（`Thread.setDefaultUncaughtExceptionHandler` 同步落盘、W/E 级 512 KB 异步滚动错误日志、Android 11+ `ApplicationExitInfo` 进程退出原因解析及完整脱敏诊断报告生成）与 [DiagnosticLogBufferTest.kt](../composeApp/src/androidUnitTest/kotlin/com/xmusic/app/diagnostics/DiagnosticLogBufferTest.kt)；在 [XMusicApplication.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/XMusicApplication.kt) 与 [AndroidAppModule.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/di/AndroidAppModule.kt) 完成接入。
4. **门禁验证**：全量 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（纯内核与构建升级，未改 UI，未提交 Git）。下一步待确认是否按原型先行流程在设置页「关于与更新」增加「导出诊断日志」入口。

2026-12-18 · 落地 Android 厂商原子岛/流体云/超级岛阶段一适配（纯 `core:player` 系统媒体通知与元数据内核升级，零 App 内 UI 改动、零新增依赖）：
1. **自定义媒体通知提供器与专属单色小图标（`core:player`）**：新增 [ic_xmusic_notification.xml](../core/player/src/androidMain/res/drawable/ic_xmusic_notification.xml)（24dp 纯白透明底矢量剪影图标）、[strings.xml](../core/player/src/androidMain/res/values/strings.xml)（「正在播放」中文渠道名）与 [XMusicMediaNotificationProvider.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/XMusicMediaNotificationProvider.kt)（固定 `xmusic.playback.media` 渠道、通知 ID `7800` 与 XMusic 专属 `smallIcon`），在 [XMusicPlaybackService.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/XMusicPlaybackService.kt) 注册接入并同步替换恢复播放临时前台通知图标。
2. **元数据时长与 Media3 槽位规范（`core:player`）**：抽取统一 `buildTrackMediaMetadata` 在 [Media3AudioPlayerEngine.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/Media3AudioPlayerEngine.kt) 与 [XMusicPlaybackService.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/XMusicPlaybackService.kt) 复用，对 `durationMs > 0` 预填 `MediaMetadata.durationMs` 消除起播缓冲期岛上进度条缺失/闪烁；通知栏收藏按钮显式声明 `CommandButton.SLOT_BACK_SECONDARY` 并升级使用 `setMediaButtonPreferences`。
3. **满画布纯方图封面与单测门禁（`core:player`）**：[NotificationArtworkBitmapLoader.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/NotificationArtworkBitmapLoader.kt) 将 `ARTWORK_CORNER_RATIO` 调整为 `0f` 输出满画布纯正方形，将圆形/胶囊裁切权交由系统原生处理；更新 [NotificationFavoriteButtonTest.kt](../core/player/src/androidUnitTest/kotlin/com/xmusic/core/player/NotificationFavoriteButtonTest.kt) 并新增 [XMusicMediaNotificationProviderTest.kt](../core/player/src/androidUnitTest/kotlin/com/xmusic/core/player/XMusicMediaNotificationProviderTest.kt)；全量 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（未提交 Git）。

2026-12-17 · 按用户确认的极简单选设计同步落地「换源播放弹窗」与「全屏播放页顶栏」到 H5 原型与 Android Compose，全量门禁通过：
1. **模型扩展（`core:model`）**：[MusicPlatform.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/MusicPlatform.kt) 新增 2 字简称与单字紧凑标识（`resolveShortName` / `resolveCompactChar`，兼容原平台名开关）。
2. **换源弹窗重构（`feature:player`、`composeApp`）**：[SwitchSourceDialog.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/SwitchSourceDialog.kt) 与 [index.html](ui-prototype/index.html) 保持一致：移除平台筛选栏与顶部独立曲目胶囊，改为统一单选卡片列表（当前播放源置顶高亮选中，复用 18dp 圆形单选标）；弹窗 `Surface` 显式设 `tonalElevation = 0.dp`（严格对齐 `surface` 背景与 `surfaceContainer` / `primaryContainer` 条目背景，消除 6dp 造成的 `surfaceTint` 偏色）；每行第二行拆分左侧弹性 `歌手 · 专辑` 与右侧固定 `10sp` 低对比度等宽 `单字平台 · 03:07`，弱化平台标识且保证时长永不截断；同步清理 [PlayerViewModel.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerViewModel.kt) 与 [App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt) 中不再使用的平台筛选状态。
3. **全屏播放页顶栏（`feature:player`、`composeApp`）**：[FullPlayerScreen.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/FullPlayerScreen.kt) 去掉换源胶囊里与右侧音质按钮重复的音质文本，已换源展示 `已换源 · <2字简称>`、未换源展示平台名（接入 `showOriginalPlatformName`），彻底解决顶栏截断。
4. **门禁验证**：全量 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（原型与 Compose 同批变动，未提交 Git）。

2026-12-17 · 统一发版说明、歌单导入弹窗及原型文案中的平台称呼为项目别名（小云音乐、小企音乐、小蜗音乐、小枸音乐、小咪音乐、小汽音乐），并在 [01-workflow-and-git.md](../.agents/rules/01-workflow-and-git.md) 固化“Git 提交信息、Release 发布说明及面向用户的文案禁止出现真实平台名称”的长期约束。

2026-12-17 · 发布 `v1.1.0`（`versionCode = 10100999`）：本地正式签名 Release APK（`XMusic-1.1.0-20261217-194322-300-arm64-v8a.apk`，R8 混淆与 SHA-256 验签通过）已在真机 `V2528A`（`10AG1F3CLF002FL`）完成覆盖安装与实机验收；更新 `composeApp/build.gradle.kts` 无标签默认版本为 `1.1.0`，新增 [v1.1.0.md](releases/v1.1.0.md)，提交并推送 `main` 与 `v1.1.0` 标签触发 GitHub Release 自动签名发布与 `update.json` 更新。

2026-12-17 · 自动换源内核升级为激进三档调度（1.2 秒对冲竞速 + `-1` 零延迟并行 + `-2` 10 分钟熔断直切，纯内核改动零 UI 变动）：
1. **短期熔断器（`core:player`）**：[PlatformPriorityTracker.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/PlatformPriorityTracker.kt) 新增 `isCircuitBroken`（连续失败 2 次健康分 `<= -2` 立即触发 10 分钟短期熔断，超时自动半开恢复至 `-1` 探活，任意一次成功立即解除熔断）。
2. **三档激进起播调度（`core:player`）**：[DefaultAudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt) 新增 `racePrimaryAndFallback`：
   - 正常原平台（`>= 0`）：超时收紧至 `3.5s`，超过 **`1.2s`** 未返回（或提前失败/试听）立刻拉起换源对冲并行竞速，谁快用谁；
   - 低分原平台（`-1`）：**0ms 延迟**与跨平台高优换源同时发车竞速；
   - 熔断原平台（`<= -2`）：起播与预加载均直接跳过原平台，优先直切高分平台（如小蜗音乐），仅在全部其他平台均失败时回退原平台兜底；换源搜索/单候选解析超时同步收紧至 `3.5s / 4.0s`。
3. **静默无感换源与门禁**：移除 [PlayerViewModel.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerViewModel.kt) 与 [index.html](ui-prototype/index.html) 中自动换源的轻提示弹窗，保持静默无感换源（仅保留全屏播放页顶栏「已换源 · <平台>」胶囊标识）；[AutoSwitchSourcePlaybackTest.kt](../core/player/src/commonTest/kotlin/com/xmusic/core/player/AutoSwitchSourcePlaybackTest.kt) 新增 3 项激进策略回归（1.2s 对冲竞速、`-1` 零延迟并行、`-2` 熔断直切跳过原平台）；全量 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（未提交 Git）。

4. **系统栏深浅色同步**：[MainActivity.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/MainActivity.kt) 监听 `displayPreferences.themeMode` 实时联动 `enableEdgeToEdge`（`SystemBarStyle.dark/light(TRANSPARENT)`）并关闭 Android 10+ `isNavigationBarContrastEnforced` 强制半透明导航栏蒙层，修复手机浅色模式下 App 手动切深色/纯黑时底部系统导航栏与状态栏配色不同步的问题。

5. **迷你播放器加载转圈防闪烁**：新增 [PlaybackLoadingSpinnerPolicy.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlaybackLoadingSpinnerPolicy.kt) 及 [PlaybackLoadingSpinnerPolicyTest.kt](../feature/player/src/commonTest/kotlin/com/xmusic/feature/player/PlaybackLoadingSpinnerPolicyTest.kt)，[PlayerSharedContent.kt](../feature/player/src/androidMain/kotlin/com/xmusic/feature/player/PlayerSharedContent.kt) 接入 `200ms` 延迟显现 + `450ms` 最小驻留门控（错误/空闲/无曲目立即清除，200ms 等待期间保持上一次稳定图标不闪烁），且转圈显示期间圆形歌曲进度条强制归零（`0%`）。

2026-12-17 · 自动换源内核提速与智能调度升级（纯内核层改动，零 UI 变动）：
1. **平台健康度动态评分（`core:player`）**：新增 [PlatformPriorityTracker.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/PlatformPriorityTracker.kt)（有界分值 `[-5, +5]`，解析且非试听成功 `+1`、失败/超时/30 秒试听 `-1`），换源时按各平台健康分从高到低动态排序，自动避开近期死源平台。
2. **5 秒快切与双路并行竞速换源（`core:player`）**：[DefaultAudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt) 开启自动换源时将原平台超时由 `15s` 收紧至 `5s`（平台健康分 `<= -3` 时进一步收紧至 `2.5s`）；换源阶段按平台去重后每批并行 2 路候选（最多 2 批 × 2 路 = 4 平台），谁先返回非试听完整版立即胜出并取消同批在途协程，单候选超时 `5s`。
3. **非阻塞时长探测与日志可观测（`core:player`、`composeApp`）**：重构 [AndroidAudioDurationProber.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/AndroidAudioDurationProber.kt) 将 `MediaMetadataRetriever` 提交至 2 线程守护线程池并以 `3.5s` 非阻塞超时等待，彻底避免冷门直链 JNI 阻塞起播，并接入 `AppLogger` 输出探测耗时与超时放行日志（[AndroidAppModule.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/di/AndroidAppModule.kt) 注入）。
4. **单测与门禁**：[AutoSwitchSourcePlaybackTest.kt](../core/player/src/commonTest/kotlin/com/xmusic/core/player/AutoSwitchSourcePlaybackTest.kt) 新增 4 项回归（平台健康度增减与钳制排序、双路并行快候选胜出、快试听被淘汰而慢完整版胜出、死源 5 秒快切换源）；全量 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（未提交 Git）。

2026-12-17 · 升级自动换源内核为「轻量时长前置探测 + 下一首预加载无感换源 + 老版本 30 秒试听脏缓存自愈清理」（纯内核层改动，零 UI 变动）：
1. **轻量时长探测与试听判定（`core:player`）**：新增 [AudioDurationProber.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/AudioDurationProber.kt)（含 `TrialClipDetector`：`<=32s` 试听切片识别且不误杀真实短曲、按音质字节上限零网络识别疑似老版本 30 秒脏缓存）与 [AndroidAudioDurationProber.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/AndroidAudioDurationProber.kt)（`MediaMetadataRetriever` IO 线程 5s 超时仅读文件头，不写缓存、`try-finally` 释放原生句柄）。
2. **缓存自愈接口（`core:player`）**：[AudioCacheManager.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/AudioCacheManager.kt) 与 [AndroidAudioCacheManager.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/AndroidAudioCacheManager.kt) 新增 `getCachedContentLength` 与 `evictTrackCache`；[PlaybackQueueManager.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/PlaybackQueueManager.kt) 新增 `replaceAt`。
3. **起播与预加载统一自动换源（`core:player`、`composeApp`）**：[DefaultAudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt) 在起播与 `prefetchNextTrack` 均接入前置时长探测（30 秒试听直链直接拦截换源、不送入引擎不污染缓存，候选为试听时顺延尝试下一个）；命中疑似老版本 30 秒脏缓存时在线优先换源并自愈清理脏缓存，纯离线换源失败时保留缓存兜底不误删；[AndroidAppModule.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/di/AndroidAppModule.kt) 与 [AppModule.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/di/AppModule.kt) 完成注入。
4. **单测与门禁**：[AutoSwitchSourcePlaybackTest.kt](../core/player/src/commonTest/kotlin/com/xmusic/core/player/AutoSwitchSourcePlaybackTest.kt) 补充 5 项回归（试听边界、起播前拦截、预加载自动换源跳过试听候选、疑似脏缓存换源并清理、离线保留不误删）；全量 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（未提交 Git）。

2026-12-17 · 按用户确认的 H5 原型 [index.html](ui-prototype/index.html) 同步落地「自动/手动换源播放」「外部平台歌单链接/ID 导入」以及设置页副标题/图标与播放页两行歌词稳态优化到 Android 端内核与 Compose，全量门禁通过：
1. **模型与偏好（`core:model`、`composeApp`）**：[PlaybackPreferences.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/PlaybackPreferences.kt) 新增 `autoSwitchSource`（默认 `true`）；[Playback.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/Playback.kt) 新增 `isSourceSwitched` / `sourceSwitchNotice` / `sourceSwitchRevision`；新增 [SwitchSourceModels.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/SwitchSourceModels.kt)；[UserPreferencesStorage.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/storage/UserPreferencesStorage.kt) 补齐 `setAutoSwitchSource`。
2. **音源匹配与外部歌单导入（`core:source`）**：新增 [TrackSourceMatcher.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/TrackSourceMatcher.kt) 统一跨平台同曲打分与候选排序（复用于换源与歌词兜底），[MusicSourceRepository.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/MusicSourceRepository.kt) / [DefaultMusicSourceRepository.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/DefaultMusicSourceRepository.kt) 接入 `findSwitchSourceCandidates`；新增 [ExternalPlaylistLinkParser.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/ExternalPlaylistLinkParser.kt)（支持 6 平台分享文案/URL/短链/纯 ID，强制拦截非 `http/https` 与环回/私网地址）与 [ExternalPlaylistImporter.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/ExternalPlaylistImporter.kt)（短链解析 + 自动分页上限 500 首防 OOM）。
3. **播控内核（`core:player`）**：新增解耦接口 [TrackSourceFallbackProvider.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/TrackSourceFallbackProvider.kt)；[AudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/AudioPlayerController.kt) / [DefaultAudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt) 实现直链解析失败自动换源、30 秒试听时长差异优先自动换源（失败再按智能跳过兜底）以及 `switchTrackSource` 手动换源。
4. **设计系统与 Compose UI（`core:designsystem`、`feature:*`、`composeApp`）**：[XMusicIcons.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/icon/XMusicIcons.kt) 将 `BackupTransfer` 箭头统一为 WebDAV 同款单边斜钩风格并新增 `AutoSwitchSource` / `SwitchSource` / `ImportLink`；[XMusicTrackRow.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/XMusicTrackRow.kt) `⋮` 菜单新增「换源播放」；[SettingsScreen.kt](../feature/settings/src/commonMain/kotlin/com/xmusic/feature/settings/SettingsScreen.kt) 新增「自动换源播放」开关、副标题放宽至最多 2 行并精简文案；[PlayerVinylSection.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerVinylSection.kt) 固定两行歌词预览高度为 `60.dp` 消除 1/2 行抖动；[FullPlayerScreen.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/FullPlayerScreen.kt) 顶栏升级为可点击换源胶囊，新增 [SwitchSourceDialog.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/SwitchSourceDialog.kt)、[ImportPlaylistDialog.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/ImportPlaylistDialog.kt) 与 [ExternalPlaylistImportViewModel.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/ExternalPlaylistImportViewModel.kt)，并在 [AppModule.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/di/AppModule.kt)、[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt) 及所有列表页完成全链路接线。
5. **动态取色分隔线与全量门禁**：修复 [XMusicTheme.android.kt](../core/designsystem/src/androidMain/kotlin/com/xmusic/core/designsystem/theme/XMusicTheme.android.kt) 在 Android 12+ 动态取色下 `outline`/`outlineVariant` 为实色导致设置页分隔线过深的问题，统一对齐预设主题柔和半透明色阶（`outline` `0.16f/0.20f`、`outlineVariant` `0.08f/0.09f`）；新增 [TrackSourceMatcherTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/TrackSourceMatcherTest.kt)、[ExternalPlaylistLinkParserTest.kt](../core/source/src/commonTest/kotlin/com/xmusic/core/source/ExternalPlaylistLinkParserTest.kt)、[AutoSwitchSourcePlaybackTest.kt](../core/player/src/commonTest/kotlin/com/xmusic/core/player/AutoSwitchSourcePlaybackTest.kt)；全量 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（未提交 Git）。

2026-12-17 · 按路线图第一梯队目标在主 UI 原型 [index.html](ui-prototype/index.html) 中率先落地「自动/手动换源播放」与「外部平台歌单链接/ID 导入」两项交互原型（已通过 `node --check` 校验，待用户预览确认后再同步 Android Compose 与内核实现）：
1. **自动 / 手动换源播放原型**：设置页「音源与播放」新增「自动换源播放」开关（置于「智能跳过」上方，配 `28×28` 双色微填充线框图标，`智能跳过` 副标题更新为换源失败后兜底跳过）；全屏播放页顶栏平台标签升级为可点击的换源胶囊按钮（已换源时主色胶囊高亮并显示 `已换源 · <平台>`）；歌曲 `⋮` 锚定浮层新增「换源播放」项；新增 `24px` 圆角居中「换源播放」弹窗（含当前曲目胶囊、6 平台筛选胶囊、跨平台候选列表与匹配标签、一键切源及「模拟自动换源」演示按钮）。
2. **外部平台歌单链接 / ID 导入原型**：「我的收藏」页顶栏右侧及分组胶囊行新增「导入歌单」入口；新增 `24px` 圆角两步式「导入外部歌单」弹窗（步骤 1 支持粘贴小云/小企/小蜗/小枸/小咪/小汽分享文案、链接或纯 ID，自动识别平台或手动指定，并提供示例链接一键填入与错误提示；步骤 2 展示封面、歌单名、平台徽标、曲目数及前 4 首曲目预览，支持编辑目标分组名并一键导入为本地收藏分组）。
3. **设置页副标题与图标、播放页两行歌词稳态优化**：`.settings-row .track-sub` 保持 `12px` 字号不缩小，解除强制单行截断改为最多 2 行自然折行（`line-height: 17px`），并精简 5 项副标题文案；「自动换源播放」与「本地导入与导出」图标箭头统一为 WebDAV 同款单边斜钩风格；全屏播放页黑胶态 `.fp-lyric-preview` 固定为 `60px` 双行高度（首行 `22px` + 次行 `18px` 固定占位），消除 1 行/2 行切换时的布局抖动。仅更新 HTML 原型，未改动应用代码，未提交 Git。

2026-12-17 · 按最终确认的 H5 原型 [index.html](ui-prototype/index.html) 同步「收藏到分组」居中单选弹窗到 Android 端，并为歌曲「更多」锚定浮层补齐平台浮层同款动效：1）重构 [FavoriteCategoryPickerSheet.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/FavoriteCategoryPickerSheet.kt) 为 `24dp` 圆角居中弹窗（右上角 `48dp` 关闭按钮、淡主色胶囊高亮加粗歌名 + 歌手、无分隔线单列分组列表 + 圆形单选标 + 常规字重 `N首`、未收藏打开默认预选「默认收藏」、新建输入框提示「`XXX的歌`」且留空可直接点击 `+ 新建` 并对重名按「`（2）`」「`（3）`」依次自增并自动单选），新增 [FavoriteCategoryPickerNameTest.kt](../feature/mine/src/commonTest/kotlin/com/xmusic/feature/mine/FavoriteCategoryPickerNameTest.kt)；2）[XMusicTrackRow.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/XMusicTrackRow.kt) `TrackMoreMenuButton` 接入 `MutableTransitionState` + `AnimatedVisibility`（与 [XMusicPlatformSelector.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/XMusicPlatformSelector.kt) 同款 `fadeIn/scaleIn` 弹簧展开与 `fadeOut/scaleOut` 退场）与自定义 `PopupPositionProvider`：卡片按朝向在顶部/底部预留 `8dp` 给尖角确保动画期间不被裁切，列表末尾下方空间不足时自动朝上弹出并将尖角与缩放原点切换至卡片下沿（`TransformOrigin(0.86f, 1f)`）；全量 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（未提交 Git）。

2026-12-17 · 按用户反馈重新设计 H5 原型 [index.html](ui-prototype/index.html) 中的「收藏到分组」弹窗：由底部弹窗改为居中圆角弹窗（`24px` 圆角 + 右上角关闭按钮），歌名与歌手放入淡主色胶囊条并将歌名加粗主色高亮、淡化分隔线（`rgba(128,128,128,0.14)`）、新建分组输入框取消默认深描边（仅聚焦显现主色描边）并调浅占位提示色（`opacity: 0.52`），已通过 `node --check` 校验，待用户确认后同步 Android `FavoriteCategoryPickerSheet`。

2026-12-17 · 按用户确认的方案 A 彻底解决 Android 15+ 16 KB 内存页对齐兼容性告警（`libquickjs.so` 与 `libandroidx.graphics.path.so`）：
1. **工具链与 16 KB 原生库升级**：[gradle-wrapper.properties](../gradle/wrapper/gradle-wrapper.properties) 升级 Gradle 至 `8.13`；[libs.versions.toml](../gradle/libs.versions.toml) 升级 `agp = "8.13.2"`、`kotlin = "2.4.21"`、`compose-multiplatform = "1.9.3"`、`android-compileSdk = "37"`（`targetSdk` 保持 `35`、`minSdk` 保持 `26`）、`quickjs-kt = "1.1.3"`，并新增登记 `androidx.graphics:graphics-path = "1.1.0"`；[gradle.properties](../gradle.properties) 新增 `android.suppressUnsupportedCompileSdk=37,37.0`；[composeApp/build.gradle.kts](../composeApp/build.gradle.kts) 显式引入 `libs.androidx.graphics.path` 覆盖 Compose 传递的旧版 `1.0.1`；同步更新 [AGENTS.md](../AGENTS.md) 中的 `compileSdk = 37` 记录。
2. **Compose 1.9 签名适配**：[CoverEffectsButton.android.kt](../feature/player/src/androidMain/kotlin/com/xmusic/feature/player/CoverEffectsButton.android.kt) `Modifier.toggleable` 改为命名参数；[App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt) 两处 `Modifier.sharedElement` 将 `state` 更新为 `sharedContentState`（零 UI 视觉/交互改动）。
3. **16 KB 校验与全量门禁**：实测新构建的 `composeApp-debug.apk` 中全部 64 位原生库（`arm64-v8a` / `x86_64` 的 `libquickjs.so` 与 `libandroidx.graphics.path.so`）均满足 `compress=0`、`zip_off % 16384 == 0`、`PT_LOAD align=0x4000` 且 `PT_GNU_RELRO` 与所在 `PT_LOAD` 长度完全一致；全量 `.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest` 与 `:composeApp:assembleDebug` 全部通过（纯构建与依赖升级，未改 UI，未提交 Git）。

2026-12-17 · 对齐 Android UI 细节与 H5 设计稿，并统一 H5 设置页图标风格：
1. **H5 设置页图标统一**：[index.html](ui-prototype/index.html) 中设置页「检查更新」与「自动检查更新」图标统一升级为 `28×28`、`stroke-width="1.9"`、带 `fill="currentColor" fill-opacity="0.14"` 的双色微填充线框风格（与其余设置图标 100% 一致，已通过 `node --check` 校验）。
2. **Android「添加到收藏」弹窗对齐 H5**：重构 [FavoriteCategoryPickerSheet.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/FavoriteCategoryPickerSheet.kt)，改为圆角 `12dp` 分组选项行（未选 `surfaceContainer`，选中 `primaryContainer` + `1.5dp primary` 描边 + 自定义 `18dp` 勾选框）、`38dp` 圆角快捷新建输入框 + tonal 胶囊「+ 新建」按钮、底部 tonal「取消」与 primary「确定」胶囊按钮。
3. **Android 收藏页「更多」浮层对齐 H5**：移除 [FavoritesScreen.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/FavoritesScreen.kt) 原生 `DropdownMenu`，改为复用 [XMusicTrackRow.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/XMusicTrackRow.kt) 统一的 `⋮` 锚定浮层菜单（带 `XMusicPopupCaret` 尖角与双层阴影，新增 `onRemoveFromCategory` 与 `favoriteCategoryCount` 实心主色爱心及分组数显示），并在 [App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt) 及所有列表页透传收藏分组计数。
4. **其它 Android UI 细节同步**：[FullPlayerScreen.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/FullPlayerScreen.kt) 倍速弹窗补齐右上角关闭按钮、移除底部冗余关闭按钮并为 6 档选项补齐副标题说明；[DisplaySettingsScreen.kt](../feature/settings/src/commonMain/kotlin/com/xmusic/feature/settings/DisplaySettingsScreen.kt) 外观模式选中态底色对齐 H5 `primaryContainer` + `1.5dp primary` 描边。
5. **构建阻塞说明**：`checkCodeGuardrails` 与 `:feature:mine`/`:feature:settings`/`:core:designsystem` 等 UI 模块编译已通过；但工作区中 `gradle/libs.versions.toml` 的 `quickjs-kt` 被外部改为了 `1.0.10`（需 Kotlin 2.3.0 与 compileSdk 36+），导致 `:composeApp:checkDebugAarMetadata` 报错与 `:core:script` 编译器 ICE，待确认是否恢复锁定为 `1.0.0-alpha13` 后复跑全量构建。

2026-12-17 · 按已确认的主 UI 原型 [index.html](ui-prototype/index.html) 同步 5 项「快赢体验补丁」到 Android Compose 端：
1. **模型与偏好持久化**：[DisplayPreferences.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/DisplayPreferences.kt) 新增 `ThemeMode`（跟随系统 / 浅色 / 深色 / 纯黑 AMOLED）、`LyricFontSize`（小 / 标准 / 大）及 `showLyricTranslation`（带默认值兼容旧备份）；[Playback.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/Playback.kt) 新增 `PlaybackState.playbackSpeed`；[UserPreferencesStorage.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/storage/UserPreferencesStorage.kt) 补齐对应 setter。
2. **播放器内核**：[PlaybackQueueManager.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/PlaybackQueueManager.kt) 新增 `insertNext(track)`（空队列直接入队、正在播放不重复、已存在则去重并调整 `currentIndex` 后插至下一位）；[AudioPlayerEngine.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/AudioPlayerEngine.kt)、[Media3AudioPlayerEngine.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/Media3AudioPlayerEngine.kt)、[AudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/AudioPlayerController.kt)、[DefaultAudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt) 与 [PlayerViewModel.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerViewModel.kt) 接入 `0.5x~2.0x` 倍速与 `insertNext` 下一首插队（联动刷新下一首预加载）。
3. **外观模式与纯黑主题**：[XMusicTheme.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/theme/XMusicTheme.kt) 接入 `themeMode` 并实现 AMOLED 纯黑色阶；[DisplaySettingsScreen.kt](../feature/settings/src/commonMain/kotlin/com/xmusic/feature/settings/DisplaySettingsScreen.kt) 新增 4 档「外观模式」卡片。
4. **播放页倍速与歌词显示浮层**：[FullPlayerScreen.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/FullPlayerScreen.kt) 顶栏新增倍速入口（非 `1.0x` 主色高亮）及 6 档选择弹窗；[PlayerLyricsSection.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayerLyricsSection.kt) 将对齐浮层升级为「歌词显示」浮层（对齐 + 字号 + 译文开关）并补齐译文副行渲染。
5. **列表 `⋮` 锚定浮层与三处本地搜索**：新增公共组件 [XMusicInlineSearchBar.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/XMusicInlineSearchBar.kt)，[XMusicTrackRow.kt](../core/designsystem/src/commonMain/kotlin/com/xmusic/core/designsystem/component/XMusicTrackRow.kt) 右侧升级为 48dp 热区 `⋮` 锚定浮层菜单（下一首播放 / 加入队列末尾 / 收藏到分组直连 `FavoriteCategoryPickerSheet`）；[SongListDetailScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/SongListDetailScreen.kt)、[FavoritesScreen.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/FavoritesScreen.kt)、[PlayQueueSheet.kt](../feature/player/src/commonMain/kotlin/com/xmusic/feature/player/PlayQueueSheet.kt) 接入顶栏本地搜索过滤；[LeaderboardScreen.kt](../feature/discover/src/commonMain/kotlin/com/xmusic/feature/discover/LeaderboardScreen.kt)、[SearchScreen.kt](../feature/search/src/commonMain/kotlin/com/xmusic/feature/search/SearchScreen.kt)、[ListeningHistoryScreen.kt](../feature/mine/src/commonMain/kotlin/com/xmusic/feature/mine/ListeningHistoryScreen.kt) 与 [App.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/App.kt) 完成全链路接线。
6. **单测与门禁**：补充 [PlaybackQueueManagerTest.kt](../core/player/src/commonTest/kotlin/com/xmusic/core/player/PlaybackQueueManagerTest.kt) `insertNext` 回归与 [XMusicInlineSearchBarTest.kt](../core/designsystem/src/commonTest/kotlin/com/xmusic/core/designsystem/component/XMusicInlineSearchBarTest.kt)；`.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（原型与 Compose 同批变动，未提交 Git）。

2026-12-17 · 按用户确认的「快赢体验补丁」顺序更新主 UI 原型 [index.html](ui-prototype/index.html)（已通过 `node --check` 语法校验，待用户预览确认后再同步 Android Compose）：1）显示设置新增「外观模式」（跟随系统 / 浅色 / 深色 / 纯黑 AMOLED）及 `[data-theme="amoled"]` 色阶；2）歌词页「歌词对齐」浮层升级为「歌词显示」浮层（整合左/中/右对齐、小/标准/大字号与译文显示开关，并补充译文渲染）；3）全屏播放页顶栏新增倍速入口（`0.5x`~`2.0x` 两列选择弹窗，非 `1.0x` 主色高亮）；4）歌单详情、我的收藏、播放队列弹窗顶栏新增轻量搜索图标与可展开内联本地筛选条；5）歌曲列表行右侧按方案 A 升级为 `⋮` 锚定浮层菜单（复用 `popover-mode` 投影与尖角，支持靠底部自动向上翻转，含「下一首播放」「加入播放队列末尾」「添加到收藏 / 收藏到分组」），点击收藏项弹出对齐 Android `FavoriteCategoryPickerSheet` 的多选分组与快捷新建分组弹窗；6）补齐「我的收藏」页的歌曲/歌单双视图、收藏分类胶囊栏（切换/新建/重命名/删除自定义分组）及「歌单详情」顶栏收藏歌单爱心按钮，并同步补齐 `amoled` 纯黑模式的浮层底色变量。仅改 HTML 原型，未改应用代码，未提交 Git。

2026-12-17 · 更新产品开发路线图 [ROADMAP.md](ROADMAP.md)：新增「后续演进规划（v1.1+ 功能缺口与优先级）」章节，梳理对标主流听歌软件的 P0/P1/P2 功能缺口与产品克制边界，明确优先启动自动/手动换源播放、外部平台歌单链接导入及高性价比体验补丁（快赢组合）。仅文档更新，未改动应用代码，未提交 Git。

2026-12-16 · 去除 Android 锁屏与通知栏媒体封面的四周透明内边距，在系统固定槽位内最大化封面显示面积：[NotificationArtworkBitmapLoader.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/NotificationArtworkBitmapLoader.kt) 将 `ARTWORK_INSET_RATIO` 由 `0.06f` 调整为 `0f`（保留 1:1 居中裁切与 10% 圆角），[NotificationArtworkBitmapLoaderTest.kt](../core/player/src/androidUnitTest/kotlin/com/xmusic/core/player/NotificationArtworkBitmapLoaderTest.kt) 补充默认无内边距铺满画布单测；`.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（纯系统媒体通知位图改动，未改 App 内 UI，未提交 Git）。

2026-12-16 · 补查 graphics-path，现有 Release 的 R8 usage.txt 显示 Compose AndroidPathIterator 与 AndroidX PathIterator 已被裁剪。播放器 drawPath 走系统 Canvas，未发现调用该原生库的业务路径。

2026-12-16 · 核对本地 Debug 与 Release APK，均只含两种原生库。 `core:script` 通过 quickjs-kt 使用 `libquickjs.so` 执行 LX 脚本，Compose UI Graphics 间接引入 `libandroidx.graphics.path.so`。Debug 含四种 ABI，Release 仅含 arm64-v8a。本次仅查验已有产物，未重新构建。

2026-12-16 · 将 Android 锁屏与通知栏媒体控制中的「停止」自定义按钮替换为「收藏」爱心按钮（切换默认收藏分组）：
1. **`core:player`**：[XMusicPlaybackService.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/XMusicPlaybackService.kt) 将 `ACTION_STOP_PLAYBACK` / `CommandButton.ICON_STOP` 替换为 `ACTION_TOGGLE_FAVORITE` 与 `CommandButton.ICON_HEART_UNFILLED` / `CommandButton.ICON_HEART_FILLED`（文案「收藏」/「取消收藏」），提供 `isFavoriteProvider`、`toggleFavoriteAction` 与 `syncFavoriteState` 桥接并在媒体项切换时兜底同步；保留标准 `Player.COMMAND_STOP` 以兼容耳机/蓝牙线控。
2. **`composeApp`**：[PlaybackControls.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/PlaybackControls.kt) 新增 `currentTrack()`、`isCurrentTrackFavorite()`、`toggleCurrentTrackFavorite()`；[XMusicApplication.kt](../composeApp/src/androidMain/kotlin/com/xmusic/app/XMusicApplication.kt) 注入收藏查询与切换回调（联动刷新桌面播放挂件），并在服务存活期间监听当前曲目与默认收藏分组变化双向同步通知栏爱心状态。
3. **测试与门禁**：新增 [NotificationFavoriteButtonTest.kt](../core/player/src/androidUnitTest/kotlin/com/xmusic/core/player/NotificationFavoriteButtonTest.kt) 并补充 [FavoriteManagementTest.kt](../composeApp/src/commonTest/kotlin/com/xmusic/app/storage/FavoriteManagementTest.kt) 用例；`.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 全部通过（纯 Android 系统媒体通知控制改动，未改 App 内 UI，未提交 Git）。

2026-12-16 · 沉淀全项目代码质量整改经验为长期防复发工程体系：1）新增 [05-engineering-pitfalls.md](../.agents/rules/05-engineering-pitfalls.md)，固化 Compose 性能/功耗、并发取消、主线程零阻塞、安全与沙箱、多模块分层、UI 无障碍与浮层尖角几何 6 大编码契约及 4 类对抗单测准入标准；2）在根 [build.gradle.kts](../build.gradle.kts) 注册跨平台 `checkCodeGuardrails` Gradle 门禁任务（自动拦截 7 类高危反模式）并接入 [ci.yml](../.github/workflows/ci.yml)（含 `:core:model:jvmTest`）与 [AGENTS.md](../AGENTS.md) 交付门禁；`.\gradlew.bat checkCodeGuardrails` 实测通过。

2026-12-16 · 完成 [CODE_QUALITY_REMEDIATION.md](CODE_QUALITY_REMEDIATION.md) 最后一项 **`CQ-3-05` `[x]`** 并同步已确认的 [index.html](ui-prototype/index.html) 原型到 Android Compose（**全部 3 个 Phase、21/21 项整改任务 100% 收口**）：
1. **平台选择浮层尖角与圆角衔接修复**：`index.html`（`--anchor-x: calc(100% - 28px)` + 2px 顶点圆角）与 `XMusicPlatformSelector.kt`（`caretOffset = 23.dp`，中心距右缘 `28.dp` 完整落入 `18.dp` 圆角左侧直线段，并用 `remember(platforms)` 缓存列表）双端同步。
2. **删除音源二次确认弹窗**：`SourceScreen.kt` 点击删除脚本先弹出 Material 3 `AlertDialog`（区分当前正在使用与未启用提示，错误色「删除」按钮），防止误触永久删除。
3. **48dp 无障碍触摸热区**：`SourceScreen.kt` 删除脚本按钮、`XMusicQualityPickerDialog.kt` 关闭按钮与 `PlayQueueSheet.kt` 移出队列按钮均提升至 `48.dp` 最小交互热区（图标保持 `18.dp`）。
全量 `.\gradlew.bat testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 通过（原型与 Compose 同批变动，未提交 Git）。

2026-12-16 · 提交 `123aa74` 后完成 [CODE_QUALITY_REMEDIATION.md](CODE_QUALITY_REMEDIATION.md) **`CQ-3-03` `[x]`（`composeApp` 物理多模块拆分）**，全项目从 11 模块扩展为 14 模块，全部遵循严格单向依赖、零跨 feature 引用：
1. **`core:model`**：抽离公共值对象 [FavoriteTrackKey.kt](../core/model/src/commonMain/kotlin/com/xmusic/core/model/FavoriteTrackKey.kt)（`FavoriteTrackKey`、`Track.favoriteTrackKey()`、`List<FavoriteCategory>.containsDefaultFavorite`），解除 `composeApp` 与 `feature:mine` 之间的反向依赖。
2. **新增 `:feature:mine`**（[feature/mine/build.gradle.kts](../feature/mine/build.gradle.kts)，仅依赖 `core:model` + `core:designsystem`）：迁入 `MineScreen`、`FavoritesScreen`、`ListeningHistoryScreen`、`FavoriteCategoryPickerSheet`、`FavoriteTrackEdit`、`FavoriteTrackEditBackHandler.android.kt`（6 个文件）。
3. **新增 `:feature:settings`**（[feature/settings/build.gradle.kts](../feature/settings/build.gradle.kts)，仅依赖 `core:model` + `core:designsystem` + `core:network`）：迁入 `SettingsScreen`、`DisplaySettingsScreen`、`AgreementDocument`、`AgreementScreen`、`UpdateViewModel`、`UpdateDialog` 与 `UpdateViewModelTest`（7 个文件）。
4. **新增 `:feature:sync`**（[feature/sync/build.gradle.kts](../feature/sync/build.gradle.kts)，仅依赖 `core:model` + `core:designsystem`）：迁入 `LocalBackupScreen`、`WebDavSettingsScreen`、`LxBackupCodec`、`BackupCompression`（含 `.android.kt`）并独立出 `SyncUiStates.kt`（6 个文件）；`composeApp` 仅保留跨仓储编排 ViewModel（`LocalBackupViewModel`、`WebDavSyncViewModel`）与存储实现。
全量 `.\gradlew.bat testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 均通过（纯架构拆分，未改 UI，未提交 Git）。当前 21 项代码质量整改任务已完成 **20 项**，仅余 `CQ-3-05` UI 部分（删除音源二次确认弹窗与 48dp 无障碍热区，须先改 `docs/ui-prototype/index.html` 经确认后再同步 Compose）。

2026-12-16 · 提交 Phase 3 第一批（`63c0407`）后继续推进 [CODE_QUALITY_REMEDIATION.md](CODE_QUALITY_REMEDIATION.md)，收口 **`CQ-2-07` `[x]`、`CQ-3-01` `[x]`** 并推进 **`CQ-3-03` `[/]`**：
1. **`core:source` 防注入与解析容错（`CQ-2-07`）**：`TxMetadataProvider`、`KgMetadataProvider`、`WyMetadataProvider` 全部改用 `buildJsonObject` / `buildJsonArray` 构造请求体（小云 `getCover` 强校验数字 `songMid`），小枸 `getCover` 将硬编码 `userid:2626431536, vip:1` 归零；`KgResponseParser` 新增 `parseLyricCandidateResult` 区分畸形响应失败与合法空候选，防止解析异常污染 5 分钟歌词负缓存；新增 `SourceSafetyRegressionTest`。
2. **`feature:source` 彻底解除具体引擎实现耦合（`CQ-3-01`）**：`SourceViewModel` 移除对 `QuickJsLxScriptEngine` 的导入与默认实例化，`createCheckEngine` 改为可选注入工厂并加兜底错误提示。
3. **`App.kt` 消除 UI 副作用与导出忙碌态兜底（`CQ-3-03`）**：将 `App.kt` Composition 阶段直接写 `cachedDetailState` 迁入 `LaunchedEffect(detailState)`；将 `App.kt` 中内联的本地备份导出协程编排整体下沉至 `LocalBackupViewModel.exportBackup` 并加 `try-finally` 保证 `isBusy` 绝不卡死。
全量 `.\gradlew.bat testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug` 通过（纯逻辑与安全重构，未提交 Git）。当前 21 项整改任务已完成 **19 项**，仅余两项大型独立专项：`CQ-3-03` 物理拆模块 + 路由栈重构、`CQ-3-05` UI 部分（删除音源二次确认与 48dp 热区，须先走 HTML 原型确认）。

2026-12-16 · 提交 Phase 2（`ae88feb`）并推进完成 [CODE_QUALITY_REMEDIATION.md](CODE_QUALITY_REMEDIATION.md) **Phase 3 第一批架构与技术债偿还（`CQ-3-02`、`CQ-3-04` `[x]`，`CQ-3-01`、`CQ-3-05` `[/]`）**：
1. **`core:model` 净化与纯 JVM 门禁（`CQ-3-02`）**：移除 `core/model/build.gradle.kts` 无用 `kotlinx-coroutines-core` 依赖并开启 `jvm()` 编译与单测目标；为 `PlaybackMode` 补齐 `@Serializable`；重写 `WebDavConfig.toString()` 将 `password` 掩码为 `***`（新增 `WebDavModelsTest`）。
2. **`feature:source` 依赖清理与引擎工厂解耦（`CQ-3-01`）**：移除 `feature/source/build.gradle.kts` 零引用的 `projects.core.source` 与 `kotlinx-serialization-json` 僵尸依赖；`AppModule` 显式注入 `createCheckEngine` 工厂。
3. **构建、冷启动与存储去重（`CQ-3-04`）**：`composeApp/build.gradle.kts` 将 `abiFilters += "arm64-v8a"` 从 `defaultConfig` 移入 `release` 以恢复 Debug 包对 x86_64 模拟器支持；`BackgroundAutoStart.resetReceiverState` 仅在状态为 `DISABLED` 时重置，消除冷启动冗余 IPC；抽取通用 `AndroidDiscoverCacheStorage<T>` 合并 `AndroidLeaderboardCacheStorage` 与 `AndroidSongListCacheStorage` 消除 130+ 行重复代码。
4. **算法优化与测试基建（`CQ-3-05`）**：`LrcParser.mergeTranslations` 优化为有序双指针 $O(N + M)$ 归并；`LxScriptMetaParser` 收紧为仅匹配文件头块注释且不被 `*` 截断；`composeApp` 接入 `kotlinx-coroutines-test`；`core:designsystem` 建立 `commonTest` 并新增 `XMusicSegmentedTabBarTest`。
全量 `.\gradlew.bat testDebugUnitTest :core:model:jvmTest` 与 `.\gradlew.bat :composeApp:assembleDebug` 均通过（纯逻辑与工程重构，未改 UI，未提交 Git）。剩余大项：`CQ-3-03`（`composeApp` 多模块物理拆分与 `App.kt` 路由重构）、`CQ-2-07`（各平台业务错误码与 HTTP 参数真机复核）、`CQ-3-05` UI 部分（删除音源二次确认与 48dp 热区，须先走 HTML 原型确认）。

2026-12-16 · 提交 Phase 1（`afaa24f`）并推进完成 [CODE_QUALITY_REMEDIATION.md](CODE_QUALITY_REMEDIATION.md) **Phase 2 主体整改（`CQ-2-01` ~ `CQ-2-06`、`CQ-2-08`、`CQ-2-09` 全部 `[x]`，`CQ-2-07` 标记 `[/]`）**：
1. **前端性能与功耗（`CQ-2-01`、`CQ-2-02`、`CQ-2-09`）**：`XMusicStateViews` 新增 `rememberSkeletonAlphaState()` 延迟到 Draw 阶段读值，`SongListScreen` 移除顶层无条件骨架动画并补 `key`/`contentType` 与 `gridState`/`safeColumns` 依赖；`XMusicPlaybackWave` 与 `PlayerTransitionHost` 接入 `Lifecycle.State.STARTED` 后台停帧、降低波形采样并复用 `Stroke`/`Path`；`PlayerArtwork` 唱针动画与 `PlayerSharedContent` 按钮着色消除 Composition 读值；`XMusicSegmentedTabBar` 扫光延迟到 `drawBehind` 读值并补 `key(item.id)`。
2. **发现页与前端并发（`CQ-2-03`、`CQ-2-09`）**：`SongListViewModel` / `LeaderboardViewModel` 命中新鲜缓存前取消旧在途请求并回写前校验条件；`PlayerViewModel` 网络刷新歌词失败时保留已展示缓存歌词并修正陈旧状态捕获；`LyricOffsetStore` 加 `Mutex` 串行落盘；`SourceViewModel` 为 `importFromUrl` 加互斥并为 `deleteScript` 取消运行中健康检查。
3. **播放器、服务与小组件（`CQ-2-04`、`CQ-2-05`、`CQ-2-06`）**：`Media3AudioPlayerEngine` 将 `isReleased`/`commandGeneration` 改为原子类并将 `stop()`/`release()` 收敛至主线程；`DefaultAudioPlayerController` 补 `myRequestId` 校验、删除队列非当前项时刷新预加载、智能跳过仅在 `PLAYING` 触发、后台预加载限 3 首与单次 10s 超时；`NotificationArtworkBitmapLoader` 升级 3 线程有界池、绘制后 `recycle()` 原图并补 `decodeBitmap` 兜底；`XMusicPlaybackService` 取消恢复时清理前台通知并捕获 `SecurityException`；`PlaybackWidget` 过滤高频 `positionMs`、补 `FLAG_UPDATE_CURRENT` 并在主动播放时取消 `exitCheck`。
4. **音源与网络（`CQ-2-07` 部分、`CQ-2-08`）**：`DefaultMusicSourceRepository` 聚合搜索与歌词兜底接入单平台 6s 超时；`TrackMetadataCache` 修复取消竞态误删新 flight；`HttpClientFactory.android.kt` 共享单一 `OkHttpClient` 连接池并安装 Ktor `HttpTimeout`；`KtorNetworkHttpClient` 动态绑定请求超时并脱敏日志 URL（补 `HttpRequestSpecTest`）；`WebDavClient` 拒绝 `..` 路径穿越并做路径段编码；`WebDavSyncViewModel` / `UpdateViewModel` 补 `try-finally` 兜底重置忙碌态。
全量 `.\gradlew.bat testDebugUnitTest` 与 `.\gradlew.bat :composeApp:assembleDebug` 通过（纯逻辑与性能改动，未提交 Git）。下次接力：提交 Phase 2 后，收尾 `CQ-2-07` 剩余项或直接推进 **Phase 3（`CQ-3-01` ~ `CQ-3-05`）**。

2026-12-16 · 完成全项目代码质量深度审查，建立持久化整改排期与进度看板 [CODE_QUALITY_REMEDIATION.md](CODE_QUALITY_REMEDIATION.md)（共 3 个 Phase、21 项编号任务 `CQ-1-01`~`CQ-3-05`），并已完成 **Phase 1 全部 7 项止血修复（`CQ-1-01` ~ `CQ-1-07`）**：
1. `core:player`：`DynamicLruCacheEvictor.evictToLimit` 跳过播放中 locked 的 `CacheSpan`，彻底消除淘汰死循环（补 `AudioCachePolicyTest`）；
2. `core:script` & `composeApp`：`LxScriptSession` 增设 32 MiB 内存上限、512 KiB 栈上限、`close()` 幂等与活跃 HTTP（≤16）/定时器（≤64）限流；`LxBootstrapScript` 尝试清除 `__lxHost` 并冻结 `globalThis.lx`/内部回调，配合每会话随机 `hostToken` 鉴权防止脚本越权直调宿主；新增 `ScriptSandboxPolicy` 拦截非 `http/https` 音频直链、非白名单 HTTP 方法及内网/环回地址；`AppModule` 为脚本引擎注入 2 MiB 响应体上限的独立 `KtorNetworkHttpClient`（新增 `LxSandboxSecurityTest`）；
3. `composeApp`：`LxBackupCodec` 全量改用安全 JSON 转型并入口 `runCatching` 防止畸形文件崩溃；`UserPreferencesViewModel.mergeImportedFavoriteGroups` 写盘失败返回 `null`，`LocalBackupViewModel` 不再误报导入成功（补 `LxBackupCodecTest`）；
4. `composeApp` & `core:network`：`MainActivity` 全部 SAF 读写移入 `lifecycleScope` + `Dispatchers.IO` 并为脚本导入加 2 MiB 上限；新增 `UpdateRoute.isAllowedDownloadUrl` 强校验 HTTPS 与内置线路域名白名单（补 `UpdateViewModelTest`）；
5. `composeApp`：`PlaybackWidgetProvider` 封面加载切 IO 并补异常兜底与 `SecurityException` 捕获；`AndroidAppModule` 全局 `CoroutineScope` 挂载 `CoroutineExceptionHandler`；新增 [proguard-rules.pro](../composeApp/proguard-rules.pro) 并接入 `release` 配置、`AndroidManifest.xml` 关闭 `allowBackup`、`XMusicApplication` 移除硬编码 `Log.d`、`AndroidUserPreferencesStorage` 移除主线程同步 `commit()`。
全量 `.\gradlew.bat testDebugUnitTest` 与 `.\gradlew.bat :composeApp:assembleDebug` 均已通过（纯逻辑与安全改动，未改 UI，未提交 Git）。下次接力请直接从 `CODE_QUALITY_REMEDIATION.md` 的 **`CQ-2-01`**（Phase 2）继续。

2026-12-16 · 改版中英文 README（[README.md](../README.md)、[README.en.md](../README.en.md)）并从 Android 启动图标矢量无损合成 [logo.svg](assets/logo.svg)：新增居中 Hero 首屏（LOGO、定位、4 枚动态/核心徽章：最新 Release / Android 8.0+ / arm64-v8a / Apache-2.0、快速导航）、新增「下载与安装」模块，补全歌单搜索与自动分页、本地导入导出（`.json`/`.lxmc`）、唱盘动效、智能跳过与多线路验签更新等核心特性，英文版同步补齐真机截图与致敬洛雪音乐章节。仅文档与资源改动，未改动应用代码，未提交 Git。

2026-12-16 · 发布 `v1.0.3`（`versionCode = 10003999`）：更新 `composeApp/build.gradle.kts` 无标签默认版本为 `1.0.3`，新增 [v1.0.3.md](releases/v1.0.3.md) 版本说明；合并提交此前未提交的功能与 UI 迭代（歌单搜索与自动分页、本地导入导出、智能跳过与体验优化、设置页图标统一、打包脚本、排行榜分类条自动居中与双侧渐隐），并通过全量 `testDebugUnitTest` 与 `:composeApp:assembleDebug` 门禁，推送分支及 `v1.0.3` 标签触发 GitHub Release 与多线路/验签升级流程验证。

2026-12-16 · 按已确认的 H5 原型 [index.html](ui-prototype/index.html) 同步排行榜分类条到 Android（`XMusicSegmentedTabBar.kt`、`LeaderboardScreen.kt`）：1）`XMusicSegmentedTabBar` 新增 `centerSelected` 与 `recenterKey` 参数及 `calculateCenteredTabScrollOffset`，在点击切换榜单、点击已偏离居中的当前榜单及从「全部」抽屉选榜时自动将该分类平滑滑动至视口水平居中（首次进入直接居中定位，不干扰用户手动横滑）；2）`edgeFade` 改为左右双侧独立判定（`canScrollBackward` / `canScrollForward`），两侧统一绘制 18dp 渐隐遮罩，居中浏览时左右两侧同时渐隐。全量 `testDebugUnitTest` 与 `:composeApp:assembleDebug` 通过。未提交 Git。

2026-12-16 · 按已确认的方案 A 同步 [index.html](ui-prototype/index.html) 与 `SearchScreen.kt`：搜索页「歌曲 / 歌单」分类胶囊（`XMusicSegmentedTabBar`）移至顶栏正中并与左侧「搜索」大标题同行常驻显示（支持搜索前预选，聚焦搜索框切回搜索历史时顶部无跳动），移除搜索框下方的独立分类行。全量 `testDebugUnitTest` 与 `:composeApp:assembleDebug` 通过。未提交 Git。

2026-12-16 · 在 `scripts/` 新增两个双击一键打包脚本：[build-debug.bat](../scripts/build-debug.bat)（调用 `gradlew.bat :composeApp:assembleDebug` 并输出 APK 路径）与 [build-release.bat](../scripts/build-release.bat)（调用 `pwsh -NoProfile -ExecutionPolicy Bypass -File scripts\build-release.ps1` 完成签名、验签与归档至 `_reference\release`），均采用 UTF-8 无 BOM + CRLF 并在结束时 `pause` 防闪退。未改动应用代码，未提交 Git。

2026-12-16 · 按已确认 H5 原型 [index.html](ui-prototype/index.html) 同步实现搜索页「歌曲 / 歌单」分类搜索与自动滚动分页：
1. `core:source`：`MusicMetadataProvider` / `MusicSourceRepository` / `DefaultMusicSourceRepository` 新增单平台与多源聚合歌单搜索（`searchSongLists` / `searchSongListsAll`），`AggregateSearchSorter` 新增 `mergeAndSortSongLists` 相关性排序与去重；小云（`type=1000`）、小企音乐（`search_type=3`）、小蜗（`ft=playlist`）、小枸（`search/special`）、小咪（`type=6`）、小汽（`search/playlist`）全部接入解析。
2. `feature:search`：`SearchUiState` / `SearchViewModel` 新增 `SearchCategory`（歌曲 / 歌单）及双分类独立分页、懒加载缓存与独立失败重试；`SearchScreen` 同步搜索框提示文案、统一胶囊分类 Tab（`XMusicSegmentedTabBar`）、歌单 56dp 圆角封面列表行与骨架屏；移除“加载更多”按钮，改为监听 `LazyListState` 滑动至倒数第 2 项可见时自动加载下一页，加载中展示轻量旋转提示，到达最后一页末尾显示「没有更多了~」。
3. `composeApp`：`App.kt` 接入 `onSelectCategory` 与 `onPlaylistClick`（直连 `songListViewModel::openDetail` 打开歌单详情）。
4. 补充 `SongListSearchParserTest` 与 `SearchViewModelTest` 歌单分类/分页/重试单测，全量 `testDebugUnitTest` 与 `:composeApp:assembleDebug` 通过。未提交 Git。

2026-12-15 · 统一设置页图标风格（同步 H5 [index.html](ui-prototype/index.html) 与 `XMusicIcons` / `SettingsScreen`）：为「本地导入与导出」「智能跳过」「桌面播放挂件」新增双色微填充线框图标（`BackupTransfer`、`SmartSkip`、`DesktopWidget`，`fillAlpha=0.14f`、`strokeWidth=1.9f`），并为 `CheckUpdate` 补齐浅底微填充与统一线宽，消除图标重复与风格割裂。全量 `testDebugUnitTest`、`:composeApp:assembleDebug` 通过。未提交 Git。

2026-12-15 · 实现「本地导入与导出」功能并同步 H5 原型 [index.html](ui-prototype/index.html)：设置页「云端同步」升级为「数据与同步」，新增「本地导入与导出」三级页（`LocalBackupScreen` + `LocalBackupViewModel`）。导出支持 XMusic 完整备份（`.json`，与 WebDAV 同构，可选包含音源脚本）及洛雪音乐兼容歌单（`.lxmc` Gzip `playList_v2`，可选包含试听记录）；导入通过 SAF 单入口自动识别 `.lxmc`/`.json`，XMusic 完整备份走与 WebDAV 相同的 `WebDavRestoreTransaction` 原子事务（合并/覆盖），洛雪备份（兼容 `allData_v2`/`playList_v2`/`playListPart_v2` 与 v1 扁平格式）提供分组多选预览并安全合并去重。新增 `LxBackupCodec`、`BackupCompression`（16 MB 读入 / 32 MB 解压上限）及 `LxBackupCodecTest` 单测，全量 `testDebugUnitTest` 与 `:composeApp:assembleDebug` 通过。未提交 Git。

2026-12-15 · 按反馈同步移除 H5 [index.html](ui-prototype/index.html) 与 Android（`XMusicTrackRow`、`PlayQueueSheet`）歌曲条目中的时长显示，恢复标准条目间距；保留设置页「智能跳过」开关与时长差异探测机制。全量 `testDebugUnitTest` 与 `:composeApp:assembleDebug` 通过。未提交 Git。

2026-12-15 · 优化歌曲条目空间与时长视觉（H5 [index.html](ui-prototype/index.html) 与 Android `XMusicTrackRow` / `PlayQueueSheet` 同步）：减小条目水平内边距与序号/封面间距、收缩右侧按钮尺寸以释放标题与副标题宽度，时长调小为 `11sp` 并降低不透明度（普通行 `0.68`，播放行 `0.78`）。全量 `testDebugUnitTest`、`:composeApp:assembleDebug` 通过，已覆盖安装至 PLW110（`com.xmusic.app.debug`）验看。未提交 Git。

2026-12-15 · 为 `composeApp` 的 `debug` 构建类型添加 `applicationIdSuffix = ".debug"`（包名 `com.xmusic.app.debug`，可与正式版并存），完成 `:composeApp:assembleDebug` 并直装至 PLW110 真机（`3B65BF01YNJ00000`）启动验看。未提交 Git。

2026-12-15 · 完成五项体验与 UI 优化并同步更新 [index.html](ui-prototype/index.html) 原型：1）歌词请求失败改用 `XMusicRequestErrorState` 展示友好提示并提供重试按钮（`PlayerViewModel.retryLoadLyric`），区分空歌词与失败态；2）`XMusicTrackRow` 与 `PlayQueueSheet` 展示 `mm:ss` 歌曲时长，`PlaybackPreferences` 新增 `smartSkipDurationMismatch` 并在设置页提供「智能跳过」开关，实际时长与标称时长相差超 30 秒自动跳下一首（含 `mediaId` 防串台与防死循环）；3）`SongListDetailScreen` 的「播放全部」横条改为无上边线 `stickyHeader` 并预留上下间距；4）桌面播放挂件接入 `WidgetLoadingIndicatorGate`（220ms 延迟显现 + 450ms 最小驻留，失败/空队列立即清除）消除切歌标题闪烁；5）统一歌单、排行榜与搜索页音乐平台选择浮层宽度为 `264.dp`，四周保留完整 `XMusicShadows.room` 留白并设 `clippingEnabled = false` 防止外阴影裁切。已补充单测，全量 `testDebugUnitTest` 与 `:composeApp:assembleDebug` 通过，未提交 Git、未做真机安装验收。

2026-12-14 · 发布 v1.0.2（10002999），首次随 APK 生成带签名的 update.json。PLW110 升级基线为 GitHub 正式版 v1.0.1（10001999）。升级由旧版官方直连完成，新版多线路与验签另行测试，避免修改线上清单。

2026-12-14 · 多线路下载与清单验签原型已确认并同步 Android。默认 ghfast.top，备用 gh-proxy.org，保留官方直连。发布工作流复用已有发布凭据，签名协议见 DECISIONS。用已发布 v1.0.1 原始 APK 在本地生成签名测试样本，验签及篡改拒绝测试、Gradle 门禁、原型检查和工作流语法验证通过。未推送或发布，未改线上附件。下一正式版前，当前客户端会拒绝线上无签名清单。

2026-12-14 · [多线路与清单验签原型](ui-prototype/update.html)待确认。默认 ghfast.top，备选 gh-proxy.org 与 GitHub 直连，选择本地记忆。验签失败不提供下载。已通过浏览器交互检查、原型门禁、单测与 Debug 构建。当前仅模拟，确认后再实现 Android 和发布工作流签名。

2026-12-14 · v1.0.1 已发布并完成 PLW110 保留数据升级验证。同一 Wi-Fi 下用 Android HTTPS 客户端测官方和 5 个代理，三轮后给两条候选各补两轮。ghfast.top 清单与 APK 均 5/5 校验通过，APK 中位 4.975 秒；gh-proxy.org 同为 5/5，最慢 117.197 秒。仅建议前者作为可选下载线路，清单仍走官方，尚未改应用。原始记录在本机 build/mirror-bench/XMusic-1.0.1-PLW110.csv。

2026-12-14 · 发布 v1.0.1（10001999）。已接入 Android 更新检测，启动检查须先通过许可，支持手动检查、跳过和浏览器下载。发布工作流随 APK 上传 update.json，优先使用 docs/releases/ 下的同名版本说明。全量单测、Debug 构建、原型门禁通过。已获准在 PLW110 上本地迁移签名保留数据，发布后验证。

2026-12-14，准备 XMusic 首个正式版 `v1.0.0`，应用版本名、无标签构建默认值与 H5 关于页统一为 `1.0.0`。推送标签触发签名发布工作流，Release 的 `versionCode` 继续由 GitHub Actions 运行序号提供。

2026-12-14，统一整理 H5 原型、Compose 组件和设计规范，作为独立的 UI 提交接在自启动适配 `897ffdb` 之后。主原型入口为 [index.html](ui-prototype/index.html)，原对比地址仅作跳转。后续真机重点核对动态取色、搜索焦点与 Popup 定位。

2026-12-14，已将[统一 H5 原型](ui-prototype/index.html)的平台文字入口和搜索框同步到 Compose。歌单、排行榜共用无底色文字按钮，搜索框去掉竖线，聚焦时仅显示 1.5dp 主题色描边。单元测试、Debug 构建、差异及原型同步检查通过。尚未在 Android 设备核对焦点变化与浮层定位。旧对比页已改为跳转主原型。

2026-12-14，用户确认新版后已同步 Compose。普通卡片、弹窗和 Popup 去除装饰描边，选项共用 `xmusicChoice` 的 1.5dp 主题色边框，保留播放行底色、焦点和错误提示。同步音源状态、设置分组、音质徽标、Mini 播放器、搜索浮层宽度及动态取色色阶。主原型默认加载新版，保留[九场景对比](ui-prototype/outline-comparison.html)。单元测试、Debug 构建、原型同步门禁及差异检查通过。Edge 已检查原型，Android 真机上的动态配色、浮层阴影与定位尚未验证。未改动既有自启适配工作。

2026-12-14，[描边与色阶对比](ui-prototype/outline-comparison.html) 新增平台、搜索和歌词偏移三种锚定 Popup，默认展示平台菜单。新版取消浮层及尖角描边，选中项保留主题色边框和勾选。Edge 已核对浅深色、菜单选择和歌词步进。仅改原型，待确认。

2026-12-14，[描边与色阶对比](ui-prototype/outline-comparison.html) 默认展示音源管理，新版仅已启用卡片保留约 1.5px 主题色边框和状态胶囊。新增音质弹窗与播放队列浅深色对照。Edge 已核对截图、切换音源及重开弹窗，原型同步检查、单元测试及 Debug 构建通过。仅调整 HTML 原型，待确认。

2026-12-14，把「开启后台自启并去系统配置」的跳转改成多渠道适配（未提交）。新增 `composeApp/src/androidMain/kotlin/com/xmusic/app/AutoStartSettings.kt`：`AutoStartChannels.candidates(manufacturer, brand)` 按 OPPO/realme/一加（oplus、coloros、oneplus 四个候选）、小米/红米/POCO（`AutoStartManagementActivity` + 隐式 `miui.intent.action.OP_AUTO_START`）、荣耀、华为、vivo/iQOO、魅族、三星的顺序生成候选，品牌命中组提前、其余渠道继续兜底；`AutoStartChannels.firstLaunchable(candidates, open)` 逐个尝试，单渠道抛异常只当未命中，全部失败返回 null。`Activity.openAutoStartSettings()` 保留原有回退：应用详情页 → 系统设置 → Toast「无法直达，请在系统设置中搜索"自启动"」。原实现已从 `PlaybackWidgetSettings.kt` 移除（连同 `tryOpenSettings`），入口仍是 MainActivity 里「桌面播放挂件」弹窗那一个。新增 `composeApp/src/androidUnitTest/kotlin/com/xmusic/app/AutoStartChannelsTest.kt` 9 项，用 lambda 充当假 PackageManager，覆盖品牌命中顺序、大小写、第二渠道命中、首个渠道抛异常继续、全缺失、全抛异常、未知品牌覆盖全渠道不重复、组件格式。门禁 `testDebugUnitTest`（33 项 composeApp 测试全绿）与 `:composeApp:assembleDebug` 通过；按用户说明未做真机验证（仅 PLW110 一台，ColorOS 仍会因签名权限回退到应用详情页）。后续按真机反馈调整候选只需改 `roms` 列表。

2026-12-14，新增 [描边与色阶对比](ui-prototype/outline-comparison.html)，复用 index.html 的设置、音源、收藏歌曲和歌单页，便于浅深色对照。新版样式仅在对比模式加载。Edge 已检查桌面和手机宽度，单元测试及 Debug 构建通过。待用户确认后再同步 Compose 和设计规范。

2026-12-14，整理播放器动效、显示偏好、测试及配套 H5 一并提交，单元测试和 Debug 构建通过。暂停时仍沿用隐藏动效的行为，未增加独立预览。自启动相关未提交工作单独保留。

2026-12-14，排查 PLW110 封面动效不可见。检查时播放器未播放，双线和背景均已开启；实际播放后截图确认两者可见，已恢复暂停。当前仅 PLAYING 时绘制，暂停时浮层没有独立预览。本轮仅排查，未修改应用或提交 Git。

2026-12-14，PLW110 真机覆盖安装最新 Debug APK 返回 Success，安装更新时间从 11:04:32 变为 11:05:39。MainActivity 启动成功，留给用户体验封面动效。未清数据，未提交 Git。

2026-12-14，已按独立 H5 同步 Android 封面双线交织与闪光入口。复用 AnchoredPopover，双线和背景独立勾选，允许全关，关闭双线仍记住配色。DisplayPreferences.coverEffects 沿用显示偏好 JSON 存储，旧配置默认彩色双线开启、背景关闭。模拟波形仅播放时运行，未新增依赖或权限。已通过 testDebugUnitTest、:composeApp:assembleDebug、原型门禁与差异检查，新增测试覆盖旧配置和全部 8 种组合的序列化与重建。未安装验机，未提交。后续提交需包含独立原型、XMusicPlaybackWave.android.kt 和 CoverEffectsButton.android.kt，保留原有自启动工作。

2026-12-14，仅调整独立 H5 的封面动效入口，将原先与歌词偏移相同的波形换成四角星闪光，位置和浮层交互不变。歌词偏移保留原图标，未同步 Android。

2026-12-14，独立 H5 播放封面在收藏左侧加入动效按钮，锚定浮层支持双线交织、氛围背景音波单独启用、叠加与全关，双线彩色渐变独立可选。仅作预览，选择在当前页面会话内生效，未改 Android。

2026-12-14，独立 H5 双线交织默认采用错位环形渐变，点击「彩色」可切换原色，保持波形与节奏。已验证浅深色预览和 E 叠加，未同步 Android。

2026-12-14，独立 H5 的黑胶波形仅保留双线交织，固定整圈平均半径并增大局部波峰。E 背景叠加及已有动效保留。桌面、手机宽度预览及平均半径采样通过，未同步 Android。

2026-12-14，仅在 `docs/ui-prototype/wave-motion.html` 增加黑胶外围连续波形对比（单线、双线、渐变波带），支持叠加 E 背景，原有三种效果与七个界面通过「已有动效」保留。无声模拟，待用户选择，未改 Android。

2026-12-14，按已确认的 `docs/ui-prototype/wave-motion.html` 同步 Android 三种音波。队列、歌单详情、排行榜使用序号音柱，搜索、收藏、试听记录封面叠加白色音柱，播放器唱盘页使用 E 背景音波。列表以平台和歌曲 ID 匹配，队列按索引匹配。仅 PLAYING 时模拟律动，暂停或缓冲回落，跟随系统动画开关。未新增依赖或录音权限。单测、Debug 构建、工作区原型同步检查、差异检查均通过。未安装或实机验收，未提交，提交时须包含独立原型与新增的 XMusicPlaybackWave.android.kt，注意保留 App.kt 等已有自启动相关改动。

2026-12-14，更正上一轮的取舍：设置页那行保持删除，但「允许后台自启动」能力保留，入口改由「桌面播放挂件」弹窗承担（原型与 Android 同步，未提交）。`onOpenAutoStart` 现在先 `BackgroundAutoStart.allow()`（写入 `allow_background_auto_start` + 把 `WidgetMaintenanceReceiver` 置 `COMPONENT_ENABLED_STATE_ENABLED`）再 `openAutoStartSettings()` 跳系统自启动页；receiver 恢复 `isAllowed` 前置判断，manifest 保持默认启用（这样 `DEFAULT` 才等于启用）。新增 `BackgroundAutoStart.resetReceiverState()` 迁移，在 `XMusicApplication.onCreate` 里把组件状态从旧版本显式写入的 `DISABLED` 重置为 `COMPONENT_ENABLED_STATE_DEFAULT`（已是 DEFAULT 时跳过写包状态），避免升级后一直收不到开机/更新广播。弹窗文案改为「开启后台自启并去系统配置」并说明会同时开启应用内自愈，原型 `previewAutoStart()` 提示同步。门禁 `testDebugUnitTest` / `:composeApp:assembleDebug` 通过；按要求未提交。

2026-12-14，按截图精简独立原型 `docs/ui-prototype/wave-motion.html`。序号音柱用于播放队列、歌单详情、排行榜，白色封面音柱用于搜索结果、我的收藏、试听记录，E 氛围背景音波用于全屏播放器。移除其他候选音波，仅作无声 H5 预览，未同步主原型或 Compose。

2026-12-14，新增独立原型 `docs/ui-prototype/wave-motion.html`，直接打开可对比 A～E 五种模拟音波、原版和暂停态。歌曲、歌词与节奏均为演示数据，未接入音频，待用户选定后再考虑同步主原型和 Compose。未改动现有设置页相关工作。

2026-12-14，按要求整行删除设置页「允许后台自启动」（原型与 Android 同步，未提交）。取舍：不保留「按需工作」的折中，直接把这条链路简化——删除 `BackgroundAutoStart` 对象（`allow_background_auto_start` 偏好与组件动态启停一并移除），`WidgetMaintenanceReceiver` 去掉 `isAllowed` 前置判断，`AndroidManifest.xml` 中该 receiver 去掉 `android:enabled="false"`（改默认启用），开机/应用更新后始终执行 `playbackWidget.reconcile()`；`SettingsScreen`/`App`/`MainActivity` 同步移除 `allowBackgroundAutoStart` 参数与偏好读取，`SettingsStatusRow` 随之删除。`onOpenAutoStart` 与 `Activity.openAutoStartSettings()` 保留，供「桌面播放挂件」弹窗的「去配置允许后台自启动」使用。注意：若某台设备曾被旧版本 `setAllowed(false)` 显式禁用过该组件，系统记录的 DISABLED 会覆盖 manifest 默认值，需要 `adb shell pm enable com.xmusic.app/.widget.WidgetMaintenanceReceiver` 或清数据才能恢复。门禁 `testDebugUnitTest` / `:composeApp:assembleDebug` 通过；按用户要求本轮未提交。

2026-12-14，讨论音波动效，建议先在播放队列当前行试做四柱跳动，唱盘外圈作为备选。方案待确认，本次未修改原型或应用代码，未运行构建。

2026-12-13，处理三个 UI 问题，原型与代码同笔提交：浮层阴影断层（`c46ed04`、`1715a98`）、迷你播放条层次太浅（`0714076`）、自启动开关改只读（`de8bd57`、`5ae1855`）。阴影断层的根因是 Popup 窗口按内容尺寸裁切：`Surface(shadowElevation)` 的阴影画到卡片外就被窗口切出硬边，沿圆角看就是一圈渐变环。新增 `XMusicShadows`（`core:designsystem/theme`）提供双层投影 `xmusicFloatingShadow`（3dp 贴边层 + 16/18dp 低透明扩散层，等效原型的三层负扩展）与 `room = 24dp`；平台选择浮层、搜索页「聚合」浮层、歌词偏移/对齐浮层统一改用该投影 + 1dp `outlineVariant` 描边，Popup 内容按 `room` 留透明边、锚点偏移同步回补（TopStart 要减 room，TopEnd 加 room）。卡片描边后箭头会露断口，新增 `XMusicPopupCaret`（45° 方块只描外沿两条边）。迷你条改 `surfaceContainerHigh` + 描边 + MiniBar 档投影（动态取色下 `surface` 与 `background` 同色，只靠阴影分不出层次）。设置页「允许后台自启动」去掉 Switch，改为只读「已开启/未开启」+「去配置」，`onToggleBackgroundAutoStart` 从 App/MainActivity 移除，状态仍读 `BackgroundAutoStart.isAllowed`。门禁 `testDebugUnitTest` / `:composeApp:assembleDebug` 通过；PLW110 覆盖安装后截图核对（`.trae/ui-shadow-verify/`）：聚合浮层、平台浮层、歌词偏移与对齐浮层（浅/深）、迷你条在搜索页与「我的」页（浅/深）、自启动行两种状态。验证后已把 `widget_state.xml` 的 `allow_background_auto_start` 恢复为 false。遗留：自启动开关移除后应用内已无写入该偏好的入口，未开启状态下挂件自愈广播保持关闭，若需保留写入路径需另定交互；`c46ed04` 主题行带一个意外 BOM（内容无影响）。

2026-12-13，通知栏播放封面改为「正方形 + 圆角 + 内边距」，未提交。定位结论：封面由 Media3 `DefaultMediaNotificationProvider` 直接取 `mediaSession.bitmapLoader` 解码 `artworkUri` 后 `setLargeIcon`，不做任何比例或尺寸规整，原图（144 方图、竖图、横幅大图）原样交给系统；系统容器由 ROM 决定。新增 `NotificationArtworkBitmapLoader`（`core/player` androidMain）作为 `MediaLibrarySession` 的 `BitmapLoader`：解码长边限 1024（`DataSourceBitmapLoader.maximumOutputDimension` 走 `inSampleSize`）→ 短边居中裁成正方形（`BitmapShader` + 矩阵变换，等价 `centerCrop`）→ 320 画布上绘 10% 圆角、四周 6% 透明内边距；按 URI 做 8 项 `LruCache`，失败或无封面回落音符占位，避免残留上一首大图。`XMusicPlaybackService` 复用音频的 `DefaultHttpDataSource.Factory`（15s 超时、跨协议 302）接入。真机（PLW110）用临时洋红填充探针确认 ColorOS 快捷设置媒体卡片与锁屏媒体控件确实使用通知 `largeIcon`（属应用可控范围，改后两处均为方图圆角带边距）；锁屏「沉浸」大图与通知栏模糊底色仍由系统自行绘制（本次实测均按方图铺满，未见拉宽）。门禁 `testDebugUnitTest`（新增 4 项裁切几何单测，全绿）与 `:composeApp:assembleDebug` 通过。前后截图见 `.trae/artwork-verify/`。第二批补 `InFlightArtworkLoads`：同一 URI 的在途加载合并为一次解码、其余等待同一 future，失败一并传播给所有等待者，完成即移除（LRU 与占位回落保留）；单测新增 3 项覆盖并发共享同一结果、完成后重新解码、失败传播与重试。遗留：非方图源只在单测覆盖几何，未找到竖版封面曲目做真机对照。

2026-12-13，补做排行榜原型同步：原型提交 `0413798`（榜单分组选择）此前一直没进 Android，本轮按原型补齐并提交 `259472e`。新增「全部」入口（榜单数 > 4 时固定出现在标签行右侧，36dp 胶囊 + 16dp 网格图标）与全部榜单抽屉（标题、`平台 · N 个`、关闭按钮、分组 3 列网格、选中项 primary/700、打开时把选中项滚入可见区）；`XMusicSegmentedTabBar` 新增 `edgeFade`（右侧 18dp 渐隐，滚到末端改为左侧 16dp）；换榜后榜单列表回到顶部。真实平台接口没有原型演示用的分组字段，所有榜单统一归入「综合」。门禁 `testDebugUnitTest` 355 项 0 失败、`:composeApp:assembleDebug` 通过；PLW110 核对：入口形态、抽屉网格与选中态、选榜后抽屉关闭并回顶、末端左侧渐隐均与原型一致。遗留差异：抽屉高度接近满屏（原型 `max-height: 86%`，Material3 `ModalBottomSheet` 未做该限制）、真实数据只有「综合」一个分组、关闭抽屉后不主动把无障碍焦点还给「全部」。

2026-12-13，按原型补齐全屏播放页除转场外的剩余视觉项，已分三笔提交：歌词标题行与对齐（`f55a825`）、顶栏音质与睡眠入口（`4757bea`）、选择对齐后收起浮层（`e4d6263`），均带 `[skip-proto]`（原型改动在前置提交 c43e4cf / 5b30ada 完成）。标题行操作统一视觉 40dp + 热区 48dp，新增歌词对齐入口（图标随左/中/右换路径），歌词偏移入口换波形图标，返回封面改无底纯文字按钮；`DisplayPreferences` 新增 `lyricTextAlign`（默认 LEFT），经 `UserPreferencesViewModel.setLyricTextAlign` 持久化并进入 WebDAV 载荷；对齐浮层复用 `AnchoredPopover`，选项点击即收起。顶栏音质改 13sp/600 无底文字 + 5dp 绘制箭头，睡眠定时图标改月亮 + Z 并新增 `Bedtime` 矢量。门禁 `testDebugUnitTest` 355 项 0 失败、`:composeApp:assembleDebug` 通过。PLW110 覆盖安装后用《小星星》逐项截图核对：三入口齐全、对齐浮层贴左 14dp 且箭头指回入口、居中/右对齐即时生效且重装后保持、偏移入口展开态铺 primaryContainer、睡眠定时激活态配色正确；验证后已恢复左对齐并取消定时。已知残留：对齐浮层卡片高约 124dp（原型约 113dp，Text 默认行高偏大）、标题行三入口合计 144dp 比原型 124dp 宽约 20dp 导致歌名可用宽度少约 12dp、顶栏因 48dp 热区最小高 48dp（原型 44px）。

2026-12-13，已按确认先提交 H5 原型 c43e4cf，再将 P0–P3 同步到 Android，Android 变更暂未提交。PlayerMotionEngine 统一六向转场、改向速度和拖拽回弹，PlayerTransitionHost 在迷你栏、唱片和歌词页间共用封面、歌名、歌手和控制按钮，旋转独立计时。首次真机展开遇到 Placement happened before lookahead，已让预测布局预先放置两页。Debug 单测（含新增 6 项）、assembleDebug、原型与 Android 合并范围的同步检查通过。PLW110 覆盖安装成功，更新时间 19:35:44。用《小星星》验证播放、暂停、六向切换、上下拖动、短拖回弹、6 轮快速往返和 4 轮混合切换，修复后 PID 27415 无新崩溃，结束时暂停并收回迷你栏。设备拒绝写入录屏文件，采用稀疏截帧，不能排除单帧闪烁。尝试标准输出录屏无数据，本机客户端已停止，设备端 screenrecord 进程 28695 休眠，系统拒绝终止，未重启手机。

2026-12-13，P0–P3 只在 docs/ui-prototype/index.html 实施，待用户确认再同步 Android。?preview=player-transition 自动演示六段，可重播或中途接管。常驻绘制层统一唱片/封面、歌名/歌手和播放/下一首/队列，支持带速度改向、拖动松手、唱针与进度联动。上滑迷你栏返回最后的详情页，下拉唱片或歌词页顶部收起。Edge 检查 399 帧、74 次带速度改向、暂停角度、触控模拟、三种尺寸长标题与浅深色、按钮和重播。Debug 单测、构建及原型检查通过。尚未在 Android 真机验证，未提交本轮变更。

2026-12-13，H5 榜单与播放器原型已本地提交 0413798、5b30ada。提交前恢复歌单详情仍使用的共享封面样式，Edge 验证展开收起及临时元素清理。Debug 单测、构建和提交门禁通过。未推送，未同步 Android。新一轮转场优化仅讨论建议。

2026-12-13，H5 排行榜加载完成和重试时仅更新曲目和播放按钮，保留标签栏位置。「全部」改为分类数大于 4 时显示，取代溢出判断。Edge 验证原创榜加载前后横坐标一致，末项选择和失败重试无偏移，3、4、5、27 项显示规则通过。未同步 Android。

2026-12-13，仅 H5 排行榜，待确认后再同步 Android。index.html?preview=leaderboard 直接预览。小云音乐使用 27 个本地示例榜单，分类栏溢出时右侧固定「全部」，底部弹窗三列分组选择并定位当前榜单。Edge 已检查浅色、深色、360×710 小屏、末项切换、横滑标签、切换少分类平台。Debug 单测、构建和原型门禁通过。

2026-12-13，H5 共享转场不再依赖首个动画的 onfinish，所有关键帧跟随唱片绘制循环统一推进、反向及清理，页面隐藏时直接完成，手机外框限制滚动。旧版强制取消封面动画会卡住，修复后中断重试、96 次快速切换均通过。Edge 按钮测试曾有一次收起按钮不可见超时，重新检查连续 8 轮正常，未能稳定复现用户截图。Debug 单测、构建、原型门禁通过。未改 Android。

2026-12-13，仅 H5 原型。迷你栏、封面页、歌词页三组双向转场统一共享圆形封面、歌名、歌手，沿用同一旋转角度。index.html?preview=player-transition 模拟播放并自动演示六个方向，手动操作中止演示。Edge 抽查 239 个转场帧，验证旋转、暂停、快速反向、连续跳转、收起和减少动态效果。Debug 单测、构建、原型门禁通过。未同步 Android。

2026-12-13，H5 播放详情新增圆形封面、歌名、歌手双向共享元素动画（460ms），待用户确认后再同步 Android。打开 docs/ui-prototype/index.html?preview=player-transition 可自动预览一次往返。Edge 已检查中间帧、点小封面返回、快速反向、收起清理和减少动态效果。Debug 单测、构建和原型检查通过。

2026-12-13，仅更新 docs/ui-prototype/index.html，待用户确认后再同步 Android。平台菜单、歌词偏移贴边卡片和歌词对齐共用无描边阴影及缩放动画。播放详情调整音质、封面、定时、偏移入口，歌词对齐默认左对齐并在本机记忆。Edge 已验证 128k 切换、三种对齐、刷新恢复、偏移与归零。Debug 单测、构建和原型检查通过，未验证 Android 真机阴影。

2026-12-13，工作区改动已按业务线拆成 6 笔提交并推送：音源会话就绪（`a2c6ce0`）、统一播控与恢复时限（`5099fa0`）、搜索历史单条删除（`ae8d9a9`）、迷你播放条下一首（`b6def03`）、桌面挂件自愈与设置入口（`938b999`）、文档。提交前 `testDebugUnitTest`（310 项、0 失败）与 `:composeApp:assembleDebug` 均通过。App.kt、XMusicApplication.kt、XMusicPlaybackService.kt、PlaybackWidgetProvider.kt 同时涉及播控与挂件两条线，按文件并入挂件笔；`docs/ui-prototype/index.html` 按业务拆成多个 hunk 分别随三笔 UI 提交，以满足原型门禁。

2026-12-13，已按确认方案拆分桌面播放和暂停指令，接收器和服务均校验实时会话，旧版混用序号 2 只刷新。移除心跳及全局显示状态读写，保留任务移除校正与会话监听。已同步 HTML 原型和回归说明。全项目 Debug 单测、构建和原型门禁通过，小组件状态测试 6 项通过。未安装或真机复测，后续按 docs/PLAYBACK_REGRESSION.md 验证双挂件和升级场景。

2026-12-13，静态复核小组件播放状态自愈改动，未改业务代码。发现无会话重绘后仍沿用旧播放标记，可能吞掉首次播放点击；播放与暂停共用同一 PendingIntent，延迟点击可能反向执行。旧图标首次点击只校正的行为与 PLW110 既有单击恢复记录不同。Debug 单测和构建通过（Gradle 判定任务均为最新），未做本轮真机复测。

2026-12-13，已将搜索历史单条删除、迷你播放器下一首、桌面播放挂件真实绑定状态与两种尺寸、后台自启动入口、窄屏 4×1 标题同步至 Android。单测、Debug 构建、原型门禁、签名验证通过。PLW110 已直装 build/XMusic-controls-widget-20261213-arm64-debug.apk。[回归结果](PLAYBACK_REGRESSION.md#plw110-搜索历史迷你播放器与挂件设置)记录系统添加页自动关闭及自启动权限限制，真机通过系统桌面手动添加两种挂件验证状态，已清理临时记录和挂件。

2026-12-13，仅调整 HTML 原型。设置和弹窗统一使用“允许后台自启动”，弹窗箭头与文字垂直居中。playback-widget.html 中 4×1 的 250×72 上下排列展示“标题 - 歌手名”，其余尺寸不变。已检查浏览器渲染和原型门禁，未同步 Android。

2026-12-13，用户确认本轮只保留 HTML 原型。docs/ui-prototype/index.html 的设置列表和添加桌面小组件弹窗共用自启动跳转演示，预览参数分别为 ?preview=background-playback 和 ?preview=background-playback#widget。未同步 Compose 或修改 APK。PLW110 的 StartupAppListActivity 和 OptimizationAutoStartActivity 均要求签名权限 oplus.permission.OPLUS_COMPONENT_SAFE。后续实际接入需考虑无法直达时的引导，iQOO 尚未验证。

2026-12-13，AGENTS.md 已记录 adb install -r 直装。桌面指令先校正队列和媒体会话，应用、页面、桌面入口及播放器实际播放变化触发重绘。移除校正闹钟，采用 15 秒心跳、60 秒过期和系统更新。PLW110 [单击恢复、暂停与打开应用校正](PLAYBACK_REGRESSION.md#plw110-入口校正与单击恢复)通过，划掉到首次唤起前仍可能残留图标。单测、Debug、签名与原型检查通过，产物 build/XMusic-widget-sync-20261213-arm64-debug.apk。设置入口及尺寸弹窗在 docs/ui-prototype/index.html，预览参数 ?preview=background-playback#widget，待用户确认后同步 Compose。

2026-12-13，按用户要求直接 adb install -r 覆盖安装 PLW110 真机成功，未弹确认。4×1 冷启动和旧按钮断点续播通过，最近任务上滑两次均复现图标残留，第二次 77 秒后仍显示暂停，校正闹钟消失，系统记录 o-kill(40)。已移除临时小组件，保留新版 APK 安装，音量未改。详见[真机验证](PLAYBACK_REGRESSION.md#plw110-真机上滑验证)。本轮未修改业务逻辑。

2026-12-13，用户补充 iQOO 最近任务上滑后音乐和通知消失，桌面仍显示播放。任务移除时同步下发暂停态，1.5 秒后若进程存活则读取 ExoPlayer 实况校正，定时检查也重新下发视图。仅测 Android 16 隔离模拟器，未验证 iQOO 是否发送回调。单测、Debug、签名通过，交付 build/XMusic-task-dismiss-20261213-arm64-debug.apk。[回归记录](PLAYBACK_REGRESSION.md#最近任务上滑移除)

2026-12-13，用户补充反馈其他设备播放中清理应用后桌面长期不更新。复核发现 recheck 在观察协程活跃时只续约，没有核实实际播放。建议先区分最近任务划掉、普通进程死亡和包强停，再以 Media3 实际状态校正并验证桌面刷新。未改实现，故障设备型号及清理方式待确认。

2026-12-13，修复冷启动初始化失败后跳过 JS 重载和加载期间进程退出导致桌面失联。Android 16 隔离模拟器完成修复前后对照，单测、Debug 构建和 APK 签名校验通过。[验证记录](PLAYBACK_REGRESSION.md#冷启动脚本与进程回收)。用户反馈来自另一台设备，未操作真机安装。交付 build/XMusic-widget-fix-20261213-arm64-debug.apk，未提交。本次未改布局，系统设置强停与普通回收需分开验收。

2026-12-12，已有改动独立提交为 `3bbf5ff`。用户随后明确保留交互，只做底层重构。已接入 PlaybackControls、共享模式轮换和恢复时限，保留 Media3 原生播放暂停及现有五键布局，撤回本轮 HTML 试改。单测、Debug 和隔离包构建通过。Android 9 验证冷启动、旧按钮续播、通知栏切歌与合成音源失败收尾，详见[统一播控回归](PLAYBACK_REGRESSION.md#统一播控底层回归)。待验 PLW110 强停及真实耳机。

2026-12-12，用户同意统一播控方向，并明确纳入播放模式与当前歌曲收藏。模式轮换在队列和小组件快照路径重复定义，需共用规则。详情页和小组件已共享默认收藏读写，保留详情页长按分组，补齐切歌竞态与冷启动同步。未要求新增按钮，交互调整先确认原型。

2026-12-12，核对四处播控。迷你栏与详情页共用 togglePlayback，小组件另走 handleWidgetCommand，通知栏由 Media3 会话处理并部分回调共享控制器。仅核对代码，尚未实施修复。

2026-12-12，仅排查桌面退出后状态残留与冷启动卡住，未改实现。已确认旧暂停指令可能空转、加载和失败都会解绑五键，25 秒等待未覆盖独立解析任务的取消。PLW110 安装版仅注册一个 Provider，未取得本次故障日志。下一步区分普通退出与 ColorOS 强停，跟踪快照、脚本、解析、Media3 和最终刷新，再按确认方案实施。交互变更先确认 HTML 原型。

2026-12-12，用户已确认两种形态。Android 保留原 4×1，新增独立 4×2 入口，共用五个 48 dp 控件。单测、Debug、隔离 Debug 和原型检查通过。Android 9 四实例验证尺寸与跨组件播控通过，音量为 0。真机桌面、Android 12+ 封面尺寸调整和真实封面加载待验。[复跑步骤](PLAYBACK_REGRESSION.md#双形态桌面小组件)

2026-12-12，恢复[4×2 封面与双行信息原型](ui-prototype/playback-widget.html#reference)，保留 4×1 五档。4×2 手机档 452×190 为估算，另有 340×178 原图和 250×170 窄档。浏览器复验八档五键均为 48×48，调节高度到 150、190、230 无遮挡。单测和 Debug 构建通过。待确认后再同步 Android，两行实际高度尚未实测。

2026-12-12，推进[小组件方案 A](ui-prototype/playback-widget.html) 原型，待用户确认后再同步 Android。452×69 为截图比例参考，非设备实测 dp。浏览器在 850 与 360 px 视口验证 452、400、360、330 四档单行居中，250×72 曲名置顶，五档均保留五个 48×48 点击区。复验时切换长曲名、深色和播放状态，检查控件不重叠。单测和 Debug 构建通过。

- **2026-12-12 4×1 单行小组件落地 Android + 原型同步（构建通过）**：按方案 A 改造 `playback_widget.xml` 为单行结构——根 `FrameLayout match_parent` 内仅一层横向 `LinearLayout`（`gravity=center_vertical`、左右 padding 12dp），标题容器 `layout_width=0dp + weight=1`、五键容器 `wrap_content` 贴右，删除封面 FrameLayout、副标题 TextView 与控件行 `gravity="center"`；标题去掉 autoSize 固定 13sp。`playback_widget_info.xml` 改 `resizeMode="none"`、`minWidth=minResizeWidth=250dp`、`minHeight=minResizeHeight=48dp`。`PlaybackWidgetProvider` 删除高度阈值形态判定、按宽度收键、副标题/封面渲染与 Coil 取图链路，状态文案复用曲名行；dimens 改为 40dp 控件 / 9dp 图标内边距 / 10dp 播放图标内边距 / 3dp 圆面 inset；删除 `playback_widget_artwork_background`、`playback_widget_music_note` 两个已无引用的 drawable 与 3 个无用字符串/3 个无用 dimen。门禁：`testDebugUnitTest` + `:composeApp:assembleDebug` 均通过（25s）。原型 `playback-widget.html` 同步为唯一 4×1 形态（330dp 真机档 + 250dp 最窄档），浏览器实测两档卡片 330/250 × 96、五键 40/34px、标题单行且不与按键重叠、末键距右缘 12/8px、控制台零报错。**未在真机验证**，需安装确认 vivo 桌面上的实际留白与点击手感。
- **2026-12-12 4×1 真机问题定位 + 单行方案 A（仅 HTML，待用户选型）**：用户提供真机截图，4×1 在 vivo 上出现「卡片两侧大片空白、标题与按键脱节」。像素测量（903×138px、6.54:1）：五键图标仅占卡片宽 46%，右侧 27% 死区；标题贴左 21px 而按键居中，二者横向相距 222px；内容纵向仅占卡片高 69%。根因是 `playback_widget.xml` 控件行 `gravity="center"` + 固定 48dp 子项，启动器把 4 格给成 ≈330dp 后固定宽度内容居中漂浮；`resizeMode="none"` 只锁缩放，不保证单元格宽度等于声明值。原型新增方案 A（4×1 单行：标题占剩余宽度 + 五键贴右，宽 330dp 与最窄 250dp 两档），并修掉 `.info` 单列 auto 轨道导致长标题溢出压住播放键的问题（改为 `grid-template-columns:minmax(0,1fr)`）。浏览器实测：标题列 86px（最窄档 48px）正确裁切、与首个按键间距 12px（最窄档 8px）、无横向溢出、控制台无报错。**未改 Android 代码**；3×1 与 4×2 仍在页面中供对比。
- **2026-12-12 小组件 3×1 形态恢复 + 播放键图标居中修正（仅 HTML，待用户确认）**：`docs/ui-prototype/playback-widget.html` 重新加入 3×1 单行形态（真实 180 × 70dp，预览按 1.39× 绘制 250 × 96px），在单行高度内纵向堆叠「标题 18dp + 控件 36dp」，五键各 36dp 恰好铺满 3 格宽度，标题左缘 7dp 与最左侧按钮图标左缘重合；4×2 保持原样。播放键三角偏心的根因是 svg 外层 `<span>` 的行内基线在图标下方留出 descender 空隙，截图实测三角包围盒中心相对圆心 dx=+1.5、dy=−2px；改为 `svg{display:block}` + 包裹层 `display:grid;place-items:center` 后，浏览器实测两卡片 dx=dy=0、play path 的 `getBBox()` 垂直中心为 12.0/24。两形态均 `resizeMode="none"` 且尺寸写死，各自需要独立 `appwidget-provider`。**未改任何 Android 代码**；3×1 的 36dp 点击区低于 48dp 无障碍建议值，已在页内标注为待用户取舍项。
- **2026-12-12 小组件原型收敛为固定 4×2 单形态（仅 HTML，待用户确认，已被上一条取代）**：按用户要求从两形态进一步收敛，`docs/ui-prototype/playback-widget.html` 删除 4×1 的全部 DOM / CSS / JS 分支，只保留唯一 4×2 卡片（250 × 170dp），明确不支持缩放：红线表写明 Android 侧 `resizeMode="none"`、`minWidth=minResizeWidth=250dp`、`minHeight=minResizeHeight=170dp`，删除高度阈值形态判定、收键分支与标题 autoSize；曲名 19sp / 歌手 14sp 各自 `maxLines=1`，五键恒定 48dp。浏览器代理实测：`section.widget` 仅 1 个、无 `data-form="4x1"` 节点、指标「单行 ✓ · 控件 5 键 / 48dp」、控制台零报错，深色与无播放记录态正常。网页预览窄宽兜底（44/40/34px 三档）保留但仅作用于浏览器，实体组件不可缩放故恒为标准档。**仍未改任何 Android 代码**；卡片圆角 28dp 仍为待确认项；旧 `playback-widget-4x2.html` 待确认后删除。
- **2026-12-12 小组件原型两形态改版（仅 HTML，待用户确认）**：重写 `docs/ui-prototype/playback-widget.html`，只保留 4×1 与 4×2 两形态，移除 3 格 / 2 格降级与宽度选择。4×1 的 DOM 不再包含副标题与封面节点，固定 13 sp、卡片 70 px 高，`nowrap + 固定行高 + overflow:hidden` 三重保证任何宽度不折第二行；4×2 按用户提供的 vivo 截图改为封面左置（clamp 80–104 dp 方形）、曲名 19 sp / 歌手 14 sp 右置、五键均分铺满。页内新增「真机问题根因与同步红线」表：单行变两行根因为 `OPTION_APPWIDGET_MIN_HEIGHT >= 100dp` 阈值在 vivo / OPPO 等启动器误判、标题 autoSize 字号漂移、横向 resize 触发收键；红线为移除 autoSize、`minResizeWidth=minWidth=250dp`、形态与启动器上报尺寸解耦。验证：浏览器代理核对浅色 / 深色、省略号 / 跑马灯、空态 / 失败态指标均为「单行 ✓」；同源 iframe 在 290 / 250 px 窄宽下实测 `行盒=1、键=5、无横向溢出、收藏键在卡内=true`（窄宽仅收缩网页预览点击区 44/40/34 px，Android 实体组件恒 48 dp）。**未改任何 Android 代码**，等原型确认后再同步；同目录旧 `playback-widget-4x2.html` 为历史草稿，确认后可删；卡片圆角 28 dp（旧 20 dp）为待确认项。
- **2026-12-12 本地 Release 脚本**：在仓库根目录执行 `pwsh -NoProfile -File .\scripts\build-release.ps1 -VersionName 0.1.0-alpha02 -VersionCode 2`。脚本读取本机 Windows 用户的加密签名凭据，运行单元测试、Debug 与 Release 构建，并核对 APK 签名证书与密钥库指纹。验签通过后交付到 `_reference/release/`，文件名含时间戳。本次工作区的 `0.1.0-alpha02`（`versionCode 2`）已签名并通过原型同步检查。
- **2026-12-12 小组件留白同步**：标题由 15 sp 调整为 13 sp，顶边增加留白。播放圆面由 48 dp 缩为 36 dp，四格五键和 48 dp 点击区保留。浏览器核对了 70 px 卡片、标题栏和播放圆面尺寸。Android 9 覆盖安装后测量截图，并实按圆面外的点击区完成合成音频播放与暂停，音量回读为 0。单测与 Debug／隔离 Debug 构建通过。 [播控验收](PLAYBACK_REGRESSION.md#一行小组件留白复验)
- **2026-12-12 小组件断点与高度修复完成**：桌面播放使用只续播当前曲目的入口，直链与媒体准备失败保留断点和队列。Android 9 故障夹具验证 B 的 38000 ms 保留且临时通知释放。旧桌面实例覆盖安装后可纵向缩到一行，新添加默认 4×1。四格新旧实例均保留循环、收藏与三个播控，按钮各 48 dp。221 项单测、Debug／隔离 Debug 和原型同步检查通过。真机 Launcher 与 TalkBack 集中留待设备专项。 [验收和复跑](PLAYBACK_REGRESSION.md#小组件断点与一行布局修复)
- **2026-12-12 用户版小组件复核**：以用户提交的 `a4bce29` 加当前工作区为准。Android 9 覆盖安装后桌面实例可恢复，38 秒断点续播、前后切歌、点击曲名、默认收藏和播放模式均通过。当前默认两行且只能横向缩放。该 Launcher 上四格宽已进入三键分支，五格才出现收藏和模式。两种布局点击区域为 44 dp／40 dp。219 项单测及 Debug／隔离 Debug 构建通过。本次保留用户版 Android 实现。 [小组件复核](PLAYBACK_REGRESSION.md#当前小组件改版复核)
- **失败恢复缺陷**：延迟失败夹具证实小组件临时通知最终释放，但快照从 B 的 2176 ms 覆盖为 A 的 0 ms。先修恢复入口的快照保留，再复跑失败后的打开与重试。自动点击仅观察到一个服务启动编号，重复编号竞态的真机证据继续待验。 [失败实测](PLAYBACK_REGRESSION.md#当前小组件改版复核)
- **2026-12-12 播控恢复与性能试采**：Android 9 隔离包通过 65 秒焦点抢占后的通知续播、详情跳转、小组件进程回收后按断点播放与切歌。播放时媒体音量为 0。Android 16 模拟器在播放验证期间退出，前台准入和跨入口并发仍待稳定设备。固定 300 首榜单暖态滚动采样 20 轮，17 轮有效，3 轮因 UI 树读取失败保留在分母中。暖态起播代理 20/20 有效，p50 为 331 ms，p95 为 371 ms。 [播控回归](PLAYBACK_REGRESSION.md) · [性能采样](PERFORMANCE_BASELINE.md)
- **2026-12-12 播放控件无障碍同步完成**：用户确认原型，Android 实现进度语义、范围及调整动作、48 dp 目标、键盘和模式状态。全屏唱盘随剩余空间等比缩放，给歌名、歌手和歌词预览保留高度。合成播放前媒体音量回读 0，播放中触摸跳转到约 180 秒。210 项单测、Debug／隔离 Debug 构建、HTML 复验及原型同步检查通过。真机 TalkBack 朗读、焦点与手势集中留到最后。 [实测证据与复跑](ACCESSIBILITY_AUDIT.md#android-播放控件实现与复跑) · [剩余清单](REMAINING_TASKS.md)
- Android 9 最终构建通过默认字号、320 dp／1.6 倍字号和未知时长三组自动验收。隔离应用、验收包、音频服务和专用 ADB 映射已清理，模拟器恢复原分辨率和字号，媒体音量保持 0。本轮未操作 PLW110。
- **2026-12-12 自动验收批次完成**：A 修复小组件重复启动命令合并后的服务清理，2 项新增专项通过。全量 210 项单测与 Debug 构建通过。F 在 Android 9 用测试签名 R8 隔离包 9002 覆盖旧包 1，确认 A 断点起播、切 B 和暂停冷重启恢复，播放前回读媒体音量 0。E 的 ADB 冷启动绘制代理与慢帧工具通过合成回归、设备冷启动 20/20 与榜单滚动冒烟。D 的播放控件 HTML 已用无头 Edge 验证键盘、语义树和 320 px／200% 字号。各专项说明含复跑命令及本地证据路径。 [播控](PLAYBACK_REGRESSION.md) · [无障碍](ACCESSIBILITY_AUDIT.md) · [性能](PERFORMANCE_BASELINE.md) · [候选包](CANDIDATE_REGRESSION.md)
- **接手顺序**：在稳定 API 35／36 补播控矩阵与相同快照的跨入口观察。用正式签名候选包复验 WebDAV、弱网缓存、覆盖升级、长暂停及设备权限。固定样本后补首页内容首帧、搜索、实际起播、榜单慢帧和缓存观测，满足阈值才启动性能优化。ColorOS 安装提示、实际抢占、配件和 TalkBack 集中到设备验收。工作区按功能拆分审查，当前批次未分组提交。 [剩余任务清单](REMAINING_TASKS.md)
- **设备收尾**：本次隔离包、专用 ADB 端口映射和合成音频服务已清理，模拟器媒体音量回读 0。PLW110 本次未操作。
- **2026-12-12 自动验收优先**：已在 [剩余任务清单](REMAINING_TASKS.md) 明确先做播控逻辑回归、候选包自动检查、性能试采和无障碍自动检查，人工集中处理原型确认、正式签名环境、真机安装和抢占、TalkBack 与实物配件。本轮性能汇总脚本自检、全量单测、Debug 构建与 Debug APK 验签通过。现有未签名 arm64 R8 产物中确认保留小组件布局及配置，R8 运行时仍待设备验证。
- **2026-12-12 剩余任务汇总**：新增 [剩余任务清单](REMAINING_TASKS.md)，列出 A、D、E、F、G 的待验和启动条件，以及工作区分组提交。本次仅汇总文档，沿用上一轮构建和验收结果。
- **2026-12-12 收藏冷重启验收**：确认移除默认分组中的 `KW:901` 后冷重启，收藏页显示 3 首，首项仍为排序后的同 ID `WY:901`。自定义分组数据保留 `KW:901`。隔离测试包、专用端口映射与音频服务已清理，模拟器媒体音量回读为 0。工作区仍待集成者按功能分组提交。
- **2026-12-12 第二批集成结果**：C 收藏排序和批量移除已同步 Android。Android 9 隔离包验证取消排序保留、保存调整后的顺序、取消批量确认保留、确认移除只删除默认分组选中的平台曲目，同 ID 其他平台及自定义分组保留。全量报告 208 项、0 失败，Debug、UI 原型门禁、无签名 arm64 R8 Release 构建通过。D 播放进度语义与播放模式原型已交用户确认，未改 Android。A 新版设备回归、F 正式签名及覆盖安装、E 完整性能基线和 G 优化仍按各卡的条件继续。
- **2026-12-12 收藏实现门禁通过**：主代理已接手 C，四条新增逻辑回归通过，覆盖旧收藏迁移、排序后重读、跨平台和跨分组隔离、过时草稿保留在途增删、保存失败不更新状态。全量单测、Debug 构建、原型同步检查和 x86_64 隔离测试包构建已通过。后续使用隔离包验证 Android 界面实际操作，同时尝试无签名的 R8 Release 构建，真机覆盖安装需正式签名环境。
- **2026-12-12 收藏接手检查点**：收藏子 agent 因工作区额度耗尽中断，已留下 Android 编辑界面、返回处理、应用接线和原子收藏存储变更。主代理接手，首次全量单测及 Debug 构建已通过，随后补旧版平铺迁移、排序重读、跨平台及分组隔离、旧草稿与保存失败四条回归，正在重跑门禁。设备夹具在本地 `build/favorites-device-prefs.xml`，待用最新独立包跑保存、取消、批量移除和重启。D 的 [播放控件无障碍原型](ui-prototype/playback-accessibility.html)已请求用户确认，Android 实现等确认。D 首启 320 dp／1.6 倍字号模拟器可滚动到底，两决策按钮仍可见。已还原模拟器字号、分辨率及隔离包测试偏好。
- **2026-12-12 E 采样试跑**：Android 9 隔离 Debug 包完成 20 次系统冷启动初始绘制代理采样，全部有效，p50 7285 ms，p95 9153 ms。原始记录在本地 `build/perf-api28-startup-pilot.jsonl`，含测试包摘要。候选包首页内容首帧与搜索、起播、慢帧、缓存仍待测，P2-06 未触发。
- **2026-12-12 第二批开始**：用户确认收藏管理原型，C 继续同步 Android 并补存储回归。D 正在为播放进度与播放模式语义准备独立 HTML 改进原型。E 使用 Android 9 隔离包试跑系统初始绘制时间，当前未采到可用于优化决策的装置基线。F 核对旧包签名可验，当前进程没有配置正式签名环境变量，最新签名及覆盖安装仍待办。
- **2026-12-12 验收补充**：B 的 [歌词偏移验收](LYRIC_OFFSET_VERIFY.md)增加 Android 9 隔离包实测，覆盖正负边界、归零、进程重启、切歌隔离以及正负偏移下歌词高亮与跳转。跨平台隔离有逻辑测试。F 的 [候选包回归单](CANDIDATE_REGRESSION.md)已就绪，逐项区分逻辑、历史设备证据与最新候选包待验。最新签名包、覆盖安装、R8、配件及新版 Android 播控仍待对应设备条件。
- **2026-12-12 并行阶段检查点**：A 的 3 项逻辑回归已合入当前工作区，覆盖系统暂停保存、系统接管后预置和恢复失败后的断点重试。全量单测与 Debug 构建通过，报告合计 204 项、0 失败。A 的 [Android 复验矩阵](PLAYBACK_REGRESSION.md)保留两条待复现的重复指令线索。C 的 [独立收藏原型](ui-prototype/favorites-management.html)通过无头交互验证，已请求用户确认，Android 未改。D 的 [无障碍静态审查](ACCESSIBILITY_AUDIT.md)列出六项发现，设备 TalkBack 待验。E 的 [采样准备](PERFORMANCE_BASELINE.md)与汇总脚本自检通过，设备性能基线待采。B 已在 Android 9 隔离包验证 +10 秒边界、24 秒歌词跳到 34 秒、进程重启后 +10 秒仍在。F 正在整理发布候选验收，已确认历史 alpha02 APK 的 v2 签名，最新包不沿用历史验收结论。
- **2026-12-12 第一批开始**：以当前 `1b74132` 与工作区现有通知、小组件、歌词偏移改动为共同基线。并行开展 A 系统播控测试、C 独立收藏 HTML 原型、E 性能采样准备，主代理负责 B 歌词偏移验收及统一 Gradle。设备集中由主代理使用，媒体音量核对为 0 后才进行播放验证。C 的 Android 实现等 HTML 确认。
- **2026-12-12 并行派工**：新增 [本轮并行派工单](PARALLEL_TASKS_2026-12-12.md)，可按卡分发给其他 AI。优先启动系统播控逻辑回归、收藏原型与性能采样准备。真机和候选包验收排队，性能优化按基线触发。派发前冻结包含未提交和未跟踪源码的同一份基线。本轮更新文档，未派发实施或重跑测试。
- **2026-12-12 待办盘点**：已核对路线图、源码和已有验证记录。P1-06 尚缺性能基线报告及最新候选包的覆盖安装验收，P2-04 已有收藏分组重命名和单首移除，曲目排序与批量移除尚未接入。P2-05 尚缺全链路无障碍专项验收，P2-06 等待性能基线。P2-03 歌词偏移已出现在工作区，现有歌词偏移和播放视图模型报告共 29 项通过，未查到设备验收记录。通知、桌面小组件、迷你播放条深色适配及会话封面的一部分设备复验仍待补齐。本次仅盘点，未重跑测试。
- **通知续播与桌面小组件**：通知和桌面曲目信息共用全屏播放入口。系统媒体会话提供最近播放项，恢复时从本地快照重建完整队列、断点和音源运行态，并在可用时使用完整音频缓存。Android 15 及以上先提升播放服务前台状态，再请求音频焦点。桌面小组件经用户确认 HTML 原型后实现，复用同一播放服务，支持上一首、播放或暂停、下一首，并按事件同步元数据与播放状态。
- **通知与小组件验收**：单测、Debug 构建和原型同步检查通过。Android 9 模拟器使用独立测试包、本地合成音频和独立焦点测试应用，在媒体音量为 0 时验证后台暂停、点通知进全屏播放页、焦点被持续抢占 76 秒以上并锁屏后直接从通知续播，以及从桌面小组件切歌、打开播放页和进程回收后按断点续播。Android 16 模拟器进入播放页后，在两次起播尝试中均退出，无法完成新版系统的焦点回归。PLW110 的安装确认页无法远程读取，小汽音乐及第三方音乐应用的真机复验仍待执行。
- **迷你播放条深色适配**：将固定白色背景改为 Material 3 的 `surface`，与 HTML 原型既有的 `--color-surface` 对应，随系统浅色、深色及应用动态取色更新。单元测试、Debug APK 构建和 UI 原型同步检查通过，未做真机视觉验证。
- **P1-07 音源诊断已接入**。引擎从同一运行状态发布包含脚本标识和代次的快照。初始化失败原子提交失败快照并退休会话，解析结束按代次写入。音源页切源提交后读取最新快照，健康检查继续使用独立沙箱并单独保留报错。对立式审查覆盖迟到的解析、切走再切回、健康检查与播放错误同时存在，并补齐调用方初始化超时时的会话清理。HTML 经用户确认后同步 Compose，Android 9 模拟器对照了初始化失败、实际解析超时与切源三个状态。全量 178 项单测、Debug APK 构建和原型同步检查通过。
- **P1-07 脚本解析清理**。主机把网络和定时器归属到当前派发，由网络或定时回调触发的后续工作继承归属。超时、取消或失败在原生求值锁内清理对应派发的宿主任务和 JS 回调。对立式审查覆盖链式网络与定时器交替、并行解析、初始化时创建的后台任务和切源代次检查，均通过离线回归。
- **P1-04B 跨文件恢复已完成**。恢复先在 IO 上生成完整计划与校验后的脚本文件，持久化旧脚本和涉及的偏好键，再写脚本。偏好、播放快照、恢复时间及事务标记通过一次 SharedPreferences 提交落盘。启动先处理恢复记录再注册系统续播。缺少持久提交标记时回滚，已有标记时保留新值。拟写入未提交时不刷新运行状态，回滚磁盘暂不可写时保留恢复记录。对立式审查覆盖同进程旧快照抢写、提交失败先改内存、未清理旧记录、原脚本文件不存在。隔离 Android 9 模拟器实测只读脚本路径、注入偏好提交失败及提交前后真实杀进程，分别核对原数据保留、冷重启回滚和冷重启保留提交结果。故障注入仅在隔离包。
- **2026-12-11 本地 Release**：从当前工作区构建 arm64-v8a APK，沿用上个本地产物的 `0.1.0-alpha02`（`versionCode 2`）。产物位于 `_reference/release/XMusic-0.1.0-alpha02-local-arm64-v8a.apk`。使用指定 PKCS#12 密钥库签名，`apksigner` 验签通过，签名证书 SHA-256 与密钥库及公钥证书一致。单元测试、Debug 构建和原型同步检查通过。
- **P1-04B 恢复预检**：WebDAV 下载以流式方式限制响应为 8 MiB，恢复先检查版本、结构、脚本标识和播放快照。覆盖按备份实际携带的字段应用，合并保留本地偏好与同标识脚本。空脚本段保留本地文件。Android 音源列表兼容旧数组，写入时将脚本和启用项一起原子更新。对立式审查及离线单测覆盖无效备份停止恢复、旧版缺字段、合并重入与空脚本段。PLW110 本地服务确认拒绝 v99 与超过 8 MiB 的响应，旧版 v1 覆盖成功并在磁盘上验证脚本及启用项、列数更新与保留备份未携带的动态取色设置。偏好、脚本与快照跨文件的持久恢复标记及回滚仍待实现。
- **P1-04A WebDAV 凭据**：Android Keystore 生成 AES-GCM 密钥，配置密文存于 `noBackupFilesDir`，可供系统备份的偏好只保留无用户名及密码的恢复信息。旧格式先验证密文可读，再清理凭据明文。对立式审查覆盖迁移写入先后、异步输入防止旧值覆盖、密文不可读和 HTTP 二次确认。PLW110 独立包用本地 WebDAV 和合成凭据验证升级、清理、重连、损坏后保留服务器及目录、重新加密保存并重连。HTML 与 Android 的失效提示已缩小到 12 px/sp，保存按钮视觉高度 28 px/dp，Android 保留 48 dp 触控区，已对照截图。
- **P1-07 脚本 HTTP 超时**：沙箱代理默认及最长单次请求超时统一为 15 秒，在代理层施加边界，普通日志去除完整请求地址。离线验证初始化取消后挂起网络结束、会话清理并可重载。解析取消时的请求隔离及音源页诊断接入仍待继续。聚合搜索已有离线用例覆盖部分平台可用、可信空结果和全部失败。
- **P1-05A 元数据缓存**：歌词 7 天、封面地址 24 小时新鲜期。过期先展示旧值，同键并发刷新仅一份，错误保留旧值。确认无数据时短记 5 分钟，取消及传输失败可重试。Android 在 IO 上按平台与曲目标识读写并序列化索引、访问时间、迁移及淘汰。封面回填标记来源，避免队列快照回写后绕开后续刷新。对立式审查覆盖 A→B→A 的迟到结果、刷新发起方取消、同 ID 跨平台、旧记录没有时间戳及过期离线。PLW110 注入旧版数据验证无时间戳条目迁移、保留离线值、最近访问置顶、200/400 条上限和坏记录清理。系统会话封面一致性留到候选包复验。
- **睡眠定时卡片与自然结束**：按用户确认的 HTML 原型同步为平台选择风格的两列卡片，并将卡片选择项优先规则写入 `UI_DESIGN_SPEC.md` 第 2.4 节。480×1040 HTML 和 PLW110 真机核对卡片顺序、圆角、主题色描边、勾选及文案。Android 遮罩使用系统调光。对立式审查发现曲尾手动切歌或拖进度会被旧阈值误判、暂停时在途直链返回可能重新起播。现由 Media3 自然结束事件触发暂停，解析期间暂停后只准备歌曲。全量单测、Debug 构建与原型门禁通过。真机以独立包和三段 12 秒合成音频验证临近曲尾手动切歌后继续等待、后台自然结束后暂停，以及锁屏自然结束后 Android 媒体会话为 `PAUSED`。三个固定档位到期由虚拟时钟回归覆盖。
- **2026-12-11 Roadmap 批次**：基线 `d7d7a58`。P2-01 搜索历史、P2-02 睡眠定时、P1-04A WebDAV HTTP 确认均先改 HTML、经用户确认后同步 Android。对照 480×1040 HTML 和 PLW110（Android 16）独立 Debug 验证包截图，修正搜索原型重复清除按钮、Android 定时弹窗底色和按钮对比。实测历史复搜、清除、重启可读，定时选项、倒计时、取消、进程重启归零。定时实际暂停、后台、锁屏与手动切歌仍需用合成音频实播复验。
- **非 UI 对立式审查**：P1-04A 逐次 HTTP 放行覆盖连通性、建目录、上传和下载；拒绝与取消不会发送凭据。WebDAV 专用传输关闭重定向并脱敏传输异常。本地两个端口验证确认后源端收到鉴权，恢复遇到 302 时仅源端收到鉴权 GET。需填写重定向后的直达地址。P1-07 补充聚合搜索部分解析失败与可信空结果的离线回归。后续串行推进 WebDAV Keystore → 恢复事务 → 含修复的发布候选包，独立推进 P1-05A 元数据缓存和 P1-07 脚本故障回归。P2-03、P2-04、P2-05 各自先走 HTML 确认，P2-06 由 P1-06 性能基线触发。
- **音源引导改回居中弹窗（HTML 与 Android 同步）**：按确认口径把上一条删除的播放前弹窗恢复为唯一形态，并同步移除歌单首页内嵌引导卡。弹出时机与 Android 既有实现一致：用户尝试播放（迷你条播放键、曲目行、播放全部、切歌）且未导入任何脚本时居中弹出；「暂不导入」、点遮罩与系统返回均可关闭并继续浏览；「去导入音源」跳转「我的 → 设置 → 自定义音源」并高亮三个导入入口。未导入音源不再走控制器错误条，已导入但初始化失败仍沿用「音源初始化失败，请检查脚本后重试。」。HTML 原型删除 `source-guide-card`、`sourceGuideDismissed` 与 `renderSourceGuideCard()`，改为 `openSourceGuideDialog()`，`guardPlayback()` 在未导入时只弹窗不写错误条；Compose 恢复 `PlaybackSourceGuideDialog`，`App.playWithSource` 重新拦截无音源播放，`SongListScreen` 移除 `showSourceGuide` 等三个参数与 `SourceGuideCard`。验证：无头 Edge（480×1040）确认原型弹窗样式；PLW110（Android 16）确认歌单首页无卡片、歌单详情「播放全部」弹出居中弹窗、「暂不导入」回详情无错误条、「去导入音源」进入音源页（0 个脚本、空态与三个入口正常）。`testDebugUnitTest` 与 `:composeApp:assembleDebug` 通过。本轮未提交。
- **日期**：2026-12-11
- **P2-02 睡眠定时内核**：`core:player` 新增 `SleepTimer`，`SleepTimerPreset` 提供 15 / 30 / 60 分钟与「播完当前曲目」四种预设，`SleepTimerState` 暴露当前预设与预计剩余毫秒。计时基于 `TimeSource.Monotonic`，到期统一走 `AudioPlayerController.pause()`；暂停播放不会中断倒计时；「播完当前曲目」通过 `controller.state` 判定自然结束（`PlaybackStatus.ENDED`、曲目切换或进度回跳），用户手动切歌则跟随新曲目继续等待。重复设置覆盖旧定时，`cancel()` / `reset()` 分别取消与从当前时刻重排。`SleepTimerTest` 新增 9 条回归（三档到期只暂停一次、取消后不到期、暂停中继续计时、重置重算、重复设置覆盖、手动切歌跟随、ENDED 立即暂停、单曲循环重播视为自然结束）。**本轮仅内核，未接入 Koin 与播放页 UI**，入口与剩余时间展示待按 P2-02 契约先在 `docs/ui-prototype/` 确认。
- **P1-05B 发现页首屏缓存生命周期**：新增 `DiscoverCachePolicy`（歌单广场 30 分钟、排行榜 60 分钟新鲜期；每类最多 32 个查询键与 8 MiB 序列化数据）与 `DiscoverCacheIndex`（最近使用顺序 + 淘汰键），并给出统一的缓存键规则。`SongListCacheStorage` / `LeaderboardCacheStorage` 改为带写入时刻的 `loadEntry` / `saveEntry`，旧 `load` / `save` 保留默认实现兜底；`AndroidSongListCacheStorage` / `AndroidLeaderboardCacheStorage` 改为条目 + 索引文件实现，坏记录读取时丢弃。`SongListViewModel` / `LeaderboardViewModel` 按可注入时钟判定新鲜期：新鲜命中零网络请求，`refresh()` 强制回源，同一查询条件已有在途请求时不重复刷新，刷新失败只保留本次条件的旧数据。新增 `DiscoverCacheLifecycleTest` 9 条回归。
- **P2-01 搜索历史持久化与去重**：`feature:search` 新增 `SearchHistoryEntry`、`SearchHistoryStorage`（含 `NoOpSearchHistoryStorage`）与 `SearchHistoryStore`：关键词去首尾空格、按「关键词 + 平台」去重置顶、上限 20 条、一键清空，读取失败或数据损坏回退空列表。`SearchViewModel` 仅在真正提交搜索时 `record`，取消输入不写历史。Android 侧新增 `AndroidSearchHistoryStorage`，以 `[平台标识, 关键词]` 数组的 JSON 存入独立 SharedPreferences。`commonAppModule` 注册 `SearchHistoryStore` 并注入 `SearchViewModel`，`androidAppModule` 绑定 `SearchHistoryStorage`——这是让 Android 持久化 binding 生效的必要改动，不可删。新增 `SearchHistoryStoreTest` 7 条回归，`SearchViewModelTest` 补 2 条提交时机用例。**历史列表展示、点选回填与清除入口的 UI 尚未接入**，按 P2-01 契约先出原型。
- **首启协议页按 HTML 原型修正**：`AgreementGateScreen` 背景此前用默认居中的径向渐变，整屏泛色；现改为与原型 `.first-launch` 一致的顶部居中品牌色光晕（primary 22% 透明度，在最远角距离 56% 处淡出，叠在 `background` 之上）。Logo 由「圆形 + 播放符号」换成原型 `getLogoSvg('vinyl-wave')` 的矢量实现：圆角方块、primary→onPrimaryContainer 线性渐变、双层描边圆环、圆润 X 与中心圆点，画布按 120×120 viewBox 等比缩放。协议卡片改为整卡滚动（滚动容器内 2 dp 内边距），内边距对齐原型 18/16/20；主按钮补品牌色投影，次按钮 40 dp 高、SemiBold，按钮与次按钮间距 6 dp；顶部外边距按原型 52 dp（状态栏之下）。PLW110（Android 16）以珊瑚红预设（关闭动态取色，与 HTML 基准一致）截图核对浅色、深色与滚动行为；因设备动态取色默认开启，未关闭时页面随壁纸偏蓝，属既有全局策略。`testDebugUnitTest` 与 `:composeApp:assembleDebug` 通过；原型未改动，本轮为 Compose 对齐既有原型。
- **首启音源引导（已提交）**：确认此前 Compose 只有播放时阻塞式 `PlaybackSourceGuideDialog`，歌单首页无引导卡，音源页空态无行动点。现改为：`SongListScreen` 在歌单首页内嵌可关闭 `SourceGuideCard`，仅当 `sourcesRestored && scripts.isEmpty() && !sourceGuideDismissed` 时显示，关闭状态本次会话内有效；「去导入音源」直接打开自定义音源页并递增 `importHighlightToken`，`SourceScreen` 收到后滚到顶部并将三个导入入口高亮 1.8 秒；音源页空态改用带「去导入音源」按钮的 `XMusicEmptyState`，点击同样触发导入入口高亮。删除阻塞式弹窗及播放拦截，无音源播放时错误条显示「请先在「设置 - 自定义音源」中导入音源。」，已导入但初始化失败仍沿用既有错误条文案。`docs/ui-prototype/index.html` 同步为首页内嵌卡片与空态行动按钮。提交 `423c81c`（原型 + 音源页）、`4538d4d`（首页卡片，因原型在前置提交而带 `[skip-proto]`）、`d234827`（移除弹窗 + 错误文案 + 回归）。`testDebugUnitTest` 与 `:composeApp:assembleDebug` 通过；本轮未做真机视觉验收。
- **音源诊断引擎侧能力（`core:script`）**：新增 `LxScriptDiagnostics` 只读快照（运行代次、初始化耗时、最近解析耗时、已注册能力列表、失败阶段 `INITIALIZATION` / `REQUEST` 与首行原因）与 `LxScriptFailureKind`（超时 / 脚本异常）。`QuickJsLxScriptEngine` 在初始化成功、超时、异常与解析各分支统一写入诊断，写入前校验代次，避免迟到的结果污染新实例；`healthCheck` 在独立沙箱中完成初始化并按需解析样例歌曲，返回分步耗时与能力列表，不切换、不影响当前播放中的脚本。新增 `LxScriptDiagnosticsTest` 6 条回归（耗时、超时与异常归类、重载后代次隔离、健康检查成功与失败均不串扰）。提交 `be12380`。`feature:source` 现有 `SourceViewModel` 诊断界面仍走自己的 `SourceConnectivityProbe`，尚未接入该接口，接入工作归 P1-07。
- **系统音频与权限实机复验**：PLW110（Android 16）15:40–16:20 一轮复验已写入[实机验证记录](P1_ANDROID_AUDIO_VERIFY.md)，提交 `6835bc1`。媒体键分发通路、音频焦点短暂 / 持续 / 允许闪避三类抢占、通知权限允许与拒绝、前台服务后台 65 秒与灭屏 60 秒保活均通过；通知权限拒绝后未再复现 idle 停服。耳机实物线控与蓝牙断开因无配件记阻塞，未用模拟结果代替；最近任务划掉为 ColorOS `o-stop(40)` 强制停止，应用侧无法拦截。测试包 `com.xmusic.focusprobe` 已卸载，设备已恢复。
- **发布标签重置与 Release 免责声明**：因首发三个包缺少免责声明，GitHub Release 已由维护者先行删除，本轮再删除本地与远端标签 `v0.1.0-alpha01/02/03`（`git push origin --delete` + `git tag -d`），当前仓库无任何标签，本地 `git describe` 兜底为 `versionName = 0.0.0-dev`、`versionCode = 1`。约定等代码稳定后在发布提交上重新打 `v0.1.0-alpha01` 再推标签；届时发布工作流的 `run_number` 已为 4，`versionCode` 会从 4 继续递增，不回退到 1，以保证已安装旧包的设备能覆盖升级。`.github/workflows/release.yml` 的发布步骤改为先 heredoc 写入免责声明与分隔线，再用 `gh api repos/$GITHUB_REPOSITORY/releases/generate-notes` 追加自动生成的变更说明，最后以 `--notes-file` 创建 Release（带后缀标签仍为预发布）。已在 Git Bash 本地验证 heredoc 生成内容与空行分隔，未在 CI 实际发版验证。工作流改动已随 `a25d6ab` 提交。
- **后台切歌前台服务崩溃修复（预置队列）**：`AudioPlayerEngine` 新增 `appendToPlaylist`、`appendCachedToPlaylist`、`playNextInPlaylist` 和 `setOnMediaItemChangedListener`。`Media3AudioPlayerEngine` 在解析成功或命中完整缓存后把下一首追加进播放器队列，`onMediaItemTransition` 上报切歌并回收已播放项；`XMusicPlaybackService` 的 `ForwardingPlayer` 在存在预置项时走播放器内部切换，不再重建媒体项。控制器据此同步队列索引、进度与后续预加载，自动切歌不再经过 IDLE，`stopForeground` / `startForegroundService` 的空档随之消失。新增「预置后自动切歌不重建媒体项」「切下一首优先复用预置项」两条回归，全量 `testDebugUnitTest` 与 `:composeApp:assembleDebug` 通过。PLW110（Android 16）灭屏复验：缓存命中路径 85 秒、网络解析路径 75 秒连续切歌均无崩溃、无 `ForegroundServiceStartNotAllowedException`、无 idle 停服，后台媒体卡片连点下一首正常。通知权限被拒时服务无法转前台仍属系统限制，待与降级策略一并评估。
- **P1-03 七项实机验收（PLW110 / Android 16）**：使用本地合成音频与本地验证脚本复跑，结果写入[实机验证记录](P1_ANDROID_AUDIO_VERIFY.md)。用例 1（音源引导跳转）与用例 7 允许通知路径通过；用例 2 错误条基本通过，重试晃动未逐帧确认；用例 4/5/6 当轮因缺实物配件与第二方播放器未能触发音频焦点而记录未执行，已在后续轮次补做并改写结论（见上一条复验）。用例 3 失败并定位到新缺陷：灭屏连续切歌时应用在 `STATE_ENDED` 后 `setMediaItem + prepare` 造成播放器回到 IDLE，Media3 先 `stopForeground`，恢复时在后台 `startForegroundService` 被拒，封面位图异步回调未捕获 `ForegroundServiceStartNotAllowedException` 导致进程致命崩溃（14:47:36，pid 28338）；同源现象在通知权限被拒时表现为 `Failed to start foreground` 后服务被 `Stopping service due to app idle` 停止。修复方向为预置 `addMediaItem` 并用 `onMediaItemTransition` 推进队列以消除 IDLE 空档，或让前台上限贯穿切歌全过程。验证环境已恢复：真实音源 `hei_music聚合源_2` 与服务端脚本还原，`adb reverse` 与本地 HTTP 服务停止，设备端合成音频与截图清理。
- **锁屏与后台播放生命周期修复（阶段一）**：ExoPlayer 启用 `WAKE_MODE_NETWORK`，锁屏休眠时可继续解析下一首。`Media3AudioPlayerEngine` 监听 `MediaController.Listener.onDisconnected` 并指数退避重连，重连后重新注册播放器监听与媒体动作桥接，当前曲目由控制器重新解析续播；待发指令上限 16 条。`onTaskRemoved` 不再因暂停而停止服务，仅在没有媒体项时停止；服务销毁时清理桥接回调。实现 `MediaSession.Callback.onPlaybackResumption`，通过 `PlaybackResumptionProvider` 从播放快照恢复曲目、并按需重新解析直链，提供者在 `XMusicApplication` 注册。播放快照改为仅由播控侧写入，移除 `MainActivity.onStop` 的重复保存。新增重连后重新解析的回归测试，`testDebugUnitTest` 与 `:composeApp:assembleDebug` 通过。真机验证发现 `setWakeMode` 需要 `WAKE_LOCK` 权限，已补入 Manifest；PLW110 实测灭屏播放时 ExoPlayer 持有 `ExoPlayer:WakeLockManager` PARTIAL_WAKE_LOCK，曲目自然结束后自动切到下一首（谢谢一辈子→伞）。强制 `deviceidle force-idle` 会被 ColorOS 以 `am force-stop` 杀掉进程，属 ROM 行为，不作为应用结论；自然 Doze 与长时间锁屏后的控制按钮仍待验。
- **TRAE 宝接力**：TRAE 宝自动选择模型，按 `P1-07` 脚本部分和 `P1-05A` 元数据缓存分别派工。两项使用同一基线的独立副本，按任务编号回交补丁，Codex 统一审查与集成。基线为 `ac44d73` 加当日工作区，接力说明与本地快照已同步。
- **P1 首批实现与验收**：P1-01 直链缓存按脚本运行代次、平台、曲目、请求音质和降级策略隔离，支持 15 分钟有效期、256 项 LRU 和失败/重载后的旧结果隔离。P1-02 沿用原音频缓存键，只有已知长度且完整覆盖的文件才走无上游的只读回退。清理、禁用重开、容量调低与快速切歌有回归，服务先启动时待宿主提供保存的档位再应用缓存策略。PLW110（Android 16）用无联网权限的独立测试包和合成音频通过完整性、只读缺失零上游调用、实际播完和并发清理检查。全量单测 109 项及 Debug APK 构建强制重跑通过。零导入页面沿用原型引导，P1-03 系统音频七项验收另行推进。
- **产品与技术规划**：以 `ac44d73` 及当日工作区评审代码与产品，已更新路线图并新增实施任务与验收契约。首批优先直链缓存的音源会话隔离、音频完整缓存判定，设备就绪后恢复系统音频实机验证。WebDAV 凭据与恢复方案、元数据缓存策略、性能基线、无障碍和日常功能均已拆成编号任务。此轮仅更新规划文档，未派发实施任务。使用 `--rerun-tasks` 重新执行 `testDebugUnitTest` 和 `:composeApp:assembleDebug` 均通过，真机验收与性能采样仍待相应任务。
- **歌词与封面缓存（缓存优先）**：缓存下沉到 `DefaultMusicSourceRepository`，命中即返回且不再发起网络请求，未命中才请求平台并回写。新增 `TrackMetadataCacheStorage` 抽象，Android 用 SharedPreferences + JSON 持久化，歌词 200 条、封面 400 条按最近使用淘汰。封面补全统一走 `AudioPlayerController.updateCurrentTrackMetadata`，同步播放状态、队列与 Media3 通知栏/锁屏元数据。新增仓储层与播放页缓存命中测试，`testDebugUnitTest` 与 `:composeApp:assembleDebug` 通过，未做真机验收。
- **封面与歌词兜底（P0）**：对照洛雪移动版补齐 `getCover`：小蜗按 `rid` 请求公开封面接口，小枸按 `hash/albumId/audioId` 换图，小企 按专辑 mid 拼图并在无专辑时回退歌手图，小云走 `api/v3/song/detail`，小咪走 `resourceinfo.do` 并支持 `img3/img2/img1`。播放页在列表未带封面时异步补取并回填 UI。歌词在单平台返回空时，按歌名与歌手并发搜索其他平台，按名称、歌手、专辑、时长 ±5 秒打分匹配后重试取词。小枸歌词搜索补上歌名关键词并改用洛雪参数。新增跨平台歌词匹配回归测试，`testDebugUnitTest` 与 `:composeApp:assembleDebug` 通过，未做真机验收；通知栏封面仍使用播放准备时的元数据，本轮未刷新。
- **音源脚本诊断与日志（HTML 与 Android）**：原型已确认。Android 音源卡片分别显示未加载、加载中、加载成功和初始化失败。每个脚本独立记录本次运行中的最近报错，展开可查看可用堆栈。健康检查使用独立沙箱，分别显示初始化和网络结果及实测耗时。初始化失败时跳过网络检查。脚本没有发出请求时，使用兼容的当前曲目、试听记录或收藏尝试解析，仍无请求则显示未检测。PLW110（Android 16）使用独立测试包和三个本地脚本验证了状态隔离、HTTP 200 和实际耗时、未检测分支、初始化失败及堆栈展开，检查未切换当前启用音源。单元测试、常规 Debug 构建和原型同步检查通过。按用户安排暂缓提交。
- **收藏与试听记录空态（HTML 与 Android）**：默认收藏使用爱心图标并说明从全屏播放页收藏歌曲，试听记录使用时钟图标并说明播放后自动记录。自定义分组显示长按爱心添加到该分组的提示，收藏歌单使用自己的空态。Edge 已核对两页 HTML 空态和清空记录后的状态。单元测试、Debug 构建和原型同步检查通过，本轮未做真机验收。
- **歌单广场与详情三态（HTML 与 Android）**：广场使用网格骨架，详情使用曲目列表骨架，两页分别提供无结果与请求失败提示。广场重试保留平台、排序和筛选标签，详情重试保留歌单与来源平台。广场刷新失败时仅保留同一筛选条件的缓存，分页失败在列表底部重试。Edge 已核对 HTML 原型，Android 回归测试覆盖重试条件和空结果。单元测试、Debug 构建和原型同步检查通过，本轮未做真机验收。
- **搜索与排行榜三态（HTML 与 Android）**：已同步加载骨架、无结果与请求失败。搜索平台和关键词可以先编辑后提交，重试与分页沿用上次提交的条件。排行榜重试保留平台和榜单，已有缓存的榜单在刷新失败时继续显示曲目并提示重试。Edge 已核对 HTML 原型，Android 回归测试覆盖原条件重试、空结果和分页。单元测试、Debug 构建及原型同步检查通过。
- **P1 系统音频与权限实机验证（暂缓）**：已准备独立测试 APK 和本地合成音频，七个用例待设备与配件就绪后继续。单元测试和常规 Debug 构建通过。设备条件、验收顺序与待测状态见 [实机验证记录](P1_ANDROID_AUDIO_VERIFY.md)。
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
- **排行榜分类与小枸分页修复**：按洛雪移动版 v1.9.4 对齐小蜗、小枸、小企音乐、小云的榜名、栏目 ID 和顺序。小企 有声榜无音乐曲目详情，暂不展示。小枸改用洛雪的公开榜单接口，页面以每页 100 首取完后续页并保持顺序，网络红歌榜实测 570 首、TOP500 实测 500 首。小云按榜单曲目 ID 补齐仅返回预览详情的榜单。逐榜在线验证小枸 51、小蜗 43、小云 42、小企音乐 24、小咪 9 个榜单均返回曲目。小枸古典榜按曲目哈希去重后为 99 首，小云黑胶 VIP 爱搜榜可取得 50/52 首详情。新增离线回归覆盖接口、解析和小枸整榜播放。全量单元测试、Debug 构建和原型同步检查通过，未做真机页面验收。
- **其余平台排行榜核查**：对照洛雪移动版 v1.9.4，并用 XMusic 当前请求验证全部 22 个已配置榜单。小云 4 榜、小企音乐 7 榜均返回曲目且榜名对应。小蜗 5 榜均返回曲目，`292` 实为铃声榜，`158` 在当前接口名为「短视频热歌小蜗排行榜」，洛雪沿用「抖音热歌榜」。小枸 6 榜中，`23784` 在现用接口缺少 `songs`，洛雪的 `mobilecdnbj.kugou.com/api/v3/rank/song` 通过 HTTP 返回 100 首，直接改成 HTTPS 存在证书域名不匹配。`31308` 和 `31310` 分别对应内地榜和欧美榜。小枸现用接口每页返回 30 首，排行榜页面只请求第一页。小汽音乐未注册到应用，洛雪也无对应的平台。此次仅核查并记录结果。
- **设置页版本修复**：Android 入口从已安装软件包读取版本名称，设置页使用该值。基于当前提交和版本修复文件隔离构建并用正式证书签名，已覆盖安装 PLW110。设置页和 Android 应用信息均显示 `0.1.0-alpha02`。安装前后的应用 UID、数据目录和首次安装时间一致，音源及启用状态、试听记录、播放偏好和 WebDAV 配置已核对。单元测试、Debug 与 Release 构建、原型同步检查通过。
- **小咪音乐排行榜**：按洛雪移动端修正榜名与栏目 ID，改用小咪公开栏目接口并解析 `columnInfo.contents[].objectInfo`。旧接口实测返回 HTTP 200 和 HTML，新接口对保留的 9 个榜单均返回曲目。欧美榜返回业务错误 `302001`，暂不展示。已加入离线回归测试，`testDebugUnitTest` 和 `:composeApp:assembleDebug` 均通过。
- **正式包实机安装**：PLW110 通过 Android 签名轮换从调试签名迁移到正式签名，再覆盖安装 GitHub Release 的 `v0.1.0-alpha02` 原始 APK。已核对安装包 SHA-256、版本号 `2`、应用 UID 与首次安装时间。原音源及启用状态、15 条试听记录和 WebDAV 配置均已保留，冷启动及播放进度推进通过。设置页仍读取 `AppInfo.VERSION` 的固定旧版本号。
- **Android Baseline Profile 评估**：本地 Release APK 已打包依赖库的 `baseline.prof` 和 `baseline.profm`，合计约 6.6 KiB。合并规则包含 Compose 和 Coil，尚无 `com.xmusic` 规则。建议保留现有配置，暂缓自定义 Profile，待首次启动流程稳定后，用真机 Macrobenchmark 对比现状与加入应用规则后的冷启动耗时。GitHub Release APK 手动安装后，由 ProfileInstaller 将规则交给系统后台编译，首启收益尚未实测。单元测试与 Debug 构建门禁通过。
- **Release 优化与实机验证**：已开启 R8 和资源裁剪，移除扩展 Material Icons 依赖并改用 42 个本地矢量图标。补充 QuickJS JNI 对 `kotlin.Unit` 类名的保留规则，修复混淆后的音源初始化失败。正式签名 APK 为 3.94 MB。PLW110 使用与旧包同签名的 Release 实测副本覆盖安装，已验证 URL 导入、JS 初始化与 `musicUrl`、真实搜索返回、退回桌面后继续播放本地合成音频。测试音源已清理，原音源已恢复。单元测试、Debug 和 Release 构建、原型同步检查通过。
- **优化版发布**：`v0.1.0-alpha02` 包含 R8、资源裁剪和本地矢量图标。首发 APK 为 17.16 MB，其中 DEX 占 15.14 MB。优化后本地 Release APK 为 3.94 MB，缩小约 77%。
- **发布配置**：新增 `.github/workflows/release.yml`，推送版本标签后构建、签名并验证 arm64-v8a APK，再发布到 GitHub Releases。带后缀的版本标签发布为预发布。APK 的版本名称来自标签，内部版本号使用发布工作流运行编号。
- **发布验证**：单元测试、Debug 构建、临时密钥签名的 Release 构建和 `apksigner verify` 均在本地通过，已核对 APK 的版本名称和内部版本号。
- **首次发布**：正式签名密钥库和公钥证书已生成并验证，文件保存在仓库之外。发布所需的四项 GitHub Actions Secrets 已由维护者配置。首发标签为 `v0.1.0-alpha01`，发布产物在对应的 GitHub Release 中核对。
- **完成**：同步搜索页平台弹窗与 HTML 原型，修复 `AnimatedVisibility` 的重载解析编译错误。单元测试、Debug APK 构建和原型同步检查通过。已在 PLW110 上覆盖安装并核对版本 `0.1.0-alpha01`（版本号 `1`）。中文 README 已加入 6 张应用截图，图片位于 `docs/screenshots/`。
- **P1 待办**：统一三态页面反馈、音源脚本诊断与日志已同步 Android。系统音频与权限实机验证继续暂缓。
- **已知问题**：`composeApp/.../App.kt:289` 存在重复 label 编译警告（不影响构建）。

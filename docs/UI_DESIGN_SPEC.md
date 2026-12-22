# XMusic UI 设计规范（唯一视觉真源）

> 本规范与可交互原型 [index.html](file:///d:/AndroidDev/Proj/XMusic/docs/ui-prototype/index.html) 保持 **100% 数值一致**，是阶段 B/C 编写 `:core:designsystem` 与各页面 Compose UI 的唯一核对契约。

---

## 1. 设计定位、多套主题色与动态取色策略

- **视觉风格**：清爽流媒体极简风（重封面视觉、大留白、清晰排版层级、轻量化悬浮导航与丝滑共享元素动效）。
- **主题与动态取色优先级**：
  1. **动态取色开关（默认开启）**：在 Android 12（API 31）及以上启用系统壁纸动态取色（`dynamicLightColorScheme` / `dynamicDarkColorScheme`）。
  2. **主流主题色预设（6 套，支持用户在「设置 → 显示设置」选择）**：当用户关闭动态取色，或设备低于 Android 12 / 运行在非 Android 平台时，使用用户所选的主流主题色浅/深双色板。

### 1.1 中性底色与表面层级（6 套主题共享）

| 语义 Token / CSS 变量 | Material 3 槽位 | 浅色值 | 深色值 | 用途说明 |
| :--- | :--- | :--- | :--- | :--- |
| `--color-bg` | `background` | `#F1F2F6` | `#111215` | 页面主背景（浅色带轻微灰度，深色采用温润炭灰） |
| `--color-surface` | `surface` | `#FFFFFF` | `#1A1B20` | 卡片、弹窗、摘要区底色 |
| `--color-surface-container` | `surfaceContainerLow` | `#E7E9F0` | `#22242B` | 分段控件底色 |
| `--color-surface-container-high` | `surfaceContainerHigh` | `#DFE2EB` | `#2C2F38` | 次级按钮、中性徽标底色 |
| `--color-on-surface` | `onSurface` | `#121316` | `#F4F5F8` | 主标题、歌名、正文 |
| `--color-on-surface-variant` | `onSurfaceVariant` | `#646773` | `#9EA2B0` | 歌手/专辑副标题、次要图标、时间戳 |
| `--color-outline-variant` | `outlineVariant` | `#14121316` (8%) | `#17FFFFFF` (9%) | 分割线、封面 `1.dp` 防融底微描边 |
| `--color-error` | `error` | `#D93025` | `#FF6B6B` | 错误文字与状态提示 |

### 1.2 6 套主流主题色板（浅色 / 深色）

| 预设 ID (`ThemePreset`) | 名称 | 浅色 (`primary` / `onPrimary` / `primaryContainer` / `onPrimaryContainer`) | 深色 (`primary` / `onPrimary` / `primaryContainer` / `onPrimaryContainer`) |
| :--- | :--- | :--- | :--- |
| `CORAL` (默认) | 珊瑚红 | `#FA2D48` / `#FFFFFF` / `#FFE4E8` / `#8C0D22` | `#FF4D67` / `#1A0408` / `#4A1420` / `#FFD9DF` |
| `BLUE` | 碧空蓝 | `#007AFF` / `#FFFFFF` / `#E1F0FF` / `#003A75` | `#4DA3FF` / `#001D3D` / `#0A315C` / `#D1E7FF` |
| `EMERALD` | 翡翠绿 | `#10B981` / `#FFFFFF` / `#D1FAE5` / `#065F46` | `#34D399` / `#022C22` / `#064E3B` / `#A7F3D0` |
| `VIOLET` | 星云紫 | `#7C3AED` / `#FFFFFF` / `#EDE9FE` / `#4C1D95` | `#A78BFA` / `#1E0B4B` / `#3B1A78` / `#DDD6FE` |
| `AMBER` | 琥珀橙 | `#F97316` / `#FFFFFF` / `#FFEDD5` / `#7C2D12` | `#FB923C` / `#2E1004` / `#5C2109` / `#FED7AA` |
| `MONOCHROME` | 极简墨 | `#18181B` / `#FFFFFF` / `#E4E4E7` / `#18181B` | `#F4F4F5` / `#111215` / `#2E3038` / `#F4F4F5` |

---

## 2. Typography、Spacing 与 Radius

### 2.1 Typography Scale（排版字阶）
| 角色名 | 映射 `MaterialTheme.typography` | 字号 (`sp`) | 行高 (`sp`) | 字重 (`FontWeight`) | 字距 (`sp`) | 截断规则 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `PageTitle` | `headlineMedium` | `28` | `34` | `Bold (700)` | `-0.4` | 单行 |
| `SectionTitle` | `titleLarge` | `18` | `24` | `SemiBold (600)` | `0` | 单行 |
| `CardTitle` | `titleSmall` | `14` | `19` | `SemiBold (600)` | `0` | 最多 2 行省略 |
| `TrackTitle` | `bodyLarge` | `15` | `20` | `Medium (500)` | `0` | 单行省略 |
| `TrackSubtitle` | `bodySmall` | `12` | `16` | `Normal (400)` | `0` | 单行省略 |
| `Badge` | `labelSmall` | `10` | `12` | `Bold (700)` | `0.2` | 单行 |
| `NavLabel` | `labelMedium` | `11` | `14` | `SemiBold (600)` | `0` | 单行 |

### 2.2 Spacing & Radius（4dp 网格）
- **间距 (`XMusicSpacing`)**：`xs = 4.dp`、`sm = 8.dp`、`md = 12.dp`、`lg = 16.dp`（页面统一水平内边距）、`xl = 20.dp`、`xxl = 24.dp`。
- **圆角 (`XMusicShapes`)**：`xs = 6.dp`、`sm = 10.dp`、`md = 14.dp`、`lg = 20.dp`、`full = 999.dp`。

### 2.3 图标、音质徽标与进度条圆润规范
- **全应用圆润图标规范**：Compose 端所有系统/操作/导航/播控图标统一使用 `Icons.Rounded.*`（如 `PlayArrow`、`Pause`、`SkipNext`、`SkipPrevious`、`QueueMusic`、`Search`、`Settings` 等），播放量小角标等自定义小图标采用 `StrokeJoin.Round` / `StrokeCap.Round`，**禁止使用尖锐直角图标或硬编码 `▶` 字符**。
- **音质徽标 (`XMusicQualityBadge`)** 使用无描边色块，圆角 `5.dp`，高度 `17.dp`，水平内边距 `5.dp`。`SQ` / `24bit` 使用主题容器配色，当前歌曲加深色差，`HQ` 和能力标签使用中性色。
- **容器与浮层** 普通卡片、弹窗、底部浮层、Mini 播放器和 Popup 不绘制外围装饰线。设置分组间距 `24.dp`，分割线从文字左侧开始。Popup 和尖角共用底色，浅色使用 `surface`，深色使用 `surfaceContainerHigh`。保留封面防融底、焦点和错误描边。
- **选择状态** 音源、分类、弹窗和 Popup 选项使用 `1.5.dp` 主题色边框，保留已有勾选或状态胶囊。当前播放行仍使用主题容器底色，导航和分段标签沿用原有指示器。参见[浅深色对比原型](ui-prototype/outline-comparison.html)。
- **分类高度** 发现排序、排行榜和搜索结果的分段条共用 `XMusicTokens.kt` 中的 `XMusicCategoryDefaults`。灰底高 `30.dp`，上下各留 `2.dp`，选中胶囊高 `26.dp`。收藏分类沿用同一背景高度并保留描边。点击区域至少高 `36.dp`。H5 对应 `--category-height` 和 `--category-inset`。
- **分类操作** 发现默认显示漏斗，排行榜超过四个榜单时显示四宫格。两个入口共用与分类条等高的圆底、`18.dp` 线性图标和至少 `36.dp` 的触区。全部榜单入口保留榜单数量的读屏说明。
- **筛选名称** 筛选生效时右边缘固定，圆底向左展开为主题色浅底胶囊，显示 `12.sp` 分类名和 ×。名称最多展示四个汉字宽度，超长单行省略，读屏保留全名。名称与 × 之间用 `1 × 12.dp` 浅色竖线分隔，分别提供独立点击和读屏操作。名称打开筛选弹窗，× 直接清除分类并保留排序。清除区在胶囊内占 `26.dp`，触区向外扩展。
- **筛选动画** 展开和换标签用 220ms，点 × 后立即用 180ms 收起，旧内容在前 120ms 淡出，新内容从第 50ms 淡入。排序间距同步变化。收起期间不响应重复点击，结束后恢复漏斗入口。
- **进度条两端全圆角与环形进度规范**：`MiniPlayerBar` 采用 **34.dp 环形进度包裹播放/暂停键**（`2.2.dp` 描边、`StrokeCap.Round`，底轨 `onSurface.copy(alpha = 0.14f)`，进度弧 `onSurface`），`FullPlayerScreen` 进度条保持全圆角细轨（`CircleShape`）。

### 2.4 卡片式选择项

- 弹窗或设置页展示少量离散选项时，优先使用可整卡点击的选择卡片。参考平台选择弹窗。短标签可排成两列，长标签可换行，卡片随文字增高。
- 默认卡片采用 `12.dp` 圆角、`8.dp` 间距、`12.dp` 水平内边距。用于定时档位等独立选项时，最小触控高度为 `48.dp`。
- 未选中卡片用 `surfaceContainer` 底色和 `onSurface` 文字。选中卡片用 `surface` 底色、`onPrimaryContainer` 文字、`1.5.dp` 主色描边和右侧 `16.dp` 圆形勾选标记，辅助技术应能读出选中状态。
- 睡眠定时按两列展示「15 分钟」、「30 分钟」、「60 分钟」和「播完当前曲目」。点选立即生效，剩余时间与选中档位在弹窗内同步更新。

---

## 3. 动效与共享元素转场契约（Motion Spec）

为消除页面切换生硬感，阶段 B/C 必须严格按以下参数在 Compose Multiplatform `1.7.3` 中落地动效：

| 转场场景 | 视觉行为 | 时长与缓动曲线 | Compose 1.7.3 实现方案 |
| :--- | :--- | :--- | :--- |
| **MiniPlayerBar ↔ FullPlayerScreen** | 专辑封面从迷你条黑胶内芯 `32.dp`（正圆 `CircleShape`）平滑放大飞升至全屏黑胶内芯 `172.dp`（全程正圆 `CircleShape`），**且全程保持单一连续旋转相位角无角度跳变**；背景淡入、控件错峰渐入；收起时反向飞回 | 展开 `380ms` / 收起 `340ms`，`FastOutSlowInEasing`（对应 `cubic-bezier(0.22, 1, 0.36, 1)`） | 根容器包裹 `SharedTransitionLayout` + `AnimatedContent(targetState = showFullPlayer)`，两处正圆封面使用同一 key 的 `Modifier.sharedElement(...)`；在 `App.kt` 根层以 `LaunchedEffect(isPlaying)` + `withFrameNanos` 维护单一 `vinylRotationDegrees`（`15f deg/s`）并同时传入迷你黑胶、全屏黑胶与共享元素内芯，**严禁各组件各自使用 `rememberInfiniteTransition`** |
| **主 4 Tab 切换** | 淡入 + 轻微纵向位移（`8.dp -> 0.dp`） | `220ms`，`LinearOutSlowInEasing` | `AnimatedContent(targetState = currentTab)` |
| **二级页进出（歌单详情 / 显示设置 / 音源管理）** | 全屏覆盖，右侧滑入（`100% -> 0%`）+ 淡入，返回时向右滑出；底部导航栏同步向下平滑收起/恢复 | `320ms`（底栏 `280ms`），`FastOutSlowInEasing` | `AnimatedVisibility` + `slideInHorizontally { it } + fadeIn()` / `slideOutHorizontally { it } + fadeOut()`；底栏使用 `AnimatedVisibility(visible = !hasOverlay)` + `slideInVertically { it }` / `slideOutVertically { it }` |
| **MiniPlayerBar 上下文显隐** | 设置 Tab、显示设置页、音源管理页自动隐藏；歌单详情页保留悬浮并随底栏收起平滑下沉至手势安全区上方 | `280ms`，`FastOutSlowInEasing` | `AnimatedVisibility(visible = showMiniBar)` 配合 `slideInVertically { it } + fadeIn()` |
| **全屏播放页 封面态 ↔ 歌词态** | 柔和淡入微缩放切换 | `240ms` | `AnimatedContent(targetState = state.showLyrics)` |
| **播放队列弹窗** | 背景遮罩淡入 + 底部 Sheet 弹性上滑 | `300ms` | Material 3 `ModalBottomSheet` |

---

## 4. 首页歌单多列自适应规范（2 / 3 / 4 列）

用户可在「设置 → 显示设置」中切换首页歌单列数，各列数度量如下：

| 列数 | 网格间距 | 封面圆角 | 标题字号 / 行高 | 作者副行 | 播放量角标（左上角、无背景、单行不换行） |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **2 列（默认）** | `14.dp` | `18.dp` | `14.sp / 19.sp`（最多 2 行） | 显示（单行省略） | 耳麦图标 `12.dp` + `11.sp`（带柔和投影） |
| **3 列** | `10.dp` | `14.dp` | `13.sp / 17.sp`（最多 2 行） | 隐藏 | 耳麦图标 `11.dp` + `10.sp`（带柔和投影） |
| **4 列** | `8.dp` | `12.dp` | `11.5.sp / 15.sp`（最多 2 行） | 隐藏 | 耳麦图标 `10.dp` + `9.sp`（带柔和投影） |

---

## 5. 12 个页面/弹层与状态映射

1. **全局导航壳 + 悬浮 `MiniPlayerBar`**：
   - 底部三栏为**发现 / 排行榜 / 我的**。常规态高 `56.dp`（`22.dp` 圆润图标 + `11.sp` 标签），精简态隐藏图标，高 `46.dp`，文字居中 `15.sp`（选中 `Bold` + `primary`，未选中 `Medium` + `onSurfaceVariant`），均含 `navigationBarsPadding()`。
   - 三页标题旁使用直径 `34.dp` 半透明搜索按钮，点击范围 `44.dp`，图标 `20.dp`。从实际按钮中心用 `320ms` 展开至搜索框，返回时用 `280ms` 收回，图标在各自位置淡入淡出。搜索隐藏底栏，键盘显示时隐藏迷你条。
   - 悬浮黑胶胶囊迷你条（`MiniPlayerBar`）：高 `48.dp`，全圆角胶囊（`CircleShape`），左右外边距固定 `14.dp`（隐藏与显示水平内边距保持一致，防止横向位移）。左侧 `48.dp` 黑胶唱片外环 + `32.dp` 圆形专辑内芯（与全屏黑胶共享同一旋转相位角）；中间单行 `歌名`（`14.sp SemiBold`）+ ` - 歌手`（`13.sp Normal`）；右侧 **34.dp 环形进度播放/暂停键**（居中 `16.dp` 圆润图标）+ **24.dp 圆润三线带播放标队列图标**。设置 / 显示设置 / 音源管理全屏二级页自动隐藏；「我的」主页、歌单详情与「我的收藏」保留悬浮。无迷你条时列表底部留白 `84.dp`，有迷你条时留白 `140.dp`（二级页全屏时 `24.dp` / `84.dp`）。
2. **发现**（`SongListScreen.kt`）默认三列，支持 2 / 3 / 4 列切换。发现与排行榜默认小枸音乐，优先恢复已保存的选择。平台选择在标题行右侧，排序与筛选独占下一行。向下浏览收起标题，向上回滚恢复，筛选始终吸顶。
3. **歌单详情页**（`SongListDetailScreen.kt`）：右侧滑入、`132×132` 封面头图、主色「播放全部」胶囊、`XMusicTrackRow` 列表。
4. **排行榜**（`LeaderboardScreen.kt`）与歌单页共用平台文字按钮，高 `40.dp`，无常驻底色和边框。`13.sp Medium` 平台名称与 `14.dp` 下箭头间距 `4.dp`，展开时箭头旋转 180°。保留横向榜单芯片、摘要卡片与前三名序号高亮。
5. **搜索页**（`SearchScreen.kt`）使用高 `46.dp` 的圆角搜索框，底色为 `surface`。平台入口沿用同款箭头，与输入区之间留白 `8.dp`，无竖分割线。仅输入聚焦时显示 `1.5.dp` 主题色描边，底色不变。搜索结果行封面为 `46×46.dp`。
6. **全屏播放页**（`FullPlayerScreen.kt` 拆分为封面/歌词/播控子组件）：氛围渐变背景 + 顶部落针/抬针动画唱针（`360ms`）+ `254.dp` 黑胶旋转唱盘（外包 `272.dp` 柔和半透明光环）+ `172.dp` 正圆共享元素专辑内芯（点击唱盘或双行歌词预览切换歌词态）+ 细轨进度条 + **5 键均分主控栏**（循环模式 / 上一曲 / `64.dp` 播放暂停 / 下一曲 / 播放队列，队列图标与迷你条完全一致，无独立歌词切换按钮）。
7. **播放队列弹窗**（`PlayQueueSheet.kt`）：高圆角底部弹窗 + 清空 + 当前高亮与单行移除。
8. **「我的」主页**（`MineScreen.kt`，**第 4 Tab**）：大标题「我的」+ 分组圆角卡片，包含「我的收藏（展示收藏数，点击进入全屏二级页）」与「设置（展示当前摘要，点击进入全屏二级页）」。
9. **我的收藏页**（`FavoritesScreen.kt`，**全屏二级页**）：右侧滑入（隐藏底栏，保留迷你条），顶部返回我的 + 「播放全部」主色按钮 + 收藏歌曲列表（与全屏播放页收藏状态联动）+ 空态。
10. **设置页**（`SettingsScreen.kt`，**全屏二级页**）：右侧滑入（隐藏底栏与迷你条），分组圆角卡片，包含 **「外观与显示 → 显示设置」**、「音源与播放（自定义音源管理 / 偏好音质）」、「关于」；左侧图标**去掉圆角底色框**，使用 `28.dp` 中性主色（`onSurface`）圆润双层质感图标。
11. **显示设置页**（`DisplaySettingsScreen.kt`，**三级全屏页**）：右侧滑入（隐藏底栏与迷你条），提供「首页歌单列数（2/3/4 列，带迷你网格预览图）」、「导航栏精简（只显示文本）开关」、「系统动态取色开关」、「6 套主流主题色网格」。
12. **自定义音源管理页**（`SourceScreen.kt`，**三级全屏页**）：右侧滑入 + 3 列导入操作卡片 + 激活态高亮脚本列表。

---

## 6. 阶段 B/C 状态持久化补充说明

为支持「显示设置」与「我的收藏」跨重启持久化，阶段 B/C 需在 `:core:model` 新增纯 Kotlin 不可变数据类 `DisplayPreferences(val playlistColumns: Int = 2, val themePreset: ThemePreset = ThemePreset.CORAL, val dynamicColorEnabled: Boolean = true, val compactNavigationBar: Boolean = false)`，并提供本地收藏曲目列表与显示偏好的跨平台持久化接口（不改动任何现有 `core:source` / `core:player` / `core:script` 业务逻辑）。

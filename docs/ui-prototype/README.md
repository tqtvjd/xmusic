# XMusic UI 交互原型（Vite + 原生 JS/CSS 模块）

本目录是 XMusic 的唯一 UI 原型真源，采用 **Vite + 原生 ES Modules + 原生 CSS** 组织为轻量前端工程，实现「公有抽离、页面独立、协作零冲突」。

## 播放器返回路径验收

从[封面](./?page=player-cover&demoArt=1)点歌手，或从封面的更多菜单查看专辑。歌手与专辑详情统一隐藏迷你栏。右上角搜索与歌单详情共用展开动效。点放大镜或按 Esc 收起并保留筛选，圆点提示仍在筛选。点叉号先清空，再点收起。返回键先收起搜索，再逐层返回。

在歌手的专辑标签进入专辑，再点击原歌手，应复用原来的标签和位置。继续返回应退出这条路径。不同详情最多保留四页，重复点击当前项不会新增历史。详见[导航方案](../PLAYER_NAVIGATION.md)。

## 评论窗口

[打开歌曲评论](./?page=comments&demoArt=1)。默认占屏幕高度的 76%。点右上角双箭头切换全屏，也可拖动标题区或把手，松开后停靠到较近的高度。列表内滑动只滚动评论。切换高度保留排序和已展开的回复，靠近末尾时自动贴底。

Esc 依次退出图片预览、全屏评论、评论窗口。叉号直接关闭评论，重新打开恢复默认高度。

## 快速启动

[发现页烟花](./?preview=spring-motion&page=discover) 以 14 秒为一轮，金柳、珠环、牡丹和菊花交错升空，每次最多两朵。[排行榜烟花](./?preview=spring-motion&page=leaderboard) 沿用左右图层原有时差。全屏播放收藏只在按钮附近短暂绽放。系统开启减少动态效果时停用动态烟花。

新春动效可通过 [发现页](./?preview=spring-motion&page=discover) 和 [全屏播放](./?preview=spring-motion&page=player) 直接预览。入口使用本地示例皮肤和模拟播放，不保存主题选择。频谱按模拟节拍绘制，可在封面动效中单独关闭「暖光与金色律动」。暂停、歌词切换和系统减少动效均会停止律动。

```powershell
# 首次安装依赖
npm --prefix docs/ui-prototype install

# 启动本地热更新预览（默认 http://127.0.0.1:5173/）
npm --prefix docs/ui-prototype run dev

# 打包构建校验（检查 JS/CSS 语法与模块导入）
npm --prefix docs/ui-prototype run build
```

## H5 主题皮肤

从「我的 → 设置 → 主题皮肤」选择「新春版」或「默认主题」。也可在右侧控制台的主题色下方直接切换，在同一位置对比发现、播放封面和歌词。浏览器按站点保存皮肤选择。使用皮肤期间暂停动态取色和主题色选择，切回默认后恢复，外观模式与歌单列数仍可调。

- `/?page=skins` 直接进入皮肤列表，沿用原型数据。
- `/?demoArt=1&page=skins` 打开精修图演示数据，使用模拟的正常音源状态。选中新春版后可从控制台打开「发现」或「全屏封面」。演示图片在 `public/demo-art/`，两种主题都能显示，与皮肤包无关。
- `/?demoArt=1&page=player-cover` 直接查看当前主题的播放页。演示入口不强制覆盖用户选择。
- 使用 Vite 服务访问，以便通过 HTTP 加载清单和素材。执行 `node --test docs/ui-prototype/tests/skin-schema.test.mjs` 校验索引、协议和文件。

### 新春版页面对照

- 发现使用金羊和烟花，排行榜使用山峦日出与唱片，「我的」用中国结和梅花。灯笼保留在皮肤预览与播放页。搜索、收藏和试听记录的操作栏留给输入、筛选和管理按钮。
- 歌单详情保留沉浸封面与滚动吸顶。设置、备份、音源、音效、协议与组件画廊共用暖色表面，队列和弹窗沿用相同描边。危险、次级和禁用操作保留原语义。
- 可在控制台切换浅色、深色、纯黑，再切回默认检查原偏好。页面样式按材质能力挂载，页头和播放组件见 `src/styles/skin-components.css`，内容与浮层见 `src/styles/skin-surfaces.css`，首页与缺图回退见 `src/styles/skin-home.css`。

### H5 通用主题模板 V4

应用控制结构、字号、按压、转场和跳转。换肤包从以下预设选择展示形式，不能注入 CSS、脚本或自定义布局。换肤不改用户当前的歌单列数、导航模式与外观偏好。这里的 V4 是 H5 设计迭代，清单仍使用 schemaVersion 1。

| 可选字段 | 缺省表现 | 可选预设 |
| --- | --- | --- |
| `components.layout.feature` | `standard` 常规推荐位 | `compact` 紧凑，`grid` 纯网格，首张歌单回到列表 |
| `components.layout.chartArt` | `covers` 前三封面 | `record` 唱片 |
| `components.layout.ornamentMotion` | `still` 静态 | `reveal` 推荐位装饰单次入场，尊重减少动态效果偏好 |

播放器先保证曲名和操作区，再按可用高度缩放唱片和唱针，极短屏只显示当前歌词。建议覆盖 320×568、320×640、375×667 和 412×915，检查歌词与工具栏间距、榜单播放中名次、换肤触底和导航模式。

- 普通配色直接由 `src/styles/scene.css` 从主题色派生渐变、唱片纹理和缺图占位。皮肤可用 `components.scene` 定义渐变两端 `start`、`end`，以及文字 `foreground`、强调色 `highlight`。请在渐变两端检查文字对比度。
- `assets.featureDecor`、`assets.chartDecor`、`assets.libraryDecor` 分别对应推荐、榜单和收藏。横向插画左侧留出标题，收藏图以近方形构图，边缘可裁切。插画不包含按钮或业务文本。未提供插画时直接显示渐变，发现页复用当前歌单封面作为柔焦背景。播放器取色见 V7。
- `tests/fixtures/tide.json` 是无装饰图的测试主题，不在正式皮肤列表中。用同一组演示封面比较默认、新春和无插图主题，另关掉演示数据检查缺图回退。

### 首页底栏与换肤

在「我的 → 设置 → 显示设置 → 精简导航栏」切换，桌面控制台也可直接切换。下列高度为面板本身，另留底部间距和安全区。

- 普通模式上方为独立的 54px 播放胶囊，下方为无底板的三项导航，间距 7px。总高 110px，向下浏览收至 104px。曲名和歌手固定双行，点唱片或曲名进入全屏。
- 精简模式 C 的导航、唱片和播放键固定并排，高 56px。点唱片原位展开或收回上方控制面板，面板不改变滚动占位。点曲名或上划唱片进入全屏。收藏、上下曲、播放队列和进度拖动复用现有模拟播放状态。切歌和全屏返回保持展开。
- 面板慢拉 34px 或快速下甩至少 16px（松手前 80ms 内速度达到 0.55px/ms）可收起，慢速短拉回弹。点击外部、继续向下浏览、切换 Tab 或在底栏按 Escape 也会收回。展开 280ms，常规收回 220ms，进入详情时缩短至 170ms 并与播放条展开同步。面板逻辑与样式见 `src/pages/player/dock-panel.js` 和 `dock-panel.css`。
- 首页、歌单详情、收藏与试听记录共用一个常驻播放条。路由通过 `syncPlayerDock` 传入导航和播放条的可见性、用户的精简偏好。普通模式播放条随导航升降，精简模式导航整组收放，播放条固定右边缘向左展开，先给曲名留出宽度，再显示下一首与队列。两种模式最终均为 54px 双行播放条。设置等原本隐藏播放器的页面仍隐藏，关闭迷你条时导航独占整行。
- V5 使用 `--dock-progress` 表示首页 0 到二级页 1 的进度。歌单详情与播放条共用进度，进入 320ms、返回 300ms，深滚后返回 220ms。普通二级页使用相同曲线和 280ms 时长。支持中途反向及减少动态效果。导航退场即禁用，返回至进度不高于 0.08 时才恢复。精简模式的下一首与队列在展开至 94% 后才可操作，播放键和唱片全程跟随实际位置。
- 可选材质 `materials.miniPlayer` 同时用于首页、二级页、精简展开面板及桌面歌词浮层。可在 `components.miniPlayer` 中指定 `foreground`、`secondary`、`progressColor`、`borderColor`，分别控制主文字与图标、次要文字、进度环和边缘。未提供专属材质时使用动态深色渐变。导航独立取色。
- 可在 `colors.light`、`colors.dark`、`colors.amoled` 中提供 `dockSurface`、`dockInk`、`dockAccent`、`dockLine`、`dockShadow`、`dockTint`，依次控制底色、正文、选中与进度、分隔线、阴影和渐变着色。可选的 `dockPanelSurface`、`dockSecondaryInk`、`dockHighlight` 作为旧面板配色、辅助文字和玻璃边缘高光字段。只接受 #RRGGBB 或 #RRGGBBAA，缺省从界面配色派生。纯黑模式先继承深色。模式、字号、交互、动画和布局不由皮肤包指定。

### V6 全屏播放转场

普通首页和二级页面的完整播放条支持点击歌曲或上划进入全屏。精简导航下，点唱片切换面板，上划右侧胶囊任意位置（含播放键）可直接进入全屏。展开面板后，点按或上划歌曲信息进入全屏，下拉面板收起，进度条保留独立拖动。下拉全屏封面、歌词页标题区或点击收起键，回到进入前的布局。歌词正文保留滚动。

| 入口 | 进入封面 / 返回 | 共享元素 |
| --- | --- | --- |
| 普通和二级页 | 400 / 340ms | 唱片、双行文字和播放控件从原位移动 |
| 精简收起 | 420 / 360ms | 唱片与播放键持续可见，文字在全屏目标处显现 |
| 精简展开 | 380 / 340ms | 面板中的双行文字、收藏、上下曲、队列、时间和进度同步过渡 |

从迷你进入歌词页为 360ms，返回为 320ms。松手按剩余距离和速度接续，取消回到起点。系统减少动态效果时保留手势，松手直接落位。键盘可用 Escape 退出全屏。

应用在 `src/pages/player/player.js` 选择当前布局、测量锚点并维护同一播放状态。`player-surface.js` 控制背景边界，`panel-transfer.js` 绘制转场中的辅助控件。共享图层不接管业务状态，动画期间禁用两端静态控件，落位后恢复。材质沿用现有主题字段，主题包不提供轨迹、时长、手势或脚本。

### V7 动态取色与沉浸式播放器

打开 `/?page=playlist&demoArt=1`，依次切换前四首可对照暖棕、松绿、绛红、夜蓝。原型六首主曲目默认带本地示例图，`demoArt=1` 另启用节日歌单，`demoArt=0` 关闭曲目图片。图片只作演示。无图、全透明或解码失败时使用默认石墨灰或主题基色，皮肤占位图不参与取色。

- `src/pages/player/album.js` 居中裁取封面，用 32×32 像素生成代表色，最多缓存 48 组采样结果。图片就绪前保留上次材质。仅最后一次切歌请求能更新画面。唱片内部 310ms 淡入新图，背景颜色从当前帧过渡 680ms，系统减少动态效果时直接切换。
- 迷你条、展开面板和二级页共用深色渐变。上划时渐变从可见胶囊或面板延展，逐渐叠入全屏柔光。歌词页额外叠加 27% 黑色。导航继续跟随页面明暗。
- H5 清单顶层可选 `playerPalette`。策略 `mode` 可选 `adaptive`（默认，随封面）、`fixed`（固定基色）、`blended`（融合）。后两种要求 `baseColor`，自适应时该色仅用于缺图。可选 `accentColor`，两者仅接受 #RRGGBB。融合还需指定 `themeWeight.mini` 和 `themeWeight.fullscreen`，范围 0～1，表示主题占比。新春预览分别取 0.8 和 0.6。算法统一限制亮度，皮肤不控制脚本、时长或布局。
- 兼容未声明策略的旧皮肤，优先保留其自带的 `materials.player` 和 `materials.miniPlayer`。声明策略后由色板接管背景，主题装饰、唱针和唱片贴图仍独立生效。

#### Compose 对照验收

- 以普通首页、精简收起、精简展开、歌单详情四处为起点，分别进入封面和歌词，再下拉返回。原来展开的精简面板应保持展开，进度拖动与面板下拉分别响应，不能意外切歌。试验手势中途取消或反向，观察文字、播放键和进度线有无重影。
- 在浅色、深色和纯黑外观下分别核对默认和新春主题。切歌后立即打开全屏，核对背景接续；缺图或加载失败时应回到当前主题兜底色。切到设置或打开弹窗时，检查播放器专用浅色前景没有影响应用表面。系统动画关闭时仍可通过上划和下拉切换页面。

### 正式合入的新春皮肤与模拟下载原型

- `public/skins/spring-2027/` 已合并原有基础包与 V5 预览差异，包含完整 `version: 5` 的 `manifest.json`（含 `onPrimary`、V4 布局预设、V5 底栏配色、V7 `playerPalette`）及全部 17 张 WebP 资源。临时预览目录 `public/skin-previews/` 与 `src/skins/previews/` 已清理。
- 「我的 → 设置 → 主题皮肤」已补齐远程 ZIP 下载状态机模拟（未下载 / 进度下载与取消 / 校验安装中 / 使用中与更新 / 删除 / 失败重试 / `MissingInstalledSkin` 恢复引导），桌面控制台「即时切换皮肤」下方提供失败、更新与缺失主题模拟开关。

### 添加或替换皮肤

1. 在 `public/skins/` 创建以小写字母开头、仅含小写字母、数字和连字符的目录。以 `spring-2027/` 为例，根部为 `manifest.json`，图片放入 `assets/`。如需分发 ZIP，压缩这两项，索引和演示数据不入包。本阶段 H5 直接读取本地目录并支持模拟远程下载流。
2. 在 `public/skins/skins.json` 登记 `id`、`name`、正整数 `version`、`minSchemaVersion: 1`、`maxSchemaVersion`、`minAppVersion`、`downloadUrl`、`sha256`、`sizeBytes`、`previewUrl` 等字段（远程契约详见 [SKIN_PACKAGE_SPEC.md](../SKIN_PACKAGE_SPEC.md)）。
3. 清单必须含 `schemaVersion: 1`、同名 `id`、同一 `version`。其余字段参考示例包及 `src/skins/skin-schema.js` 的白名单。颜色支持六位或八位十六进制，渐变支持线性或径向。未配置的颜色沿用原主题，纯黑模式在深色基础上覆盖。仅配色的皮肤可省略全部图片。
4. 图片引用相对清单，仅接受全小写 `assets/文件名.webp` 或 PNG。发现页头图、轻量头图、唱片、中心贴花和唱臂建议用透明素材。唱臂以图宽约 77%、图高约 22% 处为转轴。播放背景按中心裁切，中心贴花留空以透出真实封面。缺图回退到组件原样，清单加载失败保留当前有效主题。
5. 新包只提供数据，不加载外部脚本、样式或页面结构。H5 支持按索引预览及模拟下载管理，Android 远程 ZIP 下载将在 Phase 2–3 落地。

### Android 内置新春版

- 在「我的 → 设置 → 主题皮肤」选择新春版或默认主题。显示偏好只新增 `skinId`，旧数据默认使用原主题。外观模式与歌单列数仍可独立调整。
- `composeApp` 直接把 `public/skins/` 作为 assets 源目录，APK 根清单为 `assets/skins.json`，不打包演示数据。Android 加载器 `BundledSkin.kt` 仅识别 `spring-2027` 的完整材质和配色，八位颜色使用 CSS 的 RRGGBBAA 顺序。替换资源后需重新构建。单图缺失时回退，清单不可用时显示默认主题。
- H5 的多包索引、纯配色包和组件画廊属于原型能力。新增 Android 皮肤时须同步适配加载器及设置列表。

## 目录约定

```text
docs/ui-prototype/
├── index.html                    # 极简 HTML 骨架入口（仅挂载视口容器与 src/main.js）
├── package.json / vite.config.js # Vite 配置
├── src/
│   ├── main.js                   # 启动入口（按级联顺序加载公有样式 → 公有模块 → 各独立页面 → 路由）
│   ├── core/
│   │   ├── registry.js           # 全局事件桥接注册表（兼容模板内联 onclick 与跨页面调用）
│   │   └── utils.js              # 底层零依赖工具（escapeHtml 等）
│   ├── styles/                   # 【公有样式】对应 core:designsystem
│   │   ├── tokens.css            # Design Tokens（与 XMusicColors/Tokens/Typography 1:1 对齐）
│   │   ├── console.css           # 外侧演示画布与调试控制台
│   │   ├── shell.css             # 手机视口、二级覆盖层转场、MiniPlayerBar 与底栏
│   │   └── components.css        # 公共组件样式、底部弹窗/对话框、空态/骨架屏
│   ├── state/                    # 【公有状态、路由与 Mock 数据】
│   │   ├── store.js              # 全局响应式状态与主题色应用
│   │   ├── favorite-utils.js     # 收藏分组状态辅助纯函数
│   │   ├── router.js             # Tab/Overlay 路由、?page= / #/ 直达与演示控制
│   │   └── mock/                 # tracks.js / lyrics.js 模拟数据
│   ├── components/               # 【公有组件】与 core:designsystem/component 1:1 对齐
│   │   ├── icons.js              # SVG 图标表与 Logo 生成
│   │   ├── TrackRow.js           # 歌曲行（对应 XMusicTrackRow）
│   │   ├── PlayAllButton.js      # 播放全部主色胶囊（对应 XMusicPlayAllButton）
│   │   ├── InlineSearchBar.js    # 吸顶胶囊搜索栏（对应 XMusicInlineSearchBar）
│   │   ├── Dialog.js             # 通用对话框与标签/平台选择弹窗
│   │   ├── AnchoredMenu.js       # 右侧「⋮」锚定菜单（对应 XMusicMoreMenu）
│   │   ├── Toast.js              # 轻量提示条
│   │   ├── Gallery.js / .css     # 内置「组件画廊」（?page=gallery 或控制台直达）
│   │   └── common.js             # 聚合 re-export 出口与歌单收藏切换
│   └── pages/                    # 【独立页面】一页一目录，JS 与独有 CSS 原生嵌套隔离
│       ├── discover/             # 发现（歌单广场）
│       ├── songlist-detail/      # 歌单详情
│       ├── leaderboard/          # 排行榜
│       ├── search/               # 全局搜索
│       ├── mine/                 # 我的主页、意见反馈与试听记录
│       ├── favorites/            # 我的收藏（核心列表 / 排序 / 批量管理 / 多选分组 / 歌单导入）
│       ├── player/               # 全屏播放页、歌词偏移、播放队列、换源弹窗、网络横幅、封面动效、音效页
│       └── settings/             # 设置主页、显示、后台保护、音源管理、WebDAV、本地备份与许可协议
└── standalone/                   # 独立原型与文档附件（桌面小组件、播放流程与无障碍基线）
```

## 通用 URL 直达路由

支持 `?page=<页面名>` 或 `#/<页面名>`（忽略大小写，兼容旧 `?preview=` 参数）：
- 一级 Tab：`discover` / `playlist`、`leaderboard`、`search`、`mine`
- 二级/三级页：`favorites`、`history`、`detail`、`settings`、`display`、`source`、`webdav`、`backup`、`bg-protection`、`agreement`、`agreement-doc`、`player`、`lyrics`、`queue`、`audio-effects`、`gallery`（组件画廊）

## 协作规范

1. **改公有样式 / 组件**：修改 `src/styles/` 或 `src/components/`，确保全局一致并同步 `core:designsystem`。
2. **改单个页面**：仅编辑对应的 `src/pages/<页面名>/<页面名>.js` 与 `<页面名>.css`，禁止在页面 CSS 中写全局裸选择器污染其他页面。
3. **提交前校验**：改动后执行 `npm --prefix docs/ui-prototype run build` 确认无模块导入或语法错误。

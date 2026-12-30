# XMusic 远程皮肤包规范与 Android 下载解压架构设计

> **状态**：草案（待确认） · **适用范围**：H5 原型（`docs/ui-prototype/`）与 Android 客户端（KMP + Compose）  
> **约束依据**：[`AGENTS.md`](../AGENTS.md)、[`docs/COMPLIANCE.md`](COMPLIANCE.md)、[`docs/ui-prototype/src/skins/skin-schema.js`](ui-prototype/src/skins/skin-schema.js)

本文档定义 XMusic「远程索引 + ZIP 皮肤包下载解压 + 纯数据驱动换肤」的统一协议、安全边界、状态机、渲染性能架构及实施路线，用于替代当前 Android 端仅支持内置 `spring-2027` 静态包的临时实现，并承接 H5 原型 V4–V7 的换肤能力。

---

## 1. 背景、目标与红线边界

### 1.1 背景与现状断层
- **H5 原型现状**：已演进至通用主题模板 V4、常驻底栏与精简面板 V5、全屏转场 V6、动态封面取色 V7，并通过 `public/skins/spring-2027/manifest.json`（`version: 1`，8 张 WebP，约 254 KB）叠加 `src/skins/previews/spring-2027.json`（`version: 5`）及 `public/skin-previews/spring-2027/assets/`（9 张 WebP，约 267 KB）展示完整新春版（共 17 张 WebP，约 521 KB）。
- **Android 现状**：仅在 `composeApp/build.gradle.kts` 将 `docs/ui-prototype/public/skins` 作为 APK `assets` 源目录，通过 `BundledSkin.kt` 同步解析内置的 `spring-2027` V1 清单与 8 张图片；尚未消费 V4–V7 新增字段，也未实现远程下载与 ZIP 解压。

### 1.2 核心红线边界
1. **纯数据驱动，零动态代码**：皮肤包仅允许包含声明式 JSON 与**纯静态位图**（静态 `.webp` / `.png`，明确拒绝 WebP `ANIM` 动图）。严禁在皮肤包内携带或解释执行任何 JS 脚本、CSS、字体文件、SVG 脚本、Dex/SO 或自定义布局描述；所有布局仅能在客户端既有白名单预设中选择。
2. **合规与安全边界**：
   - 皮肤属于纯本地视觉主题资源，不涉及音频解析、版权内容或第三方音源接口。
   - 远程索引、预览图与 ZIP 下载**强制使用 HTTPS**（含重定向链校验，禁止明文 HTTP 降级、绕过证书校验及内网 SSRF）；必须通过 SHA-256 完整性校验、Zip Slip 路径校验与 Zip Bomb / 像素炸弹限制。
   - 皮肤分发不接入广告、付费墙或商业推广，遵循 `docs/COMPLIANCE.md` 非商业开源原则。
3. **应用内换肤范围边界**：
   - **覆盖范围**：应用内四大主 Tab（发现/歌单、排行榜、搜索、我的）、二级覆盖页（歌单详情、收藏、试听记录、设置与子页）、全局迷你播放条与精简展开面板、全屏封面/歌词页、应用内弹窗与队列/评论 Sheet。
   - **明确不覆盖范围**：Android 桌面小组件（Glance/AppWidget）与系统媒体通知栏（`MediaSessionService`）**暂不加载第三方皮肤包贴图与渐变**，保持系统级高可读性与进程轻量化（通知栏仅沿用系统或主应用基础色）。
4. **APK 内置包过渡策略**：
   - 一旦春节主题（`spring-2027`）正式转为远程 ZIP 下载，应从 `composeApp/build.gradle.kts` 的 `assets.srcDir` 中**移除** `public/skins/`（或仅保留轻量的默认兜底索引），避免既占用 APK 包体又与远程版本产生双源冲突。
   - 移除内置包前，须在设置页提供清晰的远程列表与离线降级能力；已通过旧版 `BundledSkin` 启用 `spring-2027` 的用户升级后，走统一的「本地缺失皮肤（`MissingInstalledSkin`）」降级流程：立即以默认主题安全渲染，并在皮肤设置页引导一键下载恢复。

---

## 2. 远程皮肤索引协议（`skins.json` V2）

### 2.1 协议设计原则
- **双模式兼容（H5 本地目录 vs Android 远程分发）**：保留 `schemaVersion: 1` 索引根结构，但明确区分两种条目形态：
  - **H5 本地预览模式**：条目提供 `manifest`（`<id>/manifest.json`）与可选 `preview`（相对路径）；
  - **Android 远程分发模式**：条目提供 `downloadUrl`、`sha256`、`sizeBytes` 与可选 `previewUrl`（**Phase 1 须同步升级 `skin-schema.js` 的 `readIndex()` 以识别远程模式字段**，避免 H5 解析远程索引时因缺少 `manifest` 而跳过全部条目）。
- **预览图职责分工**：ZIP 未下载前本地不存在包内 `assets/preview.webp`，因此远程索引通过 `previewUrl` 展示未下载状态的缩略图（URL 须带版本号如 `/v5/preview.webp` 或由客户端拼接 `?v=${version}` 防缓存陈旧）；皮肤安装后优先读取本地 `assets/preview.webp`。

### 2.2 远程索引 JSON 示例

```json
{
  "schemaVersion": 1,
  "generatedAt": "2026-12-28T08:00:00Z",
  "skins": [
    {
      "id": "default",
      "name": "默认主题",
      "description": "跟随显示设置",
      "builtin": true
    },
    {
      "id": "spring-2027",
      "name": "新春版",
      "version": 5,
      "minSchemaVersion": 1,
      "maxSchemaVersion": 1,
      "minAppVersion": "1.4.0",
      "description": "2027 · 丁未羊年",
      "previewUrl": "https://cdn.example.com/xmusic/skins/spring-2027/v5/preview.webp",
      "downloadUrl": "https://cdn.example.com/xmusic/skins/spring-2027/v5/spring-2027-v5.zip",
      "sha256": "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
      "sizeBytes": 534210,
      "updatedAt": "2026-12-28T08:00:00Z"
    }
  ]
}
```

### 2.3 索引字段与校验规则

| 字段 | 类型 | 远程包是否必填 | 校验规则与说明 |
| :--- | :--- | :--- | :--- |
| `schemaVersion` | Int | 是 | 索引根字段，固定为 `1`。 |
| `id` | String | 是 | 唯一标识，匹配 `^[a-z][a-z0-9-]{0,47}$`，不得重复，保留字 `default` 仅用于内置主题。 |
| `name` | String | 是 | 非空展示名，截取前 40 字符，纯文本转义。 |
| `description` | String | 否 | 简介，截取前 80 字符。 |
| `builtin` | Boolean | 否 | 仅 `default` 为 `true`；远程条目若误标 `builtin: true` 且无合法下载地址则忽略。 |
| `version` | Int | 是（非内置） | 正整数，随内容更新单调递增；仅当 `remote.version > local.version` 时触发更新提示。 |
| `minSchemaVersion` | Int | 是（非内置） | 当前客户端仅支持 `1`；若大于客户端支持上限，该条目**跳过不展示**（避免用户下载后不可用）。 |
| `maxSchemaVersion` | Int | 否 | 可选兼容上限；缺省视为等于 `minSchemaVersion`。 |
| `minAppVersion` | String | 否 | 语义化版本（支持 `major.minor.patch` 及 `-alphaN` / `-betaN` / `-rcN` 预发布后缀，按 `composeApp/build.gradle.kts` 的 `versionCodeFor` 分段权重规则 `alpha < beta < rc < 正式版` 解析比较，纯函数实现在 `core:model`）；若当前 App 版本低于此值，列表置灰提示「需升级应用」且禁止下载。 |
| `previewUrl` | String | 否 | 须为 `https://` 合法 URL（含版本号防缓存陈旧，Coil 加载同样禁止跟随非 HTTPS 重定向）；缺省或加载失败时使用客户端原生渐变占位。 |
| `downloadUrl` | String | 是（非内置） | 须为 `https://` 合法 URL（禁止 `http://`、`file://`、`content://` 等）；H5 本地模式允许缺省而回退为 `manifest`。 |
| `sha256` | String | 是（非内置） | 64 位小写/大写十六进制字符串（`^[0-9a-fA-F]{64}$`），下载完成后全量校验。 |
| `sizeBytes` | Long | 是（非内置） | 正整数，须 `> 0` 且 `<= 8_388_608`（8 MB 单包上限），用于 UI 展示、进度计算与磁盘余量预检。 |
| `manifest` | String | 仅 H5 本地 | 仅 H5 本地静态目录模式使用（`<id>/manifest.json`），远程 ZIP 模式忽略索引中的 `manifest` 路径，解压后固定读取根目录 `manifest.json`。 |

---

## 3. 皮肤 ZIP 包结构与 `manifest.json` 正式契约

### 3.1 ZIP 目录布局规范
正式分发包须将 H5 基础包与预览 V5 合并为**单份自包含 ZIP**，目录结构如下：

```text
spring-2027-v5.zip
├── manifest.json          # 必须位于 ZIP 根目录，禁止外层套文件夹（如 spring-2027/manifest.json）
└── assets/                # 可选目录（纯配色包可无此目录）
    ├── header_home.webp
    ├── header_lite.webp
    ├── ...                # 仅允许白名单内的静态图片
    └── preview.webp
```

> **严格根目录约束**：ZIP 解压时拒绝外层嵌套目录（例如 `spring-2027/manifest.json`）以及任何无关隐藏文件（如 `__MACOSX/`、`.DS_Store`、`Thumbs.db`），打包脚本须在制作阶段剔除。

### 3.2 `manifest.json` 正式契约（合并 V1 + 预览 V5）

#### 顶层元数据
- `schemaVersion`（必填，Int）：当前固定为 `1`。
- `id`（必填，String）：必须与远程索引条目的 `id` **完全一致**。
- `version`（必填，Int）：必须与远程索引条目的 `version` **完全一致**（防止 CDN 缓存错配新旧包）。
- `name`（必填，String）：主题名称。

#### `colors`（全可选，支持 `light` / `dark` / `amoled`）
- **核心改动（修复强依赖与 `onPrimary` 硬编码）**：
  - `colors` 及其内部 `light` / `dark` / `amoled` 全部改为**可选**；未声明的色值自动继承客户端当前基础主题（`dark` 继承当前深色方案，`amoled` 先继承 `dark` 再覆盖自身字段）。
  - **新增 `onPrimary` 可选角色（双端同步）**：修复 `FestivalSkin.kt` 原先写死 `if (dark) Color(0xFF450910) else Color.White` 的问题；同时**Phase 1 须同步在 H5 `skin-schema.js` 的 `roles`（扩充至 19 个）与 `skin-renderer.js` 的 `roleMap` 补齐 `onPrimary` → `--color-on-primary`**。若皮肤未显式提供 `onPrimary`，客户端须根据 `primary` 的 WCAG 相对亮度自动选取高对比度前景色（深色字或纯白字），确保浅色/高明度主色皮肤（如亮黄、浅蓝）文字清晰可读。
- **完整颜色角色白名单（19 个）**：
  - 基础界面色（10 个）：`primary`、`onPrimary`、`background`、`surface`、`onSurface`、`onSurfaceVariant`、`selectedContainer`、`onSelected`、`container`、`high`。
  - 底栏与精简面板色（V5 新增，9 个）：`dockSurface`、`dockInk`、`dockAccent`、`dockLine`、`dockShadow`、`dockTint`、`dockPanelSurface`、`dockSecondaryInk`、`dockHighlight`。
- **颜色格式与字节序转换**：
  - 统一采用 CSS 十六进制：`#RRGGBB` 或 `#RRGGBBAA`。
  - Android 解析时严格执行转换：`#RRGGBBAA` → `0xAARRGGBB`（即把末尾 2 位 Alpha 移至高 8 位），`#RRGGBB` → `0xFFRRGGBB`。

#### `materials`（全可选渐变材质）
- 允许键名：`header`、`miniPlayer`、`player`、`selected`、`playButton`。
- 单个材质结构：`{ "type": "linearGradient" | "radialGradient", "angle": Number, "colors": ["#...", ...] }`（`colors` 长度 `2..6`，均为合法十六进制；`angle` 默认 `0`，须为有限数值）。
- **角度与半径对齐**：
  - `linearGradient`：CSS `0deg` 指向正上方顺时针旋转，Android `SkinGradient` 按 `axis = (sin(θ), -cos(θ))` 计算，投影长度取矩形两边在轴上投影之和，与 H5 保持视觉一致。
  - `radialGradient`：修复旧版 `BundledSkin.kt` 使用 `radius = Float.POSITIVE_INFINITY` 导致部分 GPU 渲染异常及与 H5 `radial-gradient(circle, ...)` 比例不一致的问题；Android 端改用自定义 `ShaderBrush`，按容器 `max(width, height) / 2f`（或对角线半长 `hypot(width, height) / 2f`）动态计算圆心与半径。

#### `components`（全可选预设与组件级配色）
- `scenes.secondaryHeader.preset` 独立于首页与播放器。内置新春包声明 `"secondaryHeader": { "preset": "spring" }`。
  - `spring` 与 `materials.header` 同时存在时，静态双灯笼和祥云覆盖状态栏及二级标题栏，控件仍在安全区。
  - `none` 只保留栏底色，不绘制二级栏装饰，不影响其他页面。
  - 字段缺省、未知字符串或 `spring` 缺少底色材质时，沿用旧模板。皮肤设置、音源、本地备份、WebDAV 可绘制 `headerLite`，缺图时只保留背景。
- `layout`（V4 白名单预设，禁止自定义尺寸或结构）：
  - `feature`: `"standard"`（默认） | `"compact"` | `"grid"`
  - `chartArt`: `"covers"`（默认） | `"record"`
  - `ornamentMotion`: `"still"`（默认） | `"reveal"`（须尊重系统「减少动态效果」设置）
- `scene`（V4 场景主视觉）：`start`、`end`、`foreground`、`highlight`。
- `categorySelector`：`style`（`"glass"` | `"default"`，未知值回退 `"default"`）、`selectedText`。
- `miniPlayer`：`borderColor`、`progressColor`、`foreground`、`secondary`。
- `playButton`：`style`（`"doubleRing"` | `"default"`，未知值回退 `"default"`）、`ringColor`、`glowColor`。
- `lyrics`：`activeColor`、`inactiveColor`。
- `player`：`foreground`、`accent`、`coverRatio`（有限浮点数，范围 `0.55..1.0`，默认 `1.0`；当缺失 `vinylTexture` 时强制回退 `1.0`）。
- `header`：`foreground`、`glass`、`outline`。

> **H5 样式层待清理的硬编码清单**（Phase 1 须同步剥离，防止其他主题串味）：  
> 在 `docs/ui-prototype/src/styles/skin-components.css` 中，目前存在多处春节专属红金色写死，须抽离为从 `--skin-gold` / `--color-primary` / `--skin-player-accent` 派生的 CSS 变量或可选材质字段：
> 1. 唱片外环双暖光与底环（`#ffedaa`、`#ffb25ea8`、`#44131a`、`#813526`、`#ffce706e`）及旋转金边圆锥渐变；
> 2. 收藏红心激活态渐变填充与发光阴影（`#ff745d80`、`#ff49354d`）；
> 3. 播放量角标底色（`#260b0b99`）、玻璃控件底色渐变（`#55030d33`）与 Tab 指示器阴影（`#4c000433`）。

#### `playerPalette`（V7 播放器动态取色融合策略）
- **结构与硬校验**：`playerPalette` 本身可选，但一旦声明则其内部约束为硬校验（模式非法、缺必填 `baseColor`、含透明度或权重越界均直接拒绝整份清单，归入 E06 格式不合法）：
  - `mode`：`"adaptive"`（默认，随封面取色） | `"fixed"`（固定基色） | `"blended"`（主题色与封面色融合）
  - `baseColor`：仅接受 6 位不透明色 `#RRGGBB`（`fixed` 与 `blended` 模式**必填**；`adaptive` 模式可选，仅作缺图兜底色）。
  - `accentColor`：可选，仅接受 6 位不透明色 `#RRGGBB`。
  - `themeWeight`：`blended` 模式必填 `{ "mini": 0.0..1.0, "fullscreen": 0.0..1.0 }`。
- **与旧 `materials` 优先级约定**：
  - 未声明 `playerPalette` 的旧包：优先使用其自带的 `materials.player` 与 `materials.miniPlayer`。
  - 声明了 `playerPalette` 的新包：由播放器色板算法接管全屏背景与迷你条渐变，主题装饰、唱针、唱片贴图仍独立生效。
- **Android 移植关键约束（算法逐行对齐 + Hardware Bitmap 规避）**：
  - H5 在 `album.js` 与 `palette.js` 中使用 `32×32` Canvas 最近邻采样（`imageSmoothingEnabled = false`）并缓存最多 48 组采样结果。
  - Android 端移植须严格对齐 `palette.js` 数学模型（`chroma < 0.055` 灰度桶、权重公式、`±54°` 最短色相弧限幅、sRGB 线性化相对亮度 `tone()` 夹紧与 48 组 LRU 缓存）。
  - Coil 加载封面默认可能返回 `Bitmap.Config.HARDWARE`，直接读取像素会抛出 `IllegalStateException`。移植时**必须**配置 `allowHardware(false)`（或单独请求一份 `32×32` 软件 `ARGB_8888` Bitmap，`filter = false`）在 `Dispatchers.Default` 计算，且对皮肤占位图（`coverA/B/C`）与加载失败封面跳过采样。

#### `assets`（17 个白名单图槽）
仅接受**全小写**相对路径 `^assets/[a-z0-9_-]+\.(webp|png)$`（Phase 1 须同步移除 `skin-schema.js` 的 `/i` 与 `BundledSkin.kt` 的 `A-Z`，消除大小写敏感文件系统差异；禁止路径穿越、URL 或百分比编码）。同时将 `preview` 正式纳入 `manifest.json` 的 `assets` 白名单（Phase 1 同步更新 `skin-schema.js` 的 `slots`）。任何单图缺失或解码失败时，仅降级该图槽为原生绘制，**不得导致整包失效**。

| 图槽名 | 用途说明 | 推荐尺寸 / 要求 |
| :--- | :--- | :--- |
| `preview` | 主题列表缩略图/横幅 | 横向构图（约 2.4:1），含名称主体建议偏左（对齐 `BiasAlignment(-0.66f, 0f)`） |
| `headerHome` | 发现页顶部状态栏主装饰 | 透明 WebP/PNG，居中显示 |
| `headerLite` | 排行榜/设置等轻量顶栏装饰 | 透明 WebP/PNG |
| `headerChart` | 排行榜专属顶栏装饰（可选覆盖 `headerLite`） | 透明 WebP/PNG |
| `headerLibrary` | 「我的」专属顶栏装饰（可选覆盖 `headerLite`） | 透明 WebP/PNG |
| `playerDecor` | 全屏唱片外环氛围装饰 | 透明 WebP/PNG |
| `vinylTexture` | 唱片盘面纹理 | 正方形透明/半透，中心镂空或配合 `coverRatio`（`0.55..1.0`）缩进封面 |
| `vinylFrame` | 唱片外框装饰环 | 正方形透明 |
| `tonearm` | 唱臂素材 | 透明 WebP/PNG，转轴位于图宽约 **77%**、图高约 **22%** 处 |
| `miniVinyl` | 迷你播放条小唱片纹理 | 小尺寸正方形透明 |
| `featureDecor` | 发现页推荐位背景插画 | 横向构图，左侧留出标题阅读区，不含业务文字/按钮 |
| `chartDecor` | 排行榜卡片背景插画 | 横向构图 |
| `libraryDecor` | 「我的」收藏卡背景插画 | 近方形构图，支持边缘裁切 |
| `coverA` / `coverB` / `coverC` | 无封面曲目占位贴图 | 正方形，仅在真实封面缺失时使用，不参与 V7 取色 |
| `emptyDecor` | 空状态装饰图 | 透明 WebP/PNG |

---

## 4. Android 安全下载、校验与解压管线

### 4.1 目录拓扑与同一挂载点原则
为确保解压完成后的目录切换可以使用原子 `renameTo` / `Files.move`（避免 Android 上 `cacheDir` 与 `filesDir` 跨分区/挂载点导致重命名失败并退化为不安全的非原子拷贝），**所有临时文件与正式皮肤均统一放在 `context.filesDir/skins/` 下**（位于应用私有存储，**无需任何外部存储权限**）：

```text
<filesDir>/skins/
├── installed.json                # 已安装皮肤本地权威索引（离线启动零网络依赖）
├── .tmp/                         # 下载临时文件（<id>-v<version>.zip.part）
├── .staging/                     # 解压与校验沙箱目录（<id>-v<version>-<uuid>/）
└── <skinId>/
    └── v<version>/               # 不可变版本目录（安装后只读，支持多版本平滑切换）
        ├── manifest.json
        └── assets/
            └── ...
```

### 4.2 下载阶段契约
1. **单飞并发去重**：以 `skinId` 为键维护在途 `Job`（或 `CompletableDeferred`）。重复点击下载直接复用在途任务；支持用户主动取消（取消后删除 `.part` 临时文件）。
2. **协议、重定向与网络策略**：
   - 仅允许 `https://`；**禁用自动重定向**，手动校验重定向（最多 3 跳，每跳 `Location` 必须为 `https://` 且解析后的 IP 禁止为回环/私有/链路本地地址，防止明文降级与 SSRF）。Coil 加载 `previewUrl` 同样强制仅走 `https://` 并拦截非 HTTPS 重定向。
   - 连接超时 10s、读取总超时 60s；若 `Content-Length` 存在且与索引 `sizeBytes` 差异过大或超过 8 MB 硬上限，立即中止。
   - 8 MB 以内小包在蜂窝移动网络下允许直接下载（在列表中明确标注包体大小供用户预期管理，不额外弹窗阻塞）。
3. **磁盘余量预检**：下载前检查 `filesDir.usableSpace >= max(sizeBytes * 4L, 20L * 1024 * 1024)`（预留足够解压与缓存空间），不足时立即拦截并提示「存储空间不足」。

### 4.3 安全校验与防攻击解压（红线）
解压过程在 `Dispatchers.IO` 执行，**强制使用 `ZipInputStream` 逐条目流式读取**（禁用可能解析符号链接的 `ZipFile`）并实时校验：
1. **ZIP 原始大小**：下载落盘时统计字节数，必须 `<= 8 MB`（8,388,608 bytes），且计算流式 **SHA-256** 必须与索引 `sha256` 严格匹配（忽略大小写）；不匹配则立即删除 `.part` 文件并报错。
2. **条目数与重名防御**：
   - 累计有效条目数上限 **50** 个（超过立即中止）。
   - 维护 `seenEntries: MutableSet<String>`，若遇到重复 Entry 名称直接拒绝（防后覆盖前绕过校验）。
3. **目录条目、路径白名单与防 Zip Slip**：
   - 先判断 `entry.isDirectory`：若为 `true`，仅允许精确 `"assets/"`，其余任何目录条目（如 `manifest.json/` 或任意套壳目录）一律拒绝。
   - 普通文件条目禁止空名称、以 `/` 或 `\` 开头、包含 `..`、包含 `\` 或控制字符、或 `size < 0`（`-1` 未知大小除外，由实际读取流计数兜底）。
   - 仅允许精确匹配的 `manifest.json` 与符合 `^assets/[a-z0-9_-]+\.(webp|png)$` 的全小写图片路径；写入前校验目标位置非已存在目录，且 `targetFile.canonicalPath.startsWith(stagingDir.canonicalPath + File.separator)`。
4. **防 Zip Bomb（压缩炸弹）**：
   - 禁止信任 `ZipEntry.size`（ZIP 头可伪造）。
   - 包装读取流按**实际解压字节数**实时计数：单文件上限 **2 MB**（`manifest.json` 上限 **128 KB**），整包累计解压字节上限 **15 MB**。一旦超出立即中断流并清理整个 `.staging` 子目录。
5. **内容、动图与像素炸弹防御**：
   - 对 `manifest.json` 使用 `kotlinx.serialization.json` 进行严格白名单 Schema 校验，且核对 `manifest.id == entry.id` 与 `manifest.version == entry.version`。
   - 对解压出的每张图片校验文件魔数（WebP 须前 4 字节 `RIFF` 且 8..11 字节 `WEBP`；PNG 须 8 字节标准头 `\x89PNG\r\n\x1a\n`）。
   - **拒绝 WebP 动图**：若 WebP 包含 `VP8X` chunk，检查其 Flags 字节的 Animation 位（bit 1），若置位则明确拒绝（防止多帧动图 OOM 与绕过静态红线）。
   - **防像素炸弹**：使用 `BitmapFactory.Options().apply { inJustDecodeBounds = true }` 校验尺寸与总像素数：`width in 1..2048 && height in 1..2048 && (width.toLong() * height) <= 2_097_152L`（单图解码峰值控制在 ≤ 8 MB `ARGB_8888`，避免 `4096×4096` 单张即占 64 MB 引发 PNG/WebP 炸弹 OOM）。

### 4.4 原子提交、并发互斥与生命周期清理
1. **全局存储互斥锁（`storageMutex`）**：`SkinRepository` 须维护全局 `Mutex`（`storageMutex`），严格串行化以下操作，防止多皮肤并发安装/删除/启动清理写坏 `installed.json`：
   - `.staging/<id>-v<version>-<uuid>` 原子重命名至 `<filesDir>/skins/<id>/v<version>/`；
   - `installed.json` 的读取、写入 `installed.json.tmp` → `sync()` 刷盘 → 原子替换 `installed.json`；
   - 皮肤删除与冷启动孤儿目录清理（清理 `.staging/` 与 `.tmp/` 时须跳过正在进行的在途下载/解压任务前缀）。
2. **热更新与旧版本清理**：
   - 若正在升级**当前使用中**的皮肤，新版本落盘并切换内存 `FestivalSkin` 后，再在 `storageMutex` 保护下删除旧 `v<oldVersion>` 目录，确保正在绘制的 UI 不会因文件被删而闪烁。
   - **冷启动自愈**：每次 App 启动后台初始化皮肤仓库时，清扫残留的 `.tmp/`、`.staging/`（避开在途任务）以及未被 `installed.json` 引用的孤儿版本目录。

---

## 5. 状态机与 UI 交互契约（供 H5 原型先行补齐）

根据项目「UI 原型先行」规范，Phase 1 须先在 `docs/ui-prototype/src/pages/settings/theme-skins.js` 补齐以下状态机与交互，经确认后再同步 Compose：

### 5.1 皮肤条目状态机

```text
[BuiltIn]                 默认主题（不可下载、不可删除、可随时切换）
[RemoteAvailable]         远端可下载（展示体积，如 "522 KB" → 操作：下载）
    │ 点击下载
    ▼
[Downloading(progress)]   下载中（展示进度环/百分比 → 操作：取消）
    │ 下载校验成功                    ▲ 失败 → [Failed(reason)]（操作：重试）
    ▼
[Installing]              解压与校验中（不可取消，耗时通常 < 150ms）
    │ 安装完成
    ▼
[Installed(hasUpdate)]    已安装未启用（操作：使用 / 更新 / 删除本地包）
    │ 点击使用
    ▼
[Active(hasUpdate)]       当前使用中（操作：✓ 使用中 / 更新至 vN / 删除）
```

### 5.2 关键交互与边界场景
1. **使用中删除**：允许用户删除当前正在使用的皮肤以释放空间，但需弹出轻量二次确认（或点击删除后自动切回 `default` 默认主题、恢复原动态取色/预设，再删除磁盘目录）。
2. **使用中热更新**：当检测到已使用皮肤有新版本时，列表展示「更新 (vN · XXX KB)」按钮；更新期间继续保持旧版本正常渲染，新版本就绪后无缝切换并清理旧目录。
3. **离线冷启动**：启动时优先同步/快速读取本地 `installed.json` 与 `DisplayPreferences.skinId` 对应目录，**不等待远程 `skins.json` 请求**，确保无网环境下已下载皮肤秒开生效。
4. **状态分离与 `MissingInstalledSkin` 统一降级（旧版升级 / 备份恢复）**：
   - 严格分离持久化配置 `DisplayPreferences.skinId` 与运行时实际生效的 `ActiveSkin`（UI 摘要、动态取色与预设锁死判定均以 `ActiveSkin` 为准）。
   - 当旧版内置包升级或新设备备份/WebDAV 恢复后，若 `DisplayPreferences.skinId` 指向本地未安装的皮肤（如 `spring-2027`），立即将 `ActiveSkin` 安全降级为默认主题渲染并把 `DisplayPreferences.skinId` 重置为 `"default"`（避免设置页摘要误判或下次备份继续传播无效状态），同时记录独立提示状态 `missingSkinHintId = "spring-2027"`，在皮肤设置页顶部引导「原主题（新春版）尚未下载，点击下载恢复」。

---

## 6. 渲染性能、内存与 KMP 模块架构

### 6.1 KMP 模块分层（严格遵循 `AGENTS.md` 单向依赖）
严格保持 `feature:settings` / `composeApp` → `core:designsystem` / `core:network` → `core:model` 的单向依赖，不新增破坏依赖图的模块：
- **`core:model`**（纯 Kotlin）：
  - 新增 `SkinIndexEntry`、`SkinManifest`、`PlayerPalettePolicy`、`InstalledSkinRecord`、`SkinInstallState` 等 `@Serializable` 不可变模型，以及 `minAppVersion` 语义化版本比对纯函数。
  - 严禁出现 `android.*`、`java.*` 或 `androidx.*`。
- **`core:designsystem`**（KMP Compose，不依赖 `core:network`）：
  - 定义 `SkinRepository` 抽象接口（供 `feature:settings` 与 `composeApp` 消费）。
  - 重构 `FestivalSkin` 为**全可空安全回退模型**：`image(slot)`、`colorOrNull(key)`、`brushOrNull(key)`；明确逐项回退契约：`outlineVariant` 缺失 `player.accent` 时回退 `primary.copy(alpha = 0.43f)`，`skinStatusBarsPadding()` 缺失 `header` 渐变时回退 `colors.surface`（或跳过绘制），彻底消除 `getValue()` 崩溃风险。
  - 提供基于背景亮度的系统栏明暗计算工具（根据 `header.foreground` 或 `header` 渐变首色亮度决定状态栏深浅图标，而非硬编码依赖 `dark` 布尔值）。
- **`composeApp`**（`commonMain` 装配 + `androidMain` 平台实现）：
  - 注入基于 `core:network`（Ktor）与 `androidMain` 文件存储/ZIP 解压的 `AndroidSkinRepository` 实现。
  - 负责 HTTPS（含重定向校验）、SHA-256、安全流式解压、`filesDir/skins/` 互斥存储与图片文件句柄管理。

### 6.2 内存与首帧加载优化
1. **告别全量常驻 `ImageBitmap`**：
   - 现有 `BundledSkin.kt` 一次性将全部图片解码进内存，17 张图在高清屏下极易造成内存冗余与 OOM。
   - 改版后，`FestivalSkin` 对象仅持有**轻量配色 Token** 与**已校验通过的本地图片 `File` 路径映射**（及少数高频核心小图如 `miniVinyl`）。
   - 预览图（`preview` / `previewUrl`）及低频场景图（`featureDecor`、`chartDecor`、`libraryDecor`、`emptyDecor`、`coverA/B/C`）统一通过 **Coil 从本地 `File` 或 `https://` 按目标容器尺寸下采样加载**（禁止无界 `Size.ORIGINAL`），依赖版本化路径与 Coil LRU 自动管理淘汰，仅在卸载删除皮肤时清理对应缓存键。
2. **冷启动两段式加载（防闪白）**：
   - `Dispatchers.IO` 优先快速解析 `manifest.json`（通常 < 5 KB，耗时 < 5ms）立即下发 `FestivalSkin` 配色与渐变，首帧即呈现正确主题底色；高频装饰图异步解码就绪后平滑淡入。
   - 切换或退出皮肤时，主动释放不再使用的核心贴图引用并通知 Coil 清理对应旧皮肤缓存键。

---

## 7. 异常矩阵与降级契约

| 编号 | 故障场景 | 预期处理行为 |
| :--- | :--- | :--- |
| E01 | 远程索引 `skins.json` 请求超时或断网 | 使用本地 `installed.json` 展示已安装皮肤与默认主题，列表提示「当前离线，仅显示本地已安装主题」。 |
| E02 | 下载中途断网或服务器 5xx | 中止写入，删除 `.part` 临时文件，状态转为 `Failed`，保留原主题，提供「重试」按钮。 |
| E03 | 下载完成但 `SHA-256` 校验失败 | 立即删除 `.part` 文件，拒绝进入解压阶段，提示「资源包校验失败，请重试」。 |
| E04 | ZIP 包含 `../`、绝对路径或非白名单文件 | 解压立即中止，清空 `.staging` 子目录，提示「皮肤包格式不受支持」。 |
| E05 | ZIP 触发压缩炸弹（单文件 > 2 MB 或总解压 > 15 MB 或条目 > 50） | 实时截断读取流，删除 `.staging` 与 `.part`，防止磁盘写满或 OOM。 |
| E06 | ZIP 内 `manifest.id` / `version` 与索引不匹配 | 拒绝安装，清理 `.staging`，防止 CDN 旧包覆盖新版本记录。 |
| E07 | 图片魔数非法、含 WebP `ANIM` 动图或超出像素上限（单边 > 2048 或总像素 > 2M） | 拒绝安装，清理 `.staging`。 |
| E08 | 解压过程中磁盘空间不足（`IOException`） | 捕获异常，删除 `.tmp` 与 `.staging`，提示「设备存储空间不足」。 |
| E09 | 安装/升级半途 App 进程被系统强杀 | 原正在使用的 `v<old>` 与 `installed.json` 完好无损；下次冷启动自动清扫孤儿 `.staging`/`.tmp`。 |
| E10 | 远程包缺失部分可选字段（如纯配色包无 `assets` 或缺部分 `colors`/`materials`） | 正常安装并生效；缺省字段回退为默认主题或自动派生色（含 `onPrimary` 亮度兜底）；注：若声明 `playerPalette` 但内部非法则按 E06 拒绝。 |
| E11 | 运行时某张已安装图片被意外删除或损坏 | 仅该图槽回退为原生绘制，不崩溃、不回退整套配色（可记录非致命诊断日志）。 |
| E12 | 旧版内置包升级或备份恢复后 `skinId` 指向本地未安装的皮肤（`MissingInstalledSkin`） | 安全回退为 `default` 默认主题渲染并重置 `DisplayPreferences.skinId = "default"`，记录 `missingSkinHintId` 在皮肤设置页引导一键下载。 |
| E13 | 旧版 App 拉取到 `minSchemaVersion > 1` 或 `minAppVersion` 更高的皮肤 | 索引过滤或置灰展示「需更新应用版本」，不允许点击下载。 |

---

## 8. 测试与验收清单

### 8.1 自动化单元测试（`core:model` + `core:designsystem` + `composeApp`）
- **Schema 与协议测试**：合法索引/清单解析、缺失可选字段回退、`onPrimary` 自动对比度计算、`#RRGGBBAA` → `0xAARRGGBB` 转换、非法颜色/负版本号/越界 `coverRatio` 拦截。
- **安全对抗测试（必须构造真实恶意 ZIP 字节流验证）**：
  - Zip Slip（`../../evil.txt`、绝对路径 `/etc/passwd`）；
  - Zip Bomb（伪造 `entry.size = 100` 但实际解压超 2 MB / 总量超 15 MB）；
  - 夹带非法后缀（`assets/payload.js`、`hack.sh`）、目录条目 `manifest.json/`、重名 Entry 覆盖、伪装 `.webp` 后缀的文本文件（魔数拦截）；
  - WebP `VP8X ANIM` 动图拦截与超大分辨率像素炸弹（如 `4096×4096` PNG/WebP 头部拦截）；
  - HTTPS 降级重定向（`302 -> http://127.0.0.1`）拦截。
- **状态机与并发测试**：同一 `skinId` 并发点击下载只发起一次网络请求；下载中取消清理临时文件；使用中更新与使用中删除；断网冷启动加载已安装皮肤。

### 8.2 原型与真机验收清单
- H5 原型补齐远程状态机后，`node --test docs/ui-prototype/tests/*.test.mjs` 与 `npm --prefix docs/ui-prototype run build` 全部通过。
- Android 端通过 `checkCodeGuardrails`、`testDebugUnitTest`、`:core:model:jvmTest`、`:composeApp:assembleDebug`。
- 真机验证：Wi-Fi/弱网下载新春版 ZIP → 解压切换 → 覆盖浅/深/纯黑模式 → 播放页 V7 融合取色与转场 → 杀进程重启保留 → 断网重启保留 → 切回默认主题并删除本地皮肤释放空间。

---

## 9. 分阶段实施路线图

1. **Phase 1：协议定稿与 H5 原型完善**
   - 合并 `spring-2027` 基础包与预览 V5 为自包含正式包结构（合并后移除 `src/skins/previews/spring-2027.json` 与 `public/skin-previews/` 临时预览目录）；
   - 同步升级 `skin-schema.js`（`readIndex()` 兼容远程字段、`roles` 补齐 `onPrimary`、`slots` 补齐 `preview`、路径正则统一全小写）与 `skin-renderer.js`（映射 `--color-on-primary`）；
   - 剥离 `skin-components.css` 中的春节红金硬编码，抽离为通用派生变量；
   - 在 `theme-skins.js` 中采用内存/LocalStorage 模拟远程下载状态机（未下载 / 下载中 / 取消 / 更新 / 删除 / 失败重试）供 UI 评审确认。
2. **Phase 2：Android 端同步 V4–V7 UI 与全可空皮肤引擎**
   - 在 `core:model` 建立皮肤领域模型与 `minAppVersion` 纯函数，重构 `FestivalSkin` 为全可空安全回退 + `onPrimary` 自动对比度 + `radialGradient` 半径对齐；
   - 将贴图渲染改造为「轻量 Token + Coil 本地 `File` 按目标尺寸下采样加载」，同步 H5 V4–V7 的底栏、转场与 `32×32` 软件 Bitmap 封面取色（逐行对齐 `palette.js`）。
3. **Phase 3：Android ZIP 下载解压引擎与真机闭环**
   - 实现 `AndroidSkinRepository`（HTTPS 重定向与 SSRF 防护、SHA-256、安全流式解压、`storageMutex` 原子目录切换与冷启动自愈）；
   - 移除 APK `assets` 中的静态皮肤包，接入真实远程索引联调并完成真机与安全对抗测试验收。

---

## 附录：对抗式审查与修订记录

本规范经独立只读审查子代理对照仓库源码（`skin-schema.js`、`skin-renderer.js`、`palette.js`、`BundledSkin.kt`、`FestivalSkin.kt`、`DisplayPreferences.kt`、`composeApp/build.gradle.kts` 及 `AGENTS.md`）完成对抗式核查，共处置 **6 项 P0**、**9 项 P1**、**4 项 P2**：
- **协议与双端对齐（P0-1/2/3、P1-7/8/9、P2-1/2）**：对齐 H5 `readIndex()` 远程兼容、`onPrimary`（19 色）与 `preview`（17 槽）纳入白名单、路径正则统一全小写、明确 `coverRatio` 依赖与 `playerPalette` 硬校验边界、对齐 `radialGradient` 半径及 `palette.js` 数学模型，并明确 Phase 1 合并后清理临时预览目录与 H5 模拟状态机方案。
- **下载、解压与并发安全（P0-4/5/6、P1-6、P2-3）**：补全 HTTPS 重定向/SSRF 防护、拒绝 WebP `ANIM` 动图、收紧单图尺寸与像素炸弹上限（`≤ 2048×2048` 且 `≤ 2M` 像素）、限制目录条目仅允许 `"assets/"`、引入全局 `storageMutex` 串行化 `installed.json` 与原子提交，并显式声明无需外部存储权限及蜂窝网络下载策略。
- **Android 架构与状态生命周期（P1-1/2/3/4/5、P2-4）**：对齐 `AGENTS.md` 单向模块依赖（不新增破坏依赖的模块）、补全 `FestivalSkin` 逐项回退契约、`minAppVersion` 预发布后缀解析、分离 `DisplayPreferences.skinId` 与运行时 `ActiveSkin`（统一为 `MissingInstalledSkin` 降级流程），以及 `previewUrl` 版本化防 Coil 缓存陈旧。

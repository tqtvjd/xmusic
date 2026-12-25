# XMusic UI 交互原型（Vite + 原生 JS/CSS 模块）

本目录是 XMusic 的唯一 UI 原型真源，采用 **Vite + 原生 ES Modules + 原生 CSS** 组织为轻量前端工程，实现「公有抽离、页面独立、协作零冲突」。

## 快速启动

```powershell
# 首次安装依赖
npm --prefix docs/ui-prototype install

# 启动本地热更新预览（默认 http://127.0.0.1:5173/）
npm --prefix docs/ui-prototype run dev

# 打包构建校验（检查 JS/CSS 语法与模块导入）
npm --prefix docs/ui-prototype run build
```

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

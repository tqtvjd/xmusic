# XMusic 自动换源与多源竞速流水线架构文档

> 本文档记录 XMusic 自动换源与起播解析的完整流水线、关键阈值、状态流转与排查指引。所有实现均遵守 KMP 跨平台边界与 `AGENTS.md` 工程红线。

## 1. 设计目标

1. **高召回**：打通“手动聚合搜索找得到”与“自动换源播不了”的断层，支持脚本平台预剪枝、搜索词清洗与 0 结果补搜、繁简/主歌名分离匹配、多版本与原平台同曲异 ID 纳入候选池。
2. **低延迟（Search-Ahead + 流式入池 + 命中即取消）**：原平台起播时提前并发预搜纯元数据（不消耗自定义脚本额度），一旦原平台失败/试听/超过宽限，候选池 **0ms 等待**直接开闸竞速；首个确认有效且时长合格的候选（L1）立刻胜出并取消其余在途任务。
3. **权重驱动且动态浮动**：按 `(platform, id)` 去重而非按平台一刀切；采用「总配额制 + 跨平台按顺位轮转」调度——多平台时均匀覆盖，单平台独占曲（如仅 1 个平台有 5 条候选）时自动吃满总配额。
4. **高音质可达**：结合 `Track.availableQualities ∩ 脚本声明音质` 过滤无效音质请求；单档音质加独立超时保护；低/中音质命中 30s 试听时优先向上跨档尝试 `flac` / `flac24bit`。
5. **两段式轻量验链 + 运行时三重自愈**：先用极速 HTTP `Range: bytes=0-0` 预检秒杀 403/404/假 200 错误页及明显试听短片，再进精确时长探测；极端情况无法探测时放行 L2 并交由 Media3 就绪回调与 EOF 监控兜底自愈。

---

## 2. 端到端流水线总览

```mermaid
flowchart TD
    A["用户起播 / 切歌 (Track + 偏好音质)"] --> B{"命中完整本地缓存且时长合格?"}
    B -- "是" --> PLAY["直接起播 (L1)"]
    B -- "否" --> C["并发路径 1: 原平台解析直链"]
    B -- "否" --> D["并发路径 2: Search-Ahead 元数据预搜<br/>(健康原平台延迟 800ms / 非健康 0ms)<br/>仅搜脚本支持的平台(含原平台)"]

    C --> C1{"2.5s 内原平台返回 L1?"}
    C1 -- "是" --> CANCEL["取消预搜与全部在途任务"] --> PLAY
    C1 -- "否(失败/试听/L2/超2.5s)" --> GATE["打开解析闸门 (resolveGateOpen = true)"]

    D --> E["流式入池 (谁先搜完谁先处理)"]
    E --> F["TrackSourceMatcher 零成本预筛:<br/>主歌名+繁简+歌手+伴奏硬拦截+标称时长过滤<br/>每平台最多留 6 首, 按 (platform, id) 去重"]
    F --> POOL["统一候选池 (附带平台内顺位 rank = 0..5)"]

    GATE --> SCHED["轮转调度器 (并发上限 3 路, 单轮总尝试上限 8 首)<br/>优先级: rank 升序 -> 平台健康分降序 -> 同分原平台优先 -> 到达/匹配顺序"]
    POOL --> SCHED

    SCHED --> RES["单候选直链解析 (总超时 8s, 单档超时 3.5s)<br/>音质序列 = fallbackOrder ∩ track.availableQualities ∩ 脚本声明音质"]
    RES --> PROBE1["第 1 段: HTTP Range: bytes=0-0 预检 (2s)<br/>秒杀 403/404/5xx/HTML 错误页 & 保守体积下界试听"]
    PROBE1 -- "疑似试听/失效" --> RETRYQ{"允许换音质?"}
    RETRYQ -- "是 (有损试听优先跳试 flac/flac24bit)" --> RES
    RETRYQ -- "否 / 耗尽" --> NEXT["标记该候选失败, 递补下一顺位候选"]

    PROBE1 -- "通过预检" --> PROBE2["第 2 段: MediaMetadataRetriever 测时长<br/>(4 线程有界池, 单次 3.5s, 不 repeat)"]
    PROBE2 -- "实测合格 (L1)" --> WIN["首个 L1 胜出! 取消其余在途任务 & 更新平台健康分"] --> PLAY
    PROBE2 -- "实测试听" --> RETRYQ
    PROBE2 -- "探测超时/未知" --> L2["进入 L2 兜底池 (最长继续等 7s 找 L1)"]
    L2 -- "无 L1 且到期/候选耗尽" --> PLAYL2["L2 兜底放行 -> Media3 三重自愈监控"]
```

---

## 3. 分阶段详细规则与关键参数

### 阶段一：脚本平台预剪枝与搜索词清洗（`core:source`）
- **核心文件**：
  - [TrackSourceMatcher.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/TrackSourceMatcher.kt)
  - [DefaultMusicSourceRepository.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/DefaultMusicSourceRepository.kt)
  - [AppModule.kt](../composeApp/src/commonMain/kotlin/com/xmusic/app/di/AppModule.kt)
- **平台预剪枝**：`PlatformSearches` 优先从 `LxScriptEngine.currentInitResult.sources` 读取当前脚本实际声明支持的平台集合（排除 `LOCAL`，**保留原平台**）；若脚本未声明平台列表则回退至全部在线平台。
- **搜索词清洗（`TrackSourceMatcher.buildSearchKeyword`）**：
  - 清洗歌名中的非版本类装饰后缀（如 `(《xxx》主题曲)`、`(国语)`、` - 电影插曲`），保留语义版本词（`Live` / `DJ` / `Remix` / `伴奏` 等）；
  - 歌手取首位主歌手并去除括号别名（如 `陈奕迅 (Eason Chan)` → `陈奕迅`）；
  - 单平台搜索条数默认提升至 `limit = 12`；
  - 若使用 `cleanName + " " + primaryArtist` 在某平台返回 **0 条**，自动以纯 `cleanName` 补搜一次（共享同一单平台搜索超时预算）。

### 阶段二：零成本同曲匹配与标称时长预筛（`core:source`）
- **核心文件**：[TrackSourceMatcher.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/TrackSourceMatcher.kt)
- **匹配增强**：
  - **繁简归一化**：内置轻量常用繁简映射，消除 `愛/爱`、`夢/梦`、`周杰倫/周杰伦` 等误杀；
  - **主歌名与版本分离**：剥离装饰括号后比对核心歌名，两边各带不同装饰后缀也能精准命中；
  - **伴奏硬拦截**：原曲与候选的伴奏/纯音乐属性必须一致，否则直接返回 `-1`；
  - **标称时长预过滤**：当原曲与候选均有 `durationMs > 0` 时，若候选标称 `<= 32s`（且原曲 `> 32s`）或 `|diff| >= 30s`，在自动换源排序中直接剔除（防铃声、30 秒切片、串烧浪费脚本配额）；
  - **单平台保留上限**：`maxPerPlatform = 6`（满足单平台独占多版本场景）。

### 阶段三：Search-Ahead 预搜与总配额轮转调度（`core:player`）
- **核心文件**：
  - [TrackResolver.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/TrackResolver.kt)
  - [PlaybackPlugins.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/PlaybackPlugins.kt)
  - [PlatformPriorityTracker.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/PlatformPriorityTracker.kt)
- **关键参数表**：

| 参数 | 默认值 | 说明 |
| --- | --- | --- |
| `PRE_SEARCH_DELAY_MS` | `800ms` | 健康原平台延迟 800ms 启动纯元数据预搜；健康分 `< 0` 或原平台已排除时 `0ms` 立即预搜 |
| `PRIMARY_GRACE_MS` | `2_500ms` | 健康原平台独享解析宽限期，超时仍未出 L1 则开闸启动候选直链解析 |
| `MAX_CONCURRENT_ALTERNATIVE_RESOLVES` | `3` | 候选直链解析并发上限（控制脚本 QPS 与 QuickJS 负载） |
| `MAX_ATTEMPTED_CANDIDATES` | `8` | 单轮最多尝试的候选曲目数（不含原曲自身，动态浮动覆盖多平台或单平台多版本） |
| `SINGLE_QUALITY_TIMEOUT_MS` | `3_500ms` | 单档音质脚本解析子超时，防止单档卡死拖垮整条候选 |
| `ALTERNATIVE_RESOLVE_TIMEOUT_MS` | `8_000ms` | 自动换源单候选直链解析总超时 |
| `UNVERIFIED_FALLBACK_WAIT_MS` | `7_000ms` | 已有 L2 兜底时继续等待其他候选产出 L1 的最长预算 |

- **出队排序规则**：
  - 候选按 `(platform, id)` 去重，每个平台内的候选赋予递增顺位 `rank = 0, 1, 2, ...`；
  - 排序键：`rank ASC` → `platformHealthScore DESC` → `isOriginalPlatform DESC` → `arrivalOrder ASC`；
  - **平台健康分记账**：单平台若有多条候选，仅当该平台在本轮**无任何候选成功且所有已尝试候选均失败**时，才在轮末记一次平台失败分（避免因单首版权受限误伤同平台其他可播版本）。

### 阶段四：音质交集裁剪与试听跨档策略（`core:source` + `core:player`）
- **音质交集裁剪（[ScriptPlayUrlResolver.kt](../core/source/src/commonMain/kotlin/com/xmusic/core/source/ScriptPlayUrlResolver.kt)）**：
  - 当 `allowFallback = true` 时，音质候选链依次与 `scriptEngine.currentInitResult.sources[platform].qualities` 及 `track.availableQualities`（非空时）求交集，避免请求曲目或脚本明确不支持的音质。
- **试听后跨档策略（[TrackResolver.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/TrackResolver.kt)）**：
  - 当 `128k` 或 `320k` 实测为 30 秒试听（或失效）时，优先向上跳试 `flac` → `flac24bit`（若曲目声明了 `availableQualities` 则优先其中包含的档位），再补试剩余未试音质，不再做 `.take(2)` 硬截断。

### 阶段五：两段式轻量验链与时长探测（`core:player`）
- **核心文件**：
  - [AudioDurationProber.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/AudioDurationProber.kt)
  - [AndroidAudioDurationProber.kt](../core/player/src/androidMain/kotlin/com/xmusic/core/player/AndroidAudioDurationProber.kt)
- **第 1 段 · HTTP `Range: bytes=0-0` 预检（独立可取消池，单次超时 `2_000ms`，手动支持最多 3 跳 `http -> https` 重定向）**：
  - `401 / 403 / 404 / 410 / 5xx` 或 `Content-Type` 为 `text/html` / `application/json` / `text/plain` / `application/xml` → 直接判定 `StreamProbeResult.Invalid`；
  - 提取 `Content-Range` 总长或 `Content-Length`；当 `nominalDurationMs > 60_000L` 且文件总字节数低于保守试听下界（仅当 `Content-Type` 明确为 `audio/flac` 时使用 `1.8MB` 无损下界，其余统一采用跨音质安全下界 `500KB`，防止脚本虚标音质实发 `128k` 完整版被误杀）→ 直接判定 `StreamProbeResult.SuspectedTrial`；
  - 若预检遇 `405/501/416`、无总字节数或网络瞬断 → 平滑进入第 2 段，绝不误杀。
- **第 2 段 · `MediaMetadataRetriever` 精确时长探测**：
  - 独立有界守护线程池从 `2` 线程扩至 `4` 线程（队列容量 `8`）；
  - 单次超时 `3_500ms`，移除外层 `repeat(2)` 避免死链双倍耗时；
  - 探测仍为 `Unknown` 时降级为 **L2 兜底候选**，放行后继续由 [DefaultAudioPlayerController.kt](../core/player/src/commonMain/kotlin/com/xmusic/core/player/DefaultAudioPlayerController.kt) 的三重自愈机制（Media3 就绪时长检查 / ≤32s 自然 EOF / <10s 切歌清理）兜底。

---

## 4. 线上排障速查清单

遇到“自动换源播不了 / 换源慢 / 播了试听”时，按以下关键字过滤 `logcat` / 诊断日志：

| 现象 | 关注日志 Tag | 排查重点 |
| --- | --- | --- |
| 候选搜不到 | `DefaultMusicSourceRepo` | 查看清洗后的搜索词、各平台是否超时或返回 0 条、是否触发了纯歌名补搜 |
| 候选被过滤掉 | `TrackSourceMatcher` | 检查歌名是否被伴奏词误拦截、标称时长差是否 `>= 30s`、繁简或主副歌名格式 |
| 某平台一直不参与换源 | `PlatformPriorityTracker` / `PlaybackSource` | 检查该平台是否在脚本 `sources` 声明中、是否处于 10 分钟熔断态（分数 `<= -2`） |
| 拿直链超时或跳过高音质 | `ScriptPlayUrlResolver` | 查看 `availableQualities` 与脚本声明交集、单档是否触及 `3.5s` 子超时 |
| 链接被判失效或试听 | `AudioDurationProber` | 查看第 1 段预检 HTTP 状态码、`Content-Type`、`totalBytes` 及第 2 段实测时长 |
| L2 放行后播放中断 | `PlaybackController` / `Media3` | 检查 Media3 就绪回调的真实时长是否触发了自愈重试与坏平台排除 |

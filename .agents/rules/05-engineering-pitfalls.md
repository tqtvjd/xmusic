# 工程反模式与防复发红线（Engineering Pitfalls）

> 本文件沉淀自 XMusic 全项目代码质量深度审查与 3 阶段 21 项整改的真实教训。所有开发者与 AI 在新增功能、修复缺陷或重构前，**必须逐条核对本文件**，避免重蹈覆辙。

---

## 一、六大编码契约（写代码前必核对）

### 1. Compose 性能与功耗契约
- **延迟读值**：呼吸骨架屏、唱针、Tab 扫光、转场进度等动画必须以 `State<T>` 形式传递，仅在 `Canvas` / `drawBehind` / `graphicsLayer` 等 **Draw 阶段**读取 `.value`，禁止在 Composable 顶层解包裸 `Float` 触发每帧全树重组（如骨架屏统一使用 `rememberSkeletonAlphaState()`，禁用 `rememberSkeletonAlpha()`）。
- **按需创建与生命周期感知**：无限帧循环（`withFrameNanos`、`rememberInfiniteTransition`）只能存在于真正可见的分支中，且必须绑定 `Lifecycle.State.STARTED`（`repeatOnLifecycle`），确保应用退后台、锁屏或停留在不可见子页时 **0 帧刷新、0 后台耗电**。
- **零 Composition 副作用**：禁止在 Composition 阶段直接修改外部 `MutableState`；所有 `LazyColumn` / `LazyVerticalGrid` 列表必须显式提供唯一稳定 `key` 与 `contentType`。

### 2. 并发、取消与状态机契约
- **缓存命中先取消旧请求**：`ViewModel` 在命中新鲜缓存提前 `return` 之前，**必须先取消在途旧 `Job`**；所有异步请求回写 `_state` 前，必须校验当前查询条件或 `requestId` 与发起时一致，防止旧平台/旧榜单/旧曲目污染新视图。
- **忙碌态必须 `try-finally` 回收**：任何置位 `isBusy = true` / `checking = true` 的协程流程，必须用 `try-finally` 兜底复位，防止异常路径导致页面永久锁死。
- **串行写盘与有限顺延**：后台全量快照写盘必须通过 `Mutex` 串行化；后台预加载必须限制候选上限（如 `take(3)`）与单次超时，禁止无上限遍历整个队列；缓存淘汰遇到被锁定的 `CacheSpan` 必须跳过并在全部锁定时退出，杜绝 `while (true)` 死循环。

### 3. 主线程零阻塞与防 OOM 契约
- **I/O 一律离主线程**：SAF 文件读写（`openInputStream` / `openOutputStream`）、大 JSON 编解码、图片 `toBitmap()` 与常规磁盘写入严禁在主线程同步执行；禁止在主线程高频调用 `SharedPreferences.commit()`。
- **输入必设上限**：所有外部文件读取（脚本、备份）与脚本代理网络响应必须强制字节上限（如脚本 ≤ 2 MiB、备份原始 ≤ 16 MiB、解压 ≤ 32 MiB），防止恶意或畸形大文件直接 OOM。

### 4. 外部输入与安全契约
- **禁止手写拼接 JSON**：所有发往外部接口的 JSON 请求体必须使用 `buildJsonObject` / `buildJsonArray` 构造，严禁字符串模板拼接用户输入或 ID。
- **防御式解析**：解析外部 JSON 禁止直接调用会抛异常的 `.jsonObject` / `.jsonArray` / `.jsonPrimitive`，统一使用 `as?` 安全转型与入口 `runCatching`；解析异常必须返回 `AppResult.Failure`，不得伪装为空列表污染负缓存。
- **沙箱与跳转白名单**：JS 沙箱必须设置 `memoryLimit` / `maxStackSize`、隐藏或令牌鉴权宿主桥接对象、限制并发 HTTP/定时器数量、拦截非 `http/https` 与环回/私网地址；外部浏览器跳转与音频直链必须通过协议/域名白名单校验。
- **凭证与日志脱敏**：含密码/Token 的模型（如 `WebDavConfig`）必须重写 `toString()` 掩码敏感字段；网络错误日志中的 URL 必须剥离 `userinfo`、`query` 与 `fragment`。

### 5. 多模块单向分层契约
- `composeApp` 只负责应用壳入口、导航装配、DI 注入、桌面小组件与 Android 存储实现，**严禁在 `composeApp/src/commonMain` 新增 `*Screen.kt` 业务页面**。
- `feature:*` 模块之间**严禁相互依赖**，且不得直接实例化底层具体实现类（如 `QuickJsLxScriptEngine`）；跨模块共享的纯值对象统一沉淀到 `core:model`。

### 6. UI 细节与无障碍契约
- **原型先行**：任何视觉与交互改动必须先更新 `docs/ui-prototype/` 经确认后再同步 Compose。
- **48dp 最小热区**：独立图标按钮点击命中区不低于 `48.dp × 48.dp`（视觉图标可保持 `18.dp` 轻量）。
- **破坏性操作二次确认**：永久删除音源脚本等不可逆操作必须提供 Material 3 二次确认弹窗，区分当前是否正在使用。
- **浮层尖角几何对齐**：带尖角的圆角浮层，尖角中心距边缘偏移必须满足 `偏移 ≥ 圆角半径 + 尖角半宽 + 平直余量`（如 `18dp` 圆角配 `10dp` 旋转尖角，中心距边缘 ≥ `28dp`），严禁尖角底脚侵入圆角弧度区。

---

## 二、对抗性单元测试准入标准

新增或修改以下 4 类逻辑时，必须配套至少 1 条负面/对抗单测：
1. **外部文件/接口解析**：覆盖畸形字段类型、HTML 错误页、含换行/引号/控制字符输入。
2. **沙箱与跳转入口**：覆盖非法协议（`file://` / `content://` / `intent://`）、环回/内网地址拦截、深递归或超限请求受控失败。
3. **缓存与并发队列**：覆盖锁定分片淘汰不死循环、旧请求晚到不覆盖新缓存/新切歌。
4. **异步忙碌态与持久化失败**：覆盖内部抛异常时 `isBusy` 复位、写盘失败时不误报成功。

---

## 三、自动化机器门禁

本地交付前与 GitHub Actions CI 均自动执行：
```powershell
.\gradlew.bat checkCodeGuardrails testDebugUnitTest :core:model:jvmTest :composeApp:assembleDebug
```
其中 `checkCodeGuardrails` 定义在根 [`build.gradle.kts`](../../build.gradle.kts)，自动拦截 KMP 导入污染、跨 `feature` 依赖、`feature` 直引具体引擎、`composeApp` 新增业务页面、`GlobalScope`/`runBlocking`、明文备份配置与裸 `rememberSkeletonAlpha()` 调用。

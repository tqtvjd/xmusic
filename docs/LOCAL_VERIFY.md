# 本地 JVM 多音源批量验证指南

为了避免每次修改或导入新脚本都要打包安装 APK 到手机上盲测，项目提供了本地 JVM 全链路验证工具 [LocalSourceVerifyTest.kt](file:///d:/AndroidDev/Proj/XMusic/core/source/src/androidUnitTest/kotlin/com/xmusic/core/source/LocalSourceVerifyTest.kt)。

> [!NOTE]
> 默认运行 `.\gradlew.bat testDebugUnitTest` 时该测试会自动跳过，保持 100% 离线；仅在显式传入 `-Dxmusic.verify.config` 或 `-Dxmusic.verify.script` 时才会触发。

---

## 1. 创建本地配置文件（推荐放在 `_reference/` 目录）

`_reference/` 已被 `.gitignore` 忽略，不会误提交到 Git 仓库。你可以新建 `_reference/verify-sources.json`：

```json
{
  "platforms": ["kw", "wy"],
  "keywords": ["晴天", "海阔天空", "起风了"],
  "tracksPerKeyword": 2,
  "sources": [
    {
      "name": "本地示例源",
      "script": "C:/path/to/your-source.js"
    },
    {
      "name": "远程示例源",
      "script": "https://example.com/your-source.js"
    }
  ]
}
```

## 2. 运行批量验证命令

```powershell
.\gradlew.bat :core:source:testDebugUnitTest --tests "com.xmusic.core.source.LocalSourceVerifyTest" "-Dxmusic.verify.config=d:\AndroidDev\Proj\XMusic\_reference\verify-sources.json" --rerun-tasks
```

验证工具会自动完成以下步骤并打印汇总报表：
1. 逐个加载脚本并检查初始化状态与声明支持的平台；
2. 对每个平台和关键词搜索抽样曲目；
3. 调用 `LxScriptEngine` 解析播放直链；
4. 对直链发起 `Range: bytes=0-1023` 探测，统计可播比例（HTTP `200`/`206`）与典型失败原因。

---

## 发布前各平台接口契约测试

新增 [PlatformApiContractTest.kt](file:///d:/AndroidDev/Proj/XMusic/core/source/src/androidUnitTest/kotlin/com/xmusic/core/source/PlatformApiContractTest.kt)，用于在发版前对 5 个内置平台（`tx` / `kw` / `kg` / `wy` / `mg`）的实际公开接口做联网验证。

- 测试代码位于 `androidUnitTest` 源集，只由 JVM 单元测试编译运行，不会被打包进 APK。
- 直接调用生产适配器与真实 `KtorNetworkHttpClient`，覆盖 TLS 校验、重定向、请求头与响应解析整条链路。
- 默认跳过，仅在传入 `-Dxmusic.apiTest=true` 时联网执行。

### 运行命令

```powershell
.\gradlew.bat :core:source:testDebugUnitTest `
  --tests "com.xmusic.core.source.PlatformApiContractTest" `
  "-Dxmusic.apiTest=true" --console=plain
```

可选参数：
- `-Dxmusic.apiTest.full=true`：遍历每个平台的全部排行榜，默认只抽测各平台首榜。
- `-Dxmusic.apiTest.platform=tx,kw`：只测指定平台。
- `-Dxmusic.apiTest.keyword=晴天`：指定搜索关键词。

### 覆盖范围

每个平台覆盖：搜索、热搜（小咪音乐未实现则跳过）、搜索联想（小咪音乐跳过）、歌单搜索、歌单广场（全部排序 + 首个热门标签）、歌单详情（动态取歌单广场首条 ID）、排行榜（首榜 / 全量）、歌词、封面（含 `Range` 探测与图片 Content-Type 校验）。

### 报告与本地门禁

- 报告输出：`core/source/build/reports/api-contract/api-report.md` 与 `api-report.json`。
- 仅在本地准备新版本时执行：本地发布脚本 `scripts/build-release.ps1` 会在构建前强制执行该测试，失败即中止发布；`-Offline` 模式会被直接拒绝。
- 不接入 GitHub Actions / 定时巡检：GitHub Runner 为境外网络环境，与国内接口实际环境不一致，且无需频繁执行。

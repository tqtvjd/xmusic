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

# LX Music 自定义源协议 (`globalThis.lx` v2) 兼容清单

本清单用于追踪 `:core:script` 对 LX Music 自定义源脚本协议的兼容进度，便于导入真实脚本时快速定位能力支持情况。

| 协议项 | 说明 | 计划阶段 | 当前状态 |
| :--- | :--- | :--- | :--- |
| 脚本头部元信息 | `@name`、`@description`、`@version`、`@author`、`@homepage` | Phase 1 | ✅ 已支持 |
| `globalThis.lx.version` | API 版本号（`"2.0.0"`） | Phase 1 | ✅ 已支持 |
| `globalThis.lx.env` | 运行环境标识（移动端 `"mobile"`） | Phase 1 | ✅ 已支持 |
| `globalThis.lx.currentScriptInfo` | 当前脚本元信息与 `rawScript` | Phase 1 | ✅ 已支持 |
| `globalThis.lx.EVENT_NAMES` | `inited`、`request`、`updateAlert` 常量 | Phase 1 | ✅ 已支持 |
| `globalThis.lx.send(event, data)` | 脚本向宿主发送初始化完成 / `updateAlert` 等事件 | Phase 1 | ✅ 已支持 |
| `globalThis.lx.on(event, handler)` | 脚本监听宿主下发的 `request` 事件 | Phase 1 | ✅ 已支持 |
| `globalThis.lx.request(url, options, cb)` | 宿主 Ktor 代理 HTTP 请求（支持 method/headers/body/form/timeout 与 `resp.raw`） | Phase 1 | ✅ 已支持 |
| `globalThis.lx.utils.buffer` | Base64 / Hex / UTF-8 编码转换桥接 | Phase 1 | ✅ 已支持 |
| `globalThis.lx.utils.crypto.md5` | 纯 Kotlin RFC 1321 MD5 摘要 + `randomBytes` | Phase 1 | ✅ 已支持 |
| 宿主运行时全局垫片 | `console`、`setTimeout`/`clearTimeout`、`global`/`self`、`atob`/`btoa`、`URLSearchParams` | Phase 4 补丁 | ✅ 已支持 |
| `globalThis.lx.utils.crypto`（其余） | `aesEncrypt`、`rsaEncrypt` 等加密扩展 | Phase 2+ / 按需 | ⏳ 按需补齐 |

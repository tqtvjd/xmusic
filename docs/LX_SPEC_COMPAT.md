# LX Music 自定义源协议 (`globalThis.lx` v2) 兼容清单

本清单用于追踪 `:core:script` 对 LX Music 自定义源脚本协议的兼容进度，便于导入真实脚本时快速定位能力支持情况。

| 协议项 | 说明 | 计划阶段 | 当前状态 |
| :--- | :--- | :--- | :--- |
| 脚本头部元信息 | `@name`、`@description`、`@version`、`@author`、`@homepage` | Phase 1 | ✅ 已支持 |
| `globalThis.lx.version` | API 版本号（`"2.0.0"`） | Phase 1 | ✅ 已支持 |
| `globalThis.lx.env` | 运行环境标识（移动端 `"mobile"`） | Phase 1 | ✅ 已支持 |
| `globalThis.lx.currentScriptInfo` | 当前脚本元信息与 `rawScript` | Phase 1 | ✅ 已支持 |
| `globalThis.lx.EVENT_NAMES` | `inited`、`request`、`updateAlert` 常量 | Phase 1 | ✅ 已支持 |
| `globalThis.lx.send(event, data)` | 脚本向宿主发送初始化完成 / `updateAlert` 等事件（返回 `Promise`） | Phase 1 | ✅ 已支持 |
| `globalThis.lx.on(event, handler)` | 脚本监听宿主下发的 `request` 事件（覆盖重注册，支持 `musicUrl`/`lyric`/`pic`） | Phase 1 | ✅ 已支持 |
| `globalThis.lx.request(url, options, cb)` | 宿主 Ktor 代理 HTTP 请求（支持 method/headers/body/form/formData/timeout/binary、`resp.statusMessage`/小写 `headers`） | Phase 1 | ✅ 已支持 |
| `globalThis.lx.utils.buffer` | Base64 / Hex / UTF-8 / Latin1 / Binary 与 ArrayBuffer/TypedArray 转换桥接 | Phase 1 | ✅ 已支持 |
| `globalThis.lx.utils.crypto.md5` | 纯 Kotlin RFC 1321 MD5 摘要 + `SecureRandom` `randomBytes` | Phase 1 | ✅ 已支持 |
| `globalThis.lx.utils.crypto.aesEncrypt` | AES（ECB/CBC-128/192/256 + PKCS#5/7 填充） | Phase 2+ / 按需 | ✅ 已支持 |
| `globalThis.lx.utils.crypto.rsaEncrypt` | RSA 无填充公钥加密（兼容 X.509 与 PKCS#1 PEM） | Phase 2+ / 按需 | ✅ 已支持 |
| `globalThis.lx.utils.zlib` | `inflate`、`deflate` 异步压缩/解压（带防 Zip Bomb 上限保护） | Phase 2+ / 按需 | ✅ 已支持 |
| 宿主运行时全局垫片 | `console`、`setTimeout`/`clearTimeout`、`global`/`self`、`atob`/`btoa`、`URL`、`URLSearchParams` | Phase 4 补丁 | ✅ 已支持 |
| `updateAlert` 弹窗 | 源更新提示 UI 交互（单次会话限 1 次、1024 字符截断与 HTTP/HTTPS 外链校验） | Phase 2+ / 按需 | ✅ 已支持 |

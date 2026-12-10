# 安全策略（Security Policy）

## 报告安全漏洞

如果你在 XMusic 中发现了安全漏洞，**请勿通过公开 GitHub Issue 披露**，以免在修复前造成风险扩散。

请通过 GitHub 仓库的 **Security Advisories（Private vulnerability reporting）** 私下提交漏洞详情。

## 重点关注范围

我们尤其关注以下安全边界问题：
- **JS 脚本沙箱逃逸**：`quickjs-kt` 沙箱中暴露了超出 `globalThis.lx` 白名单的宿主能力或文件系统访问。
- **超时与熔断失效**：脚本初始化（5s）或网络请求（15s）超时保护失效，导致主进程阻塞或崩溃。
- **敏感凭据泄露**：WebDAV 配置或本地存储中的凭据未妥善隔离或存在明文外泄风险。

收到报告后，我们将在核实后尽快评估、修复并发布说明。

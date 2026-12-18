# 播放中歌词与进度短暂归零

2026-12-18，针对 Media3 1.11.1。录屏共 344 帧，归零开始于 2.395、5.109、7.838 秒，分别持续约 103、385、152 毫秒。间隔为 2.714 和 2.729 秒。录屏没有同时段的播放日志，不能区分当时是自动切歌还是手动切歌后进入此状态。

## 源码路径

行号以 Google Maven 的 [session 源码包](https://dl.google.com/dl/android/maven2/androidx/media3/media3-session/1.11.1/media3-session-1.11.1-sources.jar) 和 [exoplayer 源码包](https://dl.google.com/dl/android/maven2/androidx/media3/media3-exoplayer/1.11.1/media3-exoplayer-1.11.1-sources.jar) 为准。已用本地 AAR 的 javap 行号表核对控制器判断分支。session 源码包 SHA-256 为 `003F9B14862751616CEDCEA452E1FD7638A0D47D1B3CA2F2458C3CCB931F42AC`。

1. 播放窗口为 A、B。真实切到 B 后，服务端 `MediaSessionImpl.onPositionDiscontinuity`（1928–1946）保存上次跳转的终点 B，索引 1，原因是 AUTO_TRANSITION 或 SEEK。
2. XMusic 的 `Media3AudioPlayerEngine.onMediaItemTransition` 在主线程下一轮删除已播的 A。B 变为索引 0。只要 B 的 period UID 未变，`ExoPlayerImpl.removeMediaItems`（731–751）就不会为这次删除报告新的位置跳转。追加下一首到非空列表同样不报告跳转（709–728）。
3. `MediaSessionImpl.onTimelineChanged`（2004–2030）和 `PlayerInfo.copyWithTimelineAndSessionPositionInfo`（625–634）刷新当前索引到 0，但保留历史跳转终点 1。初始空列表有单独处理。`MediaSessionStub.copyWithUniqueUids`（2495–2506）保留该索引。
4. 客户端删除历史或追加歌曲时先预测新列表。`MediaControllerImplBase`（1090–1158、1355–1362、3490–3541）将预测状态中的跳转终点写成当前 B 的索引 0。非空列表的追加本身不直接发出切歌事件。
5. 服务状态回传时，`onPlayerInfoChanged`（2940–3036）比对本地预测与服务快照。即使当前媒体项相等，只要位置记录变化、原因是自动推进或定位，两个历史终点索引 0 与 1 不等就能推导出 AUTO 或 SEEK。`notifyPlayerInfoListenersWithReasons`（2533–2538）把当前 B 交给监听器。此时 `getCurrentMediaItemIndexInternal`（3486–3488）读的是实际索引 0。
6. 旧控制器在预置目标不匹配时搜索整个队列，找到当前 B 后写零、保存断点并重新预加载。前台 500 毫秒轮询再恢复实际位置。重复追加也可能使播放器窗口累积多份下一首。应用的 `AppModule.kt` 配置预加载等待 2500 毫秒，后续还需解析、调度和会话回传。录屏多出的约 0.22 秒是合计差值，无法拆分各段耗时。

## 离线分支实验

从上述 session 源码中抽出 `MediaControllerImplBase.java` 第 2979–3013 行的原始判断，移除注解，用 JDK 17 和 common AAR 常量执行。用简化数据对象提供两个非空列表、相同的当前 B、实际索引 0、本地预测终点 0、关闭原生循环、无广告。此实验只运行判断分支，不模拟 Binder 时序。

| 服务端上次跳转原因 | 服务终点 0 | 服务终点 1 |
| --- | --- | --- |
| AUTO_TRANSITION | 无 | AUTO |
| SEEK | 无 | SEEK |
| REMOVE | 无 | 无 |
| INTERNAL | 无 | 无 |

所以仅追加歌曲不足以触发循环。之前的索引差、仍有效的跳转原因和客户端预测回传共同构成触发条件。回收历史本身也可能触发首次误报。若随后在索引 0 上真实定位，服务中的历史位置可能被更新，循环便会中断。

## 修复及验收

- XMusic 自行管理单曲循环，重复同一首也会进入追加的下一项。因此按实际窗口索引和媒体 ID 判断，索引 0 的通知不消费预置。此约束依赖当前窗口模型，若将来改用原生循环需重新评估。
- 业务层只消费已登记的预置项。修改队列时仅对刚撤销且引擎确认已切入的不同曲目做补偿，已移除或 ID 不唯一时按新队列恢复。手动切歌核对实际目标，无法复用则回退重建。
- 真正进入同 ID 的下一轮或主动定位到开头时，允许缓冲位置归零。普通同曲短暂缓冲仍保留原进度。
- 回归用例见 `MediaItemTransitionTest` 和 `DefaultAudioPlayerControllerTest`。后续如获真机授权，可分别自动和手动切到 B，观察移除 A、追加 C 时的原因与实际索引，确认每轮只预置一次、断点不归零、睡眠定时不误触发。

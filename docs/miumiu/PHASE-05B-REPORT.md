# MIU-0011 · Phase 05B 官方 CLI 播放联动

分支 `feature/phase-05b-online-playback`，基准 `86c6ec414cd7296503e403032a0c02aca7b28d41`。实现与证据提交 `48ce74ea765c7c3e6223d593caee8611ae8a5393`，报告另行提交。

## 结论

**真实联动 BLOCKED。** [开放平台个人 FAQ](https://developer.music.163.com/st/developer/document?docId=3b75ab8e475d41ca93d91ebd4dfd383f)明确个人应用目前仅提供 ncm-cli，曲库另受版权限制。[官方 CLI](https://www.npmjs.com/package/%40music163/ncm-cli)及[网易官方示例](https://github.com/NetEase/skills)介绍了命令行与 Agent 调用方式。未查到明确覆盖个人桌面播放器持续查询、界面展示及控制播放的条款，也未查到一概禁止的规定。05A 本人已在官方工具验证登录和部分曲目播放，不能据此判定 miumiu 已获授权。

本阶段未调用已登录的 CLI，未访问凭证、抓取 TUI、请求用户数据或获取音乐地址。未新增模拟页面。仅查询公开文档和执行工程交付所需网络操作。

|能力|结果及限制|
|---|---|
|真实连接、账户、个人歌单、喜欢列表、搜索与曲目权限|BLOCKED，未展示任何个人数据|
|真实状态、进度、控制及四处 UI 同步|BLOCKED，未实现真实 OfficialControl。结构化输出、标识稳定性、时间单位、刷新周期、错误码均未核实|
|本地与在线实切、关闭 PC 和 Chrome 后独立播放|NOT RUN，未启动线上进程|
|后端互斥、断线、授权过期、重连|PASS，隔离测试，实际官方进程停止确认仍待验证|
|本地回归与截图|PASS，[实机账户页与本地播放](evidence/05b/account-local.png)，仅使用自制样本|

## 实现与证据

PlaybackController 异步串行交接，切换期间拒绝重入及控制请求。只有旧后端关闭且确认释放才会创建下一后端，无法确认时保留错误并禁止启动新输出。线上曲目使用非空标识，播放实例与更新序号分开，过滤旧实例、同代冲突及过期回调。断线、限流或失去授权后清空控制能力，须显式建立新会话。以上均为内部契约，尚无产品端在线切换入口。

- `gradle -p desktop --offline backendCheck build installDist` 退出 0，覆盖重播、过期快照、并发切换、停止未确认、初始化失败和恢复。
- `gradle -p desktop --offline stabilityCheck catalogCheck :audio:audioCheck` 退出 0，音频 23/23，含两个本地输出先后提交 PCM、设备时钟推进和前一输出释放检查。另通过连续切歌 40 次、导入中选曲和退出测试。
- 隔离数据目录下 `miumiu.bat` 分别运行 `--verify`、`--library-check`、`--library-restore`，均退出 0。玻璃差异 224571 像素，模糊差异 203300 像素。首页到沉浸页进度 2.83 → 6.64 秒，播放代次保持 3。
- 首轮隐藏启动 Java 运行 `--desktop-check` 阶段 0 超时，退出 1，原因未确定。改用 `miumiu.bat --desktop-check` 正常启动，独立任务采样，退出 0。主窗至 Mini 进度 6.61 → 12.73 秒，代次保持 1。Mini 反复创建关闭 30 次，主窗 GL 对象保持 63，托盘控制及恢复通过，退出存活 GL 对象为 0。

## 性能与后续条件

复用 `desktop/performance.ps1` 的 Windows 计数器口径，约每 0.5 秒采样一次，从 JVM 递归统计子进程，实际各样本均为单 JVM。以下为本地播放短测，含窗口调整，未按正式协议预热，无稳态结论。

|阶段|样本数|平均私有工作集 MB|平均整机 CPU 占比|
|---|---:|---:|---:|
|主窗|6|133.57|0.755%|
|Mini|10|153.05|0.511%|
|托盘|10|141.83|0.142%|

在线 JVM、CLI、mpv 及辅助进程合计 NOT RUN。未将 [05A 单独工具数据](PHASE-05A-REPORT.md) 与本次结果相加。

请向开放平台确认个人非商业 GUI 能否通过本机 CLI 查询登录状态、歌单和曲目信息，展示结果并控制官方播放器，另确认适配器源码公开及分发条件。只需公开条款或脱敏答复。获准后先验证公开结构化命令，再限制进程并发、超时及输出体积，验证真实停止回执及重连。不得用屏幕文字推断状态。

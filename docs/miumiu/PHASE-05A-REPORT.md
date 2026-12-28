# MIU-0010 · Phase 05A 网易云音乐账户与在线音源

分支 `feature/phase-05a-netease-integration`，基准 `f158ddc0728be4317ed34bad839bdf7a117a2d7f`。实现、测试和截图提交 `9e8b6db1271152339e5e0729e865fb191211632c`，本报告单独提交。

## 真实验证边界

**官方工具个人播放已验证。miumiu 直接接入仍待平台确认。** 产品目标保留授权在线播放。未启动上游登录模块，未提供非官方接口回退。

|验收项|结果与证据|
|---|---|
|个人入驻、配置、扫码|PASS，操作者本人完成，确认官方配置向导验过应用凭证并扫码成功。未独立读取登录凭证或账号身份|
|官方 TUI 歌单与播放|PASS，操作者确认歌单可见、有声音、进度正常。部分曲目自动跳过，无明确原因，未重试或切换服务|
|独立运行|观测到 Node → mpv.com → mpv.exe 及控制台辅助进程。未检出网易云 PC，另有 Chrome 进程，双端同时关闭 NOT RUN|
|miumiu 识别真实登录、曲目、进度和控制|BLOCKED，未获得明确 GUI 调用范围，未读取 TUI 屏幕、日志或凭证文件。仅进程运行不能证明登录|
|个人资料、喜欢列表、真实歌单导入、搜索、封面、逐曲权限|在 miumiu 中均 BLOCKED。TUI 歌单可见不证明独立应用具有上述权限|
|账户 UI 和模拟播放适配|PASS，离线测试。真实二维码、登录和注销继续由官方工具提供|

[官方个人引导](https://developer.music.163.com/api/openplatform/developer/apidoc/get?docId=9504d35aa41a47c6ac9830b2dbf48f94)与[个人 FAQ](https://developer.music.163.com/api/openplatform/developer/apidoc/get?docId=3b75ab8e475d41ca93d91ebd4dfd383f)限定个人调用渠道、额度和内容权益。会员也可能遇到渠道版权限制，无法据此确定本次跳过原因。GPL-3.0 适用于上游代码，CLI 包元数据声明 MIT，均不能代替服务授权及曲目许可。

## 环境与安全

经本人同意在 D 盘独立目录准备 [官方 ncm-cli 0.1.7](https://www.npmjs.com/package/@music163/ncm-cli/v/0.1.7)，沿用 Node 22.19.0。核对 npm SHA-512，锁定依赖后离线安装，禁用安装脚本。按 [mpv 官方安装页](https://mpv.io/installation/)选用 shinchiro Windows 构建，校验发布资产 SHA-256。mpv v0.42.0-269-gafd386480 以 WASAPI 播放自制样本成功。工具版本与本地样本命令退出 0，用户交互命令退出码未采集。

工具目录限制为本人、系统和管理员访问，启动器为子进程设置独立用户目录和 PATH。不要分享或打包工具目录。未将私人配置、官方工具输出、用户歌单或真实歌曲截图提交。只记录进程计数器，无应用参数或音频地址。登录、会话续期、注销和诊断上报须由本人在官方工具决定。未审计第三方二进制的全部网络行为。

## 架构与复用审查

|上游源码|结论|
|---|---|
|NeteaseLogin.kt / CredentialStore.kt|借鉴等待、过期和失败状态。排除非官方扫码、凭证提取及旧目录迁移|
|NeteaseApi.kt / NeteasePlayback.kt|歌单名称、数量、归属等可作为字段参考。排除私有请求、播放地址解析及多路径重试|
|MusicPlayer.kt / NeteaseMusicModule.kt|沿用播放代次、队列、热键分工。单例涉及音源请求，模块依赖游戏事件与 HUD，均不初始化|
|LyricsProvider.kt|行时间戳、二分定位可复用；保留桌面本地歌词逻辑，未接入联网获取|

PlaybackController 每实例只委托一个 PlaybackBackend。LocalBackend 保留原解码器和队列。NeteaseBackend 接收带版本的类型化快照，通过 OfficialControl 提交受能力约束的命令；过期、失败、限流或注销会清除曲目信息并停止请求。测试替身仅位于测试源码中，不启动解码器，不用计时器推算进度。真实应用目前只实例化本地后端，未做在线热切换。账户页、播放栏、Mini、托盘和沉浸页已适配状态或能力；系统媒体发布仍按本地路径处理。

## 性能与测试

本人使用官方工具期间，按专用 mpv 路径与父子 PID 识别进程树。约 12 秒、11 次 PerfMon 快照，私有工作集均值与整机 CPU 如下。未同步取得逐秒播放状态，不能当作完整在线播放基准。

|进程|MB|CPU|
|---|---:|---:|
|Node / CLI|24.39|0.008%|
|mpv.exe|32.77|0.097%|
|mpv.com|0.32|0%|
|conhost|0.82|0%|
|合计|58.30|约 0.105%|

本次未让 miumiu 与 CLI 联动，JVM 和在线工具合计的空闲、在线、Mini、后台四态均 NOT RUN。保留 [04B 实测](PERFORMANCE.md)，不相加推算在线成本。

以下命令退出 0。Gradle 使用 8.14.3，桌面启动器使用隔离样本目录。

- `gradle -p desktop --offline backendCheck build installDist` 验证模拟账户状态、动态能力、过期快照、撤销、无重复本地线程及 [账户页真实 framebuffer](evidence/05a/account.png)。
- `gradle -p desktop --offline stabilityCheck catalogCheck :audio:audioCheck` 验证生命周期、播放调度、本地音频 22/22。
- `miumiu.bat` 分别执行 `--verify`、`--library-check`、`--library-restore`、`--desktop-check`。音乐库前两轮在阶段 4 和 5 超时，增加意外最小化恢复和诊断，第三轮与重启通过。首页至沉浸页播放代次始终为 3，进度 2.83 → 6.59 秒。[账户页与本地播放实机截图](evidence/05a/account-local.png) 使用自制素材。玻璃、Mini、托盘退出回归通过。

## 待授权事项

请本人通过平台控制台或官方客服确认个人自用的本地 GUI 能否调用已安装的 ncm-cli、读取结构化账户和播放状态、显示歌单及封面、控制 mpv。另行确认公开发行客户端、捆绑工具和用户独立配置的条件。只需公开条款或脱敏答复。明确允许后再验证受支持的状态输出、双端关闭、账号失效和全进程树性能。

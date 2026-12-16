# 账号与隐私审计

限 v1.8.0 静态阅读。保护会话、收听历史、配置和媒体元数据。主要边界为同机文件访问、网络响应与跳转、第三方服务和子进程。等级用于桌面移植排序，未用真实账号测试。

|等级|证据及影响|上线前处理|
|---|---|---|
|高|NeteaseLogin.kt:60–108,155–180 扫码轮询，从 Set-Cookie 提取登录态。NeteaseApi.kt:38–90 读写 UTF-8 明文，退出写空。CredentialStore.kt:12–38 共用 APPDATA，含多种会话文件。DangoMusic.kt:39–40 可回退配置目录。|禁止自动读取、迁移、导出。正式版默认禁用非官方登录。若另获批准，评估[用户范围 DPAPI](https://learn.microsoft.com/en-us/windows/win32/api/dpapi/nf-dpapi-cryptprotectdata)、最小权限、撤销与日志脱敏，同用户进程仍有风险。|
|高|NeteaseApi.kt:658–677 每次 GET 按字符串后缀选择 Cookie，缺域标签边界和 HTTPS 强制，手动处理最多六轮请求。NeteaseLogin.kt:161–177 未显式禁跳转。不能据此断言发生泄露。|逐跳验证 HTTPS、精确主机与端口，账号请求拒绝跨源跳转，媒体下载永不附登录态。|
|高|NeteaseApi.kt:97–118 可回读官方客户端 recentListen 获取 UID。SystemMedia.kt:188–218 将歌名、歌手用于所选源搜索。|禁读客户端文件。只读 SMTC 默认零外发，断网和网络观察验证，封面缺失用占位。|
|中|SystemMedia.kt:98–135 启动带 Bypass 的编码 PowerShell，丢弃 stderr，读 stdout 并 waitFor，停止 destroy，代次检查，连续失败三次或退出码 2 停止，读到数据会重置失败计数。|正式版改直接 WinRT，限制等待、回收进程、保留脱敏错误。本探针仅一次只读枚举，不改执行策略。|
|中|SourceHttp.kt:22–39 允许 HTTP 和 HTTPS，最多六轮，未见显式账号头。AuthHttp.kt:25–43,55–79 对其他提供方隔离 Cookie、限定 HTTPS 主机端口且禁重定向。|统一网络策略，限制体积、超时和来源，拒绝降级。|

NeteasePlayerRequest.kt:25–51 对 interface.music.163.com 使用 HTTPS、禁跳转，发送 Cookie，部分字段进入请求体。所查登录与点播路径直连网易域名，未见固定第三方代理。不能推广到所有媒体 URL。ListenParty.kt:128,176,497–508,533–540 在房间内可经 Firebase 同步失败曲目或播放状态。NeteaseMusicModule.kt:155,329 另有更新检查。默认禁用这些入口。未在所审普通点播链路发现专门向网易自动提交播放历史的调用，未抓包，服务端记录未知。

NeteaseApi.kt:652–655 对 reset 等待 400 ms 重试一次。NeteasePlayback.kt:13–65 按音质回退至旧接口，保留试听标志，部分拒绝码抛错。MusicPlayer.kt:470,495–518 提示试听，普通队列失败后约 3 秒跳过，累计十个不同失败项或无候选时停，跟随和成员例外。未见直接破解付费内容的证据，不能证明权限合规。桌面遇拒绝、限流或权限不明须停止，不自动换接口或连续跳歌。严禁伪造设备、绕过授权或风控。

补充核对 common/core/src/main/resources/assets/dangomusic/system-media.ps1:12–30,40–63。上游常驻脚本异步读标准输入，固定分支处理播放控制和数值跳转，约 300 ms 轮询，读取媒体属性与时间线，未见 Thumbnail 读取。SystemMedia.kt:78–100 从包内读脚本，停用时关闭输入并终止进程。未执行此脚本。桌面只读模式应移除控制通道。

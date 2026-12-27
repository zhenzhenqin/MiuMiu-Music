# MIU-0007 · Phase 03D 官方 CLI 可行性

**NO-GO，暂不将 ncm-cli 作为 miumiu 的在线后端。** 官方提供 Windows + mpv 路线，具备脱离 PC 客户端和 Chrome 的技术可能性。当前没有核实本地 GUI 调用及第三方发行授权，也未证明状态接口稳定或完成双端关闭后的播放。保留现有本地引擎。

分支 `feature/phase-03d-official-cli`，03C 本地及远端基线 SHA 均为 `f2a00597ca44550789e58fd930d2e90b159ada78`。本阶段仅提交本文，交付 SHA 可用 `git log -1 --format=%H -- docs/miumiu/PHASE-03D-REPORT.md` 查询。

## 授权审查

[个人引导](https://developer.music.163.com/api/openplatform/developer/apidoc/get?docId=9504d35aa41a47c6ac9830b2dbf48f94)要求成年实名、应用初始化并设每日额度。[官方 FAQ](https://developer.music.163.com/api/openplatform/developer/apidoc/get?docId=3b75ab8e475d41ca93d91ebd4dfd383f)限定个人场景使用官方 CLI，播放须登录，会员仍受版权限制。官方列出 Agent 调用示例，未找到允许通用第三方 GUI 包装、随包分发或面向其他用户提供播放的明确条款。个人自用 GUI 与公开发行分别标为 BLOCKED，不能据此断言官方禁止一切 GUI。

[npm 官方包](https://www.npmjs.com/package/@music163/ncm-cli/v/0.1.7)元数据标示 MIT，不能据此推定音乐服务和内容授权。[厂商入驻](https://developer.music.163.com/api/openplatform/developer/apidoc/get?docId=4313d6b51e6f42e0824a3c56a628a785)需企业申请和付费评估。后续须取得平台对本地调用、开源发行、用户独立配置、歌词展示及调用额度的明确答复。未申请、登录或读取用户凭证。

## Windows 命令与能力

对照[官方 CLI 说明](https://developer.music.163.com/api/openplatform/developer/apidoc/get?docId=2327e302009c437eb02af48f63d6e514)及[网易官方仓库固定版本](https://github.com/NetEase/skills/blob/58ff0771d6977feb847d6bfe322280eec4bec004/netease-music-cli/SKILL.md)。npm latest 为 0.1.7，校验发布包 SHA-512 后在仓库外安装运行依赖，禁用安装脚本。使用 Node 22.19.0，清空继承的用户环境，重定向主目录，以 Node 权限限制文件和子进程，拦截常见网络连接。仅执行官方入口的版本与帮助查询。

|能力|官方依据及验证结论|
|---|---|
|版本与命令树|--version 返回 0.1.7，PASS。--help 和 commands 均提示缺少应用凭证，动态命令树 BLOCKED，以下均为文档能力|
|Windows 播放|官方包列 mpv 0.34+，FAQ 要求 PATH 可发现。Windows 可用 mpv，与官方 App 播控通信仅支持 macOS。本机 PATH 未找到 mpv，真实播放 NOT RUN|
|状态|state 有文档。未证实稳定 JSON、版本化字段、进度单位、事件推送或刷新频率|
|播控|play、pause、resume、stop、prev、next、seek（秒）、volume（0–100）有文档，效果未实测|
|搜索、歌单和队列|search song、play --playlist、queue、queue add/clear 有文档。完整歌单读写及返回结构未核实|
|歌词|TUI 有同步歌词视图，未证实提供可供 GUI 使用的结构化时间轴或展示许可|

## 进程开销与安全

CLI 作为 Node 入口运行，同一进程只计一次。每约 15 ms 采样，列出采到的最大工作集与末次累计 CPU 时间。短命进程存在漏采。

|命令|退出码|工作集 MB|CPU ms|墙钟 ms|
|---|---:|---:|---:|---:|
|--version|0|47.2|125|156|
|--help|1|50.9|140.6|188|
|commands|1|49.4|156.3|196|

未启动 mpv，播放期间 Node、mpv 及其他子进程合计开销 NOT RUN。未开关用户的 Chrome 或网易云。以上不含 miumiu JVM，不能拿启动样本与本地播放稳态比较。未读取音频地址、下载歌曲或上传诊断。命令参数、诊断日志及上下文传递均有隐私风险，禁止转交会话原文、自动登录或代管密钥。

## 适配设计与重审条件

仅设计 PlaybackBackend，提供能力集合、播放状态快照、异步控制和关闭。LocalBackend 委托现有 PlaybackController。候选 CliBackend 仅调用用户安装的官方工具，固定可执行文件和参数白名单，不经 shell，限制超时与输出，合并过期请求。搜索和歌单独立于播放控制，缺失字段显示未知。禁止抓取 TUI 或用本地定时器伪造进度。动态命令及多进程生命周期需要逐版本回归，避免每帧启动 Node。

授权明确后由用户自行在官方工具中配置、登录并发起播放。再在两端关闭的条件下只读核对状态、进度及进程树，验证合约后重新评估。本阶段未实现适配器，未修改 UI、音频和音乐库，未运行无关构建。

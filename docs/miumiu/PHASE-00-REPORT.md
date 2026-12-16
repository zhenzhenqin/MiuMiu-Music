# MIU-0001 · miumiu Phase 00 执行报告

2026-12-16，Windows 本机验证。状态只覆盖表中列明的范围。

## A 执行摘要

独立桌面路径具备继续验证的基础。已在未启动 Minecraft 的情况下创建原生窗口、绘制原版圆角形状、链接两组玻璃程序并输出合成 PCM。现有证据不足以确认完整 Liquid Glass 视觉一致性、共享界面运行时闭合或产品性能。未开发正式 UI、登录、安装包或后续功能。

## B 上游基线

[上游 DangoMusic](https://github.com/Sorihiko/DangoMusic) 的 v1.8.0 经远端标签与本地 HEAD 核对为 a28f6d45e3c965a30ae801639f862934f664c9f7。保留 upstream、GPL-3.0、字体许可及原作者资料。未创建公开仓库或推送。

## C 环境

Windows 11 家庭中文版 10.0.26200 x64，i5-13500H，可见物理内存 15.75 GiB。初查 C / D 分别可用 15.66 / 280.11 GiB。Iris Xe 驱动 32.0.101.5763，RTX 3050 Laptop 6 GB 驱动 32.0.15.6078，另有两块虚拟显示适配器。仅核显执行 GL 验证。

PowerShell 7.7.0，Git 2.49.0.windows.1，Java / javac 21.0.9，发现 jpackage 和 Maven 3.9.9 目录，PATH 未检出独立 Gradle、cl 或 CMake。复用已有 Gradle 8.14.3 分发，缓存和探针依赖放 D 盘。

## D 完成工作

初始目录无仓库，D 盘目标无同名冲突。已建 D:/MiuMiu 下的 workspace、sdk、gradle-cache、app-data、releases、logs。完成分支初始化、源码定向审查、风险登记、性能测试方案及可复跑的隔离探针。未修改系统设置或上游代码。

## E 架构和复用

common/ui 依赖 common/core，通过 Gfx、RenderContext 和 Platform 接入宿主。A 可沿用几何、弹簧、均衡算法与 GLSL。B 适配播放栏、沉浸页、封面上传和音频输出。C 重建桌面窗口绑定、纹理管理、账号及媒体服务边界。D 排除游戏加载器、世界声学、聊天拖拽与游戏音频。逐文件行号见 UPSTREAM_AUDIT.md。

## F 关键难点

推荐 modern。它已有 VAO/VBO 和 GLSL 150，modern26 共享这份实现。legacy 还依赖固定管线。关键工作是替换游戏窗口、还原抓帧与多级模糊、校正高 DPI 裁剪、管理字体图集和销毁 GPU 对象。整曲字节缓存也可能挤占后台内存预算。

## G 安全

高风险项包括明文 Cookie、域名后缀与跳转限制不足、读取官方客户端历史及系统媒体自动在线匹配。中风险项包括 PowerShell 子进程管理和访客请求允许 HTTP。未发现普通点播专门上报历史或直接破解付费内容的确证，一起听存在房间同步。仅静态审查，未登录或抓取私人数据。桌面默认禁用非官方账号和隐式联网，措施见 SECURITY.md。

## H 验证结果

|项目|状态|证据|
|---|---|---|
|A 共享构建|PASS|7 个任务执行，生成 core-1.8.0.jar 和 ui-1.8.0.jar|
|B GLFW|PASS|Intel Iris Xe，OpenGL 3.2.0，400×240 窗口|
|C 原版 Shader|PASS|Shape 编译、链接、绘制及中心和背景像素检查通过。Glass 和 Glass Blur 编译链接通过|
|完整玻璃画面|NOT RUN|未移植背景采集及合成链|
|D Java Sound|PASS|自制低幅 440 Hz、100 ms、44.1 kHz 单声道 16 位，写入并排空，未验证听感|
|E SMTC 枚举|PASS|WinRT 返回一个会话|
|网易云元数据|BLOCKED|未检出正在播放的 CloudMusic，曲名、歌手、进度、封面均未验证|
|产品性能与打包|NOT RUN|仅制定预算和协议|

## I 命令及证据

仓库根执行，下列日志均在 D:/MiuMiu/logs。环境通过 Get-CimInstance、Get-PSDrive、Get-Command 和版本命令检查。

- PASS，git ls-remote https://github.com/Sorihiko/DangoMusic 'refs/tags/v1.8.0*'、git clone -o upstream -b v1.8.0 --single-branch https://github.com/Sorihiko/DangoMusic miumiu-music、git switch -c feature/phase-00-foundation、git rev-parse HEAD 均为 0。
- Gradle 8.14.3 的 gradle.bat -p common --no-daemon --max-workers=2 '-Pkotlin.compiler.execution.strategy=in-process' :core:build :ui:build。首次下载耗时过长，主动停止，FAIL，退出 -1，build.log。第二次追加 --info、进程级 HTTPS 系统代理与 30000 ms socket 超时。PASS，退出 0，耗时 7 分 53 秒。retry.log 保留 URL 构造器等弃用警告，完整命令见 commands.txt。两模块 test 均为 NO-SOURCE，单元测试 NOT RUN。
- PASS，pwsh -NoProfile -File desktop-spike/run.ps1 返回 0。javac、java Probe gl、java Probe audio、powershell.exe -NoProfile -NonInteractive -File desktop-spike/smtc.ps1 均为 0，完整参数见脚本。gl.log、audio.log、smtc.log 和 shape.png 为本机证据，图片是帧缓冲回读。

## J 文件

新增 AGENTS.md，desktop-spike 下 Probe.java、run.ps1、smtc.ps1，docs/miumiu 下 PRODUCT.md、ARCHITECTURE.md、UPSTREAM_AUDIT.md、SECURITY.md、PERFORMANCE.md、ROADMAP.md、PHASE-00-REPORT.md。未改既有文件。

## K 未决问题

共享运行时依赖、原版玻璃合成、中文字体、多屏缩放、独显兼容、音频设备变化、官方客户端联动及资源预算均待验证。

## L 下一阶段建议

仅建议批准离线单窗、原版玻璃与中英文字切片、零隐式联网和资源回收验证。暂不接入账号与完整播放页。

## M Git 交接

本地 feature/phase-00-foundation。用 git log -1 --format=%H -- docs/miumiu/PHASE-00-REPORT.md 定位本次报告提交，最终完整 SHA 另存 D:/MiuMiu/logs/HEAD.txt 并随交接消息提供，避免提交自引用。

## N 自评

PASS（限 Phase 00 工程基础和最小技术可行性），建议有条件通过。官方客户端联动仍 BLOCKED，未达到产品验收或发布条件。停止开发，等待独立复核与 Phase 01 指令。

# MIU-0002 · miumiu Phase 01 验收报告

2026-12-16｜**核心渲染验证 PASS，提交独立审查**。已在 Windows 11 核显上打开独立 miumiu 窗口。两个面板和底部胶囊实际采样了背景，播放图标和进度仅供交互验证，没有音频与在线服务。

![原版玻璃合成](evidence/full.png)

## 工程与复用

desktop 是独立 Gradle 工程，和 desktop-spike 分离。使用 JDK 21、Gradle 8.14.3、Kotlin 2.0.21、LWJGL 3.3.3。按源码路径复用 common/core 的 Color、common/ui 的 Layout 和 Spring，直接打包原版 Inter 字体及 modern GLSL。未修改上游着色器。窗口入口不调用 DangoClient，也不初始化凭证、更新或媒体服务。

DesktopPlatform 管理键鼠、关闭和缩放。1280×800 设计坐标等比居中，鼠标按窗口与 framebuffer 比例反算。Gpu 和 Renderer 取代依赖游戏状态的 Gl、Imm 与 GlassRenderContext 包装。新增本地光带背景，采集后按原算法降至 1/2、1/4、1/8，soft 横纵模糊两轮、frost 三轮，再经原玻璃程序计算折射、色散、斜面、高光、染色和透明度。文字和图标使用 Java2D 固定图集及原 font 程序，进度条使用原 shape 程序。未实现通用图片加载或动态字库。

## 复跑与实测

在仓库根目录使用 PowerShell 7。以下各命令实测退出码均为 0。

```powershell
pwsh -NoProfile -File desktop/run.ps1 -Offline -BuildOnly
desktop/build/install/miumiu/bin/miumiu.bat --verify
pwsh -NoProfile -File desktop/check-window.ps1
pwsh -NoProfile -File desktop/check-window.ps1 -Trace
```

直接运行上面的 bat 不带参数即可交互。B 冻结背景，空格切换图标，悬停展开胶囊，Esc 退出。默认数据目录 D:/MiuMiu/app-data/desktop。离线构建需要已有缓存。初次脚本拼接错误已修复，最终构建成功，Gradle 提示守护进程元空间不足，构建完成后退出。test 无测试源码，使用窗口集成验证。

|检查|结论与证据|
|---|---|
|独立构建及启动|PASS，Intel Iris Xe，OpenGL 3.2 Core，无游戏或加载器依赖|
|着色器像素贡献|PASS，同一 1280×800 固定背景，[关闭玻璃](evidence/off.png) 与完整帧差 224,384 像素，[仅关闭模糊](evidence/no-blur.png) 差 203,174 像素|
|中英文与动画|PASS，检查完整、展开、缩放图，无明显乱码、反转或裁剪|
|20 次窗口调整|PASS，每次检查帧内容、五个 FBO 和存活对象，均为 20 个 GL 对象，退出归零，无 GL 错误|
|DPI|150% PASS，100% 和 125% NOT RUN，未更改系统设置|
|关闭和重启|PASS，多次启动并正常关闭，未发现残留应用进程|

![胶囊展开](evidence/expanded.png)
![调整至 1024×640](evidence/resized.png)

[六秒动画](evidence/motion.mp4) 使用本机实际帧缓冲按固定时间步采集 150 帧，25 fps 编码，不能证明实时帧率。[脱敏记录](evidence/results.txt)含各次缩放结果。

## 占用与安全边界

普通窗口单次短测，每态约 4.4 秒，每 250 ms 采工作集，CPU 按逻辑处理器总数归一化。以下为原型数据，未计构建进程和截图测试，不能据此判断产品性能达标。

|状态|平均工作集 MB|平均 CPU|
|---|---:|---:|
|动态前台|200.2|1.03%|
|静态|200.2|0.00%（舍入）|
|最小化|56.2|0.04%|

构建使用本地缓存与六个 SHA-256 校验的 LWJGL 包。runtimeAudit 另见 Kotlin 标准库及 annotations 13.0，未引入需要 Gson、Log4j 的模块。独立查询 [OSV](https://google.github.io/osv.dev/post-v1-querybatch/) 五个 Maven 坐标未返回已知条目，不覆盖全部原生风险。

运行检查 PASS（限 JFR）。文件事件可识别路径涉及 JDK、程序、系统字体及临时文件，未见旧账号目录。Java Socket 读写和进程启动均为零。原生层追踪 NOT RUN，无法证明所有访问均被捕获。长时显存稳定性及可选 SMTC NOT RUN。

## Git 交接

空仓库 main 初始化到上游 v1.8.0，Phase 00 保留原提交。分支 `feature/phase-01-desktop-renderer` 的源码与证据提交为 `2e7c652baccf00e4dcf1b01653497c8d8725cfbd`。报告单独提交，最终 SHA 见交接消息。未合并 main，未发布。

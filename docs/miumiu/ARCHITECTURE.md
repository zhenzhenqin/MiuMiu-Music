# 架构决策 00

现有调用和构建依赖如下，定位见 UPSTREAM_AUDIT。箭头表示左侧使用右侧。

```text
legacy → LegacyGfx / LegacyPlatform → Minecraft 1.8.9
modern26 → modern/src ← modern → ModernGfx / ModernPlatform → Minecraft
平台入口 → DangoClient → DangoMusic → ModuleManager / EventManager / ConfigManager
common/ui → common/core
MusicScreen → HomePage / PlayerBar / NowPlaying → Ui → RenderContext
GlassRenderContext → Gl / Imm / GlassBackdrop → OpenGL FBO + GLSL
CoverCache → Gfx.textures → 平台纹理
MusicPlayer → MusicSources → 各服务 API
            → AudioDecoder → PCM / Equalizer / Spectrum → AudioOutput
            → SystemMedia → PowerShell / WinRT + MusicSources.search
```

## 建议边界，等待批准

Windows 启动层持有 GLFW 和 GL 线程，向共享 UI 注入 Platform、Gfx、桌面 RenderContext。只转发桌面时钟、键鼠及尺寸事件。逻辑坐标、帧缓冲像素和裁剪原点在边界转换。先单窗，保留 modern 曲面、模糊和字体算法。关闭顺序为停任务、排空音频及上传队列、在当前 GL 上下文释放资源、销毁窗口。

共享播放层接本地数据与 Java Sound，默认无在线源。只读 WinRT 独立提供媒体快照，禁止隐式搜索。配置与缓存独立目录，启动不触碰上游账号。JNA / Win32 仅在窗口能力需要时评估。SQLite 留给有索引需求的本地曲库，现阶段无引入理由。

沿用 Kotlin / Java、Gradle Kotlin DSL。JDK 21 作为桌面候选，common 输出 Java 8，需补足上游 compileOnly 的 Gson 与 Log4j API 并审查运行时版本。LWJGL 3.3.3 与 GLFW、GL 3.2 core 已验证基本路径。JUnit 5 拟测状态和坐标。jlink / jpackage 待验证 java.desktop、原生库解包和字体打包。禁止把构建成功当成运行时依赖闭合。

## Phase 01 已落地

desktop 独立 Gradle 根，JDK 21、Kotlin 2.0.21、LWJGL 3.3.3 Windows x64。只编译三份 common 纯源码，复用原始 Inter 和 modern shader 资源。runtimeAudit 列运行包。run.ps1 校验六个 LWJGL 文件，默认从 D:/MiuMiu/sdk 取，缺失时从 Maven Central 下载。-Offline 同时禁止脚本下载和 Gradle 联网。需 Gradle 8.14.3 可执行文件或已有 wrapper 分发。

Main.kt 管理 GLFW 上下文与输入。1280×800 等比居中，按窗口到帧缓冲比例逆映射鼠标。Renderer.kt 管理绘制顺序，Gpu.kt 提供独占状态的四顶点条带和着色器封装，替代游戏 Gl / Imm 的批处理与状态恢复。Java2D 将固定文案和图标预绘到单张二倍图集，Atlas.kt 经原 font 着色器采样。未迁移通用字库或 ImageShader 包装器，背景为本地程序生成，无封面输入。

GLFW 主线程创建、绘制和释放对象。resize 重分配纹理存储，保留句柄。验证页不启动 DangoClient、声音、账号或媒体服务。MIUMIU_DATA 指向独立目录，原生库、截图在其下。Windows 字体与 JVM 临时文件仍遵循系统路径。

## Phase 02 本地音频

desktop → :audio。只引入 AudioDecoder、AudioOutput、Mp3Probe、FlacReader 和 DangoVorbis 的上游源文件，以及 JLayer 1.0.1、JOrbis 0.0.17。为 AudioDecoder 单独提供同名异常类型，避免引入 MusicSources。Spectrum 是频谱分析旁路，本阶段无可视化需求，未接入。

1. 窗口拖入、O 多选或命令行路径 → Track / PlaybackQueue。一次打开替换队列，手动前后切歌可环绕，自然播完末项进入 ENDED。R 切换单曲循环，S 停止并清队列，空格暂停，左右切歌，上下调音量。进度拖动仅在释放时提交。
2. PlaybackController 以代次替换请求，单音频线程拥有当前解码器和输出。暂停在条件变量上等待。GL 线程读取不可变 PlaybackState。位置取定位偏移加声卡 microsecondPosition，音频写入以 4096 字节分块，线路申请约 100 ms 缓冲。终止时关闭线路、释放解码器并等待工作线程退出。
3. LocalMediaSource 按文件头分流。WAV 流式转换为 16 位小端 PCM，MP3 统计帧时间，FLAC 取 STREAMINFO，Vorbis 取末页 granule。压缩文件单曲上限 64 MiB。MP3 定位顺序解码保留帧间依赖，其他压缩格式按帧跳过。错误显示脱敏提示，设备异常不自动重试。
4. Atlas 固定三行局部更新曲名、时间和模式。验证脚本只使用自制样本，编码工具仅在开发机生成夹具，不进入发行依赖。desktop/audio/fixtures.ps1 -Encoder <已有编码工具路径> 仅向空测试目录写入，不覆盖文件。随后用 pwsh -File desktop/run.ps1 -Offline -AudioCheck 运行硬件集成测试，pwsh -File desktop/audio/soak.ps1 运行长测。长测期间不要重装 installDist。

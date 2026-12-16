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

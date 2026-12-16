# v1.8.0 源码索引

基线 a28f6d45e3c965a30ae801639f862934f664c9f7。以下以文件名与行号定位，默认 Kotlin，按小节区分目录。可用 git ls-files '*文件名.kt' 和 git show v1.8.0:路径 复查。分类针对具体职责，未估算比例。

## common/core

- DangoMusic:25–54 先建单例及凭证路径，注册与加载模块，再加载配置并挂监听及退出钩子。ConfigManager:45–89 通过模块字段还原配置。EventManager.java:18–70 用 MethodHandle 按具体事件类同步调用，无线程切换。B 保留分发，桌面事件在主线程提交，配置换根目录。C 隔离 CredentialStore，详见 SECURITY。
- MusicPlayer:51–52,218,446–482,495–518,637–659,801–829 加载、广播和失败调度分工，generation 拒绝过期结果。下载完整压缩 ByteArray 后保存到 audio，再异步解码。重定位期间要考虑新旧整曲并存。AudioDecoder:12–39 读帧、跳转、取消和越界重开。AudioOutput:19–28 有写入、排空、清空契约，MusicPlayer:544–580 可走 Java Sound 或游戏输出，退出要关解码器和输出。B 解码与输出接口，C 拆在线加载、整曲缓存预算和调度器回收。D 排除游戏 OpenAL。
- A Spectrum:51–73 PCM 分带、Equalizer:18–45 滤波计算、LyricsProvider:230,277,315,343 歌词修复与解析。B 将 :374 网络获取分离。MusicSources:9–25 三家来源仍共享 NeteaseTrack、SongUrl 数据类型，C 离线数据入口不得触发在线源。Platform:34–40,81–86 混有键位、世界声学和开屏，B 桌面映射，D 去掉世界接口调用。

## common/ui

- DangoClient:23–46 绑定 Gfx 后装入音乐、歌词、歌曲卡片和灵动岛，配置恢复后应用语言。NeteaseMusicModule:191,329–332 有凭证、更新及系统媒体副作用，C 必须隔离后才可启动。MusicScreen:93–96,332–349,924 依赖平台按键、1280×800 逻辑缩放和 player 为空时的菜单背景，B 适配鼠标与背景。
- A Layout:3–30 几何，Spring:12–57 插值，Accent:39,77 配色算法，JellyPill:29–35 目标和绘制逻辑（保留 Ui 契约）。B Theme:93–110、HomePage:38–105、NowPlaying:32–82、PlayerBar:24–93 保留布局、动画与控件，注入桌面数据、时钟及字体。DynamicIslandModule:143,196–198,248–250 的游戏状态、玩家、FPS、延迟和聊天拖拽属 D，桌面宿主属 C。
- Gfx:21–36 提供画布和文字，RenderContext:7–16 描述绘制。CoverCache:50–94,124 后台队列、有限源图缓存与分帧上传，替换及淘汰时删纹理。B 保留队列策略，C 替换纹理所有者并在关窗前清空。

## 平台后端

legacy/LegacyGfx:24–31 固定管线及游戏字体纹理，legacy 的 GlassRenderContext:6,40–44 引用 LegacyTexture 并切换状态，shape.vert:1 为 GLSL 120。modern/ModernGfx:18–29 仍取 Minecraft，但 Imm:166–189 已用 VAO/VBO 批处理并恢复绑定。modern26/build.gradle.kts:50 取 ../modern/src。选 modern，可直接沿用以下 GLSL 150 路径，避免另迁固定管线。

- A modern/src/main/resources/assets/dangomusic/shaders 下 ui/shape.vert:12–16 将像素投影并翻转 Y，shape.frag:22–39 圆角距离与抗锯齿，glass.frag:6 起实现透镜等效果。B GlassShader:47–53 传矩阵、尺寸、边界与双背景采样，GlassBlurShader:4–17 配 quad.vert 与方向。
- GlassBackdrop:78–97,187 拷贝当前帧，关闭混合等状态，降采样后分别模糊 soft/frost，finally 恢复，含 FBO 删除。Gl:69,107 控制混合及裁剪。C GlassRenderContext:9,17,43–71 依赖游戏窗口和纹理，桌面需按 framebuffer 比例将左上坐标转成左下裁剪框，避免二次翻转。
- B UiFont:67,105 与 CjkFont:216 用 Java2D 光栅化。Offscreen:38,110 删除纹理，GlShader:38–39 删除着色器对象。局部删除不能证明所有 program、VAO、VBO、字体图集在退出时释放。需跟踪 resize、上下文销毁与重建。

## 版本依据

common/settings.gradle.kts:9–16 与 common/build.gradle.kts:27–47 选择 Kotlin 插件和 JVM 8 目标。各平台 gradle/wrapper/gradle-wrapper.properties、build.gradle.kts 和 versions/*/gradle.properties 给出以下矩阵。LWJGL 由游戏提供，按 [Mojang 清单](https://piston-meta.mojang.com/mc/game/version_manifest_v2.json) 对应 libraries 核对，原始 URL 见本机 logs/versions.txt，并非已解析的加载器运行图。

|工程|Gradle / Kotlin|Java|游戏 → LWJGL|
|---|---|---|---|
|legacy|7.0.2 / 2.0.21|8|1.8.9 → 2.9.4 与 2.9.2 nightly（平台规则）|
|modern|9.2.1 / 2.2.21|17 / 21|1.20.1 → 3.3.1，1.21.1/10/11 → 3.3.3|
|modern26|9.7.1 / 2.3.21|25|26.1.2、26.2 → 3.4.1，26.3 → 3.4.3|

26.2 首轮正则漏掉分类器，另查 natives 条目。独立 common 使用现成 Gradle 8.14.3，命中 2.0.21。

音频补充定位：MusicPlayer:239,304,322,439 清空 audio 引用，:728 送入 Spectrum，:758 对输出执行均衡。NeteaseApi:648 默认单次响应上限 64 MiB，不等于播放进程峰值。AudioDecoder.open 按探测结果分派 MP3、FLAC 与 Ogg Vorbis，明确拒绝 Ogg Opus。现有 PCM 探针未覆盖这些解码器。

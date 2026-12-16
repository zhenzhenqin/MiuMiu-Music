# MIU-0004 · miumiu Phase 03A

**自评 PASS，提交独立视觉与源码验收。** 分支 feature/phase-03a-immersive-ui，基线 d7d1919826244b8de008fc14606da508cc6a0218。源码及证据提交 dfd4a25a29eaff88c3a6593d0ac1459cdebeeab7。报告另行提交，最终 SHA 随交接消息提供。

## 成果与复用

默认进入沉浸页，保留系统标题栏，右上角关闭窗口。拖入多首歌曲、按 O 或点文件夹即可播放。胶囊接入实际队列、暂停、拖动定位、音量、静音和单曲循环。封面驱动低饱和动态背景，歌词按声卡进度高亮滚动。无歌词时居中，缺图时使用中性唱片。

原版 MusicScreen、NowPlaying 和 PlayerBar 依赖游戏及在线单例，未直接启动。保留 Spring 和 modern 玻璃 GLSL，沿用 NowPlaying 的 400 封面、暂停比例 0.88 和分栏弹簧，移植 Accent 饱和度加权分箱。DeskCanvas 只提供桌面所需绘制接口。控件集中到底部，胶囊采用伸缩和按压弹簧，未复制 JellyPill 的列表选中轨迹。详见 [DESIGN](DESIGN.md)。

构建阶段新增 jaudiotagger 3.0.1。后台读取本地标签、嵌入图、同名图片及 UTF-8 LRC。图片解码前检查尺寸，缓存三份，两张 GL 纹理交替上传。文字用 Inter 和系统中文字体测量换行、裁剪及省略，文字与图标共用 40 个纹理槽。未接入在线服务。

## 实测

Windows 11、Iris Xe、150% 缩放。[脱敏证据](evidence/03a/results.txt)中各验证进程退出码均为 0。

- PASS。三首自制器乐样本分别验证 MP3、FLAC、Ogg Vorbis 标签与嵌入封面。强调色从 #FF9485 切换为 #85F0FF。长标题、无歌词、缺图、损坏图片和同名 PNG 通过。
- PASS。暂停后进度稳定，定位至 12434 ms 命中第七行。最小化期间前进 760 ms，恢复后继续播放。20 次切歌 GL 对象稳定为 63，尾段 880 ms 关闭，释放后为零。
- PASS。玻璃、模糊开关差异分别为 224571、203300 像素，20 次缩放通过。音频测试 22/22。用可取消的输出帧检查代替末尾阻塞排空，停滞两秒报错，声卡操作移出控制锁，退出等待上限五秒。新增尾段暂停、切歌及关闭测试通过。

|普通窗口|私有工作集均值|CPU|
|---|---:|---:|
|播放|141.4 MB|0.88%|
|暂停|137.9 MB|0.07%|
|最小化|138.7 MB|0.10%|

各态约七秒、16 次采样，Java 进程 psutil USS，CPU 按全机逻辑核归一。此次低于 250 MB 预算，不能推断长期峰值。设备热切换、其他 DPI、原生网络追踪 NOT RUN。仅支持行时间。压缩文件仍限 64 MiB。

## 复跑与媒体

离线缓存就绪后运行 pwsh -File desktop/run.ps1 -Offline。硬件回归加 -AudioCheck。已安装的 miumiu.bat 支持 --verify。用 JDK 21 和安装目录 lib/* 作类路径运行 desktop/checks/ArtSamples.java，参数为 MIUMIU_DATA 下尚不存在的 songs 目录和本地 FFmpeg 路径。编码器仅供测试。随后分别运行 --review 与 --record。

[歌词](evidence/03a/lyrics.png) · [切歌配色](evidence/03a/ocean.png) · [居中](evidence/03a/center.png) · [缩窗](evidence/03a/small.png) · [缺图](evidence/03a/placeholder.png) · [交互录屏](evidence/03a/interaction.mp4)

录屏由脚本调用真实控制器，实时采集 180 帧，按 24 fps 编码为 7.5 秒无声视频。首次录制因暂停后静态窗口停绘超时，验证模式已修复，正常静态页仍按需刷新。

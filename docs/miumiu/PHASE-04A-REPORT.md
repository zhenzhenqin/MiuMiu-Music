# MIU-0008 · Phase 04A 轻量桌面集成

分支 `feature/phase-04a-desktop-integration`，03D 基线 `21bedb1e407b66bd6f415c8baf178d1a84d2f345`，源码和截图 `c719127408cba2d29ae7959f25b8caaf7a886376`。报告另行提交。未改在线音源或解码器。

## 使用与实现

运行 `pwsh -File desktop/run.ps1 -Offline`。点击首页右上角 Mini 或按 M。独立 520×166 逻辑尺寸窗口支持拖动标题栏、P 置顶、空格播放暂停、左右键切歌及拖动定位。M、Esc、主窗口按钮和关闭 Mini 均返回主窗口。原子保存位置与偏好，重开时按屏幕工作区约束。两个窗口共用 PlaybackController、封面数据和 Spring，分别管理 GL 上下文及纹理池，复用玻璃着色器、字体和 Renderer。

主窗口默认最小化到任务栏、关闭即退出。设置可分别切换到托盘。双击托盘恢复，右键菜单可切换窗口、播放暂停、切歌或退出。后台停止绘制并收缩玻璃缓冲。退出先销毁 Mini，再释放主 GL、媒体会话、托盘、工作线程和声卡，最后销毁主窗口。

[Mini 实机截图](evidence/04a/mini.png) · [设置实机截图](evidence/04a/settings.png) · [脱敏检查记录](evidence/04a/checks.txt)

## Windows 集成

用 [GetForWindow](https://learn.microsoft.com/en-us/windows/win32/api/systemmediatransportcontrolsinterop/nf-systemmediatransportcontrolsinterop-isystemmediatransportcontrolsinterop-getforwindow) 为主 HWND 发布一个 SMTC 会话。JNI 桥约 140 KB，使用 VS 2022 C++ 和 Windows SDK。构建缺少工具链时跳过，Mini 和托盘可单独工作。系统显示来源 java.exe，发布曲名、歌手、专辑、播放状态，未发布时间线和缩略图。系统可展示本地歌曲信息。快速重复按键可能合并。

Mini 和托盘通过后加入默认关闭的切歌浮窗。仅托盘换曲时显示约 2.4 秒，Win32 非激活、鼠标穿透，使用工作区并检查前台全屏矩形。两次显示前后焦点一致。全屏应用切换、自动隐藏任务栏及多屏边界 NOT RUN，轮询存在短暂时差。

## 验收

构建 `pwsh -File desktop/run.ps1 -Offline -BuildOnly` 和以下安装目录 miumiu.bat 参数均退出 0。使用隔离 MIUMIU_DATA，桌面测试在 songs 子目录放置 03A 自制 amber.mp3 和 tide.flac。测试会写入窗口偏好，请勿使用个人目录。

- PASS `--desktop-check` 播放代次保持 1，进度 6610 → 12750 ms。30 次独立创建和关闭后主 GL 保持 63，含附加控件测试共 32 组释放均 live=0、errors=0。验证置顶、暂停、半程定位、切歌和返回，实际托盘菜单事件验证最小化、暂停恢复、前后切歌、恢复、关闭到托盘和真正退出。另用两次进程启动核对位置及置顶恢复。
- PASS 仅对匹配自制样本的唯一 java.exe 会话发出 Windows 暂停、播放、下首和上首请求，回读状态及曲目切换正确。物理键盘媒体键 NOT RUN。
- PASS `--verify` 玻璃和模糊差异像素 224571、203300，20 次缩放通过。`--library-check`、`--library-restore` 验证导入、导航、播放、重启和偏好恢复。
- 单屏 150% PASS。按三档尺寸改变窗口通过，真实系统 100%、125% 和多屏 NOT RUN。

## 短测与限制

Intel Iris Xe，按阶段每约 250 ms 采样 20 次，私有工作集用 psutil USS，CPU 按逻辑核数归一化。

|模式|平均 MB|平均 CPU|预算 MB|
|---|---:|---:|---:|
|主窗口设置页|129.19|0.61%|250|
|Mini|161.42|0.51%|250|
|托盘|132.18|0.12%|150|

首轮异常退出发生 GL 1281，修正上下文清理顺序并补齐退出断言。早期托盘曾达 213 MB，复用字体、收缩缓冲、调整 JVM 初始堆、空闲比例与编译层级后最终短测达标。切入托盘请求一次垃圾回收，长时间播放、极大音乐库与峰值尚未验收。

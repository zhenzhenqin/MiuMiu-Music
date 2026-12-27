# MIU-0009 · Phase 04B 稳定性与性能

分支 `feature/phase-04b-stability`，04A 本地和远端基线 `f89330674e5674382fb540bbcd1fe73809dbcf32`。实现与基准脚本提交 `41a708616295306cf21b295350b3241ab89e623d`。焦点复核工具及报告另行提交。未开发新页面、研究在线音源或更改系统设置。

## 收尾改动

主窗口、Mini、GL 对象、托盘、媒体桥、导入和封面执行器独立释放。清理异常保留首个原因及后续异常。音频输出停止、清空和关闭分层保护。实际测试捕获 Mini 过早记录主 GL 上下文的问题，现于 GPU 初始化绑定，验证时检查上下文及线程。

SMTC 替换单槽为 64 项互斥 FIFO，满时拒绝新事件，保留已接纳顺序。停用清空，重建会话隔离迟到回调。两秒以上事件失效。播放、暂停和停止校验播放代次，连续切歌允许跨代。暂停和恢复直接设置目标状态，避免依据滞后快照反向切换。

Mini 比主窗口多保留一个 GL 上下文和独立纹理池。切换前在主上下文将采集和五级缓冲缩到 1×1，1280×800 时理论减少约 5.76 MB RGBA8 存储，恢复时按需重建。实际进程内存还包含驱动与堆。移除转入托盘的显式 GC，采用 Serial GC 和 12 MiB 新生代。字体 R8 每上下文最多 40 项、有效像素 4 MiB，淘汰回收纹理存储；CPU 封面 LRU 最多 3 张 768² RGBA 共 6.75 MiB，14 张 192² 缩略图约 1.97 MiB。另有当前与过渡纹理、mipmap、临时解码数据。压缩音频输入上限 64 MiB，WAV 流式，PCM 写块 4096 字节。各上限不代表总进程占用。

## 实测与复现

下列命令均退出 0，素材为自制音频。调试入口使用隔离 MIUMIU_DATA。

- PASS `pwsh -File desktop/run.ps1 -Offline -BuildOnly`。Gradle 8.14.3 执行 `gradle -p desktop --offline stabilityCheck catalogCheck :audio:audioCheck -Pfixtures=D:/MiuMiu/app-data/audio-test`。音频 22/22，含四格式、损坏和缺失文件、尾段及播放退出。另测清理异常、导入中退出、41 次点歌、40 次切换、50 组快速暂停恢复、缺桥、空 HWND 初始化失败及 Mini 创建失败。1501 条样本限额并恢复 1500 条，中文字符回调和混合检索通过。
- PASS 在 VS x64 开发环境编译运行 `cl /EHsc /std:c++17 desktop/native/buttons_test.cpp && buttons_test.exe`，覆盖队满、保序、过期、换代与退出后回调。仅针对匹配自制歌曲的 miumiu 会话，Windows 暂停、恢复、前后切歌请求均回读正确。
- PASS 安装目录 miumiu.bat 依次使用 `--verify`、`--library-check`、`--library-restore`、`--desktop-check`。玻璃与模糊差异 224571 / 203300 像素，20 次缩放，30 次 Mini 循环，主 GL 保持 63，退出归零。正常和播放中退出、托盘恢复、150% 单屏位置及置顶重启恢复通过。JFR 本地播放记录 0 次 Java Socket 读写，不覆盖原生网络或整机断网。
- BLOCKED 两轮桌面测试未取得浮窗成功信号。第三次运行 `java -cp "desktop/build/install/miumiu/lib/*" desktop/native/FocusCheck.java <自制音频>`，参考窗口保持焦点，托盘通过；浮窗仍返回 false，不能确认已显示并保持焦点。按三次上限停止。工具退出码仅代表焦点检查，需同时检查浮窗信号。
- NOT RUN 实体音频设备故障及热切换、真实输入法候选、100% / 125% 系统 DPI、多屏和独占全屏。

## 性能及发行判断

[性能明细](PERFORMANCE.md)列出三轮、异常复测及 30 分钟长测。四态内存和后台 CPU 在本机达标。正式发行仍需解决浮窗可见性验证，补齐标准环境、设备、输入法及前台长时资源趋势检查。未合并 main 或发布 Release。

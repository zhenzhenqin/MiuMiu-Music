# miumiu 工程约定

先读 docs/miumiu/PHASE-01-REPORT.md 和 ROADMAP.md，按需查审计索引。以负责人最新阶段指令为界，完成即停。Phase 01 仅离线桌面渲染。desktop-spike 不进入发行包。

- 开始前核对分支、状态和上游基线。保留 GPL-3.0、作者与第三方声明。复用优先，保留 Liquid Glass、布局、动效。产品变更、整体重构、全局设置、大依赖和发布须另批。
- 默认断开非官方账号、自动联网和历史凭证迁移。禁收集凭证、绕过权限或模拟设备。只用自制或获授权样本。禁止提交个人配置、会话、日志原件和缓存。
- D:/MiuMiu 下按 workspace、sdk、gradle-cache、app-data、releases 分区，空间不足先记录阻塞。定向检索，更新现有文档，避免重复扫描。每个问题三次有效尝试后停下留证。
- 先针对性测试，阶段末跑范围内全回归，不删测试。报告用 PASS / FAIL / BLOCKED / NOT RUN，列命令、退出码、证据、未决事项。检查暂存差异和秘密，提交本地分支并交接 SHA。禁止强推或未授权上传。MIU-0002 仅授权指定 origin 和对应分支，不合并 main。
- desktop 为独立工程，禁止直接依赖完整游戏或账号模块。优先用 pwsh -File desktop/run.ps1 -Offline -BuildOnly，然后执行 desktop/build/install/miumiu/bin/miumiu.bat --verify。JFR 原始追踪、路径及运行缓存仅留本机。回归对照与限制见最新阶段报告。

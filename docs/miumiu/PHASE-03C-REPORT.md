# MIU-0006 · Phase 03C 音源可行性

分支 `feature/phase-03c-source-feasibility`。03B 本地 HEAD 与远端一致，为 `ae403c6d1d77d4ef7bb326790073550b995c37b9`。修复及测试提交 `5b95e7a2f1ae759fb410266f5b7cff0be8aad94e`，报告另行提交。

## 只读实测

用户已打开 PC 系统媒体控制，同时在 Chrome 官方网页单曲循环另一首歌并最小化浏览器。运行一次 `powershell.exe -NoProfile -File desktop-spike/smtc.ps1`，间隔约两秒采样三次，退出码 0。每次只有 Chrome 一个会话。为保护隐私省略曲名及原始记录。

|项目|结果|证据与边界|
|---|---|---|
|PC 客户端|BLOCKED|未检出独立会话或对应曲目。两端同时播放，无法推断其他环境|
|网页后台保持|PASS|约 4.2 秒内三次 Playing，曲名与用户提供的一致，歌手和专辑有值，Thumbnail 非空，未下载封面|
|网页时间线|部分可用|范围 0–263.340 秒，三次位置均为 46.347 毫秒，更新时间相同且首样本已滞后约 96 秒。未验证实时位置或跨循环刷新|
|控制|NOT RUN|当前状态报告暂停、切换播放状态、上下首、定位可用，单独播放不可用。未发命令|

[微软 GSMTC 文档](https://learn.microsoft.com/en-us/uwp/api/windows.media.control.globalsystemmediatransportcontrolssession)说明该接口观察其他应用的播放会话并可请求控制。它不提供音频流。Chrome 标识不能单独证明站点身份。未来若做伴随显示，应由用户确认会话，时间线过期时隐藏精确进度与同步歌词。

约 5 秒短测，PC 三进程工作集合计 267.8 MB、整机归一化 CPU 0.82%，Chrome 22 进程 999.5 MB、0.29%。工作集可重复计算共享页，浏览器含其他标签，不能视为该网页增量。长期保持外部播放器有额外开销，浏览器更新后需回归会话识别与时间线。

## 官方授权路径

- [个人使用引导](https://developer.music.163.com/api/openplatform/developer/apidoc/get?docId=9504d35aa41a47c6ac9830b2dbf48f94)要求成年实名入驻，应用有每日额度。[FAQ](https://developer.music.163.com/api/openplatform/developer/apidoc/get?docId=3b75ab8e475d41ca93d91ebd4dfd383f)明确个人仅可使用 ncm-cli，须登录，会员仍受版权限制。CLI 支持 Windows，与官方客户端播控通信目前仅支持 macOS。个人入驻不能推定获得自建播放器直连接口或再分发权。
- [厂商入驻](https://developer.music.163.com/api/openplatform/developer/apidoc/get?docId=4313d6b51e6f42e0824a3c56a628a785)要求企业提交产品、终端及合作诉求，音乐服务收费并需审核。[歌曲播放地址接口](https://developer.music.163.com/api/openplatform/developer/apidoc/get?docId=3d2c9f695ff24f4ea37611614b7f7856)确实存在，高音质另有开通限制。miumiu 未获授权，独立在线播放 BLOCKED，未调用业务接口。

建议保留本地引擎。独立播放须先书面确认 Windows 开源分发、曲库、收费、用户授权、密钥保管及数据回传要求，再评估维护成本。不得把共享私钥打包进桌面端。本次仅查公开文档和系统会话，未接触凭证、私人数据库或进程内存。

## 本地播放修复

Catalog 将路径检查移至独立单线程，最多一个执行中和一个待处理请求。点歌、切歌、暂停、定位及停止更新操作序号，旧导入可入库但不能覆盖更新的播放选择。仍需校验所选队列路径，大队列或慢盘可能有延迟。

`gradle -p desktop --offline catalogCheck build installDist` PASS，退出码 0。使用原有自制音频，阻塞扫描和首次选曲校验，连续请求 41 次，扫描未结束时仅最后选择进入播放，代次 1，提交 24576 字节 PCM，声卡推进 10748 微秒。释放扫描后旧导入未抢播，新导入自动播放和关闭释放均通过。未重跑无关渲染测试。

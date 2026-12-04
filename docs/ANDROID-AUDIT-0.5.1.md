# Global Music Android 0.4.0 → 0.5.1-alpha 审查

## 版本基线

用户提供的 0.4.0-alpha APK SHA256 为 `59e3a066341e07aab93c5b047fcf92c6cfd136b62a15f20bb9eef4612e4c1dce`，与 [Actions 第 39 次构建](https://github.com/cm11234567890cm-eng/Lishi-Music-Android/actions/runs/47315914700) 完全一致，对应提交 `5823d516530a691a4bf40dfb6765f19ee1da244b`。基于后续 0.5 开发分支 `e37bc65` 衔接，未把 0.5 已有修改算作本次从零实现。最新源码和可复现检查在 dev/global-music-audit。

## 源码核实与改动

| 项目 | 0.4.0 源码核实 | 本次改动与验收边界 |
| --- | --- | --- |
| 授权曲库 | Audius、Openverse、Commons、Archive netlabels 内播。Track 的许可证筛选用于开放录音判断；官方 Audius 流、Radio Paradise 和本地文件不依赖这一白名单。 | 直接接入 ccMixter，扩大 Archive 的许可筛查集合至 4 个。授权、作者和作品页保留。Jamendo 需要正式 client_id。 |
| 主流歌曲 | MusicBrainz 是资料，Apple 的榜单和歌单为外部跳转。对主流歌手查询，开放曲库很难覆盖原版。 | iTunes Store 文字目录与 Apple Music、Spotify、YouTube Music 官方入口。明确标示外部打开。苹果试听有促销、品牌标识、跳转和署名限制，Deezer 未确认本项目资格，两者的试听这版均未启用。 |
| 检索 | Audius 每批 20，源码已有多批探测，不能按总共只有 20 算。Openverse 和 Commons 首批为 15。 | 音源并行，Audius、Openverse、Commons 每页 40，Archive 和 ccMixter 分页，最多 5 页。按类别、规范化歌名和艺人合并。官方资料和完整播放类别分开，播放列表只收内播条目。 |
| 播放失败 | 旧逻辑只尝试队列中排在后面、字面歌名和艺人都相同的条目。失败提示笼统。 | 在当前播放时已收集的候选中按规范化歌名和歌手找其它可播放来源，避免重复尝试同一地址。区分 401/403、451、404/410、429、HTTP 限制、网络和权限错误。无候选时显示原因。没有可靠证据确认 3 秒起播。 |
| 电台 | 写死两台镜像，第一台失败会尝试第二台，两个都失败才报错。Radio Browser 是外部目录，Radio Paradise 预设提供内播。 | 按官方 DNS 发现及轮换镜像，查询失败使用对应筛选的本地上次结果。Radio Browser 保持外部目录权限，HTTP 流明确提示不可内播。 |
| 别名与歌单 | 代码内置数组和南非歌单 URL。 | 扩充中英文、南非艺人及古典别名。版本化 JSON 带随包默认、远端 URL、校验和本地缓存。个人链接留在设备。 |
| 自定义源 | 已有本地文件功能和社区提交，但没有个人远程列表导入。 | 设置→音源管理中心支持 HTTPS 直链、M3U/PLS、播客 RSS，读取限额和条目上限。明文地址和 XML 文档声明会拒绝。个人项目导入后可在本机音乐库管理。 |
| 播放和导航 | 已有迷你播放器和底部按钮，完整播放器是 AlertDialog。播放服务原先没有恢复日志。 | 全屏播放器、矢量媒体控件和可访问描述、首页/搜索/音乐库/更多导航、可回退页面。搜索整合歌曲/歌手/专辑/电台，保留发现页。服务按周期保存队列、位置和模式，冷启动恢复到暂停等待点播。 |
| 空状态与外观 | 固定深色及大量内嵌双语文案。 | 深/浅/跟随系统，按钮最小高度 48dp，字体采用 sp，迁移 269 组静态双语文案。仍有少量数据表标签和单语文案未完全资源化。曲目和热门缓存当前为会话级，电台持久缓存。真实屏幕对比度、TalkBack 尚未人工验收。 |
| 发布 | 原源码清单没有显式 debuggable=true。从用户提供 APK 的二进制清单实际读到 debuggable=true；assembleDebug 由构建类型加入该属性。usesCleartextTraffic=false 已在原清单。 | Release 显式关闭调试，Actions 用 aapt 检查。审查产物只输出构建证据，不发布调试或未正式签名安装包。保持全局禁止明文 HTTP。 |

## 构建、界面与发布证据

- [最新 Release 构建](https://github.com/cm11234567890cm-eng/Lishi-Music-Android/actions/runs/47325433830)通过，核对产物 ZIP 校验值和 aapt 清单。包名 org.lishi.music、versionCode 7、0.5.1-alpha、最低 API 26。无 application-debuggable。旧 APK 对应的 Debug Lint 为 0 错误、34 个警告，本次 Release Lint 为 0 错误、42 个警告，其中 35 个是字符串拼接的 SetTextI18n。两者构建类型不同。Release APK 仍未签名、未公开发包。未签名构建的 SHA256 为 `f30b7a4d4271b20153a33aa6a3e592666d8f8cbf48a9d9254c6857482c61fa77`。
- JVM 策略在两版均为 8/8。匹配检查从 13/13 到 17/17。深色次要文字在背景、普通面板、强调面板上的理论对比度分别为 9.38:1、7.97:1、6.10:1。浅色为 6.74:1、5.93:1、5.36:1。计算基于源色，不代表已测完禁用状态、混合颜色和读屏流程。 个人音源另做了 JVM 解析测试，HTTPS 直链、M3U、PLS、RSS、明文过滤和拒绝文档声明共 8/8。首次 KXml 测试暴露了对已关闭的特性再次设置的问题，修复后复测通过。
- [Linux 模拟器尝试](https://github.com/cm11234567890cm-eng/Lishi-Music-Android/actions/runs/47322635800)在 KVM 权限检查失败，未开始执行设备脚本。未将构建通过算作模拟器安装成功。
- [Intel macOS 模拟器运行](https://github.com/cm11234567890cm-eng/Lishi-Music-Android/actions/runs/47323029017)已经启动 API 35，但 adb install 超过旧脚本的 30 秒上限，界面及音频测试未运行。复试增加核心、内存和安装时限。
- [Intel 再试](https://github.com/cm11234567890cm-eng/Lishi-Music-Android/actions/runs/47325181479)已装入测试 APK，进入前台启动检查后 am start -W 返回 Status: timeout。没有通过界面、播放或恢复检查。其运行器 AndroidRuntime 日志无输出，暂无证据将超时归因为应用崩溃。
- [最终源码的模拟器复测](https://github.com/cm11234567890cm-eng/Lishi-Music-Android/actions/runs/47325433810)启动 API 35 并装入测试 APK，前台启动命令返回 224。构建产物内的 AndroidRuntime 日志记录到模拟器系统进程和 SystemUI 的 DeadSystemException，未取得应用界面或播放通过证据。
- 蓝牙耳机键、来电打断、实际手机锁屏和通知栏、音频从点击到出声仍需 S23 Ultra。设备强制停止不可能保持正在出声，交付的恢复策略是记住队列和位置，重新打开后暂停等待用户。

## 20 词改前／改后实测

2026-12-04 单一云端网络。执行两版真实目录适配器，请求首屏数据，依据规范化歌名与艺人去重。下表每格是「唯一结果数 / 解码成功数」，外部结果计入总数但不计入解码数。每词最多尝试首 6 个不同候选，每个最多尝试两条音源；找到 3 条可解码样本即停止。曲目仍可能因地区、授权变化、HTTP 限流或网络产生不同结果。实际用户点按、Android 音频渲染和实际可听声音没有被这项测试覆盖。

- 10 条以上结果，改前 **10/20**，改后 **20/20**。
- 同时满足「至少 10 条结果、至少 3 条实际解码样本」，改前 **4/20**，改后 **2/20**。改后只有 Johann Sebastian Bach 和 piano 达到两项。5 个华语歌手都有外部结果，完整播放或试听解码仍为 0。
- 旧版的部分英文成功样本是其他人上传的混音或翻唱，例如 Jay Phoenix 的 Ed Sheeran Remix。改版的知名歌手查询要求演唱/上传署名精确，避免把混音和翻唱当成本人曲目。这次复测也遇到网络失败，对解码数有单独影响。
- 改后成功解码的 15 条样本，HTTP 首字节中位数为 9.002 秒，0 条在 3 秒内。网络首字节和点击到出声是两项不同测量，3 秒验收未通过。
- 匿名 Openverse 返回 HTTP 429 或 401，部分 Audius 搜索与响应体受限。ccMixter 官方目录查到授权条目，另抽 `Rainshadow`（Javolenus，CC BY-NC 4.0）直流返回 HTTP 403，未算作成功。云端本地 DNS 电台检查失败；独立公共 DNS 查询返回 1 条地址记录，官方 de1 目录抽测南非 5 条，其中 4 条 HTTPS、1 条 HTTP。轮换与缓存逻辑未实测通过。 [Rainshadow 原始作品与许可](https://ccmixter.org/files/Javolenus/71532)

| 检索词 | 前 结果/解码 | 后 结果/解码 | 后 达标 |
| --- | ---: | ---: | --- |
| Beyond | 0/0 | 20/0 | 否 |
| 刘德华 | 0/0 | 42/0 | 否 |
| 周杰伦 | 0/0 | 45/0 | 否 |
| 张学友 | 0/0 | 38/0 | 否 |
| 邓丽君 | 0/0 | 30/0 | 否 |
| Brenda Fassie | 1/0 | 38/0 | 否 |
| Busi Mhlongo | 0/0 | 30/0 | 否 |
| Hugh Masekela | 1/0 | 33/0 | 否 |
| Ladysmith Black Mambazo | 1/0 | 19/0 | 否 |
| Miriam Makeba | 3/1 | 42/1 | 否 |
| Beethoven | 74/2 | 98/2 | 否 |
| Chopin | 29/2 | 93/2 | 否 |
| Johann Sebastian Bach | 26/3 | 37/3 | 是 |
| Mozart | 46/2 | 93/2 | 否 |
| piano | 83/3 | 146/3 | 是 |
| Adele | 64/2 | 42/0 | 否 |
| Ed Sheeran | 45/3 | 36/1 | 否 |
| Michael Jackson | 77/3 | 45/1 | 否 |
| Taylor Swift | 57/2 | 40/0 | 否 |
| The Beatles | 32/1 | 35/0 | 否 |

[逐条实测数据](android-audit-provider-matrix.json) · [复跑方法](../tests/provider-matrix/README.md) · [音源许可与条款](SOURCE-CONTRIBUTIONS.md)

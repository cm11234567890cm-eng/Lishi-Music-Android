# Global Music Android 0.5.2-alpha 审查和验证

## 范围与结论

- 20 个关键词保留旧组别。5 个华语、5 个英语和 5 个南非歌手均按商业歌手验收。古典或器乐组 5 个关键词执行 10 条结果及 3 条可解码门槛。原样本没有经核实的南非独立开放录音关键词，南非开放音乐覆盖率仍待单独测量。
- 移除试听要求。商业歌手的官方入口标明「仅外部打开」；0.5.2 的 15 个商业关键词里，播放器候选均为 0。对每个关键词发了实际 HTTPS 请求，Apple Music、Spotify 和 YouTube Music 各 15 个均 HTTP 200。HTTP 结果只证明该环境能接通页面。手机 App 跳转、账户播放和南非地区限制待实机复验。
- 对照代码为 0.4.0 `5823d516530a691a4bf40dfb6765f19ee1da244b` 与 0.5.2 `f76e4b57e3d74a3086281d84936030039eb85505`。0.4.0 用现行接口重跑。0.5.1 列为当时已有的历史测量，网络和时间与本次不同。0.4.0、0.5.1 当时没有过滤计数。
- 每个来源查首批结果，结果按标题及作者去重。原始行可能是记录、专辑或 Archive 条目，不能当成曲目数。严格匹配剔除数只统计进入匹配流程的候选。Archive 的入选音频文件数和详情请求失败数单列在 JSON。FFmpeg 验证短片段含可解码音频；下载超时和无法解码分别记录。网页响应和网络首字节耗时不能作为手机 3 秒起播证据。

## 商业歌手（外部入口）

0.4.0／0.5.1 列依序为总结果、音频候选和抽样解码数。0.5.2 的来源原始行、严格匹配排除量及商业权利排除量为原始计数。HTTP 依序为 Apple Music、Spotify、YouTube Music。0.5.2 本组不测音频解码。

| 关键词 | 0.4.0 总/音频/解码 | 0.5.1 历史 总/音频/解码 | 0.5.2 外部/音频 | 原始/严格拒绝/权利拒绝 | 外链 HTTP | 无结果来源及错误 |
| --- | ---: | ---: | ---: | ---: | ---: | --- |
| Beyond | 0/0/0 | 20/0/0 | 20/0 | 228/183/0 | 200/200/200 | Openverse HTTP 429 |
| 刘德华 | 0/0/0 | 42/0/0 | 41/0 | 110/65/0 | 200/200/200 | 零行 Commons、Archive；Openverse HTTP 429 |
| 周杰伦 | 0/0/0 | 45/0/0 | 45/0 | 101/54/0 | 200/200/200 | 零行 Archive；Openverse HTTP 429 |
| 张学友 | 0/0/0 | 38/0/0 | 38/0 | 53/11/0 | 200/200/200 | 零行 Audius、Commons、Archive、ccMixter；Openverse HTTP 429 |
| 邓丽君 | 0/0/0 | 30/0/0 | 30/0 | 62/10/0 | 200/200/200 | 零行 Archive；Openverse HTTP 429 |
| Brenda Fassie | 1/1/0 | 38/0/0 | 38/0 | 56/9/0 | 200/200/200 | 零行 Audius 专辑、Commons、Archive、ccMixter；Openverse HTTP 429 |
| Busi Mhlongo | 0/0/0 | 30/0/0 | 30/0 | 69/35/0 | 200/200/200 | 零行 Audius、Audius 专辑、Archive；Openverse HTTP 429 |
| Hugh Masekela | 1/1/0 | 33/0/0 | 33/0 | 52/9/0 | 200/200/200 | 零行 Audius 专辑、Commons；Openverse HTTP 429；ccMixter HTTP 503 |
| Ladysmith Black Mambazo | 2/2/1 | 19/0/0 | 19/0 | 71/51/0 | 200/200/200 | 零行 Audius 专辑、Commons、Archive；Openverse HTTP 429 |
| Miriam Makeba | 3/3/1 | 42/2/1 | 41/0 | 60/15/2 | 200/200/200 | 零行 Audius 专辑、ccMixter；Openverse HTTP 429 |
| Adele | 62/62/1 | 42/0/0 | 43/0 | 149/89/1 | 200/200/200 | 零行 ccMixter；Openverse HTTP 429 |
| Ed Sheeran | 57/57/0 | 36/1/1 | 35/0 | 108/67/4 | 200/200/200 | Audius 专辑 Response exceeds byte limit；Openverse HTTP 429；ccMixter HTTP 503 |
| Michael Jackson | 89/89/1 | 45/13/1 | 35/0 | 177/98/30 | 200/200/200 | Openverse HTTP 429 |
| Taylor Swift | 63/63/1 | 40/0/0 | 42/0 | 108/63/14 | 200/200/200 | 零行 Audius 专辑；Openverse HTTP 429 |
| The Beatles | 34/34/0 | 35/0/0 | 34/0 | 160/98/1 | 200/200/200 | Audius 专辑 Response exceeds byte limit；Openverse HTTP 429 |

## 开放来源关键词（古典、器乐）

首 6 个不同曲目最多测两个链接，达到 3 个可解码即停止。首批排序优先命中 Audius，本轮多个探测卡在其跳转或下载超时。

| 关键词 | 0.4.0 总/音频/解码 | 0.5.1 历史 总/音频/解码 | 0.5.2 总/音频/解码 | 原始/严格拒绝/权利拒绝 | 音频探测失败次数 | 0.5.2 达标 | 无结果来源及错误 |
| --- | ---: | ---: | ---: | ---: | ---: | --- | --- |
| Beethoven | 38/38/1 | 98/71/2 | 123/96/0 | 173/40/0 | 6 | 否 | Openverse HTTP 429 |
| Chopin | 46/46/1 | 93/54/2 | 102/63/1 | 164/57/0 | 5 | 否 | Openverse HTTP 429 |
| Johann Sebastian Bach | 41/41/3 | 37/37/3 | 59/59/3 | 172/127/0 | 1 | 是 | 零行 Audius 专辑；Openverse HTTP 429 |
| Mozart | 71/71/1 | 93/49/2 | 118/74/1 | 151/32/0 | 5 | 否 | Audius 专辑 Response exceeds byte limit；Openverse HTTP 429 |
| piano | 116/116/1 | 146/106/3 | 159/118/1 | 203/14/0 | 5 | 否 | Openverse HTTP 429 |

另按来源轮换抽样，优先交错 Wikimedia Commons、Archive 等不同来源。两版用同样的抽样规则，每个来源最多抽 4 个不同候选，达到 3 个可解码即停止。两版均为 5/5 达标。0.5.2 返回更多候选，但这轮抽样发生了更多音频探测失败。

| 关键词 | 0.4.0 解码/失败 | 0.5.2 解码/失败 | 0.5.2 达标 |
| --- | ---: | ---: | --- |
| Beethoven | 3/0 | 3/2 | 是 |
| Chopin | 3/0 | 3/2 | 是 |
| Johann Sebastian Bach | 3/0 | 3/4 | 是 |
| Mozart | 3/0 | 3/2 | 是 |
| piano | 3/2 | 3/2 | 是 |

- [0.4.0 / 0.5.2 本轮测试明细](android-audit-provider-matrix-0.5.2.json)
- [0.4.0 / 0.5.1 原始对照](android-audit-provider-matrix.json)
- [按来源轮换的额外抽样结果](android-audit-provider-matrix-0.5.2-spread.json)

## 失败记录与处理

- 0.5.1 的 Linux 模拟器没有 KVM。三次 macOS 模拟器分别在启动/安装等待、启动 Activity 等待和系统进程 `DeadSystemException` 失败。[原记录](ANDROID-AUDIT-0.5.1.md)
- 本轮扩大 Archive 时，通用 `audio_music` 的试查命中了若干权利来源不明的热门商业录音，随后撤出该通用集合。正式改查 Musopen、George Blood、Hessel Digital Library，并保留只接收明确 CC／公版许可与公开音频的条件。商业歌手查询走外部入口。
- Openverse 原先配置 40 条，实际收到 20 次 HTTP 401，接口说明匿名页上限是 20。修正后本环境仍收到 20 次 HTTP 429。15 和 20 条的单独验证请求也观察到同类防护响应。按来源记录失败，未计为匹配剔除。
- Audius 专辑接口部分查询超过响应大小上限。首次云端网络的 Gradle 插件解析失败，补齐 JDK 和 Gradle 守护进程代理/证书配置后，Release 构建和 Lint 成功。常规构建源码有 0 项 Lint 错误、43 条警告。
- 0.5.2 Linux 模拟器首次以 `-accel off` 启动时，当前工具版本拒绝默认软件模拟。重试显式启用 TCG，ADB 连接后 5 分钟内 `sys.boot_completed` 仍未到 1。
- [0.5.2 首次 macOS 上的 Android API 32 模拟器](https://github.com/cm11234567890cm-eng/Lishi-Music-Android/actions/runs/47465349844)安装后 `am start -W` 返回 `Status: timeout`，`LaunchState: UNKNOWN`，耗时 14,995 毫秒。[第二次 macOS 运行](https://github.com/cm11234567890cm-eng/Lishi-Music-Android/actions/runs/47465691020)同样在 12,442 毫秒返回启动超时。两次日志归档均无截图。[原始失败输出](build-attempts/android-0.5.2-emulator.txt)。[第三次 macOS 运行](https://github.com/cm11234567890cm-eng/Lishi-Music-Android/actions/runs/47466788247)和 Linux 重新启动后均记录到应用 Activity 已处于 `RESUMED`，同时模拟器的系统界面弹出「System UI isn't responding」。Linux 日志另显示启动器异常及电话服务 ANR。上述运行未取得播放器截图。Linux 后续重试确认了同一系统弹窗，点「Wait」后 ADB 界面转储仍失败。最后一次 [macOS 运行](https://github.com/cm11234567890cm-eng/Lishi-Music-Android/actions/runs/47467822148) 验证了测试 APK 安装及应用首页出现在前台。尝试打开浅色播放器时，系统弹窗再次出现，UiAutomation 连接超时。归档保留了界面 XML 和运行日志，未取得浅色或深色的播放器截图。
- 使用一次性测试密钥验证了签名脚本。完整签名、证书与包名核验成功，5 项缺失配置和证书不匹配均被阻止。测试包和密钥已清除。
- 缺少正式 Secrets 的签名任务在前置检查失败。该运行产物列表为空。用未登录请求验证一个已有的 Actions 检查产物，网页下载链最终 HTTP 404、API 下载端点 HTTP 401。校验时 0.5.2 公开发行地址为 HTTP 404。

## 应用安全、构建和验收

真实手机验收仍为零。正式签名尚待 GitHub 所有者完成设备授权，本轮没有正式 APK 或其散列值。

- 目录文件固定从发行分支获取。未登录实取的远程文件 SHA-256 与内置目录相同，均为 `6cc764c8198363d2cf9b7b9ca3e7e5561ea6a1f85601fd9d6a42c2f8acb22218`。策略检查覆盖内置有效目录、64 KiB 上限、版本类型、协议、伪装域名和非标准端口。
- 0.5.1 没有明文电台开关。0.5.2 默认关闭。开启前提示风险，应用只允许经过审查的 Radio Paradise 官方 MP3 预设使用明文，关闭时停止该预设。Radio Browser 的公开目录仍是外部入口，标记目录中只有 HTTP 地址的条目。第一次云端 HTTP 探测连接超时。复测 HTTP 和 HTTPS 均返回 HTTP 200 及 MP3 类型，各自解码了 44,100 字节的 PCM。Android 播放器实际出声仍需设备验收。
- [0.5.2 GitHub Actions 云构建成功](https://github.com/cm11234567890cm-eng/Lishi-Music-Android/actions/runs/47465691023)。
- [签名前置检查的失败记录](https://github.com/cm11234567890cm-eng/Lishi-Music-Android/actions/runs/47465690949)。
- [0.4.0 APK 及证书 SHA-256](build-attempts/global-music-0.4.0-apksigner.txt) · [0.5.1 APK 及证书 SHA-256](build-attempts/global-music-0.5.1-apksigner.txt)。
- [手机验收清单 PDF](PHONE-ACCEPTANCE-0.5.2.pdf) · [Markdown](PHONE-ACCEPTANCE-0.5.2.md) · [Jamendo 安全申请步骤与来源许可](SOURCE-CONTRIBUTIONS.md)。


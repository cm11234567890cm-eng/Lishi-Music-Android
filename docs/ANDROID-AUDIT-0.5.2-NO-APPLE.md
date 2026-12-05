# 0.5.2-alpha 移除 Apple Music 后的复测

本轮源码提交 `054af5b92e6c45aae869fd8946fd251568f8b55d`。0.4.0 对照为 `5823d516530a691a4bf40dfb6765f19ee1da244b`。同一云环境探测同一批 20 个词。以前的报告原样保留。

## 首批顺序为主指标

每词按原来源顺序取前 6 组去重曲目，每组最多探测 2 条音频地址，达到 3 条解码即停止。通过线沿用至少 3 条解码，5 个开放词在两版均有至少 10 条候选。来源轮换仅列作补充。

| 开放关键词 | 0.4.0 候选 | 0.5.2 候选 | 0.4.0 首批解码 | 0.5.2 首批解码 | 0.4.0 轮换解码 | 0.5.2 轮换解码 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Beethoven | 29 | 53 | 3 | 3 | 3 | 3 |
| Chopin | 27 | 79 | 3 | 0 | 3 | 3 |
| Johann Sebastian Bach | 41 | 66 | 3 | 3 | 3 | 3 |
| Mozart | 27 | 55 | 3 | 3 | 3 | 3 |
| piano | 34 | 123 | 3 | 0 | 3 | 3 |

首批主指标为 5/5 → 3/5，轮换补充指标为 5/5 → 5/5。上一次测试的 0.5.2 首批为 1/5，本轮为 3/5，两次观测发生在不同时间。候选增加与首批实际解码结果分别记录。

## 各开放来源的实测变化

对每个开放词、每个来源取首批最多 5 组去重候选。全部探测，成功三条也继续。合并 Audius 曲目和专辑接口。下表的成功按同一来源的标题及作者跨关键词去重，数字代表实测范围。API 报错和候选顺序变化会影响抽样，完整来源目录的变化量未知。

| 来源 | 0.4.0 探测数 | 0.5.2 探测数 | 0.4.0 实解码去重 | 0.5.2 实解码去重 | 净差 | 仅新版样本解码成功 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Audius | 1 | 11 | 0 | 0 | +0 | 0 |
| Wikimedia Commons | 25 | 25 | 25 | 25 | +0 | 1 |
| Openverse | 25 | 25 | 25 | 25 | +0 | 0 |
| Internet Archive | 19 | 25 | 17 | 23 | +6 | 23 |
| ccMixter 直连 | 未接入 | 16 | — | 0 | +0 | 0 |

「仅新版样本解码成功」只描述两组实测样本里的曲目身份差集，未抽中的旧版曲目不归为失效。ccMixter 在 0.4.0 没有直连，0.5.2 本轮 16 次直连探测均未解码。Audius 本轮有 HTTP 429、响应过大和超时。电台不属于这 5 个开放音乐关键词的候选。

## 15 个商业歌手关键词

移除了榜单、歌单、外部按钮及 iTunes 曲库匹配。Android、TV、网页预览均已清理。地区页保留地区语言、资料入口及电台。Android 商业查询提供 Spotify 和 YouTube Music 两个外部按钮。下表为网络状态，歌手身份另列。

| 关键词 | 0.4.0 候选/解码 | 0.5.2 曲目候选 | Spotify HTTP | YouTube Music HTTP |
| --- | ---: | ---: | ---: | ---: |
| Beyond | 0/0 | 0 | 200 | 200 |
| 刘德华 | 0/0 | 0 | 200 | 200 |
| 周杰伦 | 0/0 | 0 | 200 | 200 |
| 张学友 | 0/0 | 0 | 200 | 200 |
| 邓丽君 | 0/0 | 0 | 200 | 200 |
| Brenda Fassie | 1/0 | 0 | 200 | 200 |
| Busi Mhlongo | 0/0 | 0 | 200 | 200 |
| Hugh Masekela | 1/0 | 0 | 200 | 200 |
| Ladysmith Black Mambazo | 2/1 | 0 | 200 | 200 |
| Miriam Makeba | 3/1 | 0 | 200 | 200 |
| Adele | 16/3 | 0 | 200 | 200 |
| Ed Sheeran | 2/2 | 0 | 200 | 200 |
| Michael Jackson | 20/3 | 0 | 200 | 200 |
| Taylor Swift | 6/2 | 0 | 200 | 200 |
| The Beatles | 12/3 | 0 | 200 | 200 |

语义抽检使用实际搜索 URL 的公开页面数据，核对「Artist」顶部卡片的名称及歌手 ID。

| 原词 | YouTube Music 首部歌手卡片 | Spotify |
| --- | --- | --- |
| 周杰伦 | Jay Chou，`UCL2MDNdwEtV6aYUgNjFQGZA` | 查询标题匹配，页面返回未公开歌手卡片，身份未核实 |
| Miriam Makeba | Miriam Makeba，`UCtG-0YfpANb1eiCDlxWDJuQ` | 查询标题匹配，页面返回未公开歌手卡片，身份未核实 |
| Taylor Swift | Taylor Swift，`UCPC0L1d253x-KuMNwa05TpA` | 查询标题匹配，页面返回未公开歌手卡片，身份未核实 |

当前没有 S23 Ultra 实机验收记录。手机外部跳转和当地可用性待测。Chrome 自动渲染的补测被自动审批拦截，因为其遥测可能向未经授权的第三方发送浏览上下文。其余抽检采用不执行页面脚本的公开 HTML 响应。

- [全部观测、错误和抽样明细](android-audit-0.5.2-no-apple.json)
- [前一轮 0.5.2 报告和模拟器日志](ANDROID-AUDIT-0.5.2.md)
- [本轮 GitHub 代码编译](https://github.com/cm11234567890cm-eng/Lishi-Music-Android/actions/runs/47525177068)
- [正式签名 CI 缺少 Secrets 的记录](https://github.com/cm11234567890cm-eng/Lishi-Music-Android/actions/runs/47525177123)
- [S23 Ultra 验收单](PHONE-ACCEPTANCE-0.5.2.pdf)

## 签名包证据

云端工作区 APK 采用 README 所列证书，apksigner 证实单签名人和 v2/v3 签名。实际签名 APK 与 GitHub Actions 的常规未经签名构建分别记录。GitHub 签名任务仍因缺少 Secrets 停止在前置检查。S23 Ultra 验收待测。

- [云端工作区 APK 的 SHA-256 及完整 apksigner 输出](build-attempts/android-0.5.2-no-apple-apksigner.txt)

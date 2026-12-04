# 丽石音乐 0.2.1-alpha 验收

| 功能 | 当前状态 |
| --- | --- |
| 中文和英文搜索、多个源 | 有实现。已测公开 API 和抽样音频，曲库覆盖和相关性受源站影响。 |
| 专辑搜索 | Audius 官方搜索返回 hello world 专辑，取曲接口实测返回两首。待手机测试。 |
| 播放、自动切源 | 已接入 Media3。按可用音乐源并行搜索，且同名同艺人曲目失败时可试列表中后续的其他源。待手机测试。 |
| 扫描与离线播放 | 已接入 MediaStore 与系统文件选择。待手机测试。 |
| 后台、锁屏、循环、随机 | 已接入 Media3 会话及控制。待手机测试。 |
| 封面及歌词 | 可显示有公开封面的曲目，支持导入 LRC/TXT 文本。在线歌词查询和逐句同步尚未实现。 |
| 下载及重试 | Commons 合格原件可发起下载，下载面板在当前会话显示进度并支持失败重试。下载记录跨应用重启尚未实现。 |
| 收藏、历史、自建歌单 | 数据保存在应用中。待手机测试。 |
| 深色、简体中文、无强制登录 | 跟随系统主题，界面为简体中文。 |
| 检查更新 | 打开 GitHub Releases 页面。正式签名链和原地更新尚未验收。 |

实际新增费用为 0。未订阅或购买 API、服务器、账号或算力。

记录应区分云端音频解码、Android 构建、模拟器运行与三星手机实测。音乐源抽测以 HTTP 状态、实际响应时间和 FFmpeg 解码结果为准。云端一处网络的结果不代表南非或中国地区的可用性。试验中的失败保存在 build-attempts 和初次源测试记录中。

## 音乐源实测

使用「piano」「Mozart」「春江花月夜」「钢琴」四个词，依照应用过滤条件处理接口返回。每词每源最多抽 2 条，HTTP Range 响应后用 FFmpeg 解码约两秒。下表的音频响应时间包含获取测试字节的时间。它不能直接换算成手机起播时间。

| 来源 | 搜索 API 返回 200 | 有合格结果 | 样本音频解码 | 搜索耗时中位数 | 样本音频响应中位数 |
| --- | ---: | ---: | ---: | ---: | ---: |
| Audius | 4/4 | 4/4 | 8/8 | 5.04 秒 | 14.03 秒 |
| Wikimedia Commons | 4/4 | 3/4 | 5/5 | 4.58 秒 | 4.34 秒 |
| Openverse | 4/4 | 2/4 | 4/4 | 1.84 秒 | 5.12 秒 |

Commons 初次把德语及法语朗读匹配给「春江花月夜」。增加中文标题或作者过滤后，该查询返回 0 条。Openverse 的两组中文词均无合格结果。Audius 的中文样本能命中标题，但也包含可能无关的结果。尚无南非、中国和其他地区对照。

Commons 另外完整下载一条 CC BY-SA 4.0 音频。请求返回 HTTP 200，下载 962,651 字节，用时 8.21 秒，FFprobe 识别为 Vorbis、81.20 秒。[原始文件与授权](https://commons.wikimedia.org/wiki/File:Outing-_Chinese_kids%27_Piano_Song_-_Junjun%27s_edition_(selected_from_real_piano_lesson).ogg)

原始记录见 [复测](source-test.json) 和 [首次测试](source-test-initial.json)。Audius 专辑 API 另行核实，hello world 返回的专辑 L51rX 经公开取曲接口返回 Queen Majesty、Carry Go Bring Come 两首。独立 API 测试不等同于在手机中完整操作。

## 构建结果

- 云端 Gradle 的 assembleDebug、lintDebug 均成功。Lint 为 0 个错误、6 个警告。调试 APK 签名经 apksigner 验证。
- APK 散列及构建记录见 [SHA256SUMS](build-attempts/SHA256SUMS.txt) 和 [构建日志](build-attempts/final.log)。
- GitHub 仓库、Actions 运行及正式 Releases 尚待仓库创建。已附构建及签名发布工作流。
- Galaxy S23 Ultra 验收需要在手机上运行。请试春江花月夜、piano、本地 MP3、锁屏继续播放及通知暂停，提供每项实际结果。

补充实测中，Audius 一条公开流从发出请求到收到重定向累计用时 9.09 秒，到收到音频首字节累计 13.20 秒。0.2.1-alpha 将播放器单次 HTTP 连接和读取等待上限调整到 20 秒。原 0.1.0-alpha 复测产出 APK，Lint 因布局使用裸数字常量报错。0.2.1-alpha 使用具名布局常量。

云端模拟器镜像安装后以纯 CPU 模式启动。测试在等待系统完成启动的环节到期，安装、界面和播放冒烟测试未执行。真实设备上的搜索、在线播放、离线播放仍待验收。

## APK 校验

版本 0.2.1-alpha，包名 org.lishi.music，versionCode 3。SHA256 为

    e6182f426f10355ba6b959fc36ecbb051645c3b8d7b28f7932c9e18ff8dbd52c

本次的调试签名用于测试安装。长期签名和正式发布需在仓库建立及手机验收后执行。

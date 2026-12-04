# 丽石音乐 Android

中文安卓音乐播放器。原生 Java 和 AndroidX Media3，最低 Android 8.0，目标 API 35。应用无内置广告、注册或会员收费。

## 安装与使用

0.2.1-alpha APK 使用调试签名。可在手机下载后打开 APK。三星手机如果提示权限，只给当前使用的浏览器或文件管理器开启「安装未知应用」，装好后可关闭。

1. 先试搜「春江花月夜」或「piano」，点结果下方「播放」。点「选项」可查看出处、许可、收藏或加入歌单。
2. 「扫描本地」需要音乐读取权限。「打开文件」可直接选手机里的 MP3 或 WAV。
3. 播放后可按 Home 键或锁屏，用系统媒体控件操作。「歌词」可导入自有 UTF-8 LRC/TXT，显示歌词文本。
4. Wikimedia Commons 曲目在满足许可条件时出现下载选项。Android 10 及以上的文件保存到 Downloads，旧版 Android 保存到应用专属目录。「更多」可查看本次会话的下载进度、失败重试并打开更新页。

搜索词发送给 Audius、Wikimedia Commons 和 Openverse。音频和封面由来源站点直接传送。收藏、歌单、历史与歌词保存在手机上。

## 构建与证据

JDK 17、Gradle 8.9、Android SDK 35、Build Tools 34.0.0。可用 Android Studio 打开工程。

    gradle --no-daemon :app:assembleDebug :app:lintDebug
    python3 scripts/test_sources.py --out source-test.json

- [上游许可证审查及第三方依赖](docs/UPSTREAM.md)
- [功能、费用及验收记录](docs/VALIDATION.md)
- [音乐源实测数据](docs/source-test.json)
- [Apache-2.0](LICENSE)

正式版签名发布需要管理员在 GitHub Secrets 中配置 ANDROID_KEYSTORE_BASE64、ANDROID_STORE_PASSWORD、ANDROID_KEY_ALIAS、ANDROID_KEY_PASSWORD。长期签名密钥须保存在仓库之外。发布工作流接受正式版本标签和已人工核实的实机证据链接，本 Alpha 的调试签名与正式版签名分开。

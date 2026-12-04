# 上游与第三方依赖

上游 CharlesPikachu/musicdl 使用 PolyForm Noncommercial 1.0.0，限制商业用途并要求分发时保留许可及指定通知。它是 Python 包和 CLI，直接依赖 curl-cffi、PyAV、lxml、ytmusicapi、nodejs-wheel 和 pywidevine 等库。部分来源还需要 FFmpeg 或 Node.js，说明中包括解密受保护音频的路径。APP 沿用了独立的 Apache-2.0 Alpha 工程，用原生 Java 对接公开 API。本 APK 中没有打包 musicdl 源码、客户端、设备文件或密钥。

- [上游许可证](https://github.com/CharlesPikachu/musicdl/blob/master/LICENSE)
- [上游依赖](https://github.com/CharlesPikachu/musicdl/blob/master/requirements.txt)
- [上游说明](https://github.com/CharlesPikachu/musicdl/blob/master/README.md)

| 组件 | 用途 | 许可与来源 |
| --- | --- | --- |
| AndroidX Media3 1.5.1 | ExoPlayer 和 MediaSession | [Apache-2.0](https://github.com/androidx/media/blob/release/LICENSE) |
| 传递 AndroidX 组件 | 兼容、异步会话和 UI 支持 | [Apache-2.0](https://github.com/androidx/androidx/blob/androidx-main/LICENSE.txt) |
| Guava、failureaccess、listenablefuture | 媒体会话异步连接 | [Apache-2.0](https://github.com/google/guava/blob/master/COPYING) |
| Kotlin 1.8.0 标准库 | AndroidX 传递依赖 | [Apache-2.0](https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt) |
| JetBrains Annotations 13.0 | Kotlin 标准库传递注解 | [Apache-2.0](https://github.com/JetBrains/java-annotations/blob/master/LICENSE.txt) |
| Android Gradle Plugin 8.7.3 和 Gradle 8.9 | 构建工具 | Apache-2.0 |
| Python、curl、FFmpeg | 独立源测试工具 | 各自的上游许可，测试工具不打包进 APK |

运行 gradle :app:dependencies --configuration debugRuntimeClasspath 可查看解析后的依赖版本。见[已解析依赖树](build-attempts/runtime-dependencies.txt)。

| 音乐源 | 接入方式 |
| --- | --- |
| [Audius](https://api.audius.co/v1) | 公开曲目、专辑和在线播放接口，过滤私有、不可用、受访问限制的结果。 |
| [Wikimedia Commons](https://www.mediawiki.org/wiki/Wikimedia_APIs/Access_policy) | MediaWiki 官方接口。检查音频类型、允许的许可证与出处，符合要求的文件可下载原件。 |
| [Openverse](https://api.openverse.org/v1/) | 使用开放授权索引，根据授权元数据筛选。详情有原始页面，源站授权由作品权利人决定。 |

所有作品及封面保留原始版权。分享 Commons 文件时遵循原许可的归属及其他要求。

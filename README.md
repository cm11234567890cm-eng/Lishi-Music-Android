# Global Music Android · 全球音乐

原生 Java 和 AndroidX Media3。包名 `org.lishi.music`，支持 Android 8.0 起的设备。应用没有内置广告或会员收费。

## 构建与安装

使用 JDK 17、Gradle 8.9、Android SDK 35、Build Tools 34.0.0。无签名检查构建命令如下。

```sh
gradle --no-daemon :app:assembleRelease :app:lintRelease
```

0.5.2-alpha 正式签名需要仓库所有者完成 GitHub 授权。签名成功后，测试包通过 GitHub Actions 交付，下载须登录有仓库访问权的 GitHub 账号。安装已验证的新签名 APK 前，已安装 0.4.0／0.5.1 的手机须卸载一次旧版。卸载会清除应用内的设置、收藏和历史。后续使用同一把密钥且版本号递增时可覆盖升级。

## 正式签名

CI 需要仓库 Secrets `ANDROID_KEYSTORE_BASE64`、`ANDROID_STORE_PASSWORD`、`ANDROID_KEY_ALIAS`、`ANDROID_KEY_PASSWORD`。任何一项缺失都会让签名任务立即失败。证书指纹从仓库中的公开指纹文件读取。签名验证检查证书、应用 ID、版本和调试状态。通过后随包附上 `SHA256SUMS.txt`、`apksigner.txt`。

正式签名证书 SHA-256 `0533d934a3f115f89f238e5819a6f8ca9578888460a7ce8af7ab35f41d0d821e`

历史 APK 的记录见下方。

- [0.4.0 Alpha 证书输出和 APK SHA-256](docs/build-attempts/global-music-0.4.0-apksigner.txt)
- [0.5.1 Alpha 证书输出和 APK SHA-256](docs/build-attempts/global-music-0.5.1-apksigner.txt)
- [0.5.2-alpha 测试与失败记录](docs/ANDROID-AUDIT-0.5.2.md)
- [0.5.2-alpha 手机验收单 PDF](docs/PHONE-ACCEPTANCE-0.5.2.pdf) · [Markdown](docs/PHONE-ACCEPTANCE-0.5.2.md)
- [0.5.1 审查与模拟器失败记录](docs/ANDROID-AUDIT-0.5.1.md)
- [音乐来源授权和 Jamendo 申请](docs/SOURCE-CONTRIBUTIONS.md)
- [上游许可及第三方依赖](docs/UPSTREAM.md) · [Apache-2.0](LICENSE)

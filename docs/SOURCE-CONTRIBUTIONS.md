# Community Music Sources / 社区音源贡献

## How to submit / 提交方式
Use Settings → Contribute music sources or [submit directly](https://github.com/cm11234567890cm-eng/Lishi-Music-Android/issues/new?template=music_source.md). GitHub sign-in is required for public submissions. Provide the official site/API documentation, permissions and examples; do not upload audio or credentials. A submission is only a suggestion, not an approved source.
通过设置→贡献公开音源，或直接打开上述表单。公开投稿需要 GitHub 登录。填写官网、公开 API 文档、授权和示例，勿上传音频或凭据。提交不代表审核通过。

## Three different scopes / 三类音源
1. Personal / 个人：用户有权使用的本地文件、私人歌单、授权链接，只在本人设备使用，不自动上传、公开或进入社区目录。已支持本地音频、HTTPS 音频地址、M3U/PLS、播客 RSS 的个人导入。
2. Community / 社区：官方 API、开放授权曲库、官方电台、官方歌单。经审核允许的功能才启用；只获准外部播放则只提供官方入口。
3. Original / 原创：确认投稿人有权授权录音及词曲等相关权利，明确播放、下载、公开演出等许可范围；第一阶段仅接收公开授权页面链接，不托管用户音频。

## Review gates / 审核闸门
- Authenticity: official owner/domain, documentation, provenance and authorization. Public access alone is not permission to redistribute, embed, download or publicly perform.
- Rights: record separate metadata, external playback, embedded streaming, download and public/commercial performance permissions, territory, attribution, expiration and license URL; unknown means disabled. Noncommercial material must not enter business mode. Respect platform terms and applicable rights.
- Security: no contributed executable code, scripts, APKs, remote JavaScript, arbitrary network adapters, credentials or private network addresses. Do not automatically fetch submitted URLs. Review domains first, require HTTPS, validate every redirect, reject local/private/link-local/reserved addresses and protect against DNS rebinding in any server-side fetcher. Use bounded time/size limits and safe parsers. Treat user submissions as untrusted data.
- Quality: test search relevance, successful decoding of authorized representative tracks or official radio streams, latency, region availability and failure behavior. Record evidence date, sample size, failure cases. Metadata and external links do not count as in-app playback.
- Classification: country/region, verified music language or unknown/multilingual, genre, scene, source and attribution. Never infer a track's language from artist identity alone.

## Distribution / 发布
First phase: manual review of GitHub issues under the existing project maintenance process. Approved providers are implemented through reviewed, version-controlled adapters and tested APK releases. Keep source-level revocation and a public changelog. Do not promise automatic availability or accept every suggestion.
Later phase (not yet implemented): versioned signed allowlisted registry of already-supported source types, schema validation, trusted embedded public key, expiry and rollback protection, last-known-good cache, revocation, manual refresh and opt-in update checks. No downloaded executable code. New adapter types still require reviewed app code and a new APK. Keep personal sources separate from the public registry.
先通过 GitHub 审核，再经代码审查、云端构建和实机验收发布。后续才开发签名音源清单、更新、撤销与缓存机制，不允许运行用户上传的脚本。

## Current scope / 当前范围
The bilingual issue template accepts source suggestions. Personal HTTPS imports remain on the device. Catalog updates support aliases and playlist links only. A signed provider registry and automatic publication of suggested sources are outside the current release.

## 0.5.1 审查后的音源与权限

| 来源 | 接入和授权范围 | 官方说明 |
| --- | --- | --- |
| Audius | 仅公开、未受限的曲目流。显示作者及来源。没有下载入口。 | [API](https://api.audius.co/v1)、[条款](https://audius.co/legal/terms-of-use) |
| Openverse（部分录音由 ccMixter 等提供） | 仅音乐类、具备已识别 CC 或公版标记、来源页和 HTTPS 流的条目。索引有误时以原始权利声明为准。 | [API](https://docs.openverse.org/api/)、[ccMixter 条款](https://www.digit.ccmixter.org/terms) |
| Wikimedia Commons | 仅链接和文件页均有效、类型为音频并满足许可筛选的录音。展示原作者、来源及许可，符合现有规则时可下载原文件。 | [API 访问政策](https://www.mediawiki.org/wiki/Wikimedia_APIs/Access_policy)、[再利用](https://commons.wikimedia.org/wiki/Commons:Reusing_content_outside_Wikimedia) |
| Internet Archive | 查询 netlabels、opensource_audio、78rpm、etree、musopen、George Blood 和 Hessel Digital Library。搜索端要求存在许可字段，应用端再核验标准许可 URL。集合名和公版作曲家身份均不足以证明录音授权。逐条要求明确、可验证的 CC/公版许可，排除限制访问项目及私有文件，只在线播放。 | [高级搜索](https://archive.org/advancedsearch.php)、[Musopen 集合](https://archive.org/details/musopen)、[George Blood 集合](https://archive.org/details/georgeblood)、[Hessel Digital Library 集合](https://archive.org/details/hessel-digital-library)、[元数据许可字段](https://internetarchive.readthedocs.io/en/stable/metadata.html)、[使用条款](https://archive.org/about/terms.php) |
| Radio Browser | DNS 发现官方镜像，重试其它镜像。目录数据只提供外部收听和资料链接，纯 HTTP 电台仍禁止内播。目录不授予直播内容使用许可。 | [API](https://api.radio-browser.info/) |
| Radio Paradise | 官方外部播放器预设，供个人直播收听。默认 HTTPS；用户确认风险后可开启一条官方 HTTP 兼容流，关闭开关立即停止正在播放的该流。 | [官方收听方式](https://radioparadise.com/listen/stream-links) |
| MusicBrainz | 歌手、专辑与录音资料。采用公共接口限速，不作为音频。 | [API](https://musicbrainz.org/doc/MusicBrainz_API)、[许可](https://musicbrainz.org/doc/MusicBrainz_License) |
| iTunes Search、Apple Music、Spotify、YouTube Music | 文字目录和官方外部链接。不请求播放器下载、不接入试听音频、不保存封面促销素材。iTunes 试听仅可在符合 Apple 标识、署名和促销目的的场景使用。 | [iTunes Search API 与促销条款](https://performance-partners.apple.com/search-api)、[Apple Music](https://music.apple.com/)、[Spotify](https://open.spotify.com/)、[YouTube Music](https://music.youtube.com/) |
| Jamendo、Deezer | Jamendo 需正式 client_id 并遵守艺术家授权，公开演示 ID 仅供测试。Deezer 未确认本应用可以接入试听。当前物料未启用这两个提供方。 | [Jamendo 认证](https://developer.jamendo.com/v3.0/authentication)、[Jamendo 曲目权限](https://developer.jamendo.com/v3.0/tracks)、[Deezer 开发平台](https://developers.deezer.com/) |
| 自定义来源 | 用户自行明确选择 HTTPS 音频、M3U/PLS 或播客 RSS。条目保存在设备上。源服务器正常收到音频请求，条目不会发送给公共目录。 | 用户自行核实来源和权限 |

歌手别名和南非歌单保存在 app/src/main/assets/catalog-directory.json。0.5.2 从固定发行分支 release/0.5.2 读取该 JSON，成功缓存 24 小时。上限 64 KiB；验证结构、字段及 HTTPS 白名单；下载或验证失败时回退到安装包内置目录。

**ccMixter 直连**　使用官方 Query API，选取官方主机上的 MP3，必须同时提供创作者、作品页和可识别的 CC 许可。只在线播放，保留署名和原始许可。严格歌手搜索不会用同名标签替代艺术家认证。 [官方 Query API](https://ccmixter.org/query-api) · [官方条款](https://www.digit.ccmixter.org/terms)

iTunes 文字目录优先使用所选地区。华语歌手在该区无精确结果时可补查香港区公开目录，界面显示实际来源区。外部平台的登录、付费和当地可用性仍由该平台决定。

Deezer 社区经理确认暂不接受新的 API 应用注册。 [Deezer 官方社区回复](https://en.deezercommunity.com/features-feedback-44/request-for-permission-to-use-the-deezer-api-for-a-commercial-web-application-83619?postid=269448)


## Jamendo 申请步骤

1. 用你自己的账号打开 [Jamendo Developer Portal](https://devportal.jamendo.com/)，注册或登录开发者账号。
2. 创建 Application，填写名称 Global Music Android、[项目地址](https://github.com/cm11234567890cm-eng/Lishi-Music-Android)和用途。说明应用为非商业、无广告的安卓播放器，只计划按许可在线播放，显示作者、Jamendo 来源、曲目页和逐曲许可。
3. 阅读并接受 [Jamendo API Terms of Use](https://devportal.jamendo.com/api_terms_of_use)，选择默认只读权限。公开目录不使用访问用户资料的写权限。
4. 在该 Application 中查看自己的 client_id。[官方认证文档](https://developer.jamendo.com/v3.0/authentication)将其称为应用私有 ID。上线前先通过 Jamendo 确认可公开分发的客户端部署方式。保管好账号信息及任何 OAuth 凭据。
5. 接入前核对逐曲 [授权及下载字段](https://developer.jamendo.com/v3.0/tracks)、API 调用配额和署名要求。API 条款限制构建用于缓存或离线访问 Jamendo 内容的应用。计划中的 Jamendo 功能为在线收听。0.5.2 未启用 Jamendo，未使用公共演示 ID。

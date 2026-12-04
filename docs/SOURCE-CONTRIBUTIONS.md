# Community Music Sources / 社区音源贡献

## How to submit / 提交方式
Use Settings → Contribute music sources or [submit directly](https://github.com/cm11234567890cm-eng/Lishi-Music-Android/issues/new?template=music_source.md). GitHub sign-in is required for public submissions. Provide the official site/API documentation, permissions and examples; do not upload audio or credentials. A submission is only a suggestion, not an approved source.
通过设置→贡献公开音源，或直接打开上述表单。公开投稿需要 GitHub 登录。填写官网、公开 API 文档、授权和示例，勿上传音频或凭据。提交不代表审核通过。

## Three different scopes / 三类音源
1. Personal / 个人：用户有权使用的本地文件、私人歌单、授权链接，只在本人设备使用，不自动上传、公开或进入社区目录。已有本地文件播放；私人链接、歌单导入与管理待开发。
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
The bilingual submission template and Android settings entry are the first step only. Source manager, user uploads, private URL import, signed registry and automatic source sync are not implemented. Continue Android-first, zero new fees, no automatic publication of submissions. Do not count this intake mechanism as improved song coverage until actual approved sources are integrated and tested.

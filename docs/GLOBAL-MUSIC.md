# 全球音乐 / Global Music — V0.3 产品规范

保留原包名、播放器、收藏及本地资料，避免另起项目。独立升级分支；不发布正式版直至构建和三星实机通过。

## 产品结构
- 国家或地区：ISO 国家列表；默认南非；保存选择。国家榜单为平台数据，不代表全体居民喜好。
- 界面语言：中文 / English 可独立切换；后续增加繁体中文、日语、韩语、西班牙语、法语、葡萄牙语、印地语、祖鲁语等，逐语验收。
- 音乐语言：独立筛选为下一步；不根据国家或标题猜测歌曲语言。
- 首页：地区热门、歌手专辑、歌单、音乐搜索；后续优化导航和全屏播放。

## 数据及播放
Apple Marketing Tools 的公开地区榜单 feed（最多 100 条）用于展示来源明确的曲目资料，失败则提供官方页面链接，不伪造数据。美国 feed 已从公开页面核实，南非 100 条 feed 已从公开端点核实可返回榜单及更新时间；中国 feed 尚未验证可访问；两地官方榜单页面已核实。完整音频仍受各平台授权限制。现有 Audius、Commons、Openverse 继续用于匹配可播放歌曲；榜单的官方播放按钮打开原平台，不承诺免费全曲。MusicBrainz 用于歌手和专辑资料。

## 验收
美国、南非、中国三地逐项核对榜单来源、内容、时间、失败行为及播放权限；验证国家与界面语言相互独立、语言切换持久化、全部页面翻译、本地音乐和收藏无损、锁屏播放、搜索回归、新版 APK 签名与安装。当前提交不是全部功能验收，音乐语言、更多语言及最终 UI 尚待开发。零新增费用，不采购 API 或算力。

## 国家内部细分类（南非样板）
- 全国榜：Apple Music 地区 Top 100，保留榜单更新时间、实际数量及来源，不将缺少条目补齐，不等同全体居民喜好。
- 语言探索：isiZulu、isiXhosa、Afrikaans、English、Sesotho、Setswana、Sepedi、Xitsonga、Tshivenda、siSwati、isiNdebele。逐曲语言依据须来自可信元数据或人工核查；未知、多语单列。南非手语亦为官方语言，可在获得授权的音乐视频分类中后续支持。
- 音乐文化与风格：Maskandi、Amapiano、Gospel、Kwaito、Afro-pop、Hip-hop、Afrikaans Pop、Gqom、3-Step、Jazz、传统及经典。音乐文化可重叠，不按人种推断个人喜好或对用户设限。
- 已接入官方精选歌单外部链接、语言探索入口及 Frequency 风格榜单入口；这些不是已实现的逐曲语言筛选或全部内置播放。
- 来源：https://www.gov.za/about-sa/south-africa-glance ; https://rss.marketingtools.apple.com/api/v2/za/music/most-played/100/songs.json ; https://music.apple.com/za/playlist/top-100-south-africa/pl.447bd05172824b89bd745628f7f54c18 ; https://freq.co.za/charts/ 。
- 验收：南非首个样板通过后再扩展其他地区语言、文化、风格配置。测试榜单条目、无数据回退、语言按钮、返回导航、实际可播放性及中英文显示。不得将关键词搜索当成认证语言榜单。

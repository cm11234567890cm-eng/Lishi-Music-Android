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

## 场景音乐 / Music for Every Moment
首批 12 个入口：驾驶、家庭、商业、派对、运动、放松、学习工作、餐饮、儿童、节日、怀旧、宗教。当前是关键词探索和现有音乐库入口，未验收智能场景推荐、内容分级、自动DJ、定时播放、Android Auto、音量统一或离线授权歌单。驾驶模式提供大按钮，停车选曲；商业及餐饮只提示使用已获公开播放权的本地音乐，不自动引入个人流媒体曲目。下一步依据真实曲库和可核验标签建设各场景歌单，避免把关键词命中当成适用性证据。

## 公开反馈及版本更新 / Community feedback
反馈入口为 https://github.com/cm11234567890cm-eng/Lishi-Music-Android/issues 。公开中英文模板：错误报告、功能或音乐请求。禁止发布凭据、个人资料、侵权文件。
每周检查新增及更新 Issues、PR、构建故障及音乐源变化，归并重复需求。P0 安全/崩溃/播放失败优先，P1 搜索/榜单/语言/分类，P2 体验与增强功能。评估实际用途、用户影响、授权、维护成本；合理建议进入计划，不承诺所有需求都能实现。小范围修复在开发分支执行，保留测试及失败证据；CI、签名和真实设备验收之前不得合并未经验证的发布或宣称正式版完成。更新说明记录反馈编号、变更、验证及未完成项。保持零新增费用，不擅自购买服务，不修改其他项目。

## 跨平台与电视版 / Cross-platform and TV
同一仓库、统一品牌及音乐资料分类；不拆分成互不兼容的产品。现有 Android 原生播放器保留。共享网页端作为跨平台预览，支持中英切换、地区榜单、南非语言文化入口、场景入口、Audius 公开曲目搜索和本地文件播放；接口 CORS、媒体播放、PWA 安装及所有平台实机仍需逐项验证。浏览器失败时显示错误，不能绕过授权或跨域安全限制。
- Android 手机：APK，现有原生路径。
- Windows 10/11：Electron 桌面预览，CI 产出便携包；安装程序及 Win10 实机兼容待验收，不支持已停止维护的 Win7。
- macOS Intel/Apple Silicon：Electron .app 预览，未公证，正式分发需合规签名。
- Linux x64：桌面预览，额外兼容目标。
- iPhone/iPad：先通过 HTTPS 网页和添加主屏幕体验；原生签名和公开 App Store 分发另行验收，Apple Developer Program 通常 USD99/年，未经用户同意不得付费。
- Android TV/Google TV/安卓电视盒子：统一 APK，兼容符合要求的 Android 设备；独立 TvActivity、Leanback launcher、遥控器焦点及大按钮，现有 Media3 播放器和榜单查询；TV 专属搜索、分类、焦点和实体设备待验收。
- Apple TV：tvOS 独立原生目标，签名及商店审核尚未完成；不假设 Safari/PWA 可直接安装在 Apple TV。
- 排除范围（用户明确要求）：不开发 Samsung Tizen TV、LG webOS 或其他电视平台，不为其新增 SDK、封装、构建、测试或商店发布任务。电视开发范围仅 Android TV、Google TV、安卓电视盒子和 Apple TV。三星/LG 手机、电脑及已有非电视平台计划不受此条影响。
- TV 目标：大字体、方向键/确认键/返回键、连续播放、家庭/派对/商业场景、适配大屏；商用公开播放需相应许可，不提供未经许可的音乐。跨平台共同验收榜单来源、语言切换、真实音频、安装/更新、断网表现及安全性。先验证可运行成品再扩展。
CI: .github/workflows/cross-platform-preview.yml；产物仅测试预览，未证实生成前不得称已发布。当前没有实际跨设备账号同步，不承诺收藏自动同步。所有平台不得擅自新增费用。
参考：https://developer.apple.com/programs/ ; https://developer.android.com/training/tv/get-started/create 。

## 当前执行优先级（2026-12-04 用户确认）
冻结非安卓手机平台的新功能开发，先交付 Android 手机测试 APK，由用户在 Galaxy S23 Ultra 实机逐项验证；根据缺陷和实际反馈修复。手机验收后再进入 Android TV/Google TV/安卓电视盒子实机测试；Windows、macOS、iPhone/iPad、Apple TV 等保留计划与已有代码，暂不作为当前发布门槛。桌面 CI 改为手动触发。用户无苹果电脑，不要求其验证苹果设备。不得因其他平台未验证而宣称全部版本完成。社区建议继续按原反馈与验证机制分级纳入后续版本。
本次安卓测试 APK 源码提交 7579bab77b07291d30434ab8dd1495d8de754f0f，构建 https://github.com/cm11234567890cm-eng/Lishi-Music-Android/actions/runs/47308180160，搜索回归 13/13、URL及许可 8/8、Lint 0 错误 27 警告；APK SHA256 9d0f7fb28d0993746b92698d6051a91b380334daa0b50081337c0637265df81c。构建脚本产物旧文件名不等于内部版本；实际 APK manifest 含 0.3.0-alpha 和 Global Music。实机待验收，调试签名不可保证覆盖旧安装。

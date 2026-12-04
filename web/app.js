"use strict";
const $=id=>document.getElementById(id);
const read=(key,fallback)=>{try{return localStorage.getItem(key)||fallback}catch{return fallback}};
const save=(key,value)=>{try{localStorage.setItem(key,value)}catch{}};
let lang=read("gm-lang",navigator.language.startsWith("zh")?"zh":"en");
let region=read("gm-region","za");
const tr=(zh,en)=>lang==="zh"?zh:en;
const countries=[["za","南非","South Africa"],["cn","中国","China"],["us","美国","United States"],["gb","英国","United Kingdom"],["jp","日本","Japan"],["kr","韩国","South Korea"],["in","印度","India"],["ng","尼日利亚","Nigeria"],["br","巴西","Brazil"],["de","德国","Germany"],["fr","法国","France"],["au","澳大利亚","Australia"],["ca","加拿大","Canada"]];
const modes=[["驾驶","Driving","road trip"],["家庭","Home","acoustic"],["商业","Business",null],["派对","Party","dance"],["运动","Workout","workout"],["放松","Relax","ambient"],["学习","Focus","instrumental"],["餐饮","Dining",null],["儿童","Children","nursery rhyme"],["节日","Festivals","festival"],["怀旧","Nostalgia","oldies"],["宗教","Faith","gospel"]];
const za=[["祖鲁语","isiZulu"],["科萨语","isiXhosa"],["南非荷兰语","Afrikaans"],["英语","English"],["塞索托语","Sesotho"],["茨瓦纳语","Setswana"],["北索托语","Sepedi"],["聪加语","itsonga"],["文达语","Tshivenda"],["斯威士语","siSwati"],["南恩德贝莱语","isiNdebele"],["舞曲","Amapiano"],["传统音乐","Maskandi"],["福音","Gospel"]];
let chartToken=0,searchToken=0,queue=[],position=-1,localUrls=[];
function element(tag,text){const n=document.createElement(tag);if(text!==undefined)n.textContent=text;return n}
function button(text,action){const n=element("button",text);n.type="button";n.addEventListener("click",action);return n}
function safeUrl(value){try{const u=new URL(value);return u.protocol==="https:"&&!u.username&&!u.password?u.href:null}catch{return null}}
function link(text,url){const u=safeUrl(url);if(!u)return element("span",tr("无可用链接","No valid link"));const a=element("a",text);a.href=u;a.target="_blank";a.rel="noopener noreferrer";return a}
function row(parent,title,artist,actions){const r=element("div");r.className="item";const d=element("div");d.append(element("strong",title),element("p",artist));r.append(d,...actions);parent.append(r)}
function official(){return "https://music.apple.com/"+region+"/new"}
function render(){
document.documentElement.lang=lang==="zh"?"zh-CN":"en";$("language").value=lang;
for(const [id,zh,en] of [["brand","全球音乐","Global Music"],["regionLabel","国家 / 地区","Country / region"],["chart","热门100首","Top 100"],["official","官方音乐专区","Official music page"],["cultureTitle","语言与文化","Languages and cultures"],["sceneTitle","场景音乐","Music for every moment"],["searchTitle","音乐搜索","Music search"],["searchButton","搜索","Search"],["localTitle","本地音乐","Local music"],["feedback","用户反馈","Feedback"],["next","下一首","Next"]])$(id).textContent=tr(zh,en);
$("region").replaceChildren();for(const [code,zh,en] of countries){const o=element("option",tr(zh,en));o.value=code;$("region").append(o)}$("region").value=region;
$("official").href=official();$("culture").replaceChildren();$("scenes").replaceChildren();
for(const [zh,en] of region==="za"?za:region==="cn"?[["普通话","Mandarin"],["粤语","Cantonese"]]:[])$("culture").append(button(tr(zh,en),()=>discover(en)));
$("cultureNote").textContent=tr("关键词探索，不代表已核实语言榜单。","Keyword discovery, not verified language charts.");
for(const [zh,en,term] of modes)$("scenes").append(button(tr(zh,en),()=>{if(term===null){$("sceneNote").textContent=tr("商业公开播放需要相应许可，请选择已获授权本地音乐。","Public performance requires appropriate rights; use licensed local music.");$("localTitle").scrollIntoView()}else{if(en==="Driving")$("sceneNote").textContent=tr("停车后选择音乐。","Choose music while parked.");discover(term)}}));
$("query").placeholder=tr("歌曲、歌手或专辑","Songs, artists or albums");
}
async function getJson(url){const r=await fetch(url,{credentials:"omit",signal:AbortSignal.timeout(15000)});if(!r.ok)throw Error("HTTP "+r.status);return r.json()}
async function chart(){const token=++chartToken,code=region;$("tracks").replaceChildren();$("status").textContent=tr("加载榜单…","Loading chart…");try{const j=await getJson("https://rss.marketingtools.apple.com/api/v2/"+code+"/music/most-played/100/songs.json");if(token!==chartToken)return;const f=j.feed;if(!f||String(f.country).toLowerCase()!==code||!Array.isArray(f.results))throw Error("Invalid chart");$("status").textContent="Apple Music · "+f.results.length+"/100 · "+(f.updated||"")+" · "+tr("资料及官方播放链接","Metadata and official playback links");f.results.slice(0,100).forEach((t,i)=>row($("tracks"),(i+1)+". "+t.name,t.artistName,[link(tr("官方播放","Official playback"),t.url),button(tr("找可播放歌曲","Find tracks"),()=>discover(t.name,t.artistName))]));}catch(e){if(token===chartToken)$("status").textContent=tr("榜单不可用，请使用官方链接。","Chart unavailable; use the official link.")}}
const norm=s=>String(s||"").normalize("NFKC").toLowerCase().replace(/[^\p{L}\p{N}]/gu,"");
function matches(query,t,artist){const q=norm(query);return q&&(norm(t.title).includes(q)||norm(t.user?.name).includes(q))&&(!artist||norm(t.user?.name)===norm(artist))}
async function discover(term,artist){$("query").value=term;$("searchTitle").scrollIntoView();await search(term,artist)}
async function search(term,artist){const token=++searchToken;$("searchResults").replaceChildren();$("searchStatus").textContent=tr("搜索中…","Searching…");try{const j=await getJson("https://api.audius.co/v1/tracks/search?limit=50&query="+encodeURIComponent(term));if(token!==searchToken)return;const tracks=(j.data||[]).filter(t=>matches(term,t,artist)&&/^[A-Za-z0-9]+$/.test(t.id)&&!t.is_stream_gated&&!t.is_unlisted&&t.is_available!==false&&t.access?.stream!==false&&!(t.stream_conditions&&Object.keys(t.stream_conditions).length)).map(t=>({title:t.title,artist:t.user?.name||"",src:"https://api.audius.co/v1/tracks/"+t.id+"/stream"}));$("searchStatus").textContent="Audius · "+tracks.length+" · "+tr("匹配的公开曲目，播放待验证","Matching public tracks; playback not verified");tracks.forEach((t,i)=>row($("searchResults"),t.title,t.artist,[button(tr("播放","Play"),()=>play(tracks,i))]));}catch(e){if(token===searchToken)$("searchStatus").textContent=tr("搜索失败，或来源不支持浏览器访问。","Search failed or provider does not permit browser access.")}}
function play(list,i){if(!list[i])return;queue=list;position=i;const t=list[i];$("now").textContent=t.title+" · "+t.artist;$("audio").src=t.src;$("audio").play().catch(()=>{$("now").textContent=tr("无法播放，请重试：","Playback unavailable: ")+t.title})}
$("language").onchange=()=>{lang=$("language").value;save("gm-lang",lang);render();chart()};
$("region").onchange=()=>{region=$("region").value;save("gm-region",region);render();chart()};
$("chart").onclick=chart;$("searchForm").onsubmit=e=>{e.preventDefault();search($("query").value.trim())};
$("files").onchange=e=>{const list=Array.from(e.target.files).filter(f=>f.type.startsWith("audio/")||/\.(mp3|wav|ogg|m4a|flac)$/i.test(f.name)).map(f=>{const src=URL.createObjectURL(f);localUrls.push(src);return{title:f.name,artist:tr("本地","Local"),src}});$("local").replaceChildren();list.forEach((t,i)=>row($("local"),t.title,t.artist,[button(tr("播放","Play"),()=>play(list,i))]))};
$("next").onclick=()=>play(queue,position+1);$("audio").onended=()=>play(queue,position+1);
window.addEventListener("pagehide",()=>localUrls.forEach(u=>URL.revokeObjectURL(u)));
document.addEventListener("keydown",e=>{if(!["ArrowLeft","ArrowRight","ArrowUp","ArrowDown"].includes(e.key)||/^(INPUT|SELECT|AUDIO)$/.test(document.activeElement?.tagName))return;const nodes=Array.from(document.querySelectorAll("button,a[href],select,input")).filter(n=>!n.disabled&&n.getClientRects().length);const current=document.activeElement;if(!nodes.includes(current)){nodes[0]?.focus();return}const a=current.getBoundingClientRect();let best=null,score=Infinity;for(const n of nodes){if(n===current)continue;const b=n.getBoundingClientRect(),dx=b.x+b.width/2-a.x-a.width/2,dy=b.y+b.height/2-a.y-a.height/2;const primary=e.key==="ArrowRight"?dx:e.key==="ArrowLeft"?-dx:e.key==="ArrowDown"?dy:-dy;const secondary=e.key==="ArrowRight"||e.key==="ArrowLeft"?dy:dx;if(primary>1&&primary+Math.abs(secondary)*3<score){score=primary+Math.abs(secondary)*3;best=n}}if(best){e.preventDefault();best.focus()}});
render();chart();if("serviceWorker" in navigator&&location.protocol==="https:")navigator.serviceWorker.register("sw.js").catch(()=>{});

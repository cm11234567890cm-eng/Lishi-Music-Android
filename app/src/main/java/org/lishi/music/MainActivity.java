package org.lishi.music;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ContentUris;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.widget.ImageView;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import com.google.common.util.concurrent.ListenableFuture;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int OPEN_AUDIO = 21, OPEN_LYRICS = 22, AUDIO_PERMISSION = 23;
    private static final String RELEASES = "https://github.com/cm11234567890cm-eng/Lishi-Music-Android/releases";
    private final ExecutorService worker = Executors.newFixedThreadPool(4);
    private final ExecutorService artworkWorker = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayList<Track> shown = new ArrayList<>();
    private final ArrayList<Track> playbackQueue = new ArrayList<>();
    private final ArrayList<DownloadJob> downloads = new ArrayList<>();
    private ListenableFuture<MediaController> controllerFuture;
    private MediaController controller;
    private LibraryStore library;
    private EditText query;
    private TextView status, now;
    private ImageView artwork;
    private Uri displayedArtwork;
    private LinearLayout results;
    private Button toggle, repeat, shuffle;
    private String displayedGroup = "", lyricTarget = "", recordedMedia = "";
    private int requestNumber, pendingSources;

    private boolean english;
    private String region;
    private String tr(String zh, String en) { return english ? en : zh; }
    private android.content.SharedPreferences settings() {
        return getSharedPreferences("global_music_settings", MODE_PRIVATE);
    }
    private void chooseLanguage() {
        String[] labels = {"简体中文", "English"};
        new AlertDialog.Builder(this).setTitle(tr("界面语言", "App language"))
                .setSingleChoiceItems(labels, english ? 1 : 0, (dialog, index) -> {
                    settings().edit().putBoolean("english", index == 1).apply();
                    dialog.dismiss();
                    recreate();
                }).setNegativeButton(tr("取消", "Cancel"), null).show();
    }

    @Override public void onCreate(Bundle saved) {
        setTheme(android.R.style.Theme_Material_NoActionBar);
        super.onCreate(saved);
        english = settings().getBoolean("english", !java.util.Locale.getDefault().getLanguage().equals("zh"));
        region = settings().getString("region", "za");
        library = new LibraryStore(this);
        if (saved != null) lyricTarget = saved.getString("lyricTarget", "");
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(0);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(16), dp(12), dp(16), dp(8));
        LinearLayout header = new LinearLayout(this);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(org.lishi.music.R.drawable.gm_king_icon);
        logo.setContentDescription("Global Music");
        LinearLayout.LayoutParams logoSize = new LinearLayout.LayoutParams(dp(42),dp(42));
        logoSize.setMarginEnd(dp(8)); header.addView(logo,logoSize);
        TextView brand = text(tr("全球音乐", "Global Music"), 23);
        brand.setTextColor(GOLD);
        brand.setTypeface(null, android.graphics.Typeface.BOLD);
        header.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(button("中文 / EN", this::chooseLanguage));
        header.addView(button("⚙", this::showSettings));
        root.addView(header);
        LinearLayout searchBar = new LinearLayout(this);
        searchBar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        query = new EditText(this);
        query.setTextColor(INK);
        query.setHintTextColor(MUTED);
        query.setBackground(panel(SURFACE, 12));
        query.setPadding(dp(12), dp(10), dp(12), dp(10));
        query.setSingleLine(true);
        query.setHint(tr("搜索歌曲、歌手、专辑", "Search songs, artists, albums"));
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            runSearch();
            return true;
        });
        searchBar.addView(query, new LinearLayout.LayoutParams(0, -2, 1));
        searchBar.addView(button(tr("搜索", "Search"), this::runSearch));
        root.addView(searchBar);
        status = text("", 13);
        status.setTextColor(MUTED);
        root.addView(status);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(results);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout mini = new LinearLayout(this);
        mini.setOrientation(LinearLayout.VERTICAL);
        mini.setBackground(panel(SURFACE, 16));
        mini.setPadding(dp(8), dp(5), dp(8), dp(5));
        LinearLayout current = new LinearLayout(this);
        current.setGravity(android.view.Gravity.CENTER_VERTICAL);
        now = text(tr("尚未播放 · 点击打开播放器", "Not playing · Open player"), 14);
        now.setMaxLines(2);
        now.setEllipsize(android.text.TextUtils.TruncateAt.END);
        artwork = new ImageView(this);
        artwork.setContentDescription(tr("专辑封面", "Album artwork"));
        artwork.setVisibility(android.view.View.GONE);
        artwork.setScaleType(ImageView.ScaleType.CENTER_CROP);
        LinearLayout.LayoutParams cover = new LinearLayout.LayoutParams(dp(44), dp(44));
        cover.setMarginEnd(dp(8));
        current.addView(artwork, cover);
        current.addView(now, new LinearLayout.LayoutParams(0, -2, 1));
        now.setOnClickListener(v -> showPlayer());
        artwork.setOnClickListener(v -> showPlayer());
        toggle = button("▶", this::togglePlayback);
        current.addView(toggle);
        current.addView(button("⏭", () -> withPlayer(Player::seekToNext)));
        mini.addView(current);
        miniSeek = seekBar();
        mini.addView(miniSeek, new LinearLayout.LayoutParams(-1, dp(22)));
        root.addView(mini);
        // Navigation remains visible on every browsing screen.
        addRow(root, button(tr("⌂ 首页", "⌂ Home"), this::showHome),
                button(tr("榜单", "Charts"), this::showChartsHub),
                button(tr("场景", "Scenes"), this::showScenes),
                button(tr("我的", "Library"), this::showLibraryHub));
        repeat = button("", () -> withPlayer(p -> p.setRepeatMode((p.getRepeatMode() + 1) % 3)));
        shuffle = button("", () -> withPlayer(p -> p.setShuffleModeEnabled(!p.getShuffleModeEnabled())));
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 35) {
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                var padding = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                        | WindowInsets.Type.ime());
                v.setPadding(dp(16) + padding.left, dp(12) + padding.top,
                        dp(16) + padding.right, dp(8) + padding.bottom);
                return insets;
            });
            root.requestApplyInsets();
        }
        connect();
        showHome();
        handler.post(positionTick);
    }

    private static final int BG = 0xff100f15, SURFACE = 0xff211f2b, INK = 0xfff7f0e5,
            MUTED = 0xffbdb3bb, GOLD = 0xffefc36d, WINE = 0xff572333;
    private android.widget.SeekBar miniSeek;
    private boolean miniDragging;
    private android.graphics.drawable.GradientDrawable panel(int color, int radius) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private final Runnable positionTick = new Runnable() {
        @Override public void run() {
            if (isDestroyed()) return;
            if (miniSeek != null && !miniDragging) syncSeek(miniSeek);
            handler.postDelayed(this, 500);
        }
    };
    private void syncSeek(android.widget.SeekBar bar) {
        long duration = controller == null ? 0 : controller.getDuration();
        boolean valid = duration > 0 && controller.isCurrentMediaItemSeekable();
        bar.setEnabled(valid);
        bar.setMax(1000);
        bar.setProgress(valid ? (int)Math.max(0, Math.min(1000, controller.getCurrentPosition() * 1000.0 / duration)) : 0);
    }
    private android.widget.SeekBar seekBar() {
        android.widget.SeekBar bar = new android.widget.SeekBar(this);
        bar.setMax(1000);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(GOLD));
        bar.setThumbTintList(android.content.res.ColorStateList.valueOf(GOLD));
        bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar b, int value, boolean user) {}
            public void onStartTrackingTouch(android.widget.SeekBar b) { if (b == miniSeek) miniDragging = true; b.setTag(Boolean.TRUE); }
            public void onStopTrackingTouch(android.widget.SeekBar b) {
                if (controller != null && controller.getDuration() > 0 && controller.isCurrentMediaItemSeekable())
                    controller.seekTo((long)(controller.getDuration() * (b.getProgress() / 1000.0)));
                b.setTag(Boolean.FALSE); if (b == miniSeek) miniDragging = false;
            }
        });
        return bar;
    }
    private void togglePlayback() {
        withPlayer(p -> {
            if (p.isPlaying()) p.pause();
            else if (p.getMediaItemCount() > 0) {
                if (p.getPlaybackState() == Player.STATE_IDLE) p.prepare();
                if (p.getPlaybackState() == Player.STATE_ENDED) p.seekToDefaultPosition();
                p.play();
            } else toast(tr("请先选择歌曲", "Choose a track first"));
        });
    }
    private void runSearch() {
        ((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(query.getWindowToken(), 0);
        search();
    }
    private void clearPage(String title) {
        ++requestNumber; displayedGroup = ""; shown.clear(); results.removeAllViews(); status.setText(title);
    }
    private void section(String title) {
        TextView view = text(title, 20); view.setTypeface(null, android.graphics.Typeface.BOLD); results.addView(view);
    }
    private void tile(String title, String subtitle, Runnable action, int color) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(panel(color, 16));
        card.setPadding(dp(16), dp(12), dp(16), dp(12));
        TextView h = text(title, 20); h.setTypeface(null, android.graphics.Typeface.BOLD);
        TextView body = text(subtitle, 13); body.setTextColor(MUTED);
        card.addView(h); card.addView(body);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, dp(4), 0, dp(8));
        results.addView(card, lp);
        card.setOnClickListener(v -> action.run());
    }
    private void showHome() {
        clearPage(tr("发现 · 世界无界，音乐无疆", "Discover · Music without borders"));
        tile(tr("全球音乐榜", "World charts"), tr("国家和地区 · 官方榜单", "Countries and regions · Official charts"), this::showChartsHub, WINE);
        tile(tr("全球音乐电台","World radio"),tr("按国家和语言探索电台 · 个人收听","Explore stations by country and language · personal listening"),()->showRadio(region,""),SURFACE);
        addRow(results, button(tr("热门歌曲", "Trending"), this::showTrending),
                button(tr("场景音乐", "Scenes"), this::showScenes),
                button(tr("歌手专辑", "Artists"), this::showArtistDirectory));
        List<Track> history = library.tracks(LibraryStore.HISTORY);
        if (!history.isEmpty()) {
            section(tr("最近播放", "Recently played"));
            for (Track t : history.subList(0, Math.min(3, history.size()))) { shown.add(t); addTrackRow(t); }
        }
        section(tr("探索可播放音乐", "Discover playable music"));
        int request = requestNumber;
        worker.execute(() -> {
            List<Track> tracks = new ArrayList<>();
            try { tracks = Catalog.trending(); } catch (Exception ignored) {}
            if (tracks.isEmpty()) {
                try { tracks = Catalog.Source.COMMONS.search("piano"); } catch (Exception ignored) {}
            }
            List<Track> found = tracks;
            runOnUiThread(() -> {
                if (request != requestNumber || isDestroyed()) return;
                if (found.isEmpty()) {
                    tile(tr("暂时无法加载在线音乐", "Online music unavailable"),
                         tr("重试或播放手机内音乐", "Retry or play local music"), this::showHome, SURFACE);
                    addRow(results, button(tr("扫描本地", "Scan local"), this::requestScan),
                        button(tr("打开文件", "Open file"), this::pickAudio));
                } else for (Track t : found.subList(0, Math.min(12, found.size()))) {
                    if (shown.stream().noneMatch(x -> x.audio.equals(t.audio))) { shown.add(t); addTrackRow(t); }
                }
            });
        });
    }
    private void showRadio(String code, String language) {
        clearPage(tr("全球电台","World radio"));
        section(tr("可尝试直接收听 · 官方播放器预设","Try in-app listening · official player preset"));
        for (Track t : PublicSources.radioParadise()) {
            tile(t.title,tr("直播 · 非商用 · FLAC 高流量 · 不可下载","Live · personal listening · high-data FLAC · no download"),
                ()->playTrack(t,java.util.Collections.singletonList(t)),WINE);
        }
        addRow(results,button(tr("全球电台","All countries"),()->showRadio("","")),
            button(tr("当前地区","Current region"),()->showRadio(region,"")),
            button(tr("祖鲁语电台","Zulu radio"),()->showRadio("za","zulu")));
        addRow(results,button(tr("中国","China"),()->showRadio("cn","")),
            button(tr("南非","South Africa"),()->showRadio("za","")),
            button(tr("美国","USA"),()->showRadio("us","")));
        addRow(results,button(tr("科萨语","Xhosa"),()->showRadio("za","xhosa")),
            button("Afrikaans",()->showRadio("za","afrikaans")));
        section(tr("电台目录 · 外部官方收听","Station directory · external listening"));
        status.setText(tr("正在获取 Radio Browser 目录","Loading Radio Browser directory"));
        int request = requestNumber;
        worker.execute(()->{
            try {
                org.json.JSONArray rows=PublicSources.stations(code,language);
                runOnUiThread(()->{
                    if(request!=requestNumber||isDestroyed())return;
                    int count=0;
                    for(int i=0;i<rows.length();i++){
                        org.json.JSONObject r=rows.optJSONObject(i);if(r==null)continue;
                        String id=r.optString("stationuuid");
                        if(!id.matches("[0-9a-fA-F-]{36}"))continue;
                        String name=r.optString("name").trim();if(name.isEmpty())continue;
                        String subtitle=r.optString("country")+" · "+r.optString("language")+" · "+r.optString("tags");
                        tile(name,subtitle+" · "+tr("查看电台资料及收听方式","Station information and listening options"),
                            ()->open("https://www.radio-browser.info/history/"+id),SURFACE);
                        count++;
                    }
                    status.setText("Radio Browser · "+count+tr(" 个电台目录结果（不保证可播放）"," directory results (playback not guaranteed)"));
                    if(count==0)tile(tr("没有匹配电台","No matching stations"),tr("尝试全部地区","Try all countries"),()->showRadio("",""),SURFACE);
                });
            }catch(Exception e){runOnUiThread(()->{if(request!=requestNumber||isDestroyed())return;
                status.setText(tr("电台目录加载失败：","Station directory unavailable: ")+e.getClass().getSimpleName());
                tile(tr("重新加载","Retry"),"Radio Browser",()->showRadio(code,language),SURFACE);
            });}
        });
    }

    private void showChartsHub() {
        clearPage(tr("全球榜单 · 选择地区", "World charts · Choose region"));
        String[][] regions = {{"cn","中国","China"},{"za","南非","South Africa"},{"us","美国","USA"},
            {"gb","英国","UK"},{"jp","日本","Japan"},{"kr","韩国","South Korea"},
            {"in","印度","India"},{"br","巴西","Brazil"}};
        for (int i=0;i<regions.length;i+=2) {
            String[] a=regions[i], b=regions[i+1];
            addRow(results, button(tr(a[1],a[2]), () -> selectRegion(a[0])),
                button(tr(b[1],b[2]), () -> selectRegion(b[0])));
        }
        tile(tr("所有国家与地区", "All countries and regions"), tr("选择其他地区", "Choose another region"), this::chooseRegion, SURFACE);
        tile(tr("当前地区榜单", "Current region chart"), region.toUpperCase(java.util.Locale.ROOT), () -> showCountryChart(region), WINE);
        tile(tr("Audius 热门音乐", "Audius trending"), tr("独立的可播放音乐来源，不是国家榜单", "Separate playable source, not a national chart"), this::showTrending, SURFACE);
    }
    private void selectRegion(String code) {
        region = code; settings().edit().putString("region", region).apply(); showCountryChart(region);
    }
    private void showLibraryHub() {
        clearPage(tr("我的音乐", "My music"));
        tile(tr("收藏", "Favorites"), library.tracks(LibraryStore.FAVORITES).size() + tr(" 首", " tracks"),
            () -> render(tr("收藏", "Favorites"), library.tracks(LibraryStore.FAVORITES), LibraryStore.FAVORITES), WINE);
        tile(tr("播放历史", "History"), library.tracks(LibraryStore.HISTORY).size() + tr(" 首", " tracks"),
            () -> render(tr("播放历史", "History"), library.tracks(LibraryStore.HISTORY), LibraryStore.HISTORY), SURFACE);
        addRow(results, button(tr("扫描本地", "Scan local"), this::requestScan), button(tr("打开文件", "Open file"), this::pickAudio));
        addRow(results, button(tr("下载管理", "Downloads"), this::showDownloads), button(tr("新建歌单", "New playlist"), () -> newPlaylist(null)));
        tile(tr("音源管理","Music sources"),tr("本地音乐、社区音源、全球电台","Local music, community sources, world radio"),this::showSourceCenter,SURFACE);
        section(tr("我的歌单", "My playlists"));
        for (String name : library.playlists()) tile(name, library.tracks(name).size() + tr(" 首", " tracks"), () -> render(name, library.tracks(name), name), SURFACE);
    }
    private void showSourceCenter() {
        clearPage(tr("音源管理中心","Music source center"));
        tile(tr("本地音乐","Local audio"),tr("只在本机使用","On this device"),this::pickAudio,WINE);
        tile(tr("贡献公开音源","Contribute public sources"),tr("经审核后接入","Reviewed before integration"),this::showSourceContribution,SURFACE);
        tile(tr("全球电台","World radio"),"Radio Browser · Radio Paradise",()->showRadio(region,""),SURFACE);
        tile(tr("当前内置歌曲来源","Built-in music providers"),"Audius · Wikimedia Commons · Openverse · Internet Archive",()->{
            new AlertDialog.Builder(this).setMessage(tr("只播放来源允许的内容。新增接口需审核并随版本更新。","Only permitted content is played. New providers require review and an app update.")).setPositiveButton("OK",null).show();
        },SURFACE);
        tile(tr("报告失效或版权问题","Report unavailable source or rights issue"),tr("公开 GitHub 反馈","Public GitHub feedback"),this::showFeedback,SURFACE);
    }

    private void showSettings() {
        clearPage(tr("设置与帮助", "Settings and help"));
        addRow(results, button(tr("界面语言", "Language"), this::chooseLanguage), button(tr("选择地区", "Region"), this::chooseRegion));
        addRow(results, button(tr("检查更新", "Updates"), () -> open(RELEASES)), button(tr("用户反馈", "Feedback"), this::showFeedback));
        tile(tr("音源管理中心","Music source center"),tr("内置及社区来源","Built-in and community sources"),this::showSourceCenter,WINE);
        tile(tr("贡献公开音源", "Contribute music sources"), tr("推荐授权平台、公开接口、电台或原创音乐", "Suggest authorized platforms, APIs, radio or original music"),
            this::showSourceContribution, WINE);
        tile(tr("音源与授权", "Sources and rights"), "Audius · Wikimedia Commons · Openverse · Internet Archive · Radio Browser", () ->
            new AlertDialog.Builder(this).setMessage(tr("只播放来源允许访问的内容；仅下载明确授权的文件。榜单资料不等于完整播放授权。", "Playback and downloads respect source permissions. Chart metadata is not playback authorization.")).setPositiveButton(tr("关闭", "Close"), null).show(), SURFACE);
    }
    private String clock(long ms) {
        if (ms < 0) return "--:--"; long seconds = ms/1000;
        return String.format(java.util.Locale.ROOT, "%d:%02d", seconds/60, seconds%60);
    }
    private Track activeTrack() {
        if (controller == null || controller.getCurrentMediaItem() == null) return null;
        String id = controller.getCurrentMediaItem().mediaId;
        for (Track t : playbackQueue) if (t.audio.equals(id)) return t;
        return null;
    }
    private void showQueue() {
        if (controller == null || controller.getMediaItemCount() == 0) { toast(tr("播放队列为空", "Queue is empty")); return; }
        String[] labels = new String[controller.getMediaItemCount()];
        for (int i=0;i<labels.length;i++) labels[i] = String.valueOf(controller.getMediaItemAt(i).mediaMetadata.title);
        new AlertDialog.Builder(this).setTitle(tr("播放队列", "Play queue")).setSingleChoiceItems(labels, controller.getCurrentMediaItemIndex(), (d,i) -> {
            controller.seekToDefaultPosition(i); controller.prepare(); controller.play(); d.dismiss();
        }).setNegativeButton(tr("关闭", "Close"), null).show();
    }
    private void showPlayer() {
        LinearLayout page = new LinearLayout(this); page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20),dp(12),dp(20),dp(12)); page.setBackgroundColor(BG);
        ImageView large = new ImageView(this); large.setScaleType(ImageView.ScaleType.CENTER_CROP);
        large.setBackground(panel(WINE, 20)); large.setImageResource(org.lishi.music.R.drawable.gm_king_icon);
        page.addView(large, new LinearLayout.LayoutParams(-1,dp(220)));
        TextView song = text("",22); song.setTypeface(null, android.graphics.Typeface.BOLD); page.addView(song);
        TextView artist = text("",15); artist.setTextColor(MUTED); page.addView(artist);
        android.widget.SeekBar progress = seekBar(); page.addView(progress);
        TextView time = text("",13); page.addView(time);
        Button play = button("▶",this::togglePlayback);
        addRow(page,button("⏮",()->withPlayer(Player::seekToPrevious)),play,button("⏭",()->withPlayer(Player::seekToNext)));
        Button random = button("",()->withPlayer(p->p.setShuffleModeEnabled(!p.getShuffleModeEnabled())));
        Button loop = button("",()->withPlayer(p->p.setRepeatMode((p.getRepeatMode()+1)%3)));
        addRow(page,random,loop,button(tr("队列","Queue"),this::showQueue));
        addRow(page,button(tr("歌词","Lyrics"),this::showLyrics),button(tr("收藏","Favorite"),()->{
            Track t=activeTrack(); if(t!=null){library.add(LibraryStore.FAVORITES,t);toast(tr("已收藏","Saved"));}
        }),button(tr("更多","More"),()->{Track t=activeTrack();if(t!=null)trackOptions(t);}));
        ScrollView scroll = new ScrollView(this);scroll.addView(page);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(tr("正在播放","Now playing")).setView(scroll)
            .setPositiveButton(tr("关闭","Close"),null).create();
        dialog.show();
        Runnable update = new Runnable(){
            @Override public void run(){
                if(!dialog.isShowing()||isDestroyed())return;
                MediaItem item=controller==null?null:controller.getCurrentMediaItem();
                song.setText(item==null?tr("尚未播放","Not playing"):item.mediaMetadata.title);
                artist.setText(item==null?"":item.mediaMetadata.artist);
                if(artwork.getDrawable()!=null)large.setImageDrawable(artwork.getDrawable());
                else large.setImageResource(org.lishi.music.R.drawable.gm_king_icon);
                if(!Boolean.TRUE.equals(progress.getTag()))syncSeek(progress);
                time.setText(controller==null?"--:--":clock(controller.getCurrentPosition())+" / "+clock(controller.getDuration()));
                play.setText(controller!=null&&controller.isPlaying()?"⏸":"▶");
                random.setText(shuffle.getText());loop.setText(repeat.getText());
                handler.postDelayed(this,350);
            }
        };update.run();
    }

    private void connect() {
        var token = new SessionToken(this, new android.content.ComponentName(this, PlaybackService.class));
        controllerFuture = new MediaController.Builder(this, token).buildAsync();
        controllerFuture.addListener(() -> {
            if (isDestroyed()) return;
            try {
                controller = controllerFuture.get();
                controller.addListener(new Player.Listener() {
                    @Override public void onEvents(Player player, Player.Events events) { updatePlayback(); }

                    @Override public void onPlayerError(PlaybackException error) {
                        if (!tryAlternate()) now.setText(tr("播放失败，请检查网络或试播其他结果（", "Playback failed; check your connection (")
                                + error.getErrorCodeName() + tr("）", ")"));
                    }
                });
                updatePlayback();
            } catch (Exception e) {
                now.setText(tr("播放器连接失败", "Player connection failed"));
            }
        }, getMainExecutorCompat());
    }

    private java.util.concurrent.Executor getMainExecutorCompat() { return this::runOnUiThread; }

    private void withPlayer(java.util.function.Consumer<MediaController> action) {
        if (controller == null) toast(tr("播放器正在连接", "Connecting player"));
        else action.accept(controller);
    }

    private void updatePlayback() {
        MediaItem item = controller.getCurrentMediaItem();
        toggle.setText(controller.isPlaying() ? "⏸" : "▶");
        shuffle.setText(controller.getShuffleModeEnabled() ? tr("随机开", "Shuffle on") : tr("随机关", "Shuffle off"));
        repeat.setText(switch (controller.getRepeatMode()) {
            case Player.REPEAT_MODE_ONE -> tr("单曲循环", "Repeat one");
            case Player.REPEAT_MODE_ALL -> tr("列表循环", "Repeat all");
            case Player.REPEAT_MODE_OFF -> tr("顺序", "In order");
            default -> tr("顺序", "In order");
        });
        updateArtwork(item == null ? null : item.mediaMetadata.artworkUri);
        if (controller.getPlayerError() != null) return;
        if (item == null) {
            now.setText(tr("尚未播放", "Not playing"));
            return;
        }
        String state = controller.getPlaybackState() == Player.STATE_BUFFERING ? tr("载入中", "Buffering")
                : controller.isPlaying() ? tr("正在播放", "Playing")
                : controller.getPlaybackState() == Player.STATE_ENDED ? tr("已播完", "Finished") : tr("已暂停", "Paused");
        now.setText(state + " · " + item.mediaMetadata.title + " · " + item.mediaMetadata.artist);
        if (controller.isPlaying() && !item.mediaId.equals(recordedMedia)) {
            recordedMedia = item.mediaId;
            playbackQueue.stream().filter(t -> t.audio.equals(item.mediaId)).findFirst()
                    .ifPresent(t -> library.add(LibraryStore.HISTORY, t));
        }
    }

    private void updateArtwork(Uri uri) {
        if (java.util.Objects.equals(uri, displayedArtwork)) return;
        displayedArtwork = uri;
        artwork.setImageDrawable(null);
        artwork.setVisibility(android.view.View.GONE);
        if (uri == null || !Track.https(uri.toString())) return;
        artworkWorker.execute(() -> {
            Bitmap bitmap = loadArtwork(uri);
            runOnUiThread(() -> {
                if (bitmap == null || isDestroyed() || !uri.equals(displayedArtwork)) return;
                artwork.setImageBitmap(bitmap);
                artwork.setVisibility(android.view.View.VISIBLE);
            });
        });
    }

    private Bitmap loadArtwork(Uri uri) {
        java.net.HttpURLConnection connection = null;
        try {
            connection = (java.net.HttpURLConnection) new java.net.URL(uri.toString()).openConnection();
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            connection.setInstanceFollowRedirects(false);
            if (connection.getResponseCode() != 200) return null;
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                int count;
                while ((count = input.read(chunk)) != -1) {
                    if (buffer.size() + count > 1048576) return null;
                    buffer.write(chunk, 0, count);
                }
                byte[] image = buffer.toByteArray();
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(image, 0, image.length, options);
                if (options.outWidth <= 0 || options.outHeight <= 0) return null;
                options.inSampleSize = 1;
                while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 256)
                    options.inSampleSize *= 2;
                options.inJustDecodeBounds = false;
                return BitmapFactory.decodeByteArray(image, 0, image.length, options);
            }
        } catch (java.io.IOException e) {
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private void search() { search(""); }
    private void search(String expectedArtist) {
        String word = query.getText().toString().trim();
        if (word.isEmpty()) { toast(tr("请输入搜索词", "Enter a search term")); return; }
        if (word.equalsIgnoreCase("isiZulu") || word.equalsIgnoreCase("Zulu") || word.equals("祖鲁语")) { showLanguageDiscovery("isiZulu"); return; }
        int request = ++requestNumber;
        displayedGroup = "";
        shown.clear();
        results.removeAllViews();
        if (expectedArtist.isEmpty()) addCatalogSearch(word, request);
        Catalog.Source[] sources = Catalog.Source.values();
        pendingSources = sources.length;
        status.setText(tr("正在搜索 ", "Searching ") + pendingSources + tr(" 项…", " sources…"));
        ArrayList<String> reports = new ArrayList<>();
        for (Catalog.Source source : sources) {
            worker.execute(() -> {
                List<Track> tracks;
                String report;
                try {
                    tracks = source.search(word);
                    report = source.label + " " + tracks.size() + tr(" 首", " tracks");
                } catch (Exception ex) {
                    tracks = java.util.Collections.emptyList();
                    report = source.label + "：" + (ex.getMessage() == null ?
                            ex.getClass().getSimpleName() : ex.getMessage());
                }
                List<Track> received = tracks;
                String summary = report;
                runOnUiThread(() -> {
                    if (request != requestNumber || isDestroyed()) return;
                    reports.add(summary);
                    pendingSources--;
                    for (Track track : received) {
                        if (!expectedArtist.isEmpty() && !SearchMatch.sameArtist(expectedArtist, track.creator)) continue;
                        if (shown.stream().noneMatch(t -> t.audio.equals(track.audio))) {
                            shown.add(track);
                            addTrackRow(track);
                        }
                    }
                    status.setText((pendingSources == 0 ? (shown.isEmpty() ? tr("没有匹配的可播放歌曲，可查歌手 / 专辑资料", "No playable matches. Browse artist or album details.") : tr("共 ", "Found ") + shown.size() + tr(" 首匹配歌曲", " matching tracks")) : tr("继续搜索中", "Searching…"))
                            + "\n" + String.join(" · ", reports));
                    if (pendingSources == 0 && shown.isEmpty()) {
                        tile(tr("查看歌手与专辑资料","Browse artist and album metadata"),tr("不保证完整播放授权","Playback availability not guaranteed"),this::showArtistDirectory,SURFACE);
                        tile(tr("重试搜索","Retry search"),word,this::runSearch,WINE);
                        tile(tr("浏览其他可播放音乐","Discover other playable music"),tr("独立音源","Independent sources"),this::showHome,SURFACE);
                    }
                });
            });
        }
    }

    private static String knownArtist(String name) {
        String key=SearchMatch.normalize(name);
        if(java.util.Arrays.asList("刘德华","劉德華","andylau","lautakwah").contains(key)) return "f738bc44-5806-4013-aee4-5469c0c2ec30";
        if(java.util.Arrays.asList("张学友","張學友","jackycheung","cheunghokyau").contains(key)) return "a2cab261-63cc-4ccf-8023-6b6e8588bb62";
        if(key.equals("busimhlongo"))return "dc37528a-4dad-40c9-9cf2-e36ba326606d";
        return "";
    }

    private void addCatalogSearch(String word, int request) {
        String id=knownArtist(word);
        LinearLayout directory=new LinearLayout(this);
        directory.setOrientation(LinearLayout.VERTICAL);
        results.addView(directory);
        TextView message=text(tr("正在查询歌曲资料…","Finding song metadata…"),13);
        directory.addView(message);
        if(!id.isEmpty()) {
            addRow(directory,button(tr("全部歌曲资料","All recordings"),()->showRecordings(id,"",word,0)),
                button(tr("历年专辑","Albums"),()->showArtistAlbums(id,word,0)));
        }
        worker.execute(()->{
            try {
                org.json.JSONArray rows=Catalog.recordings(id,"",word,0);
                runOnUiThread(()->{
                    if(request!=requestNumber||isDestroyed())return;
                    message.setText(tr("MusicBrainz 歌曲资料 · 非内置音源","MusicBrainz song metadata · not in-app audio"));
                    int count=0;
                    for(int i=0;i<rows.length()&&count<5;i++){
                        org.json.JSONObject r=rows.optJSONObject(i);
                        if(r==null||r.optString("title").isEmpty())continue;
                        if(id.isEmpty()&&!SearchMatch.normalize(r.optString("title")).contains(SearchMatch.normalize(word)))continue;
                        addRecordingRow(directory,r,id.isEmpty()?"":word);
                        count++;
                    }
                    if(count==0)message.setText(tr("暂无精确歌曲资料 · 可查看歌手","No exact recording metadata · browse artists"));
                    addRow(directory,button(tr("更多歌曲资料","More recordings"),()->showRecordings(id,"",word,0)),
                        button(tr("查找歌手","Find artist"),this::showArtistDirectory));
                });
            }catch(Exception e){runOnUiThread(()->{
                if(request==requestNumber&&!isDestroyed())message.setText(tr("资料查询暂不可用","Metadata unavailable")+" · "+e.getClass().getSimpleName());
            });}
        });
    }

    private String recordingArtist(org.json.JSONObject r,String fallback) {
        org.json.JSONArray credits=r.optJSONArray("artist-credit");
        if(credits==null)return fallback;
        StringBuilder s=new StringBuilder();
        for(int i=0;i<credits.length();i++){
            org.json.JSONObject credit=credits.optJSONObject(i);
            if(credit!=null)s.append(credit.optString("name")).append(credit.optString("joinphrase"));
        }
        return s.length()==0?fallback:s.toString();
    }

    private void addRecordingRow(LinearLayout parent,org.json.JSONObject r,String fallback) {
        String title=r.optString("title"), artist=recordingArtist(r,fallback), id=r.optString("id");
        TextView info=text(title+" · "+artist,16);
        parent.addView(info);
        addRow(parent,button(tr("查找完整音源","Find full audio"),()->{query.setText(title);search(artist);}),
            button(tr("官方平台搜索","Search music platform"),()->open("https://music.apple.com/"+region+"/search?term="+Uri.encode(artist+" "+title))));
        if(id.matches("[0-9a-fA-F-]{36}")) info.setOnClickListener(v->open("https://musicbrainz.org/recording/"+id));
    }

    private void showRecordings(String artistId,String group,String title,int offset) {
        clearPage(title+tr(" · 歌曲资料（非播放清单）"," · Recordings (metadata only)"));
        if(!artistId.isEmpty())results.addView(button(tr("查看专辑","Albums"),()->showArtistAlbums(artistId,title,0)));
        int request=requestNumber;
        worker.execute(()->{
            try {
                org.json.JSONArray rows=Catalog.recordings(artistId,group,title,offset);
                runOnUiThread(()->{
                    if(request!=requestNumber||isDestroyed())return;
                    int count=0;
                    for(int i=0;i<rows.length();i++){
                        org.json.JSONObject r=rows.optJSONObject(i);
                        if(r==null||r.optString("title").isEmpty())continue;
                        if(artistId.isEmpty()&&group.isEmpty()&&!SearchMatch.normalize(r.optString("title")).contains(SearchMatch.normalize(title)))continue;
                        addRecordingRow(results,r,artistId.isEmpty()?"":title);count++;
                    }
                    status.setText(title+" · MusicBrainz · "+count+tr(" 条资料，不保证完整播放"," records, full playback not guaranteed"));
                    if(offset>0)results.addView(button(tr("上一页","Previous page"),()->showRecordings(artistId,group,title,offset-50)));
                    if(rows.length()==50&&offset<10000)results.addView(button(tr("下一页","Next page"),()->showRecordings(artistId,group,title,offset+50)));
                });
            }catch(Exception e){runOnUiThread(()->{if(request==requestNumber&&!isDestroyed())status.setText(tr("歌曲资料加载失败","Recording lookup failed")+" · "+e.getClass().getSimpleName());});}
        });
    }

    private void showSourceContribution() {
        new AlertDialog.Builder(this)
                .setTitle(tr("社区音源贡献", "Community music sources"))
                .setMessage(tr("提交官网、授权说明、国家、语言与音乐分类。审核通过后才会接入；请勿公开私人链接、密码、令牌或未经授权的音乐文件。",
                        "Submit an official source, permission evidence, country, language and genre. Sources are enabled only after review. Never post private links, credentials, tokens or unauthorized audio files."))
                .setPositiveButton(tr("提交公开音源", "Submit public source"), (d,w) ->
                    open("https://github.com/cm11234567890cm-eng/Lishi-Music-Android/issues/new?template=music_source.md"))
                .setNeutralButton(tr("查看贡献说明", "Contribution guide"), (d,w) ->
                    open("https://github.com/cm11234567890cm-eng/Lishi-Music-Android/blob/dev/v0.3-search-quality/docs/SOURCE-CONTRIBUTIONS.md"))
                .setNegativeButton(tr("取消", "Cancel"), null).show();
    }

    private void showFeedback() {
        new AlertDialog.Builder(this).setTitle(tr("全球音乐 · 用户反馈", "Global Music · Feedback"))
                .setMessage(tr("欢迎报告错误、建议新功能、申请语言及地区音乐。GitHub Issues 为公开内容，请勿提交密码、私人资料或受版权保护的文件。",
                        "Report bugs, suggest features, or request languages and regions. GitHub issues are public; do not include passwords, personal information or copyrighted files."))
                .setPositiveButton(tr("提交反馈", "Submit feedback"), (d, w) ->
                        open("https://github.com/cm11234567890cm-eng/Lishi-Music-Android/issues/new/choose"))
                .setNeutralButton(tr("查看已有建议", "Browse suggestions"), (d, w) ->
                        open("https://github.com/cm11234567890cm-eng/Lishi-Music-Android/issues"))
                .setNegativeButton(tr("关闭", "Close"), null).show();
    }

    private void showScenes() {
        ++requestNumber;
        displayedGroup = "";
        shown.clear();
        results.removeAllViews();
        status.setText(tr("场景音乐 · 选择使用环境", "Music for every moment · Choose an activity"));
        String[][] modes = {
            {"驾驶", "Driving", "road trip", "acoustic"},
            {"家庭", "Home", "acoustic", "piano"},
            {"商业", "Business", "", ""},
            {"派对", "Party", "dance", "house"},
            {"运动", "Workout", "workout", "electronic"},
            {"放松", "Relax", "ambient", "meditation"},
            {"学习与工作", "Focus", "instrumental", "lofi"},
            {"餐饮", "Dining", "jazz", "acoustic"},
            {"儿童", "Children", "children", "nursery rhyme"},
            {"节日", "Festivals", "Christmas", "festival"},
            {"怀旧", "Nostalgia", "oldies", "retro"},
            {"宗教", "Faith", "gospel", "hymn"}
        };
        for (int i = 0; i < modes.length; i += 2) {
            String[] a = modes[i];
            String[] b = modes[i + 1];
            addRow(results, button(tr(a[0], a[1]), () -> showScene(a)),
                    button(tr(b[0], b[1]), () -> showScene(b)));
        }
        results.addView(button(tr("返回地区榜单", "Back to regional chart"), () -> showCountryChart(region)));
    }

    private void saveScene(String[] mode) {
        if(shown.isEmpty()){toast(tr("没有可保存歌曲","No tracks to save"));return;}
        ArrayList<Track> snapshot=new ArrayList<>(shown);
        EditText name=new EditText(this);name.setSingleLine(true);name.setText(tr(mode[0],mode[1]));
        new AlertDialog.Builder(this).setTitle(tr("保存场景歌单","Save scene playlist")).setView(name)
            .setNegativeButton(tr("取消","Cancel"),null).setPositiveButton(tr("保存","Save"),(d,w)->{
                String n=name.getText().toString().trim();
                if(!library.create(n)){toast(tr("名称为空或已经存在","Empty or existing name"));return;}
                for(Track t:snapshot)library.add(n,t);
                toast(tr("已保存歌单","Playlist saved"));
            }).show();
    }

    private void showScene(String[] mode) {
        ++requestNumber;
        displayedGroup = "";
        shown.clear();
        results.removeAllViews();
        status.setText(tr(mode[0], mode[1]) + tr(" · 场景探索", " · Scene discovery"));
        results.addView(button(tr("返回场景", "Back to scenes"), this::showScenes));
        if (mode[1].equals("Business") || mode[1].equals("Dining")) {
            results.addView(text(tr("营业场所须确认公开播放许可；个人播放许可不等于商业许可。仅选择你有权公开播放的本地文件。",
                    "Public performance requires appropriate permission. Personal listening access is not a business license. Use only local files you are authorized to play publicly."), 16));
            results.addView(button(tr("选择已获授权的本地文件", "Choose licensed local file"), this::pickAudio));
            results.addView(button(tr("浏览本地音乐（自行核实许可）", "Browse local music (verify rights)"), this::requestScan));
            return;
        }
        if (mode[1].equals("Driving")) {
            results.addView(text(tr("请停车后选歌，驾驶中使用车载或系统媒体控件。", "Choose music while parked. Use vehicle or system media controls when driving."), 14));
            Button play = button(tr("播放 / 暂停", "Play / pause"), () -> withPlayer(p -> {
                if (p.isPlaying()) p.pause();
                else if (p.getMediaItemCount() > 0) p.play();
            }));
            play.setMinHeight(dp(64));
            results.addView(play);
            Button next = button(tr("下一首", "Next"), () -> withPlayer(Player::seekToNext));
            next.setMinHeight(dp(64));
            results.addView(next);
        }
        if (mode[1].equals("Children")) {
            results.addView(text(tr("尚无可靠内容分级，请家长先试听。","Content ratings are not verified; parents should review tracks first."),14));
            results.addView(button(tr("选择本地儿歌","Choose local children's music"),this::pickAudio));
            return;
        }
        String[] genres = switch(mode[1]) {
            case "Driving" -> new String[]{"Pop","Rock","Country"};
            case "Home" -> new String[]{"Acoustic","Jazz"};
            case "Party" -> new String[]{"House","Disco"};
            case "Workout" -> new String[]{"Electronic","Techno"};
            case "Relax" -> new String[]{"Ambient","Classical"};
            case "Focus" -> new String[]{"Lo-Fi","Classical"};
            case "Nostalgia" -> new String[]{"Blues","R&B/Soul"};
            case "Faith" -> new String[]{"Devotional"};
            default -> new String[]{};
        };
        if(genres.length>0){
            results.addView(text(tr("按音乐风格自动加载候选歌单 · Audius 来源，不保证场景适合性","Auto-loaded genre picks · Audius, not verified for every setting"),14));
            addRow(results,button(tr("播放全部","Play all"),()->{if(shown.isEmpty())toast(tr("歌单尚未加载","Playlist not loaded"));else playTrack(shown.get(0),shown);}),
                button(tr("保存歌单","Save playlist"),()->saveScene(mode)));
            int request=requestNumber;
            worker.execute(()->{
                ArrayList<Track> tracks=new ArrayList<>();
                for(String genre:genres){
                    try{for(Track t:Catalog.genreTracks(genre))if(tracks.stream().noneMatch(x->x.audio.equals(t.audio))&&tracks.size()<40)tracks.add(t);}catch(Exception ignored){}
                }
                runOnUiThread(()->{
                    if(request!=requestNumber||isDestroyed())return;
                    status.setText(tr(mode[0],mode[1])+" · Audius · "+tracks.size()+tr(" 首候选"," candidates"));
                    for(Track t:tracks){shown.add(t);addTrackRow(t);}
                    if(tracks.isEmpty())tile(tr("暂时没有可用歌单","No playlist available"),tr("重试","Retry"),()->showScene(mode),WINE);
                });
            });
        }else {
            results.addView(text(tr("节日音乐尚无经核实的自动歌单","No verified automatic festival playlist yet"),14));
            for(int i=2;i<mode.length;i++){String term=mode[i];results.addView(button(term,()->{query.setText(term);runSearch();}));}
        }
        results.addView(button(tr("我的音乐库", "My library"), this::showLibraryHub));
    }

    private void chooseRegion() {
        String[] codes = java.util.Locale.getISOCountries();
        java.util.Locale locale = english ? java.util.Locale.ENGLISH : java.util.Locale.SIMPLIFIED_CHINESE;
        java.util.Arrays.sort(codes, java.util.Comparator.comparing(code ->
                new java.util.Locale("", code).getDisplayCountry(locale)));
        String[] names = new String[codes.length];
        for (int i = 0; i < codes.length; i++)
            names[i] = new java.util.Locale("", codes[i]).getDisplayCountry(locale) + " (" + codes[i] + ")";
        new AlertDialog.Builder(this).setTitle(tr("选择国家或地区", "Select a country or region"))
                .setItems(names, (dialog, index) -> {
                    region = codes[index].toLowerCase(java.util.Locale.ROOT);
                    settings().edit().putString("region", region).apply();
                    showCountryChart(region);
                }).setNegativeButton(tr("取消", "Cancel"), null).show();
    }

    private String chartPage(String code) {
        return switch (code) {
            case "us" -> "https://music.apple.com/us/playlist/top-100-usa/pl.606afcbb70264d2eb2b51d8dbcfa6a12";
            case "za" -> "https://music.apple.com/za/playlist/top-100-south-africa/pl.447bd05172824b89bd745628f7f54c18";
            case "cn" -> "https://music.apple.com/cn/playlist/pl.939cf56e73c44970b81fd9648f859223";
            case "jp" -> "https://music.apple.com/jp/playlist/top-100-japan/pl.043a2c9876114d95a4659988497567be";
            default -> "https://music.apple.com/" + code + "/new";
        };
    }

    private void addSouthAfricaSections() {
        results.addView(text(tr("南非音乐 · 按语言和文化探索", "South Africa · Languages and cultures"), 20));
        String[][] languages = {
            {"祖鲁语", "isiZulu"}, {"科萨语", "isiXhosa"}, {"南非荷兰语", "Afrikaans"},
            {"英语", "English"}, {"塞索托语", "Sesotho"}, {"茨瓦纳语", "Setswana"},
            {"北索托语", "Sepedi"}, {"聪加语", "Xitsonga"}, {"文达语", "Tshivenda"},
            {"斯威士语", "siSwati"}, {"南恩德贝莱语", "isiNdebele"}
        };
        for (int i = 0; i < languages.length; i += 2) {
            String[] a = languages[i];
            Button first = button(tr(a[0], a[1]), () -> showLanguageDiscovery(a[1]));
            if (i + 1 < languages.length) {
                String[] b = languages[i + 1];
                addRow(results, first, button(tr(b[0], b[1]), () -> showLanguageDiscovery(b[1])));
            } else addRow(results, first);
        }
        results.addView(text(tr("精选歌单 · 官方外部播放", "Curated playlists · external playback"), 18));
        addRow(results,
                button("Afrikaanse Treffers", () -> open("https://music.apple.com/za/playlist/afrikaanse-treffers/pl.d53562a8140e48169fb85dcebe61b1b0")),
                button("Maskandi Hits", () -> open("https://music.apple.com/za/playlist/maskandi-hits/pl.1b3f12458535471d97fc6891a7487b07")));
        addRow(results,
                button("Amapiano Lifestyle", () -> open("https://music.apple.com/us/playlist/amapiano-lifestyle/pl.c636d9c5362c49da8e3eb3834ebb0924")),
                button("Mzansi Gospel", () -> open("https://music.apple.com/za/playlist/mzansi-gospel/pl.8331724dbff7470b998d3f3efb4f151f")));
        results.addView(button(tr("更多南非风格榜单（Frequency）", "More SA genre charts (Frequency)"),
                () -> open("https://freq.co.za/charts/")));
        results.addView(text(tr("南非 Top 100 · Apple Music", "South Africa Top 100 · Apple Music"), 20));
    }

    private void showLanguageDiscovery(String language) {
        ++requestNumber;
        displayedGroup = "";
        shown.clear();
        results.removeAllViews();
        status.setText(language + tr(" · 语言探索（非已核实语言排行榜）", " · Language discovery (not a verified language chart)"));
        results.addView(button(tr("返回南非音乐", "Back to South Africa"), () -> showCountryChart("za")));
        if (language.equals("Afrikaans")) {
            results.addView(button("Apple Music Afrikaans", () -> open("https://music.apple.com/za/curator/apple-music-afrikaans/982300891")));
        } else if (language.equals("isiZulu")) {
            tile(tr("祖鲁传统风格：Maskandi 热门歌单","Maskandi Hits"),tr("Apple Music 官方歌单 · 外部播放","Apple Music playlist · External playback"),
                () -> open("https://music.apple.com/za/playlist/maskandi-hits/pl.1b3f12458535471d97fc6891a7487b07"),WINE);
            tile(tr("Maskandi 经典歌单","Maskandi Essentials"),tr("Apple Music 官方歌单 · 外部播放","Apple Music playlist · External playback"),
                () -> open("https://music.apple.com/za/playlist/maskandi-essentials/pl.4fe0473b939e4e5e884c9fcc4db57d0f"),SURFACE);
            tile(tr("祖鲁语电台目录","Zulu radio directory"),"Radio Browser",()->showRadio("za","zulu"),SURFACE);
            section(tr("Maskandi 代表音乐人","Maskandi artist discovery"));
            results.addView(text(tr("来自 Apple Music 的 Maskandi & Mbaqanga 专区；不代表每首歌曲均为祖鲁语。","Artists from Apple Music Maskandi & Mbaqanga; song languages may vary."),13));
            for(String artist:new String[]{"Khuzani","Mthandeni SK","Phuzekhemisi","Busi Mhlongo","Shwi no Mtekhala","Bhekumuzi Luthuli"}){
                addRow(results,button(artist,()->{query.setText(artist);showArtistDirectory();}),
                    button(tr("官方音乐搜索","Official music search"),()->open("https://music.apple.com/za/search?term="+Uri.encode(artist))));
            }
            tile("Ukhozi FM",tr("SABC 祖鲁语广播 · 音乐及节目 · 外部收听","SABC isiZulu radio · Music and talk · External listening"),
                () -> open("https://sabc-plus.com/radio/332/Ukhozi-FM"),SURFACE);
            tile(tr("探索 Maskandi 可播放曲目","Discover playable Maskandi tracks"),tr("关键词候选，不是语言认证","Keyword candidates, not verified language labels"),
                () -> { query.setText("Maskandi"); runSearch(); },SURFACE);
        } else if (language.equals("isiXhosa")) {
            results.addView(button("Yanga Chief Essentials · Xhosa rap", () -> open("https://music.apple.com/za/playlist/yanga-chief-essentials/pl.5f0c43436d11493e8f94124e2e2a4e5f")));
        }
        results.addView(text(tr("歌单可能含多语歌曲。尚无可靠逐曲语言标签，不将关键词结果标记为已验证语言。",
                "Playlists may contain multiple languages. Keyword matches are not verified song-language labels."), 14));
        if (!language.equals("isiZulu")) results.addView(button(tr("按语言关键词搜索候选歌曲", "Search candidates by language keyword"), () -> {
            query.setText(language);
            search();
        }));
        results.addView(button(tr("浏览南非官方音乐专区", "Browse South African music"), () -> open("https://music.apple.com/za/new")));
    }

    private void showCountryChart(String code) {
        int request = ++requestNumber;
        displayedGroup = "";
        shown.clear();
        results.removeAllViews();
        String name = new java.util.Locale("", code.toUpperCase(java.util.Locale.ROOT))
                .getDisplayCountry(english ? java.util.Locale.ENGLISH : java.util.Locale.SIMPLIFIED_CHINESE);
        status.setText(name + tr(" · 正在加载 Apple Music 榜单…", " · Loading Apple Music chart…"));
        results.addView(button(tr("打开官方音乐榜（外部）", "Open official chart (external)"),
                () -> open(chartPage(code))));
        if (code.equals("za")) addSouthAfricaSections();
        if (code.equals("cn")) {
            section(tr("华语歌手与专辑","Chinese music artists and albums"));
            addRow(results,button(tr("刘德华","Andy Lau"),()->showRecordings(knownArtist("Andy Lau"),"",tr("刘德华","Andy Lau"),0)),button(tr("张学友","Jacky Cheung"),()->showRecordings(knownArtist("Jacky Cheung"),"",tr("张学友","Jacky Cheung"),0)));
        }
        results.addView(button(tr("收听本地电台","Local radio"),()->showRadio(code,"")));
        worker.execute(() -> {
            try {
                org.json.JSONObject loaded;
                boolean cached = false;
                try {
                    loaded = Catalog.countryChart(code);
                    if (loaded.getJSONArray("results").length() == 0) throw new java.io.IOException("Empty chart");
                    settings().edit().putString("chart_" + code, loaded.toString()).apply();
                } catch (Exception network) {
                    String saved = settings().getString("chart_" + code, "");
                    if (saved.isEmpty()) throw network;
                    loaded = new org.json.JSONObject(saved);
                    if (!code.equalsIgnoreCase(loaded.optString("country"))) throw network;
                    cached = true;
                }
                final org.json.JSONObject feed = loaded;
                final boolean fromCache = cached;
                org.json.JSONArray songs = feed.getJSONArray("results");
                runOnUiThread(() -> {
                    if (request != requestNumber || isDestroyed()) return;
                    status.setText(name + " · Apple Music · " + songs.length() + "/100" + (fromCache ? tr(" · 历史缓存"," · Cached, not current") : "") + "\n" + feed.optString("updated") + "\n"
                            + tr("榜单资料，非全部用户统计；完整播放取决于授权。", "Chart metadata; full playback depends on access."));
                    for (int i = 0; i < songs.length(); i++) {
                        org.json.JSONObject song = songs.optJSONObject(i);
                        if (song == null) continue;
                        String title = song.optString("name");
                        String artist = song.optString("artistName");
                        String url = song.optString("url");
                        TextView heading = text((i + 1) + ". " + title, 17); heading.setTypeface(null, android.graphics.Typeface.BOLD);
                        results.addView(heading);
                        TextView subtitle = text(artist, 13); subtitle.setTextColor(MUTED); results.addView(subtitle);
                        addRow(results, button(tr("查找可播放歌曲", "Find playable tracks"), () -> {
                            query.setText(title);
                            search(artist);
                        }), button(tr("官方播放", "Official playback"), () -> open(url)));
                    }
                });
            } catch (Exception ex) {
                runOnUiThread(() -> {
                    if (request != requestNumber || isDestroyed()) return;
                    status.setText(name + tr(" · 官方榜单暂不可用", " · Official chart unavailable") + "\n" + ex.getClass().getSimpleName() + (ex.getMessage() == null ? "" : " · " + ex.getMessage()));
                    tile(tr("重新加载榜单","Retry chart"),tr("网络失败或该地区未提供数据","Network error or unavailable country"),()->showCountryChart(code),WINE);
                    tile(tr("探索其他音乐","Discover other music"),tr("独立来源 · 不冒充此地区榜单","Separate source · not this country chart"),this::showTrending,SURFACE);
                    addRow(results,button(tr("切换地区","Change region"),this::showChartsHub),
                        button(tr("返回首页","Home"),this::showHome));
                });
            }
        });
    }

    private void showTrending() {
        int request = ++requestNumber;
        displayedGroup = "";
        shown.clear();
        results.removeAllViews();
        status.setText(tr("正在加载 Audius 热门歌曲…", "Loading Audius trending…"));
        worker.execute(() -> {
            try {
                List<Track> tracks = Catalog.trending();
                runOnUiThread(() -> {
                    if (request != requestNumber || isDestroyed()) return;
                    shown.addAll(tracks);
                    for (Track track : shown) addTrackRow(track);
                    status.setText(tr("Audius 热门歌曲 · ", "Audius trending · ") + shown.size() + tr(" 首（非华语排行榜）", " tracks (not a Chinese chart)"));
                });
            } catch (Exception ex) {
                runOnUiThread(() -> {
                    if (request == requestNumber && !isDestroyed()) {
                        status.setText(tr("热门加载失败","Trending unavailable"));
                        tile(tr("重试","Retry"),"Audius",this::showTrending,WINE);
                        tile(tr("返回发现","Discover"),tr("其他在线来源及本地音乐","Other sources and local music"),this::showHome,SURFACE);
                    }
                });
            }
        });
    }

    private void showArtistDirectory() {
        String word = query.getText().toString().trim();
        String known=knownArtist(word);
        if(!known.isEmpty()){showRecordings(known,"",word,0);return;}
        if (word.isEmpty()) { query.requestFocus(); toast(tr("请输入歌手名称后点击歌手专辑", "Enter an artist name, then tap Artists")); return; }
        int request = ++requestNumber;
        displayedGroup = "";
        shown.clear();
        results.removeAllViews();
        status.setText(tr("正在查询 MusicBrainz 歌手资料…", "Searching MusicBrainz artists…"));
        worker.execute(() -> {
            try {
                org.json.JSONArray rows = Catalog.artistDirectory(word);
                runOnUiThread(() -> {
                    if (request != requestNumber || isDestroyed()) return;
                    status.setText(tr("歌手资料 · ", "Artists · ") + rows.length() + tr(" 项（资料不等于可播放音源）", " results (metadata only)"));
                    for (int i = 0; i < rows.length(); i++) {
                        org.json.JSONObject row = rows.optJSONObject(i);
                        if (row == null) continue;
                        String name = row.optString("name");
                        String id = row.optString("id");
                        if (!id.matches("[0-9a-fA-F-]{36}")) continue;
                        results.addView(text(name + " " + row.optString("disambiguation"), 18));
                        addRow(results, button(tr("查看专辑", "View albums"), () -> showArtistAlbums(id, name, 0)),
                                button(tr("全部歌曲", "Recordings"), () -> showRecordings(id,"",name,0)),
                                button(tr("歌手资料", "Artist details"), () -> open("https://musicbrainz.org/artist/" + id)));
                    }
                });
            } catch (Exception ex) {
                runOnUiThread(() -> {
                    if (request == requestNumber && !isDestroyed()) status.setText(tr("歌手资料查询失败，请重试", "Artist lookup failed; try again"));
                });
            }
        });
    }

    private void showArtistAlbums(String id, String name, int offset) {
        int request = ++requestNumber;
        displayedGroup = "";
        shown.clear();
        results.removeAllViews();
        status.setText(tr("正在加载 ", "Loading ") + name + tr(" 的专辑资料…", " albums…"));
        worker.execute(() -> {
            try {
                org.json.JSONArray rows = Catalog.artistAlbums(id, offset);
                runOnUiThread(() -> {
                    if (request != requestNumber || isDestroyed()) return;
                    status.setText(name + tr(" · 专辑资料（第 ", " · Albums (page ") + (offset / 50 + 1) + tr(" 页，不保证有播放音源）", ", playback not guaranteed)"));
                    for (int i = 0; i < rows.length(); i++) {
                        org.json.JSONObject row = rows.optJSONObject(i);
                        if (row == null) continue;
                        String album = row.optString("title");
                        String albumId = row.optString("id");
                        if (!albumId.matches("[0-9a-fA-F-]{36}")) continue;
                        results.addView(text(album + " · " + row.optString("first-release-date"), 18));
                        addRow(results, button(tr("查看曲目资料", "View track details"), () -> showRecordings("",albumId,album,0)),
                                button(tr("查找可播放歌曲", "Find playable songs"), () -> { query.setText(album); search(); }));
                    }
                    if (offset > 0) results.addView(button(tr("上一页", "Previous page"), () -> showArtistAlbums(id, name, offset - 50)));
                    if (rows.length() == 50) results.addView(button(tr("下一页", "Next page"), () -> showArtistAlbums(id, name, offset + 50)));
                    results.addView(button(tr("返回歌手搜索", "Back to artists"), this::showArtistDirectory));
                });
            } catch (Exception ex) {
                runOnUiThread(() -> {
                    if (request == requestNumber && !isDestroyed()) status.setText(tr("专辑资料查询失败，请重试", "Album lookup failed; try again"));
                });
            }
        });
    }

    private void addTrackRow(Track track) {
        TextView title = text(track.title, 18);
        title.setOnClickListener(v -> playTrack(track, shown));
        results.addView(title);
        results.removeView(title);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setBackground(panel(SURFACE,12));
        row.setPadding(dp(8),dp(4),dp(8),dp(4));
        TextView note=text("♫",24); note.setGravity(android.view.Gravity.CENTER);note.setTextColor(GOLD);
        note.setBackground(panel(WINE,10)); row.addView(note,new LinearLayout.LayoutParams(dp(44),dp(44)));
        LinearLayout info=new LinearLayout(this);info.setOrientation(LinearLayout.VERTICAL);info.setPadding(dp(9),0,0,0);
        title.setMaxLines(2);title.setTextSize(16);info.addView(title);
        TextView detail=text(track.creator + (track.album.isEmpty() ? "" : " · " + track.album) + " · " + track.source,12);
        detail.setTextColor(MUTED);detail.setMaxLines(2);info.addView(detail);
        row.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        row.addView(button("▶",()->playTrack(track,shown)));row.addView(button("⋯",()->trackOptions(track)));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(3),0,dp(3));results.addView(row,lp);
        info.setOnClickListener(v->playTrack(track,shown));
    }

    private void playTrack(Track track, List<Track> queue) {
        withPlayer(p -> {
            List<Track> snapshot = new ArrayList<>(queue);
            playbackQueue.clear();
            playbackQueue.addAll(snapshot);
            int index = snapshot.indexOf(track);
            p.setMediaItems(snapshot.stream().map(this::mediaItem).collect(java.util.stream.Collectors.toList()),
                    Math.max(index, 0), 0L);
            p.prepare();
            p.play();
        });
    }

    private MediaItem mediaItem(Track track) {
        MediaMetadata.Builder metadata = new MediaMetadata.Builder()
                .setTitle(track.title).setArtist(track.creator).setAlbumTitle(track.album);
        if (Track.https(track.art)) metadata.setArtworkUri(Uri.parse(track.art));
        return new MediaItem.Builder().setMediaId(track.audio).setUri(track.audio)
                .setMediaMetadata(metadata.build()).build();
    }

    private boolean tryAlternate() {
        int index = controller.getCurrentMediaItemIndex();
        if (index < 0 || index >= playbackQueue.size()) return false;
        Track previous = playbackQueue.get(index);
        if (previous.creator.trim().isEmpty()) return false;
        for (int i = index + 1; i < playbackQueue.size(); i++) {
            Track alternative = playbackQueue.get(i);
            if (!previous.source.equals(alternative.source) && previous.title.equalsIgnoreCase(alternative.title)
                    && previous.creator.equalsIgnoreCase(alternative.creator)) {
                controller.seekToDefaultPosition(i);
                controller.prepare();
                controller.play();
                toast(tr("切换至 ", "Switched to ") + alternative.source);
                return true;
            }
        }
        return false;
    }

    private void trackOptions(Track track) {
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<Runnable> actions = new ArrayList<>();
        labels.add(tr("收藏", "Favorites"));
        actions.add(() -> { library.add(LibraryStore.FAVORITES, track); toast(tr("已收藏", "Saved to favorites")); });
        labels.add(tr("加入歌单", "Add to playlist"));
        actions.add(() -> choosePlaylist(track));
        if (!displayedGroup.isEmpty()) {
            String group = displayedGroup;
            labels.add(tr("从此列表移除", "Remove from list"));
            actions.add(() -> { library.remove(group, track); render(group, library.tracks(group), group); });
        }
        if (Track.https(track.page)) {
            labels.add(tr("来源及授权", "Source and rights"));
            actions.add(() -> new AlertDialog.Builder(this).setTitle(track.title)
                    .setMessage(track.creator + "\n" + track.source + "\n" + track.license + "\n" + track.licenseUrl)
                    .setNeutralButton(tr("原始页面", "Original page"), (d, w) -> open(track.page))
                    .setPositiveButton(tr("关闭", "Close"), null).show());
        }
        if (track.canDownload()) {
            labels.add(tr("下载原始文件", "Download original"));
            actions.add(() -> new AlertDialog.Builder(this).setTitle(track.title)
                    .setMessage(track.creator + "\n" + track.license + "\n" + track.licenseUrl
                            + tr("\n再次分享时，请保留来源及许可证要求的署名。", "\nRetain attribution and license notices when sharing."))
                    .setNeutralButton(tr("查看来源", "View source"), (d, w) -> open(track.page))
                    .setNegativeButton(tr("取消", "Cancel"), null).setPositiveButton(tr("下载", "Download"), (d, w) -> startDownload(track)).show());
        }
        new AlertDialog.Builder(this).setTitle(track.title).setItems(labels.toArray(new String[0]),
                (dialog, index) -> actions.get(index).run()).show();
    }

    private void showLibraryMenu() {
        ArrayList<String> groups = new ArrayList<>(java.util.Arrays.asList(LibraryStore.FAVORITES, LibraryStore.HISTORY));
        groups.addAll(library.playlists());
        new AlertDialog.Builder(this).setTitle(tr("音乐库", "Library")).setItems(groups.stream().map(g -> g.equals(LibraryStore.FAVORITES) ? tr("收藏", "Favorites") : g.equals(LibraryStore.HISTORY) ? tr("播放历史", "History") : g).toArray(String[]::new),
                (dialog, index) -> {
                    String group = groups.get(index);
                    render(group, library.tracks(group), group);
                }).setPositiveButton(tr("新建歌单", "New playlist"), (d, w) -> newPlaylist(null)).show();
    }

    private void choosePlaylist(Track track) {
        List<String> names = library.playlists();
        new AlertDialog.Builder(this).setTitle(tr("加入歌单", "Add to playlist")).setItems(names.toArray(new String[0]),
                (dialog, index) -> { library.add(names.get(index), track); toast(tr("已加入歌单", "Added to playlist")); })
                .setPositiveButton(tr("新建歌单", "New playlist"), (dialog, which) -> newPlaylist(track)).show();
    }

    private void newPlaylist(Track track) {
        EditText name = new EditText(this);
        name.setSingleLine();
        name.setHint(tr("歌单名称", "Playlist name"));
        new AlertDialog.Builder(this).setTitle(tr("新建歌单", "New playlist")).setView(name).setNegativeButton(tr("取消", "Cancel"), null)
                .setPositiveButton(tr("创建", "Create"), (d, w) -> {
                    String value = name.getText().toString().trim();
                    if (!library.create(value)) { toast(tr("请使用非空且未重复的名称", "Use a nonempty, unique name")); return; }
                    if (track != null) library.add(value, track);
                    render(value, library.tracks(value), value);
                }).show();
    }

    private void requestScan() {
        String permission = Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
        if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) scan();
        else requestPermissions(new String[]{permission}, AUDIO_PERMISSION);
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if (code != AUDIO_PERMISSION) return;
        if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) scan();
        else toast(tr("也可用「打开文件」选择音乐", "You can also use Open file"));
    }

    private void scan() {
        int request = ++requestNumber;
        status.setText(tr("正在扫描手机音乐…", "Scanning local music…"));
        worker.execute(() -> {
            ArrayList<Track> tracks = new ArrayList<>();
            Uri collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
            String[] fields = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM};
            String label = tr("本地音乐", "Local music");
            try (Cursor rows = getContentResolver().query(collection, fields,
                    MediaStore.Audio.Media.IS_MUSIC + "!=0", null, MediaStore.Audio.Media.TITLE + " ASC")) {
                while (rows != null && rows.moveToNext()) tracks.add(local(rows.getString(1), rows.getString(2),
                        rows.getString(3), ContentUris.withAppendedId(collection, rows.getLong(0))));
            } catch (RuntimeException e) {
                label = tr("扫描失败，可用「打开文件」选择音乐", "Scan failed; use Open file");
            }
            String message = label;
            runOnUiThread(() -> {
                if (request == requestNumber && !isDestroyed()) render(message, tracks, "");
            });
        });
    }

    private void render(String label, List<Track> tracks, String group) {
        requestNumber++;
        displayedGroup = group;
        shown.clear();
        shown.addAll(tracks);
        results.removeAllViews();
        status.setText(label + " · " + tracks.size() + tr(" 首", " tracks"));
        for (Track track : tracks) addTrackRow(track);
    }

    private Track local(String title, String artist, String album, Uri uri) {
        return new Track(title == null ? tr("本地音乐", "Local music") : title, artist == null ? "" : artist,
                tr("本地", "Local"), "", "", uri.toString(), "", album == null ? "" : album, "", "");
    }

    private void pickAudio() { pick("audio/*", OPEN_AUDIO); }

    private void pick(String type, int request) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType(type);
        startActivityForResult(intent, request);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (request == OPEN_AUDIO) {
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException e) { toast(tr("此文件来源只允许临时播放", "This file only permits temporary playback")); }
            String title = tr("本地音乐", "Local music");
            try (Cursor row = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME},
                    null, null, null)) {
                if (row != null && row.moveToFirst()) title = row.getString(0);
            }
            Track track = local(title, "", "", uri);
            render(tr("打开文件", "Open file"), java.util.Collections.singletonList(track), "");
            playTrack(track, shown);
        } else if (request == OPEN_LYRICS && !lyricTarget.isEmpty()) {
            String target = lyricTarget;
            worker.execute(() -> {
                try (InputStream input = getContentResolver().openInputStream(uri)) {
                    if (input == null) throw new java.io.IOException();
                    ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                    byte[] chunk = new byte[4096];
                    int bytes;
                    while ((bytes = input.read(chunk)) != -1) {
                        if (buffer.size() + bytes > 262144) throw new java.io.IOException();
                        buffer.write(chunk, 0, bytes);
                    }
                    library.setLyrics(target, new String(buffer.toByteArray(), StandardCharsets.UTF_8));
                    runOnUiThread(() -> toast(tr("已关联歌词", "Lyrics attached")));
                } catch (Exception ex) {
                    runOnUiThread(() -> toast(tr("歌词读取失败", "Unable to read lyrics")));
                }
            });
        }
    }

    private void showLyrics() {
        MediaItem item = controller == null ? null : controller.getCurrentMediaItem();
        if (item == null) { toast(tr("请先播放歌曲", "Play a song first")); return; }
        final String id = item.mediaId;
        String content = library.lyrics(id);
        LinearLayout body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL);
        body.setBackgroundColor(BG); body.setPadding(dp(20),dp(12),dp(20),dp(12));
        ArrayList<Long> times = new ArrayList<>(); ArrayList<String> lyrics = new ArrayList<>();
        java.util.regex.Pattern stamp = java.util.regex.Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?\\]");
        for (String line : content.split("\\r?\\n")) {
            java.util.regex.Matcher m = stamp.matcher(line);
            String words = stamp.matcher(line).replaceAll("").trim();
            while(m.find()) {
                String fraction=m.group(3);
                long ms=fraction==null?0:Long.parseLong((fraction+"000").substring(0,3));
                times.add(Long.parseLong(m.group(1))*60000+Long.parseLong(m.group(2))*1000+ms);
                lyrics.add(words);
            }
        }
        ArrayList<Integer> order=new ArrayList<>();
        for(int i=0;i<times.size();i++)order.add(i);
        order.sort(java.util.Comparator.comparingLong(times::get));
        ArrayList<TextView> views=new ArrayList<>();
        ScrollView scroll = new ScrollView(this);
        if(order.isEmpty())body.addView(text(content.isEmpty()?tr("导入你有权使用的 UTF-8 LRC / TXT 歌词。","Import authorized UTF-8 LRC / TXT lyrics."):content,16));
        else for(int i:order){
            TextView line=text(lyrics.get(i),18);line.setTextColor(MUTED);
            body.addView(line);views.add(line);
            line.setOnClickListener(v->{if(controller!=null&&controller.isCurrentMediaItemSeekable()&&controller.getCurrentMediaItem()!=null&&id.equals(controller.getCurrentMediaItem().mediaId))controller.seekTo(times.get(i));});
        }
        scroll.addView(body);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(item.mediaMetadata.title).setView(scroll)
                .setNeutralButton(tr("导入歌词","Import lyrics"),(d,w)->{lyricTarget=id;pick("*/*",OPEN_LYRICS);})
                .setPositiveButton(tr("关闭","Close"),null).create();
        dialog.show();
        Runnable sync=new Runnable(){
            int previous=-1;
            public void run(){
                if(!dialog.isShowing()||isDestroyed()||order.isEmpty())return;
                MediaItem active=controller==null?null:controller.getCurrentMediaItem();
                if(active==null||!id.equals(active.mediaId)){dialog.dismiss();return;}
                int current=-1;long pos=controller.getCurrentPosition();
                for(int i=0;i<order.size();i++){if(times.get(order.get(i))<=pos)current=i;else break;}
                if(current!=previous){
                    if(previous>=0)views.get(previous).setTextColor(MUTED);
                    if(current>=0){TextView line=views.get(current);line.setTextColor(GOLD);scroll.smoothScrollTo(0,Math.max(0,line.getTop()-dp(90)));}
                    previous=current;
                }
                handler.postDelayed(this,250);
            }
        };sync.run();
    }

    private void showMore() {
        new AlertDialog.Builder(this).setTitle(tr("更多", "More")).setItems(new String[]{tr("下载进度", "Downloads"), tr("检查更新", "Check updates")},
                (d, i) -> { if (i == 0) showDownloads(); else open(RELEASES); }).show();
    }

    private record DownloadJob(long id, Track track) {}

    private DownloadManager downloadManager() { return getSystemService(DownloadManager.class); }

    private void startDownload(Track track) {
        if (!track.canDownload()) return;
        try {
            String rawName = Uri.parse(track.download).getLastPathSegment();
            String extension = rawName == null ? "" : rawName.replaceFirst("^.*\\.", "");
            if (!extension.matches("(?i)(ogg|oga|opus|mp3|wav|flac|webm|m4a|mid|midi)")) extension = "audio";
            String filename = track.title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
            if (filename.length() > 65) filename = filename.substring(0, 65);
            filename += "-" + System.currentTimeMillis() + "." + extension;
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(track.download))
                    .setTitle(track.title).setDescription(track.creator + " · " + track.license)
                    .addRequestHeader("User-Agent", Catalog.AGENT)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            if (Build.VERSION.SDK_INT >= 29) {
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename);
            } else {
                request.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, filename);
            }
            downloads.add(new DownloadJob(downloadManager().enqueue(request), track));
            toast(tr("已开始下载", "Download started"));
        } catch (RuntimeException e) { toast(tr("无法开始下载：", "Unable to start download: ") + e.getClass().getSimpleName()); }
    }

    private void showDownloads() {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(20), dp(12), dp(20), dp(12));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(tr("下载进度", "Downloads")).setView(scroll)
                .setPositiveButton(tr("关闭", "Close"), null).create();
        Runnable refresh = new Runnable() {
            @Override public void run() {
                if (!dialog.isShowing() || isDestroyed()) return;
                list.removeAllViews();
                if (downloads.isEmpty()) list.addView(text(tr("本次打开应用后还没有下载。已完成的文件在 Downloads。", "No downloads this session. Completed files are in Downloads."), 15));
                for (DownloadJob job : new ArrayList<>(downloads)) showDownloadRow(list, job);
                handler.postDelayed(this, 1200);
            }
        };
        dialog.show();
        refresh.run();
    }

    private void showDownloadRow(LinearLayout list, DownloadJob job) {
        try (Cursor row = downloadManager().query(new DownloadManager.Query().setFilterById(job.id()))) {
            if (row == null || !row.moveToFirst()) return;
            int state = row.getInt(row.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            long bytes = row.getLong(row.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
            long total = row.getLong(row.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
            String label = switch (state) {
                case DownloadManager.STATUS_SUCCESSFUL -> tr("已完成", "Complete");
                case DownloadManager.STATUS_FAILED -> tr("失败 · ", "Failed · ")
                        + row.getInt(row.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
                case DownloadManager.STATUS_RUNNING -> tr("下载中", "Downloading");
                default -> tr("等待中", "Waiting");
            };
            list.addView(text(job.track().title + " · " + label, 15));
            if (state == DownloadManager.STATUS_FAILED) list.addView(button(tr("重试", "Retry"), () -> {
                startDownload(job.track());
            }));
            if (state == DownloadManager.STATUS_RUNNING) {
                ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
                progress.setIndeterminate(total <= 0);
                if (total > 0) progress.setProgress((int) (bytes * 100 / total));
                list.addView(progress);
            }
        }
    }

    private void open(String url) {
        if (!Track.https(url)) return;
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (RuntimeException ex) { toast(tr("无法打开网页", "Unable to open page")); }
    }

    private int dp(int size) { return Math.round(size * getResources().getDisplayMetrics().density); }

    private TextView text(String content, int size) {
        TextView view = new TextView(this);
        view.setText(content);
        view.setTextSize(size);
        view.setTextColor(INK);
        view.setPadding(0, dp(5), 0, dp(5));
        return view;
    }

    private Button button(String title, Runnable action) {
        Button button = new Button(this);
        button.setText(title);
        button.setAllCaps(false);
        button.setTextColor(INK);
        button.setTextSize(12);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(8),dp(7),dp(8),dp(7));
        button.setBackground(panel(SURFACE,10));
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private void addRow(LinearLayout parent, Button... buttons) {
        LinearLayout row = new LinearLayout(this);
        for (Button button : buttons) {
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
            lp.setMargins(dp(2),dp(3),dp(2),dp(3));row.addView(button,lp);
        }
        parent.addView(row);
    }

    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show(); }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putString("lyricTarget", lyricTarget);
        super.onSaveInstanceState(out);
    }

    @Override protected void onDestroy() {
        requestNumber++;
        worker.shutdownNow();
        artworkWorker.shutdownNow();
        handler.removeCallbacksAndMessages(null);
        if (controllerFuture != null) MediaController.releaseFuture(controllerFuture);
        super.onDestroy();
    }
}

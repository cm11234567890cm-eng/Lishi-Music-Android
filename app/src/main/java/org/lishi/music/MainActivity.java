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
        super.onCreate(saved);
        english = settings().getBoolean("english", !java.util.Locale.getDefault().getLanguage().equals("zh"));
        region = settings().getString("region", "za");
        library = new LibraryStore(this);
        if (saved != null) lyricTarget = saved.getString("lyricTarget", "");
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(8));
        LinearLayout header = new LinearLayout(this);
        header.addView(text(tr("全球音乐", "Global Music"), 26), new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(button("中文 / EN", this::chooseLanguage));
        root.addView(header);
        addRow(root, button(tr("全球音乐榜", "World charts"), this::chooseRegion),
                button(tr("当前地区榜单", "Current region chart"), () -> showCountryChart(region)));

        LinearLayout searchBar = new LinearLayout(this);
        query = new EditText(this);
        query.setSingleLine(true);
        query.setHint(tr("歌曲、歌手或专辑", "Songs, artists or albums"));
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            search();
            return true;
        });
        searchBar.addView(query, new LinearLayout.LayoutParams(0, -2, 1));
        searchBar.addView(button(tr("搜索", "Search"), this::search));
        root.addView(searchBar);
        addRow(root, button(tr("扫描本地", "Scan local"), this::requestScan), button(tr("打开文件", "Open file"), this::pickAudio),
                button(tr("音乐库", "Library"), this::showLibraryMenu), button(tr("更多", "More"), this::showMore));
        addRow(root, button(tr("热门歌曲", "Trending"), this::showTrending), button(tr("歌手 / 专辑资料", "Artists / Albums"), this::showArtistDirectory));
        addRow(root, button(tr("场景音乐", "Music for every moment"), this::showScenes),
                button(tr("用户反馈", "Feedback"), this::showFeedback));
        status = text(tr("输入关键词搜索，或浏览热门歌曲、歌手资料", "Search music or explore artists and charts"), 13);
        root.addView(status);
        ScrollView scroll = new ScrollView(this);
        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(results);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        now = text(tr("尚未播放", "Not playing"), 16);
        LinearLayout current = new LinearLayout(this);
        current.setGravity(android.view.Gravity.CENTER_VERTICAL);
        artwork = new ImageView(this);
        artwork.setContentDescription(tr("专辑封面", "Album artwork"));
        artwork.setVisibility(android.view.View.GONE);
        artwork.setScaleType(ImageView.ScaleType.CENTER_CROP);
        LinearLayout.LayoutParams cover = new LinearLayout.LayoutParams(dp(56), dp(56));
        cover.setMarginEnd(dp(12));
        current.addView(artwork, cover);
        current.addView(now, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(current);
        toggle = button(tr("播放", "Play"), () -> withPlayer(player -> {
            if (player.isPlaying()) player.pause();
            else if (player.getMediaItemCount() > 0) {
                if (player.getPlaybackState() == Player.STATE_IDLE) player.prepare();
                if (player.getPlaybackState() == Player.STATE_ENDED) player.seekToDefaultPosition();
                player.play();
            }
        }));
        addRow(root, button(tr("上一首", "Previous"), () -> withPlayer(Player::seekToPrevious)), toggle,
                button(tr("下一首", "Next"), () -> withPlayer(Player::seekToNext)), button(tr("歌词", "Lyrics"), this::showLyrics));
        shuffle = button(tr("随机关", "Shuffle off"), () -> withPlayer(p -> p.setShuffleModeEnabled(!p.getShuffleModeEnabled())));
        repeat = button(tr("顺序", "In order"), () -> withPlayer(p -> p.setRepeatMode((p.getRepeatMode() + 1) % 3)));
        addRow(root, shuffle, repeat);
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
        showCountryChart(region);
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
        toggle.setText(controller.isPlaying() ? tr("暂停", "Pause") : tr("播放", "Play"));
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

    private void search() {
        String word = query.getText().toString().trim();
        if (word.isEmpty()) { toast(tr("请输入搜索词", "Enter a search term")); return; }
        int request = ++requestNumber;
        displayedGroup = "";
        shown.clear();
        results.removeAllViews();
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
                        if (shown.stream().noneMatch(t -> t.audio.equals(track.audio))) {
                            shown.add(track);
                            addTrackRow(track);
                        }
                    }
                    status.setText((pendingSources == 0 ? (shown.isEmpty() ? tr("没有匹配的可播放歌曲，可查歌手 / 专辑资料", "No playable matches. Browse artist or album details.") : tr("共 ", "Found ") + shown.size() + tr(" 首匹配歌曲", " matching tracks")) : tr("继续搜索中", "Searching…"))
                            + "\n" + String.join(" · ", reports));
                });
            });
        }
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
        results.addView(text(tr("以下为关键词探索，不是已验证的场景歌单或排行榜。", "Keyword discovery, not verified scene playlists or charts."), 14));
        if (mode[1].equals("Children")) results.addView(text(tr("尚无可靠内容分级，请家长先试听。", "Content ratings are not verified; parents should review tracks first."), 14));
        for (int i = 2; i < mode.length; i++) {
            String term = mode[i];
            if (!term.isEmpty()) results.addView(button(tr("探索：", "Explore: ") + term, () -> {
                query.setText(term);
                search();
            }));
        }
        results.addView(button(tr("我的音乐库", "My library"), this::showLibraryMenu));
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
            case "cn" -> "https://music.apple.com/cn/new";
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
            results.addView(button(tr("祖鲁传统风格：Maskandi", "Zulu folk style: Maskandi"),
                    () -> open("https://music.apple.com/za/playlist/maskandi-hits/pl.1b3f12458535471d97fc6891a7487b07")));
        } else if (language.equals("isiXhosa")) {
            results.addView(button("Yanga Chief Essentials · Xhosa rap", () -> open("https://music.apple.com/za/playlist/yanga-chief-essentials/pl.5f0c43436d11493e8f94124e2e2a4e5f")));
        }
        results.addView(text(tr("歌单可能含多语歌曲。尚无可靠逐曲语言标签，不将关键词结果标记为已验证语言。",
                "Playlists may contain multiple languages. Keyword matches are not verified song-language labels."), 14));
        results.addView(button(tr("按语言关键词搜索候选歌曲", "Search candidates by language keyword"), () -> {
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
        worker.execute(() -> {
            try {
                org.json.JSONObject feed = Catalog.countryChart(code);
                org.json.JSONArray songs = feed.getJSONArray("results");
                runOnUiThread(() -> {
                    if (request != requestNumber || isDestroyed()) return;
                    status.setText(name + " · Apple Music · " + songs.length() + "/100\n" + feed.optString("updated") + "\n"
                            + tr("榜单资料，非全部用户统计；完整播放取决于授权。", "Chart metadata; full playback depends on access."));
                    for (int i = 0; i < songs.length(); i++) {
                        org.json.JSONObject song = songs.optJSONObject(i);
                        if (song == null) continue;
                        String title = song.optString("name");
                        String artist = song.optString("artistName");
                        String url = song.optString("url");
                        results.addView(text((i + 1) + ". " + title, 18));
                        results.addView(text(artist, 13));
                        addRow(results, button(tr("查找可播放歌曲", "Find playable tracks"), () -> {
                            query.setText(title);
                            search();
                        }), button(tr("官方播放", "Official playback"), () -> open(url)));
                    }
                });
            } catch (Exception ex) {
                runOnUiThread(() -> {
                    if (request != requestNumber || isDestroyed()) return;
                    status.setText(name + tr(" · 暂未取得榜单数据；可尝试官方页面，部分地区不支持。",
                            " · Chart unavailable; try the official page. Some regions are unsupported."));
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
                    if (request == requestNumber && !isDestroyed()) status.setText(tr("热门加载失败，请重试", "Unable to load trending; try again"));
                });
            }
        });
    }

    private void showArtistDirectory() {
        String word = query.getText().toString().trim();
        if (word.isEmpty()) { toast(tr("请先输入歌手名称", "Enter an artist name first")); return; }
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
                        addRow(results, button(tr("查看曲目资料", "View track details"), () -> open("https://musicbrainz.org/release-group/" + albumId)),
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
        results.addView(text(track.creator + (track.album.isEmpty() ? "" : " · " + track.album)
                + " · " + track.source + (track.license.isEmpty() ? "" : " · " + track.license), 13));
        addRow(results, button(tr("播放", "Play"), () -> playTrack(track, shown)), button(tr("选项", "Options"), () -> trackOptions(track)));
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
        String content = library.lyrics(item.mediaId);
        TextView lines = text(content.isEmpty() ? tr("可导入自己的 UTF-8 LRC 或 TXT 歌词文件。", "Import your own UTF-8 LRC or TXT lyrics.")
                : content.replaceAll("\\[\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?\\]", ""), 16);
        lines.setPadding(dp(22), dp(10), dp(22), dp(10));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(lines);
        new AlertDialog.Builder(this).setTitle(item.mediaMetadata.title).setView(scroll)
                .setNeutralButton(tr("导入歌词", "Import lyrics"), (d, w) -> {
                    lyricTarget = item.mediaId;
                    pick("*/*", OPEN_LYRICS);
                }).setPositiveButton(tr("关闭", "Close"), null).show();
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
        view.setPadding(0, dp(5), 0, dp(5));
        return view;
    }

    private Button button(String title, Runnable action) {
        Button button = new Button(this);
        button.setText(title);
        button.setAllCaps(false);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private void addRow(LinearLayout parent, Button... buttons) {
        LinearLayout row = new LinearLayout(this);
        for (Button button : buttons) row.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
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

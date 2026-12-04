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

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        library = new LibraryStore(this);
        if (saved != null) lyricTarget = saved.getString("lyricTarget", "");
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(8));
        root.addView(text("丽石音乐", 26));

        LinearLayout searchBar = new LinearLayout(this);
        query = new EditText(this);
        query.setSingleLine(true);
        query.setHint("歌曲、歌手或专辑");
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            search();
            return true;
        });
        searchBar.addView(query, new LinearLayout.LayoutParams(0, -2, 1));
        searchBar.addView(button("搜索", this::search));
        root.addView(searchBar);
        addRow(root, button("扫描本地", this::requestScan), button("打开文件", this::pickAudio),
                button("音乐库", this::showLibraryMenu), button("更多", this::showMore));
        addRow(root, button("热门歌曲", this::showTrending), button("歌手 / 专辑资料", this::showArtistDirectory));
        status = text("输入关键词搜索，或浏览热门歌曲、歌手资料", 13);
        root.addView(status);
        ScrollView scroll = new ScrollView(this);
        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(results);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        now = text("尚未播放", 16);
        LinearLayout current = new LinearLayout(this);
        current.setGravity(android.view.Gravity.CENTER_VERTICAL);
        artwork = new ImageView(this);
        artwork.setContentDescription("专辑封面");
        artwork.setVisibility(android.view.View.GONE);
        artwork.setScaleType(ImageView.ScaleType.CENTER_CROP);
        LinearLayout.LayoutParams cover = new LinearLayout.LayoutParams(dp(56), dp(56));
        cover.setMarginEnd(dp(12));
        current.addView(artwork, cover);
        current.addView(now, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(current);
        toggle = button("播放", () -> withPlayer(player -> {
            if (player.isPlaying()) player.pause();
            else if (player.getMediaItemCount() > 0) {
                if (player.getPlaybackState() == Player.STATE_IDLE) player.prepare();
                if (player.getPlaybackState() == Player.STATE_ENDED) player.seekToDefaultPosition();
                player.play();
            }
        }));
        addRow(root, button("上一首", () -> withPlayer(Player::seekToPrevious)), toggle,
                button("下一首", () -> withPlayer(Player::seekToNext)), button("歌词", this::showLyrics));
        shuffle = button("随机关", () -> withPlayer(p -> p.setShuffleModeEnabled(!p.getShuffleModeEnabled())));
        repeat = button("顺序", () -> withPlayer(p -> p.setRepeatMode((p.getRepeatMode() + 1) % 3)));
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
                        if (!tryAlternate()) now.setText("播放失败，请检查网络或试播其他结果（"
                                + error.getErrorCodeName() + "）");
                    }
                });
                updatePlayback();
            } catch (Exception e) {
                now.setText("播放器连接失败");
            }
        }, getMainExecutorCompat());
    }

    private java.util.concurrent.Executor getMainExecutorCompat() { return this::runOnUiThread; }

    private void withPlayer(java.util.function.Consumer<MediaController> action) {
        if (controller == null) toast("播放器正在连接");
        else action.accept(controller);
    }

    private void updatePlayback() {
        MediaItem item = controller.getCurrentMediaItem();
        toggle.setText(controller.isPlaying() ? "暂停" : "播放");
        shuffle.setText(controller.getShuffleModeEnabled() ? "随机开" : "随机关");
        repeat.setText(switch (controller.getRepeatMode()) {
            case Player.REPEAT_MODE_ONE -> "单曲循环";
            case Player.REPEAT_MODE_ALL -> "列表循环";
            case Player.REPEAT_MODE_OFF -> "顺序";
            default -> "顺序";
        });
        updateArtwork(item == null ? null : item.mediaMetadata.artworkUri);
        if (controller.getPlayerError() != null) return;
        if (item == null) {
            now.setText("尚未播放");
            return;
        }
        String state = controller.getPlaybackState() == Player.STATE_BUFFERING ? "载入中"
                : controller.isPlaying() ? "正在播放"
                : controller.getPlaybackState() == Player.STATE_ENDED ? "已播完" : "已暂停";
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
        if (word.isEmpty()) { toast("请输入搜索词"); return; }
        int request = ++requestNumber;
        displayedGroup = "";
        shown.clear();
        results.removeAllViews();
        Catalog.Source[] sources = Catalog.Source.values();
        pendingSources = sources.length;
        status.setText("正在搜索 " + pendingSources + " 项…");
        ArrayList<String> reports = new ArrayList<>();
        for (Catalog.Source source : sources) {
            worker.execute(() -> {
                List<Track> tracks;
                String report;
                try {
                    tracks = source.search(word);
                    report = source.label + " " + tracks.size() + " 首";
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
                    status.setText((pendingSources == 0 ? (shown.isEmpty() ? "没有匹配的可播放歌曲，可查歌手 / 专辑资料" : "共 " + shown.size() + " 首匹配歌曲") : "继续搜索中")
                            + "\n" + String.join(" · ", reports));
                });
            });
        }
    }

    private void showTrending() {
        int request = ++requestNumber;
        displayedGroup = "";
        shown.clear();
        results.removeAllViews();
        status.setText("正在加载 Audius 热门歌曲…");
        worker.execute(() -> {
            try {
                List<Track> tracks = Catalog.trending();
                runOnUiThread(() -> {
                    if (request != requestNumber || isDestroyed()) return;
                    shown.addAll(tracks);
                    for (Track track : shown) addTrackRow(track);
                    status.setText("Audius 热门歌曲 · " + shown.size() + " 首（非华语排行榜）");
                });
            } catch (Exception ex) {
                runOnUiThread(() -> {
                    if (request == requestNumber && !isDestroyed()) status.setText("热门加载失败，请重试");
                });
            }
        });
    }

    private void showArtistDirectory() {
        String word = query.getText().toString().trim();
        if (word.isEmpty()) { toast("请先输入歌手名称"); return; }
        int request = ++requestNumber;
        displayedGroup = "";
        shown.clear();
        results.removeAllViews();
        status.setText("正在查询 MusicBrainz 歌手资料…");
        worker.execute(() -> {
            try {
                org.json.JSONArray rows = Catalog.artistDirectory(word);
                runOnUiThread(() -> {
                    if (request != requestNumber || isDestroyed()) return;
                    status.setText("歌手资料 · " + rows.length() + " 项（资料不等于可播放音源）");
                    for (int i = 0; i < rows.length(); i++) {
                        org.json.JSONObject row = rows.optJSONObject(i);
                        if (row == null) continue;
                        String name = row.optString("name");
                        String id = row.optString("id");
                        if (!id.matches("[0-9a-fA-F-]{36}")) continue;
                        results.addView(text(name + " " + row.optString("disambiguation"), 18));
                        addRow(results, button("查看专辑", () -> showArtistAlbums(id, name, 0)),
                                button("歌手资料", () -> open("https://musicbrainz.org/artist/" + id)));
                    }
                });
            } catch (Exception ex) {
                runOnUiThread(() -> {
                    if (request == requestNumber && !isDestroyed()) status.setText("歌手资料查询失败，请重试");
                });
            }
        });
    }

    private void showArtistAlbums(String id, String name, int offset) {
        int request = ++requestNumber;
        displayedGroup = "";
        shown.clear();
        results.removeAllViews();
        status.setText("正在加载 " + name + " 的专辑资料…");
        worker.execute(() -> {
            try {
                org.json.JSONArray rows = Catalog.artistAlbums(id, offset);
                runOnUiThread(() -> {
                    if (request != requestNumber || isDestroyed()) return;
                    status.setText(name + " · 专辑资料（第 " + (offset / 50 + 1) + " 页，不保证有播放音源）");
                    for (int i = 0; i < rows.length(); i++) {
                        org.json.JSONObject row = rows.optJSONObject(i);
                        if (row == null) continue;
                        String album = row.optString("title");
                        String albumId = row.optString("id");
                        if (!albumId.matches("[0-9a-fA-F-]{36}")) continue;
                        results.addView(text(album + " · " + row.optString("first-release-date"), 18));
                        addRow(results, button("查看曲目资料", () -> open("https://musicbrainz.org/release-group/" + albumId)),
                                button("查找可播放歌曲", () -> { query.setText(album); search(); }));
                    }
                    if (offset > 0) results.addView(button("上一页", () -> showArtistAlbums(id, name, offset - 50)));
                    if (rows.length() == 50) results.addView(button("下一页", () -> showArtistAlbums(id, name, offset + 50)));
                    results.addView(button("返回歌手搜索", this::showArtistDirectory));
                });
            } catch (Exception ex) {
                runOnUiThread(() -> {
                    if (request == requestNumber && !isDestroyed()) status.setText("专辑资料查询失败，请重试");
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
        addRow(results, button("播放", () -> playTrack(track, shown)), button("选项", () -> trackOptions(track)));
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
                toast("切换至 " + alternative.source);
                return true;
            }
        }
        return false;
    }

    private void trackOptions(Track track) {
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<Runnable> actions = new ArrayList<>();
        labels.add("收藏");
        actions.add(() -> { library.add(LibraryStore.FAVORITES, track); toast("已收藏"); });
        labels.add("加入歌单");
        actions.add(() -> choosePlaylist(track));
        if (!displayedGroup.isEmpty()) {
            String group = displayedGroup;
            labels.add("从此列表移除");
            actions.add(() -> { library.remove(group, track); render(group, library.tracks(group), group); });
        }
        if (Track.https(track.page)) {
            labels.add("来源及授权");
            actions.add(() -> new AlertDialog.Builder(this).setTitle(track.title)
                    .setMessage(track.creator + "\n" + track.source + "\n" + track.license + "\n" + track.licenseUrl)
                    .setNeutralButton("原始页面", (d, w) -> open(track.page))
                    .setPositiveButton("关闭", null).show());
        }
        if (track.canDownload()) {
            labels.add("下载原始文件");
            actions.add(() -> new AlertDialog.Builder(this).setTitle(track.title)
                    .setMessage(track.creator + "\n" + track.license + "\n" + track.licenseUrl
                            + "\n再次分享时，请保留来源及许可证要求的署名。")
                    .setNeutralButton("查看来源", (d, w) -> open(track.page))
                    .setNegativeButton("取消", null).setPositiveButton("下载", (d, w) -> startDownload(track)).show());
        }
        new AlertDialog.Builder(this).setTitle(track.title).setItems(labels.toArray(new String[0]),
                (dialog, index) -> actions.get(index).run()).show();
    }

    private void showLibraryMenu() {
        ArrayList<String> groups = new ArrayList<>(java.util.Arrays.asList(LibraryStore.FAVORITES, LibraryStore.HISTORY));
        groups.addAll(library.playlists());
        new AlertDialog.Builder(this).setTitle("音乐库").setItems(groups.toArray(new String[0]),
                (dialog, index) -> {
                    String group = groups.get(index);
                    render(group, library.tracks(group), group);
                }).setPositiveButton("新建歌单", (d, w) -> newPlaylist(null)).show();
    }

    private void choosePlaylist(Track track) {
        List<String> names = library.playlists();
        new AlertDialog.Builder(this).setTitle("加入歌单").setItems(names.toArray(new String[0]),
                (dialog, index) -> { library.add(names.get(index), track); toast("已加入歌单"); })
                .setPositiveButton("新建歌单", (dialog, which) -> newPlaylist(track)).show();
    }

    private void newPlaylist(Track track) {
        EditText name = new EditText(this);
        name.setSingleLine();
        name.setHint("歌单名称");
        new AlertDialog.Builder(this).setTitle("新建歌单").setView(name).setNegativeButton("取消", null)
                .setPositiveButton("创建", (d, w) -> {
                    String value = name.getText().toString().trim();
                    if (!library.create(value)) { toast("请使用非空且未重复的名称"); return; }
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
        else toast("也可用「打开文件」选择音乐");
    }

    private void scan() {
        int request = ++requestNumber;
        status.setText("正在扫描手机音乐…");
        worker.execute(() -> {
            ArrayList<Track> tracks = new ArrayList<>();
            Uri collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
            String[] fields = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM};
            String label = "本地音乐";
            try (Cursor rows = getContentResolver().query(collection, fields,
                    MediaStore.Audio.Media.IS_MUSIC + "!=0", null, MediaStore.Audio.Media.TITLE + " ASC")) {
                while (rows != null && rows.moveToNext()) tracks.add(local(rows.getString(1), rows.getString(2),
                        rows.getString(3), ContentUris.withAppendedId(collection, rows.getLong(0))));
            } catch (RuntimeException e) {
                label = "扫描失败，可用「打开文件」选择音乐";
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
        status.setText(label + " · " + tracks.size() + " 首");
        for (Track track : tracks) addTrackRow(track);
    }

    private Track local(String title, String artist, String album, Uri uri) {
        return new Track(title == null ? "本地音乐" : title, artist == null ? "" : artist,
                "本地", "", "", uri.toString(), "", album == null ? "" : album, "", "");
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
            } catch (SecurityException e) { toast("此文件来源只允许临时播放"); }
            String title = "本地音乐";
            try (Cursor row = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME},
                    null, null, null)) {
                if (row != null && row.moveToFirst()) title = row.getString(0);
            }
            Track track = local(title, "", "", uri);
            render("打开文件", java.util.Collections.singletonList(track), "");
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
                    runOnUiThread(() -> toast("已关联歌词"));
                } catch (Exception ex) {
                    runOnUiThread(() -> toast("歌词读取失败"));
                }
            });
        }
    }

    private void showLyrics() {
        MediaItem item = controller == null ? null : controller.getCurrentMediaItem();
        if (item == null) { toast("请先播放歌曲"); return; }
        String content = library.lyrics(item.mediaId);
        TextView lines = text(content.isEmpty() ? "可导入自己的 UTF-8 LRC 或 TXT 歌词文件。"
                : content.replaceAll("\\[\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?\\]", ""), 16);
        lines.setPadding(dp(22), dp(10), dp(22), dp(10));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(lines);
        new AlertDialog.Builder(this).setTitle(item.mediaMetadata.title).setView(scroll)
                .setNeutralButton("导入歌词", (d, w) -> {
                    lyricTarget = item.mediaId;
                    pick("*/*", OPEN_LYRICS);
                }).setPositiveButton("关闭", null).show();
    }

    private void showMore() {
        new AlertDialog.Builder(this).setTitle("更多").setItems(new String[]{"下载进度", "检查更新"},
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
            toast("已开始下载");
        } catch (RuntimeException e) { toast("无法开始下载：" + e.getClass().getSimpleName()); }
    }

    private void showDownloads() {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(20), dp(12), dp(20), dp(12));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("下载进度").setView(scroll)
                .setPositiveButton("关闭", null).create();
        Runnable refresh = new Runnable() {
            @Override public void run() {
                if (!dialog.isShowing() || isDestroyed()) return;
                list.removeAllViews();
                if (downloads.isEmpty()) list.addView(text("本次打开应用后还没有下载。已完成的文件在 Downloads。", 15));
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
                case DownloadManager.STATUS_SUCCESSFUL -> "已完成";
                case DownloadManager.STATUS_FAILED -> "失败 · "
                        + row.getInt(row.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
                case DownloadManager.STATUS_RUNNING -> "下载中";
                default -> "等待中";
            };
            list.addView(text(job.track().title + " · " + label, 15));
            if (state == DownloadManager.STATUS_FAILED) list.addView(button("重试", () -> {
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
        catch (RuntimeException ex) { toast("无法打开网页"); }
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

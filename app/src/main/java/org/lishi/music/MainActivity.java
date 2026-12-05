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
    private final ExecutorService worker = Executors.newFixedThreadPool(7);
    private final ExecutorService artworkWorker = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayList<Track> shown = new ArrayList<>();
    private final ArrayList<Track> playbackQueue = new ArrayList<>();
    private final ArrayList<DownloadJob> downloads = new ArrayList<>();
    private ListenableFuture<MediaController> controllerFuture;
    private MediaController controller;
    private LibraryStore library;
    private DirectoryConfig directory;
    private String currentScreen = "home";
    private Runnable currentPage;
    private final java.util.ArrayDeque<Runnable> backPages = new java.util.ArrayDeque<>();
    private android.app.Dialog playerDialog;
    private LinearLayout searchFooter;
    private String searchWord = "", searchArtist = "";
    private int searchPage, searchTab;
    private final List<Track> searchCandidates = new ArrayList<>();
    private final List<Track> playbackAlternates = new ArrayList<>();
    private final java.util.Map<String, List<Track>> songCache = new java.util.LinkedHashMap<>();
    private final java.util.Set<String> failedStreams = new java.util.HashSet<>();
    private String retryTrace = "";
    private List<Track> trendingCache = java.util.Collections.emptyList();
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
        return getSharedPreferences(RadioPolicy.SETTINGS, MODE_PRIVATE);
    }
    private void chooseLanguage() {
        String[] labels = {"简体中文", "English"};
        new AlertDialog.Builder(this).setTitle(word(R.string.message_app_language, R.string.message_app_language_en))
                .setSingleChoiceItems(labels, english ? 1 : 0, (dialog, index) -> {
                    settings().edit().putBoolean("english", index == 1).apply();
                    dialog.dismiss();
                    recreate();
                }).setNegativeButton(word(R.string.message_cancel, R.string.message_cancel_en), null).show();
    }

    @Override public void onCreate(Bundle saved) {
        boolean light = getSharedPreferences(RadioPolicy.SETTINGS, MODE_PRIVATE)
                .getString("theme", "system").equals("light");
        String theme = getSharedPreferences(RadioPolicy.SETTINGS, MODE_PRIVATE).getString("theme", "system");
        if (theme.equals("system")) light = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK) != android.content.res.Configuration.UI_MODE_NIGHT_YES;
        setTheme(light ? android.R.style.Theme_Material_Light_NoActionBar : android.R.style.Theme_Material_NoActionBar);
        if (light) {
            BG = 0xfffaf7f2; SURFACE = 0xfff0e8dc; INK = 0xff241920;
            MUTED = 0xff62535d; GOLD = 0xff735018; WINE = 0xffeed9df;
        }
        super.onCreate(saved);
        english = settings().getBoolean("english", !java.util.Locale.getDefault().getLanguage().equals("zh"));
        region = settings().getString("region", "za");
        library = new LibraryStore(this);
        directory = new DirectoryConfig(this);
        worker.execute(directory::refresh);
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
        TextView brand = text(word(R.string.message_global_music, R.string.message_global_music_en), 23);
        brand.setTextColor(GOLD);
        brand.setTypeface(null, android.graphics.Typeface.BOLD);
        header.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));

        root.addView(header);
        LinearLayout searchBar = new LinearLayout(this);
        searchBar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        query = new EditText(this);
        query.setTextColor(INK);
        query.setHintTextColor(MUTED);
        query.setBackground(panel(SURFACE, 12));
        query.setPadding(dp(12), dp(10), dp(12), dp(10));
        query.setSingleLine(true);
        query.setHint(word(R.string.message_search_songs_artists_albums, R.string.message_search_songs_artists_albums_en));
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            runSearch();
            return true;
        });
        searchBar.addView(query, new LinearLayout.LayoutParams(0, -2, 1));
        searchBar.addView(button(word(R.string.message_search, R.string.message_search_en), this::runSearch));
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
        now = text(word(R.string.message_not_playing_open_player, R.string.message_not_playing_open_player_en), 14);
        now.setMaxLines(2);
        now.setEllipsize(android.text.TextUtils.TruncateAt.END);
        artwork = new ImageView(this);
        artwork.setContentDescription(word(R.string.message_album_artwork, R.string.message_album_artwork_en));
        artwork.setVisibility(android.view.View.GONE);
        artwork.setScaleType(ImageView.ScaleType.CENTER_CROP);
        LinearLayout.LayoutParams cover = new LinearLayout.LayoutParams(dp(44), dp(44));
        cover.setMarginEnd(dp(8));
        current.addView(artwork, cover);
        current.addView(now, new LinearLayout.LayoutParams(0, -2, 1));
        now.setOnClickListener(v -> showPlayer());
        artwork.setOnClickListener(v -> showPlayer());
        toggle = iconButton(R.drawable.control_play, word(R.string.message_play, R.string.message_play_en), this::togglePlayback);
        current.addView(toggle);
        current.addView(iconButton(R.drawable.control_next, word(R.string.message_next_track, R.string.message_next_track_en), () -> withPlayer(Player::seekToNext)));
        mini.addView(current);
        miniSeek = seekBar();
        mini.addView(miniSeek, new LinearLayout.LayoutParams(-1, dp(22)));
        root.addView(mini);
        // Navigation remains visible on every browsing screen.
        addRow(root, button(word(R.string.nav_home, R.string.nav_home_en), this::showHome),
                button(word(R.string.nav_search, R.string.nav_search_en), this::showSearchLanding),
                button(word(R.string.nav_library, R.string.nav_library_en), this::showLibraryHub),
                button(word(R.string.nav_more, R.string.nav_more_en), this::showMoreHub));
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
        if (saved != null) {
            query.setText(saved.getString("query", ""));
            searchTab = saved.getInt("searchTab", 0);
            switch (saved.getString("screen", "home")) {
                case "search" -> showSearchLanding();
                case "library" -> showLibraryHub();
                case "more" -> showMoreHub();
                default -> { }
            }
            if (saved.getBoolean("player")) showPlayer();
        }
        handler.post(positionTick);
    }

    private int BG = 0xff100f15, SURFACE = 0xff211f2b, INK = 0xfff7f0e5,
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
            } else toast(word(R.string.message_choose_a_track_first, R.string.message_choose_a_track_first_en));
        });
    }
    private void runSearch() {
        ((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(query.getWindowToken(), 0);
        switch (searchTab) {
            case 1 -> showArtistDirectory();
            case 2 -> showAlbumSearch();
            case 3 -> showRadio("", "", query.getText().toString().trim());
            default -> search();
        }
    }

    private String word(int zh, int en) { return getString(english ? en : zh); }

    private void showSearchLanding() {
        currentPage = this::showSearchLanding;
        if (!query.getText().toString().trim().isEmpty()) {
            runSearch();
            return;
        }
        clearPage(word(R.string.nav_search, R.string.nav_search_en));
        currentScreen = "search";
        showSearchTabs();
        query.requestFocus();
    }

    private void showSearchTabs() {
        String[] labels = {word(R.string.message_songs, R.string.message_songs_en), word(R.string.message_artists, R.string.message_artists_en), word(R.string.message_albums, R.string.message_albums_en), word(R.string.message_radio, R.string.message_radio_en)};
        Button[] buttons = new Button[labels.length];
        for (int index = 0; index < labels.length; index++) {
            int selected = index;
            buttons[index] = button(labels[index], () -> {
                searchTab = selected;
                if (query.getText().toString().trim().isEmpty()) showSearchLanding();
                else runSearch();
            });
            if (index == searchTab) buttons[index].setTextColor(GOLD);
        }
        addRow(results, buttons);
    }

    private void showAlbumSearch() {
        currentPage = this::showAlbumSearch;
        clearPage(word(R.string.message_album_search, R.string.message_album_search_en));
        currentScreen = "search";
        showSearchTabs();
        String term = query.getText().toString().trim();
        int request = requestNumber;
        worker.execute(() -> {
            try {
                org.json.JSONArray rows = Catalog.releaseGroups(term);
                runOnUiThread(() -> {
                    if (request != requestNumber || isDestroyed()) return;
                    status.setText("MusicBrainz · " + rows.length() + word(R.string.message_album_records, R.string.message_album_records_en));
                    for (int i = 0; i < rows.length(); i++) {
                        org.json.JSONObject row = rows.optJSONObject(i);
                        if (row == null) continue;
                        String title = row.optString("title"), id = row.optString("id");
                        tile(title, word(R.string.metadata, R.string.metadata_en),
                            () -> showRecordings("", id, title, 0), SURFACE);
                    }
                });
            } catch (Exception e) { runOnUiThread(() -> {
                if (request == requestNumber) retryPage(e, this::showAlbumSearch);
            }); }
        });
    }

    private void retryPage(Exception e, Runnable retry) {
        status.setText(word(R.string.message_load_failed, R.string.message_load_failed_en) + reason(e));
        results.addView(button(word(R.string.message_retry, R.string.message_retry_en), retry));
    }

    private String reason(Throwable e) {
        String value = e.getMessage();
        return value == null ? e.getClass().getSimpleName() : value;
    }

    private void showMoreHub() {
        currentPage = this::showMoreHub;
        clearPage(word(R.string.nav_more, R.string.nav_more_en));
        currentScreen = "more";
        tile(word(R.string.message_discover, R.string.message_discover_en), word(R.string.message_charts_scenes_and_languages, R.string.message_charts_scenes_and_languages_en), this::showDiscover, WINE);
        tile(word(R.string.message_settings, R.string.message_settings_en), word(R.string.message_language_appearance_and_sources, R.string.message_language_appearance_and_sources_en), this::showSettings, SURFACE);
        tile(word(R.string.message_downloads, R.string.message_downloads_en), "", this::showDownloads, SURFACE);
    }

    private void showDiscover() {
        currentPage = this::showDiscover;
        clearPage(word(R.string.message_discover, R.string.message_discover_en));
        tile(word(R.string.message_world_charts, R.string.message_world_charts_en), word(R.string.message_external_official_platforms, R.string.message_external_official_platforms_en), this::showChartsHub, WINE);
        tile(word(R.string.message_scenes, R.string.message_scenes_en), "", this::showScenes, SURFACE);
        tile(word(R.string.message_languages, R.string.message_languages_en), "", () -> selectRegion("za"), SURFACE);
        tile(word(R.string.message_artist_metadata, R.string.message_artist_metadata_en), "", this::showArtistDirectory, SURFACE);
    }

    @Override public void onBackPressed() {
        if (!backPages.isEmpty()) backPages.pop().run();
        else if (currentScreen.equals("home")) super.onBackPressed();
        else showHome();
    }

    private void navigate(Runnable action) {
        Runnable previous = currentPage;
        int generation = requestNumber;
        action.run();
        if (requestNumber == generation || previous == null) return;
        if (currentScreen.equals("home") || currentScreen.equals("more") || currentScreen.equals("library")) {
            backPages.clear();
        } else {
            if (backPages.size() >= 24) backPages.removeLast();
            backPages.push(previous);
        }
    }

    private void clearPage(String title) {
        currentScreen = "detail"; ++requestNumber; displayedGroup = ""; shown.clear(); results.removeAllViews(); status.setText(title);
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
        card.setOnClickListener(v -> navigate(action));
    }
    private void showHome() {
        currentPage = this::showHome;
        clearPage(word(R.string.nav_home, R.string.nav_home_en));
        currentScreen = "home";
        addRow(results, button(word(R.string.message_radio, R.string.message_radio_en), () -> showRadio(region, "")),
                button(word(R.string.nav_library, R.string.nav_library_en), this::showLibraryHub));
        List<Track> history = library.tracks(LibraryStore.HISTORY);
        if (!history.isEmpty()) {
            section(word(R.string.message_recently_played, R.string.message_recently_played_en));
            for (Track t : history.subList(0, Math.min(3, history.size()))) { shown.add(t); addTrackRow(t); }
        }
        section(word(R.string.message_discover_playable_music, R.string.message_discover_playable_music_en));
        int request = requestNumber;
        worker.execute(() -> {
            List<Track> tracks = new ArrayList<>();
            Exception failure = null;
            try { tracks = Catalog.trending(); } catch (Exception e) { failure = e; }
            boolean cached = tracks.isEmpty() && !trendingCache.isEmpty();
            if (cached) tracks = trendingCache;
            else if (!tracks.isEmpty()) trendingCache = tracks;
            String cause = failure == null ? "" : reason(failure);
            if (tracks.isEmpty()) {
                try { tracks = Catalog.Source.COMMONS.search("piano"); } catch (Exception ignored) {}
            }
            List<Track> found = tracks;
            runOnUiThread(() -> {
                if (request != requestNumber || isDestroyed()) return;
                if (!cause.isEmpty()) status.setText(cause + (cached ? word(R.string.message_cached_results_shown, R.string.message_cached_results_shown_en) : ""));
                if (cached) results.addView(button(word(R.string.message_retry_2, R.string.message_retry_2_en), this::showHome));
                if (found.isEmpty()) {
                    tile(word(R.string.message_online_music_unavailable, R.string.message_online_music_unavailable_en),
                         word(R.string.message_retry_or_play_local_music, R.string.message_retry_or_play_local_music_en), this::showHome, SURFACE);
                    addRow(results, button(word(R.string.message_scan_local, R.string.message_scan_local_en), this::requestScan),
                        button(word(R.string.message_open_file, R.string.message_open_file_en), this::pickAudio));
                } else for (Track t : found.subList(0, Math.min(12, found.size()))) {
                    if (shown.stream().noneMatch(x -> x.audio.equals(t.audio))) { shown.add(t); addTrackRow(t); }
                }
            });
        });
    }
    private void showRadio(String code, String language) { showRadio(code, language, ""); }
    private void showRadio(String code, String language, String term) {
        currentPage = () -> showRadio(code, language, term);
        clearPage(word(R.string.message_world_radio, R.string.message_world_radio_en));
        if (!term.isEmpty()) { currentScreen = "search"; showSearchTabs(); }
        section(word(R.string.message_try_in_app_listening_official_player_preset, R.string.message_try_in_app_listening_official_player_preset_en));
        for (Track t : PublicSources.radioParadise()) {
            tile(t.title,word(R.string.message_live_personal_listening_high_data_flac_no_downl, R.string.message_live_personal_listening_high_data_flac_no_downl_en),
                ()->playTrack(t,java.util.Collections.singletonList(t)),WINE);
        }
        if (cleartextRadioEnabled()) {
            Track compatibility = new Track("Radio Paradise · MP3", "Live radio", "Radio Paradise",
                    "Personal live listening", "", RadioPolicy.HTTP_PRESET, "https://radioparadise.com/");
            tile(compatibility.title, word(R.string.cleartext_radio_stream, R.string.cleartext_radio_stream_en),
                    () -> playTrack(compatibility, java.util.Collections.singletonList(compatibility)), SURFACE);
        }
        addRow(results,button(word(R.string.message_all_countries, R.string.message_all_countries_en),()->showRadio("","")),
            button(word(R.string.message_current_region, R.string.message_current_region_en),()->showRadio(region,"")),
            button(word(R.string.message_zulu_radio, R.string.message_zulu_radio_en),()->showRadio("za","zulu")));
        addRow(results,button(word(R.string.message_china, R.string.message_china_en),()->showRadio("cn","")),
            button(word(R.string.message_south_africa, R.string.message_south_africa_en),()->showRadio("za","")),
            button(word(R.string.message_usa, R.string.message_usa_en),()->showRadio("us","")));
        addRow(results,button(word(R.string.message_xhosa, R.string.message_xhosa_en),()->showRadio("za","xhosa")),
            button("Afrikaans",()->showRadio("za","afrikaans")));
        section(word(R.string.message_station_directory_external_listening, R.string.message_station_directory_external_listening_en));
        status.setText(word(R.string.message_loading_radio_browser_directory, R.string.message_loading_radio_browser_directory_en));
        int request = requestNumber;
        worker.execute(()->{
            String key = "radio:" + code + ":" + language + ":" + term;
            org.json.JSONArray rows;
            String error = "";
            try {
                rows = PublicSources.stations(code, language, term);
                if (rows.length() > 0) settings().edit().putString(key, rows.toString()).apply();
            } catch (Exception e) {
                error = reason(e);
                try { rows = new org.json.JSONArray(settings().getString(key, "[]")); }
                catch (org.json.JSONException ignored) { rows = new org.json.JSONArray(); }
            }
            org.json.JSONArray stations = rows;
            String cause = error;
            runOnUiThread(() -> {
                if (request != requestNumber || isDestroyed()) return;
                if (!cause.isEmpty()) {
                    status.setText(word(R.string.message_directory_unavailable, R.string.message_directory_unavailable_en) + cause
                            + (stations.length() > 0 ? word(R.string.message_last_results_shown, R.string.message_last_results_shown_en) : ""));
                    results.addView(button(word(R.string.message_retry, R.string.message_retry_en), () -> showRadio(code, language, term)));
                } else status.setText("Radio Browser · " + stations.length());
                for (int i = 0; i < stations.length(); i++) {
                    org.json.JSONObject station = stations.optJSONObject(i);
                    if (station == null) continue;
                    String id = station.optString("stationuuid"), title = station.optString("name").trim();
                    if (!id.matches("[0-9a-fA-F-]{36}") || title.isEmpty()) continue;
                    String stream = station.optString("url_resolved");
                    if (stream.isEmpty()) stream = station.optString("url");
                    String label = stream.regionMatches(true, 0, "http://", 0, 7)
                            ? word(R.string.directory_http_only, R.string.directory_http_only_en) : "";
                    tile(title, label + station.optString("country") + " · " + station.optString("language")
                            + " · " + word(R.string.external, R.string.external_en),
                        () -> open("https://www.radio-browser.info/history/" + id), SURFACE);
                }
                if (stations.length() == 0 && cause.isEmpty()) tile(word(R.string.message_no_matching_stations, R.string.message_no_matching_stations_en),
                        word(R.string.message_try_all_countries, R.string.message_try_all_countries_en), () -> showRadio("", ""), SURFACE);
            });
        });
    }

    private void showChartsHub() {
        currentPage = this::showChartsHub;
        clearPage(word(R.string.message_world_charts_choose_region, R.string.message_world_charts_choose_region_en));
        String[][] regions = {{"cn","中国","China"},{"za","南非","South Africa"},{"us","美国","USA"},
            {"gb","英国","UK"},{"jp","日本","Japan"},{"kr","韩国","South Korea"},
            {"in","印度","India"},{"br","巴西","Brazil"}};
        for (int i=0;i<regions.length;i+=2) {
            String[] a=regions[i], b=regions[i+1];
            addRow(results, button(tr(a[1],a[2]), () -> selectRegion(a[0])),
                button(tr(b[1],b[2]), () -> selectRegion(b[0])));
        }
        tile(word(R.string.message_all_countries_and_regions, R.string.message_all_countries_and_regions_en), word(R.string.message_choose_another_region, R.string.message_choose_another_region_en), this::chooseRegion, SURFACE);
        tile(word(R.string.message_current_region_chart, R.string.message_current_region_chart_en), region.toUpperCase(java.util.Locale.ROOT), () -> showCountryChart(region), WINE);
        tile(word(R.string.message_audius_trending, R.string.message_audius_trending_en), word(R.string.message_separate_playable_source_not_a_national_chart, R.string.message_separate_playable_source_not_a_national_chart_en), this::showTrending, SURFACE);
    }
    private void selectRegion(String code) {
        region = code; settings().edit().putString("region", region).apply(); showCountryChart(region);
    }
    private void showLibraryHub() {
        currentPage = this::showLibraryHub;
        clearPage(word(R.string.message_my_music, R.string.message_my_music_en));
        currentScreen = "library";
        tile(word(R.string.message_favorites, R.string.message_favorites_en), library.tracks(LibraryStore.FAVORITES).size() + word(R.string.message_tracks, R.string.message_tracks_en),
            () -> render(word(R.string.message_favorites, R.string.message_favorites_en), library.tracks(LibraryStore.FAVORITES), LibraryStore.FAVORITES), WINE);
        tile(word(R.string.message_history, R.string.message_history_en), library.tracks(LibraryStore.HISTORY).size() + word(R.string.message_tracks, R.string.message_tracks_en),
            () -> render(word(R.string.message_history, R.string.message_history_en), library.tracks(LibraryStore.HISTORY), LibraryStore.HISTORY), SURFACE);
        addRow(results, button(word(R.string.message_scan_local, R.string.message_scan_local_en), this::requestScan), button(word(R.string.message_open_file, R.string.message_open_file_en), this::pickAudio));
        addRow(results, button(word(R.string.message_downloads_2, R.string.message_downloads_2_en), this::showDownloads), button(word(R.string.message_new_playlist, R.string.message_new_playlist_en), () -> newPlaylist(null)));
        tile(word(R.string.message_music_sources, R.string.message_music_sources_en),word(R.string.message_local_music_community_sources_world_radio, R.string.message_local_music_community_sources_world_radio_en),this::showSourceCenter,SURFACE);
        section(word(R.string.message_my_playlists, R.string.message_my_playlists_en));
        for (String name : library.playlists()) tile(name, library.tracks(name).size() + word(R.string.message_tracks, R.string.message_tracks_en), () -> render(name, library.tracks(name), name), SURFACE);
    }
    private void showSourceCenter() {
        currentPage = this::showSourceCenter;
        clearPage(word(R.string.message_music_source_center, R.string.message_music_source_center_en));
        tile(word(R.string.message_local_audio, R.string.message_local_audio_en),word(R.string.message_on_this_device, R.string.message_on_this_device_en),this::pickAudio,WINE);
        tile(word(R.string.message_add_a_personal_source, R.string.message_add_a_personal_source_en), "M3U · PLS · RSS · HTTPS", this::addPersonalSource, WINE);
        tile(word(R.string.message_my_personal_sources, R.string.message_my_personal_sources_en), word(R.string.message_stored_on_this_device, R.string.message_stored_on_this_device_en),
            () -> render(word(R.string.message_my_personal_sources, R.string.message_my_personal_sources_en), library.tracks(PersonalSources.GROUP), PersonalSources.GROUP), SURFACE);
        tile(word(R.string.message_contribute_public_sources, R.string.message_contribute_public_sources_en),word(R.string.message_reviewed_before_integration, R.string.message_reviewed_before_integration_en),this::showSourceContribution,SURFACE);
        tile(word(R.string.message_world_radio, R.string.message_world_radio_en),"Radio Browser · Radio Paradise",()->showRadio(region,""),SURFACE);
        tile(word(R.string.message_built_in_music_providers, R.string.message_built_in_music_providers_en),"Audius · Wikimedia Commons · Openverse · Internet Archive",()->{
            new AlertDialog.Builder(this).setMessage(word(R.string.message_only_permitted_content_is_played_new_providers, R.string.message_only_permitted_content_is_played_new_providers_en)).setPositiveButton("OK",null).show();
        },SURFACE);
        tile(word(R.string.message_report_unavailable_source_or_rights_issue, R.string.message_report_unavailable_source_or_rights_issue_en),word(R.string.message_public_github_feedback, R.string.message_public_github_feedback_en),this::showFeedback,SURFACE);
    }

    private void showSettings() {
        currentPage = this::showSettings;
        clearPage(word(R.string.message_settings_and_help, R.string.message_settings_and_help_en));
        addRow(results, button(word(R.string.message_language, R.string.message_language_en), this::chooseLanguage), button(word(R.string.message_region, R.string.message_region_en), this::chooseRegion));
        results.addView(button(word(R.string.message_appearance, R.string.message_appearance_en), this::chooseTheme));
        android.widget.Switch cleartext = new android.widget.Switch(this);
        cleartext.setText(word(R.string.cleartext_radio_setting, R.string.cleartext_radio_setting_en));
        cleartext.setTextColor(INK);
        cleartext.setMinHeight(dp(48));
        cleartext.setChecked(cleartextRadioEnabled());
        cleartext.setOnCheckedChangeListener((view, enabled) -> {
            if (enabled) {
                new AlertDialog.Builder(this)
                        .setTitle(word(R.string.cleartext_radio_setting, R.string.cleartext_radio_setting_en))
                        .setMessage(word(R.string.cleartext_radio_risk, R.string.cleartext_radio_risk_en))
                        .setPositiveButton(android.R.string.ok, (dialog, which) ->
                                settings().edit().putBoolean(RadioPolicy.ALLOW_CLEARTEXT, true).apply())
                        .setNegativeButton(android.R.string.cancel, (dialog, which) -> view.setChecked(false))
                        .setOnCancelListener(dialog -> view.setChecked(false)).show();
            } else {
                settings().edit().putBoolean(RadioPolicy.ALLOW_CLEARTEXT, false).apply();
                if (controller != null && controller.getCurrentMediaItem() != null
                        && RadioPolicy.HTTP_PRESET.equals(controller.getCurrentMediaItem().mediaId)) {
                    controller.stop();
                    controller.clearMediaItems();
                }
            }
        });
        results.addView(cleartext);
        addRow(results, button(word(R.string.message_updates, R.string.message_updates_en), () -> open(RELEASES)), button(word(R.string.message_feedback, R.string.message_feedback_en), this::showFeedback));
        tile(word(R.string.message_music_source_center, R.string.message_music_source_center_en),word(R.string.message_built_in_and_community_sources, R.string.message_built_in_and_community_sources_en),this::showSourceCenter,WINE);
        tile(word(R.string.message_contribute_music_sources, R.string.message_contribute_music_sources_en), word(R.string.message_suggest_authorized_platforms_apis_radio_or_orig, R.string.message_suggest_authorized_platforms_apis_radio_or_orig_en),
            this::showSourceContribution, WINE);
        tile(word(R.string.message_sources_and_rights, R.string.message_sources_and_rights_en), "Audius · Wikimedia Commons · Openverse · Internet Archive · Radio Browser", () ->
            new AlertDialog.Builder(this).setMessage(word(R.string.message_playback_and_downloads_respect_source_permissio, R.string.message_playback_and_downloads_respect_source_permissio_en)).setPositiveButton(word(R.string.message_close, R.string.message_close_en), null).show(), SURFACE);
    }
    private void chooseTheme() {
        String[] values = {"system", "light", "dark"};
        new AlertDialog.Builder(this).setTitle(word(R.string.message_appearance_2, R.string.message_appearance_2_en))
            .setItems(new String[]{word(R.string.message_system, R.string.message_system_en), word(R.string.message_light, R.string.message_light_en), word(R.string.message_dark, R.string.message_dark_en)}, (dialog, index) -> {
                settings().edit().putString("theme", values[index]).apply();
                recreate();
            }).show();
    }

    private void addPersonalSource() {
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        EditText title = new EditText(this), url = new EditText(this);
        title.setHint(word(R.string.message_display_name, R.string.message_display_name_en));
        url.setHint("https://");
        url.setSingleLine(true);
        url.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        android.widget.Spinner format = new android.widget.Spinner(this);
        format.setAdapter(new android.widget.ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
            new String[]{word(R.string.message_direct_audio, R.string.message_direct_audio_en), "M3U", "PLS", "Podcast RSS"}));
        fields.addView(title); fields.addView(url); fields.addView(format);
        new AlertDialog.Builder(this).setTitle(word(R.string.message_add_a_personal_source, R.string.message_add_a_personal_source_en))
            .setMessage(word(R.string.message_add_https_links_you_may_use_entries_stay_on_thi, R.string.message_add_https_links_you_may_use_entries_stay_on_thi_en))
            .setView(fields).setNegativeButton(word(R.string.message_cancel, R.string.message_cancel_en), null)
            .setPositiveButton(word(R.string.message_import, R.string.message_import_en), (dialog, which) -> {
                String label = title.getText().toString().trim(), address = url.getText().toString().trim();
                PersonalSources.Format type = PersonalSources.Format.values()[format.getSelectedItemPosition()];
                if (!Track.https(address)) { toast(word(R.string.message_enter_a_valid_https_link, R.string.message_enter_a_valid_https_link_en)); return; }
                worker.execute(() -> {
                    try {
                        List<Track> tracks = PersonalSources.load(label, address, type);
                        runOnUiThread(() -> {
                            if (isDestroyed()) return;
                            for (int i = tracks.size() - 1; i >= 0; i--) library.add(PersonalSources.GROUP, tracks.get(i));
                            render(word(R.string.message_my_personal_sources, R.string.message_my_personal_sources_en), library.tracks(PersonalSources.GROUP), PersonalSources.GROUP);
                        });
                    } catch (Exception e) { runOnUiThread(() -> toast(reason(e))); }
                });
            }).show();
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
        if (controller == null || controller.getMediaItemCount() == 0) { toast(word(R.string.message_queue_is_empty, R.string.message_queue_is_empty_en)); return; }
        String[] labels = new String[controller.getMediaItemCount()];
        for (int i=0;i<labels.length;i++) labels[i] = String.valueOf(controller.getMediaItemAt(i).mediaMetadata.title);
        new AlertDialog.Builder(this).setTitle(word(R.string.message_play_queue, R.string.message_play_queue_en)).setSingleChoiceItems(labels, controller.getCurrentMediaItemIndex(), (d,i) -> {
            controller.seekToDefaultPosition(i); controller.prepare(); controller.play(); d.dismiss();
        }).setNegativeButton(word(R.string.message_close, R.string.message_close_en), null).show();
    }
    private int getThemeDialog() {
        return INK == 0xff241920 ? android.R.style.Theme_Material_Light_NoActionBar : android.R.style.Theme_Material_NoActionBar;
    }

    private void showPlayer() {
        if (playerDialog != null && playerDialog.isShowing()) return;
        LinearLayout page = new LinearLayout(this); page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20),dp(12),dp(20),dp(12)); page.setBackgroundColor(BG);
        ImageView large = new ImageView(this); large.setScaleType(ImageView.ScaleType.CENTER_CROP);
        large.setBackground(panel(WINE, 20)); large.setImageResource(org.lishi.music.R.drawable.gm_king_icon);
        page.addView(large, new LinearLayout.LayoutParams(-1,dp(220)));
        TextView song = text("",22); song.setTypeface(null, android.graphics.Typeface.BOLD); page.addView(song);
        TextView artist = text("",15); artist.setTextColor(MUTED); page.addView(artist);
        android.widget.SeekBar progress = seekBar(); page.addView(progress);
        TextView time = text("",13); page.addView(time);
        Button play = iconButton(R.drawable.control_play, word(R.string.message_play, R.string.message_play_en), this::togglePlayback);
        addRow(page,iconButton(R.drawable.control_previous, word(R.string.message_previous_track, R.string.message_previous_track_en), () -> withPlayer(Player::seekToPrevious)),
                play, iconButton(R.drawable.control_next, word(R.string.message_next_track, R.string.message_next_track_en), () -> withPlayer(Player::seekToNext)));
        Button random = iconButton(R.drawable.control_shuffle, word(R.string.message_shuffle, R.string.message_shuffle_en), () -> withPlayer(p -> p.setShuffleModeEnabled(!p.getShuffleModeEnabled())));
        Button loop = iconButton(R.drawable.control_repeat, word(R.string.message_repeat, R.string.message_repeat_en), () -> withPlayer(p -> p.setRepeatMode((p.getRepeatMode()+1)%3)));
        addRow(page,random,loop,button(word(R.string.message_queue, R.string.message_queue_en),this::showQueue));
        addRow(page,button(word(R.string.message_lyrics, R.string.message_lyrics_en),this::showLyrics),button(word(R.string.message_favorite, R.string.message_favorite_en),()->{
            Track t=activeTrack(); if(t!=null){library.add(LibraryStore.FAVORITES,t);toast(word(R.string.message_saved, R.string.message_saved_en));}
        }),button(word(R.string.message_more, R.string.message_more_en),()->{Track t=activeTrack();if(t!=null)trackOptions(t);}));
        ScrollView scroll = new ScrollView(this);scroll.addView(page);
        android.app.Dialog dialog = new android.app.Dialog(this, getThemeDialog());
        page.addView(button(word(R.string.message_back, R.string.message_back_en), dialog::dismiss), 0);
        dialog.setContentView(scroll);
        playerDialog = dialog;
        dialog.setOnDismissListener(d -> { if (playerDialog == dialog) playerDialog = null; });
        dialog.show();
        if (dialog.getWindow() != null) dialog.getWindow().setLayout(-1, -1);
        Runnable update = new Runnable(){
            @Override public void run(){
                if(!dialog.isShowing()||isDestroyed())return;
                MediaItem item=controller==null?null:controller.getCurrentMediaItem();
                song.setText(item==null?word(R.string.message_not_playing, R.string.message_not_playing_en):item.mediaMetadata.title);
                artist.setText(item==null?"":item.mediaMetadata.artist);
                if(artwork.getDrawable()!=null)large.setImageDrawable(artwork.getDrawable());
                else large.setImageResource(org.lishi.music.R.drawable.gm_king_icon);
                if(!Boolean.TRUE.equals(progress.getTag()))syncSeek(progress);
                time.setText(controller==null?"--:--":clock(controller.getCurrentPosition())+" / "+clock(controller.getDuration()));
                boolean playing = controller != null && controller.isPlaying();
                setIcon(play, playing ? R.drawable.control_pause : R.drawable.control_play,
                        playing ? word(R.string.message_pause, R.string.message_pause_en) : word(R.string.message_play, R.string.message_play_en), true);
                boolean randomOn = controller != null && controller.getShuffleModeEnabled();
                int mode = controller == null ? Player.REPEAT_MODE_OFF : controller.getRepeatMode();
                setIcon(random, R.drawable.control_shuffle, randomOn ? word(R.string.message_turn_shuffle_off, R.string.message_turn_shuffle_off_en) :
                        word(R.string.message_turn_shuffle_on, R.string.message_turn_shuffle_on_en), randomOn);
                setIcon(loop, mode == Player.REPEAT_MODE_ONE ? R.drawable.control_repeat_one : R.drawable.control_repeat,
                        repeat.getText().toString(), mode != Player.REPEAT_MODE_OFF);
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
                        String cause = playbackReason(error);
                        if (!tryAlternate(cause)) now.setText(word(R.string.message_playback_failed, R.string.message_playback_failed_en) + cause);
                    }
                });
                updatePlayback();
            } catch (Exception e) {
                now.setText(word(R.string.message_player_connection_failed, R.string.message_player_connection_failed_en));
            }
        }, getMainExecutorCompat());
    }

    private java.util.concurrent.Executor getMainExecutorCompat() { return this::runOnUiThread; }

    private void withPlayer(java.util.function.Consumer<MediaController> action) {
        if (controller == null) toast(word(R.string.message_connecting_player, R.string.message_connecting_player_en));
        else action.accept(controller);
    }

    private void updatePlayback() {
        MediaItem item = controller.getCurrentMediaItem();
        boolean playing = controller.isPlaying();
        setIcon(toggle, playing ? R.drawable.control_pause : R.drawable.control_play,
                playing ? word(R.string.message_pause, R.string.message_pause_en) : word(R.string.message_play, R.string.message_play_en), true);
        shuffle.setText(controller.getShuffleModeEnabled() ? word(R.string.message_shuffle_on, R.string.message_shuffle_on_en) : word(R.string.message_shuffle_off, R.string.message_shuffle_off_en));
        repeat.setText(switch (controller.getRepeatMode()) {
            case Player.REPEAT_MODE_ONE -> word(R.string.message_repeat_one, R.string.message_repeat_one_en);
            case Player.REPEAT_MODE_ALL -> word(R.string.message_repeat_all, R.string.message_repeat_all_en);
            case Player.REPEAT_MODE_OFF -> word(R.string.message_in_order, R.string.message_in_order_en);
            default -> word(R.string.message_in_order, R.string.message_in_order_en);
        });
        updateArtwork(item == null ? null : item.mediaMetadata.artworkUri);
        if (controller.getPlayerError() != null) return;
        if (item == null) {
            now.setText(word(R.string.message_not_playing, R.string.message_not_playing_en));
            return;
        }
        String state = controller.getPlaybackState() == Player.STATE_BUFFERING ? word(R.string.message_buffering, R.string.message_buffering_en)
                : controller.isPlaying() ? word(R.string.message_playing, R.string.message_playing_en)
                : controller.getPlaybackState() == Player.STATE_ENDED ? word(R.string.message_finished, R.string.message_finished_en) : word(R.string.message_paused, R.string.message_paused_en);
        now.setText(state + " · " + item.mediaMetadata.title + " · " + item.mediaMetadata.artist
                + (retryTrace.isEmpty() ? "" : "\n" + retryTrace));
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
        currentPage = () -> search(expectedArtist);
        String term = query.getText().toString().trim();
        if (term.isEmpty()) { showSearchLanding(); return; }
        clearPage(word(R.string.message_song_search, R.string.message_song_search_en));
        currentScreen = "search";
        searchTab = 0;
        showSearchTabs();
        searchWord = term;
        searchArtist = expectedArtist;
        searchPage = 0;
        searchCandidates.clear();
        addPlatforms(results, expectedArtist.isEmpty() ? term : expectedArtist + " " + term, "");
        String key = region + "|" + term + "|" + expectedArtist;
        List<Track> cached = songCache.get(key);
        if (cached != null) {
            searchCandidates.addAll(cached);
            for (Track track : cached) showSongMatch(track);
        }
        searchFooter = new LinearLayout(this);
        searchFooter.setOrientation(LinearLayout.VERTICAL);
        results.addView(searchFooter);
        loadSongPage(key);
    }

    private void showSongMatch(Track track) {
        if (shown.stream().anyMatch(x -> x.kind() == track.kind() && (x.audio.equals(track.audio)
                && !track.audio.isEmpty() || x.page.equals(track.page) && !track.page.isEmpty()
                || SearchMatch.sameRecording(x, track)))) return;
        shown.add(track);
        addTrackRow(track);
    }

    private void loadSongPage(String key) {
        int request = requestNumber, page = searchPage;
        String term = searchWord, artist = searchArtist, storefront = region;
        Catalog.Source[] sources = Catalog.Source.values();
        pendingSources = sources.length;
        searchFooter.removeAllViews();
        status.setText(word(R.string.message_searching_sources, R.string.message_searching_sources_en));
        ArrayList<String> reports = new ArrayList<>();
        for (Catalog.Source source : sources) {
            worker.execute(() -> {
                List<Track> matches = java.util.Collections.emptyList();
                String summary;
                try {
                    matches = source.search(term, page, storefront);
                    summary = source.label + " " + matches.size();
                } catch (Exception ex) { summary = source.label + " · " + reason(ex); }
                List<Track> received = matches;
                String message = summary;
                runOnUiThread(() -> {
                    if (request != requestNumber || isDestroyed()) return;
                    reports.add(message);
                    for (Track track : received) {
                        if (!artist.isEmpty() && (!SearchMatch.sameArtist(artist, track.creator)
                                || track.playable() && SearchMatch.externalArtist(artist))) continue;
                        if (searchCandidates.stream().noneMatch(x -> x.kind() == track.kind()
                                && (x.playable() ? x.audio.equals(track.audio) : x.page.equals(track.page))))
                            searchCandidates.add(track);
                        results.removeView(searchFooter);
                        showSongMatch(track);
                        results.addView(searchFooter);
                    }
                    if (--pendingSources != 0) return;
                    if (!searchCandidates.isEmpty()) {
                        if (songCache.size() >= 8 && !songCache.containsKey(key))
                            songCache.remove(songCache.keySet().iterator().next());
                        songCache.put(key, new ArrayList<>(searchCandidates));
                    }
                    long full = shown.stream().filter(Track::playable).count();
                    status.setText(shown.size() + word(R.string.message_results_full_tracks, R.string.message_results_full_tracks_en) + full
                            + "\n" + String.join(" · ", reports));
                    if (full == 0) searchFooter.addView(text(word(R.string.message_no_licensed_in_app_match_try_the_official_platf, R.string.message_no_licensed_in_app_match_try_the_official_platf_en), 14));
                    if (page < 4) searchFooter.addView(button(word(R.string.message_load_more, R.string.message_load_more_en), () -> {
                        searchPage++;
                        loadSongPage(key);
                    }));
                    searchFooter.addView(button(word(R.string.message_retry_this_page, R.string.message_retry_this_page_en), () -> loadSongPage(key)));
                });
            });
        }
    }

    private void addPlatforms(LinearLayout target, String term, String applePage) {
        String escaped = Uri.encode(term);
        target.addView(text(word(R.string.external, R.string.external_en), 13));
        addRow(target,
                button("Apple Music", () -> open(Track.https(applePage) ? applePage :
                        "https://music.apple.com/" + region + "/search?term=" + escaped)),
                button("Spotify", () -> open("https://open.spotify.com/search/" + escaped)),
                button("YouTube Music", () -> open("https://music.youtube.com/search?q=" + escaped)));
    }

    private static String knownArtist(String name) {
        String key=SearchMatch.normalize(name);
        if(java.util.Arrays.asList("刘德华","劉德華","andylau","lautakwah").contains(key)) return "f738bc44-5806-4013-aee4-5469c0c2ec30";
        if(java.util.Arrays.asList("张学友","張學友","jackycheung","cheunghokyau").contains(key)) return "a2cab261-63cc-4ccf-8023-6b6e8588bb62";
        if(key.equals("busimhlongo"))return "dc37528a-4dad-40c9-9cf2-e36ba326606d";
        return "";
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
        TextView info=text(title+" · "+artist+" · "+word(R.string.metadata, R.string.metadata_en),16);
        parent.addView(info);
        parent.addView(button(word(R.string.message_find_full_audio, R.string.message_find_full_audio_en),()->{query.setText(title);search(artist);}));
        addPlatforms(parent, artist + " " + title, "");
        if(id.matches("[0-9a-fA-F-]{36}")) info.setOnClickListener(v->open("https://musicbrainz.org/recording/"+id));
    }

    private void showRecordings(String artistId,String group,String title,int offset) {
        currentPage = () -> showRecordings(artistId, group, title, offset);
        clearPage(title+word(R.string.message_recordings_metadata_only, R.string.message_recordings_metadata_only_en));
        if(!artistId.isEmpty())results.addView(button(word(R.string.message_albums_2, R.string.message_albums_2_en),()->showArtistAlbums(artistId,title,0)));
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
                    status.setText(title+" · MusicBrainz · "+count+word(R.string.message_records_full_playback_not_guaranteed, R.string.message_records_full_playback_not_guaranteed_en));
                    if(offset>0)results.addView(button(word(R.string.message_previous_page, R.string.message_previous_page_en),()->showRecordings(artistId,group,title,offset-50)));
                    if(rows.length()==50&&offset<10000)results.addView(button(word(R.string.message_next_page, R.string.message_next_page_en),()->showRecordings(artistId,group,title,offset+50)));
                });
            }catch(Exception e){runOnUiThread(()->{if(request==requestNumber&&!isDestroyed())status.setText(word(R.string.message_recording_lookup_failed, R.string.message_recording_lookup_failed_en)+" · "+e.getClass().getSimpleName());});}
        });
    }

    private void showSourceContribution() {
        new AlertDialog.Builder(this)
                .setTitle(word(R.string.message_community_music_sources, R.string.message_community_music_sources_en))
                .setMessage(word(R.string.message_submit_an_official_source_permission_evidence_c, R.string.message_submit_an_official_source_permission_evidence_c_en))
                .setPositiveButton(word(R.string.message_submit_public_source, R.string.message_submit_public_source_en), (d,w) ->
                    open("https://github.com/cm11234567890cm-eng/Lishi-Music-Android/issues/new?template=music_source.md"))
                .setNeutralButton(word(R.string.message_contribution_guide, R.string.message_contribution_guide_en), (d,w) ->
                    open("https://github.com/cm11234567890cm-eng/Lishi-Music-Android/blob/dev/v0.3-search-quality/docs/SOURCE-CONTRIBUTIONS.md"))
                .setNegativeButton(word(R.string.message_cancel, R.string.message_cancel_en), null).show();
    }

    private void showFeedback() {
        new AlertDialog.Builder(this).setTitle(word(R.string.message_global_music_feedback, R.string.message_global_music_feedback_en))
                .setMessage(word(R.string.message_report_bugs_suggest_features_or_request_languag, R.string.message_report_bugs_suggest_features_or_request_languag_en))
                .setPositiveButton(word(R.string.message_submit_feedback, R.string.message_submit_feedback_en), (d, w) ->
                        open("https://github.com/cm11234567890cm-eng/Lishi-Music-Android/issues/new/choose"))
                .setNeutralButton(word(R.string.message_browse_suggestions, R.string.message_browse_suggestions_en), (d, w) ->
                        open("https://github.com/cm11234567890cm-eng/Lishi-Music-Android/issues"))
                .setNegativeButton(word(R.string.message_close, R.string.message_close_en), null).show();
    }

    private void showScenes() {
        currentPage = this::showScenes;
        ++requestNumber;
        displayedGroup = "";
        shown.clear();
        results.removeAllViews();
        status.setText(word(R.string.message_music_for_every_moment_choose_an_activity, R.string.message_music_for_every_moment_choose_an_activity_en));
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
    }

    private void saveScene(String[] mode) {
        if(shown.isEmpty()){toast(word(R.string.message_no_tracks_to_save, R.string.message_no_tracks_to_save_en));return;}
        ArrayList<Track> snapshot=new ArrayList<>(shown);
        EditText name=new EditText(this);name.setSingleLine(true);name.setText(tr(mode[0],mode[1]));
        new AlertDialog.Builder(this).setTitle(word(R.string.message_save_scene_playlist, R.string.message_save_scene_playlist_en)).setView(name)
            .setNegativeButton(word(R.string.message_cancel, R.string.message_cancel_en),null).setPositiveButton(word(R.string.message_save, R.string.message_save_en),(d,w)->{
                String n=name.getText().toString().trim();
                if(!library.create(n)){toast(word(R.string.message_empty_or_existing_name, R.string.message_empty_or_existing_name_en));return;}
                for(Track t:snapshot)library.add(n,t);
                toast(word(R.string.message_playlist_saved, R.string.message_playlist_saved_en));
            }).show();
    }

    private void showScene(String[] mode) {
        currentPage = () -> showScene(mode);
        ++requestNumber;
        displayedGroup = "";
        shown.clear();
        results.removeAllViews();
        status.setText(tr(mode[0], mode[1]) + word(R.string.message_scene_discovery, R.string.message_scene_discovery_en));
        if (mode[1].equals("Business") || mode[1].equals("Dining")) {
            results.addView(text(word(R.string.message_public_performance_requires_appropriate_permiss, R.string.message_public_performance_requires_appropriate_permiss_en), 16));
            results.addView(button(word(R.string.message_choose_licensed_local_file, R.string.message_choose_licensed_local_file_en), this::pickAudio));
            results.addView(button(word(R.string.message_browse_local_music_verify_rights, R.string.message_browse_local_music_verify_rights_en), this::requestScan));
            return;
        }
        if (mode[1].equals("Driving")) {
            results.addView(text(word(R.string.message_choose_music_while_parked_use_vehicle_or_system, R.string.message_choose_music_while_parked_use_vehicle_or_system_en), 14));
            Button play = button(word(R.string.message_play_pause, R.string.message_play_pause_en), () -> withPlayer(p -> {
                if (p.isPlaying()) p.pause();
                else if (p.getMediaItemCount() > 0) p.play();
            }));
            play.setMinHeight(dp(64));
            results.addView(play);
            Button next = button(word(R.string.message_next, R.string.message_next_en), () -> withPlayer(Player::seekToNext));
            next.setMinHeight(dp(64));
            results.addView(next);
        }
        if (mode[1].equals("Children")) {
            results.addView(text(word(R.string.message_content_ratings_are_not_verified_parents_should, R.string.message_content_ratings_are_not_verified_parents_should_en),14));
            results.addView(button(word(R.string.message_choose_local_children_s_music, R.string.message_choose_local_children_s_music_en),this::pickAudio));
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
            results.addView(text(word(R.string.message_auto_loaded_genre_picks_audius_not_verified_for, R.string.message_auto_loaded_genre_picks_audius_not_verified_for_en),14));
            addRow(results,button(word(R.string.message_play_all, R.string.message_play_all_en),()->{if(shown.isEmpty())toast(word(R.string.message_playlist_not_loaded, R.string.message_playlist_not_loaded_en));else playTrack(shown.get(0),shown);}),
                button(word(R.string.message_save_playlist, R.string.message_save_playlist_en),()->saveScene(mode)));
            int request=requestNumber;
            worker.execute(()->{
                ArrayList<Track> tracks=new ArrayList<>();
                for(String genre:genres){
                    try{for(Track t:Catalog.genreTracks(genre))if(tracks.stream().noneMatch(x->x.audio.equals(t.audio))&&tracks.size()<40)tracks.add(t);}catch(Exception ignored){}
                }
                runOnUiThread(()->{
                    if(request!=requestNumber||isDestroyed())return;
                    status.setText(tr(mode[0],mode[1])+" · Audius · "+tracks.size()+word(R.string.message_candidates, R.string.message_candidates_en));
                    for(Track t:tracks){shown.add(t);addTrackRow(t);}
                    if(tracks.isEmpty())tile(word(R.string.message_no_playlist_available, R.string.message_no_playlist_available_en),word(R.string.message_retry, R.string.message_retry_en),()->showScene(mode),WINE);
                });
            });
        }else {
            results.addView(text(word(R.string.message_no_verified_automatic_festival_playlist_yet, R.string.message_no_verified_automatic_festival_playlist_yet_en),14));
            for(int i=2;i<mode.length;i++){String term=mode[i];results.addView(button(term,()->{query.setText(term);runSearch();}));}
        }
        results.addView(button(word(R.string.message_my_library, R.string.message_my_library_en), this::showLibraryHub));
    }

    private void chooseRegion() {
        String[] codes = java.util.Locale.getISOCountries();
        java.util.Locale locale = english ? java.util.Locale.ENGLISH : java.util.Locale.SIMPLIFIED_CHINESE;
        java.util.Arrays.sort(codes, java.util.Comparator.comparing(code ->
                new java.util.Locale("", code).getDisplayCountry(locale)));
        String[] names = new String[codes.length];
        for (int i = 0; i < codes.length; i++)
            names[i] = new java.util.Locale("", codes[i]).getDisplayCountry(locale) + " (" + codes[i] + ")";
        new AlertDialog.Builder(this).setTitle(word(R.string.message_select_a_country_or_region, R.string.message_select_a_country_or_region_en))
                .setItems(names, (dialog, index) -> {
                    region = codes[index].toLowerCase(java.util.Locale.ROOT);
                    settings().edit().putString("region", region).apply();
                    showCountryChart(region);
                }).setNegativeButton(word(R.string.message_cancel, R.string.message_cancel_en), null).show();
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
        results.addView(text(word(R.string.message_south_africa_languages_and_cultures, R.string.message_south_africa_languages_and_cultures_en), 20));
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
        results.addView(text(word(R.string.message_curated_playlists_external_playback, R.string.message_curated_playlists_external_playback_en), 18));
        org.json.JSONArray playlists = directory.playlists();
        for (int i = 0; i < playlists.length(); i++) {
            org.json.JSONObject row = playlists.optJSONObject(i);
            if (row != null) results.addView(button(row.optString("title"), () -> open(row.optString("url"))));
        }
        results.addView(text(word(R.string.message_south_africa_top_100_apple_music, R.string.message_south_africa_top_100_apple_music_en), 20));
    }

    private void showLanguageDiscovery(String language) {
        currentPage = () -> showLanguageDiscovery(language);
        ++requestNumber;
        displayedGroup = "";
        shown.clear();
        results.removeAllViews();
        status.setText(language + word(R.string.message_language_discovery_not_a_verified_language_char, R.string.message_language_discovery_not_a_verified_language_char_en));
        if (language.equals("Afrikaans")) {
            results.addView(button("Apple Music Afrikaans", () -> open("https://music.apple.com/za/curator/apple-music-afrikaans/982300891")));
        } else if (language.equals("isiZulu")) {
            tile(word(R.string.message_maskandi_hits, R.string.message_maskandi_hits_en),word(R.string.message_apple_music_playlist_external_playback, R.string.message_apple_music_playlist_external_playback_en),
                () -> open("https://music.apple.com/za/playlist/maskandi-hits/pl.1b3f12458535471d97fc6891a7487b07"),WINE);
            tile(word(R.string.message_maskandi_essentials, R.string.message_maskandi_essentials_en),word(R.string.message_apple_music_playlist_external_playback, R.string.message_apple_music_playlist_external_playback_en),
                () -> open("https://music.apple.com/za/playlist/maskandi-essentials/pl.4fe0473b939e4e5e884c9fcc4db57d0f"),SURFACE);
            tile(word(R.string.message_zulu_radio_directory, R.string.message_zulu_radio_directory_en),"Radio Browser",()->showRadio("za","zulu"),SURFACE);
            section(word(R.string.message_maskandi_artist_discovery, R.string.message_maskandi_artist_discovery_en));
            results.addView(text(word(R.string.message_artists_from_apple_music_maskandi_mbaqanga_song, R.string.message_artists_from_apple_music_maskandi_mbaqanga_song_en),13));
            for(String artist:new String[]{"Khuzani","Mthandeni SK","Phuzekhemisi","Busi Mhlongo","Shwi no Mtekhala","Bhekumuzi Luthuli"}){
                addRow(results,button(artist,()->{query.setText(artist);showArtistDirectory();}),
                    button(word(R.string.message_official_music_search, R.string.message_official_music_search_en),()->open("https://music.apple.com/za/search?term="+Uri.encode(artist))));
            }
            tile("Ukhozi FM",word(R.string.message_sabc_isizulu_radio_music_and_talk_external_list, R.string.message_sabc_isizulu_radio_music_and_talk_external_list_en),
                () -> open("https://sabc-plus.com/radio/332/Ukhozi-FM"),SURFACE);
            tile(word(R.string.message_discover_playable_maskandi_tracks, R.string.message_discover_playable_maskandi_tracks_en),word(R.string.message_keyword_candidates_not_verified_language_labels, R.string.message_keyword_candidates_not_verified_language_labels_en),
                () -> { query.setText("Maskandi"); runSearch(); },SURFACE);
        } else if (language.equals("isiXhosa")) {
            results.addView(button("Yanga Chief Essentials · Xhosa rap", () -> open("https://music.apple.com/za/playlist/yanga-chief-essentials/pl.5f0c43436d11493e8f94124e2e2a4e5f")));
        }
        results.addView(text(word(R.string.message_playlists_may_contain_multiple_languages_keywor, R.string.message_playlists_may_contain_multiple_languages_keywor_en), 14));
        if (!language.equals("isiZulu")) results.addView(button(word(R.string.message_search_candidates_by_language_keyword, R.string.message_search_candidates_by_language_keyword_en), () -> {
            query.setText(language);
            search();
        }));
        results.addView(button(word(R.string.message_browse_south_african_music, R.string.message_browse_south_african_music_en), () -> open("https://music.apple.com/za/new")));
    }

    private void showCountryChart(String code) {
        currentPage = () -> showCountryChart(code);
        int request = ++requestNumber;
        displayedGroup = "";
        shown.clear();
        results.removeAllViews();
        String name = new java.util.Locale("", code.toUpperCase(java.util.Locale.ROOT))
                .getDisplayCountry(english ? java.util.Locale.ENGLISH : java.util.Locale.SIMPLIFIED_CHINESE);
        status.setText(name + word(R.string.message_loading_apple_music_chart, R.string.message_loading_apple_music_chart_en));
        results.addView(button(word(R.string.message_open_official_chart_external, R.string.message_open_official_chart_external_en),
                () -> open(chartPage(code))));
        if (code.equals("za")) addSouthAfricaSections();
        if (code.equals("cn")) {
            section(word(R.string.message_chinese_music_artists_and_albums, R.string.message_chinese_music_artists_and_albums_en));
            addRow(results,button(word(R.string.message_andy_lau, R.string.message_andy_lau_en),()->showRecordings(knownArtist("Andy Lau"),"",word(R.string.message_andy_lau, R.string.message_andy_lau_en),0)),button(word(R.string.message_jacky_cheung, R.string.message_jacky_cheung_en),()->showRecordings(knownArtist("Jacky Cheung"),"",word(R.string.message_jacky_cheung, R.string.message_jacky_cheung_en),0)));
        }
        results.addView(button(word(R.string.message_local_radio, R.string.message_local_radio_en),()->showRadio(code,"")));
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
                    status.setText(name + " · Apple Music · " + songs.length() + "/100" + (fromCache ? word(R.string.message_cached_not_current, R.string.message_cached_not_current_en) : "") + "\n" + feed.optString("updated") + "\n"
                            + word(R.string.message_chart_metadata_full_playback_depends_on_access, R.string.message_chart_metadata_full_playback_depends_on_access_en));
                    for (int i = 0; i < songs.length(); i++) {
                        org.json.JSONObject song = songs.optJSONObject(i);
                        if (song == null) continue;
                        String title = song.optString("name");
                        String artist = song.optString("artistName");
                        String url = song.optString("url");
                        TextView heading = text((i + 1) + ". " + title, 17); heading.setTypeface(null, android.graphics.Typeface.BOLD);
                        results.addView(heading);
                        TextView subtitle = text(artist, 13); subtitle.setTextColor(MUTED); results.addView(subtitle);
                        addRow(results, button(word(R.string.message_find_playable_tracks, R.string.message_find_playable_tracks_en), () -> {
                            query.setText(title);
                            search(artist);
                        }), button(word(R.string.message_official_playback, R.string.message_official_playback_en), () -> open(url)));
                    }
                });
            } catch (Exception ex) {
                runOnUiThread(() -> {
                    if (request != requestNumber || isDestroyed()) return;
                    status.setText(name + word(R.string.message_official_chart_unavailable, R.string.message_official_chart_unavailable_en) + "\n" + ex.getClass().getSimpleName() + (ex.getMessage() == null ? "" : " · " + ex.getMessage()));
                    tile(word(R.string.message_retry_chart, R.string.message_retry_chart_en),word(R.string.message_network_error_or_unavailable_country, R.string.message_network_error_or_unavailable_country_en),()->showCountryChart(code),WINE);
                    tile(word(R.string.message_discover_other_music, R.string.message_discover_other_music_en),word(R.string.message_separate_source_not_this_country_chart, R.string.message_separate_source_not_this_country_chart_en),this::showTrending,SURFACE);
                    results.addView(button(word(R.string.message_change_region, R.string.message_change_region_en),this::showChartsHub));
                });
            }
        });
    }

    private void showTrending() {
        currentPage = this::showTrending;
        int request = ++requestNumber;
        displayedGroup = "";
        shown.clear();
        results.removeAllViews();
        status.setText(word(R.string.message_loading_audius_trending, R.string.message_loading_audius_trending_en));
        worker.execute(() -> {
            try {
                List<Track> tracks = Catalog.trending();
                runOnUiThread(() -> {
                    if (request != requestNumber || isDestroyed()) return;
                    shown.addAll(tracks);
                    for (Track track : shown) addTrackRow(track);
                    status.setText(word(R.string.message_audius_trending_2, R.string.message_audius_trending_2_en) + shown.size() + word(R.string.message_tracks_not_a_chinese_chart, R.string.message_tracks_not_a_chinese_chart_en));
                });
            } catch (Exception ex) {
                runOnUiThread(() -> {
                    if (request == requestNumber && !isDestroyed()) {
                        status.setText(word(R.string.message_trending_unavailable, R.string.message_trending_unavailable_en));
                        tile(word(R.string.message_retry, R.string.message_retry_en),"Audius",this::showTrending,WINE);
                    }
                });
            }
        });
    }

    private void showArtistDirectory() {
        currentPage = this::showArtistDirectory;
        String word = query.getText().toString().trim();
        searchTab = 1;
        if (word.isEmpty()) { showSearchLanding(); return; }
        clearPage(word(R.string.message_artist_search, R.string.message_artist_search_en));
        currentScreen = "search";
        showSearchTabs();
        addPlatforms(results, word, "");
        int request = requestNumber;
        status.setText(word(R.string.message_searching_musicbrainz_artists, R.string.message_searching_musicbrainz_artists_en));
        worker.execute(() -> {
            try {
                org.json.JSONArray rows = Catalog.artistDirectory(word);
                runOnUiThread(() -> {
                    if (request != requestNumber || isDestroyed()) return;
                    status.setText(word(R.string.message_artists_2, R.string.message_artists_2_en) + rows.length() + word(R.string.message_results_metadata_only, R.string.message_results_metadata_only_en));
                    for (int i = 0; i < rows.length(); i++) {
                        org.json.JSONObject row = rows.optJSONObject(i);
                        if (row == null) continue;
                        String name = row.optString("name");
                        String id = row.optString("id");
                        if (!id.matches("[0-9a-fA-F-]{36}")) continue;
                        results.addView(text(name + " " + row.optString("disambiguation"), 18));
                        addRow(results, button(word(R.string.message_view_albums, R.string.message_view_albums_en), () -> showArtistAlbums(id, name, 0)),
                                button(word(R.string.message_recordings, R.string.message_recordings_en), () -> showRecordings(id,"",name,0)),
                                button(word(R.string.message_artist_details, R.string.message_artist_details_en), () -> open("https://musicbrainz.org/artist/" + id)));
                    }
                });
            } catch (Exception ex) {
                runOnUiThread(() -> {
                    if (request == requestNumber && !isDestroyed()) retryPage(ex, this::showArtistDirectory);
                });
            }
        });
    }

    private void showArtistAlbums(String id, String name, int offset) {
        currentPage = () -> showArtistAlbums(id, name, offset);
        int request = ++requestNumber;
        displayedGroup = "";
        shown.clear();
        results.removeAllViews();
        status.setText(word(R.string.message_loading, R.string.message_loading_en) + name + word(R.string.message_albums_3, R.string.message_albums_3_en));
        worker.execute(() -> {
            try {
                org.json.JSONArray rows = Catalog.artistAlbums(id, offset);
                runOnUiThread(() -> {
                    if (request != requestNumber || isDestroyed()) return;
                    status.setText(name + word(R.string.message_albums_page, R.string.message_albums_page_en) + (offset / 50 + 1) + word(R.string.message_playback_not_guaranteed, R.string.message_playback_not_guaranteed_en));
                    for (int i = 0; i < rows.length(); i++) {
                        org.json.JSONObject row = rows.optJSONObject(i);
                        if (row == null) continue;
                        String album = row.optString("title");
                        String albumId = row.optString("id");
                        if (!albumId.matches("[0-9a-fA-F-]{36}")) continue;
                        results.addView(text(album + " · " + row.optString("first-release-date"), 18));
                        addRow(results, button(word(R.string.message_view_track_details, R.string.message_view_track_details_en), () -> showRecordings("",albumId,album,0)),
                                button(word(R.string.message_find_playable_songs, R.string.message_find_playable_songs_en), () -> { query.setText(album); search(); }));
                    }
                    if (offset > 0) results.addView(button(word(R.string.message_previous_page, R.string.message_previous_page_en), () -> showArtistAlbums(id, name, offset - 50)));
                    if (rows.length() == 50) results.addView(button(word(R.string.message_next_page, R.string.message_next_page_en), () -> showArtistAlbums(id, name, offset + 50)));
                });
            } catch (Exception ex) {
                runOnUiThread(() -> {
                    if (request == requestNumber && !isDestroyed()) status.setText(word(R.string.message_album_lookup_failed_try_again, R.string.message_album_lookup_failed_try_again_en));
                });
            }
        });
    }

    private void addTrackRow(Track track) {
        TextView title = text(track.title, 18);
        Runnable action = track.playable() ? () -> playTrack(track, shown) : () -> showExternalTrack(track);
        title.setOnClickListener(v -> action.run());
        LinearLayout row = new LinearLayout(this);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setBackground(panel(SURFACE,12));
        row.setPadding(dp(8),dp(4),dp(8),dp(4));
        TextView note=text("♫",24); note.setGravity(android.view.Gravity.CENTER);note.setTextColor(GOLD);
        note.setBackground(panel(WINE,10)); row.addView(note,new LinearLayout.LayoutParams(dp(44),dp(44)));
        LinearLayout info=new LinearLayout(this);info.setOrientation(LinearLayout.VERTICAL);info.setPadding(dp(9),0,0,0);
        title.setMaxLines(2);title.setTextSize(16);info.addView(title);
        String kind = switch (track.kind()) {
            case EXTERNAL -> word(R.string.external, R.string.external_en);
            case LIVE -> word(R.string.live_audio, R.string.live_audio_en);
            default -> word(R.string.full_audio, R.string.full_audio_en);
        };
        TextView detail=text(track.creator + (track.album.isEmpty() ? "" : " · " + track.album) + " · " + track.source + " · " + kind,12);
        detail.setTextColor(MUTED);detail.setMaxLines(2);info.addView(detail);
        row.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        if (track.playable()) row.addView(iconButton(R.drawable.control_play, word(R.string.message_play, R.string.message_play_en), action));
        else row.addView(button(word(R.string.message_open, R.string.message_open_en), action));
        if (track.playable()) row.addView(button("⋯",()->trackOptions(track)));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(3),0,dp(3));results.addView(row,lp);
        info.setOnClickListener(v -> action.run());
    }

    private void showExternalTrack(Track track) {
        LinearLayout choices = new LinearLayout(this);
        choices.setOrientation(LinearLayout.VERTICAL);
        choices.addView(text(track.creator + " · " + track.source + " · " + word(R.string.external, R.string.external_en), 15));
        addPlatforms(choices, track.creator + " " + track.title, track.page);
        new AlertDialog.Builder(this).setTitle(track.title).setView(choices)
                .setNegativeButton(word(R.string.message_close, R.string.message_close_en), null).show();
    }

    private boolean cleartextRadioEnabled() {
        return settings().getBoolean(RadioPolicy.ALLOW_CLEARTEXT, false);
    }

    private void playTrack(Track track, List<Track> queue) {
        if (RadioPolicy.HTTP_PRESET.equals(track.audio)
                && (!track.source.equals("Radio Paradise") || !cleartextRadioEnabled())) {
            toast(word(R.string.message_unencrypted_http_blocked, R.string.message_unencrypted_http_blocked_en));
            return;
        }
        if (!track.playable()) { showExternalTrack(track); return; }
        withPlayer(p -> {
            List<Track> snapshot = new ArrayList<>();
            for (Track candidate : queue) if (candidate.playable()) snapshot.add(candidate);
            if (!snapshot.contains(track)) snapshot.add(0, track);
            failedStreams.clear();
            retryTrace = "";
            playbackAlternates.clear();
            playbackAlternates.addAll(searchCandidates);
            playbackAlternates.addAll(snapshot);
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

    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    private String playbackReason(PlaybackException error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException response) {
                return switch (response.responseCode) {
                    case 401, 403 -> word(R.string.message_source_denied_access_authorization_or_regional, R.string.message_source_denied_access_authorization_or_regional_en) + " · HTTP " + response.responseCode;
                    case 451 -> word(R.string.message_source_reports_a_legal_or_regional_restriction, R.string.message_source_reports_a_legal_or_regional_restriction_en) + " · HTTP 451";
                    case 404, 410 -> word(R.string.message_audio_link_expired_or_missing, R.string.message_audio_link_expired_or_missing_en) + " · HTTP " + response.responseCode;
                    case 429 -> word(R.string.message_source_is_rate_limiting_requests, R.string.message_source_is_rate_limiting_requests_en) + " · HTTP 429";
                    default -> "HTTP " + response.responseCode;
                };
            }
        }
        return switch (error.errorCode) {
            case PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED -> word(R.string.message_unencrypted_http_blocked, R.string.message_unencrypted_http_blocked_en);
            case PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> word(R.string.message_source_connection_timed_out, R.string.message_source_connection_timed_out_en);
            case PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> word(R.string.message_could_not_connect_to_source, R.string.message_could_not_connect_to_source_en);
            case PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> word(R.string.message_no_permission_to_read_audio, R.string.message_no_permission_to_read_audio_en);
            default -> error.getErrorCodeName();
        };
    }

    private boolean tryAlternate(String cause) {
        int index = controller.getCurrentMediaItemIndex();
        if (index < 0 || index >= playbackQueue.size()) return false;
        Track previous = playbackQueue.get(index);
        failedStreams.add(previous.audio);
        for (Track alternative : playbackAlternates) {
            if (alternative.kind() != Track.Kind.FULL || failedStreams.contains(alternative.audio)
                    || previous.source.equals(alternative.source)
                    || !SearchMatch.sameRecording(previous, alternative)) continue;
            playbackQueue.set(index, alternative);
            retryTrace = cause + " · " + word(R.string.message_switched_source, R.string.message_switched_source_en) + " → " + alternative.source;
            toast(retryTrace);
            controller.replaceMediaItem(index, mediaItem(alternative));
            controller.seekToDefaultPosition(index);
            controller.prepare();
            controller.play();
            return true;
        }
        return false;
    }

    private void trackOptions(Track track) {
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<Runnable> actions = new ArrayList<>();
        labels.add(word(R.string.message_favorites, R.string.message_favorites_en));
        actions.add(() -> { library.add(LibraryStore.FAVORITES, track); toast(word(R.string.message_saved_to_favorites, R.string.message_saved_to_favorites_en)); });
        labels.add(word(R.string.message_add_to_playlist, R.string.message_add_to_playlist_en));
        actions.add(() -> choosePlaylist(track));
        if (!displayedGroup.isEmpty()) {
            String group = displayedGroup;
            labels.add(word(R.string.message_remove_from_list, R.string.message_remove_from_list_en));
            actions.add(() -> { library.remove(group, track); render(group, library.tracks(group), group); });
        }
        if (Track.https(track.page)) {
            labels.add(word(R.string.message_source_and_rights, R.string.message_source_and_rights_en));
            actions.add(() -> new AlertDialog.Builder(this).setTitle(track.title)
                    .setMessage(track.creator + "\n" + track.source + "\n" + track.license + "\n" + track.licenseUrl)
                    .setNeutralButton(word(R.string.message_original_page, R.string.message_original_page_en), (d, w) -> open(track.page))
                    .setPositiveButton(word(R.string.message_close, R.string.message_close_en), null).show());
        }
        if (track.canDownload()) {
            labels.add(word(R.string.message_download_original, R.string.message_download_original_en));
            actions.add(() -> new AlertDialog.Builder(this).setTitle(track.title)
                    .setMessage(track.creator + "\n" + track.license + "\n" + track.licenseUrl
                            + word(R.string.message_retain_attribution_and_license_notices_when_sha, R.string.message_retain_attribution_and_license_notices_when_sha_en))
                    .setNeutralButton(word(R.string.message_view_source, R.string.message_view_source_en), (d, w) -> open(track.page))
                    .setNegativeButton(word(R.string.message_cancel, R.string.message_cancel_en), null).setPositiveButton(word(R.string.message_download, R.string.message_download_en), (d, w) -> startDownload(track)).show());
        }
        new AlertDialog.Builder(this).setTitle(track.title).setItems(labels.toArray(new String[0]),
                (dialog, index) -> actions.get(index).run()).show();
    }

    private void showLibraryMenu() {
        ArrayList<String> groups = new ArrayList<>(java.util.Arrays.asList(LibraryStore.FAVORITES, LibraryStore.HISTORY));
        groups.addAll(library.playlists());
        new AlertDialog.Builder(this).setTitle(word(R.string.message_library, R.string.message_library_en)).setItems(groups.stream().map(g -> g.equals(LibraryStore.FAVORITES) ? word(R.string.message_favorites, R.string.message_favorites_en) : g.equals(LibraryStore.HISTORY) ? word(R.string.message_history, R.string.message_history_en) : g).toArray(String[]::new),
                (dialog, index) -> {
                    String group = groups.get(index);
                    render(group, library.tracks(group), group);
                }).setPositiveButton(word(R.string.message_new_playlist, R.string.message_new_playlist_en), (d, w) -> newPlaylist(null)).show();
    }

    private void choosePlaylist(Track track) {
        List<String> names = library.playlists();
        new AlertDialog.Builder(this).setTitle(word(R.string.message_add_to_playlist, R.string.message_add_to_playlist_en)).setItems(names.toArray(new String[0]),
                (dialog, index) -> { library.add(names.get(index), track); toast(word(R.string.message_added_to_playlist, R.string.message_added_to_playlist_en)); })
                .setPositiveButton(word(R.string.message_new_playlist, R.string.message_new_playlist_en), (dialog, which) -> newPlaylist(track)).show();
    }

    private void newPlaylist(Track track) {
        EditText name = new EditText(this);
        name.setSingleLine();
        name.setHint(word(R.string.message_playlist_name, R.string.message_playlist_name_en));
        new AlertDialog.Builder(this).setTitle(word(R.string.message_new_playlist, R.string.message_new_playlist_en)).setView(name).setNegativeButton(word(R.string.message_cancel, R.string.message_cancel_en), null)
                .setPositiveButton(word(R.string.message_create, R.string.message_create_en), (d, w) -> {
                    String value = name.getText().toString().trim();
                    if (!library.create(value)) { toast(word(R.string.message_use_a_nonempty_unique_name, R.string.message_use_a_nonempty_unique_name_en)); return; }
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
        else toast(word(R.string.message_you_can_also_use_open_file, R.string.message_you_can_also_use_open_file_en));
    }

    private void scan() {
        int request = ++requestNumber;
        status.setText(word(R.string.message_scanning_local_music, R.string.message_scanning_local_music_en));
        worker.execute(() -> {
            ArrayList<Track> tracks = new ArrayList<>();
            Uri collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
            String[] fields = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM};
            String label = word(R.string.message_local_music, R.string.message_local_music_en);
            try (Cursor rows = getContentResolver().query(collection, fields,
                    MediaStore.Audio.Media.IS_MUSIC + "!=0", null, MediaStore.Audio.Media.TITLE + " ASC")) {
                while (rows != null && rows.moveToNext()) tracks.add(local(rows.getString(1), rows.getString(2),
                        rows.getString(3), ContentUris.withAppendedId(collection, rows.getLong(0))));
            } catch (RuntimeException e) {
                label = word(R.string.message_scan_failed_use_open_file, R.string.message_scan_failed_use_open_file_en);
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
        status.setText(label + " · " + tracks.size() + word(R.string.message_tracks, R.string.message_tracks_en));
        for (Track track : tracks) addTrackRow(track);
    }

    private Track local(String title, String artist, String album, Uri uri) {
        return new Track(title == null ? word(R.string.message_local_music, R.string.message_local_music_en) : title, artist == null ? "" : artist,
                word(R.string.message_local, R.string.message_local_en), "", "", uri.toString(), "", album == null ? "" : album, "", "");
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
            } catch (SecurityException e) { toast(word(R.string.message_this_file_only_permits_temporary_playback, R.string.message_this_file_only_permits_temporary_playback_en)); }
            String title = word(R.string.message_local_music, R.string.message_local_music_en);
            try (Cursor row = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME},
                    null, null, null)) {
                if (row != null && row.moveToFirst()) title = row.getString(0);
            }
            Track track = local(title, "", "", uri);
            render(word(R.string.message_open_file, R.string.message_open_file_en), java.util.Collections.singletonList(track), "");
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
                    runOnUiThread(() -> toast(word(R.string.message_lyrics_attached, R.string.message_lyrics_attached_en)));
                } catch (Exception ex) {
                    runOnUiThread(() -> toast(word(R.string.message_unable_to_read_lyrics, R.string.message_unable_to_read_lyrics_en)));
                }
            });
        }
    }

    private void showLyrics() {
        MediaItem item = controller == null ? null : controller.getCurrentMediaItem();
        if (item == null) { toast(word(R.string.message_play_a_song_first, R.string.message_play_a_song_first_en)); return; }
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
        if(order.isEmpty())body.addView(text(content.isEmpty()?word(R.string.message_import_authorized_utf_8_lrc_txt_lyrics, R.string.message_import_authorized_utf_8_lrc_txt_lyrics_en):content,16));
        else for(int i:order){
            TextView line=text(lyrics.get(i),18);line.setTextColor(MUTED);
            body.addView(line);views.add(line);
            line.setOnClickListener(v->{if(controller!=null&&controller.isCurrentMediaItemSeekable()&&controller.getCurrentMediaItem()!=null&&id.equals(controller.getCurrentMediaItem().mediaId))controller.seekTo(times.get(i));});
        }
        scroll.addView(body);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(item.mediaMetadata.title).setView(scroll)
                .setNeutralButton(word(R.string.message_import_lyrics, R.string.message_import_lyrics_en),(d,w)->{lyricTarget=id;pick("*/*",OPEN_LYRICS);})
                .setPositiveButton(word(R.string.message_close, R.string.message_close_en),null).create();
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
        new AlertDialog.Builder(this).setTitle(word(R.string.message_more, R.string.message_more_en)).setItems(new String[]{word(R.string.message_downloads_3, R.string.message_downloads_3_en), word(R.string.message_check_updates, R.string.message_check_updates_en)},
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
            toast(word(R.string.message_download_started, R.string.message_download_started_en));
        } catch (RuntimeException e) { toast(word(R.string.message_unable_to_start_download, R.string.message_unable_to_start_download_en) + e.getClass().getSimpleName()); }
    }

    private void showDownloads() {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(20), dp(12), dp(20), dp(12));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(word(R.string.message_downloads_3, R.string.message_downloads_3_en)).setView(scroll)
                .setPositiveButton(word(R.string.message_close, R.string.message_close_en), null).create();
        Runnable refresh = new Runnable() {
            @Override public void run() {
                if (!dialog.isShowing() || isDestroyed()) return;
                list.removeAllViews();
                if (downloads.isEmpty()) list.addView(text(word(R.string.message_no_downloads_this_session_completed_files_are_i, R.string.message_no_downloads_this_session_completed_files_are_i_en), 15));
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
                case DownloadManager.STATUS_SUCCESSFUL -> word(R.string.message_complete, R.string.message_complete_en);
                case DownloadManager.STATUS_FAILED -> word(R.string.message_failed, R.string.message_failed_en)
                        + row.getInt(row.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
                case DownloadManager.STATUS_RUNNING -> word(R.string.message_downloading, R.string.message_downloading_en);
                default -> word(R.string.message_waiting, R.string.message_waiting_en);
            };
            list.addView(text(job.track().title + " · " + label, 15));
            if (state == DownloadManager.STATUS_FAILED) list.addView(button(word(R.string.message_retry, R.string.message_retry_en), () -> {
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
        if (!ExternalLinks.allowed(url)) {
            toast(word(R.string.external_link_blocked, R.string.external_link_blocked_en));
            return;
        }
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (RuntimeException ex) { toast(word(R.string.message_unable_to_open_page, R.string.message_unable_to_open_page_en)); }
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
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(8),dp(7),dp(8),dp(7));
        button.setBackground(panel(SURFACE,10));
        button.setOnClickListener(v -> navigate(action));
        return button;
    }

    private Button iconButton(int icon, String label, Runnable action) {
        Button view = button("", action);
        view.setMinimumWidth(dp(48));
        setIcon(view, icon, label, true);
        return view;
    }

    private void setIcon(Button view, int icon, String label, boolean active) {
        android.graphics.drawable.Drawable image = getDrawable(icon).mutate();
        image.setTint(active ? GOLD : INK);
        image.setBounds(0, 0, dp(24), dp(24));
        view.setCompoundDrawables(null, image, null, null);
        view.setContentDescription(label);
        view.setSelected(active);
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
        out.putString("screen", currentScreen);
        out.putString("query", query.getText().toString());
        out.putInt("searchTab", searchTab);
        out.putBoolean("player", playerDialog != null && playerDialog.isShowing());
        super.onSaveInstanceState(out);
    }

    @Override protected void onDestroy() {
        requestNumber++;
        if (playerDialog != null) playerDialog.dismiss();
        worker.shutdownNow();
        artworkWorker.shutdownNow();
        handler.removeCallbacksAndMessages(null);
        if (controllerFuture != null) MediaController.releaseFuture(controllerFuture);
        super.onDestroy();
    }
}

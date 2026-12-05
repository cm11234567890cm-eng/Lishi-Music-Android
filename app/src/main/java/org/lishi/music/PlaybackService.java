package org.lishi.music;

import android.app.PendingIntent;
import android.content.Intent;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.ResolvingDataSource;
import java.io.IOException;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;

public final class PlaybackService extends MediaSessionService {
    private MediaSession session;
    private final android.os.Handler positions = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable checkpoint = new Runnable() {
        @Override public void run() {
            if (session == null) return;
            if (session.getPlayer().isPlaying()) save(session.getPlayer());
            positions.postDelayed(this, 4000);
        }
    };

    @androidx.annotation.OptIn(markerClass = UnstableApi.class)
    @Override public void onCreate() {
        super.onCreate();
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(false).setUserAgent(Catalog.AGENT).setConnectTimeoutMs(20_000).setReadTimeoutMs(20_000);
        ResolvingDataSource.Factory guarded = new ResolvingDataSource.Factory(
                new DefaultDataSource.Factory(this, http), spec -> {
            String uri = spec.uri.toString();
            if (!Track.https(uri) && !"content".equals(spec.uri.getScheme()) && !cleartextAllowed(uri))
                throw new IOException("Media URL is not allowed");
            return spec;
        });
        DefaultMediaSourceFactory sources = new DefaultMediaSourceFactory(guarded);
        ExoPlayer player = new ExoPlayer.Builder(this).setMediaSourceFactory(sources).build();
        player.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true);
        player.setHandleAudioBecomingNoisy(true);
        PendingIntent activity = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        session = new MediaSession.Builder(this, player).setSessionActivity(activity).build();
        restore(player);
        player.addListener(new Player.Listener() {
            @Override public void onEvents(Player player, Player.Events events) {
                if (events.contains(Player.EVENT_TIMELINE_CHANGED)
                        || events.contains(Player.EVENT_POSITION_DISCONTINUITY)
                        || events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED)
                        || events.contains(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)
                        || events.contains(Player.EVENT_REPEAT_MODE_CHANGED)) save(player);
            }
        });
        positions.postDelayed(checkpoint, 4000);
    }

    private boolean cleartextAllowed(String uri) {
        return RadioPolicy.permitsCleartext(uri,
                getSharedPreferences(RadioPolicy.SETTINGS, MODE_PRIVATE).getBoolean(RadioPolicy.ALLOW_CLEARTEXT, false));
    }

    private android.content.SharedPreferences playbackState() {
        return getSharedPreferences("music_playback", MODE_PRIVATE);
    }

    private void save(Player player) {
        try {
            org.json.JSONArray queue = new org.json.JSONArray();
            int current = player.getCurrentMediaItemIndex(), first = Math.max(0, current - 30);
            for (int i = first; i < Math.min(first + 100, player.getMediaItemCount()); i++) {
                MediaItem item = player.getMediaItemAt(i);
                queue.put(new org.json.JSONObject().put("uri", item.mediaId)
                        .put("title", item.mediaMetadata.title).put("artist", item.mediaMetadata.artist)
                        .put("album", item.mediaMetadata.albumTitle)
                        .put("art", item.mediaMetadata.artworkUri == null ? "" : item.mediaMetadata.artworkUri.toString()));
            }
            playbackState().edit().putString("queue", queue.toString())
                    .putInt("index", current - first).putLong("position", player.getCurrentPosition())
                    .putInt("repeat", player.getRepeatMode()).putBoolean("shuffle", player.getShuffleModeEnabled()).apply();
        } catch (org.json.JSONException ignored) { /* Keep the previous valid checkpoint. */ }
    }

    private void restore(Player player) {
        var preferences = playbackState();
        try {
            org.json.JSONArray rows = new org.json.JSONArray(preferences.getString("queue", "[]"));
            java.util.List<MediaItem> queue = new java.util.ArrayList<>();
            int start = 0;
            for (int i = 0; i < Math.min(rows.length(), 100); i++) {
                org.json.JSONObject row = rows.getJSONObject(i);
                String uri = row.optString("uri"), art = row.optString("art");
                if (!Track.https(uri) && !uri.startsWith("content:") && !cleartextAllowed(uri)) continue;
                if (i <= preferences.getInt("index", 0)) start = queue.size();
                MediaMetadata.Builder metadata = new MediaMetadata.Builder()
                        .setTitle(row.optString("title")).setArtist(row.optString("artist"))
                        .setAlbumTitle(row.optString("album"));
                if (Track.https(art)) metadata.setArtworkUri(android.net.Uri.parse(art));
                queue.add(new MediaItem.Builder().setMediaId(uri).setUri(uri).setMediaMetadata(metadata.build()).build());
            }
            if (!queue.isEmpty()) player.setMediaItems(queue, start, Math.max(0, preferences.getLong("position", 0)));
            player.setRepeatMode(Math.max(0, Math.min(2, preferences.getInt("repeat", 0))));
            player.setShuffleModeEnabled(preferences.getBoolean("shuffle", false));
        } catch (org.json.JSONException ignored) { /* Invalid saved data must not stop playback. */ }
    }

    @Override public MediaSession onGetSession(MediaSession.ControllerInfo controllerInfo) {
        return session;
    }

    @Override public void onDestroy() {
        positions.removeCallbacks(checkpoint);
        save(session.getPlayer());
        session.getPlayer().release();
        session.release();
        super.onDestroy();
    }
}

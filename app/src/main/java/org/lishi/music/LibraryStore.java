package org.lishi.music;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

final class LibraryStore {
    static final String FAVORITES = "收藏";
    static final String HISTORY = "播放历史";
    private final SharedPreferences storage;

    LibraryStore(Context context) {
        storage = context.getSharedPreferences("music_library", Context.MODE_PRIVATE);
    }

    List<String> playlists() {
        ArrayList<String> result = new ArrayList<>();
        JSONArray names = read("playlist_names");
        for (int i = 0; i < names.length(); i++) result.add(names.optString(i));
        return result;
    }

    boolean create(String name) {
        List<String> names = playlists();
        if (name.isEmpty() || name.equals(FAVORITES) || name.equals(HISTORY) || names.contains(name)) return false;
        names.add(name);
        storage.edit().putString("playlist_names", new JSONArray(names).toString()).apply();
        return true;
    }

    List<Track> tracks(String group) {
        ArrayList<Track> result = new ArrayList<>();
        JSONArray items = read("tracks_" + group);
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item != null) result.add(new Track(item.optString("title"), item.optString("artist"),
                    item.optString("source"), item.optString("license"), item.optString("licenseUrl"),
                    item.optString("audio"), item.optString("page"), item.optString("album"),
                    item.optString("art"), item.optString("download")));
        }
        return result;
    }

    void add(String group, Track track) {
        List<Track> items = tracks(group);
        items.removeIf(item -> item.audio.equals(track.audio));
        items.add(0, track);
        save(group, group.equals(HISTORY) && items.size() > 200 ? items.subList(0, 200) : items);
    }

    void remove(String group, Track track) {
        List<Track> items = tracks(group);
        items.removeIf(item -> item.audio.equals(track.audio));
        save(group, items);
    }

    String lyrics(String mediaId) { return storage.getString("lyrics_" + mediaId, ""); }

    void setLyrics(String mediaId, String text) {
        storage.edit().putString("lyrics_" + mediaId, text).apply();
    }

    private JSONArray read(String key) {
        try {
            return new JSONArray(storage.getString(key, "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    private void save(String group, List<Track> items) {
        JSONArray data = new JSONArray();
        try {
            for (Track item : items) data.put(new JSONObject()
                    .put("title", item.title).put("artist", item.creator).put("source", item.source)
                    .put("license", item.license).put("licenseUrl", item.licenseUrl)
                    .put("audio", item.audio).put("page", item.page).put("album", item.album)
                    .put("art", item.art).put("download", item.download));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        storage.edit().putString("tracks_" + group, data.toString()).apply();
    }
}

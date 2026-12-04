package org.lishi.music;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

final class DirectoryConfig {
    private static final String PATH = "catalog-directory.json";
    private static final String REMOTE = "https://raw.githubusercontent.com/cm11234567890cm-eng/Lishi-Music-Android/dev/global-music-audit/app/src/main/assets/" + PATH;
    private final SharedPreferences cache;
    private JSONObject data;

    DirectoryConfig(Context context) {
        cache = context.getSharedPreferences("catalog_directory", Context.MODE_PRIVATE);
        try (InputStream stream = context.getAssets().open(PATH)) {
            apply(new String(Catalog.readBounded(stream, 65536), StandardCharsets.UTF_8));
            String cached = cache.getString("data", "");
            if (!cached.isEmpty()) apply(cached);
        } catch (Exception ignored) { /* The compiled alias defaults remain available. */ }
    }

    synchronized JSONArray playlists() { return data == null ? new JSONArray() : data.optJSONArray("southAfricaPlaylists"); }

    void refresh() {
        if (System.currentTimeMillis() - cache.getLong("updated", 0) < 86400000L) return;
        try {
            String response = Catalog.readJson(REMOTE, false);
            apply(response);
            cache.edit().putString("data", response).putLong("updated", System.currentTimeMillis()).apply();
        } catch (Exception ignored) { /* Keep the last good directory. */ }
    }

    private synchronized void apply(String raw) throws Exception {
        if (raw.length() > 65536) throw new IllegalArgumentException("Directory too large");
        JSONObject next = new JSONObject(raw);
        JSONArray rows = next.getJSONArray("artists"), playlists = next.getJSONArray("southAfricaPlaylists");
        if (next.getInt("version") != 1 || rows.length() < 5 || rows.length() > 300 || playlists.length() > 50)
            throw new IllegalArgumentException("Invalid directory");
        String[][] aliases = new String[rows.length()][];
        for (int i = 0; i < rows.length(); i++) {
            JSONArray row = rows.getJSONArray(i);
            if (row.length() < 1 || row.length() > 12) throw new IllegalArgumentException("Invalid artist");
            aliases[i] = new String[row.length()];
            for (int j = 0; j < row.length(); j++) {
                String name = row.getString(j);
                if (name.trim().isEmpty() || name.length() > 100) throw new IllegalArgumentException("Invalid name");
                aliases[i][j] = name;
            }
        }
        for (int i = 0; i < playlists.length(); i++) {
            JSONObject entry = playlists.getJSONObject(i);
            String url = entry.getString("url");
            if (!Track.https(url) || !"music.apple.com".equals(URI.create(url).getHost())
                    && !"freq.co.za".equals(URI.create(url).getHost()) || entry.getString("title").isEmpty())
                throw new IllegalArgumentException("Invalid playlist");
        }
        data = next;
        SearchMatch.setArtists(aliases);
    }
}

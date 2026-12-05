package org.lishi.music;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

final class DirectoryConfig {
    private static final String PATH = "catalog-directory.json";
    private static final int MAX_BYTES = 65_536;
    private static final long CACHE_MS = 86_400_000;
    private static final String REMOTE = "https://raw.githubusercontent.com/cm11234567890cm-eng/Lishi-Music-Android/refs/heads/release/0.5.2/app/src/main/assets/" + PATH;
    private final SharedPreferences cache;
    private final Directory bundled;
    private Directory active;

    private record Directory(String[][] aliases, JSONArray playlists) {}

    DirectoryConfig(Context context) {
        cache = context.getSharedPreferences("catalog_directory", Context.MODE_PRIVATE);
        Directory local = null;
        try (InputStream stream = context.getAssets().open(PATH)) {
            local = validate(new String(Catalog.readBounded(stream, MAX_BYTES), StandardCharsets.UTF_8));
        } catch (Exception ignored) { /* Keep compiled artist aliases if bundled data is unavailable. */ }
        bundled = local;
        activate(bundled);
        if (System.currentTimeMillis() - cache.getLong("stable_updated", 0) < CACHE_MS) {
            try {
                activate(validate(cache.getString("stable_data", "")));
            } catch (Exception ignored) { clearCache(); }
        }
    }

    synchronized JSONArray playlists() { return active == null ? new JSONArray() : active.playlists(); }

    void refresh() {
        if (System.currentTimeMillis() - cache.getLong("stable_updated", 0) < CACHE_MS) return;
        try {
            String response = Catalog.readJson(REMOTE, false, MAX_BYTES);
            activate(validate(response));
            cache.edit().putString("stable_data", response).putLong("stable_updated", System.currentTimeMillis()).apply();
        } catch (Exception ignored) {
            activate(bundled);
            clearCache();
        }
    }

    private void clearCache() { cache.edit().remove("stable_data").remove("stable_updated").apply(); }

    private synchronized void activate(Directory directory) {
        active = directory;
        if (directory != null) SearchMatch.setArtists(directory.aliases());
    }

    static Directory validate(String raw) throws Exception {
        if (raw.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES)
            throw new IllegalArgumentException("Directory too large");
        JSONObject next = new JSONObject(raw);
        JSONArray rows = next.getJSONArray("artists"), playlists = next.getJSONArray("southAfricaPlaylists");
        if (!Integer.valueOf(1).equals(next.get("version")) || next.length() != 3
                || rows.length() < 5 || rows.length() > 300 || playlists.length() > 50)
            throw new IllegalArgumentException("Invalid directory");
        String[][] aliases = new String[rows.length()][];
        for (int i = 0; i < rows.length(); i++) {
            JSONArray row = rows.getJSONArray(i);
            if (row.length() < 1 || row.length() > 12) throw new IllegalArgumentException("Invalid artist");
            aliases[i] = new String[row.length()];
            for (int j = 0; j < row.length(); j++) {
                if (!(row.get(j) instanceof String name) || name.trim().isEmpty() || name.length() > 100)
                    throw new IllegalArgumentException("Invalid artist alias");
                aliases[i][j] = name;
            }
        }
        for (int i = 0; i < playlists.length(); i++) {
            JSONObject entry = playlists.getJSONObject(i);
            if (entry.length() != 2 || !(entry.get("title") instanceof String title)
                    || title.trim().isEmpty() || title.length() > 120 || !(entry.get("url") instanceof String url)
                    || url.length() > 500 || !ExternalLinks.playlistAllowed(url))
                throw new IllegalArgumentException("Invalid playlist");
        }
        return new Directory(aliases, playlists);
    }
}

package org.lishi.music;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

final class Catalog {
    static final String AGENT = "LishiMusicAndroid/0.2 (https://github.com/cm11234567890cm-eng/Lishi-Music-Android)";
    private static final String AUDIUS_BASE = "https://api.audius.co/v1/";

    enum Source {
        AUDIUS("Audius"), AUDIUS_ALBUMS("Audius 专辑"), COMMONS("Wikimedia Commons"), OPENVERSE("Openverse"), ARCHIVE("Internet Archive"), STORE("iTunes Store"), CCMIXTER("ccMixter");

        final String label;
        Source(String label) { this.label = label; }

        List<Track> search(String query) throws Exception { return search(query, 0, "za"); }

        List<Track> search(String query, int page, String region) throws Exception {
            if (page < 0 || page > 4) throw new IOException("Page out of range");
            List<Track> tracks = switch (this) {
                case AUDIUS -> audius(query, page);
                case AUDIUS_ALBUMS -> page == 0 ? audiusAlbums(query) : java.util.Collections.emptyList();
                case COMMONS -> commons(query, page);
                case OPENVERSE -> openverse(query, page);
                case ARCHIVE -> PublicSources.archive(query, page);
                case CCMIXTER -> PublicSources.ccMixter(query, page);
                case STORE -> page == 0 ? storeSongs(query, region) : java.util.Collections.emptyList();
            };
            return this == STORE ? tracks : withOpenRecordingRights(query, tracks);
        }
    }

    static List<Track> withOpenRecordingRights(String query, List<Track> tracks) {
        boolean externalQuery = SearchMatch.externalArtist(query);
        List<Track> allowed = new ArrayList<>(tracks.size());
        for (Track track : tracks) {
            if (externalQuery || SearchMatch.externalArtist(track.creator)) SearchDiagnostics.commercialReject();
            else allowed.add(track);
        }
        return allowed;
    }

    private static JSONObject json(String address) throws Exception { return json(address, false); }

    private static JSONObject json(String address, boolean chart) throws Exception {
        return new JSONObject(readJson(address, chart));
    }

    static String readJson(String address, boolean chart) throws Exception {
        return readJson(address, chart, 2_000_000);
    }

    static String readJson(String address, boolean chart, int maxBytes) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(chart ? 15000 : 8000);
        connection.setReadTimeout(chart ? 20000 : 8000);
        connection.setRequestProperty("User-Agent", AGENT);
        connection.setRequestProperty("Accept", "application/json");
        try {
            int code = connection.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            try (InputStream input = connection.getInputStream()) {
                return new String(readBounded(input, maxBytes), StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }

    static byte[] readBounded(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int count;
        while ((count = input.read(chunk)) != -1) {
            if (output.size() + count > limit) throw new IOException("Response exceeds byte limit");
            output.write(chunk, 0, count);
        }
        return output.toByteArray();
    }

    private static String encode(String value) throws Exception {
        return URLEncoder.encode(value, "UTF-8");
    }

    // Bounded pagination: do not present fuzzy, unrelated matches as music results.
    private static List<Track> audius(String query, int page) throws Exception {
        ArrayList<Track> result = new ArrayList<>();
        String term = SearchMatch.lookupTerm(query);
        JSONArray rows = json(AUDIUS_BASE + "tracks/search?limit=40&offset=" + (page * 40)
                + "&query=" + encode(term)).getJSONArray("data");
        SearchDiagnostics.rows(rows.length());
        for (Track track : audiusTracks(rows, "")) {
            if (SearchDiagnostics.match(SearchMatch.matches(query, track.title, track.creator, track.album))) result.add(track);
        }
        return result;
    }

    private static List<Track> storeSongs(String query, String region) throws Exception {
        if (!region.matches("[a-z]{2}")) throw new IOException("Invalid storefront");
        List<Track> found = storeSongsFrom(query, region);
        if (found.isEmpty() && !region.equals("hk") && SearchMatch.hasChineseAlias(query))
            return storeSongsFrom(query, "hk");
        return found;
    }

    private static List<Track> storeSongsFrom(String query, String region) throws Exception {
        String term = SearchMatch.lookupTerm(query);
        JSONArray rows = json("https://itunes.apple.com/search?media=music&entity=song&limit=50&country="
                + region + "&term=" + encode(term)
                + (SearchMatch.artistQuery(query) ? "&attribute=artistTerm" : "")).getJSONArray("results");
        SearchDiagnostics.rows(rows.length());
        ArrayList<Track> result = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject song = rows.optJSONObject(i);
            if (song == null) continue;
            String artist = song.optString("artistName"), title = song.optString("trackName");
            String album = song.optString("collectionName"), page = song.optString("trackViewUrl");
            if (title.isEmpty() || !Track.https(page)
                    || !java.net.URI.create(page).getHost().matches("(music|itunes)\\.apple\\.com")
                    || !SearchDiagnostics.match(SearchMatch.matches(query, title, artist, album))) continue;
            result.add(new Track(title, artist, "iTunes Store · " + region.toUpperCase(java.util.Locale.ROOT), "", "", "", page, album, "", ""));
        }
        return result;
    }

    static JSONObject countryChart(String country) throws Exception {
        if (!country.matches("[a-z]{2}")) throw new IOException("Invalid country");
        Exception last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                JSONObject feed = json("https://rss.marketingtools.apple.com/api/v2/" + country
                        + "/music/most-played/100/songs.json", true).getJSONObject("feed");
                if (!country.equalsIgnoreCase(feed.optString("country"))) throw new IOException("Wrong chart country");
                if (feed.getJSONArray("results").length() == 0) throw new IOException("Empty chart");
                return feed;
            } catch (Exception e) {
                last = e;
                if (attempt == 0) Thread.sleep(500);
            }
        }
        throw last;
    }

    static List<Track> genreTracks(String genre) throws Exception {
        JSONArray data = json(AUDIUS_BASE + "tracks/trending?limit=25&genre=" + encode(genre)).getJSONArray("data");
        JSONArray filtered = new JSONArray();
        for (int i=0;i<data.length();i++) {
            JSONObject t=data.optJSONObject(i);
            if(t!=null && genre.equalsIgnoreCase(t.optString("genre"))) filtered.put(t);
        }
        return audiusTracks(filtered,"");
    }

    static JSONArray recordings(String artistId, String releaseGroup, String term, int offset) throws Exception {
        if(offset < 0 || offset > 10000) throw new IOException("Invalid page");
        String url="https://musicbrainz.org/ws/2/recording/?fmt=json&limit=50&offset="+offset;
        if(!artistId.isEmpty()) {
            if(!artistId.matches("[0-9a-fA-F-]{36}")) throw new IOException("Invalid artist");
            url+="&artist="+artistId;
        } else if(!releaseGroup.isEmpty()) {
            if(!releaseGroup.matches("[0-9a-fA-F-]{36}")) throw new IOException("Invalid release group");
            url+="&query="+encode("rgid:"+releaseGroup);
        } else {
            String safe=term.replaceAll("[^\\p{L}\\p{N} ]"," ").trim();
            if(safe.isEmpty()) return new JSONArray();
            url+="&query="+encode("recording:\""+safe+"\"");
        }
        return metadata(url).getJSONArray("recordings");
    }

    static List<Track> trending() throws Exception {
        return withOpenRecordingRights("", audiusTracks(json(AUDIUS_BASE + "tracks/trending?limit=20")
                .getJSONArray("data"), ""));
    }

    private static List<Track> audiusAlbums(String query) throws Exception {
        JSONArray albums = json(AUDIUS_BASE + "search/full?limit=20&query=" + encode(query))
                .getJSONObject("data").getJSONArray("albums");
        SearchDiagnostics.rows(albums.length());
        ArrayList<Track> result = new ArrayList<>();
        int fetched = 0;
        for (int i = 0; i < albums.length() && fetched < 5; i++) {
            JSONObject album = albums.getJSONObject(i);
            String id = album.optString("id");
            String name = album.optString("playlist_name");
            JSONObject owner = album.optJSONObject("user");
            String creator = owner == null ? "" : owner.optString("name");
            if (!album.optBoolean("is_album") || album.optBoolean("is_private")
                    || album.optBoolean("is_stream_gated") || !id.matches("[A-Za-z0-9]+")
                    || !SearchDiagnostics.match(SearchMatch.matches(query, name, creator, ""))) continue;
            JSONObject access = album.optJSONObject("access");
            if (access != null && !access.optBoolean("stream", true)) continue;
            fetched++;
            JSONArray songs = json(AUDIUS_BASE + "playlists/" + id + "/tracks?limit=50").getJSONArray("data");
            SearchDiagnostics.rows(songs.length());
            for (Track track : audiusTracks(songs, name)) {
                if (SearchDiagnostics.match(SearchMatch.matches(query, track.title, track.creator, track.album)
                        || (!SearchMatch.artistQuery(query) && SearchMatch.matches(query, name, creator, "")))
                        && result.stream().noneMatch(t -> t.audio.equals(track.audio))) result.add(track);
            }
        }
        return result;
    }

    // MusicBrainz metadata is deliberately separate from playable audio.
    private static long lastMetadataRequest;
    private static synchronized JSONObject metadata(String address) throws Exception {
        long delay = 1100 - (android.os.SystemClock.elapsedRealtime() - lastMetadataRequest);
        if (delay > 0) Thread.sleep(delay);
        lastMetadataRequest = android.os.SystemClock.elapsedRealtime();
        return json(address);
    }

    static JSONArray artistDirectory(String query) throws Exception {
        return metadata("https://musicbrainz.org/ws/2/artist/?fmt=json&limit=10&query="
                + encode("\"" + query.replace("\\", " ").replace("\"", " ") + "\""))
                .getJSONArray("artists");
    }

    static JSONArray releaseGroups(String term) throws Exception {
        String clean = term.replaceAll("[^\\p{L}\\p{N} ]", " ").trim();
        return metadata("https://musicbrainz.org/ws/2/release-group/?fmt=json&limit=30&query="
                + encode("releasegroup:\"" + clean + "\"")).getJSONArray("release-groups");
    }

    static JSONArray artistAlbums(String id, int offset) throws Exception {
        if (!id.matches("[0-9a-fA-F-]{36}")) throw new IOException("无效歌手编号");
        return metadata("https://musicbrainz.org/ws/2/release-group?fmt=json&limit=50&offset="
                + offset + "&artist=" + id).getJSONArray("release-groups");
    }

    private static List<Track> audiusTracks(JSONArray rows, String album) throws Exception {
        ArrayList<Track> result = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject song = rows.getJSONObject(i);
            JSONObject streamConditions = song.optJSONObject("stream_conditions");
            JSONObject access = song.optJSONObject("access");
            if (song.optBoolean("is_stream_gated") || song.optBoolean("is_unlisted")
                    || !song.optBoolean("is_available", true)
                    || (access != null && !access.optBoolean("stream", true))
                    || (streamConditions != null && streamConditions.length() > 0)) continue;
            String id = song.optString("id");
            String permalink = song.optString("permalink");
            if (!id.matches("[A-Za-z0-9]+") || !permalink.startsWith("/") || permalink.startsWith("//")) continue;
            JSONObject user = song.optJSONObject("user");
            JSONObject art = song.optJSONObject("artwork");
            result.add(new Track(song.optString("title"), user == null ? "" : user.optString("name"),
                    "Audius", "公开在线播放", "", AUDIUS_BASE + "tracks/" + id + "/stream",
                    "https://audius.co" + permalink, album,
                    art == null ? "" : art.optString("150x150"), ""));
        }
        return result;
    }

    private static List<Track> commons(String query, int pageNumber) throws Exception {
        String address = "https://commons.wikimedia.org/w/api.php?action=query&format=json&formatversion=2"
                + "&generator=search&gsrnamespace=6&gsrlimit=40&gsroffset=" + (pageNumber * 40) + "&prop=imageinfo"
                + "&iiprop=url%7Cmime%7Cextmetadata&iiextmetadatafilter=LicenseShortName%7CLicenseUrl%7CArtist"
                + "&gsrsearch=" + encode(query + " filetype:audio");
        JSONObject found = json(address).optJSONObject("query");
        JSONArray rows = found == null ? null : found.optJSONArray("pages");
        ArrayList<Track> result = new ArrayList<>();
        if (rows == null) return result;
        SearchDiagnostics.rows(rows.length());
        List<JSONObject> ordered = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) ordered.add(rows.getJSONObject(i));
        ordered.sort(java.util.Comparator.comparingInt(row -> row.optInt("index")));
        for (JSONObject row : ordered) {
            JSONArray infos = row.optJSONArray("imageinfo");
            if (infos == null || infos.length() == 0) continue;
            JSONObject info = infos.getJSONObject(0);
            String mime = info.optString("mime");
            if (!mime.startsWith("audio/") && !mime.equals("application/ogg")) continue;
            JSONObject metadata = info.optJSONObject("extmetadata");
            String license = meta(metadata, "LicenseShortName");
            String licenseUrl = meta(metadata, "LicenseUrl");
            String page = info.optString("descriptionurl");
            String audio = info.optString("url");
            if (!Track.https(audio) || !Track.https(page) || !Track.https(licenseUrl)
                    || !license.matches("(?i)(CC BY(?:-SA)? [1-4]\\.[05]|CC0(?: 1\\.0)?|Public domain)")) continue;
            String title = row.optString("title").replaceFirst("^File:", "").replaceFirst("\\.[^.]+$", "");
            String artist = android.text.Html.fromHtml(meta(metadata, "Artist"),
                    android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim();
            if (!SearchDiagnostics.match(SearchMatch.matches(query, title, artist, ""))) continue;
            result.add(new Track(title, artist, "Wikimedia Commons", license, licenseUrl, audio, page,
                    "", "", audio));
        }
        return result;
    }

    private static String meta(JSONObject metadata, String name) {
        JSONObject entry = metadata == null ? null : metadata.optJSONObject(name);
        return entry == null ? "" : entry.optString("value");
    }

    private static List<Track> openverse(String query, int page) throws Exception {
        // The public API caps anonymous requests at 20 results.
        String pageParam = page == 0 ? "" : "&page=" + (page + 1);
        JSONArray rows = json("https://api.openverse.org/v1/audio/?category=music&page_size=20&q="
                + encode(query) + pageParam).getJSONArray("results");
        SearchDiagnostics.rows(rows.length());
        ArrayList<Track> result = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            Track track = new Track(row.optString("title"), row.optString("creator"), "Openverse",
                    row.optString("license"), row.optString("license_url"), row.optString("url"),
                    row.optString("foreign_landing_url"), "", row.optString("thumbnail"), "");
            if (track.eligible() && SearchDiagnostics.match(SearchMatch.matches(query, track.title, track.creator, track.album))) result.add(track);
        }
        return result;
    }
}

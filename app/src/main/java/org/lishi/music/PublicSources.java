package org.lishi.music;

import java.net.URI;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Public source discovery; directory results are not streaming permissions. */
final class PublicSources {
    private static String enc(String s) throws Exception { return URLEncoder.encode(s, "UTF-8"); }

    static String licenseCode(String url) {
        try {
            URI u = URI.create(url);
            if (!"creativecommons.org".equalsIgnoreCase(u.getHost()) || u.getUserInfo() != null
                    || u.getPort() != -1 || u.getRawQuery() != null || u.getRawFragment() != null
                    || !("https".equalsIgnoreCase(u.getScheme()) || "http".equalsIgnoreCase(u.getScheme()))) return "";
            String p = u.getPath();
            if (p.matches("/publicdomain/zero/1\\.0/?")) return "cc0";
            if (p.matches("/publicdomain/mark/1\\.0/?")) return "pdm";
            if (p.matches("/licenses/(by|by-sa|by-nc|by-nc-sa|by-nd|by-nc-nd)/(1\\.0|2\\.0|2\\.5|3\\.0|4\\.0)/?"))
                return p.split("/")[2];
        } catch (Exception ignored) {}
        return "";
    }

    private static final int ARCHIVE_PAGE_SIZE = 10;

    static List<Track> archive(String query, int page) throws Exception {
        ArrayList<Track> out = new ArrayList<>();
        String phrase = query.replaceAll("[^\\p{L}\\p{N} ]", " ").trim();
        if (phrase.isEmpty()) return out;
        if (phrase.length() > 100) phrase = phrase.substring(0,100);
        String q = "(collection:netlabels OR collection:opensource_audio OR collection:78rpm"
                + " OR collection:etree OR collection:musopen OR collection:georgeblood OR collection:hessel-digital-library)"
                + " AND (mediatype:audio OR mediatype:etree) AND licenseurl:[* TO *] AND (title:\"" + phrase
                + "\" OR creator:\"" + phrase + "\")";
        JSONObject search = new JSONObject(Catalog.readJson("https://archive.org/advancedsearch.php?q="
                + enc(q) + "&fl%5B%5D=identifier&rows=" + ARCHIVE_PAGE_SIZE + "&page=" + (page + 1)+"&output=json", false));
        JSONArray docs = search.getJSONObject("response").getJSONArray("docs");
        SearchDiagnostics.rows(docs.length());
        for (int i=0; i<Math.min(ARCHIVE_PAGE_SIZE, docs.length()); i++) {
            String id = docs.getJSONObject(i).optString("identifier");
            if (!id.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,99}") || id.contains("..")) continue;
            try {
                JSONObject item = new JSONObject(Catalog.readJson("https://archive.org/metadata/" + id, false));
                JSONObject meta = item.optJSONObject("metadata");
                if (meta == null || !meta.optString("mediatype").matches("audio|etree")
                        || !meta.optString("access-restricted-item").matches("(?i)(|false|0)")
                        || !item.optString("is_dark").matches("(?i)(|false|0)")) continue;
                String rights = meta.optString("licenseurl");
                String license = licenseCode(rights);
                if (license.isEmpty()) continue;
                rights = rights.replaceFirst("^http:", "https:");
                String artist = meta.optString("creator"), album = meta.optString("title");
                if (artist.startsWith("[") || artist.trim().isEmpty()) continue;
                JSONArray files = item.optJSONArray("files");
                if (files == null) continue;
                int count = 0;
                for (int j=0;j<files.length() && count<12 && out.size()<40;j++) {
                    JSONObject f = files.optJSONObject(j);
                    if (f == null) continue;
                    String name = f.optString("name");
                    if (!name.toLowerCase(Locale.ROOT).matches(".*\\.(mp3|ogg|flac)") || name.contains("/")
                            || name.contains("\\") || name.contains("..") || f.optBoolean("private")
                            || !f.optString("private").matches("(?i)(|false|0)")) continue;
                    String title = f.optString("title", name.substring(0,name.lastIndexOf('.')));
                    SearchDiagnostics.archiveAudio();
                    if (!SearchDiagnostics.match(SearchMatch.matches(query, title, artist, album))) continue;
                    String audio = "https://archive.org/download/"+id+"/"+enc(name).replace("+","%20");
                    if (out.stream().anyMatch(t -> t.audio.equals(audio))) continue;
                    Track t = new Track(title,artist,"Internet Archive",license,rights,audio,
                            "https://archive.org/details/"+id,album,"","");
                    if (t.eligible()) {out.add(t); count++;}
                }
            } catch (Exception ignored) { SearchDiagnostics.archiveError(); }
        }
        return out;
    }

    static List<Track> ccMixter(String query, int page) throws Exception {
        JSONArray rows = new JSONArray(Catalog.readJson("https://ccmixter.org/api/query?f=json&limit=20&offset="
                + (page * 20) + "&searchp=" + enc(SearchMatch.lookupTerm(query)), false));
        SearchDiagnostics.rows(rows.length());
        List<Track> result = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            String title = row.optString("upload_name"), artist = row.optString("user_real_name", row.optString("user_name"));
            String rights = row.optString("license_url"), source = row.optString("file_page_url");
            String license = licenseCode(rights), tags = row.optString("upload_tags");
            if (!hostedAtMixter(source) || license.isEmpty() || artist.isEmpty()
                    || title.isEmpty() || !SearchDiagnostics.match(SearchMatch.matches(query, title, artist, "")
                        || (!SearchMatch.artistQuery(query) && SearchMatch.matches(query, tags, "", "")))) continue;
            JSONArray files = row.optJSONArray("files");
            if (files == null) continue;
            for (int j = 0; j < files.length(); j++) {
                JSONObject file = files.optJSONObject(j);
                if (file == null || !file.optString("file_name").toLowerCase(Locale.ROOT).endsWith(".mp3")) continue;
                String audio = file.optString("download_url");
                if (!hostedAtMixter(audio)) continue;
                Track track = new Track(title, artist, "ccMixter", license, rights.replaceFirst("^http:", "https:"), audio, source);
                if (track.eligible()) result.add(track);
                break;
            }
        }
        return result;
    }

    private static boolean hostedAtMixter(String url) {
        if (!Track.https(url)) return false;
        String host = URI.create(url).getHost();
        return "ccmixter.org".equalsIgnoreCase(host) || "www.ccmixter.org".equalsIgnoreCase(host);
    }

    static JSONArray stations(String country, String language, String term) throws Exception {
        if (!country.matches("[a-z]{2}|")) throw new IllegalArgumentException("Invalid country");
        String params = "hidebroken=true&order=votes&reverse=true&limit=50";
        if (!country.isEmpty()) params += "&countrycode="+country.toUpperCase(Locale.ROOT);
        if (!language.isEmpty()) params += "&language="+enc(language);
        if (!term.isEmpty()) params += "&name=" + enc(term);
        Exception last = new java.io.IOException("Radio Browser DNS unavailable");
        ArrayList<String> hosts = new ArrayList<>();
        try {
            for (java.net.InetAddress address : java.net.InetAddress.getAllByName("all.api.radio-browser.info")) {
                String host = address.getCanonicalHostName().toLowerCase(Locale.ROOT);
                if (host.matches("[a-z0-9-]+\\.api\\.radio-browser\\.info") && !hosts.contains(host)) hosts.add(host);
            }
        } catch (java.net.UnknownHostException e) { last = e; }
        java.util.Collections.shuffle(hosts);
        hosts.add("all.api.radio-browser.info");
        for (String host : hosts) {
            try {return new JSONArray(Catalog.readJson("https://"+host+"/json/stations/search?"+params,false));}
            catch (Exception ex) {last=ex;}
        }
        throw last;
    }

    // The operator publishes these external-player presets; no recording or download.
    static List<Track> radioParadise() {
        ArrayList<Track> result = new ArrayList<>();
        result.add(new Track("Radio Paradise · Main Mix","Live radio","Radio Paradise","Personal live listening",
                "","https://stream.radioparadise.com/flac","https://radioparadise.com/"));
        return result;
    }
}

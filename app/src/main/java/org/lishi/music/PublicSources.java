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
            if (p.matches("/licenses/(by|by-sa|by-nc|by-nc-sa|by-nd|by-nc-nd)/(1\\.0|2\\.0|2\\.5|3\\.0|4\\.0)/?"))
                return p.split("/")[2];
        } catch (Exception ignored) {}
        return "";
    }

    static List<Track> archive(String query) throws Exception {
        ArrayList<Track> out = new ArrayList<>();
        String phrase = query.replaceAll("[^\\p{L}\\p{N} ]", " ").trim();
        if (phrase.isEmpty()) return out;
        if (phrase.length() > 100) phrase = phrase.substring(0,100);
        String q = "collection:netlabels AND mediatype:audio AND (title:\"" + phrase
                + "\" OR creator:\"" + phrase + "\")";
        JSONObject search = new JSONObject(Catalog.readJson("https://archive.org/advancedsearch.php?q="
                + enc(q) + "&fl%5B%5D=identifier&rows=6&page=1&output=json", false));
        JSONArray docs = search.getJSONObject("response").getJSONArray("docs");
        for (int i=0; i<Math.min(6,docs.length()); i++) {
            String id = docs.getJSONObject(i).optString("identifier");
            if (!id.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,99}") || id.contains("..")) continue;
            try {
                JSONObject item = new JSONObject(Catalog.readJson("https://archive.org/metadata/" + id, false));
                JSONObject meta = item.optJSONObject("metadata");
                if (meta == null || !"audio".equals(meta.optString("mediatype"))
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
                    if (!name.toLowerCase(Locale.ROOT).endsWith(".mp3") || name.contains("/")
                            || name.contains("\\") || name.contains("..") || f.optBoolean("private")
                            || !f.optString("private").matches("(?i)(|false|0)")) continue;
                    String title = f.optString("title", name.substring(0,name.length()-4));
                    if (!SearchMatch.matches(query,title,artist,album)) continue;
                    String audio = "https://archive.org/download/"+id+"/"+enc(name).replace("+","%20");
                    if (out.stream().anyMatch(t -> t.audio.equals(audio))) continue;
                    Track t = new Track(title,artist,"Internet Archive",license,rights,audio,
                            "https://archive.org/details/"+id,album,"","");
                    if (t.eligible()) {out.add(t); count++;}
                }
            } catch (Exception ignored) { /* One unavailable item must not hide other items. */ }
        }
        return out;
    }

    static JSONArray stations(String country, String language) throws Exception {
        if (!country.matches("[a-z]{2}|")) throw new IllegalArgumentException("Invalid country");
        String params = "hidebroken=true&order=votes&reverse=true&limit=50";
        if (!country.isEmpty()) params += "&countrycode="+country.toUpperCase(Locale.ROOT);
        if (!language.isEmpty()) params += "&language="+enc(language);
        Exception last = null;
        for (String host : new String[]{"de1.api.radio-browser.info","nl1.api.radio-browser.info"}) {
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

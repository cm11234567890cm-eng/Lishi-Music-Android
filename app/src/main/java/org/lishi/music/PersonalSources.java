package org.lishi.music;

import android.util.Xml;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.xmlpull.v1.XmlPullParser;

final class PersonalSources {
    enum Format { AUDIO, M3U, PLS, RSS }
    static final String GROUP = "local_custom_sources";

    static List<Track> load(String title, String url, Format format) throws Exception {
        if (!Track.https(url)) throw new IOException("HTTPS URL required");
        ArrayList<Track> results = new ArrayList<>();
        if (format == Format.AUDIO) {
            add(results, title, url, false);
            return results;
        }
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(7000);
        connection.setReadTimeout(7000);
        try {
            if (connection.getResponseCode() != 200) throw new IOException("HTTP " + connection.getResponseCode());
            try (java.io.InputStream stream = connection.getInputStream()) {
                byte[] input = Catalog.readBounded(stream, 512_000);
                if (format == Format.RSS) rss(results, input, url);
                else playlist(results, new String(input, StandardCharsets.UTF_8), url, format == Format.PLS);
            }
        } finally {
            connection.disconnect();
        }
        if (results.isEmpty()) throw new IOException("No eligible HTTPS audio entries");
        return results;
    }

    private static void playlist(List<Track> results, String body, String base, boolean pls) {
        String title = "";
        Map<String, String> files = new LinkedHashMap<>(), titles = new LinkedHashMap<>();
        for (String raw : body.split("\\r?\\n")) {
            if (results.size() >= 60 || files.size() >= 60) break;
            String line = raw.replace("\uFEFF", "").trim();
            if (pls) {
                int i = line.indexOf('=');
                if (i < 0) continue;
                String key = line.substring(0, i).toLowerCase(Locale.ROOT);
                if (key.matches("file[0-9]{1,3}")) files.put(key.substring(4), line.substring(i+1).trim());
                if (key.matches("title[0-9]{1,3}")) titles.put(key.substring(5), line.substring(i+1).trim());
            } else if (line.startsWith("#EXTINF:")) {
                int comma = line.indexOf(',');
                title = comma < 0 ? "" : line.substring(comma + 1).trim();
            } else if (!line.startsWith("#") && !line.isEmpty()) {
                add(results, title, resolve(base, line), true);
                title = "";
            }
        }
        for (Map.Entry<String, String> file : files.entrySet())
            add(results, titles.getOrDefault(file.getKey(), ""), resolve(base, file.getValue()), true);
    }

    private static void rss(List<Track> results, byte[] input, String base) throws Exception {
        XmlPullParser parser = Xml.newPullParser();
        if (parser.getFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL))
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false);
        parser.setInput(new ByteArrayInputStream(input), null);
        int depth = -1;
        String title = "", audio = "";
        for (int event = parser.getEventType(); event != XmlPullParser.END_DOCUMENT && results.size() < 60; event = parser.nextToken()) {
            if (event == XmlPullParser.DOCDECL) throw new IOException("RSS document declarations are unsupported");
            if (event == XmlPullParser.START_TAG && "item".equals(parser.getName())) {
                depth = parser.getDepth();
                title = "";
                audio = "";
            } else if (depth > 0 && event == XmlPullParser.START_TAG && parser.getDepth() == depth + 1) {
                if ("title".equals(parser.getName())) title = parser.nextText();
                if ("enclosure".equals(parser.getName())) {
                    String mime = parser.getAttributeValue(null, "type");
                    if (mime != null && mime.startsWith("audio/")) audio = resolve(base, parser.getAttributeValue(null, "url"));
                }
            } else if (depth > 0 && event == XmlPullParser.END_TAG && parser.getDepth() == depth && "item".equals(parser.getName())) {
                add(results, title, audio, false);
                depth = -1;
            }
        }
    }

    private static String resolve(String base, String value) {
        try { return URI.create(base).resolve(value).toString(); }
        catch (IllegalArgumentException | NullPointerException e) { return ""; }
    }

    private static void add(List<Track> rows, String title, String url, boolean radio) {
        if (!Track.https(url) || rows.stream().anyMatch(track -> track.audio.equals(url))) return;
        String label = title.isEmpty() ? URI.create(url).getHost() : title.substring(0, Math.min(140, title.length()));
        rows.add(new Track(label, "", radio ? "Personal radio" : "Personal audio", "On-device link", "", url, ""));
    }
}

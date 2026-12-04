package org.lishi.music;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

final class PersonalSourceTest {
    private static final String BASE = "https://podcast.example.org/path/list";
    private static Method playlist, rss;

    public static void main(String[] args) throws Exception {
        playlist = PersonalSources.class.getDeclaredMethod("playlist", List.class, String.class, String.class, boolean.class);
        rss = PersonalSources.class.getDeclaredMethod("rss", List.class, byte[].class, String.class);
        playlist.setAccessible(true);
        rss.setAccessible(true);
        List<Track> entries = playlist("#EXTM3U\n#EXTINF:-1,Station\nstream.mp3\nstream.mp3\nhttp://radio.example.org/plain", false);
        require(entries.size()==1 && entries.get(0).title.equals("Station"));
        require(entries.get(0).audio.equals("https://podcast.example.org/path/stream.mp3"));
        require(entries.get(0).kind() == Track.Kind.LIVE && !entries.get(0).canDownload());
        entries = playlist("[playlist]\nTitle1=One\nFile1=https://radio.example.org/live\nFile2=http://radio.example.org/plain", true);
        require(entries.size()==1 && entries.get(0).title.equals("One"));
        entries = rss("<rss><channel><item><title>Episode 1</title><enclosure type=\"audio/mpeg\" url=\"one.mp3\" /></item><item><title>PDF</title><enclosure type=\"application/pdf\" url=\"notice.pdf\"/></item></channel></rss>");
        require(entries.size()==1 && entries.get(0).title.equals("Episode 1"));
        require(entries.get(0).playable() && entries.get(0).kind() == Track.Kind.FULL && !entries.get(0).canDownload());
        boolean rejected = false;
        try { rss("<!DOCTYPE rss [<!ENTITY bad SYSTEM 'file:///tmp/private'>]><rss>&bad;</rss>"); }
        catch (InvocationTargetException expected) { rejected = expected.getCause() instanceof java.io.IOException; }
        require(rejected);
        entries = PersonalSources.load("Personal Audio", "https://example.org/my-audio.mp3", PersonalSources.Format.AUDIO);
        require(entries.size()==1 && entries.get(0).title.equals("Personal Audio"));
        System.out.println("8/8 personal-source parser and HTTPS safety checks passed");
    }

    private static List<Track> playlist(String body, boolean pls) throws Exception {
        ArrayList<Track> tracks = new ArrayList<>();
        playlist.invoke(null, tracks, body, BASE, pls);
        return tracks;
    }

    private static List<Track> rss(String body) throws Exception {
        ArrayList<Track> tracks = new ArrayList<>();
        rss.invoke(null, tracks, body.getBytes(StandardCharsets.UTF_8), BASE);
        return tracks;
    }

    private static void require(boolean result) {
        if (!result) throw new AssertionError();
    }
}

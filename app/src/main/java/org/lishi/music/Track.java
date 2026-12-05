package org.lishi.music;

import java.net.URI;
import java.util.Set;

public final class Track {
    private static final Set<String> LICENSES = new java.util.HashSet<>(java.util.Arrays.asList(
            "cc0", "pdm", "by", "by-sa", "by-nc", "by-nc-sa", "by-nd", "by-nc-nd"));
    public final String title, creator, source, license, licenseUrl, audio, page, album, art, download;

    public Track(String title, String creator, String source, String license,
                 String licenseUrl, String audio, String page) {
        this(title, creator, source, license, licenseUrl, audio, page, "", "", "");
    }

    public Track(String title, String creator, String source, String license,
                 String licenseUrl, String audio, String page, String album, String art, String download) {
        this.title = title;
        this.creator = creator;
        this.source = source;
        this.license = license;
        this.licenseUrl = licenseUrl;
        this.audio = audio;
        this.page = page;
        this.album = album;
        this.art = art;
        this.download = download;
    }

    public static boolean https(String value) {
        try {
            URI uri = URI.create(value);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                    && uri.getUserInfo() == null;
        } catch (IllegalArgumentException | NullPointerException ex) {
            return false;
        }
    }

    public boolean eligible() {
        return LICENSES.contains(license) && https(licenseUrl) && https(page) && https(audio);
    }

    enum Kind { FULL, EXTERNAL, LIVE, LOCAL }

    Kind kind() {
        if (audio.isEmpty()) return Kind.EXTERNAL;
        if (source.equals("Radio Paradise") || source.equals("Radio Browser")
                || source.equals("Personal radio")) return Kind.LIVE;
        return audio.startsWith("content:") ? Kind.LOCAL : Kind.FULL;
    }

    boolean playable() {
        return https(audio) || audio.startsWith("content:")
                || source.equals("Radio Paradise") && RadioPolicy.HTTP_PRESET.equals(audio);
    }

    public boolean canDownload() {
        return https(download) && https(page) && (source.equals("Wikimedia Commons") || eligible());
    }
}

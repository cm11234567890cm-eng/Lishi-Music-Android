package org.lishi.music;

import java.net.URI;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

final class ExternalLinks {
    private static final Set<String> HOSTS = new HashSet<>(Arrays.asList(
            "archive.org", "audius.co", "ccmixter.org", "www.ccmixter.org",
            "commons.wikimedia.org", "creativecommons.org", "freq.co.za", "github.com",
            "music.youtube.com", "musicbrainz.org",
            "open.spotify.com", "openverse.org", "radioparadise.com", "sabc-plus.com",
            "www.radio-browser.info"));

    static boolean allowed(String value) {
        if (!Track.https(value)) return false;
        URI uri = URI.create(value);
        return (uri.getPort() == -1 || uri.getPort() == 443)
                && HOSTS.contains(uri.getHost().toLowerCase(Locale.ROOT));
    }

    static boolean playlistAllowed(String value) {
        if (!allowed(value)) return false;
        URI uri = URI.create(value);
        return "freq.co.za".equalsIgnoreCase(uri.getHost()) && "/charts/".equals(uri.getPath());
    }
}

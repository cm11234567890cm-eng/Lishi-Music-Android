package org.lishi.music;

final class RadioPolicy {
    static final String SETTINGS = "global_music_settings";
    static final String ALLOW_CLEARTEXT = "allow_cleartext_radio";
    static final String HTTP_PRESET = "http://stream-dc1.radioparadise.com/mp3-128";

    private RadioPolicy() {}

    static boolean permitsCleartext(String uri, boolean optedIn) {
        return optedIn && HTTP_PRESET.equals(uri);
    }
}

package org.lishi.music;

import java.nio.file.Files;
import java.nio.file.Path;
import org.json.JSONObject;

final class PolicyRegression {
    static void require(boolean result, String failure) {
        if (!result) throw new AssertionError(failure);
    }

    static void invalidDirectory(String value) throws Exception {
        try {
            DirectoryConfig.validate(value);
        } catch (IllegalArgumentException | org.json.JSONException expected) {
            return;
        }
        throw new AssertionError("Invalid directory accepted");
    }

    public static void main(String[] args) throws Exception {
        String raw = Files.readString(Path.of(args[0]));
        DirectoryConfig.validate(raw);
        invalidDirectory(raw.replace("https://freq.co.za/", "http://freq.co.za/"));
        invalidDirectory(raw.replace("freq.co.za/", "freq.co.za.attacker.invalid/"));
        invalidDirectory(raw.replace("freq.co.za/", "freq.co.za:444/"));
        invalidDirectory(raw.replace("freq.co.za/", "x@freq.co.za/"));
        invalidDirectory(" ".repeat(65536) + raw);
        invalidDirectory(new JSONObject(raw).put("version", "1").toString());
        require(!ExternalLinks.allowed("https://music.apple.com/za/new"), "removed store");
        require(!ExternalLinks.allowed("https://itunes.apple.com/"), "removed match endpoint");
        require(ExternalLinks.allowed("https://open.spotify.com/search/Jay%20Chou"), "official link");
        require(!ExternalLinks.allowed("https://unknown.invalid/"), "arbitrary HTTPS");
        require(!ExternalLinks.allowed("http://open.spotify.com/"), "cleartext external link");
        require(!RadioPolicy.permitsCleartext(RadioPolicy.HTTP_PRESET, false), "default-off radio");
        require(RadioPolicy.permitsCleartext(RadioPolicy.HTTP_PRESET, true), "opt-in radio");
        require(!RadioPolicy.permitsCleartext("http://stream-dc1.radioparadise.com/other", true), "other path");
        require(!RadioPolicy.permitsCleartext("http://example.invalid/stream", true), "other radio");
        require(SearchMatch.externalArtist("周杰倫"), "traditional commercial alias");
        require(SearchMatch.externalArtist("  Taylor SWIFT  "), "commercial artist normalization");
        require(!SearchMatch.externalArtist("Chopin"), "open composer query");
        System.out.println("Directory, external links, commercial artist and cleartext radio policy checks passed.");
    }
}

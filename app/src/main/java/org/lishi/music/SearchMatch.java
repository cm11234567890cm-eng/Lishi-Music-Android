package org.lishi.music;

import java.text.Normalizer;
import java.util.Locale;

final class SearchMatch {
    private static volatile String[][] artists = {
        {"刘德华", "劉德華", "Andy Lau", "Lau Tak Wah"},
        {"张学友", "張學友", "Jacky Cheung", "Cheung Hok Yau"},
        {"邓丽君", "鄧麗君", "Teresa Teng"},
        {"周杰伦", "周杰倫", "Jay Chou"},
        {"Beyond"}
    };

    private static final java.util.Set<String> EXTERNAL_ARTISTS = new java.util.HashSet<>(
            java.util.Arrays.asList("周杰伦", "周杰倫", "jaychou", "刘德华", "劉德華", "andylau", "lautakwah",
                    "张学友", "張學友", "jackycheung", "cheunghokyau", "邓丽君", "鄧麗君", "teresateng",
                    "beyond", "beyond乐队", "beyond樂隊", "taylorswift", "adele", "edsheeran", "michaeljackson",
                    "thebeatles", "busimhlongo", "brendafassie", "miriammakeba", "hughmasekela",
                    "ladysmithblackmambazo", "王菲", "fayewong", "陈奕迅", "陳奕迅", "easonchan",
                    "林俊杰", "林俊傑", "jjlin", "梅艳芳", "梅艷芳", "anitamui", "张国荣", "張國榮",
                    "lesliecheung", "李宗盛", "jonathanlee", "邓紫棋", "鄧紫棋", "gem", "gloriatang"));

    static boolean externalArtist(String value) {
        String name = normalize(value);
        if (EXTERNAL_ARTISTS.contains(name)) return true;
        for (String[] group : artists) {
            if (!EXTERNAL_ARTISTS.contains(normalize(group[0]))) continue;
            for (String alias : group) if (name.equals(normalize(alias))) return true;
        }
        return false;
    }

    static void setArtists(String[][] groups) { artists = groups; }

    static String lookupTerm(String value) {
        String key = normalize(value);
        for (String[] group : artists) {
            for (String alias : group) {
                if (!key.equals(normalize(alias))) continue;
                for (String alternative : group)
                    if (alternative.matches("[A-Za-z].*")) return alternative;
                return value;
            }
        }
        return value;
    }

    static boolean sameRecording(Track first, Track second) {
        String title = normalize(first.title);
        return !title.isEmpty() && title.equals(normalize(second.title))
                && sameArtist(first.creator, second.creator);
    }

    static String normalize(String value) {
        return Normalizer.normalize(value == null ? "" : value, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    static boolean hasChineseAlias(String query) {
        String key = normalize(query);
        for (String[] group : artists) {
            for (String alias : group) {
                if (!key.equals(normalize(alias))) continue;
                for (String alternative : group)
                    if (alternative.matches(".*[\\u3400-\\u9fff].*")) return true;
                return false;
            }
        }
        return false;
    }

    static boolean artistQuery(String query) {
        String q = normalize(query);
        for (String[] group : artists) for (String alias : group)
            if (q.equals(normalize(alias))) return true;
        return false;
    }

    static boolean sameArtist(String expected, String actual) {
        if (artistQuery(expected)) return matches(expected, "", actual, "");
        return !normalize(expected).isEmpty() && normalize(expected).equals(normalize(actual));
    }

    private static boolean composer(String alias) {
        return alias.equals("mozart") || alias.equals("beethoven") || alias.equals("chopin")
                || alias.equals("johannsebastianbach");
    }

    static boolean matches(String query, String title, String creator, String album) {
        String q = normalize(query);
        if (q.isEmpty()) return false;
        String artist = normalize(creator);
        for (String[] group : artists) {
            for (String alias : group) {
                if (!q.equals(normalize(alias))) continue;
                boolean classical = composer(normalize(group[0]));
                for (String candidate : group) {
                    String canonical = normalize(candidate);
                    if (artist.equals(canonical)) return true;
                    if (classical && (normalize(title).contains(canonical) || normalize(album).contains(canonical))) return true;
                }
                return false;
            }
        }
        return normalize(title).contains(q) || artist.contains(q) || normalize(album).contains(q);
    }
}

package org.lishi.music;

public final class SearchMatchTest {
    private static int checks;
    private static void expect(boolean expected, String query, String title, String creator, String album) {
        if (SearchMatch.matches(query, title, creator, album) != expected)
            throw new AssertionError(query + " / " + title + " / " + creator);
        checks++;
    }
    public static void main(String[] args) {
        expect(false, "张学友", "02 张宇 - 浪人情歌(live版)", "ruby", "");
        expect(false, "张学友", "Overwhelmingly Mixed!!!", "DJ友達未満", "");
        expect(false, "刘德华", "刘德华 - 又弹起心爱的土琵琶", "李林", "");
        expect(true, "刘德华", "忘情水", "Andy Lau", "");
        expect(true, "张学友", "吻别", "張學友", "");
        expect(true, "周杰伦", "晴天", "Jay Chou", "");
        expect(true, "邓丽君", "月亮代表我的心", "鄧麗君", "");
        expect(false, "抖音2026", "EDC Mexico 2022", "Borgore", "");
        expect(false, "抖音2026", "2020抖音爆红歌曲", "Justincao", "");
        expect(true, "抖音2026", "抖音 2026 热歌", "Test uploader", "");
        expect(true, "忘情水", "忘情水", "刘德华", "");
        expect(false, "Beyond", "Beyond remix", "Unrelated uploader", "");
        expect(false, "   ", "Anything", "Anyone", "");
        if(!SearchMatch.sameArtist("刘德华","Andy Lau") || SearchMatch.sameArtist("刘德华","李林") || SearchMatch.sameArtist("Busi Mhlongo","Other") || !SearchMatch.sameArtist("Busi Mhlongo","Busi Mhlongo")) throw new AssertionError("Exact artist match");
        checks+=4;
        System.out.println("SearchMatch: " + checks + " checks passed");
    }
}

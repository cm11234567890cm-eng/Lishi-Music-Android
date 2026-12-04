import org.lishi.music.Track;
public class TrackTest {
    static Track t(String l,String a,String p){return new Track("Demo","Author","test",l,"https://creativecommons.org/licenses/by/4.0/",a,p);}
    static void check(boolean condition){if(!condition)throw new AssertionError();}
    public static void main(String[] args){String a="https://example.org/audio.ogg",p="https://example.org/source";check(t("by",a,p).eligible());check(t("cc0",a,p).eligible());check(!t("unknown",a,p).eligible());check(!t("by","http://example.org/audio",p).eligible());check(!t("by",a,"file:///tmp/a").eligible());check(!t("by",a,"").eligible());check(!Track.https("https://name:secret@example.org/"));check(!Track.https("not a URL"));System.out.println("8/8 policy/URL checks passed (not Android runtime tests)");}
}

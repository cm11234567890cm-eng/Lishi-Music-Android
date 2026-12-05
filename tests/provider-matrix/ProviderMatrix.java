package org.lishi.music;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

final class ProviderMatrix {
    private static final Map<String, List<String>> TERMS = Map.of(
        "中文歌手", List.of("周杰伦", "刘德华", "张学友", "邓丽君", "Beyond"),
        "南非歌手", List.of("Busi Mhlongo", "Brenda Fassie", "Miriam Makeba", "Hugh Masekela", "Ladysmith Black Mambazo"),
        "英文歌手", List.of("Taylor Swift", "Adele", "Ed Sheeran", "Michael Jackson", "The Beatles"),
        "古典器乐", List.of("Mozart", "Beethoven", "Chopin", "Johann Sebastian Bach", "piano"));

    public static void main(String[] args) throws Exception {
        String variant = args[0];
        if (!variant.equals("before")) {
            JSONArray artists = new JSONObject(Files.readString(Path.of(args[1]))).getJSONArray("artists");
            String[][] aliases = new String[artists.length()][];
            for (int i = 0; i < artists.length(); i++) {
                JSONArray row = artists.getJSONArray(i);
                aliases[i] = new String[row.length()];
                for (int j = 0; j < row.length(); j++) aliases[i][j] = row.getString(j);
            }
            SearchMatch.class.getDeclaredMethod("setArtists", String[][].class).invoke(null, (Object) aliases);
        }
        ExecutorService executor = Executors.newFixedThreadPool(12);
        try {
            List<Callable<JSONObject>> tasks = new ArrayList<>();
            for (var group : TERMS.entrySet()) for (String term : group.getValue()) {
                for (var source : Catalog.Source.values()) tasks.add(() -> probe(group.getKey(), term, source));
            }
            JSONArray output = new JSONArray();
            for (var task : executor.invokeAll(tasks)) output.put(task.get());
            System.out.println(new JSONObject().put("variant", variant).put("observations", output).toString(2));
        } finally { executor.shutdownNow(); }
    }

    private static long lastStoreRequest;
    private static synchronized void paceStore() throws InterruptedException {
        long now = System.nanoTime() / 1_000_000;
        long remaining = 3300 - (now - lastStoreRequest);
        if (remaining > 0) Thread.sleep(remaining);
        lastStoreRequest = System.nanoTime() / 1_000_000;
    }

    private static JSONObject probe(String group, String term, Catalog.Source source) {
        JSONObject record = new JSONObject().put("group", group).put("query", term).put("source", source.name());
        JSONArray rows = new JSONArray();
        Object counters = startDiagnostics();
        try {
            if (source.name().equals("STORE")) paceStore();
            long start = System.nanoTime();
            for (Track track : source.search(term)) {
                rows.put(new JSONObject().put("title", track.title).put("artist", track.creator)
                        .put("source", track.source).put("audio", track.audio).put("page", track.page)
                        .put("key", SearchMatch.normalize(track.title) + "|" + SearchMatch.normalize(track.creator)));
            }
            record.put("search_ms", (System.nanoTime() - start) / 1_000_000);
        } catch (Exception ex) { record.put("error", ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage()); }
        if (counters != null) {
            try {
                Class<?> type = counters.getClass();
                for (String field : List.of("providerRows", "archiveAudioCandidates", "archiveItemFetchErrors", "strictMatchRejects", "commercialRightsRejects"))
                    record.put(field, type.getDeclaredField(field).getInt(counters));
                type.getDeclaredMethod("finish").invoke(null);
            } catch (ReflectiveOperationException ex) { throw new IllegalStateException(ex); }
        }
        return record.put("rows", rows);
    }

    private static Object startDiagnostics() {
        try {
            return Class.forName("org.lishi.music.SearchDiagnostics").getDeclaredMethod("start").invoke(null);
        } catch (ClassNotFoundException ex) {
            return null;
        } catch (ReflectiveOperationException ex) { throw new IllegalStateException(ex); }
    }
}

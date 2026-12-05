package org.lishi.music;

/** Optional per-search counters used by the provider audit harness. */
final class SearchDiagnostics {
    private static final ThreadLocal<SearchDiagnostics> ACTIVE = new ThreadLocal<>();
    int providerRows;
    int archiveAudioCandidates;
    int archiveItemFetchErrors;
    int strictMatchRejects;
    int commercialRightsRejects;

    static SearchDiagnostics start() {
        SearchDiagnostics result = new SearchDiagnostics();
        ACTIVE.set(result);
        return result;
    }

    static void finish() { ACTIVE.remove(); }

    static void rows(int count) {
        SearchDiagnostics active = ACTIVE.get();
        if (active != null) active.providerRows += count;
    }

    static void archiveAudio() {
        SearchDiagnostics active = ACTIVE.get();
        if (active != null) active.archiveAudioCandidates++;
    }

    static void archiveError() {
        SearchDiagnostics active = ACTIVE.get();
        if (active != null) active.archiveItemFetchErrors++;
    }

    static void commercialReject() {
        SearchDiagnostics active = ACTIVE.get();
        if (active != null) active.commercialRightsRejects++;
    }

    static boolean match(boolean matched) {
        SearchDiagnostics active = ACTIVE.get();
        if (!matched && active != null) active.strictMatchRejects++;
        return matched;
    }
}

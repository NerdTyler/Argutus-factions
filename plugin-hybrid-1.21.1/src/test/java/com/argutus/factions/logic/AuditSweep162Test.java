package com.argutus.factions.logic;

import com.argutus.factions.hook.HookResolution;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Audit sweep 1.6.2 pure-logic tests:
 *  - HIGH-1/MED-16: the shared hook-resolution classification - transients
 *    (absent / not-yet-enabled / manager-null) are never latched, only a
 *    READY outcome may proceed to the genuine-failure/success latching.
 *  - Source-wiring guards: every Factions hook routes its plugin lookup
 *    through HookResolution (no cache-first latch can creep back), the
 *    published Phase-10 API null-guards manager, LettersHook's
 *    declarationBonus resolves lazily (LOW-5), and FactionStore saves
 *    atomically (MED-8).
 */
class AuditSweep162Test {

    // ---------- HIGH-1: transient classification ----------

    @Test
    void absentPluginIsTransient() {
        HookResolution.Outcome o = HookResolution.classify(false, false, false);
        assertEquals(HookResolution.Outcome.TRANSIENT_ABSENT, o);
        assertTrue(HookResolution.isTransient(o));
    }

    @Test
    void presentButNotEnabledIsTransient() {
        HookResolution.Outcome o = HookResolution.classify(true, false, false);
        assertEquals(HookResolution.Outcome.TRANSIENT_NOT_ENABLED, o);
        assertTrue(HookResolution.isTransient(o));
    }

    @Test
    void enabledButManagerNullIsTransient() {
        HookResolution.Outcome o = HookResolution.classify(true, true, true);
        assertEquals(HookResolution.Outcome.TRANSIENT_MANAGER_NULL, o);
        assertTrue(HookResolution.isTransient(o));
    }

    @Test
    void enabledWithManagerIsReady() {
        HookResolution.Outcome o = HookResolution.classify(true, true, false);
        assertEquals(HookResolution.Outcome.READY, o);
        assertFalse(HookResolution.isTransient(o));
    }

    @Test
    void absentDominatesOtherFlags() {
        // A plugin that does not exist cannot be "enabled with null manager".
        assertEquals(HookResolution.Outcome.TRANSIENT_ABSENT,
                HookResolution.classify(false, true, true));
    }

    // ---------- wiring guards (source-level, no server needed) ----------

    private static String source(String rel) throws Exception {
        java.nio.file.Path p = java.nio.file.Path.of("src/main/java/com/argutus/factions", rel);
        assertTrue(java.nio.file.Files.exists(p), "missing source " + rel);
        return java.nio.file.Files.readString(p);
    }

    @Test
    void everyHookRoutesThroughHookResolution() throws Exception {
        for (String hook : new String[]{"SkillsHook", "FaithHook", "NpcsHook", "CrownHook",
                "BlockadesHook", "LettersHook", "RacesHook", "BlueMapHook"}) {
            String src = source("hook/" + hook + ".java");
            assertTrue(src.contains("HookResolution.presentEnabled"),
                    hook + " must classify transients via HookResolution (HIGH-1)");
            assertTrue(src.contains("GENUINE"), hook + " must log genuine failures distinctly (HIGH-1)");
        }
    }

    @Test
    void racesHookSetsResolvedOnlyAfterLookupSucceeds() throws Exception {
        String src = source("hook/RacesHook.java");
        int lookup = src.indexOf("mgr.getClass().getMethod(\"getRace\"");
        int commit = src.indexOf("resolved = true;", lookup);
        assertTrue(lookup >= 0 && commit > lookup,
                "MED-16: resolved must be set after the getRace lookup, not before");
    }

    @Test
    void lettersDeclarationBonusResolvesLazily() throws Exception {
        String src = source("hook/LettersHook.java");
        int method = src.indexOf("public String declarationBonus");
        assertTrue(method >= 0);
        String body = src.substring(method, src.indexOf("}", src.indexOf("catch", method)) + 1);
        assertTrue(body.contains("resolve()"), "LOW-5: declarationBonus must call resolve()");
    }

    @Test
    void publishedApiNullGuardsManager() throws Exception {
        String src = source("ArgutusFactions.java");
        for (String api : new String[]{"registerDiscovery", "setCharterActive", "releaseClaimVeto",
                "activeClaimVeto", "registerWarDeclarationVeto", "unregisterWarDeclarationVeto",
                "warDeclarationVetoReason", "traditionIdsOf", "traditionsVisibleTo", "recordTraditionProgress"}) {
            int at = src.indexOf(api + "(");
            assertTrue(at >= 0, "missing published API " + api);
            String window = src.substring(at, Math.min(at + 400, src.length()));
            assertTrue(window.contains("manager == null") || window.contains("manager != null"),
                    "HIGH-4: " + api + " must null-guard manager");
        }
    }

    @Test
    void factionStoreSavesAtomically() throws Exception {
        String src = source("store/FactionStore.java");
        assertTrue(src.contains("ATOMIC_MOVE"), "MED-8: store save must atomic-rename");
        assertTrue(src.contains(".tmp"), "MED-8: store save must write a temp file first");
    }

    @Test
    void weeklyTaxSavesPerFactionForLow8() throws Exception {
        String src = source("FactionManager.java");
        int run = src.indexOf("public void runWeeklyTax()");
        int end = src.indexOf("private void runOligarchyWeek", run);
        String body = src.substring(run, end);
        // The per-faction save comment marks the LOW-8 mitigation inside the loop.
        assertTrue(body.contains("LOW-8"), "LOW-8: runWeeklyTax must persist per faction");
        assertTrue(body.indexOf("save();") < body.lastIndexOf("save();"),
                "LOW-8: runWeeklyTax must save inside the loop as well as at the end");
    }
}

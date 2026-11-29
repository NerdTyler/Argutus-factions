package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Enclaves (1.6.3, Tyler's ruling 2026-11-28: "Enclaves allowed") — the
 * contiguity gate on claiming is OUT. claimChunk / PoliticsEngine are
 * Bukkit-bound, so — following the AuditSweep162Test pattern — these are
 * source-wiring guards pinning the ruling at the only claim doors:
 *
 *  - no contiguity gate, config key, or adjacency helper survives anywhere
 *    in the claim path (a non-adjacent unclaimed chunk therefore claims);
 *  - the remaining claim gates (ClaimVeto first-refusal, ownership, claim
 *    cap, tiered cost) are still present in claimChunk, in their original
 *    order, so a foreign-owned chunk / a capped faction / an unaffordable
 *    claim still refuse exactly as before (their amounts are pinned by
 *    ClaimVetoTest / ClaimLimitsTest / ClaimCostTest);
 *  - wartime overclaim carries no adjacency term either.
 */
class Enclaves163Test {

    private static String source(String rel) throws Exception {
        java.nio.file.Path p = java.nio.file.Path.of("src/main/java/com/argutus/factions", rel);
        assertTrue(java.nio.file.Files.exists(p), "missing source " + rel);
        return java.nio.file.Files.readString(p);
    }

    private static String claimChunkBody(String src) {
        int start = src.indexOf("public String claimChunk(");
        assertTrue(start >= 0, "claimChunk must exist");
        int end = src.indexOf("\n    public ", start + 1);
        assertTrue(end > start, "claimChunk body must be bounded");
        return src.substring(start, end);
    }

    // Assertions target the executable shapes (the config read, the helper
    // definition, the refusal string) — prose comments documenting the
    // removal legitimately still name what was removed.

    @Test
    void claimChunkHasNoContiguityGate() throws Exception {
        String body = claimChunkBody(source("FactionManager.java"));
        assertFalse(body.contains("getBoolean(\"land.contiguity-required\""),
                "1.6.3: claimChunk must not read the contiguity key — enclaves are legal");
        assertFalse(body.contains("isAdjacentToOwn("),
                "1.6.3: claimChunk must not consult adjacency");
        assertFalse(body.contains("Claims must be contiguous with your existing land."),
                "1.6.3: the contiguity refusal message is gone");
    }

    @Test
    void noContiguityMachinerySurvivesInFactionManager() throws Exception {
        String src = source("FactionManager.java");
        assertFalse(src.contains("getBoolean(\"land.contiguity-required\""),
                "1.6.3: the contiguity config read (incl. its default-true path) is gone");
        assertFalse(src.contains("boolean isAdjacentToOwn("),
                "1.6.3: the adjacency helper was removed with the gate it served");
    }

    @Test
    void remainingClaimGatesStillRefuseInOriginalOrder() throws Exception {
        String body = claimChunkBody(source("FactionManager.java"));
        int veto = body.indexOf("Claim REFUSED by first refusal");
        int owned = body.indexOf("That chunk is already claimed.");
        int cap = body.indexOf("Claim limit reached");
        int cost = body.indexOf("Neither the treasury nor you can afford");
        assertTrue(veto >= 0, "ClaimVeto first-refusal gate must remain");
        assertTrue(owned > veto, "ownership refusal must remain, after the veto");
        assertTrue(cap > owned, "claim-cap refusal must remain, after ownership");
        assertTrue(cost > cap, "tiered-cost refusal must remain, after the cap");
    }

    @Test
    void overclaimHasNoAdjacencyTerm() throws Exception {
        String math = source("logic/OverclaimMath.java");
        assertFalse(math.toLowerCase().contains("adjacenttoownclaims"),
                "1.6.3: OverclaimMath takes no adjacency input");
        String politics = source("PoliticsEngine.java");
        assertFalse(politics.contains("isAdjacentToOwn"),
                "1.6.3: PoliticsEngine must not compute adjacency for overclaim");
        int at = politics.indexOf("Overclaim blocked:");
        assertTrue(at >= 0, "overclaim refusal message must exist");
        String msg = politics.substring(at, politics.indexOf("\";", at));
        assertFalse(msg.contains("adjacent to your land"),
                "1.6.3: the overclaim refusal must not demand adjacency");
    }

    @Test
    void configCarriesNoContiguityKey() throws Exception {
        java.nio.file.Path p = java.nio.file.Path.of("src/main/resources/config.yml");
        assertTrue(java.nio.file.Files.exists(p), "missing config.yml");
        String cfg = java.nio.file.Files.readString(p);
        assertFalse(cfg.contains("contiguity-required: true"),
                "1.6.3: land.contiguity-required must not ship enabled in the bundled config");
        assertFalse(cfg.lines().anyMatch(l -> l.trim().startsWith("contiguity-required:")),
                "1.6.3: land.contiguity-required is removed from the bundled config entirely");
    }
}

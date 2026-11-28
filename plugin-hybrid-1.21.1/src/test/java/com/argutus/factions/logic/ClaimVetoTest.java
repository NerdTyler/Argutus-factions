package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ClaimVetoTest {
    private static final UUID HOLDER = UUID.randomUUID();
    private static final UUID RIVAL = UUID.randomUUID();
    private static final long NOW = 1_700_000_000_000L;

    private static ClaimVeto.Discovery disc(String key, UUID holder, long ends, boolean active, boolean released) {
        return new ClaimVeto.Discovery(key, holder, null, "CH-1", ends, active, released);
    }

    @Test void vetoesThirdPartyInsideWindow() {
        var d = disc("world:10:10", HOLDER, NOW + 1000, true, false);
        assertEquals(ClaimVeto.Verdict.VETOED,
                ClaimVeto.evaluate("world:10:10", RIVAL, UUID.randomUUID(), List.of(d), NOW));
    }

    @Test void holderMayClaimOwnDiscovery() {
        var d = disc("world:10:10", HOLDER, NOW + 1000, true, false);
        assertEquals(ClaimVeto.Verdict.ALLOWED,
                ClaimVeto.evaluate("world:10:10", HOLDER, UUID.randomUUID(), List.of(d), NOW));
    }

    @Test void outsideWindowDoorAndCharterBlocksNothing() {
        // Window lapsed.
        assertEquals(ClaimVeto.Verdict.ALLOWED, ClaimVeto.evaluate("world:10:10", RIVAL, null,
                List.of(disc("world:10:10", HOLDER, NOW - 1, true, false)), NOW));
        // Charter no longer active.
        assertEquals(ClaimVeto.Verdict.ALLOWED, ClaimVeto.evaluate("world:10:10", RIVAL, null,
                List.of(disc("world:10:10", HOLDER, NOW + 1000, false, false)), NOW));
        // Veto released early.
        assertEquals(ClaimVeto.Verdict.ALLOWED, ClaimVeto.evaluate("world:10:10", RIVAL, null,
                List.of(disc("world:10:10", HOLDER, NOW + 1000, true, true)), NOW));
        // Undiscovered ground in the same region: a different chunk is never vetoed.
        assertEquals(ClaimVeto.Verdict.ALLOWED, ClaimVeto.evaluate("world:11:10", RIVAL, null,
                List.of(disc("world:10:10", HOLDER, NOW + 1000, true, false)), NOW));
        // No discoveries at all.
        assertEquals(ClaimVeto.Verdict.ALLOWED, ClaimVeto.evaluate("world:10:10", RIVAL, null, List.of(), NOW));
    }

    @Test void personalCharterHolderMatchesByPlayer() {
        UUID loner = UUID.randomUUID();
        var d = new ClaimVeto.Discovery("world:1:2", null, loner, "CH-9", NOW + 1000, true, false);
        assertEquals(ClaimVeto.Verdict.VETOED, ClaimVeto.evaluate("world:1:2", RIVAL, UUID.randomUUID(), List.of(d), NOW));
        assertEquals(ClaimVeto.Verdict.ALLOWED, ClaimVeto.evaluate("world:1:2", null, loner, List.of(d), NOW));
    }

    @Test void claimKeysUseTheViewerStoreFormat() {
        // The veto reads claims through the same store the claim viewer derives from:
        // ClaimMap.Coord.key() output is the veto's claim key.
        assertEquals("world:10:-3", new ClaimMap.Coord("world", 10, -3).key());
        var d = disc(new ClaimMap.Coord("world", 10, -3).key(), HOLDER, NOW + 1000, true, false);
        assertNotNull(ClaimVeto.activeVeto("world:10:-3", RIVAL, null, List.of(d), NOW));
    }
}

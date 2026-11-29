package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OverclaimMathTest {

    @Test
    void allConditionsMetAllowsOverclaim() {
        assertTrue(OverclaimMath.canOverclaim(true, false, 5, true));
        assertTrue(OverclaimMath.canOverclaim(true, false, 2, true));
    }

    @Test
    void notAtWarBlocks() {
        assertFalse(OverclaimMath.canOverclaim(false, false, 5, true));
    }

    @Test
    void homeChunkIsProtected() {
        assertFalse(OverclaimMath.canOverclaim(true, true, 5, true));
    }

    @Test
    void lastClaimCanNeverBeTaken() {
        assertFalse(OverclaimMath.canOverclaim(true, false, 1, true));
        assertFalse(OverclaimMath.canOverclaim(true, false, 0, true));
    }

    @Test
    void enclaveSeizureNeedsNoAdjacency() {
        // 1.6.3 (Tyler's ruling: enclaves allowed): canOverclaim takes no
        // adjacency input at all — a wartime seizure deep inside enemy
        // territory, touching none of the attacker's land, is allowed
        // whenever the war / home / count / cooldown conditions hold.
        // (Before 1.6.3 this test asserted the opposite: adjacency refused.)
        assertTrue(OverclaimMath.canOverclaim(true, false, 5, true));
        assertTrue(OverclaimMath.canOverclaim(true, false, 2, true));
    }

    @Test
    void cooldownMustBeReady() {
        assertFalse(OverclaimMath.canOverclaim(true, false, 5, false));
    }
}

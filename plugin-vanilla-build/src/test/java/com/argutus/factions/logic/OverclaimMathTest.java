package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OverclaimMathTest {

    @Test
    void allConditionsMetAllowsOverclaim() {
        assertTrue(OverclaimMath.canOverclaim(true, false, 5, true, true));
        assertTrue(OverclaimMath.canOverclaim(true, false, 2, true, true));
    }

    @Test
    void notAtWarBlocks() {
        assertFalse(OverclaimMath.canOverclaim(false, false, 5, true, true));
    }

    @Test
    void homeChunkIsProtected() {
        assertFalse(OverclaimMath.canOverclaim(true, true, 5, true, true));
    }

    @Test
    void lastClaimCanNeverBeTaken() {
        assertFalse(OverclaimMath.canOverclaim(true, false, 1, true, true));
        assertFalse(OverclaimMath.canOverclaim(true, false, 0, true, true));
    }

    @Test
    void mustBeAdjacentToOwnClaims() {
        assertFalse(OverclaimMath.canOverclaim(true, false, 5, false, true));
    }

    @Test
    void cooldownMustBeReady() {
        assertFalse(OverclaimMath.canOverclaim(true, false, 5, true, false));
    }
}

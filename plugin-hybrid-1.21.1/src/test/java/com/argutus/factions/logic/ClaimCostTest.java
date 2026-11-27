package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClaimCostTest {

    private static final double T1 = ClaimCost.DEFAULT_TIER1;
    private static final double T2 = ClaimCost.DEFAULT_TIER2;
    private static final double T3 = ClaimCost.DEFAULT_TIER3;

    @Test
    void defaultsAreTylerNumbers() {
        assertEquals(25, T1);
        assertEquals(40, T2);
        assertEquals(50, T3);
    }

    @Test
    void tier1CoversFirstTenClaims() {
        assertEquals(25, ClaimCost.costFor(0, T1, T2, T3));
        assertEquals(25, ClaimCost.costFor(1, T1, T2, T3));
        assertEquals(25, ClaimCost.costFor(9, T1, T2, T3));
    }

    @Test
    void tier2CoversClaimsElevenToTwenty() {
        assertEquals(40, ClaimCost.costFor(10, T1, T2, T3));
        assertEquals(40, ClaimCost.costFor(15, T1, T2, T3));
        assertEquals(40, ClaimCost.costFor(19, T1, T2, T3));
    }

    @Test
    void tier3CoversTwentyOneAndUp() {
        assertEquals(50, ClaimCost.costFor(20, T1, T2, T3));
        assertEquals(50, ClaimCost.costFor(21, T1, T2, T3));
        assertEquals(50, ClaimCost.costFor(10_000, T1, T2, T3));
    }

    @Test
    void tierPricesComeFromArgumentsNotConstants() {
        assertEquals(7, ClaimCost.costFor(3, 7, 8, 9));
        assertEquals(8, ClaimCost.costFor(12, 7, 8, 9));
        assertEquals(9, ClaimCost.costFor(99, 7, 8, 9));
    }

    @Test
    void foundingClaimIsFreeAndUnaffectedByTiers() {
        assertTrue(ClaimCost.isFoundingClaim(0));
        assertFalse(ClaimCost.isFoundingClaim(1));
        // The founding (home) claim charges nothing whatever the tiers say...
        assertEquals(0, ClaimCost.chargeFor(0, T1, T2, T3));
        assertEquals(0, ClaimCost.chargeFor(0, 999, 999, 999));
        // ...and every later claim charges its tier price.
        assertEquals(25, ClaimCost.chargeFor(1, T1, T2, T3));
        assertEquals(25, ClaimCost.chargeFor(9, T1, T2, T3));
        assertEquals(40, ClaimCost.chargeFor(10, T1, T2, T3));
        assertEquals(50, ClaimCost.chargeFor(20, T1, T2, T3));
    }
}

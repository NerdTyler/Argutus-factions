package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClaimLimitsTest {

    @Test
    void baseFormula() {
        assertEquals(35, ClaimLimits.baseLimit(10, 5, 5));
        assertEquals(10, ClaimLimits.baseLimit(10, 5, 0));
    }

    @Test
    void monarchyPlusTwentyPercent() {
        assertEquals(42, ClaimLimits.monarchyLimit(10, 5, 5, 1.20)); // ceil(35 * 1.2)
        assertEquals(12, ClaimLimits.monarchyLimit(10, 5, 0, 1.20));
    }

    @Test
    void republicFlatBonus() {
        assertEquals(45, ClaimLimits.republicLimit(10, 5, 5, 10));
    }

    @Test
    void warbandHalf() {
        assertEquals(17, ClaimLimits.warbandLimit(10, 5, 5)); // floor(35/2)
        assertEquals(5, ClaimLimits.warbandLimit(10, 5, 0));
    }

    @Test
    void memberCapBonus() {
        assertEquals(25, ClaimLimits.memberCap(25, 0));
        assertEquals(30, ClaimLimits.memberCap(25, 5)); // Republic
    }

    @Test
    void anarchistReducedPerMember() {
        // reduced per-member rate: base 10 + 2/member
        assertEquals(20, ClaimLimits.anarchistLimit(10, 2, 5));
        assertEquals(10, ClaimLimits.anarchistLimit(10, 2, 0));
        assertEquals(10, ClaimLimits.anarchistLimit(10, 2, -3));
    }

    @Test
    void feudalLordBonus() {
        // base formula 35 + 2 lords * 3 bonus each
        assertEquals(41, ClaimLimits.feudalLimit(10, 5, 5, 2, 3));
        assertEquals(35, ClaimLimits.feudalLimit(10, 5, 5, 0, 3));
    }
}

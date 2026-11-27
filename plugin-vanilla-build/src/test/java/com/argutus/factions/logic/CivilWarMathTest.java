package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CivilWarMathTest {

    @Test
    void treasurySplitsProportionallyToMembers() {
        // 1,000 split 3 loyal / 1 rebel = 750 / 250
        assertArrayEquals(new double[]{750.0, 250.0}, CivilWarMath.splitTreasury(1000, 3, 1), 0.001);
    }

    @Test
    void treasurySplitAlwaysSumsToTreasury() {
        double[] split = CivilWarMath.splitTreasury(100, 1, 2);
        assertEquals(100.0, split[0] + split[1], 0.001);
        assertEquals(100.0 / 3.0, split[0], 0.001);
    }

    @Test
    void treasurySplitWithNoMembersKeepsAllLoyal() {
        assertArrayEquals(new double[]{1000.0, 0.0}, CivilWarMath.splitTreasury(1000, 0, 0), 0.001);
    }

    @Test
    void treasurySplitOneSideEmpty() {
        assertArrayEquals(new double[]{0.0, 500.0}, CivilWarMath.splitTreasury(500, 0, 4), 0.001);
        assertArrayEquals(new double[]{500.0, 0.0}, CivilWarMath.splitTreasury(500, 4, 0), 0.001);
    }

    @Test
    void winnerByClaims() {
        assertEquals(1, CivilWarMath.winnerByClaims(10, 7));
        assertEquals(-1, CivilWarMath.winnerByClaims(7, 10));
        assertEquals(0, CivilWarMath.winnerByClaims(7, 7));
    }

    @Test
    void contestWonAtExactlyRequiredMillis() {
        long required = 5L * 60 * 1000;
        assertTrue(CivilWarMath.contestWon(required, required));
        assertTrue(CivilWarMath.contestWon(required + 1, required));
        assertFalse(CivilWarMath.contestWon(required - 1, required));
    }

    @Test
    void amnestyIsTheDefault() {
        assertTrue(CivilWarMath.amnestyDefault());
    }
}

package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TaxMathTest {

    @Test
    void averageOfSnapshots() {
        assertEquals(2000.0, TaxMath.averageBalance(List.of(1000.0, 2000.0, 3000.0)), 0.001);
    }

    @Test
    void averageOfEmptyWeekIsZero() {
        assertEquals(0.0, TaxMath.averageBalance(List.of()), 0.001);
    }

    @Test
    void levyOnlyAboveFloor() {
        // avg 2000, floor 250, 15% -> 1750 * .15
        assertEquals(262.5, TaxMath.levy(2000, 250, 0.15, false, 0.5), 0.001);
    }

    @Test
    void levyAtOrBelowFloorIsZero() {
        assertEquals(0.0, TaxMath.levy(250, 250, 0.15, false, 0.5), 0.001);
        assertEquals(0.0, TaxMath.levy(100, 250, 0.30, false, 0.5), 0.001);
    }

    @Test
    void recruitPaysHalfRate() {
        double full = TaxMath.levy(2000, 250, 0.20, false, 0.5);
        double recruit = TaxMath.levy(2000, 250, 0.20, true, 0.5);
        assertEquals(full / 2, recruit, 0.001);
    }

    @Test
    void offlineThresholdByMembers() {
        assertTrue(TaxMath.offlineTaxApplies(5, 0, 5, 30));
        assertFalse(TaxMath.offlineTaxApplies(4, 0, 5, 30));
    }

    @Test
    void offlineThresholdByClaims() {
        assertTrue(TaxMath.offlineTaxApplies(1, 30, 5, 30));
        assertFalse(TaxMath.offlineTaxApplies(1, 29, 5, 30));
    }

    @Test
    void offlineWarningMustElapse() {
        long day = 24L * 60 * 60 * 1000;
        long warned = 1_000_000L;
        assertFalse(TaxMath.offlineTaxActive(true, warned, warned + 2 * day, 3 * day));
        assertTrue(TaxMath.offlineTaxActive(true, warned, warned + 3 * day, 3 * day));
        assertFalse(TaxMath.offlineTaxActive(true, 0, warned + 30 * day, 3 * day));
        assertFalse(TaxMath.offlineTaxActive(false, warned, warned + 30 * day, 3 * day));
    }

    @Test
    void clampRateBounds() {
        assertEquals(0.30, TaxMath.clampRate(0.45, 0.0, 0.30), 0.001);
        assertEquals(0.0, TaxMath.clampRate(-0.05, 0.0, 0.30), 0.001);
        assertEquals(0.12, TaxMath.clampRate(0.12, 0.0, 0.30), 0.001);
    }
}

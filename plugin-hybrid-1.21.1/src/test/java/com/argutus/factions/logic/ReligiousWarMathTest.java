package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ReligiousWarMathTest {

    @Test void stateFaithMatchAllows() {
        assertTrue(ReligiousWarMath.declarationGate("sun", "moon", false, "sun").allowed());
    }
    @Test void emptyCbDenies() {
        assertFalse(ReligiousWarMath.declarationGate("sun", "sun", true, "").allowed());
        assertFalse(ReligiousWarMath.declarationGate("sun", "sun", true, null).allowed());
    }
    @Test void faithlessNeverAllowed() {
        assertFalse(ReligiousWarMath.declarationGate("", "", true, "sun").allowed());
        assertFalse(ReligiousWarMath.declarationGate(null, null, false, "sun").allowed());
    }
    @Test void theocracyMajorityMatchAllows() {
        assertTrue(ReligiousWarMath.declarationGate("moon", "sun", true, "sun").allowed());
        assertTrue(ReligiousWarMath.declarationGate("", "sun", true, "sun").allowed());
    }
    @Test void nonTheocracyMajorityOnlyDenies() {
        var g = ReligiousWarMath.declarationGate("moon", "sun", false, "sun");
        assertFalse(g.allowed()); assertFalse(g.reason().isEmpty());
    }
    @Test void mismatchedFaithDenies() {
        assertFalse(ReligiousWarMath.declarationGate("moon", "moon", true, "sun").allowed());
    }
    @Test void declareCostTheocracyDiscount() {
        assertEquals(125.0, ReligiousWarMath.declareCost(250, true, 0.5));
        assertEquals(250.0, ReligiousWarMath.declareCost(250, false, 0.5));
        assertEquals(0.0, ReligiousWarMath.declareCost(-5, false, 0.5));
    }
    @Test void overwhelmingNeedsRatioAndMin() {
        assertTrue(ReligiousWarMath.overwhelming(100, 40, 2.0, 50));
        assertFalse(ReligiousWarMath.overwhelming(100, 60, 2.0, 50));
        assertFalse(ReligiousWarMath.overwhelming(40, 10, 2.0, 50));
        assertFalse(ReligiousWarMath.overwhelming(50, 50, 2.0, 50));
        assertTrue(ReligiousWarMath.overwhelming(10, 0, 2.0));
    }
    @Test void annexRules() {
        assertTrue(ReligiousWarMath.annexAllowed("TERRITORIAL", false, false));
        assertTrue(ReligiousWarMath.annexAllowed("RELIGIOUS,TERRITORIAL", false, false));
        assertFalse(ReligiousWarMath.annexAllowed("RELIGIOUS", false, false));
        assertTrue(ReligiousWarMath.annexAllowed("RELIGIOUS", true, false));
        assertTrue(ReligiousWarMath.annexAllowed("RELIGIOUS", false, true));
    }
    @Test void joinEligibility() {
        assertTrue(ReligiousWarMath.joinEligible("sun", "", "sun"));
        assertTrue(ReligiousWarMath.joinEligible("", "sun", "sun"));
        assertFalse(ReligiousWarMath.joinEligible("moon", "moon", "sun"));
        assertFalse(ReligiousWarMath.joinEligible("sun", "sun", ""));
    }
    @Test void settlementTermExclusivity() {
        assertTrue(ReligiousWarMath.canApplyTerm("", "REPARATIONS"));
        assertFalse(ReligiousWarMath.canApplyTerm("REPARATIONS", "REPARATIONS"));
        assertFalse(ReligiousWarMath.canApplyTerm("FORCED_FREEDOM", "FORCED_CONVERSION"));
        assertFalse(ReligiousWarMath.canApplyTerm("FORCED_CONVERSION", "FORCED_FREEDOM"));
        assertTrue(ReligiousWarMath.canApplyTerm("REPARATIONS", "FORCED_CONVERSION"));
    }
    @Test void winnerSideConvention() {
        assertEquals(1, ReligiousWarMath.winnerSide(10, 5));
        assertEquals(-1, ReligiousWarMath.winnerSide(5, 10));
        assertEquals(0, ReligiousWarMath.winnerSide(5, 5));
    }
    @Test void typeHelpers() {
        assertEquals("TERRITORIAL,RELIGIOUS", ReligiousWarMath.addType("TERRITORIAL", "RELIGIOUS"));
        assertTrue(ReligiousWarMath.hasType("RELIGIOUS", "religious"));
    }
}

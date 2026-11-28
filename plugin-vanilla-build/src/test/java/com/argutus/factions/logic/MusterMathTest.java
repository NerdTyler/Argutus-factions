package com.argutus.factions.logic;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class MusterMathTest {
    @Test void partyCapScalesWithRankAndEnlisted() {
        assertEquals(4, MusterMath.partyCap(10, MilitaryMath.Rank.RECRUIT, 4, 2));
        assertEquals(10, MusterMath.partyCap(10, MilitaryMath.Rank.GENERAL, 4, 2));
        assertEquals(3, MusterMath.partyCap(3, MilitaryMath.Rank.GENERAL, 4, 2));
        assertEquals(0, MusterMath.partyCap(10, null, 4, 2));
    }
    @Test void peacetimeHonorGuardCap() {
        assertTrue(MusterMath.partyLegal(2, 10, MilitaryMath.Rank.GENERAL, false, 4, 2, 2));
        assertFalse(MusterMath.partyLegal(3, 10, MilitaryMath.Rank.GENERAL, false, 4, 2, 2));
        assertTrue(MusterMath.partyLegal(9, 10, MilitaryMath.Rank.GENERAL, true, 4, 2, 2));
    }
    @Test void expectedDefendersFromRealPostings() { assertEquals(5, MusterMath.expectedDefenders(3, 2)); assertEquals(0, MusterMath.expectedDefenders(0, 0)); }
    @Test void roeTables() {
        assertEquals(0.75, MusterMath.captureShare(MusterMath.Roe.CAPTURE_PREFERRED));
        assertEquals(0.0, MusterMath.captureShare(MusterMath.Roe.WEAPONS_FREE));
        assertTrue(MusterMath.civilianHarmRisk(MusterMath.Roe.WEAPONS_FREE, 0) > MusterMath.civilianHarmRisk(MusterMath.Roe.CAPTURE_PREFERRED, 0));
        assertTrue(MusterMath.civilianHarmRisk(MusterMath.Roe.WEAPONS_FREE, 0.12) < MusterMath.civilianHarmRisk(MusterMath.Roe.WEAPONS_FREE, 0));
    }
    @Test void moraleAndReportCompleteness() {
        assertTrue(MusterMath.morale(0, 100, 0, 5, 5) > MusterMath.morale(500, 100, 10, 0, 5));
        assertEquals(0.75, MusterMath.reportCompleteness(3, 4));
        assertEquals(0.0, MusterMath.reportCompleteness(3, 0));
    }
}

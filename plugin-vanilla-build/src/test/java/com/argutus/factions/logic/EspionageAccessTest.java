package com.argutus.factions.logic;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class EspionageAccessTest {
    @Test void depthMapping() {
        assertEquals(EspionageAccess.NONE, EspionageAccess.fromDepth(0));
        assertEquals(EspionageAccess.RESIDENT, EspionageAccess.fromDepth(1));
        assertEquals(EspionageAccess.WORKER, EspionageAccess.fromDepth(2));
        assertEquals(EspionageAccess.OFFICER, EspionageAccess.fromDepth(3));
        assertEquals(EspionageAccess.OFFICER, EspionageAccess.fromDepth(99));
    }
    @Test void bestWins() { assertEquals(EspionageAccess.WORKER, EspionageAccess.best(EspionageAccess.RESIDENT, EspionageAccess.WORKER)); }
    /** Director NEVER list, by structure: MilitaryMath exposes no director promotion past Captain, and citizen auto-promotion stops at Sergeant. */
    @Test void directorLimitsAreStructural() {
        assertTrue(MilitaryMath.directorMayPromotePlayer(MilitaryMath.Rank.CAPTAIN));
        assertFalse(MilitaryMath.directorMayPromotePlayer(MilitaryMath.Rank.COMMANDER));
        assertTrue(MilitaryMath.citizenAutoPromotionAllowed(MilitaryMath.Rank.SERGEANT));
        assertFalse(MilitaryMath.citizenAutoPromotionAllowed(MilitaryMath.Rank.LIEUTENANT));
    }
}

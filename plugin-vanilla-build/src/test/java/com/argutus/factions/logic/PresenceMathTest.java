package com.argutus.factions.logic;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class PresenceMathTest {
    @Test void lockedNumbers() {
        assertEquals(0.08, PresenceMath.presenceBonus(true, 0), 0.001);
        assertEquals(0.04, PresenceMath.presenceBonus(false, 1), 0.001);
        assertEquals(0.12, PresenceMath.presenceBonus(true, 1), 0.001); // 8+4 = cap exactly
    }
    @Test void hardCapNeverExceeded() {
        assertEquals(0.12, PresenceMath.presenceBonus(true, 9), 0.001);
        assertEquals(0.12, PresenceMath.presenceBonus(true, 9, 0.08, 0.04, 0.12), 0.001);
    }
    @Test void retreatThresholdsByDoctrine() {
        assertEquals(0.15, PresenceMath.retreatThreshold("warband"), 0.001);
        assertEquals(0.30, PresenceMath.retreatThreshold("republic"), 0.001);
        assertTrue(PresenceMath.shouldRetreat(0.1, "republic", 0));
        assertFalse(PresenceMath.shouldRetreat(0.1, "warband", 0.08));
    }
    @Test void presenceImprovesRetreatQuality() {
        assertTrue(PresenceMath.stragglerCaptureShare(0.5, 0.12) < 0.5);
    }
}

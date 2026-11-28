package com.argutus.factions.logic;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class PrestigeMathTest {
    @Test void scoreComposition() {
        assertEquals(25 + 20 + 15, PrestigeMath.prestigeScore(1, 0, 2, 3, 0, 0), 0.001);
        assertTrue(PrestigeMath.prestigeScore(0, 1, 0, 0, 0, 0) < 0);
    }
    @Test void ratingsAndFeeds() {
        assertEquals("Renowned", PrestigeMath.rating(150));
        assertEquals("Humiliated", PrestigeMath.rating(-50));
        assertTrue(PrestigeMath.diplomacyWeight(500) > PrestigeMath.diplomacyWeight(0));
        assertTrue(PrestigeMath.migrationQuality(400) > 0);
        assertEquals(-30.0, PrestigeMath.humiliationPenalty(true), 0.001);
        assertEquals(0.0, PrestigeMath.humiliationPenalty(false), 0.001);
    }
    @Test void scoreClamped() { assertTrue(PrestigeMath.prestigeScore(100, 0, 100, 5, 0, 0) <= 500); }
}

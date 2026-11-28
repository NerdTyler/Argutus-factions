package com.argutus.factions.logic;

import com.argutus.factions.model.CompositionStatus;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompositionMathTest {

    @Test
    void nineOfTenOneRaceIsEthnostate() {
        CompositionMath.Result r = CompositionMath.classify(Map.of("demon", 9, "elf", 1));
        assertEquals(CompositionStatus.ETHNOSTATE, r.status());
        assertEquals("demon", r.stateRace());
        assertEquals(0.90, r.stateShare(), 0.001);
        assertEquals(2, r.distinctRaces());
        assertEquals(10, r.totalMembers());
    }

    @Test
    void eightOfTenIsDominant() {
        CompositionMath.Result r = CompositionMath.classify(Map.of("demon", 8, "elf", 2));
        assertEquals(CompositionStatus.DOMINANT, r.status());
        assertEquals(0.80, r.stateShare(), 0.001);
    }

    @Test
    void exactlySeventyFivePercentIsDominant() {
        CompositionMath.Result r = CompositionMath.classify(Map.of("human", 3, "elf", 1));
        assertEquals(CompositionStatus.DOMINANT, r.status());
        assertEquals(0.75, r.stateShare(), 0.001);
    }

    @Test
    void fourRacesNoneAboveFortyPercentIsMeltingPot() {
        // 4/3/2/1 of 10: top share 0.40, 4 distinct races
        CompositionMath.Result r = CompositionMath.classify(
                Map.of("demon", 4, "elf", 3, "orc", 2, "human", 1));
        assertEquals(CompositionStatus.MELTING_POT, r.status());
        assertEquals(0.40, r.stateShare(), 0.001);
        assertEquals(4, r.distinctRaces());
    }

    @Test
    void fourRacesWithTopAboveFortyPercentIsMixed() {
        CompositionMath.Result r = CompositionMath.classify(
                Map.of("demon", 5, "elf", 2, "orc", 2, "human", 1));
        assertEquals(CompositionStatus.MIXED, r.status());
    }

    @Test
    void threeMembersIsFounding() {
        CompositionMath.Result r = CompositionMath.classify(Map.of("demon", 3));
        assertEquals(CompositionStatus.FOUNDING, r.status());
        assertEquals(3, r.totalMembers());
    }

    @Test
    void foundingStillReportsStateRaceAndShare() {
        CompositionMath.Result r = CompositionMath.classify(Map.of("demon", 2, "elf", 1));
        assertEquals(CompositionStatus.FOUNDING, r.status());
        assertEquals("demon", r.stateRace());
        assertEquals(2.0 / 3.0, r.stateShare(), 0.001);
        assertEquals(2, r.distinctRaces());
    }

    @Test
    void emptyFactionIsFoundingWithNoStateRace() {
        CompositionMath.Result r = CompositionMath.classify(Map.of());
        assertEquals(CompositionStatus.FOUNDING, r.status());
        assertNull(r.stateRace());
        assertEquals(0.0, r.stateShare(), 0.001);
        assertEquals(0, r.totalMembers());
    }

    @Test
    void sixOfTenOneRacePlusOthersIsMixed() {
        CompositionMath.Result r = CompositionMath.classify(Map.of("demon", 6, "elf", 2, "orc", 2));
        assertEquals(CompositionStatus.MIXED, r.status());
        assertEquals(0.60, r.stateShare(), 0.001);
    }

    @Test
    void cohesionPointsByStatus() {
        assertEquals(15, CompositionMath.cohesionPoints(CompositionStatus.ETHNOSTATE));
        assertEquals(5, CompositionMath.cohesionPoints(CompositionStatus.DOMINANT));
        assertEquals(-10, CompositionMath.cohesionPoints(CompositionStatus.MELTING_POT));
        assertEquals(0, CompositionMath.cohesionPoints(CompositionStatus.MIXED));
        assertEquals(0, CompositionMath.cohesionPoints(CompositionStatus.FOUNDING));
        assertEquals(0, CompositionMath.cohesionPoints(null));
    }

    @Test
    void taxCollectionFactorMeltingPotOnly() {
        assertEquals(0.90, CompositionMath.taxCollectionFactor(CompositionStatus.MELTING_POT), 0.001);
        assertEquals(1.0, CompositionMath.taxCollectionFactor(CompositionStatus.ETHNOSTATE), 0.001);
        assertEquals(1.0, CompositionMath.taxCollectionFactor(CompositionStatus.MIXED), 0.001);
    }

    @Test
    void collectionBonusCapIsFifteenPercent() {
        assertEquals(0.15, CompositionMath.collectionBonusCap(), 0.001);
    }

    @Test
    void diversityDividendPerRaceCappedAtEightPercent() {
        assertEquals(0.03, CompositionMath.diversityDividend(3), 0.001);
        assertEquals(0.08, CompositionMath.diversityDividend(8), 0.001);
        assertEquals(0.08, CompositionMath.diversityDividend(12), 0.001);
        assertEquals(0.0, CompositionMath.diversityDividend(0), 0.001);
        assertEquals(0.0, CompositionMath.diversityDividend(-2), 0.001);
    }

    @Test
    void honoraryCitizenOnlyInEthnostate() {
        assertTrue(CompositionMath.honoraryCitizen(CompositionStatus.ETHNOSTATE, "demon", "elf"));
        assertFalse(CompositionMath.honoraryCitizen(CompositionStatus.ETHNOSTATE, "demon", "demon"));
        // unknown race is not second-class
        assertFalse(CompositionMath.honoraryCitizen(CompositionStatus.ETHNOSTATE, "demon", null));
        assertFalse(CompositionMath.honoraryCitizen(CompositionStatus.DOMINANT, "demon", "elf"));
        assertFalse(CompositionMath.honoraryCitizen(CompositionStatus.MELTING_POT, "demon", "elf"));
    }

    @Test
    void nearLineEthnostateBoundaries() {
        // Ethnostate threshold 0.90, band 0.10 -> near the line below 1.00.
        assertTrue(CompositionMath.nearLine(CompositionStatus.ETHNOSTATE, 0.90, 0.10));
        assertTrue(CompositionMath.nearLine(CompositionStatus.ETHNOSTATE, 0.95, 0.10));
        assertTrue(CompositionMath.nearLine(CompositionStatus.ETHNOSTATE, 0.999, 0.10));
        // At/above threshold + band: safe.
        assertFalse(CompositionMath.nearLine(CompositionStatus.ETHNOSTATE, 1.00, 0.10));
        // A tighter band shrinks the window: 0.95 is safe with band 0.04, near with 0.06.
        assertFalse(CompositionMath.nearLine(CompositionStatus.ETHNOSTATE, 0.95, 0.04));
        assertTrue(CompositionMath.nearLine(CompositionStatus.ETHNOSTATE, 0.95, 0.06));
        // Zero band: an ethnostate exactly at its threshold is not strictly below it.
        assertFalse(CompositionMath.nearLine(CompositionStatus.ETHNOSTATE, 0.90, 0.0));
    }

    @Test
    void nearLineDominantBoundaries() {
        // Dominant threshold 0.75, band 0.10 -> near the line below 0.85.
        assertTrue(CompositionMath.nearLine(CompositionStatus.DOMINANT, 0.75, 0.10));
        assertTrue(CompositionMath.nearLine(CompositionStatus.DOMINANT, 0.80, 0.10));
        assertTrue(CompositionMath.nearLine(CompositionStatus.DOMINANT, 0.849, 0.10));
        assertFalse(CompositionMath.nearLine(CompositionStatus.DOMINANT, 0.85, 0.10));
        assertFalse(CompositionMath.nearLine(CompositionStatus.DOMINANT, 0.90, 0.10));
        assertFalse(CompositionMath.nearLine(CompositionStatus.DOMINANT, 0.75, 0.0));
    }

    @Test
    void nearLineOtherStatusesNeverNear() {
        assertFalse(CompositionMath.nearLine(CompositionStatus.MELTING_POT, 0.40, 0.10));
        assertFalse(CompositionMath.nearLine(CompositionStatus.MIXED, 0.60, 0.10));
        assertFalse(CompositionMath.nearLine(CompositionStatus.FOUNDING, 1.00, 0.10));
        assertFalse(CompositionMath.nearLine(null, 0.95, 0.10));
        // Negative band is clamped to 0, never widens the window backwards.
        assertFalse(CompositionMath.nearLine(CompositionStatus.ETHNOSTATE, 0.90, -0.5));
    }
}

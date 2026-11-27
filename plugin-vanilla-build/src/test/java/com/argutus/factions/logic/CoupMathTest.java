package com.argutus.factions.logic;

import com.argutus.factions.model.CompositionStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoupMathTest {

    @Test
    void palaceBaseIsForty() {
        assertEquals(40, CoupMath.palacePercent(false, false, CompositionStatus.MIXED));
        assertEquals(40, CoupMath.palacePercent(false, false, CompositionStatus.FOUNDING));
        assertEquals(40, CoupMath.palacePercent(false, false, null));
    }

    @Test
    void palaceEthnostateRaisesToFiftyFive() {
        // 40 + 15 cohesion
        assertEquals(55, CoupMath.palacePercent(false, false, CompositionStatus.ETHNOSTATE));
    }

    @Test
    void palaceInciteDropsToTwentyFive() {
        // 40 - 15 incite
        assertEquals(25, CoupMath.palacePercent(true, false, CompositionStatus.MIXED));
    }

    @Test
    void palaceFascistHighTaxDropsTen() {
        assertEquals(30, CoupMath.palacePercent(false, true, CompositionStatus.MIXED));
    }

    @Test
    void palaceCompositionModifiers() {
        assertEquals(45, CoupMath.palacePercent(false, false, CompositionStatus.DOMINANT)); // 40 + 5
        assertEquals(30, CoupMath.palacePercent(false, false, CompositionStatus.MELTING_POT)); // 40 - 10
    }

    @Test
    void palaceStackedPenaltiesHitFloorOfFive() {
        // 40 - 15 incite - 10 fascist high tax - 10 melting pot = 5, the floor
        assertEquals(5, CoupMath.palacePercent(true, true, CompositionStatus.MELTING_POT));
    }

    @Test
    void popularBaseIsSixtyWithSameModifiers() {
        assertEquals(60, CoupMath.popularPercent(false, false, CompositionStatus.MIXED));
        assertEquals(75, CoupMath.popularPercent(false, false, CompositionStatus.ETHNOSTATE));
        assertEquals(45, CoupMath.popularPercent(true, false, CompositionStatus.MIXED));
        assertEquals(50, CoupMath.popularPercent(false, true, CompositionStatus.MIXED));
        assertEquals(50, CoupMath.popularPercent(false, false, CompositionStatus.MELTING_POT));
    }

    @Test
    void juntaOfficerPercentIsThirty() {
        assertEquals(30, CoupMath.juntaOfficerPercent());
    }

    @Test
    void supportersFloorOfTwoForSmallFaction() {
        // 4 members at 40%: ceil(1.6) = 2, which is also the hard floor
        assertEquals(2, CoupMath.supportersNeeded(4, 40));
        // even a tiny percent still needs 2 besides the plotter
        assertEquals(2, CoupMath.supportersNeeded(4, 10));
        assertEquals(2, CoupMath.supportersNeeded(3, 40));
    }

    @Test
    void supportersTenMembersPalaceNeedsFour() {
        assertEquals(4, CoupMath.supportersNeeded(10, 40));
    }

    @Test
    void supportersCeilRoundsUp() {
        assertEquals(4, CoupMath.supportersNeeded(9, 40)); // ceil(3.6)
        assertEquals(5, CoupMath.supportersNeeded(7, 60)); // ceil(4.2)
        assertEquals(6, CoupMath.supportersNeeded(10, 60));
    }

    @Test
    void officerSupportersCeilWithFloorOfOne() {
        assertEquals(3, CoupMath.officerSupportersNeeded(10, 30));
        assertEquals(1, CoupMath.officerSupportersNeeded(2, 30)); // ceil(0.6) = 1
        assertEquals(1, CoupMath.officerSupportersNeeded(0, 30)); // floor of 1
        assertEquals(2, CoupMath.officerSupportersNeeded(5, 30)); // ceil(1.5)
    }

    @Test
    void civilWarAtThirtyPercentSupport() {
        assertTrue(CoupMath.civilWarOnFailedCoup(30, CompositionStatus.MIXED));
        assertTrue(CoupMath.civilWarOnFailedCoup(50, CompositionStatus.DOMINANT));
        assertFalse(CoupMath.civilWarOnFailedCoup(29, CompositionStatus.MIXED));
    }

    @Test
    void civilWarEthnostateNeedsFortyPercent() {
        assertFalse(CoupMath.civilWarOnFailedCoup(35, CompositionStatus.ETHNOSTATE));
        assertFalse(CoupMath.civilWarOnFailedCoup(39, CompositionStatus.ETHNOSTATE));
        assertTrue(CoupMath.civilWarOnFailedCoup(40, CompositionStatus.ETHNOSTATE));
    }
}

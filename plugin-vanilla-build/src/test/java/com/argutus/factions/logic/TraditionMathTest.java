package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TraditionMathTest {
    private static TraditionMath.GateContext ctx(String gov, double treantBase, double vampEff, boolean undeath, boolean smithing) {
        return new TraditionMath.GateContext(gov, treantBase, vampEff, undeath, smithing);
    }

    @Test void sixteenTraditionsExist() {
        assertEquals(16, TraditionMath.Trad.values().length);
    }

    @Test void r35CombinedPopulationNotMaxOfEither() {
        // R35 AS SUPERSEDED: players + citizens TOGETHER against the 5/10/20 ladder.
        assertEquals(12, TraditionMath.combinedPopulation(12, 0));
        assertEquals(10, TraditionMath.combinedPopulation(4, 6));
        // max-of-either would read tier(6)=1 slot and tier(4)=1 slot; combined reads Town.
        assertEquals(2, TraditionMath.tierSlots(TraditionMath.combinedPopulation(4, 6)));
        assertEquals(2, TraditionMath.tierSlots(TraditionMath.combinedPopulation(12, 0)));
        assertEquals(1, TraditionMath.tierSlots(9));
        assertEquals(3, TraditionMath.tierSlots(20));
        assertEquals("Town", TraditionMath.tierName(10));
        assertEquals("City", TraditionMath.tierName(20));
    }

    @Test void r34LegacySlotShipsEnabledAndFeatEarnedOnly() {
        assertEquals(3, TraditionMath.slotCount(20, true, false));  // enabled but not earned
        assertEquals(4, TraditionMath.slotCount(20, true, true));   // earned -> 4th slot
        assertEquals(3, TraditionMath.slotCount(20, false, true));  // disabled config -> no slot
        assertTrue(TraditionMath.legacyFeatEarned(true, false, false));
        assertTrue(TraditionMath.legacyFeatEarned(false, true, false));
        assertTrue(TraditionMath.legacyFeatEarned(false, false, true));
        assertFalse(TraditionMath.legacyFeatEarned(false, false, false));
    }

    @Test void r36NoAgeFloorAndDeedsNeverFounding() {
        var junta = ctx("junta", 0, 0, false, false);
        assertTrue(TraditionMath.foundingEligible(TraditionMath.Trad.IRON_DISCIPLINE, junta));
        // A deed-locked tradition is never a founding pick, whatever is clicked.
        assertFalse(TraditionMath.foundingEligible(TraditionMath.Trad.SEAFARING, junta));
        assertFalse(TraditionMath.gateMet(TraditionMath.Trad.SEAFARING, junta));
        assertTrue(TraditionMath.deedComplete(TraditionMath.Trad.SEAFARING, 30));
        assertFalse(TraditionMath.deedComplete(TraditionMath.Trad.SEAFARING, 29));
    }

    @Test void r38AsymmetryKept() {
        // A Cursed Treant: base treant, effective vampire. Night Worship reads EFFECTIVE (counts),
        // Rooted Groves reads BASE (this player is base-treant so he counts there too) - the
        // asymmetry is about WHICH field each gate reads:
        var cursedTreant = ctx("monarchy", 0.30, 0.30, false, false);
        assertTrue(TraditionMath.gateMet(TraditionMath.Trad.NIGHT_WORSHIP, cursedTreant)); // via effective vampire share
        assertTrue(TraditionMath.gateMet(TraditionMath.Trad.ROOTED_GROVES, cursedTreant)); // via base treant share
        // A vampire of another base race: effective counts for Night Worship, base treant does NOT move.
        var vampireElf = ctx("monarchy", 0.0, 0.30, false, false);
        assertTrue(TraditionMath.gateMet(TraditionMath.Trad.NIGHT_WORSHIP, vampireElf));
        assertFalse(TraditionMath.gateMet(TraditionMath.Trad.ROOTED_GROVES, vampireElf));
        // Undeath state faith alone opens Night Worship.
        assertTrue(TraditionMath.gateMet(TraditionMath.Trad.NIGHT_WORSHIP, ctx("theocracy", 0, 0, true, false)));
        assertFalse(TraditionMath.gateMet(TraditionMath.Trad.NIGHT_WORSHIP, ctx("theocracy", 0, 0.24, false, false)));
    }

    @Test void governmentGates() {
        assertTrue(TraditionMath.gateMet(TraditionMath.Trad.OATHBOUND, ctx("feudal", 0, 0, false, false)));
        assertFalse(TraditionMath.gateMet(TraditionMath.Trad.OATHBOUND, ctx("republic", 0, 0, false, false)));
        assertTrue(TraditionMath.gateMet(TraditionMath.Trad.COUNTING_HOUSES, ctx("oligarchy", 0, 0, false, false)));
        assertTrue(TraditionMath.takeable(TraditionMath.Trad.COUNTING_HOUSES, ctx("republic", 0, 0, false, false), 30)); // via deed
        assertFalse(TraditionMath.governmentAllowed(TraditionMath.Trad.STEPPE_RIDERS, "republic"));
        assertTrue(TraditionMath.takeable(TraditionMath.Trad.STEPPE_RIDERS, ctx("warband", 0, 0, false, false), 5));
        assertFalse(TraditionMath.takeable(TraditionMath.Trad.STEPPE_RIDERS, ctx("republic", 0, 0, false, false), 5));
    }

    @Test void r40Consensus() {
        assertEquals(TraditionMath.DecisionRule.CONSENSUS, TraditionMath.decisionRule("anarchist"));
        assertTrue(TraditionMath.consensusReached(5, 0, 10));   // half participate, zero objections
        assertFalse(TraditionMath.consensusReached(5, 1, 10));  // one objection kills consensus
        assertFalse(TraditionMath.consensusReached(2, 0, 10));  // too few participating
        assertFalse(TraditionMath.consensusReached(0, 0, 10));
        assertEquals(TraditionMath.DecisionRule.CROWN_DECREE, TraditionMath.decisionRule("monarchy"));
        assertEquals(TraditionMath.DecisionRule.SUPERMAJORITY, TraditionMath.decisionRule("republic"));
        assertEquals(TraditionMath.DecisionRule.TENET_BOUND, TraditionMath.decisionRule("theocracy"));
        assertEquals(TraditionMath.DecisionRule.OATH_RENEGOTIATION, TraditionMath.decisionRule("feudal"));
        assertEquals(TraditionMath.DecisionRule.CUSTOM, TraditionMath.decisionRule("warband"));
    }

    @Test void r37Repudiation() {
        assertTrue(TraditionMath.isRepudiation(true, 1, 90));     // founding, any age
        assertTrue(TraditionMath.isRepudiation(false, 90, 90));   // long-held
        assertFalse(TraditionMath.isRepudiation(false, 89, 90));  // young swap stays internal
    }

    @Test void r41NpcPace() {
        assertEquals(7.0, TraditionMath.deedProgressDelta(10, true, 0.7), 1e-9);
        assertEquals(10.0, TraditionMath.deedProgressDelta(10, false, 0.7), 1e-9);
        assertEquals(0.0, TraditionMath.deedProgressDelta(-5, true, 0.7), 1e-9);
    }

    @Test void stackingSubCapAndRadiusOrder() {
        assertEquals(10.0, TraditionMath.clampPoolContribution(25, 10), 1e-9); // sub-cap closes
        assertEquals(4.0, TraditionMath.clampPoolContribution(4, 10), 1e-9);
        // Spec worked case: base 10, Holy Homeland x2 synergy, Sacred Architecture +25% of base -> 22.5, under x3 cap.
        assertEquals(22.5, TraditionMath.stackedRadius(10, 2.0, 0.25, 3.0), 1e-9);
        assertEquals(30.0, TraditionMath.stackedRadius(10, 2.9, 0.9, 3.0), 1e-9); // cap closes at x3
    }
}

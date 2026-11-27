package com.argutus.factions.logic;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
import com.argutus.factions.logic.MilitaryMath.Rank;
/** Military system math (SPEC addendum 2026-11-27). Runtime is Phase 9. */
class MilitaryMathTest {
    @Test void ladderOrderAndOfficerLine() {
        assertEquals(8, Rank.values().length);
        assertFalse(MilitaryMath.isOfficer(Rank.SERGEANT));
        assertTrue(MilitaryMath.isOfficer(Rank.CAPTAIN));
        assertTrue(MilitaryMath.isOfficer(Rank.GENERAL));
        assertTrue(MilitaryMath.isCouncilRank(Rank.LIEUTENANT));
        assertFalse(MilitaryMath.isCouncilRank(Rank.SERGEANT));
    }
    @Test void flavorNames() {
        assertEquals("Grand Templar", MilitaryMath.rankName("theocracy", Rank.GENERAL));
        assertEquals("Knight Banneret", MilitaryMath.rankName("feudal", Rank.GENERAL));
        assertEquals("Warlord's Hand", MilitaryMath.rankName("warband", Rank.GENERAL));
        assertEquals("Marshal", MilitaryMath.rankName("monarchy", Rank.GENERAL));
        assertEquals("General", MilitaryMath.rankName("republic", Rank.GENERAL));
        assertEquals("Legend", MilitaryMath.rankName("anarchist", Rank.GENERAL));
    }
    @Test void promotionScoreComposition() {
        // 10 days + 2 musters + 1 battle + 1 defense + 3 training + 1 commendation = 10+10+8+4+6+15
        assertEquals(53.0, MilitaryMath.promotionScore(10, 2, 1, 1, 3, 1, 0, "republic"), 0.001);
        // Technocracy counts skills: +500 skill * 0.1 = +50
        assertEquals(103.0, MilitaryMath.promotionScore(10, 2, 1, 1, 3, 1, 500, "technocracy"), 0.001);
        // Other governments ignore skill totals
        assertEquals(53.0, MilitaryMath.promotionScore(10, 2, 1, 1, 3, 1, 500, "junta"), 0.001);
    }
    @Test void militaryGovernmentsPromoteFaster() {
        assertEquals(8.0, MilitaryMath.promotionThreshold(Rank.RECRUIT, "junta"), 0.001);
        assertEquals(10.0, MilitaryMath.promotionThreshold(Rank.RECRUIT, "republic"), 0.001);
        assertTrue(MilitaryMath.eligibleForPromotion(Rank.RECRUIT, 8.0, "fascist"));
        assertFalse(MilitaryMath.eligibleForPromotion(Rank.RECRUIT, 8.0, "republic"));
        assertFalse(MilitaryMath.eligibleForPromotion(Rank.GENERAL, 1e9, "junta")); // top of ladder
    }
    @Test void citizenAndDirectorPromotionCaps() {
        assertTrue(MilitaryMath.citizenAutoPromotionAllowed(Rank.SERGEANT));
        assertFalse(MilitaryMath.citizenAutoPromotionAllowed(Rank.LIEUTENANT));
        assertTrue(MilitaryMath.directorMayPromotePlayer(Rank.CAPTAIN));
        assertFalse(MilitaryMath.directorMayPromotePlayer(Rank.COMMANDER));
    }
    @Test void payTable() {
        // base 20, Private (ordinal 1): 24 * gov mult
        assertEquals(24.0, MilitaryMath.dailyPay(Rank.PRIVATE, "republic", 20, false), 0.001);
        assertEquals(31.2, MilitaryMath.dailyPay(Rank.PRIVATE, "junta", 20, false), 0.001); // premium 1.3
        assertEquals(0.0, MilitaryMath.dailyPay(Rank.PRIVATE, "anarchist", 20, false), 0.001); // militia: no standing pay
        // Collective compression: General bonus 28 -> 7; pay 27 vs republic 48
        assertEquals(27.0, MilitaryMath.dailyPay(Rank.GENERAL, "collective", 20, false), 0.001);
        assertEquals(48.0, MilitaryMath.dailyPay(Rank.GENERAL, "republic", 20, false), 0.001);
        // Royal Guard elite premium (Monarchy only)
        assertEquals(60.0, MilitaryMath.dailyPay(Rank.GENERAL, "monarchy", 20, true), 0.001);
        assertEquals(48.0, MilitaryMath.dailyPay(Rank.GENERAL, "republic", 20, true), 0.001);
    }
    @Test void arrearsAccumulateAndClear() {
        assertEquals(50.0, MilitaryMath.arrearsAfter(26, 24, false), 0.001);
        assertEquals(2.0, MilitaryMath.arrearsAfter(26, 24, true), 0.001);
        assertEquals(0.0, MilitaryMath.arrearsAfter(10, 24, true), 0.001);
    }
    @Test void standingCaps() {
        assertEquals(50, MilitaryMath.standingCap(100, "warband"));
        assertEquals(20, MilitaryMath.standingCap(100, "republic"));
        assertEquals(0, MilitaryMath.standingCap(100, "anarchist"));
        assertEquals(30, MilitaryMath.standingCap(100, "theocracy"));
        assertEquals(2, MilitaryMath.standingCap(10, "republic"));
    }
    @Test void coupWeightDominanceAndRegimeEdge() {
        // Full officer corps + posts + ranks + capital + treasury: 0.9+0.3+0.25+0.1+0.05
        assertEquals(1.6, MilitaryMath.coupWeight(4, 4, 3, 3, true, 1.0, true), 0.001);
        // No officers aligned: sentiment alone cannot carry a plot
        double weak = MilitaryMath.coupWeight(0, 4, 0, 3, false, 1.0, false);
        assertEquals(0.25, weak, 0.001);
        double regime = MilitaryMath.regimeWeight(4, 4, 1.0, 1.0, 0);
        assertEquals(1.45, regime, 0.001);
        assertFalse(MilitaryMath.coupSucceeds(weak, regime));
        assertTrue(MilitaryMath.coupSucceeds(1.6, regime));
        assertFalse(MilitaryMath.coupSucceeds(1.0, 1.0)); // tie holds the regime
        // Dread drags the regime down
        assertTrue(MilitaryMath.regimeWeight(4, 4, 1.0, 1.0, 6) < regime);
    }
    @Test void officerExecutionIsWorse() {
        assertEquals(1.5, MilitaryMath.officerExecutionInfamyMultiplier(Rank.CAPTAIN), 0.001);
        assertEquals(1.0, MilitaryMath.officerExecutionInfamyMultiplier(Rank.PRIVATE), 0.001);
    }
}

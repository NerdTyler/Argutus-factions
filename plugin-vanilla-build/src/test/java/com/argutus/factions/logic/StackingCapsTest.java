package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StackingCapsTest {

    @Test
    void capConstants() {
        assertEquals(0.50, StackingCaps.XP_BONUS_CAP, 0.001);
        assertEquals(0.15, StackingCaps.PVP_DAMAGE_CAP, 0.001);
        assertEquals(0.25, StackingCaps.DAMAGE_REDUCTION_CAP, 0.001);
    }

    @Test
    void xpBonusCapsAtFiftyPercent() {
        assertEquals(0.50, StackingCaps.capXpBonus(0.80), 0.001);
        assertEquals(0.50, StackingCaps.capXpBonus(0.50), 0.001);
    }

    @Test
    void xpBonusFloorsAtMinusFiftyPercent() {
        assertEquals(-0.50, StackingCaps.capXpBonus(-0.90), 0.001);
        assertEquals(-0.50, StackingCaps.capXpBonus(-0.50), 0.001);
    }

    @Test
    void xpBonusWithinRangePassesThrough() {
        assertEquals(0.10, StackingCaps.capXpBonus(0.10), 0.001);
        assertEquals(-0.05, StackingCaps.capXpBonus(-0.05), 0.001);
        assertEquals(0.0, StackingCaps.capXpBonus(0.0), 0.001);
    }

    @Test
    void pvpDamageBonusClampsToMinusTwentyFiveToPlusFifteen() {
        assertEquals(0.15, StackingCaps.capPvpDamageBonus(0.30), 0.001);
        assertEquals(-0.25, StackingCaps.capPvpDamageBonus(-0.40), 0.001);
        assertEquals(0.05, StackingCaps.capPvpDamageBonus(0.05), 0.001);
        assertEquals(-0.05, StackingCaps.capPvpDamageBonus(-0.05), 0.001);
    }

    @Test
    void damageReductionClampsToZeroToTwentyFive() {
        assertEquals(0.25, StackingCaps.capDamageReduction(0.60), 0.001);
        assertEquals(0.0, StackingCaps.capDamageReduction(-0.10), 0.001);
        assertEquals(0.10, StackingCaps.capDamageReduction(0.10), 0.001);
    }
}

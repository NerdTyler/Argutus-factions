package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SpyMathTest {

    @Test
    void defenceCapIsFortyPoints() {
        assertEquals(40, SpyMath.DEFENCE_CAP);
    }

    @Test
    void defenceBeyondCapCountsAsCap() {
        // 60 defence points count as 40: 0.85 - 0.40 = 0.45
        assertEquals(0.45, SpyMath.successChance(0.85, 0, 60), 0.001);
        assertEquals(SpyMath.successChance(0.85, 0, 40), SpyMath.successChance(0.85, 0, 60), 0.001);
    }

    @Test
    void minimumFivePercentChance() {
        // Decapitate base 0.35 vs 40 defence, no attack bonus: 0.35 - 0.40 -> clamped to 0.05
        assertEquals(0.05, SpyMath.successChance(0.35, 0, 40), 0.001);
    }

    @Test
    void maximumNinetyFivePercentChance() {
        assertEquals(0.95, SpyMath.successChance(0.85, 20, 0), 0.001);
    }

    @Test
    void attackBonusOffsetsDefence() {
        assertEquals(0.50, SpyMath.successChance(0.50, 10, 10), 0.001);
        assertEquals(0.60, SpyMath.successChance(0.50, 20, 10), 0.001);
        assertEquals(0.65, SpyMath.successChance(0.75, 0, 10), 0.001);
    }

    @Test
    void stealIsTenPercentOfTreasury() {
        assertEquals(300.0, SpyMath.stealAmount(3000, 100_000, false), 0.001);
    }

    @Test
    void stealCapsAtCap() {
        // 10% of 50,000 = 5,000, capped at 1,000
        assertEquals(1000.0, SpyMath.stealAmount(50_000, 1000, false), 0.001);
    }

    @Test
    void stealFromAnarchistYieldsHalf() {
        assertEquals(150.0, SpyMath.stealAmount(3000, 100_000, true), 0.001);
    }

    @Test
    void stealNeverNegative() {
        assertEquals(0.0, SpyMath.stealAmount(-1000, 1000, false), 0.001);
        assertEquals(0.0, SpyMath.stealAmount(0, 1000, false), 0.001);
    }

    @Test
    void decapitateCostIsBasePlusTreasuryPercent() {
        // 500 + 5% of 10,000 = 1,000
        assertEquals(1000.0, SpyMath.decapitateCost(500, 0.05, 10_000), 0.001);
        assertEquals(500.0, SpyMath.decapitateCost(500, 0.05, 0), 0.001);
    }

    @Test
    void sabotageDoublesUpkeep() {
        assertEquals(2.0, SpyMath.sabotageUpkeepMultiplier(), 0.001);
    }

    @Test
    void watchIdentifyChance() {
        assertEquals(0.5, SpyMath.watchIdentifyChance(true), 0.001);
        assertEquals(0.0, SpyMath.watchIdentifyChance(false), 0.001);
    }
}

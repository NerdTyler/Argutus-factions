package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BountyMathTest {

    @Test
    void fivePercentOfBalance() {
        assertEquals(100.0, BountyMath.bounty(2000, 250, 0.05), 0.001);
    }

    @Test
    void floorProtectionCapsBounty() {
        // 5% of 260 = 13, but the victim may not drop below the 250 floor -> only 10
        assertEquals(10.0, BountyMath.bounty(260, 250, 0.05), 0.001);
    }

    @Test
    void atOrBelowFloorPaysNothing() {
        assertEquals(0.0, BountyMath.bounty(250, 250, 0.05), 0.001);
        assertEquals(0.0, BountyMath.bounty(100, 250, 0.05), 0.001);
    }

    @Test
    void tributeOnlyOnPositiveDelta() {
        assertEquals(15.0, BountyMath.tribute(100, 0.15), 0.001);
        assertEquals(0.0, BountyMath.tribute(0, 0.15), 0.001);
        assertEquals(0.0, BountyMath.tribute(-50, 0.15), 0.001);
    }
}

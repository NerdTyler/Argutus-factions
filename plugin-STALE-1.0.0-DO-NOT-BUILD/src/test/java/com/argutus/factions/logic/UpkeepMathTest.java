package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UpkeepMathTest {

    private double upkeep(int chunks, int free) {
        return UpkeepMath.dailyUpkeep(chunks, free, 20, 2, 40, 5, 10);
    }

    @Test
    void tierOneOnly() {
        assertEquals(40.0, upkeep(20, 0), 0.001);
        assertEquals(10.0, upkeep(5, 0), 0.001);
    }

    @Test
    void specExampleThirtyFiveChunks() {
        // SPEC: a 35-chunk faction pays 115/day (20*2 + 15*5)
        assertEquals(115.0, upkeep(35, 0), 0.001);
    }

    @Test
    void tierThree() {
        // 20*2 + 20*5 + 10*10 = 240
        assertEquals(240.0, upkeep(50, 0), 0.001);
    }

    @Test
    void warbandFreeChunks() {
        assertEquals(0.0, upkeep(15, 15), 0.001);
        // 20 chunks, first 15 free -> 5 billable in tier 1
        assertEquals(10.0, upkeep(20, 15), 0.001);
    }

    @Test
    void zeroChunks() {
        assertEquals(0.0, upkeep(0, 0), 0.001);
    }

    @Test
    void multiplierApplies() {
        assertEquals(86.25, UpkeepMath.applyMultiplier(115.0, 0.75), 0.001); // Monarchy
        assertEquals(143.75, UpkeepMath.applyMultiplier(115.0, 1.25), 0.001); // Regency
    }
}

package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WarLapseMathTest {
    private static final long NOW = 1_700_000_000_000L;

    @Test void r67DefaultNoneNeverLapses() {
        // Shipped default (war.lapse-days: 0): even a year of silence ends nothing.
        assertFalse(WarLapseMath.shouldLapse(0, NOW - 365L * 86_400_000L, NOW));
        assertFalse(WarLapseMath.shouldLapse(-1, NOW - 365L * 86_400_000L, NOW));
    }

    @Test void configKnobMayReintroduceALapse() {
        assertTrue(WarLapseMath.shouldLapse(7, NOW - 7L * 86_400_000L, NOW));
        assertFalse(WarLapseMath.shouldLapse(7, NOW - 6L * 86_400_000L, NOW));
        assertFalse(WarLapseMath.shouldLapse(7, 0, NOW));
    }
}

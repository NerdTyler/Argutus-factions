package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DoctrineEffectsTest {

    @Test
    void xpBonusScholarlyOnly() {
        assertEquals(0.10, DoctrineEffects.xpBonus("scholarly"), 0.001);
        assertEquals(0.10, DoctrineEffects.xpBonus("Scholarly"), 0.001);
        assertEquals(0.0, DoctrineEffects.xpBonus("militarist"), 0.001);
        assertEquals(0.0, DoctrineEffects.xpBonus("none"), 0.001);
        assertEquals(0.0, DoctrineEffects.xpBonus("bogus"), 0.001);
        assertEquals(0.0, DoctrineEffects.xpBonus(null), 0.001);
    }

    @Test
    void pvpDamageBonusByDoctrine() {
        assertEquals(0.05, DoctrineEffects.pvpDamageBonus("militarist"), 0.001);
        assertEquals(-0.05, DoctrineEffects.pvpDamageBonus("scholarly"), 0.001);
        assertEquals(0.0, DoctrineEffects.pvpDamageBonus("mercantile"), 0.001);
        assertEquals(0.0, DoctrineEffects.pvpDamageBonus(null), 0.001);
    }

    @Test
    void upkeepMultiplierByDoctrine() {
        assertEquals(1.10, DoctrineEffects.upkeepMultiplier("mercantile"), 0.001);
        assertEquals(0.80, DoctrineEffects.upkeepMultiplier("ascetic"), 0.001);
        assertEquals(1.0, DoctrineEffects.upkeepMultiplier("agrarian"), 0.001);
        assertEquals(1.0, DoctrineEffects.upkeepMultiplier("bogus"), 0.001);
    }

    @Test
    void taxCapAsceticOnly() {
        assertEquals(0.12, DoctrineEffects.taxCap("ascetic"), 0.001);
        assertEquals(Double.MAX_VALUE, DoctrineEffects.taxCap("militarist"), 0.001);
        assertEquals(Double.MAX_VALUE, DoctrineEffects.taxCap(null), 0.001);
    }

    @Test
    void asceticAllowedForFascistFlooredAtTenPercent() {
        // Fascist floor 0.10 is at/below the 0.12 cap: allowed, pinned 10-12%
        assertTrue(DoctrineEffects.asceticAllowed("fascist", 0.10, 0.10));
    }

    @Test
    void asceticDeniedForGovernmentsFixedAboveCap() {
        assertFalse(DoctrineEffects.asceticAllowed("junta", 0.15, 0.15));
        assertFalse(DoctrineEffects.asceticAllowed("collective", 0.40, 0.40));
    }

    @Test
    void asceticAllowedAtExactlyTheCap() {
        assertTrue(DoctrineEffects.asceticAllowed("republic", 0.12, 0.12));
        assertTrue(DoctrineEffects.asceticAllowed("monarchy", 0.0, 0.15));
    }
}

package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SettlementMathTest {
    @Test void liftBlockadeIndemnityResolution() {
        assertEquals(250.0, SettlementMath.resolveIndemnity(250.0, 0), 1e-9);  // named amount wins
        assertEquals(0.0, SettlementMath.resolveIndemnity(null, 0), 1e-9);      // default: no indemnity
        assertEquals(100.0, SettlementMath.resolveIndemnity(null, 100), 1e-9);  // config default applies
        assertEquals(0.0, SettlementMath.resolveIndemnity(-50.0, 0), 1e-9);     // never negative
        assertEquals(0.0, SettlementMath.resolveIndemnity(Double.NaN, 0), 1e-9);
    }

    @Test void warIdIsTheFactionsPairKey() {
        // Blockades keys its records by the warId its FactionsHook derives:
        // the Factions pair key, verbatim.
        assertEquals("a|b", SettlementMath.warId("a|b"));
        assertEquals("", SettlementMath.warId(null));
    }

    @Test void liftBlockadeAppliesOncePerWar() {
        assertTrue(ReligiousWarMath.canApplyTerm("", "LIFT_BLOCKADE"));
        assertFalse(ReligiousWarMath.canApplyTerm("LIFT_BLOCKADE", "LIFT_BLOCKADE"));
        assertTrue(ReligiousWarMath.canApplyTerm("REPARATIONS", "LIFT_BLOCKADE"));
    }
}

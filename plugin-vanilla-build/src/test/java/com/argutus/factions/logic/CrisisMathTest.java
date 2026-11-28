package com.argutus.factions.logic;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class CrisisMathTest {
    @Test void successionDisputeWins() {
        var c = CrisisMath.evaluate("republic", true, true, 0, 0, false);
        assertEquals(CrisisMath.CrisisKind.SUCCESSION_DISPUTE, c.kind());
        assertTrue(c.resolutionPath().contains("succession"));
    }
    @Test void arrearsRipenCoup() {
        assertEquals(CrisisMath.CrisisKind.COUP_RIPENING, CrisisMath.evaluate("junta", false, false, 0.9, 0, false).kind());
    }
    @Test void constitutionalViolationClassified() {
        var c = CrisisMath.evaluate("republic", false, false, 0, 0, true);
        assertEquals(CrisisMath.CrisisKind.CONSTITUTIONAL, c.kind());
        assertEquals(ConstitutionMath.CoupClass.RESTORATION, c.coupClass());
        assertEquals(ConstitutionMath.CoupClass.CUSTOM, CrisisMath.evaluate("warband", false, false, 0, 0, true).coupClass());
    }
    @Test void calmIsNone() { assertEquals(CrisisMath.CrisisKind.NONE, CrisisMath.evaluate("monarchy", false, false, 0, 0, false).kind()); }
    @Test void legitimacyPressureScales() {
        assertTrue(CrisisMath.legitimacyPressure("republic", 5) >= CrisisMath.legitimacyPressure("junta", 5));
        assertEquals(0.0, CrisisMath.legitimacyPressure("republic", 0), 0.001);
    }
}

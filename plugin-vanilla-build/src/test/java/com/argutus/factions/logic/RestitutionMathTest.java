package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RestitutionMathTest {

    private static final UUID FACTION = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID PLAYER = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Test
    void parsesFactionAndPlayerLines() {
        var f = RestitutionMath.parseLine("unburn-20261211|FACTION|" + FACTION + "|Argutus|1250.50|upkeep sink audit");
        assertEquals("unburn-20261211", f.manifestId());
        assertEquals(RestitutionMath.Kind.FACTION, f.kind());
        assertEquals(FACTION, f.recipientId());
        assertEquals("Argutus", f.recipientName());
        assertEquals(1250.50, f.amount(), 0.0001);
        assertEquals(125050, f.amountCents());
        assertEquals("upkeep sink audit", f.evidence());

        var p = RestitutionMath.parseLine("unburn-20261211|player|" + PLAYER + "|nerdtyler|50|respawn fee | burned");
        assertEquals(RestitutionMath.Kind.PLAYER, p.kind());
        assertEquals("respawn fee | burned", p.evidence()); // evidence may contain pipes
    }

    @Test
    void lineRoundTrips() {
        var e = new RestitutionMath.Entry("m-1", RestitutionMath.Kind.PLAYER, PLAYER, "nerdtyler", 0.10, "ev | idence");
        assertEquals(e, RestitutionMath.parseLine(e.toLine()));
    }

    @Test
    void parseLinesSkipsCommentsAndBlanks() {
        var entries = RestitutionMath.parseLines(List.of(
                "# unburn manifest", "", "  ",
                "m-1|FACTION|" + FACTION + "|Argutus|10|a",
                "m-1|PLAYER|" + PLAYER + "|nerdtyler|2.25|b"));
        assertEquals(2, entries.size());
        assertEquals(12.25, RestitutionMath.total(entries), 0.0001);
    }

    @Test
    void badLineAbortsWholeManifestWithLineNumber() {
        var ex = assertThrows(IllegalArgumentException.class, () -> RestitutionMath.parseLines(List.of(
                "m-1|FACTION|" + FACTION + "|Argutus|10|a",
                "m-1|COMPANY|" + PLAYER + "|Acme|5|b")));
        assertTrue(ex.getMessage().contains("line 2"), ex.getMessage());
    }

    @Test
    void validationRejectsBadAmounts() {
        for (String amount : List.of("0", "-5", "10.001", "NaN", "Infinity", "abc", "")) {
            assertThrows(IllegalArgumentException.class,
                    () -> RestitutionMath.parseLine("m-1|PLAYER|" + PLAYER + "|x|" + amount + "|e"),
                    "amount " + amount);
        }
        assertFalse(RestitutionMath.isValidAmount(0));
        assertFalse(RestitutionMath.isValidAmount(-1));
        assertFalse(RestitutionMath.isValidAmount(Double.NaN));
        assertFalse(RestitutionMath.isValidAmount(Double.POSITIVE_INFINITY));
        assertFalse(RestitutionMath.isValidAmount(1.005));
        assertTrue(RestitutionMath.isValidAmount(0.01));
        assertTrue(RestitutionMath.isValidAmount(100));
    }

    @Test
    void validationRejectsBadIdsKindsAndNames() {
        assertThrows(IllegalArgumentException.class,
                () -> RestitutionMath.parseLine("bad id!|PLAYER|" + PLAYER + "|x|5|e"));
        assertThrows(IllegalArgumentException.class,
                () -> RestitutionMath.parseLine("m-1|PLAYER|not-a-uuid|x|5|e"));
        assertThrows(IllegalArgumentException.class,
                () -> RestitutionMath.parseLine("m-1|PLAYER|" + PLAYER + "||5|e"));
        assertThrows(IllegalArgumentException.class,
                () -> new RestitutionMath.Entry("m-1", RestitutionMath.Kind.PLAYER, PLAYER, "x", -5, "e"));
    }

    @Test
    void idempotencySkipsAppliedManifestWhole() {
        var entries = RestitutionMath.parseLines(List.of(
                "m-old|FACTION|" + FACTION + "|Argutus|10|a",
                "m-old|PLAYER|" + PLAYER + "|nerdtyler|5|b",
                "m-new|PLAYER|" + PLAYER + "|nerdtyler|7|c"));
        assertEquals(Set.of("m-old", "m-new"), RestitutionMath.manifestIds(entries));
        assertFalse(RestitutionMath.shouldApply("m-old", Set.of("m-old")));
        assertTrue(RestitutionMath.shouldApply("m-new", Set.of("m-old")));
        var planned = RestitutionMath.planApply(entries, Set.of("m-old"));
        assertEquals(1, planned.size());
        assertEquals("m-new", planned.get(0).manifestId());
        // Re-applying after both land plans nothing: never double-pay.
        assertTrue(RestitutionMath.planApply(entries, Set.of("m-old", "m-new")).isEmpty());
        assertEquals(2, RestitutionMath.byManifest(entries).get("m-old").size());
    }

    @Test
    void conservationAssert() {
        RestitutionMath.assertConserved(100.0, 100.0);
        RestitutionMath.assertConserved(0.10 + 0.20, 0.30); // cent-exact despite float dust
        assertTrue(RestitutionMath.isConserved(5, 5));
        assertFalse(RestitutionMath.isConserved(5, 4.99));
        assertThrows(IllegalStateException.class, () -> RestitutionMath.assertConserved(100, 90));
        assertThrows(IllegalStateException.class, () -> RestitutionMath.assertConserved(90, 100));
        assertThrows(IllegalStateException.class, () -> RestitutionMath.assertConserved(Double.NaN, 0));
    }

    @Test
    void verdicts() {
        // Credit landed: done, whoever the payer was.
        assertEquals(RestitutionMath.Verdict.OK, RestitutionMath.verdict(true, true, true));
        assertEquals(RestitutionMath.Verdict.OK, RestitutionMath.verdict(true, true, false));
        // No debit taken: nothing moved, nothing burned.
        assertEquals(RestitutionMath.Verdict.OK, RestitutionMath.verdict(false, false, true));
        // Landed debit, failed credit: refund a known payer...
        assertEquals(RestitutionMath.Verdict.REFUND_PAYER, RestitutionMath.verdict(true, false, true));
        // ...or queue pending when there is no payer (credit-only unburn).
        assertEquals(RestitutionMath.Verdict.QUEUE_PENDING, RestitutionMath.verdict(true, false, false));
        // Amount form: partial credit is a failed credit.
        assertEquals(RestitutionMath.Verdict.OK, RestitutionMath.verdict(100, 100, false));
        assertEquals(RestitutionMath.Verdict.OK, RestitutionMath.verdict(0, 0, false));
        assertEquals(RestitutionMath.Verdict.REFUND_PAYER, RestitutionMath.verdict(100, 60, true));
        assertEquals(RestitutionMath.Verdict.QUEUE_PENDING, RestitutionMath.verdict(100, 0, false));
    }
}

package com.argutus.factions.logic;

import com.argutus.factions.model.WarParty;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression tests for the balance-audit fix pass (EF-stacking-gaps E0/E1/E2):
 * E-1 PvP cap composition, E-2 tradition pool wiring composition, and the
 * command-presence / Iron Discipline wiring math.
 */
class AuditFixWiringTest {

    // ---------- E-1: every PvP bonus source composes under the one +15% cap ----------

    @Test
    void pvpWorstStackWarbandMilitaristOrcEthnostateCappedAtFifteen() {
        // Audit's worst live stack: Warband melee +0.10, Militarist doctrine
        // +0.05, Orc homeland synergy +0.05 (was x1.2128 multiplicative).
        double mult = StackingCaps.pvpMultiplier(0.10, 0.05, 0.05);
        assertTrue(mult <= 1.15, "total PvP multiplier must never exceed x1.15, was " + mult);
        assertEquals(1.15, mult, 0.001);
    }

    @Test
    void pvpWarbandAlonePlusDoctrineCappedAtFifteen() {
        double mult = StackingCaps.pvpMultiplier(0.10, 0.05);
        assertTrue(mult <= 1.15);
        assertEquals(1.15, mult, 0.001);
    }

    @Test
    void pvpSmiteVulnerabilityNowInsideTheCap() {
        // Cursed-smite victim term +0.15 alone fills the cap; with doctrine it still cannot exceed it.
        assertEquals(1.15, StackingCaps.pvpMultiplier(0.15), 0.001);
        assertEquals(1.15, StackingCaps.pvpMultiplier(0.15, 0.05), 0.001);
    }

    @Test
    void pvpSingleSourceUnderCapPassesThrough() {
        assertEquals(1.05, StackingCaps.pvpMultiplier(0.05), 0.001);
        assertEquals(1.0, StackingCaps.pvpMultiplier(), 0.001);
        assertEquals(0.95, StackingCaps.pvpMultiplier(-0.05), 0.001); // Scholarly own-land penalty preserved
    }

    @Test
    void pveSmiteCaseStillExceedsFreelyExemptionIntact() {
        // Theocracy smite x1.25 vs undead x Orc homeland x1.05: PvE, spec-exempt.
        double mult = StackingCaps.pveMultiplier(1.25, 1.05);
        assertEquals(1.3125, mult, 0.001);
        assertTrue(mult > 1.15, "PvE composition must NOT be clamped by the PvP cap");
    }

    // ---------- E-2: tradition pool composition (each consumer's helper, sub-cap clamped) ----------

    private static double subCapped(double rawPoints) {
        // Exactly what FactionManager.traditionPoolPoints returns (sub-cap +10).
        return TraditionMath.clampPoolContribution(rawPoints, 10);
    }

    @Test
    void xpConsumerIncludesTraditionContributionClampedAtSubCap() {
        // Archivists alone: +5 pts -> +0.05 on top of the Scholarly +0.10 base.
        assertEquals(0.15, TraditionMath.composeXpBonus(0.10, subCapped(5)), 0.001);
        // Even a hypothetical +25 raw points contribute only the +10 sub-cap.
        assertEquals(0.20, TraditionMath.composeXpBonus(0.10, subCapped(25)), 0.001);
    }

    @Test
    void treasuryConsumerIncludesTraditionContributionClampedAtSubCap() {
        // Seafaring +10 and Road Wardens +15 raw = 25 pts -> sub-capped +10 -> +0.10,
        // and the +15% collection cap still binds over the composed total.
        assertEquals(0.10, TraditionMath.composeCollectionBonus(0.0, subCapped(25), 0.15), 0.001);
        assertEquals(0.15, TraditionMath.composeCollectionBonus(0.10, subCapped(25), 0.15), 0.001);
    }

    @Test
    void espionageConsumerIncludesTraditionContributionClampedAtSubCap() {
        // Shadow Brokers +5 pts on a +10 government base.
        assertEquals(15, TraditionMath.composeEspionageAttackPoints(10, subCapped(5)));
        // Sub-cap binds identically here: +25 raw points add only +10.
        assertEquals(20, TraditionMath.composeEspionageAttackPoints(10, subCapped(25)));
    }

    // ---------- E-2: command presence from persisted party flags (LOCKED +8/+4, cap +12) ----------

    private static WarParty party(boolean leader, boolean officer) {
        WarParty p = new WarParty(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "issuer", 0L);
        p.setLeaderPresent(leader);
        p.setOfficerPresent(officer);
        return p;
    }

    @Test
    void partyLeaderPlusOneOfficerResolvesAtExactlyCap() {
        WarParty p = party(true, true);
        assertEquals(0.12, PresenceMath.presenceBonus(p.leaderPresent(), p.officerPresent()), 0.001);
    }

    @Test
    void partyLeaderAloneResolvesAtPlusEight() {
        WarParty p = party(true, false);
        assertEquals(0.08, PresenceMath.presenceBonus(p.leaderPresent(), p.officerPresent()), 0.001);
    }

    @Test
    void partyNoFlagsResolvesAtZero() {
        WarParty p = party(false, false);
        assertEquals(0.0, PresenceMath.presenceBonus(p.leaderPresent(), p.officerPresent()), 0.001);
    }

    // ---------- E-2: Iron Discipline garrison expected-defenders x1.1 ----------

    @Test
    void ironDisciplineExpectedDefendersTimesOnePointOne() {
        assertEquals(11.0, MusterMath.expectedDefendersScaled(10, 0, true), 0.001);
        assertEquals(5.5, MusterMath.expectedDefendersScaled(3, 2, true), 0.001);
    }

    @Test
    void nonHolderExpectedDefendersUnchanged() {
        assertEquals(10.0, MusterMath.expectedDefendersScaled(10, 0, false), 0.001);
        assertEquals(5.0, MusterMath.expectedDefendersScaled(3, 2, false), 0.001);
    }
}

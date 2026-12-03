package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TreasuryLedgerTest {

    @Test
    void depositAndWithdraw() {
        TreasuryLedger ledger = new TreasuryLedger();
        assertTrue(ledger.deposit(500));
        assertEquals(500, ledger.balance(), 0.001);
        assertTrue(ledger.withdraw(200));
        assertEquals(300, ledger.balance(), 0.001);
    }

    @Test
    void cannotOverdraw() {
        TreasuryLedger ledger = new TreasuryLedger(100);
        assertFalse(ledger.withdraw(101));
        assertEquals(100, ledger.balance(), 0.001);
    }

    @Test
    void rejectsNonPositive() {
        TreasuryLedger ledger = new TreasuryLedger(50);
        assertFalse(ledger.deposit(0));
        assertFalse(ledger.deposit(-10));
        assertFalse(ledger.withdraw(0));
        assertEquals(50, ledger.balance(), 0.001);
    }

    @Test
    void canAfford() {
        TreasuryLedger ledger = new TreasuryLedger(500);
        assertTrue(ledger.canAfford(500));
        assertFalse(ledger.canAfford(501));
    }

    @Test
    void openingBalanceClamped() {
        assertEquals(0, new TreasuryLedger(-5).balance(), 0.001);
    }
}

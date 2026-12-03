package com.argutus.factions.logic;

/**
 * Pure faction treasury ledger (SPEC double-check fix: internal ledger,
 * NOT a Vault bank account). Money moves Vault -> ledger on deposit and
 * ledger -> Vault on withdrawal at the Bukkit layer.
 */
public final class TreasuryLedger {

    private double balance;

    public TreasuryLedger() {
        this(0.0);
    }

    public TreasuryLedger(double openingBalance) {
        this.balance = Math.max(0.0, openingBalance);
    }

    public double balance() {
        return balance;
    }

    /** Deposit a positive amount. Returns false (no change) for non-positive amounts. */
    public boolean deposit(double amount) {
        if (amount <= 0 || Double.isNaN(amount)) {
            return false;
        }
        balance += amount;
        return true;
    }

    /** Withdraw up to the current balance. Returns false (no change) if insufficient or non-positive. */
    public boolean withdraw(double amount) {
        if (amount <= 0 || Double.isNaN(amount) || amount > balance) {
            return false;
        }
        balance -= amount;
        return true;
    }

    /** Charge a cost (upkeep, government change): succeeds only if fully covered. */
    public boolean charge(double amount) {
        return withdraw(amount);
    }

    public boolean canAfford(double amount) {
        return amount >= 0 && balance >= amount;
    }

    public void setBalance(double value) {
        this.balance = Math.max(0.0, value);
    }
}

package com.argutus.factions.logic;

/** Pure espionage math (SPEC: Espionage & subterfuge, balance patch #2). No Bukkit types. */
public final class SpyMath {

    /** Defence points beyond this cap do not reduce success chance any further. */
    public static final int DEFENCE_CAP = 40;

    private SpyMath() {
    }

    /**
     * Success chance: base chance plus (attack bonus points - defence points, defence
     * capped at DEFENCE_CAP) as percentage points, clamped to [0.05, 0.95] - every
     * action keeps a minimum 5% success chance and never exceeds 95%.
     */
    public static double successChance(double baseChance, int attackBonusPoints, int defencePoints) {
        double chance = baseChance + (attackBonusPoints - Math.min(defencePoints, DEFENCE_CAP)) / 100.0;
        return Math.max(0.05, Math.min(0.95, chance));
    }

    /**
     * Steal yield: 10% of the target treasury, capped at cap; anarchist targets
     * yield HALF of that. Never negative.
     */
    public static double stealAmount(double targetTreasury, double cap, boolean targetAnarchist) {
        double amount = Math.min(Math.max(0.0, targetTreasury) * 0.10, Math.max(0.0, cap));
        if (targetAnarchist) {
            amount /= 2.0;
        }
        return Math.max(0.0, amount);
    }

    /** Decapitate cost: flat base cost plus a percent (fraction) of the target's treasury. */
    public static double decapitateCost(double baseCost, double targetTreasuryPercent, double targetTreasury) {
        return baseCost + targetTreasuryPercent * targetTreasury;
    }

    /** Sabotage doubles the target's upkeep: multiplier 2.0 (upkeep +100%). */
    public static double sabotageUpkeepMultiplier() {
        return 2.0;
    }

    /** An active Watch gives a 50% chance to identify a spy (house choice; SPEC gives no number). */
    public static double watchIdentifyChance(boolean watchActive) {
        return watchActive ? 0.5 : 0.0;
    }
}

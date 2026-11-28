package com.argutus.factions.logic;

/** Global stacking caps (SPEC: balance patch - bonuses from all sources combined). No Bukkit types. */
public final class StackingCaps {

    /** Total XP bonus from all sources caps at +50%. */
    public static final double XP_BONUS_CAP = 0.50;
    /** Total PvP damage bonus from all sources caps at +15%. */
    public static final double PVP_DAMAGE_CAP = 0.15;
    /** Total damage reduction from all sources caps at 25%. */
    public static final double DAMAGE_REDUCTION_CAP = 0.25;

    private StackingCaps() {
    }

    /** Clamp a combined XP bonus to [-0.50, +0.50]. */
    public static double capXpBonus(double total) {
        return Math.max(-XP_BONUS_CAP, Math.min(XP_BONUS_CAP, total));
    }

    /** Clamp a combined PvP damage bonus to [-0.25, +0.15]. */
    public static double capPvpDamageBonus(double total) {
        return Math.max(-0.25, Math.min(PVP_DAMAGE_CAP, total));
    }

    /**
     * Audit fix E-1: compose EVERY attacker-side PvP bonus fraction (doctrine,
     * Warband melee, homeland synergy, smite vulnerability, ...) into ONE
     * quantity and cap the total. The result is the final PvP damage
     * multiplier; no PvP source may multiply outside this composition.
     */
    public static double pvpMultiplier(double... bonusFractions) {
        double total = 0.0;
        for (double b : bonusFractions) {
            total += b;
        }
        return 1.0 + capPvpDamageBonus(total);
    }

    /**
     * PvE composition is spec-exempt from the PvP cap: factors multiply freely
     * (e.g. Theocracy smite x1.25 vs undead x Orc homeland x1.05 = x1.3125).
     */
    public static double pveMultiplier(double... factors) {
        double m = 1.0;
        for (double f : factors) {
            m *= f;
        }
        return m;
    }

    /** Clamp a combined damage reduction to [0.0, 0.25]. */
    public static double capDamageReduction(double total) {
        return Math.max(0.0, Math.min(DAMAGE_REDUCTION_CAP, total));
    }
}

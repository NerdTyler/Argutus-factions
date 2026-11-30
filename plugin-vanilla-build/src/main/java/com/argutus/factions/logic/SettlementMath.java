package com.argutus.factions.logic;

/**
 * Pure math for settlement-term extras (Phase 10, Job 4 - Blockades
 * section B8.4 first door). SPEC: Diplomacy & war (settlement terms).
 * No Bukkit types.
 */
public final class SettlementMath {

    private SettlementMath() {}

    /**
     * The LIFT BLOCKADE indemnity: the winner's leader may name an amount
     * at application; absent (or invalid) amounts fall back to the config
     * default. Never negative - an indemnity is a price, not a fine on the
     * winner.
     */
    public static double resolveIndemnity(Double requested, double configDefault) {
        double v = requested != null && !requested.isNaN() ? requested : configDefault;
        return Math.max(0, v);
    }

    /** The war id Blockades keys its records by: the Factions pair key (Blockades FactionsHook derivation). */
    public static String warId(String pairKey) {
        return pairKey == null ? "" : pairKey;
    }
}

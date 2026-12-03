package com.argutus.factions.logic;

/** Pure progressive land-upkeep math (SPEC: land / balance patch). No Bukkit types. */
public final class UpkeepMath {

    private UpkeepMath() {
    }

    /**
     * Daily upkeep for a claim count under progressive tiers:
     * chunks 1..tier1Chunks at tier1Rate, next up to tier2Chunks at tier2Rate, rest at tier3Rate.
     * freeChunks (Warband) are exempt before tiers apply to the remainder.
     */
    public static double dailyUpkeep(int chunks, int freeChunks,
                                     int tier1Chunks, double tier1Rate,
                                     int tier2Chunks, double tier2Rate,
                                     double tier3Rate) {
        int billable = Math.max(0, chunks - Math.max(0, freeChunks));
        double cost = 0.0;
        int inTier1 = Math.min(billable, tier1Chunks);
        cost += inTier1 * tier1Rate;
        int remaining = billable - inTier1;
        if (remaining > 0) {
            int tier2Width = Math.max(0, tier2Chunks - tier1Chunks);
            int inTier2 = Math.min(remaining, tier2Width);
            cost += inTier2 * tier2Rate;
            remaining -= inTier2;
            if (remaining > 0) {
                cost += remaining * tier3Rate;
            }
        }
        return cost;
    }

    /** Apply a government multiplier (Monarchy 0.75, Regency 1.25, others 1.0). */
    public static double applyMultiplier(double upkeep, double multiplier) {
        return Math.max(0.0, upkeep * multiplier);
    }
}

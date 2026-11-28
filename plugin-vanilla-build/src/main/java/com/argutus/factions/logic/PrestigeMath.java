package com.argutus.factions.logic;

/** Pure prestige math (SPEC: a standing rating from war outcomes, monuments, tier, faith/ideology standing). No Bukkit types. */
public final class PrestigeMath {
    private PrestigeMath() {}
    public static double prestigeScore(int warsWon, int warsLost, int monuments, int tier, int faithStanding, int ideologyStanding) {
        double s = warsWon * 25.0 - warsLost * 15.0 + monuments * 10.0 + Math.max(0, tier) * 5.0
                + clamp(faithStanding, -20, 20) + clamp(ideologyStanding, -20, 20);
        return Math.round(Math.max(-100, Math.min(500, s)) * 10.0) / 10.0;
    }
    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
    public static String rating(double score) {
        if (score >= 200) return "Legendary";
        if (score >= 100) return "Renowned";
        if (score >= 40) return "Respected";
        if (score >= 0) return "Known";
        if (score >= -40) return "Diminished";
        return "Humiliated";
    }
    /** Diplomacy weight multiplier fed by prestige (renowned factions negotiate heavier). */
    public static double diplomacyWeight(double score) { return Math.round((1.0 + clamp(score, -100, 500) / 500.0) * 1000.0) / 1000.0; }
    /** Migration quality bonus (better migrants/officer candidates), -0.2..+0.5. */
    public static double migrationQuality(double score) { return Math.round(clamp(score / 400.0, -0.2, 0.5) * 1000.0) / 1000.0; }
    /** A lost prestige war humiliates until redeemed. */
    public static double humiliationPenalty(boolean lostPrestigeWar) { return lostPrestigeWar ? -30.0 : 0.0; }
}

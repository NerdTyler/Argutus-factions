package com.argutus.factions.logic;

import java.util.List;

/** Pure weekly-tax math (SPEC: tax engine). No Bukkit types. */
public final class TaxMath {

    private TaxMath() {
    }

    /** Mean of the week's daily balance snapshots; empty week = current balance fallback handled by caller. */
    public static double averageBalance(List<Double> snapshots) {
        if (snapshots == null || snapshots.isEmpty()) {
            return 0.0;
        }
        double sum = 0.0;
        for (double v : snapshots) {
            sum += v;
        }
        return sum / snapshots.size();
    }

    /** Levy on an average balance: only the part above the floor is taxable; never negative. */
    public static double levy(double averageBalance, double floor, double rate, boolean recruit, double recruitFactor) {
        double taxable = Math.max(0.0, averageBalance - floor);
        double effectiveRate = recruit ? rate * recruitFactor : rate;
        double due = taxable * effectiveRate;
        // Never tax a player below zero: levy cannot exceed what they hold above nothing.
        return Math.max(0.0, due);
    }

    /** What a member would pay if collection happened at this average balance. */
    public static double projectedLevy(double averageBalance, double floor, double rate, boolean recruit, double recruitFactor) {
        return levy(averageBalance, floor, rate, recruit, recruitFactor);
    }

    /** Established-faction test for offline taxation. */
    public static boolean offlineTaxApplies(int memberCount, int claimCount, int minMembers, int minClaims) {
        return memberCount >= minMembers || claimCount >= minClaims;
    }

    /** Offline tax may actually be collected once the 3-day crossing warning has elapsed. */
    public static boolean offlineTaxActive(boolean established, long warnedAtMillis, long nowMillis, long warningMillis) {
        return established && warnedAtMillis > 0 && nowMillis >= warnedAtMillis + warningMillis;
    }

    public static double clampRate(double rate, double min, double max) {
        return Math.max(min, Math.min(max, rate));
    }
}

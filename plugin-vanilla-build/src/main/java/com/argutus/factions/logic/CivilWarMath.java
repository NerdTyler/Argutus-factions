package com.argutus.factions.logic;

/** Pure civil-war math (SPEC: civil war after a failed coup). No Bukkit types. */
public final class CivilWarMath {

    private CivilWarMath() {
    }

    /**
     * Split the treasury between loyalists and rebels in proportion to member counts.
     * Returns {loyalShare, rebelShare}; the rebel share is treasury minus the loyal
     * share so the two always sum to the treasury. If both counts are 0 the
     * loyalists keep everything: {treasury, 0}.
     */
    public static double[] splitTreasury(double treasury, int loyalCount, int rebelCount) {
        int total = Math.max(0, loyalCount) + Math.max(0, rebelCount);
        if (total <= 0) {
            return new double[]{treasury, 0.0};
        }
        double loyalShare = treasury * Math.max(0, loyalCount) / total;
        return new double[]{loyalShare, treasury - loyalShare};
    }

    /** Winner by claims held: 1 if loyalists hold more, -1 if rebels hold more, 0 on a tie. */
    public static int winnerByClaims(int loyalClaims, int rebelClaims) {
        if (loyalClaims > rebelClaims) {
            return 1;
        }
        if (rebelClaims > loyalClaims) {
            return -1;
        }
        return 0;
    }

    /** A contest is won once the position has been held for the full required time. */
    public static boolean contestWon(long heldMillis, long requiredMillis) {
        return heldMillis >= requiredMillis;
    }

    /** Losers of a civil war default to amnesty: they may rejoin. */
    public static boolean amnestyDefault() {
        return true;
    }
}

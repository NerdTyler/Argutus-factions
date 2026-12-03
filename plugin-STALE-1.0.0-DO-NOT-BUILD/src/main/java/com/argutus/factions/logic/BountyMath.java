package com.argutus.factions.logic;

/** Pure Warband kill-bounty math (SPEC: floor-protected). No Bukkit types. */
public final class BountyMath {

    private BountyMath() {
    }

    /**
     * Bounty taken from a killed enemy player's balance: pct of the balance,
     * but never so much that the victim drops below the tax floor.
     * A victim at or below the floor pays nothing.
     */
    public static double bounty(double victimBalance, double floor, double pct) {
        if (victimBalance <= floor) {
            return 0.0;
        }
        double byPercent = victimBalance * pct;
        double byFloor = victimBalance - floor;
        return Math.max(0.0, Math.min(byPercent, byFloor));
    }

    /** Tribute routed to a Warband treasury from an observed earnings delta. */
    public static double tribute(double earningsDelta, double pct) {
        if (earningsDelta <= 0) {
            return 0.0;
        }
        return earningsDelta * pct;
    }
}

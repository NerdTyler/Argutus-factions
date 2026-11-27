package com.argutus.factions.logic;

/**
 * Tiered one-time cost of claiming a chunk, by how many chunks the faction
 * already holds (balance change 2026-11-27, Tyler's call - mirrors the
 * upkeep tiers so small factions pay less): holding 0-9 chunks the next
 * claim costs tier1, holding 10-19 tier2, holding 20+ tier3. The founding
 * claim itself (a faction holding 0 chunks claiming its home chunk) is
 * always free - that exemption lives in isFoundingClaim, not in the tier
 * table. No Bukkit types - unit-testable.
 */
public final class ClaimCost {

    /** Default tier prices, used when the config keys are absent. */
    public static final double DEFAULT_TIER1 = 25;
    public static final double DEFAULT_TIER2 = 40;
    public static final double DEFAULT_TIER3 = 50;

    /** A faction holding this many chunks or more pays tier2. */
    public static final int TIER2_MIN_CLAIMS = 10;

    /** A faction holding this many chunks or more pays tier3. */
    public static final int TIER3_MIN_CLAIMS = 20;

    private ClaimCost() {
    }

    /** True when this claim is the faction's founding (home) claim: free. */
    public static boolean isFoundingClaim(int currentClaims) {
        return currentClaims <= 0;
    }

    /**
     * Tier price for the next claim, given how many chunks the faction
     * already holds. Pure tier lookup - the founding exemption is separate
     * (see isFoundingClaim), so costFor(0, ...) is the tier1 price.
     */
    public static double costFor(int currentClaims, double tier1, double tier2, double tier3) {
        if (currentClaims < TIER2_MIN_CLAIMS) {
            return tier1;
        }
        if (currentClaims < TIER3_MIN_CLAIMS) {
            return tier2;
        }
        return tier3;
    }

    /** What a claim actually charges: founding claims are free, else the tier price. */
    public static double chargeFor(int currentClaims, double tier1, double tier2, double tier3) {
        if (isFoundingClaim(currentClaims)) {
            return 0;
        }
        return costFor(currentClaims, tier1, tier2, tier3);
    }
}

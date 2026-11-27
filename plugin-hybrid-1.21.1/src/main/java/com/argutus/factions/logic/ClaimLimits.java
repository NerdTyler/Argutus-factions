package com.argutus.factions.logic;

/** Pure claim-limit math per government (SPEC: land + government sections). No Bukkit types. */
public final class ClaimLimits {

    private ClaimLimits() {
    }

    /** Base formula: base + perMember * members. */
    public static int baseLimit(int base, int perMember, int members) {
        return base + perMember * Math.max(0, members);
    }

    /** Monarchy: +20% (multiplier applied to the base formula, rounded up). */
    public static int monarchyLimit(int base, int perMember, int members, double multiplier) {
        return (int) Math.ceil(baseLimit(base, perMember, members) * multiplier);
    }

    /** Republic: base formula + flat bonus. */
    public static int republicLimit(int base, int perMember, int members, int flatBonus) {
        return baseLimit(base, perMember, members) + flatBonus;
    }

    /** Warband: HALF the normal limit (rounded down, minimum 1). */
    public static int warbandLimit(int base, int perMember, int members) {
        return Math.max(1, baseLimit(base, perMember, members) / 2);
    }

    /** Member cap: server base + government bonus. */
    public static int memberCap(int baseCap, int governmentBonus) {
        return baseCap + Math.max(0, governmentBonus);
    }

    /** Anarchist: base + a REDUCED per-member rate times members. */
    public static int anarchistLimit(int base, int perMemberReduced, int members) {
        return base + perMemberReduced * Math.max(0, members);
    }

    /** Feudal: base formula plus a claim bonus for each lord. */
    public static int feudalLimit(int base, int perMember, int members, int lordCount, int lordClaimBonus) {
        return baseLimit(base, perMember, members) + Math.max(0, lordCount) * lordClaimBonus;
    }
}

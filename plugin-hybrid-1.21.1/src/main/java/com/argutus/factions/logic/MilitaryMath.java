package com.argutus.factions.logic;

/**
 * Pure military-system rules (SPEC addendum 2026-11-27 — the Military
 * System). No Bukkit types. Runtime is Phase 9 (rides with the NPC
 * politics build); this math ships ahead of it.
 *
 * One ladder, eight steps, flavored names per government. Soldiers
 * are paid from the treasury daily even when idle; arrears feed the
 * coup triggers (NPCs SPEC §25.9). A coup needs MILITARY WEIGHT:
 * officers aligned, garrison posts held, enlisted sentiment, and
 * treasury control — weighed against the regime's loyal weight.
 */
public final class MilitaryMath {

    private MilitaryMath() {}

    public enum Rank { RECRUIT, PRIVATE, CORPORAL, SERGEANT, LIEUTENANT, CAPTAIN, COMMANDER, GENERAL }

    /** Officer corps = Captain and above (coup weight, Junta council at Lieutenant+ per spec note). */
    public static boolean isOfficer(Rank r) { return r.ordinal() >= Rank.CAPTAIN.ordinal(); }

    public static boolean isCouncilRank(Rank r) { return r.ordinal() >= Rank.LIEUTENANT.ordinal(); }

    private static String norm(String s) { return s == null ? "" : s.trim().toLowerCase(); }

    /** Display name for a rank under a government flavor. */
    public static String rankName(String governmentId, Rank r) {
        return switch (norm(governmentId)) {
            case "theocracy" -> switch (r) {
                case RECRUIT -> "Initiate"; case PRIVATE -> "Templar"; case CORPORAL -> "Temple Sergeant";
                case SERGEANT -> "Knight of the Temple"; case LIEUTENANT -> "Temple Lieutenant";
                case CAPTAIN -> "Temple Captain"; case COMMANDER -> "Temple Commander"; case GENERAL -> "Grand Templar";
            };
            case "feudal" -> switch (r) {
                case RECRUIT -> "Levy"; case PRIVATE -> "Man-at-Arms"; case CORPORAL -> "Sergeant-at-Arms";
                case SERGEANT -> "Knight Bachelor"; case LIEUTENANT -> "Knight"; case CAPTAIN -> "Knight Captain";
                case COMMANDER -> "Knight Commander"; case GENERAL -> "Knight Banneret";
            };
            case "warband" -> switch (r) {
                case RECRUIT -> "Thrall-Fighter"; case PRIVATE -> "Raider"; case CORPORAL -> "Reaver";
                case SERGEANT -> "Huscarl"; case LIEUTENANT -> "Warleader"; case CAPTAIN -> "Warchief's Blade";
                case COMMANDER -> "War Commander"; case GENERAL -> "Warlord's Hand";
            };
            case "anarchist" -> switch (r) { // reputation titles only — no command authority
                case RECRUIT -> "New Face"; case PRIVATE -> "Regular"; case CORPORAL -> "Known";
                case SERGEANT -> "Trusted"; case LIEUTENANT -> "Respected"; case CAPTAIN -> "Looked-To";
                case COMMANDER -> "First Among Equals"; case GENERAL -> "Legend";
            };
            case "monarchy" -> switch (r) {
                case RECRUIT -> "Recruit"; case PRIVATE -> "Soldier"; case CORPORAL -> "Corporal";
                case SERGEANT -> "Sergeant"; case LIEUTENANT -> "Lieutenant"; case CAPTAIN -> "Captain";
                case COMMANDER -> "Royal Commander"; case GENERAL -> "Marshal";
            };
            default -> r.name().charAt(0) + r.name().substring(1).toLowerCase();
        };
    }

    // ------------------------------------------------------------ promotion

    /** Promotion thresholds (score needed to LEAVE each rank); military governments promote faster. */
    public static double promotionThreshold(Rank from, String governmentId) {
        double base = switch (from) {
            case RECRUIT -> 10; case PRIVATE -> 30; case CORPORAL -> 60; case SERGEANT -> 100;
            case LIEUTENANT -> 150; case CAPTAIN -> 220; case COMMANDER -> 320; case GENERAL -> Double.MAX_VALUE;
        };
        String g = norm(governmentId);
        double mult = (g.equals("junta") || g.equals("fascist") || g.equals("warband")) ? 0.8 : 1.0;
        return base * mult;
    }

    /**
     * Promotion score: service + participation + defense + training +
     * commendations. Skill totals count only for Technocracy's
     * professional corps (skill-gated promotion).
     */
    public static double promotionScore(int serviceDays, int mustersAnswered, int battlesPresent,
                                        int defenseEvents, int trainingCycles, int commendations,
                                        int skillTotal, String governmentId) {
        double score = serviceDays * 1.0 + mustersAnswered * 5.0 + battlesPresent * 8.0
                + defenseEvents * 4.0 + trainingCycles * 2.0 + commendations * 15.0;
        if (norm(governmentId).equals("technocracy")) score += skillTotal * 0.1;
        return score;
    }

    public static boolean eligibleForPromotion(Rank current, double score, String governmentId) {
        return score >= promotionThreshold(current, governmentId);
    }

    /** Citizens in PLAYER factions auto-promote only to Sergeant without leader approval. */
    public static boolean citizenAutoPromotionAllowed(Rank to) {
        return to.ordinal() <= Rank.SERGEANT.ordinal();
    }

    /** Directors never promote a PLAYER past Captain (leader's call). */
    public static boolean directorMayPromotePlayer(Rank to) {
        return to.ordinal() <= Rank.CAPTAIN.ordinal();
    }

    // ------------------------------------------------------------ pay

    /** Government pay multiplier: military states pay premium; Anarchist militia has no standing pay. */
    public static double payMultiplier(String governmentId) {
        return switch (norm(governmentId)) {
            case "junta", "fascist", "warband" -> 1.3;
            case "anarchist" -> 0.0; // muster pay only, handled by the runtime
            default -> 1.0;
        };
    }

    /**
     * Daily military wage from the treasury. Base pay grows by rank;
     * Collective compresses the ladder (rank adds a fraction of the
     * normal bonus); the Royal Guard posting adds its elite premium.
     */
    public static double dailyPay(Rank rank, String governmentId, double basePay, boolean royalGuardPosting) {
        double rankBonus = rank.ordinal() * 4.0;
        if (norm(governmentId).equals("collective")) rankBonus *= 0.25; // compressed ladder
        double pay = (basePay + rankBonus) * payMultiplier(governmentId);
        if (royalGuardPosting && norm(governmentId).equals("monarchy")) pay *= 1.25;
        return Math.round(pay * 100.0) / 100.0;
    }

    /** One day of missed payroll: arrears accumulate per soldier and feed coup pressure. */
    public static double arrearsAfter(double existingArrears, double dailyPay, boolean treasuryPaid) {
        return treasuryPaid ? Math.max(0, existingArrears - dailyPay) : existingArrears + dailyPay;
    }

    // ------------------------------------------------------------ size caps

    /** Standing-army cap as a fraction of population, by government. */
    public static double standingFraction(String governmentId) {
        return switch (norm(governmentId)) {
            case "warband", "junta" -> 0.5;
            case "fascist" -> 0.4;
            case "monarchy", "feudal", "theocracy" -> 0.3;
            case "technocracy" -> 0.25;
            case "republic", "collective" -> 0.2;
            case "anarchist" -> 0.0; // militia only
            default -> 0.25;
        };
    }

    public static int standingCap(int population, String governmentId) {
        return (int) Math.floor(Math.max(0, population) * standingFraction(governmentId));
    }

    // ------------------------------------------------------------ coups

    /**
     * Plot weight (0..~1.6): officer alignment dominates; garrison
     * posts (capital double-counted via the capitalHeld flag),
     * enlisted sentiment and treasury control add in.
     */
    public static double coupWeight(int officersAligned, int officersTotal, int postsHeld, int postsTotal,
                                    boolean capitalPostHeld, double enlistedSentiment, boolean treasuryControlled) {
        double officerShare = officersTotal <= 0 ? 0 : (double) officersAligned / officersTotal;
        double postShare = postsTotal <= 0 ? 0 : (double) postsHeld / postsTotal;
        double w = officerShare * 0.9 + postShare * 0.3 + clamp01(enlistedSentiment) * 0.25
                + (capitalPostHeld ? 0.1 : 0) + (treasuryControlled ? 0.05 : 0);
        return Math.round(w * 1000.0) / 1000.0;
    }

    /** Regime weight: loyal officers, capital guard strength, leader standing (loyalty minus Dread drag). */
    public static double regimeWeight(int officersLoyal, int officersTotal, double capitalGuardStrength,
                                      double leaderLoyalty, int dreadStacks) {
        double officerShare = officersTotal <= 0 ? 0 : (double) officersLoyal / officersTotal;
        double w = officerShare * 0.9 + clamp01(capitalGuardStrength) * 0.3
                + clamp01(leaderLoyalty) * 0.25 - Math.min(0.3, dreadStacks * 0.05);
        return Math.round(Math.max(0, w) * 1000.0) / 1000.0;
    }

    /** A plot succeeds when its weight beats the regime's by any margin; ties hold the regime (defenders' edge). */
    public static boolean coupSucceeds(double plotWeight, double regimeWeight) {
        return plotWeight > regimeWeight;
    }

    /** A General joining a plot personally contributes the largest single officer bloc. */
    public static double generalAlignmentWeight(int officersTotal) {
        return officersTotal <= 0 ? 0.9 : 0.9 / officersTotal * Math.max(1, officersTotal / 3.0);
    }

    /** Executing a captured OFFICER is a worse atrocity class than executing enlisted (ledger multiplier). */
    public static double officerExecutionInfamyMultiplier(Rank rank) {
        return isOfficer(rank) ? 1.5 : 1.0;
    }

    private static double clamp01(double v) { return Math.max(0, Math.min(1, v)); }
}

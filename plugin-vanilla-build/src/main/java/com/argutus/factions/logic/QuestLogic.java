package com.argutus.factions.logic;

import com.argutus.factions.model.Rank;

import java.util.ArrayList;
import java.util.List;

/**
 * F-1 (1.6.12, MMO-DESIGN §10 IA-3): pure quest-posting law for faction
 * commissions. No Bukkit types - the command/GUI legs feed it facts and
 * obey its verdicts, so both legs share one rule set (interface law).
 *
 * Authority: the LEADER posts any family up to the per-quest cap.
 * OFFICERS (Rank.OFFICER, the Council rank) post only where their
 * government's own treasury-spend law already grants them direct spend
 * (see officerSpendGranted), at cap/divisor. Everyone else posts nothing.
 */
public final class QuestLogic {

    private QuestLogic() {}

    public enum Family {
        F1("War service"), F2("Scout the marches"), F3("Muster duty"),
        F4("Hold the site"), F5("The patron's road");
        private final String display;
        Family(String display) { this.display = display; }
        public String display() { return display; }
        public static Family fromToken(String token) {
            if (token == null) return null;
            String t = token.trim().toUpperCase();
            for (Family f : values()) if (f.name().equals(t)) return f;
            return switch (t) {
                case "WAR", "WAR-SERVICE" -> F1;
                case "SCOUT" -> F2;
                case "MUSTER" -> F3;
                case "HOLD" -> F4;
                case "ROAD", "PATRON", "PILGRIMAGE" -> F5;
                default -> null;
            };
        }
    }

    /** The machine key on the Companies board (MMO-DESIGN §10.1): EXACTLY this shape. */
    public static String description(Family family, String factionName) {
        return "Quest: " + family.name() + " — " + factionName;
    }

    public static boolean isQuestDescription(String description) {
        return description != null && description.startsWith("Quest: ");
    }

    /**
     * The government treasury-spend table, read off FCommand.withdraw -
     * the one canonical direct-spend surface - and SPEC.md's per-government
     * "Decides" lines:
     *   technocracy - the Council withdraws directly ("Council authority");
     *                 an officer who sits on the Council holds direct spend.
     *   republic / oligarchy / collective / anarchist - spend is a VOTE
     *                 (SPEND vote / Board vote / member vote): an officer
     *                 may PROPOSE, never spend. Not a grant.
     *   feudal - a lord withdraws from his own FIEF fund, never the royal
     *                 treasury. Not a treasury grant.
     *   monarchy / warband / fascist / junta / theocracy - leader only
     *                 ("Only the leader withdraws from the treasury").
     * So the ONLY government granting an officer direct treasury spend is
     * Technocracy, and only to its Council. Unknown governments: no grant.
     */
    public static boolean officerSpendGranted(String governmentId, boolean officerOnCouncil) {
        return "technocracy".equals(governmentId) && officerOnCouncil;
    }

    /** Per-quest cap for a rank: leader = cap, granted officer = cap/divisor, else 0. */
    public static double capFor(Rank rank, String governmentId, boolean officerOnCouncil,
                                double perQuestCap, int officerDivisor) {
        if (rank == Rank.LEADER) return perQuestCap;
        if (rank == Rank.OFFICER && officerSpendGranted(governmentId, officerOnCouncil))
            return perQuestCap / Math.max(1, officerDivisor);
        return 0.0;
    }

    public enum PostVerdict { OK, NOT_IN_FACTION, RANK_TOO_LOW, OFFICER_NO_SPEND_RIGHT,
        REWARD_INVALID, OVER_CAP, WAR_GATE, FAMILY_UNKNOWN }

    /** The authority + cap + war gate, in check order. */
    public static PostVerdict checkPost(Rank rank, String governmentId, boolean officerOnCouncil,
                                        Family family, double reward, boolean factionAtWar,
                                        double perQuestCap, int officerDivisor) {
        if (rank == null) return PostVerdict.NOT_IN_FACTION;
        if (family == null) return PostVerdict.FAMILY_UNKNOWN;
        if (rank == Rank.LEADER) {
            // leader: falls through to amount checks
        } else if (rank == Rank.OFFICER) {
            if (!officerSpendGranted(governmentId, officerOnCouncil)) return PostVerdict.OFFICER_NO_SPEND_RIGHT;
        } else {
            return PostVerdict.RANK_TOO_LOW;
        }
        if (reward <= 0 || Double.isNaN(reward)) return PostVerdict.REWARD_INVALID;
        if (reward > capFor(rank, governmentId, officerOnCouncil, perQuestCap, officerDivisor) + 1e-9)
            return PostVerdict.OVER_CAP;
        if (family == Family.F1 && !factionAtWar) return PostVerdict.WAR_GATE;
        return PostVerdict.OK;
    }

    public enum FlowStep { PROCEED, REFUSE_DISABLED, REFUSE_MMO_ABSENT, REFUSE_COMPANIES_ABSENT,
        REFUSE_FAMILY_UNKNOWN, REFUSE_BUDGET, REFUSE_TREASURY }

    /**
     * Posting-flow order (IA-3/IA-5): the module judge is checked BEFORE any
     * escrow moves - a quest without its judge must not post (fail closed),
     * and the module's daily-budget verdict precedes the treasury withdrawal.
     */
    public static FlowStep decideFlow(boolean questsEnabled, boolean mmoAvailable, boolean companiesAvailable,
                                      boolean familyKnown, boolean postingAllowed, boolean treasuryCanAfford) {
        if (!questsEnabled) return FlowStep.REFUSE_DISABLED;
        if (!mmoAvailable) return FlowStep.REFUSE_MMO_ABSENT;
        if (!companiesAvailable) return FlowStep.REFUSE_COMPANIES_ABSENT;
        if (!familyKnown) return FlowStep.REFUSE_FAMILY_UNKNOWN;
        if (!postingAllowed) return FlowStep.REFUSE_BUDGET;
        if (!treasuryCanAfford) return FlowStep.REFUSE_TREASURY;
        return FlowStep.PROCEED;
    }

    public enum AfterPost { KEEP, CANCEL_AND_REFUND }

    /** registerQuest's verdict: false (or a failed board insert) cancels the contract and refunds in full. */
    public static AfterPost afterPost(boolean contractPosted, boolean registered) {
        return contractPosted && registered ? AfterPost.KEEP : AfterPost.CANCEL_AND_REFUND;
    }

    /** F2: the (2r+1)^2 chunk keys around a centre chunk, "cx,cz" rows. */
    public static List<String> chunkSet(int centreX, int centreZ, int radius) {
        List<String> out = new ArrayList<>();
        int r = Math.max(0, radius);
        for (int x = centreX - r; x <= centreX + r; x++)
            for (int z = centreZ - r; z <= centreZ + r; z++) out.add(x + "," + z);
        return out;
    }

    /**
     * Parse a Factions claim key "world:cx:cz" into its centre block
     * {cx*16+8, cz*16+8}; null when the string is not a claim key (a
     * free-text rally note is not a point).
     */
    public static int[] claimKeyCentre(String claimKey) {
        if (claimKey == null) return null;
        String[] parts = claimKey.split(":");
        if (parts.length != 3) return null;
        try {
            int cx = Integer.parseInt(parts[1].trim());
            int cz = Integer.parseInt(parts[2].trim());
            return new int[]{cx * 16 + 8, cz * 16 + 8};
        } catch (NumberFormatException e) { return null; }
    }

    public static String claimKeyWorld(String claimKey) {
        if (claimKey == null) return null;
        String[] parts = claimKey.split(":");
        return parts.length == 3 ? parts[0] : null;
    }
}

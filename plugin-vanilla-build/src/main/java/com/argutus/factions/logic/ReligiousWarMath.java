package com.argutus.factions.logic;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Pure religious-war rules (FAITH-SPEC §F11). No Bukkit types.
 *
 * Declaration gate (§F11.2, simplified per spec): a religious war may be
 * declared only when a casus belli faith (cbFaith) exists AND
 *   - the declarer's STATE faith matches cbFaith, OR
 *   - the declarer is a Theocracy whose faith (state or majority) matches, OR
 *   - the declarer's majority faith matches AND its state faith matches
 *     (subsumed by the first clause; kept explicit in tests).
 * A faithless declarer (state and majority both empty) is NEVER allowed.
 */
public final class ReligiousWarMath {

    private ReligiousWarMath() {}

    public record Gate(boolean allowed, String reason) {}

    private static String norm(String s) { return s == null ? "" : s.trim(); }

    public static Gate declarationGate(String stateFaith, String majorityFaith, boolean isTheocracy, String cbFaith) {
        String state = norm(stateFaith), majority = norm(majorityFaith), cb = norm(cbFaith);
        if (cb.isEmpty()) return new Gate(false, "No religious casus belli.");
        if (state.isEmpty() && majority.isEmpty()) return new Gate(false, "A faithless faction cannot declare a religious war.");
        if (state.equals(cb)) return new Gate(true, "State faith matches the casus belli faith.");
        if (isTheocracy && majority.equals(cb)) return new Gate(true, "Theocracy whose majority faith matches the casus belli faith.");
        if (majority.equals(cb) && state.equals(cb)) return new Gate(true, "Majority and state faith match the casus belli faith.");
        return new Gate(false, "Your faith does not match the casus belli faith (" + cb + ").");
    }

    /** Co-religionist test for answering a Call to the Faithful: state OR majority faith equals the war faith. */
    public static boolean joinEligible(String stateFaith, String majorityFaith, String warFaith) {
        String war = norm(warFaith);
        if (war.isEmpty()) return false;
        return war.equals(norm(stateFaith)) || war.equals(norm(majorityFaith));
    }

    /** Declaration cost: Theocracies pay base * multiplier, everyone else pays base. Never negative. */
    public static double declareCost(double base, boolean isTheocracy, double theocracyMultiplier) {
        double b = Math.max(0.0, base);
        if (!isTheocracy) return b;
        double m = theocracyMultiplier < 0 ? 0.0 : theocracyMultiplier;
        return b * m;
    }

    /** Overwhelming victory: winner strictly ahead, at/above the ratio over the loser, and at/above a minimum score. */
    public static boolean overwhelming(double scoreWinner, double scoreLoser, double ratio, double minScore) {
        if (scoreWinner <= scoreLoser) return false;
        if (scoreWinner < minScore) return false;
        double r = ratio <= 0 ? 1.0 : ratio;
        return scoreWinner >= scoreLoser * r;
    }

    /** 3-arg form (ratio only, no minimum score). */
    public static boolean overwhelming(double scoreWinner, double scoreLoser, double ratio) {
        return overwhelming(scoreWinner, scoreLoser, ratio, 0.0);
    }

    /**
     * Annexation (§F11.6): territorial (or dual-type) wars annex normally.
     * A purely RELIGIOUS war may annex only a holy-site claim or a claim whose
     * population is co-religionist-majority.
     */
    public static boolean annexAllowed(String declaredTypes, boolean claimIsHolySite, boolean claimIsCoReligionistMajority) {
        Set<String> types = parseTypes(declaredTypes);
        if (!types.contains("RELIGIOUS") || types.contains("TERRITORIAL")) return true;
        return claimIsHolySite || claimIsCoReligionistMajority;
    }

    public static Set<String> parseTypes(String types) {
        Set<String> out = new LinkedHashSet<>();
        if (types != null) for (String t : types.split(",")) {
            String s = t.trim().toUpperCase();
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    public static String joinTypes(Set<String> types) { return String.join(",", types); }

    public static String addType(String types, String type) {
        Set<String> s = parseTypes(types); s.add(type.trim().toUpperCase()); return joinTypes(s);
    }

    public static boolean hasType(String types, String type) { return parseTypes(types).contains(type.trim().toUpperCase()); }

    /** Settlement terms: each term once; FORCED_CONVERSION and FORCED_FREEDOM are mutually exclusive. */
    public static boolean canApplyTerm(String appliedTerms, String term) {
        Set<String> applied = parseTypes(appliedTerms);
        String t = term == null ? "" : term.trim().toUpperCase();
        if (t.isEmpty() || applied.contains(t)) return false;
        if (t.equals("FORCED_CONVERSION") && applied.contains("FORCED_FREEDOM")) return false;
        if (t.equals("FORCED_FREEDOM") && applied.contains("FORCED_CONVERSION")) return false;
        return true;
    }

    /** Winning side of a pair: 1 = A (first-sorted id), -1 = B, 0 = tie. */
    public static int winnerSide(double scoreA, double scoreB) {
        if (scoreA > scoreB) return 1;
        if (scoreB > scoreA) return -1;
        return 0;
    }
}

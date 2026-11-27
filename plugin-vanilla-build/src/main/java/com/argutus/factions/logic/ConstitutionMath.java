package com.argutus.factions.logic;

/**
 * Constitutional gates (SPEC addendum 2026-11-27 — Constitutions).
 * Pure logic. The constitution is the ONE source of truth the other
 * systems cite: Justice law-code greying, Companies §17
 * nationalization compensation floors, Faith settlement authority,
 * Director limits. Values here MUST match those specs; where a
 * module ships its own copy (ArgutusJustice's JusticeMath), this
 * table is the reconciliation point.
 *
 * Crisis classification: a coup against a constitution-BREAKING
 * leader (where the constitution binds) is RESTORATION; against a
 * LAWFUL leader, TREASON; where there is no constitution to break
 * (Warband custom, Anarchist compact), coups are judged by CUSTOM.
 */
public final class ConstitutionMath {

    private ConstitutionMath() {}

    private static String norm(String s) { return s == null ? "" : s.trim().toLowerCase(); }

    public enum DocKind {
        BINDING,          // republic: entrenched, courts enforce
        CHARTER,          // monarchy: crown-granted, crown is its source
        ASSEMBLY,         // collective: member supermajority amends
        SUBORDINATE,      // theocracy: tenets sit above the document
        CHARTER_REVIEW,   // technocracy: scheduled council-score review
        PROPERTY_FIRST,   // oligarchy: property entrenched above persons
        LEADER_OVERRIDDEN,// fascist: paper constitution + Leader article
        PROVISIONAL,      // junta: emergency charter, sunset extensions
        CHARTER_WEB,      // feudal: per-fief charters + oath-chain, not one document
        UNWRITTEN,        // warband: oral code, nothing entrenched
        NONE              // anarchist: non-binding principles, no coercive articles
    }

    public static DocKind docKind(String governmentId) {
        return switch (norm(governmentId)) {
            case "republic" -> DocKind.BINDING;
            case "monarchy" -> DocKind.CHARTER;
            case "collective" -> DocKind.ASSEMBLY;
            case "theocracy" -> DocKind.SUBORDINATE;
            case "technocracy" -> DocKind.CHARTER_REVIEW;
            case "oligarchy" -> DocKind.PROPERTY_FIRST;
            case "fascist" -> DocKind.LEADER_OVERRIDDEN;
            case "junta" -> DocKind.PROVISIONAL;
            case "feudal" -> DocKind.CHARTER_WEB;
            case "warband" -> DocKind.UNWRITTEN;
            case "anarchist" -> DocKind.NONE;
            default -> DocKind.BINDING;
        };
    }

    /** Does the document mechanically bind the leader at all? */
    public static boolean binds(String governmentId) {
        return switch (docKind(governmentId)) {
            case BINDING, CHARTER, ASSEMBLY, SUBORDINATE, CHARTER_REVIEW, PROPERTY_FIRST, CHARTER_WEB -> true;
            case LEADER_OVERRIDDEN, PROVISIONAL, UNWRITTEN, NONE -> false;
        };
    }

    // ------------------------------------------------------------ article gates (cited by Justice §J2)

    /** Art. III: status offenses (heresy/apostasy/sedition) — mirrors JusticeMath.statusOffenseEnabled. */
    public static boolean statusOffenseAllowed(String governmentId, String offenseId) {
        String o = norm(offenseId);
        boolean status = o.equals("heresy") || o.equals("apostasy") || o.equals("sedition");
        if (!status) return true;
        if (norm(governmentId).equals("republic") || norm(governmentId).equals("anarchist")) return false;
        if (o.equals("heresy") || o.equals("apostasy")) return norm(governmentId).equals("theocracy");
        return norm(governmentId).equals("fascist") || norm(governmentId).equals("junta");
    }

    /** Art. IV: private (company) imprisonment permission — mirrors Justice §J13 gates. */
    public static boolean privatePrisonAllowed(String governmentId, boolean republicBanArticle) {
        return switch (norm(governmentId)) {
            case "collective", "anarchist" -> false;
            case "republic" -> !republicBanArticle;
            default -> true;
        };
    }

    /** Art. III: commutation (buying out a term) — mirrors PrisonMath.commutationAllowed. */
    public static boolean commutationAllowed(String governmentId, boolean seriousOffense) {
        return switch (norm(governmentId)) {
            case "republic", "collective" -> !seriousOffense;
            default -> true;
        };
    }

    /** Art. III: imprisonment as a sentence exists at all (Anarchist restitution-only). */
    public static boolean imprisonmentAllowed(String governmentId) {
        return !norm(governmentId).equals("anarchist");
    }

    // ------------------------------------------------------------ property book (Companies §17)

    /**
     * Art. IV compensation floor for nationalization, as the CASH
     * fraction of market value (rest may be bonds). Matches
     * Companies §17's government table: Republic mandatory 100%
     * market cash; Fascist book 20% cash / 80% bonds; Junta token
     * 10%. Oligarchy floors are the highest (property entrenched).
     */
    public static double nationalizationCashFraction(String governmentId) {
        return switch (norm(governmentId)) {
            case "republic", "oligarchy" -> 1.0;
            case "technocracy" -> 0.7;
            case "monarchy" -> 0.6;
            case "feudal", "theocracy" -> 0.5;
            case "collective" -> 0.3;   // "harmonization" credits, per §17's differing compensation rules
            case "fascist" -> 0.2;
            case "junta" -> 0.1;
            case "warband" -> 0.0;      // spoils law: no compensation article exists
            case "anarchist" -> 0.0;    // no state seizure power at all
            default -> 0.5;
        };
    }

    /** Anarchists have no state to seize with; Warbands seize as spoils, not by case law. */
    public static boolean hasNationalizationPower(String governmentId) {
        return !norm(governmentId).equals("anarchist");
    }

    /** Art. IV: escrow/contract sanctity is constitutional in Oligarchy/Republic, customary elsewhere. */
    public static boolean contractSanctityEntrenched(String governmentId) {
        String g = norm(governmentId);
        return g.equals("oligarchy") || g.equals("republic");
    }

    // ------------------------------------------------------------ review & amendment

    /** Can the courts void an unconstitutional act? (Justice §J4 review power by constitution.) */
    public static boolean courtReviewPower(String governmentId) {
        return switch (norm(governmentId)) {
            case "republic", "theocracy", "monarchy" -> true;
            default -> false; // fascist/junta: the paper differs, and so does the remedy
        };
    }

    public enum AmendmentRule {
        SUPERMAJORITY_DELAY, COUNCIL_SCORE, ASSEMBLY_SUPERMAJORITY, TENET_BOUND,
        PROPERTY_ENTRENCHED, CROWN_DECREE, LEADER_DECREE, COUNCIL_EXTENSION,
        OATH_RENEGOTIATION, CUSTOM, NONE
    }

    public static AmendmentRule amendmentRule(String governmentId) {
        return switch (norm(governmentId)) {
            case "republic" -> AmendmentRule.SUPERMAJORITY_DELAY;
            case "technocracy" -> AmendmentRule.COUNCIL_SCORE;
            case "collective" -> AmendmentRule.ASSEMBLY_SUPERMAJORITY;
            case "theocracy" -> AmendmentRule.TENET_BOUND;
            case "oligarchy" -> AmendmentRule.PROPERTY_ENTRENCHED;
            case "monarchy" -> AmendmentRule.CROWN_DECREE;
            case "fascist" -> AmendmentRule.LEADER_DECREE;
            case "junta" -> AmendmentRule.COUNCIL_EXTENSION;
            case "feudal" -> AmendmentRule.OATH_RENEGOTIATION;
            case "warband" -> AmendmentRule.CUSTOM;
            case "anarchist" -> AmendmentRule.NONE;
            default -> AmendmentRule.SUPERMAJORITY_DELAY;
        };
    }

    /** Eternity clauses: articles that can NEVER be amended away (attempting = constitutional crisis). */
    public static boolean isEternityClause(String governmentId, String article) {
        String a = norm(article);
        return switch (norm(governmentId)) {
            case "republic" -> a.equals("elections") || a.equals("jury-trial") || a.equals("no-status-crimes");
            case "oligarchy" -> a.equals("compensation-floor") || a.equals("contract-sanctity");
            case "theocracy" -> a.equals("tenets");
            default -> false;
        };
    }

    // ------------------------------------------------------------ crisis (Phase 9 runtime; classification here)

    public enum CoupClass { RESTORATION, TREASON, CUSTOM }

    /**
     * Classify a coup by the constitution: against a BREAKING leader
     * where the document binds -> RESTORATION (cheaper, grievances
     * halved, officers join readily). Against a LAWFUL leader ->
     * TREASON (full penalties). No binding document -> CUSTOM.
     */
    public static CoupClass classifyCoup(String governmentId, boolean leaderViolatedConstitution) {
        if (!binds(governmentId)) return CoupClass.CUSTOM;
        return leaderViolatedConstitution ? CoupClass.RESTORATION : CoupClass.TREASON;
    }

    /** Legitimacy cost per recorded constitutional violation (politics input, Phase 9). */
    public static int legitimacyCostPerViolation(String governmentId) {
        return switch (norm(governmentId)) {
            case "republic" -> 10;
            case "theocracy", "monarchy" -> 8;
            case "collective", "technocracy", "oligarchy", "feudal" -> 6;
            default -> 2; // fascist paper shames a little; junta/warband/anarchist barely
        };
    }

    /** Grievance multiplier for the coup's plotters by classification (RESTORATION is half-price). */
    public static double coupGrievanceMultiplier(CoupClass c) {
        return switch (c) { case RESTORATION -> 0.5; case TREASON -> 1.0; case CUSTOM -> 0.75; };
    }
}

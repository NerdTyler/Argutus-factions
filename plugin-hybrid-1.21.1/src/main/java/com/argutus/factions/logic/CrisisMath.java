package com.argutus.factions.logic;

/**
 * Pure constitutional-crisis classification (Phase 9 runtime inputs).
 * SPEC: the Military System addendum (Phase 9) + CONSTITUTIONS addendum.
 * Uses ConstitutionMath coup classification; inputs are whatever the
 * Faction record honestly holds. No Bukkit types.
 */
public final class CrisisMath {
    private CrisisMath() {}
    public enum CrisisKind { NONE, SUCCESSION_DISPUTE, LEGITIMACY, COUP_RIPENING, CONSTITUTIONAL, IDENTITY }
    public record Crisis(CrisisKind kind, String resolutionPath, ConstitutionMath.CoupClass coupClass) {}

    /**
     * @param successionDue   succession stage reached with no completion
     * @param interimActive   an interim council currently holds power
     * @param arrearsPressure 0..1 unpaid-payroll pressure (coup trigger input)
     * @param grievance       0..1 recorded grievance pressure (instability / incite windows)
     * @param leaderViolated  a recorded constitutional violation by the leader
     */
    public static Crisis evaluate(String governmentId, boolean successionDue, boolean interimActive,
                                  double arrearsPressure, double grievance, boolean leaderViolated) {
        return evaluate(governmentId, successionDue, interimActive, arrearsPressure, grievance, leaderViolated, false);
    }

    /** Phase 10: identityCrisis = a founding/long-held tradition was repudiated recently (Traditions R37 input). */
    public static Crisis evaluate(String governmentId, boolean successionDue, boolean interimActive,
                                  double arrearsPressure, double grievance, boolean leaderViolated,
                                  boolean identityCrisis) {
        ConstitutionMath.CoupClass cc = ConstitutionMath.classifyCoup(governmentId, leaderViolated);
        if (identityCrisis) return new Crisis(CrisisKind.IDENTITY, "identity assembly: restore the repudiated tradition or ratify the new one via the tradition decision rule (Vote.Type.TRADITION)", cc);
        if (successionDue) return new Crisis(CrisisKind.SUCCESSION_DISPUTE, "succession completion (existing succession machinery)", cc);
        if (leaderViolated && ConstitutionMath.binds(governmentId)) return new Crisis(CrisisKind.CONSTITUTIONAL, "convention vote via existing Vote machinery (AMENDMENT/CONFIDENCE)", cc);
        if (arrearsPressure >= 0.5 || grievance >= 0.75) return new Crisis(CrisisKind.COUP_RIPENING, "coup resolution (PoliticsEngine plot machinery)", cc);
        if (interimActive || grievance >= 0.4) return new Crisis(CrisisKind.LEGITIMACY, "convention vote via existing Vote machinery or succession completion", cc);
        return new Crisis(CrisisKind.NONE, "", cc);
    }
    /** Legitimacy pressure 0..1 from recorded violations (ConstitutionMath costs, normalised). */
    public static double legitimacyPressure(String governmentId, int violations) {
        return Math.min(1.0, Math.max(0, violations) * ConstitutionMath.legitimacyCostPerViolation(governmentId) / 50.0);
    }
}

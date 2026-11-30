package com.argutus.factions.logic;

/**
 * Player-faction succession (v1.4.0). SPEC: CONSTITUTIONS addendum,
 * "Succession (player factions)". Pure logic: the stage ladder for an
 * absent leader, the per-government fallback rule when no heir is named,
 * and the interim officer-council caps. Field names are general on
 * purpose - the Phase 9 regency for NPC factions reuses this shape.
 */
public final class SuccessionMath {

    private SuccessionMath() {}

    public enum Stage { NONE, NOTICE, INTERIM, SUCCESSION_DUE }

    public enum FallbackRule { HEIR, ELECTION, HEIR_CHAIN, SECOND, SENIOR_OFFICER, CHALLENGE }

    /** Stage for a whole number of inactive days against the configured thresholds. */
    public static Stage stageFor(long daysInactive, int noticeDays, int interimDays, int successionDays) {
        if (daysInactive >= successionDays) return Stage.SUCCESSION_DUE;
        if (daysInactive >= interimDays) return Stage.INTERIM;
        if (daysInactive >= noticeDays) return Stage.NOTICE;
        return Stage.NONE;
    }

    /** Stage from epoch-millis activity stamps (negative/zero activity = treat as fully absent). */
    public static Stage stageForMillis(long lastActivityMillis, long nowMillis,
                                       int noticeDays, int interimDays, int successionDays) {
        if (lastActivityMillis <= 0) return Stage.SUCCESSION_DUE;
        long days = Math.max(0, (nowMillis - lastActivityMillis) / 86_400_000L);
        return stageFor(days, noticeDays, interimDays, successionDays);
    }

    /** Who takes over when there is no named heir, by government. */
    public static FallbackRule fallbackRule(String governmentId) {
        String g = governmentId == null ? "" : governmentId.trim().toLowerCase();
        return switch (g) {
            case "republic", "collective" -> FallbackRule.ELECTION;
            case "monarchy" -> FallbackRule.HEIR_CHAIN;
            case "fascist" -> FallbackRule.SECOND;
            case "warband" -> FallbackRule.CHALLENGE;
            default -> FallbackRule.SENIOR_OFFICER;
        };
    }

    /**
     * Interim officer-council caps. Actions: "government-change",
     * "amendment", "treasury-spend" (amount-checked), anything else is
     * ordinary business and allowed.
     */
    public static boolean interimAllowed(String action) {
        String a = action == null ? "" : action.trim().toLowerCase();
        return !(a.equals("government-change") || a.equals("govchange")
                || a.equals("amendment") || a.equals("constitution-amend"));
    }

    /** Treasury cap predicate: a spend is allowed only within the remaining daily cap. */
    public static boolean interimAllowed(String action, double amount, double spentToday, double dailyCap) {
        String a = action == null ? "" : action.trim().toLowerCase();
        if (a.equals("treasury-spend") || a.equals("withdraw") || a.equals("spend")) {
            return amount >= 0 && spentToday + amount <= dailyCap;
        }
        return interimAllowed(action);
    }

    public static double interimRemaining(double spentToday, double dailyCap) {
        return Math.max(0.0, dailyCap - Math.max(0.0, spentToday));
    }
}

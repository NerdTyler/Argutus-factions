package com.argutus.factions.logic;

/** Pure command-presence math (SPEC: leader ~+8%, officer ~+4%, hard cap ~+12%). No Bukkit types. */
public final class PresenceMath {
    private PresenceMath() {}
    public static double presenceBonus(boolean leaderPresent, int officersPresent, double leaderBonus, double officerBonus, double hardCap) {
        double b = (leaderPresent ? leaderBonus : 0) + Math.max(0, officersPresent) * officerBonus;
        // Diminishing returns past the first officer.
        if (officersPresent > 1) b = (leaderPresent ? leaderBonus : 0) + officerBonus + (officersPresent - 1) * officerBonus * 0.5;
        return Math.round(Math.max(0, Math.min(hardCap, b)) * 1000.0) / 1000.0;
    }
    public static double presenceBonus(boolean leaderPresent, int officersPresent) { return presenceBonus(leaderPresent, officersPresent, 0.08, 0.04, 0.12); }
    /** Party-flag form: a WarParty persists leader/officer presence as booleans (one officer flag = the first officer). */
    public static double presenceBonus(boolean leaderPresent, boolean officerPresent, double leaderBonus, double officerBonus, double hardCap) {
        return presenceBonus(leaderPresent, officerPresent ? 1 : 0, leaderBonus, officerBonus, hardCap);
    }
    public static double presenceBonus(boolean leaderPresent, boolean officerPresent) { return presenceBonus(leaderPresent, officerPresent, 0.08, 0.04, 0.12); }
    /** Retreat threshold (morale fraction at which a party retreats) by doctrine/government. */
    public static double retreatThreshold(String doctrineOrGov) {
        String g = doctrineOrGov == null ? "" : doctrineOrGov.trim().toLowerCase();
        return switch (g) {
            case "warband", "fascist" -> 0.15; // hold longer
            case "anarchist" -> 0.45;          // militia breaks early, by design
            default -> 0.30;
        };
    }
    public static boolean shouldRetreat(double morale, String doctrineOrGov, double presenceBonus) {
        return morale + presenceBonus < retreatThreshold(doctrineOrGov);
    }
    /** Presence improves retreat quality: fewer stragglers captured. */
    public static double stragglerCaptureShare(double baseShare, double presenceBonus) {
        return Math.round(Math.max(0, baseShare * (1.0 - presenceBonus * 2.0)) * 1000.0) / 1000.0;
    }
}

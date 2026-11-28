package com.argutus.factions.logic;

/** Pure muster / war-party math (SPEC addendum 2026-11-27: Muster, ROE, War Goals). No Bukkit types. */
public final class MusterMath {
    private MusterMath() {}
    public enum OrderType { DEFEND, PATROL, RAID, ESCORT, GARRISON_RELIEF }
    public enum Roe { WEAPONS_FREE, SOLDIERS_ONLY, CAPTURE_PREFERRED }

    /** War-party size cap: military size scaled by commander rank (Recruit commands nobody). */
    public static int partyCap(int enlistedTotal, MilitaryMath.Rank commanderRank, int baseCap, int perRankStep) {
        if (commanderRank == null) return 0;
        int byRank = baseCap + commanderRank.ordinal() * Math.max(0, perRankStep);
        return Math.max(0, Math.min(Math.max(0, enlistedTotal), byRank));
    }
    /** Peacetime parties are honor guards only. */
    public static int peacetimeCap(int warCap, int honorGuardCap) { return Math.max(0, Math.min(warCap, honorGuardCap)); }
    public static boolean partyLegal(int size, int enlistedTotal, MilitaryMath.Rank r, boolean atWar, int baseCap, int perRank, int honorCap) {
        int cap = partyCap(enlistedTotal, r, baseCap, perRank);
        if (!atWar) cap = peacetimeCap(cap, honorCap);
        return size >= 0 && size <= cap;
    }
    /** Expected defenders of a claim = posted soldiers there + posted guards baseline (real postings only). */
    public static int expectedDefenders(int postedSoldiers, int postedCitizenSoldiers) {
        return Math.max(0, postedSoldiers) + Math.max(0, postedCitizenSoldiers);
    }
    /** Iron Discipline tradition: garrison expected-defenders multiplier for holders (TraditionMath.effectSummary). */
    public static final double IRON_DISCIPLINE_DEFENDER_MULTIPLIER = 1.1;
    /** Expected defenders with the Iron Discipline tradition multiplier applied at the computation site. */
    public static double expectedDefendersScaled(int postedSoldiers, int postedCitizenSoldiers, boolean ironDiscipline) {
        double base = expectedDefenders(postedSoldiers, postedCitizenSoldiers);
        return ironDiscipline ? base * IRON_DISCIPLINE_DEFENDER_MULTIPLIER : base;
    }
    /** Morale: starts full, arrears and casualties drag it down, answered musters restore it. */
    public static double morale(double arrearsTotal, double dailyPayTotal, int casualties, int mustersAnswered, int mustersCalled) {
        double m = 1.0 - Math.min(0.5, dailyPayTotal <= 0 ? 0 : arrearsTotal / dailyPayTotal * 0.1) - Math.min(0.3, casualties * 0.02);
        if (mustersCalled > 0) m += 0.1 * ((double) mustersAnswered / mustersCalled - 0.5);
        return Math.round(Math.max(0, Math.min(1, m)) * 1000.0) / 1000.0;
    }
    /** ROE discipline: capture-preferred parties capture instead of killing at this share of defeats. */
    public static double captureShare(Roe roe) {
        return switch (roe) { case CAPTURE_PREFERRED -> 0.75; case SOLDIERS_ONLY -> 0.25; case WEAPONS_FREE -> 0.0; };
    }
    /** Civilian-harm risk by ROE (command responsibility input). */
    public static double civilianHarmRisk(Roe roe, double presenceBonus) {
        double base = switch (roe) { case WEAPONS_FREE -> 0.30; case SOLDIERS_ONLY -> 0.10; case CAPTURE_PREFERRED -> 0.05; };
        return Math.round(Math.max(0, base * (1.0 - presenceBonus)) * 1000.0) / 1000.0;
    }
    /** After-action report completeness: named fields present / total expected fields. */
    public static double reportCompleteness(int fieldsPresent, int fieldsExpected) {
        return fieldsExpected <= 0 ? 0 : Math.round(1000.0 * Math.max(0, Math.min(fieldsPresent, fieldsExpected)) / fieldsExpected) / 1000.0;
    }
}

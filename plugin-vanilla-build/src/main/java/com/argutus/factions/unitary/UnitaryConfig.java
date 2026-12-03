package com.argutus.factions.unitary;

import com.argutus.factions.model.Rank;

/**
 * SPEC §U1 §13 — the link:/invasion: config keys, READ AND HONOURED (fix wave,
 * audit S-A2: the first 1.6.12 build shipped these keys in config.yml but the
 * runtime never read them — every value was a hardcoded constant in
 * LinkProof/InvasionOps). Defaults are the brief's §13 defaults, identical to
 * the shipped config.yml values, so an unedited config changes nothing.
 *
 * Pure value holder (no Bukkit): UnitaryService fills it from the live config;
 * tests construct it directly. No key in §13 is vestigial — every field here is
 * consumed by a runtime path named in its comment.
 */
public final class UnitaryConfig {

    // link: (§8) — consumed by LinkProof.initiate/confirm via UnitaryService + FCommand link leg.
    public long linkCodeExpiryHours = 24;
    public int linkCodeMaxAttempts = 3;

    // invasion: (§12) — consumed by InvasionOps.checkDeclaration/declare/PresenceTracker/scoreForKill
    // via InvasionRuntime, the FCommand declare leg, the ArgutusFactions heartbeat and PoliticsEngine's rails gate.
    public long invasionNoticeHours = 24;
    public long invasionWindowHours = 4;
    public long invasionScheduleMaxDays = 7;
    public double invasionBond = 500;
    public int invasionDefendersRequired = 2;
    public Rank invasionDefenderMinRank = Rank.MEMBER;
    public long invasionPresenceCheckSeconds = 60;
    public long invasionPresenceGraceMinutes = 15;
    public int invasionTargetRadiusChunks = 3;
    public int invasionTargetKillScoreMultiplier = 2;
    public int invasionNpcDefendersRequired = 3;
    public int invasionMaxWindowsPerWarWeek = 2;
    public long invasionSameTargetGapHours = 72;

    public static UnitaryConfig defaults() { return new UnitaryConfig(); }

    public long linkExpiryMillis() { return linkCodeExpiryHours * 3600_000L; }
    public long invasionNoticeMillis() { return invasionNoticeHours * 3600_000L; }
    public long invasionWindowMillis() { return invasionWindowHours * 3600_000L; }
    public long invasionScheduleMaxMillis() { return invasionScheduleMaxDays * 24L * 3600_000L; }
    public long invasionGraceMillis() { return invasionPresenceGraceMinutes * 60_000L; }
    public long invasionSameTargetGapMillis() { return invasionSameTargetGapHours * 3600_000L; }

    /** The InvasionOps.Config view of these values (single source: this holder). */
    public InvasionOps.Config invasionOpsConfig() {
        InvasionOps.Config c = new InvasionOps.Config();
        c.noticeMillis = invasionNoticeMillis();
        c.windowMillis = invasionWindowMillis();
        c.scheduleMaxMillis = invasionScheduleMaxMillis();
        c.bond = invasionBond;
        c.defendersRequired = invasionDefendersRequired;
        c.defenderMinRank = invasionDefenderMinRank;
        c.graceMillis = invasionGraceMillis();
        c.killScoreMultiplier = invasionTargetKillScoreMultiplier;
        c.npcDefendersRequired = invasionNpcDefendersRequired;
        c.maxWindowsPerWarWeek = invasionMaxWindowsPerWarWeek;
        c.sameTargetGapMillis = invasionSameTargetGapMillis();
        c.targetRadiusChunks = invasionTargetRadiusChunks;
        return c;
    }
}

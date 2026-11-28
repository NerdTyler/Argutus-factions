package com.argutus.factions.model;

import com.argutus.factions.logic.MilitaryMath;
import java.util.UUID;

/**
 * One PLAYER enlistment record (Phase 9). Citizen soldiers are tracked by
 * ArgutusNPCs (citizen service is NPCs-tracked per SPEC); Factions owns the
 * ladder/pay/promotion math and exposes it via hook.MilitaryHook.
 */
public final class Soldier {
    public enum Status { ACTIVE, RESERVE, DISCHARGED }
    private final UUID player;
    private MilitaryMath.Rank rank;
    private Status status = Status.ACTIVE;
    private long enlistedAt;
    private int serviceDays, mustersAnswered, mustersCalled, battles, defenseEvents, trainingCycles, commendations;
    private double arrears;
    private int arrearsDays;
    private String postingKind = "";      // "" | GARRISON | PATROL
    private String postingTarget = "";    // claim key or route name
    private boolean royalGuard;
    private boolean pensionCredited;
    private String lastDemotionCause = "";
    private boolean promotionApprovalPending;
    private boolean musterAlertPending;
    private long termEndAt;               // Republic rotation term end (0 = none)

    public Soldier(UUID player, MilitaryMath.Rank rank, long enlistedAt) { this.player = player; this.rank = rank; this.enlistedAt = enlistedAt; }
    public UUID player() { return player; }
    public MilitaryMath.Rank rank() { return rank; } public void setRank(MilitaryMath.Rank v) { rank = v; }
    public Status status() { return status; } public void setStatus(Status v) { status = v; }
    public long enlistedAt() { return enlistedAt; } public void setEnlistedAt(long v) { enlistedAt = v; }
    public int serviceDays() { return serviceDays; } public void setServiceDays(int v) { serviceDays = v; }
    public int mustersAnswered() { return mustersAnswered; } public void setMustersAnswered(int v) { mustersAnswered = v; }
    public int mustersCalled() { return mustersCalled; } public void setMustersCalled(int v) { mustersCalled = v; }
    public int battles() { return battles; } public void setBattles(int v) { battles = v; }
    public int defenseEvents() { return defenseEvents; } public void setDefenseEvents(int v) { defenseEvents = v; }
    public int trainingCycles() { return trainingCycles; } public void setTrainingCycles(int v) { trainingCycles = v; }
    public int commendations() { return commendations; } public void setCommendations(int v) { commendations = v; }
    public double arrears() { return arrears; } public void setArrears(double v) { arrears = v; }
    public int arrearsDays() { return arrearsDays; } public void setArrearsDays(int v) { arrearsDays = v; }
    public String postingKind() { return postingKind; } public void setPostingKind(String v) { postingKind = v == null ? "" : v; }
    public String postingTarget() { return postingTarget; } public void setPostingTarget(String v) { postingTarget = v == null ? "" : v; }
    public boolean royalGuard() { return royalGuard; } public void setRoyalGuard(boolean v) { royalGuard = v; }
    public boolean pensionCredited() { return pensionCredited; } public void setPensionCredited(boolean v) { pensionCredited = v; }
    public String lastDemotionCause() { return lastDemotionCause; } public void setLastDemotionCause(String v) { lastDemotionCause = v == null ? "" : v; }
    public boolean promotionApprovalPending() { return promotionApprovalPending; } public void setPromotionApprovalPending(boolean v) { promotionApprovalPending = v; }
    public boolean musterAlertPending() { return musterAlertPending; } public void setMusterAlertPending(boolean v) { musterAlertPending = v; }
    public long termEndAt() { return termEndAt; } public void setTermEndAt(long v) { termEndAt = v; }
    public double score(String governmentId, int skillTotal) {
        return MilitaryMath.promotionScore(serviceDays, mustersAnswered, battles, defenseEvents, trainingCycles, commendations, skillTotal, governmentId);
    }
}

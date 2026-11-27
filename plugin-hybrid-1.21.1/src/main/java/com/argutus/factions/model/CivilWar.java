package com.argutus.factions.model;

import java.util.UUID;

/**
 * A live civil war between a loyalist faction and a rebel faction (SPEC:
 * Civil wars). 72 hours; holding the enemy home chunk for a cumulative
 * 60 minutes wins outright; otherwise the side holding more claims wins.
 */
public final class CivilWar {

    private final UUID id;
    private final UUID loyalistId;
    private final UUID rebelId;
    private final long endsAt;
    /** Cumulative millis each side has held the ENEMY home chunk (contested while a defender stands in it: paused, never reset). */
    private long loyalistHoldMillis;
    private long rebelHoldMillis;
    private boolean resolved;
    /** Settlement phase: after the war is decided, the loser has until settlementDeadline to pick exile/survive; default is amnesty. */
    private UUID winnerId;
    private UUID loserId;
    private long settlementDeadline;

    public CivilWar(UUID id, UUID loyalistId, UUID rebelId, long endsAt) {
        this.id = id;
        this.loyalistId = loyalistId;
        this.rebelId = rebelId;
        this.endsAt = endsAt;
    }

    public UUID id() { return id; }
    public UUID loyalistId() { return loyalistId; }
    public UUID rebelId() { return rebelId; }
    public long endsAt() { return endsAt; }
    public long loyalistHoldMillis() { return loyalistHoldMillis; }
    public void setLoyalistHoldMillis(long v) { this.loyalistHoldMillis = v; }
    public long rebelHoldMillis() { return rebelHoldMillis; }
    public void setRebelHoldMillis(long v) { this.rebelHoldMillis = v; }
    public boolean resolved() { return resolved; }
    public void setResolved(boolean v) { this.resolved = v; }
    public UUID winnerId() { return winnerId; }
    public void setWinnerId(UUID v) { this.winnerId = v; }
    public UUID loserId() { return loserId; }
    public void setLoserId(UUID v) { this.loserId = v; }
    public long settlementDeadline() { return settlementDeadline; }
    public void setSettlementDeadline(long v) { this.settlementDeadline = v; }
    public boolean inSettlement() { return winnerId != null && settlementDeadline > 0; }

    public boolean involves(UUID factionId) {
        return loyalistId.equals(factionId) || rebelId.equals(factionId);
    }

    public UUID otherSide(UUID factionId) {
        return loyalistId.equals(factionId) ? rebelId : loyalistId;
    }
}

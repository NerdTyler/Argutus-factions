package com.argutus.factions.model;

import com.argutus.factions.logic.MusterMath;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** A mustered war party + its dispatch order (Phase 9 order layer). Physical citizen movement is NPCs-side; this is the record NPCs consumes via hook.MilitaryHook. */
public final class WarParty {
    private final UUID id;
    private final UUID factionId;
    private final UUID issuer;            // command responsibility: the order-giver
    private final String issuerName;
    private MusterMath.OrderType order = MusterMath.OrderType.DEFEND;
    private MusterMath.Roe roe = MusterMath.Roe.SOLDIERS_ONLY;
    private String target = "";           // claim key / route / war-goal target
    private String fieldCommander = "";   // citizen officer name/id (NPCs-side entity), "" = player-led
    private final List<String> members = new ArrayList<>(); // soldier keys: player uuid strings or "citizen:<id>"
    private boolean leaderPresent, officerPresent;
    private long dispatchedAt;
    private String status = "ACTIVE";     // ACTIVE | RETURNED | ROUTED | DISBANDED

    public WarParty(UUID id, UUID factionId, UUID issuer, String issuerName, long dispatchedAt) {
        this.id = id; this.factionId = factionId; this.issuer = issuer; this.issuerName = issuerName; this.dispatchedAt = dispatchedAt;
    }
    public UUID id() { return id; } public UUID factionId() { return factionId; }
    public UUID issuer() { return issuer; } public String issuerName() { return issuerName; }
    public MusterMath.OrderType order() { return order; } public void setOrder(MusterMath.OrderType v) { order = v; }
    public MusterMath.Roe roe() { return roe; } public void setRoe(MusterMath.Roe v) { roe = v; }
    public String target() { return target; } public void setTarget(String v) { target = v == null ? "" : v; }
    public String fieldCommander() { return fieldCommander; } public void setFieldCommander(String v) { fieldCommander = v == null ? "" : v; }
    public List<String> members() { return members; }
    public boolean leaderPresent() { return leaderPresent; } public void setLeaderPresent(boolean v) { leaderPresent = v; }
    public boolean officerPresent() { return officerPresent; } public void setOfficerPresent(boolean v) { officerPresent = v; }
    public long dispatchedAt() { return dispatchedAt; } public void setDispatchedAt(long v) { dispatchedAt = v; }
    public String status() { return status; } public void setStatus(String v) { status = v; }
}

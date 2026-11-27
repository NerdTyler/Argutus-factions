package com.argutus.factions.model;

import java.util.UUID;

/**
 * A planted agent (SPEC Phase 3: Infiltrators). The agent is a real member of
 * the host faction; their true faction planted them. Each /f spy report filed
 * for the true faction raises Exposure; at 100% the host is told exactly who
 * the mole is. Hidden even from in-game admin lists.
 */
public final class Infiltrator {

    private final UUID agent;
    private final UUID trueFactionId;
    private final UUID hostFactionId;
    private final long plantedAt;
    private int exposure;

    public Infiltrator(UUID agent, UUID trueFactionId, UUID hostFactionId, long plantedAt) {
        this.agent = agent;
        this.trueFactionId = trueFactionId;
        this.hostFactionId = hostFactionId;
        this.plantedAt = plantedAt;
    }

    public UUID agent() { return agent; }
    public UUID trueFactionId() { return trueFactionId; }
    public UUID hostFactionId() { return hostFactionId; }
    public long plantedAt() { return plantedAt; }
    public int exposure() { return exposure; }
    public void setExposure(int v) { this.exposure = Math.max(0, Math.min(100, v)); }
}

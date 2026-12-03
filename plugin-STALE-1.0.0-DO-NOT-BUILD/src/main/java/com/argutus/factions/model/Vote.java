package com.argutus.factions.model;

import com.argutus.factions.logic.VoteMath;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** One active faction vote. Majority of votes cast decides (VoteMath). */
public final class Vote {

    public enum Type {
        TAX, WAR, GOVCHANGE, SPEND, ELECTION
    }

    private final UUID id;
    private final UUID factionId;
    private final Type type;
    private final UUID proposer;
    /** Meaning depends on type: TAX=new rate, WAR/GOVCHANGE=target id/name, SPEND=amount:recipientUuid, ELECTION=candidate uuid. */
    private final String payload;
    private final String description;
    private final long endsAt;
    private final Map<UUID, Boolean> ballots = new LinkedHashMap<>();
    private boolean resolved;

    public Vote(UUID id, UUID factionId, Type type, UUID proposer, String payload, String description, long endsAt) {
        this.id = id;
        this.factionId = factionId;
        this.type = type;
        this.proposer = proposer;
        this.payload = payload;
        this.description = description;
        this.endsAt = endsAt;
    }

    public UUID id() { return id; }
    public UUID factionId() { return factionId; }
    public Type type() { return type; }
    public UUID proposer() { return proposer; }
    public String payload() { return payload; }
    public String description() { return description; }
    public long endsAt() { return endsAt; }
    public Map<UUID, Boolean> ballots() { return ballots; }
    public boolean resolved() { return resolved; }
    public void setResolved(boolean resolved) { this.resolved = resolved; }

    public int yesCount() {
        int n = 0;
        for (boolean b : ballots.values()) {
            if (b) {
                n++;
            }
        }
        return n;
    }

    public int noCount() {
        return ballots.size() - yesCount();
    }

    public boolean passed() {
        return VoteMath.outcome(yesCount(), noCount());
    }

    public boolean expired(long now) {
        return now >= endsAt;
    }

    public boolean allVoted(int eligibleVoters) {
        return VoteMath.allVoted(ballots.size(), eligibleVoters);
    }
}

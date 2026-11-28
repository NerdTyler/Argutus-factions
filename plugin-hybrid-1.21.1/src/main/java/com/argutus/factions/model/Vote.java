package com.argutus.factions.model;

import com.argutus.factions.logic.VoteMath;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** One active faction vote. Majority of votes cast decides (VoteMath). */
public final class Vote {

    public enum Type {
        TAX, WAR, GOVCHANGE, SPEND, ELECTION,
        /** Phase 2: coup confidence vote on an active leader (payload = plotter uuid). */
        CONFIDENCE,
        /** Phase 3: Anarchist/Collective binding kick vote (payload = target member uuid). */
        KICK,
        /** v1.4.0: constitution amendment vote (payload = articleId + "|" + amendment text). */
        AMENDMENT,
        /** Phase 10: tradition take/replace vote (payload = "take:<tradId>" or "replace:<slot>:<tradId>"). */
        TRADITION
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
    /** Phase 2: when non-empty, only these members may cast ballots (council/board votes). */
    private final java.util.Set<UUID> eligibleVoters = new java.util.LinkedHashSet<>();
    /** Phase 2: yes-fraction required to pass (0.5 = simple majority of votes cast; 0.75 = Anarchist kicks). */
    private double requiredYesFraction = 0.5;

    public Vote(UUID id, UUID factionId, Type type, UUID proposer, String payload, String description, long endsAt) {
        this.id = id;
        this.factionId = factionId;
        this.type = type;
        this.proposer = proposer;
        this.payload = payload;
        this.description = description;
        this.endsAt = endsAt;
    }

    public java.util.Set<UUID> eligibleVoters() { return eligibleVoters; }
    public double requiredYesFraction() { return requiredYesFraction; }
    public void setRequiredYesFraction(double v) { this.requiredYesFraction = v; }

    public boolean canVote(UUID player) {
        return eligibleVoters.isEmpty() || eligibleVoters.contains(player);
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
        if (requiredYesFraction > 0.5) {
            return VoteMath.passedSupermajority(yesCount(), noCount(), requiredYesFraction);
        }
        return VoteMath.outcome(yesCount(), noCount());
    }

    public boolean expired(long now) {
        return now >= endsAt;
    }

    public boolean allVoted(int eligibleVoters) {
        return VoteMath.allVoted(ballots.size(), eligibleVoters);
    }
}

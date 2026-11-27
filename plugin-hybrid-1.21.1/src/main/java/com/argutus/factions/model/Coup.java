package com.argutus.factions.model;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * An active coup plot / revolt petition (SPEC: Coups). Supporters sign in
 * secret; thresholds are computed by logic.CoupMath at resolution time.
 */
public final class Coup {

    public enum Route {
        /** Officer+ gathers 40% secret support. */
        PALACE,
        /** Any member's petition at 60%. */
        POPULAR,
        /** Junta officer no-confidence at 30% of officers. */
        JUNTA_NOCONFIDENCE
    }

    public enum State {
        GATHERING,
        /** Threshold hit against an ACTIVE leader: a 24h confidence vote is running. */
        CONFIDENCE_VOTE,
        /** Popular revolt at threshold: the leader must step down, call a vote, or refuse (civil war). */
        AWAITING_LEADER,
        RESOLVED
    }

    private final UUID id;
    private final UUID factionId;
    private final UUID plotter;
    private final Route route;
    private final double bond;
    private final long startedAt;
    private final Set<UUID> supporters = new LinkedHashSet<>();
    private State state = State.GATHERING;
    /** Secrecy lost to counter-espionage (the plot continues, but everyone knows). */
    private boolean discovered;

    public Coup(UUID id, UUID factionId, UUID plotter, Route route, double bond, long startedAt) {
        this.id = id;
        this.factionId = factionId;
        this.plotter = plotter;
        this.route = route;
        this.bond = bond;
        this.startedAt = startedAt;
    }

    public UUID id() { return id; }
    public UUID factionId() { return factionId; }
    public UUID plotter() { return plotter; }
    public Route route() { return route; }
    public double bond() { return bond; }
    public long startedAt() { return startedAt; }
    public Set<UUID> supporters() { return supporters; }
    public State state() { return state; }
    public void setState(State state) { this.state = state; }
    public boolean discovered() { return discovered; }
    public void setDiscovered(boolean v) { this.discovered = v; }

    /** Signed support as a percentage of the given population (members, or officers for Junta NC). */
    public int supportPercent(int population) {
        if (population <= 0) {
            return 0;
        }
        return (int) Math.floor(100.0 * supporters.size() / population);
    }
}

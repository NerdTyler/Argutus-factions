package com.argutus.factions.unitary;

import com.argutus.factions.model.Rank;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.ToIntFunction;

/**
 * SPEC §U1 §12 — the invasion RUNTIME (fix wave, audit A-3: in the first
 * 1.6.12 build InvasionOps was a decision library with zero runtime callers —
 * no presence tracking, no rails gate, no kill scoring, no settlement, and
 * FactionEvents.invasionSettled was never fired).
 *
 * This class is the wired path, Bukkit-free so the runtime pins exercise it
 * directly; ArgutusFactions drives it from a scheduled heartbeat (the §13
 * invasion.presence-check-seconds cadence), PoliticsEngine asks it for the
 * rails gate before overclaim machinery runs, and MechanicsListener reports
 * kills to it. Every judgment loads the shared records FRESH (§5):
 *
 *  - presence is judged live at each evaluation: the defender roster is read
 *    from the defender's FRESH shared record, and only players online on the
 *    TARGET server count (the caller supplies the online map for ITS server —
 *    a player online elsewhere is simply absent from it);
 *  - the rails gate re-evaluates presence at the moment of the overclaim
 *    attempt, not from a cached heartbeat verdict;
 *  - grace state is a property of the OPERATION RECORD (fix wave 2, A-3):
 *    the grace deadline is persisted on the op the first time presence is
 *    observed lost, and every evaluation — this instance, the heartbeat's,
 *    or a fresh one after a restart — reads it from the record. The
 *    per-instance trackers hold no temporal state of their own, so the
 *    gate PoliticsEngine builds per attempt cannot restart the grace;
 *  - settlement runs at window close through the revision-checked store:
 *    settle() marks the outcome and either returns the bond or moves it
 *    HELD → FORFEIT-PENDING, then completeForfeit pays the defender exactly
 *    once (FORFEIT-PAID). reconcileForfeits() completes any transfer a crash
 *    left pending — safe to run at boot and on every heartbeat.
 */
public final class InvasionRuntime {

    /** Host callbacks (the plugin turns these into FactionEvents + faction announcements). */
    public interface Events {
        default void railsChanged(InvasionOps.Op op, boolean live, int defendersPresent) { }
        default void settled(InvasionOps.Op op, InvasionOps.Outcome outcome) { }
    }

    private final UnitaryService service;
    private final InvasionOps.Config cfg;
    private final Map<String, InvasionOps.PresenceTracker> trackers = new HashMap<>();
    private Events events = new Events() { };

    public InvasionRuntime(UnitaryService service) {
        this.service = service;
        this.cfg = service == null ? InvasionOps.Config.defaults() : service.invasionConfig();
    }

    public void setEvents(Events events) { this.events = events == null ? new Events() { } : events; }
    public InvasionOps.Config config() { return cfg; }

    private SharedRecordStore store() { return service == null ? null : service.store(); }
    public boolean active() { return service != null && service.enabled() && store() != null; }

    /** Every unsettled operation targeting THIS server, read fresh across all attacker records. */
    public List<InvasionOps.Op> opsTargetingThisServer() {
        List<InvasionOps.Op> out = new ArrayList<>();
        if (!active()) return out;
        for (UUID id : store().listIds()) {
            store().loadFresh(id).ifPresent(rec -> {
                for (InvasionOps.Op op : InvasionOps.decodeAll(rec)) {
                    if (!op.settled && service.serverId().equals(op.targetServer)) out.add(op);
                }
            });
        }
        return out;
    }

    /** Every unsettled operation in the store, read fresh (settlement is idempotent — either server may run it). */
    public List<InvasionOps.Op> allOpenOps() {
        List<InvasionOps.Op> out = new ArrayList<>();
        if (!active()) return out;
        for (UUID id : store().listIds()) {
            store().loadFresh(id).ifPresent(rec -> {
                for (InvasionOps.Op op : InvasionOps.decodeAll(rec)) {
                    if (!op.settled) out.add(op);
                }
            });
        }
        return out;
    }

    /** Live defender count for an op: FRESH defender roster × players online on the target server. */
    public int defendersPresent(InvasionOps.Op op, Map<UUID, String> onlineServerByPlayer) {
        var def = service.sharedRecordFresh(op.defenderId);
        if (def == null) return 0;
        Map<UUID, Rank> roster = new HashMap<>();
        def.members.forEach((uuid, row) -> roster.put(uuid, row.rank));
        return InvasionOps.countDefenders(roster, onlineServerByPlayer, op.targetServer, cfg.defenderMinRank);
    }

    public boolean isNpcDefender(InvasionOps.Op op) {
        var def = service.sharedRecordFresh(op.defenderId);
        return def != null && "NPC".equals(def.kind);
    }

    /**
     * Evaluate one op's rails NOW (fresh presence). The tracker is STATELESS
     * OVER THE OPERATION RECORD (fix wave 2, A-3): railsEverOpened and the
     * grace deadline live on the op, and any transition the evaluation makes
     * to them is persisted here through the revision-checked mutation — so
     * this runtime, the heartbeat's runtime, and a throwaway runtime built
     * for a single overclaim attempt all judge from the same record state
     * and agree. Fires railsChanged on a flip.
     * npcGuardCounter supplies embodied guard counts for NPC defenders
     * (null = no counter available: NPC rails never open — no offline raiding).
     */
    public boolean evaluateRails(InvasionOps.Op op, long now, Map<UUID, String> onlineServerByPlayer,
                                 ToIntFunction<InvasionOps.Op> npcGuardCounter) {
        InvasionOps.PresenceTracker tracker = trackers.computeIfAbsent(op.id, k -> {
            InvasionOps.PresenceTracker t = new InvasionOps.PresenceTracker(cfg);
            t.openedLawfully = op.railsEverOpened;
            return t;
        });
        boolean was = tracker.railsLive;
        boolean openedBefore = op.railsEverOpened;
        long graceBefore = op.graceEndsAt;
        boolean live;
        int present;
        if (isNpcDefender(op)) {
            present = npcGuardCounter == null ? 0 : npcGuardCounter.applyAsInt(op);
            live = tracker.evaluateNpc(op, now, present);
        } else {
            present = defendersPresent(op, onlineServerByPlayer);
            live = tracker.evaluate(op, now, present);
        }
        if (op.railsEverOpened != openedBefore || op.graceEndsAt != graceBefore) {
            // A shared fact changed on the record — the first lawful opening
            // (settlement's no-show test reads it), a grace deadline anchored
            // at the loss moment, or a deadline cleared by returning presence.
            // Persist it so every other judgement, on any runtime instance,
            // reads the same state.
            try {
                store().mutate(op.attackerId, rec -> {
                    InvasionOps.Op cur = decodeOp(rec, op.id);
                    if (cur == null || cur.settled) return null;
                    if (cur.railsEverOpened == op.railsEverOpened && cur.graceEndsAt == op.graceEndsAt) return null;
                    cur.railsEverOpened = op.railsEverOpened;
                    cur.graceEndsAt = op.graceEndsAt;
                    rec.invasions.put(cur.id, cur.encode());
                    return rec;
                });
            } catch (RuntimeException ignored) { }
        }
        if (live != was) events.railsChanged(op, live, present);
        return live;
    }

    /**
     * The overclaim rails gate (§12.4): if an invasion operation stands between
     * this attacker and this defender on THIS server, the attempt is judged
     * against the op's rails state FRESH — presence re-evaluated at the moment
     * of the attempt. Returns a refusal sentence, or null when no invasion
     * gate applies / the rails are live and the chunk is inside the target.
     */
    public String railsGate(UUID attackerId, UUID defenderId, String chunkKey, long now,
                            Map<UUID, String> onlineServerByPlayer,
                            ToIntFunction<InvasionOps.Op> npcGuardCounter) {
        if (!active()) return null;
        for (InvasionOps.Op op : allOpenOps()) {
            if (!op.attackerId.equals(attackerId) || !op.defenderId.equals(defenderId)) continue;
            if (!service.serverId().equals(op.targetServer)) continue;
            if (now < op.windowOpensAt) {
                return "The invasion window against that faction has not opened yet — nothing can be taken before "
                        + new java.util.Date(op.windowOpensAt) + " (24h public notice, JC-14).";
            }
            if (now >= op.windowClosesAt) {
                return "The invasion window against that faction has closed — nothing more can be taken under it.";
            }
            if (!InvasionOps.insideTarget(op, chunkKey)) {
                return "That chunk is outside the invasion's named target — the operation grants no reach beyond it.";
            }
            if (!evaluateRails(op, now, onlineServerByPlayer, npcGuardCounter)) {
                return "The invasion rails are CLOSED — fewer than " + cfg.defendersRequired
                        + " defenders of rank " + cfg.defenderMinRank.display()
                        + " or above stand on this server. Nothing can be taken from the undefended (JC-17).";
            }
            return null; // rails live, inside target: the shipped overclaim machinery runs
        }
        return null; // no operation stands between these factions here: ordinary war rules, as shipped
    }

    /**
     * Kill scoring (§12.4, JC-19): an in-window kill inside the target scores
     * ×multiplier into the OPERATION's ledger (both directions); anything else
     * leaves the op untouched (ordinary war scoring is the shipped machinery's).
     * Returns the points credited (0 when no op applies).
     */
    public double recordKill(UUID killerFactionId, UUID victimFactionId, String victimChunkKey, long now) {
        if (!active() || killerFactionId == null || victimFactionId == null) return 0;
        for (InvasionOps.Op op : allOpenOps()) {
            boolean killerAttacks = op.attackerId.equals(killerFactionId) && op.defenderId.equals(victimFactionId);
            boolean killerDefends = op.defenderId.equals(killerFactionId) && op.attackerId.equals(victimFactionId);
            if (!killerAttacks && !killerDefends) continue;
            if (!service.serverId().equals(op.targetServer)) continue;
            boolean inWindow = now >= op.windowOpensAt && now < op.windowClosesAt;
            if (!inWindow) continue;
            if (!InvasionOps.insideTarget(op, victimChunkKey)) continue;
            double points = InvasionOps.scoreForKill(true, true, cfg.killScoreMultiplier);
            try {
                store().mutate(op.attackerId, rec -> {
                    InvasionOps.Op cur = decodeOp(rec, op.id);
                    if (cur == null || cur.settled) return null;
                    if (killerAttacks) cur.attackerScore += points; else cur.defenderScore += points;
                    rec.invasions.put(cur.id, cur.encode());
                    return rec;
                });
            } catch (RuntimeException ignored) { return 0; }
            return points;
        }
        return 0;
    }

    /** An overclaim completed under live rails: the operation remembers the chunk (§12.5 win test). */
    public void recordChunkTaken(UUID attackerId, UUID defenderId) {
        if (!active()) return;
        for (InvasionOps.Op op : allOpenOps()) {
            if (op.attackerId.equals(attackerId) && op.defenderId.equals(defenderId)
                    && service.serverId().equals(op.targetServer)) {
                try {
                    store().mutate(op.attackerId, rec -> {
                        InvasionOps.Op cur = decodeOp(rec, op.id);
                        if (cur == null || cur.settled) return null;
                        cur.chunksTaken++;
                        rec.invasions.put(cur.id, cur.encode());
                        return rec;
                    });
                } catch (RuntimeException ignored) { }
                return;
            }
        }
    }

    /**
     * Heartbeat tick: evaluate rails for ops targeting this server, settle ops
     * whose windows have closed, and complete any pending forfeit. Settlement
     * fires the settled event exactly once — the settled flag flips inside the
     * revision-checked mutation, so a second tick (or the peer server) finds
     * nothing to do.
     */
    public void tick(long now, Map<UUID, String> onlineServerByPlayer,
                     ToIntFunction<InvasionOps.Op> npcGuardCounter) {
        if (!active()) return;
        for (InvasionOps.Op op : opsTargetingThisServer()) {
            if (now >= op.windowOpensAt && now < op.windowClosesAt) {
                evaluateRails(op, now, onlineServerByPlayer, npcGuardCounter);
            }
        }
        for (InvasionOps.Op op : allOpenOps()) {
            if (now >= op.windowClosesAt) settle(op.id);
        }
        reconcileForfeits();
    }

    /** Settle one operation at window close (§12.5). Returns the outcome, or null when already settled/absent. */
    public InvasionOps.Outcome settle(String opId) {
        if (!active()) return null;
        // Find the attacker's record (the op lives there, §3.1).
        UUID attackerId = null;
        for (UUID id : store().listIds()) {
            var rec = store().loadFresh(id).orElse(null);
            if (rec != null && rec.invasions.containsKey(opId)) { attackerId = id; break; }
        }
        if (attackerId == null) return null;
        InvasionOps.Outcome[] out = { null };
        InvasionOps.Op[] settledOp = { null };
        try {
            store().mutate(attackerId, rec -> {
                InvasionOps.Op cur = decodeOp(rec, opId);
                if (cur == null || cur.settled) return null;
                out[0] = InvasionOps.settle(cur, rec);
                settledOp[0] = cur;
                return rec;
            });
        } catch (RuntimeException ignored) { return null; }
        if (out[0] == null) return null;
        if (out[0] == InvasionOps.Outcome.LOSS) completeForfeitFor(settledOp[0]);
        events.settled(settledOp[0], out[0]);
        return out[0];
    }

    /** Complete every FORFEIT-PENDING transfer in the store (§14 reconciliation — boot + heartbeat safe). */
    public int reconcileForfeits() {
        if (!active()) return 0;
        int done = 0;
        for (UUID id : store().listIds()) {
            var rec = store().loadFresh(id).orElse(null);
            if (rec == null) continue;
            for (InvasionOps.Op op : InvasionOps.decodeAll(rec)) {
                if (op.bondState == InvasionOps.BondState.FORFEIT_PENDING && completeForfeitFor(op)) done++;
            }
        }
        return done;
    }

    /** Idempotency marker written on the DEFENDER's record in the same mutation as the forfeit credit. */
    public static final String FORFEIT_MARKER_PREFIX = "forfeit:";

    /**
     * Pay one pending forfeit to the defender EXACTLY ONCE (§12.5/§14), across
     * the two-record gap the spine cannot transact over:
     *   1. the defender is credited in its own revision-checked mutation,
     *      guarded by an idempotency marker (FORFEIT_MARKER_PREFIX + opId)
     *      written in the SAME mutation — a retry after a crash between the
     *      credit and the state flip sees the marker and does not re-credit;
     *   2. the op flips FORFEIT-PENDING → FORFEIT-PAID in the attacker's record.
     * A crash anywhere leaves a state reconciliation can finish without ever
     * paying twice: money is never minted by the chain.
     */
    public boolean completeForfeitFor(InvasionOps.Op op) {
        if (!active() || op == null || op.bondState != InvasionOps.BondState.FORFEIT_PENDING) return false;
        try {
            store().mutate(op.defenderId, rec -> {
                String marker = FORFEIT_MARKER_PREFIX + op.id;
                if (rec.beatResults.containsKey(marker)) return null; // already credited pre-crash
                rec.treasury += op.bond;
                rec.beatResults.put(marker, "PAID");
                return rec;
            });
        } catch (RuntimeException e) {
            return false; // defender record unavailable — stays FORFEIT-PENDING for the next reconciliation
        }
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                boolean[] flipped = { false };
                store().mutate(op.attackerId, rec -> {
                    InvasionOps.Op cur = decodeOp(rec, op.id);
                    if (cur == null) return null;
                    if (cur.bondState == InvasionOps.BondState.FORFEIT_PAID) { flipped[0] = true; return null; }
                    if (cur.bondState != InvasionOps.BondState.FORFEIT_PENDING) return null;
                    cur.bondState = InvasionOps.BondState.FORFEIT_PAID;
                    rec.invasions.put(cur.id, cur.encode());
                    flipped[0] = true;
                    return rec;
                });
                if (flipped[0]) return true;
            } catch (RuntimeException ignored) { }
        }
        return false;
    }

    static InvasionOps.Op decodeOp(SharedRecord rec, String opId) {
        String s = rec.invasions.get(opId);
        if (s == null) return null;
        try { return InvasionOps.Op.decode(s); } catch (RuntimeException e) { return null; }
    }
}

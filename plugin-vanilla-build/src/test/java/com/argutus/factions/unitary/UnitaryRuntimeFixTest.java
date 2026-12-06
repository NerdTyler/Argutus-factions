package com.argutus.factions.unitary;

import com.argutus.factions.model.Rank;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SPEC §U1 FIX WAVE (audit cross5, 2026-11-30) — RUNTIME pins for LARGE
 * A-1..A-4, S-A1..S-A3. These exercise the WIRED paths (DailyBeats,
 * InvasionRuntime, UnitaryService.writeThroughRecord / mayStructuralWrite —
 * the exact methods FactionManager, ArgutusFactions, PoliticsEngine,
 * MechanicsListener and FCommand call), not only the logic classes the first
 * build pinned. Source-wiring guards at the bottom pin the Bukkit call sites.
 */
class UnitaryRuntimeFixTest {

    private static final long T = 1_700_000_000_000L;

    private static UnitaryService svc(Path dir, String serverId) {
        var cfg = new org.bukkit.configuration.file.YamlConfiguration();
        cfg.set("unitary.server-id", serverId);
        cfg.set("unitary.shared-dir", dir.toString());
        return new UnitaryService(true, dir.toFile(), cfg, "1.6.12", Logger.getLogger("unitary-test"));
    }

    private static SharedRecord rec(String name, UUID leader, double treasury, String owner) {
        SharedRecord r = new SharedRecord(UUID.randomUUID());
        r.name = name;
        r.leader = leader;
        r.treasury = treasury;
        r.createdAt = T;
        r.createdServer = owner;
        r.ownerServer = owner;
        if (leader != null) r.members.put(leader, new SharedRecord.MemberRow(Rank.LEADER, T, 0));
        return r;
    }

    private static String source(String rel) throws Exception {
        Path p = Path.of("src/main/java/com/argutus/factions", rel);
        assertTrue(Files.exists(p), "missing source " + rel);
        return Files.readString(p);
    }

    // ------------------------------------------------------------- A-1 beats

    @Test void a1_upkeepBeatRunsExactlyOncePricedOnCombinedClaims(@TempDir Path dir) {
        UnitaryService vanilla = svc(dir, "vanilla");
        UnitaryService hybrid = svc(dir, "hybrid");
        SharedRecord r = rec("Argutus", UUID.randomUUID(), 1000.0, "vanilla");
        vanilla.store().writeNew(r);

        DailyBeats vBeats = new DailyBeats(vanilla);
        DailyBeats hBeats = new DailyBeats(hybrid);

        // Non-owner stands down WITHOUT claiming or charging.
        assertEquals(DailyBeats.UpkeepOutcome.NOT_OWNER, hBeats.runUpkeep(r.id, 30, 0, 1.0, "2026-11-30"));
        assertEquals(1000.0, vanilla.store().loadFresh(r.id).orElseThrow().treasury, 1e-9);

        // Owner runs it: 15 claims here + 15 on the peer = 30 combined ->
        // 20*2 + 10*5 = 90 (NOT two per-server 15-claim prices of 30 each = 60).
        assertEquals(DailyBeats.UpkeepOutcome.PAID, vBeats.runUpkeep(r.id, 30, 0, 1.0, "2026-11-30"));
        assertEquals(910.0, hybrid.store().loadFresh(r.id).orElseThrow().treasury, 1e-9);

        // A second daily pass (either engine) applies NOTHING again.
        assertEquals(DailyBeats.UpkeepOutcome.STOOD_DOWN, vBeats.runUpkeep(r.id, 30, 0, 1.0, "2026-11-30"));
        assertEquals(DailyBeats.UpkeepOutcome.NOT_OWNER, hBeats.runUpkeep(r.id, 30, 0, 1.0, "2026-11-30"));
        assertEquals(910.0, vanilla.store().loadFresh(r.id).orElseThrow().treasury, 1e-9);
        assertEquals("PAID", vBeats.upkeepResult(r.id, "2026-11-30"));

        // Next day the beat runs again (new stamp), exactly once more.
        assertEquals(DailyBeats.UpkeepOutcome.PAID, vBeats.runUpkeep(r.id, 30, 0, 1.0, "2026-12-01"));
        assertEquals(820.0, vanilla.store().loadFresh(r.id).orElseThrow().treasury, 1e-9);
    }

    @Test void a1_taxBeatClaimedOnceByOwnerOnly(@TempDir Path dir) {
        UnitaryService vanilla = svc(dir, "vanilla");
        UnitaryService hybrid = svc(dir, "hybrid");
        SharedRecord r = rec("Argutus", UUID.randomUUID(), 500.0, "hybrid"); // hybrid-owned
        vanilla.store().writeNew(r);
        assertEquals(DailyBeats.BeatOutcome.NOT_OWNER, new DailyBeats(vanilla).claimTax(r.id, "2026-W48"));
        assertEquals(DailyBeats.BeatOutcome.WON, new DailyBeats(hybrid).claimTax(r.id, "2026-W48"));
        assertEquals(DailyBeats.BeatOutcome.STOOD_DOWN, new DailyBeats(hybrid).claimTax(r.id, "2026-W48"));
        assertEquals(DailyBeats.BeatOutcome.WON, new DailyBeats(hybrid).claimTax(r.id, "2026-W49"));
    }

    // ------------------------------------------------- A-2 write-through integrity

    @Test void a2_bondReservationAndPeerDeltasSurviveStaleLocalSave(@TempDir Path dir) {
        UnitaryService vanilla = svc(dir, "vanilla");
        UnitaryService hybrid = svc(dir, "hybrid");
        UUID leader = UUID.randomUUID();
        SharedRecord atk = rec("Argutus", leader, 1000.0, "vanilla");
        SharedRecord def = rec("Enemy", UUID.randomUUID(), 300.0, "hybrid");
        vanilla.store().writeNew(atk);
        vanilla.store().writeNew(def);
        vanilla.establishBaseline(vanilla.store().loadFresh(atk.id).orElseThrow());

        // Judging path on the PEER: invasion declaration reserves the 500 bond
        // in the shared record only (the local faction never moves).
        hybrid.store().mutate(atk.id, r -> {
            InvasionOps.declare(r, def, "hybrid", "CLUSTER", "world:10:10", T + 25 * 3600_000L, T);
            return r;
        });
        SharedRecord afterBond = vanilla.store().loadFresh(atk.id).orElseThrow();
        assertEquals(500.0, afterBond.treasury, 1e-9);
        assertEquals(1, afterBond.invasions.size());

        // Ordinary save from the STALE local snapshot (treasury still 1000,
        // no invasion known locally; only the name was edited locally):
        SharedRecord staleLocal = vanilla.baselineOf(atk.id);
        staleLocal.name = "Argutus Renamed";
        vanilla.writeThroughRecord(staleLocal);

        SharedRecord fresh = vanilla.store().loadFresh(atk.id).orElseThrow();
        assertEquals(500.0, fresh.treasury, 1e-9, "bond reservation must survive a stale local save");
        assertEquals(1, fresh.invasions.size(), "the operation must survive a stale local save");
        InvasionOps.Op op = InvasionOps.decodeAll(fresh).get(0);
        assertEquals(InvasionOps.BondState.HELD, op.bondState);
        assertEquals("Argutus Renamed", fresh.name, "the field the save owned DID merge");

        // Peer treasury delta (+200 through the shared record) survives the
        // next local save; the local delta (+50 over baseline) applies on top.
        hybrid.store().mutate(atk.id, r -> { r.treasury += 200; return r; });
        SharedRecord local2 = vanilla.baselineOf(atk.id); // baseline is 500 post-merge
        local2.treasury = 550.0;
        vanilla.writeThroughRecord(local2);
        assertEquals(750.0, vanilla.store().loadFresh(atk.id).orElseThrow().treasury, 1e-9);

        // Peer roster add survives a local save that never saw the member.
        UUID joined = UUID.randomUUID();
        hybrid.store().mutate(atk.id, r -> {
            r.members.put(joined, new SharedRecord.MemberRow(Rank.MEMBER, T, 0));
            return r;
        });
        SharedRecord local3 = vanilla.baselineOf(atk.id);
        vanilla.writeThroughRecord(local3);
        assertTrue(vanilla.store().loadFresh(atk.id).orElseThrow().members.containsKey(joined),
                "a peer join must survive a local save");
    }

    // ------------------------------------------------------------- A-3 invasion runtime

    private record InvasionWorld(UnitaryService hybrid, SharedRecord atk, SharedRecord def,
                                 InvasionOps.Op op, UUID m1, UUID m2, UUID recruit) { }

    private InvasionWorld invasionWorld(Path dir) {
        UnitaryService hybrid = svc(dir, "hybrid");
        UUID atkLeader = UUID.randomUUID();
        UUID defLeader = UUID.randomUUID();
        SharedRecord atk = rec("Attackers", atkLeader, 1000.0, "vanilla");
        SharedRecord def = rec("Defenders", defLeader, 300.0, "hybrid");
        UUID m1 = UUID.randomUUID(), m2 = UUID.randomUUID(), recruit = UUID.randomUUID();
        def.members.put(m1, new SharedRecord.MemberRow(Rank.MEMBER, T, 0));
        def.members.put(m2, new SharedRecord.MemberRow(Rank.MEMBER, T, 0));
        def.members.put(recruit, new SharedRecord.MemberRow(Rank.RECRUIT, T, 0));
        hybrid.store().writeNew(atk);
        hybrid.store().writeNew(def);
        InvasionOps.Op[] opOut = new InvasionOps.Op[1];
        hybrid.store().mutate(atk.id, r -> {
            // Window already open (opened 1h ago, closes in 3h) — declared directly
            // through the same library call the command leg uses.
            opOut[0] = InvasionOps.declare(r, def, "hybrid", "CLUSTER", "world:10:10", T - 3600_000L, T - 25 * 3600_000L);
            return r;
        });
        return new InvasionWorld(hybrid, atk, def, opOut[0], m1, m2, recruit);
    }

    @Test void a3_declarationAuthorizationRankGate() {
        assertFalse(InvasionOps.mayDeclareWar(Rank.MEMBER));
        assertFalse(InvasionOps.mayDeclareWar(Rank.RECRUIT));
        assertFalse(InvasionOps.mayDeclareWar(null));
        assertTrue(InvasionOps.mayDeclareWar(Rank.OFFICER));
        assertTrue(InvasionOps.mayDeclareWar(Rank.LEADER));
        assertTrue(InvasionOps.WAR_AUTHORITY_REFUSAL.contains("leader or an officer"));
    }

    @Test void a3_bondReservedAtDeclarationAndOutOfSpendable(@TempDir Path dir) {
        InvasionWorld w = invasionWorld(dir);
        SharedRecord fresh = w.hybrid().store().loadFresh(w.atk().id).orElseThrow();
        // 1000 - 500 bond: the spendable figure a treasury gate reads fresh is 500.
        assertEquals(500.0, fresh.treasury, 1e-9);
        assertEquals(InvasionOps.BondState.HELD, InvasionOps.decodeAll(fresh).get(0).bondState);
    }

    @Test void a3_presenceGraceRailsGateLifecycle(@TempDir Path dir) {
        InvasionWorld w = invasionWorld(dir);
        InvasionRuntime rt = new InvasionRuntime(w.hybrid());
        long now = T;
        // Two Member+ on the TARGET server; the leader is online on the OTHER
        // server (does not count) and a recruit is present (does not count).
        Map<UUID, String> online = new HashMap<>();
        online.put(w.def().leader, "vanilla");
        online.put(w.m1(), "hybrid");
        online.put(w.m2(), "hybrid");
        online.put(w.recruit(), "hybrid");
        assertNull(rt.railsGate(w.atk().id, w.def().id, "world:10:10", now, online, null),
                "rails live with 2 Member+ on target: overclaim proceeds");

        // Presence lost (only one Member+ left): grace runs — rails still live.
        online.remove(w.m2());
        assertNull(rt.railsGate(w.atk().id, w.def().id, "world:10:10", now + 60_000, online, null),
                "15-minute grace keeps rails live after log-off");

        // Grace expires: rails closed, overclaim refused with the named sentence.
        String refusal = rt.railsGate(w.atk().id, w.def().id, "world:10:10", now + 16 * 60_000L, online, null);
        assertNotNull(refusal);
        assertTrue(refusal.contains("rails are CLOSED"), refusal);

        // Presence returns in-window: rails re-open.
        online.put(w.m2(), "hybrid");
        assertNull(rt.railsGate(w.atk().id, w.def().id, "world:10:10", now + 17 * 60_000L, online, null),
                "rails re-open when defenders return in-window");

        // Outside the named target the operation grants no reach.
        online.clear();
        online.put(w.m1(), "hybrid");
        online.put(w.m2(), "hybrid");
        assertNotNull(rt.railsGate(w.atk().id, w.def().id, "world:40:40", now, online, null));
    }

    // Fix wave 2 (A-3 re-audit): the grace deadline lives on the OPERATION
    // RECORD. PoliticsEngine constructs a THROWAWAY InvasionRuntime per
    // overclaim attempt — these pins drive the gate in exactly that shape
    // (a fresh runtime for every attempt) so a per-instance grace restart
    // cannot hide behind a shared tracker again.

    private Map<UUID, String> defendersOnline(InvasionWorld w) {
        Map<UUID, String> online = new HashMap<>();
        online.put(w.m1(), "hybrid");
        online.put(w.m2(), "hybrid");
        return online;
    }

    private InvasionOps.Op freshOp(InvasionWorld w) {
        return InvasionOps.decodeAll(w.hybrid().store().loadFresh(w.atk().id).orElseThrow()).get(0);
    }

    @Test void a3_graceDeadlineAnchoredOnRecordAcrossFreshRuntimeAttempts(@TempDir Path dir) {
        InvasionWorld w = invasionWorld(dir);
        long now = T;
        Map<UUID, String> online = defendersOnline(w);
        // Defenders present ⇒ rails open (fresh runtime, production shape).
        assertNull(new InvasionRuntime(w.hybrid()).railsGate(
                w.atk().id, w.def().id, "world:10:10", now, online, null));

        // Defenders leave. The first post-loss attempt (fresh instance) starts
        // the grace — anchored at the ORIGINAL loss moment, on the record.
        online.remove(w.m2());
        long loss = now + 60_000;
        assertNull(new InvasionRuntime(w.hybrid()).railsGate(
                w.atk().id, w.def().id, "world:10:10", loss, online, null),
                "attempt at the loss moment is inside the grace");
        assertEquals(loss + InvasionOps.GRACE_MILLIS, freshOp(w).graceEndsAt,
                "deadline persisted on the op record = loss + grace");

        // Attempt at +14 min (fresh instance): still in grace, deadline unmoved.
        assertNull(new InvasionRuntime(w.hybrid()).railsGate(
                w.atk().id, w.def().id, "world:10:10", loss + 14 * 60_000L, online, null),
                "attempt at +14 min is still inside the original grace");
        assertEquals(loss + InvasionOps.GRACE_MILLIS, freshOp(w).graceEndsAt,
                "the deadline must NOT move between attempts");

        // Attempt at +16 min (fresh instance): REFUSED — rails closed.
        String refusal = new InvasionRuntime(w.hybrid()).railsGate(
                w.atk().id, w.def().id, "world:10:10", loss + 16 * 60_000L, online, null);
        assertNotNull(refusal, "attempt at +16 min is past the record's grace deadline");
        assertTrue(refusal.contains("rails are CLOSED"), refusal);
    }

    @Test void a3_graceDeadlineSurvivesServerRestart(@TempDir Path dir) {
        InvasionWorld w = invasionWorld(dir);
        long now = T;
        Map<UUID, String> online = defendersOnline(w);
        assertNull(new InvasionRuntime(w.hybrid()).railsGate(
                w.atk().id, w.def().id, "world:10:10", now, online, null));
        online.remove(w.m2());
        long loss = now + 60_000;
        assertNull(new InvasionRuntime(w.hybrid()).railsGate(
                w.atk().id, w.def().id, "world:10:10", loss, online, null));
        assertEquals(loss + InvasionOps.GRACE_MILLIS, freshOp(w).graceEndsAt);

        // Server restart: a brand-new service AND runtime over the same shared
        // dir. After the persisted deadline the gate refuses immediately —
        // no fresh grace is seeded by the new instance.
        UnitaryService restarted = svc(dir, "hybrid");
        String refusal = new InvasionRuntime(restarted).railsGate(
                w.atk().id, w.def().id, "world:10:10", loss + InvasionOps.GRACE_MILLIS + 1, online, null);
        assertNotNull(refusal, "post-restart runtime reads the deadline from the record");
        assertTrue(refusal.contains("rails are CLOSED"), refusal);
        assertEquals(loss + InvasionOps.GRACE_MILLIS,
                InvasionOps.decodeAll(restarted.store().loadFresh(w.atk().id).orElseThrow()).get(0).graceEndsAt,
                "the refused judgement did not move the persisted deadline");
    }

    @Test void a3_presenceReturnClearsDeadlineAndSecondLossStartsNewGrace(@TempDir Path dir) {
        InvasionWorld w = invasionWorld(dir);
        long now = T;
        Map<UUID, String> online = defendersOnline(w);
        assertNull(new InvasionRuntime(w.hybrid()).railsGate(
                w.atk().id, w.def().id, "world:10:10", now, online, null));

        // First departure: grace anchored at the first loss.
        online.remove(w.m2());
        long loss1 = now + 60_000;
        assertNull(new InvasionRuntime(w.hybrid()).railsGate(
                w.atk().id, w.def().id, "world:10:10", loss1, online, null));
        assertEquals(loss1 + InvasionOps.GRACE_MILLIS, freshOp(w).graceEndsAt);

        // Presence returns before the deadline: deadline cleared, rails open.
        online.put(w.m2(), "hybrid");
        assertNull(new InvasionRuntime(w.hybrid()).railsGate(
                w.atk().id, w.def().id, "world:10:10", loss1 + 5 * 60_000L, online, null),
                "rails re-open when defenders return in-window (JC-18)");
        assertEquals(0L, freshOp(w).graceEndsAt, "returning presence clears the deadline on the record");

        // Second departure: a NEW full grace from the second loss, not the first.
        online.remove(w.m2());
        long loss2 = loss1 + 10 * 60_000L;
        assertNull(new InvasionRuntime(w.hybrid()).railsGate(
                w.atk().id, w.def().id, "world:10:10", loss2, online, null));
        assertEquals(loss2 + InvasionOps.GRACE_MILLIS, freshOp(w).graceEndsAt,
                "second loss anchors a fresh deadline at the second loss moment");
        assertNull(new InvasionRuntime(w.hybrid()).railsGate(
                w.atk().id, w.def().id, "world:10:10", loss2 + 14 * 60_000L, online, null),
                "second grace still live at +14 min from the second loss");
        String refusal = new InvasionRuntime(w.hybrid()).railsGate(
                w.atk().id, w.def().id, "world:10:10", loss2 + 16 * 60_000L, online, null);
        assertNotNull(refusal);
        assertTrue(refusal.contains("rails are CLOSED"), refusal);
    }

    @Test void a3_killScoringDoublesInWindowInTargetOnly(@TempDir Path dir) {
        InvasionWorld w = invasionWorld(dir);
        InvasionRuntime rt = new InvasionRuntime(w.hybrid());
        assertEquals(2.0, rt.recordKill(w.atk().id, w.def().id, "world:11:10", T), 1e-9);
        assertEquals(2.0, rt.recordKill(w.def().id, w.atk().id, "world:10:11", T), 1e-9);
        assertEquals(0.0, rt.recordKill(w.atk().id, w.def().id, "world:40:40", T), 1e-9); // outside target
        assertEquals(0.0, rt.recordKill(w.atk().id, w.def().id, "world:10:10", T - 2 * 3600_000L), 1e-9); // pre-window
        InvasionOps.Op op = InvasionOps.decodeAll(w.hybrid().store().loadFresh(w.atk().id).orElseThrow()).get(0);
        assertEquals(2.0, op.attackerScore, 1e-9);
        assertEquals(2.0, op.defenderScore, 1e-9);
    }

    @Test void a3_settlementForfeitExactlyOnceAcrossRestart(@TempDir Path dir) {
        InvasionWorld w = invasionWorld(dir);
        InvasionRuntime rt = new InvasionRuntime(w.hybrid());
        java.util.List<String> settledEvents = new java.util.ArrayList<>();
        rt.setEvents(new InvasionRuntime.Events() {
            @Override public void settled(InvasionOps.Op op, InvasionOps.Outcome outcome) {
                settledEvents.add(outcome.name());
            }
        });
        // No chunks, no score: a no-show LOSS. Window already closed by settle time.
        InvasionOps.Outcome out = rt.settle(w.op().id);
        assertEquals(InvasionOps.Outcome.LOSS, out);
        assertEquals(java.util.List.of("LOSS"), settledEvents, "invasionSettled fires exactly once");
        assertEquals(800.0, w.hybrid().store().loadFresh(w.def().id).orElseThrow().treasury, 1e-9,
                "defender paid the 500 forfeit exactly once");
        InvasionOps.Op op = InvasionOps.decodeAll(w.hybrid().store().loadFresh(w.atk().id).orElseThrow()).get(0);
        assertEquals(InvasionOps.BondState.FORFEIT_PAID, op.bondState);
        assertTrue(op.settled);

        // Restart: a fresh runtime over the same store reconciles nothing, pays nothing.
        InvasionRuntime rt2 = new InvasionRuntime(w.hybrid());
        assertEquals(0, rt2.reconcileForfeits());
        assertNull(rt2.settle(w.op().id));
        assertEquals(800.0, w.hybrid().store().loadFresh(w.def().id).orElseThrow().treasury, 1e-9);
    }

    @Test void a3_midChainCrashReconcilesExactlyOnce(@TempDir Path dir) {
        InvasionWorld w = invasionWorld(dir);
        // Crash mid-chain: settle() flipped the op to FORFEIT-PENDING and the
        // process died before the defender was credited.
        String[] encoded = new String[1];
        w.hybrid().store().mutate(w.atk().id, r -> {
            InvasionOps.Op cur = InvasionOps.decodeAll(r).get(0);
            InvasionOps.settle(cur, r); // library step: LOSS -> FORFEIT_PENDING
            encoded[0] = cur.encode();
            return r;
        });
        assertEquals(300.0, w.hybrid().store().loadFresh(w.def().id).orElseThrow().treasury, 1e-9);
        // Boot reconciliation (fresh runtime) completes it — once.
        InvasionRuntime rt = new InvasionRuntime(w.hybrid());
        assertEquals(1, rt.reconcileForfeits());
        assertEquals(800.0, w.hybrid().store().loadFresh(w.def().id).orElseThrow().treasury, 1e-9);
        assertEquals(0, rt.reconcileForfeits());
        assertEquals(800.0, w.hybrid().store().loadFresh(w.def().id).orElseThrow().treasury, 1e-9);
        InvasionOps.Op op = InvasionOps.decodeAll(w.hybrid().store().loadFresh(w.atk().id).orElseThrow()).get(0);
        assertEquals(InvasionOps.BondState.FORFEIT_PAID, op.bondState);
    }

    @Test void a3_winReturnsBondAndFiresSettled(@TempDir Path dir) {
        InvasionWorld w = invasionWorld(dir);
        InvasionRuntime rt = new InvasionRuntime(w.hybrid());
        rt.recordChunkTaken(w.atk().id, w.def().id);
        assertEquals(InvasionOps.Outcome.WIN, rt.settle(w.op().id));
        // Bond returns: attacker back to the pre-declaration 1000.
        assertEquals(1000.0, w.hybrid().store().loadFresh(w.atk().id).orElseThrow().treasury, 1e-9);
        assertEquals(300.0, w.hybrid().store().loadFresh(w.def().id).orElseThrow().treasury, 1e-9);
    }

    // ------------------------------------------------------------- A-4 owner gate

    @Test void a4_structuralGateRefusesAndFilesOnNonOwner(@TempDir Path dir) {
        UnitaryService vanilla = svc(dir, "vanilla");
        UnitaryService hybrid = svc(dir, "hybrid");
        SharedRecord r = rec("Argutus", UUID.randomUUID(), 1000.0, "vanilla");
        r.governmentId = "fascist";
        vanilla.store().writeNew(r);

        assertTrue(vanilla.mayStructuralWrite(r.id), "owner may write structurally");
        assertFalse(hybrid.mayStructuralWrite(r.id), "non-owner is gated");

        hybrid.fileStructuralRequest(r.id, "government-change", "government-change attempted on hybrid");
        SharedRecord fresh = vanilla.store().loadFresh(r.id).orElseThrow();
        assertEquals("fascist", fresh.governmentId, "the shared record was NOT structurally mutated");
        assertEquals(1000.0, fresh.treasury, 1e-9);
        assertTrue(fresh.structuralRequests.containsKey("government-change"),
                "the act was filed for the owner instead");
        assertTrue(fresh.structuralRequests.get("government-change").contains("hybrid"));
    }

    // ------------------------------------------- S-A1 shared-field completeness

    @Test void sA1_sharedRecordCarriesRemainingIdentityGovernmentFields() {
        SharedRecord r = rec("Argutus", UUID.randomUUID(), 42.0, "vanilla");
        r.taxRate = 0.22;
        r.doctrineId = "mercantile";
        r.govCooldownUntil = T + 111;
        r.doctrineCooldownUntil = T + 222;
        r.constitution = "encoded-constitution-blob";
        r.traditions = "warriors|0|FOUNDING|" + T;
        r.traditionsVisibility = "HIDDEN";
        r.compositionStatus = "ETHNOSTATE";
        r.compositionRace = "elf";
        r.compositionShare = 0.93;
        r.compositionDistinct = 2;
        r.militaryPosture = "NONE||0|12.5|3|1|2|false|" + T + "|40.0|true||1";
        SharedRecord back = SharedRecord.decode(r.encode());
        assertEquals(0.22, back.taxRate, 1e-9);
        assertEquals("mercantile", back.doctrineId);
        assertEquals(T + 111, back.govCooldownUntil);
        assertEquals(T + 222, back.doctrineCooldownUntil);
        assertEquals("encoded-constitution-blob", back.constitution);
        assertEquals(r.traditions, back.traditions);
        assertEquals("HIDDEN", back.traditionsVisibility);
        assertEquals("ETHNOSTATE", back.compositionStatus);
        assertEquals("elf", back.compositionRace);
        assertEquals(0.93, back.compositionShare, 1e-9);
        assertEquals(2, back.compositionDistinct);
        assertEquals(r.militaryPosture, back.militaryPosture);

        // The local-save suppression set covers every one of those categories.
        for (String k : new String[]{"name", "description", "title", "leader", "deputy", "tax-rate",
                "doctrine", "doctrine-cooldown-until", "gov-cooldown-until", "transition-until",
                "constitution", "traditions", "traditions-visibility", "composition-status",
                "composition-race", "composition-share", "composition-distinct", "military-posture",
                "treasury", "government", "members", "relations", "wars"}) {
            assertTrue(sharedKey(k), k + " must be a shared field");
        }
        for (String k : new String[]{"claims", "home", "claim-times", "fief-funds", "claim-lords"}) {
            assertFalse(sharedKey(k), k + " stays per-server physical");
        }
    }

    private static boolean sharedKey(String k) {
        try {
            var m = com.argutus.factions.store.FactionStore.class.getDeclaredMethod("isSharedFieldKey", String.class);
            m.setAccessible(true);
            return (boolean) m.invoke(null, k);
        } catch (Exception e) { throw new AssertionError(e); }
    }

    @Test void sA1_constitutionAndPostureCodecsRoundTrip() {
        var c = new com.argutus.factions.model.Constitution("fascist", "Charter",
                com.argutus.factions.model.Constitution.AdoptedVia.FOUNDING, T);
        c.amendments().add(new com.argutus.factions.model.Constitution.Amendment(
                "Article I", "Text with | pipes; and ~ tildes", "VOTE", T + 5));
        String blob = UnitaryService.encodeConstitution(c);
        var back = UnitaryService.decodeConstitution(blob);
        assertNotNull(back);
        assertEquals("fascist", back.government());
        assertEquals(1, back.amendments().size());
        assertEquals("Article I", back.amendments().get(0).article());
        assertEquals(T + 5, back.amendments().get(0).at());
        assertEquals("", UnitaryService.encodeConstitution(null));
        assertNull(UnitaryService.decodeConstitution(""));
    }

    // ------------------------------------------------- S-A2 config keys honoured

    @Test void sA2_configValuesDriveTheRuntime(@TempDir Path dir) throws Exception {
        var cfg = new org.bukkit.configuration.file.YamlConfiguration();
        cfg.set("unitary.server-id", "vanilla");
        cfg.set("unitary.shared-dir", dir.toString());
        cfg.set("link.code-expiry-hours", 48);
        cfg.set("link.code-max-attempts", 5);
        cfg.set("invasion.bond", 777.0);
        cfg.set("invasion.defenders-required", 3);
        cfg.set("invasion.presence-grace-minutes", 5);
        cfg.set("invasion.target-kill-score-multiplier", 3);
        UnitaryService s = new UnitaryService(true, dir.toFile(), cfg, "1.6.12", Logger.getLogger("t"));
        assertEquals(48, s.config().linkCodeExpiryHours);
        assertEquals(5, s.config().linkCodeMaxAttempts);
        assertEquals(777.0, s.invasionConfig().bond, 1e-9);
        assertEquals(3, s.invasionConfig().defendersRequired);
        assertEquals(5 * 60_000L, s.invasionConfig().graceMillis);
        assertEquals(3.0, InvasionOps.scoreForKill(true, true, s.invasionConfig().killScoreMultiplier), 1e-9);

        // Link expiry + attempts come from config, not constants.
        UUID leader = UUID.randomUUID();
        SharedRecord a = rec("Same", leader, 0, "vanilla");
        SharedRecord b = rec("Same", leader, 0, "hybrid");
        String code = LinkProof.initiate(a, b, "vanilla", T, s.config().linkExpiryMillis()).orElseThrow();
        assertEquals(T + 48 * 3600_000L, a.linkExpiresAt);
        for (int i = 0; i < 4; i++) {
            assertEquals(LinkProof.ConfirmResult.WRONG_CODE,
                    LinkProof.confirm(a, b, leader, "XXXXXXXX", T, s.config().linkCodeMaxAttempts));
        }
        assertEquals("LINK-PENDING", a.linkState, "4 wrong entries do not void a 5-attempt link");
        assertEquals(LinkProof.ConfirmResult.VOIDED_AFTER_ATTEMPTS,
                LinkProof.confirm(a, b, leader, "XXXXXXXX", T, s.config().linkCodeMaxAttempts));
        assertNotNull(code);
    }

    // ------------------------------------------- S-A3 link B-side leadership

    @Test void sA3_confirmAndDeclineBindTheBSideLeader() {
        UUID leader = UUID.randomUUID();
        UUID otherMember = UUID.randomUUID();
        SharedRecord a = rec("Same", leader, 0, "vanilla");
        SharedRecord b = rec("Same", leader, 0, "hybrid");
        b.members.put(otherMember, new SharedRecord.MemberRow(Rank.MEMBER, T, 0));
        String code = LinkProof.initiate(a, b, "vanilla", T).orElseThrow();

        // A Server-B member who learned the code cannot confirm: not B's leader.
        assertEquals(LinkProof.ConfirmResult.NOT_THE_LEADER,
                LinkProof.confirm(a, b, otherMember, code, T, 3));
        assertEquals("LINK-PENDING", a.linkState);
        // Nor decline it.
        assertFalse(LinkProof.mayDecline(b, otherMember));
        assertTrue(LinkProof.mayDecline(b, leader));
        // The leader both records name proves it.
        assertEquals(LinkProof.ConfirmResult.PROVEN, LinkProof.confirm(a, b, leader, code, T, 3));
    }

    // ------------------------------------------------------------- wiring guards

    @Test void wiring_beatsAreCalledByTheDailyEngine() throws Exception {
        String mgr = source("FactionManager.java");
        assertTrue(mgr.contains("DailyBeats"), "manager must run the unitary beat engine");
        assertTrue(mgr.contains("runUpkeep(f.id(), combined"), "upkeep beat priced on combined claims");
        assertTrue(mgr.contains("claimTax(f.id(), taxStamp)"), "tax beat claimed in-record");
        assertTrue(mgr.contains("combinedClaimCount(f, this)"), "combined count from the peer export");
    }

    @Test void wiring_invasionRuntimeIsDriven() throws Exception {
        String plugin = source("ArgutusFactions.java");
        assertTrue(plugin.contains("runTaskTimer(this, this::invasionTick"), "heartbeat scheduled");
        assertTrue(plugin.contains("reconcileForfeits()"), "boot reconciliation wired");
        assertTrue(plugin.contains("FactionEvents.invasionSettled"), "settlement event fired from the runtime callback");
        String politics = source("PoliticsEngine.java");
        assertTrue(politics.contains("railsGate"), "overclaim gated on fresh rails state");
        assertTrue(politics.contains("recordChunkTaken"), "overclaim under rails records the chunk");
        String mech = source("listener/MechanicsListener.java");
        assertTrue(mech.contains("recordKill"), "death path hooks invasion kill scoring");
        String store = source("store/FactionStore.java");
        assertTrue(store.contains("exportClaimCounts"), "claim counts exported on save for combined pricing");
    }

    @Test void wiring_declarationAuthorityAndStructuralGates() throws Exception {
        String cmd = source("command/FCommand.java");
        assertTrue(cmd.contains("InvasionOps.mayDeclareWar"), "declaration rank gate in the command leg");
        assertTrue(cmd.contains("WAR_AUTHORITY_REFUSAL"), "named refusal sentence used");
        assertTrue(cmd.contains("LinkProof.mayDecline"), "decline leader check in the command leg");
        assertTrue(cmd.contains("structuralGate(f, \"disband\")"), "disband leg surfaces the gate");
        String mgr = source("FactionManager.java");
        assertTrue(mgr.contains("structuralGate(f, \"disband\")"), "disband gated at the manager");
        assertTrue(mgr.contains("structuralGate(f, \"government-change\")"), "government execution gated at the manager");
        assertTrue(mgr.contains("structuralGate(f, \"constitution-amendment\")"), "constitution amendment gated");
        String svc = source("unitary/UnitaryService.java");
        assertTrue(svc.contains("mergeInto(cur, local, base)"), "write-through is the three-way field merge (A-2)");
    }

    // ------------------------------------------- 1.6.14 player-faction index

    @Test void wiring_applyToRebuildsPlayerFactionIndex() throws Exception {
        String svc = source("unitary/UnitaryService.java");
        assertTrue(svc.contains("manager.reindexFaction(f)"),
                "applyTo must rebuild the player->faction index after replacing the roster (1.6.14)");
        String mgr = source("FactionManager.java");
        assertTrue(mgr.contains("public void reindexFaction(Faction f)"),
                "manager exposes the index sync applyTo calls");
        assertTrue(mgr.contains("playerFaction.values().removeIf(f.id()::equals)"),
                "the sync drops stale entries for the faction before re-indexing its roster");
    }
}

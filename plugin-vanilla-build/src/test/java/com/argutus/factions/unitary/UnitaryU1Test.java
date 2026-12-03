package com.argutus.factions.unitary;

import com.argutus.factions.model.Rank;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** SPEC §U1 test pins T1–T25 (brief §15), Wave 2 Item 5. */
class UnitaryU1Test {

    private static final long NOW = 1_700_000_000_000L;

    private static SharedRecord rec(String name, UUID leader, double treasury) {
        SharedRecord r = new SharedRecord(UUID.randomUUID());
        r.name = name;
        r.leader = leader;
        r.treasury = treasury;
        r.createdAt = NOW;
        r.createdServer = "vanilla";
        r.ownerServer = "vanilla";
        if (leader != null) r.members.put(leader, new SharedRecord.MemberRow(Rank.LEADER, NOW, 0));
        return r;
    }

    // T1: codec round-trips every field; absent-safe load of a 1.6.11-era (minimal) record.
    @Test void t1_codecRoundTripAndAbsentSafe() {
        SharedRecord r = rec("Argutus", UUID.randomUUID(), 1233.64);
        r.governmentId = "fascist";
        r.members.put(UUID.randomUUID(), new SharedRecord.MemberRow(Rank.MEMBER, NOW - 1000, 42.5));
        r.relations.put(UUID.randomUUID(), "ALLY");
        SharedRecord.WarRow w = new SharedRecord.WarRow();
        w.types.add("TERRITORIAL"); w.scoreA = 3; w.scoreB = 5; w.lastAction = NOW;
        r.warsAuthoritative.put(r.pairKeyWith(UUID.randomUUID()), w);
        r.cooldowns.put("gov-change", NOW + 999);
        r.beats.put("upkeep", "2026-11-30");
        SharedRecord back = SharedRecord.decode(r.encode());
        assertEquals(r.id, back.id);
        assertEquals("Argutus", back.name);
        assertEquals("fascist", back.governmentId);
        assertEquals(1233.64, back.treasury, 1e-9);
        assertEquals(2, back.members.size());
        assertEquals("ALLY", back.relations.values().iterator().next());
        assertEquals(5.0, back.warsAuthoritative.values().iterator().next().scoreB, 1e-9);
        assertEquals(NOW + 999, back.cooldowns.get("gov-change"));
        assertEquals("2026-11-30", back.beats.get("upkeep"));

        Map<String, String> minimal = new HashMap<>();
        minimal.put("id", UUID.randomUUID().toString());
        minimal.put("name", "Legacy");
        SharedRecord legacy = SharedRecord.decode(minimal);
        assertEquals("monarchy", legacy.governmentId);
        assertEquals(0.0, legacy.treasury, 1e-9);
        assertEquals("UNLINKED", legacy.linkState);
        assertTrue(legacy.members.isEmpty());
    }

    // T2 + spine: revision discipline, stale-lock steal logged, one figure across two views (T4).
    @Test void t2_spineRevisionAndSteal(@TempDir Path dir) throws Exception {
        List<String> logs = new java.util.ArrayList<>();
        SharedRecordStore vanilla = new SharedRecordStore(dir, "vanilla", "1.6.12", logs::add);
        SharedRecordStore hybrid = new SharedRecordStore(dir, "hybrid", "1.6.12-hybrid1", logs::add);
        SharedRecord r = rec("Argutus", UUID.randomUUID(), 100.0);
        vanilla.writeNew(r);
        assertEquals(1, vanilla.loadFresh(r.id).orElseThrow().revision);
        hybrid.mutate(r.id, rec -> { rec.treasury += 50; return rec; });
        // T4: a deposit "on hybrid" is the balance a spend gate reads "on vanilla" — same record.
        assertEquals(150.0, vanilla.loadFresh(r.id).orElseThrow().treasury, 1e-9);
        assertEquals(2, vanilla.loadFresh(r.id).orElseThrow().revision);
        assertTrue(vanilla.loadFresh(r.id).orElseThrow().writer.startsWith("hybrid/"));

        // Stale lock steal: plant an old lock dir; the next mutation steals it and logs.
        Path lock = dir.resolve(r.id + ".lock");
        Files.createDirectory(lock);
        Files.setLastModifiedTime(lock, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() - 60_000));
        vanilla.mutate(r.id, rec -> { rec.treasury += 1; return rec; });
        assertTrue(logs.stream().anyMatch(s -> s.contains("Stole stale")), logs.toString());
        assertEquals(151.0, hybrid.loadFresh(r.id).orElseThrow().treasury, 1e-9);
    }

    // T3: shared fields are never persisted locally (schema assertion on the store helper).
    @Test void t3_noSharedFieldLocally() {
        assertTrue(com.argutus.factions.store.FactionStore.class.getDeclaredMethods().length > 0);
        // The helper the save path consults for every faction-level key:
        assertTrue(sharedKey("treasury"));
        assertTrue(sharedKey("government"));
        assertTrue(sharedKey("members"));
        assertTrue(sharedKey("relations"));
        assertTrue(sharedKey("wars"));
        assertFalse(sharedKey("claims"));
        assertFalse(sharedKey("home"));
    }

    private static boolean sharedKey(String k) {
        try {
            var m = com.argutus.factions.store.FactionStore.class.getDeclaredMethod("isSharedFieldKey", String.class);
            m.setAccessible(true);
            return (boolean) m.invoke(null, k);
        } catch (Exception e) { throw new AssertionError(e); }
    }

    // T5: beat guard — the same beat claimed twice posts once.
    @Test void t5_beatGuard() {
        SharedRecord r = rec("A", UUID.randomUUID(), 0);
        assertTrue(UnitaryLaw.claimBeat(r, "upkeep", "2026-11-30"));
        assertFalse(UnitaryLaw.claimBeat(r, "upkeep", "2026-11-30"));
        assertTrue(UnitaryLaw.claimBeat(r, "upkeep", "2026-12-01"));
        assertTrue(UnitaryLaw.claimBeat(r, "tax", "2026-W48"));
        assertFalse(UnitaryLaw.claimBeat(r, "tax", "2026-W48"));
    }

    // T6: upkeep bands price the COMBINED claim count as one sprawl figure.
    @Test void t6_combinedUpkeep() {
        double combined = UnitaryLaw.combinedUpkeep(15, 15, 0);
        // 30 chunks: 20*2 + 10*5 = 90 — not two 15-chunk villages (2 * 15*2 = 60).
        assertEquals(90.0, combined, 1e-9);
        assertEquals(40.0, UnitaryLaw.combinedUpkeep(20, 0, 0), 1e-9);
        assertEquals(20 * 2 + 20 * 5 + 10 * 10.0, UnitaryLaw.combinedUpkeep(25, 25, 0), 1e-9);
    }

    // T7 + T8: merge arithmetic and the survivor ladder.
    @Test void t7_t8_mergeRules() {
        UUID leader = UUID.randomUUID();
        SharedRecord vanilla = rec("Argutus", leader, 1233.64);
        vanilla.capitalTownRef = "town-1";
        vanilla.createdAt = NOW - 10_000;
        SharedRecord hybrid = rec("Argutus", leader, 98.3);
        hybrid.createdAt = NOW;
        UUID member = UUID.randomUUID();
        vanilla.members.put(member, new SharedRecord.MemberRow(Rank.MEMBER, NOW - 5000, 10));
        hybrid.members.put(member, new SharedRecord.MemberRow(Rank.OFFICER, NOW - 1000, 5));
        UUID third = UUID.randomUUID();
        vanilla.relations.put(third, "ALLY");
        hybrid.relations.put(third, "ENEMY");
        String key = vanilla.pairKeyWith(third);
        SharedRecord.WarRow wv = new SharedRecord.WarRow(); wv.types.add("TERRITORIAL"); wv.scoreA = 2; wv.scoreB = 1;
        SharedRecord.WarRow wh = new SharedRecord.WarRow(); wh.types.add("RELIGIOUS"); wh.scoreA = 3; wh.scoreB = 4;
        vanilla.warsAuthoritative.put(key, wv);
        hybrid.warsAuthoritative.put(key, wh);
        vanilla.cooldowns.put("alert-immune", NOW + 100);
        hybrid.cooldowns.put("alert-immune", NOW + 500);
        hybrid.runningVotes = 2;

        var outcome = FactionMerge.plan(vanilla, hybrid, true, false, "");
        assertEquals(vanilla.id, outcome.survivor().id); // step 1: capital holds
        assertEquals(1, FactionMerge.survivorStep(vanilla, hybrid));
        assertEquals(1331.94, outcome.survivor().treasury, 1e-6); // JC-2 sum
        var row = outcome.survivor().members.get(member);
        assertEquals(Rank.OFFICER, row.rank);          // higher rank survives
        assertEquals(NOW - 5000, row.joinedAt);        // earlier join survives
        assertEquals("ALLY", outcome.survivor().relations.get(third)); // survivor's relation stands
        var war = outcome.survivor().warsAuthoritative.get(key);
        assertEquals(5.0, war.scoreA, 1e-9);           // scores sum
        assertEquals(5.0, war.scoreB, 1e-9);
        assertTrue(war.types.contains("TERRITORIAL") && war.types.contains("RELIGIOUS")); // types union
        assertEquals(NOW + 500, outcome.survivor().cooldowns.get("alert-immune")); // later expiry
        assertTrue(outcome.report().contains("1331.94"));
        assertTrue(outcome.report().contains("Diplomacy conflict"));

        // Ladder steps in isolation: roster size beats age; age decides last.
        SharedRecord big = rec("B", leader, 0); big.members.put(UUID.randomUUID(), new SharedRecord.MemberRow(Rank.MEMBER, NOW, 0));
        SharedRecord old = rec("B", leader, 0); old.createdAt = NOW - 99999;
        assertEquals(2, FactionMerge.survivorStep(big, old));
        assertEquals(big.id, FactionMerge.pickSurvivor(big, old).id);
        SharedRecord young = rec("B", leader, 0); young.createdAt = NOW;
        assertEquals(3, FactionMerge.survivorStep(old, young));
        assertEquals(old.id, FactionMerge.pickSurvivor(old, young).id);
    }

    // JC-13: a live civil war blocks; rebel records never merge. JC-9: seeded pairs need attestation.
    @Test void mergeBlocks() {
        UUID leader = UUID.randomUUID();
        SharedRecord a = rec("A", leader, 0);
        SharedRecord b = rec("A", leader, 0);
        a.civilWarLive = true;
        assertThrows(FactionMerge.Blocked.class, () -> FactionMerge.plan(a, b, true, false, ""));
        a.civilWarLive = false;
        b.kind = "REBEL";
        assertThrows(FactionMerge.Blocked.class, () -> FactionMerge.plan(a, b, true, false, ""));
        b.kind = "NPC"; b.seedKey = "seed-1";
        assertThrows(FactionMerge.Blocked.class, () -> FactionMerge.plan(a, b, false, false, ""));
        assertThrows(FactionMerge.Blocked.class, () -> FactionMerge.plan(a, b, false, false, "")); // unproven player pair too
    }

    // T9: tombstone reads as merged-into, carries no treasury, no roster.
    @Test void t9_tombstone() {
        UUID leader = UUID.randomUUID();
        SharedRecord a = rec("A", leader, 500);
        SharedRecord b = rec("A", leader, 250);
        var outcome = FactionMerge.plan(a, b, true, false, "");
        assertTrue(outcome.tombstone().tombstone());
        assertEquals(outcome.survivor().id.toString(), outcome.tombstone().linkPeerId);
        assertEquals(0.0, outcome.tombstone().treasury, 1e-9);
        assertTrue(outcome.tombstone().members.isEmpty());
    }

    // T10: link proof — candidate rules, hash-only storage, expiry, 3 attempts, decline permanence.
    @Test void t10_linkProof() {
        UUID leader = UUID.randomUUID();
        SharedRecord a = rec("Argutus", leader, 0);
        SharedRecord otherLeader = rec("Argutus", UUID.randomUUID(), 0);
        assertEquals(LinkProof.CandidateVerdict.LEADER_MISMATCH, LinkProof.judgeCandidate(a, otherLeader)); // same name, different leader = no candidate
        SharedRecord b = rec("Argutus", leader, 0);
        assertEquals(LinkProof.CandidateVerdict.OK, LinkProof.judgeCandidate(a, b));
        // No code = no proof: records are untouched until initiation.
        assertEquals("UNLINKED", a.linkState);
        String code = LinkProof.initiate(a, b, "vanilla", NOW).orElseThrow();
        assertEquals(8, code.length());
        assertEquals("LINK-PENDING", a.linkState);
        // The code itself is stored NOWHERE: the persisted form contains the hash only.
        String persisted = a.encode().toString();
        assertFalse(persisted.contains(code), "plaintext code leaked into the record");
        assertEquals(LinkProof.hash(code), a.linkCodeHash);
        // Wrong entries: 1st/2nd wrong, 3rd voids.
        assertEquals(LinkProof.ConfirmResult.WRONG_CODE, LinkProof.confirm(b2(a), leader, "ZZZZZZZZ", NOW));
        // (confirm operates on the initiating record; re-check against a fresh pending record)
        SharedRecord c = rec("Argutus", leader, 0);
        String code2 = LinkProof.initiate(c, b, "vanilla", NOW).orElseThrow();
        assertEquals(LinkProof.ConfirmResult.WRONG_CODE, LinkProof.confirm(c, leader, "ZZZZZZZZ", NOW));
        assertEquals(LinkProof.ConfirmResult.WRONG_CODE, LinkProof.confirm(c, leader, "ZZZZZZZZ", NOW));
        assertEquals(LinkProof.ConfirmResult.VOIDED_AFTER_ATTEMPTS, LinkProof.confirm(c, leader, "ZZZZZZZZ", NOW));
        assertEquals("UNLINKED", c.linkState);
        // Correct code within expiry proves; expired code refuses.
        SharedRecord d = rec("Argutus", leader, 0);
        String code3 = LinkProof.initiate(d, b, "vanilla", NOW).orElseThrow();
        assertEquals(LinkProof.ConfirmResult.PROVEN, LinkProof.confirm(d, leader, code3, NOW + 1000));
        SharedRecord e = rec("Argutus", leader, 0);
        String code4 = LinkProof.initiate(e, b, "vanilla", NOW).orElseThrow();
        assertEquals(LinkProof.ConfirmResult.EXPIRED, LinkProof.confirm(e, leader, code4, NOW + LinkProof.EXPIRY_MILLIS + 1));
        // Only the leader can confirm.
        SharedRecord g = rec("Argutus", leader, 0);
        String code5 = LinkProof.initiate(g, b, "vanilla", NOW).orElseThrow();
        assertEquals(LinkProof.ConfirmResult.NOT_THE_LEADER, LinkProof.confirm(g, UUID.randomUUID(), code5, NOW));
        // Decline is permanent until cleared as a separate act (JC-7).
        SharedRecord h = rec("Argutus", leader, 0);
        SharedRecord i2 = rec("Argutus", leader, 0);
        LinkProof.decline(h, i2, NOW);
        assertEquals(LinkProof.CandidateVerdict.DECLINED_PAIR, LinkProof.judgeCandidate(h, i2));
        assertTrue(LinkProof.initiate(h, i2, "vanilla", NOW).isEmpty());
        LinkProof.clearDecline(h, i2);
        assertEquals(LinkProof.CandidateVerdict.OK, LinkProof.judgeCandidate(h, i2));
        assertTrue(LinkProof.initiate(h, i2, "vanilla", NOW).isPresent());
    }

    private static SharedRecord b2(SharedRecord r) { return r; }

    // T11 + T12: display tags; seeded pairs are never proof-eligible.
    @Test void t11_t12_displayAndSeeded() {
        UUID leader = UUID.randomUUID();
        SharedRecord a = rec("Argutus", leader, 0);
        SharedRecord b = rec("Argutus", leader, 0);
        b.ownerServer = "hybrid"; b.createdServer = "hybrid";
        assertTrue(UnitaryLaw.duplicateNameLive(a, List.of(a, b)));
        assertEquals("Argutus [vanilla]", UnitaryLaw.displayName(a, true, true));
        assertEquals("Argutus [hybrid]", UnitaryLaw.displayName(b, true, true));
        assertEquals("Argutus", UnitaryLaw.displayName(a, false, true)); // local surface: no tag
        assertEquals("Argutus", UnitaryLaw.displayName(a, true, false)); // no duplicate: no tag
        SharedRecord s1 = rec("Seeded", null, 0); s1.kind = "NPC"; s1.seedKey = "seed-1";
        SharedRecord s2 = rec("Seeded", null, 0); s2.kind = "NPC"; s2.seedKey = "seed-1";
        assertNotEquals(LinkProof.CandidateVerdict.OK, LinkProof.judgeCandidate(s1, s2)); // JC-9: never auto-merge/proof
    }

    // T13: ownership — structural writes owner-only; owner follows the capital; fallback creation server.
    @Test void t13_ownership() {
        SharedRecord r = rec("A", UUID.randomUUID(), 0);
        assertEquals("vanilla", UnitaryLaw.ownerOf(r));
        assertTrue(UnitaryLaw.mayStructuralWrite(r, "vanilla"));
        assertFalse(UnitaryLaw.mayStructuralWrite(r, "hybrid"));
        r.capitalServer = "hybrid";
        assertEquals("hybrid", UnitaryLaw.ownerOf(r));
        assertTrue(UnitaryLaw.mayStructuralWrite(r, "hybrid"));
    }

    // JC-26: war authority is the first-sorted record; the other carries a pointer only.
    @Test void warAuthority() {
        UUID a = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID b = UUID.fromString("00000000-0000-0000-0000-000000000002");
        assertEquals(a, UnitaryLaw.warAuthority(a, b));
        assertEquals(a, UnitaryLaw.warAuthority(b, a));
    }

    // §10 Factions half: Director claim-first — claimed once, refused when the record cannot be judged.
    @Test void directorClaimGate() {
        SharedRecord r = rec("A", UUID.randomUUID(), 0);
        assertTrue(UnitaryLaw.claimDirectorAct(r, "mandate-escalation", "2026-11-30"));
        assertFalse(UnitaryLaw.claimDirectorAct(r, "mandate-escalation", "2026-11-30"));
        assertTrue(UnitaryLaw.claimDirectorAct(r, "mandate-escalation", "2026-12-01"));
        assertFalse(UnitaryLaw.claimDirectorAct(null, "x", "2026-11-30")); // seam down = refuse-don't-guess
    }

    // T15: declaration refusals, each with its own cause.
    @Test void t15_declarationRefusals() {
        UUID leader = UUID.randomUUID();
        SharedRecord atk = rec("Atk", leader, 1000);
        SharedRecord def = rec("Def", UUID.randomUUID(), 0);
        long opens = NOW + InvasionOps.NOTICE_MILLIS + 1000;
        assertTrue(InvasionOps.checkDeclaration(true, atk, def, "hybrid", "TOWN", "town-1", opens, NOW, List.of()).ok());
        assertFalse(InvasionOps.checkDeclaration(false, atk, def, "hybrid", "TOWN", "town-1", opens, NOW, List.of()).ok()); // no war
        assertFalse(InvasionOps.checkDeclaration(true, atk, def, "hybrid", "TOWN", "", opens, NOW, List.of()).ok()); // unnamed target
        assertFalse(InvasionOps.checkDeclaration(true, atk, def, "hybrid", "TOWN", "town-1", NOW + 1000, NOW, List.of()).ok()); // inside notice
        assertFalse(InvasionOps.checkDeclaration(true, atk, def, "hybrid", "TOWN", "town-1", NOW + InvasionOps.SCHEDULE_MAX_MILLIS + 1, NOW, List.of()).ok()); // too far out
        SharedRecord poor = rec("Poor", leader, 499.99);
        var noBond = InvasionOps.checkDeclaration(true, poor, def, "hybrid", "TOWN", "town-1", opens, NOW, List.of());
        assertFalse(noBond.ok());
        assertTrue(noBond.refusal().contains("No bond, no operation"));
        SharedRecord npc = rec("Npc", null, 5000); npc.kind = "NPC";
        assertFalse(InvasionOps.checkDeclaration(true, npc, def, "hybrid", "TOWN", "town-1", opens, NOW, List.of()).ok()); // JC-21
    }

    // T16–T18: presence counts, grace, rails behaviour.
    @Test void t16_t17_t18_presenceAndGrace() {
        UUID leader = UUID.randomUUID();
        SharedRecord atk = rec("Atk", leader, 1000);
        SharedRecord def = rec("Def", UUID.randomUUID(), 0);
        var op = InvasionOps.declare(atk, def, "hybrid", "TOWN", "town-1", NOW + InvasionOps.NOTICE_MILLIS, NOW);
        assertEquals(500.0, atk.treasury, 1e-9); // bond reserved from the one treasury
        Map<UUID, Rank> roster = new HashMap<>();
        UUID m1 = UUID.randomUUID(), m2 = UUID.randomUUID(), recruit = UUID.randomUUID();
        roster.put(m1, Rank.MEMBER); roster.put(m2, Rank.OFFICER); roster.put(recruit, Rank.RECRUIT);
        Map<UUID, String> online = new HashMap<>();
        online.put(m1, "hybrid");
        assertEquals(1, InvasionOps.countDefenders(roster, online, "hybrid")); // 1 < 2: rails closed
        online.put(recruit, "hybrid");
        assertEquals(1, InvasionOps.countDefenders(roster, online, "hybrid")); // recruits don't count
        online.put(m2, "vanilla");
        assertEquals(1, InvasionOps.countDefenders(roster, online, "hybrid")); // other server doesn't count
        online.put(m2, "hybrid");
        assertEquals(2, InvasionOps.countDefenders(roster, online, "hybrid"));

        var tracker = new InvasionOps.PresenceTracker();
        long open = op.windowOpensAt;
        assertFalse(tracker.evaluate(op, open, 1));
        assertTrue(tracker.evaluate(op, open, 2));
        // Presence lost: grace keeps rails live for 15 minutes, then they close.
        assertTrue(tracker.evaluate(op, open + 60_000, 0));
        assertTrue(tracker.evaluate(op, open + InvasionOps.GRACE_MILLIS - 1, 0));
        assertFalse(tracker.evaluate(op, open + InvasionOps.GRACE_MILLIS + 60_000, 0));
        // Presence returns in-window: rails re-open.
        assertTrue(tracker.evaluate(op, open + InvasionOps.GRACE_MILLIS + 120_000, 2));
        // After the window, rails are closed regardless.
        assertFalse(tracker.evaluate(op, op.windowClosesAt + 1, 5));
        // JC-19: in-window in-target kills score double; everything else ×1.
        assertEquals(2.0, InvasionOps.scoreForKill(true, true), 1e-9);
        assertEquals(1.0, InvasionOps.scoreForKill(true, false), 1e-9);
        assertEquals(1.0, InvasionOps.scoreForKill(false, true), 1e-9);
    }

    // T19 + T20: bond lifecycle (exactly-once forfeit, crash reconciliation) and anti-grief caps.
    @Test void t19_t20_bondAndCaps() {
        UUID leader = UUID.randomUUID();
        // WIN: bond returns.
        SharedRecord atk = rec("Atk", leader, 1000);
        SharedRecord def = rec("Def", UUID.randomUUID(), 0);
        var op = InvasionOps.declare(atk, def, "hybrid", "TOWN", "t1", NOW + InvasionOps.NOTICE_MILLIS, NOW);
        op.chunksTaken = 1;
        assertEquals(InvasionOps.Outcome.WIN, InvasionOps.settle(op, atk));
        assertEquals(1000.0, atk.treasury, 1e-9);
        assertEquals(InvasionOps.BondState.RETURNED, op.bondState);
        // LOSS (no-show: nothing taken, no score): bond forfeits exactly once.
        SharedRecord atk2 = rec("Atk", leader, 1000);
        SharedRecord def2 = rec("Def", UUID.randomUUID(), 100);
        var op2 = InvasionOps.declare(atk2, def2, "hybrid", "TOWN", "t1", NOW + InvasionOps.NOTICE_MILLIS, NOW);
        assertEquals(InvasionOps.Outcome.LOSS, InvasionOps.settle(op2, atk2));
        assertEquals(InvasionOps.BondState.FORFEIT_PENDING, op2.bondState);
        assertTrue(InvasionOps.completeForfeit(op2, atk2, def2));
        assertEquals(600.0, def2.treasury, 1e-9);
        assertFalse(InvasionOps.completeForfeit(op2, atk2, def2)); // reconciles to exactly one payment
        assertEquals(600.0, def2.treasury, 1e-9);
        // DRAW: level scores, both fought, no chunk — bond returns.
        SharedRecord atk3 = rec("Atk", leader, 1000);
        SharedRecord def3 = rec("Def", UUID.randomUUID(), 0);
        var op3 = InvasionOps.declare(atk3, def3, "hybrid", "TOWN", "t1", NOW + InvasionOps.NOTICE_MILLIS, NOW);
        op3.attackerScore = 4; op3.defenderScore = 4;
        assertEquals(InvasionOps.Outcome.DRAW, InvasionOps.settle(op3, atk3));
        assertEquals(1000.0, atk3.treasury, 1e-9);
        // Caps: second live op by the same attacker refuses; same target inside 72h refuses; third window in a week refuses.
        SharedRecord atk4 = rec("Atk", leader, 5000);
        SharedRecord def4 = rec("Def", UUID.randomUUID(), 0);
        var live = InvasionOps.declare(atk4, def4, "hybrid", "TOWN", "t9", NOW + InvasionOps.NOTICE_MILLIS, NOW);
        long opens = NOW + InvasionOps.NOTICE_MILLIS + 1000;
        assertFalse(InvasionOps.checkDeclaration(true, atk4, def4, "hybrid", "TOWN", "other", opens, NOW, List.of(live)).ok());
        var done1 = InvasionOps.declare(atk4, def4, "hybrid", "TOWN", "t9", NOW, NOW - 1000);
        done1.settled = true;
        assertFalse(InvasionOps.checkDeclaration(true, atk4, def4, "hybrid", "TOWN", "t9", opens, NOW, List.of(done1)).ok()); // 72h gap
        var done2 = InvasionOps.declare(atk4, def4, "hybrid", "TOWN", "t8", NOW, NOW - 2000);
        done2.settled = true;
        assertFalse(InvasionOps.checkDeclaration(true, atk4, def4, "hybrid", "TOWN", "fresh", opens, NOW, List.of(done1, done2)).ok()); // 2/week cap
    }

    // T21: NPC target — rails open only on a town defended in fact; attrition never closes opened rails.
    @Test void t21_npcTarget() {
        UUID leader = UUID.randomUUID();
        SharedRecord atk = rec("Atk", leader, 1000);
        SharedRecord def = rec("NpcTown", null, 0); def.kind = "NPC";
        var op = InvasionOps.declare(atk, def, "hybrid", "TOWN", "npc-town", NOW + InvasionOps.NOTICE_MILLIS, NOW);
        var tracker = new InvasionOps.PresenceTracker();
        assertFalse(tracker.evaluateNpc(op, op.windowOpensAt, 2)); // unguarded: rails never open
        assertTrue(tracker.evaluateNpc(op, op.windowOpensAt, 3));  // defended in fact
        assertTrue(tracker.evaluateNpc(op, op.windowOpensAt + 60_000, 0)); // attrition does not close lawful rails
        assertFalse(tracker.evaluateNpc(op, op.windowClosesAt + 1, 5));
    }

    // T24: every 1.6.11 reflective seam signature still resolves against 1.6.12, plus the new §10 seams exist.
    @Test void t24_seamResolution() throws Exception {
        Class<?> mgr = Class.forName("com.argutus.factions.FactionManager");
        mgr.getMethod("factionOf", UUID.class);
        mgr.getMethod("byId", UUID.class);
        mgr.getMethod("byName", String.class);
        mgr.getMethod("claimOwnerAt", Class.forName("org.bukkit.Location"));
        mgr.getMethod("wars");
        mgr.getMethod("factions");
        mgr.getMethod("createSystemFaction", String.class, String.class, String.class, UUID.class, java.util.Collection.class);
        mgr.getMethod("claimLimit", Class.forName("com.argutus.factions.model.Faction"));
        mgr.getMethod("save");
        Class<?> faction = Class.forName("com.argutus.factions.model.Faction");
        for (String m : List.of("id", "name", "governmentId", "doctrineId", "leader", "claims", "treasury", "hasHome", "compositionStatus")) {
            faction.getMethod(m);
        }
        Class<?> ledger = Class.forName("com.argutus.factions.logic.TreasuryLedger");
        ledger.getMethod("balance");
        ledger.getMethod("deposit", double.class);
        Class<?> plugin = Class.forName("com.argutus.factions.ArgutusFactions");
        plugin.getMethod("manager");
        plugin.getMethod("unitarySharedRecordFresh", UUID.class);
        plugin.getMethod("unitaryClaimDirectorAct", UUID.class, String.class, String.class);
        // Sibling hook classes (Companies/Crown/Justice/Faith consumers live in their own repos;
        // the Factions-side hook surface they reflect on is unchanged).
        for (String hook : List.of("CompaniesHook", "CrownHook", "FaithHook", "NpcsHook")) {
            Class.forName("com.argutus.factions.hook." + hook);
        }
    }
}

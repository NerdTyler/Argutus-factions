package com.argutus.factions.unitary;

import com.argutus.factions.model.Rank;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * SPEC §U1 §7/§9 — the offline merge of two PROVEN-same records into the one
 * faction. Tooling only: {@link #plan} computes the survivor and the folded
 * record and prints the merge report BEFORE anything installs; execution is
 * the operator procedure of §7.2 (both servers stopped, backups first). This
 * class is never invoked on live data by the plugin at runtime.
 *
 * Rules: survivor ladder capital → more members → older created-at (JC-10);
 * treasuries SUM, no tax/cap/skim (JC-2); roster conflicts keep the higher
 * rank and the earlier joined-at (JC-3); diplomacy survivor-wins with
 * disagreements logged, never averaged, colliding wars merge with scores
 * summed and types unioned (JC-4); survivor's government/flavour stand whole,
 * the retiring record's transition dies with it, shared cooldowns/immunities
 * take the later expiry (JC-11); leadership is the confirming player by
 * construction, survivor's structure stands, retiring record's running votes
 * void (JC-12); a LIVE CIVIL WAR on either record BLOCKS the merge and rebel
 * records never merge (JC-13); seeded/NPC factions merge only under a recorded
 * admin attestation, never automatically (JC-9).
 */
public final class FactionMerge {

    private FactionMerge() { }

    public static final class Blocked extends RuntimeException {
        public Blocked(String reason) { super(reason); }
    }

    public record MergeOutcome(SharedRecord survivor, SharedRecord tombstone, String report) { }

    /** The tie-break step that decided the survivor: 1 capital, 2 roster size, 3 age. */
    public static int survivorStep(SharedRecord a, SharedRecord b) {
        boolean aCap = a.capitalTownRef != null && !a.capitalTownRef.isBlank();
        boolean bCap = b.capitalTownRef != null && !b.capitalTownRef.isBlank();
        if (aCap != bCap) return 1;
        if (a.members.size() != b.members.size()) return 2;
        return 3;
    }

    public static SharedRecord pickSurvivor(SharedRecord a, SharedRecord b) {
        int step = survivorStep(a, b);
        if (step == 1) {
            boolean aCap = a.capitalTownRef != null && !a.capitalTownRef.isBlank();
            return aCap ? a : b;
        }
        if (step == 2) return a.members.size() > b.members.size() ? a : b;
        return a.createdAt <= b.createdAt ? a : b; // older founding outranks the later echo
    }

    public static void assertMergeable(SharedRecord a, SharedRecord b, boolean provenSame, boolean adminAttestation) {
        if (a.id.equals(b.id)) throw new Blocked("A record cannot merge with itself");
        if (a.tombstone() || b.tombstone()) throw new Blocked("One record is already a tombstone (merged away)");
        if ("REBEL".equals(a.kind) || "REBEL".equals(b.kind)) throw new Blocked("Rebel records never merge (JC-13)");
        if (a.civilWarLive || b.civilWarLive) throw new Blocked("A live civil war on either record blocks the merge until it settles (JC-13)");
        boolean seeded = "NPC".equals(a.kind) || "NPC".equals(b.kind);
        if (seeded && !adminAttestation) throw new Blocked("Seeded/NPC factions never auto-merge; an operator merge needs a recorded admin attestation (JC-9)");
        if (!seeded && !provenSame) throw new Blocked("Sameness is not proven: name equality alone is never sufficient input (§8.1)");
    }

    /**
     * Fold {@code other} into {@code survivor} (both are working copies; the
     * caller persists via the offline procedure). Returns the report lines.
     */
    public static List<String> fold(SharedRecord survivor, SharedRecord other) {
        List<String> report = new ArrayList<>();
        double before = survivor.treasury, otherTreasury = other.treasury;
        survivor.treasury = before + otherTreasury; // JC-2: SUM, no tax/cap/skim
        report.add("Treasury: " + fmt(before) + " + " + fmt(otherTreasury) + " = " + fmt(survivor.treasury) + " (summed, JC-2)");
        // Realm fund (1.6.19): summed like the treasury, never dropped.
        double realmBefore = survivor.realmFund;
        survivor.realmFund = realmBefore + other.realmFund;
        report.add("Realm fund: " + fmt(realmBefore) + " + " + fmt(other.realmFund) + " = " + fmt(survivor.realmFund) + " (summed)");

        // Roster union (JC-3): higher rank survives, earlier joined-at survives, contributions sum.
        int conflicts = 0;
        for (var e : other.members.entrySet()) {
            SharedRecord.MemberRow cur = survivor.members.get(e.getKey());
            if (cur == null) {
                survivor.members.put(e.getKey(), new SharedRecord.MemberRow(e.getValue().rank, e.getValue().joinedAt, e.getValue().contribution));
            } else {
                conflicts++;
                Rank higher = cur.rank.level() >= e.getValue().rank.level() ? cur.rank : e.getValue().rank;
                cur.rank = higher;
                cur.joinedAt = Math.min(cur.joinedAt, e.getValue().joinedAt);
                cur.contribution += e.getValue().contribution;
            }
        }
        report.add("Roster: union of " + survivor.members.size() + " members; " + conflicts + " conflict(s) resolved higher-rank / earlier-join (JC-3)");

        // Trust (v1.6.16): union, like the roster — a merge never strips claim access.
        survivor.trusted.addAll(other.trusted);
        report.add("Trust: union - survivor now trusts " + survivor.trusted.size() + " outsider(s) with claim access");

        // Government/flavour: survivor's stand whole (JC-10/JC-11) — nothing copied.
        report.add("Government: survivor's stands whole — " + survivor.governmentId + " (retiring record's " + other.governmentId + " recorded here and gone)");
        // Retiring record's transition dies with it; survivor's transition is untouched (JC-11).
        report.add("Transitions: retiring record's transition (" + other.transitionUntil + ") dies with the record; survivor's stands");
        // Retiring record's running votes void; survivor's continue (JC-12).
        report.add("Votes: retiring record's " + other.runningVotes + " running vote(s) void; survivor's " + survivor.runningVotes + " continue (JC-12)");
        other.runningVotes = 0;

        // Diplomacy (JC-4): survivor's relation stands; disagreements logged, never averaged.
        for (var e : other.relations.entrySet()) {
            String mine = survivor.relations.get(e.getKey());
            if (mine == null) {
                survivor.relations.put(e.getKey(), e.getValue());
            } else if (!mine.equals(e.getValue())) {
                report.add("Diplomacy conflict vs " + e.getKey() + ": survivor's " + mine + " stands; retiring record's " + e.getValue() + " logged, never averaged (JC-4)");
            }
        }

        // Wars (JC-4 + JC-26): colliding pair keys merge — scores sum, types union; the merged
        // war lives in the first-sorted faction's record, so re-key authority honestly.
        for (var e : other.warsAuthoritative.entrySet()) {
            SharedRecord.WarRow cur = survivor.warsAuthoritative.get(e.getKey());
            if (cur == null) {
                survivor.warsAuthoritative.put(e.getKey(), e.getValue());
            } else {
                cur.scoreA += e.getValue().scoreA;
                cur.scoreB += e.getValue().scoreB;
                cur.types.addAll(e.getValue().types);
                cur.lastAction = Math.max(cur.lastAction, e.getValue().lastAction);
                report.add("War " + e.getKey() + ": scores summed, types unioned -> " + cur.types + " (JC-4)");
            }
        }
        survivor.warsIndex.addAll(other.warsIndex);

        // Cooldowns / immunities: later expiry (JC-11) — a merge never shortens a protection or a penalty.
        for (var e : other.cooldowns.entrySet()) {
            survivor.cooldowns.merge(e.getKey(), e.getValue(), Math::max);
        }
        survivor.lifetimeTaxCollected += other.lifetimeTaxCollected;

        survivor.revision = survivor.revision + other.revision + 1; // §7.2 step 7
        survivor.writer = "merge";
        survivor.linkState = "PROVEN";
        return report;
    }

    /** Plan a merge: validates, picks the survivor, folds COPIES, and renders the report. Installs NOTHING. */
    public static MergeOutcome plan(SharedRecord aIn, SharedRecord bIn, boolean provenSame, boolean adminAttestation, String attestationNote) {
        assertMergeable(aIn, bIn, provenSame, adminAttestation);
        SharedRecord a = copyOf(aIn), b = copyOf(bIn);
        SharedRecord survivor = pickSurvivor(a, b);
        SharedRecord retiring = survivor == a ? b : a;
        int step = survivorStep(a, b);
        List<String> lines = new ArrayList<>();
        lines.add("MERGE REPORT — pair " + a.id + " / " + b.id);
        lines.add("Survivor: " + survivor.id + " (" + survivor.name + ") — decided at tie-break step " + step
                + " (1=holds a capital town, 2=more members, 3=older created-at; JC-10)");
        lines.add("Retiring: " + retiring.id + " (" + retiring.name + ")");
        if (adminAttestation) lines.add("Admin attestation (seeded/NPC pair, JC-9): " + attestationNote);
        lines.addAll(fold(survivor, retiring));
        lines.add("Physical re-keys (operator sweep, §7.2 step 6): retiring faction's claims on its home server re-key to "
                + survivor.id + "; towns pointing at " + retiring.id + " re-point via the NPCs re-point seam; "
                + "company tenancy / Crown / Justice / Faith references resolve by faction UUID through their hooks.");
        lines.add("Rollback note: unitary.enabled=false restores per-server behaviour ONLY before the first merge; "
                + "after this merge, rollback is restore-from-backup (§16).");
        SharedRecord tombstone = new SharedRecord(retiring.id);
        tombstone.linkState = "MERGED-INTO";
        tombstone.linkPeerId = survivor.id.toString();
        tombstone.name = retiring.name;
        tombstone.revision = retiring.revision;
        tombstone.writer = "merge";
        // Tombstone carries NO treasury, NO roster (§7.3) — fields stay at defaults by construction.
        lines.add("Tombstone: " + retiring.id + " -> MERGED-INTO:" + survivor.id + " (no treasury figure, no roster)");
        return new MergeOutcome(survivor, tombstone, String.join("\n", lines));
    }

    public static SharedRecord copyOf(SharedRecord r) {
        return SharedRecord.decode(r.encode());
    }

    private static String fmt(double v) { return String.format(java.util.Locale.ROOT, "%.2f", v); }
}

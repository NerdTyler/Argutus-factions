package com.argutus.factions.unitary;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.UUID;

/**
 * SPEC §U1 §7.2 — the offline merge tooling. Shape:
 *
 *   java ... MergeTool <sharedDir> <uuidA> <uuidB> [--attest "<operator note>"] [--install]
 *
 * Without --install it is a DRY RUN: it loads both shared records, verifies
 * the proof standard (a completed §8 link proof, or a recorded admin
 * attestation for a seeded/NPC pair), computes the merge and PRINTS THE
 * MERGE REPORT — survivor pick, tie-break step, treasury figures before and
 * after, roster/diplomacy conflicts, war folds, physical re-key counts to
 * sweep — and installs NOTHING. With --install (operator procedure only:
 * both servers stopped, backups already taken and verified) it writes the
 * survivor record and the tombstone, and prints the reference sweep list
 * (claims re-key on the retiring record's home server; NPCs town factionId
 * re-points via the NPCs 1.5.36 seam; Companies/Crown/Justice/Faith resolve
 * by faction UUID through their hooks).
 *
 * This tool was BUILT with 1.6.12 and deliberately NOT run against live data
 * in the build wave; the first real merge (Tyler's Argutus) runs under the
 * §7.2 operator checklist at deploy time.
 */
public final class MergeTool {

    private MergeTool() { }

    public record Result(boolean installed, String report) { }

    public static Result run(Path sharedDir, UUID a, UUID b, boolean adminAttestation,
                             String attestationNote, boolean install, PrintStream out) {
        SharedRecordStore store = new SharedRecordStore(sharedDir, "merge", "tool", s -> out.println("[merge] " + s));
        SharedRecord ra = store.loadFresh(a)
                .orElseThrow(() -> new IllegalStateException("No shared record for " + a + " — the merge refuses to start"));
        SharedRecord rb = store.loadFresh(b)
                .orElseThrow(() -> new IllegalStateException("No shared record for " + b + " — the merge refuses to start"));
        boolean proven = ("PROVEN".equals(ra.linkState) && b.toString().equals(ra.linkPeerId))
                || ("PROVEN".equals(rb.linkState) && a.toString().equals(rb.linkPeerId));
        var outcome = FactionMerge.plan(ra, rb, proven, adminAttestation, attestationNote);
        out.println(outcome.report());
        if (!install) {
            out.println("DRY RUN — nothing installed. Re-run with --install under the section 7.2 offline checklist to execute.");
            return new Result(false, outcome.report());
        }
        store.writeOffline(outcome.survivor());
        store.writeOffline(outcome.tombstone());
        out.println("INSTALLED: survivor " + outcome.survivor().id + " written; tombstone for " + outcome.tombstone().id + " written.");
        out.println("REFERENCE SWEEP (confirm each before starting servers):");
        out.println(" - claims on the retiring record's home server re-key to " + outcome.survivor().id);
        out.println(" - NPCs towns pointing at " + outcome.tombstone().id + " re-point via TownRepoint seam (NPCs 1.5.36)");
        out.println(" - Companies tenancy / Crown / Justice / Faith: resolve by faction UUID via hooks — verify no retiring id remains");
        out.println("Start the OWNER server first (" + UnitaryLaw.ownerOf(outcome.survivor()) + "), verify treasury/roster/wars read whole, then start the other server.");
        return new Result(true, outcome.report());
    }

    public static void main(String[] args) {
        if (args.length < 3) {
            System.out.println("Usage: MergeTool <sharedDir> <uuidA> <uuidB> [--attest \"<note>\"] [--install]");
            return;
        }
        boolean install = false;
        boolean attest = false;
        String note = "";
        for (int i = 3; i < args.length; i++) {
            if (args[i].equals("--install")) install = true;
            if (args[i].equals("--attest")) { attest = true; note = i + 1 < args.length ? args[i + 1] : "operator attestation"; }
        }
        run(Path.of(args[0]), UUID.fromString(args[1]), UUID.fromString(args[2]), attest, note, install, System.out);
    }
}

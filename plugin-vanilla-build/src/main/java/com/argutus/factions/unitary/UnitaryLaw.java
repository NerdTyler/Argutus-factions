package com.argutus.factions.unitary;

import com.argutus.factions.logic.UpkeepMath;

import java.util.List;
import java.util.UUID;

/**
 * SPEC §U1 — the standing rules that sit around the spine: ownership (JC-24),
 * the once-only daily beats with in-record stamps and combined-sprawl pricing
 * (JC-25), war-record authority (JC-26), same-name display (JC-8), and the
 * Factions half of the Director claim-first gate (§10).
 */
public final class UnitaryLaw {

    private UnitaryLaw() { }

    // ------------------------------------------------------------- ownership

    /** Owner server = the capital-holding server; fallback the creation server (JC-24). */
    public static String ownerOf(SharedRecord r) {
        if (r.capitalServer != null && !r.capitalServer.isBlank()) return r.capitalServer;
        return r.createdServer;
    }

    public static boolean isOwner(SharedRecord r, String serverId) {
        return ownerOf(r).equals(serverId);
    }

    /** Structural writes are owner-only; transactional writes are either-server under revision discipline (JC-24). */
    public static boolean mayStructuralWrite(SharedRecord r, String serverId) {
        return isOwner(r, serverId);
    }

    // ----------------------------------------------------------------- beats

    /**
     * Claim a beat (§6): returns true exactly once per (beat, stamp) — the
     * caller must run inside the store's revision-checked mutation, so two
     * servers racing the same beat serialize: one claims the stamp, the other
     * reloads, sees it, and stands down silently. A beat may never post twice.
     */
    public static boolean claimBeat(SharedRecord r, String beat, String stamp) {
        if (stamp.equals(r.beats.get(beat))) return false;
        r.beats.put(beat, stamp);
        return true;
    }

    /** Combined cross-server sprawl priced as ONE figure through the shipped progressive bands (JC-25). */
    public static double combinedUpkeep(int claimsHere, int claimsThere, int freeChunks) {
        int combined = Math.max(0, claimsHere) + Math.max(0, claimsThere);
        return UpkeepMath.dailyUpkeep(combined, freeChunks, 20, 2.0, 40, 5.0, 10.0);
    }

    // ------------------------------------------------------------------- war

    /** The authoritative war record lives in the first-sorted faction's record; the other carries an index pointer only (JC-26). */
    public static UUID warAuthority(UUID a, UUID b) {
        return a.toString().compareTo(b.toString()) <= 0 ? a : b;
    }

    public static boolean isWarAuthority(SharedRecord r, UUID other) {
        return warAuthority(r.id, other).equals(r.id);
    }

    // --------------------------------------------------------------- display

    /**
     * Same-name display (JC-8): cross-server surfaces suffix the home-server
     * tag when a live duplicate name exists; local surfaces never tag.
     */
    public static String displayName(SharedRecord r, boolean crossServerSurface, boolean duplicateNameLive) {
        if (crossServerSurface && duplicateNameLive) return r.name + " [" + ownerOf(r) + "]";
        return r.name;
    }

    public static boolean duplicateNameLive(SharedRecord mine, List<SharedRecord> all) {
        for (SharedRecord o : all) {
            if (!o.id.equals(mine.id) && !o.tombstone() && o.name.equalsIgnoreCase(mine.name)) return true;
        }
        return false;
    }

    // ------------------------------------------- Director claim-first (§10)

    /**
     * Factions half of the Director claim-first protocol: a faction-global
     * Director act must be CLAIMED in the shared record first (keyed by act +
     * day), judged against state loaded fresh. If the shared record cannot be
     * loaded, the act is refused — refuse-don't-guess. Returns true when this
     * caller won the claim and may execute the act exactly once.
     */
    public static boolean claimDirectorAct(SharedRecord freshOrNull, String actKey, String dayStamp) {
        if (freshOrNull == null) return false;
        String claimKey = actKey + "@" + dayStamp;
        if (freshOrNull.directorClaims.containsKey(claimKey)) return false;
        freshOrNull.directorClaims.put(claimKey, dayStamp);
        return true;
    }
}

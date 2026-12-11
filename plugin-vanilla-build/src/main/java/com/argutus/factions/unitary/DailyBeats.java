package com.argutus.factions.unitary;

import java.util.UUID;

/**
 * SPEC §U1 §6 — the daily/weekly beat engine, WIRED (fix wave, audit A-1: in
 * the first 1.6.12 build UnitaryLaw.claimBeat/combinedUpkeep had zero runtime
 * callers and the per-server engine ran upkeep/tax twice, priced per-server).
 *
 * One engine instance per server, over the ONE shared directory. For each
 * faction the engine:
 *   1. loads the record FRESH;
 *   2. stands down unless this server is the record's OWNER (§6: beats run
 *      owner-only) — a non-owner never even claims;
 *   3. claims the beat IN-RECORD via UnitaryLaw.claimBeat inside the store's
 *      revision-checked mutation — two servers racing serialize on the spine,
 *      exactly one wins the stamp, the loser reloads, sees it, stands down;
 *   4. for upkeep, prices sprawl from the COMBINED cross-server claim count
 *      through the shipped progressive bands (UnitaryLaw.combinedUpkeep) and
 *      posts the charge against the ONE treasury in the SAME mutation as the
 *      stamp, recording the outcome in beatResults so the stood-down server
 *      can run its physical consequences (grace / claim drops) from fact.
 *
 * Tax is claim-only here: the winning server's manager runs its shipped
 * collection body against the one roster (refreshed load-fresh first), and
 * the proceeds reach the shared treasury through the save delta-merge —
 * exactly once, because exactly one server holds the stamp.
 */
public final class DailyBeats {

    public enum UpkeepOutcome { PAID, UNPAID, STOOD_DOWN, NOT_OWNER, NO_RECORD }
    public enum BeatOutcome { WON, STOOD_DOWN, NOT_OWNER, NO_RECORD }

    private final UnitaryService service;

    public DailyBeats(UnitaryService service) { this.service = service; }

    /**
     * Run the daily upkeep beat for one faction.
     *
     * @param combinedClaims claims on BOTH servers (local + peer export, §6)
     * @param freeChunks     government free-chunk exemption (local live state)
     * @param multiplier     government/doctrine/composition upkeep multiplier (local live state)
     * @param stamp          today's stamp (yyyy-MM-dd)
     */
    public UpkeepOutcome runUpkeep(UUID factionId, int combinedClaims, int freeChunks,
                                   double multiplier, String stamp) {
        if (service == null || !service.enabled() || service.store() == null) return UpkeepOutcome.NO_RECORD;
        var freshOpt = service.fresh(factionId);
        if (freshOpt.isEmpty()) return UpkeepOutcome.NO_RECORD;
        if (!UnitaryLaw.isOwner(freshOpt.get(), service.serverId())) return UpkeepOutcome.NOT_OWNER;
        double upkeep = UnitaryLaw.combinedUpkeep(combinedClaims, 0, freeChunks) * Math.max(0.0, multiplier);
        UpkeepOutcome[] out = { UpkeepOutcome.STOOD_DOWN };
        try {
            service.store().mutate(factionId, rec -> {
                if (!UnitaryLaw.claimBeat(rec, "upkeep", stamp)) {
                    out[0] = UpkeepOutcome.STOOD_DOWN; // the other server (or an earlier tick) already ran it
                    return null; // no write — standing down is silent (§6)
                }
                if (upkeep <= 0) {
                    rec.beatResults.put("upkeep", stamp + ":PAID");
                    out[0] = UpkeepOutcome.PAID;
                    return rec;
                }
                if (rec.treasury >= upkeep) {
                    rec.treasury -= upkeep;
                    // 1.6.19 route all sinks: upkeep endows the realm
                    // public-works fund in the SAME mutation - the
                    // charge lands somewhere named, never vanishes.
                    rec.realmFund += upkeep;
                    rec.beatResults.put("upkeep", stamp + ":PAID");
                    out[0] = UpkeepOutcome.PAID;
                } else {
                    rec.beatResults.put("upkeep", stamp + ":UNPAID");
                    out[0] = UpkeepOutcome.UNPAID;
                }
                return rec;
            });
        } catch (RuntimeException e) {
            return UpkeepOutcome.STOOD_DOWN; // contention: the other server's beat stands; never double-post
        }
        return out[0];
    }

    /** Claim the weekly tax beat (stamp = yyyy-Www). WON = this server collects, exactly once. */
    public BeatOutcome claimTax(UUID factionId, String weekStamp) {
        return claimBeat(factionId, "tax", weekStamp);
    }

    /** Claim any named beat for this faction (owner-only, in-record stamp). */
    public BeatOutcome claimBeat(UUID factionId, String beat, String stamp) {
        if (service == null || !service.enabled() || service.store() == null) return BeatOutcome.NO_RECORD;
        var freshOpt = service.fresh(factionId);
        if (freshOpt.isEmpty()) return BeatOutcome.NO_RECORD;
        if (!UnitaryLaw.isOwner(freshOpt.get(), service.serverId())) return BeatOutcome.NOT_OWNER;
        boolean[] won = { false };
        try {
            service.store().mutate(factionId, rec -> {
                won[0] = UnitaryLaw.claimBeat(rec, beat, stamp);
                return won[0] ? rec : null;
            });
        } catch (RuntimeException e) {
            return BeatOutcome.STOOD_DOWN;
        }
        return won[0] ? BeatOutcome.WON : BeatOutcome.STOOD_DOWN;
    }

    /** The recorded upkeep outcome for a stamp, read fresh — the stood-down server's physical-consequence input. */
    public String upkeepResult(UUID factionId, String stamp) {
        var rec = service == null ? null : service.sharedRecordFresh(factionId);
        if (rec == null) return null;
        String v = rec.beatResults.get("upkeep");
        if (v == null || !v.startsWith(stamp + ":")) return null;
        return v.substring(stamp.length() + 1);
    }
}

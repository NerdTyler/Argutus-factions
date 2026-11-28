package com.argutus.factions.logic;

import java.util.Collection;
import java.util.UUID;

/**
 * Pure logic for the R15 first-refusal VETO seam (Crown SPEC section C12.4
 * right 3 / C12.7; Factions OWNS this seam, Crown CITES it).
 *
 * The veto is narrow by design: it refuses a claim ONLY when ALL of these
 * hold - the claim chunk is the chunk of a DISCOVERED structure, the
 * discovery sits inside an ACTIVELY chartered region, the holder's
 * first-refusal window is still running, the holder has not released the
 * veto, and the claimer is a THIRD PARTY (not the holder). Outside that
 * window and that door, charters block nothing.
 *
 * Claim identity reads through the SAME store the claim viewer uses:
 * claim keys are "world:cx:cz" chunk keys (logic.ClaimMap.Coord.key()).
 * No new claim state lives here.
 */
public final class ClaimVeto {

    private ClaimVeto() {}

    /**
     * One discovered structure under an active charter, as registered by
     * Crown through the Factions API (FactionManager.registerDiscovery).
     *
     * @param claimKey        chunk key of the discovered structure ("world:cx:cz")
     * @param holderFactionId the charter holder's faction (null for a personal charter held by a player)
     * @param holderPlayerId  the charter holder when personal (null for faction/company charters)
     * @param charterId       Crown's charter id (opaque to Factions)
     * @param windowEndsAt    first-refusal window expiry, epoch millis
     * @param charterActive   the charter is ACTIVE (not expired/voided/transferred-out)
     * @param released        the holder released the veto early
     */
    public record Discovery(String claimKey, UUID holderFactionId, UUID holderPlayerId,
                            String charterId, long windowEndsAt, boolean charterActive, boolean released) {
        public boolean windowRunning(long now) {
            return charterActive && !released && now <= windowEndsAt;
        }

        public boolean heldBy(UUID factionId, UUID playerId) {
            if (holderFactionId != null) return holderFactionId.equals(factionId);
            return holderPlayerId != null && holderPlayerId.equals(playerId);
        }
    }

    public enum Verdict { ALLOWED, VETOED }

    /** The blocking decision for one claim attempt. */
    public static Verdict evaluate(String claimKey, UUID claimerFactionId, UUID claimerPlayerId,
                                   Collection<Discovery> discoveries, long now) {
        if (claimKey == null || discoveries == null) return Verdict.ALLOWED;
        for (Discovery d : discoveries) {
            if (d == null || !claimKey.equals(d.claimKey())) continue;
            if (!d.windowRunning(now)) continue;
            if (d.heldBy(claimerFactionId, claimerPlayerId)) continue; // the holder claiming its own find
            return Verdict.VETOED;
        }
        return Verdict.ALLOWED;
    }

    /** The discovery (if any) currently vetoing this claim for this claimer - for messages/release. */
    public static Discovery activeVeto(String claimKey, UUID claimerFactionId, UUID claimerPlayerId,
                                       Collection<Discovery> discoveries, long now) {
        if (claimKey == null || discoveries == null) return null;
        for (Discovery d : discoveries) {
            if (d == null || !claimKey.equals(d.claimKey())) continue;
            if (d.windowRunning(now) && !d.heldBy(claimerFactionId, claimerPlayerId)) return d;
        }
        return null;
    }
}

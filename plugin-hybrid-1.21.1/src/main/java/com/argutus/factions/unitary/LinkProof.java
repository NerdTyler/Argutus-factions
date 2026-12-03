package com.argutus.factions.unitary;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

/**
 * SPEC §U1 §8 — identity proof for cross-server sameness (JC-5/6/7).
 * Same leader UUID is NECESSARY, never SUFFICIENT; name equality alone is
 * NEVER evidence. Sameness requires the leader's deliberate cross-server act:
 * an 8-character one-time code, hash-stored (the code itself is stored
 * NOWHERE), shown only to the initiating leader, entered on the other server,
 * 24h expiry, 3 failed attempts void the pending link. A decline is permanent
 * for the pair until the leader explicitly clears the marker and re-initiates
 * from zero (JC-7); nothing re-prompts unbidden.
 */
public final class LinkProof {

    public static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // no 0/O/1/I
    public static final int CODE_LENGTH = 8;
    public static final long EXPIRY_MILLIS = 24L * 3600_000L; // JC-6: 24h
    public static final int MAX_ATTEMPTS = 3;

    private static final SecureRandom RNG = new SecureRandom();

    private LinkProof() { }

    public enum CandidateVerdict { OK, NAME_MISMATCH, LEADER_MISMATCH, NO_LEADER, SEEDED_NOT_ELIGIBLE, REBEL_NOT_ELIGIBLE, DECLINED_PAIR }

    /** Candidate finding (§8.2 step 1): the ONLY place name is ever compared — case-insensitive, to find the candidate. */
    public static CandidateVerdict judgeCandidate(SharedRecord mine, SharedRecord other) {
        if (other == null) return CandidateVerdict.NAME_MISMATCH;
        if (mine.declinedPairId != null && mine.declinedPairId.equals(other.id.toString())) return CandidateVerdict.DECLINED_PAIR;
        if (other.declinedPairId != null && other.declinedPairId.equals(mine.id.toString())) return CandidateVerdict.DECLINED_PAIR;
        if (!mine.name.equalsIgnoreCase(other.name)) return CandidateVerdict.NAME_MISMATCH;
        if (mine.leader == null || other.leader == null) return CandidateVerdict.NO_LEADER;
        if (!mine.leader.equals(other.leader)) return CandidateVerdict.LEADER_MISMATCH;
        if ("NPC".equals(mine.kind) || "NPC".equals(other.kind)) return CandidateVerdict.SEEDED_NOT_ELIGIBLE; // JC-9
        if ("REBEL".equals(mine.kind) || "REBEL".equals(other.kind)) return CandidateVerdict.REBEL_NOT_ELIGIBLE; // JC-13
        return CandidateVerdict.OK;
    }

    public static String generateCode() {
        StringBuilder sb = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) sb.append(ALPHABET.charAt(RNG.nextInt(ALPHABET.length())));
        return sb.toString();
    }

    public static String hash(String code) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(code.trim().toUpperCase().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Initiate on Server A. Returns the plaintext code (shown ONLY to the
     * initiating leader; never persisted). Refuses for a declined pair until
     * the marker is cleared as a separate act (JC-7).
     */
    public static Optional<String> initiate(SharedRecord mine, SharedRecord candidate, String initiatingServer, long now) {
        return initiate(mine, candidate, initiatingServer, now, EXPIRY_MILLIS);
    }

    /** Initiate with the configured expiry (§13 link.code-expiry-hours, read by UnitaryService — audit S-A2). */
    public static Optional<String> initiate(SharedRecord mine, SharedRecord candidate, String initiatingServer,
                                            long now, long expiryMillis) {
        if (judgeCandidate(mine, candidate) != CandidateVerdict.OK) return Optional.empty();
        String code = generateCode();
        mine.linkState = "LINK-PENDING";
        mine.linkPeerId = candidate.id.toString();
        mine.linkCodeHash = hash(code);
        mine.linkExpiresAt = now + expiryMillis;
        mine.linkAttempts = 0;
        mine.linkInitiatingServer = initiatingServer;
        return Optional.of(code);
    }

    public enum ConfirmResult { PROVEN, NO_PENDING, EXPIRED, WRONG_CODE, VOIDED_AFTER_ATTEMPTS, NOT_THE_LEADER }

    /** Confirm on Server B: the entering player must be the leader both records name. Mutates the initiating record. */
    public static ConfirmResult confirm(SharedRecord initiating, UUID enteringPlayer, String enteredCode, long now) {
        return confirm(initiating, null, enteringPlayer, enteredCode, now, MAX_ATTEMPTS);
    }

    /**
     * Confirm with the B-side record in hand (fix wave, audit S-A3): the proof
     * binds leaders on BOTH records (JC-5/JC-6's construction) — the entering
     * player must be the leader named by the initiating record AND by the
     * Server-B candidate record. The first build checked only the initiating
     * record, so any member of the candidate faction who learned a code could
     * complete the proof.
     */
    public static ConfirmResult confirm(SharedRecord initiating, SharedRecord candidate, UUID enteringPlayer,
                                        String enteredCode, long now, int maxAttempts) {
        if (!"LINK-PENDING".equals(initiating.linkState) || initiating.linkCodeHash == null) return ConfirmResult.NO_PENDING;
        if (initiating.leader == null || !initiating.leader.equals(enteringPlayer)) return ConfirmResult.NOT_THE_LEADER;
        if (candidate != null && (candidate.leader == null || !candidate.leader.equals(enteringPlayer))) {
            return ConfirmResult.NOT_THE_LEADER;
        }
        if (now > initiating.linkExpiresAt) {
            clearPending(initiating);
            return ConfirmResult.EXPIRED;
        }
        if (hash(enteredCode).equals(initiating.linkCodeHash)) {
            initiating.linkState = "PROVEN";
            initiating.linkCodeHash = null;
            initiating.linkAttempts = 0;
            return ConfirmResult.PROVEN;
        }
        initiating.linkAttempts++;
        if (initiating.linkAttempts >= Math.max(1, maxAttempts)) {
            clearPending(initiating);
            return ConfirmResult.VOIDED_AFTER_ATTEMPTS;
        }
        return ConfirmResult.WRONG_CODE;
    }

    /**
     * May this player decline a pending link against the candidate record?
     * (Fix wave, audit S-A3: the decline leg performed NO leader check — any
     * member could veto a link.) The decline is the B-side leader's act, the
     * mirror of confirm: the actor must lead the Server-B record.
     */
    public static boolean mayDecline(SharedRecord candidate, UUID actor) {
        return candidate != null && actor != null && actor.equals(candidate.leader);
    }

    /** Decline on Server B (JC-7): writes the declined-pair marker on BOTH records; permanent until cleared. */
    public static void decline(SharedRecord a, SharedRecord b, long now) {
        a.declinedPairId = b.id.toString();
        a.declinedAt = now;
        b.declinedPairId = a.id.toString();
        b.declinedAt = now;
        if (a.linkPeerId != null && a.linkPeerId.equals(b.id.toString())) clearPending(a);
        if (b.linkPeerId != null && b.linkPeerId.equals(a.id.toString())) clearPending(b);
    }

    /** The separate, explicit reconsider act (JC-7): clears the marker so a fresh initiation from zero is possible. */
    public static void clearDecline(SharedRecord a, SharedRecord b) {
        if (a.declinedPairId != null && a.declinedPairId.equals(b.id.toString())) { a.declinedPairId = null; a.declinedAt = 0; }
        if (b.declinedPairId != null && b.declinedPairId.equals(a.id.toString())) { b.declinedPairId = null; b.declinedAt = 0; }
    }

    private static void clearPending(SharedRecord r) {
        if ("LINK-PENDING".equals(r.linkState)) r.linkState = "UNLINKED";
        r.linkCodeHash = null;
        r.linkExpiresAt = 0;
        r.linkAttempts = 0;
        r.linkPeerId = null;
        r.linkInitiatingServer = null;
    }

    /** §8.4 disclosure shown, in both legs, before any code entry. */
    public static final String DISCLOSURE =
            "These two factions will become ONE faction: one roster, one treasury (summed), one government. " +
            "Physical things — claims, towns, citizens — stay where they stand. " +
            "This is done offline by an operator with backups; nothing changes until then.";
}

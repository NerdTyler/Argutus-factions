package com.argutus.factions.unitary;

import com.argutus.factions.model.Rank;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * SPEC §U1 (Wave 2 Item 5): the ONE unitary faction record — identity, roster,
 * government, the single FACTION treasury, diplomacy, wars, invasions and
 * faction-global political clocks. Physical state (claims, towns, citizens,
 * TOWN treasuries) is NEVER here; it stays per-server (§3.3).
 *
 * Codec: a flat string map (one key per field, maps flattened with '|'
 * separators) so the record round-trips identically through the shared
 * directory file, the offline merge tooling and unit tests (pin T1).
 * Absent-safe: every field decodes with shipped defaults when missing, so a
 * 1.6.11-era record migrated forward is indistinguishable from a born-unitary
 * one.
 */
public final class SharedRecord {

    public static final class MemberRow {
        public Rank rank;
        public long joinedAt;
        public double contribution;
        public MemberRow(Rank rank, long joinedAt, double contribution) {
            this.rank = rank; this.joinedAt = joinedAt; this.contribution = contribution;
        }
    }

    public static final class WarRow {
        public final Set<String> types = new LinkedHashSet<>();
        public double scoreA;
        public double scoreB;
        public long lastAction;
        public String appliedTerms = "";
    }

    public UUID id;
    public long revision;
    public String writer = "";
    public String ownerServer = "";
    public String createdServer = "";
    public long createdAt;
    public String name = "";
    public String description = "";
    public String governmentId = "monarchy";
    public String titleStyle = "";
    public String doctrineId = "none";
    public double taxRate = 0.15;
    public UUID leader;              // nullable (Anarchist / NPC-led)
    public UUID deputy;
    public final Map<UUID, MemberRow> members = new LinkedHashMap<>();
    /** v1.6.16 TRUST: outsiders trusted with claim access — faction-global like the
     *  roster (NOT physical state), so it syncs in the shared record beside it. */
    public final Set<UUID> trusted = new LinkedHashSet<>();
    /** v1.6.17 GROUP TRUST: trusted faction / company ids - faction-global
     *  like per-player trust, synced beside it. Absent on old records = empty. */
    public final Set<UUID> trustedFactions = new LinkedHashSet<>();
    public final Set<UUID> trustedCompanies = new LinkedHashSet<>();
    public double treasury;
    /** v1.6.19 route-all-sinks: realm public-works/endowment fund,
     *  faction-global like the treasury; absent on old records = 0. */
    public double realmFund;
    /** Relation declared BY this faction toward another faction id. Initiator's entry governs (§3.2). */
    public final Map<UUID, String> relations = new LinkedHashMap<>();
    /** Wars for which THIS record is the authority (pair-key first-sorted id == this id, JC-26). */
    public final Map<String, WarRow> warsAuthoritative = new LinkedHashMap<>();
    /** Pair keys for which the OTHER belligerent's record is authoritative — pointer only, no state copy. */
    public final Set<String> warsIndex = new LinkedHashSet<>();
    /** Invasion operations declared BY this faction, opId -> encoded op (InvasionOps codec). */
    public final Map<String, String> invasions = new LinkedHashMap<>();
    /** Faction-global cooldowns / immunities: key -> expiry millis. Merge takes the later expiry (JC-11). */
    public final Map<String, Long> cooldowns = new LinkedHashMap<>();
    /** Daily/weekly beat stamps: beat name -> stamp (yyyy-MM-dd / yyyy-Www). §6 double-run guard. */
    public final Map<String, String> beats = new LinkedHashMap<>();
    /** Director claim-first stamps for faction-global acts (§10): act key -> stamp. */
    public final Map<String, String> directorClaims = new LinkedHashMap<>();
    public String kind = "PLAYER";   // PLAYER | NPC | REBEL
    public String seedKey;           // NPC-seeded only; diagnostic, never merge proof (JC-9)
    public String capitalServer;     // pointer to physical capital, nullable
    public String capitalTownRef;    // NPCs town id on capitalServer, nullable
    public boolean civilWarLive;
    public int runningVotes;
    public long transitionUntil;     // retiring record's transition dies in a merge (JC-11) — survivor's stands
    public double lifetimeTaxCollected;
    // ---- §U1 fix wave (audit S-A1): the remaining §3.1 identity/government fields.
    // These were local-only in the first 1.6.12 build and could fork across servers;
    // the shared record is now their single home, exactly like treasury/roster.
    public long govCooldownUntil;    // government-change cooldown (government state)
    public long doctrineCooldownUntil;
    /** Constitution blob (UnitaryService codec); "" = no constitution adopted. */
    public String constitution = "";
    /** Tradition slots blob: id|slot|via|acquiredAt joined by ';' (UnitaryService codec). */
    public String traditions = "";
    public String traditionsVisibility = "PUBLIC";
    public String compositionStatus = "FOUNDING";
    public String compositionRace;   // nullable
    public double compositionShare;
    public int compositionDistinct;
    /** Military posture blob (crisis/prestige/war record/muster/payroll — UnitaryService codec).
     *  Soldier postings stay per-world physical (§3.1); posture is the faction-global part. */
    public String militaryPosture = "";
    /** Beat outcomes for the server that stood down: beat name -> "stamp:PAID|UNPAID" (§6). */
    public final Map<String, String> beatResults = new LinkedHashMap<>();
    /** Structural acts FILED by the non-owner server (§4 fix wave A-4): act key -> "serverId@millis detail".
     *  Filing is the non-owner's whole move — the shared record itself is not structurally mutated. */
    public final Map<String, String> structuralRequests = new LinkedHashMap<>();

    // ---- link state (§8) ----
    public String linkState = "UNLINKED";  // UNLINKED | LINK-PENDING | PROVEN | MERGED-INTO
    public String linkPeerId;              // candidate / proven / survivor uuid as string
    public String linkCodeHash;            // SHA-256 hex; the code itself is stored NOWHERE (T10)
    public long linkExpiresAt;
    public int linkAttempts;
    public String linkInitiatingServer;
    public String declinedPairId;          // DECLINED-PAIR:<uuid> marker (JC-7)
    public long declinedAt;

    public SharedRecord(UUID id) { this.id = id; }

    public boolean tombstone() { return "MERGED-INTO".equals(linkState); }

    public String pairKeyWith(UUID other) {
        String a = id.toString(), b = other.toString();
        return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
    }

    // ------------------------------------------------------------------ codec

    public Map<String, String> encode() {
        Map<String, String> m = new TreeMap<>();
        m.put("id", id.toString());
        m.put("revision", Long.toString(revision));
        m.put("writer", writer);
        m.put("owner-server", ownerServer);
        m.put("created-server", createdServer);
        m.put("created-at", Long.toString(createdAt));
        m.put("name", name);
        m.put("description", description);
        m.put("government", governmentId);
        m.put("title-style", titleStyle);
        m.put("doctrine", doctrineId);
        m.put("tax-rate", Double.toString(taxRate));
        m.put("leader", leader == null ? "" : leader.toString());
        m.put("deputy", deputy == null ? "" : deputy.toString());
        m.put("treasury", Double.toString(treasury));
        m.put("realm-fund", Double.toString(realmFund));
        m.put("kind", kind);
        m.put("seed-key", seedKey == null ? "" : seedKey);
        m.put("capital-server", capitalServer == null ? "" : capitalServer);
        m.put("capital-town-ref", capitalTownRef == null ? "" : capitalTownRef);
        m.put("civil-war-live", Boolean.toString(civilWarLive));
        m.put("running-votes", Integer.toString(runningVotes));
        m.put("transition-until", Long.toString(transitionUntil));
        m.put("lifetime-tax", Double.toString(lifetimeTaxCollected));
        m.put("gov-cooldown-until", Long.toString(govCooldownUntil));
        m.put("doctrine-cooldown-until", Long.toString(doctrineCooldownUntil));
        m.put("constitution", constitution == null ? "" : constitution);
        m.put("traditions", traditions == null ? "" : traditions);
        m.put("traditions-visibility", traditionsVisibility == null ? "PUBLIC" : traditionsVisibility);
        m.put("composition-status", compositionStatus == null ? "FOUNDING" : compositionStatus);
        m.put("composition-race", compositionRace == null ? "" : compositionRace);
        m.put("composition-share", Double.toString(compositionShare));
        m.put("composition-distinct", Integer.toString(compositionDistinct));
        m.put("military-posture", militaryPosture == null ? "" : militaryPosture);
        m.put("link-state", linkState);
        m.put("link-peer", linkPeerId == null ? "" : linkPeerId);
        m.put("link-code-hash", linkCodeHash == null ? "" : linkCodeHash);
        m.put("link-expires-at", Long.toString(linkExpiresAt));
        m.put("link-attempts", Integer.toString(linkAttempts));
        m.put("link-initiating-server", linkInitiatingServer == null ? "" : linkInitiatingServer);
        m.put("declined-pair", declinedPairId == null ? "" : declinedPairId);
        m.put("declined-at", Long.toString(declinedAt));
        for (var e : members.entrySet()) {
            m.put("member." + e.getKey(), e.getValue().rank.name() + "|" + e.getValue().joinedAt + "|" + e.getValue().contribution);
        }
        for (UUID t : trusted) m.put("trusted." + t, "TRUST");
        for (UUID t : trustedFactions) m.put("trusted-faction." + t, "TRUST");
        for (UUID t : trustedCompanies) m.put("trusted-company." + t, "TRUST");
        for (var e : relations.entrySet()) m.put("relation." + e.getKey(), e.getValue());
        for (var e : warsAuthoritative.entrySet()) {
            WarRow w = e.getValue();
            m.put("war." + e.getKey(), String.join(",", w.types) + "|" + w.scoreA + "|" + w.scoreB + "|" + w.lastAction + "|" + w.appliedTerms);
        }
        for (String k : warsIndex) m.put("war-index." + k, "PTR");
        for (var e : invasions.entrySet()) m.put("invasion." + e.getKey(), e.getValue());
        for (var e : cooldowns.entrySet()) m.put("cooldown." + e.getKey(), Long.toString(e.getValue()));
        for (var e : beats.entrySet()) m.put("beat." + e.getKey(), e.getValue());
        for (var e : beatResults.entrySet()) m.put("beat-result." + e.getKey(), e.getValue());
        for (var e : structuralRequests.entrySet()) m.put("structural-request." + e.getKey(), e.getValue());
        for (var e : directorClaims.entrySet()) m.put("director-claim." + e.getKey(), e.getValue());
        return m;
    }

    public static SharedRecord decode(Map<String, String> m) {
        String idStr = m.get("id");
        if (idStr == null || idStr.isBlank()) throw new IllegalArgumentException("shared record has no id");
        SharedRecord r = new SharedRecord(UUID.fromString(idStr));
        r.revision = parseLong(m.get("revision"), 0);
        r.writer = m.getOrDefault("writer", "");
        r.ownerServer = m.getOrDefault("owner-server", "");
        r.createdServer = m.getOrDefault("created-server", "");
        r.createdAt = parseLong(m.get("created-at"), 0);
        r.name = m.getOrDefault("name", "");
        r.description = m.getOrDefault("description", "");
        r.governmentId = m.getOrDefault("government", "monarchy");
        r.titleStyle = m.getOrDefault("title-style", "");
        r.doctrineId = m.getOrDefault("doctrine", "none");
        r.taxRate = parseDouble(m.get("tax-rate"), 0.15);
        r.leader = parseUuid(m.get("leader"));
        r.deputy = parseUuid(m.get("deputy"));
        r.treasury = parseDouble(m.get("treasury"), 0.0);
        r.realmFund = parseDouble(m.get("realm-fund"), 0.0);
        r.kind = m.getOrDefault("kind", "PLAYER");
        r.seedKey = emptyToNull(m.get("seed-key"));
        r.capitalServer = emptyToNull(m.get("capital-server"));
        r.capitalTownRef = emptyToNull(m.get("capital-town-ref"));
        r.civilWarLive = Boolean.parseBoolean(m.getOrDefault("civil-war-live", "false"));
        r.runningVotes = (int) parseLong(m.get("running-votes"), 0);
        r.transitionUntil = parseLong(m.get("transition-until"), 0);
        r.lifetimeTaxCollected = parseDouble(m.get("lifetime-tax"), 0.0);
        r.govCooldownUntil = parseLong(m.get("gov-cooldown-until"), 0);
        r.doctrineCooldownUntil = parseLong(m.get("doctrine-cooldown-until"), 0);
        r.constitution = m.getOrDefault("constitution", "");
        r.traditions = m.getOrDefault("traditions", "");
        r.traditionsVisibility = m.getOrDefault("traditions-visibility", "PUBLIC");
        r.compositionStatus = m.getOrDefault("composition-status", "FOUNDING");
        r.compositionRace = emptyToNull(m.get("composition-race"));
        r.compositionShare = parseDouble(m.get("composition-share"), 0.0);
        r.compositionDistinct = (int) parseLong(m.get("composition-distinct"), 0);
        r.militaryPosture = m.getOrDefault("military-posture", "");
        r.linkState = m.getOrDefault("link-state", "UNLINKED");
        r.linkPeerId = emptyToNull(m.get("link-peer"));
        r.linkCodeHash = emptyToNull(m.get("link-code-hash"));
        r.linkExpiresAt = parseLong(m.get("link-expires-at"), 0);
        r.linkAttempts = (int) parseLong(m.get("link-attempts"), 0);
        r.linkInitiatingServer = emptyToNull(m.get("link-initiating-server"));
        r.declinedPairId = emptyToNull(m.get("declined-pair"));
        r.declinedAt = parseLong(m.get("declined-at"), 0);
        for (var e : m.entrySet()) {
            String k = e.getKey(), v = e.getValue();
            try {
                if (k.startsWith("trusted-faction.")) {
                    r.trustedFactions.add(UUID.fromString(k.substring(16)));
                } else if (k.startsWith("trusted-company.")) {
                    r.trustedCompanies.add(UUID.fromString(k.substring(16)));
                } else if (k.startsWith("trusted.")) {
                    r.trusted.add(UUID.fromString(k.substring(8)));
                } else if (k.startsWith("member.")) {
                    String[] p = v.split("\\|", -1);
                    r.members.put(UUID.fromString(k.substring(7)), new MemberRow(
                            Rank.fromName(p[0]), parseLong(p.length > 1 ? p[1] : null, 0),
                            parseDouble(p.length > 2 ? p[2] : null, 0.0)));
                } else if (k.startsWith("relation.")) {
                    r.relations.put(UUID.fromString(k.substring(9)), v);
                } else if (k.startsWith("war-index.")) {
                    r.warsIndex.add(k.substring(10));
                } else if (k.startsWith("war.")) {
                    String[] p = v.split("\\|", -1);
                    WarRow w = new WarRow();
                    if (!p[0].isBlank()) for (String t : p[0].split(",")) w.types.add(t);
                    w.scoreA = parseDouble(p.length > 1 ? p[1] : null, 0);
                    w.scoreB = parseDouble(p.length > 2 ? p[2] : null, 0);
                    w.lastAction = parseLong(p.length > 3 ? p[3] : null, 0);
                    w.appliedTerms = p.length > 4 ? p[4] : "";
                    r.warsAuthoritative.put(k.substring(4), w);
                } else if (k.startsWith("invasion.")) {
                    r.invasions.put(k.substring(9), v);
                } else if (k.startsWith("cooldown.")) {
                    r.cooldowns.put(k.substring(9), parseLong(v, 0));
                } else if (k.startsWith("structural-request.")) {
                    r.structuralRequests.put(k.substring(19), v);
                } else if (k.startsWith("beat-result.")) {
                    r.beatResults.put(k.substring(12), v);
                } else if (k.startsWith("beat.")) {
                    r.beats.put(k.substring(5), v);
                } else if (k.startsWith("director-claim.")) {
                    r.directorClaims.put(k.substring(15), v);
                }
            } catch (RuntimeException ignored) {
                // Absent-safe: a malformed optional row never bricks the record load.
            }
        }
        return r;
    }

    static long parseLong(String s, long dflt) {
        if (s == null || s.isBlank()) return dflt;
        try { return Long.parseLong(s.trim()); } catch (NumberFormatException e) { return dflt; }
    }

    static double parseDouble(String s, double dflt) {
        if (s == null || s.isBlank()) return dflt;
        try { return Double.parseDouble(s.trim()); } catch (NumberFormatException e) { return dflt; }
    }

    static UUID parseUuid(String s) {
        if (s == null || s.isBlank()) return null;
        try { return UUID.fromString(s.trim()); } catch (IllegalArgumentException e) { return null; }
    }

    static String emptyToNull(String s) { return s == null || s.isBlank() ? null : s; }
}

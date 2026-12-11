package com.argutus.factions.unitary;

import com.argutus.factions.FactionManager;
import com.argutus.factions.model.Constitution;
import com.argutus.factions.model.Faction;
import com.argutus.factions.model.Relation;

import java.io.File;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;

/**
 * SPEC §U1 §3.3 — FactionStore as a VIEW: the shared directory holds the one
 * unitary record per faction; the local store keeps only physical state
 * (claims, homes, fiefs). This service is the bridge between the live
 * Faction/FactionManager shapes (unchanged for every reflective consumer,
 * §11/T24) and the shared records.
 *
 * FIX WAVE (audit A-2 — write-through integrity, CRITICAL): the first build's
 * write-through replaced the shared record with a snapshot built from the
 * server's LOCAL in-memory faction, preserving only link/beats/director/
 * invasion bookkeeping from the fresh record. A treasury delta made through
 * the shared record by any other path — the invasion bond reservation, a
 * transactional write from the peer server — was silently erased by the next
 * routine local save (the bond reservation evaporated and the 500 became
 * spendable twice: a mint). Write-through is now a FIELD-OWNED THREE-WAY
 * MERGE inside the store's revision-checked mutation, against the FRESH
 * record and the last-synced baseline this server applied:
 *
 *  - treasury merges as a DELTA (local balance minus baseline balance,
 *    applied onto the fresh figure) — peer deltas survive a local save, and
 *    a shared-only delta (bond reservation) survives untouched because the
 *    local delta over the baseline is zero;
 *  - roster / relations / wars merge per entry against the baseline: entries
 *    this server added or changed are written, entries this server removed
 *    since the baseline are removed, entries the peer changed and this
 *    server did not touch are kept fresh;
 *  - scalar identity/government fields are written only when this server
 *    changed them since the baseline; otherwise the fresh value stands;
 *  - spine bookkeeping (link state, beats, beat results, director claims,
 *    invasions, cooldowns, capital/owner pointers) is NEVER written by a
 *    routine save — those fields are owned by their judging paths.
 *
 * Judging reads (§5) go through {@link #freshApply}: load-fresh + apply, so
 * the state judged is the shared record's, never a stale local copy.
 *
 * When unitary.enabled is false the service is inert and 1.6.11 per-server
 * behaviour stands (§16 rollback — valid only BEFORE the first merge).
 */
public final class UnitaryService {

    private final boolean enabled;
    private final String serverId;
    private final SharedRecordStore store;
    private final UnitaryConfig config;
    private final File sharedDirFile;
    /** Last shared state this server applied per faction (the merge baseline). */
    private final Map<UUID, SharedRecord> baseline = new LinkedHashMap<>();

    public UnitaryService(boolean enabled, File dataFolder, org.bukkit.configuration.file.FileConfiguration config,
                          String pluginVersion, java.util.logging.Logger logger) {
        this.enabled = enabled;
        this.serverId = config.getString("unitary.server-id", "vanilla");
        this.config = readConfig(config);
        if (enabled) {
            String sharedDir = config.getString("unitary.shared-dir", "shared/factions");
            File dir = new File(sharedDir);
            if (!dir.isAbsolute()) dir = new File(dataFolder, sharedDir);
            this.sharedDirFile = dir;
            long stale = config.getLong("unitary.lock-stale-seconds", 30) * 1000L;
            long wait = config.getLong("unitary.lock-wait-millis", 250);
            this.store = new SharedRecordStore(dir.toPath(), serverId, pluginVersion, stale, wait,
                    msg -> logger.warning("[unitary] " + msg));
            logger.info("[unitary] Shard-and-Refresh store at " + dir + " (server-id " + serverId + ")");
        } else {
            this.store = null;
            this.sharedDirFile = null;
        }
    }

    /** §13: every link:/invasion: key is read here and honoured by the runtime (audit S-A2). */
    private static UnitaryConfig readConfig(org.bukkit.configuration.file.FileConfiguration c) {
        UnitaryConfig u = UnitaryConfig.defaults();
        u.linkCodeExpiryHours = c.getLong("link.code-expiry-hours", u.linkCodeExpiryHours);
        u.linkCodeMaxAttempts = c.getInt("link.code-max-attempts", u.linkCodeMaxAttempts);
        u.invasionNoticeHours = c.getLong("invasion.notice-hours", u.invasionNoticeHours);
        u.invasionWindowHours = c.getLong("invasion.window-hours", u.invasionWindowHours);
        u.invasionScheduleMaxDays = c.getLong("invasion.schedule-max-days", u.invasionScheduleMaxDays);
        u.invasionBond = c.getDouble("invasion.bond", u.invasionBond);
        u.invasionDefendersRequired = c.getInt("invasion.defenders-required", u.invasionDefendersRequired);
        u.invasionDefenderMinRank = com.argutus.factions.model.Rank.fromName(c.getString("invasion.defender-min-rank", "MEMBER"));
        u.invasionPresenceCheckSeconds = c.getLong("invasion.presence-check-seconds", u.invasionPresenceCheckSeconds);
        u.invasionPresenceGraceMinutes = c.getLong("invasion.presence-grace-minutes", u.invasionPresenceGraceMinutes);
        u.invasionTargetRadiusChunks = c.getInt("invasion.target-radius-chunks", u.invasionTargetRadiusChunks);
        u.invasionTargetKillScoreMultiplier = c.getInt("invasion.target-kill-score-multiplier", u.invasionTargetKillScoreMultiplier);
        u.invasionNpcDefendersRequired = c.getInt("invasion.npc-defenders-required", u.invasionNpcDefendersRequired);
        u.invasionMaxWindowsPerWarWeek = c.getInt("invasion.max-windows-per-war-week", u.invasionMaxWindowsPerWarWeek);
        u.invasionSameTargetGapHours = c.getLong("invasion.same-target-gap-hours", u.invasionSameTargetGapHours);
        return u;
    }

    public boolean enabled() { return enabled; }
    public String serverId() { return serverId; }
    public SharedRecordStore store() { return store; }
    public UnitaryConfig config() { return config; }
    public InvasionOps.Config invasionConfig() { return config.invasionOpsConfig(); }

    /** Judging read: always load-fresh; empty when disabled/absent. Unreadable records throw (never silently empty). */
    public Optional<SharedRecord> fresh(UUID factionId) {
        if (!enabled || store == null) return Optional.empty();
        return store.loadFresh(factionId);
    }

    /**
     * Judging read applied (§5, fix wave A-2): load the shared record FRESH and
     * apply it over the live faction before the caller judges money, membership,
     * diplomacy, war or government state. Returns false when no shared record
     * exists (migration state — the local copy is all there is).
     */
    public boolean freshApply(Faction f, FactionManager manager) {
        Optional<SharedRecord> rec = fresh(f.id());
        if (rec.isEmpty()) return false;
        applyTo(rec.get(), f, manager);
        return true;
    }

    // ------------------------------------------------------------ seam surface
    // NPCs' Director claim-first protocol (§10) reflects on these two methods
    // on the plugin instance. Absent/disabled => empty/false => NPCs refuses
    // the claim (refuse-don't-guess).

    /** @return the fresh shared record, or null when the seam cannot judge. */
    public SharedRecord sharedRecordFresh(UUID factionId) {
        try {
            return fresh(factionId).orElse(null);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Claim a faction-global Director act in the record first (§10 binding rule). */
    public boolean claimDirectorAct(UUID factionId, String actKey, String dayStamp) {
        if (!enabled || store == null) return false;
        try {
            boolean[] won = { false };
            store.mutate(factionId, rec -> {
                won[0] = UnitaryLaw.claimDirectorAct(rec, actKey, dayStamp);
                return won[0] ? rec : null;
            });
            return won[0];
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ------------------------------------------------------- structural gate

    /**
     * Owner gate (§4, fix wave A-4): may THIS server perform a structural write
     * on this faction? Judged against the FRESH record. A faction with no
     * shared record yet is founded/owned here by definition (its creation
     * server is this server), so founding proceeds; every later structural act
     * on an existing record checks the record's owner.
     */
    public boolean mayStructuralWrite(UUID factionId) {
        if (!enabled || store == null) return true; // unitary off: 1.6.11 behaviour, no gate exists
        Optional<SharedRecord> rec = fresh(factionId);
        return rec.isEmpty() || UnitaryLaw.mayStructuralWrite(rec.get(), serverId);
    }

    /** File a structural act instead of performing it (§4 non-owner rule): the request is recorded on the shared record for the owner to see. */
    public void fileStructuralRequest(UUID factionId, String act, String detail) {
        if (!enabled || store == null) return;
        try {
            store.mutate(factionId, rec -> {
                rec.structuralRequests.put(act, serverId + "@" + System.currentTimeMillis() + " " + detail);
                return rec;
            });
        } catch (RuntimeException ignored) { }
    }

    // ------------------------------------------------------- claim-count export (§6)

    /**
     * Export this server's per-faction claim counts (a PHYSICAL count, §6) for
     * the peer's combined-sprawl pricing. Written beside the shared records as
     * claimcounts-<serverId>.properties; refreshed on every save.
     */
    public void exportClaimCounts(FactionManager manager) {
        if (!enabled || sharedDirFile == null) return;
        try {
            Files.createDirectories(sharedDirFile.toPath());
            Properties p = new Properties();
            for (Faction f : manager.factions().values()) {
                p.setProperty(f.id().toString(), Integer.toString(f.claimCount()));
            }
            File out = new File(sharedDirFile, "claimcounts-" + serverId + ".properties");
            File tmp = new File(sharedDirFile, "claimcounts-" + serverId + ".properties.tmp");
            try (var os = Files.newOutputStream(tmp.toPath())) { p.store(os, "per-server claim counts (physical, §6)"); }
            Files.move(tmp.toPath(), out.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception ignored) {
            // An export failure degrades the next beat to local counts — named in §14, never fatal.
        }
    }

    /** Combined cross-server claim count for one faction: local claims + every OTHER server's exported count. */
    public int combinedClaimCount(Faction f, FactionManager manager) {
        int total = f.claimCount();
        if (!enabled || sharedDirFile == null) return total;
        File[] files = sharedDirFile.listFiles((d, n) -> n.startsWith("claimcounts-") && n.endsWith(".properties")
                && !n.equals("claimcounts-" + serverId + ".properties"));
        if (files == null) return total;
        for (File file : files) {
            try {
                Properties p = new Properties();
                try (var in = Files.newInputStream(file.toPath())) { p.load(in); }
                total += Integer.parseInt(p.getProperty(f.id().toString(), "0"));
            } catch (Exception ignored) { }
        }
        return total;
    }

    // ------------------------------------------------------------- view sync

    /** Build the shared-record snapshot of a live faction (shared fields ONLY — never claims/homes/fiefs). */
    public SharedRecord snapshot(Faction f, FactionManager manager) {
        SharedRecord r = new SharedRecord(f.id());
        r.name = f.name();
        r.description = f.description();
        r.governmentId = f.governmentId();
        r.titleStyle = f.title() == null ? "" : f.title();
        r.doctrineId = f.doctrineId();
        r.taxRate = f.taxRate();
        r.leader = f.leader();
        r.deputy = f.deputy();
        r.treasury = f.treasury().balance();
        r.realmFund = f.realmFund();
        r.createdAt = f.createdAt();
        r.transitionUntil = f.transitionUntil();
        r.govCooldownUntil = f.govChangeCooldownUntil();
        r.doctrineCooldownUntil = f.doctrineCooldownUntil();
        r.constitution = encodeConstitution(f.constitution());
        r.traditions = encodeTraditions(f);
        r.traditionsVisibility = f.traditionsVisibility();
        r.compositionStatus = f.compositionStatus();
        r.compositionRace = f.compositionRace();
        r.compositionShare = f.compositionShare();
        r.compositionDistinct = f.compositionDistinctRaces();
        r.militaryPosture = encodeMilitaryPosture(f);
        r.civilWarLive = manager.civilWars().stream().anyMatch(w -> !w.resolved()
                && (w.loyalistId().equals(f.id()) || w.rebelId().equals(f.id())));
        r.runningVotes = (int) manager.votes().stream().filter(v -> v.factionId().equals(f.id()) && !v.resolved()).count();
        for (var e : f.members().entrySet()) {
            r.members.put(e.getKey(), new SharedRecord.MemberRow(e.getValue().rank, e.getValue().joinedAt, e.getValue().lifetimeContribution));
        }
        r.trusted.addAll(f.trustedPlayers());
        r.trustedFactions.addAll(f.trustedFactions());
        r.trustedCompanies.addAll(f.trustedCompanies());
        projectRelations(r, manager);
        projectWars(r, manager);
        // Preserve bookkeeping the live model does not carry (link state, beats, invasions, cooldowns).
        fresh(f.id()).ifPresent(old -> copyBookkeeping(old, r));
        if (r.createdServer == null || r.createdServer.isBlank()) r.createdServer = serverId;
        if (r.ownerServer == null || r.ownerServer.isBlank()) r.ownerServer = UnitaryLaw.ownerOf(r);
        return r;
    }

    private void projectRelations(SharedRecord r, FactionManager manager) {
        for (var e : manager.relations().entrySet()) {
            String[] parts = e.getKey().split("\\|");
            if (parts.length == 2) {
                if (parts[0].equals(r.id.toString())) r.relations.put(UUID.fromString(parts[1]), e.getValue().name());
                else if (parts[1].equals(r.id.toString())) r.relations.put(UUID.fromString(parts[0]), e.getValue().name());
            }
        }
    }

    private void projectWars(SharedRecord r, FactionManager manager) {
        for (var e : manager.wars().entrySet()) {
            String key = e.getKey();
            String[] parts = key.split("\\|");
            if (parts.length != 2) continue;
            boolean mine = parts[0].equals(r.id.toString()) || parts[1].equals(r.id.toString());
            if (!mine) continue;
            UUID other = UUID.fromString(parts[0].equals(r.id.toString()) ? parts[1] : parts[0]);
            if (UnitaryLaw.warAuthority(r.id, other).equals(r.id)) {
                SharedRecord.WarRow w = new SharedRecord.WarRow();
                for (String t : e.getValue().types.split(",")) if (!t.isBlank()) w.types.add(t.trim());
                w.scoreA = e.getValue().scoreA;
                w.scoreB = e.getValue().scoreB;
                w.lastAction = e.getValue().lastAction;
                w.appliedTerms = e.getValue().appliedTerms;
                r.warsAuthoritative.put(key, w);
            } else {
                r.warsIndex.add(key);
            }
        }
    }

    private static void copyBookkeeping(SharedRecord from, SharedRecord to) {
        to.linkState = from.linkState;
        to.linkPeerId = from.linkPeerId;
        to.linkCodeHash = from.linkCodeHash;
        to.linkExpiresAt = from.linkExpiresAt;
        to.linkAttempts = from.linkAttempts;
        to.linkInitiatingServer = from.linkInitiatingServer;
        to.declinedPairId = from.declinedPairId;
        to.declinedAt = from.declinedAt;
        to.beats.putAll(from.beats);
        to.beatResults.putAll(from.beatResults);
        to.structuralRequests.putAll(from.structuralRequests);
        to.directorClaims.putAll(from.directorClaims);
        to.invasions.putAll(from.invasions);
        to.cooldowns.putAll(from.cooldowns);
        to.kind = from.kind;
        to.seedKey = from.seedKey;
        to.ownerServer = from.ownerServer;
        to.createdServer = from.createdServer;
        to.capitalServer = from.capitalServer;
        to.capitalTownRef = from.capitalTownRef;
        to.revision = from.revision;
    }

    /** Deep copy through the codec (the baseline must not alias live record state). */
    static SharedRecord copyOf(SharedRecord r) {
        return SharedRecord.decode(r.encode());
    }

    /** Apply a fresh shared record over a live faction's shared fields. Physical fields are untouched. */
    public void applyTo(SharedRecord r, Faction f, FactionManager manager) {
        if (r.tombstone()) return; // a merged-away id never resurrects (§7.3)
        f.setName(r.name);
        f.setDescription(r.description);
        f.setGovernmentId(r.governmentId);
        f.setTitle(r.titleStyle);
        f.setDoctrineId(r.doctrineId);
        f.setTaxRate(r.taxRate);
        if (r.leader != null) f.setLeader(r.leader);
        f.setDeputy(r.deputy);
        f.treasury().setBalance(r.treasury);
        f.setRealmFund(r.realmFund);
        f.setTransitionUntil(r.transitionUntil);
        f.setGovChangeCooldownUntil(r.govCooldownUntil);
        f.setDoctrineCooldownUntil(r.doctrineCooldownUntil);
        f.setConstitution(decodeConstitution(r.constitution));
        applyTraditions(r, f);
        f.setTraditionsVisibility(r.traditionsVisibility);
        f.setCompositionStatus(r.compositionStatus);
        f.setCompositionRace(r.compositionRace);
        f.setCompositionShare(r.compositionShare);
        f.setCompositionDistinctRaces(r.compositionDistinct);
        applyMilitaryPosture(r, f);
        f.members().clear();
        for (var e : r.members.entrySet()) {
            Faction.MemberData md = new Faction.MemberData(e.getValue().rank, e.getValue().joinedAt);
            md.lifetimeContribution = e.getValue().contribution;
            f.members().put(e.getKey(), md);
        }
        f.trustedPlayers().clear();
        f.trustedPlayers().addAll(r.trusted);
        f.trustedFactions().clear();
        f.trustedFactions().addAll(r.trustedFactions);
        f.trustedCompanies().clear();
        f.trustedCompanies().addAll(r.trustedCompanies);
        // 1.6.14: the roster was just replaced wholesale — rebuild the
        // manager's player -> faction index for this faction, or every
        // member above keeps resolving as factionless (registerLoaded only
        // indexed the roster-less local load).
        manager.reindexFaction(f);
        for (var e : r.relations.entrySet()) {
            manager.relations().put(FactionManager.pairKey(f.id(), e.getKey()), Relation.fromName(e.getValue()));
        }
        for (var e : r.warsAuthoritative.entrySet()) {
            FactionManager.WarData w = manager.wars().computeIfAbsent(e.getKey(), k -> new FactionManager.WarData());
            w.types = String.join(",", e.getValue().types);
            w.scoreA = e.getValue().scoreA;
            w.scoreB = e.getValue().scoreB;
            w.lastAction = e.getValue().lastAction;
            w.appliedTerms = e.getValue().appliedTerms;
        }
        baseline.put(f.id(), copyOf(r));
    }

    /**
     * Write-through (save path) — fix wave A-2: a FIELD-OWNED THREE-WAY MERGE
     * inside the revision-checked mutation (see class header). The fresh
     * record is the merge target; only the fields this server's live state
     * owns, and only the changes it made since its baseline, are written.
     * Bookkeeping fields are never touched by a routine save.
     */
    public void writeThrough(Faction f, FactionManager manager) {
        if (!enabled || store == null) return;
        if (store.loadFresh(f.id()).isEmpty()) {
            SharedRecord snap = snapshot(f, manager);
            store.writeNew(snap);
            baseline.put(f.id(), copyOf(snap));
            return;
        }
        SharedRecord local = snapshot(f, manager);
        writeThroughRecord(local);
    }

    /**
     * The save path at record level (writeThrough's whole second half): merge
     * the local snapshot into the FRESH record under revision discipline, then
     * re-baseline on what is actually on disk. Package-visible so the runtime
     * pin drives exactly this code without a Bukkit server.
     */
    void writeThroughRecord(SharedRecord local) {
        SharedRecord base = baseline.get(local.id);
        store.mutate(local.id, cur -> {
            mergeInto(cur, local, base);
            return cur;
        });
        // Re-baseline on what is actually on disk now (our merge result).
        store.loadFresh(local.id).ifPresent(now -> baseline.put(local.id, copyOf(now)));
    }

    /** Test/ seam visibility: the baseline this server last applied for a faction. */
    SharedRecord baselineOf(UUID factionId) {
        SharedRecord b = baseline.get(factionId);
        return b == null ? null : copyOf(b);
    }

    /** Establish a baseline without a live faction (load path does this via applyTo; the pin uses it directly). */
    void establishBaseline(SharedRecord r) {
        baseline.put(r.id, copyOf(r));
    }

    /** The merge itself (static + package-visible so the runtime pin exercises exactly this code). */
    static void mergeInto(SharedRecord cur, SharedRecord local, SharedRecord base) {
        // Treasury: DELTA merge — peer/shared-only deltas survive (A-2).
        if (base != null) {
            cur.treasury += (local.treasury - base.treasury);
        } else {
            cur.treasury = local.treasury;
        }
        // Realm fund (1.6.19): same DELTA merge as the treasury.
        if (base != null) {
            cur.realmFund += (local.realmFund - base.realmFund);
        } else {
            cur.realmFund = local.realmFund;
        }
        // Scalars: write only what this server changed since its baseline.
        if (base == null || !eq(local.name, base.name)) cur.name = local.name;
        if (base == null || !eq(local.description, base.description)) cur.description = local.description;
        if (base == null || !eq(local.governmentId, base.governmentId)) cur.governmentId = local.governmentId;
        if (base == null || !eq(local.titleStyle, base.titleStyle)) cur.titleStyle = local.titleStyle;
        if (base == null || !eq(local.doctrineId, base.doctrineId)) cur.doctrineId = local.doctrineId;
        if (base == null || local.taxRate != base.taxRate) cur.taxRate = local.taxRate;
        if (base == null || !eq(local.leader, base.leader)) cur.leader = local.leader;
        if (base == null || !eq(local.deputy, base.deputy)) cur.deputy = local.deputy;
        if (base == null || local.transitionUntil != base.transitionUntil) cur.transitionUntil = local.transitionUntil;
        if (base == null || local.govCooldownUntil != base.govCooldownUntil) cur.govCooldownUntil = local.govCooldownUntil;
        if (base == null || local.doctrineCooldownUntil != base.doctrineCooldownUntil) cur.doctrineCooldownUntil = local.doctrineCooldownUntil;
        if (base == null || !eq(local.constitution, base.constitution)) cur.constitution = local.constitution;
        if (base == null || !eq(local.traditions, base.traditions)) cur.traditions = local.traditions;
        if (base == null || !eq(local.traditionsVisibility, base.traditionsVisibility)) cur.traditionsVisibility = local.traditionsVisibility;
        if (base == null || !eq(local.compositionStatus, base.compositionStatus)) cur.compositionStatus = local.compositionStatus;
        if (base == null || !eq(local.compositionRace, base.compositionRace)) cur.compositionRace = local.compositionRace;
        if (base == null || local.compositionShare != base.compositionShare) cur.compositionShare = local.compositionShare;
        if (base == null || local.compositionDistinct != base.compositionDistinct) cur.compositionDistinct = local.compositionDistinct;
        if (base == null || !eq(local.militaryPosture, base.militaryPosture)) cur.militaryPosture = local.militaryPosture;
        if (base == null || local.civilWarLive != base.civilWarLive) cur.civilWarLive = local.civilWarLive;
        if (base == null || local.runningVotes != base.runningVotes) cur.runningVotes = local.runningVotes;
        if (cur.createdAt == 0) cur.createdAt = local.createdAt;
        // Roster: per-entry three-way merge.
        if (base == null) {
            cur.members.clear();
            cur.members.putAll(local.members);
        } else {
            for (var e : base.members.entrySet()) {
                if (!local.members.containsKey(e.getKey())) cur.members.remove(e.getKey()); // removed here
            }
            for (var e : local.members.entrySet()) {
                SharedRecord.MemberRow b = base.members.get(e.getKey());
                if (b == null || b.rank != e.getValue().rank || b.joinedAt != e.getValue().joinedAt
                        || b.contribution != e.getValue().contribution) {
                    cur.members.put(e.getKey(), e.getValue()); // added/changed here
                }
            }
        }
        // Trust set (v1.6.16): per-entry three-way merge, same discipline as the roster.
        if (base == null) {
            cur.trusted.clear();
            cur.trusted.addAll(local.trusted);
        } else {
            for (UUID t : base.trusted) if (!local.trusted.contains(t)) cur.trusted.remove(t); // revoked here
            for (UUID t : local.trusted) if (!base.trusted.contains(t)) cur.trusted.add(t); // granted here
        }
        // Group trust sets (v1.6.17): identical per-entry three-way merge.
        if (base == null) {
            cur.trustedFactions.clear();
            cur.trustedFactions.addAll(local.trustedFactions);
            cur.trustedCompanies.clear();
            cur.trustedCompanies.addAll(local.trustedCompanies);
        } else {
            for (UUID t : base.trustedFactions) if (!local.trustedFactions.contains(t)) cur.trustedFactions.remove(t);
            for (UUID t : local.trustedFactions) if (!base.trustedFactions.contains(t)) cur.trustedFactions.add(t);
            for (UUID t : base.trustedCompanies) if (!local.trustedCompanies.contains(t)) cur.trustedCompanies.remove(t);
            for (UUID t : local.trustedCompanies) if (!base.trustedCompanies.contains(t)) cur.trustedCompanies.add(t);
        }
        // Relations declared by this faction: same per-entry discipline.
        if (base == null) {
            cur.relations.clear();
            cur.relations.putAll(local.relations);
        } else {
            for (UUID k : base.relations.keySet()) if (!local.relations.containsKey(k)) cur.relations.remove(k);
            for (var e : local.relations.entrySet()) {
                if (!e.getValue().equals(base.relations.get(e.getKey()))) cur.relations.put(e.getKey(), e.getValue());
            }
        }
        // Wars: authoritative rows + index pointers, same discipline (rows compared by value).
        if (base == null) {
            cur.warsAuthoritative.clear();
            cur.warsAuthoritative.putAll(local.warsAuthoritative);
            cur.warsIndex.clear();
            cur.warsIndex.addAll(local.warsIndex);
        } else {
            for (String k : base.warsAuthoritative.keySet()) {
                if (!local.warsAuthoritative.containsKey(k)) cur.warsAuthoritative.remove(k);
            }
            for (var e : local.warsAuthoritative.entrySet()) {
                SharedRecord.WarRow b = base.warsAuthoritative.get(e.getKey());
                if (b == null || !warEq(b, e.getValue())) cur.warsAuthoritative.put(e.getKey(), e.getValue());
            }
            for (String k : base.warsIndex) if (!local.warsIndex.contains(k)) cur.warsIndex.remove(k);
            for (String k : local.warsIndex) if (!base.warsIndex.contains(k)) cur.warsIndex.add(k);
        }
        // Bookkeeping (link/beats/director/invasions/cooldowns/capital/owner/kind):
        // owned by their judging paths — a routine save NEVER writes them.
    }

    private static boolean eq(Object a, Object b) { return a == null ? b == null : a.equals(b); }

    private static boolean warEq(SharedRecord.WarRow a, SharedRecord.WarRow b) {
        return a.scoreA == b.scoreA && a.scoreB == b.scoreB && a.lastAction == b.lastAction
                && a.types.equals(b.types) && eq(a.appliedTerms, b.appliedTerms);
    }

    // ------------------------------------------------------------ codecs (§3.1 completeness)

    static String encodeConstitution(Constitution c) {
        if (c == null) return "";
        StringBuilder sb = new StringBuilder();
        sb.append(enc(c.government())).append('|').append(enc(c.docKind())).append('|')
                .append(c.adoptedVia() == null ? "" : c.adoptedVia().name()).append('|')
                .append(c.adoptedAt()).append('|').append(c.reviewPending()).append('|')
                .append(c.sunsetExtensions()).append('|');
        Constitution.PendingAmendment p = c.pendingAmendment();
        sb.append(p == null ? "" : enc(p.article()) + '~' + enc(p.text()) + '~' + enc(p.via()) + '~' + p.applyAt() + '~' + enc(p.proposer()));
        sb.append('|');
        String sep = "";
        for (Constitution.Amendment a : c.amendments()) {
            sb.append(sep).append(enc(a.article())).append('~').append(enc(a.text())).append('~')
                    .append(enc(a.via())).append('~').append(a.at());
            sep = ";";
        }
        sb.append('|');
        sep = "";
        for (Constitution arch : c.archived()) {
            sb.append(sep).append(enc(arch.government())).append('~').append(enc(arch.docKind())).append('~')
                    .append(arch.adoptedVia() == null ? "" : arch.adoptedVia().name()).append('~').append(arch.adoptedAt());
            sep = ";";
        }
        return sb.toString();
    }

    static Constitution decodeConstitution(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            String[] parts = s.split("\\|", -1);
            Constitution c = new Constitution(dec(parts[0]), dec(parts[1]),
                    parts[2].isBlank() ? Constitution.AdoptedVia.FOUNDING : Constitution.AdoptedVia.valueOf(parts[2]),
                    Long.parseLong(parts[3]));
            c.setReviewPending(Boolean.parseBoolean(parts[4]));
            c.setSunsetExtensions(Integer.parseInt(parts[5]));
            if (parts.length > 6 && !parts[6].isBlank()) {
                String[] p = parts[6].split("~", -1);
                c.setPendingAmendment(new Constitution.PendingAmendment(dec(p[0]), dec(p[1]), dec(p[2]),
                        Long.parseLong(p[3]), dec(p[4])));
            }
            if (parts.length > 7 && !parts[7].isBlank()) {
                for (String row : parts[7].split(";")) {
                    String[] a = row.split("~", -1);
                    c.amendments().add(new Constitution.Amendment(dec(a[0]), dec(a[1]), dec(a[2]), Long.parseLong(a[3])));
                }
            }
            if (parts.length > 8 && !parts[8].isBlank()) {
                for (String row : parts[8].split(";")) {
                    String[] a = row.split("~", -1);
                    c.archived().add(new Constitution(dec(a[0]), dec(a[1]),
                            a[2].isBlank() ? Constitution.AdoptedVia.FOUNDING : Constitution.AdoptedVia.valueOf(a[2]),
                            Long.parseLong(a[3])));
                }
            }
            return c;
        } catch (RuntimeException e) {
            return null; // absent-safe: a malformed blob degrades to "no constitution", never bricks the record
        }
    }

    static String encodeTraditions(Faction f) {
        StringBuilder sb = new StringBuilder();
        String sep = "";
        for (Faction.TraditionSlot t : f.traditions()) {
            sb.append(sep).append(t.traditionId()).append('|').append(t.slot()).append('|')
                    .append(t.via()).append('|').append(t.acquiredAt());
            sep = ";";
        }
        return sb.toString();
    }

    static void applyTraditions(SharedRecord r, Faction f) {
        f.traditions().clear();
        if (r.traditions == null || r.traditions.isBlank()) return;
        for (String row : r.traditions.split(";")) {
            String[] p = row.split("\\|", -1);
            try {
                f.traditions().add(new Faction.TraditionSlot(p[0], Integer.parseInt(p[1]), p[2], Long.parseLong(p[3])));
            } catch (RuntimeException ignored) { }
        }
    }

    static String encodeMilitaryPosture(Faction f) {
        var m = f.military();
        return String.join("|", m.crisisKind(), enc(m.crisisPath()), Long.toString(m.crisisSince()),
                Double.toString(m.prestige()), Integer.toString(m.warsWon()), Integer.toString(m.warsLost()),
                Integer.toString(m.monuments()), Boolean.toString(m.humiliated()),
                Long.toString(m.lastMusterAt()), Double.toString(m.lastPayrollTotal()),
                Boolean.toString(m.lastPayrollMet()), enc(m.commendDay()), Integer.toString(m.commendationsToday()));
    }

    static void applyMilitaryPosture(SharedRecord r, Faction f) {
        if (r.militaryPosture == null || r.militaryPosture.isBlank()) return;
        try {
            String[] p = r.militaryPosture.split("\\|", -1);
            var m = f.military();
            m.setCrisisKind(p[0]);
            m.setCrisisPath(dec(p[1]));
            m.setCrisisSince(Long.parseLong(p[2]));
            m.setPrestige(Double.parseDouble(p[3]));
            m.setWarsWon(Integer.parseInt(p[4]));
            m.setWarsLost(Integer.parseInt(p[5]));
            m.setMonuments(Integer.parseInt(p[6]));
            m.setHumiliated(Boolean.parseBoolean(p[7]));
            m.setLastMusterAt(Long.parseLong(p[8]));
            m.setLastPayrollTotal(Double.parseDouble(p[9]));
            m.setLastPayrollMet(Boolean.parseBoolean(p[10]));
            m.setCommendDay(dec(p[11]));
            m.setCommendationsToday(Integer.parseInt(p[12]));
        } catch (RuntimeException ignored) { }
    }

    private static String enc(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }

    private static String dec(String s) {
        return s == null ? "" : URLDecoder.decode(s, StandardCharsets.UTF_8);
    }
}

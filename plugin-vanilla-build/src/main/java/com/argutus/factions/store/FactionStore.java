package com.argutus.factions.store;

import com.argutus.factions.FactionManager;
import com.argutus.factions.model.Faction;
import com.argutus.factions.model.Rank;
import com.argutus.factions.model.Relation;
import com.argutus.factions.model.Vote;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** YAML persistence for all faction state (factions.yml in the plugin data folder). */
public final class FactionStore {

    private final File file;
    /** Politics state staged at load time (PoliticsEngine is built after the store loads) and drained by its constructor. */
    private final Map<UUID, Long> pendingCoupCooldowns = new java.util.HashMap<>();
    private final Map<UUID, UUID> pendingPlants = new java.util.HashMap<>();

    public FactionStore(File file) {
        this.file = file;
    }

    public Map<UUID, Long> drainCoupCooldowns() {
        Map<UUID, Long> out = new java.util.HashMap<>(pendingCoupCooldowns);
        pendingCoupCooldowns.clear();
        return out;
    }

    public Map<UUID, UUID> drainPendingPlants() {
        Map<UUID, UUID> out = new java.util.HashMap<>(pendingPlants);
        pendingPlants.clear();
        return out;
    }

    /** §U1 §3.3 (pin T3): while unitary is enabled, the local file is PHYSICAL state only —
     *  no treasury, roster, diplomacy or government field is persisted locally; those live
     *  solely in the shared record. When unitary is disabled (pre-merge rollback), the
     *  legacy full local save stands unchanged. */
    static boolean isSharedFieldKey(String key) {
        // Fix wave (audit S-A1): the set now covers EVERY §3.1 identity /
        // government field — name, description, title, leader, deputy,
        // tax-rate, doctrine (+ its cooldown), government state (gov
        // cooldown, transition), constitution, traditions (+ visibility),
        // composition, and military posture — not only the first build's five
        // categories. Nothing in those categories persists locally while
        // unitary is on; the shared record is their single home.
        return key.equals("treasury") || key.equals("realm-fund") || key.equals("government")
                || key.equals("name") || key.equals("description") || key.equals("title")
                || key.equals("leader") || key.equals("deputy") || key.equals("tax-rate")
                || key.equals("doctrine") || key.equals("doctrine-cooldown-until")
                || key.equals("gov-cooldown-until") || key.equals("transition-until")
                || key.equals("constitution") || key.startsWith("constitution.")
                || key.equals("traditions") || key.startsWith("traditions")
                || key.equals("composition-status") || key.equals("composition-race")
                || key.equals("composition-share") || key.equals("composition-distinct")
                || key.equals("military-posture") || key.startsWith("military-posture")
                || key.equals("trusted-players")
                || key.equals("trusted-factions") || key.equals("trusted-companies")
                || key.startsWith("members") || key.startsWith("relations") || key.startsWith("wars");
    }

    /** Local-save guard: true when this key must be suppressed from the local file. */
    private static boolean suppressed(boolean unitary, String key) {
        return unitary && isSharedFieldKey(key);
    }

    private static boolean unitaryOn(FactionManager manager) {
        return manager.plugin() != null && manager.plugin().unitary() != null && manager.plugin().unitary().enabled();
    }

    public void save(FactionManager manager) {
        YamlConfiguration yaml = new YamlConfiguration();
        boolean unitary = unitaryOn(manager);

        for (Faction f : manager.factions().values()) {
            String base = "factions." + f.id() + ".";
            if (!suppressed(unitary, "name")) yaml.set(base + "name", f.name());
            if (!suppressed(unitary, "description")) yaml.set(base + "description", f.description());
            if (!suppressed(unitary, "government")) yaml.set(base + "government", f.governmentId());
            if (!suppressed(unitary, "title")) yaml.set(base + "title", f.title());
            if (!suppressed(unitary, "leader")) yaml.set(base + "leader", f.leader().toString());
            if (!suppressed(unitary, "treasury")) yaml.set(base + "treasury", f.treasury().balance());
            if (!suppressed(unitary, "realm-fund")) yaml.set(base + "realm-fund", f.realmFund());
            if (!suppressed(unitary, "tax-rate")) yaml.set(base + "tax-rate", f.taxRate());
            yaml.set(base + "open", f.open());
            yaml.set(base + "created-at", f.createdAt());
            if (!suppressed(unitary, "gov-cooldown-until")) yaml.set(base + "gov-cooldown-until", f.govChangeCooldownUntil());
            if (!suppressed(unitary, "transition-until")) yaml.set(base + "transition-until", f.transitionUntil());
            yaml.set(base + "offline-warned-at", f.offlineWarnedAt());
            yaml.set(base + "upkeep-debt-since", f.upkeepDebtSince());
            yaml.set(base + "president-term-end", f.presidentTermEnd());
            yaml.set(base + "president-spend-day", f.presidentSpendDay());
            yaml.set(base + "president-spend-today", f.presidentSpendToday());
            saveMilitary(yaml, base + "military.", f);
            yaml.set(base + "luck-until", f.luckUntil());
            // v1.4.0: succession + constitution.
            yaml.set(base + "last-leader-activity", f.lastLeaderActivity());
            yaml.set(base + "heir", f.heirUuid() == null ? null : f.heirUuid().toString());
            yaml.set(base + "interim-since", f.interimSince());
            yaml.set(base + "succession-notice-sent", f.successionNoticeSent());
            yaml.set(base + "succession-vote-pending", f.successionVotePending());
            yaml.set(base + "interim-spend-day", f.interimSpendDay());
            yaml.set(base + "interim-spend-today", f.interimSpendToday());
            yaml.set(base + "succession-history", new ArrayList<>(f.successionHistory()));
            if (f.constitution() != null && !suppressed(unitary, "constitution")) {
                saveConstitution(yaml, base + "constitution.", f.constitution(), true);
            }
            // Phase 2/3/4 faction state.
            if (!suppressed(unitary, "doctrine")) yaml.set(base + "doctrine", f.doctrineId());
            if (!suppressed(unitary, "doctrine-cooldown-until")) yaml.set(base + "doctrine-cooldown-until", f.doctrineCooldownUntil());
            if (!suppressed(unitary, "composition-status")) yaml.set(base + "composition-status", f.compositionStatus());
            if (!suppressed(unitary, "composition-race")) yaml.set(base + "composition-race", f.compositionRace());
            if (!suppressed(unitary, "composition-share")) yaml.set(base + "composition-share", f.compositionShare());
            if (!suppressed(unitary, "composition-distinct")) yaml.set(base + "composition-distinct", f.compositionDistinctRaces());
            yaml.set(base + "watch-enabled", f.watchEnabled());
            yaml.set(base + "vampire-welcome", f.vampireWelcome());
            yaml.set(base + "werewolf-welcome", f.werewolfWelcome());
            yaml.set(base + "sabotage-until", f.sabotageUntil());
            yaml.set(base + "decapitated-until", f.decapitatedUntil());
            yaml.set(base + "decapitate-immune-until", f.decapitateImmuneUntil());
            yaml.set(base + "alert-immune-until", f.alertImmuneUntil());
            yaml.set(base + "incite-until", f.inciteUntil());
            yaml.set(base + "instability-until", f.instabilityUntil());
            if (!suppressed(unitary, "deputy")) yaml.set(base + "deputy", f.deputy() == null ? null : f.deputy().toString());
            yaml.set(base + "rotation-index", f.rotationIndex());
            List<String> council = new ArrayList<>();
            for (UUID member : f.council()) {
                council.add(member.toString());
            }
            yaml.set(base + "council", council);
            yaml.set(base + "altar-claim", f.altarClaim());
            yaml.set(base + "cursed-altar-claim", f.cursedAltarClaim());
            yaml.set(base + "rite-until", f.riteUntil());
            yaml.set(base + "cursed-active", f.cursedActive());
            for (Map.Entry<UUID, Double> e : f.fiefFunds().entrySet()) {
                yaml.set(base + "fief-funds." + e.getKey(), e.getValue());
            }
            for (Map.Entry<String, UUID> e : f.claimLords().entrySet()) {
                yaml.set(base + "claim-lords." + e.getKey().replace(":", ";"), e.getValue().toString());
            }
            for (Map.Entry<UUID, Long> e : f.traitors().entrySet()) {
                yaml.set(base + "traitors." + e.getKey(), e.getValue());
            }
            for (Map.Entry<UUID, Long> e : f.noRejoin().entrySet()) {
                yaml.set(base + "no-rejoin." + e.getKey(), e.getValue());
            }
            yaml.set(base + "civil-war-immune-until", f.civilWarImmuneUntil());
            yaml.set(base + "peace-since", f.peaceSince());
            yaml.set(base + "overclaim-cooldown-until", f.overclaimCooldownUntil());
            for (Map.Entry<String, Long> e : f.spyCooldowns().entrySet()) {
                yaml.set(base + "spy-cooldowns." + e.getKey().replace(":", ";"), e.getValue());
            }
            List<String> taxed = new ArrayList<>();
            for (UUID member : f.taxedThisCycle()) {
                taxed.add(member.toString());
            }
            yaml.set(base + "taxed-this-cycle", taxed);
            // v1.6.16 TRUST: a shared (unitary) field like the roster - suppressed
            // locally while unitary is on; the shared record is its single home.
            if (!suppressed(unitary, "trusted-players")) {
                List<String> trusted = new ArrayList<>();
                for (UUID t : f.trustedPlayers()) {
                    trusted.add(t.toString());
                }
                yaml.set(base + "trusted-players", trusted);
            }
            // v1.6.17 GROUP TRUST: same shared-field discipline as trusted-players.
            if (!suppressed(unitary, "trusted-factions")) {
                List<String> trustedFactions = new ArrayList<>();
                for (UUID t : f.trustedFactions()) {
                    trustedFactions.add(t.toString());
                }
                yaml.set(base + "trusted-factions", trustedFactions);
            }
            if (!suppressed(unitary, "trusted-companies")) {
                List<String> trustedCompanies = new ArrayList<>();
                for (UUID t : f.trustedCompanies()) {
                    trustedCompanies.add(t.toString());
                }
                yaml.set(base + "trusted-companies", trustedCompanies);
            }
            if (f.hasHome()) {
                yaml.set(base + "home.world", f.homeWorld());
                yaml.set(base + "home.x", f.homeX());
                yaml.set(base + "home.y", f.homeY());
                yaml.set(base + "home.z", f.homeZ());
                yaml.set(base + "home.yaw", (double) f.homeYaw());
                yaml.set(base + "home.pitch", (double) f.homePitch());
            }
            if (!suppressed(unitary, "members")) {
                for (Map.Entry<UUID, Faction.MemberData> e : f.members().entrySet()) {
                    String mb = base + "members." + e.getKey() + ".";
                    yaml.set(mb + "rank", e.getValue().rank.name());
                    yaml.set(mb + "joined-at", e.getValue().joinedAt);
                    yaml.set(mb + "contribution", e.getValue().lifetimeContribution);
                }
            }
            // Phase 10 traditions.
            if (!suppressed(unitary, "traditions")) yaml.set(base + "traditions-visibility", f.traditionsVisibility());
            if (!suppressed(unitary, "traditions")) {
            yaml.set(base + "legacy-slot-earned", f.legacySlotEarned());
            yaml.set(base + "legacy-war-won", f.legacyWarWon());
            yaml.set(base + "legacy-cathedral", f.legacyCathedralRaised());
            yaml.set(base + "legacy-top-prestige", f.legacyTopPrestige());
            yaml.set(base + "identity-crisis-until", f.identityCrisisUntil());
            int ti = 0;
            for (var t : f.traditions()) {
                String tb = base + "traditions." + (ti++) + ".";
                yaml.set(tb + "id", t.traditionId());
                yaml.set(tb + "slot", t.slot());
                yaml.set(tb + "via", t.via());
                yaml.set(tb + "acquired-at", t.acquiredAt());
            }
            for (var e : f.traditionProgress().entrySet()) yaml.set(base + "tradition-progress." + e.getKey(), e.getValue());
            for (var e : f.traditionAvailable().entrySet()) yaml.set(base + "tradition-available." + e.getKey(), e.getValue());
            for (var e : f.traditionCooldowns().entrySet()) yaml.set(base + "tradition-cooldowns." + e.getKey(), e.getValue());
            }
            yaml.set(base + "claims", new ArrayList<>(f.claims()));
            for (Map.Entry<String, Long> e : f.claimTimes().entrySet()) {
                yaml.set(base + "claim-times." + e.getKey().replace(":", ";"), e.getValue());
            }
        }

        for (Map.Entry<String, Relation> e : manager.relations().entrySet()) {
            if (!suppressed(unitary, "relations")) yaml.set("relations." + e.getKey(), e.getValue().name());
        }
        for (Map.Entry<String, FactionManager.WarData> e : manager.wars().entrySet()) {
            if (suppressed(unitary, "wars")) break;
            yaml.set("wars." + e.getKey() + ".since", e.getValue().since);
            yaml.set("wars." + e.getKey() + ".last-action", e.getValue().lastAction);
            yaml.set("wars." + e.getKey() + ".types", e.getValue().types);
            yaml.set("wars." + e.getKey() + ".faith", e.getValue().faithId);
            yaml.set("wars." + e.getKey() + ".call-open", e.getValue().callOpen);
            yaml.set("wars." + e.getKey() + ".score-a", e.getValue().scoreA);
            yaml.set("wars." + e.getKey() + ".score-b", e.getValue().scoreB);
            yaml.set("wars." + e.getKey() + ".applied-terms", e.getValue().appliedTerms);
            yaml.set("wars." + e.getKey() + ".ended-at", e.getValue().endedAt);
            yaml.set("wars." + e.getKey() + ".goals", e.getValue().goals);
            yaml.set("wars." + e.getKey() + ".goal-detail", e.getValue().goalDetail);
        }

        int dsc = 0;
        for (var d : manager.claimDiscoveries()) {
            String db = "claim-discoveries." + (dsc++) + ".";
            yaml.set(db + "claim-key", d.claimKey());
            yaml.set(db + "holder-faction", d.holderFactionId() == null ? null : d.holderFactionId().toString());
            yaml.set(db + "holder-player", d.holderPlayerId() == null ? null : d.holderPlayerId().toString());
            yaml.set(db + "charter", d.charterId());
            yaml.set(db + "window-ends", d.windowEndsAt());
            yaml.set(db + "active", d.charterActive());
            yaml.set(db + "released", d.released());
        }

        int vi = 0;
        for (Vote v : manager.votes()) {
            if (v.resolved()) {
                continue;
            }
            String base = "votes." + (vi++) + ".";
            yaml.set(base + "id", v.id().toString());
            yaml.set(base + "faction", v.factionId().toString());
            yaml.set(base + "type", v.type().name());
            yaml.set(base + "proposer", v.proposer().toString());
            yaml.set(base + "payload", v.payload());
            yaml.set(base + "description", v.description());
            yaml.set(base + "ends-at", v.endsAt());
            yaml.set(base + "required-fraction", v.requiredYesFraction());
            List<String> eligible = new ArrayList<>();
            for (UUID u : v.eligibleVoters()) {
                eligible.add(u.toString());
            }
            yaml.set(base + "eligible", eligible);
            for (Map.Entry<UUID, Boolean> b : v.ballots().entrySet()) {
                yaml.set(base + "ballots." + b.getKey(), b.getValue());
            }
        }

        for (Map.Entry<UUID, List<Double>> e : manager.snapshots().entrySet()) {
            yaml.set("snapshots." + e.getKey(), e.getValue());
        }

        // Phase 2/3/4 manager + politics state.
        int ci = 0;
        for (com.argutus.factions.model.Coup c : manager.coups()) {
            if (c.state() == com.argutus.factions.model.Coup.State.RESOLVED) {
                continue;
            }
            String base = "coups." + (ci++) + ".";
            yaml.set(base + "id", c.id().toString());
            yaml.set(base + "faction", c.factionId().toString());
            yaml.set(base + "plotter", c.plotter().toString());
            yaml.set(base + "route", c.route().name());
            yaml.set(base + "bond", c.bond());
            yaml.set(base + "started-at", c.startedAt());
            yaml.set(base + "state", c.state().name());
            yaml.set(base + "discovered", c.discovered());
            List<String> supporters = new ArrayList<>();
            for (UUID s : c.supporters()) {
                supporters.add(s.toString());
            }
            yaml.set(base + "supporters", supporters);
        }
        int wi = 0;
        for (com.argutus.factions.model.CivilWar w : manager.civilWars()) {
            String base = "civil-wars." + (wi++) + ".";
            yaml.set(base + "id", w.id().toString());
            yaml.set(base + "loyalist", w.loyalistId().toString());
            yaml.set(base + "rebel", w.rebelId().toString());
            yaml.set(base + "ends-at", w.endsAt());
            yaml.set(base + "loyalist-hold", w.loyalistHoldMillis());
            yaml.set(base + "rebel-hold", w.rebelHoldMillis());
            yaml.set(base + "resolved", w.resolved());
            yaml.set(base + "winner", w.winnerId() == null ? null : w.winnerId().toString());
            yaml.set(base + "loser", w.loserId() == null ? null : w.loserId().toString());
            yaml.set(base + "settlement-deadline", w.settlementDeadline());
        }
        for (Map.Entry<UUID, com.argutus.factions.model.Infiltrator> e : manager.infiltrators().entrySet()) {
            String base = "infiltrators." + e.getKey() + ".";
            yaml.set(base + "true-faction", e.getValue().trueFactionId().toString());
            yaml.set(base + "host-faction", e.getValue().hostFactionId().toString());
            yaml.set(base + "planted-at", e.getValue().plantedAt());
            yaml.set(base + "exposure", e.getValue().exposure());
        }
        for (Map.Entry<UUID, List<Map<String, Integer>>> e : manager.compositionSnapshots().entrySet()) {
            int di = 0;
            for (Map<String, Integer> day : e.getValue()) {
                for (Map.Entry<String, Integer> race : day.entrySet()) {
                    yaml.set("composition-snapshots." + e.getKey() + "." + (di) + "." + race.getKey(), race.getValue());
                }
                di++;
            }
        }
        for (Map.Entry<String, Long> e : manager.relationExpiries().entrySet()) {
            yaml.set("relation-expiries." + e.getKey(), e.getValue());
        }
        if (manager.plugin() != null && manager.plugin().politics() != null) {
            for (Map.Entry<UUID, Long> e : manager.plugin().politics().coupCooldowns().entrySet()) {
                yaml.set("coup-cooldowns." + e.getKey(), e.getValue());
            }
            for (Map.Entry<UUID, UUID> e : manager.plugin().politics().pendingPlants().entrySet()) {
                yaml.set("pending-plants." + e.getKey(), e.getValue().toString());
            }
        }

        yaml.set("meta.last-upkeep-date", manager.lastUpkeepDate());
        yaml.set("meta.last-tax-date", manager.lastTaxDate());

        // MED-8 (audit sweep 1.6.2): atomic save - write a temp file in the
        // same directory, then atomic-rename over the live file, so a crash
        // or power loss mid-save can never corrupt the only copy of the
        // dataset. The persisted daily stamps (meta.last-*-date) ride in
        // this same file, unchanged.
        try {
            File parent = file.getAbsoluteFile().getParentFile();
            if (parent != null) {
                parent.mkdirs();
            }
            File tmp = new File(parent, file.getName() + ".tmp");
            yaml.save(tmp);
            try {
                java.nio.file.Files.move(tmp.toPath(), file.toPath(),
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                java.nio.file.Files.move(tmp.toPath(), file.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Could not save " + file, ex);
        }

        // §U1 view write-through: shared fields land in the shared record under
        // spine revision discipline. A contention failure is logged honestly and
        // retried on the next save — never silently treated as saved.
        if (unitary) {
            for (Faction f : manager.factions().values()) {
                try {
                    manager.plugin().unitary().writeThrough(f, manager);
                } catch (RuntimeException ex) {
                    manager.plugin().getLogger().warning("[unitary] write-through failed for " + f.id() + ": " + ex.getMessage());
                }
            }
            // §6: refresh this server's exported claim counts for the peer's combined-sprawl beats.
            manager.plugin().unitary().exportClaimCounts(manager);
        }
    }

    private void saveConstitution(YamlConfiguration yaml, String base,
                                    com.argutus.factions.model.Constitution c, boolean withArchived) {
        yaml.set(base + "government", c.government());
        yaml.set(base + "doc-kind", c.docKind());
        yaml.set(base + "adopted-via", c.adoptedVia().name());
        yaml.set(base + "adopted-at", c.adoptedAt());
        yaml.set(base + "review-pending", c.reviewPending());
        yaml.set(base + "sunset-extensions", c.sunsetExtensions());
        int i = 0;
        for (com.argutus.factions.model.Constitution.Amendment a : c.amendments()) {
            String ab = base + "amendments." + (i++) + ".";
            yaml.set(ab + "article", a.article());
            yaml.set(ab + "text", a.text());
            yaml.set(ab + "via", a.via());
            yaml.set(ab + "at", a.at());
        }
        if (c.pendingAmendment() != null) {
            var p = c.pendingAmendment();
            yaml.set(base + "pending.article", p.article());
            yaml.set(base + "pending.text", p.text());
            yaml.set(base + "pending.via", p.via());
            yaml.set(base + "pending.apply-at", p.applyAt());
            yaml.set(base + "pending.proposer", p.proposer());
        }
        if (withArchived) {
            int j = 0;
            for (com.argutus.factions.model.Constitution old : c.archived()) {
                saveConstitution(yaml, base + "archived." + (j++) + ".", old, false);
            }
        }
    }

    private com.argutus.factions.model.Constitution loadConstitution(YamlConfiguration yaml, String base,
                                                                     boolean withArchived) {
        if (!yaml.contains(base + "government")) {
            return null;
        }
        com.argutus.factions.model.Constitution c = new com.argutus.factions.model.Constitution(
                yaml.getString(base + "government", "monarchy"),
                yaml.getString(base + "doc-kind", "BINDING"),
                com.argutus.factions.model.Constitution.AdoptedVia.valueOf(
                        yaml.getString(base + "adopted-via", "MIGRATION")),
                yaml.getLong(base + "adopted-at", 0));
        c.setReviewPending(yaml.getBoolean(base + "review-pending", false));
        c.setSunsetExtensions(yaml.getInt(base + "sunset-extensions", 0));
        ConfigurationSection amSec = yaml.getConfigurationSection(base + "amendments");
        if (amSec != null) {
            List<String> keys = new ArrayList<>(amSec.getKeys(false));
            keys.sort(java.util.Comparator.comparingInt(Integer::parseInt));
            for (String k : keys) {
                String ab = base + "amendments." + k + ".";
                c.amendments().add(new com.argutus.factions.model.Constitution.Amendment(
                        yaml.getString(ab + "article", ""), yaml.getString(ab + "text", ""),
                        yaml.getString(ab + "via", ""), yaml.getLong(ab + "at", 0)));
            }
        }
        if (yaml.contains(base + "pending.article")) {
            c.setPendingAmendment(new com.argutus.factions.model.Constitution.PendingAmendment(
                    yaml.getString(base + "pending.article", ""), yaml.getString(base + "pending.text", ""),
                    yaml.getString(base + "pending.via", ""), yaml.getLong(base + "pending.apply-at", 0),
                    yaml.getString(base + "pending.proposer", "")));
        }
        if (withArchived) {
            ConfigurationSection arSec = yaml.getConfigurationSection(base + "archived");
            if (arSec != null) {
                List<String> keys = new ArrayList<>(arSec.getKeys(false));
                keys.sort(java.util.Comparator.comparingInt(Integer::parseInt));
                for (String k : keys) {
                    var old = loadConstitution(yaml, base + "archived." + k + ".", false);
                    if (old != null) c.archived().add(old);
                }
            }
        }
        return c;
    }

    private void saveMilitary(YamlConfiguration yaml, String base, Faction f) {
        var ms = f.military();
        yaml.set(base + "approach-active", ms.approachActive());
        yaml.set(base + "approach-coup", ms.approachCoupId() == null ? null : ms.approachCoupId().toString());
        for (var e : ms.approachChoices().entrySet()) yaml.set(base + "approach." + e.getKey(), e.getValue());
        yaml.set(base + "crisis-kind", ms.crisisKind()); yaml.set(base + "crisis-path", ms.crisisPath()); yaml.set(base + "crisis-since", ms.crisisSince());
        yaml.set(base + "prestige", ms.prestige()); yaml.set(base + "wars-won", ms.warsWon()); yaml.set(base + "wars-lost", ms.warsLost());
        yaml.set(base + "monuments", ms.monuments()); yaml.set(base + "humiliated", ms.humiliated());
        yaml.set(base + "commend-day", ms.commendDay()); yaml.set(base + "commendations-today", ms.commendationsToday());
        yaml.set(base + "last-payroll-total", ms.lastPayrollTotal()); yaml.set(base + "last-payroll-met", ms.lastPayrollMet());
        yaml.set(base + "last-muster-at", ms.lastMusterAt()); yaml.set(base + "rally-point", ms.rallyPoint());
        yaml.set(base + "reports", new ArrayList<>(ms.reports()));
        for (var e : ms.soldiers().entrySet()) {
            String b = base + "soldiers." + e.getKey() + "."; var s = e.getValue();
            yaml.set(b + "rank", s.rank().name()); yaml.set(b + "status", s.status().name()); yaml.set(b + "enlisted-at", s.enlistedAt());
            yaml.set(b + "service-days", s.serviceDays()); yaml.set(b + "musters-answered", s.mustersAnswered()); yaml.set(b + "musters-called", s.mustersCalled());
            yaml.set(b + "battles", s.battles()); yaml.set(b + "defense-events", s.defenseEvents()); yaml.set(b + "training", s.trainingCycles());
            yaml.set(b + "commendations", s.commendations()); yaml.set(b + "arrears", s.arrears()); yaml.set(b + "arrears-days", s.arrearsDays());
            yaml.set(b + "posting-kind", s.postingKind()); yaml.set(b + "posting-target", s.postingTarget()); yaml.set(b + "royal-guard", s.royalGuard());
            yaml.set(b + "pension", s.pensionCredited()); yaml.set(b + "demotion-cause", s.lastDemotionCause());
            yaml.set(b + "approval-pending", s.promotionApprovalPending()); yaml.set(b + "muster-pending", s.musterAlertPending()); yaml.set(b + "term-end", s.termEndAt());
        }
        int pi = 0;
        for (var p : ms.parties()) {
            String b = base + "parties." + (pi++) + ".";
            yaml.set(b + "id", p.id().toString()); yaml.set(b + "issuer", p.issuer() == null ? null : p.issuer().toString());
            yaml.set(b + "issuer-name", p.issuerName()); yaml.set(b + "order", p.order().name()); yaml.set(b + "roe", p.roe().name());
            yaml.set(b + "target", p.target()); yaml.set(b + "commander", p.fieldCommander()); yaml.set(b + "members", new ArrayList<>(p.members()));
            yaml.set(b + "leader-present", p.leaderPresent()); yaml.set(b + "officer-present", p.officerPresent());
            yaml.set(b + "dispatched-at", p.dispatchedAt()); yaml.set(b + "status", p.status());
        }
    }

    private void loadMilitary(YamlConfiguration yaml, String base, Faction f) {
        var ms = f.military();
        ms.setApproachActive(yaml.getBoolean(base + "approach-active", false));
        String ac = yaml.getString(base + "approach-coup", null); if (ac != null) ms.setApproachCoupId(UUID.fromString(ac));
        ConfigurationSection ap = yaml.getConfigurationSection(base + "approach");
        if (ap != null) for (String k : ap.getKeys(false)) ms.approachChoices().put(UUID.fromString(k), yaml.getString(base + "approach." + k, ""));
        ms.setCrisisKind(yaml.getString(base + "crisis-kind", "NONE")); ms.setCrisisPath(yaml.getString(base + "crisis-path", ""));
        ms.setCrisisSince(yaml.getLong(base + "crisis-since", 0));
        ms.setPrestige(yaml.getDouble(base + "prestige", 0)); ms.setWarsWon(yaml.getInt(base + "wars-won", 0)); ms.setWarsLost(yaml.getInt(base + "wars-lost", 0));
        ms.setMonuments(yaml.getInt(base + "monuments", 0)); ms.setHumiliated(yaml.getBoolean(base + "humiliated", false));
        ms.setCommendDay(yaml.getString(base + "commend-day", "")); ms.setCommendationsToday(yaml.getInt(base + "commendations-today", 0));
        ms.setLastPayrollTotal(yaml.getDouble(base + "last-payroll-total", 0)); ms.setLastPayrollMet(yaml.getBoolean(base + "last-payroll-met", true));
        ms.setLastMusterAt(yaml.getLong(base + "last-muster-at", 0)); ms.setRallyPoint(yaml.getString(base + "rally-point", ""));
        for (String r : yaml.getStringList(base + "reports")) ms.reports().add(r);
        ConfigurationSection sec = yaml.getConfigurationSection(base + "soldiers");
        if (sec != null) for (String k : sec.getKeys(false)) {
            String b = base + "soldiers." + k + ".";
            var s = new com.argutus.factions.model.Soldier(UUID.fromString(k),
                    com.argutus.factions.logic.MilitaryMath.Rank.valueOf(yaml.getString(b + "rank", "RECRUIT")), yaml.getLong(b + "enlisted-at", 0));
            s.setStatus(com.argutus.factions.model.Soldier.Status.valueOf(yaml.getString(b + "status", "ACTIVE")));
            s.setServiceDays(yaml.getInt(b + "service-days", 0)); s.setMustersAnswered(yaml.getInt(b + "musters-answered", 0)); s.setMustersCalled(yaml.getInt(b + "musters-called", 0));
            s.setBattles(yaml.getInt(b + "battles", 0)); s.setDefenseEvents(yaml.getInt(b + "defense-events", 0)); s.setTrainingCycles(yaml.getInt(b + "training", 0));
            s.setCommendations(yaml.getInt(b + "commendations", 0)); s.setArrears(yaml.getDouble(b + "arrears", 0)); s.setArrearsDays(yaml.getInt(b + "arrears-days", 0));
            s.setPostingKind(yaml.getString(b + "posting-kind", "")); s.setPostingTarget(yaml.getString(b + "posting-target", "")); s.setRoyalGuard(yaml.getBoolean(b + "royal-guard", false));
            s.setPensionCredited(yaml.getBoolean(b + "pension", false)); s.setLastDemotionCause(yaml.getString(b + "demotion-cause", ""));
            s.setPromotionApprovalPending(yaml.getBoolean(b + "approval-pending", false)); s.setMusterAlertPending(yaml.getBoolean(b + "muster-pending", false)); s.setTermEndAt(yaml.getLong(b + "term-end", 0));
            ms.soldiers().put(s.player(), s);
        }
        ConfigurationSection ps = yaml.getConfigurationSection(base + "parties");
        if (ps != null) for (String k : ps.getKeys(false)) {
            String b = base + "parties." + k + ".";
            String iss = yaml.getString(b + "issuer", null);
            var p = new com.argutus.factions.model.WarParty(UUID.fromString(yaml.getString(b + "id")), f.id(),
                    iss == null ? null : UUID.fromString(iss), yaml.getString(b + "issuer-name", ""), yaml.getLong(b + "dispatched-at", 0));
            p.setOrder(com.argutus.factions.logic.MusterMath.OrderType.valueOf(yaml.getString(b + "order", "DEFEND")));
            p.setRoe(com.argutus.factions.logic.MusterMath.Roe.valueOf(yaml.getString(b + "roe", "SOLDIERS_ONLY")));
            p.setTarget(yaml.getString(b + "target", "")); p.setFieldCommander(yaml.getString(b + "commander", ""));
            p.members().addAll(yaml.getStringList(b + "members"));
            p.setLeaderPresent(yaml.getBoolean(b + "leader-present", false)); p.setOfficerPresent(yaml.getBoolean(b + "officer-present", false));
            p.setStatus(yaml.getString(b + "status", "ACTIVE"));
            ms.parties().add(p);
        }
    }

    public void load(FactionManager manager) {
        if (!file.exists()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);

        ConfigurationSection factionsSec = yaml.getConfigurationSection("factions");
        if (factionsSec != null) {
            for (String key : factionsSec.getKeys(false)) {
                String base = "factions." + key + ".";
                UUID id = UUID.fromString(key);
                // §U1 fix wave: identity fields (name/government/title/leader) are
                // suppressed locally while unitary is on — the load-fresh refresh at
                // the end of load() applies the shared record over these defaults.
                // The leader must therefore load null-safely (placeholder, replaced
                // by the refresh whenever a shared record exists).
                String leaderStr = yaml.getString(base + "leader");
                Faction f = new Faction(id,
                        yaml.getString(base + "name", key),
                        yaml.getString(base + "government", "monarchy"),
                        yaml.getString(base + "title", ""),
                        leaderStr == null ? new UUID(0L, 0L) : UUID.fromString(leaderStr),
                        yaml.getLong(base + "created-at", System.currentTimeMillis()));
                f.setDescription(yaml.getString(base + "description", ""));
                f.treasury().setBalance(yaml.getDouble(base + "treasury", 0.0));
                f.setRealmFund(yaml.getDouble(base + "realm-fund", 0.0)); // 1.6.19, absent = 0
                f.setTaxRate(yaml.getDouble(base + "tax-rate", 0.15));
                f.setOpen(yaml.getBoolean(base + "open", false));
                f.setGovChangeCooldownUntil(yaml.getLong(base + "gov-cooldown-until", 0));
                f.setTransitionUntil(yaml.getLong(base + "transition-until", 0));
                f.setOfflineWarnedAt(yaml.getLong(base + "offline-warned-at", 0));
                f.setUpkeepDebtSince(yaml.getLong(base + "upkeep-debt-since", 0));
                f.setPresidentTermEnd(yaml.getLong(base + "president-term-end", 0));
                f.setLuckUntil(yaml.getLong(base + "luck-until", 0));
                // v1.4.0: succession + constitution.
                f.setLastLeaderActivity(yaml.getLong(base + "last-leader-activity", 0));
                String heir = yaml.getString(base + "heir", null);
                if (heir != null) f.setHeirUuid(UUID.fromString(heir));
                f.setInterimSince(yaml.getLong(base + "interim-since", 0));
                f.setSuccessionNoticeSent(yaml.getBoolean(base + "succession-notice-sent", false));
                f.setSuccessionVotePending(yaml.getBoolean(base + "succession-vote-pending", false));
                String iDay = yaml.getString(base + "interim-spend-day", "");
                double iToday = yaml.getDouble(base + "interim-spend-today", 0.0);
                if (!iDay.isEmpty() && iToday > 0) f.recordInterimSpend(iDay, iToday);
                for (String h : yaml.getStringList(base + "succession-history")) f.successionHistory().add(h);
                f.setConstitution(loadConstitution(yaml, base + "constitution.", true));
                loadMilitary(yaml, base + "military.", f);
                // Phase 10 traditions.
                f.setTraditionsVisibility(yaml.getString(base + "traditions-visibility", "PUBLIC"));
                f.setLegacySlotEarned(yaml.getBoolean(base + "legacy-slot-earned", false));
                f.setLegacyWarWon(yaml.getBoolean(base + "legacy-war-won", false));
                f.setLegacyCathedralRaised(yaml.getBoolean(base + "legacy-cathedral", false));
                f.setLegacyTopPrestige(yaml.getBoolean(base + "legacy-top-prestige", false));
                f.setIdentityCrisisUntil(yaml.getLong(base + "identity-crisis-until", 0));
                ConfigurationSection tradSec = yaml.getConfigurationSection(base + "traditions");
                if (tradSec != null) for (String k : tradSec.getKeys(false)) {
                    String tb = base + "traditions." + k + ".";
                    f.traditions().add(new Faction.TraditionSlot(
                            yaml.getString(tb + "id", ""), yaml.getInt(tb + "slot", 0),
                            yaml.getString(tb + "via", "DEED"), yaml.getLong(tb + "acquired-at", 0)));
                }
                ConfigurationSection progSec = yaml.getConfigurationSection(base + "tradition-progress");
                if (progSec != null) for (String k : progSec.getKeys(false)) f.traditionProgress().put(k, yaml.getDouble(base + "tradition-progress." + k, 0));
                ConfigurationSection availSec = yaml.getConfigurationSection(base + "tradition-available");
                if (availSec != null) for (String k : availSec.getKeys(false)) f.traditionAvailable().put(k, yaml.getLong(base + "tradition-available." + k, 0));
                ConfigurationSection coolSec = yaml.getConfigurationSection(base + "tradition-cooldowns");
                if (coolSec != null) for (String k : coolSec.getKeys(false)) f.traditionCooldowns().put(Integer.parseInt(k), yaml.getLong(base + "tradition-cooldowns." + k, 0));
                // Phase 2/3/4 faction state.
                f.setDoctrineId(yaml.getString(base + "doctrine", "none"));
                f.setDoctrineCooldownUntil(yaml.getLong(base + "doctrine-cooldown-until", 0));
                f.setCompositionStatus(yaml.getString(base + "composition-status", "FOUNDING"));
                f.setCompositionRace(yaml.getString(base + "composition-race", null));
                f.setCompositionShare(yaml.getDouble(base + "composition-share", 0));
                f.setCompositionDistinctRaces(yaml.getInt(base + "composition-distinct", 0));
                f.setWatchEnabled(yaml.getBoolean(base + "watch-enabled", false));
                f.setVampireWelcome(yaml.getBoolean(base + "vampire-welcome", false));
                f.setWerewolfWelcome(yaml.getBoolean(base + "werewolf-welcome", false));
                f.setSabotageUntil(yaml.getLong(base + "sabotage-until", 0));
                f.setDecapitatedUntil(yaml.getLong(base + "decapitated-until", 0));
                f.setDecapitateImmuneUntil(yaml.getLong(base + "decapitate-immune-until", 0));
                f.setAlertImmuneUntil(yaml.getLong(base + "alert-immune-until", 0));
                f.setInciteUntil(yaml.getLong(base + "incite-until", 0));
                f.setInstabilityUntil(yaml.getLong(base + "instability-until", 0));
                String deputy = yaml.getString(base + "deputy", null);
                if (deputy != null) {
                    f.setDeputy(UUID.fromString(deputy));
                }
                f.setRotationIndex(yaml.getInt(base + "rotation-index", 0));
                for (String member : yaml.getStringList(base + "council")) {
                    f.council().add(UUID.fromString(member));
                }
                f.setAltarClaim(yaml.getString(base + "altar-claim", null));
                f.setCursedAltarClaim(yaml.getString(base + "cursed-altar-claim", null));
                f.setRiteUntil(yaml.getLong(base + "rite-until", 0));
                f.setCursedActive(yaml.getBoolean(base + "cursed-active", false));
                ConfigurationSection fiefSec = yaml.getConfigurationSection(base + "fief-funds");
                if (fiefSec != null) {
                    for (String k : fiefSec.getKeys(false)) {
                        f.fiefFunds().put(UUID.fromString(k), yaml.getDouble(base + "fief-funds." + k, 0));
                    }
                }
                ConfigurationSection lordsSec = yaml.getConfigurationSection(base + "claim-lords");
                if (lordsSec != null) {
                    for (String k : lordsSec.getKeys(false)) {
                        f.claimLords().put(k.replace(";", ":"),
                                UUID.fromString(yaml.getString(base + "claim-lords." + k)));
                    }
                }
                ConfigurationSection traitorSec = yaml.getConfigurationSection(base + "traitors");
                if (traitorSec != null) {
                    for (String k : traitorSec.getKeys(false)) {
                        f.traitors().put(UUID.fromString(k), yaml.getLong(base + "traitors." + k, 0));
                    }
                }
                ConfigurationSection noRejoinSec = yaml.getConfigurationSection(base + "no-rejoin");
                if (noRejoinSec != null) {
                    for (String k : noRejoinSec.getKeys(false)) {
                        f.noRejoin().put(UUID.fromString(k), yaml.getLong(base + "no-rejoin." + k, 0));
                    }
                }
                f.setCivilWarImmuneUntil(yaml.getLong(base + "civil-war-immune-until", 0));
                f.setPeaceSince(yaml.getLong(base + "peace-since", f.createdAt()));
                f.setOverclaimCooldownUntil(yaml.getLong(base + "overclaim-cooldown-until", 0));
                ConfigurationSection spySec = yaml.getConfigurationSection(base + "spy-cooldowns");
                if (spySec != null) {
                    for (String k : spySec.getKeys(false)) {
                        f.spyCooldowns().put(k.replace(";", ":"), yaml.getLong(base + "spy-cooldowns." + k, 0));
                    }
                }
                for (String member : yaml.getStringList(base + "taxed-this-cycle")) {
                    f.taxedThisCycle().add(UUID.fromString(member));
                }
                // v1.6.16 TRUST: absent on pre-1.6.16 data - defaults to empty.
                for (String t : yaml.getStringList(base + "trusted-players")) {
                    f.trustedPlayers().add(UUID.fromString(t));
                }
                // v1.6.17 GROUP TRUST: absent on pre-1.6.17 data - defaults to empty.
                for (String t : yaml.getStringList(base + "trusted-factions")) {
                    f.trustedFactions().add(UUID.fromString(t));
                }
                for (String t : yaml.getStringList(base + "trusted-companies")) {
                    f.trustedCompanies().add(UUID.fromString(t));
                }
                // Restore president spend tracking through the public recorder API shape.
                String spendDay = yaml.getString(base + "president-spend-day", "");
                double spendToday = yaml.getDouble(base + "president-spend-today", 0.0);
                if (!spendDay.isEmpty() && spendToday > 0) {
                    f.recordPresidentSpend(spendDay, spendToday);
                }
                if (yaml.contains(base + "home.world")) {
                    f.setHome(yaml.getString(base + "home.world"),
                            yaml.getDouble(base + "home.x"), yaml.getDouble(base + "home.y"),
                            yaml.getDouble(base + "home.z"),
                            (float) yaml.getDouble(base + "home.yaw"), (float) yaml.getDouble(base + "home.pitch"));
                }
                ConfigurationSection membersSec = yaml.getConfigurationSection(base + "members");
                if (membersSec != null) {
                    for (String mKey : membersSec.getKeys(false)) {
                        UUID memberId = UUID.fromString(mKey);
                        Faction.MemberData data = new Faction.MemberData(
                                Rank.fromName(yaml.getString(base + "members." + mKey + ".rank", "MEMBER")),
                                yaml.getLong(base + "members." + mKey + ".joined-at", System.currentTimeMillis()));
                        data.lifetimeContribution = yaml.getDouble(base + "members." + mKey + ".contribution", 0.0);
                        f.members().put(memberId, data);
                    }
                }
                for (String claim : yaml.getStringList(base + "claims")) {
                    f.claims().add(claim);
                }
                ConfigurationSection timesSec = yaml.getConfigurationSection(base + "claim-times");
                if (timesSec != null) {
                    for (String tKey : timesSec.getKeys(false)) {
                        f.claimTimes().put(tKey.replace(";", ":"), yaml.getLong(base + "claim-times." + tKey, 0));
                    }
                }
                manager.registerLoaded(f);
            }
        }

        ConfigurationSection relSec = yaml.getConfigurationSection("relations");
        if (relSec != null) {
            for (String key : relSec.getKeys(false)) {
                manager.relations().put(key, Relation.fromName(yaml.getString("relations." + key)));
            }
        }
        ConfigurationSection warSec = yaml.getConfigurationSection("wars");
        if (warSec != null) {
            for (String key : warSec.getKeys(false)) {
                FactionManager.WarData war = new FactionManager.WarData();
                war.since = yaml.getLong("wars." + key + ".since", System.currentTimeMillis());
                war.lastAction = yaml.getLong("wars." + key + ".last-action", war.since);
                war.types = yaml.getString("wars." + key + ".types", "TERRITORIAL");
                war.faithId = yaml.getString("wars." + key + ".faith", "");
                war.callOpen = yaml.getBoolean("wars." + key + ".call-open", false);
                war.scoreA = yaml.getDouble("wars." + key + ".score-a", 0.0);
                war.scoreB = yaml.getDouble("wars." + key + ".score-b", 0.0);
                war.appliedTerms = yaml.getString("wars." + key + ".applied-terms", "");
                war.endedAt = yaml.getLong("wars." + key + ".ended-at", 0L);
                war.goals = yaml.getString("wars." + key + ".goals", "");
                war.goalDetail = yaml.getString("wars." + key + ".goal-detail", "");
                manager.wars().put(key, war);
            }
        }
        ConfigurationSection voteSec = yaml.getConfigurationSection("votes");
        if (voteSec != null) {
            for (String key : voteSec.getKeys(false)) {
                String base = "votes." + key + ".";
                Vote v = new Vote(UUID.fromString(yaml.getString(base + "id")),
                        UUID.fromString(yaml.getString(base + "faction")),
                        Vote.Type.valueOf(yaml.getString(base + "type", "TAX")),
                        UUID.fromString(yaml.getString(base + "proposer")),
                        yaml.getString(base + "payload", ""),
                        yaml.getString(base + "description", ""),
                        yaml.getLong(base + "ends-at", 0));
                ConfigurationSection ballots = yaml.getConfigurationSection(base + "ballots");
                if (ballots != null) {
                    for (String bKey : ballots.getKeys(false)) {
                        v.ballots().put(UUID.fromString(bKey), yaml.getBoolean(base + "ballots." + bKey));
                    }
                }
                v.setRequiredYesFraction(yaml.getDouble(base + "required-fraction", 0.5));
                for (String u : yaml.getStringList(base + "eligible")) {
                    v.eligibleVoters().add(UUID.fromString(u));
                }
                manager.votes().add(v);
            }
        }
        ConfigurationSection coupSec = yaml.getConfigurationSection("coups");
        if (coupSec != null) {
            for (String key : coupSec.getKeys(false)) {
                String base = "coups." + key + ".";
                com.argutus.factions.model.Coup c = new com.argutus.factions.model.Coup(
                        UUID.fromString(yaml.getString(base + "id")),
                        UUID.fromString(yaml.getString(base + "faction")),
                        UUID.fromString(yaml.getString(base + "plotter")),
                        com.argutus.factions.model.Coup.Route.valueOf(yaml.getString(base + "route", "PALACE")),
                        yaml.getDouble(base + "bond", 0),
                        yaml.getLong(base + "started-at", System.currentTimeMillis()));
                c.setState(com.argutus.factions.model.Coup.State.valueOf(yaml.getString(base + "state", "GATHERING")));
                c.setDiscovered(yaml.getBoolean(base + "discovered", false));
                for (String s : yaml.getStringList(base + "supporters")) {
                    c.supporters().add(UUID.fromString(s));
                }
                manager.coups().add(c);
            }
        }
        ConfigurationSection cwSec = yaml.getConfigurationSection("civil-wars");
        if (cwSec != null) {
            for (String key : cwSec.getKeys(false)) {
                String base = "civil-wars." + key + ".";
                com.argutus.factions.model.CivilWar w = new com.argutus.factions.model.CivilWar(
                        UUID.fromString(yaml.getString(base + "id")),
                        UUID.fromString(yaml.getString(base + "loyalist")),
                        UUID.fromString(yaml.getString(base + "rebel")),
                        yaml.getLong(base + "ends-at", 0));
                w.setLoyalistHoldMillis(yaml.getLong(base + "loyalist-hold", 0));
                w.setRebelHoldMillis(yaml.getLong(base + "rebel-hold", 0));
                w.setResolved(yaml.getBoolean(base + "resolved", false));
                String winner = yaml.getString(base + "winner", null);
                String loser = yaml.getString(base + "loser", null);
                if (winner != null) {
                    w.setWinnerId(UUID.fromString(winner));
                }
                if (loser != null) {
                    w.setLoserId(UUID.fromString(loser));
                }
                w.setSettlementDeadline(yaml.getLong(base + "settlement-deadline", 0));
                manager.civilWars().add(w);
            }
        }
        ConfigurationSection infSec = yaml.getConfigurationSection("infiltrators");
        if (infSec != null) {
            for (String key : infSec.getKeys(false)) {
                String base = "infiltrators." + key + ".";
                com.argutus.factions.model.Infiltrator inf = new com.argutus.factions.model.Infiltrator(
                        UUID.fromString(key),
                        UUID.fromString(yaml.getString(base + "true-faction")),
                        UUID.fromString(yaml.getString(base + "host-faction")),
                        yaml.getLong(base + "planted-at", System.currentTimeMillis()));
                inf.setExposure(yaml.getInt(base + "exposure", 0));
                manager.infiltrators().put(inf.agent(), inf);
            }
        }
        ConfigurationSection compSec = yaml.getConfigurationSection("composition-snapshots");
        if (compSec != null) {
            for (String factionKey : compSec.getKeys(false)) {
                ConfigurationSection daysSec = compSec.getConfigurationSection(factionKey);
                if (daysSec == null) {
                    continue;
                }
                List<Map<String, Integer>> days = new ArrayList<>();
                List<String> dayKeys = new ArrayList<>(daysSec.getKeys(false));
                dayKeys.sort(java.util.Comparator.comparingInt(Integer::parseInt));
                for (String dayKey : dayKeys) {
                    ConfigurationSection races = daysSec.getConfigurationSection(dayKey);
                    if (races == null) {
                        continue;
                    }
                    Map<String, Integer> day = new java.util.LinkedHashMap<>();
                    for (String race : races.getKeys(false)) {
                        day.put(race, races.getInt(race, 0));
                    }
                    days.add(day);
                }
                manager.compositionSnapshots().put(UUID.fromString(factionKey), days);
            }
        }
        ConfigurationSection expirySec = yaml.getConfigurationSection("relation-expiries");
        if (expirySec != null) {
            for (String key : expirySec.getKeys(false)) {
                manager.relationExpiries().put(key, yaml.getLong("relation-expiries." + key, 0));
            }
        }
        // Politics state loads lazily: the store runs before PoliticsEngine exists,
        // so stash coup cooldowns / pending plants on the manager via the plugin later.
        ConfigurationSection ccSec = yaml.getConfigurationSection("coup-cooldowns");
        if (ccSec != null) {
            for (String key : ccSec.getKeys(false)) {
                pendingCoupCooldowns.put(UUID.fromString(key), yaml.getLong("coup-cooldowns." + key, 0));
            }
        }
        ConfigurationSection ppSec = yaml.getConfigurationSection("pending-plants");
        if (ppSec != null) {
            for (String key : ppSec.getKeys(false)) {
                pendingPlants.put(UUID.fromString(key), UUID.fromString(yaml.getString("pending-plants." + key)));
            }
        }
        ConfigurationSection snapSec = yaml.getConfigurationSection("snapshots");
        if (snapSec != null) {
            for (String key : snapSec.getKeys(false)) {
                manager.snapshots().put(UUID.fromString(key), yaml.getDoubleList("snapshots." + key));
            }
        }
        ConfigurationSection discSec = yaml.getConfigurationSection("claim-discoveries");
        if (discSec != null) for (String k : discSec.getKeys(false)) {
            String db = "claim-discoveries." + k + ".";
            String hf = yaml.getString(db + "holder-faction", null);
            String hp = yaml.getString(db + "holder-player", null);
            manager.claimDiscoveries().add(new com.argutus.factions.logic.ClaimVeto.Discovery(
                    yaml.getString(db + "claim-key", ""), hf == null ? null : UUID.fromString(hf),
                    hp == null ? null : UUID.fromString(hp), yaml.getString(db + "charter", ""),
                    yaml.getLong(db + "window-ends", 0), yaml.getBoolean(db + "active", true),
                    yaml.getBoolean(db + "released", false)));
        }
        manager.setLastUpkeepDate(yaml.getString("meta.last-upkeep-date", ""));
        manager.setLastTaxDate(yaml.getString("meta.last-tax-date", ""));

        // §U1 view refresh: shared fields are read LOAD-FRESH from the shared
        // record and applied over the local migration copy (§5). Factions with
        // no shared record yet keep their local (1.6.11-era) state until the
        // first save writes them through — the migration path of §7.
        if (unitaryOn(manager)) {
            for (Faction f : manager.factions().values()) {
                try {
                    manager.plugin().unitary().fresh(f.id())
                            .ifPresent(rec -> manager.plugin().unitary().applyTo(rec, f, manager));
                } catch (RuntimeException ex) {
                    manager.plugin().getLogger().severe("[unitary] shared record for " + f.id()
                            + " is unreadable — faction reported broken, local claims keep protecting their ground: " + ex.getMessage());
                }
            }
        }
    }
}

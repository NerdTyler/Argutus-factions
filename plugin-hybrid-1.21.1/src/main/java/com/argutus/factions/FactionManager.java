package com.argutus.factions;

import com.argutus.factions.gov.GovRegistry;
import com.argutus.factions.gov.GovernmentModule;
import com.argutus.factions.gov.JuntaModule;
import com.argutus.factions.gov.MonarchyModule;
import com.argutus.factions.gov.RepublicModule;
import com.argutus.factions.hook.FactionEvents;
import com.argutus.factions.hook.FaithHook;
import com.argutus.factions.hook.RacesHook;
import com.argutus.factions.hook.SkillsHook;
import com.argutus.factions.logic.ClaimCost;
import com.argutus.factions.logic.CompositionMath;
import com.argutus.factions.logic.DoctrineEffects;
import com.argutus.factions.logic.TaxMath;
import com.argutus.factions.logic.UpkeepMath;
import com.argutus.factions.model.CivilWar;
import com.argutus.factions.model.CompositionStatus;
import com.argutus.factions.model.Coup;
import com.argutus.factions.model.Faction;
import com.argutus.factions.model.Infiltrator;
import com.argutus.factions.model.Rank;
import com.argutus.factions.model.Relation;
import com.argutus.factions.model.Vote;
import com.argutus.factions.store.FactionStore;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Owns all live faction state and the daily/weekly engines (upkeep, snapshots, tax, wars, votes). */
public final class FactionManager {

    /**
     * One war between a pair of factions. Pair-key convention: the key is the two
     * faction ids sorted as strings joined by '|' — scoreA always belongs to the
     * faction whose id sorts FIRST in the key, scoreB to the other.
     * types is a comma-joined set (TERRITORIAL, RELIGIOUS); old saves load with
     * the TERRITORIAL default.
     */
    public static final class WarData {
        public long since;
        public long lastAction;
        public String types = "TERRITORIAL";
        public String faithId = "";
        public boolean callOpen;
        public double scoreA;
        public double scoreB;
        public String appliedTerms = "";
        /** Phase 9 war goals: comma-joined goal ids beside TERRITORIAL/RELIGIOUS (LIMITED wars). */
        public String goals = "";
        /** Goal detail text (named resource claim / route / warehouse), free text. */
        public String goalDetail = "";
        public boolean hasGoal(String g) { return com.argutus.factions.logic.ReligiousWarMath.hasType(goals, g); }
        public long endedAt;

        public boolean hasType(String t) { return com.argutus.factions.logic.ReligiousWarMath.hasType(types, t); }
        public void addType(String t) { types = com.argutus.factions.logic.ReligiousWarMath.addType(types, t); }
        public boolean isReligious() { return hasType("RELIGIOUS"); }
        public boolean isReligiousOnly() { return isReligious() && !hasType("TERRITORIAL"); }
        public void addAppliedTerm(String t) { appliedTerms = com.argutus.factions.logic.ReligiousWarMath.addType(appliedTerms, t); }
        /** This faction's war score under the pair-key convention (A = first-sorted id). */
        public double scoreFor(String pairKey, UUID factionId) {
            String first = pairKey.split("\\|")[0];
            return factionId.toString().equals(first) ? scoreA : scoreB;
        }
    }

    public static final class Invite {
        public final UUID factionId;
        public final long expires;

        public Invite(UUID factionId, long expires) {
            this.factionId = factionId;
            this.expires = expires;
        }
    }

    public static final class Duel {
        public final UUID challenger;
        public final UUID warlord;
        public final UUID factionId;
        public final long expires;

        public Duel(UUID challenger, UUID warlord, UUID factionId, long expires) {
            this.challenger = challenger;
            this.warlord = warlord;
            this.factionId = factionId;
            this.expires = expires;
        }
    }

    public enum ChatMode { PUBLIC, FACTION, ALLY }

    private final ArgutusFactions plugin;
    private final GovRegistry govs;
    private final FactionStore store;
    private Economy economy;

    private final Map<UUID, Faction> factions = new LinkedHashMap<>();
    private final Map<UUID, UUID> playerFaction = new HashMap<>();
    private final Map<String, UUID> claimOwner = new HashMap<>();
    private final Map<String, Relation> relations = new HashMap<>();
    private final Map<String, WarData> wars = new HashMap<>();
    private final List<Vote> votes = new ArrayList<>();
    private final Map<UUID, Invite> invites = new HashMap<>();
    private final Map<UUID, List<Double>> snapshots = new HashMap<>();
    private final Map<UUID, ChatMode> chatModes = new HashMap<>();
    private final Set<UUID> bypass = new java.util.HashSet<>();
    private final Map<UUID, Duel> duels = new HashMap<>();
    private String lastUpkeepDate = "";
    private String lastTaxDate = "";

    // ---------- Phase 2/3/4 state ----------
    private final RacesHook racesHook;
    private final SkillsHook skillsHook;
    private final FaithHook faithHook;
    /** Pending religious-war declarations awaiting a passed WAR vote: faction id -> "faithId|dual". */
    private final Map<UUID, String> pendingReligiousWars = new HashMap<>();
    private final List<Coup> coups = new ArrayList<>();
    private final List<CivilWar> civilWars = new ArrayList<>();
    private final Map<UUID, Infiltrator> infiltrators = new HashMap<>();
    /** Daily racial composition snapshots per faction (race id -> count), capped at 7 days. */
    private final Map<UUID, List<Map<String, Integer>>> compositionSnapshots = new HashMap<>();
    /** Truce expiry per relation pair key (Warband 3d, Anarchist 24h handshakes). */
    private final Map<String, Long> relationExpiries = new HashMap<>();

    public FactionManager(ArgutusFactions plugin, GovRegistry govs, FactionStore store) {
        this.plugin = plugin;
        this.govs = govs;
        this.store = store;
        this.racesHook = new RacesHook(plugin.getLogger());
        this.skillsHook = new SkillsHook(plugin.getLogger());
        this.faithHook = new FaithHook(plugin.getLogger());
    }

    public ArgutusFactions plugin() { return plugin; }
    private MilitaryRuntime militaryRuntime;
    public MilitaryRuntime militaryRuntime() { if (militaryRuntime == null) militaryRuntime = new MilitaryRuntime(this); return militaryRuntime; }
    private com.argutus.factions.hook.NpcsHook npcsHook;
    public com.argutus.factions.hook.NpcsHook npcsHook() { if (npcsHook == null) npcsHook = new com.argutus.factions.hook.NpcsHook(plugin.getLogger()); return npcsHook; }
    private com.argutus.factions.hook.LettersHook lettersHook;
    private com.argutus.factions.hook.CompaniesHook companiesHook;
    public com.argutus.factions.hook.CompaniesHook companiesHook() { if (companiesHook == null) companiesHook = new com.argutus.factions.hook.CompaniesHook(plugin.getLogger()); return companiesHook; }
    private com.argutus.factions.hook.MmoHook mmoHook;
    public com.argutus.factions.hook.MmoHook mmoHook() { if (mmoHook == null) mmoHook = new com.argutus.factions.hook.MmoHook(plugin.getLogger()); return mmoHook; }

    public com.argutus.factions.hook.LettersHook lettersHook() { if (lettersHook == null) lettersHook = new com.argutus.factions.hook.LettersHook(plugin.getLogger()); return lettersHook; }
    /** Pending LETTER-form declarations awaiting a passed WAR vote: faction id -> "targetId|channel". */
    private final Map<UUID, String> pendingLetterWars = new HashMap<>();
    public void setPendingLetterWar(UUID factionId, UUID targetId, String channel) { pendingLetterWars.put(factionId, targetId + "|" + channel); }
    public String consumePendingLetterWar(UUID factionId) { return pendingLetterWars.remove(factionId); }
    /** Dispatch a declaration BY LETTER through ArgutusLetters (Tier 2 DECLARATION). Returns the letter id or null. */
    public String dispatchDeclarationLetter(org.bukkit.entity.Player sender, Faction from, Faction target, String channel) {
        String body = "Declaration of war from " + from.name() + " upon " + target.name()
                + ", dispatched by letter under the section L7 forms.";
        return lettersHook().dispatchDeclaration(sender, target.id(), target.name(), channel, body);
    }
    private com.argutus.factions.hook.BlockadesHook blockadesHook;
    public com.argutus.factions.hook.BlockadesHook blockadesHook() { if (blockadesHook == null) blockadesHook = new com.argutus.factions.hook.BlockadesHook(plugin.getLogger()); return blockadesHook; }
    private com.argutus.factions.hook.CrownHook crownHook;
    public com.argutus.factions.hook.CrownHook crownHook() { if (crownHook == null) crownHook = new com.argutus.factions.hook.CrownHook(plugin.getLogger()); return crownHook; }
    // ---------- Phase 10: veto seam state (R15 claim veto + R1 war veto) ----------
    private final java.util.List<com.argutus.factions.logic.ClaimVeto.Discovery> claimDiscoveries = new ArrayList<>();
    private final java.util.List<com.argutus.factions.logic.WarDeclarationVeto> warVetoes = new ArrayList<>();
    public java.util.List<com.argutus.factions.logic.ClaimVeto.Discovery> claimDiscoveries() { return claimDiscoveries; }
    public java.util.List<com.argutus.factions.logic.WarDeclarationVeto> warVetoes() { return warVetoes; }
    // ---- Phase 9 public military API (see hook.MilitaryHook; Director paths intentionally absent) ----
    public com.argutus.factions.model.Soldier soldier(UUID factionId, UUID player) { Faction f = byId(factionId); return f == null ? null : militaryRuntime().soldier(f, player); }
    public com.argutus.factions.model.Soldier soldier(Faction f, UUID player) { return militaryRuntime().soldier(f, player); }
    public String enlistPlayer(Faction f, UUID player) { return militaryRuntime().enlist(f, player); }
    public String dischargePlayer(Faction f, UUID player, boolean byLeader) { return militaryRuntime().discharge(f, player, byLeader); }
    public int expectedDefenders(UUID factionId, String claimKey) { Faction f = byId(factionId); return f == null ? 0 : militaryRuntime().expectedDefenders(f, claimKey); }
    public void fileAfterActionReport(UUID factionId, UUID partyId, int returned, int casualties, String result) { Faction f = byId(factionId); if (f != null) militaryRuntime().fileReport(f, partyId, returned, casualties, result); }
    /** Phase 9 espionage seam: best ACCESS LEVEL of actor inside target, from live infiltrator depth. */
    public com.argutus.factions.logic.EspionageAccess espionageAccessLevel(UUID actorFactionId, UUID targetFactionId) {
        com.argutus.factions.logic.EspionageAccess best = com.argutus.factions.logic.EspionageAccess.NONE;
        for (Infiltrator inf : infiltrators.values()) {
            if (!inf.trueFactionId().equals(actorFactionId) || !inf.hostFactionId().equals(targetFactionId)) continue;
            Faction host = byId(targetFactionId);
            int depth = 0;
            if (host != null && host.members().containsKey(inf.agent())) {
                depth = 1;
                if (inf.exposure() > 0) depth = 2;
                Rank r = host.rankOf(inf.agent());
                if (r != null && r.atLeast(Rank.OFFICER)) depth = 3;
            }
            best = com.argutus.factions.logic.EspionageAccess.best(best, com.argutus.factions.logic.EspionageAccess.fromDepth(depth));
        }
        return best;
    }
    public RacesHook racesHook() { return racesHook; }
    public SkillsHook skillsHook() { return skillsHook; }
    public FaithHook faithHook() { return faithHook; }
    public WarData warData(Faction a, Faction b) { return a == null || b == null ? null : wars.get(pairKey(a.id(), b.id())); }

    public void setPendingReligiousWar(UUID factionId, String faithId, boolean dual) {
        pendingReligiousWars.put(factionId, (faithId == null ? "" : faithId) + "|" + dual);
    }
    /** Removes and returns the pending religious-war entry for a faction ("faithId|dual"), or null. */
    public String consumePendingReligiousWar(UUID factionId) { return pendingReligiousWars.remove(factionId); }

    /** Total treasury charge for a religious declaration (declare cost + Call to the Faithful cost). */
    public double religiousDeclarationTotal(Faction f) {
        boolean theocracy = "theocracy".equals(f.governmentId());
        double declare = com.argutus.factions.logic.ReligiousWarMath.declareCost(
                plugin.getConfig().getDouble("war.religious-declare-cost", 250), theocracy,
                plugin.getConfig().getDouble("war.religious-theocracy-cost-multiplier", 0.5));
        double call = theocracy ? 0.0 : plugin.getConfig().getDouble("war.call-to-the-faithful-cost", 250);
        return declare + call;
    }

    /** War score API: points credited to the scorer faction (a UUID of faction a or b). Religious wars only in practice. */
    public void addWarScore(UUID a, UUID b, UUID scorer, double points) {
        String key = pairKey(a, b);
        WarData war = wars.get(key);
        if (war == null || scorer == null) return;
        if (scorer.toString().equals(key.split("\\|")[0])) war.scoreA += points; else war.scoreB += points;
        war.lastAction = System.currentTimeMillis();
        save();
    }
    public List<Coup> coups() { return coups; }
    public List<CivilWar> civilWars() { return civilWars; }
    public Map<UUID, Infiltrator> infiltrators() { return infiltrators; }
    public Map<UUID, List<Map<String, Integer>>> compositionSnapshots() { return compositionSnapshots; }
    public Map<String, Long> relationExpiries() { return relationExpiries; }

    public FactionStore store() { return store; }

    public void setEconomy(Economy economy) {
        this.economy = economy;
    }

    public Economy economy() {
        return economy;
    }

    public GovRegistry govs() {
        return govs;
    }

    // ---------- accessors used by the store ----------
    public Map<UUID, Faction> factions() { return factions; }
    public Map<String, Relation> relations() { return relations; }
    public Map<String, WarData> wars() { return wars; }
    public List<Vote> votes() { return votes; }
    public Map<UUID, List<Double>> snapshots() { return snapshots; }
    public String lastUpkeepDate() { return lastUpkeepDate; }
    public void setLastUpkeepDate(String v) { this.lastUpkeepDate = v == null ? "" : v; }
    public String lastTaxDate() { return lastTaxDate; }
    public void setLastTaxDate(String v) { this.lastTaxDate = v == null ? "" : v; }

    public void registerLoaded(Faction f) {
        factions.put(f.id(), f);
        for (UUID member : f.members().keySet()) {
            playerFaction.put(member, f.id());
        }
        for (String claim : f.claims()) {
            claimOwner.put(claim, f.id());
        }
    }

    /**
     * Rebuild this faction's slice of the player -> faction index from its
     * CURRENT roster (1.6.14). registerLoaded only ever indexes the roster
     * the LOCAL load saw — under unitary mode that load is roster-less, and
     * the shared roster arrives afterwards via UnitaryService.applyTo, which
     * replaces f.members() wholesale. Without this sync every shared-roster
     * member resolved as factionless after startup. Entries pointing at
     * this faction are dropped first, so a member the shared record removed
     * loses their index entry; the live roster is then re-indexed.
     * Idempotent — safe on every refresh, not just the load-time one.
     */
    public void reindexFaction(Faction f) {
        playerFaction.values().removeIf(f.id()::equals);
        for (UUID member : f.members().keySet()) {
            playerFaction.put(member, f.id());
        }
    }

    public void save() {
        store.save(this);
    }

    public void load() {
        store.load(this);
    }

    // ---------- lookups ----------
    public Faction factionOf(UUID player) {
        UUID id = playerFaction.get(player);
        return id == null ? null : factions.get(id);
    }

    public Faction byId(UUID id) {
        return factions.get(id);
    }

    public Faction byName(String name) {
        for (Faction f : factions.values()) {
            if (f.name().equalsIgnoreCase(name)) {
                return f;
            }
        }
        return null;
    }

    public static String chunkKey(String world, int x, int z) {
        return world + ":" + x + ":" + z;
    }

    public static String chunkKey(Chunk chunk) {
        return chunkKey(chunk.getWorld().getName(), chunk.getX(), chunk.getZ());
    }

    public Faction claimOwnerAt(String key) {
        UUID id = claimOwner.get(key);
        return id == null ? null : factions.get(id);
    }

    /**
     * The live claim-owner index (claim key "world:cx:cz" -> owning faction
     * id) — the same index claimOwnerAt reads, maintained incrementally on
     * every claim change (registerLoaded, claim, unclaim, transfer, upkeep
     * drop). Exposed for bulk readers such as the claim-map renderers, which
     * previously rebuilt this index from every faction's claim set on every
     * render (1.6.11). READ-ONLY for callers: mutate claims only through
     * this manager's claim methods, or the index and the per-faction claim
     * sets drift apart.
     */
    public Map<String, UUID> claimOwnerIndex() {
        return claimOwner;
    }

    public Faction claimOwnerAt(Location loc) {
        return claimOwnerAt(chunkKey(loc.getWorld().getName(), loc.getBlockX() >> 4, loc.getBlockZ() >> 4));
    }

    // ---------- messaging ----------
    public static String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    public void msg(Player player, String text) {
        player.sendMessage(color("&6[F] &f" + text));
    }

    public void announce(Faction f, String text) {
        for (UUID member : f.members().keySet()) {
            Player p = Bukkit.getPlayer(member);
            if (p != null) {
                msg(p, text);
            }
        }
        plugin.getLogger().info("[Faction " + f.name() + "] " + ChatColor.stripColor(color(text)));
    }

    // ---------- economy ----------
    public double balance(UUID player) {
        if (economy == null) {
            return 0.0;
        }
        OfflinePlayer op = Bukkit.getOfflinePlayer(player);
        return economy.getBalance(op);
    }

    public boolean withdraw(UUID player, double amount) {
        if (economy == null || amount <= 0) {
            return false;
        }
        return economy.withdrawPlayer(Bukkit.getOfflinePlayer(player), amount).transactionSuccess();
    }

    public boolean deposit(UUID player, double amount) {
        if (economy == null || amount <= 0) {
            return false;
        }
        return economy.depositPlayer(Bukkit.getOfflinePlayer(player), amount).transactionSuccess();
    }

    public static String money(double amount) {
        return String.format("%.0f", amount);
    }

    // ---------- UNBURN restitution (1.6.20) ----------
    // Tyler's doctrine: credit-only unburn, never double-pay. A manifest
    // id is claimed in restitution-applied.yml BEFORE any credit lands;
    // an already-applied id skips the whole manifest forever. A failed
    // credit is loud (SEVERE) and queues in restitution-pending.yml for
    // retry on enable — it is never silent and never dropped. There is
    // no payer debit: the credit repays a documented past burn.

    private final java.util.Set<String> appliedRestitutionIds = new java.util.LinkedHashSet<>();
    private final List<com.argutus.factions.logic.RestitutionMath.Entry> pendingRestitution = new ArrayList<>();
    private boolean restitutionLoaded;

    private java.io.File restitutionAppliedFile() {
        return new java.io.File(plugin.getDataFolder(), "restitution-applied.yml");
    }

    private java.io.File restitutionPendingFile() {
        return new java.io.File(plugin.getDataFolder(), "restitution-pending.yml");
    }

    /** Load applied ids + pending queue (additive files; absent = empty). */
    public void loadRestitutionState() {
        if (restitutionLoaded) return;
        restitutionLoaded = true;
        try {
            java.io.File applied = restitutionAppliedFile();
            if (applied.isFile()) {
                var yaml = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(applied);
                appliedRestitutionIds.addAll(yaml.getStringList("applied-manifests"));
            }
            java.io.File pending = restitutionPendingFile();
            if (pending.isFile()) {
                var yaml = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(pending);
                for (String line : yaml.getStringList("pending")) {
                    try {
                        pendingRestitution.add(com.argutus.factions.logic.RestitutionMath.parseLine(line));
                    } catch (IllegalArgumentException e) {
                        plugin.getLogger().severe("[restitution] unreadable pending entry kept out of the queue: "
                                + line + " (" + e.getMessage() + ") - fix restitution-pending.yml by hand");
                    }
                }
            }
        } catch (RuntimeException e) {
            plugin.getLogger().severe("[restitution] could not load restitution state: " + e);
        }
        plugin.getLogger().info("[restitution] applied manifests " + appliedRestitutionIds.size()
                + ", pending credits " + pendingRestitution.size() + ".");
    }

    /** Enable hook: load state, then retry every pending credit once. */
    public void loadRestitution() {
        loadRestitutionState();
        retryPendingRestitution();
    }

    private boolean persistRestitutionApplied() {
        try {
            plugin.getDataFolder().mkdirs();
            var yaml = new org.bukkit.configuration.file.YamlConfiguration();
            yaml.set("applied-manifests", new ArrayList<>(appliedRestitutionIds));
            yaml.save(restitutionAppliedFile());
            return true;
        } catch (java.io.IOException | RuntimeException e) {
            plugin.getLogger().severe("[restitution] could not persist restitution-applied.yml: " + e);
            return false;
        }
    }

    private boolean persistRestitutionPending() {
        try {
            plugin.getDataFolder().mkdirs();
            var yaml = new org.bukkit.configuration.file.YamlConfiguration();
            List<String> lines = new ArrayList<>();
            for (var e : pendingRestitution) lines.add(e.toLine());
            yaml.set("pending", lines);
            yaml.save(restitutionPendingFile());
            return true;
        } catch (java.io.IOException | RuntimeException e) {
            plugin.getLogger().severe("[restitution] could not persist restitution-pending.yml: " + e
                    + " - pending entries: " + pendingRestitution);
            return false;
        }
    }

    /** Credit one entry. Returns null on success, else the failure reason. */
    private String creditRestitutionEntry(com.argutus.factions.logic.RestitutionMath.Entry entry) {
        switch (entry.kind()) {
            case FACTION -> {
                Faction f = byId(entry.recipientId());
                if (f == null) return "faction " + entry.recipientId() + " (" + entry.recipientName() + ") not found";
                if (!f.treasury().deposit(entry.amount())) return "treasury deposit refused";
                return null;
            }
            case PLAYER -> {
                if (economy == null) return "no Vault economy";
                if (!deposit(entry.recipientId(), entry.amount())) return "Vault depositPlayer failed";
                return null;
            }
        }
        return "unknown kind";
    }

    /** Loud queue: a failed credit is SEVERE-logged and persisted pending. */
    public void queuePendingRestitution(com.argutus.factions.logic.RestitutionMath.Entry entry, String reason) {
        loadRestitutionState();
        plugin.getLogger().severe("[restitution] credit FAILED (" + reason + "), queued pending for retry on enable: "
                + entry.toLine());
        if (!pendingRestitution.contains(entry)) pendingRestitution.add(entry);
        persistRestitutionPending();
    }

    /**
     * Apply a parsed manifest. Idempotent per manifest id: already-applied
     * manifests are skipped whole and announced. New manifests are claimed
     * (persisted) before the first credit, so a crash or a re-run can
     * never double-pay; failed credits queue pending. Broadcasts the
     * credited total and recipient count; returns a summary string.
     */
    public String applyRestitution(List<com.argutus.factions.logic.RestitutionMath.Entry> entries) {
        loadRestitutionState();
        StringBuilder summary = new StringBuilder();
        long creditedCents = 0;
        java.util.Set<String> recipients = new java.util.HashSet<>();
        int pendingNow = 0;
        boolean factionCredited = false;
        for (var manifest : com.argutus.factions.logic.RestitutionMath.byManifest(entries).entrySet()) {
            String id = manifest.getKey();
            if (!com.argutus.factions.logic.RestitutionMath.shouldApply(id, appliedRestitutionIds)) {
                String line = "Restitution manifest " + id + " already applied - skipped whole, nobody paid twice.";
                Bukkit.broadcastMessage(color("&6[F] &f" + line));
                plugin.getLogger().info("[restitution] " + line);
                summary.append(line).append('\n');
                continue;
            }
            appliedRestitutionIds.add(id);
            if (!persistRestitutionApplied()) {
                appliedRestitutionIds.remove(id);
                String line = "Restitution manifest " + id + " ABORTED: could not persist the applied claim, "
                        + "so no credits were made (never double-pay beats pay-now).";
                plugin.getLogger().severe("[restitution] " + line);
                summary.append(line).append('\n');
                continue;
            }
            int ok = 0;
            for (var entry : manifest.getValue()) {
                String error = creditRestitutionEntry(entry);
                if (error == null) {
                    ok++;
                    creditedCents += entry.amountCents();
                    recipients.add(entry.kind() + ":" + entry.recipientId());
                    if (entry.kind() == com.argutus.factions.logic.RestitutionMath.Kind.FACTION) factionCredited = true;
                    plugin.getLogger().info("[restitution] credited " + entry.toLine());
                } else {
                    // Credit-only: no payer to refund, so the verdict is QUEUE_PENDING.
                    guardCredit("restitution " + id, entry.amount(), false, false);
                    queuePendingRestitution(entry, error);
                    pendingNow++;
                }
            }
            summary.append("Restitution manifest ").append(id).append(" applied: ").append(ok)
                    .append(" credited, ").append(manifest.getValue().size() - ok).append(" pending.\n");
        }
        if (factionCredited) save();
        if (creditedCents > 0 || pendingNow > 0) {
            String line = "Restitution (unburn): " + String.format("%.2f", creditedCents / 100.0)
                    + " credited to " + recipients.size() + " recipient(s)"
                    + (pendingNow > 0 ? ", " + pendingNow + " credit(s) pending retry" : "") + ".";
            Bukkit.broadcastMessage(color("&6[F] &f" + line));
            plugin.getLogger().info("[restitution] " + line);
            summary.append(line).append('\n');
        }
        return summary.toString().strip();
    }

    /** Retry queued credits (enable). Successes leave the queue; failures stay, loud. */
    public String retryPendingRestitution() {
        loadRestitutionState();
        if (pendingRestitution.isEmpty()) return "No pending restitution credits.";
        int ok = 0;
        boolean factionCredited = false;
        for (var entry : new ArrayList<>(pendingRestitution)) {
            String error = creditRestitutionEntry(entry);
            if (error == null) {
                pendingRestitution.remove(entry);
                ok++;
                if (entry.kind() == com.argutus.factions.logic.RestitutionMath.Kind.FACTION) factionCredited = true;
                plugin.getLogger().info("[restitution] pending credit landed on retry: " + entry.toLine());
            } else {
                plugin.getLogger().severe("[restitution] pending credit STILL failing (" + error
                        + "), stays queued: " + entry.toLine());
            }
        }
        persistRestitutionPending();
        if (factionCredited) save();
        String line = "Restitution pending retry: " + ok + " credited, "
                + pendingRestitution.size() + " still pending.";
        plugin.getLogger().info("[restitution] " + line);
        return line;
    }

    /** Applied manifest ids + pending queue, for /f admin restitution status. */
    public String restitutionStatus() {
        loadRestitutionState();
        StringBuilder sb = new StringBuilder();
        sb.append("Restitution applied manifests (").append(appliedRestitutionIds.size()).append("): ")
                .append(appliedRestitutionIds.isEmpty() ? "none" : String.join(", ", appliedRestitutionIds));
        sb.append("\nRestitution pending credits: ").append(pendingRestitution.size());
        for (var e : pendingRestitution) sb.append("\n  pending: ").append(e.toLine());
        return sb.toString();
    }

    /**
     * Conservation guardrail for this manager's own transfers: a landed
     * debit whose credit failed must refund the payer or queue pending —
     * never burn silently. Logs SEVERE on any non-OK verdict; the caller
     * performs the refund/queue the verdict names.
     */
    public com.argutus.factions.logic.RestitutionMath.Verdict guardCredit(
            String context, double debit, boolean creditLanded, boolean payerKnown) {
        var verdict = com.argutus.factions.logic.RestitutionMath.verdict(debit > 0, creditLanded, payerKnown);
        if (verdict != com.argutus.factions.logic.RestitutionMath.Verdict.OK) {
            plugin.getLogger().severe("[conservation] " + context + ": debit " + debit
                    + " landed but the credit FAILED - verdict " + verdict
                    + " (money must not burn; caller refunds or queues).");
        }
        return verdict;
    }

    // ---------- government helpers ----------
    public GovernmentModule govOf(Faction f) {
        return govs.get(f.governmentId());
    }

    /**
     * Buffs are off during transition, for a Monarchy in Regency, during post-coup
     * Instability, while Decapitated, and for an insolvent Oligarchy (past its
     * 7-day founding grace). Junta peacetime decay / Technocracy incompetence
     * HALVE buffs instead - see halvedBuffs().
     */
    public boolean buffsActive(Faction f) {
        long now = System.currentTimeMillis();
        if (f.inTransition(now)) {
            return false;
        }
        if (now < f.instabilityUntil() || now < f.decapitatedUntil()) {
            return false;
        }
        if (isRegency(f)) {
            return false;
        }
        if ("oligarchy".equals(f.governmentId())
                && govOf(f) instanceof com.argutus.factions.gov.OligarchyModule oligarchy) {
            boolean pastGrace = now - f.createdAt()
                    >= oligarchy.foundingGraceDays() * 24L * 60 * 60 * 1000;
            if (pastGrace && f.treasury().balance() < oligarchy.insolventFloor()) {
                return false;
            }
        }
        return true;
    }

    /** Junta decay (14 days with no war) and Technocracy incompetence halve buffs rather than killing them. */
    public boolean halvedBuffs(Faction f) {
        if (!buffsActive(f)) {
            return false;
        }
        long now = System.currentTimeMillis();
        if ("junta".equals(f.governmentId())) {
            if (govOf(f) instanceof JuntaModule junta && f.peaceSince() > 0
                    && now - f.peaceSince() >= junta.decayDays() * 24L * 60 * 60 * 1000) {
                return true;
            }
        }
        if ("technocracy".equals(f.governmentId())
                && govOf(f) instanceof com.argutus.factions.gov.TechnocracyModule techno) {
            if (!f.council().isEmpty() && skillsHook.skillsAvailable()) {
                int total = 0;
                int counted = 0;
                for (UUID member : f.council()) {
                    int level = skillsHook.totalLevel(member);
                    if (level >= 0) {
                        total += level;
                        counted++;
                    }
                }
                if (counted > 0 && (double) total / counted < techno.incompetenceThreshold()) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Composition status enum of a faction (weekly-calculated). */
    public CompositionStatus compositionOf(Faction f) {
        return CompositionStatus.fromName(f.compositionStatus());
    }

    /** Live majority race (>50% of members with a known race) or null. Uses the Races hook. */
    public String majorityRace(Faction f) {
        Map<String, Integer> counts = liveRaceCounts(f);
        String top = null;
        int topCount = 0;
        int total = 0;
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            total += e.getValue();
            if (e.getValue() > topCount) {
                topCount = e.getValue();
                top = e.getKey();
            }
        }
        return total > 0 && topCount * 2 > total ? top : null;
    }

    /** Current race counts of a faction's members (race id -> count), race-blind when the hook is off. */
    public Map<String, Integer> liveRaceCounts(Faction f) {
        Map<String, Integer> counts = new HashMap<>();
        for (UUID member : f.members().keySet()) {
            String race = racesHook.raceIdOf(member);
            if (race != null) {
                counts.merge(race, 1, Integer::sum);
            }
        }
        return counts;
    }

    /**
     * Homeland synergy strength for a member, resolved from their EFFECTIVE
     * race (Subrace Unity, generalized v1.6.15): a werewolf-effective member
     * of a werewolf ethnostate resolves at full strength exactly as a
     * vampire-effective member of a vampire ethnostate does. This is the
     * Factions-side half of the homeland seam - Factions supplies effective
     * race + composition + territory membership; the Races-internal passive
     * itself (vampire sunlight, werewolf night hunger-drain) is halved
     * inside ArgutusRaces, which has no API for Factions to modify it.
     */
    public double homelandStrength(Faction f, UUID member) {
        if (f == null || member == null) return 0.0;
        String race = racesHook.raceIdOf(member);
        return com.argutus.factions.logic.HomelandSynergy.strengthFor(compositionOf(f), f.compositionRace(), race);
    }

    /** True when the member resolves as a homeland member of this faction (synergy strength above zero). */
    public boolean homelandMember(Faction f, UUID member) {
        return homelandStrength(f, member) > 0.0;
    }

    /** Is this faction a Cursed Theocracy right now (Theocracy + Demon ethnostate + completed rite)? */
    public boolean isCursed(Faction f) {
        return "theocracy".equals(f.governmentId()) && f.cursedActive();
    }

    /** Display name of a faction's government, honouring the Cursed Theocracy variant. */
    public String governmentDisplay(Faction f) {
        if (isCursed(f)) {
            return "Cursed Theocracy";
        }
        GovernmentModule gov = govOf(f);
        return gov == null ? f.governmentId() : gov.display();
    }

    public boolean isRegency(Faction f) {
        if (!"monarchy".equals(f.governmentId())) {
            return false;
        }
        GovernmentModule gov = govOf(f);
        if (!(gov instanceof MonarchyModule monarchy)) {
            return false;
        }
        Player leaderOnline = Bukkit.getPlayer(f.leader());
        if (leaderOnline != null) {
            return false;
        }
        long lastSeen = Bukkit.getOfflinePlayer(f.leader()).getLastSeen();
        if (lastSeen == 0) {
            return false;
        }
        long threshold = monarchy.regencyDays() * 24L * 60 * 60 * 1000;
        return System.currentTimeMillis() - lastSeen >= threshold;
    }

    public int claimLimit(Faction f) {
        GovernmentModule gov = govOf(f);
        int base = plugin.getConfig().getInt("land.claim-base", 10);
        int perMember = plugin.getConfig().getInt("land.claim-per-member", 5);
        int limit = gov == null ? base + perMember * f.memberCount()
                : gov.claimLimit(base, perMember, f.memberCount());
        if ("feudal".equals(f.governmentId())
                && gov instanceof com.argutus.factions.gov.FeudalModule feudal) {
            // Every lord adds their own claim pool on top of the per-member claims.
            java.util.Set<UUID> lords = new java.util.HashSet<>(f.claimLords().values());
            lords.remove(f.leader());
            limit += lords.size() * feudal.lordClaimBonus();
        }
        return limit;
    }

    public int memberCap(Faction f) {
        GovernmentModule gov = govOf(f);
        int bonus = gov == null ? 0 : gov.memberCapBonus();
        return com.argutus.factions.logic.ClaimLimits.memberCap(
                plugin.getConfig().getInt("member-cap-base", 25), bonus);
    }

    public double upkeepFor(Faction f) {
        return upkeepForClaims(f, f.claimCount());
    }

    /**
     * §U1 §6 (fix wave A-1): upkeep priced on an explicit claim count — the
     * unitary daily beat passes the COMBINED cross-server count so sprawl is
     * priced as one figure through the shipped progressive bands; the local
     * path passes this server's count exactly as 1.6.11 did.
     */
    public double upkeepForClaims(Faction f, int claims) {
        var cfg = plugin.getConfig();
        GovernmentModule gov = govOf(f);
        int free = gov == null ? 0 : gov.freeUpkeepChunks();
        double raw = UpkeepMath.dailyUpkeep(claims, free,
                cfg.getInt("land.upkeep-tier1-chunks", 20), cfg.getDouble("land.upkeep-tier1-rate", 2),
                cfg.getInt("land.upkeep-tier2-chunks", 40), cfg.getDouble("land.upkeep-tier2-rate", 5),
                cfg.getDouble("land.upkeep-tier3-rate", 10));
        return UpkeepMath.applyMultiplier(raw, upkeepMultiplier(f));
    }

    /** The full government/doctrine/composition/status upkeep multiplier for a faction (no claim-count input). */
    public double upkeepMultiplier(Faction f) {
        GovernmentModule gov = govOf(f);
        double multiplier;
        if (isRegency(f) && gov instanceof MonarchyModule monarchy) {
            multiplier = monarchy.regencyUpkeepMultiplier();
        } else {
            multiplier = gov == null ? 1.0 : gov.upkeepMultiplierFor(f, buffsActive(f));
            if (halvedBuffs(f)) {
                multiplier = 1.0 - (1.0 - multiplier) / 2.0; // halved buff = half the discount
            }
        }
        // Junta: upkeep -20% while at war.
        if ("junta".equals(f.governmentId()) && gov instanceof JuntaModule junta && atWar(f)) {
            multiplier *= junta.warUpkeepMultiplier();
        }
        // Doctrine upkeep pair (Mercantile +10%, Ascetic -20%).
        multiplier *= DoctrineEffects.upkeepMultiplier(f.doctrineId());
        // Ethnostate unity: upkeep -10%.
        if (compositionOf(f) == CompositionStatus.ETHNOSTATE) {
            multiplier *= 0.90;
        }
        double total = multiplier;
        // Sabotage: upkeep +100% while the sabotage lasts.
        if (System.currentTimeMillis() < f.sabotageUntil()) {
            total *= com.argutus.factions.logic.SpyMath.sabotageUpkeepMultiplier();
        }
        // Post-coup Instability: upkeep +25%.
        if (System.currentTimeMillis() < f.instabilityUntil()) {
            total *= 1.25;
        }
        return total;
    }

    // ------------------------------------------------ §U1 unitary runtime (fix wave)

    /** True when the unitary spine is live on this server. */
    public boolean unitaryOn() {
        return plugin != null && plugin.unitary() != null && plugin.unitary().enabled();
    }

    /**
     * Owner gate (§4, fix wave A-4): returns a refusal sentence when this
     * server may NOT perform the named structural act on this faction — the
     * act is FILED on the shared record for the owner server instead, and the
     * shared record is not mutated. Null = proceed. Unitary off = always null
     * (1.6.11 behaviour, bit-for-bit).
     */
    public String structuralGate(Faction f, String act) {
        if (!unitaryOn()) return null;
        var svc = plugin.unitary();
        if (svc.mayStructuralWrite(f.id())) return null;
        String owner = svc.fresh(f.id())
                .map(r -> com.argutus.factions.unitary.UnitaryLaw.ownerOf(r)).orElse("the other server");
        svc.fileStructuralRequest(f.id(), act, act + " attempted on " + svc.serverId());
        return "That is a structural act for " + f.name() + " — it can only be executed on its home server ("
                + owner + "). Nothing was changed; the request has been filed there.";
    }

    /** ISO week stamp for the tax beat (yyyy-Www, §6). */
    public String currentWeekStamp() {
        java.time.LocalDate d = java.time.LocalDate.now(java.time.ZoneId.of(
                plugin.getConfig().getString("timezone", "America/Detroit")));
        java.time.temporal.WeekFields iso = java.time.temporal.WeekFields.ISO;
        return d.get(iso.weekBasedYear()) + "-W" + String.format("%02d", d.get(iso.weekOfWeekBasedYear()));
    }

    // ---------- faction lifecycle ----------
    // ---------- v1.4.0: succession + constitution ----------

    private int successionCfg(String key, int def) {
        return plugin.getConfig().getInt("succession." + key, def);
    }

    private String todayKey() {
        return LocalDate.now(java.time.ZoneId.of(
                plugin.getConfig().getString("timezone", "America/Detroit"))).toString();
    }

    /** Record leader activity (join / any /f command / chat). Cheap; saves are periodic. */
    public void touchLeaderActivity(UUID player) {
        Faction f = factionOf(player);
        if (f != null && f.leader().equals(player)) {
            f.setLastLeaderActivity(System.currentTimeMillis());
            if (f.successionNoticeSent() && f.interimSince() == 0) {
                f.setSuccessionNoticeSent(false);
            }
        }
    }

    /** One-time migration on enable: constitutions for existing factions + activity grace. */
    public void migrateConstitutionsAndSuccession() {
        long now = System.currentTimeMillis();
        boolean changed = false;
        for (Faction f : factions.values()) {
            if (f.constitution() == null) {
                var c = com.argutus.factions.logic.ConstitutionText.generate(
                        f.governmentId(), com.argutus.factions.model.Constitution.AdoptedVia.MIGRATION, now);
                c.setReviewPending(true);
                f.setConstitution(c);
                plugin.getLogger().info("Constitution migrated for " + f.name() + " (" + c.docKind()
                        + ", via MIGRATION, review pending). Gates do not change until Justice/Phase 9 consume the articles.");
                changed = true;
            }
            if (f.lastLeaderActivity() <= 0) {
                // Grace from the upgrade: the absence clock starts now, never retroactively.
                f.setLastLeaderActivity(now);
                changed = true;
            }
        }
        if (changed) save();
    }

    public com.argutus.factions.model.Constitution generateConstitution(
            Faction f, com.argutus.factions.model.Constitution.AdoptedVia via) {
        var c = com.argutus.factions.logic.ConstitutionText.generate(f.governmentId(), via,
                System.currentTimeMillis());
        f.setConstitution(c);
        return c;
    }

    /** Senior officer: longest-serving OFFICER (tiebreak earliest join), else longest-serving member, excluding the leader. */
    public UUID seniorOfficer(Faction f) {
        UUID best = null; long bestJoined = Long.MAX_VALUE;
        for (Map.Entry<UUID, Faction.MemberData> e : f.members().entrySet()) {
            if (e.getKey().equals(f.leader()) || e.getValue().rank != Rank.OFFICER) continue;
            if (e.getValue().joinedAt < bestJoined) { bestJoined = e.getValue().joinedAt; best = e.getKey(); }
        }
        if (best != null) return best;
        for (Map.Entry<UUID, Faction.MemberData> e : f.members().entrySet()) {
            if (e.getKey().equals(f.leader())) continue;
            if (e.getValue().joinedAt < bestJoined) { bestJoined = e.getValue().joinedAt; best = e.getKey(); }
        }
        return best;
    }

    /** Second-in-command: the Fascist deputy if set and still a member, else the highest-ranked officer (earliest join). */
    public UUID secondInCommand(Faction f) {
        if (f.deputy() != null && f.members().containsKey(f.deputy()) && !f.deputy().equals(f.leader())) {
            return f.deputy();
        }
        return seniorOfficer(f);
    }

    /** Interim treasury cap: may this spend happen today under the officer council? */
    public boolean interimSpendAllowed(Faction f, double amount) {
        if (f.interimSince() == 0) return true;
        double cap = plugin.getConfig().getDouble("succession.interim-treasury-cap", 200);
        return com.argutus.factions.logic.SuccessionMath.interimAllowed(
                "treasury-spend", amount, f.interimSpendOn(todayKey()), cap);
    }

    public void noteInterimSpend(Faction f, double amount) {
        if (f.interimSince() > 0 && amount > 0) f.recordInterimSpend(todayKey(), amount);
    }

    /** Returning leader reclaims during the interim (before succession completes). */
    public void onLeaderReturn(Faction f) {
        if (f.interimSince() > 0) {
            f.setInterimSince(0);
            f.setSuccessionNoticeSent(false);
            f.setSuccessionVotePending(false);
            FactionEvents.successionReclaim(plugin, f, nameOf(f.leader()));
            announce(f, "&aYour leader has returned - the interim officer council stands down.");
        }
        f.setLastLeaderActivity(System.currentTimeMillis());
        save();
    }

    /** Hourly: succession stages + due pending amendments. */
    public void hourlySuccessionAndAmendments() {
        militaryRuntime().evaluateCrises(); // Phase 9 constitutional crisis evaluation (hourly)
        long now = System.currentTimeMillis();
        for (Faction f : new ArrayList<>(factions.values())) {
            // Pending constitution amendments whose delay has elapsed.
            var c = f.constitution();
            if (c != null && c.pendingAmendment() != null && now >= c.pendingAmendment().applyAt()) {
                var p = c.pendingAmendment();
                c.setPendingAmendment(null);
                applyAmendment(f, p.article(), p.text(), p.via(), p.proposer());
            }
            if (f.memberCount() <= 1) continue;
            Player leaderOnline = Bukkit.getPlayer(f.leader());
            if (leaderOnline != null) { f.setLastLeaderActivity(now); continue; }
            var stage = com.argutus.factions.logic.SuccessionMath.stageForMillis(
                    f.lastLeaderActivity(), now,
                    successionCfg("notice-days", 7), successionCfg("interim-days", 14),
                    successionCfg("succession-days", 30));
            switch (stage) {
                case NOTICE -> {
                    if (!f.successionNoticeSent()) {
                        f.setSuccessionNoticeSent(true);
                        FactionEvents.successionNotice(plugin, f,
                                "Leader of " + f.name() + " inactive "
                                        + successionCfg("notice-days", 7) + "+ days - succession notice.");
                        for (Map.Entry<UUID, Faction.MemberData> e : f.members().entrySet()) {
                            if (e.getValue().rank.atLeast(Rank.OFFICER)) {
                                Player p = Bukkit.getPlayer(e.getKey());
                                if (p != null) msg(p, "&eSuccession notice: your leader has been inactive "
                                        + successionCfg("notice-days", 7) + "+ days. Interim council at "
                                        + successionCfg("interim-days", 14) + " days, succession at "
                                        + successionCfg("succession-days", 30) + ".");
                            }
                        }
                        save();
                    }
                }
                case INTERIM -> {
                    if (f.interimSince() == 0) {
                        f.setInterimSince(now);
                        FactionEvents.successionInterim(plugin, f,
                                "Leader of " + f.name() + " inactive " + successionCfg("interim-days", 14)
                                        + "+ days - an interim officer council now holds capped powers.");
                        announce(f, "&eINTERIM: your leader is absent. Officers hold capped powers "
                                + "(no government change, no amendments, treasury capped at "
                                + money(plugin.getConfig().getDouble("succession.interim-treasury-cap", 200)) + "/day).");
                        save();
                    }
                }
                case SUCCESSION_DUE -> executeSuccession(f, now);
                case NONE -> { }
            }
        }
    }

    private void executeSuccession(Faction f, long now) {
        if (f.successionVotePending()) return; // an election is already running
        UUID oldLeader = f.leader();
        // (1) Named heir first, in every government.
        if (f.heirUuid() != null && f.members().containsKey(f.heirUuid())
                && !f.heirUuid().equals(oldLeader)) {
            completeSuccession(f, f.heirUuid(), "HEIR");
            return;
        }
        var rule = com.argutus.factions.logic.SuccessionMath.fallbackRule(f.governmentId());
        switch (rule) {
            case ELECTION -> {
                UUID candidate = seniorOfficer(f);
                if (candidate == null) return;
                if (activeVoteFor(f) != null) return;
                f.setSuccessionVotePending(true);
                Vote v = startVote(f, Vote.Type.ELECTION, candidate, candidate.toString(),
                        "Succession election: elect " + nameOf(candidate) + " as leader (leader absent "
                                + successionCfg("succession-days", 30) + "+ days)",
                        24L * 60 * 60 * 1000);
                v.eligibleVoters().addAll(f.members().keySet());
                plugin.getLogger().info("Succession election started in " + f.name()
                        + " for " + nameOf(candidate) + " (existing Vote machinery, ELECTION type).");
                save();
            }
            case HEIR_CHAIN -> { UUID s = seniorOfficer(f); if (s != null) completeSuccession(f, s, "HEIR_CHAIN"); }
            case SECOND -> { UUID s = secondInCommand(f); if (s != null) completeSuccession(f, s, "SECOND"); }
            case CHALLENGE -> { UUID s = seniorOfficer(f); if (s != null) completeSuccession(f, s, "CHALLENGE"); }
            default -> { UUID s = seniorOfficer(f); if (s != null) completeSuccession(f, s, "SENIOR_OFFICER"); }
        }
    }

    /** Complete a succession: ledger + history + event + leader swap. No auto-reclaim after this. */
    public void completeSuccession(Faction f, UUID newLeader, String rule) {
        UUID oldLeader = f.leader();
        if (newLeader == null || newLeader.equals(oldLeader)) return;
        String detail = switch (rule) {
            case "HEIR" -> nameOf(newLeader) + " succeeds as named heir of " + f.name();
            case "HEIR_CHAIN" -> nameOf(newLeader) + " succeeds by the heir chain in " + f.name();
            case "SECOND" -> nameOf(newLeader) + " succeeds as second-in-command in " + f.name();
            case "CHALLENGE" -> nameOf(newLeader) + " takes " + f.name() + " by challenge-right";
            case "ELECTION" -> nameOf(newLeader) + " is elected leader of " + f.name() + " by succession vote";
            default -> nameOf(newLeader) + " succeeds as senior officer of " + f.name();
        };
        f.successionHistory().add(System.currentTimeMillis() + "|" + oldLeader + "|" + newLeader + "|" + rule);
        f.setInterimSince(0);
        f.setSuccessionNoticeSent(false);
        f.setSuccessionVotePending(false);
        f.setHeirUuid(null);
        setLeader(f, newLeader);
        f.setLastLeaderActivity(System.currentTimeMillis());
        FactionEvents.succession(plugin, f, nameOf(newLeader), "Succession in " + f.name() + ": " + detail);
        announce(f, "&6SUCCESSION: &f" + detail + ".");
        save();
    }

    /** Apply a constitution amendment now: record + event + gazette line. */
    public void applyAmendment(Faction f, String article, String text, String via, String actorName) {
        // §U1 §4 (fix wave A-4): a constitution amendment rewrites government state — structural, owner-only.
        String gate = structuralGate(f, "constitution-amendment");
        if (gate != null) {
            plugin.getLogger().warning("[unitary] " + gate);
            return;
        }
        var c = f.constitution();
        if (c == null) return;
        c.amendments().add(new com.argutus.factions.model.Constitution.Amendment(
                article, text, via, System.currentTimeMillis()));
        FactionEvents.constitutionAmended(plugin, f, actorName, article, via);
        plugin.getLogger().info("GAZETTE|" + f.name() + "|constitution|" + article + " amended via " + via + ": " + text);
        announce(f, "&eConstitution amended: &f" + article + " &7(" + via + ")");
        save();
    }

    public Faction createFaction(String name, String governmentId, String title, Player founder) {
        long now = System.currentTimeMillis();
        Faction f = new Faction(UUID.randomUUID(), name, governmentId, title, founder.getUniqueId(), now);
        GovernmentModule gov = govOf(f);
        f.setTaxRate(gov == null ? 0.15 : gov.defaultTaxRate());
        f.members().put(founder.getUniqueId(), new Faction.MemberData(Rank.LEADER, now));
        factions.put(f.id(), f);
        playerFaction.put(founder.getUniqueId(), f.id());
        // Founding home chunk: claimed free, home set to the founder's position.
        Location loc = founder.getLocation();
        String key = chunkKey(loc.getWorld().getName(), loc.getBlockX() >> 4, loc.getBlockZ() >> 4);
        if (!claimOwner.containsKey(key)) {
            f.claims().add(key);
            f.claimTimes().put(key, now);
            claimOwner.put(key, f.id());
        }
        f.setHome(loc.getWorld().getName(), loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch());
        if ("republic".equals(governmentId) && gov instanceof RepublicModule republic) {
            f.setPresidentTermEnd(now + republic.presidentTermDays() * 24L * 60 * 60 * 1000);
        }
        f.setLastLeaderActivity(now);
        var constitution = generateConstitution(f, com.argutus.factions.model.Constitution.AdoptedVia.FOUNDING);
        save();
        FactionEvents.founded(plugin, f, founder.getName());
        msg(founder, "&6Founding tradition: &epick the tradition your faction IS in the /f hub (Traditions panel) or with &f/f tradition founding <id>&e - the gate is the whole requirement (R36). Deed-locked traditions cannot be founding picks.");
        msg(founder, "&eYour constitution: &f" + constitution.docKind()
                + " &7- read it with /f constitution");
        return f;
    }

    /**
     * Create a faction without a physical founder (civil-war rebels). No free
     * home chunk - the caller assigns claims (rebels keep their home claims).
     */
    public Faction createSystemFaction(String name, String governmentId, String title, UUID leaderId,
                                       java.util.Collection<UUID> members) {
        long now = System.currentTimeMillis();
        Faction f = new Faction(UUID.randomUUID(), name, governmentId, title, leaderId, now);
        GovernmentModule gov = govOf(f);
        f.setTaxRate(gov == null ? 0.15 : gov.defaultTaxRate());
        for (UUID member : members) {
            Rank rank = member.equals(leaderId) ? Rank.LEADER : Rank.MEMBER;
            f.members().put(member, new Faction.MemberData(rank, now));
            playerFaction.put(member, f.id());
        }
        if (!f.members().containsKey(leaderId)) {
            f.members().put(leaderId, new Faction.MemberData(Rank.LEADER, now));
            playerFaction.put(leaderId, f.id());
        }
        factions.put(f.id(), f);
        f.setLastLeaderActivity(now);
        generateConstitution(f, com.argutus.factions.model.Constitution.AdoptedVia.FOUNDING);
        save();
        return f;
    }

    /** Move a claim from one faction to another (overclaim / civil-war settlement). */
    public void transferClaim(Faction from, Faction to, String key) {
        if (from != null) {
            from.claims().remove(key);
            from.claimTimes().remove(key);
            from.claimLords().remove(key);
        }
        to.claims().add(key);
        to.claimTimes().put(key, System.currentTimeMillis());
        claimOwner.put(key, to.id());
        save();
    }

    public void disbandFaction(Faction f) {
        // §U1 §4 (fix wave A-4): disband is a structural write — owner server only.
        String gate = structuralGate(f, "disband");
        if (gate != null) {
            plugin.getLogger().warning("[unitary] " + gate);
            return;
        }
        // No burned money: treasury, realm fund, fief funds and live
        // coup bonds are paid out to the leader before removal.
        double sweep = f.treasury().balance() + Math.max(0, f.realmFund());
        for (double v : f.fiefFunds().values()) sweep += Math.max(0, v);
        for (var c : coups) if (c.factionId().equals(f.id())) sweep += c.bond();
        if (sweep > 0 && f.leader() != null && !deposit(f.leader(), sweep)) {
            // 1.6.20 guardrail: the dissolving faction cannot be refunded,
            // so the sweep queues as pending restitution for the leader.
            guardCredit("disband sweep of " + f.name(), sweep, false, false);
            double exact = Math.round(sweep * 100.0) / 100.0;
            if (exact > 0) {
                queuePendingRestitution(new com.argutus.factions.logic.RestitutionMath.Entry(
                        "guardrail-disband-" + f.id(),
                        com.argutus.factions.logic.RestitutionMath.Kind.PLAYER,
                        f.leader(), nameOf(f.leader()), exact,
                        "disband sweep (treasury+realm fund+fief funds+coup bonds) Vault credit failed"),
                        "disband sweep Vault credit failed");
            }
        }
        for (String claim : new ArrayList<>(f.claims())) {
            claimOwner.remove(claim);
        }
        for (UUID member : new ArrayList<>(f.members().keySet())) {
            playerFaction.remove(member);
        }
        relations.keySet().removeIf(k -> k.contains(f.id().toString()));
        relationExpiries.keySet().removeIf(k -> k.contains(f.id().toString()));
        wars.keySet().removeIf(k -> k.contains(f.id().toString()));
        votes.removeIf(v -> v.factionId().equals(f.id()));
        pendingReligiousWars.remove(f.id());
        coups.removeIf(c -> c.factionId().equals(f.id()));
        civilWars.removeIf(w -> w.involves(f.id()));
        infiltrators.values().removeIf(inf -> inf.trueFactionId().equals(f.id()) || inf.hostFactionId().equals(f.id()));
        compositionSnapshots.remove(f.id());
        invites.values().removeIf(inv -> inv.factionId.equals(f.id()));
        factions.remove(f.id());
        save();
    }

    public void addMember(Faction f, UUID player, Rank rank) {
        f.trustedPlayers().remove(player); // v1.6.16: a member needs no trust entry in their own faction
        f.members().put(player, new Faction.MemberData(rank, System.currentTimeMillis()));
        playerFaction.put(player, f.id());
        invites.remove(player);
        save();
    }

    public void removeMember(Faction f, UUID player) {
        // No burned money: a departing lord's fief fund sweeps to the
        // royal treasury instead of stranding until disband.
        Double strandedBox = f.fiefFunds().remove(player);
        double stranded = strandedBox == null ? 0 : Math.max(0, strandedBox);
        if (stranded > 0 && !f.treasury().deposit(stranded)) {
            // 1.6.20 guardrail: REFUND_PAYER - restore the fief fund.
            guardCredit("departing-lord fief sweep in " + f.name(), stranded, false, true);
            f.fiefFunds().put(player, strandedBox);
        }
        f.members().remove(player);
        playerFaction.remove(player);
        chatModes.remove(player);
        if (plugin.politics() != null) {
            plugin.politics().onPlayerLeaveFaction(player, f);
        }
        save();
    }

    // ---------- claims ----------
    // (1.6.3: isAdjacentToOwn was removed with the contiguity gate it served —
    // nothing in this plugin gates on adjacency any more. ArgutusNPCs'
    // FactionsHook never called it; it keeps its own inline copy, which is
    // that plugin's follow-on, not this one's.)

    /** Claim the chunk for the faction; returns an error message or null on success. Cost handled inside. */
    public String claimChunk(Player player, Faction f, Chunk chunk) {
        String key = chunkKey(chunk);
        // R15 VETO SEAM: a discovered structure under an active charter, inside its
        // first-refusal window, REFUSES a third party's claim outright (no charge).
        com.argutus.factions.logic.ClaimVeto.Discovery veto = activeClaimVeto(key, f.id(), player.getUniqueId());
        if (veto != null) {
            return "Claim REFUSED by first refusal: this chunk holds a structure discovered under "
                    + holderDisplay(veto) + "'s charter (charter " + veto.charterId()
                    + "), and the first-refusal window is still running. The ground stays unclaimed "
                    + "until the holder claims it or the window lapses.";
        }
        if (claimOwner.containsKey(key)) {
            return "That chunk is already claimed.";
        }
        if (f.claimCount() >= claimLimit(f)) {
            return "Claim limit reached (" + claimLimit(f) + ").";
        }
        // ENCLAVES (1.6.3, Tyler's ruling 2026-11-28): there is NO contiguity
        // gate — a claim need not touch the faction's existing land. Colonies,
        // enclaves and exclaves anywhere on the map are legal. The old
        // land.contiguity-required key is gone; its absence must never
        // re-impose the gate. Remaining gates, in order: ClaimVeto
        // first-refusal (above), ownership (above), claim cap (above),
        // tiered cost (below).
        // Tiered claim cost (2026-11-27): cheaper while the faction is small.
        // land.claim-cost stays as the fallback default for tier3.
        double legacyCost = plugin.getConfig().getDouble("land.claim-cost", ClaimCost.DEFAULT_TIER3);
        double cost = ClaimCost.costFor(f.claimCount(),
                plugin.getConfig().getDouble("land.claim-cost-tier1", ClaimCost.DEFAULT_TIER1),
                plugin.getConfig().getDouble("land.claim-cost-tier2", ClaimCost.DEFAULT_TIER2),
                plugin.getConfig().getDouble("land.claim-cost-tier3", legacyCost));
        boolean foundingFree = ClaimCost.isFoundingClaim(f.claimCount());
        if (!foundingFree && cost > 0) {
            if (f.treasury().canAfford(cost)) {
                if (!interimSpendAllowed(f, cost)) {
                    return "The interim officer council is capped at "
                            + money(plugin.getConfig().getDouble("succession.interim-treasury-cap", 200))
                            + "/day of treasury spending.";
                }
                f.treasury().withdraw(cost);
                noteInterimSpend(f, cost);
                // 1.6.19 route all sinks: the claim price endows the
                // realm public-works fund (the land's meant recipient).
                f.creditRealmFund(cost);
                msg(player, "Claimed for " + money(cost) + " from the faction treasury (to the realm public-works fund).");
            } else if (balance(player.getUniqueId()) >= cost && withdraw(player.getUniqueId(), cost)) {
                f.creditRealmFund(cost);
                msg(player, "Claimed for " + money(cost) + " from YOUR balance (treasury was short; to the realm public-works fund).");
            } else {
                return "Neither the treasury nor you can afford the " + money(cost) + " claim cost.";
            }
        }
        f.claims().add(key);
        f.claimTimes().put(key, System.currentTimeMillis());
        claimOwner.put(key, f.id());
        if ("feudal".equals(f.governmentId())) {
            // The claim belongs to the fief of whoever claimed it (the King's claims are the capital).
            f.claimLords().put(key, player.getUniqueId());
        }
        save();
        return null;
    }

    public String unclaimChunk(Faction f, Chunk chunk) {
        String key = chunkKey(chunk);
        if (!f.id().equals(claimOwner.get(key))) {
            return "That chunk is not yours.";
        }
        f.claims().remove(key);
        f.claimTimes().remove(key);
        f.claimLords().remove(key);
        if (key.equals(f.altarClaim())) {
            f.setAltarClaim(null);
        }
        if (key.equals(f.cursedAltarClaim())) {
            f.setCursedAltarClaim(null);
        }
        claimOwner.remove(key);
        if (f.hasHome() && chunkKey(f.homeWorld(), (int) Math.floor(f.homeX()) >> 4, (int) Math.floor(f.homeZ()) >> 4).equals(key)) {
            f.clearHome();
        }
        save();
        return null;
    }

    // ---------- relations & war ----------
    public static String pairKey(UUID a, UUID b) {
        String x = a.toString();
        String y = b.toString();
        return x.compareTo(y) <= 0 ? x + "|" + y : y + "|" + x;
    }

    public Relation relationBetween(Faction a, Faction b) {
        if (a == null || b == null) {
            return Relation.NEUTRAL;
        }
        if (a.id().equals(b.id())) {
            return Relation.ALLY;
        }
        return relations.getOrDefault(pairKey(a.id(), b.id()), Relation.NEUTRAL);
    }

    public void setRelation(Faction a, Faction b, Relation relation) {
        String key = pairKey(a.id(), b.id());
        if (relation == Relation.NEUTRAL) {
            relations.remove(key);
            relationExpiries.remove(key);
        } else {
            relations.put(key, relation);
            if (relation == Relation.TRUCE) {
                long expiry = truceExpiryFor(a, b);
                if (expiry > 0) {
                    relationExpiries.put(key, expiry);
                } else {
                    relationExpiries.remove(key);
                }
            } else {
                relationExpiries.remove(key);
            }
        }
        if (relation != Relation.ENEMY && wars.remove(key) != null) {
            // A war just ended: both sides start their peacetime clocks (Junta decay).
            long now = System.currentTimeMillis();
            a.setPeaceSince(now);
            b.setPeaceSince(now);
        }
        save();
    }

    /** Truces are handshakes for some governments: Warband max 3 days, Anarchist max 24h. 0 = no expiry. */
    private long truceExpiryFor(Faction a, Faction b) {
        long now = System.currentTimeMillis();
        long expiry = 0;
        if ("warband".equals(a.governmentId()) || "warband".equals(b.governmentId())) {
            expiry = now + plugin.getConfig().getLong("war.truce-max-days-warband", 3) * 24L * 60 * 60 * 1000;
        }
        if (govOf(a) instanceof com.argutus.factions.gov.AnarchistModule anarchist) {
            long e = now + anarchist.truceMaxHours() * 60L * 60 * 1000;
            expiry = expiry == 0 ? e : Math.min(expiry, e);
        }
        if (govOf(b) instanceof com.argutus.factions.gov.AnarchistModule anarchist) {
            long e = now + anarchist.truceMaxHours() * 60L * 60 * 1000;
            expiry = expiry == 0 ? e : Math.min(expiry, e);
        }
        return expiry;
    }

    /** Sweep expired truces back to Neutral (called from the minute tick). */
    public void sweepRelationExpiries() {
        long now = System.currentTimeMillis();
        for (Map.Entry<String, Long> e : new ArrayList<>(relationExpiries.entrySet())) {
            if (now >= e.getValue()) {
                relationExpiries.remove(e.getKey());
                if (relations.get(e.getKey()) == Relation.TRUCE) {
                    relations.remove(e.getKey());
                    String[] ids = e.getKey().split("\\|");
                    Faction a = byId(UUID.fromString(ids[0]));
                    Faction b = byId(UUID.fromString(ids[1]));
                    if (a != null && b != null) {
                        announce(a, "&eYour truce with " + b.name() + " expired.");
                        announce(b, "&eYour truce with " + a.name() + " expired.");
                    }
                }
            }
        }
    }

    /**
     * Alliance validation (SPEC diplomacy locks). Returns a block reason or null.
     * Covers: Warband no-alliance, Anarchist no binding alliances, Fascist ideology
     * lock, Theocracy vs Demon/Tiefling-majority lock, Cursed Theocracy schism
     * rules, and the Ethnostate kinship lock.
     */
    public String allianceBlockReason(Faction a, Faction b) {
        if ("warband".equals(a.governmentId()) || "warband".equals(b.governmentId())) {
            return "Warbands cannot ally. Truces only.";
        }
        GovernmentModule govA = govOf(a);
        GovernmentModule govB = govOf(b);
        if (govA != null && !govA.bindingAlliances()) {
            return a.name() + " cannot sign binding alliances (truces are handshakes).";
        }
        if (govB != null && !govB.bindingAlliances()) {
            return b.name() + " cannot sign binding alliances (truces are handshakes).";
        }
        if (govA != null && !govA.canAllyGovernment(b.governmentId())) {
            return a.name() + "'s ideology forbids alliance with a " + governmentDisplay(b) + ".";
        }
        if (govB != null && !govB.canAllyGovernment(a.governmentId())) {
            return b.name() + "'s ideology forbids alliance with a " + governmentDisplay(a) + ".";
        }
        // Cursed schism: a Cursed Theocracy can never ally a normal Theocracy, and vice versa.
        if ("theocracy".equals(a.governmentId()) && "theocracy".equals(b.governmentId())
                && isCursed(a) != isCursed(b)) {
            return "The schism is permanent: a Cursed Theocracy and a normal Theocracy can never ally.";
        }
        // Theocracy faith lock (normal church): no alliance with Demon/Tiefling-majority factions.
        String majorityA = majorityRace(a);
        String majorityB = majorityRace(b);
        if ("theocracy".equals(a.governmentId()) && !isCursed(a)
                && ("demon".equals(majorityB) || "tiefling".equals(majorityB))) {
            return "The faith cannot ally with a " + majorityB + "-majority faction. Holy wars only.";
        }
        if ("theocracy".equals(b.governmentId()) && !isCursed(b)
                && ("demon".equals(majorityA) || "tiefling".equals(majorityA))) {
            return "The faith cannot ally with a " + majorityA + "-majority faction. Holy wars only.";
        }
        // Cursed dark pact: CAN ally Demon/Vampire/Tiefling-majority (the reverse of the holy lock) -
        // no extra block; the holy lock above already excludes cursed factions from it.
        // Ethnostate kinship lock: ethnostates of different races cannot ally.
        if (compositionOf(a) == CompositionStatus.ETHNOSTATE
                && compositionOf(b) == CompositionStatus.ETHNOSTATE
                && a.compositionRace() != null && b.compositionRace() != null
                && !a.compositionRace().equals(b.compositionRace())) {
            return "Kinship lock: ethnostates of different races cannot ally.";
        }
        return null;
    }

    /** Exiled / traitor no-rejoin gate for joins and invites. */
    public boolean rejoinBlocked(Faction f, UUID player) {
        Long until = f.noRejoin().get(player);
        return until != null && System.currentTimeMillis() < until;
    }

    public void declareWar(Faction a, Faction b) {
        declareWar(a, b, null);
    }

    public void declareWar(Faction a, Faction b, String actorName) {
        declareWar(a, b, actorName, java.util.Set.of("TERRITORIAL"), "", false);
    }

    /**
     * Full declaration. A second declaration against a faction already at war
     * ADDS the new type(s) to the existing WarData (dual-type war) instead of
     * resetting it — scores, faith and applied terms survive.
     */
    public void declareWar(Faction a, Faction b, String actorName, java.util.Set<String> types, String faithId, boolean callOpen) {
        // VETO SEAM (Crown section C11 remainder R1): registered war-declaration vetoes
        // (e.g. Crown's personal-union war-assent rule) can refuse ANY declaration path.
        String vetoReason = warDeclarationVetoReason(a.id(), b.id());
        if (vetoReason != null) {
            announce(a, "&cWar declaration REFUSED: " + vetoReason);
            announce(b, "&e" + a.name() + "'s war declaration on you was refused: " + vetoReason);
            plugin.getLogger().info("GAZETTE|war_vetoed|" + a.name() + " vs " + b.name() + "|" + vetoReason);
            return;
        }
        String key = pairKey(a.id(), b.id());
        relations.put(key, Relation.ENEMY);
        relationExpiries.remove(key);
        long now = System.currentTimeMillis();
        WarData existing = wars.get(key);
        if (existing != null) {
            for (String t : types) existing.addType(t);
            if (faithId != null && !faithId.isEmpty()) existing.faithId = faithId;
            existing.callOpen = existing.callOpen || callOpen;
            existing.lastAction = now;
            a.setPeaceSince(0);
            b.setPeaceSince(0);
            announce(a, "&cWar with " + b.name() + " expanded: now " + existing.types + "!");
            announce(b, "&c" + a.name() + " expanded its war on you: now " + existing.types + "!");
            if (existing.isReligious()) FactionEvents.religiousWarDeclared(plugin, a, b, actorName, existing.faithId);
            save();
            return;
        }
        WarData war = new WarData();
        war.since = now;
        war.lastAction = now;
        war.types = types.isEmpty() ? "TERRITORIAL" : String.join(",", types);
        war.faithId = faithId == null ? "" : faithId;
        war.callOpen = callOpen;
        wars.put(key, war);
        a.setPeaceSince(0);
        b.setPeaceSince(0);
        announce(a, "&cWar declared on " + b.name() + "!");
        announce(b, "&c" + a.name() + " has declared war on you!");
        if (war.isReligious()) FactionEvents.religiousWarDeclared(plugin, a, b, actorName, war.faithId);
        else FactionEvents.warDeclared(plugin, a, b, actorName);
        // Phase 9: war declaration fires muster alerts on BOTH sides.
        militaryRuntime().muster(a, a.leader(), "");
        militaryRuntime().muster(b, b.leader(), "");
        save();
    }

    /** Phase 9: declare a LIMITED war with RESOURCE/PRESTIGE goals (no annexation beyond terms). Each goal is recorded with its own CB evidence line in the event log. */
    public void declareWarWithGoals(Faction a, Faction b, String actorName, java.util.Set<String> goals, String goalDetail, String cbEvidence) {
        declareWar(a, b, actorName);
        WarData war = wars.get(pairKey(a.id(), b.id()));
        if (war != null) {
            war.goals = String.join(",", goals);
            war.goalDetail = goalDetail == null ? "" : goalDetail;
            if (war.hasGoal("ACKNOWLEDGMENT") || war.hasGoal("MONUMENT") || war.hasGoal("FLAG"))
                FactionEvents.emit(plugin, "war_goals", a, actorName, "LIMITED prestige war on " + b.name() + ": goals " + war.goals + " - CB: " + cbEvidence);
            else
                FactionEvents.emit(plugin, "war_goals", a, actorName, "LIMITED resource war on " + b.name() + ": goals " + war.goals + " at " + war.goalDetail + " - CB: " + cbEvidence);
            plugin.getLogger().info("GAZETTE|war_declared|" + a.name() + " vs " + b.name() + "|goals=" + war.goals + "|cb=" + cbEvidence);
        }
        save();
    }

    public void noteWarAction(Faction a, Faction b) {
        WarData war = wars.get(pairKey(a.id(), b.id()));
        if (war != null) {
            war.lastAction = System.currentTimeMillis();
            save();
        }
    }

    public boolean atWar(Faction f) {
        for (Map.Entry<String, WarData> e : wars.entrySet()) {
            if (e.getKey().contains(f.id().toString())) {
                return true;
            }
        }
        return false;
    }

    // ---------- votes ----------
    public Vote startVote(Faction f, Vote.Type type, UUID proposer, String payload, String description, long windowMillis) {
        Vote v = new Vote(UUID.randomUUID(), f.id(), type, proposer, payload, description,
                System.currentTimeMillis() + windowMillis);
        votes.add(v);
        announce(f, "&eVote started: &f" + description + " &7- /f vote yes or /f vote no");
        save();
        return v;
    }

    public Vote activeVoteFor(Faction f) {
        for (Vote v : votes) {
            if (v.factionId().equals(f.id()) && !v.resolved()) {
                return v;
            }
        }
        return null;
    }

    public void resolveVote(Vote v) {
        v.setResolved(true);
        votes.remove(v);
        Faction f = byId(v.factionId());
        if (f == null) {
            save();
            return;
        }
        boolean passed = v.passed();
        // R40: an Anarchist tradition decision needs CONSENSUS (zero objections +
        // half the assembly participating). A failed consensus changes NOTHING.
        if (passed && v.type() == Vote.Type.TRADITION && "anarchist".equals(f.governmentId())
                && !com.argutus.factions.logic.TraditionMath.consensusReached(v.yesCount(), v.noCount(), f.memberCount())) {
            passed = false;
            f.setLastConsensusFailedAt(System.currentTimeMillis());
            announce(f, "&cNo consensus in the general assembly - the tradition is NOT taken. Nothing changes.");
        }
        announce(f, "&eVote " + (passed ? "&aPASSED" : "&cFAILED") + "&e: &f" + v.description()
                + " &7(" + v.yesCount() + " yes / " + v.noCount() + " no)");
        if (passed) {
            executeVote(f, v);
        } else if (v.type() == Vote.Type.ELECTION && f.successionVotePending()) {
            // Succession election failed to elect: fall back to the senior officer.
            f.setSuccessionVotePending(false);
            UUID fallback = seniorOfficer(f);
            if (fallback != null) {
                plugin.getLogger().info("Succession election in " + f.name()
                        + " failed - falling back to senior officer " + nameOf(fallback) + ".");
                completeSuccession(f, fallback, "SENIOR_OFFICER");
            }
        } else if (v.type() == Vote.Type.CONFIDENCE && plugin.politics() != null) {
            plugin.politics().onConfidenceFailed(f, UUID.fromString(v.payload()));
        }
        save();
    }

    private void executeVote(Faction f, Vote v) {
        var cfg = plugin.getConfig();
        switch (v.type()) {
            case TAX -> {
                double rate = Double.parseDouble(v.payload());
                f.setTaxRate(rate);
                if (govOf(f) instanceof RepublicModule republic) {
                    f.setLuckUntil(System.currentTimeMillis()
                            + republic.luckHoursAfterTaxVote() * 60L * 60 * 1000);
                }
                announce(f, "Tax rate is now " + Math.round(rate * 100) + "%.");
            }
            case WAR -> {
                Faction target = byId(UUID.fromString(v.payload()));
                String letterPending = consumePendingLetterWar(f.id());
                if (target != null && letterPending != null) {
                    // LETTER form approved by vote: the act is handed to ArgutusLetters;
                    // no instant declaration happens (Letters' delivery opens the war).
                    String channel = letterPending.contains("|") ? letterPending.split("\\|")[1] : "CONTRACT_COURIER";
                    org.bukkit.entity.Player proposer = Bukkit.getPlayer(v.proposer());
                    String letterId = proposer != null ? dispatchDeclarationLetter(proposer, f, target, channel) : null;
                    if (letterId != null) {
                        announce(f, "&6Declaration BY LETTER dispatched to " + target.name() + " (letter " + letterId + ", channel " + channel + ")."
                                + (com.argutus.factions.logic.DiplomacyForm.guaranteedChannel(channel)
                                   ? " &c" + com.argutus.factions.logic.DiplomacyForm.r61Warning(channel) : " &7The section L7 package rides on its safe arrival."));
                        plugin.getLogger().info("GAZETTE|declaration_letter|" + f.name() + "|" + target.name() + "|" + letterId + "|" + channel);
                    } else {
                        announce(f, "&cThe WAR vote passed but the declaration letter could not be dispatched: "
                                + lettersHook().lastError() + " No war was declared.");
                    }
                } else {
                String pending = consumePendingReligiousWar(f.id());
                if (target != null && pending != null) {
                    // Religious war approved by vote: charge now, then declare with the threaded faith.
                    String faithId = pending.split("\\|")[0];
                    boolean dual = pending.endsWith("|true");
                    double total = religiousDeclarationTotal(f);
                    if (!f.treasury().withdraw(total)) {
                        announce(f, "&cThe WAR vote passed but the treasury cannot pay the "
                                + money(total) + " religious-war cost - declaration aborted.");
                    } else if (!target.treasury().deposit(total)) {
                        // 1.6.20 guardrail: REFUND_PAYER, declaration aborted.
                        guardCredit("religious-war cost to " + target.name(), total, false, true);
                        f.treasury().deposit(total);
                        announce(f, "&cReligious-war cost " + money(total) + " could not be credited to "
                                + target.name() + " - refunded to your treasury, declaration aborted.");
                    } else {
                        // 1.6.19: declaration + Call costs land in the
                        // opposing (victim) faction's treasury.
                        announce(f, "Religious-war cost " + money(total) + " paid to " + target.name() + " treasury.");
                        java.util.Set<String> types = dual
                                ? java.util.Set.of("RELIGIOUS", "TERRITORIAL") : java.util.Set.of("RELIGIOUS");
                        declareWar(f, target, null, types, faithId, true);
                    }
                } else if (target != null) {
                    declareWar(f, target);
                }
                }
            }
            case GOVCHANGE -> changeGovernment(f, v.payload(), true);
            case AMENDMENT -> {
                String[] parts = v.payload().split("\\|", 2);
                String article = parts[0];
                String text = parts.length > 1 ? parts[1] : "";
                var rule = com.argutus.factions.logic.ConstitutionMath.amendmentRule(f.governmentId());
                if (rule == com.argutus.factions.logic.ConstitutionMath.AmendmentRule.SUPERMAJORITY_DELAY
                        && f.constitution() != null) {
                    long applyAt = System.currentTimeMillis()
                            + plugin.getConfig().getLong("constitution.amendment-delay-hours", 24) * 60L * 60 * 1000;
                    f.constitution().setPendingAmendment(new com.argutus.factions.model.Constitution.PendingAmendment(
                            article, text, rule.name(), applyAt, nameOf(v.proposer())));
                    announce(f, "&eAmendment to " + article + " passed - it takes effect in "
                            + plugin.getConfig().getLong("constitution.amendment-delay-hours", 24) + "h.");
                    save();
                } else {
                    applyAmendment(f, article, text, rule.name(), nameOf(v.proposer()));
                }
            }
            case SPEND -> {
                String[] parts = v.payload().split(":");
                double amount = Double.parseDouble(parts[0]);
                UUID recipient = UUID.fromString(parts[1]);
                if (!interimSpendAllowed(f, amount)) {
                    announce(f, "&cVoted spend of " + money(amount)
                            + " blocked - the interim council is capped at "
                            + money(plugin.getConfig().getDouble("succession.interim-treasury-cap", 200)) + "/day.");
                } else if (f.treasury().withdraw(amount)) {
                    noteInterimSpend(f, amount);
                    if (!deposit(recipient, amount)) {
                        // 1.6.20 guardrail: REFUND_PAYER - back to the treasury.
                        guardCredit("voted spend to " + nameOf(recipient), amount, false, true);
                        f.treasury().deposit(amount);
                        announce(f, "&cVoted spend of " + money(amount) + " could not be credited to "
                                + nameOf(recipient) + " - refunded to the treasury.");
                    } else {
                        announce(f, "Treasury paid " + money(amount) + " to " + nameOf(recipient) + " (voted spend).");
                    }
                } else {
                    announce(f, "&cVoted spend of " + money(amount) + " failed - treasury is short.");
                }
            }
            case ELECTION -> {
                UUID candidate = UUID.fromString(v.payload());
                if (f.members().containsKey(candidate)) {
                    boolean successionElection = f.successionVotePending();
                    UUID prevLeader = f.leader();
                    setLeader(f, candidate);
                    if (successionElection) {
                        f.successionHistory().add(System.currentTimeMillis() + "|" + prevLeader
                                + "|" + candidate + "|ELECTION");
                        f.setInterimSince(0);
                        f.setSuccessionNoticeSent(false);
                        f.setSuccessionVotePending(false);
                        f.setHeirUuid(null);
                        f.setLastLeaderActivity(System.currentTimeMillis());
                        FactionEvents.succession(plugin, f, nameOf(candidate),
                                "Succession in " + f.name() + ": " + nameOf(candidate)
                                        + " is elected leader by succession vote");
                    }
                    if (govOf(f) instanceof RepublicModule republic) {
                        f.setPresidentTermEnd(System.currentTimeMillis()
                                + republic.presidentTermDays() * 24L * 60 * 60 * 1000);
                    }
                    announce(f, nameOf(candidate) + " is the new " + (govOf(f) == null ? "leader" : govOf(f).display()) + " leader.");
                }
            }
            case CONFIDENCE -> {
                // Payload = the coup plotter who forced the vote. Passed = the leader is deposed.
                if (plugin.politics() != null) {
                    plugin.politics().onConfidencePassed(f, UUID.fromString(v.payload()));
                }
            }
            case TRADITION -> {
                // Payload: "take:<tradId>" or "replace:<slot>:<tradId>".
                String[] tp = v.payload().split(":");
                if (tp.length >= 2 && tp[0].equals("take")) {
                    String err = applyTakeTradition(f, tp[1], "DEED");
                    announce(f, err == null ? "&aYour faction has become " + tp[1] + "." : "&cTradition vote passed but the take failed: " + err);
                } else if (tp.length >= 3 && tp[0].equals("replace")) {
                    String err = applyReplaceTradition(f, Integer.parseInt(tp[1]), tp[2], nameOf(v.proposer()));
                    announce(f, err == null ? "&aTradition replaced: slot " + tp[1] + " is now " + tp[2] + "." : "&cTradition vote passed but the replacement failed: " + err);
                }
            }
            case KICK -> {
                UUID target = UUID.fromString(v.payload());
                if (f.members().containsKey(target) && !target.equals(f.leader())) {
                    announce(f, nameOf(target) + " was voted out of the faction.");
                    removeMember(f, target);
                }
            }
        }
    }

    public void setLeader(Faction f, UUID newLeader) {
        UUID old = f.leader();
        Faction.MemberData oldData = f.members().get(old);
        if (oldData != null && !old.equals(newLeader)) {
            oldData.rank = Rank.MEMBER;
        }
        Faction.MemberData newData = f.members().get(newLeader);
        if (newData != null) {
            newData.rank = Rank.LEADER;
        }
        f.setLeader(newLeader);
        f.setRegencyAnnounced(false);
        save();
    }

    /** Government change execution (cost + cooldown + transition). Returns error or null. */
    public String changeGovernment(Faction f, String governmentId, boolean chargeCost) {
        return changeGovernment(f, governmentId, chargeCost, null);
    }

    public String changeGovernment(Faction f, String governmentId, boolean chargeCost, String actorName) {
        // §U1 §4 (fix wave A-4): government-change EXECUTION is a structural write — owner server only.
        String gate = structuralGate(f, "government-change");
        if (gate != null) {
            return gate;
        }
        if (f.interimSince() > 0) {
            return "An interim officer council cannot change the government.";
        }
        GovernmentModule gov = govs.get(governmentId);
        if (gov == null) {
            return "Unknown government: " + governmentId;
        }
        long now = System.currentTimeMillis();
        if (chargeCost) {
            // A successful coup opens a free-change window (the takeover menu).
            boolean freeWindow = now < f.freeGovChangeUntil();
            if (!freeWindow && now < f.govChangeCooldownUntil()) {
                return "Government change is on cooldown.";
            }
            double cost = plugin.getConfig().getDouble("government-change.cost", 500);
            if (!freeWindow && !f.treasury().withdraw(cost)) {
                return "The treasury cannot afford the " + money(cost) + " government change.";
            }
            if (!freeWindow) {
                // 1.6.19: the change fee endows the realm fund.
                f.creditRealmFund(cost);
                announce(f, "Government-change fee " + money(cost) + " paid into the realm public-works fund.");
            }
            if (freeWindow) {
                f.setFreeGovChangeUntil(0);
            }
        }
        String fromGov = f.governmentId();
        f.setGovernmentId(governmentId);
        if (!"theocracy".equals(governmentId)) {
            // Leaving the church ends any curse/rite in progress.
            f.setCursedActive(false);
            f.setRiteUntil(0);
            f.setCursedAltarClaim(null);
        }
        f.setTaxRate(gov.defaultTaxRate());
        if (!gov.titles().contains(f.title())) {
            f.setTitle(gov.titles().isEmpty() ? gov.display() : gov.titles().get(0));
        }
        long cooldown = plugin.getConfig().getLong("government-change.cooldown-days", 7) * 24L * 60 * 60 * 1000;
        long transition = plugin.getConfig().getLong("government-change.transition-hours", 24) * 60L * 60 * 1000;
        f.setGovChangeCooldownUntil(now + cooldown);
        f.setTransitionUntil(now + transition);
        if ("republic".equals(governmentId) && gov instanceof RepublicModule republic) {
            f.setPresidentTermEnd(now + republic.presidentTermDays() * 24L * 60 * 60 * 1000);
        }
        announce(f, "&eGovernment changed to " + gov.display() + "! Buffs are off for "
                + plugin.getConfig().getLong("government-change.transition-hours", 24) + "h (transition).");
        // v1.4.0: archive the old constitution, generate the new one by convention.
        if (f.constitution() != null) {
            var fresh = com.argutus.factions.logic.ConstitutionText.generate(
                    governmentId, com.argutus.factions.model.Constitution.AdoptedVia.CONVENTION,
                    System.currentTimeMillis());
            fresh.archived().addAll(f.constitution().archived());
            fresh.archived().add(f.constitution().snapshot());
            f.setConstitution(fresh);
        } else {
            generateConstitution(f, com.argutus.factions.model.Constitution.AdoptedVia.CONVENTION);
        }
        FactionEvents.governmentChange(plugin, f, actorName, fromGov, governmentId);
        save();
        return null;
    }

    /** Merchant Oligarchy Board: the richest members by lifetime treasury contributions. */
    public List<UUID> boardOf(Faction f) {
        int size = 3;
        if (govOf(f) instanceof com.argutus.factions.gov.OligarchyModule oligarchy) {
            size = oligarchy.boardSize();
        }
        List<Map.Entry<UUID, Faction.MemberData>> entries = new ArrayList<>(f.members().entrySet());
        entries.sort((a, b) -> {
            int byContribution = Double.compare(b.getValue().lifetimeContribution, a.getValue().lifetimeContribution);
            return byContribution != 0 ? byContribution : Long.compare(a.getValue().joinedAt, b.getValue().joinedAt);
        });
        List<UUID> board = new ArrayList<>();
        for (Map.Entry<UUID, Faction.MemberData> e : entries) {
            if (board.size() >= size) {
                break;
            }
            board.add(e.getKey());
        }
        return board;
    }

    public static String nameOf(UUID player) {
        String name = Bukkit.getOfflinePlayer(player).getName();
        return name == null ? player.toString().substring(0, 8) : name;
    }

    // ---------- invites / chat / bypass / duels ----------
    public Map<UUID, Invite> invites() { return invites; }
    public Map<UUID, ChatMode> chatModes() { return chatModes; }
    public Set<UUID> bypass() { return bypass; }
    public Map<UUID, Duel> duels() { return duels; }

    /** Upkeep grace hours for a faction (Anarchist 12h override, everyone else the global config). */
    public long graceHours(Faction f) {
        GovernmentModule gov = govOf(f);
        if (gov != null && gov.upkeepGraceHours() >= 0) {
            return gov.upkeepGraceHours();
        }
        return plugin.getConfig().getLong("land.upkeep-grace-hours", 24);
    }

    /**
     * Pay a faction's daily upkeep. Feudal Pacts split the bill across fief funds
     * by claim share (each fief pays for its own claims; the royal treasury pays
     * the capital's share and covers fief shortfalls). Returns true when fully paid.
     */
    public boolean payUpkeep(Faction f, double upkeep) {
        if (!"feudal".equals(f.governmentId()) || f.claimLords().isEmpty()) {
            if (f.treasury().canAfford(upkeep)) {
                f.treasury().withdraw(upkeep);
                // 1.6.19: upkeep pays the realm's works/garrison -
                // credited to the public-works fund, never vanishes.
                f.creditRealmFund(upkeep);
                return true;
            }
            return false;
        }
        Map<UUID, Integer> claimsByLord = new HashMap<>();
        for (String claim : f.claims()) {
            UUID lord = f.claimLords().getOrDefault(claim, f.leader());
            claimsByLord.merge(lord, 1, Integer::sum);
        }
        int totalClaims = Math.max(1, f.claimCount());
        double unpaid = 0.0;
        for (Map.Entry<UUID, Integer> e : claimsByLord.entrySet()) {
            double share = upkeep * e.getValue() / totalClaims;
            if (e.getKey().equals(f.leader())) {
                if (!f.treasury().withdraw(share)) {
                    unpaid += share;
                }
            } else if (!f.withdrawFief(e.getKey(), share)) {
                unpaid += share;
            }
        }
        if (unpaid > 0) {
            // The crown covers fief shortfalls when it can (and eats the debt when it can't).
            if (f.treasury().canAfford(unpaid)) {
                f.treasury().withdraw(unpaid);
            } else {
                // Partial fief payments already left the fief funds;
                // they still land in the realm fund (never burned)
                // even though the bill as a whole went unpaid.
                f.creditRealmFund(Math.max(0, upkeep - unpaid));
                return false;
            }
        }
        f.creditRealmFund(upkeep); // 1.6.19: fief/royal shares endow the realm fund
        return true;
    }

    // ---------- daily engine: snapshots + upkeep ----------
    public void runDailyUpkeep() {
        long now = System.currentTimeMillis();
        // 1) Daily balance snapshots for EVERY faction member (tax average).
        for (Faction f : factions.values()) {
            for (UUID member : f.members().keySet()) {
                List<Double> list = snapshots.computeIfAbsent(member, k -> new ArrayList<>());
                list.add(balance(member));
                while (list.size() > 7) {
                    list.remove(0);
                }
            }
            // 1b) Daily racial composition snapshot (weekly composition is calculated from these).
            if (racesHook.available()) {
                List<Map<String, Integer>> days = compositionSnapshots.computeIfAbsent(f.id(), k -> new ArrayList<>());
                days.add(liveRaceCounts(f));
                while (days.size() > 7) {
                    days.remove(0);
                }
            }
        }
        // 2) Per-faction upkeep, offline-tax crossing detection, term notices.
        for (Faction f : new ArrayList<>(factions.values())) {
            boolean established = TaxMath.offlineTaxApplies(f.memberCount(), f.claimCount(),
                    plugin.getConfig().getInt("tax.offline-min-members", 5),
                    plugin.getConfig().getInt("tax.offline-min-claims", 30));
            if (established && f.offlineWarnedAt() == 0) {
                f.setOfflineWarnedAt(now);
                announce(f, "&eYour faction is now ESTABLISHED (" + f.memberCount() + " members, "
                        + f.claimCount() + " claims). Offline members will be taxed starting in "
                        + plugin.getConfig().getInt("tax.offline-warning-days", 3) + " days.");
            }

            // §U1 §6 (fix wave A-1): under unitary, the upkeep beat runs ONCE —
            // owner server only, claimed in-record via DailyBeats, priced on the
            // COMBINED cross-server claim count, charged to the ONE treasury in
            // the same mutation as the stamp. The loser stands down and reads
            // the recorded outcome for its physical consequences (grace/drops).
            boolean unitaryBeat = unitaryOn();
            Boolean unitaryPaid = null; // null = shipped local path decides
            double upkeep = upkeepFor(f);
            if (unitaryBeat) {
                var svc = plugin.unitary();
                svc.freshApply(f, this);
                int combined = svc.combinedClaimCount(f, this);
                upkeep = upkeepForClaims(f, combined);
                var beats = new com.argutus.factions.unitary.DailyBeats(svc);
                var outcome = beats.runUpkeep(f.id(), combined,
                        govOf(f) == null ? 0 : govOf(f).freeUpkeepChunks(),
                        upkeepMultiplier(f), todayKey());
                switch (outcome) {
                    case PAID -> unitaryPaid = Boolean.TRUE;
                    case UNPAID -> unitaryPaid = Boolean.FALSE;
                    case STOOD_DOWN -> {
                        String res = beats.upkeepResult(f.id(), todayKey());
                        if ("PAID".equals(res)) unitaryPaid = Boolean.TRUE;
                        else if ("UNPAID".equals(res)) unitaryPaid = Boolean.FALSE;
                    }
                    case NOT_OWNER -> {
                        String res = beats.upkeepResult(f.id(), todayKey());
                        if ("PAID".equals(res)) unitaryPaid = Boolean.TRUE;
                        else if ("UNPAID".equals(res)) unitaryPaid = Boolean.FALSE;
                        // No result yet: the owner has not run today's beat — this
                        // server judges no money and drops nothing today (§6).
                    }
                    case NO_RECORD -> { /* migration state: shipped local path below */ }
                }
                svc.freshApply(f, this); // local treasury now mirrors the one treasury
            }
            if (upkeep > 0) {
                if (unitaryPaid != null ? unitaryPaid : payUpkeep(f, upkeep)) {
                    f.setUpkeepDebtSince(0);
                    // 1.6.19: name the recipient (realm public-works
                    // fund; the unitary beat credits it in-record).
                    announce(f, "Land upkeep " + money(upkeep) + " paid into the realm public-works fund.");
                } else {
                    long grace = graceHours(f);
                    if (f.upkeepDebtSince() == 0) {
                        f.setUpkeepDebtSince(now);
                        announce(f, "&cTreasury cannot pay upkeep (" + money(upkeep) + "/day)! "
                                + "Oldest claims start dropping in " + grace + "h.");
                    } else if (now - f.upkeepDebtSince() >= grace * 60L * 60 * 1000
                            && !f.claims().isEmpty()) {
                        String oldest = f.claims().iterator().next();
                        // Keep the home chunk for last.
                        if (f.claims().size() > 1 && f.hasHome()
                                && oldest.equals(chunkKey(f.homeWorld(), (int) Math.floor(f.homeX()) >> 4, (int) Math.floor(f.homeZ()) >> 4))) {
                            var it = f.claims().iterator();
                            it.next();
                            oldest = it.next();
                        }
                        f.claims().remove(oldest);
                        f.claimTimes().remove(oldest);
                        f.claimLords().remove(oldest);
                        if (oldest.equals(f.altarClaim())) {
                            f.setAltarClaim(null);
                        }
                        if (oldest.equals(f.cursedAltarClaim())) {
                            f.setCursedAltarClaim(null);
                        }
                        claimOwner.remove(oldest);
                        f.setUpkeepDebtSince(now); // one claim per day after grace
                        announce(f, "&cUpkeep unpaid - claim " + oldest + " was lost.");
                    }
                }
            }

            // Watch upkeep (Phase 2 counter-espionage): 25/day from the treasury,
            // auto-off when the treasury cannot pay; disabled while sabotaged.
            if (f.watchEnabled() && (!unitaryOn() || plugin.unitary().mayStructuralWrite(f.id()))) {
                // §U1: under unitary the Watch is charged ONCE, by the owner server,
                // against the one treasury — the peer's daily pass skips the charge
                // (mayStructuralWrite is the owner test; the Watch stays enabled locally).
                if (now < f.sabotageUntil()) {
                    // Watch is blinded by sabotage - no charge, no protection.
                } else if (f.treasury().withdraw(plugin.getConfig().getDouble("espionage.watch-daily-cost", 25))) {
                    // 1.6.19: Watch wages land in the realm fund (the
                    // watch/garrison wage fund), announced, never burned.
                    double watchCost = plugin.getConfig().getDouble("espionage.watch-daily-cost", 25);
                    f.creditRealmFund(watchCost);
                    announce(f, "Watch wages " + money(watchCost) + " paid into the realm public-works fund.");
                } else {
                    f.setWatchEnabled(false);
                    announce(f, "&cThe Watch has been stood down - the treasury cannot pay its "
                            + money(plugin.getConfig().getDouble("espionage.watch-daily-cost", 25)) + "/day upkeep.");
                }
            }

            // Fascist succession: an absent Supreme Leader is replaced by his Deputy, instantly.
            if ("fascist".equals(f.governmentId()) && f.deputy() != null
                    && f.members().containsKey(f.deputy())
                    && govOf(f) instanceof com.argutus.factions.gov.FascistModule fascist) {
                Player leaderOnline = Bukkit.getPlayer(f.leader());
                long lastSeen = Bukkit.getOfflinePlayer(f.leader()).getLastSeen();
                if (leaderOnline == null && lastSeen > 0
                        && now - lastSeen >= fascist.deputySuccessionDays() * 24L * 60 * 60 * 1000) {
                    UUID deputy = f.deputy();
                    f.setDeputy(null);
                    setLeader(f, deputy);
                    announce(f, "&eThe Supreme Leader has vanished. The Deputy, " + nameOf(deputy)
                            + ", takes command instantly.");
                }
            }

            if ("republic".equals(f.governmentId()) && f.presidentTermEnd() > 0 && now > f.presidentTermEnd()) {
                announce(f, "&eThe President's term has expired. Run /f elect <player> to elect a new one.");
                f.setPresidentTermEnd(now + 24L * 60 * 60 * 1000); // nag once a day, leader stays as caretaker
            }

            if (isRegency(f) && !f.regencyAnnounced()) {
                f.setRegencyAnnounced(true);
                announce(f, "&cREGENCY: your ruler has been offline 7+ days. Buffs are off, upkeep is up. "
                        + "An officer can /f crown to take over.");
            }
        }
        // 2b) Phase 9 military daily cycle: service days, payroll + arrears, auto-promotion, levy, prestige.
        militaryRuntime().dailyCycle();
        // 2c) Phase 10 traditions daily tick: availability lapse (90d), legacy feats, veto pruning.
        traditionDailyTick(now);
        // 3) War lapse - R67 ABOLISHED by default: war.lapse-days <= 0 (the shipped
        // default, 0) means wars NEVER self-extinguish; they end by treaty, victory
        // or exhaustion-forced peace. A server may reintroduce a lapse via config.
        long lapseDays = plugin.getConfig().getLong("war.lapse-days", 0);
        for (String key : new ArrayList<>(wars.keySet())) {
            WarData war = wars.get(key);
            if (war != null && com.argutus.factions.logic.WarLapseMath.shouldLapse(lapseDays, war.lastAction, now)) {
                wars.remove(key);
                relations.remove(key);
                String[] ids = key.split("\\|");
                Faction a = byId(UUID.fromString(ids[0]));
                Faction b = byId(UUID.fromString(ids[1]));
                if (a != null && b != null) {
                    a.setPeaceSince(now);
                    b.setPeaceSince(now);
                    announce(a, "&eWar with " + b.name() + " lapsed (" + lapseDays + " days, no action - config war.lapse-days). Peace.");
                    announce(b, "&eWar with " + a.name() + " lapsed (" + lapseDays + " days, no action - config war.lapse-days). Peace.");
                }
            }
        }
        save();
    }

    // ---------- weekly tax ----------

    /** The rate a faction actually levies this week (fixed governments, Junta war rate, Oligarchy AH-fallback, Ascetic cap). */
    public double effectiveRate(Faction f) {
        GovernmentModule gov = govOf(f);
        double rate = f.taxRate();
        if (gov != null && gov.taxMode() == GovernmentModule.DecisionMode.FIXED) {
            rate = gov.defaultTaxRate();
        }
        if ("junta".equals(f.governmentId()) && gov instanceof JuntaModule junta && atWar(f)) {
            rate = junta.warTaxRate();
        }
        if ("oligarchy".equals(f.governmentId())
                && gov instanceof com.argutus.factions.gov.OligarchyModule oligarchy
                && Bukkit.getPluginManager().getPlugin("AuctionHouse") == null) {
            // Spec fallback: no AuctionHouse hook -> +3 points on the levy instead of the transaction tax.
            rate += oligarchy.levyFallbackBonus();
        }
        double cap = DoctrineEffects.taxCap(f.doctrineId());
        if (cap != Double.MAX_VALUE && gov != null && gov.minTaxRate() <= cap) {
            rate = Math.min(rate, cap);
        }
        return Math.max(0.0, rate);
    }

    /** Per-member rate: Ethnostate honorary citizens pay +5 points. */
    public double memberRate(Faction f, UUID member, double baseRate) {
        if (compositionOf(f) == CompositionStatus.ETHNOSTATE && f.compositionRace() != null) {
            String race = racesHook.raceIdOf(member);
            if (race != null && !race.equals(f.compositionRace())) {
                return baseRate + 0.05;
            }
        }
        return baseRate;
    }

    /** Per-member tax floor: Junta recruits get half floor protection. */
    public double memberFloor(Faction f, UUID member, double baseFloor) {
        Faction.MemberData data = f.members().get(member);
        if ("junta".equals(f.governmentId()) && data != null && data.rank == Rank.RECRUIT) {
            return baseFloor * 0.5;
        }
        return baseFloor;
    }

    public void runWeeklyTax() {
        long now = System.currentTimeMillis();
        double floor = plugin.getConfig().getDouble("tax.floor", 250);
        double recruitFactor = plugin.getConfig().getDouble("tax.recruit-factor", 0.5);
        long warningMillis = plugin.getConfig().getLong("tax.offline-warning-days", 3) * 24L * 60 * 60 * 1000;

        // Weekly rollovers first: composition recalculation, Technocracy council,
        // Collective/Anarchist rotation (the new order taxes under the new status).
        if (plugin.politics() != null) {
            plugin.politics().weeklyRollovers();
        }

        // §U1 §6 (fix wave A-1): the tax beat is claimed per faction below.
        var taxBeats = unitaryOn() ? new com.argutus.factions.unitary.DailyBeats(plugin.unitary()) : null;
        String taxStamp = unitaryOn() ? currentWeekStamp() : null;
        for (Faction f : new ArrayList<>(factions.values())) {
            if (taxBeats != null) {
                // One roster, one treasury, ONE collection: owner claims the
                // in-record stamp; the loser stands down for this faction.
                plugin.unitary().freshApply(f, this);
                var taxOutcome = taxBeats.claimTax(f.id(), taxStamp);
                if (taxOutcome == com.argutus.factions.unitary.DailyBeats.BeatOutcome.STOOD_DOWN
                        || taxOutcome == com.argutus.factions.unitary.DailyBeats.BeatOutcome.NOT_OWNER) {
                    continue; // the one collection runs on the owner / already ran
                }
                // WON: this server collects. NO_RECORD: migration state — collect locally as 1.6.11 did.
                plugin.unitary().freshApply(f, this);
            }
            GovernmentModule gov = govOf(f);
            boolean established = TaxMath.offlineTaxApplies(f.memberCount(), f.claimCount(),
                    plugin.getConfig().getInt("tax.offline-min-members", 5),
                    plugin.getConfig().getInt("tax.offline-min-claims", 30));
            boolean offlineActive = TaxMath.offlineTaxActive(established, f.offlineWarnedAt(), now, warningMillis);
            f.taxedThisCycle().clear();

            if ("feudal".equals(f.governmentId())) {
                runFeudalCollection(f, offlineActive);
                // LOW-8 (1.6.2): persist this faction's ledger right after
                // its Vault legs, so a crash mid-run cannot revert it while
                // the Vault money stays moved.
                save();
                continue;
            }

            double rate = effectiveRate(f);
            if (rate <= 0) {
                continue;
            }
            double total = 0.0;
            int taxed = 0;
            for (Map.Entry<UUID, Faction.MemberData> e : new ArrayList<>(f.members().entrySet())) {
                UUID member = e.getKey();
                boolean online = Bukkit.getPlayer(member) != null;
                if (!online && !offlineActive) {
                    continue;
                }
                List<Double> snaps = snapshots.getOrDefault(member, List.of());
                double avg = snaps.isEmpty() ? balance(member) : TaxMath.averageBalance(snaps);
                boolean recruit = e.getValue().rank == Rank.RECRUIT;
                double due = TaxMath.levy(avg, memberFloor(f, member, floor),
                        memberRate(f, member, rate), recruit, recruitFactor);
                if (due <= 0) {
                    continue;
                }
                double collect = Math.min(due, balance(member));
                if (collect > 0 && withdraw(member, collect)) {
                    total += collect;
                    taxed++;
                    f.taxedThisCycle().add(member);
                }
            }
            if (total > 0) {
                double bonus = 0.0;
                if (gov instanceof MonarchyModule monarchy && buffsActive(f)) {
                    bonus += monarchy.mintBonus();
                }
                if (compositionOf(f) == CompositionStatus.ETHNOSTATE) {
                    bonus += 0.10; // unity compliance
                }
                // Audit fix E-2: traditions compose into the treasury pool here
                // (Seafaring +10 / Road Wardens +15 pts, sub-capped to +10 by
                // traditionPoolPoints), then the +15% collection cap binds.
                bonus = com.argutus.factions.logic.TraditionMath.composeCollectionBonus(bonus,
                        traditionPoolPoints(f, "treasury"), CompositionMath.collectionBonusCap());
                // No burned money: Melting Pot inefficiency no longer
                // evaporates 10% of members' tax; treasury credited in full.
                double credited = total * (1.0 + bonus);
                f.treasury().deposit(credited);
                announce(f, "&eTaxes collected: " + money(total) + " from " + taxed
                        + " members. Treasury: " + money(f.treasury().balance()) + ".");
            }

            if ("oligarchy".equals(f.governmentId())
                    && gov instanceof com.argutus.factions.gov.OligarchyModule oligarchy) {
                runOligarchyWeek(f, oligarchy);
            }
            if ("collective".equals(f.governmentId())
                    && gov instanceof com.argutus.factions.gov.CollectiveModule collective) {
                runCollectiveDividend(f, collective, now);
            }
            // LOW-8 (1.6.2): per-faction save - the tax/dividend Vault legs
            // above commit immediately; the ledger must reach disk before
            // the next faction is processed, not only at the end of the run.
            save();
        }
        snapshots.clear();
        save();
    }

    /** Oligarchy weekly: 2% treasury interest (capped) + the no-AuctionHouse dividend fallback. */
    private void runOligarchyWeek(Faction f, com.argutus.factions.gov.OligarchyModule oligarchy) {
        double interest = Math.min(f.treasury().balance() * oligarchy.interestRate(), oligarchy.interestCap());
        if (interest > 0) {
            f.treasury().deposit(interest);
            announce(f, "&eTreasury interest: +" + money(interest) + " this week.");
        }
        if (Bukkit.getPluginManager().getPlugin("AuctionHouse") == null
                && f.treasury().balance() > oligarchy.dividendTreasuryThreshold()
                && !f.members().isEmpty()) {
            double each = oligarchy.dividendAmount();
            double totalCost = each * f.memberCount();
            if (f.treasury().withdraw(totalCost)) {
                for (UUID member : f.members().keySet()) {
                    if (!deposit(member, each)) {
                        // 1.6.20 guardrail: REFUND_PAYER - back to the treasury.
                        guardCredit("oligarchy dividend to " + nameOf(member), each, false, true);
                        f.treasury().deposit(each);
                    }
                }
                announce(f, "&eThe Board declares a dividend: " + money(each) + " to every member.");
            }
        }
    }

    /** Collective weekly: surplus above the reserve is split equally to members who were taxed and meet the tenure rule. */
    private void runCollectiveDividend(Faction f, com.argutus.factions.gov.CollectiveModule collective, long now) {
        long tenureDays = collective.dividendTenureDays();
        if (compositionOf(f) == CompositionStatus.MELTING_POT) {
            tenureDays = 3; // Proletarian International synergy
        }
        List<UUID> eligible = new ArrayList<>();
        for (UUID member : f.taxedThisCycle()) {
            Faction.MemberData data = f.members().get(member);
            if (data != null && now - data.joinedAt >= tenureDays * 24L * 60 * 60 * 1000) {
                eligible.add(member);
            }
        }
        double surplus = f.treasury().balance() - collective.dividendReserve();
        if (surplus <= 0 || eligible.isEmpty()) {
            return;
        }
        double each = surplus / eligible.size();
        if (each <= 0 || !f.treasury().withdraw(surplus)) {
            return;
        }
        for (UUID member : eligible) {
            if (!deposit(member, each)) {
                // 1.6.20 guardrail: REFUND_PAYER - back to the treasury.
                guardCredit("collective dividend to " + nameOf(member), each, false, true);
                f.treasury().deposit(each);
            }
        }
        announce(f, "&eCollective dividend: " + money(each) + " to each of " + eligible.size()
                + " contributing members. The reserve holds " + money(collective.dividendReserve()) + ".");
    }

    /**
     * Feudal weekly: members pay the fixed levy to their lord's fief fund (the
     * lord of the fief containing their first ArgutusCore home; the King's fund -
     * the royal treasury - by default), then every lord passes the upward share
     * of their fund to the royal treasury.
     */
    private void runFeudalCollection(Faction f, boolean offlineActive) {
        if (!(govOf(f) instanceof com.argutus.factions.gov.FeudalModule feudal)) {
            return;
        }
        double floor = plugin.getConfig().getDouble("tax.floor", 250);
        double recruitFactor = plugin.getConfig().getDouble("tax.recruit-factor", 0.5);
        double rate = feudal.defaultTaxRate();
        double total = 0.0;
        int taxed = 0;
        for (Map.Entry<UUID, Faction.MemberData> e : new ArrayList<>(f.members().entrySet())) {
            UUID member = e.getKey();
            boolean online = Bukkit.getPlayer(member) != null;
            if (!online && !offlineActive) {
                continue;
            }
            List<Double> snaps = snapshots.getOrDefault(member, List.of());
            double avg = snaps.isEmpty() ? balance(member) : TaxMath.averageBalance(snaps);
            boolean recruit = e.getValue().rank == Rank.RECRUIT;
            double due = TaxMath.levy(avg, floor, rate, recruit, recruitFactor);
            if (due <= 0) {
                continue;
            }
            double collect = Math.min(due, balance(member));
            if (collect > 0 && withdraw(member, collect)) {
                total += collect;
                taxed++;
                f.taxedThisCycle().add(member);
                UUID lord = lordOfMember(f, member);
                if (lord.equals(f.leader())) {
                    f.treasury().deposit(collect);
                } else {
                    f.depositFief(lord, collect);
                }
            }
        }
        // Lords pass the upward share of their fief funds to the crown.
        for (UUID lord : new ArrayList<>(f.fiefFunds().keySet())) {
            if (lord.equals(f.leader())) {
                continue;
            }
            double fund = f.fiefFund(lord);
            double upward = fund * feudal.upwardShare();
            if (upward > 0 && f.withdrawFief(lord, upward)) {
                f.treasury().deposit(upward);
            }
        }
        if (total > 0) {
            announce(f, "&eFeudal levies collected: " + money(total) + " from " + taxed
                    + " members (lords keep their fief funds; the crown's share is in the treasury: "
                    + money(f.treasury().balance()) + ").");
        }
    }

    /** The lord a member's levy flows to: lord of the fief holding their first Core home, else the King. */
    public UUID lordOfMember(Faction f, UUID member) {
        List<org.bukkit.Location> homes = skillsHook.homesOf(member);
        for (org.bukkit.Location home : homes) {
            String key = chunkKey(home.getWorld().getName(), home.getBlockX() >> 4, home.getBlockZ() >> 4);
            if (f.claims().contains(key)) {
                UUID lord = f.claimLords().get(key);
                if (lord != null && f.members().containsKey(lord)) {
                    return lord;
                }
            }
        }
        return f.leader();
    }

    /** Projected levy for /f tax. */
    public double projectedLevy(Faction f, UUID player) {
        double floor = plugin.getConfig().getDouble("tax.floor", 250);
        double recruitFactor = plugin.getConfig().getDouble("tax.recruit-factor", 0.5);
        List<Double> snaps = snapshots.getOrDefault(player, List.of());
        double avg = snaps.isEmpty() ? balance(player) : TaxMath.averageBalance(snaps);
        Faction.MemberData data = f.members().get(player);
        boolean recruit = data != null && data.rank == Rank.RECRUIT;
        return TaxMath.projectedLevy(avg, memberFloor(f, player, floor),
                memberRate(f, player, effectiveRate(f)), recruit, recruitFactor);
    }

    // ======================================================================
    // Phase 10: TRADITIONS runtime + VETO SEAM (R15 / R1) + deed API
    // ======================================================================

    /** Tier population for tradition slots: player members + citizens TOGETHER (R35 superseded). */
    public int traditionPopulation(Faction f) {
        return com.argutus.factions.logic.TraditionMath.combinedPopulation(f.memberCount(), npcsHook().citizenCount(f.id()));
    }

    public int traditionSlots(Faction f) {
        var cfg = plugin.getConfig();
        return com.argutus.factions.logic.TraditionMath.slotCount(traditionPopulation(f),
                cfg.getBoolean("traditions.legacy-slot-enabled", true), f.legacySlotEarned());
    }

    public com.argutus.factions.logic.TraditionMath.GateContext traditionGateContext(Faction f) {
        double treantBase = 0, vampireEff = 0;
        if (racesHook.available() && f.memberCount() > 0) {
            int treant = 0, vamp = 0;
            for (UUID member : f.members().keySet()) {
                String base = racesHook.baseRaceIdOf(member);
                if ("treant".equalsIgnoreCase(base)) treant++;
                String eff = racesHook.effectiveRaceIdOf(member);
                if ("vampire".equalsIgnoreCase(eff)) vamp++;
            }
            treantBase = (double) treant / f.memberCount();
            vampireEff = (double) vamp / f.memberCount();
        }
        boolean undeath = false;
        if (faithHook.available()) {
            String sf = faithHook.stateFaithOf(f.id());
            if (sf != null && (sf.toLowerCase().contains("undeath") || sf.toLowerCase().contains("undead"))) undeath = true;
        }
        return new com.argutus.factions.logic.TraditionMath.GateContext(
                f.governmentId(), treantBase, vampireEff, undeath, false);
    }

    public double traditionProgressOf(Faction f, com.argutus.factions.logic.TraditionMath.Trad t) {
        return t == null || t.deedKey == null ? 0 : f.traditionProgress().getOrDefault(t.deedKey, 0.0);
    }

    /**
     * Deed progress API (the zero-build guarantee: progress binds the FACTION,
     * fed from faction-level ledgers - ports, caravans, jobs, missions - by
     * whichever system owns the ledger; NPC factions accrue at 0.7x, R41).
     * Returns an error or null. Completing a deed makes the tradition AVAILABLE.
     */
    public String recordTraditionProgress(Faction f, String deedKey, double delta, boolean npcFaction) {
        if (f == null || deedKey == null) return "Unknown faction or deed.";
        double applied = com.argutus.factions.logic.TraditionMath.deedProgressDelta(delta, npcFaction,
                plugin.getConfig().getDouble("traditions.npc-deed-pace", 0.7));
        if (applied <= 0) return null;
        f.traditionProgress().merge(deedKey, applied, Double::sum);
        for (var t : com.argutus.factions.logic.TraditionMath.Trad. values()) {
            if (deedKey.equals(t.deedKey) && !f.holdsTradition(t.id) && !f.traditionAvailable().containsKey(t.id)
                    && com.argutus.factions.logic.TraditionMath.deedComplete(t, f.traditionProgress().getOrDefault(deedKey, 0.0))
                    && com.argutus.factions.logic.TraditionMath.governmentAllowed(t, f.governmentId())) {
                f.traditionAvailable().put(t.id, System.currentTimeMillis());
                announce(f, "&6Your faction has become &f" + t.display + "&6. Take it, or let it pass - /f tradition");
                plugin.getLogger().info("GAZETTE|tradition_available|" + f.name() + "|" + t.id);
            }
        }
        save();
        return null;
    }

    /** Legacy-slot feat API (war won / cathedral raised / top prestige band). */
    public void recordLegacyFeat(Faction f, String feat) {
        if (f == null || feat == null) return;
        switch (feat.toLowerCase()) {
            case "war_won" -> f.setLegacyWarWon(true);
            case "cathedral" -> f.setLegacyCathedralRaised(true);
            case "prestige" -> f.setLegacyTopPrestige(true);
            default -> { return; }
        }
        boolean earned = com.argutus.factions.logic.TraditionMath.legacyFeatEarned(
                f.legacyWarWon(), f.legacyCathedralRaised(), f.legacyTopPrestige());
        if (earned && !f.legacySlotEarned()) {
            f.setLegacySlotEarned(true);
            announce(f, "&6LEGACY: your faction has earned a 4th (legacy) tradition slot by feat.");
            plugin.getLogger().info("GAZETTE|tradition_legacy_slot|" + f.name() + "|" + feat);
        }
        save();
    }

    /**
     * Start (or immediately apply) a tradition TAKE under the government's
     * decision rule. Returns an error message or null. Founding takes
     * (slot 0, via FOUNDING) are the founder's pick - no vote, per R36 the
     * gate is the whole requirement.
     */
    public String startTakeTradition(Faction f, UUID actor, String traditionId, boolean founding) {
        var t = com.argutus.factions.logic.TraditionMath.Trad.byId(traditionId);
        if (t == null) return "Unknown tradition: " + traditionId;
        if (f.holdsTradition(t.id)) return "Your faction already holds " + t.display + ".";
        if (f.traditions().size() >= traditionSlots(f)) return "No free tradition slot (" + f.traditions().size() + "/" + traditionSlots(f) + "). Replace one instead.";
        if (founding) {
            if (!f.traditions().isEmpty()) return "The founding pick is only for a brand-new faction's first tradition.";
            if (!com.argutus.factions.logic.TraditionMath.foundingEligible(t, traditionGateContext(f)))
                return t.display + " is not founding-eligible for your faction (gate unmet, or deed-locked).";
            return applyTakeTradition(f, t.id, "FOUNDING");
        }
        if (!f.traditionAvailable().containsKey(t.id)
                && !com.argutus.factions.logic.TraditionMath.takeable(t, traditionGateContext(f), traditionProgressOf(f, t)))
            return t.display + " is not available: its gate is unmet and its deed is incomplete (" + t.gateText + ").";
        var rule = com.argutus.factions.logic.TraditionMath.decisionRule(f.governmentId());
        if (com.argutus.factions.logic.TraditionMath.isDecreeRule(rule)) {
            if (!actor.equals(f.leader()) && !"anarchist".equals(f.governmentId()))
                return "Your government's tradition rule (" + rule + ") puts this decision with the leader.";
            return applyTakeTradition(f, t.id, "DEED");
        }
        if (activeVoteFor(f) != null) return "A vote is already running.";
        long window = plugin.getConfig().getLong("traditions.vote-hours", 24) * 60L * 60 * 1000;
        Vote v = startVote(f, Vote.Type.TRADITION, actor, "take:" + t.id,
                "Take the tradition " + t.display + " (" + rule + ")", window);
        if (rule == com.argutus.factions.logic.TraditionMath.DecisionRule.CONSENSUS) v.setRequiredYesFraction(1.0);
        else if (rule == com.argutus.factions.logic.TraditionMath.DecisionRule.SUPERMAJORITY
                || rule == com.argutus.factions.logic.TraditionMath.DecisionRule.ASSEMBLY_SUPERMAJORITY) v.setRequiredYesFraction(2.0 / 3.0);
        return null;
    }

    /** Apply a take (decree path / passed vote / founding / admin). Error or null. */
    public String applyTakeTradition(Faction f, String traditionId, String via) {
        var t = com.argutus.factions.logic.TraditionMath.Trad.byId(traditionId);
        if (t == null) return "Unknown tradition: " + traditionId;
        if (f.holdsTradition(t.id)) return "Already held.";
        if (f.traditions().size() >= traditionSlots(f)) return "No free tradition slot.";
        int slot = 0;
        while (f.traditionAt(slot) != null) slot++;
        f.traditions().add(new Faction.TraditionSlot(t.id, slot, via == null ? "DEED" : via, System.currentTimeMillis()));
        f.traditionAvailable().remove(t.id);
        FactionEvents.emit(plugin, "tradition_taken", f, null, t.display + " taken into slot " + slot + " via " + via);
        plugin.getLogger().info("GAZETTE|tradition_taken|" + f.name() + "|" + t.id + "|" + via);
        announce(f, "&6Tradition taken: &f" + t.display + " &7- " + com.argutus.factions.logic.TraditionMath.effectSummary(t));
        save();
        return null;
    }

    /** Start (or immediately apply) a REPLACEMENT under the decision rule. Error or null. */
    public String startReplaceTradition(Faction f, UUID actor, int slot, String traditionId) {
        var t = com.argutus.factions.logic.TraditionMath.Trad.byId(traditionId);
        if (t == null) return "Unknown tradition: " + traditionId;
        Faction.TraditionSlot cur = f.traditionAt(slot);
        if (cur == null) return "Slot " + slot + " holds no tradition.";
        if (f.holdsTradition(t.id)) return "Your faction already holds " + t.display + ".";
        long now = System.currentTimeMillis();
        Long ready = f.traditionCooldowns().get(slot);
        if (ready != null && now < ready) return "Slot " + slot + " is on replacement cooldown for " + ((ready - now) / 86_400_000L + 1) + " more day(s).";
        double cost = plugin.getConfig().getDouble("traditions.replace-cost", 500);
        if (!f.treasury().canAfford(cost)) return "Replacement costs " + money(cost) + " from the treasury.";
        if (!f.traditionAvailable().containsKey(t.id)
                && !com.argutus.factions.logic.TraditionMath.takeable(t, traditionGateContext(f), traditionProgressOf(f, t)))
            return t.display + " is not available to take (gate unmet, deed incomplete).";
        var rule = com.argutus.factions.logic.TraditionMath.decisionRule(f.governmentId());
        if (com.argutus.factions.logic.TraditionMath.isDecreeRule(rule)) {
            if (!actor.equals(f.leader())) return "Your government's tradition rule (" + rule + ") puts replacement with the leader.";
            return applyReplaceTradition(f, slot, t.id, nameOf(actor));
        }
        if (activeVoteFor(f) != null) return "A vote is already running.";
        long window = plugin.getConfig().getLong("traditions.vote-hours", 24) * 60L * 60 * 1000;
        Vote v = startVote(f, Vote.Type.TRADITION, actor, "replace:" + slot + ":" + t.id,
                "Replace tradition " + cur.traditionId() + " with " + t.display + " (costs " + money(cost) + ")", window);
        if (rule == com.argutus.factions.logic.TraditionMath.DecisionRule.CONSENSUS) v.setRequiredYesFraction(1.0);
        else if (rule == com.argutus.factions.logic.TraditionMath.DecisionRule.SUPERMAJORITY
                || rule == com.argutus.factions.logic.TraditionMath.DecisionRule.ASSEMBLY_SUPERMAJORITY) v.setRequiredYesFraction(2.0 / 3.0);
        return null;
    }

    /**
     * Apply a replacement: charges the treasury, sets the per-slot cooldown,
     * and - for a FOUNDING or long-held tradition (a REPUDIATION, R37) - files
     * the crisis input AND the Crown TRADITION_REPUDIATED ledger event through
     * Crown's own path. An ordinary young-tradition swap stays Factions-internal.
     */
    public String applyReplaceTradition(Faction f, int slot, String traditionId, String actorName) {
        var t = com.argutus.factions.logic.TraditionMath.Trad.byId(traditionId);
        if (t == null) return "Unknown tradition: " + traditionId;
        Faction.TraditionSlot cur = f.traditionAt(slot);
        if (cur == null) return "Slot " + slot + " holds no tradition.";
        double cost = plugin.getConfig().getDouble("traditions.replace-cost", 500);
        if (!f.treasury().withdraw(cost)) return "The treasury cannot pay the " + money(cost) + " replacement cost.";
        f.creditRealmFund(cost); // 1.6.19: replacement fee endows the realm fund
        announce(f, "Tradition replacement fee " + money(cost) + " paid into the realm public-works fund.");
        long now = System.currentTimeMillis();
        long heldDays = Math.max(0, (now - cur.acquiredAt()) / 86_400_000L);
        boolean repudiation = com.argutus.factions.logic.TraditionMath.isRepudiation(
                "FOUNDING".equals(cur.via()), heldDays, plugin.getConfig().getLong("traditions.identity-crisis-held-days", 90));
        f.traditions().remove(cur);
        f.traditions().add(new Faction.TraditionSlot(t.id, slot, "DEED", now));
        f.traditionAvailable().remove(t.id);
        f.traditionCooldowns().put(slot, now + plugin.getConfig().getLong("traditions.replace-cooldown-days", 30) * 86_400_000L);
        FactionEvents.emit(plugin, "tradition_replaced", f, actorName,
                cur.traditionId() + " replaced by " + t.id + " in slot " + slot + (repudiation ? " (REPUDIATION)" : ""));
        plugin.getLogger().info("GAZETTE|tradition_replaced|" + f.name() + "|" + cur.traditionId() + "|" + t.id + (repudiation ? "|REPUDIATION" : ""));
        if (repudiation) {
            // Crisis input (in addition): the hourly CrisisMath evaluation reads this stamp.
            f.setIdentityCrisisUntil(now + plugin.getConfig().getLong("traditions.identity-crisis-days", 14) * 86_400_000L);
            // R37: Crown legitimacy ledger event, through Crown's own path. Factions files the fact; Crown prices it.
            boolean filed = crownHook().fileTraditionRepudiated(f.id(), cur.traditionId());
            FactionEvents.emit(plugin, "tradition_repudiated", f, actorName,
                    "TRADITION_REPUDIATED " + cur.traditionId() + (filed ? " (filed to Crown's legitimacy ledger)" : " (Crown ledger path unavailable - event recorded here)"));
            plugin.getLogger().info("GAZETTE|tradition_repudiated|" + f.name() + "|" + cur.traditionId() + "|crownFiled=" + filed);
            announce(f, "&5REPUDIATION: &eabandoning " + cur.traditionId() + " shakes the state - an identity crisis may follow, and Crown's legitimacy ledger has been told.");
        }
        save();
        return null;
    }

    /** Admin revoke: removes a held tradition without cost/cooldown (RCON surface). */
    public String adminRevokeTradition(Faction f, int slot) {
        Faction.TraditionSlot cur = f.traditionAt(slot);
        if (cur == null) return "Slot " + slot + " holds no tradition.";
        f.traditions().remove(cur);
        FactionEvents.emit(plugin, "tradition_revoked", f, null, cur.traditionId() + " revoked by admin");
        save();
        return null;
    }

    /** Daily traditions tick (04:00 cycle): availability lapse + expired-veto pruning. */
    public void traditionDailyTick(long now) {
        long lapseMillis = plugin.getConfig().getLong("traditions.availability-lapse-days", 90) * 86_400_000L;
        for (Faction f : factions.values()) {
            var it = f.traditionAvailable().entrySet().iterator();
            while (it.hasNext()) {
                var e = it.next();
                if (now - e.getValue() >= lapseMillis) {
                    it.remove();
                    announce(f, "&7" + e.getKey() + " is no longer who you are - the untaken tradition lapses back to progress.");
                }
            }
            // Legacy prestige feat: the TOP PrestigeMath rating band ("Legendary").
            double prestige = com.argutus.factions.logic.PrestigeMath.prestigeScore(
                    f.military().warsWon(), f.military().warsLost(), f.military().monuments(), 0, 0, 0);
            if ("Legendary".equals(com.argutus.factions.logic.PrestigeMath.rating(prestige))) {
                recordLegacyFeat(f, "prestige");
            }
        }
        claimDiscoveries.removeIf(d -> !d.charterActive() || now > d.windowEndsAt() + 86_400_000L);
    }

    /** Tradition contributions to a capped pool, sub-capped (traditions.pool-subcap, default +10). */
    public double traditionPoolPoints(Faction f, String pool) {
        double pts = 0;
        for (Faction.TraditionSlot slot : f.traditions()) {
            var t = com.argutus.factions.logic.TraditionMath.Trad.byId(slot.traditionId());
            if (t == null) continue;
            if ("xp".equals(pool) && t == com.argutus.factions.logic.TraditionMath.Trad.ARCHIVISTS) pts += 5;
            if ("treasury".equals(pool) && t == com.argutus.factions.logic.TraditionMath.Trad.SEAFARING) pts += 10;
            if ("treasury".equals(pool) && t == com.argutus.factions.logic.TraditionMath.Trad.ROAD_WARDENS) pts += 15;
            if ("espionage-attack".equals(pool) && t == com.argutus.factions.logic.TraditionMath.Trad.SHADOW_BROKERS) pts += 5;
        }
        return com.argutus.factions.logic.TraditionMath.clampPoolContribution(pts,
                plugin.getConfig().getDouble("traditions.pool-subcap", 10));
    }

    /** R39: may this viewer see the faction's held traditions? Members always; outsiders per visibility/espionage. */
    public boolean traditionsVisibleTo(Faction f, UUID viewer) {
        if (viewer != null && f.members().containsKey(viewer)) return true;
        if (!f.traditionsHidden()) return true;
        if (viewer == null) return false;
        Faction viewerFaction = factionOf(viewer);
        if (viewerFaction == null) return false;
        return espionageAccessLevel(viewerFaction.id(), f.id()) != com.argutus.factions.logic.EspionageAccess.NONE;
    }

    // ---------- VETO SEAM: the published contract (Crown cites this; Factions owns it) ----------

    /**
     * Register a discovered structure for first-refusal protection. Crown
     * calls this when a charter records a MAJOR discovery. The veto window
     * runs refusalWindowDays from now (Crown config charters.refusal-window-days
     * mirrored here as veto.refusal-window-days if Crown passes 0).
     */
    public void registerDiscovery(String claimKey, UUID holderFactionId, UUID holderPlayerId,
                                  String charterId, long windowEndsAt) {
        claimDiscoveries.removeIf(d -> d.claimKey().equals(claimKey) && java.util.Objects.equals(d.charterId(), charterId));
        long ends = windowEndsAt > 0 ? windowEndsAt : System.currentTimeMillis()
                + plugin.getConfig().getLong("veto.refusal-window-days", 3) * 86_400_000L;
        claimDiscoveries.add(new com.argutus.factions.logic.ClaimVeto.Discovery(
                claimKey, holderFactionId, holderPlayerId, charterId, ends, true, false));
        save();
    }

    /** Mark a charter inactive (expired/voided/transferred): its discoveries stop vetoing. */
    public void setCharterActive(String charterId, boolean active) {
        for (int i = 0; i < claimDiscoveries.size(); i++) {
            var d = claimDiscoveries.get(i);
            if (java.util.Objects.equals(d.charterId(), charterId)) {
                claimDiscoveries.set(i, new com.argutus.factions.logic.ClaimVeto.Discovery(
                        d.claimKey(), d.holderFactionId(), d.holderPlayerId(), d.charterId(), d.windowEndsAt(), active, d.released()));
            }
        }
        save();
    }

    /** The holder releases the veto over one discovered structure early. */
    public boolean releaseClaimVeto(String claimKey, UUID holderFactionId, UUID holderPlayerId) {
        for (int i = 0; i < claimDiscoveries.size(); i++) {
            var d = claimDiscoveries.get(i);
            if (d.claimKey().equals(claimKey) && d.heldBy(holderFactionId, holderPlayerId)) {
                claimDiscoveries.set(i, new com.argutus.factions.logic.ClaimVeto.Discovery(
                        d.claimKey(), d.holderFactionId(), d.holderPlayerId(), d.charterId(), d.windowEndsAt(), d.charterActive(), true));
                save();
                return true;
            }
        }
        return false;
    }

    /** The discovery currently vetoing this claim for this claimer, or null (the pre-claim hook's read). */
    public com.argutus.factions.logic.ClaimVeto.Discovery activeClaimVeto(String claimKey, UUID claimerFactionId, UUID claimerPlayerId) {
        return com.argutus.factions.logic.ClaimVeto.activeVeto(claimKey, claimerFactionId, claimerPlayerId,
                claimDiscoveries, System.currentTimeMillis());
    }

    /** Register a war-declaration veto (Crown section C11 R1: personal-union war assent). */
    public void registerWarDeclarationVeto(com.argutus.factions.logic.WarDeclarationVeto veto) {
        if (veto != null) warVetoes.add(veto);
    }

    public boolean unregisterWarDeclarationVeto(com.argutus.factions.logic.WarDeclarationVeto veto) {
        return warVetoes.remove(veto);
    }

    /** First registered veto reason for a declaration, or null when every veto allows it. */
    public String warDeclarationVetoReason(UUID declarerFactionId, UUID targetFactionId) {
        for (var veto : warVetoes) {
            try {
                String reason = veto.vetoReason(declarerFactionId, targetFactionId);
                if (reason != null && !reason.isBlank()) return reason;
            } catch (RuntimeException e) {
                plugin.getLogger().warning("War-declaration veto threw and was ignored: " + e.getMessage());
            }
        }
        return null;
    }

    public String holderDisplay(com.argutus.factions.logic.ClaimVeto.Discovery d) {
        if (d.holderFactionId() != null) {
            Faction holder = byId(d.holderFactionId());
            return holder != null ? holder.name() : d.holderFactionId().toString();
        }
        return d.holderPlayerId() != null ? nameOf(d.holderPlayerId()) : "a charter holder";
    }
}

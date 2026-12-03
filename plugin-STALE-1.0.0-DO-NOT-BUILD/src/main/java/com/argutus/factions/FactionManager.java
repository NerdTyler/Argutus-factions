package com.argutus.factions;

import com.argutus.factions.gov.GovRegistry;
import com.argutus.factions.gov.GovernmentModule;
import com.argutus.factions.gov.MonarchyModule;
import com.argutus.factions.gov.RepublicModule;
import com.argutus.factions.logic.TaxMath;
import com.argutus.factions.logic.UpkeepMath;
import com.argutus.factions.model.Faction;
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

    public static final class WarData {
        public long since;
        public long lastAction;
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

    public FactionManager(ArgutusFactions plugin, GovRegistry govs, FactionStore store) {
        this.plugin = plugin;
        this.govs = govs;
        this.store = store;
    }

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

    // ---------- government helpers ----------
    public GovernmentModule govOf(Faction f) {
        return govs.get(f.governmentId());
    }

    /** Buffs are off during transition, and for a Monarchy in Regency. */
    public boolean buffsActive(Faction f) {
        if (f.inTransition(System.currentTimeMillis())) {
            return false;
        }
        return !isRegency(f);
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
        return gov == null ? base + perMember * f.memberCount()
                : gov.claimLimit(base, perMember, f.memberCount());
    }

    public int memberCap(Faction f) {
        GovernmentModule gov = govOf(f);
        int bonus = gov == null ? 0 : gov.memberCapBonus();
        return com.argutus.factions.logic.ClaimLimits.memberCap(
                plugin.getConfig().getInt("member-cap-base", 25), bonus);
    }

    public double upkeepFor(Faction f) {
        var cfg = plugin.getConfig();
        GovernmentModule gov = govOf(f);
        int free = gov == null ? 0 : gov.freeUpkeepChunks();
        double raw = UpkeepMath.dailyUpkeep(f.claimCount(), free,
                cfg.getInt("land.upkeep-tier1-chunks", 20), cfg.getDouble("land.upkeep-tier1-rate", 2),
                cfg.getInt("land.upkeep-tier2-chunks", 40), cfg.getDouble("land.upkeep-tier2-rate", 5),
                cfg.getDouble("land.upkeep-tier3-rate", 10));
        double multiplier;
        if (isRegency(f) && gov instanceof MonarchyModule monarchy) {
            multiplier = monarchy.regencyUpkeepMultiplier();
        } else {
            multiplier = gov == null ? 1.0 : gov.upkeepMultiplierFor(f, buffsActive(f));
        }
        return UpkeepMath.applyMultiplier(raw, multiplier);
    }

    // ---------- faction lifecycle ----------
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
        save();
        return f;
    }

    public void disbandFaction(Faction f) {
        for (String claim : new ArrayList<>(f.claims())) {
            claimOwner.remove(claim);
        }
        for (UUID member : new ArrayList<>(f.members().keySet())) {
            playerFaction.remove(member);
        }
        relations.keySet().removeIf(k -> k.contains(f.id().toString()));
        wars.keySet().removeIf(k -> k.contains(f.id().toString()));
        votes.removeIf(v -> v.factionId().equals(f.id()));
        invites.values().removeIf(inv -> inv.factionId.equals(f.id()));
        factions.remove(f.id());
        save();
    }

    public void addMember(Faction f, UUID player, Rank rank) {
        f.members().put(player, new Faction.MemberData(rank, System.currentTimeMillis()));
        playerFaction.put(player, f.id());
        invites.remove(player);
        save();
    }

    public void removeMember(Faction f, UUID player) {
        f.members().remove(player);
        playerFaction.remove(player);
        chatModes.remove(player);
        save();
    }

    // ---------- claims ----------
    public boolean isAdjacentToOwn(Faction f, String key) {
        String[] parts = key.split(":");
        String world = parts[0];
        int x = Integer.parseInt(parts[1]);
        int z = Integer.parseInt(parts[2]);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                UUID owner = claimOwner.get(chunkKey(world, x + dx, z + dz));
                if (f.id().equals(owner)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Claim the chunk for the faction; returns an error message or null on success. Cost handled inside. */
    public String claimChunk(Player player, Faction f, Chunk chunk) {
        String key = chunkKey(chunk);
        if (claimOwner.containsKey(key)) {
            return "That chunk is already claimed.";
        }
        if (f.claimCount() >= claimLimit(f)) {
            return "Claim limit reached (" + claimLimit(f) + ").";
        }
        if (plugin.getConfig().getBoolean("land.contiguity-required", true)
                && !f.claims().isEmpty() && !isAdjacentToOwn(f, key)) {
            return "Claims must be contiguous with your existing land.";
        }
        double cost = plugin.getConfig().getDouble("land.claim-cost", 50);
        boolean foundingFree = f.claims().isEmpty();
        if (!foundingFree && cost > 0) {
            if (f.treasury().canAfford(cost)) {
                f.treasury().withdraw(cost);
                msg(player, "Claimed for " + money(cost) + " from the faction treasury.");
            } else if (balance(player.getUniqueId()) >= cost && withdraw(player.getUniqueId(), cost)) {
                msg(player, "Claimed for " + money(cost) + " from YOUR balance (treasury was short).");
            } else {
                return "Neither the treasury nor you can afford the " + money(cost) + " claim cost.";
            }
        }
        f.claims().add(key);
        f.claimTimes().put(key, System.currentTimeMillis());
        claimOwner.put(key, f.id());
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
        } else {
            relations.put(key, relation);
        }
        if (relation != Relation.ENEMY) {
            wars.remove(key);
        }
        save();
    }

    public void declareWar(Faction a, Faction b) {
        String key = pairKey(a.id(), b.id());
        relations.put(key, Relation.ENEMY);
        WarData war = new WarData();
        war.since = System.currentTimeMillis();
        war.lastAction = war.since;
        wars.put(key, war);
        announce(a, "&cWar declared on " + b.name() + "!");
        announce(b, "&c" + a.name() + " has declared war on you!");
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
        announce(f, "&eVote " + (passed ? "&aPASSED" : "&cFAILED") + "&e: &f" + v.description()
                + " &7(" + v.yesCount() + " yes / " + v.noCount() + " no)");
        if (passed) {
            executeVote(f, v);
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
                if (target != null) {
                    declareWar(f, target);
                }
            }
            case GOVCHANGE -> changeGovernment(f, v.payload(), true);
            case SPEND -> {
                String[] parts = v.payload().split(":");
                double amount = Double.parseDouble(parts[0]);
                UUID recipient = UUID.fromString(parts[1]);
                if (f.treasury().withdraw(amount)) {
                    deposit(recipient, amount);
                    announce(f, "Treasury paid " + money(amount) + " to " + nameOf(recipient) + " (voted spend).");
                } else {
                    announce(f, "&cVoted spend of " + money(amount) + " failed - treasury is short.");
                }
            }
            case ELECTION -> {
                UUID candidate = UUID.fromString(v.payload());
                if (f.members().containsKey(candidate)) {
                    setLeader(f, candidate);
                    if (govOf(f) instanceof RepublicModule republic) {
                        f.setPresidentTermEnd(System.currentTimeMillis()
                                + republic.presidentTermDays() * 24L * 60 * 60 * 1000);
                    }
                    announce(f, nameOf(candidate) + " is the new " + (govOf(f) == null ? "leader" : govOf(f).display()) + " leader.");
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
        GovernmentModule gov = govs.get(governmentId);
        if (gov == null) {
            return "Unknown government: " + governmentId;
        }
        long now = System.currentTimeMillis();
        if (chargeCost) {
            if (now < f.govChangeCooldownUntil()) {
                return "Government change is on cooldown.";
            }
            double cost = plugin.getConfig().getDouble("government-change.cost", 500);
            if (!f.treasury().withdraw(cost)) {
                return "The treasury cannot afford the " + money(cost) + " government change.";
            }
        }
        f.setGovernmentId(governmentId);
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
        save();
        return null;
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
        }
        // 2) Per-faction upkeep, offline-tax crossing detection, war lapse, term notices.
        long lapseMillis = plugin.getConfig().getLong("war.lapse-days", 7) * 24L * 60 * 60 * 1000;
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

            double upkeep = upkeepFor(f);
            if (upkeep > 0) {
                if (f.treasury().canAfford(upkeep)) {
                    f.treasury().withdraw(upkeep);
                    f.setUpkeepDebtSince(0);
                } else {
                    if (f.upkeepDebtSince() == 0) {
                        f.setUpkeepDebtSince(now);
                        announce(f, "&cTreasury cannot pay upkeep (" + money(upkeep) + "/day)! "
                                + "Oldest claims start dropping in "
                                + plugin.getConfig().getLong("land.upkeep-grace-hours", 24) + "h.");
                    } else if (now - f.upkeepDebtSince()
                            >= plugin.getConfig().getLong("land.upkeep-grace-hours", 24) * 60L * 60 * 1000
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
                        claimOwner.remove(oldest);
                        f.setUpkeepDebtSince(now); // one claim per day after grace
                        announce(f, "&cUpkeep unpaid - claim " + oldest + " was lost.");
                    }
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
        // 3) War lapse.
        for (String key : new ArrayList<>(wars.keySet())) {
            WarData war = wars.get(key);
            if (war != null && now - war.lastAction >= lapseMillis) {
                wars.remove(key);
                relations.remove(key);
                String[] ids = key.split("\\|");
                Faction a = byId(UUID.fromString(ids[0]));
                Faction b = byId(UUID.fromString(ids[1]));
                if (a != null && b != null) {
                    announce(a, "&eWar with " + b.name() + " lapsed (7 days, no action). Peace.");
                    announce(b, "&eWar with " + a.name() + " lapsed (7 days, no action). Peace.");
                }
            }
        }
        save();
    }

    // ---------- weekly tax ----------
    public void runWeeklyTax() {
        long now = System.currentTimeMillis();
        double floor = plugin.getConfig().getDouble("tax.floor", 250);
        double recruitFactor = plugin.getConfig().getDouble("tax.recruit-factor", 0.5);
        long warningMillis = plugin.getConfig().getLong("tax.offline-warning-days", 3) * 24L * 60 * 60 * 1000;

        for (Faction f : factions.values()) {
            GovernmentModule gov = govOf(f);
            double rate = f.taxRate();
            if (gov != null && gov.taxMode() == GovernmentModule.DecisionMode.FIXED) {
                rate = gov.defaultTaxRate();
            }
            if (rate <= 0) {
                continue;
            }
            boolean established = TaxMath.offlineTaxApplies(f.memberCount(), f.claimCount(),
                    plugin.getConfig().getInt("tax.offline-min-members", 5),
                    plugin.getConfig().getInt("tax.offline-min-claims", 30));
            boolean offlineActive = TaxMath.offlineTaxActive(established, f.offlineWarnedAt(), now, warningMillis);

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
                }
            }
            if (total > 0) {
                double credited = total;
                if (gov instanceof MonarchyModule monarchy && buffsActive(f)) {
                    credited = total * (1.0 + monarchy.mintBonus());
                }
                f.treasury().deposit(credited);
                announce(f, "&eTaxes collected: " + money(total) + " from " + taxed
                        + " members. Treasury: " + money(f.treasury().balance()) + ".");
            }
        }
        snapshots.clear();
        save();
    }

    /** Projected levy for /f tax. */
    public double projectedLevy(Faction f, UUID player) {
        double floor = plugin.getConfig().getDouble("tax.floor", 250);
        double recruitFactor = plugin.getConfig().getDouble("tax.recruit-factor", 0.5);
        List<Double> snaps = snapshots.getOrDefault(player, List.of());
        double avg = snaps.isEmpty() ? balance(player) : TaxMath.averageBalance(snaps);
        Faction.MemberData data = f.members().get(player);
        boolean recruit = data != null && data.rank == Rank.RECRUIT;
        return TaxMath.projectedLevy(avg, floor, f.taxRate(), recruit, recruitFactor);
    }
}

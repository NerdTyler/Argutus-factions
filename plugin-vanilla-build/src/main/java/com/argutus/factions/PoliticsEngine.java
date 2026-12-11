package com.argutus.factions;

import com.argutus.factions.gov.FascistModule;
import com.argutus.factions.gov.GovernmentModule;
import com.argutus.factions.gov.JuntaModule;
import com.argutus.factions.gov.TechnocracyModule;
import com.argutus.factions.gov.TheocracyModule;
import com.argutus.factions.hook.FactionEvents;
import com.argutus.factions.logic.CivilWarMath;
import com.argutus.factions.logic.CompositionMath;
import com.argutus.factions.logic.CoupMath;
import com.argutus.factions.logic.SpyMath;
import com.argutus.factions.model.CivilWar;
import com.argutus.factions.model.CompositionStatus;
import com.argutus.factions.model.Coup;
import com.argutus.factions.model.Faction;
import com.argutus.factions.model.Infiltrator;
import com.argutus.factions.model.Rank;
import com.argutus.factions.model.Relation;
import com.argutus.factions.model.SpyAction;
import com.argutus.factions.model.Vote;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Phase 2/3/4 political engines: coups, espionage + Watch, infiltrators,
 * civil wars, weekly composition / Technocracy council / rotation rollovers,
 * Feudal secession, and Phase 4 overclaim. All numbers come from config.yml
 * (defaults = SPEC.md); all threshold math lives in the pure logic classes.
 */
public final class PoliticsEngine {

    private final ArgutusFactions plugin;
    private final FactionManager manager;
    private final Random random = new Random();
    /** Per-player coup cooldown (plotter side), persisted by the store. */
    private final Map<UUID, Long> coupCooldowns = new HashMap<>();
    /** Pending infiltrator plants: agent -> true faction id (converts when the agent joins another faction). */
    private final Map<UUID, UUID> pendingPlants = new HashMap<>();

    public PoliticsEngine(ArgutusFactions plugin) {
        this.plugin = plugin;
        this.manager = plugin.manager();
        // The store loaded before this engine existed; drain its staged politics state.
        coupCooldowns.putAll(manager.store().drainCoupCooldowns());
        pendingPlants.putAll(manager.store().drainPendingPlants());
    }

    public Map<UUID, Long> coupCooldowns() { return coupCooldowns; }
    public Map<UUID, UUID> pendingPlants() { return pendingPlants; }

    private org.bukkit.configuration.file.FileConfiguration cfg() {
        return plugin.getConfig();
    }

    private long days(double d) {
        return (long) (d * 24L * 60 * 60 * 1000);
    }

    // ================= COUPS =================

    public Coup activeCoupFor(Faction f) {
        for (Coup c : manager.coups()) {
            if (c.factionId().equals(f.id()) && c.state() != Coup.State.RESOLVED) {
                return c;
            }
        }
        return null;
    }

    /** Start a coup plot / petition. Returns an error message or null. Bond is charged on success. */
    public String startCoup(Player player, Faction f, Coup.Route route) {
        long now = System.currentTimeMillis();
        if (f.memberCount() < cfg().getInt("coups.min-members", 4)) {
            return "Coups need a faction of at least " + cfg().getInt("coups.min-members", 4) + " members.";
        }
        if ("anarchist".equals(f.governmentId())) {
            return "There is nobody to overthrow in an Anarchist Free Association.";
        }
        if (activeCoupFor(f) != null) {
            return "A plot is already in motion in your faction.";
        }
        if (civilWarOf(f) != null) {
            return "Your faction is already in a civil war.";
        }
        Rank rank = f.rankOf(player.getUniqueId());
        if (rank == null) {
            return "You are not in this faction.";
        }
        switch (route) {
            case PALACE -> {
                if (!rank.atLeast(Rank.OFFICER)) {
                    return "A palace coup must be led by an Officer or above.";
                }
            }
            case POPULAR -> {
                if (!rank.atLeast(Rank.MEMBER)) {
                    return "Recruits cannot start a revolt petition.";
                }
            }
            case JUNTA_NOCONFIDENCE -> {
                if (!"junta".equals(f.governmentId())) {
                    return "No-confidence votes are a Military Dictatorship mechanism.";
                }
                if (!rank.atLeast(Rank.OFFICER)) {
                    return "Only officers can move no-confidence.";
                }
            }
        }
        if (player.getUniqueId().equals(f.leader())) {
            return "You ARE the leader.";
        }
        Faction.MemberData data = f.members().get(player.getUniqueId());
        long tenure = cfg().getLong("coups.tenure-days", 7);
        if (data == null || now - data.joinedAt < days(tenure)) {
            return "Plotters must have been in the faction " + tenure + " days.";
        }
        Long cooldown = coupCooldowns.get(player.getUniqueId());
        if (cooldown != null && now < cooldown) {
            return "You are on coup cooldown.";
        }
        double bond = cfg().getDouble("coups.bond", 250);
        if (!manager.withdraw(player.getUniqueId(), bond)) {
            return "You cannot afford the " + FactionManager.money(bond) + " plot bond.";
        }
        Coup coup = new Coup(UUID.randomUUID(), f.id(), player.getUniqueId(), route, bond, now);
        manager.coups().add(coup);
        coupCooldowns.put(player.getUniqueId(), now + days(cfg().getLong("coups.cooldown-days", 14)));
        manager.msg(player, "&5Plot begun in secret. Members sign with /f coup sign. "
                + "Your " + FactionManager.money(bond) + " bond is lost if it fails.");
        manager.save();
        return null;
    }

    /** Sign the active coup in secret. Returns an error message or null. */
    public String signCoup(Player player, Faction f) {
        Coup coup = activeCoupFor(f);
        if (coup == null || coup.state() != Coup.State.GATHERING) {
            return "No plot is gathering signatures right now.";
        }
        long now = System.currentTimeMillis();
        if (player.getUniqueId().equals(coup.plotter()) || player.getUniqueId().equals(f.leader())) {
            return "You cannot sign this plot.";
        }
        Faction.MemberData data = f.members().get(player.getUniqueId());
        if (data == null) {
            return "You are not in this faction.";
        }
        if (now - data.joinedAt < days(cfg().getLong("coups.tenure-days", 7))) {
            return "Supporters must have been in the faction " + cfg().getLong("coups.tenure-days", 7) + " days.";
        }
        if (coup.route() == Coup.Route.JUNTA_NOCONFIDENCE && !data.rank.atLeast(Rank.OFFICER)) {
            return "Only officers sign a no-confidence motion.";
        }
        if (!coup.supporters().add(player.getUniqueId())) {
            return "You have already signed.";
        }
        manager.msg(player, "&5Signed in secret. (" + coup.supporters().size() + " signatures)");
        checkCoupThreshold(f, coup);
        manager.save();
        return null;
    }

    /** Phase 9: unpaid-soldier arrears lower coup thresholds (up to -15 points) — an unpaid army stops being yours. */
    private int arrearsPoints(Faction f) {
        return (int) Math.round(manager.militaryRuntime().arrearsPressure(f) * 15.0);
    }

    private int coupPercent(Faction f, Coup.Route route) {
        boolean incite = System.currentTimeMillis() < f.inciteUntil();
        boolean fascistHighTax = "fascist".equals(f.governmentId())
                && manager.govOf(f) instanceof FascistModule fascist
                && f.taxRate() > fascist.highTaxThreshold();
        CompositionStatus composition = manager.compositionOf(f);
        return switch (route) {
            case PALACE -> Math.max(5, CoupMath.palacePercent(incite, fascistHighTax, composition) - arrearsPoints(f));
            case POPULAR -> Math.max(5, CoupMath.popularPercent(incite, fascistHighTax, composition) - arrearsPoints(f));
            case JUNTA_NOCONFIDENCE -> CoupMath.juntaOfficerPercent();
        };
    }

    private void checkCoupThreshold(Faction f, Coup coup) {
        // Phase 9: a ripening plot sends THE APPROACH to enlisted players/officers (once per plot).
        if (!f.military().approachActive() && f.military().activeSoldiers() > 0) {
            manager.militaryRuntime().openApproach(f, coup.id());
        }
        int population = coup.route() == Coup.Route.JUNTA_NOCONFIDENCE
                ? (int) f.members().values().stream().filter(m -> m.rank.atLeast(Rank.OFFICER)).count()
                : f.memberCount();
        int percent = coupPercent(f, coup.route());
        int needed = coup.route() == Coup.Route.JUNTA_NOCONFIDENCE
                ? CoupMath.officerSupportersNeeded(population, percent)
                : CoupMath.supportersNeeded(population, percent);
        if (coup.supporters().size() < needed) {
            return;
        }
        long now = System.currentTimeMillis();
        switch (coup.route()) {
            case JUNTA_NOCONFIDENCE -> coupSucceeds(f, coup);
            case PALACE -> {
                boolean leaderGone = leaderOfflineDays(f) >= cfg().getLong("coups.leader-offline-days", 3)
                        || manager.isRegency(f);
                if (leaderGone) {
                    coupSucceeds(f, coup);
                } else {
                    coup.setState(Coup.State.CONFIDENCE_VOTE);
                    long window = cfg().getLong("coups.confidence-vote-hours", 24) * 60L * 60 * 1000;
                    manager.startVote(f, Vote.Type.CONFIDENCE, coup.plotter(), coup.plotter().toString(),
                            "Confidence vote: depose " + FactionManager.nameOf(f.leader()) + "?", window);
                    manager.announce(f, "&5The plot surfaces! A confidence vote on the leadership runs for 24h.");
                }
            }
            case POPULAR -> {
                coup.setState(Coup.State.AWAITING_LEADER);
                manager.announce(f, "&5A revolt petition has reached " + percent + "%! The leader must "
                        + "/f coup stepdown, /f coup vote, or /f coup refuse.");
                Player leader = Bukkit.getPlayer(f.leader());
                if (leader != null) {
                    manager.msg(leader, "&5The people have spoken. Refusing a petition this size means CIVIL WAR.");
                }
            }
        }
    }

    private long leaderOfflineDays(Faction f) {
        if (Bukkit.getPlayer(f.leader()) != null) {
            return 0;
        }
        long lastSeen = Bukkit.getOfflinePlayer(f.leader()).getLastSeen();
        if (lastSeen == 0) {
            return 0;
        }
        return (System.currentTimeMillis() - lastSeen) / (24L * 60 * 60 * 1000);
    }

    /** Leader answers a 60% revolt petition: "stepdown", "vote" or "refuse". */
    public String respondToRevolt(Player player, Faction f, String choice) {
        Coup coup = activeCoupFor(f);
        if (coup == null || coup.state() != Coup.State.AWAITING_LEADER) {
            return "No revolt petition is waiting on you.";
        }
        if (!player.getUniqueId().equals(f.leader())) {
            return "Only the leader answers the petition.";
        }
        switch (choice.toLowerCase()) {
            case "stepdown" -> {
                coupSucceeds(f, coup);
                return null;
            }
            case "vote" -> {
                coup.setState(Coup.State.CONFIDENCE_VOTE);
                long window = cfg().getLong("coups.confidence-vote-hours", 24) * 60L * 60 * 1000;
                manager.startVote(f, Vote.Type.CONFIDENCE, coup.plotter(), coup.plotter().toString(),
                        "Confidence vote: depose " + FactionManager.nameOf(f.leader()) + "?", window);
                manager.save();
                return null;
            }
            case "refuse" -> {
                Set<UUID> rebels = new LinkedHashSet<>(coup.supporters());
                rebels.add(coup.plotter());
                manager.coups().remove(coup);
                startCivilWar(f, coup.plotter(), rebels, null);
                return null;
            }
            default -> {
                return "Choices: stepdown, vote, refuse.";
            }
        }
    }

    /** Called by the manager when a CONFIDENCE vote passes: the leader is deposed. */
    public void onConfidencePassed(Faction f, UUID plotter) {
        Coup coup = activeCoupFor(f);
        if (coup != null && coup.plotter().equals(plotter)) {
            coupSucceeds(f, coup);
        }
    }

    /** Called by the manager when a CONFIDENCE vote fails: the plot collapses. */
    public void onConfidenceFailed(Faction f, UUID plotter) {
        Coup coup = activeCoupFor(f);
        if (coup != null && coup.plotter().equals(plotter)) {
            coupFails(f, coup);
        }
    }

    /** Phase 9: military weight at resolution. LOYAL answers warn the leader; a General who JOINs and wins graduates to leader via setLeader in coupSucceeds when they are the plotter. Choices were secret until now. */
    private void resolveApproachWeights(Faction f, Coup coup, boolean succeeded) {
        if (!f.military().approachActive()) return;
        double[] w = manager.militaryRuntime().approachWeights(f);
        plugin.getLogger().info("GAZETTE|coup_military_weight|" + f.name() + "|plot=" + w[0] + "|regime=" + w[1] + "|succeeded=" + succeeded);
        FactionEvents.emit(plugin, "coup_military_weight", f, null, "Military weight plot " + w[0] + " vs regime " + w[1]);
        for (var e : f.military().approachChoices().entrySet()) {
            if ("LOYAL".equals(e.getValue())) {
                Player leader = Bukkit.getPlayer(f.leader());
                if (leader != null) manager.msg(leader, "&eA loyal soldier reported the plot (post-resolution disclosure).");
            }
        }
        // Military graduation: an enlisted GENERAL who plotted and won takes command (already leader via setLeader when plotter).
        manager.militaryRuntime().closeApproach(f);
    }

    private void coupSucceeds(Faction f, Coup coup) {
        resolveApproachWeights(f, coup, true);
        long now = System.currentTimeMillis();
        manager.coups().remove(coup);
        manager.deposit(coup.plotter(), coup.bond()); // bond returned on success
        manager.setLeader(f, coup.plotter());
        f.setInstabilityUntil(now + days(cfg().getLong("coups.instability-days", 3)));
        // The takeover menu: free government pick in a window, but the normal
        // 7-day government-change cooldown STARTS now (no chaining).
        f.setGovChangeCooldownUntil(now + days(cfg().getLong("government-change.cooldown-days", 7)));
        f.setFreeGovChangeUntil(now + days(1));
        f.traitors().clear();
        manager.announce(f, "&5COUP! " + FactionManager.nameOf(coup.plotter())
                + " takes power. Three days of Instability: no government buffs, upkeep +25%. "
                + "The new leader may pick a government free within 24h (/f gov).");
        FactionEvents.coup(plugin, f, coup.plotter(), FactionManager.nameOf(coup.plotter()));
        manager.save();
    }

    private void coupFails(Faction f, Coup coup) {
        resolveApproachWeights(f, coup, false);
        long now = System.currentTimeMillis();
        manager.coups().remove(coup);
        // No burned money: forfeited bond goes to the surviving regime.
        f.treasury().deposit(coup.bond());
        int supportPercent = coup.supportPercent(f.memberCount());
        if (CoupMath.civilWarOnFailedCoup(supportPercent, manager.compositionOf(f))
                && civilWarOf(f) == null && now >= f.civilWarImmuneUntil()) {
            Set<UUID> rebels = new LinkedHashSet<>(coup.supporters());
            rebels.add(coup.plotter());
            manager.announce(f, "&4The failed coup had " + supportPercent + "% support - this is now a CIVIL WAR.");
            startCivilWar(f, coup.plotter(), rebels, null);
            return;
        }
        // Bond is lost. Plotters are marked Traitors for 7 days.
        long traitorUntil = now + days(cfg().getLong("coups.traitor-days", 7));
        f.traitors().put(coup.plotter(), traitorUntil);
        for (UUID supporter : coup.supporters()) {
            f.traitors().put(supporter, traitorUntil);
        }
        manager.announce(f, "&cThe coup has FAILED. Its plotters are marked TRAITORS for 7 days - "
                + "the leader may /f exile <player> or /f pardon <player>.");
        manager.save();
    }

    /** Leader exiles a marked traitor (kick + 14-day no-rejoin) or pardons them. */
    public String exileOrPardon(Player player, Faction f, String targetName, boolean exile) {
        if (!player.getUniqueId().equals(f.leader())) {
            return "Only the leader judges traitors.";
        }
        UUID target = null;
        for (UUID member : f.members().keySet()) {
            if (FactionManager.nameOf(member).equalsIgnoreCase(targetName)) {
                target = member;
            }
        }
        if (target == null) {
            return "That player is not in your faction.";
        }
        Long mark = f.traitors().get(target);
        if (mark == null || System.currentTimeMillis() >= mark) {
            return targetName + " is not a marked traitor.";
        }
        f.traitors().remove(target);
        if (exile) {
            f.noRejoin().put(target, System.currentTimeMillis()
                    + days(cfg().getLong("coups.exile-norejoin-days", 14)));
            manager.announce(f, "&c" + targetName + " is EXILED as a traitor (14-day no-rejoin).");
            manager.removeMember(f, target);
        } else {
            manager.announce(f, "&e" + targetName + " is publicly pardoned.");
            manager.save();
        }
        return null;
    }

    // ================= ESPIONAGE =================

    public boolean watchActive(Faction f) {
        return f.watchEnabled() && System.currentTimeMillis() >= f.sabotageUntil();
    }

    private int defencePoints(Faction attacker, Faction target, SpyAction action) {
        int points = 0;
        GovernmentModule targetGov = manager.govOf(target);
        if (targetGov != null) {
            points += targetGov.espionageDefence();
        }
        if (watchActive(target)) {
            points += cfg().getInt("espionage.watch-defence", 20);
        }
        // National Unity synergy: Fascist + Ethnostate, +10 more.
        if ("fascist".equals(target.governmentId())
                && manager.compositionOf(target) == CompositionStatus.ETHNOSTATE) {
            points += 10;
        }
        return points;
    }

    private int attackPoints(Faction attacker, Faction target, SpyAction action) {
        int points = 0;
        GovernmentModule gov = manager.govOf(attacker);
        if (gov != null) {
            points += gov.espionageAttackBonus();
        }
        // Schism agents: a Cursed Theocracy spying on a normal Theocracy gets +10.
        if (manager.isCursed(attacker) && "theocracy".equals(target.governmentId()) && !manager.isCursed(target)) {
            points += 10;
        }
        // Open records: Recon is easier against a Republic; sabotage is harder.
        if ("republic".equals(target.governmentId())) {
            if (action == SpyAction.RECON) {
                points += 10;
            } else if (action == SpyAction.SABOTAGE) {
                points -= 10;
            }
        }
        // Audit fix E-2: traditions compose into the espionage-attack pool here
        // (Shadow Brokers +5 pts, sub-capped by traditionPoolPoints), exactly as
        // the XP and treasury consumers compose their pools.
        points = com.argutus.factions.logic.TraditionMath.composeEspionageAttackPoints(points,
                manager.traditionPoolPoints(attacker, "espionage-attack"));
        return points;
    }

    /** Run one espionage mission. Returns an error message or null (results are messaged to the actor). */
    public String runSpyMission(Player actor, Faction mine, SpyAction action, Faction target) {
        long now = System.currentTimeMillis();
        if (target == null || target.id().equals(mine.id())) {
            return "Pick another faction as the target.";
        }
        Rank rank = mine.rankOf(actor.getUniqueId());
        if (rank == null || !rank.atLeast(Rank.OFFICER)) {
            return "Officers and above run espionage.";
        }
        if (civilWarOf(mine) != null && civilWarOf(mine).involves(target.id())) {
            return "No espionage between civil-war sides - you're already at war.";
        }
        String cooldownKey = action.id() + ":" + target.id();
        Long ready = mine.spyCooldowns().get(cooldownKey);
        if (ready != null && now < ready) {
            return action.display() + " against " + target.name() + " is on cooldown.";
        }
        if (action.hostile() && now < target.alertImmuneUntil()) {
            return target.name() + " is on alert after a recent hostile action (48h immunity).";
        }
        if (action == SpyAction.DECAPITATE && now < target.decapitateImmuneUntil()) {
            return target.name() + " is immune to Decapitate (7 days after the last one).";
        }
        double cost = action == SpyAction.DECAPITATE
                ? SpyMath.decapitateCost(cfg().getDouble("espionage.cost-decapitate", action.baseCost()),
                        cfg().getDouble("espionage.decapitate-target-percent", 0.05), target.treasury().balance())
                : cfg().getDouble("espionage.cost-" + action.id(), action.baseCost());
        if (!mine.treasury().withdraw(cost)) {
            return "The treasury cannot afford " + FactionManager.money(cost) + " for " + action.display() + ".";
        }
        // 1.6.19 route all sinks: the mission cost is paid into the
        // target faction's treasury (its agents/brokers collect it),
        // never burned. Named to the payer only - no leak to the target.
        target.treasury().deposit(cost);
        manager.msg(actor, "&7Mission cost " + FactionManager.money(cost) + " paid to " + target.name() + " treasury.");
        mine.spyCooldowns().put(cooldownKey, now + days(1));

        double baseChance = cfg().getDouble("espionage.chance-" + action.id(), action.baseChance());
        double chance = SpyMath.successChance(baseChance,
                attackPoints(mine, target, action), defencePoints(mine, target, action));
        double roll = random.nextDouble();
        boolean success = roll < chance;
        boolean criticalFail = !success && roll >= chance + (1.0 - chance) / 2.0;

        // The Watch can identify the attacking faction after ANY attempt.
        boolean identified = false;
        if (watchActive(target) && random.nextDouble() < SpyMath.watchIdentifyChance(true)) {
            identified = true;
        }

        if (success) {
            applySpySuccess(actor, mine, target, action, now);
            if (action.hostile()) {
                target.setAlertImmuneUntil(now + cfg().getLong("espionage.alert-immunity-hours", 48) * 60L * 60 * 1000);
            }
        } else {
            manager.msg(actor, "&c" + action.display() + " against " + target.name() + " FAILED.");
            if (criticalFail && (action == SpyAction.STEAL || action == SpyAction.DECAPITATE)) {
                String exposed = "&4Exposure! " + mine.name() + " was caught running " + action.display()
                        + (action == SpyAction.DECAPITATE
                                ? " - ordered by " + actor.getName() + "." : ".");
                manager.announce(target, exposed);
                identified = false; // already exposed by name
            }
        }
        if (identified) {
            manager.announce(target, "&eYour Watch identified " + mine.name()
                    + " behind a " + action.display() + " attempt.");
        }
        manager.save();
        return null;
    }

    private void applySpySuccess(Player actor, Faction mine, Faction target, SpyAction action, long now) {
        switch (action) {
            case RECON -> {
                manager.msg(actor, "&eRECON on " + target.name() + ":");
                manager.msg(actor, "&7Government: &f" + manager.governmentDisplay(target)
                        + " &7| Composition: &f" + manager.compositionOf(target).display()
                        + (target.compositionRace() != null ? " (" + target.compositionRace() + ")" : ""));
                manager.msg(actor, "&7Treasury: &f" + FactionManager.money(target.treasury().balance())
                        + " &7| Members: &f" + target.memberCount()
                        + " &7| Claims: &f" + target.claimCount());
                for (Map.Entry<UUID, Faction.MemberData> e : target.members().entrySet()) {
                    if (e.getValue().rank.atLeast(Rank.OFFICER)) {
                        long lastSeen = Bukkit.getOfflinePlayer(e.getKey()).getLastSeen();
                        String when = Bukkit.getPlayer(e.getKey()) != null ? "online now"
                                : lastSeen == 0 ? "unknown"
                                : ((now - lastSeen) / (60L * 60 * 1000)) + "h ago";
                        manager.msg(actor, "&7 - " + e.getValue().rank.display() + " "
                                + FactionManager.nameOf(e.getKey()) + ": " + when);
                    }
                }
                // Counter-espionage dividend: Recon can discover a gathering coup plot.
                Coup plot = activeCoupFor(target);
                if (plot != null && plot.state() == Coup.State.GATHERING && !plot.discovered()
                        && watchActive(target) && random.nextDouble() < SpyMath.watchIdentifyChance(true)) {
                    plot.setDiscovered(true);
                    manager.announce(target, "&eYour Watch uncovered a coup plot led by "
                            + FactionManager.nameOf(plot.plotter()) + "! Its secrecy is gone (the plot itself continues).");
                }
            }
            case MAP -> sendClaimsMap(actor, mine, target);
            case STEAL -> {
                double amount = SpyMath.stealAmount(target.treasury().balance(),
                        cfg().getDouble("espionage.steal-cap", 1000),
                        "anarchist".equals(target.governmentId()));
                if (amount > 0 && target.treasury().withdraw(amount)) {
                    mine.treasury().deposit(amount);
                    manager.msg(actor, "&eStole " + FactionManager.money(amount) + " from " + target.name() + "'s treasury.");
                } else {
                    manager.msg(actor, "&eNothing worth stealing in " + target.name() + "'s treasury.");
                }
            }
            case SABOTAGE -> {
                target.setSabotageUntil(now + days(cfg().getLong("espionage.sabotage-days", 3)));
                manager.msg(actor, "&eSabotage landed: " + target.name() + "'s upkeep is doubled for 3 days and their Watch is blind.");
            }
            case INCITE -> {
                target.setInciteUntil(now + days(cfg().getLong("espionage.incite-days", 7)));
                manager.msg(actor, "&eUnrest incited in " + target.name() + ": coup thresholds against them drop 15 points for 7 days.");
            }
            case DECAPITATE -> {
                target.setDecapitatedUntil(now + days(1));
                target.setDecapitateImmuneUntil(now + days(cfg().getLong("espionage.decapitate-immunity-days", 7)));
                manager.msg(actor, "&eDecapitation strike: " + target.name() + "'s government buffs are down for 24h.");
                manager.announce(target, "&4Your leadership has been thrown into chaos - government buffs are OFF for 24h!");
            }
        }
    }

    /** Text-grid claims map for the MAP mission (falls back to a list when the span is huge). */
    private void sendClaimsMap(Player actor, Faction mine, Faction target) {
        List<String> claims = new ArrayList<>(target.claims());
        manager.msg(actor, "&eClaims of " + target.name() + " (" + claims.size() + "):");
        String world = null;
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        Set<String> keys = new LinkedHashSet<>();
        for (String claim : claims) {
            String[] parts = claim.split(":");
            if (parts.length != 3) {
                continue;
            }
            if (world == null) {
                world = parts[0];
            }
            if (!parts[0].equals(world)) {
                continue;
            }
            int x = Integer.parseInt(parts[1]);
            int z = Integer.parseInt(parts[2]);
            keys.add(x + ":" + z);
            minX = Math.min(minX, x); maxX = Math.max(maxX, x);
            minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
        }
        if (world == null || (maxX - minX) > 60 || (maxZ - minZ) > 60) {
            for (String claim : claims) {
                manager.msg(actor, "&7 - " + claim);
            }
        } else {
            for (int z = minZ; z <= maxZ; z++) {
                StringBuilder row = new StringBuilder("&7");
                for (int x = minX; x <= maxX; x++) {
                    row.append(keys.contains(x + ":" + z) ? "&c#" : "&8.");
                }
                actor.sendMessage(FactionManager.color(row.toString()));
            }
        }
        if (manager.isCursed(target) && target.cursedAltarClaim() != null) {
            manager.msg(actor, "&5Their Cursed Altar stands at " + target.cursedAltarClaim() + " - evil advertises.");
        }
    }

    // ================= INFILTRATORS =================

    /** Flag one of your own members as a plant-to-be. Converts when they join another faction. */
    public String plantInfiltrator(Player actor, Faction mine, String agentName) {
        Rank rank = mine.rankOf(actor.getUniqueId());
        if (rank == null || !rank.atLeast(Rank.OFFICER)) {
            return "Officers and above plant infiltrators.";
        }
        UUID agent = null;
        for (UUID member : mine.members().keySet()) {
            if (FactionManager.nameOf(member).equalsIgnoreCase(agentName)) {
                agent = member;
            }
        }
        if (agent == null) {
            return "The agent must currently be a member of YOUR faction (they infiltrate when they join the target).";
        }
        if (agent.equals(actor.getUniqueId())) {
            return "You cannot plant yourself.";
        }
        pendingPlants.put(agent, mine.id());
        manager.msg(actor, "&5" + agentName + " is flagged. When they join another faction, they become your planted agent there.");
        manager.save();
        return null;
    }

    /** Manager join hook: a flagged plant who joins a different faction becomes an active infiltrator. */
    public void onPlayerJoinFaction(UUID player, Faction joined) {
        UUID trueFaction = pendingPlants.remove(player);
        if (trueFaction != null && !trueFaction.equals(joined.id())) {
            manager.infiltrators().put(player, new Infiltrator(player, trueFaction, joined.id(),
                    System.currentTimeMillis()));
            Faction home = manager.byId(trueFaction);
            if (home != null) {
                for (UUID member : home.members().keySet()) {
                    Player p = Bukkit.getPlayer(member);
                    if (p != null && home.rankOf(member) != null && home.rankOf(member).atLeast(Rank.OFFICER)) {
                        manager.msg(p, "&5Your agent is inside " + joined.name() + ".");
                    }
                }
            }
            manager.save();
        }
        // A mole who leaves the host faction is burned - the infiltration ends.
        Infiltrator existing = manager.infiltrators().get(player);
        if (existing != null && !existing.hostFactionId().equals(joined.id())) {
            manager.infiltrators().remove(player);
        }
    }

    /** Manager leave hook: leaving the host faction ends an infiltration. */
    public void onPlayerLeaveFaction(UUID player, Faction left) {
        Infiltrator inf = manager.infiltrators().get(player);
        if (inf != null && inf.hostFactionId().equals(left.id())) {
            manager.infiltrators().remove(player);
            manager.save();
        }
    }

    /** A planted agent files an intel report to their true faction. Exposure rises with every report. */
    public String fileReport(Player agent) {
        Infiltrator inf = manager.infiltrators().get(agent.getUniqueId());
        if (inf == null) {
            return "You are not a planted agent.";
        }
        Faction host = manager.factionOf(agent.getUniqueId());
        if (host == null || !host.id().equals(inf.hostFactionId())) {
            return "You are no longer inside the host faction.";
        }
        Faction home = manager.byId(inf.trueFactionId());
        if (home == null) {
            manager.infiltrators().remove(agent.getUniqueId());
            return "Your true faction is gone.";
        }
        String intel = "&5Agent report on " + host.name() + ": treasury "
                + FactionManager.money(host.treasury().balance()) + ", " + host.memberCount()
                + " members, " + host.claimCount() + " claims, government " + manager.governmentDisplay(host) + ".";
        for (UUID member : home.members().keySet()) {
            Player p = Bukkit.getPlayer(member);
            if (p != null && home.rankOf(member) != null && home.rankOf(member).atLeast(Rank.OFFICER)) {
                manager.msg(p, intel);
            }
        }
        manager.msg(agent, "&5Report filed. Your exposure rises.");
        inf.setExposure(inf.exposure() + cfg().getInt("infiltrators.exposure-per-report", 20));
        if (inf.exposure() >= 100) {
            manager.infiltrators().remove(agent.getUniqueId());
            host.traitors().put(agent.getUniqueId(),
                    System.currentTimeMillis() + days(cfg().getLong("coups.traitor-days", 7)));
            manager.announce(host, "&4MOLE EXPOSED: " + agent.getName() + " was an agent of "
                    + home.name() + "! They are marked as a traitor - the leader may /f exile them.");
        }
        manager.save();
        return null;
    }

    // ================= CIVIL WARS =================

    public CivilWar civilWarOf(Faction f) {
        for (CivilWar war : manager.civilWars()) {
            if (!war.resolved() && war.involves(f.id())) {
                return war;
            }
        }
        return null;
    }

    /**
     * Split a faction. Rebels keep the claims containing their members'
     * ArgutusCore set-homes (a Feudal rebel lord keeps his whole fief) plus a
     * member-proportional share of the treasury. Returns the rebel faction, or
     * null when a civil war cannot start (already at war / immune).
     */
    public Faction startCivilWar(Faction parent, UUID rebelLeader, Set<UUID> rebels, String rebelName) {
        long now = System.currentTimeMillis();
        if (civilWarOf(parent) != null || now < parent.civilWarImmuneUntil()) {
            return null;
        }
        Set<UUID> rebelSet = new LinkedHashSet<>();
        for (UUID member : rebels) {
            if (parent.members().containsKey(member) && !member.equals(parent.leader())) {
                rebelSet.add(member);
            }
        }
        if (!rebelSet.contains(rebelLeader)) {
            return null;
        }
        int loyalCount = parent.memberCount() - rebelSet.size();
        double[] shares = CivilWarMath.splitTreasury(parent.treasury().balance(), loyalCount, rebelSet.size());

        // Claims the rebels keep: their set-home claims; a Feudal lord keeps his whole fief.
        Set<String> rebelClaims = new LinkedHashSet<>();
        boolean feudal = "feudal".equals(parent.governmentId());
        for (UUID rebel : rebelSet) {
            for (Location home : manager.skillsHook().homesOf(rebel)) {
                String key = FactionManager.chunkKey(home.getWorld().getName(),
                        home.getBlockX() >> 4, home.getBlockZ() >> 4);
                if (parent.claims().contains(key)) {
                    rebelClaims.add(key);
                }
            }
            if (feudal) {
                for (Map.Entry<String, UUID> e : parent.claimLords().entrySet()) {
                    if (e.getValue().equals(rebel)) {
                        rebelClaims.add(e.getKey());
                    }
                }
            }
        }
        // The rebel leader's fief fund follows a Feudal rebel lord.
        double fiefMoney = feudal ? parent.fiefFund(rebelLeader) : 0.0;
        if (fiefMoney > 0) {
            parent.withdrawFief(rebelLeader, fiefMoney);
        }

        for (UUID rebel : rebelSet) {
            parent.members().remove(rebel);
        }
        parent.treasury().setBalance(shares[0]);
        String name = rebelName != null ? rebelName
                : "Rebels_" + (Math.abs(rebelLeader.hashCode()) % 10000);
        if (manager.byName(name) != null) {
            name = name + "_" + (Math.abs(rebelLeader.hashCode()) % 1000);
        }
        GovernmentModule parentGov = manager.govOf(parent);
        String title = parentGov != null && !parentGov.titles().isEmpty() ? parentGov.titles().get(0) : "Rebels";
        Faction rebelFaction = manager.createSystemFaction(name, parent.governmentId(), title, rebelLeader, rebelSet);
        rebelFaction.treasury().setBalance(shares[1] + fiefMoney);
        for (String key : rebelClaims) {
            manager.transferClaim(parent, rebelFaction, key);
        }
        // Rebel home: the rebel leader's first set-home inside their claims, else the first rebel claim.
        boolean homeSet = false;
        for (Location home : manager.skillsHook().homesOf(rebelLeader)) {
            String key = FactionManager.chunkKey(home.getWorld().getName(),
                    home.getBlockX() >> 4, home.getBlockZ() >> 4);
            if (rebelFaction.claims().contains(key)) {
                rebelFaction.setHome(home.getWorld().getName(), home.getX(), home.getY(), home.getZ(),
                        home.getYaw(), home.getPitch());
                homeSet = true;
                break;
            }
        }
        if (!homeSet && !rebelFaction.claims().isEmpty()) {
            String[] parts = rebelFaction.claims().iterator().next().split(":");
            rebelFaction.setHome(parts[0], Integer.parseInt(parts[1]) * 16.0 + 8, 70,
                    Integer.parseInt(parts[2]) * 16.0 + 8, 0, 0);
        }

        CivilWar war = new CivilWar(UUID.randomUUID(), parent.id(), rebelFaction.id(),
                now + cfg().getLong("civil-war.duration-hours", 72) * 60L * 60 * 1000);
        manager.civilWars().add(war);
        manager.setRelation(parent, rebelFaction, Relation.ENEMY);
        FactionManager.WarData warData = new FactionManager.WarData();
        warData.since = now;
        warData.lastAction = now;
        manager.wars().put(FactionManager.pairKey(parent.id(), rebelFaction.id()), warData);
        manager.announce(parent, "&4CIVIL WAR! " + rebelFaction.name() + " has risen against you. 72 hours. "
                + "Hold their home chunk for a cumulative 60 minutes to win outright.");
        manager.announce(rebelFaction, "&4CIVIL WAR! You have risen against " + parent.name()
                + ". 72 hours. Hold their home chunk for a cumulative 60 minutes to win outright.");
        FactionEvents.civilWarStart(plugin, parent, rebelFaction);
        manager.save();
        return rebelFaction;
    }

    /** Minute tick: home-chunk contest accumulation + war timer resolution. */
    public void tickCivilWars() {
        long now = System.currentTimeMillis();
        long required = cfg().getLong("civil-war.hold-minutes", 60) * 60L * 1000;
        for (CivilWar war : new ArrayList<>(manager.civilWars())) {
            if (war.resolved()) {
                // Settlement deadline: default amnesty applies itself.
                if (war.inSettlement() && now >= war.settlementDeadline()) {
                    applySettlement(war, "amnesty");
                }
                continue;
            }
            Faction loyalists = manager.byId(war.loyalistId());
            Faction rebels = manager.byId(war.rebelId());
            if (loyalists == null || rebels == null) {
                war.setResolved(true);
                continue;
            }
            // Contest: attackers in the enemy home chunk, paused while a defender stands in it.
            if (holdingHomeChunk(rebels, loyalists)) {
                war.setRebelHoldMillis(war.rebelHoldMillis() + 60_000L);
            }
            if (holdingHomeChunk(loyalists, rebels)) {
                war.setLoyalistHoldMillis(war.loyalistHoldMillis() + 60_000L);
            }
            if (CivilWarMath.contestWon(war.loyalistHoldMillis(), required)) {
                decideCivilWar(war, loyalists, rebels, "held the rebel home chunk for 60 minutes");
                continue;
            }
            if (CivilWarMath.contestWon(war.rebelHoldMillis(), required)) {
                decideCivilWar(war, rebels, loyalists, "held the loyalist home chunk for 60 minutes");
                continue;
            }
            if (now >= war.endsAt()) {
                int verdict = CivilWarMath.winnerByClaims(loyalists.claimCount(), rebels.claimCount());
                if (verdict < 0) {
                    decideCivilWar(war, rebels, loyalists, "held more claims at the timer");
                } else {
                    decideCivilWar(war, loyalists, rebels, "held more claims at the timer");
                }
            }
        }
    }

    /** True when an attacker-side member stands in the defender's home chunk and no defender does. */
    private boolean holdingHomeChunk(Faction attackers, Faction defenders) {
        if (!defenders.hasHome()) {
            return false;
        }
        String homeKey = FactionManager.chunkKey(defenders.homeWorld(),
                (int) Math.floor(defenders.homeX()) >> 4, (int) Math.floor(defenders.homeZ()) >> 4);
        boolean attackerPresent = false;
        for (UUID member : attackers.members().keySet()) {
            Player p = Bukkit.getPlayer(member);
            if (p != null && FactionManager.chunkKey(p.getWorld().getName(),
                    p.getLocation().getBlockX() >> 4, p.getLocation().getBlockZ() >> 4).equals(homeKey)) {
                attackerPresent = true;
            }
        }
        if (!attackerPresent) {
            return false;
        }
        for (UUID member : defenders.members().keySet()) {
            Player p = Bukkit.getPlayer(member);
            if (p != null && FactionManager.chunkKey(p.getWorld().getName(),
                    p.getLocation().getBlockX() >> 4, p.getLocation().getBlockZ() >> 4).equals(homeKey)) {
                return false; // contested: the timer pauses, never resets
            }
        }
        return true;
    }

    private void decideCivilWar(CivilWar war, Faction winner, Faction loser, String how) {
        long now = System.currentTimeMillis();
        war.setResolved(true);
        war.setWinnerId(winner.id());
        war.setLoserId(loser.id());
        war.setSettlementDeadline(now + cfg().getLong("civil-war.settlement-hours", 24) * 60L * 60 * 1000);
        winner.setCivilWarImmuneUntil(now + days(cfg().getLong("civil-war.winner-immunity-days", 14)));
        manager.setRelation(winner, loser, Relation.NEUTRAL);
        manager.announce(winner, "&aCIVIL WAR WON (" + how + "). The losers have 24h to choose: "
                + "amnesty (default), exile, or survival if they hold a capital.");
        manager.announce(loser, "&cCIVIL WAR LOST (" + how + "). Your leader picks within 24h: "
                + "/f civilwar amnesty (rejoin the winners), /f civilwar exile, or /f civilwar survive "
                + "(rebels only, if you still hold your capital chunk). Silence = amnesty.");
        FactionEvents.civilWarEnd(plugin, winner, loser, how);
        manager.save();
    }

    /** Loser leader's settlement choice: "amnesty", "exile" or "survive". Returns an error or null. */
    public String settleCivilWar(Player player, Faction loserFaction, String choice) {
        CivilWar war = null;
        for (CivilWar w : manager.civilWars()) {
            if (w.inSettlement() && w.loserId().equals(loserFaction.id())) {
                war = w;
            }
        }
        if (war == null) {
            return "Your faction is not in a civil-war settlement.";
        }
        if (!player.getUniqueId().equals(loserFaction.leader())) {
            return "Only the losing leader chooses the settlement.";
        }
        if ("survive".equalsIgnoreCase(choice)) {
            boolean isRebel = war.rebelId().equals(loserFaction.id());
            boolean holdsCapital = loserFaction.hasHome() && loserFaction.claims().contains(
                    FactionManager.chunkKey(loserFaction.homeWorld(),
                            (int) Math.floor(loserFaction.homeX()) >> 4,
                            (int) Math.floor(loserFaction.homeZ()) >> 4));
            if (!isRebel || !holdsCapital) {
                return "Survival is only open to rebels who still hold their capital chunk.";
            }
        }
        applySettlement(war, choice.toLowerCase());
        return null;
    }

    private void applySettlement(CivilWar war, String choice) {
        Faction winner = manager.byId(war.winnerId());
        Faction loser = manager.byId(war.loserId());
        manager.civilWars().remove(war);
        if (winner == null || loser == null) {
            manager.save();
            return;
        }
        switch (choice) {
            case "survive" -> {
                loser.setFreeGovChangeUntil(System.currentTimeMillis() + days(1));
                manager.announce(loser, "&eThe rebellion survives as a permanent faction: " + loser.name()
                        + ". Pick your government free within 24h (/f gov).");
                manager.announce(winner, "&e" + loser.name() + " survives as a permanent faction.");
            }
            case "exile" -> {
                long until = System.currentTimeMillis() + days(cfg().getLong("coups.exile-norejoin-days", 14));
                for (UUID member : new ArrayList<>(loser.members().keySet())) {
                    winner.noRejoin().put(member, until);
                }
                for (String claim : new ArrayList<>(loser.claims())) {
                    manager.transferClaim(loser, winner, claim);
                }
                winner.treasury().deposit(loser.treasury().balance());
                manager.announce(loser, "&cYour people are exiled. Your land and treasury pass to " + winner.name() + ".");
                manager.disbandFaction(loser);
                manager.announce(winner, "&eThe exiles' land and treasury are yours.");
            }
            default -> { // amnesty: losers rejoin the winners
                List<UUID> joining = new ArrayList<>(loser.members().keySet());
                UUID loserLeader = loser.leader();
                for (String claim : new ArrayList<>(loser.claims())) {
                    manager.transferClaim(loser, winner, claim);
                }
                winner.treasury().deposit(loser.treasury().balance());
                manager.disbandFaction(loser);
                for (UUID member : joining) {
                    manager.addMember(winner, member, member.equals(loserLeader) ? Rank.MEMBER : Rank.MEMBER);
                }
                manager.announce(winner, "&eAmnesty: the defeated rejoin " + winner.name() + " as members.");
            }
        }
        manager.save();
    }

    // ================= WEEKLY ROLLOVERS =================

    /** Called at the top of the weekly tax run: composition, Cursed flips, Technocracy council, rotations. */
    public void weeklyRollovers() {
        long now = System.currentTimeMillis();
        for (Faction f : new ArrayList<>(manager.factions().values())) {
            recalculateComposition(f, now);
            if ("technocracy".equals(f.governmentId())) {
                recalculateCouncil(f);
            }
            if ("collective".equals(f.governmentId()) || "anarchist".equals(f.governmentId())) {
                rotateSpokesperson(f);
            }
        }
        manager.compositionSnapshots().clear();
        manager.save();
    }

    private void recalculateComposition(Faction f, long now) {
        List<Map<String, Integer>> days = manager.compositionSnapshots().get(f.id());
        if (days == null || days.isEmpty()) {
            return;
        }
        Map<String, Integer> sums = new HashMap<>();
        for (Map<String, Integer> day : days) {
            for (Map.Entry<String, Integer> e : day.entrySet()) {
                sums.merge(e.getKey(), e.getValue(), Integer::sum);
            }
        }
        CompositionMath.Result result = CompositionMath.classify(sums);
        CompositionStatus old = manager.compositionOf(f);
        f.setCompositionStatus(result.status().name());
        f.setCompositionRace(result.stateRace());
        f.setCompositionShare(result.stateShare());
        f.setCompositionDistinctRaces(result.distinctRaces());
        if (result.status() != old) {
            manager.announce(f, "&eComposition recalculated: &f" + result.status().display()
                    + (result.stateRace() != null ? " (" + result.stateRace() + " "
                    + Math.round(result.stateShare() * 100) + "%)" : "") + "&e.");
        }
        // Cursed Theocracy: formation (rite complete + Demon ethnostate) and collapse.
        if ("theocracy".equals(f.governmentId())) {
            boolean demonEthnostate = result.status() == CompositionStatus.ETHNOSTATE
                    && "demon".equals(result.stateRace());
            if (!f.cursedActive() && demonEthnostate && f.riteUntil() > 0 && now >= f.riteUntil()) {
                f.setCursedActive(true);
                f.setRiteUntil(0);
                manager.announce(f, "&5The Desecration Rite is complete. The church is CURSED - "
                        + "your Theocracy is now a Cursed Theocracy.");
            } else if (f.cursedActive() && !demonEthnostate) {
                f.setCursedActive(false);
                f.setRiteUntil(0);
                manager.announce(f, "&eThe curse collapses - you are no longer a Demon ethnostate. "
                        + "The faction reverts to a normal Theocracy (and its alliance locks).");
            }
        }
    }

    private void recalculateCouncil(Faction f) {
        if (!manager.skillsHook().skillsAvailable()) {
            return; // Spec: if ArgutusCore Skills is offline, the Council freezes as-is.
        }
        if (!(manager.govOf(f) instanceof TechnocracyModule techno)) {
            return;
        }
        long now = System.currentTimeMillis();
        List<UUID> eligible = new ArrayList<>();
        for (Map.Entry<UUID, Faction.MemberData> e : f.members().entrySet()) {
            if (now - e.getValue().joinedAt >= days(techno.tenureDays())
                    && manager.skillsHook().totalLevel(e.getKey()) >= 0) {
                eligible.add(e.getKey());
            }
        }
        eligible.sort(Comparator.comparingInt(
                (UUID u) -> manager.skillsHook().totalLevel(u)).reversed());
        List<UUID> council = new ArrayList<>(eligible.subList(0, Math.min(techno.councilSize(), eligible.size())));
        f.council().clear();
        f.council().addAll(council);
        if (!council.isEmpty() && !council.get(0).equals(f.leader())) {
            UUID director = council.get(0);
            manager.setLeader(f, director);
            manager.announce(f, "&eThe scoreboard has spoken: " + FactionManager.nameOf(director)
                    + " (total Skills level " + manager.skillsHook().totalLevel(director)
                    + ") is the new Director. The Council: "
                    + council.stream().map(FactionManager::nameOf).reduce((a, b) -> a + ", " + b).orElse("") + ".");
        }
    }

    private void rotateSpokesperson(Faction f) {
        List<Map.Entry<UUID, Faction.MemberData>> roster = new ArrayList<>(f.members().entrySet());
        roster.sort(Comparator.comparingLong(e -> e.getValue().joinedAt));
        if (roster.isEmpty()) {
            return;
        }
        int next = (f.rotationIndex() + 1) % roster.size();
        f.setRotationIndex(next);
        UUID spokesperson = roster.get(next).getKey();
        if (!spokesperson.equals(f.leader())) {
            manager.setLeader(f, spokesperson);
            String role = "collective".equals(f.governmentId()) ? "Coordinator" : "Spokesperson";
            manager.announce(f, "&eRotation: " + FactionManager.nameOf(spokesperson)
                    + " is this week's " + role + ".");
        }
    }

    // ================= DESECRATION RITE =================

    /** Begin the Desecration Rite: the leader pays 666 from the treasury standing in the future altar chunk. */
    public String beginDesecrationRite(Player player, Faction f) {
        if (!"theocracy".equals(f.governmentId())) {
            return "Only a Theocracy can hold a Desecration Rite.";
        }
        if (!player.getUniqueId().equals(f.leader())) {
            return "Only the High Priest can begin the Rite.";
        }
        if (f.cursedActive()) {
            return "Your church is already cursed.";
        }
        if (manager.compositionOf(f) != CompositionStatus.ETHNOSTATE
                || !"demon".equals(f.compositionRace())) {
            return "Only a Demon Ethnostate (90%+ Demon) can flip its church.";
        }
        if (!(manager.govOf(f) instanceof TheocracyModule theocracy)) {
            return "Theocracy module missing.";
        }
        Faction owner = manager.claimOwnerAt(player.getLocation());
        if (owner == null || !owner.id().equals(f.id())) {
            return "Stand in your own claim - that chunk becomes the Cursed Altar.";
        }
        double cost = theocracy.desecrationCost();
        if (!f.treasury().withdraw(cost)) {
            return "The Rite costs " + FactionManager.money(cost) + " from the treasury.";
        }
        // 1.6.19: the 666 is paid to the desecrated faith's temple
        // faction (another faction holding a temple of the state
        // faith being flipped); with none, it endows the realm fund
        // as the temple endowment. Never burned.
        String desecrationRecipient;
        java.util.UUID templeFactionId = manager.faithHook().templeFactionOfFaith(
                manager.faithHook().stateFaithOf(f.id()), f.id());
        Faction templeFaction = templeFactionId == null ? null : manager.byId(templeFactionId);
        if (templeFaction != null && !templeFaction.id().equals(f.id())) {
            templeFaction.treasury().deposit(cost);
            desecrationRecipient = templeFaction.name() + " treasury (temple faction of the desecrated faith)";
        } else {
            f.creditRealmFund(cost);
            desecrationRecipient = "the realm public-works fund (temple endowment)";
        }
        String key = FactionManager.chunkKey(player.getWorld().getName(),
                player.getLocation().getBlockX() >> 4, player.getLocation().getBlockZ() >> 4);
        f.setCursedAltarClaim(key);
        f.setRiteUntil(System.currentTimeMillis() + days(theocracy.riteDays()));
        manager.announce(f, "&5The Desecration Rite has begun in chunk " + key + ". Seven days of darkness - "
                + "no altar buffs - and the church flips... if you are still a Demon ethnostate when it completes. "
                + "(" + FactionManager.money(cost) + " paid to " + desecrationRecipient + ".)");
        manager.save();
        return null;
    }

    // ================= FEUDAL SECESSION / STRIP =================

    /** A lord secedes with their fief. Contested by an online King = civil war; otherwise a clean split. */
    public String secede(Player player, Faction f, String newName) {
        if (!"feudal".equals(f.governmentId())) {
            return "Secession is a Feudal Pact mechanism.";
        }
        if (player.getUniqueId().equals(f.leader())) {
            return "The King cannot secede from his own realm.";
        }
        boolean isLord = f.claimLords().containsValue(player.getUniqueId()) || f.fiefFund(player.getUniqueId()) > 0;
        if (!isLord) {
            return "Only a lord with a fief can secede.";
        }
        if (newName == null || !newName.matches("[A-Za-z0-9_]{3,16}")) {
            return "Usage: /f secede <new faction name>";
        }
        if (manager.byName(newName) != null) {
            return "That name is taken.";
        }
        Player king = Bukkit.getPlayer(f.leader());
        Set<UUID> rebels = new LinkedHashSet<>();
        rebels.add(player.getUniqueId());
        for (UUID member : f.members().keySet()) {
            if (!member.equals(f.leader()) && !member.equals(player.getUniqueId())
                    && manager.lordOfMember(f, member).equals(player.getUniqueId())) {
                rebels.add(member);
            }
        }
        if (king != null) {
            manager.announce(f, "&4" + player.getName() + " attempts to secede with their fief - the King contests it. CIVIL WAR!");
            Faction rebel = startCivilWar(f, player.getUniqueId(), rebels, newName);
            return rebel == null ? "The secession fizzled (civil war cannot start right now)." : null;
        }
        // Clean split: the fief, its fund, and its people walk.
        double fund = f.fiefFund(player.getUniqueId());
        f.withdrawFief(player.getUniqueId(), fund);
        Set<String> fiefClaims = new LinkedHashSet<>();
        for (Map.Entry<String, UUID> e : f.claimLords().entrySet()) {
            if (e.getValue().equals(player.getUniqueId())) {
                fiefClaims.add(e.getKey());
            }
        }
        for (UUID rebel : rebels) {
            f.members().remove(rebel);
        }
        GovernmentModule feudalGov = manager.govOf(f);
        String title = feudalGov != null && !feudalGov.titles().isEmpty() ? feudalGov.titles().get(0) : "Pact";
        Faction newFaction = manager.createSystemFaction(newName, "feudal", title, player.getUniqueId(), rebels);
        newFaction.treasury().setBalance(fund);
        for (String key : fiefClaims) {
            manager.transferClaim(f, newFaction, key);
            newFaction.claimLords().put(key, player.getUniqueId());
        }
        manager.announce(f, "&e" + player.getName() + " has seceded with their fief, founding " + newName + ".");
        FactionEvents.founded(plugin, newFaction, player.getName());
        manager.save();
        return null;
    }

    /** The King tries to strip a lord's fief claim: a civil war trigger (SPEC: Feudal negatives). */
    public void kingStripsFief(Faction f, UUID lord) {
        Set<UUID> rebels = new LinkedHashSet<>();
        rebels.add(lord);
        for (UUID member : f.members().keySet()) {
            if (!member.equals(f.leader()) && !member.equals(lord)
                    && manager.lordOfMember(f, member).equals(lord)) {
                rebels.add(member);
            }
        }
        manager.announce(f, "&4The King moves to strip " + FactionManager.nameOf(lord)
                + "'s fief - the lord resists. CIVIL WAR!");
        startCivilWar(f, lord, rebels, null);
    }

    // ================= OVERCLAIM (Phase 4) =================

    /** Seize an enemy claim during a declared war. Returns an error message or null. */
    public String overclaim(Player player, Faction mine) {
        Faction owner = manager.claimOwnerAt(player.getLocation());
        if (owner == null || owner.id().equals(mine.id())) {
            return "Stand in an enemy faction's claim to overclaim it.";
        }
        Rank rank = mine.rankOf(player.getUniqueId());
        if (rank == null || !rank.atLeast(Rank.OFFICER)) {
            return "Officers and above overclaim.";
        }
        String key = FactionManager.chunkKey(player.getWorld().getName(),
                player.getLocation().getBlockX() >> 4, player.getLocation().getBlockZ() >> 4);
        boolean atWar = manager.relationBetween(mine, owner) == Relation.ENEMY;
        boolean isHome = owner.hasHome() && key.equals(FactionManager.chunkKey(owner.homeWorld(),
                (int) Math.floor(owner.homeX()) >> 4, (int) Math.floor(owner.homeZ()) >> 4));
        boolean ready = System.currentTimeMillis() >= mine.overclaimCooldownUntil();
        if (!com.argutus.factions.logic.OverclaimMath.canOverclaim(atWar, isHome, owner.claimCount(),
                ready)) {
            return "Overclaim blocked: needs an active war, a non-home enemy claim, "
                    + "the enemy above 1 claim, and your overclaim cooldown ready.";
        }
        // Religious-war annexation limit (§F11.6): a purely RELIGIOUS war does not annex land
        // unless ArgutusFaith says the claim is a holy site or co-religionist-majority.
        // When ArgutusFaith does not implement those probes (v1), the safe default is refusal.
        FactionManager.WarData warData = manager.warData(mine, owner);
        if (warData != null && warData.isReligiousOnly()) {
            String[] kp = key.split(":");
            int cx = Integer.parseInt(kp[1]), cz = Integer.parseInt(kp[2]);
            Boolean holy = manager.faithHook().isHolySiteClaim(warData.faithId, cx, cz, kp[0]);
            Boolean co = manager.faithHook().isCoReligionistMajorityClaim(warData.faithId, owner.id());
            if (!com.argutus.factions.logic.ReligiousWarMath.annexAllowed(warData.types,
                    Boolean.TRUE.equals(holy), Boolean.TRUE.equals(co))) {
                return "Religious wars do not annex land: overclaim is refused in a religious-only war "
                        + "(only holy-site or co-religionist-majority claims may change hands).";
            }
        }
        // §U1 §12.4 (fix wave A-3): the invasion rails gate — when an invasion
        // operation stands between these factions on THIS server, the attempt
        // is judged against the op's rails state FRESH (presence re-evaluated
        // at this moment, not a cached heartbeat verdict) before any money moves.
        if (manager.unitaryOn()) {
            var svc = manager.plugin().unitary();
            svc.freshApply(mine, manager); // §5: the treasury judged below is the ONE treasury, load-fresh
            java.util.Map<java.util.UUID, String> online = new java.util.HashMap<>();
            for (org.bukkit.entity.Player p : org.bukkit.Bukkit.getOnlinePlayers()) {
                online.put(p.getUniqueId(), svc.serverId());
            }
            String gate = new com.argutus.factions.unitary.InvasionRuntime(svc).railsGate(
                    mine.id(), owner.id(), key, System.currentTimeMillis(), online, null);
            if (gate != null) {
                return gate;
            }
        }
        double cost = cfg().getDouble("raiding.overclaim-cost", 100);
        if (!mine.treasury().withdraw(cost)) {
            return "The treasury cannot afford the " + FactionManager.money(cost) + " overclaim.";
        }
        // 1.6.19: the overclaim price is paid to the victim faction.
        owner.treasury().deposit(cost);
        mine.setOverclaimCooldownUntil(System.currentTimeMillis()
                + cfg().getLong("raiding.overclaim-cooldown-hours", 24) * 60L * 60 * 1000);
        manager.transferClaim(owner, mine, key);
        // §U1 §12.5 (fix wave A-3): a chunk taken under an invasion operation is
        // the operation's win fact — record it on the attacker's shared record.
        if (manager.unitaryOn()) {
            new com.argutus.factions.unitary.InvasionRuntime(manager.plugin().unitary())
                    .recordChunkTaken(mine.id(), owner.id());
        }
        manager.noteWarAction(mine, owner);
        manager.announce(mine, "&cOverclaimed " + key + " from " + owner.name() + "! ("
                + FactionManager.money(cost) + " paid to " + owner.name() + " treasury.)");
        manager.announce(owner, "&4" + mine.name() + " overclaimed your chunk " + key + "! ("
                + FactionManager.money(cost) + " paid into your treasury.)");
        manager.save();
        return null;
    }
}

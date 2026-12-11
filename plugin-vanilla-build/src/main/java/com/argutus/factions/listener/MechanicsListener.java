package com.argutus.factions.listener;

import com.argutus.factions.ArgutusFactions;
import com.argutus.factions.FactionManager;
import com.argutus.factions.gov.GovernmentModule;
import com.argutus.factions.gov.RepublicModule;
import com.argutus.factions.gov.WarbandModule;
import com.argutus.factions.logic.BountyMath;
import com.argutus.factions.model.Faction;
import com.argutus.factions.model.Relation;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerExpChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

import java.util.UUID;

/** Government mechanics in the world: Republic XP, Warband melee/tribute/bounty, duels, respawn fees. */
public final class MechanicsListener implements Listener {

    private final ArgutusFactions plugin;

    public MechanicsListener(ArgutusFactions plugin) {
        this.plugin = plugin;
    }

    private boolean warbandTerritory(Player player) {
        FactionManager manager = plugin.manager();
        Faction mine = manager.factionOf(player.getUniqueId());
        Faction owner = manager.claimOwnerAt(player.getLocation());
        if (owner == null) {
            return true; // neutral wilderness
        }
        if (mine != null && owner.id().equals(mine.id())) {
            return false; // own land does not count
        }
        return mine == null || manager.relationBetween(mine, owner) != Relation.ALLY;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        // Phase 9 login notices: open muster + THE APPROACH (event-driven, no standing menu).
        {
            FactionManager mgr = plugin.manager();
            Faction own = mgr.factionOf(event.getPlayer().getUniqueId());
            if (own != null) {
                var s = mgr.soldier(own, event.getPlayer().getUniqueId());
                if (s != null && s.musterAlertPending()) mgr.msg(event.getPlayer(), "&cMUSTER OPEN - rally " + own.military().rallyPoint() + " - /f military answer");
                if (own.military().approachActive() && own.military().approachChoices().containsKey(event.getPlayer().getUniqueId())
                        && own.military().approachChoices().get(event.getPlayer().getUniqueId()).isEmpty())
                    mgr.msg(event.getPlayer(), "&5THE APPROACH awaits your secret answer: /f military approach join|loyal|aside");
                if (!"NONE".equals(own.military().crisisKind())) mgr.msg(event.getPlayer(), "&5Constitutional crisis: " + own.military().crisisKind() + " - " + own.military().crisisPath());
            }
        }
        FactionManager manager = plugin.manager();
        Faction f = manager.factionOf(event.getPlayer().getUniqueId());
        if (f != null && f.leader().equals(event.getPlayer().getUniqueId())) {
            f.setRegencyAnnounced(false); // ruler is back; Regency (if any) is over
            // v1.4.0: leader activity + interim reclaim (no reclaim after a completed succession -
            // by then this player is no longer the leader, so this branch cannot fire for them).
            manager.onLeaderReturn(f);
            manager.save();
        }
    }

    /**
     * XP stacking (Phase 2/3): Republic +10% in own land, Technocracy +15%,
     * Anarchist +10% everywhere (Rootless Association: +15% in a Melting Pot),
     * Representative Diversity (Republic + Melting Pot) +5% in own land,
     * Scholarly doctrine +10% - all additive, hard-capped at +50% total
     * (StackingCaps). NOTE: applied to VANILLA XP, the Phase 1 precedent -
     * ArgutusCore owns skills XP and exposes no award event to scale.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExp(PlayerExpChangeEvent event) {
        if (event.getAmount() <= 0) {
            return;
        }
        FactionManager manager = plugin.manager();
        Faction f = manager.factionOf(event.getPlayer().getUniqueId());
        if (f == null) {
            return;
        }
        Faction owner = manager.claimOwnerAt(event.getPlayer().getLocation());
        boolean inOwnLand = owner != null && owner.id().equals(f.id());
        double bonus = com.argutus.factions.logic.DoctrineEffects.xpBonus(f.doctrineId());
        if (manager.buffsActive(f)) {
            double factor = manager.halvedBuffs(f) ? 0.5 : 1.0;
            if ("republic".equals(f.governmentId()) && inOwnLand
                    && manager.govOf(f) instanceof RepublicModule republic) {
                bonus += republic.xpBonus() * factor;
                if (manager.compositionOf(f) == com.argutus.factions.model.CompositionStatus.MELTING_POT) {
                    bonus += 0.05; // Representative Diversity synergy
                }
            }
            if ("technocracy".equals(f.governmentId())
                    && manager.govOf(f) instanceof com.argutus.factions.gov.TechnocracyModule techno) {
                bonus += techno.skillsXpBonus() * factor;
            }
            if ("anarchist".equals(f.governmentId())
                    && manager.govOf(f) instanceof com.argutus.factions.gov.AnarchistModule anarchist) {
                double xp = anarchist.xpBonus();
                if (manager.compositionOf(f) == com.argutus.factions.model.CompositionStatus.MELTING_POT) {
                    xp = 0.15; // Rootless Association synergy
                }
                bonus += xp * factor;
            }
        }
        // Audit fix E-2: traditions are a fourth additive source in the XP pool
        // (Archivists +5 pts, sub-capped by traditionPoolPoints) - composed here
        // like every other consumer composes its pool, then the global cap binds.
        bonus = com.argutus.factions.logic.TraditionMath.composeXpBonus(bonus,
                manager.traditionPoolPoints(f, "xp"));
        bonus = com.argutus.factions.logic.StackingCaps.capXpBonus(bonus);
        if (bonus != 0.0) {
            event.setAmount((int) Math.round(event.getAmount() * (1.0 + bonus)));
        }
    }

    /** Does the Warband melee bonus apply for an attacker of faction f at the victim's location? */
    private boolean warbandMeleeQualifies(FactionManager manager, Faction f, Location victimLoc) {
        Faction owner = manager.claimOwnerAt(victimLoc);
        boolean qualifies = owner == null
                || (!owner.id().equals(f.id()) && manager.relationBetween(f, owner) != Relation.ALLY);
        // Kinship Warband synergy: an ethnostate warband's melee bonus also applies in its OWN land.
        if (!qualifies && owner != null && owner.id().equals(f.id())
                && manager.compositionOf(f) == com.argutus.factions.model.CompositionStatus.ETHNOSTATE) {
            qualifies = true;
        }
        return qualifies;
    }

    /**
     * Warband: +10% melee damage in enemy/neutral territory. PvE only here -
     * audit fix E-1: against PLAYER victims the Warband bonus is composed
     * under the global PvP cap in onDamageModifiers instead of multiplying
     * outside it in this second handler.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMelee(EntityDamageByEntityEvent event) {
        if (event.getEntity() instanceof Player) {
            return; // PvP: handled (capped) in onDamageModifiers
        }
        if (!(event.getDamager() instanceof Player attacker)) {
            return;
        }
        if (event.getCause() != org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && event.getCause() != org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) {
            return;
        }
        FactionManager manager = plugin.manager();
        Faction f = manager.factionOf(attacker.getUniqueId());
        if (f == null || !"warband".equals(f.governmentId()) || !manager.buffsActive(f)) {
            return;
        }
        // Territory is judged at the victim's location.
        if (!warbandMeleeQualifies(manager, f, event.getEntity().getLocation())) {
            return;
        }
        if (manager.govOf(f) instanceof WarbandModule warband) {
            event.setDamage(event.getDamage() * (1.0 + warband.meleeBonus()));
        }
    }

    private static final java.util.Set<org.bukkit.entity.EntityType> UNDEAD = java.util.EnumSet.of(
            org.bukkit.entity.EntityType.ZOMBIE, org.bukkit.entity.EntityType.ZOMBIE_VILLAGER,
            org.bukkit.entity.EntityType.HUSK, org.bukkit.entity.EntityType.DROWNED,
            org.bukkit.entity.EntityType.ZOMBIFIED_PIGLIN, org.bukkit.entity.EntityType.SKELETON,
            org.bukkit.entity.EntityType.STRAY, org.bukkit.entity.EntityType.WITHER_SKELETON,
            org.bukkit.entity.EntityType.WITHER, org.bukkit.entity.EntityType.PHANTOM,
            org.bukkit.entity.EntityType.SKELETON_HORSE, org.bukkit.entity.EntityType.ZOMBIE_HORSE,
            org.bukkit.entity.EntityType.GIANT);

    /**
     * Phase 2/3 damage modifiers: Theocracy +25% vs undead, Cursed Theocracy +25%
     * vs living mobs, Orc homeland melee, Militarist/Scholarly doctrine PvP pair,
     * Junta garrison defence, and the Cursed smite vulnerability (+15% taken from
     * normal-Theocracy members). Audit fix E-1: EVERY attacker-side PvP bonus
     * (doctrine, Warband melee, Orc homeland, smite vulnerability) is composed
     * into ONE quantity capped at +15% total (StackingCaps.pvpMultiplier);
     * PvE terms (smite vs undead / curse vs living mobs, Orc homeland vs mobs,
     * Warband melee vs mobs) stay spec-exempt and multiply freely.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamageModifiers(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker)) {
            return;
        }
        if (event.getCause() != org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && event.getCause() != org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) {
            return;
        }
        FactionManager manager = plugin.manager();
        Faction attackerFaction = manager.factionOf(attacker.getUniqueId());
        if (attackerFaction == null) {
            return;
        }
        org.bukkit.entity.Entity victim = event.getEntity();
        boolean victimIsPlayer = victim instanceof Player;
        double multiplier = 1.0;

        if (manager.buffsActive(attackerFaction)) {
            // Theocracy faith damage (PvE only: victims here are never players -
            // the smite/curse terms name undead / living MOBS; spec-exempt).
            if (!victimIsPlayer && "theocracy".equals(attackerFaction.governmentId())) {
                if (manager.isCursed(attackerFaction)) {
                    if (victim instanceof org.bukkit.entity.LivingEntity
                            && !UNDEAD.contains(victim.getType())) {
                        multiplier *= 1.25; // curse the living
                    }
                } else if (UNDEAD.contains(victim.getType())) {
                    multiplier *= 1.25; // smite the undead
                }
            }
            // Orc homeland synergy vs MOBS: PvE, spec-exempt, multiplies freely.
            // (Against players the same bonus is composed under the PvP cap below.)
            if (!victimIsPlayer) {
                String race = manager.racesHook().raceIdOf(attacker.getUniqueId());
                if ("orc".equals(race)) {
                    Faction owner = manager.claimOwnerAt(victim.getLocation());
                    if (owner != null && owner.id().equals(attackerFaction.id())) {
                        double strength = com.argutus.factions.logic.HomelandSynergy.strengthFor(
                                manager.compositionOf(attackerFaction), attackerFaction.compositionRace(), race);
                        multiplier *= 1.0 + com.argutus.factions.logic.HomelandSynergy.scaled(
                                com.argutus.factions.logic.HomelandSynergy.ORC_MELEE_BONUS, strength);
                    }
                }
            }
        }

        if (victimIsPlayer) {
            Player victimPlayer = (Player) victim;
            Faction victimFaction = manager.factionOf(victimPlayer.getUniqueId());
            Faction owner = manager.claimOwnerAt(victimPlayer.getLocation());
            boolean enemyOrNeutral = owner == null || !owner.id().equals(attackerFaction.id());
            // Audit fix E-1: compose EVERY attacker-side PvP bonus source into
            // the one capped quantity - the total can never exceed +15%.
            java.util.List<Double> pvpBonuses = new java.util.ArrayList<>();
            // Doctrine PvP pair.
            if (enemyOrNeutral) {
                pvpBonuses.add(com.argutus.factions.logic.DoctrineEffects.pvpDamageBonus(attackerFaction.doctrineId()));
            } else if ("scholarly".equals(attackerFaction.doctrineId())) {
                pvpBonuses.add(-0.05);
            }
            if (manager.buffsActive(attackerFaction)) {
                // Warband melee (was a separate handler multiplying outside the cap).
                if ("warband".equals(attackerFaction.governmentId())
                        && warbandMeleeQualifies(manager, attackerFaction, victimPlayer.getLocation())
                        && manager.govOf(attackerFaction) instanceof WarbandModule warband) {
                    pvpBonuses.add(warband.meleeBonus());
                }
                // Orc homeland synergy in own land.
                String race = manager.racesHook().raceIdOf(attacker.getUniqueId());
                if ("orc".equals(race) && owner != null && owner.id().equals(attackerFaction.id())) {
                    double strength = com.argutus.factions.logic.HomelandSynergy.strengthFor(
                            manager.compositionOf(attackerFaction), attackerFaction.compositionRace(), race);
                    pvpBonuses.add(com.argutus.factions.logic.HomelandSynergy.scaled(
                            com.argutus.factions.logic.HomelandSynergy.ORC_MELEE_BONUS, strength));
                }
                // Smite vulnerability: the cursed take +15% from normal-Theocracy
                // members - now INSIDE the cap like every other PvP source.
                if (victimFaction != null && manager.isCursed(victimFaction)
                        && "theocracy".equals(attackerFaction.governmentId()) && !manager.isCursed(attackerFaction)) {
                    pvpBonuses.add(0.15);
                }
            }
            multiplier *= com.argutus.factions.logic.StackingCaps.pvpMultiplier(
                    pvpBonuses.stream().mapToDouble(Double::doubleValue).toArray());
            // Junta garrison: -10% PvP damage taken in own land (halved under peacetime decay).
            if (victimFaction != null && "junta".equals(victimFaction.governmentId())
                    && manager.buffsActive(victimFaction)
                    && owner != null && owner.id().equals(victimFaction.id())
                    && manager.govOf(victimFaction) instanceof com.argutus.factions.gov.JuntaModule junta) {
                double reduction = junta.garrisonReduction() * (manager.halvedBuffs(victimFaction) ? 0.5 : 1.0);
                reduction = com.argutus.factions.logic.StackingCaps.capDamageReduction(reduction);
                multiplier *= 1.0 - reduction;
            }
        }
        if (multiplier != 1.0) {
            event.setDamage(event.getDamage() * multiplier);
        }
    }

    /** Collective shared kitchens: hunger drains 20% slower in own land. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFoodLevel(org.bukkit.event.entity.FoodLevelChangeEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (event.getFoodLevel() >= player.getFoodLevel()) {
            return;
        }
        FactionManager manager = plugin.manager();
        Faction f = manager.factionOf(player.getUniqueId());
        if (f == null || !"collective".equals(f.governmentId()) || !manager.buffsActive(f)) {
            return;
        }
        Faction owner = manager.claimOwnerAt(player.getLocation());
        if (owner == null || !owner.id().equals(f.id())) {
            return;
        }
        if (manager.govOf(f) instanceof com.argutus.factions.gov.CollectiveModule collective
                && Math.random() < (1.0 - collective.hungerDrainFactor())) {
            event.setCancelled(true);
        }
    }

    /** Homeland synergy drops: Dwarf ore and Halfling crop double-drops in own land. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHomelandHarvest(org.bukkit.event.block.BlockBreakEvent event) {
        Player player = event.getPlayer();
        FactionManager manager = plugin.manager();
        Faction f = manager.factionOf(player.getUniqueId());
        if (f == null || !manager.buffsActive(f)) {
            return;
        }
        Faction owner = manager.claimOwnerAt(event.getBlock().getLocation());
        if (owner == null || !owner.id().equals(f.id())) {
            return;
        }
        String race = manager.racesHook().raceIdOf(player.getUniqueId());
        if (race == null) {
            return;
        }
        double strength = com.argutus.factions.logic.HomelandSynergy.strengthFor(
                manager.compositionOf(f), f.compositionRace(), race);
        if (strength <= 0) {
            return;
        }
        org.bukkit.Material type = event.getBlock().getType();
        boolean ore = type.name().endsWith("_ORE") || type == org.bukkit.Material.ANCIENT_DEBRIS;
        boolean crop = event.getBlock().getBlockData() instanceof org.bukkit.block.data.Ageable;
        double chance = 0.0;
        if ("dwarf".equals(race) && ore) {
            chance = com.argutus.factions.logic.HomelandSynergy.scaled(
                    com.argutus.factions.logic.HomelandSynergy.DWARF_ORE_DOUBLE_CHANCE, strength);
        } else if ("halfling".equals(race) && crop) {
            chance = com.argutus.factions.logic.HomelandSynergy.scaled(
                    com.argutus.factions.logic.HomelandSynergy.HALFLING_CROP_DOUBLE_CHANCE, strength);
        }
        if (chance > 0 && Math.random() < chance) {
            for (org.bukkit.inventory.ItemStack drop : event.getBlock().getDrops(player.getInventory().getItemInMainHand())) {
                event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation(), drop.clone());
            }
        }
    }

    /** Theocracy altar tracking: placing/breaking the configured altar block in own land. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAltarPlace(org.bukkit.event.block.BlockPlaceEvent event) {
        FactionManager manager = plugin.manager();
        Faction f = manager.factionOf(event.getPlayer().getUniqueId());
        if (f == null || !"theocracy".equals(f.governmentId())) {
            return;
        }
        if (!(manager.govOf(f) instanceof com.argutus.factions.gov.TheocracyModule theocracy)) {
            return;
        }
        Faction owner = manager.claimOwnerAt(event.getBlock().getLocation());
        if (owner == null || !owner.id().equals(f.id())) {
            return;
        }
        String key = FactionManager.chunkKey(event.getBlock().getWorld().getName(),
                event.getBlock().getChunk().getX(), event.getBlock().getChunk().getZ());
        String type = event.getBlock().getType().name();
        if (type.equalsIgnoreCase(theocracy.altarBlock())) {
            f.setAltarClaim(key);
            manager.announce(f, "&eAn altar of the faith now stands in chunk " + key + ".");
            manager.save();
        } else if (type.equalsIgnoreCase(theocracy.cursedAltarBlock())) {
            f.setCursedAltarClaim(key);
            manager.announce(f, "&5A Cursed Altar now stands in chunk " + key + ".");
            manager.save();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAltarBreak(org.bukkit.event.block.BlockBreakEvent event) {
        FactionManager manager = plugin.manager();
        String key = FactionManager.chunkKey(event.getBlock().getWorld().getName(),
                event.getBlock().getChunk().getX(), event.getBlock().getChunk().getZ());
        for (Faction f : manager.factions().values()) {
            if (!"theocracy".equals(f.governmentId())) {
                continue;
            }
            if (key.equals(f.altarClaim())) {
                f.setAltarClaim(null);
                manager.announce(f, "&cThe altar has been destroyed - altar buffs are off until it is re-placed.");
                manager.save();
            }
            if (key.equals(f.cursedAltarClaim()) && f.riteUntil() == 0) {
                // A rite in progress keeps its designated chunk even if the block is broken.
                f.setCursedAltarClaim(null);
                if (manager.isCursed(f)) {
                    manager.announce(f, "&5The Cursed Altar has been destroyed - its aura is gone until it is re-placed.");
                }
                manager.save();
            }
        }
    }

    /**
     * Warband tribute: ArgutusCore's Jobs pays mob-kill money through Vault with no
     * cross-plugin event, so we observe the killer's Vault balance delta around the
     * kill (snapshot at LOWEST, compare 3 ticks later) and route the tribute share of
     * any positive delta to the treasury ledger. Limitation: any other income landing
     * in the same 3-tick window is counted as earnings too.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onMobDeath(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null) {
            return;
        }
        FactionManager manager = plugin.manager();
        Faction f = manager.factionOf(killer.getUniqueId());
        if (f == null || !"warband".equals(f.governmentId())) {
            return;
        }
        if (!warbandTerritory(killer)) {
            return;
        }
        double before = manager.balance(killer.getUniqueId());
        UUID killerId = killer.getUniqueId();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            double after = manager.balance(killerId);
            double delta = after - before;
            if (delta <= 0) {
                return;
            }
            Faction current = manager.factionOf(killerId);
            if (current == null || !current.id().equals(f.id())) {
                return;
            }
            if (manager.govOf(current) instanceof WarbandModule warband) {
                double tribute = BountyMath.tribute(delta, warband.tributePercent());
                if (tribute > 0 && manager.withdraw(killerId, tribute)) {
                    current.treasury().deposit(tribute);
                    manager.save();
                    Player online = Bukkit.getPlayer(killerId);
                    if (online != null) {
                        manager.msg(online, "&7Tribute: " + FactionManager.money(tribute) + " to the warband treasury.");
                    }
                }
            }
        }, 3L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        FactionManager manager = plugin.manager();

        // Duel resolution (Warband leadership challenge).
        FactionManager.Duel duel = manager.duels().get(victim.getUniqueId());
        if (duel != null) {
            manager.duels().remove(duel.challenger);
            manager.duels().remove(duel.warlord);
            Faction f = manager.byId(duel.factionId);
            if (f != null && killer != null
                    && (killer.getUniqueId().equals(duel.challenger) || killer.getUniqueId().equals(duel.warlord))) {
                manager.setLeader(f, killer.getUniqueId());
                manager.announce(f, "&eThe duel is decided! " + killer.getName() + " leads the warband now.");
            } else if (f != null) {
                manager.announce(f, "&eThe leadership duel ended without a winner.");
            }
            manager.save();
            return;
        }

        if (killer == null || killer.equals(victim)) {
            return;
        }
        Faction victimFaction = manager.factionOf(victim.getUniqueId());
        Faction killerFaction = manager.factionOf(killer.getUniqueId());
        if (victimFaction == null || killerFaction == null || victimFaction.id().equals(killerFaction.id())) {
            return;
        }
        if (manager.relationBetween(killerFaction, victimFaction) != Relation.ENEMY) {
            return;
        }
        manager.noteWarAction(killerFaction, victimFaction);

        // §U1 §12.4 (fix wave A-3): invasion kill scoring — an in-window kill
        // inside the operation's named target scores DOUBLE into the op's
        // ledger (JC-19), judged load-fresh on the shared record.
        if (manager.unitaryOn()) {
            String victimChunk = FactionManager.chunkKey(victim.getWorld().getName(),
                    victim.getLocation().getBlockX() >> 4, victim.getLocation().getBlockZ() >> 4);
            new com.argutus.factions.unitary.InvasionRuntime(manager.plugin().unitary())
                    .recordKill(killerFaction.id(), victimFaction.id(), victimChunk, System.currentTimeMillis());
        }

        // Warband kill bounty: 5% of the victim's balance, floor-protected, only for a Warband killer.
        if ("warband".equals(killerFaction.governmentId())
                && manager.govOf(killerFaction) instanceof WarbandModule warband) {
            double floor = plugin.getConfig().getDouble("tax.floor", 250);
            double bounty = BountyMath.bounty(manager.balance(victim.getUniqueId()), floor, warband.bountyPercent());
            if (bounty > 0 && manager.withdraw(victim.getUniqueId(), bounty)) {
                manager.deposit(killer.getUniqueId(), bounty);
                manager.msg(killer, "&eBounty: " + FactionManager.money(bounty) + " taken from " + victim.getName() + ".");
                manager.msg(victim, "&cA warband bounty of " + FactionManager.money(bounty) + " was taken from you.");
            }
        }
    }

    /** Respawn fees + faction-home respawn (SPEC: respawn fees). Bed/anchor spawns are left alone. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent event) {
        if (event.isBedSpawn() || event.isAnchorSpawn()) {
            return;
        }
        Player player = event.getPlayer();
        FactionManager manager = plugin.manager();
        Faction f = manager.factionOf(player.getUniqueId());
        if (f != null && f.hasHome()) {
            World world = Bukkit.getWorld(f.homeWorld());
            if (world != null) {
                event.setRespawnLocation(new Location(world, f.homeX(), f.homeY(), f.homeZ(), f.homeYaw(), f.homePitch()));
                GovernmentModule gov = manager.govOf(f);
                double fee = gov != null && gov.respawnFree()
                        ? 0 : plugin.getConfig().getDouble("respawn.faction-home-fee", 25);
                chargeFee(manager, player, fee, f);
                // Cursed Theocracy: hellfire rebirth - 30s of Fire Resistance after a home respawn.
                if (manager.isCursed(f)) {
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (player.isOnline()) {
                            player.addPotionEffect(new org.bukkit.potion.PotionEffect(
                                    org.bukkit.potion.PotionEffectType.FIRE_RESISTANCE, 600, 0));
                            manager.msg(player, "&5Hellfire rebirth: the flames cannot touch you for 30s.");
                        }
                    }, 1L);
                }
                return;
            }
        }
        if (f == null) {
            // 1.6.19: the factionless fee goes to the host jurisdiction
            // (claim owner at the respawn point), else the nearest
            // faction home in the world; no faction at all = no charge.
            chargeFee(manager, player, plugin.getConfig().getDouble("respawn.factionless-fee", 50),
                    hostJurisdiction(manager, event.getRespawnLocation()));
        }
    }

    /** Host jurisdiction for a factionless respawn: claim owner at the
     *  point, else nearest faction home in the same world, else null. */
    private com.argutus.factions.model.Faction hostJurisdiction(FactionManager manager,
                                                                org.bukkit.Location loc) {
        if (loc == null || loc.getWorld() == null) {
            return null;
        }
        com.argutus.factions.model.Faction owner = manager.claimOwnerAt(loc);
        if (owner != null) {
            return owner;
        }
        com.argutus.factions.model.Faction nearest = null;
        double best = Double.MAX_VALUE;
        for (com.argutus.factions.model.Faction candidate : manager.factions().values()) {
            if (!candidate.hasHome() || !loc.getWorld().getName().equals(candidate.homeWorld())) {
                continue;
            }
            double dx = candidate.homeX() - loc.getX();
            double dz = candidate.homeZ() - loc.getZ();
            double dist = dx * dx + dz * dz;
            if (dist < best) {
                best = dist;
                nearest = candidate;
            }
        }
        return nearest;
    }

    private void chargeFee(FactionManager manager, Player player, double fee,
                           com.argutus.factions.model.Faction home) {
        if (fee <= 0 || home == null) {
            // 1.6.19: no recipient jurisdiction = no charge (a failed
            // credit refunds by never debiting), never burned.
            return;
        }
        double charge = Math.min(fee, manager.balance(player.getUniqueId()));
        if (charge > 0 && manager.withdraw(player.getUniqueId(), charge)) {
            // No burned money (Tyler 2026-12-11): home-respawn fee to
            // the own treasury; factionless fee to the host/nearest
            // jurisdiction treasury (1.6.19).
            home.treasury().deposit(charge);
            manager.save();
            manager.msg(player, "&7Respawn fee: " + FactionManager.money(charge)
                    + " (to " + home.name() + " treasury).");
        }
    }
}

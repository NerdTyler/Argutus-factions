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
        FactionManager manager = plugin.manager();
        Faction f = manager.factionOf(event.getPlayer().getUniqueId());
        if (f != null && f.leader().equals(event.getPlayer().getUniqueId())) {
            f.setRegencyAnnounced(false); // ruler is back; Regency (if any) is over
            manager.save();
        }
    }

    /** Republic: +10% XP in own land. NOTE: applied to VANILLA XP - ArgutusCore owns skills XP and exposes no hook. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExp(PlayerExpChangeEvent event) {
        if (event.getAmount() <= 0) {
            return;
        }
        FactionManager manager = plugin.manager();
        Faction f = manager.factionOf(event.getPlayer().getUniqueId());
        if (f == null || !"republic".equals(f.governmentId()) || !manager.buffsActive(f)) {
            return;
        }
        Faction owner = manager.claimOwnerAt(event.getPlayer().getLocation());
        if (owner == null || !owner.id().equals(f.id())) {
            return;
        }
        if (manager.govOf(f) instanceof RepublicModule republic) {
            event.setAmount((int) Math.round(event.getAmount() * (1.0 + republic.xpBonus())));
        }
    }

    /** Warband: +10% melee damage in enemy/neutral territory. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMelee(EntityDamageByEntityEvent event) {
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
        Player temp = null;
        if (event.getEntity() instanceof Player p) {
            temp = p;
        }
        Location loc = temp != null ? temp.getLocation() : event.getEntity().getLocation();
        Faction owner = manager.claimOwnerAt(loc);
        boolean qualifies = owner == null
                || (!owner.id().equals(f.id()) && manager.relationBetween(f, owner) != Relation.ALLY);
        if (!qualifies) {
            return;
        }
        if (manager.govOf(f) instanceof WarbandModule warband) {
            event.setDamage(event.getDamage() * (1.0 + warband.meleeBonus()));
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
                chargeFee(manager, player, fee);
                return;
            }
        }
        if (f == null) {
            chargeFee(manager, player, plugin.getConfig().getDouble("respawn.factionless-fee", 50));
        }
    }

    private void chargeFee(FactionManager manager, Player player, double fee) {
        if (fee <= 0) {
            return;
        }
        double charge = Math.min(fee, manager.balance(player.getUniqueId()));
        if (charge > 0 && manager.withdraw(player.getUniqueId(), charge)) {
            manager.msg(player, "&7Respawn fee: " + FactionManager.money(charge) + ".");
        }
    }
}

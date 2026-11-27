package com.argutus.factions.listener;

import com.argutus.factions.ArgutusFactions;
import com.argutus.factions.FactionManager;
import com.argutus.factions.model.Faction;
import com.argutus.factions.model.Relation;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.projectiles.ProjectileSource;

/** Claim protection: building, containers/doors, explosions, and PvP rules inside claims. */
public final class ProtectionListener implements Listener {

    private final ArgutusFactions plugin;

    public ProtectionListener(ArgutusFactions plugin) {
        this.plugin = plugin;
    }

    private boolean canBuild(Player player, Block block) {
        FactionManager manager = plugin.manager();
        Faction owner = manager.claimOwnerAt(block.getLocation());
        if (owner == null) {
            return true;
        }
        if (manager.bypass().contains(player.getUniqueId())) {
            return true;
        }
        Faction mine = manager.factionOf(player.getUniqueId());
        if (mine != null && mine.id().equals(owner.id())) {
            return true;
        }
        // Phase 4 raiding: during a declared war, enemies may break/place in each other's claims.
        if (mine != null && plugin.getConfig().getBoolean("raiding.break-in-enemy-claims", true)
                && manager.relationBetween(mine, owner) == Relation.ENEMY) {
            return true;
        }
        return false;
    }

    /** Collective shared chests: containers in Collective land are faction-accessible (config toggle). */
    private boolean canOpenContainer(Player player, Block block) {
        FactionManager manager = plugin.manager();
        Faction owner = manager.claimOwnerAt(block.getLocation());
        if (owner == null) {
            return true;
        }
        if (!"collective".equals(owner.governmentId())) {
            return false;
        }
        if (!plugin.getConfig().getBoolean("collective.shared-chests", true)) {
            return false;
        }
        Faction mine = manager.factionOf(player.getUniqueId());
        return mine != null && mine.id().equals(owner.id());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (!canBuild(event.getPlayer(), event.getBlock())) {
            event.setCancelled(true);
            plugin.manager().msg(event.getPlayer(), "&cThis land is claimed.");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!canBuild(event.getPlayer(), event.getBlock())) {
            event.setCancelled(true);
            plugin.manager().msg(event.getPlayer(), "&cThis land is claimed.");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (block == null) {
            return;
        }
        boolean guarded = block.getState() instanceof Container
                || Tag.DOORS.isTagged(block.getType())
                || Tag.TRAPDOORS.isTagged(block.getType())
                || block.getType() == Material.OAK_FENCE_GATE
                || block.getType().name().endsWith("_FENCE_GATE");
        if (!guarded) {
            return;
        }
        if (block.getState() instanceof Container && canOpenContainer(event.getPlayer(), block)) {
            return; // Collective: your stuff is everyone's stuff
        }
        if (!canBuild(event.getPlayer(), block)) {
            event.setCancelled(true);
            plugin.manager().msg(event.getPlayer(), "&cThis land is claimed.");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        if (!plugin.getConfig().getBoolean("protection.explosions-damage-claims", false)) {
            event.blockList().removeIf(b -> plugin.manager().claimOwnerAt(b.getLocation()) != null);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        if (!plugin.getConfig().getBoolean("protection.explosions-damage-claims", false)) {
            event.blockList().removeIf(b -> plugin.manager().claimOwnerAt(b.getLocation()) != null);
        }
    }

    /** PvP inside a claim: config "enemy-only" (default) - only enemies of the owner (or the owner) may fight there. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClaimPvp(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        Player attacker = null;
        if (event.getDamager() instanceof Player p) {
            attacker = p;
        } else if (event.getDamager() instanceof org.bukkit.entity.Projectile projectile
                && projectile.getShooter() instanceof Player shooter) {
            attacker = shooter;
        }
        if (attacker == null || attacker.equals(victim)) {
            return;
        }
        String rule = plugin.getConfig().getString("protection.pvp-in-claims", "enemy-only");
        if ("always".equalsIgnoreCase(rule)) {
            return;
        }
        FactionManager manager = plugin.manager();
        Faction owner = manager.claimOwnerAt(victim.getLocation());
        if (owner == null) {
            return; // wilderness is free
        }
        if ("never".equalsIgnoreCase(rule)) {
            event.setCancelled(true);
            return;
        }
        // enemy-only
        Faction attackerFaction = manager.factionOf(attacker.getUniqueId());
        if (attackerFaction != null && attackerFaction.id().equals(owner.id())) {
            return; // owner's own people may fight in their land
        }
        if (attackerFaction != null && manager.relationBetween(attackerFaction, owner) == Relation.ENEMY) {
            return; // declared enemies may fight in the owner's land
        }
        event.setCancelled(true);
    }
}

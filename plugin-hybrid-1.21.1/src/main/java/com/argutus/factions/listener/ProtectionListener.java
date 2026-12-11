package com.argutus.factions.listener;

import com.argutus.factions.ArgutusFactions;
import com.argutus.factions.FactionManager;
import com.argutus.factions.model.Faction;
import com.argutus.factions.logic.TrustAccess;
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

    // v1.6.17: open-invasion pair cache for the group-trust war override.
    // allOpenOps() reads the shared store fresh, so it is consulted only on
    // the group-trust path and cached briefly; an invasion sits inside a
    // live war, so the ENEMY/warData checks already cover the normal case -
    // this catches an op still open after relations were reset by hand.
    private volatile long invasionCacheAt;
    private volatile java.util.Set<String> invasionPairs = java.util.Set.of();

    public ProtectionListener(ArgutusFactions plugin) {
        this.plugin = plugin;
    }

    private boolean invasionOpenBetween(java.util.UUID a, java.util.UUID b) {
        var runtime = plugin.invasionRuntime();
        if (runtime == null) {
            return false;
        }
        long now = System.currentTimeMillis();
        if (now - invasionCacheAt > 30_000L) {
            java.util.Set<String> pairs = new java.util.HashSet<>();
            try {
                for (var op : runtime.allOpenOps()) {
                    pairs.add(FactionManager.pairKey(op.attackerId, op.defenderId));
                }
            } catch (RuntimeException ignored) {
                // fail to the relation/war checks alone
            }
            invasionPairs = pairs;
            invasionCacheAt = now;
        }
        return invasionPairs.contains(FactionManager.pairKey(a, b));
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
        // v1.6.16 TRUST: a player the claim-owning faction trusts may build/open
        // here, member or not - even a member of an enemy faction (trust is the
        // owner's grant, by player; see logic.TrustAccess for the scope pin).
        if (TrustAccess.canAccess(owner.trustedPlayers(), player.getUniqueId(), false)) {
            return true;
        }
        // v1.6.17 GROUP TRUST: members of a trusted faction / employees of a
        // trusted company get the same access, read live from membership -
        // but WAR OVERRIDES (Tyler's ruling): enemy relation or active
        // war/invasion between the visitor's faction and the owner suspends
        // group trust on both paths. Per-player trust above is untouched.
        if (!owner.trustedFactions().isEmpty() || !owner.trustedCompanies().isEmpty()) {
            boolean viaFaction = mine != null && owner.trustedFactions().contains(mine.id());
            boolean viaCompany = manager.companiesHook()
                    .isMemberOfAny(owner.trustedCompanies(), player.getUniqueId());
            if (viaFaction || viaCompany) {
                boolean warSuspended = mine != null
                        && (manager.relationBetween(mine, owner) == Relation.ENEMY
                        || manager.warData(mine, owner) != null
                        || invasionOpenBetween(mine.id(), owner.id()));
                if (TrustAccess.groupCanAccess(viaFaction, viaCompany, warSuspended)) {
                    return true;
                }
            }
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

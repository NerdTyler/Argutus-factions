package com.argutus.factions.listener;

import com.argutus.factions.ArgutusFactions;
import com.argutus.factions.FactionManager;
import com.argutus.factions.hook.CompaniesHook;
import com.argutus.factions.logic.TerritoryLogic;
import com.argutus.factions.model.Faction;
import com.argutus.factions.store.TerritoryAlertStore;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Territory alerts (1.6.13, Tyler's order 2026-12-03): when a player
 * crosses a claim boundary — the territory of the chunk under them
 * changes — they personally get an action-bar line naming the owner
 * entered or left ("Entered Argutus territory", "Left MecCorp land").
 * Nobody else sees it. Only owner CHANGES notify: movement inside one
 * claim is silent, and joining or respawning seeds the tracked
 * territory silently (a login is not a border crossing).
 *
 * Territory is two levels (see TerritoryLogic): the faction owning the
 * chunk (native here) and the company claiming it (read through the
 * existing CompaniesHook). The per-player toggle lives in
 * TerritoryAlertStore (/f territory on|off, default on); the master
 * switch is config `territory-alerts.enabled` (default true, carried
 * by code when the live config predates the section). Players only —
 * NPC citizens are not Bukkit players and never reach this listener.
 */
public final class TerritoryListener implements Listener {

    /** The second line of a two-line crossing (leave + enter) follows after the first has had its moment. */
    static final long SECOND_LINE_DELAY_TICKS = 50L;

    private final ArgutusFactions plugin;
    private final TerritoryAlertStore store;
    private final Map<UUID, TerritoryLogic.Territory> current = new ConcurrentHashMap<>();
    private final Map<UUID, Long> generations = new ConcurrentHashMap<>();

    public TerritoryListener(ArgutusFactions plugin, TerritoryAlertStore store) {
        this.plugin = plugin;
        this.store = store;
    }

    /** The two-level territory of the chunk at this location. */
    public TerritoryLogic.Territory territoryAt(Location loc) {
        Faction f = plugin.manager().claimOwnerAt(loc);
        TerritoryLogic.Owner faction = f == null
                ? TerritoryLogic.Owner.NONE
                : new TerritoryLogic.Owner(f.id(), f.name());
        CompaniesHook.CompanyClaimInfo co = plugin.manager().companiesHook().companyClaimAt(
                FactionManager.chunkKey(loc.getWorld().getName(), loc.getBlockX() >> 4, loc.getBlockZ() >> 4));
        TerritoryLogic.Owner company = co == null
                ? TerritoryLogic.Owner.NONE
                : new TerritoryLogic.Owner(co.id(), co.name());
        return new TerritoryLogic.Territory(faction, company);
    }

    private boolean alertsEnabled(Player player) {
        return plugin.getConfig().getBoolean("territory-alerts.enabled", true)
                && store.alertsOn(player.getUniqueId());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        current.put(player.getUniqueId(), territoryAt(player.getLocation()));
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        // Waking up somewhere is not crossing a border on foot: re-seed silently.
        current.put(event.getPlayer().getUniqueId(), territoryAt(event.getRespawnLocation()));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        current.remove(event.getPlayer().getUniqueId());
        generations.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        // Same chunk (incl. pure head movement): nothing can have changed.
        if (from.getWorld() == to.getWorld()
                && (from.getBlockX() >> 4) == (to.getBlockX() >> 4)
                && (from.getBlockZ() >> 4) == (to.getBlockZ() >> 4)) {
            return;
        }
        Player player = event.getPlayer();
        TerritoryLogic.Territory now = territoryAt(to);
        TerritoryLogic.Territory previous = current.get(player.getUniqueId());
        if (previous == null) {
            // First sighting (e.g. the plugin reloaded under an online
            // player): seed from the FROM side so the crossing that
            // brought them here is not announced retroactively.
            previous = territoryAt(from);
        }
        current.put(player.getUniqueId(), now);
        if (TerritoryLogic.sameTerritory(previous, now) || !alertsEnabled(player)) {
            return;
        }
        sendLines(player, TerritoryLogic.transition(previous, now));
    }

    private void sendLines(Player player, List<String> lines) {
        if (lines.isEmpty()) {
            return;
        }
        long generation = generations.merge(player.getUniqueId(), 1L, Long::sum);
        sendActionBar(player, lines.get(0));
        if (lines.size() > 1) {
            String second = lines.get(1);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                // A newer crossing supersedes a still-queued second line.
                Long now = generations.get(player.getUniqueId());
                if (player.isOnline() && now != null && now == generation) {
                    sendActionBar(player, second);
                }
            }, SECOND_LINE_DELAY_TICKS);
        }
    }

    private void sendActionBar(Player player, String legacyCoded) {
        player.sendActionBar(LegacyComponentSerializer.legacyAmpersand().deserialize(legacyCoded));
    }
}

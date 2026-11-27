package com.argutus.factions.listener;

import com.argutus.factions.ArgutusFactions;
import com.argutus.factions.FactionManager;
import com.argutus.factions.model.Faction;
import com.argutus.factions.model.Relation;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Chat modes. PUBLIC with a faction uses the plain bracket format the MC Bridge
 * already parses:  [FactionName] PlayerName >> message
 * FACTION and ALLY modes are private and never reach the global log.
 */
public final class ChatListener implements Listener {

    private final ArgutusFactions plugin;

    public ChatListener(ArgutusFactions plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        FactionManager manager = plugin.manager();
        // v1.4.0: chatting counts as leader activity (field write only; saves are periodic).
        manager.touchLeaderActivity(player.getUniqueId());
        FactionManager.ChatMode mode = manager.chatModes().getOrDefault(player.getUniqueId(), FactionManager.ChatMode.PUBLIC);
        if (mode == FactionManager.ChatMode.PUBLIC) {
            Faction f = manager.factionOf(player.getUniqueId());
            if (f == null) {
                return; // vanilla format for the factionless
            }
            event.setCancelled(true);
            String text = PlainTextComponentSerializer.plainText().serialize(event.message());
            String line = "[" + f.name() + "] " + player.getName() + " » " + text;
            Bukkit.getScheduler().runTask(plugin, () -> Bukkit.broadcastMessage(line));
            return;
        }

        event.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(event.message());
        Faction f = manager.factionOf(player.getUniqueId());
        if (f == null) {
            manager.chatModes().remove(player.getUniqueId());
            return;
        }
        Set<UUID> recipients = new HashSet<>(f.members().keySet());
        String prefix;
        if (mode == FactionManager.ChatMode.ALLY) {
            prefix = "&b[A] &f[" + f.name() + "] " + player.getName() + ": ";
            for (Faction other : manager.factions().values()) {
                if (manager.relationBetween(f, other) == Relation.ALLY) {
                    recipients.addAll(other.members().keySet());
                }
            }
        } else {
            prefix = "&a[F] &f" + player.getName() + ": ";
        }
        String line = FactionManager.color(prefix + text);
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (UUID recipient : recipients) {
                Player p = Bukkit.getPlayer(recipient);
                if (p != null) {
                    p.sendMessage(line);
                }
            }
            plugin.getLogger().info("[faction-chat:" + f.name() + "] " + player.getName() + ": " + text);
        });
    }
}

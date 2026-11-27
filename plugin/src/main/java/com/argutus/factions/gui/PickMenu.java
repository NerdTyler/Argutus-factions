package com.argutus.factions.gui;

import com.argutus.factions.ArgutusFactions;
import com.argutus.factions.FactionManager;
import com.argutus.factions.gov.GovernmentModule;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Informed pick menu at faction creation (SPEC pattern, same as ArgutusRaces):
 * government list -> full pros/cons detail with confirm -> title pick -> created.
 * The 8 future governments show as locked "later phase" entries.
 */
public final class PickMenu implements Listener {

    private enum Stage { GOV_LIST, GOV_DETAIL, TITLE_LIST }

    private static final class Holder implements InventoryHolder {
        final Stage stage;
        final String govId;

        Holder(Stage stage, String govId) {
            this.stage = stage;
            this.govId = govId;
        }

        @Override public Inventory getInventory() { return null; }
    }

    private static final class Pending {
        final String name;
        String govId;

        Pending(String name) {
            this.name = name;
        }
    }

    private final ArgutusFactions plugin;
    private final Map<UUID, Pending> pending = new HashMap<>();

    public PickMenu(ArgutusFactions plugin) {
        this.plugin = plugin;
    }

    public void begin(Player player, String factionName) {
        pending.put(player.getUniqueId(), new Pending(factionName));
        openGovList(player);
    }

    private ItemStack item(Material material, String name, List<String> lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(FactionManager.color(name));
            List<String> colored = new ArrayList<>();
            for (String line : lore) {
                colored.add(FactionManager.color("&7" + line));
            }
            meta.setLore(colored);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private void openGovList(Player player) {
        Inventory inv = Bukkit.createInventory(new Holder(Stage.GOV_LIST, null), 36,
                FactionManager.color("&6Choose your government"));
        int slot = 0;
        for (GovernmentModule gov : plugin.manager().govs().all()) {
            inv.setItem(slot++, item(Material.WRITABLE_BOOK, "&e" + gov.display(),
                    List.of("Tax default: " + Math.round(gov.defaultTaxRate() * 100) + "%",
                            "Click for the full rundown before you commit.")));
        }
        for (String future : plugin.getConfig().getStringList("future-governments")) {
            if (slot >= 36) {
                break;
            }
            inv.setItem(slot++, item(Material.GRAY_DYE, "&8" + future, List.of("Not available yet.")));
        }
        player.openInventory(inv);
    }

    private void openGovDetail(Player player, GovernmentModule gov) {
        Inventory inv = Bukkit.createInventory(new Holder(Stage.GOV_DETAIL, gov.id()), 27,
                FactionManager.color("&6" + gov.display()));
        inv.setItem(4, item(Material.PAPER, "&e" + gov.display(), gov.menuLines()));
        inv.setItem(11, item(Material.LIME_WOOL, "&aCONFIRM " + gov.display(),
                List.of("This is your government. Choose a title next.")));
        inv.setItem(15, item(Material.RED_WOOL, "&cBack", List.of("See the other governments.")));
        player.openInventory(inv);
    }

    private void openTitleList(Player player, GovernmentModule gov) {
        Inventory inv = Bukkit.createInventory(new Holder(Stage.TITLE_LIST, gov.id()), 27,
                FactionManager.color("&6Choose your title"));
        int slot = 0;
        for (String title : gov.titles()) {
            inv.setItem(slot++, item(Material.NAME_TAG, "&e" + title,
                    List.of("Your faction will be styled a " + title + ".")));
        }
        player.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof Holder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        FactionManager manager = plugin.manager();
        Pending p = pending.get(player.getUniqueId());
        if (p == null) {
            player.closeInventory();
            return;
        }
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType() == Material.AIR) {
            return;
        }
        String display = clicked.getItemMeta() == null ? "" : clicked.getItemMeta().getDisplayName();

        switch (holder.stage) {
            case GOV_LIST -> {
                for (GovernmentModule gov : manager.govs().all()) {
                    if (display.contains(gov.display())) {
                        p.govId = gov.id();
                        openGovDetail(player, gov);
                        return;
                    }
                }
            }
            case GOV_DETAIL -> {
                GovernmentModule gov = manager.govs().get(holder.govId);
                if (gov == null) {
                    openGovList(player);
                    return;
                }
                if (clicked.getType() == Material.LIME_WOOL) {
                    openTitleList(player, gov);
                } else if (clicked.getType() == Material.RED_WOOL) {
                    openGovList(player);
                }
            }
            case TITLE_LIST -> {
                GovernmentModule gov = manager.govs().get(holder.govId);
                if (gov == null) {
                    pending.remove(player.getUniqueId());
                    player.closeInventory();
                    return;
                }
                String title = org.bukkit.ChatColor.stripColor(display);
                pending.remove(player.getUniqueId());
                player.closeInventory();
                if (manager.factionOf(player.getUniqueId()) != null) {
                    manager.msg(player, "&cYou are already in a faction.");
                    return;
                }
                if (manager.byName(p.name) != null) {
                    manager.msg(player, "&cThat faction name is taken.");
                    return;
                }
                var faction = manager.createFaction(p.name, gov.id(), title, player);
                manager.msg(player, "&aFaction created: &f" + faction.name() + " &7- a " + title
                        + " under a " + gov.display() + ". Your home chunk is claimed (free).");
                Bukkit.broadcastMessage(FactionManager.color("&6[F] &fA new faction rises: &e"
                        + faction.name() + " &7(" + title + ", " + gov.display() + ")"));
            }
        }
    }
}

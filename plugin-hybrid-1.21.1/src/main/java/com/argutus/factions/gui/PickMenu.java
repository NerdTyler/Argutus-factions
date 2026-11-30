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
import org.bukkit.event.player.PlayerQuitEvent;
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
 * government list -> full pros/cons detail with confirm -> title pick ->
 * founding confirm -> doctrine pick (free at creation) -> created.
 * All 11 governments are live.
 *
 * v1.6.8 (GUI-flow): the title pick used to CREATE the faction on the
 * click - the wizard's point of no return was a plain list click with
 * no Back and no confirm. The title now leads to a TITLE_CONFIRM screen
 * that restates name/government/title, and only its CONFIRM founds.
 * Every stage also carries an explicit Cancel/Abandon item (ESC used
 * to be the only way out, with nothing saying abandoning is safe).
 */
public final class PickMenu implements Listener {

    private enum Stage { GOV_LIST, GOV_DETAIL, TITLE_LIST, TITLE_CONFIRM, DOCTRINE_LIST }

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
        String title;
        java.util.UUID factionId;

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

    /** The wizard's way out, on every stage: abandoning creates nothing. */
    private ItemStack cancelItem() {
        return item(Material.BARRIER, "&cCancel",
                List.of("Abandon the founding - nothing is created",
                        "and no name is reserved."));
    }

    private void openGovList(Player player) {
        Inventory inv = Bukkit.createInventory(new Holder(Stage.GOV_LIST, null), 36,
                FactionManager.color("&6Choose your government"));
        int slot = 0;
        for (GovernmentModule gov : plugin.manager().govs().all()) {
            if (slot >= 35) {
                break;
            }
            inv.setItem(slot++, item(Material.WRITABLE_BOOK, "&e" + gov.display(),
                    List.of("Tax default: " + Math.round(gov.defaultTaxRate() * 100) + "%",
                            "Click for the full rundown before you commit.")));
        }
        inv.setItem(35, cancelItem());
        player.openInventory(inv);
    }

    private void openDoctrineList(Player player) {
        Inventory inv = Bukkit.createInventory(new Holder(Stage.DOCTRINE_LIST, null), 27,
                FactionManager.color("&6Choose your doctrine (free at founding)"));
        int slot = 0;
        for (com.argutus.factions.model.Doctrine doctrine : com.argutus.factions.model.Doctrine.values()) {
            if (slot >= 26) {
                break;
            }
            inv.setItem(slot++, item(Material.BOOK, "&e" + doctrine.display(), doctrine.menuLines()));
        }
        // The faction EXISTS by this stage - this is a skip, not a cancel:
        // found without a doctrine and set one later at the normal price.
        inv.setItem(26, item(Material.BARRIER, "&eSkip doctrine",
                List.of("Found without a doctrine - set one later",
                        "with /f doctrine (the normal change cost).")));
        player.openInventory(inv);
    }

    private void openGovDetail(Player player, GovernmentModule gov) {
        Inventory inv = Bukkit.createInventory(new Holder(Stage.GOV_DETAIL, gov.id()), 27,
                FactionManager.color("&6" + gov.display()));
        inv.setItem(4, item(Material.PAPER, "&e" + gov.display(), gov.menuLines()));
        inv.setItem(11, item(Material.LIME_WOOL, "&aCONFIRM " + gov.display(),
                List.of("This is your government. Choose a title next -",
                        "you confirm the founding itself after the title.")));
        inv.setItem(15, item(Material.RED_WOOL, "&cBack", List.of("See the other governments.")));
        inv.setItem(26, cancelItem());
        player.openInventory(inv);
    }

    private void openTitleList(Player player, GovernmentModule gov) {
        Inventory inv = Bukkit.createInventory(new Holder(Stage.TITLE_LIST, gov.id()), 27,
                FactionManager.color("&6Choose your title"));
        int slot = 0;
        for (String title : gov.titles()) {
            if (slot >= 18) {
                break;
            }
            inv.setItem(slot++, item(Material.NAME_TAG, "&e" + title,
                    List.of("Your faction will be styled a " + title + ".",
                            "Click: review the founding before it happens.")));
        }
        inv.setItem(18, item(Material.RED_WOOL, "&cBack",
                List.of("Back to the " + gov.display() + " rundown.")));
        inv.setItem(26, cancelItem());
        player.openInventory(inv);
    }

    /**
     * v1.6.8: the founding confirm - the wizard's point of no return is
     * now a labelled CONFIRM that restates name, government and title.
     * Only this screen's CONFIRM calls createFaction.
     */
    private void openTitleConfirm(Player player, GovernmentModule gov, Pending p) {
        Inventory inv = Bukkit.createInventory(new Holder(Stage.TITLE_CONFIRM, gov.id()), 27,
                FactionManager.color("&6Found " + p.name + "?"));
        inv.setItem(4, item(Material.PAPER, "&eFound " + p.name + "?",
                List.of("Government: " + gov.display(),
                        "Title: " + p.title + " - styled a " + p.title + ".",
                        "Your home chunk is claimed (free).",
                        "This is the point of no return: CONFIRM creates the faction.")));
        inv.setItem(11, item(Material.LIME_WOOL, "&aCONFIRM - found " + p.name,
                List.of("Create the faction now.")));
        inv.setItem(15, item(Material.RED_WOOL, "&cBack", List.of("Pick a different title.")));
        inv.setItem(26, cancelItem());
        player.openInventory(inv);
    }

    /** v1.6.10 (flow-train audit NEW-3): the founding wizard's staged picks die with the session. */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pending.remove(event.getPlayer().getUniqueId());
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

        // v1.6.8: the explicit way out, on every stage. At DOCTRINE_LIST
        // the faction already exists, so the item skips the doctrine; at
        // every earlier stage it abandons the founding, creating nothing.
        if (clicked.getType() == Material.BARRIER) {
            pending.remove(player.getUniqueId());
            player.closeInventory();
            if (holder.stage == Stage.DOCTRINE_LIST) {
                manager.msg(player, "&eFounded without a doctrine - set one later with /f doctrine.");
            } else {
                manager.msg(player, "&eFounding abandoned - nothing was created"
                        + " and the name " + p.name + " was not reserved.");
            }
            return;
        }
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
                if (clicked.getType() == Material.RED_WOOL) {
                    openGovDetail(player, gov);
                    return;
                }
                if (clicked.getType() != Material.NAME_TAG) {
                    return;
                }
                String title = org.bukkit.ChatColor.stripColor(display);
                if (manager.factionOf(player.getUniqueId()) != null) {
                    pending.remove(player.getUniqueId());
                    player.closeInventory();
                    manager.msg(player, "&cYou are already in a faction.");
                    return;
                }
                if (manager.byName(p.name) != null) {
                    pending.remove(player.getUniqueId());
                    player.closeInventory();
                    manager.msg(player, "&cThat faction name is taken.");
                    return;
                }
                // v1.6.8: the title click no longer creates - it stages the
                // title and opens the founding confirm screen.
                p.title = title;
                openTitleConfirm(player, gov, p);
            }
            case TITLE_CONFIRM -> {
                GovernmentModule gov = manager.govs().get(holder.govId);
                if (gov == null) {
                    pending.remove(player.getUniqueId());
                    player.closeInventory();
                    return;
                }
                if (clicked.getType() == Material.RED_WOOL) {
                    openTitleList(player, gov);
                    return;
                }
                if (clicked.getType() != Material.LIME_WOOL || p.title == null) {
                    return;
                }
                // Re-checked at the point of no return (the player may
                // have lingered on the confirm screen).
                if (manager.factionOf(player.getUniqueId()) != null) {
                    pending.remove(player.getUniqueId());
                    player.closeInventory();
                    manager.msg(player, "&cYou are already in a faction.");
                    return;
                }
                if (manager.byName(p.name) != null) {
                    pending.remove(player.getUniqueId());
                    player.closeInventory();
                    manager.msg(player, "&cThat faction name is taken.");
                    return;
                }
                var faction = manager.createFaction(p.name, gov.id(), p.title, player);
                p.factionId = faction.id();
                manager.msg(player, "&aFaction created: &f" + faction.name() + " &7- a " + p.title
                        + " under a " + gov.display() + ". Your home chunk is claimed (free). "
                        + "Now pick your doctrine.");
                Bukkit.broadcastMessage(FactionManager.color("&6[F] &fA new faction rises: &e"
                        + faction.name() + " &7(" + p.title + ", " + gov.display() + ")"));
                openDoctrineList(player);
            }
            case DOCTRINE_LIST -> {
                var faction = manager.byId(p.factionId);
                pending.remove(player.getUniqueId());
                player.closeInventory();
                if (faction == null) {
                    return;
                }
                for (com.argutus.factions.model.Doctrine doctrine : com.argutus.factions.model.Doctrine.values()) {
                    if (display.contains(doctrine.display())) {
                        faction.setDoctrineId(doctrine.id());
                        manager.save();
                        manager.msg(player, "&aDoctrine: &f" + doctrine.display()
                                + " &7- change later with /f doctrine (250, 7d cooldown).");
                        return;
                    }
                }
            }
        }
    }
}

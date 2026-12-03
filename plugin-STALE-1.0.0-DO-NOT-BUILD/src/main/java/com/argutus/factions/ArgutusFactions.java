package com.argutus.factions;

import com.argutus.factions.command.FCommand;
import com.argutus.factions.gov.GovRegistry;
import com.argutus.factions.gui.PickMenu;
import com.argutus.factions.listener.ChatListener;
import com.argutus.factions.listener.MechanicsListener;
import com.argutus.factions.listener.ProtectionListener;
import com.argutus.factions.model.Faction;
import com.argutus.factions.model.Vote;
import com.argutus.factions.store.FactionStore;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;

/**
 * ArgutusFactions Phase 1: core factions + Monarchy / Republic / Warband.
 * Later governments, coups, espionage, doctrines and composition are Phase 2/3
 * and intentionally NOT implemented here (governments are pluggable modules).
 */
public final class ArgutusFactions extends JavaPlugin {

    private FactionManager manager;
    private PickMenu pickMenu;
    private final org.bukkit.NamespacedKey luckKey =
            new org.bukkit.NamespacedKey("argutusfactions", "republic_luck");

    @Override
    public void onEnable() {
        saveDefaultConfig();

        Economy economy = null;
        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp != null) {
            economy = rsp.getProvider();
        }
        if (economy == null) {
            getLogger().severe("Vault economy provider not found - ArgutusFactions cannot run money systems. Disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        getLogger().info("Vault economy hooked: " + economy.getName());

        GovRegistry govs = new GovRegistry(getConfig());
        FactionStore store = new FactionStore(new File(getDataFolder(), "factions.yml"));
        manager = new FactionManager(this, govs, store);
        manager.setEconomy(economy);
        manager.load();
        getLogger().info("Loaded " + manager.factions().size() + " faction(s).");

        pickMenu = new PickMenu(this);
        getServer().getPluginManager().registerEvents(pickMenu, this);
        getServer().getPluginManager().registerEvents(new ProtectionListener(this), this);
        getServer().getPluginManager().registerEvents(new ChatListener(this), this);
        getServer().getPluginManager().registerEvents(new MechanicsListener(this), this);

        FCommand command = new FCommand(this);
        if (getCommand("f") != null) {
            getCommand("f").setExecutor(command);
            getCommand("f").setTabCompleter(command);
        }
        if (getCommand("faction") != null) {
            getCommand("faction").setExecutor(command);
            getCommand("faction").setTabCompleter(command);
        }

        // Minute tick: schedule checks (upkeep/tax in Detroit time), vote resolution, luck sync, duel expiry.
        Bukkit.getScheduler().runTaskTimer(this, this::minuteTick, 1200L, 1200L);
        // Safety save every 10 minutes.
        Bukkit.getScheduler().runTaskTimer(this, () -> manager.save(), 12000L, 12000L);

        getLogger().info("ArgutusFactions enabled: Phase 1 governments monarchy, republic, warband.");
    }

    @Override
    public void onDisable() {
        if (manager != null) {
            manager.save();
        }
    }

    public FactionManager manager() {
        return manager;
    }

    public PickMenu pickMenu() {
        return pickMenu;
    }

    private void minuteTick() {
        ZoneId zone = ZoneId.of(getConfig().getString("timezone", "America/Detroit"));
        ZonedDateTime now = ZonedDateTime.now(zone);
        LocalTime upkeepTime = LocalTime.parse(getConfig().getString("upkeep-time", "04:00"));
        String today = LocalDate.now(zone).toString();

        if (!now.toLocalTime().isBefore(upkeepTime) && !today.equals(manager.lastUpkeepDate())) {
            manager.setLastUpkeepDate(today);
            getLogger().info("Running daily upkeep + balance snapshots.");
            manager.runDailyUpkeep();
        }
        boolean taxDay = now.getDayOfWeek().name().equalsIgnoreCase(getConfig().getString("tax-day", "SUNDAY"));
        LocalTime taxTime = LocalTime.parse(getConfig().getString("tax-time", "04:00"));
        if (taxDay && !now.toLocalTime().isBefore(taxTime) && !today.equals(manager.lastTaxDate())) {
            manager.setLastTaxDate(today);
            getLogger().info("Running weekly tax collection.");
            manager.runWeeklyTax();
        }

        // Vote resolution (expired votes).
        for (Vote v : new ArrayList<>(manager.votes())) {
            if (!v.resolved() && v.expired(System.currentTimeMillis())) {
                manager.resolveVote(v);
            }
        }
        // Duel expiry.
        long nowMs = System.currentTimeMillis();
        var duels = manager.duels();
        if (!duels.isEmpty()) {
            FactionManager.Duel any = duels.values().iterator().next();
            if (any.expires < nowMs) {
                duels.clear();
                Faction f = manager.byId(any.factionId);
                if (f != null) {
                    manager.announce(f, "&eThe leadership duel expired with no winner.");
                }
            }
        }
        syncLuck();
    }

    /** Republic tax-morale Luck +1 while luckUntil is in the future. */
    private void syncLuck() {
        long now = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) {
            var attribute = player.getAttribute(Attribute.LUCK);
            if (attribute == null) {
                continue;
            }
            boolean has = attribute.getModifiers().stream().anyMatch(mod -> mod.getKey().equals(luckKey));
            Faction f = manager.factionOf(player.getUniqueId());
            boolean should = f != null && "republic".equals(f.governmentId())
                    && manager.buffsActive(f) && f.luckUntil() > now;
            if (should && !has) {
                attribute.addModifier(new AttributeModifier(luckKey, 1.0, AttributeModifier.Operation.ADD_NUMBER));
            } else if (!should && has) {
                attribute.getModifiers().stream()
                        .filter(mod -> mod.getKey().equals(luckKey))
                        .toList()
                        .forEach(attribute::removeModifier);
            }
        }
    }
}

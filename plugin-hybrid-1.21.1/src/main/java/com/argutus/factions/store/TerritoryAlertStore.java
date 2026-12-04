package com.argutus.factions.store;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Territory alerts (1.6.13): per-player on/off for the border-crossing
 * action-bar lines. Default is ON for everyone, so the file only ever
 * records the opt-outs (`alerts-off` list in territory-alerts.yml in
 * the plugin data folder). Every change saves immediately — the set is
 * tiny and toggles are rare, so there is no flush window to lose.
 */
public final class TerritoryAlertStore {

    private final File file;
    private final Logger logger;
    private final Set<UUID> optedOut = new HashSet<>();

    public TerritoryAlertStore(File file, Logger logger) {
        this.file = file;
        this.logger = logger;
    }

    public synchronized void load() {
        optedOut.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        for (String raw : yaml.getStringList("alerts-off")) {
            try {
                optedOut.add(UUID.fromString(raw.trim()));
            } catch (IllegalArgumentException ignored) {
                // A hand-edited bad line must not break the whole file.
            }
        }
    }

    public synchronized void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        java.util.List<String> off = new java.util.ArrayList<>();
        for (UUID id : optedOut) {
            off.add(id.toString());
        }
        yaml.set("alerts-off", off);
        try {
            yaml.save(file);
        } catch (IOException e) {
            logger.warning("Could not save territory-alerts.yml: " + e.getMessage());
        }
    }

    /** Alerts default ON; only an explicit opt-out silences a player. */
    public synchronized boolean alertsOn(UUID player) {
        return player != null && !optedOut.contains(player);
    }

    /** Sets and persists the preference; returns the new state. */
    public synchronized boolean setAlerts(UUID player, boolean on) {
        if (on) {
            optedOut.remove(player);
        } else {
            optedOut.add(player);
        }
        save();
        return on;
    }
}

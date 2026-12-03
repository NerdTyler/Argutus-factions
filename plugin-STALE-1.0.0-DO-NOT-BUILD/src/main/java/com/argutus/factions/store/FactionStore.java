package com.argutus.factions.store;

import com.argutus.factions.FactionManager;
import com.argutus.factions.model.Faction;
import com.argutus.factions.model.Rank;
import com.argutus.factions.model.Relation;
import com.argutus.factions.model.Vote;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** YAML persistence for all faction state (factions.yml in the plugin data folder). */
public final class FactionStore {

    private final File file;

    public FactionStore(File file) {
        this.file = file;
    }

    public void save(FactionManager manager) {
        YamlConfiguration yaml = new YamlConfiguration();

        for (Faction f : manager.factions().values()) {
            String base = "factions." + f.id() + ".";
            yaml.set(base + "name", f.name());
            yaml.set(base + "description", f.description());
            yaml.set(base + "government", f.governmentId());
            yaml.set(base + "title", f.title());
            yaml.set(base + "leader", f.leader().toString());
            yaml.set(base + "treasury", f.treasury().balance());
            yaml.set(base + "tax-rate", f.taxRate());
            yaml.set(base + "open", f.open());
            yaml.set(base + "created-at", f.createdAt());
            yaml.set(base + "gov-cooldown-until", f.govChangeCooldownUntil());
            yaml.set(base + "transition-until", f.transitionUntil());
            yaml.set(base + "offline-warned-at", f.offlineWarnedAt());
            yaml.set(base + "upkeep-debt-since", f.upkeepDebtSince());
            yaml.set(base + "president-term-end", f.presidentTermEnd());
            yaml.set(base + "president-spend-day", f.presidentSpendDay());
            yaml.set(base + "president-spend-today", f.presidentSpendToday());
            yaml.set(base + "luck-until", f.luckUntil());
            if (f.hasHome()) {
                yaml.set(base + "home.world", f.homeWorld());
                yaml.set(base + "home.x", f.homeX());
                yaml.set(base + "home.y", f.homeY());
                yaml.set(base + "home.z", f.homeZ());
                yaml.set(base + "home.yaw", (double) f.homeYaw());
                yaml.set(base + "home.pitch", (double) f.homePitch());
            }
            for (Map.Entry<UUID, Faction.MemberData> e : f.members().entrySet()) {
                String mb = base + "members." + e.getKey() + ".";
                yaml.set(mb + "rank", e.getValue().rank.name());
                yaml.set(mb + "joined-at", e.getValue().joinedAt);
                yaml.set(mb + "contribution", e.getValue().lifetimeContribution);
            }
            yaml.set(base + "claims", new ArrayList<>(f.claims()));
            for (Map.Entry<String, Long> e : f.claimTimes().entrySet()) {
                yaml.set(base + "claim-times." + e.getKey().replace(":", ";"), e.getValue());
            }
        }

        for (Map.Entry<String, Relation> e : manager.relations().entrySet()) {
            yaml.set("relations." + e.getKey(), e.getValue().name());
        }
        for (Map.Entry<String, FactionManager.WarData> e : manager.wars().entrySet()) {
            yaml.set("wars." + e.getKey() + ".since", e.getValue().since);
            yaml.set("wars." + e.getKey() + ".last-action", e.getValue().lastAction);
        }

        int vi = 0;
        for (Vote v : manager.votes()) {
            if (v.resolved()) {
                continue;
            }
            String base = "votes." + (vi++) + ".";
            yaml.set(base + "id", v.id().toString());
            yaml.set(base + "faction", v.factionId().toString());
            yaml.set(base + "type", v.type().name());
            yaml.set(base + "proposer", v.proposer().toString());
            yaml.set(base + "payload", v.payload());
            yaml.set(base + "description", v.description());
            yaml.set(base + "ends-at", v.endsAt());
            for (Map.Entry<UUID, Boolean> b : v.ballots().entrySet()) {
                yaml.set(base + "ballots." + b.getKey(), b.getValue());
            }
        }

        for (Map.Entry<UUID, List<Double>> e : manager.snapshots().entrySet()) {
            yaml.set("snapshots." + e.getKey(), e.getValue());
        }

        yaml.set("meta.last-upkeep-date", manager.lastUpkeepDate());
        yaml.set("meta.last-tax-date", manager.lastTaxDate());

        try {
            yaml.save(file);
        } catch (IOException ex) {
            throw new IllegalStateException("Could not save " + file, ex);
        }
    }

    public void load(FactionManager manager) {
        if (!file.exists()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);

        ConfigurationSection factionsSec = yaml.getConfigurationSection("factions");
        if (factionsSec != null) {
            for (String key : factionsSec.getKeys(false)) {
                String base = "factions." + key + ".";
                UUID id = UUID.fromString(key);
                Faction f = new Faction(id,
                        yaml.getString(base + "name", key),
                        yaml.getString(base + "government", "monarchy"),
                        yaml.getString(base + "title", ""),
                        UUID.fromString(yaml.getString(base + "leader")),
                        yaml.getLong(base + "created-at", System.currentTimeMillis()));
                f.setDescription(yaml.getString(base + "description", ""));
                f.treasury().setBalance(yaml.getDouble(base + "treasury", 0.0));
                f.setTaxRate(yaml.getDouble(base + "tax-rate", 0.15));
                f.setOpen(yaml.getBoolean(base + "open", false));
                f.setGovChangeCooldownUntil(yaml.getLong(base + "gov-cooldown-until", 0));
                f.setTransitionUntil(yaml.getLong(base + "transition-until", 0));
                f.setOfflineWarnedAt(yaml.getLong(base + "offline-warned-at", 0));
                f.setUpkeepDebtSince(yaml.getLong(base + "upkeep-debt-since", 0));
                f.setPresidentTermEnd(yaml.getLong(base + "president-term-end", 0));
                f.setLuckUntil(yaml.getLong(base + "luck-until", 0));
                // Restore president spend tracking through the public recorder API shape.
                String spendDay = yaml.getString(base + "president-spend-day", "");
                double spendToday = yaml.getDouble(base + "president-spend-today", 0.0);
                if (!spendDay.isEmpty() && spendToday > 0) {
                    f.recordPresidentSpend(spendDay, spendToday);
                }
                if (yaml.contains(base + "home.world")) {
                    f.setHome(yaml.getString(base + "home.world"),
                            yaml.getDouble(base + "home.x"), yaml.getDouble(base + "home.y"),
                            yaml.getDouble(base + "home.z"),
                            (float) yaml.getDouble(base + "home.yaw"), (float) yaml.getDouble(base + "home.pitch"));
                }
                ConfigurationSection membersSec = yaml.getConfigurationSection(base + "members");
                if (membersSec != null) {
                    for (String mKey : membersSec.getKeys(false)) {
                        UUID memberId = UUID.fromString(mKey);
                        Faction.MemberData data = new Faction.MemberData(
                                Rank.fromName(yaml.getString(base + "members." + mKey + ".rank", "MEMBER")),
                                yaml.getLong(base + "members." + mKey + ".joined-at", System.currentTimeMillis()));
                        data.lifetimeContribution = yaml.getDouble(base + "members." + mKey + ".contribution", 0.0);
                        f.members().put(memberId, data);
                    }
                }
                for (String claim : yaml.getStringList(base + "claims")) {
                    f.claims().add(claim);
                }
                ConfigurationSection timesSec = yaml.getConfigurationSection(base + "claim-times");
                if (timesSec != null) {
                    for (String tKey : timesSec.getKeys(false)) {
                        f.claimTimes().put(tKey.replace(";", ":"), yaml.getLong(base + "claim-times." + tKey, 0));
                    }
                }
                manager.registerLoaded(f);
            }
        }

        ConfigurationSection relSec = yaml.getConfigurationSection("relations");
        if (relSec != null) {
            for (String key : relSec.getKeys(false)) {
                manager.relations().put(key, Relation.fromName(yaml.getString("relations." + key)));
            }
        }
        ConfigurationSection warSec = yaml.getConfigurationSection("wars");
        if (warSec != null) {
            for (String key : warSec.getKeys(false)) {
                FactionManager.WarData war = new FactionManager.WarData();
                war.since = yaml.getLong("wars." + key + ".since", System.currentTimeMillis());
                war.lastAction = yaml.getLong("wars." + key + ".last-action", war.since);
                manager.wars().put(key, war);
            }
        }
        ConfigurationSection voteSec = yaml.getConfigurationSection("votes");
        if (voteSec != null) {
            for (String key : voteSec.getKeys(false)) {
                String base = "votes." + key + ".";
                Vote v = new Vote(UUID.fromString(yaml.getString(base + "id")),
                        UUID.fromString(yaml.getString(base + "faction")),
                        Vote.Type.valueOf(yaml.getString(base + "type", "TAX")),
                        UUID.fromString(yaml.getString(base + "proposer")),
                        yaml.getString(base + "payload", ""),
                        yaml.getString(base + "description", ""),
                        yaml.getLong(base + "ends-at", 0));
                ConfigurationSection ballots = yaml.getConfigurationSection(base + "ballots");
                if (ballots != null) {
                    for (String bKey : ballots.getKeys(false)) {
                        v.ballots().put(UUID.fromString(bKey), yaml.getBoolean(base + "ballots." + bKey));
                    }
                }
                manager.votes().add(v);
            }
        }
        ConfigurationSection snapSec = yaml.getConfigurationSection("snapshots");
        if (snapSec != null) {
            for (String key : snapSec.getKeys(false)) {
                manager.snapshots().put(UUID.fromString(key), yaml.getDoubleList("snapshots." + key));
            }
        }
        manager.setLastUpkeepDate(yaml.getString("meta.last-upkeep-date", ""));
        manager.setLastTaxDate(yaml.getString("meta.last-tax-date", ""));
    }
}

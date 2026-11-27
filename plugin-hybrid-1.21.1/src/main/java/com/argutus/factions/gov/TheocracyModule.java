package com.argutus.factions.gov;

import com.argutus.factions.logic.ClaimLimits;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

public final class TheocracyModule implements GovernmentModule {

    private final FileConfiguration config;

    public TheocracyModule(FileConfiguration config) {
        this.config = config;
    }

    @Override public String id() { return "theocracy"; }
    @Override public String display() { return "Theocracy"; }

    @Override
    public List<String> menuLines() {
        return List.of(
                "A council of clergy - 2 of the 3 officers - decides war and government change.",
                "Tax: a fixed 10% tithe, never lowerable.",
                "+ Regen near the faction altar in your own land, +25% damage vs undead.",
                "+ Free home respawn, land upkeep -15%.",
                "- Cannot ally with Demon/Tiefling-majority factions.",
                "  Demon ethnostate variant: the Cursed Theocracy.");
    }

    @Override public double minTaxRate() { return config.getDouble("governments.theocracy.tax-rate", 0.10); }
    @Override public double maxTaxRate() { return config.getDouble("governments.theocracy.tax-rate", 0.10); }
    @Override public double defaultTaxRate() { return config.getDouble("governments.theocracy.tax-rate", 0.10); }
    @Override public DecisionMode taxMode() { return DecisionMode.FIXED; }
    @Override public DecisionMode warMode() { return DecisionMode.VOTE; }

    @Override
    public int claimLimit(int base, int perMember, int members) {
        return ClaimLimits.baseLimit(base, perMember, members);
    }

    @Override public int memberCapBonus() { return 0; }
    @Override public double upkeepMultiplier() { return config.getDouble("governments.theocracy.upkeep-multiplier", 0.85); }
    @Override public int freeUpkeepChunks() { return 0; }
    @Override public boolean homeTeleportAllowed() { return true; }
    @Override public boolean respawnFree() { return true; }
    @Override public double spendVoteThreshold() { return -1; }

    @Override public int espionageDefence() { return config.getInt("governments.theocracy.espionage-defence", 10); }

    @Override
    public List<String> titles() {
        return config.getStringList("governments.theocracy.titles");
    }

    public String altarBlock() { return config.getString("governments.theocracy.altar-block", "GLOWSTONE"); }
    public String cursedAltarBlock() { return config.getString("governments.theocracy.cursed-altar-block", "SOUL_LANTERN"); }
    public int altarRadius() { return config.getInt("governments.theocracy.altar-radius", 16); }
    public int warVoteWindowHours() { return config.getInt("governments.theocracy.war-vote-hours", 1); }
    public double desecrationCost() { return config.getDouble("governments.theocracy.desecration-cost", 666); }
    public int riteDays() { return config.getInt("governments.theocracy.rite-days", 7); }
}

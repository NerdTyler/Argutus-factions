package com.argutus.factions.gov;

import com.argutus.factions.logic.ClaimLimits;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

public final class MonarchyModule implements GovernmentModule {

    private final FileConfiguration config;

    public MonarchyModule(FileConfiguration config) {
        this.config = config;
    }

    @Override public String id() { return "monarchy"; }
    @Override public String display() { return "Monarchy"; }

    @Override
    public List<String> menuLines() {
        return List.of(
                "One ruler decides everything - tax, treasury, war - instantly.",
                "Tax: the King/Queen sets 0-30% (default 15%), no vote.",
                "+ Land upkeep -25%, claim limit +20%, +10% bonus on tax collected.",
                "- If the ruler is offline 7+ days: REGENCY (buffs off, upkeep +25%)",
                "  until they return or an officer pays 1,000 to take the crown.");
    }

    @Override public double minTaxRate() { return config.getDouble("governments.monarchy.tax-min", 0.0); }
    @Override public double maxTaxRate() { return config.getDouble("governments.monarchy.tax-max", 0.30); }
    @Override public double defaultTaxRate() { return config.getDouble("governments.monarchy.tax-default", 0.15); }
    @Override public DecisionMode taxMode() { return DecisionMode.LEADER_INSTANT; }
    @Override public DecisionMode warMode() { return DecisionMode.LEADER_INSTANT; }

    @Override
    public int claimLimit(int base, int perMember, int members) {
        return ClaimLimits.monarchyLimit(base, perMember, members,
                config.getDouble("governments.monarchy.claim-multiplier", 1.20));
    }

    @Override public int memberCapBonus() { return 0; }
    @Override public double upkeepMultiplier() { return config.getDouble("governments.monarchy.upkeep-multiplier", 0.75); }
    @Override public int freeUpkeepChunks() { return 0; }
    @Override public boolean homeTeleportAllowed() { return true; }
    @Override public boolean respawnFree() { return false; }
    @Override public double spendVoteThreshold() { return -1; }

    @Override
    public List<String> titles() {
        return config.getStringList("governments.monarchy.titles");
    }

    public double mintBonus() { return config.getDouble("governments.monarchy.mint-bonus", 0.10); }
    public double regencyUpkeepMultiplier() { return config.getDouble("governments.monarchy.regency-upkeep-multiplier", 1.25); }
    public int regencyDays() { return config.getInt("governments.monarchy.regency-days", 7); }
    public double crownCost() { return config.getDouble("governments.monarchy.crown-cost", 1000); }
}

package com.argutus.factions.gov;

import com.argutus.factions.logic.ClaimLimits;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

public final class CollectiveModule implements GovernmentModule {

    private final FileConfiguration config;

    public CollectiveModule(FileConfiguration config) {
        this.config = config;
    }

    @Override public String id() { return "collective"; }
    @Override public String display() { return "Collective"; }

    @Override
    public List<String> menuLines() {
        return List.of(
                "No permanent leader - a rotating Coordinator runs the day-to-day.",
                "Tax: a flat 40% weekly levy, pooled for everyone.",
                "+ Surplus above a 1,000 reserve is split equally as a dividend to members",
                "  who were taxed and have been in the faction 7+ days.",
                "+ Hunger drains 20% slower in your own land; chests in faction land are faction-accessible.",
                "- War needs a full member vote (24h).");
    }

    @Override public double minTaxRate() { return config.getDouble("governments.collective.tax-rate", 0.40); }
    @Override public double maxTaxRate() { return config.getDouble("governments.collective.tax-rate", 0.40); }
    @Override public double defaultTaxRate() { return config.getDouble("governments.collective.tax-rate", 0.40); }
    @Override public DecisionMode taxMode() { return DecisionMode.FIXED; }
    @Override public DecisionMode warMode() { return DecisionMode.VOTE; }

    @Override
    public int claimLimit(int base, int perMember, int members) {
        return ClaimLimits.baseLimit(base, perMember, members);
    }

    @Override public int memberCapBonus() { return config.getInt("governments.collective.member-cap-bonus", 5); }
    @Override public double upkeepMultiplier() { return config.getDouble("governments.collective.upkeep-multiplier", 0.90); }
    @Override public int freeUpkeepChunks() { return 0; }
    @Override public boolean homeTeleportAllowed() { return true; }
    @Override public boolean respawnFree() { return false; }
    @Override public double spendVoteThreshold() { return -1; }

    @Override
    public List<String> titles() {
        return config.getStringList("governments.collective.titles");
    }

    public double dividendReserve() { return config.getDouble("governments.collective.dividend-reserve", 1000); }
    public int dividendTenureDays() { return config.getInt("governments.collective.dividend-tenure-days", 7); }
    public double hungerDrainFactor() { return config.getDouble("governments.collective.hunger-drain-factor", 0.8); }
    // The collective.shared-chests config key is read directly by
    // ProtectionListener; there is deliberately no module accessor for it
    // (a duplicate accessor here went uncalled and was removed in 1.6.11).
}

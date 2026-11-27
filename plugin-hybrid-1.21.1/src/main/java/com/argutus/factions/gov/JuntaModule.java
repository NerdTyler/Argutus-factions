package com.argutus.factions.gov;

import com.argutus.factions.logic.ClaimLimits;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

public final class JuntaModule implements GovernmentModule {

    private final FileConfiguration config;

    public JuntaModule(FileConfiguration config) {
        this.config = config;
    }

    @Override public String id() { return "junta"; }
    @Override public String display() { return "Military Dictatorship"; }

    @Override
    public List<String> menuLines() {
        return List.of(
                "The Commander leads, but the officers hold the real power - a no-confidence",
                "  coup needs only 30% of officers.",
                "Tax: a fixed 15% military levy, rising to 25% in war.",
                "+ Members take 10% less PvP damage in their own land, free home respawn,",
                "  land upkeep -20% in war.",
                "- After 14 days without a war all buffs halve. Earnings -5%.",
                "- Recruits have half tax-floor protection.");
    }

    @Override public double minTaxRate() { return config.getDouble("governments.junta.tax-rate", 0.15); }
    @Override public double maxTaxRate() { return config.getDouble("governments.junta.tax-rate", 0.15); }
    @Override public double defaultTaxRate() { return config.getDouble("governments.junta.tax-rate", 0.15); }
    @Override public DecisionMode taxMode() { return DecisionMode.FIXED; }
    @Override public DecisionMode warMode() { return DecisionMode.LEADER_INSTANT; }

    @Override
    public int claimLimit(int base, int perMember, int members) {
        return ClaimLimits.baseLimit(base, perMember, members);
    }

    @Override public int memberCapBonus() { return 0; }
    @Override public double upkeepMultiplier() { return 1.0; }
    @Override public int freeUpkeepChunks() { return 0; }
    @Override public boolean homeTeleportAllowed() { return true; }
    @Override public boolean respawnFree() { return true; }
    @Override public double spendVoteThreshold() { return -1; }

    @Override public int espionageDefence() { return config.getInt("governments.junta.espionage-defence", 15); }

    @Override
    public List<String> titles() {
        return config.getStringList("governments.junta.titles");
    }

    public double warTaxRate() { return config.getDouble("governments.junta.war-tax-rate", 0.25); }
    public double warUpkeepMultiplier() { return config.getDouble("governments.junta.war-upkeep-multiplier", 0.80); }
    public double garrisonReduction() { return config.getDouble("governments.junta.garrison-reduction", 0.10); }
    public int decayDays() { return config.getInt("governments.junta.decay-days", 14); }
    public double economyPenalty() { return config.getDouble("governments.junta.economy-penalty", 0.05); }
    public int noConfidencePercent() { return config.getInt("governments.junta.no-confidence-percent", 30); }
}

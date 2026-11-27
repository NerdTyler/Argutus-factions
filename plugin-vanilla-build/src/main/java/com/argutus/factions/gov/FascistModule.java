package com.argutus.factions.gov;

import com.argutus.factions.logic.ClaimLimits;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

public final class FascistModule implements GovernmentModule {

    private final FileConfiguration config;

    public FascistModule(FileConfiguration config) {
        this.config = config;
    }

    @Override public String id() { return "fascist"; }
    @Override public String display() { return "Fascist Regime"; }

    @Override
    public List<String> menuLines() {
        return List.of(
                "The Supreme Leader decides alone; officers serve at his pleasure.",
                "An appointed Deputy succeeds instantly if the Leader vanishes.",
                "Tax: the Leader sets 10-25% (default 18%), no vote.",
                "+ Mobilisation: +5% earnings, land upkeep -15%, espionage defence +25%.",
                "- Cannot ally with Republic, Collective or Anarchist factions.",
                "- Members pay +5 points AuctionHouse fees and cannot leave during war.",
                "- Tax above 20% makes coups against you easier.");
    }

    @Override public double minTaxRate() { return config.getDouble("governments.fascist.tax-min", 0.10); }
    @Override public double maxTaxRate() { return config.getDouble("governments.fascist.tax-max", 0.25); }
    @Override public double defaultTaxRate() { return config.getDouble("governments.fascist.tax-default", 0.18); }
    @Override public DecisionMode taxMode() { return DecisionMode.LEADER_INSTANT; }
    @Override public DecisionMode warMode() { return DecisionMode.LEADER_INSTANT; }

    @Override
    public int claimLimit(int base, int perMember, int members) {
        return ClaimLimits.baseLimit(base, perMember, members);
    }

    @Override public int memberCapBonus() { return 0; }
    @Override public double upkeepMultiplier() { return config.getDouble("governments.fascist.upkeep-multiplier", 0.85); }
    @Override public int freeUpkeepChunks() { return 0; }
    @Override public boolean homeTeleportAllowed() { return true; }
    @Override public boolean respawnFree() { return false; }
    @Override public double spendVoteThreshold() { return -1; }

    @Override public int espionageDefence() { return config.getInt("governments.fascist.espionage-defence", 25); }

    @Override
    public boolean canAllyGovernment(String otherGovId) {
        return !"republic".equalsIgnoreCase(otherGovId)
                && !"collective".equalsIgnoreCase(otherGovId)
                && !"anarchist".equalsIgnoreCase(otherGovId);
    }

    @Override public boolean leaveBlockedAtWar() { return true; }

    @Override
    public List<String> titles() {
        return config.getStringList("governments.fascist.titles");
    }

    public double mobilisationBonus() { return config.getDouble("governments.fascist.mobilisation-bonus", 0.05); }
    public int ahSanctionPoints() { return config.getInt("governments.fascist.ah-sanction-points", 5); }
    public double highTaxThreshold() { return config.getDouble("governments.fascist.high-tax-threshold", 0.20); }
    public int deputySuccessionDays() { return config.getInt("governments.fascist.deputy-succession-days", 7); }
}

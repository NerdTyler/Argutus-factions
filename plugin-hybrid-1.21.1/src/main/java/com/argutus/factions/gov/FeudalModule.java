package com.argutus.factions.gov;

import com.argutus.factions.logic.ClaimLimits;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

public final class FeudalModule implements GovernmentModule {

    private final FileConfiguration config;

    public FeudalModule(FileConfiguration config) {
        this.config = config;
    }

    @Override public String id() { return "feudal"; }
    @Override public String display() { return "Feudal Pact"; }

    @Override
    public List<String> menuLines() {
        return List.of(
                "A King rules the capital, but Officers are LORDS who personally control",
                "  the claims they claimed (their fief) and its fund.",
                "Tax: members pay 10% to their lord's fief fund; lords pass 30% upward.",
                "Each fief pays its own claims' upkeep (upkeep -15% inside a lord's own fief).",
                "+ Largest claim limit in the game: +15 per lord.",
                "- A lord can secede with their fief - and a King who tries to strip a fief",
                "  starts a civil war.");
    }

    @Override public double minTaxRate() { return config.getDouble("governments.feudal.tax-rate", 0.10); }
    @Override public double maxTaxRate() { return config.getDouble("governments.feudal.tax-rate", 0.10); }
    @Override public double defaultTaxRate() { return config.getDouble("governments.feudal.tax-rate", 0.10); }
    @Override public DecisionMode taxMode() { return DecisionMode.FIXED; }
    @Override public DecisionMode warMode() { return DecisionMode.LEADER_INSTANT; }

    @Override
    public int claimLimit(int base, int perMember, int members) {
        return ClaimLimits.baseLimit(base, perMember, members);
    }

    @Override public int memberCapBonus() { return 0; }
    @Override public double upkeepMultiplier() { return config.getDouble("governments.feudal.fief-upkeep-multiplier", 0.85); }
    @Override public int freeUpkeepChunks() { return 0; }
    @Override public boolean homeTeleportAllowed() { return true; }
    @Override public boolean respawnFree() { return false; }
    @Override public double spendVoteThreshold() { return -1; }

    @Override
    public List<String> titles() {
        return config.getStringList("governments.feudal.titles");
    }

    public double upwardShare() { return config.getDouble("governments.feudal.upward-share", 0.30); }
    public int lordClaimBonus() { return config.getInt("governments.feudal.lord-claim-bonus", 15); }
}

package com.argutus.factions.gov;

import com.argutus.factions.logic.ClaimLimits;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

public final class OligarchyModule implements GovernmentModule {

    private final FileConfiguration config;

    public OligarchyModule(FileConfiguration config) {
        this.config = config;
    }

    @Override public String id() { return "oligarchy"; }
    @Override public String display() { return "Merchant Oligarchy"; }

    @Override
    public List<String> menuLines() {
        return List.of(
                "The 3 richest members (by lifetime contributions) are the Board and decide by majority.",
                "The Chairman (leader) tie-breaks Board votes.",
                "Tax: the lowest levy, 0-12% (default 5%), set by Board vote.",
                "+ Treasury earns 2%/week interest, capped at 100/week. Joining costs 100.",
                "- Buffs switch off while the treasury is under 500 (after a 7-day founding grace).");
    }

    @Override public double minTaxRate() { return config.getDouble("governments.oligarchy.tax-min", 0.0); }
    @Override public double maxTaxRate() { return config.getDouble("governments.oligarchy.tax-max", 0.12); }
    @Override public double defaultTaxRate() { return config.getDouble("governments.oligarchy.tax-default", 0.05); }
    @Override public DecisionMode taxMode() { return DecisionMode.VOTE; }
    @Override public DecisionMode warMode() { return DecisionMode.VOTE; }

    @Override
    public int claimLimit(int base, int perMember, int members) {
        return ClaimLimits.baseLimit(base, perMember, members);
    }

    @Override public int memberCapBonus() { return 0; }
    @Override public double upkeepMultiplier() { return config.getDouble("governments.oligarchy.upkeep-multiplier", 0.90); }
    @Override public int freeUpkeepChunks() { return 0; }
    @Override public boolean homeTeleportAllowed() { return true; }
    @Override public boolean respawnFree() { return false; }
    @Override public double spendVoteThreshold() { return -1; }

    @Override public int espionageAttackBonus() { return config.getInt("governments.oligarchy.spy-attack-bonus", 10); }

    @Override
    public List<String> titles() {
        return config.getStringList("governments.oligarchy.titles");
    }

    public int boardSize() { return config.getInt("governments.oligarchy.board-size", 3); }
    public double joinFee() { return config.getDouble("governments.oligarchy.join-fee", 100); }
    public double interestRate() { return config.getDouble("governments.oligarchy.interest-rate", 0.02); }
    public double interestCap() { return config.getDouble("governments.oligarchy.interest-cap", 100); }
    public double insolventFloor() { return config.getDouble("governments.oligarchy.insolvent-floor", 500); }
    public int foundingGraceDays() { return config.getInt("governments.oligarchy.founding-grace-days", 7); }
    public double dividendAmount() { return config.getDouble("governments.oligarchy.dividend-amount", 25); }
    public double dividendTreasuryThreshold() { return config.getDouble("governments.oligarchy.dividend-treasury-threshold", 5000); }
    public double levyFallbackBonus() { return config.getDouble("governments.oligarchy.levy-fallback-bonus", 0.03); }
    public int boardVoteWindowHours() { return config.getInt("governments.oligarchy.board-vote-hours", 1); }
}

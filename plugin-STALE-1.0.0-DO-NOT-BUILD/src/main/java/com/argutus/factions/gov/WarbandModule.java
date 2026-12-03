package com.argutus.factions.gov;

import com.argutus.factions.logic.ClaimLimits;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

public final class WarbandModule implements GovernmentModule {

    private final FileConfiguration config;

    public WarbandModule(FileConfiguration config) {
        this.config = config;
    }

    @Override public String id() { return "warband"; }
    @Override public String display() { return "Warband"; }

    @Override
    public List<String> menuLines() {
        return List.of(
                "No taxes, take it from other people. The Warlord leads; anyone can challenge them to a duel.",
                "Tax: 0%. Treasury fills from tribute (15% of mob-kill earnings abroad), deposits and bounties.",
                "+ 10% melee damage in enemy/neutral land, first 15 chunks pay no upkeep.",
                "+ Killing an enemy player pays a bounty of 5% of their balance (floor-protected).",
                "- Claim limit HALVED, no alliances (truces max 3 days), NO /f home - you walk.");
    }

    @Override public double minTaxRate() { return 0.0; }
    @Override public double maxTaxRate() { return 0.0; }
    @Override public double defaultTaxRate() { return 0.0; }
    @Override public DecisionMode taxMode() { return DecisionMode.FIXED; }
    @Override public DecisionMode warMode() { return DecisionMode.LEADER_INSTANT; }

    @Override
    public int claimLimit(int base, int perMember, int members) {
        return ClaimLimits.warbandLimit(base, perMember, members);
    }

    @Override public int memberCapBonus() { return 0; }
    @Override public double upkeepMultiplier() { return 1.0; }
    @Override public int freeUpkeepChunks() { return config.getInt("governments.warband.free-upkeep-chunks", 15); }
    @Override public boolean homeTeleportAllowed() { return false; }
    @Override public boolean respawnFree() { return false; }
    @Override public double spendVoteThreshold() { return -1; }

    @Override
    public List<String> titles() {
        return config.getStringList("governments.warband.titles");
    }

    public double tributePercent() { return config.getDouble("governments.warband.tribute-percent", 0.15); }
    public double meleeBonus() { return config.getDouble("governments.warband.melee-bonus", 0.10); }
    public double bountyPercent() { return config.getDouble("governments.warband.bounty-percent", 0.05); }
}

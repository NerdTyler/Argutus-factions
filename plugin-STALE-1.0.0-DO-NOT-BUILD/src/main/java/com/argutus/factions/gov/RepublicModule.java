package com.argutus.factions.gov;

import com.argutus.factions.logic.ClaimLimits;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

public final class RepublicModule implements GovernmentModule {

    private final FileConfiguration config;

    public RepublicModule(FileConfiguration config) {
        this.config = config;
    }

    @Override public String id() { return "republic"; }
    @Override public String display() { return "Republic"; }

    @Override
    public List<String> menuLines() {
        return List.of(
                "Everybody votes, everything is slow. President elected for 14-day terms.",
                "Tax: voted, 0-20% (default 15%). Tax, big spends, war and gov change all need a vote (24h).",
                "+ 10% XP in your own land, claim limit +10, member cap +5.",
                "+ Luck +1 for 24h after a tax vote passes.",
                "- The President alone can only spend 250/day from the treasury.");
    }

    @Override public double minTaxRate() { return config.getDouble("governments.republic.tax-min", 0.0); }
    @Override public double maxTaxRate() { return config.getDouble("governments.republic.tax-max", 0.20); }
    @Override public double defaultTaxRate() { return config.getDouble("governments.republic.tax-default", 0.15); }
    @Override public DecisionMode taxMode() { return DecisionMode.VOTE; }
    @Override public DecisionMode warMode() { return DecisionMode.VOTE; }

    @Override
    public int claimLimit(int base, int perMember, int members) {
        return ClaimLimits.republicLimit(base, perMember, members,
                config.getInt("governments.republic.claim-flat-bonus", 10));
    }

    @Override public int memberCapBonus() { return config.getInt("governments.republic.member-cap-bonus", 5); }
    @Override public double upkeepMultiplier() { return 1.0; }
    @Override public int freeUpkeepChunks() { return 0; }
    @Override public boolean homeTeleportAllowed() { return true; }
    @Override public boolean respawnFree() { return false; }
    @Override public double spendVoteThreshold() { return config.getDouble("governments.republic.vote-spend-threshold", 250); }

    @Override
    public List<String> titles() {
        return config.getStringList("governments.republic.titles");
    }

    public double xpBonus() { return config.getDouble("governments.republic.xp-bonus", 0.10); }
    public int presidentTermDays() { return config.getInt("governments.republic.president-term-days", 14); }
    public double presidentSoloSpendPerDay() { return config.getDouble("governments.republic.president-solo-spend-per-day", 250); }
    public int voteWindowHours() { return config.getInt("governments.republic.vote-window-hours", 24); }
    public int luckHoursAfterTaxVote() { return config.getInt("governments.republic.luck-hours-after-tax-vote", 24); }
}

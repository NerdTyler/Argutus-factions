package com.argutus.factions.gov;

import com.argutus.factions.model.Rank;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

public final class AnarchistModule implements GovernmentModule {

    private final FileConfiguration config;

    public AnarchistModule(FileConfiguration config) {
        this.config = config;
    }

    @Override public String id() { return "anarchist"; }
    @Override public String display() { return "Anarchist Free Association"; }

    @Override
    public List<String> menuLines() {
        return List.of(
                "No leader - only a rotating Spokesperson with a chat title and zero powers.",
                "Tax: 0%, enforced by the plugin. Anyone can invite; leave any time.",
                "+ 10% XP everywhere, land upkeep -25%.",
                "- Kicks and binding decisions need a 75% vote.",
                "- Cannot declare war or sign binding alliances (truces are 24h handshakes).",
                "- Upkeep grace is only 12h; spies get half value from you - there is no state to rob.");
    }

    @Override public double minTaxRate() { return 0.0; }
    @Override public double maxTaxRate() { return 0.0; }
    @Override public double defaultTaxRate() { return 0.0; }
    @Override public DecisionMode taxMode() { return DecisionMode.FIXED; }
    @Override public DecisionMode warMode() { return DecisionMode.FIXED; }

    @Override
    public int claimLimit(int base, int perMember, int members) {
        int perMemberReduced = config.getInt("governments.anarchist.claim-per-member", 3);
        return base + perMemberReduced * Math.max(0, members);
    }

    @Override public int memberCapBonus() { return 0; }
    @Override public double upkeepMultiplier() { return config.getDouble("governments.anarchist.upkeep-multiplier", 0.75); }
    @Override public int freeUpkeepChunks() { return 0; }
    @Override public boolean homeTeleportAllowed() { return true; }
    @Override public boolean respawnFree() { return false; }
    @Override public double spendVoteThreshold() { return -1; }

    @Override public int espionageDefence() { return config.getInt("governments.anarchist.espionage-defence", -25); }
    @Override public boolean bindingAlliances() { return false; }
    @Override public long upkeepGraceHours() { return config.getLong("governments.anarchist.upkeep-grace-hours", 12); }
    @Override public Rank inviteRank() { return Rank.MEMBER; }

    @Override
    public List<String> titles() {
        return config.getStringList("governments.anarchist.titles");
    }

    public double xpBonus() { return config.getDouble("governments.anarchist.xp-bonus", 0.10); }
    public int truceMaxHours() { return config.getInt("governments.anarchist.truce-max-hours", 24); }
    public double kickVoteFraction() { return config.getDouble("governments.anarchist.kick-vote-fraction", 0.75); }
}

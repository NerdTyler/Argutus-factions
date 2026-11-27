package com.argutus.factions.gov;

import com.argutus.factions.logic.ClaimLimits;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

public final class TechnocracyModule implements GovernmentModule {

    private final FileConfiguration config;

    public TechnocracyModule(FileConfiguration config) {
        this.config = config;
    }

    @Override public String id() { return "technocracy"; }
    @Override public String display() { return "Technocracy"; }

    @Override
    public List<String> menuLines() {
        return List.of(
                "Ruled by the scoreboard: the 3 members with the highest total ArgutusCore",
                "  Skills levels form the Council (7+ days in the faction to be eligible).",
                "The highest is Director - out-level the Director and YOU become Director.",
                "Tax: voted by the Council, 0-20% (default 10%).",
                "+ 15% XP, land upkeep -10%, espionage defence +10%.",
                "- If the Council's average level is too low, buffs halve.");
    }

    @Override public double minTaxRate() { return config.getDouble("governments.technocracy.tax-min", 0.0); }
    @Override public double maxTaxRate() { return config.getDouble("governments.technocracy.tax-max", 0.20); }
    @Override public double defaultTaxRate() { return config.getDouble("governments.technocracy.tax-default", 0.10); }
    @Override public DecisionMode taxMode() { return DecisionMode.VOTE; }
    @Override public DecisionMode warMode() { return DecisionMode.VOTE; }

    @Override
    public int claimLimit(int base, int perMember, int members) {
        return ClaimLimits.baseLimit(base, perMember, members);
    }

    @Override public int memberCapBonus() { return 0; }
    @Override public double upkeepMultiplier() { return config.getDouble("governments.technocracy.upkeep-multiplier", 0.90); }
    @Override public int freeUpkeepChunks() { return 0; }
    @Override public boolean homeTeleportAllowed() { return true; }
    @Override public boolean respawnFree() { return false; }
    @Override public double spendVoteThreshold() { return -1; }

    @Override public int espionageDefence() { return config.getInt("governments.technocracy.espionage-defence", 10); }

    @Override
    public List<String> titles() {
        return config.getStringList("governments.technocracy.titles");
    }

    public int councilSize() { return config.getInt("governments.technocracy.council-size", 3); }
    public int tenureDays() { return config.getInt("governments.technocracy.tenure-days", 7); }
    public double skillsXpBonus() { return config.getDouble("governments.technocracy.skills-xp-bonus", 0.15); }
    public int councilVoteWindowHours() { return config.getInt("governments.technocracy.council-vote-hours", 1); }
    public int incompetenceThreshold() { return config.getInt("governments.technocracy.incompetence-average-level", 100); }
}

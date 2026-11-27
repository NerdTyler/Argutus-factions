package com.argutus.factions.gov;

import com.argutus.factions.model.Faction;

import java.util.List;

/**
 * Pluggable government module (house pattern, like ArgutusCore's CoreModule).
 * Phase 1 ships Monarchy, Republic, Warband. Phase 2/3 governments bolt on
 * by registering more implementations - no manager changes needed.
 */
public interface GovernmentModule {

    enum DecisionMode {
        LEADER_INSTANT, VOTE, FIXED
    }

    String id();

    String display();

    /** One-paragraph rundown for the informed pick menu. */
    List<String> menuLines();

    double minTaxRate();

    double maxTaxRate();

    double defaultTaxRate();

    DecisionMode taxMode();

    DecisionMode warMode();

    /** Claim limit for a faction of the given size under this government. */
    int claimLimit(int base, int perMember, int members);

    /** Extra members allowed above the server base cap. */
    int memberCapBonus();

    /** Multiplier on daily upkeep when this government's buffs are active (1.0 = none). */
    double upkeepMultiplier();

    /** Chunks exempt from upkeep entirely (Warband's first 15). */
    int freeUpkeepChunks();

    /** Whether members may use /f home. */
    boolean homeTeleportAllowed();

    /** Whether respawning at the faction home is free under this government. */
    boolean respawnFree();

    /** Treasury spends above this amount need a passed vote; negative = no vote rule. */
    double spendVoteThreshold();

    /** Style titles available to this government (from config). */
    List<String> titles();

    /** Per-faction upkeep multiplier hook for state the module owns (e.g. Regency is manager state). */
    default double upkeepMultiplierFor(Faction faction, boolean buffsActive) {
        return buffsActive ? upkeepMultiplier() : 1.0;
    }
}

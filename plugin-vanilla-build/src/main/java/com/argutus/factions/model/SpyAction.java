package com.argutus.factions.model;

/**
 * Espionage actions (SPEC: Espionage & subterfuge). Costs and base success
 * chances are the balance-patch #2 numbers; config can override cost/chance
 * per action (see Espionage section of config.yml) - the manager reads the
 * config values and passes them to logic.SpyMath.
 */
public enum SpyAction {

    RECON("Recon", 100, 0.85, false),
    MAP("Map claims", 150, 0.75, false),
    STEAL("Steal funds", 150, 0.50, true),
    SABOTAGE("Sabotage", 300, 0.50, true),
    INCITE("Incite unrest", 400, 0.45, true),
    DECAPITATE("Decapitate", 500, 0.35, true);

    private final String display;
    private final double baseCost;
    private final double baseChance;
    /** Hostile actions trigger the target's 48h alert immunity on success. */
    private final boolean hostile;

    SpyAction(String display, double baseCost, double baseChance, boolean hostile) {
        this.display = display;
        this.baseCost = baseCost;
        this.baseChance = baseChance;
        this.hostile = hostile;
    }

    public String display() {
        return display;
    }

    public double baseCost() {
        return baseCost;
    }

    public double baseChance() {
        return baseChance;
    }

    public boolean hostile() {
        return hostile;
    }

    public String id() {
        return name().toLowerCase();
    }

    public static SpyAction fromId(String id) {
        if (id == null) {
            return null;
        }
        try {
            return SpyAction.valueOf(id.toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}

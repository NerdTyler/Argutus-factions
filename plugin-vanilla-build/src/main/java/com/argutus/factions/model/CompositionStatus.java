package com.argutus.factions.model;

/**
 * Racial composition status (SPEC: Ethnostate vs Melting Pot), calculated
 * weekly from daily membership snapshots. Needs 4+ members to count at all.
 */
public enum CompositionStatus {

    /** Fewer than 4 members - no composition status yet. */
    FOUNDING("Founding"),
    /** 90%+ one race (the state race). */
    ETHNOSTATE("Ethnostate"),
    /** 75-89% one race. */
    DOMINANT("Dominant"),
    /** 4+ races present, none above 40%. */
    MELTING_POT("Melting Pot"),
    /** Anything else - no composition effects. */
    MIXED("Mixed");

    private final String display;

    CompositionStatus(String display) {
        this.display = display;
    }

    public String display() {
        return display;
    }

    public static CompositionStatus fromName(String name) {
        if (name == null) {
            return FOUNDING;
        }
        try {
            return CompositionStatus.valueOf(name.toUpperCase());
        } catch (IllegalArgumentException e) {
            return FOUNDING;
        }
    }
}

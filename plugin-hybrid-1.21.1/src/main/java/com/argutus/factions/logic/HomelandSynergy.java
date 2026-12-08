package com.argutus.factions.logic;

import com.argutus.factions.model.CompositionStatus;

/**
 * Homeland synergy (SPEC: Ethnostate vs Melting Pot - racial homeland effects).
 * Pure data (full-strength effect magnitudes) plus the strength a member gets
 * from the faction's composition. No Bukkit types.
 */
public final class HomelandSynergy {

    /** Human: job payout bonus at full strength. */
    public static final double HUMAN_JOB_BONUS = 0.05;
    /** Elf: speed bonus at full strength. */
    public static final double ELF_SPEED_BONUS = 0.05;
    /** Dwarf: chance an ore drop doubles at full strength. */
    public static final double DWARF_ORE_DOUBLE_CHANCE = 0.10;
    /** Vampire: sunlight damage taken multiplier at full strength. */
    public static final double VAMPIRE_SUNLIGHT_FACTOR = 0.5;
    /** Werewolf (v1.6.15): night hunger-drain penalty multiplier at full strength - the werewolf curse drawback, halved in homeland exactly as the vampire sunlight drawback is. */
    public static final double WEREWOLF_HUNGER_FACTOR = 0.5;
    /** Orc: melee damage bonus at full strength. */
    public static final double ORC_MELEE_BONUS = 0.05;
    /** Halfling: chance a crop harvest doubles at full strength. */
    public static final double HALFLING_CROP_DOUBLE_CHANCE = 0.15;
    /** Tiefling (demon-touched): rebuke damage bonus at full strength. */
    public static final double TIEFLING_REBUKE_BONUS = 0.10;
    /** Demon: water damage taken multiplier at full strength. */
    public static final double DEMON_WATER_FACTOR = 0.5;
    /** Aarakocra: hunger drain multiplier at full strength. */
    public static final double AARAKOCRA_HUNGER_FACTOR = 0.5;
    /** Treant: effect radius at full strength. */
    public static final int TREANT_RADIUS_FULL = 12;
    /** Treant: effect radius at base (no synergy). */
    public static final int TREANT_RADIUS_BASE = 8;

    private HomelandSynergy() {
    }

    /**
     * Synergy strength for a member: ETHNOSTATE - state race 1.0, anyone else 0.0.
     * DOMINANT - state race 0.5, anyone else 0.0. MELTING_POT - any member with a
     * known race 0.5. FOUNDING/MIXED - 0.0. A null member race is always 0.0.
     */
    public static double strengthFor(CompositionStatus status, String stateRace, String memberRace) {
        if (status == null || memberRace == null) {
            return 0.0;
        }
        return switch (status) {
            case ETHNOSTATE -> memberRace.equals(stateRace) ? 1.0 : 0.0;
            case DOMINANT -> memberRace.equals(stateRace) ? 0.5 : 0.0;
            case MELTING_POT -> 0.5;
            default -> 0.0;
        };
    }

    /**
     * Drawback multiplier at a given synergy strength: interpolates from 1.0
     * (no synergy, full drawback) to fullFactor (full strength, drawback
     * scaled). At strength 0.5 the drawback sits halfway - e.g. a factor-0.5
     * drawback at half strength is 0.75. This is the declarative value the
     * Races-side effect engine mirrors; Factions itself applies no Races
     * passive (see RacesHook: there is no API into Races passives).
     */
    public static double drawbackFactor(double fullFactor, double strength) {
        double s = Math.max(0.0, Math.min(1.0, strength));
        return 1.0 - s * (1.0 - fullFactor);
    }

    /** Vampire sunlight damage multiplier at this synergy strength (1.0 in a vampire ethnostate homeland = halved). */
    public static double vampireSunlightFactor(double strength) {
        return drawbackFactor(VAMPIRE_SUNLIGHT_FACTOR, strength);
    }

    /** Werewolf night hunger-drain multiplier at this synergy strength (1.0 in a werewolf ethnostate homeland = halved). */
    public static double werewolfHungerFactor(double strength) {
        return drawbackFactor(WEREWOLF_HUNGER_FACTOR, strength);
    }

    /** True when the member resolves as a homeland member (any synergy strength above zero). */
    public static boolean isHomelandMember(CompositionStatus status, String stateRace, String memberRace) {
        return strengthFor(status, stateRace, memberRace) > 0.0;
    }

    /** Scale a full-strength effect magnitude by a member's synergy strength. */
    public static double scaled(double baseValue, double strength) {
        return baseValue * strength;
    }
}

package com.argutus.factions.logic;

import java.util.Locale;
import java.util.Set;

/**
 * Subrace Unity, generalized (v1.6.15): EFFECTIVE RACE = the carried
 * subrace (VAMPIRE or WEREWOLF) when one is carried, else the base race.
 * Pure mirror of ArgutusRaces' SubraceLogic.effectiveRaceId so Factions'
 * composition/homeland math and tests resolve identity identically to the
 * Races-side source of truth. At runtime Factions does not recompute this:
 * it reads RaceManager#getEffectiveRace via RacesHook, whose returned enum
 * name already IS this resolution - this class exists so the rule is
 * stated, and unit-tested, in one place on the Factions side.
 */
public final class SubraceUnity {

    /** Carried subraces that replace the base race as the effective race. */
    public static final Set<String> CARRIED_SUBRACES = Set.of("vampire", "werewolf");

    private SubraceUnity() {
    }

    private static String norm(String id) {
        return id == null ? null : id.trim().toLowerCase(Locale.ROOT);
    }

    /** True when the id names a carried subrace (vampire / werewolf), case-insensitive. */
    public static boolean isCarriedSubrace(String id) {
        String n = norm(id);
        return n != null && CARRIED_SUBRACES.contains(n);
    }

    /**
     * Effective race id (lowercase): the carried subrace when subraceId is
     * VAMPIRE or WEREWOLF, else the base race id. Null in, null out when
     * neither resolves.
     */
    public static String effectiveRaceId(String baseRaceId, String subraceId) {
        if (isCarriedSubrace(subraceId)) {
            return norm(subraceId);
        }
        return norm(baseRaceId);
    }
}

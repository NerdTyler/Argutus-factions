package com.argutus.factions.logic;

import com.argutus.factions.model.CompositionStatus;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HomelandSynergyTest {

    @Test
    void ethnostateStateRaceGetsFullStrength() {
        assertEquals(1.0, HomelandSynergy.strengthFor(CompositionStatus.ETHNOSTATE, "demon", "demon"), 0.001);
    }

    @Test
    void ethnostateHonoraryRaceGetsZero() {
        // honorary citizens get no homeland synergy at all
        assertEquals(0.0, HomelandSynergy.strengthFor(CompositionStatus.ETHNOSTATE, "demon", "elf"), 0.001);
    }

    @Test
    void dominantStateRaceGetsHalfOthersZero() {
        assertEquals(0.5, HomelandSynergy.strengthFor(CompositionStatus.DOMINANT, "demon", "demon"), 0.001);
        assertEquals(0.0, HomelandSynergy.strengthFor(CompositionStatus.DOMINANT, "demon", "orc"), 0.001);
    }

    @Test
    void meltingPotGivesHalfStrengthToEveryRace() {
        for (String race : List.of("human", "elf", "dwarf", "vampire", "orc", "halfling", "tiefling", "demon", "aarakocra", "treant")) {
            assertEquals(0.5, HomelandSynergy.strengthFor(CompositionStatus.MELTING_POT, "demon", race), 0.001,
                    "melting pot strength for " + race);
        }
    }

    @Test
    void meltingPotNullRaceGetsZero() {
        assertEquals(0.0, HomelandSynergy.strengthFor(CompositionStatus.MELTING_POT, null, null), 0.001);
    }

    @Test
    void foundingAndMixedGiveZero() {
        assertEquals(0.0, HomelandSynergy.strengthFor(CompositionStatus.FOUNDING, "demon", "demon"), 0.001);
        assertEquals(0.0, HomelandSynergy.strengthFor(CompositionStatus.MIXED, "demon", "demon"), 0.001);
    }

    @Test
    void nullMemberRaceAlwaysZero() {
        assertEquals(0.0, HomelandSynergy.strengthFor(CompositionStatus.ETHNOSTATE, "demon", null), 0.001);
        assertEquals(0.0, HomelandSynergy.strengthFor(CompositionStatus.DOMINANT, "demon", null), 0.001);
        assertEquals(0.0, HomelandSynergy.strengthFor(null, "demon", "demon"), 0.001);
    }

    @Test
    void scaledMultipliesBaseByStrength() {
        assertEquals(0.15, HomelandSynergy.scaled(HomelandSynergy.HALFLING_CROP_DOUBLE_CHANCE, 1.0), 0.001);
        assertEquals(0.075, HomelandSynergy.scaled(HomelandSynergy.HALFLING_CROP_DOUBLE_CHANCE, 0.5), 0.001);
        assertEquals(0.0, HomelandSynergy.scaled(HomelandSynergy.HUMAN_JOB_BONUS, 0.0), 0.001);
    }

    @Test
    void fullStrengthConstantsMatchSpec() {
        assertEquals(0.05, HomelandSynergy.HUMAN_JOB_BONUS, 0.001);
        assertEquals(0.05, HomelandSynergy.ELF_SPEED_BONUS, 0.001);
        assertEquals(0.10, HomelandSynergy.DWARF_ORE_DOUBLE_CHANCE, 0.001);
        assertEquals(0.5, HomelandSynergy.VAMPIRE_SUNLIGHT_FACTOR, 0.001);
        assertEquals(0.05, HomelandSynergy.ORC_MELEE_BONUS, 0.001);
        assertEquals(0.15, HomelandSynergy.HALFLING_CROP_DOUBLE_CHANCE, 0.001);
        assertEquals(0.10, HomelandSynergy.TIEFLING_REBUKE_BONUS, 0.001);
        assertEquals(0.5, HomelandSynergy.DEMON_WATER_FACTOR, 0.001);
        assertEquals(0.5, HomelandSynergy.AARAKOCRA_HUNGER_FACTOR, 0.001);
        assertEquals(12, HomelandSynergy.TREANT_RADIUS_FULL);
        assertEquals(8, HomelandSynergy.TREANT_RADIUS_BASE);
    }
}

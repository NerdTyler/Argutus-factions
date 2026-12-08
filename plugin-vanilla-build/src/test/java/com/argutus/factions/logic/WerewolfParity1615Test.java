package com.argutus.factions.logic;

import com.argutus.factions.model.CompositionStatus;
import com.argutus.factions.model.Faction;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Werewolf parity (v1.6.15): Subrace Unity generalized to WEREWOLF,
 * werewolf ethnostate composition counting, werewolfWelcome policy
 * (default + toggle + persistence wiring), and homeland membership
 * resolution for werewolf-effective members.
 */
class WerewolfParity1615Test {

    // ---- effective-race resolution ----

    @Test
    void werewolfCarrierResolvesAsWerewolf() {
        assertEquals("werewolf", SubraceUnity.effectiveRaceId("elf", "WEREWOLF"));
        assertEquals("werewolf", SubraceUnity.effectiveRaceId("human", "werewolf"));
        assertEquals("werewolf", SubraceUnity.effectiveRaceId(null, "Werewolf"));
    }

    @Test
    void vampireCarrierStillResolvesAsVampire() {
        assertEquals("vampire", SubraceUnity.effectiveRaceId("treant", "VAMPIRE"));
        assertEquals("vampire", SubraceUnity.effectiveRaceId("elf", "vampire"));
    }

    @Test
    void noSubraceResolvesAsBaseRace() {
        assertEquals("elf", SubraceUnity.effectiveRaceId("ELF", null));
        assertEquals("orc", SubraceUnity.effectiveRaceId("orc", ""));
        assertNull(SubraceUnity.effectiveRaceId(null, null));
    }

    @Test
    void carriedSubraceSetIsExactlyVampireAndWerewolf() {
        assertTrue(SubraceUnity.isCarriedSubrace("VAMPIRE"));
        assertTrue(SubraceUnity.isCarriedSubrace("werewolf"));
        assertFalse(SubraceUnity.isCarriedSubrace("elf"));
        assertFalse(SubraceUnity.isCarriedSubrace(null));
    }

    // ---- composition counting: werewolf ethnostate ----

    @Test
    void werewolfEthnostateCountsWerewolfEffectiveMembers() {
        CompositionMath.Result r = CompositionMath.classify(Map.of("werewolf", 9, "elf", 1));
        assertEquals(CompositionStatus.ETHNOSTATE, r.status());
        assertEquals("werewolf", r.stateRace());
        assertEquals(0.90, r.stateShare(), 0.001);
    }

    @Test
    void werewolfDominantAndMixedMirrorVampireThresholds() {
        assertEquals(CompositionStatus.DOMINANT,
                CompositionMath.classify(Map.of("werewolf", 8, "elf", 2)).status());
        assertEquals(CompositionStatus.MIXED,
                CompositionMath.classify(Map.of("werewolf", 2, "elf", 2, "orc", 1)).status());
        // byte-for-byte parity with the vampire shape at the same counts
        assertEquals(CompositionMath.classify(Map.of("vampire", 9, "elf", 1)).status(),
                CompositionMath.classify(Map.of("werewolf", 9, "elf", 1)).status());
    }

    @Test
    void werewolfHonoraryCitizenMirrorsVampire() {
        assertTrue(CompositionMath.honoraryCitizen(CompositionStatus.ETHNOSTATE, "werewolf", "elf"));
        assertFalse(CompositionMath.honoraryCitizen(CompositionStatus.ETHNOSTATE, "werewolf", "werewolf"));
    }

    // ---- werewolfWelcome policy ----

    private Faction faction() {
        return new Faction(UUID.randomUUID(), "Pact", "monarchy", "King",
                UUID.randomUUID(), 1_700_000_000_000L);
    }

    @Test
    void werewolfWelcomeDefaultsOffLikeVampireWelcome() {
        Faction f = faction();
        assertFalse(f.werewolfWelcome());
        assertFalse(f.vampireWelcome());
    }

    @Test
    void werewolfWelcomeTogglesIndependentlyOfVampireWelcome() {
        Faction f = faction();
        f.setWerewolfWelcome(true);
        assertTrue(f.werewolfWelcome());
        assertFalse(f.vampireWelcome());
        f.setVampireWelcome(true);
        f.setWerewolfWelcome(false);
        assertFalse(f.werewolfWelcome());
        assertTrue(f.vampireWelcome());
    }

    @Test
    void werewolfWelcomePersistenceWiringMirrorsVampire() throws Exception {
        String store = Files.readString(Path.of(
                "src/main/java/com/argutus/factions/store/FactionStore.java"));
        assertTrue(store.contains("yaml.set(base + \"werewolf-welcome\", f.werewolfWelcome())"),
                "store must save werewolf-welcome");
        assertTrue(store.contains("f.setWerewolfWelcome(yaml.getBoolean(base + \"werewolf-welcome\", false))"),
                "store must load werewolf-welcome with default false, mirroring vampire-welcome");
    }

    @Test
    void werewolfWelcomeCommandAndGuiWiringExists() throws Exception {
        String cmd = Files.readString(Path.of(
                "src/main/java/com/argutus/factions/command/FCommand.java"));
        assertTrue(cmd.contains("werewolfwelcome"), "command surface must expose werewolfwelcome");
        String menu = Files.readString(Path.of(
                "src/main/java/com/argutus/factions/gui/FactionMenu.java"));
        assertTrue(menu.contains("werewolftoggle"), "GUI must expose the werewolf toggle");
        assertTrue(menu.contains("Werewolves Welcome"), "GUI toggle label must mirror Vampires Welcome");
    }

    // ---- homeland membership resolution for werewolf-effective members ----

    @Test
    void werewolfEffectiveMemberIsHomelandMemberOfWerewolfEthnostate() {
        assertEquals(1.0, HomelandSynergy.strengthFor(
                CompositionStatus.ETHNOSTATE, "werewolf", "werewolf"), 0.001);
        assertTrue(HomelandSynergy.isHomelandMember(
                CompositionStatus.ETHNOSTATE, "werewolf", "werewolf"));
        assertEquals(0.5, HomelandSynergy.strengthFor(
                CompositionStatus.DOMINANT, "werewolf", "werewolf"), 0.001);
        assertTrue(HomelandSynergy.isHomelandMember(
                CompositionStatus.DOMINANT, "werewolf", "werewolf"));
    }

    @Test
    void werewolfMemberGetsNoSynergyInOtherEthnostate() {
        assertEquals(0.0, HomelandSynergy.strengthFor(
                CompositionStatus.ETHNOSTATE, "vampire", "werewolf"), 0.001);
        assertFalse(HomelandSynergy.isHomelandMember(
                CompositionStatus.ETHNOSTATE, "vampire", "werewolf"));
        assertFalse(HomelandSynergy.isHomelandMember(
                CompositionStatus.ETHNOSTATE, "werewolf", "elf"));
    }

    @Test
    void werewolfHungerDrawbackHalvedAtFullStrength() {
        assertEquals(0.5, HomelandSynergy.WEREWOLF_HUNGER_FACTOR, 0.001);
        assertEquals(0.5, HomelandSynergy.werewolfHungerFactor(1.0), 0.001);
        assertEquals(0.75, HomelandSynergy.werewolfHungerFactor(0.5), 0.001);
        assertEquals(1.0, HomelandSynergy.werewolfHungerFactor(0.0), 0.001);
        // exact mirror of the vampire sunlight seam
        assertEquals(HomelandSynergy.vampireSunlightFactor(1.0),
                HomelandSynergy.werewolfHungerFactor(1.0), 0.001);
        assertEquals(HomelandSynergy.vampireSunlightFactor(0.5),
                HomelandSynergy.werewolfHungerFactor(0.5), 0.001);
    }
}

package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Territory alerts (1.6.13): the boundary-change contract — notify on
 * owner CHANGE only, never inside one claim; company land (the inner
 * claim) takes precedence over the faction landlord beneath it.
 */
class TerritoryLogicTest {

    private static final UUID ARGUTUS = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID RESURECTION = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
    private static final UUID MECCORP = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    private static final UUID ASHENWORKS = UUID.fromString("00000000-0000-0000-0000-0000000000b2");

    private static TerritoryLogic.Owner faction(UUID id, String name) {
        return id == null ? TerritoryLogic.Owner.NONE : new TerritoryLogic.Owner(id, name);
    }

    private static TerritoryLogic.Owner company(UUID id, String name) {
        return id == null ? TerritoryLogic.Owner.NONE : new TerritoryLogic.Owner(id, name);
    }

    private static TerritoryLogic.Territory t(UUID factionId, String factionName, UUID companyId, String companyName) {
        return new TerritoryLogic.Territory(faction(factionId, factionName), company(companyId, companyName));
    }

    private static final TerritoryLogic.Territory WILD = TerritoryLogic.Territory.WILDERNESS;
    private static final TerritoryLogic.Territory ARGUTUS_LAND = t(ARGUTUS, "Argutus", null, null);
    private static final TerritoryLogic.Territory RESURECTION_LAND = t(RESURECTION, "Resurection", null, null);
    private static final TerritoryLogic.Territory MEC_PLOT = t(ARGUTUS, "Argutus", MECCORP, "MecCorp");
    private static final TerritoryLogic.Territory MEC_WILD_PLOT = t(null, null, MECCORP, "MecCorp");
    private static final TerritoryLogic.Territory ASHEN_PLOT_RES = t(RESURECTION, "Resurection", ASHENWORKS, "AshenWorks");

    @Test
    void noChangeNoLines() {
        assertTrue(TerritoryLogic.transition(WILD, WILD).isEmpty());
        assertTrue(TerritoryLogic.transition(ARGUTUS_LAND, ARGUTUS_LAND).isEmpty());
        assertTrue(TerritoryLogic.transition(MEC_PLOT, MEC_PLOT).isEmpty());
    }

    @Test
    void renameUnderfootIsNotACrossing() {
        // Same ids, new display names: the border did not move.
        TerritoryLogic.Territory renamed = t(ARGUTUS, "Argutus Prime", MECCORP, "MecCorp II");
        assertTrue(TerritoryLogic.transition(MEC_PLOT, renamed).isEmpty());
    }

    @Test
    void wildernessToFaction() {
        assertEquals(List.of("&eEntered &6Argutus &eterritory"),
                TerritoryLogic.transition(WILD, ARGUTUS_LAND));
    }

    @Test
    void factionToWildernessIsJustTheLeaveLine() {
        assertEquals(List.of("&7Left &6Argutus &7territory"),
                TerritoryLogic.transition(ARGUTUS_LAND, WILD));
    }

    @Test
    void factionToFactionDirectCrossingLeavesThenEnters() {
        assertEquals(List.of("&7Left &6Argutus &7territory", "&eEntered &6Resurection &eterritory"),
                TerritoryLogic.transition(ARGUTUS_LAND, RESURECTION_LAND));
    }

    @Test
    void wildernessToCompanyClaim() {
        assertEquals(List.of("&eEntered &6MecCorp &eland"),
                TerritoryLogic.transition(WILD, MEC_WILD_PLOT));
    }

    @Test
    void companyClaimToWilderness() {
        assertEquals(List.of("&7Left &6MecCorp &7land"),
                TerritoryLogic.transition(MEC_WILD_PLOT, WILD));
    }

    @Test
    void wildernessToCompanyPlotInsideFactionNamesTheCompanyOnly() {
        // The plot sits in Argutus, but the company is the territory entered.
        assertEquals(List.of("&eEntered &6MecCorp &eland"),
                TerritoryLogic.transition(WILD, MEC_PLOT));
    }

    @Test
    void factionLandToCompanyPlotSameFaction() {
        assertEquals(List.of("&eEntered &6MecCorp &eland"),
                TerritoryLogic.transition(ARGUTUS_LAND, MEC_PLOT));
    }

    @Test
    void companyPlotToSurroundingFactionLandSameFaction() {
        // Still in Argutus: no "Entered Argutus" — only the plot was left.
        assertEquals(List.of("&7Left &6MecCorp &7land"),
                TerritoryLogic.transition(MEC_PLOT, ARGUTUS_LAND));
    }

    @Test
    void companyToCompanyAcrossFactionsCompanyLinesOnly() {
        // Precedence: the company change is the headline; the landlord
        // change underneath it is not announced separately.
        assertEquals(List.of("&7Left &6MecCorp &7land", "&eEntered &6AshenWorks &eland"),
                TerritoryLogic.transition(MEC_PLOT, ASHEN_PLOT_RES));
    }

    @Test
    void companyPlotToBareLandOfAnotherFaction() {
        // Off company land entirely, into a different faction's bare
        // land: the leave line for the plot, then the faction entered.
        assertEquals(List.of("&7Left &6MecCorp &7land", "&eEntered &6Resurection &eterritory"),
                TerritoryLogic.transition(MEC_PLOT, RESURECTION_LAND));
    }

    @Test
    void companyPlotStraightToWilderness() {
        // The plot was at the faction's edge: leaving it leaves
        // everything, and the one leave line says so.
        assertEquals(List.of("&7Left &6MecCorp &7land"),
                TerritoryLogic.transition(MEC_PLOT, WILD));
    }

    @Test
    void bareFactionLandToCompanyPlotInAnotherFaction() {
        assertEquals(List.of("&eEntered &6AshenWorks &eland"),
                TerritoryLogic.transition(ARGUTUS_LAND, ASHEN_PLOT_RES));
    }

    @Test
    void landlordChangeUnderUnchangedCompanyIsSilent() {
        // Same company's claims on both sides of a faction border: the
        // player never left company land.
        TerritoryLogic.Territory sameCompanyOtherLord = t(RESURECTION, "Resurection", MECCORP, "MecCorp");
        assertTrue(TerritoryLogic.transition(MEC_PLOT, sameCompanyOtherLord).isEmpty());
    }

    @Test
    void nullTerritoryReadsAsWilderness() {
        assertEquals(List.of("&eEntered &6Argutus &eterritory"),
                TerritoryLogic.transition(null, ARGUTUS_LAND));
        assertEquals(List.of("&7Left &6Argutus &7territory"),
                TerritoryLogic.transition(ARGUTUS_LAND, null));
        assertTrue(TerritoryLogic.transition(null, null).isEmpty());
    }
}

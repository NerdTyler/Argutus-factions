package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClaimMapTest {

    private static final UUID OWN = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID ARGUTUS = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID RESURECTION = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final UUID ASHEN = UUID.fromString("00000000-0000-0000-0000-000000000004");

    private static Map<UUID, String> names() {
        Map<UUID, String> names = new HashMap<>();
        names.put(OWN, "Mine");
        names.put(ARGUTUS, "Argutus");
        names.put(RESURECTION, "Resurection");
        names.put(ASHEN, "Ashen");
        return names;
    }

    /** Fixture: around chunk (10, -5) in world - own NW, Argutus center+east, Resurection south, one claim in another world. */
    private static Map<String, UUID> fixtureOwners() {
        Map<UUID, Set<String>> byFaction = new HashMap<>();
        byFaction.put(OWN, Set.of("world:9:-6"));
        byFaction.put(ARGUTUS, Set.of("world:10:-5", "world:11:-5"));
        byFaction.put(RESURECTION, Set.of("world:10:-4", "world_nether:10:-5"));
        return ClaimMap.ownerIndex(byFaction);
    }

    @Test
    void parseRoundTripsAndRejectsMalformed() {
        ClaimMap.Coord c = ClaimMap.parse("world:-12:7");
        assertEquals("world", c.world());
        assertEquals(-12, c.cx());
        assertEquals(7, c.cz());
        assertEquals("world:-12:7", c.key());
        assertNull(ClaimMap.parse("nonsense"));
        assertNull(ClaimMap.parse("world:x:1"));
        assertNull(ClaimMap.parse(null));
    }

    @Test
    void blockMathUsesChunkCornerAndCenter() {
        ClaimMap.Coord c = new ClaimMap.Coord("world", -2, 3);
        assertEquals(-32, c.blockX());
        assertEquals(48, c.blockZ());
        assertEquals(-24, c.centerBlockX());
        assertEquals(56, c.centerBlockZ());
    }

    @Test
    void parseAllSortsByWorldThenNorthToSouthThenWestToEast() {
        List<ClaimMap.Coord> sorted = ClaimMap.parseAll(
                List.of("world:5:2", "world:-1:2", "world:0:-3", "nether:0:0", "junk"));
        assertEquals(List.of("nether:0:0", "world:0:-3", "world:-1:2", "world:5:2"),
                sorted.stream().map(ClaimMap.Coord::key).toList());
    }

    @Test
    void gridCategorizesOwnOtherUnclaimedAndMarksCenter() {
        List<List<ClaimMap.Cell>> grid = ClaimMap.grid("world", 10, -5, 1, 1,
                fixtureOwners(), names());
        assertEquals(3, grid.size());
        assertEquals(3, grid.get(0).size());
        // North row first: dz=-1 -> cz=-6; own claim at (9,-6) is the west cell.
        assertEquals(ClaimMap.Kind.OWN, grid.get(0).get(0).kind(OWN));
        assertEquals(ClaimMap.Kind.UNCLAIMED, grid.get(0).get(1).kind(OWN));
        // Center cell: Argutus land, marked as the viewer's position.
        ClaimMap.Cell center = grid.get(1).get(1);
        assertTrue(center.center());
        assertEquals(ClaimMap.Kind.OTHER, center.kind(OWN));
        assertEquals("Argutus", center.ownerName());
        // South row: Resurection at (10,-4).
        assertEquals(ClaimMap.Kind.OTHER, grid.get(2).get(1).kind(OWN));
        // A factionless viewer sees Argutus land as OTHER too, own land as OTHER.
        assertEquals(ClaimMap.Kind.OTHER, grid.get(0).get(0).kind(null));
    }

    @Test
    void gridIgnoresClaimsInOtherWorlds() {
        List<List<ClaimMap.Cell>> grid = ClaimMap.grid("world_nether", 10, -5, 0, 0,
                fixtureOwners(), names());
        assertEquals("Resurection", grid.get(0).get(0).ownerName());
        List<List<ClaimMap.Cell>> overworld = ClaimMap.grid("world", 10, -5, 0, 0,
                fixtureOwners(), names());
        assertEquals("Argutus", overworld.get(0).get(0).ownerName());
    }

    @Test
    void symbolsAreDeterministicAndResolveInitialCollisions() {
        // Argutus and Ashen both start with A; sorted by name, Argutus gets A, Ashen the next free letter of its name (S).
        List<UUID> others = ClaimMap.otherFactions(
                ClaimMap.grid("world", 10, -5, 4, 2, fixtureOwners(), names()), OWN, names());
        Map<UUID, Character> syms = ClaimMap.symbols(
                List.of(ARGUTUS, RESURECTION, ASHEN), names());
        assertEquals('A', syms.get(ARGUTUS));
        assertEquals('R', syms.get(RESURECTION));
        assertEquals('S', syms.get(ASHEN));
        // Reserved symbols are never handed out.
        assertTrue(!syms.containsValue(ClaimMap.OWN_SYMBOL));
        assertTrue(!syms.containsValue(ClaimMap.UNCLAIMED_SYMBOL));
        assertTrue(!syms.containsValue(ClaimMap.CENTER_SYMBOL));
        assertEquals(2, others.size()); // only Argutus + Resurection own cells in the fixture window
    }

    @Test
    void asciiRowsShapeCenterAndOrientation() {
        Map<String, UUID> owners = fixtureOwners();
        List<List<ClaimMap.Cell>> grid = ClaimMap.grid("world", 10, -5, 1, 1, owners, names());
        Map<UUID, Character> syms = ClaimMap.symbols(
                ClaimMap.otherFactions(grid, OWN, names()), names());
        List<String> rows = ClaimMap.asciiRows(grid, OWN, syms);
        assertEquals(3, rows.size());
        // North row (cz=-6): own '#', then wilderness.
        assertEquals("#..", rows.get(0));
        // Middle row: wilderness, center '+' (Argutus chunk under the viewer), Argutus 'A'.
        assertEquals(".+A", rows.get(1));
        // South row: Resurection 'R' under the center column.
        assertEquals(".R.", rows.get(2));
    }

    @Test
    void legendNamesCenterOwnerOwnFactionOthersAndUnclaimed() {
        Map<String, UUID> owners = fixtureOwners();
        List<List<ClaimMap.Cell>> grid = ClaimMap.grid("world", 10, -5, 1, 1, owners, names());
        Map<UUID, Character> syms = ClaimMap.symbols(
                ClaimMap.otherFactions(grid, OWN, names()), names());
        List<ClaimMap.LegendEntry> legend = ClaimMap.legend(grid, OWN, names(), syms);
        assertEquals('+', legend.get(0).symbol());
        assertTrue(legend.get(0).label().contains("Argutus")); // center chunk is Argutus land
        assertTrue(legend.stream().anyMatch(e -> e.symbol() == '#' && e.label().contains("Mine")));
        assertTrue(legend.stream().anyMatch(e -> e.symbol() == 'A' && e.label().equals("Argutus")));
        assertTrue(legend.stream().anyMatch(e -> e.symbol() == 'R' && e.label().equals("Resurection")));
        assertEquals('.', legend.get(legend.size() - 1).symbol());
    }

    @Test
    void legendForFactionlessViewerHasNoOwnEntry() {
        Map<String, UUID> owners = fixtureOwners();
        List<List<ClaimMap.Cell>> grid = ClaimMap.grid("world", 10, -5, 1, 1, owners, names());
        Map<UUID, Character> syms = ClaimMap.symbols(
                ClaimMap.otherFactions(grid, null, names()), names());
        List<ClaimMap.LegendEntry> legend = ClaimMap.legend(grid, null, names(), syms);
        assertTrue(legend.stream().noneMatch(e -> e.symbol() == '#'));
    }

    @Test
    void claimLineLabelsNativeAndDerivedCoords() {
        String line = ClaimMap.claimLine(new ClaimMap.Coord("world", -2, 3));
        assertEquals("world - chunk (-2, 3) - blocks (-32, 48) to (-17, 63), center (-24, 56)", line);
    }

    @Test
    void clampsKeepTheGridInsideTheInventory() {
        assertEquals(4, ClaimMap.clampHalfWidth(99));
        assertEquals(1, ClaimMap.clampHalfWidth(0));
        assertEquals(2, ClaimMap.clampHalfHeight(99));
        assertEquals(1, ClaimMap.clampHalfHeight(-3));
        assertEquals(4, ClaimMap.clampHalfWidth(4));
        assertEquals(2, ClaimMap.clampHalfHeight(2));
    }
}

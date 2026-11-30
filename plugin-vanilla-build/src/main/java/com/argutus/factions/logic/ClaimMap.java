package com.argutus.factions.logic;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pure logic for the claim viewer (v1.5.1): chunk-map grids, ASCII
 * rendering, symbol assignment and claim-list formatting, shared by the
 * /f hub GUI (Claim Map panel) and the text commands (/f map, /f claims)
 * so both surfaces always show the same picture.
 * SPEC: Core systems (land claims) — this is the read/render layer over
 * the claim state FactionManager maintains.
 *
 * Reads the same claim state Crown's BlueMap political layer renders:
 * each Faction's claims() set of "world:cx:cz" chunk keys (chunk coords),
 * indexed here by owner. No forked claim state. No Bukkit types -
 * unit-testable.
 */
public final class ClaimMap {

    private ClaimMap() {
    }

    public static final char OWN_SYMBOL = '#';
    public static final char UNCLAIMED_SYMBOL = '.';
    public static final char CENTER_SYMBOL = '+';

    /** One claimed (or claimable) chunk, in the claim store's native units. */
    public record Coord(String world, int cx, int cz) {
        public String key() {
            return world + ":" + cx + ":" + cz;
        }

        /** Block coord of the chunk's north-west (min) corner. */
        public int blockX() {
            return cx * 16;
        }

        public int blockZ() {
            return cz * 16;
        }

        /** Block coord of the chunk's center block column. */
        public int centerBlockX() {
            return blockX() + 8;
        }

        public int centerBlockZ() {
            return blockZ() + 8;
        }
    }

    /** Parse a claim-store key ("world:cx:cz"); null when malformed. */
    public static Coord parse(String key) {
        if (key == null) {
            return null;
        }
        String[] parts = key.split(":");
        if (parts.length != 3) {
            return null;
        }
        try {
            return new Coord(parts[0], Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Parse and sort claim keys for list display: by world, then north to
     * south (cz), then west to east (cx). Malformed keys are skipped.
     */
    public static List<Coord> parseAll(Collection<String> keys) {
        List<Coord> out = new ArrayList<>();
        for (String key : keys) {
            Coord c = parse(key);
            if (c != null) {
                out.add(c);
            }
        }
        out.sort(Comparator.comparing(Coord::world)
                .thenComparingInt(Coord::cz)
                .thenComparingInt(Coord::cx));
        return out;
    }

    public enum Kind { OWN, OTHER, UNCLAIMED }

    /** One cell of a chunk-map grid. ownerName is null when unclaimed. */
    public record Cell(Coord coord, UUID ownerId, String ownerName, boolean center) {
        public Kind kind(UUID ownId) {
            if (ownerId == null) {
                return Kind.UNCLAIMED;
            }
            return ownerId.equals(ownId) ? Kind.OWN : Kind.OTHER;
        }
    }

    /**
     * Build a north-up grid of cells centered on a chunk: rows run north
     * (cz - halfH) to south (cz + halfH), columns west to east. Only claims
     * in the given world appear; every other cell is unclaimed wilderness.
     */
    public static List<List<Cell>> grid(String world, int centerCx, int centerCz,
                                        int halfW, int halfH,
                                        Map<String, UUID> claimOwner,
                                        Map<UUID, String> factionNames) {
        List<List<Cell>> rows = new ArrayList<>();
        for (int dz = -halfH; dz <= halfH; dz++) {
            List<Cell> row = new ArrayList<>();
            for (int dx = -halfW; dx <= halfW; dx++) {
                Coord coord = new Coord(world, centerCx + dx, centerCz + dz);
                UUID owner = claimOwner.get(coord.key());
                row.add(new Cell(coord, owner,
                        owner == null ? null : factionNames.get(owner),
                        dx == 0 && dz == 0));
            }
            rows.add(row);
        }
        return rows;
    }

    /**
     * The OTHER factions (not the viewer's own, not unclaimed) owning at
     * least one cell of the grid, in a deterministic order: by faction
     * name (case-insensitive), ties by uuid. Drives both the text symbol
     * assignment and the GUI wool-palette order, so the two surfaces
     * agree about which faction is which.
     */
    public static List<UUID> otherFactions(List<List<Cell>> grid, UUID ownId,
                                           Map<UUID, String> factionNames) {
        Map<UUID, Boolean> seen = new LinkedHashMap<>();
        for (List<Cell> row : grid) {
            for (Cell cell : row) {
                if (cell.ownerId() != null && !cell.ownerId().equals(ownId)) {
                    seen.put(cell.ownerId(), Boolean.TRUE);
                }
            }
        }
        List<UUID> out = new ArrayList<>(seen.keySet());
        out.sort(Comparator
                .comparing((UUID id) -> {
                    String n = factionNames.get(id);
                    return n == null ? "" : n.toLowerCase();
                })
                .thenComparing(UUID::toString));
        return out;
    }

    /**
     * Deterministic one-character map symbol per other faction: the first
     * free letter of the faction's name (upper-cased), then any free
     * letter/digit. '#' (own), '.' (unclaimed) and '+' (center) are
     * reserved and never assigned.
     */
    public static Map<UUID, Character> symbols(List<UUID> others, Map<UUID, String> factionNames) {
        Map<UUID, Character> out = new LinkedHashMap<>();
        java.util.Set<Character> used = new java.util.HashSet<>();
        used.add(OWN_SYMBOL);
        used.add(UNCLAIMED_SYMBOL);
        used.add(CENTER_SYMBOL);
        for (UUID id : others) {
            String name = factionNames.getOrDefault(id, "");
            char chosen = 0;
            for (char c : name.toUpperCase().toCharArray()) {
                if (Character.isLetterOrDigit(c) && !used.contains(c)) {
                    chosen = c;
                    break;
                }
            }
            if (chosen == 0) {
                for (char c : "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789".toCharArray()) {
                    if (!used.contains(c)) {
                        chosen = c;
                        break;
                    }
                }
            }
            if (chosen != 0) {
                out.put(id, chosen);
                used.add(chosen);
            }
        }
        return out;
    }

    /** Plain-text rows for the grid (no color codes): center '+', own '#', others by symbol, unclaimed '.'. */
    public static List<String> asciiRows(List<List<Cell>> grid, UUID ownId,
                                         Map<UUID, Character> symbols) {
        List<String> rows = new ArrayList<>();
        for (List<Cell> row : grid) {
            StringBuilder sb = new StringBuilder();
            for (Cell cell : row) {
                if (cell.center()) {
                    sb.append(CENTER_SYMBOL);
                } else if (cell.ownerId() == null) {
                    sb.append(UNCLAIMED_SYMBOL);
                } else if (cell.ownerId().equals(ownId)) {
                    sb.append(OWN_SYMBOL);
                } else {
                    sb.append(symbols.getOrDefault(cell.ownerId(), '?'));
                }
            }
            rows.add(sb.toString());
        }
        return rows;
    }

    public record LegendEntry(char symbol, String label) {
    }

    /**
     * Legend for a grid, in reading order: the center marker (naming the
     * owner of the chunk the viewer stands on), the viewer's own faction
     * (only when it owns a cell in view), each other faction present,
     * then unclaimed.
     */
    public static List<LegendEntry> legend(List<List<Cell>> grid, UUID ownId,
                                           Map<UUID, String> factionNames,
                                           Map<UUID, Character> symbols) {
        List<LegendEntry> out = new ArrayList<>();
        Cell center = null;
        boolean ownPresent = false;
        for (List<Cell> row : grid) {
            for (Cell cell : row) {
                if (cell.center()) {
                    center = cell;
                }
                if (cell.ownerId() != null && cell.ownerId().equals(ownId)) {
                    ownPresent = true;
                }
            }
        }
        if (center != null) {
            out.add(new LegendEntry(CENTER_SYMBOL, "your position - this chunk is "
                    + (center.ownerName() == null ? "unclaimed wilderness"
                    : "owned by " + center.ownerName())));
        }
        if (ownPresent && ownId != null) {
            out.add(new LegendEntry(OWN_SYMBOL, "your faction"
                    + (factionNames.get(ownId) != null ? " (" + factionNames.get(ownId) + ")" : "")));
        }
        for (UUID id : otherFactions(grid, ownId, factionNames)) {
            Character sym = symbols.get(id);
            if (sym != null) {
                out.add(new LegendEntry(sym, factionNames.getOrDefault(id, "unknown faction")));
            }
        }
        out.add(new LegendEntry(UNCLAIMED_SYMBOL, "unclaimed"));
        return out;
    }

    /** One honest list line: native chunk coords plus the derived block range and center, all labelled. */
    public static String claimLine(Coord c) {
        return c.world() + " - chunk (" + c.cx() + ", " + c.cz() + ") - blocks ("
                + c.blockX() + ", " + c.blockZ() + ") to (" + (c.blockX() + 15) + ", "
                + (c.blockZ() + 15) + "), center (" + c.centerBlockX() + ", " + c.centerBlockZ() + ")";
    }

    /** GUI grid is one inventory row wide (9), so the half-width caps at 4. */
    public static int clampHalfWidth(int value) {
        return Math.max(1, Math.min(4, value));
    }

    /** GUI grid has 5 chunk rows above the nav row, so the half-height caps at 2. */
    public static int clampHalfHeight(int value) {
        return Math.max(1, Math.min(2, value));
    }

    /** Build the owner index (claim key -> faction id) from faction claim sets - the Crown/BlueMap derivation. */
    public static Map<String, UUID> ownerIndex(Map<UUID, ? extends Collection<String>> claimsByFaction) {
        Map<String, UUID> out = new HashMap<>();
        for (Map.Entry<UUID, ? extends Collection<String>> e : claimsByFaction.entrySet()) {
            for (String key : e.getValue()) {
                out.put(key, e.getKey());
            }
        }
        return out;
    }
}

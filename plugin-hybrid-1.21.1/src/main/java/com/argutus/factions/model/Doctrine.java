package com.argutus.factions.model;

import java.util.List;

/**
 * Doctrines (SPEC flavor layer): one per faction, one small +/- pair from ONE
 * balance table. Picked at creation; changing costs 250 with a 7-day cooldown.
 * Effect numbers live in logic.DoctrineEffects; this enum is identity + menu text.
 */
public enum Doctrine {

    NONE("None", List.of("No doctrine. The faction takes no flavour stance.")),
    MILITARIST("Militarist", List.of(
            "+5% PvP damage in enemy/neutral land.",
            "- AuctionHouse fees +5 points (flavour tax on warmongers).")),
    MERCANTILE("Mercantile", List.of(
            "+5% on market/AuctionHouse sell prices (where hooks allow).",
            "- Land upkeep +10%.")),
    AGRARIAN("Agrarian", List.of(
            "+10% crop yields and Farmer payouts in faction land (where hooks allow).",
            "- Mining/Woodcutting/Digging payouts -5% (where hooks allow).")),
    INDUSTRIAL("Industrial", List.of(
            "+10% Miner/Woodcutter/Digger payouts (where hooks allow).",
            "- Crop yields -10% in faction land (where hooks allow).")),
    SCHOLARLY("Scholarly", List.of(
            "+10% XP gain (counts toward the global +50% XP cap).",
            "- PvP damage dealt -5%.")),
    ASCETIC("Ascetic", List.of(
            "Land upkeep -20%.",
            "- Weekly tax rate capped at 12% (governments with fixed/floored tax above the cap cannot take it, per config)."));

    private final String display;
    private final List<String> menuLines;

    Doctrine(String display, List<String> menuLines) {
        this.display = display;
        this.menuLines = menuLines;
    }

    public String display() {
        return display;
    }

    public List<String> menuLines() {
        return menuLines;
    }

    public String id() {
        return name().toLowerCase();
    }

    public static Doctrine fromId(String id) {
        if (id == null) {
            return NONE;
        }
        try {
            return Doctrine.valueOf(id.toUpperCase());
        } catch (IllegalArgumentException e) {
            return NONE;
        }
    }
}

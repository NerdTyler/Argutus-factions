package com.argutus.factions.logic;

import com.argutus.factions.model.Doctrine;

/** Pure doctrine effect numbers (SPEC: doctrines balance table). No Bukkit types. */
public final class DoctrineEffects {

    private DoctrineEffects() {
    }

    /** XP gain bonus: Scholarly +10%, everything else 0. Counts toward the global XP cap. */
    public static double xpBonus(String id) {
        return Doctrine.fromId(id) == Doctrine.SCHOLARLY ? 0.10 : 0.0;
    }

    /** PvP damage bonus: Militarist +5%, Scholarly -5%, everything else 0. */
    public static double pvpDamageBonus(String id) {
        return switch (Doctrine.fromId(id)) {
            case MILITARIST -> 0.05;
            case SCHOLARLY -> -0.05;
            default -> 0.0;
        };
    }

    /** Land upkeep multiplier: Mercantile 1.10 (+10%), Ascetic 0.80 (-20%), everything else 1.0. */
    public static double upkeepMultiplier(String id) {
        return switch (Doctrine.fromId(id)) {
            case MERCANTILE -> 1.10;
            case ASCETIC -> 0.80;
            default -> 1.0;
        };
    }

    /** Weekly tax rate cap: Ascetic caps at 12%; other doctrines have no cap. */
    public static double taxCap(String id) {
        return Doctrine.fromId(id) == Doctrine.ASCETIC ? 0.12 : Double.MAX_VALUE;
    }

    /**
     * Ascetic is unavailable to governments whose tax is fixed or floored ABOVE its
     * 12% cap: it is allowed exactly when the government can actually sit at <= 0.12.
     * A Fascist floored at 0.10 CAN take it (pinned 10-12%); a Junta fixed at 0.15
     * and a Collective fixed at 0.40 cannot. Decided by govMinTax alone.
     */
    public static boolean asceticAllowed(String governmentId, double govMinTax, double govFixedOrDefaultTax) {
        return govMinTax <= 0.12;
    }
}

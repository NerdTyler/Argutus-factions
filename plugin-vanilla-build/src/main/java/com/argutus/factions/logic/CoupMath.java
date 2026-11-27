package com.argutus.factions.logic;

import com.argutus.factions.model.CompositionStatus;

/** Pure coup math (SPEC: coups - palace, popular and junta officer coups). No Bukkit types. */
public final class CoupMath {

    private CoupMath() {
    }

    /**
     * Signed supporters needed for a palace coup, as a percent of all members.
     * Base 40; an active Incite spy action subtracts 15; a Fascist government at
     * high tax subtracts 10; the target's composition cohesion applies
     * (ETHNOSTATE +15, DOMINANT +5, MELTING_POT -10). Never below 5.
     */
    public static int palacePercent(boolean inciteActive, boolean fascistHighTax, CompositionStatus targetComposition) {
        return Math.max(5, 40 + modifiers(inciteActive, fascistHighTax, targetComposition));
    }

    /** Signed supporters needed for a popular coup: same modifiers on a base of 60. Never below 5. */
    public static int popularPercent(boolean inciteActive, boolean fascistHighTax, CompositionStatus targetComposition) {
        return Math.max(5, 60 + modifiers(inciteActive, fascistHighTax, targetComposition));
    }

    private static int modifiers(boolean inciteActive, boolean fascistHighTax, CompositionStatus targetComposition) {
        int delta = 0;
        if (inciteActive) {
            delta -= 15;
        }
        if (fascistHighTax) {
            delta -= 10;
        }
        delta += CompositionMath.cohesionPoints(targetComposition);
        return delta;
    }

    /** Junta coups are officer coups: percent of OFFICERS who must sign. */
    public static int juntaOfficerPercent() {
        return 30;
    }

    /**
     * Signed supporters required EXCLUDING the plotter: ceil(memberCount * percent / 100),
     * with a hard floor of 2 - a coup always needs at least 2 signed supporters besides the plotter.
     */
    public static int supportersNeeded(int memberCount, int percent) {
        int needed = (int) Math.ceil(Math.max(0, memberCount) * percent / 100.0);
        return Math.max(2, needed);
    }

    /** Signed officer supporters required EXCLUDING the plotter: ceil, with a floor of 1. */
    public static int officerSupportersNeeded(int officerCount, int percent) {
        int needed = (int) Math.ceil(Math.max(0, officerCount) * percent / 100.0);
        return Math.max(1, needed);
    }

    /**
     * A failed coup erupts into civil war when the plotters reached at least 30% support,
     * except against an ETHNOSTATE, whose cohesion raises the bar to 40 (30 + 10).
     */
    public static boolean civilWarOnFailedCoup(int supportPercent, CompositionStatus composition) {
        int threshold = composition == CompositionStatus.ETHNOSTATE ? 40 : 30;
        return supportPercent >= threshold;
    }
}

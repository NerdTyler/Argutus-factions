package com.argutus.factions.logic;

import com.argutus.factions.model.CompositionStatus;

import java.util.Map;

/** Pure racial-composition math (SPEC: Ethnostate vs Melting Pot). No Bukkit types. */
public final class CompositionMath {

    /** Top share at or above which a faction is an ETHNOSTATE (used by classify + nearLine). */
    public static final double ETHNOSTATE_THRESHOLD = 0.90;

    /** Top share at or above which a faction is DOMINANT (used by classify + nearLine). */
    public static final double DOMINANT_THRESHOLD = 0.75;

    private CompositionMath() {
    }

    /** Classification result: status, the state (top) race, its share of members, race and member counts. */
    public record Result(CompositionStatus status, String stateRace, double stateShare,
                         int distinctRaces, int totalMembers) {
    }

    /**
     * Classify a faction from its race counts (race ids are lowercase strings like "demon").
     * Fewer than 4 total members = FOUNDING (state race and share still reported).
     * Otherwise: top share >= 0.90 = ETHNOSTATE; >= 0.75 = DOMINANT;
     * 4+ distinct races with top share <= 0.40 = MELTING_POT; anything else = MIXED.
     * Ties for top race break alphabetically so the result is deterministic.
     */
    public static Result classify(Map<String, Integer> raceCounts) {
        int total = 0;
        int distinct = 0;
        String topRace = null;
        int topCount = 0;
        if (raceCounts != null) {
            for (Map.Entry<String, Integer> e : raceCounts.entrySet()) {
                int count = e.getValue() == null ? 0 : e.getValue();
                if (count <= 0 || e.getKey() == null) {
                    continue;
                }
                total += count;
                distinct++;
                if (count > topCount || (count == topCount && topRace != null && e.getKey().compareTo(topRace) < 0)) {
                    topRace = e.getKey();
                    topCount = count;
                }
            }
        }
        double share = total > 0 ? (double) topCount / total : 0.0;
        CompositionStatus status;
        if (total < 4) {
            status = CompositionStatus.FOUNDING;
        } else if (share >= ETHNOSTATE_THRESHOLD) {
            status = CompositionStatus.ETHNOSTATE;
        } else if (share >= DOMINANT_THRESHOLD) {
            status = CompositionStatus.DOMINANT;
        } else if (distinct >= 4 && share <= 0.40) {
            status = CompositionStatus.MELTING_POT;
        } else {
            status = CompositionStatus.MIXED;
        }
        return new Result(status, topRace, share, distinct, total);
    }

    /**
     * Near-the-line check (v1.4.1): true when an ETHNOSTATE's state share is
     * within band above the ethnostate threshold (share < 0.90 + band), or a
     * DOMINANT faction's share is within band above the dominant threshold
     * (share < 0.75 + band) - i.e. a few departures, or a single cure, could
     * end the status. All other statuses (and null) are never near the line.
     * A negative band is treated as 0.
     */
    public static boolean nearLine(CompositionStatus status, double stateShare, double band) {
        if (status == null) {
            return false;
        }
        double b = Math.max(0.0, band);
        return switch (status) {
            case ETHNOSTATE -> stateShare < ETHNOSTATE_THRESHOLD + b;
            case DOMINANT -> stateShare < DOMINANT_THRESHOLD + b;
            default -> false;
        };
    }

    /** Cohesion points used by coup thresholds: ETHNOSTATE +15, DOMINANT +5, MELTING_POT -10, else 0. */
    public static int cohesionPoints(CompositionStatus status) {
        if (status == null) {
            return 0;
        }
        return switch (status) {
            case ETHNOSTATE -> 15;
            case DOMINANT -> 5;
            case MELTING_POT -> -10;
            default -> 0;
        };
    }

    /** Treasury tax collection factor: a MELTING_POT collects at 0.90, everything else at 1.0. */
    public static double taxCollectionFactor(CompositionStatus status) {
        return status == CompositionStatus.MELTING_POT ? 0.90 : 1.0;
    }

    /** Total treasury collection bonuses from all sources cap at +15%. */
    public static double collectionBonusCap() {
        return 0.15;
    }

    /** Diversity dividend: +1% per distinct race, capped at +8%; none at 0 or fewer races. */
    public static double diversityDividend(int distinctRaces) {
        if (distinctRaces <= 0) {
            return 0.0;
        }
        return Math.min(0.08, 0.01 * distinctRaces);
    }

    /**
     * In an ETHNOSTATE, a member whose race is not the state race is an honorary
     * citizen (second-class). A null member race is NOT honorary - unknown race
     * is not second-class.
     */
    public static boolean honoraryCitizen(CompositionStatus status, String stateRace, String memberRace) {
        return status == CompositionStatus.ETHNOSTATE && memberRace != null && !memberRace.equals(stateRace);
    }
}

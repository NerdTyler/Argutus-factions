package com.argutus.factions.logic;

/** Pure voting math (SPEC: voting engine - majority of votes cast). No Bukkit types. */
public final class VoteMath {

    private VoteMath() {
    }

    /** Majority of votes cast: strictly more yes than no. A tie fails. */
    public static boolean passed(int yes, int no) {
        return yes > no;
    }

    /** A vote can close early when every eligible voter has cast a ballot. */
    public static boolean allVoted(int ballotsCast, int eligibleVoters) {
        return eligibleVoters > 0 && ballotsCast >= eligibleVoters;
    }

    /** Final outcome once closed (by time or by all-voted). No ballots at all = failed. */
    public static boolean outcome(int yes, int no) {
        return (yes + no) > 0 && passed(yes, no);
    }

    /**
     * Supermajority of votes cast: the yes share of all ballots must reach the
     * required fraction (e.g. 0.75 - 3 of 4 passes, 2 of 3 at 0.667 fails).
     * No ballots at all = failed.
     */
    public static boolean passedSupermajority(int yes, int no, double requiredYesFraction) {
        int total = yes + no;
        return total > 0 && yes * 1.0 / total >= requiredYesFraction;
    }
}

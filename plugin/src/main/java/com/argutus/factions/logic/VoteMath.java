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
}

package com.argutus.factions.logic;

/**
 * War auto-peace lapse (R67 ABOLITION, Phase 10): wars no longer
 * self-extinguish on a contest-free lapse. The shipped default is
 * lapse-days <= 0 = NO lapse, ever. A config knob may reintroduce a
 * lapse for a server that wants one; wars otherwise end only by
 * treaty / victory / exhaustion-forced peace.
 */
public final class WarLapseMath {

    private WarLapseMath() {}

    /** True only when a positive lapse is configured AND the war has been inactive that long. */
    public static boolean shouldLapse(long lapseDays, long lastActionMillis, long nowMillis) {
        if (lapseDays <= 0) return false;
        if (lastActionMillis <= 0) return false;
        return nowMillis - lastActionMillis >= lapseDays * 86_400_000L;
    }
}

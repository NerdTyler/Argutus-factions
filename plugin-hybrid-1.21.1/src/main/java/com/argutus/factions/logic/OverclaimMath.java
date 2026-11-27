package com.argutus.factions.logic;

/** Pure overclaim rules (SPEC: war overclaim). No Bukkit types. */
public final class OverclaimMath {

    private OverclaimMath() {
    }

    /**
     * A chunk may be overclaimed only when ALL of these hold: the factions are at
     * war, the target is not the target faction's home chunk, the target still has
     * more than 1 claim (its last claim can never be taken), the chunk is adjacent
     * to the attacker's own claims, and the overclaim cooldown is ready.
     */
    public static boolean canOverclaim(boolean atWar, boolean isTargetHomeChunk, int targetClaimCount,
                                       boolean adjacentToOwnClaims, boolean cooldownReady) {
        return atWar && !isTargetHomeChunk && targetClaimCount > 1 && adjacentToOwnClaims && cooldownReady;
    }
}

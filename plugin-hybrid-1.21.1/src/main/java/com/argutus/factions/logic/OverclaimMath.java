package com.argutus.factions.logic;

/** Pure overclaim rules (SPEC: war overclaim). No Bukkit types. */
public final class OverclaimMath {

    private OverclaimMath() {
    }

    /**
     * A chunk may be overclaimed only when ALL of these hold: the factions are at
     * war, the target is not the target faction's home chunk, the target still has
     * more than 1 claim (its last claim can never be taken), and the overclaim
     * cooldown is ready.
     *
     * <p>ENCLAVES (1.6.3, Tyler's ruling 2026-11-28): there is deliberately NO
     * adjacency term — the seized chunk need not touch the attacker's own land,
     * so a wartime seizure may stand as an enclave inside enemy territory,
     * exactly as a fresh claim may stand anywhere.
     */
    public static boolean canOverclaim(boolean atWar, boolean isTargetHomeChunk, int targetClaimCount,
                                       boolean cooldownReady) {
        return atWar && !isTargetHomeChunk && targetClaimCount > 1 && cooldownReady;
    }
}

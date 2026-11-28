package com.argutus.factions.logic;

/**
 * Espionage ACCESS LEVEL of one faction inside a target faction (Phase 9 seam,
 * NPCs SPEC 25.11 builds its citizen-agent layer on this same model).
 * Derived from infiltrator depth: how deep the deepest live agent sits.
 */
public enum EspionageAccess {
    NONE, RESIDENT, WORKER, OFFICER;

    /** Depth: 0 = not a member of host, 1 = member, 2 = member with reports filed, 3 = officer-ranked in host. */
    public static EspionageAccess fromDepth(int depth) {
        return switch (Math.max(0, Math.min(3, depth))) { case 1 -> RESIDENT; case 2 -> WORKER; case 3 -> OFFICER; default -> NONE; };
    }
    public static EspionageAccess best(EspionageAccess a, EspionageAccess b) {
        return a.ordinal() >= b.ordinal() ? a : b;
    }
}

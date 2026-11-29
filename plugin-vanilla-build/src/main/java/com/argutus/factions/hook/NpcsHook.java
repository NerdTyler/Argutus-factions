package com.argutus.factions.hook;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Best-effort reflective door into ArgutusNPCs (softdepend): the mercenary
 * board itself is NPCs-owned (later wave). This hook only OPENS it when the
 * NPCs plugin exposes a board method; otherwise the /f page says the board
 * is unavailable. Graceful by design.
 *
 * Audit sweep 1.6.2 (HIGH-1/MED-16): hook resolution discipline, following
 * the proven ArgutusNPCs 1.4.2 RetryableHook pattern - TRANSIENT outcomes
 * (target plugin absent, present but not yet enabled, or its manager still
 * null) are NEVER latched and retry on the next call; a partial success
 * never latches the missing remainder; only a GENUINE reflective signature
 * failure against an ENABLED target hard-caches, logged as a genuine
 * failure so it is distinguishable from a transient miss.
 */
public final class NpcsHook {
    private final Logger logger;
    private Object npcsPlugin; private Method openBoard; private boolean resolved;
    private final boolean[] absentWarned = {false};
    private final boolean[] notReadyWarned = {false};
    private final boolean[] citizenAbsentWarned = {false};
    private final boolean[] citizenNotReadyWarned = {false};
    public NpcsHook(Logger logger) { this.logger = logger; }
    private boolean resolve() {
        if (resolved) return npcsPlugin != null;
        Plugin p = HookResolution.presentEnabled(logger, "ArgutusNPCs", "ArgutusNPCs",
                absentWarned, notReadyWarned,
                "mercenary board door is decorative (will retry).", "npcs board hook will retry.");
        if (p == null) return false; // TRANSIENT - never latched
        try {
            Method found = null;
            for (String name : new String[]{"openMercenaryBoard", "openBoard", "openMercenary"}) {
                try { found = p.getClass().getMethod(name, Player.class); break; } catch (NoSuchMethodException ignored) {}
            }
            if (found == null) {
                // Enabled plugin exposing none of the probed board methods:
                // genuine signature outcome - hard-cache, distinctly logged.
                resolved = true;
                logger.info("ArgutusNPCs enabled but exposes no mercenary board method (genuine) - board door stays decorative until restart.");
                return false;
            }
            openBoard = found;
            npcsPlugin = p; resolved = true; return true;
        } catch (RuntimeException e) {
            resolved = true;
            logger.warning("ArgutusNPCs board hook GENUINE failure against the enabled plugin (" + e.getMessage() + ") - cached until restart.");
            return false;
        }
    }
    public boolean mercenaryBoardAvailable() { return resolve() && openBoard != null; }

    // ---- Phase 10: citizen counts for the Traditions tier population (R35) ----
    private Object npcManager; private java.lang.reflect.Method citizensOfMethod; private java.lang.reflect.Method citizenCountMethod; private boolean citizenResolved;
    private boolean resolveCitizens() {
        if (citizenResolved) return citizensOfMethod != null || citizenCountMethod != null;
        Plugin p = HookResolution.presentEnabled(logger, "ArgutusNPCs", "ArgutusNPCs",
                citizenAbsentWarned, citizenNotReadyWarned,
                "citizen counts read 0 (will retry).", "npcs citizen hook will retry.");
        if (p == null) return false; // TRANSIENT - never latched
        try {
            Object mgr = null;
            try { mgr = p.getClass().getMethod("manager").invoke(p); } catch (ReflectiveOperationException ignored) {}
            if (mgr == null && p.getClass().getMethods().length > 0) {
                // Distinguish "manager() exists but returned null" (enable
                // race - TRANSIENT) from "no manager() method" (probe the
                // plugin class itself).
                boolean hasManagerMethod = false;
                try { p.getClass().getMethod("manager"); hasManagerMethod = true; } catch (NoSuchMethodException ignored) {}
                if (hasManagerMethod) {
                    logger.fine("ArgutusNPCs manager() not ready yet - citizen hook retries on next use.");
                    return false; // TRANSIENT manager-null
                }
            }
            Object target = mgr != null ? mgr : p;
            Method count = null, list = null;
            try { count = target.getClass().getMethod("citizenCount", UUID.class); } catch (NoSuchMethodException ignored) {}
            if (count == null) {
                try { list = target.getClass().getMethod("citizensOf", UUID.class); } catch (NoSuchMethodException ignored) {}
            }
            if (count == null && list == null) {
                citizenResolved = true; // GENUINE: enabled target, neither citizen method exists
                logger.info("ArgutusNPCs enabled but exposes no citizenCount/citizensOf method (genuine) - citizen counts read 0 until restart.");
                return false;
            }
            citizenCountMethod = count;
            citizensOfMethod = list;
            npcManager = target;
            citizenResolved = true;
            return true;
        } catch (RuntimeException e) {
            citizenResolved = true;
            logger.warning("ArgutusNPCs citizen hook GENUINE failure against the enabled plugin (" + e.getMessage() + ") - cached until restart.");
            return false;
        }
    }
    /** Citizens of a faction via ArgutusNPCs (NpcManager.citizensOf / citizenCount); 0 when NPCs is absent. */
    public int citizenCount(UUID factionId) {
        if (factionId == null || !resolveCitizens()) return 0;
        try {
            Object target = npcManager != null ? npcManager : Bukkit.getPluginManager().getPlugin("ArgutusNPCs");
            if (citizenCountMethod != null) return ((Number) citizenCountMethod.invoke(target, factionId)).intValue();
            Object list = citizensOfMethod.invoke(target, factionId);
            return list instanceof java.util.Collection<?> c ? c.size() : 0;
        } catch (ReflectiveOperationException | RuntimeException e) { return 0; }
    }
    public boolean openMercenaryBoard(Player player) {
        if (!mercenaryBoardAvailable()) return false;
        try { openBoard.invoke(npcsPlugin, player); return true; } catch (ReflectiveOperationException e) { return false; }
    }
}

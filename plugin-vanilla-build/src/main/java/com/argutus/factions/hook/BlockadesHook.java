package com.argutus.factions.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective door into ArgutusBlockades (softdepend) for the LIFT
 * BLOCKADE settlement term (Blockades SPEC section B8.4, first door).
 *
 * DOCUMENTED HOOK CONTRACT (for deploy-time verification - Blockades
 * 1.0.0 as built exposes NO lift-by-war API; its public surface is
 * blockadePressureOf / portEffectiveness / isPortBlockaded only):
 * Blockades should expose, on its plugin class or its manager(), ONE of:
 *   int    liftBlockadesForWar(String warId, String blockaderFactionUuid, double indemnity)
 *   Number liftForWar(String warId, String blockaderFactionUuid)
 * returning how many of the blockader's blockade records in that war
 * were lifted/closed. warId is the Factions pair key - the same key
 * Blockades' own FactionsHook derives for its records.
 *
 * Until that API exists, liftBlockadesForWar returns -1 and the caller
 * falls back to the FactionEvents/Gazette record: the indemnity still
 * transfers at settlement, and Blockades' own daily cycle closes a
 * war's records when the war ends ("war-ended"), so the lift lands
 * with the peace that follows the settlement.
 *
 * Audit sweep 1.6.2 (HIGH-1/MED-16): hook resolution discipline, following
 * the proven ArgutusNPCs 1.4.2 RetryableHook pattern - TRANSIENT outcomes
 * (target plugin absent, present but not yet enabled, or its manager still
 * null) are NEVER latched and retry on the next call; a partial success
 * never latches the missing remainder; only a GENUINE reflective signature
 * failure against an ENABLED target hard-caches, logged as a genuine
 * failure so it is distinguishable from a transient miss.
 */
public final class BlockadesHook {
    private final Logger logger;
    private Object target;
    private Method liftMethod;
    private boolean resolved;
    private final boolean[] absentWarned = {false};
    private final boolean[] notReadyWarned = {false};

    public BlockadesHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return liftMethod != null;
        Plugin p = HookResolution.presentEnabled(logger, "ArgutusBlockades", "ArgutusBlockades",
                absentWarned, notReadyWarned,
                "LIFT BLOCKADE settlement term unavailable (will retry).", "blockades hook will retry.");
        if (p == null) return false; // TRANSIENT - never latched
        try {
            Object manager = null;
            boolean hasManagerMethod = false;
            try { p.getClass().getMethod("manager"); hasManagerMethod = true; } catch (NoSuchMethodException ignored) {}
            try { manager = p.getClass().getMethod("manager").invoke(p); } catch (ReflectiveOperationException ignored) {}
            if (manager == null && hasManagerMethod) {
                logger.fine("ArgutusBlockades manager() not ready yet - blockades hook retries on next use.");
                return false; // TRANSIENT manager-null - never latched
            }
            for (Object candidate : new Object[]{p, manager}) {
                if (candidate == null) continue;
                for (String name : new String[]{"liftBlockadesForWar", "liftForWar", "closeBlockadesForWar"}) {
                    for (Class<?>[] sig : new Class<?>[][]{
                            {String.class, String.class, double.class},
                            {String.class, String.class},
                            {String.class, UUID.class, double.class},
                            {String.class, UUID.class}}) {
                        try { liftMethod = candidate.getClass().getMethod(name, sig); target = candidate; resolved = true; return true; }
                        catch (NoSuchMethodException ignored) {}
                    }
                }
            }
            // Enabled Blockades exposing no lift-by-war API: genuine outcome
            // (the documented contract state) - hard-cache, distinctly logged.
            resolved = true;
            logger.info("ArgutusBlockades enabled but exposes no lift-by-war API (genuine) - LIFT BLOCKADE uses the event fallback (see BlockadesHook contract).");
            return false;
        } catch (RuntimeException e) {
            resolved = true;
            logger.warning("ArgutusBlockades hook GENUINE failure against the enabled plugin (" + e.getMessage() + ") - cached until restart.");
            return false;
        }
    }

    public boolean present() {
        return Bukkit.getPluginManager().getPlugin("ArgutusBlockades") != null;
    }

    public boolean liftApiAvailable() { return resolve(); }

    /**
     * Lift all of the blockader's blockades in a war. Returns the number
     * lifted, or -1 when Blockades exposes no lift-by-war API (fallback).
     */
    public int liftBlockadesForWar(String warId, UUID blockaderFactionId, double indemnity) {
        if (!resolve()) return -1;
        try {
            Class<?>[] types = liftMethod.getParameterTypes();
            Object result;
            if (types.length == 3 && types[1] == UUID.class) result = liftMethod.invoke(target, warId, blockaderFactionId, indemnity);
            else if (types.length == 3) result = liftMethod.invoke(target, warId, blockaderFactionId.toString(), indemnity);
            else if (types[1] == UUID.class) result = liftMethod.invoke(target, warId, blockaderFactionId);
            else result = liftMethod.invoke(target, warId, blockaderFactionId.toString());
            if (result instanceof Number n) return n.intValue();
            if (result instanceof Boolean b) return b ? 1 : 0;
            return 0;
        } catch (ReflectiveOperationException e) {
            logger.warning("Blockades lift-by-war call failed: " + e.getMessage());
            return -1;
        }
    }
}

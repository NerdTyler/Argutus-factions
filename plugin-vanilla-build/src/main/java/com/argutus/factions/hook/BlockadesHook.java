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
 */
public final class BlockadesHook {
    private final Logger logger;
    private Object target;
    private Method liftMethod;
    private boolean resolved;

    public BlockadesHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return liftMethod != null;
        resolved = true;
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusBlockades");
            if (p == null) { logger.info("ArgutusBlockades not present - LIFT BLOCKADE settlement term unavailable."); return false; }
            Object manager = null;
            try { manager = p.getClass().getMethod("manager").invoke(p); } catch (ReflectiveOperationException ignored) {}
            for (Object candidate : new Object[]{p, manager}) {
                if (candidate == null) continue;
                for (String name : new String[]{"liftBlockadesForWar", "liftForWar", "closeBlockadesForWar"}) {
                    for (Class<?>[] sig : new Class<?>[][]{
                            {String.class, String.class, double.class},
                            {String.class, String.class},
                            {String.class, UUID.class, double.class},
                            {String.class, UUID.class}}) {
                        try { liftMethod = candidate.getClass().getMethod(name, sig); target = candidate; return true; }
                        catch (NoSuchMethodException ignored) {}
                    }
                }
            }
            logger.info("ArgutusBlockades present but exposes no lift-by-war API yet - LIFT BLOCKADE uses the event fallback (see BlockadesHook contract).");
            return false;
        } catch (RuntimeException e) { return false; }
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

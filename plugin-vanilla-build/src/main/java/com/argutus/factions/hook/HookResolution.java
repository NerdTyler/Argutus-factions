package com.argutus.factions.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.util.logging.Logger;

/**
 * Audit sweep 1.6.2 (HIGH-1) - shared hook-resolution discipline, the
 * Factions-side copy of the proven ArgutusNPCs 1.4.2 RetryableHook
 * semantics:
 *
 *   TRANSIENT  - target plugin absent, present but not yet enabled, or
 *                its manager still null: NEVER latched; the next call
 *                retries. One info line per hook, not one per retry.
 *   GENUINE    - a reflective signature failure against an ENABLED
 *                target: hard-cached (terminal), logged with a
 *                distinguishing "genuine failure" warning.
 *   SUCCESS    - cached and terminal.
 *
 * Pure classification logic lives in {@link #classify} so it is
 * unit-testable without a server.
 */
public final class HookResolution {

    public enum Outcome { TRANSIENT_ABSENT, TRANSIENT_NOT_ENABLED, TRANSIENT_MANAGER_NULL, READY }

    private HookResolution() {}

    /** Classify a plugin lookup. managerNull only matters when the plugin is present+enabled. */
    public static Outcome classify(boolean pluginPresent, boolean pluginEnabled, boolean managerNull) {
        if (!pluginPresent) return Outcome.TRANSIENT_ABSENT;
        if (!pluginEnabled) return Outcome.TRANSIENT_NOT_ENABLED;
        if (managerNull) return Outcome.TRANSIENT_MANAGER_NULL;
        return Outcome.READY;
    }

    public static boolean isTransient(Outcome o) { return o != Outcome.READY; }

    /**
     * Look up a softdepend target for a hook. Returns the plugin only when
     * it is present AND enabled; otherwise logs the transient once (per
     * warned-flag slot) and returns null so the caller retries next call
     * WITHOUT latching.
     */
    public static Plugin presentEnabled(Logger logger, String pluginName, String displayName,
                                        boolean[] absentWarned, boolean[] notReadyWarned,
                                        String absentEffect, String retryEffect) {
        Plugin plugin = Bukkit.getPluginManager().getPlugin(pluginName);
        Outcome o = classify(plugin != null, plugin != null && plugin.isEnabled(), false);
        if (o == Outcome.TRANSIENT_ABSENT) {
            if (!absentWarned[0]) {
                absentWarned[0] = true;
                logger.info(displayName + " not present (yet) - " + absentEffect);
            }
            return null;
        }
        if (o == Outcome.TRANSIENT_NOT_ENABLED) {
            if (!notReadyWarned[0]) {
                notReadyWarned[0] = true;
                logger.info(displayName + " present but not enabled yet - " + retryEffect);
            }
            return null;
        }
        return plugin;
    }
}

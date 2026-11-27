package com.argutus.factions.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective read-only hook into ArgutusRaces (softdepend). The races plugin
 * exposes ArgutusRaces#getRaceManager() -> RaceManager#getRace(UUID) -> Race
 * (enum; name() is the race id). No compile-time dependency, mirroring how the
 * factions plugin must survive the races plugin being absent or reloaded.
 *
 * What this hook canNOT do: ArgutusRaces has no API to modify its internal
 * passive effects (Vampire sunlight, Merfolk dry-out clock, Aarakocra flight
 * hunger, Treant Verdant Presence radius, Tiefling Hellish Rebuke chance).
 * Those homeland-synergy rows are computed by CompositionMath/HomelandSynergy
 * and applied only where a Bukkit-visible surface exists; the rest are flagged
 * in the build report as blocked on a races-side API that does not exist.
 */
public final class RacesHook {

    private final Logger logger;
    private Object raceManager;
    private Method getRaceMethod;
    private boolean resolved;

    public RacesHook(Logger logger) {
        this.logger = logger;
    }

    private boolean resolve() {
        if (resolved) {
            return raceManager != null;
        }
        resolved = true;
        try {
            Plugin plugin = Bukkit.getPluginManager().getPlugin("ArgutusRaces");
            if (plugin == null) {
                logger.info("ArgutusRaces not present - composition/homeland features run race-blind.");
                return false;
            }
            Method getManager = plugin.getClass().getMethod("getRaceManager");
            raceManager = getManager.invoke(plugin);
            getRaceMethod = raceManager.getClass().getMethod("getRace", UUID.class);
            logger.info("ArgutusRaces hooked for composition + homeland synergy.");
            return true;
        } catch (ReflectiveOperationException e) {
            logger.warning("ArgutusRaces hook failed (" + e.getMessage() + ") - running race-blind.");
            raceManager = null;
            return false;
        }
    }

    public boolean available() {
        return resolve();
    }

    /** Race id (lowercase enum name, e.g. "demon") or null when unknown/absent. */
    public String raceIdOf(UUID player) {
        if (!resolve()) {
            return null;
        }
        try {
            Object race = getRaceMethod.invoke(raceManager, player);
            if (race == null) {
                return null;
            }
            return ((Enum<?>) race).name().toLowerCase(Locale.ROOT);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }
}

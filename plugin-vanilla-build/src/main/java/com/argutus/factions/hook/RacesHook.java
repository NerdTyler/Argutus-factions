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
 * Subrace Unity (v1.4.1): composition and homeland reads use the EFFECTIVE
 * race - RaceManager#getEffectiveRace(UUID) when that method exists (a
 * carried-subrace carrier counts as that subrace - VAMPIRE or, since
 * v1.6.15, WEREWOLF - everyone else as their base race), falling back to
 * getRace on older races builds. The read is fully generic: whatever enum
 * name Races returns is the effective race id, so a WEREWOLF effective
 * race flows through composition/homeland with no special-casing here.
 * Still read-only:
 * this hook never writes race state.
 *
 * What this hook canNOT do: ArgutusRaces has no API to modify its internal
 * passive effects (Vampire sunlight, Merfolk dry-out clock, Aarakocra flight
 * hunger, Treant Verdant Presence radius, Tiefling Hellish Rebuke chance).
 * Those homeland-synergy rows are computed by CompositionMath/HomelandSynergy
 * and applied only where a Bukkit-visible surface exists; the rest are flagged
 * in the build report as blocked on a races-side API that does not exist.
 *
 * MED-16 (audit sweep 1.6.2): plugin-absent and not-yet-enabled are
 * TRANSIENT and never latch (previously plugin-absent latched), and
 * `resolved` is set only AFTER the getRace lookup succeeds (previously it
 * was set before the lookup, so a throwing lookup left the hook
 * permanently race-blind with resolved=true). A lookup throw against an
 * ENABLED Races is the genuine-failure path and is logged as such.
 */
public final class RacesHook {

    private final Logger logger;
    private Object raceManager;
    private Method getRaceMethod;
    private Method getEffectiveRaceMethod;
    private boolean resolved;
    private final boolean[] absentWarned = {false};
    private final boolean[] notReadyWarned = {false};

    public RacesHook(Logger logger) {
        this.logger = logger;
    }

    private boolean resolve() {
        if (resolved) {
            return raceManager != null;
        }
        Plugin plugin = HookResolution.presentEnabled(logger, "ArgutusRaces", "ArgutusRaces",
                absentWarned, notReadyWarned,
                "composition/homeland features run race-blind (will retry).", "races hook will retry.");
        if (plugin == null) {
            return false; // TRANSIENT (absent / not yet enabled) - never latched (MED-16)
        }
        Object mgr;
        try {
            Method getManager = plugin.getClass().getMethod("getRaceManager");
            mgr = getManager.invoke(plugin);
        } catch (ReflectiveOperationException e) {
            // getRaceManager itself missing/throwing on an ENABLED plugin:
            // genuine signature failure - hard-cache, distinctly logged.
            resolved = true;
            raceManager = null;
            logger.warning("ArgutusRaces hook GENUINE failure against the enabled plugin (getRaceManager: "
                    + e.getMessage() + ") - cached; running race-blind until restart.");
            return false;
        }
        if (mgr == null) {
            // Enable-order race: ArgutusRaces exists but has not finished
            // enabling. Do NOT latch - retry on the next call.
            logger.fine("ArgutusRaces RaceManager not ready yet - hook retries on next use.");
            return false;
        }
        try {
            // MED-16: look the method up BEFORE committing any state, and
            // set resolved only after the lookup succeeds.
            Method mGetRace = mgr.getClass().getMethod("getRace", UUID.class);
            Method mGetEffective = null;
            // Optional (Subrace Unity): older races builds have no effective-race API.
            try {
                mGetEffective = mgr.getClass().getMethod("getEffectiveRace", UUID.class);
            } catch (NoSuchMethodException e) {
                logger.info("ArgutusRaces has no getEffectiveRace - composition/homeland read base race.");
            }
            raceManager = mgr;
            getRaceMethod = mGetRace;
            getEffectiveRaceMethod = mGetEffective;
            resolved = true;
            logger.info("ArgutusRaces hooked for composition + homeland synergy.");
            return true;
        } catch (ReflectiveOperationException e) {
            // Lookup throw against an ENABLED Races = genuine failure path
            // (MED-16): latch WITHOUT keeping a half-resolved manager.
            resolved = true;
            raceManager = null;
            getRaceMethod = null;
            getEffectiveRaceMethod = null;
            logger.warning("ArgutusRaces hook GENUINE failure against the enabled plugin (getRace lookup: "
                    + e.getMessage() + ") - cached; running race-blind until restart.");
            return false;
        }
    }

    public boolean available() {
        return resolve();
    }

    /**
     * Effective race id (lowercase enum name, e.g. "demon") or null when
     * unknown/absent. Prefers RaceManager#getEffectiveRace (Subrace Unity:
     * a carried-subrace carrier reads as that subrace, "vampire" or
     * "werewolf"); falls back to getRace
     * when the effective-race method did not resolve, errors, or returns null.
     */
    /**
     * BASE race id only (RaceManager#getRace, never the effective race).
     * Phase 10 R38: Rooted Groves' gate reads the base-race field on
     * purpose - a Cursed Treant is Vampire (or a werewolf carrier Werewolf)
     * to the effective-race reading
     * and must NOT count there. Null when unknown/absent.
     */
    public String baseRaceIdOf(UUID player) {
        if (!resolve()) return null;
        try {
            Object race = getRaceMethod.invoke(raceManager, player);
            return race == null ? null : ((Enum<?>) race).name().toLowerCase(Locale.ROOT);
        } catch (ReflectiveOperationException e) { return null; }
    }

    /** Effective race id (see raceIdOf - it prefers the effective-race read). */
    public String effectiveRaceIdOf(UUID player) { return raceIdOf(player); }

    public String raceIdOf(UUID player) {
        if (!resolve()) {
            return null;
        }
        if (getEffectiveRaceMethod != null) {
            try {
                Object race = getEffectiveRaceMethod.invoke(raceManager, player);
                if (race != null) {
                    return ((Enum<?>) race).name().toLowerCase(Locale.ROOT);
                }
            } catch (ReflectiveOperationException e) {
                // fall through to the base-race read
            }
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

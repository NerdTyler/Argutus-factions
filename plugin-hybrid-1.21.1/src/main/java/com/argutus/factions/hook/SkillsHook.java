package com.argutus.factions.hook;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusCore (softdepend), against its REAL hybrid API:
 *   ArgutusCore#modules() -> CoreModule list; the skills module (name "skills")
 *   is com.argutus.core.skills.SkillsModule with levelOf(UUID, Skill) and the
 *   Skill enum (MINING, WOODCUTTING, EXCAVATION, FARMING, FISHING, COMBAT).
 *   The essentials module (name "essentials") exposes homes() -> HomeBook with
 *   view(): Map<UUID, Map<String, LocationData>>; LocationData carries
 *   world/x/y/z (read reflectively by field or accessor).
 *
 * Used by: Technocracy (Council = top total Skills levels), civil wars (rebel
 * claims key off ArgutusCore set-homes). Per the Technocracy spec, if this
 * hook is unavailable the Council FREEZES as-is - callers must honour that.
 *
 * Audit sweep 1.6.2 (HIGH-1/MED-16): hook resolution discipline, following
 * the proven ArgutusNPCs 1.4.2 RetryableHook pattern - TRANSIENT outcomes
 * (target plugin absent, present but not yet enabled, or its manager still
 * null) are NEVER latched and retry on the next call; a partial success
 * never latches the missing remainder; only a GENUINE reflective signature
 * failure against an ENABLED target hard-caches, logged as a genuine
 * failure so it is distinguishable from a transient miss.
 */
public final class SkillsHook {

    private final Logger logger;
    private Object skillsModule;
    private Object essentialsModule;
    private Method levelOfMethod;
    private Object[] skillConstants;
    private Method homesMethod;
    private Method homeBookViewMethod;
    private boolean resolved;
    private boolean skillsResolved;
    private boolean essentialsResolved;
    private final boolean[] absentWarned = {false};
    private final boolean[] notReadyWarned = {false};

    public SkillsHook(Logger logger) {
        this.logger = logger;
    }

    private boolean resolve() {
        if (resolved) {
            return skillsModule != null || essentialsModule != null;
        }
        Plugin plugin = HookResolution.presentEnabled(logger, "ArgutusCore", "ArgutusCore",
                absentWarned, notReadyWarned,
                "Technocracy council frozen, civil-war home lookup off (will retry).",
                "skills/essentials hook will retry.");
        if (plugin == null) {
            return false; // TRANSIENT - never latched
        }
        try {
            Method modulesMethod = plugin.getClass().getMethod("modules");
            List<?> modules = (List<?>) modulesMethod.invoke(plugin);
            if (modules == null) {
                logger.fine("ArgutusCore modules() not ready yet - hook retries on next use.");
                return false; // TRANSIENT manager-null equivalent
            }
            Object foundSkills = null;
            Object foundEssentials = null;
            for (Object module : modules) {
                String name = String.valueOf(module.getClass().getMethod("name").invoke(module));
                if ("skills".equalsIgnoreCase(name)) {
                    foundSkills = module;
                } else if ("essentials".equalsIgnoreCase(name)) {
                    foundEssentials = module;
                }
            }
            // Partial success must NOT latch the missing remainder (HIGH-1):
            // each half resolves (and latches) independently.
            if (!skillsResolved && foundSkills != null) {
                Class<?> skillClass = Class.forName("com.argutus.core.skills.Skill");
                Object[] constants = (Object[]) skillClass.getMethod("values").invoke(null);
                Method levelOf = foundSkills.getClass().getMethod("levelOf", UUID.class, skillClass);
                skillsModule = foundSkills;
                skillConstants = constants;
                levelOfMethod = levelOf;
                skillsResolved = true;
                logger.info("ArgutusCore Skills hooked (Technocracy council is live).");
            }
            if (!essentialsResolved && foundEssentials != null) {
                Method homes = foundEssentials.getClass().getMethod("homes");
                Object book = homes.invoke(foundEssentials);
                if (book == null) {
                    logger.fine("ArgutusCore essentials homes book not ready yet - that half retries on next use.");
                } else {
                    Method view = book.getClass().getMethod("view");
                    essentialsModule = foundEssentials;
                    homesMethod = homes;
                    homeBookViewMethod = view;
                    essentialsResolved = true;
                }
            }
            if (skillsResolved && essentialsResolved) {
                resolved = true;
            } else if (foundSkills == null && foundEssentials == null) {
                // Core enabled but neither module is up yet: module set is
                // still forming - transient, retry next call.
                logger.fine("ArgutusCore enabled but skills/essentials modules not up yet - hook retries on next use.");
            }
            return skillsModule != null || essentialsModule != null;
        } catch (ReflectiveOperationException e) {
            // GENUINE signature failure against an ENABLED ArgutusCore:
            // hard-cache, distinctly logged (HIGH-1).
            resolved = true;
            logger.warning("ArgutusCore hook GENUINE failure against the enabled plugin (" + e.getMessage()
                    + ") - signature mismatch cached; skills/essentials stay off until restart.");
            return false;
        }
    }

    public boolean skillsAvailable() {
        resolve();
        return skillsModule != null;
    }

    /** Total ArgutusCore Skills level across all six skills; -1 when the hook is unavailable. */
    public int totalLevel(UUID player) {
        if (!skillsAvailable()) {
            return -1;
        }
        try {
            int total = 0;
            for (Object skill : skillConstants) {
                total += (int) levelOfMethod.invoke(skillsModule, player, skill);
            }
            return total;
        } catch (ReflectiveOperationException e) {
            return -1;
        }
    }

    /** All ArgutusCore set-home locations of a player (civil-war rebel claim keys). Empty when unavailable. */
    public List<Location> homesOf(UUID player) {
        List<Location> out = new ArrayList<>();
        if (!resolve() || essentialsModule == null || homeBookViewMethod == null) {
            return out;
        }
        try {
            Object book = homesMethod.invoke(essentialsModule);
            @SuppressWarnings("unchecked")
            Map<UUID, Map<String, Object>> view = (Map<UUID, Map<String, Object>>) homeBookViewMethod.invoke(book);
            Map<String, Object> homes = view.get(player);
            if (homes == null) {
                return out;
            }
            for (Object data : homes.values()) {
                Location loc = toLocation(data);
                if (loc != null) {
                    out.add(loc);
                }
            }
        } catch (ReflectiveOperationException | ClassCastException e) {
            return out;
        }
        return out;
    }

    private Location toLocation(Object locationData) {
        if (locationData == null) {
            return null;
        }
        try {
            String world = readString(locationData, "world");
            double x = readDouble(locationData, "x");
            double y = readDouble(locationData, "y");
            double z = readDouble(locationData, "z");
            if (world == null || Bukkit.getWorld(world) == null) {
                return null;
            }
            return new Location(Bukkit.getWorld(world), x, y, z);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private String readString(Object target, String field) throws ReflectiveOperationException {
        try {
            Method m = target.getClass().getMethod(field);
            Object v = m.invoke(target);
            return v == null ? null : v.toString();
        } catch (NoSuchMethodException e) {
            var f = target.getClass().getDeclaredField(field);
            f.setAccessible(true);
            Object v = f.get(target);
            return v == null ? null : v.toString();
        }
    }

    private double readDouble(Object target, String field) throws ReflectiveOperationException {
        try {
            Method m = target.getClass().getMethod(field);
            return ((Number) m.invoke(target)).doubleValue();
        } catch (NoSuchMethodException e) {
            var f = target.getClass().getDeclaredField(field);
            f.setAccessible(true);
            return ((Number) f.get(target)).doubleValue();
        }
    }
}

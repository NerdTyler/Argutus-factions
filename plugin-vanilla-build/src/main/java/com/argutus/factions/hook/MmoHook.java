package com.argutus.factions.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * F-1 (1.6.12): reflective hook into ArgutusMmo (softdepend) - the quest
 * JUDGE. Resolves the module's public main-class methods lazily:
 *   boolean questPostingAllowed(UUID factionId, String posterKind, double reward)
 *   boolean registerQuest(String family, UUID contractId, UUID giverId,
 *                         String giverKind, UUID posterPlayer, Map spec)
 *   boolean questFamilyKnown(String family)
 * Fail-soft FALSE when absent: F-1 posting FAILS CLOSED without the judge
 * (named behaviour, §10 IA-3) - a quest nobody judges must not post.
 * Same transient/genuine resolution discipline as the other house hooks;
 * tests never require ArgutusMmo to exist.
 */
public final class MmoHook {

    private final Logger logger;
    private boolean resolved, ok;
    private Object mmoPlugin;
    private Method allowedM, registerM, knownM;
    private final boolean[] absentWarned = {false};
    private final boolean[] notReadyWarned = {false};

    public MmoHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        Plugin plugin = HookResolution.presentEnabled(logger, "ArgutusMmo", "ArgutusMmo",
                absentWarned, notReadyWarned,
                "faction quests cannot post (will retry).", "mmo hook will retry.");
        if (plugin == null) return false; // TRANSIENT - never latched
        try {
            Class<?> c = plugin.getClass();
            Method a = c.getMethod("questPostingAllowed", UUID.class, String.class, double.class);
            Method r = c.getMethod("registerQuest", String.class, UUID.class, UUID.class,
                    String.class, UUID.class, Map.class);
            Method k = c.getMethod("questFamilyKnown", String.class);
            allowedM = a; registerM = r; knownM = k;
            mmoPlugin = plugin;
            resolved = true; ok = true;
            logger.info("ArgutusMmo hooked - faction quests have their judge.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            resolved = true; ok = false;
            logger.warning("ArgutusMmo hook GENUINE failure against the enabled plugin (" + e.getMessage()
                    + ") - signature mismatch cached; faction quests fail closed until restart.");
            return false;
        }
    }

    public boolean available() { return resolve(); }

    /** The module's daily-budget verdict for this giver. False when absent. */
    public boolean questPostingAllowed(UUID factionId, String posterKind, double reward) {
        if (!resolve()) return false;
        try { return Boolean.TRUE.equals(allowedM.invoke(mmoPlugin, factionId, posterKind, reward)); }
        catch (ReflectiveOperationException e) { return false; }
    }

    /** Register the objective record for a posted contract. False when absent or refused. */
    public boolean registerQuest(String family, UUID contractId, UUID giverId, String giverKind,
                                 UUID posterPlayer, Map<String, Object> spec) {
        if (!resolve()) return false;
        try {
            return Boolean.TRUE.equals(registerM.invoke(mmoPlugin, family, contractId, giverId,
                    giverKind, posterPlayer, spec));
        } catch (ReflectiveOperationException e) { return false; }
    }

    public boolean questFamilyKnown(String family) {
        if (!resolve() || family == null) return false;
        try { return Boolean.TRUE.equals(knownM.invoke(mmoPlugin, family)); }
        catch (ReflectiveOperationException e) { return false; }
    }
}

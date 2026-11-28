package com.argutus.factions.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective door into ArgutusCrown (softdepend) for the ONE Factions ->
 * Crown filing the Traditions chapter requires (R37): repudiating a
 * FOUNDING (or long-held) tradition appends a TRADITION_REPUDIATED event
 * to Crown's legitimacy ledger THROUGH CROWN'S OWN EVENT PATH - Crown's
 * rule (no API adds legitimacy outside its ledger) is respected exactly:
 * Factions files the fact, Crown prices it in Crown's config.
 *
 * Probed paths, in order: a dedicated event method on the Crown plugin
 * (recordLegitimacyEvent / appendLegitimacyEvent / fileLegitimacyEvent),
 * then Crown's manager-level ledger append (the same append its admin
 * path uses). When Crown is absent or exposes neither, the filing falls
 * back to a FactionEvents + GAZETTE line so the fact is never lost.
 */
public final class CrownHook {
    private final Logger logger;
    private Object crownPlugin;
    private Object crownManager;
    private Method eventMethod;      // on the plugin class
    private Method managerEvent;     // on the manager class
    private boolean resolved;

    public CrownHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return eventMethod != null || managerEvent != null;
        resolved = true;
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusCrown");
            if (p == null) { logger.info("ArgutusCrown not present - TRADITION_REPUDIATED filings ride FactionEvents only."); return false; }
            crownPlugin = p;
            for (String name : new String[]{"recordLegitimacyEvent", "appendLegitimacyEvent", "fileLegitimacyEvent"}) {
                try { eventMethod = p.getClass().getMethod(name, UUID.class, String.class, String.class); break; }
                catch (NoSuchMethodException ignored) {}
            }
            if (eventMethod != null) return true;
            try {
                crownManager = p.getClass().getMethod("manager").invoke(p);
                if (crownManager != null) {
                    // CrownManager.adminLegitimacyEvent(UUID, double, String) is Crown's own ledger append path.
                    managerEvent = crownManager.getClass().getMethod("adminLegitimacyEvent", UUID.class, double.class, String.class);
                }
            } catch (ReflectiveOperationException ignored) {}
            if (managerEvent == null) logger.info("ArgutusCrown exposes no legitimacy-event path yet - TRADITION_REPUDIATED filings ride FactionEvents only.");
            return managerEvent != null;
        } catch (RuntimeException e) { return false; }
    }

    public boolean available() { return resolve(); }

    /**
     * File TRADITION_REPUDIATED for a faction through Crown's own path.
     * The delta passed on the manager fallback is 0.0 - the EVENT CLASS is
     * the filing; Crown prices triumph-band events in Crown's config.
     * Returns true when Crown's ledger accepted the event.
     */
    public boolean fileTraditionRepudiated(UUID factionId, String traditionId) {
        if (!resolve()) return false;
        try {
            if (eventMethod != null) {
                eventMethod.invoke(crownPlugin, factionId, "TRADITION_REPUDIATED", traditionId);
                return true;
            }
            if (managerEvent != null) {
                managerEvent.invoke(crownManager, factionId, 0.0, "TRADITION_REPUDIATED:" + traditionId);
                return true;
            }
        } catch (ReflectiveOperationException e) {
            logger.warning("Crown TRADITION_REPUDIATED filing failed: " + e.getMessage());
        }
        return false;
    }
}

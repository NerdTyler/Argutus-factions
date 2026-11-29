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
 *
 * Audit sweep 1.6.2 (HIGH-1/MED-16): hook resolution discipline, following
 * the proven ArgutusNPCs 1.4.2 RetryableHook pattern - TRANSIENT outcomes
 * (target plugin absent, present but not yet enabled, or its manager still
 * null) are NEVER latched and retry on the next call; a partial success
 * never latches the missing remainder; only a GENUINE reflective signature
 * failure against an ENABLED target hard-caches, logged as a genuine
 * failure so it is distinguishable from a transient miss.
 */
public final class CrownHook {
    private final Logger logger;
    private Object crownPlugin;
    private Object crownManager;
    private Method eventMethod;      // on the plugin class
    private Method managerEvent;     // on the manager class
    private boolean resolved;
    private final boolean[] absentWarned = {false};
    private final boolean[] notReadyWarned = {false};

    public CrownHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return eventMethod != null || managerEvent != null;
        Plugin p = HookResolution.presentEnabled(logger, "ArgutusCrown", "ArgutusCrown",
                absentWarned, notReadyWarned,
                "TRADITION_REPUDIATED filings ride FactionEvents only (will retry).", "crown hook will retry.");
        if (p == null) return false; // TRANSIENT - never latched
        try {
            Method foundEvent = null;
            for (String name : new String[]{"recordLegitimacyEvent", "appendLegitimacyEvent", "fileLegitimacyEvent"}) {
                try { foundEvent = p.getClass().getMethod(name, UUID.class, String.class, String.class); break; }
                catch (NoSuchMethodException ignored) {}
            }
            if (foundEvent != null) {
                crownPlugin = p; eventMethod = foundEvent; resolved = true; return true;
            }
            Object mgr = null;
            boolean hasManagerMethod = false;
            try { p.getClass().getMethod("manager"); hasManagerMethod = true; } catch (NoSuchMethodException ignored) {}
            try { mgr = p.getClass().getMethod("manager").invoke(p); } catch (ReflectiveOperationException ignored) {}
            if (mgr == null && hasManagerMethod) {
                logger.fine("ArgutusCrown manager() not ready yet - crown hook retries on next use.");
                return false; // TRANSIENT manager-null - never latched
            }
            Method foundManagerEvent = null;
            if (mgr != null) {
                // CrownManager.adminLegitimacyEvent(UUID, double, String) is Crown's own ledger append path.
                try { foundManagerEvent = mgr.getClass().getMethod("adminLegitimacyEvent", UUID.class, double.class, String.class); }
                catch (NoSuchMethodException ignored) {}
            }
            // Enabled Crown exposing neither event path: genuine outcome.
            resolved = true;
            crownPlugin = p;
            crownManager = mgr;
            managerEvent = foundManagerEvent;
            if (managerEvent == null) logger.info("ArgutusCrown enabled but exposes no legitimacy-event path (genuine) - TRADITION_REPUDIATED filings ride FactionEvents only until restart.");
            return managerEvent != null;
        } catch (RuntimeException e) {
            resolved = true;
            logger.warning("ArgutusCrown hook GENUINE failure against the enabled plugin (" + e.getMessage() + ") - cached until restart.");
            return false;
        }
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

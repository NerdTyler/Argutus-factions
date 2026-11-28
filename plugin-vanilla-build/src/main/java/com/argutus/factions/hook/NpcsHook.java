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
 */
public final class NpcsHook {
    private final Logger logger;
    private Object npcsPlugin; private Method openBoard; private boolean resolved;
    public NpcsHook(Logger logger) { this.logger = logger; }
    private boolean resolve() {
        if (resolved) return npcsPlugin != null;
        resolved = true;
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusNPCs");
            if (p == null) { logger.info("ArgutusNPCs not present - mercenary board door is decorative."); return false; }
            for (String name : new String[]{"openMercenaryBoard", "openBoard", "openMercenary"}) {
                try { openBoard = p.getClass().getMethod(name, Player.class); break; } catch (NoSuchMethodException ignored) {}
            }
            if (openBoard == null) { logger.info("ArgutusNPCs present but exposes no mercenary board method yet."); return false; }
            npcsPlugin = p; return true;
        } catch (RuntimeException e) { return false; }
    }
    public boolean mercenaryBoardAvailable() { return resolve() && openBoard != null; }

    // ---- Phase 10: citizen counts for the Traditions tier population (R35) ----
    private Object npcManager; private java.lang.reflect.Method citizensOfMethod; private java.lang.reflect.Method citizenCountMethod; private boolean citizenResolved;
    private boolean resolveCitizens() {
        if (citizenResolved) return citizensOfMethod != null || citizenCountMethod != null;
        citizenResolved = true;
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusNPCs");
            if (p == null) return false;
            try { npcManager = p.getClass().getMethod("manager").invoke(p); } catch (ReflectiveOperationException ignored) {}
            Object target = npcManager != null ? npcManager : p;
            try { citizenCountMethod = target.getClass().getMethod("citizenCount", UUID.class); } catch (NoSuchMethodException ignored) {}
            if (citizenCountMethod == null) {
                try { citizensOfMethod = target.getClass().getMethod("citizensOf", UUID.class); } catch (NoSuchMethodException ignored) {}
            }
            if (citizensOfMethod != null && npcManager == null) npcManager = target;
            return citizensOfMethod != null || citizenCountMethod != null;
        } catch (RuntimeException e) { return false; }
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

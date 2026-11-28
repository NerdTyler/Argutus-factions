package com.argutus.factions.hook;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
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
    public boolean openMercenaryBoard(Player player) {
        if (!mercenaryBoardAvailable()) return false;
        try { openBoard.invoke(npcsPlugin, player); return true; } catch (ReflectiveOperationException e) { return false; }
    }
}

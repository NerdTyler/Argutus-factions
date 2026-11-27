package com.argutus.factions.hook;

import com.argutus.factions.FactionManager;
import com.argutus.factions.model.Faction;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Phase 4: BlueMap claim overlay. Reflective hook into the BlueMap Bukkit API
 * (de.bluecolored.bluemap.api) - no compile-time dependency. One POI marker
 * per claimed chunk in a per-map MarkerSet labelled with the owning faction,
 * plus a separate always-visible marker for a Cursed Theocracy's altar chunk
 * (SPEC: "the Cursed Altar's chunk is always visible on enemy claim maps").
 *
 * If the BlueMap API shape differs or BlueMap is absent, the hook disables
 * itself with a single warning and the rest of the plugin is unaffected.
 */
public final class BlueMapHook {

    private final Logger logger;
    private boolean resolved;
    private boolean ok;
    private Object blueMapApi;
    private Method getWorldsMethod;
    private Method worldGetMapsMethod;
    private Method mapGetMarkerSetsMethod;
    private Method markerSetGetMarkersMethod;
    private Constructor<?> markerSetCtor;
    private Constructor<?> poiMarkerCtor;
    private Constructor<?> vector3dCtor;

    public BlueMapHook(Logger logger) {
        this.logger = logger;
    }

    private boolean resolve() {
        if (resolved) {
            return ok;
        }
        resolved = true;
        try {
            Plugin plugin = Bukkit.getPluginManager().getPlugin("BlueMap");
            if (plugin == null) {
                logger.info("BlueMap not present - claim overlay off.");
                return false;
            }
            Class<?> apiClass = Class.forName("de.bluecolored.bluemap.api.BlueMapAPI");
            Method getInstance = apiClass.getMethod("getInstance");
            Object optional = getInstance.invoke(null);
            if (optional instanceof java.util.Optional<?> opt && opt.isPresent()) {
                blueMapApi = opt.get();
            } else {
                logger.info("BlueMap API not ready yet - claim overlay will retry on refresh.");
                resolved = false; // BlueMap enables async; allow a later retry
                return false;
            }
            getWorldsMethod = apiClass.getMethod("getWorlds");
            Class<?> worldClass = Class.forName("de.bluecolored.bluemap.api.BlueMapWorld");
            worldGetMapsMethod = worldClass.getMethod("getMaps");
            Class<?> mapClass = Class.forName("de.bluecolored.bluemap.api.BlueMapMap");
            mapGetMarkerSetsMethod = mapClass.getMethod("getMarkerSets");
            Class<?> markerSetClass = Class.forName("de.bluecolored.bluemap.api.markers.MarkerSet");
            markerSetCtor = markerSetClass.getConstructor(String.class);
            markerSetGetMarkersMethod = markerSetClass.getMethod("getMarkers");
            Class<?> poiClass = Class.forName("de.bluecolored.bluemap.api.markers.POIMarker");
            Class<?> vectorClass = Class.forName("com.flowpowered.math.vector.Vector3d");
            vector3dCtor = vectorClass.getConstructor(double.class, double.class, double.class);
            poiMarkerCtor = poiClass.getConstructor(String.class, vectorClass);
            ok = true;
            logger.info("BlueMap hooked - faction claim overlay live.");
            return true;
        } catch (ReflectiveOperationException e) {
            logger.warning("BlueMap hook failed (" + e.getMessage() + ") - claim overlay off.");
            ok = false;
            return false;
        }
    }

    public boolean available() {
        return resolve();
    }

    /** Rebuild all claim markers from live manager state. Cheap enough at this server's scale. */
    @SuppressWarnings("unchecked")
    public synchronized void refresh(FactionManager manager) {
        if (!resolve()) {
            return;
        }
        try {
            Collection<?> worlds = (Collection<?>) getWorldsMethod.invoke(blueMapApi);
            for (Object world : worlds) {
                Collection<?> maps = (Collection<?>) worldGetMapsMethod.invoke(world);
                for (Object map : maps) {
                    Map<String, Object> sets = (Map<String, Object>) mapGetMarkerSetsMethod.invoke(map);
                    Object claimsSet = markerSetCtor.newInstance("Faction claims");
                    Map<String, Object> markers = (Map<String, Object>) markerSetGetMarkersMethod.invoke(claimsSet);
                    Object cursedSet = markerSetCtor.newInstance("Cursed altars");
                    Map<String, Object> cursedMarkers = (Map<String, Object>) markerSetGetMarkersMethod.invoke(cursedSet);
                    for (Faction f : manager.factions().values()) {
                        for (String claim : f.claims()) {
                            String[] parts = claim.split(":");
                            if (parts.length != 3) {
                                continue;
                            }
                            int cx = Integer.parseInt(parts[1]);
                            int cz = Integer.parseInt(parts[2]);
                            Object pos = vector3dCtor.newInstance(cx * 16.0 + 8, 70.0, cz * 16.0 + 8);
                            Object marker = poiMarkerCtor.newInstance(f.name(), pos);
                            markers.put("f-" + f.id() + "-" + cx + "-" + cz, marker);
                            if (claim.equals(f.cursedAltarClaim()) && f.cursedActive()) {
                                Object altarMarker = poiMarkerCtor.newInstance("Cursed Altar of " + f.name(), pos);
                                cursedMarkers.put("cursed-" + f.id(), altarMarker);
                            }
                        }
                    }
                    sets.put("argutus-factions", claimsSet);
                    sets.put("argutus-cursed-altars", cursedSet);
                }
            }
        } catch (ReflectiveOperationException | NumberFormatException e) {
            logger.warning("BlueMap overlay refresh failed (" + e.getMessage() + ") - disabling overlay.");
            ok = false;
        }
    }
}

package com.argutus.factions.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusFaith (softdepend). Consumes its PUBLIC main-class
 * API: stateFaithOf(UUID), majorityFaithOf(UUID), religiousCBs(UUID,UUID),
 * applyReligiousSettlement(String,UUID,UUID,String), isCultState(UUID),
 * religionName(String). Degrades silently: when ArgutusFaith is absent,
 * available() is false and religious wars simply cannot be declared.
 * Optional v1 annexation probes (isHolySiteClaim / isCoReligionistMajorityClaim)
 * return null when ArgutusFaith does not implement them.
 */
public final class FaithHook {

    private final Logger logger;
    private Object faithPlugin;
    private Method stateFaithOf, majorityFaithOf, religiousCBs, applySettlement, isCultState, religionName;
    private Method holySiteClaim, coReligionistClaim;
    private boolean resolved;

    public FaithHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return faithPlugin != null;
        resolved = true;
        try {
            Plugin plugin = Bukkit.getPluginManager().getPlugin("ArgutusFaith");
            if (plugin == null) { logger.info("ArgutusFaith not present - religious wars unavailable."); return false; }
            Class<?> c = plugin.getClass();
            stateFaithOf = c.getMethod("stateFaithOf", UUID.class);
            majorityFaithOf = c.getMethod("majorityFaithOf", UUID.class);
            religiousCBs = c.getMethod("religiousCBs", UUID.class, UUID.class);
            applySettlement = c.getMethod("applyReligiousSettlement", String.class, UUID.class, UUID.class, String.class);
            try { isCultState = c.getMethod("isCultState", UUID.class); } catch (NoSuchMethodException ignored) {}
            try { religionName = c.getMethod("religionName", String.class); } catch (NoSuchMethodException ignored) {}
            holySiteClaim = findByName(c, "isHolySiteClaim");
            coReligionistClaim = findByName(c, "isCoReligionistMajorityClaim");
            faithPlugin = plugin;
            logger.info("ArgutusFaith hooked (religious wars live).");
            return true;
        } catch (ReflectiveOperationException e) {
            logger.warning("ArgutusFaith hook failed (" + e.getMessage() + ") - religious wars unavailable.");
            return false;
        }
    }

    private static Method findByName(Class<?> c, String name) {
        for (Method m : c.getMethods()) if (m.getName().equals(name)) return m;
        return null;
    }

    public boolean available() { return resolve() && faithPlugin != null; }

    private String stringCall(Method m, Object... args) {
        if (!available() || m == null) return "";
        try { Object v = m.invoke(faithPlugin, args); return v == null ? "" : v.toString(); }
        catch (ReflectiveOperationException e) { return ""; }
    }

    public String stateFaithOf(UUID factionId) { return stringCall(stateFaithOf, factionId); }
    public String majorityFaithOf(UUID factionId) { return stringCall(majorityFaithOf, factionId); }
    public String religionName(String religionId) { return religionName == null ? (religionId == null ? "" : religionId) : stringCall(religionName, religionId); }

    public boolean isCultState(UUID factionId) {
        if (!available() || isCultState == null) return false;
        try { return Boolean.TRUE.equals(isCultState.invoke(faithPlugin, factionId)); }
        catch (ReflectiveOperationException e) { return false; }
    }

    @SuppressWarnings("unchecked")
    public List<String> religiousCBs(UUID declarer, UUID target) {
        if (!available()) return List.of();
        try {
            Object v = religiousCBs.invoke(faithPlugin, declarer, target);
            if (v instanceof List<?> list) {
                List<String> out = new ArrayList<>();
                for (Object o : list) if (o != null) out.add(o.toString());
                return out;
            }
            return List.of();
        } catch (ReflectiveOperationException e) { return List.of(); }
    }

    public String applyReligiousSettlement(String term, UUID winner, UUID loser, String religionId) {
        if (!available()) return "";
        try { Object v = applySettlement.invoke(faithPlugin, term, winner, loser, religionId); return v == null ? "" : v.toString(); }
        catch (ReflectiveOperationException e) { return ""; }
    }

    /** Optional probe; null = ArgutusFaith does not implement it (caller uses the safe default). */
    public Boolean isHolySiteClaim(String faithId, int chunkX, int chunkZ, String world) {
        if (!available() || holySiteClaim == null) return null;
        return invokeProbe(holySiteClaim, faithId, null, chunkX, chunkZ, world);
    }

    /** Optional probe; null = not implemented. */
    public Boolean isCoReligionistMajorityClaim(String faithId, UUID claimFactionId) {
        if (!available() || coReligionistClaim == null) return null;
        return invokeProbe(coReligionistClaim, faithId, claimFactionId, 0, 0, null);
    }

    private Boolean invokeProbe(Method m, String faithId, UUID factionId, int x, int z, String world) {
        try {
            Class<?>[] types = m.getParameterTypes();
            Object[] args = new Object[types.length];
            int ints = 0;
            for (int i = 0; i < types.length; i++) {
                if (types[i] == String.class) args[i] = args[i] != null ? args[i] : (world != null && i > 0 ? world : faithId);
                else if (types[i] == UUID.class) args[i] = factionId;
                else if (types[i] == int.class || types[i] == Integer.class) args[i] = (ints++ == 0 ? x : z);
                else if (types[i] == boolean.class) args[i] = false;
                else args[i] = null;
            }
            // First String param is the faith; a second String param is the world.
            int strings = 0;
            for (int i = 0; i < types.length; i++) if (types[i] == String.class) { args[i] = (strings++ == 0 ? faithId : world); }
            Object v = m.invoke(faithPlugin, args);
            return v instanceof Boolean b ? b : null;
        } catch (ReflectiveOperationException | RuntimeException e) { return null; }
    }
}

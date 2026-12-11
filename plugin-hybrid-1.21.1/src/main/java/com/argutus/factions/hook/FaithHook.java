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
 *
 * Audit sweep 1.6.2 (HIGH-1/MED-16): hook resolution discipline, following
 * the proven ArgutusNPCs 1.4.2 RetryableHook pattern - TRANSIENT outcomes
 * (target plugin absent, present but not yet enabled, or its manager still
 * null) are NEVER latched and retry on the next call; a partial success
 * never latches the missing remainder; only a GENUINE reflective signature
 * failure against an ENABLED target hard-caches, logged as a genuine
 * failure so it is distinguishable from a transient miss.
 */
public final class FaithHook {

    private final Logger logger;
    private Object faithPlugin;
    private Method stateFaithOf, majorityFaithOf, religiousCBs, applySettlement, isCultState, religionName;
    private Method holySiteClaim, coReligionistClaim;
    private boolean resolved;
    private final boolean[] absentWarned = {false};
    private final boolean[] notReadyWarned = {false};

    public FaithHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return faithPlugin != null;
        Plugin plugin = HookResolution.presentEnabled(logger, "ArgutusFaith", "ArgutusFaith",
                absentWarned, notReadyWarned,
                "religious wars unavailable (will retry).", "faith hook will retry.");
        if (plugin == null) return false; // TRANSIENT - never latched
        // All-or-nothing method set (HIGH-1): resolve into LOCALS first; a
        // missing required method is a genuine failure against an enabled
        // plugin and only THEN latches - a half-set method table is never
        // committed.
        try {
            Class<?> c = plugin.getClass();
            Method mStateFaithOf = c.getMethod("stateFaithOf", UUID.class);
            Method mMajorityFaithOf = c.getMethod("majorityFaithOf", UUID.class);
            Method mReligiousCBs = c.getMethod("religiousCBs", UUID.class, UUID.class);
            Method mApplySettlement = c.getMethod("applyReligiousSettlement", String.class, UUID.class, UUID.class, String.class);
            Method mIsCultState = null, mReligionName = null;
            try { mIsCultState = c.getMethod("isCultState", UUID.class); } catch (NoSuchMethodException ignored) {}
            try { mReligionName = c.getMethod("religionName", String.class); } catch (NoSuchMethodException ignored) {}
            Method mHolySiteClaim = findByName(c, "isHolySiteClaim");
            Method mCoReligionistClaim = findByName(c, "isCoReligionistMajorityClaim");
            stateFaithOf = mStateFaithOf;
            majorityFaithOf = mMajorityFaithOf;
            religiousCBs = mReligiousCBs;
            applySettlement = mApplySettlement;
            isCultState = mIsCultState;
            religionName = mReligionName;
            holySiteClaim = mHolySiteClaim;
            coReligionistClaim = mCoReligionistClaim;
            faithPlugin = plugin;
            resolved = true;
            logger.info("ArgutusFaith hooked (religious wars live).");
            return true;
        } catch (ReflectiveOperationException e) {
            resolved = true; // GENUINE failure against an ENABLED plugin - hard-cache
            logger.warning("ArgutusFaith hook GENUINE failure against the enabled plugin (" + e.getMessage()
                    + ") - signature mismatch cached; religious wars unavailable until restart.");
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

    // F-1 (1.6.12): OPTIONAL probe - the state faith's temple location for
    // this faction ("world;x;y;z", Faith's Temple.locRef), resolved in its
    // OWN try/catch off FaithManager.temples(); null when Faith is absent,
    // the faction has no state faith, or no temple of it is registered to
    // the faction. Never a hook failure.
    private boolean templeResolved;
    private Method faithManagerM, templesM, templeReligionM, templeFactionM, templeCustodianM, templeLocM;
    /**
     * 1.6.19 route-all-sinks probe: a faction (other than
     * {@code excludeFactionId}) holding a temple of {@code faithId} -
     * the desecration fee's recipient. Null when Faith is absent, the
     * faith is blank, or no other faction holds such a temple.
     */
    public UUID templeFactionOfFaith(String faithId, UUID excludeFactionId) {
        if (!available() || faithId == null || faithId.isBlank()) return null;
        if (!templeResolved) {
            // Resolve the temple accessors via the location probe's path.
            templeLocationOf(excludeFactionId);
        }
        if (templesM == null) return null;
        try {
            Object mgr = faithManagerM.invoke(faithPlugin);
            Object list = templesM.invoke(mgr);
            if (!(list instanceof java.util.List<?> temples)) return null;
            for (Object t : temples) {
                if (!faithId.equals(String.valueOf(templeReligionM.invoke(t)))) continue;
                Object holder = templeFactionM.invoke(t);
                if (holder instanceof UUID id && !id.equals(excludeFactionId)) return id;
                Object custodian = templeCustodianM.invoke(t);
                if (custodian instanceof UUID id && !id.equals(excludeFactionId)) return id;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
        return null;
    }

    public String templeLocationOf(UUID factionId) {
        if (!available() || factionId == null) return null;
        String faithId = stateFaithOf(factionId);
        if (faithId == null || faithId.isBlank()) return null;
        if (!templeResolved) {
            templeResolved = true;
            try {
                faithManagerM = faithPlugin.getClass().getMethod("manager");
                Object mgr = faithManagerM.invoke(faithPlugin);
                if (mgr == null) return null;
                templesM = mgr.getClass().getMethod("temples");
                Class<?> templeClass = Class.forName("com.argutus.faith.model.Temple");
                templeReligionM = templeClass.getMethod("religionId");
                templeFactionM = templeClass.getMethod("factionId");
                templeCustodianM = templeClass.getMethod("custodianFactionId");
                templeLocM = templeClass.getMethod("locRef");
            } catch (ReflectiveOperationException | RuntimeException e) { templesM = null; }
        }
        if (templesM == null) return null;
        try {
            Object mgr = faithManagerM.invoke(faithPlugin);
            Object list = templesM.invoke(mgr);
            if (!(list instanceof java.util.List<?> temples)) return null;
            for (Object t : temples) {
                if (!faithId.equals(String.valueOf(templeReligionM.invoke(t)))) continue;
                if (factionId.equals(templeFactionM.invoke(t)) || factionId.equals(templeCustodianM.invoke(t))) {
                    Object loc = templeLocM.invoke(t);
                    return loc == null ? null : String.valueOf(loc);
                }
            }
        } catch (ReflectiveOperationException ignored) {}
        return null;
    }
}

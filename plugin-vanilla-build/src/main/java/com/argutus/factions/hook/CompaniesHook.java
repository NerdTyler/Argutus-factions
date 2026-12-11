package com.argutus.factions.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * F-1 (1.6.12): reflective hook into ArgutusCompanies (softdepend),
 * mirroring NPCs' CompaniesHook (SPEC §10.6 F-1: "the reflective contract
 * construction NPCs' CompaniesHook already performs"). Contracts are built
 * by constructing Companies' public Contract model and inserting into
 * CompanyManager.contracts() + save - the poster here is a FACTION, so
 * no Player-actor postContract flow applies. Escrow is the CALLER's job:
 * the reward must already be withdrawn from the faction treasury before
 * postContract is called, and refunded by the caller when it returns null
 * or when cancelOpenContract is used to undo a posting.
 *
 * Resolution discipline matches the house pattern (HookResolution /
 * NPCs 1.4.2): transient outcomes (absent / not-yet-enabled / manager
 * null) are never latched; only a genuine signature failure against an
 * enabled plugin hard-caches.
 */
public final class CompaniesHook {

    public record ContractInfo(UUID id, String posterType, UUID posterId, String kind,
                               double reward, String state, String description,
                               long createdAt, long expiresAt) {}

    private final Logger logger;
    private boolean resolved, ok;
    private Object manager;
    private Method contractsM, saveM, ctId, ctState;
    private Class<?> contractClass, posterTypeClass, kindClass;
    private Constructor<?> contractCtor;
    private final boolean[] absentWarned = {false};
    private final boolean[] notReadyWarned = {false};

    public CompaniesHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        Plugin plugin = HookResolution.presentEnabled(logger, "ArgutusCompanies", "ArgutusCompanies",
                absentWarned, notReadyWarned,
                "quest postings are OFF (will retry).", "companies hook will retry.");
        if (plugin == null) return false; // TRANSIENT - never latched
        Object mgrObj;
        try { mgrObj = plugin.getClass().getMethod("manager").invoke(plugin); }
        catch (ReflectiveOperationException e) { mgrObj = null; }
        if (mgrObj == null) {
            logger.fine("ArgutusCompanies manager() not ready yet - companies hook retries on next use.");
            return false; // TRANSIENT manager-null
        }
        try {
            manager = mgrObj;
            Class<?> mgr = manager.getClass();
            contractsM = mgr.getMethod("contracts");
            saveM = mgr.getMethod("save");
            contractClass = Class.forName("com.argutus.companies.model.Contract");
            posterTypeClass = Class.forName("com.argutus.companies.model.Contract$PosterType");
            kindClass = Class.forName("com.argutus.companies.model.Contract$Kind");
            contractCtor = contractClass.getConstructor(UUID.class, posterTypeClass, UUID.class, String.class,
                    String.class, kindClass, String.class, int.class, String.class, double.class,
                    boolean.class, long.class, long.class);
            ctId = contractClass.getMethod("id");
            ctState = contractClass.getMethod("state");
            resolved = true; ok = true;
            logger.info("ArgutusCompanies hooked - faction quest postings live.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            resolved = true; ok = false;
            logger.warning("ArgutusCompanies hook GENUINE failure against the enabled plugin (" + e.getMessage()
                    + ") - signature mismatch cached; quest postings unavailable until restart.");
            return false;
        }
    }

    public boolean available() { return resolve(); }

    /**
     * Post a contract directly onto the board. kind: "SERVICE" (quest
     * families) or "DELIVERY" (completeness - item/amount then apply).
     * Returns the contract id, or null on any failure (caller refunds).
     */
    @SuppressWarnings("unchecked")
    public UUID postContract(String posterType, UUID posterId, String posterName, String posterGov,
                             String kind, String item, int amount, String description,
                             double reward, boolean openToIndividuals, long expiryHours) {
        if (!resolve()) return null;
        try {
            Object pt = Enum.valueOf((Class<Enum>) posterTypeClass, posterType);
            Object k = Enum.valueOf((Class<Enum>) kindClass, kind);
            long now = System.currentTimeMillis();
            Object ct = contractCtor.newInstance(UUID.randomUUID(), pt, posterId, posterName, posterGov,
                    k, item, amount, description, reward, openToIndividuals, now, now + expiryHours * 3_600_000L);
            Map<UUID, Object> map = (Map<UUID, Object>) contractsM.invoke(manager);
            UUID id = (UUID) ctId.invoke(ct);
            map.put(id, ct);
            saveM.invoke(manager);
            return id;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("Quest contract post failed: " + e.getMessage());
            return null;
        }
    }

    /** Remove a still-OPEN contract from the board (the refund path). Escrow refund is the caller's job. */
    public boolean cancelOpenContract(UUID contractId) {
        if (!resolve() || contractId == null) return false;
        try {
            Map<?, ?> map = (Map<?, ?>) contractsM.invoke(manager);
            Object ct = map.get(contractId);
            if (ct == null) return false;
            if (!"OPEN".equals(String.valueOf(ctState.invoke(ct)))) return false;
            map.remove(contractId);
            saveM.invoke(manager);
            return true;
        } catch (ReflectiveOperationException e) { return false; }
    }

    /** One contract by id (any state), or null. */
    public ContractInfo contractById(UUID contractId) {
        if (!resolve() || contractId == null) return null;
        try {
            Map<?, ?> map = (Map<?, ?>) contractsM.invoke(manager);
            Object ct = map.get(contractId);
            return ct == null ? null : info(ct);
        } catch (ReflectiveOperationException e) { return null; }
    }

    /** All contracts (OPEN + ACCEPTED) posted by the given poster id. */
    public List<ContractInfo> contractsOf(UUID posterId) {
        List<ContractInfo> out = new ArrayList<>();
        if (!resolve() || posterId == null) return out;
        try {
            Method posterIdM = contractClass.getMethod("posterId");
            Map<?, ?> map = (Map<?, ?>) contractsM.invoke(manager);
            for (Object ct : map.values()) {
                if (!posterId.equals(posterIdM.invoke(ct))) continue;
                ContractInfo i = info(ct);
                if (i != null && ("OPEN".equals(i.state()) || "ACCEPTED".equals(i.state()))) out.add(i);
            }
        } catch (ReflectiveOperationException ignored) {}
        return out;
    }

    // ---------- territory reads (1.6.13) ----------
    // CompanyManager.companyAt(String chunkKey) -> Company(id(), name()).
    // Resolved lazily and SUCCESS-ONLY, like Companies' own FactionsHook
    // sub-resolvers: a failure here retries on the next call and can
    // never latch or disturb the contract path above.

    /** Snapshot of a company claim: the company claiming one chunk. */
    public record CompanyClaimInfo(UUID id, String name) {}

    private Method companyAtM, coIdM, coNameM;
    private boolean companyReadReady;

    private boolean resolveCompanyRead() {
        if (companyReadReady) return true;
        if (!resolve()) return false;
        try {
            companyAtM = manager.getClass().getMethod("companyAt", String.class);
            Class<?> companyClass = Class.forName("com.argutus.companies.model.Company");
            coIdM = companyClass.getMethod("id");
            coNameM = companyClass.getMethod("name");
            companyReadReady = true;
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    /** The company claiming this chunk ("world:cx:cz"), or null for no company claim / hook down. */
    public CompanyClaimInfo companyClaimAt(String chunkKey) {
        if (chunkKey == null || !resolveCompanyRead()) return null;
        try {
            Object co = companyAtM.invoke(manager, chunkKey);
            if (co == null) return null;
            return new CompanyClaimInfo((UUID) coIdM.invoke(co), (String) coNameM.invoke(co));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    // ---------- group-trust reads (1.6.17) ----------
    // CompanyManager.nameMatches(String) / byId(UUID) / companies() and
    // Company.isMember(UUID) (CEO + board + employees). Same lazy,
    // success-only resolution as the territory reads above; every read
    // fails closed (empty / false) when Companies is absent.

    /** Snapshot of a company identity for group trust. */
    public record CompanyInfo(UUID id, String name) {}

    private Method nameMatchesM, byIdM, companiesM, coIsMemberM;
    private boolean trustReadReady;

    private boolean resolveTrustRead() {
        if (trustReadReady) return true;
        if (!resolveCompanyRead()) return false;
        try {
            Class<?> mgr = manager.getClass();
            nameMatchesM = mgr.getMethod("nameMatches", String.class);
            byIdM = mgr.getMethod("byId", UUID.class);
            companiesM = mgr.getMethod("companies");
            Class<?> companyClass = Class.forName("com.argutus.companies.model.Company");
            coIsMemberM = companyClass.getMethod("isMember", UUID.class);
            trustReadReady = true;
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    private CompanyInfo infoOf(Object co) {
        if (co == null) return null;
        try {
            return new CompanyInfo((UUID) coIdM.invoke(co), (String) coNameM.invoke(co));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** Every company a typed name could mean (Companies' own ambiguity-aware match). */
    public List<CompanyInfo> companiesNamed(String name) {
        List<CompanyInfo> out = new ArrayList<>();
        if (name == null || name.isBlank() || !resolveTrustRead()) return out;
        try {
            for (Object co : (List<?>) nameMatchesM.invoke(manager, name)) {
                CompanyInfo i = infoOf(co);
                if (i != null) out.add(i);
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
        return out;
    }

    /** One company by id, or null (dissolved / hook down). */
    public CompanyInfo companyById(UUID id) {
        if (id == null || !resolveTrustRead()) return null;
        try {
            return infoOf(byIdM.invoke(manager, id));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** All live companies (GUI picker). Empty when the hook is down. */
    public List<CompanyInfo> allCompanies() {
        List<CompanyInfo> out = new ArrayList<>();
        if (!resolveTrustRead()) return out;
        try {
            for (Object co : ((Map<?, ?>) companiesM.invoke(manager)).values()) {
                CompanyInfo i = infoOf(co);
                if (i != null) out.add(i);
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
        return out;
    }

    /**
     * Live membership read: is the player CEO/board/employee of ANY of the
     * given companies? Dissolved companies are inert (byId null = skip);
     * hook down = false (fail closed).
     */
    public boolean isMemberOfAny(java.util.Set<UUID> companyIds, UUID player) {
        if (companyIds == null || companyIds.isEmpty() || player == null || !resolveTrustRead()) {
            return false;
        }
        try {
            for (UUID id : companyIds) {
                Object co = byIdM.invoke(manager, id);
                if (co != null && Boolean.TRUE.equals(coIsMemberM.invoke(co, player))) {
                    return true;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
        return false;
    }

    private ContractInfo info(Object ct) {
        try {
            return new ContractInfo((UUID) ctId.invoke(ct),
                    String.valueOf(contractClass.getMethod("posterType").invoke(ct)),
                    (UUID) contractClass.getMethod("posterId").invoke(ct),
                    String.valueOf(contractClass.getMethod("kind").invoke(ct)),
                    ((Number) contractClass.getMethod("reward").invoke(ct)).doubleValue(),
                    String.valueOf(ctState.invoke(ct)),
                    (String) contractClass.getMethod("description").invoke(ct),
                    ((Number) contractClass.getMethod("createdAt").invoke(ct)).longValue(),
                    ((Number) contractClass.getMethod("expiresAt").invoke(ct)).longValue());
        } catch (ReflectiveOperationException e) { return null; }
    }
}

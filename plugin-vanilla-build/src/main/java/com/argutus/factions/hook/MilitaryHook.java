package com.argutus.factions.hook;

import com.argutus.factions.FactionManager;
import com.argutus.factions.logic.EspionageAccess;
import com.argutus.factions.logic.MilitaryMath;
import com.argutus.factions.model.Faction;
import com.argutus.factions.model.WarParty;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * PUBLIC Phase 9 military API for other plugins (notably ArgutusNPCs).
 * Deliberate design (SPEC military addendum): Factions owns PLAYER
 * enlistment plus the ladder / pay / promotion MATH. Citizen soldiers are
 * tracked by ArgutusNPCs (citizen service is NPCs-tracked) — NPCs reads the
 * ladder data and citizen auto-promotion ceiling through here, keeping ONE
 * source of truth for the math. Physical citizen-party movement is
 * NPCs-entity-side: Factions exposes order/party RECORDS here and never
 * spawns NPC entities.
 *
 * Director NEVER list, enforced by ABSENCE: there is no method here (or on
 * FactionManager) by which a Director/AI caller enlists, discharges or
 * promotes a PLAYER, and no Director coup-participation method at all.
 * Player promotion past Captain is leader-only in the runtime.
 */
public final class MilitaryHook {
    private final FactionManager manager;
    public MilitaryHook(FactionManager manager) { this.manager = manager; }

    // ---- ladder data for NPCs (citizen soldier ranks live NPCs-side) ----
    public List<String> rankLadder() { List<String> out = new ArrayList<>(); for (MilitaryMath.Rank r : MilitaryMath.Rank.values()) out.add(r.name()); return out; }
    public String rankName(String governmentId, String rank) { try { return MilitaryMath.rankName(governmentId, MilitaryMath.Rank.valueOf(rank)); } catch (IllegalArgumentException e) { return rank; } }
    public double promotionThreshold(String rank, String governmentId) { try { return MilitaryMath.promotionThreshold(MilitaryMath.Rank.valueOf(rank), governmentId); } catch (IllegalArgumentException e) { return Double.MAX_VALUE; } }
    public double promotionScore(int serviceDays, int musters, int battles, int defense, int training, int commendations, int skillTotal, String governmentId) {
        return MilitaryMath.promotionScore(serviceDays, musters, battles, defense, training, commendations, skillTotal, governmentId);
    }
    public boolean citizenAutoPromotionAllowed(String toRank) { try { return MilitaryMath.citizenAutoPromotionAllowed(MilitaryMath.Rank.valueOf(toRank)); } catch (IllegalArgumentException e) { return false; } }
    public double dailyPay(String rank, String governmentId, double basePay, boolean royalGuard) { try { return MilitaryMath.dailyPay(MilitaryMath.Rank.valueOf(rank), governmentId, basePay, royalGuard); } catch (IllegalArgumentException e) { return 0; } }
    public int standingCap(int population, String governmentId) { return MilitaryMath.standingCap(population, governmentId); }

    // ---- player enlistment reads (writes happen only via /f player commands) ----
    public String playerRank(UUID factionId, UUID player) { var s = manager.soldier(factionId, player); return s == null ? "" : s.rank().name(); }
    public boolean isEnlisted(UUID factionId, UUID player) { return manager.soldier(factionId, player) != null && manager.soldier(factionId, player).status() == com.argutus.factions.model.Soldier.Status.ACTIVE; }
    public double playerArrears(UUID factionId, UUID player) { var s = manager.soldier(factionId, player); return s == null ? 0 : s.arrears(); }
    public int activeSoldiers(UUID factionId) { Faction f = manager.byId(factionId); return f == null ? 0 : f.military().activeSoldiers(); }
    public int expectedDefenders(UUID factionId, String claimKey) { return manager.expectedDefenders(factionId, claimKey); }
    public double prestige(UUID factionId) { Faction f = manager.byId(factionId); return f == null ? 0 : f.military().prestige(); }
    public double prestigeDiplomacyWeight(UUID factionId) { return com.argutus.factions.logic.PrestigeMath.diplomacyWeight(prestige(factionId)); }
    public double prestigeMigrationQuality(UUID factionId) { return com.argutus.factions.logic.PrestigeMath.migrationQuality(prestige(factionId)); }

    // ---- order layer for the NPCs wave: party/order records (data only) ----
    public List<Map<String, Object>> activeParties(UUID factionId) {
        List<Map<String, Object>> out = new ArrayList<>();
        Faction f = manager.byId(factionId); if (f == null) return out;
        for (WarParty p : f.military().parties()) if ("ACTIVE".equals(p.status())) out.add(partyView(p));
        return out;
    }
    public Map<String, Object> partyView(WarParty p) {
        java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("id", p.id().toString()); out.put("faction", p.factionId().toString());
        out.put("issuer", p.issuer() == null ? "" : p.issuer().toString()); out.put("issuerName", p.issuerName());
        out.put("order", p.order().name()); out.put("roe", p.roe().name()); out.put("target", p.target());
        out.put("fieldCommander", p.fieldCommander()); out.put("members", List.copyOf(p.members()));
        out.put("leaderPresent", p.leaderPresent()); out.put("officerPresent", p.officerPresent());
        // Audit fix E-2: dispatched-party resolution reads the command-presence
        // bonus here, computed from the party's persisted flags (locked +8/+4/+12).
        out.put("presenceBonus", manager.militaryRuntime().presenceBonus(p));
        out.put("dispatchedAt", p.dispatchedAt()); out.put("status", p.status());
        return out;
    }
    /** Command-presence bonus for one party, from its persisted flags (0 when the party is unknown). */
    public double presenceBonus(UUID factionId, UUID partyId) {
        Faction f = manager.byId(factionId); if (f == null) return 0.0;
        for (WarParty p : f.military().parties()) if (p.id().equals(partyId)) return manager.militaryRuntime().presenceBonus(p);
        return 0.0;
    }
    /** NPCs files the after-action report when a dispatched party returns (record only; no entities here). */
    public void fileAfterActionReport(UUID factionId, UUID partyId, int returned, int casualties, String result) {
        manager.fileAfterActionReport(factionId, partyId, returned, casualties, result);
    }
    /** Espionage seam (Phase 9 item 12): best access level of one faction inside a target. */
    public EspionageAccess espionageAccessLevel(UUID actorFactionId, UUID targetFactionId) { return manager.espionageAccessLevel(actorFactionId, targetFactionId); }
}

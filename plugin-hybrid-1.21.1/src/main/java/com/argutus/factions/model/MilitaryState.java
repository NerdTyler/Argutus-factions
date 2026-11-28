package com.argutus.factions.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Per-faction Phase 9 military state, persisted inside factions.yml by FactionStore. */
public final class MilitaryState {
    private final Map<UUID, Soldier> soldiers = new LinkedHashMap<>();
    private final List<WarParty> parties = new ArrayList<>();
    /** After-action reports: "atMillis|partyId|issuerName|order|target|sent|returned|casualties|result" lines. */
    private final List<String> reports = new ArrayList<>();
    /** Coup approaches: soldier uuid -> choice ("" pending, JOIN, LOYAL, ASIDE). Secret until resolution. */
    private final Map<UUID, String> approachChoices = new LinkedHashMap<>();
    private boolean approachActive;
    private UUID approachCoupId;
    private String crisisKind = "NONE";
    private String crisisPath = "";
    private long crisisSince;
    private double prestige;
    private int warsWon, warsLost, monuments;
    private boolean humiliated;
    private String commendDay = "";
    private int commendationsToday;
    private double lastPayrollTotal;
    private boolean lastPayrollMet = true;
    private long lastMusterAt;
    private String rallyPoint = "";

    public Map<UUID, Soldier> soldiers() { return soldiers; }
    public List<WarParty> parties() { return parties; }
    public List<String> reports() { return reports; }
    public Map<UUID, String> approachChoices() { return approachChoices; }
    public boolean approachActive() { return approachActive; } public void setApproachActive(boolean v) { approachActive = v; }
    public UUID approachCoupId() { return approachCoupId; } public void setApproachCoupId(UUID v) { approachCoupId = v; }
    public String crisisKind() { return crisisKind; } public void setCrisisKind(String v) { crisisKind = v == null ? "NONE" : v; }
    public String crisisPath() { return crisisPath; } public void setCrisisPath(String v) { crisisPath = v == null ? "" : v; }
    public long crisisSince() { return crisisSince; } public void setCrisisSince(long v) { crisisSince = v; }
    public double prestige() { return prestige; } public void setPrestige(double v) { prestige = v; }
    public int warsWon() { return warsWon; } public void setWarsWon(int v) { warsWon = v; }
    public int warsLost() { return warsLost; } public void setWarsLost(int v) { warsLost = v; }
    public int monuments() { return monuments; } public void setMonuments(int v) { monuments = v; }
    public boolean humiliated() { return humiliated; } public void setHumiliated(boolean v) { humiliated = v; }
    public String commendDay() { return commendDay; } public void setCommendDay(String v) { commendDay = v == null ? "" : v; }
    public int commendationsToday() { return commendationsToday; } public void setCommendationsToday(int v) { commendationsToday = v; }
    public double lastPayrollTotal() { return lastPayrollTotal; } public void setLastPayrollTotal(double v) { lastPayrollTotal = v; }
    public boolean lastPayrollMet() { return lastPayrollMet; } public void setLastPayrollMet(boolean v) { lastPayrollMet = v; }
    public long lastMusterAt() { return lastMusterAt; } public void setLastMusterAt(long v) { lastMusterAt = v; }
    public String rallyPoint() { return rallyPoint; } public void setRallyPoint(String v) { rallyPoint = v == null ? "" : v; }

    public int activeSoldiers() { int n = 0; for (Soldier s : soldiers.values()) if (s.status() == Soldier.Status.ACTIVE) n++; return n; }
    public double totalArrears() { double t = 0; for (Soldier s : soldiers.values()) t += s.arrears(); return t; }
}

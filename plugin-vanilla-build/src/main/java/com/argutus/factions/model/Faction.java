package com.argutus.factions.model;

import com.argutus.factions.logic.TreasuryLedger;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Mutable faction state. Persistence lives in FactionStore; rules live in the government modules. */
public final class Faction {

    public static final class MemberData {
        public Rank rank;
        public long joinedAt;
        public double lifetimeContribution;

        public MemberData(Rank rank, long joinedAt) {
            this.rank = rank;
            this.joinedAt = joinedAt;
            this.lifetimeContribution = 0.0;
        }
    }

    private final UUID id;
    private String name;
    private String description = "";
    private String governmentId;
    private String title;
    private UUID leader;
    private final Map<UUID, MemberData> members = new LinkedHashMap<>();
    /** Claim keys "world:x:z" in claim order (oldest first - upkeep drops from the front). */
    private final Set<String> claims = new LinkedHashSet<>();
    private final Map<String, Long> claimTimes = new LinkedHashMap<>();
    private final TreasuryLedger treasury = new TreasuryLedger();
    /** v1.6.19 ROUTE ALL SINKS (Tyler 2026-12-11): the realm
     *  public-works / endowment fund. Charges whose meant recipient is
     *  the realm itself (land upkeep, claim cost, Watch wages,
     *  government/doctrine/tradition/title changes, feudal levy
     *  surcharge, desecration with no opposing temple faction) land
     *  here instead of vanishing. Separate from the spendable
     *  treasury, so every cost stays real; swept to the leader on
     *  disband. Additive: absent on old saves/records = 0. */
    private double realmFund;
    private double taxRate;
    private boolean open;
    private long createdAt;
    private String homeWorld;
    private double homeX, homeY, homeZ;
    private float homeYaw, homePitch;
    private boolean hasHome;
    private long govChangeCooldownUntil;
    private long transitionUntil;
    private long offlineWarnedAt;       // first time the offline-tax threshold was crossed (0 = never)
    private long upkeepDebtSince;       // when the treasury first failed upkeep (0 = solvent)
    private long presidentTermEnd;
    private String presidentSpendDay = "";
    private double presidentSpendToday;
    private long luckUntil;
    private boolean regencyAnnounced;

    // ---------- Phase 2/3/4 state ----------
    private String doctrineId = "none";
    private long doctrineCooldownUntil;
    private String compositionStatus = "FOUNDING";
    private String compositionRace;
    private double compositionShare;
    private int compositionDistinctRaces;
    private boolean watchEnabled;
    private boolean vampireWelcome;
    private boolean werewolfWelcome;
    private long sabotageUntil;
    private long decapitatedUntil;
    private long decapitateImmuneUntil;
    private long alertImmuneUntil;
    private long inciteUntil;
    private long instabilityUntil;
    private UUID deputy;
    private int rotationIndex;
    private final java.util.List<UUID> council = new ArrayList<>();
    private String altarClaim;
    private String cursedAltarClaim;
    private long riteUntil;
    private boolean cursedActive;
    /** Feudal: fief funds per lord (the royal treasury is the main ledger; the King's own fund is keyed by the leader's uuid too). */
    private final Map<UUID, Double> fiefFunds = new LinkedHashMap<>();
    /** Feudal: claim key -> the lord who claimed it (their fief). */
    private final Map<String, UUID> claimLords = new LinkedHashMap<>();
    /** Failed-coup traitors: player -> traitor mark expiry. */
    private final Map<UUID, Long> traitors = new LinkedHashMap<>();
    /** Exiled players: player -> no-rejoin expiry. */
    private final Map<UUID, Long> noRejoin = new LinkedHashMap<>();
    private long civilWarImmuneUntil;
    private long peaceSince;
    private final Set<UUID> taxedThisCycle = new LinkedHashSet<>();
    /** v1.6.16 TRUST: outsiders this faction trusts with build/open access to its claims.
     *  NOT members: no rank, treasury, claim or PvP consequence (see logic.TrustAccess). */
    private final Set<UUID> trustedPlayers = new LinkedHashSet<>();
    /** v1.6.17 GROUP TRUST: whole factions / companies this faction trusts -
     *  their members/employees get the trusted-player access, suspended while
     *  the visitor's faction is at enemy/war with this one (war overrides). */
    private final Set<UUID> trustedFactions = new LinkedHashSet<>();
    private final Set<UUID> trustedCompanies = new LinkedHashSet<>();
    private long freeGovChangeUntil;
    private long overclaimCooldownUntil;
    /** Espionage cooldowns: "actionId:targetFactionId" -> ready-at millis. */
    private final Map<String, Long> spyCooldowns = new LinkedHashMap<>();

    // ---------- v1.4.0: succession + constitution ----------
    private long lastLeaderActivity;
    private java.util.UUID heirUuid;
    private long interimSince;
    private boolean successionNoticeSent;
    private boolean successionVotePending;
    private String interimSpendDay = "";
    private double interimSpendToday;
    /** Succession ledger: "atMillis|oldLeaderUuid|newLeaderUuid|rule" entries, oldest first. */
    private final java.util.List<String> successionHistory = new ArrayList<>();
    private com.argutus.factions.model.Constitution constitution;
    private final MilitaryState military = new MilitaryState();

    // ---------- Phase 10: traditions ----------
    /** One held tradition: tradition id, slot index, via (FOUNDING|DEED), acquired-at millis. */
    public record TraditionSlot(String traditionId, int slot, String via, long acquiredAt) {}
    private final java.util.List<TraditionSlot> traditions = new ArrayList<>();
    /** Deed progress counters: deed key -> accumulated progress (double for the 0.7x NPC pace, R41). */
    private final Map<String, Double> traditionProgress = new LinkedHashMap<>();
    /** Deed-complete traditions awaiting a decision: tradition id -> available-since millis. */
    private final Map<String, Long> traditionAvailable = new LinkedHashMap<>();
    /** Per-slot replacement cooldown: slot index -> ready-at millis. */
    private final Map<Integer, Long> traditionCooldowns = new LinkedHashMap<>();
    private String traditionsVisibility = "PUBLIC";
    private boolean legacySlotEarned;
    private boolean legacyWarWon;
    private boolean legacyCathedralRaised;
    private boolean legacyTopPrestige;
    private long identityCrisisUntil;
    /** Anarchist consensus proposals awaiting assembly ballots are Vote.Type.TRADITION votes; this is the last failed-consensus stamp (diagnostics only). */
    private long lastConsensusFailedAt;

    public Faction(UUID id, String name, String governmentId, String title, UUID leader, long createdAt) {
        this.id = id;
        this.name = name;
        this.governmentId = governmentId;
        this.title = title;
        this.leader = leader;
        this.createdAt = createdAt;
        this.peaceSince = createdAt;
    }

    public UUID id() { return id; }
    public String name() { return name; }
    public void setName(String name) { this.name = name; }
    public String description() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String governmentId() { return governmentId; }
    public void setGovernmentId(String governmentId) { this.governmentId = governmentId; }
    public String title() { return title; }
    public void setTitle(String title) { this.title = title; }
    public UUID leader() { return leader; }
    public void setLeader(UUID leader) { this.leader = leader; }
    public Map<UUID, MemberData> members() { return members; }
    public Set<String> claims() { return claims; }
    public Map<String, Long> claimTimes() { return claimTimes; }
    public TreasuryLedger treasury() { return treasury; }
    public double realmFund() { return realmFund; }
    public void setRealmFund(double v) { this.realmFund = Math.max(0, v); }
    public void creditRealmFund(double amount) { if (amount > 0) realmFund += amount; }
    public double taxRate() { return taxRate; }
    public void setTaxRate(double taxRate) { this.taxRate = taxRate; }
    public boolean open() { return open; }
    public void setOpen(boolean open) { this.open = open; }
    public long createdAt() { return createdAt; }

    public boolean hasHome() { return hasHome; }
    public String homeWorld() { return homeWorld; }
    public double homeX() { return homeX; }
    public double homeY() { return homeY; }
    public double homeZ() { return homeZ; }
    public float homeYaw() { return homeYaw; }
    public float homePitch() { return homePitch; }

    public void setHome(String world, double x, double y, double z, float yaw, float pitch) {
        this.homeWorld = world;
        this.homeX = x;
        this.homeY = y;
        this.homeZ = z;
        this.homeYaw = yaw;
        this.homePitch = pitch;
        this.hasHome = true;
    }

    public void clearHome() {
        this.hasHome = false;
        this.homeWorld = null;
    }

    public long govChangeCooldownUntil() { return govChangeCooldownUntil; }
    public void setGovChangeCooldownUntil(long v) { this.govChangeCooldownUntil = v; }
    public long transitionUntil() { return transitionUntil; }
    public void setTransitionUntil(long v) { this.transitionUntil = v; }
    public long offlineWarnedAt() { return offlineWarnedAt; }
    public void setOfflineWarnedAt(long v) { this.offlineWarnedAt = v; }
    public long upkeepDebtSince() { return upkeepDebtSince; }
    public void setUpkeepDebtSince(long v) { this.upkeepDebtSince = v; }
    public long presidentTermEnd() { return presidentTermEnd; }
    public void setPresidentTermEnd(long v) { this.presidentTermEnd = v; }
    public String presidentSpendDay() { return presidentSpendDay; }
    public double presidentSpendToday() { return presidentSpendToday; }

    public void recordPresidentSpend(String day, double amount) {
        if (!day.equals(this.presidentSpendDay)) {
            this.presidentSpendDay = day;
            this.presidentSpendToday = 0.0;
        }
        this.presidentSpendToday += amount;
    }

    public double presidentSpendOn(String day) {
        return day.equals(this.presidentSpendDay) ? this.presidentSpendToday : 0.0;
    }

    public long luckUntil() { return luckUntil; }
    public void setLuckUntil(long v) { this.luckUntil = v; }
    public boolean regencyAnnounced() { return regencyAnnounced; }
    public void setRegencyAnnounced(boolean v) { this.regencyAnnounced = v; }

    // ---------- Phase 2/3/4 accessors ----------
    public String doctrineId() { return doctrineId; }
    public void setDoctrineId(String v) { this.doctrineId = v == null ? "none" : v; }
    public long doctrineCooldownUntil() { return doctrineCooldownUntil; }
    public void setDoctrineCooldownUntil(long v) { this.doctrineCooldownUntil = v; }
    public String compositionStatus() { return compositionStatus; }
    public void setCompositionStatus(String v) { this.compositionStatus = v == null ? "FOUNDING" : v; }
    public String compositionRace() { return compositionRace; }
    public void setCompositionRace(String v) { this.compositionRace = v; }
    public double compositionShare() { return compositionShare; }
    public void setCompositionShare(double v) { this.compositionShare = v; }
    public int compositionDistinctRaces() { return compositionDistinctRaces; }
    public void setCompositionDistinctRaces(int v) { this.compositionDistinctRaces = v; }
    public boolean watchEnabled() { return watchEnabled; }
    public void setWatchEnabled(boolean v) { this.watchEnabled = v; }
    public boolean vampireWelcome() { return vampireWelcome; }
    public void setVampireWelcome(boolean v) { this.vampireWelcome = v; }
    public boolean werewolfWelcome() { return werewolfWelcome; }
    public void setWerewolfWelcome(boolean v) { this.werewolfWelcome = v; }
    public long sabotageUntil() { return sabotageUntil; }
    public void setSabotageUntil(long v) { this.sabotageUntil = v; }
    public long decapitatedUntil() { return decapitatedUntil; }
    public void setDecapitatedUntil(long v) { this.decapitatedUntil = v; }
    public long decapitateImmuneUntil() { return decapitateImmuneUntil; }
    public void setDecapitateImmuneUntil(long v) { this.decapitateImmuneUntil = v; }
    public long alertImmuneUntil() { return alertImmuneUntil; }
    public void setAlertImmuneUntil(long v) { this.alertImmuneUntil = v; }
    public long inciteUntil() { return inciteUntil; }
    public void setInciteUntil(long v) { this.inciteUntil = v; }
    public long instabilityUntil() { return instabilityUntil; }
    public void setInstabilityUntil(long v) { this.instabilityUntil = v; }
    public UUID deputy() { return deputy; }
    public void setDeputy(UUID v) { this.deputy = v; }
    public int rotationIndex() { return rotationIndex; }
    public void setRotationIndex(int v) { this.rotationIndex = v; }
    public java.util.List<UUID> council() { return council; }
    public String altarClaim() { return altarClaim; }
    public void setAltarClaim(String v) { this.altarClaim = v; }
    public String cursedAltarClaim() { return cursedAltarClaim; }
    public void setCursedAltarClaim(String v) { this.cursedAltarClaim = v; }
    public long riteUntil() { return riteUntil; }
    public void setRiteUntil(long v) { this.riteUntil = v; }
    public boolean cursedActive() { return cursedActive; }
    public void setCursedActive(boolean v) { this.cursedActive = v; }
    public Map<UUID, Double> fiefFunds() { return fiefFunds; }
    public Map<String, UUID> claimLords() { return claimLords; }
    public Map<UUID, Long> traitors() { return traitors; }
    public Map<UUID, Long> noRejoin() { return noRejoin; }
    public long civilWarImmuneUntil() { return civilWarImmuneUntil; }
    public void setCivilWarImmuneUntil(long v) { this.civilWarImmuneUntil = v; }
    public long peaceSince() { return peaceSince; }
    public void setPeaceSince(long v) { this.peaceSince = v; }
    public Set<UUID> taxedThisCycle() { return taxedThisCycle; }
    public Set<UUID> trustedPlayers() { return trustedPlayers; }
    /** v1.6.17: trusted faction ids (group trust - see logic.TrustAccess). */
    public Set<UUID> trustedFactions() { return trustedFactions; }
    /** v1.6.17: trusted company ids (group trust - see logic.TrustAccess). */
    public Set<UUID> trustedCompanies() { return trustedCompanies; }
    /** v1.6.16: claim-access trust check (logic.TrustAccess is the rule's home). */
    public boolean trusts(UUID player) {
        return com.argutus.factions.logic.TrustAccess.isTrusted(trustedPlayers, player);
    }
    public long freeGovChangeUntil() { return freeGovChangeUntil; }
    public void setFreeGovChangeUntil(long v) { this.freeGovChangeUntil = v; }
    public long overclaimCooldownUntil() { return overclaimCooldownUntil; }
    public void setOverclaimCooldownUntil(long v) { this.overclaimCooldownUntil = v; }
    public Map<String, Long> spyCooldowns() { return spyCooldowns; }

    public double fiefFund(UUID lord) {
        return fiefFunds.getOrDefault(lord, 0.0);
    }

    public void depositFief(UUID lord, double amount) {
        if (amount > 0) {
            fiefFunds.merge(lord, amount, Double::sum);
        }
    }

    public boolean withdrawFief(UUID lord, double amount) {
        double current = fiefFund(lord);
        if (amount <= 0 || amount > current) {
            return false;
        }
        fiefFunds.put(lord, current - amount);
        return true;
    }

    // ---------- v1.4.0 accessors ----------
    public long lastLeaderActivity() { return lastLeaderActivity; }
    public void setLastLeaderActivity(long v) { this.lastLeaderActivity = v; }
    public java.util.UUID heirUuid() { return heirUuid; }
    public void setHeirUuid(java.util.UUID v) { this.heirUuid = v; }
    public long interimSince() { return interimSince; }
    public void setInterimSince(long v) { this.interimSince = v; }
    public boolean successionNoticeSent() { return successionNoticeSent; }
    public void setSuccessionNoticeSent(boolean v) { this.successionNoticeSent = v; }
    public boolean successionVotePending() { return successionVotePending; }
    public void setSuccessionVotePending(boolean v) { this.successionVotePending = v; }
    public String interimSpendDay() { return interimSpendDay; }
    public double interimSpendToday() { return interimSpendToday; }
    public void recordInterimSpend(String day, double amount) {
        if (!day.equals(this.interimSpendDay)) { this.interimSpendDay = day; this.interimSpendToday = 0.0; }
        this.interimSpendToday += amount;
    }
    public double interimSpendOn(String day) { return day.equals(this.interimSpendDay) ? this.interimSpendToday : 0.0; }
    public java.util.List<String> successionHistory() { return successionHistory; }
    public MilitaryState military() { return military; }
    public com.argutus.factions.model.Constitution constitution() { return constitution; }
    public void setConstitution(com.argutus.factions.model.Constitution v) { this.constitution = v; }

    // ---------- Phase 10 accessors ----------
    public java.util.List<TraditionSlot> traditions() { return traditions; }
    public Map<String, Double> traditionProgress() { return traditionProgress; }
    public Map<String, Long> traditionAvailable() { return traditionAvailable; }
    public Map<Integer, Long> traditionCooldowns() { return traditionCooldowns; }
    public String traditionsVisibility() { return traditionsVisibility; }
    public void setTraditionsVisibility(String v) { this.traditionsVisibility = "HIDDEN".equalsIgnoreCase(v) ? "HIDDEN" : "PUBLIC"; }
    public boolean traditionsHidden() { return "HIDDEN".equals(traditionsVisibility); }
    public boolean legacySlotEarned() { return legacySlotEarned; }
    public void setLegacySlotEarned(boolean v) { this.legacySlotEarned = v; }
    public boolean legacyWarWon() { return legacyWarWon; }
    public void setLegacyWarWon(boolean v) { this.legacyWarWon = v; }
    public boolean legacyCathedralRaised() { return legacyCathedralRaised; }
    public void setLegacyCathedralRaised(boolean v) { this.legacyCathedralRaised = v; }
    public boolean legacyTopPrestige() { return legacyTopPrestige; }
    public void setLegacyTopPrestige(boolean v) { this.legacyTopPrestige = v; }
    public long identityCrisisUntil() { return identityCrisisUntil; }
    public void setIdentityCrisisUntil(long v) { this.identityCrisisUntil = v; }
    public long lastConsensusFailedAt() { return lastConsensusFailedAt; }
    public void setLastConsensusFailedAt(long v) { this.lastConsensusFailedAt = v; }
    public TraditionSlot traditionAt(int slot) { for (TraditionSlot t : traditions) if (t.slot() == slot) return t; return null; }
    public boolean holdsTradition(String traditionId) { for (TraditionSlot t : traditions) if (t.traditionId().equalsIgnoreCase(traditionId)) return true; return false; }
    public int memberCount() { return members.size(); }
    public int claimCount() { return claims.size(); }

    public Rank rankOf(UUID player) {
        MemberData data = members.get(player);
        return data == null ? null : data.rank;
    }

    /** Government buffs are off during the 24h post-change transition (checked again per-government). */
    public boolean inTransition(long now) {
        return now < transitionUntil;
    }
}

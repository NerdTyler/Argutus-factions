package com.argutus.factions.model;

import com.argutus.factions.logic.TreasuryLedger;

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

    public Faction(UUID id, String name, String governmentId, String title, UUID leader, long createdAt) {
        this.id = id;
        this.name = name;
        this.governmentId = governmentId;
        this.title = title;
        this.leader = leader;
        this.createdAt = createdAt;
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
    public double taxRate() { return taxRate; }
    public void setTaxRate(double taxRate) { this.taxRate = taxRate; }
    public boolean open() { return open; }
    public void setOpen(boolean open) { this.open = open; }
    public long createdAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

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

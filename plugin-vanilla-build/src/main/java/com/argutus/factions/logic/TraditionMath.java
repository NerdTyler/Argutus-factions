package com.argutus.factions.logic;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure logic for Faction Traditions (SPEC addendum 2026-11-27, Phase 10;
 * rulings R34-R41). No Bukkit types - unit-testable.
 *
 * Slots (R34/R35): 1 at founding + 1 at Town (combined population 10)
 * + 1 at City (combined 20) + an optional 4th LEGACY slot that is only
 * ever feat-earned and ships ENABLED. Tier population = PLAYER MEMBERS
 * + CITIZENS COUNTED TOGETHER against the NPCs section 16.3 ladder
 * (Hamlet 5 / Town 10 / City 20) - R35 AS SUPERSEDED, never max-of-either.
 */
public final class TraditionMath {

    private TraditionMath() {}

    // ------------------------------------------------------------ the 16 traditions

    public enum Trad {
        SEAFARING("seafaring", "Seafaring", "The tide is a road, and we run coaches.",
                "port_days", 30, "Operate a port with a commissioned ship on a SHIP route for 30 cumulative days"),
        HORSE_LORDS("horse_lords", "Horse Lords", "We do not walk to war. We arrive.",
                "road_journeys", 25, "Complete 25 caravan journeys on ROAD-mode routes"),
        MASTER_SMITHS("master_smiths", "Master Smiths", "Other factions buy swords. Ours remember making them.",
                "smithing_days", 30, "Citizens hold smithing-industry jobs for 30 cumulative days (founding: host a smithing company)"),
        NIGHT_WORSHIP("night_worship", "Night Worship", "What the sun forbids, the night provides.",
                null, 0, "State faith is an Undeath faith, OR vampire EFFECTIVE-race share >= 25%"),
        STEPPE_RIDERS("steppe_riders", "Steppe Riders", "Home is wherever the herd stopped last night.",
                "raid_wins", 5, "Win 5 dispatched RAID operations (Warband / Junta / Fascist only)"),
        ROOTED_GROVES("rooted_groves", "Rooted Groves", "We were here before the roads. We will be here after them.",
                null, 0, "Treant BASE-race share >= 25% (base race, NOT effective race - R38)"),
        COUNTING_HOUSES("counting_houses", "Counting Houses", "Every coin in the world passes a desk eventually. We own desks.",
                "company_days", 30, "Host 2+ companies for 30 cumulative days (founding: Merchant Oligarchy)"),
        IRON_DISCIPLINE("iron_discipline", "Iron Discipline", "Pay them late and they still stand. That is the whole secret.",
                null, 0, "Government Junta or Fascist"),
        SACRED_ARCHITECTURE("sacred_architecture", "Sacred Architecture", "Stone remembers what sermons forget.",
                "temple_raised", 1, "Raise a temple-tier or cathedral-tier temple of the state faith (founding: Theocracy)"),
        ROAD_WARDENS("road_wardens", "Road Wardens", "A road is a promise. We collect on promises.",
                "road_days", 30, "Hold 40+ chunks of road network for 30 consecutive days"),
        BOUNTIFUL_HARVEST("bountiful_harvest", "Bountiful Harvest", "Nobody marches on an empty stomach. Ours never march.",
                "fed_days", 30, "30 consecutive days fed with zero citizen hunger strikes and a 7-day food stockpile"),
        ARCHIVISTS("archivists", "Archivists", "We write it down. That is why we win later.",
                "school_days", 30, "Operate a school (TEACHER desk) for 30 cumulative days (founding: Technocracy)"),
        OATHBOUND("oathbound", "Oathbound", "An oath is a wall you carry with you.",
                null, 0, "Government Monarchy or Feudal Pact"),
        SHADOW_BROKERS("shadow_brokers", "Shadow Brokers", "Every court has two governments. We are the other one.",
                "spy_successes", 10, "Resolve 10 successful espionage missions"),
        MASTER_MASONS("master_masons", "Master Masons", "Any fool can stack stone. We leave cathedrals.",
                "buildings_completed", 10, "Complete 10 template buildings through the town planner"),
        HALL_OF_THE_DEAD("hall_of_the_dead", "Hall of the Dead", "The dead hold the walls the living sleep behind.",
                "memorial_names", 10, "A memorial wall bearing 10+ names");

        public final String id;
        public final String display;
        public final String flavor;
        /** Deed counter key in the faction's tradition-progress map; null = no deed (pure gate). */
        public final String deedKey;
        public final int deedThreshold;
        public final String gateText;

        Trad(String id, String display, String flavor, String deedKey, int deedThreshold, String gateText) {
            this.id = id; this.display = display; this.flavor = flavor;
            this.deedKey = deedKey; this.deedThreshold = deedThreshold; this.gateText = gateText;
        }

        public boolean deedLocked() { return deedKey != null && !foundingGateAlternative(this); }

        public static Trad byId(String id) {
            if (id == null) return null;
            for (Trad t : values()) if (t.id.equalsIgnoreCase(id.trim())) return t;
            return null;
        }
    }

    /** Traditions whose deed has a founding-gate alternative (company hosted / government). */
    private static boolean foundingGateAlternative(Trad t) {
        return t == Trad.MASTER_SMITHS || t == Trad.COUNTING_HOUSES
                || t == Trad.SACRED_ARCHITECTURE || t == Trad.ARCHIVISTS;
    }

    /** Gate facts a founding / taking faction is evaluated against. Shares are 0..1 fractions. */
    public record GateContext(String governmentId, double treantBaseShare, double vampireEffectiveShare,
                              boolean undeathStateFaith, boolean smithingCompanyHosted) {
        public static GateContext of(String governmentId) {
            return new GateContext(governmentId, 0, 0, false, false);
        }
    }

    private static String norm(String s) { return s == null ? "" : s.trim().toLowerCase(); }

    /**
     * Is this tradition's NON-DEED gate met right now? Deed-locked traditions
     * return false here (a deed is never a founding pick, R36 notwithstanding:
     * meeting the gate is the whole requirement, and a deed IS the gate for
     * deed-locked traditions - it just cannot be met on day one).
     */
    public static boolean gateMet(Trad t, GateContext ctx) {
        if (t == null || ctx == null) return false;
        String gov = norm(ctx.governmentId());
        return switch (t) {
            case SEAFARING, HORSE_LORDS, STEPPE_RIDERS, ROAD_WARDENS, BOUNTIFUL_HARVEST,
                 SHADOW_BROKERS, MASTER_MASONS, HALL_OF_THE_DEAD -> false; // deed only
            case MASTER_SMITHS -> ctx.smithingCompanyHosted();
            // R38 asymmetry, side 1: EFFECTIVE race (a Cursed Treant counts as Vampire).
            case NIGHT_WORSHIP -> ctx.undeathStateFaith() || ctx.vampireEffectiveShare() >= 0.25;
            // R38 asymmetry, side 2: BASE race (a Cursed Treant does NOT count).
            case ROOTED_GROVES -> ctx.treantBaseShare() >= 0.25;
            case COUNTING_HOUSES -> gov.equals("oligarchy");
            case IRON_DISCIPLINE -> gov.equals("junta") || gov.equals("fascist");
            case SACRED_ARCHITECTURE -> gov.equals("theocracy");
            case ARCHIVISTS -> gov.equals("technocracy");
            case OATHBOUND -> gov.equals("monarchy") || gov.equals("feudal");
        };
    }

    /** Government gate for deed traditions that also restrict by government (Steppe Riders). */
    public static boolean governmentAllowed(Trad t, String governmentId) {
        String gov = norm(governmentId);
        return switch (t) {
            case STEPPE_RIDERS -> gov.equals("warband") || gov.equals("junta") || gov.equals("fascist");
            case IRON_DISCIPLINE -> gov.equals("junta") || gov.equals("fascist");
            case OATHBOUND -> gov.equals("monarchy") || gov.equals("feudal");
            default -> true;
        };
    }

    /** Founding-eligible = gate (not deed) tradition whose gate is met. No age floor (R36). */
    public static boolean foundingEligible(Trad t, GateContext ctx) {
        return t != null && !t.deedLocked() && gateMet(t, ctx);
    }

    /** Deed complete? progress is the faction-level counter for the tradition's deed key. */
    public static boolean deedComplete(Trad t, double progress) {
        return t != null && t.deedKey != null && progress >= t.deedThreshold;
    }

    /** Takeable right now: gate met, or deed complete (and government allows). */
    public static boolean takeable(Trad t, GateContext ctx, double deedProgress) {
        if (t == null || !governmentAllowed(t, ctx == null ? null : ctx.governmentId())) return false;
        return gateMet(t, ctx) || deedComplete(t, deedProgress);
    }

    // ------------------------------------------------------------ slots (R34 + R35 superseded)

    /** NPCs section 16.3 ladder thresholds: Hamlet 5 / Town 10 / City 20. */
    public static final int TOWN_POPULATION = 10;
    public static final int CITY_POPULATION = 20;

    /** R35 AS SUPERSEDED: players + citizens counted TOGETHER. Never max-of-either. */
    public static int combinedPopulation(int playerMembers, int citizens) {
        return Math.max(0, playerMembers) + Math.max(0, citizens);
    }

    public static String tierName(int combinedPopulation) {
        if (combinedPopulation >= CITY_POPULATION) return "City";
        if (combinedPopulation >= TOWN_POPULATION) return "Town";
        if (combinedPopulation >= 5) return "Hamlet";
        return "Outpost";
    }

    /** Tier slots only (1 founding + Town + City). Losing a tier never strips a held tradition. */
    public static int tierSlots(int combinedPopulation) {
        int slots = 1;
        if (combinedPopulation >= TOWN_POPULATION) slots++;
        if (combinedPopulation >= CITY_POPULATION) slots++;
        return slots;
    }

    /** Total slots: tier slots + the legacy slot when enabled AND feat-earned (R34 ships enabled). */
    public static int slotCount(int combinedPopulation, boolean legacySlotEnabled, boolean legacyEarned) {
        return tierSlots(combinedPopulation) + (legacySlotEnabled && legacyEarned ? 1 : 0);
    }

    /** Legacy-slot feats (any one earns it): declared war won, cathedral-tier temple, top prestige band. */
    public static boolean legacyFeatEarned(boolean warWon, boolean cathedralRaised, boolean topPrestigeBand) {
        return warWon || cathedralRaised || topPrestigeBand;
    }

    // ------------------------------------------------------------ decision rules (R40)

    public enum DecisionRule {
        LEADER_DECREE, CROWN_DECREE, SUPERMAJORITY, ASSEMBLY_SUPERMAJORITY,
        COUNCIL, BOARD, COUNCIL_SCORE, TENET_BOUND, OATH_RENEGOTIATION, CUSTOM, CONSENSUS
    }

    /** Mirrors ConstitutionMath.amendmentRule's shape; Anarchist = CONSENSUS (R40 general assembly). */
    public static DecisionRule decisionRule(String governmentId) {
        return switch (norm(governmentId)) {
            case "fascist" -> DecisionRule.LEADER_DECREE;
            case "monarchy" -> DecisionRule.CROWN_DECREE;
            case "republic" -> DecisionRule.SUPERMAJORITY;
            case "collective" -> DecisionRule.ASSEMBLY_SUPERMAJORITY;
            case "junta" -> DecisionRule.COUNCIL;
            case "oligarchy" -> DecisionRule.BOARD;
            case "technocracy" -> DecisionRule.COUNCIL_SCORE;
            case "theocracy" -> DecisionRule.TENET_BOUND;
            case "feudal" -> DecisionRule.OATH_RENEGOTIATION;
            case "warband" -> DecisionRule.CUSTOM;
            case "anarchist" -> DecisionRule.CONSENSUS;
            default -> DecisionRule.SUPERMAJORITY;
        };
    }

    /** Rules decided on the spot by one office-holder (no vote). */
    public static boolean isDecreeRule(DecisionRule rule) {
        return rule == DecisionRule.LEADER_DECREE || rule == DecisionRule.CROWN_DECREE
                || rule == DecisionRule.TENET_BOUND || rule == DecisionRule.OATH_RENEGOTIATION
                || rule == DecisionRule.CUSTOM;
    }

    /**
     * R40 consensus (general assembly): adopted only with ZERO objections and
     * at least half the eligible assembly participating. A failed consensus
     * changes nothing - the caller must not mutate any state on false.
     */
    public static boolean consensusReached(int yesVotes, int noVotes, int eligibleVoters) {
        if (eligibleVoters <= 0 || noVotes > 0) return false;
        int cast = yesVotes + noVotes;
        return yesVotes >= 1 && cast * 2 >= eligibleVoters;
    }

    // ------------------------------------------------------------ replacement / crisis (R37)

    /** Repudiation = replacing the FOUNDING tradition, or one held at least crisisHeldDays. */
    public static boolean isRepudiation(boolean isFoundingTradition, long heldDays, long crisisHeldDays) {
        return isFoundingTradition || heldDays >= crisisHeldDays;
    }

    // ------------------------------------------------------------ stacking discipline

    // ------------------------------------------------------------ pool composition (audit fix E-2 wiring)
    // Each capped-pool consumer composes its pool through exactly one of these
    // helpers, fed by FactionManager.traditionPoolPoints (already sub-capped),
    // so the tradition contribution binds identically in every consumer.

    /** XP pool: base bonus fraction + tradition points as a fraction (5 pts = +0.05). */
    public static double composeXpBonus(double baseFraction, double traditionPoints) {
        return baseFraction + Math.max(0, traditionPoints) / 100.0;
    }

    /** Treasury collection pool: base bonus fraction + tradition fraction, then the collection cap. */
    public static double composeCollectionBonus(double baseFraction, double traditionPoints, double collectionCap) {
        return Math.min(collectionCap, baseFraction + Math.max(0, traditionPoints) / 100.0);
    }

    /** Espionage attack pool: base attack points + tradition points. */
    public static int composeEspionageAttackPoints(int basePoints, double traditionPoints) {
        return basePoints + (int) Math.round(Math.max(0, traditionPoints));
    }

    /** Per-pool tradition sub-cap: traditions together add at most this many points to one capped pool. */
    public static double clampPoolContribution(double traditionPoints, double subcapPoints) {
        double cap = Math.max(0, subcapPoints);
        return Math.max(0, Math.min(cap, traditionPoints));
    }

    /**
     * Radius stacking order: composition synergy first, then tradition
     * (additive fraction OF BASE), then named synergies; total multiplier
     * caps at radiusCap (default x3). Worked spec case: base x2 synergy
     * + 25% of base tradition = x2.25.
     */
    public static double stackedRadius(double base, double synergyMultiplier,
                                       double traditionFractionOfBase, double radiusCap) {
        double total = base * Math.max(0, synergyMultiplier) + base * Math.max(0, traditionFractionOfBase);
        return Math.min(total, base * Math.max(1.0, radiusCap));
    }

    // ------------------------------------------------------------ NPC pace (R41)

    /** R41: NPC factions earn deed progress at 0.7x the player pace. */
    public static double deedProgressDelta(double rawDelta, boolean npcFaction, double npcPaceFactor) {
        if (rawDelta <= 0) return 0;
        return npcFaction ? rawDelta * Math.max(0, npcPaceFactor) : rawDelta;
    }

    /** Live effect line per tradition (named existing mechanics only - the one rule). */
    public static String effectSummary(Trad t) {
        return switch (t) {
            case SEAFARING -> "Ship commission bills x0.85; SHIP caravan danger x0.8; port fee income +10% (treasury pool, sub-capped)";
            case HORSE_LORDS -> "ROAD caravan travel time x0.85; dispatched-party road travel x0.85";
            case MASTER_SMITHS -> "Muster equipment-from-stocks cost -20%; smithing companies in faction land +10% output";
            case NIGHT_WORSHIP -> "State-faith temple conversion radius x1.25; Vampire homeland synergy extends to allied land";
            case STEPPE_RIDERS -> "Cross-country dispatched-party travel x0.8; RESOURCE war-goal score from held sites +10%";
            case ROOTED_GROVES -> "Verdant Presence radius +4 in own land; crop yield in own land +5% (yield pool)";
            case COUNTING_HOUSES -> "AuctionHouse fees -3 points for members in faction land; contract posting fees -25%";
            case IRON_DISCIPLINE -> "Arrears pressure input to coup thresholds halved; garrison expected-defenders x1.1";
            case SACRED_ARCHITECTURE -> "Temple/cathedral material bills x0.8; altar buff radius +25% of base";
            case ROAD_WARDENS -> "Own-road toll income +15% (treasury pool, sub-capped); road maintenance cost -20%";
            case BOUNTIFUL_HARVEST -> "Citizen food draw x0.9 (ModifierStack); plague outbreak roll modifier -25%";
            case ARCHIVISTS -> "Citizen education leveling speed +15%; member Skill XP +5% in own land (XP pool, sub-capped)";
            case OATHBOUND -> "Crown subjects' liberty desire -10 points; subject tribute compliance +10%";
            case SHADOW_BROKERS -> "Espionage action success +5 points (caps respected); planted-agent upkeep -25%";
            case MASTER_MASONS -> "Template-building material bills x0.9; planner construction duration x0.85";
            case HALL_OF_THE_DEAD -> "Veteran training aura +25%; citizen strike-speed x0.9 (ModifierStack clamp still closes last)";
        };
    }

    /** All deed keys -> threshold, for progress displays. */
    public static Map<String, Integer> deedThresholds() {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Trad t : Trad.values()) if (t.deedKey != null) out.put(t.deedKey, t.deedThreshold);
        return out;
    }
}

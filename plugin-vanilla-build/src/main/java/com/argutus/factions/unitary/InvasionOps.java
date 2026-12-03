package com.argutus.factions.unitary;

import com.argutus.factions.model.Rank;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * SPEC §U1 §12 — cross-server invasion: an operation INSIDE a live TERRITORIAL
 * war. 24h fully public notice (JC-14), bond 500 reserved from the attacker's
 * faction treasury at declaration (JC-15), one continuous 4h window scheduled
 * at declaration, opening ≥24h out and ≤7 days out (JC-16). Rails (overclaim +
 * loot gates on the target) are live only while the window is open AND
 * defenders are present: ≥2 members of rank Member+ online on the TARGET
 * server — recruits don't count, other-server presence doesn't count (JC-17).
 * Mid-window log-off: 15-minute grace, then rails close; completed overclaims
 * stand; rails re-open if presence returns in-window (JC-18). In-window kills
 * inside the target score double — the brief's one scoring invention (JC-19).
 * Settlement: win = keep overclaimed chunks + bond returned, no invented
 * tribute; loss (incl. no-show) = bond forfeits to the defender; level and
 * chunk-less = draw, bond returns (JC-20). NPC factions never initiate (JC-21);
 * NPC towns are defended in fact by ≥3 guard/soldier citizens at window open —
 * attrition never closes lawfully opened rails (JC-22). Inventories never
 * cross and no staging subsidy exists (JC-23). Caps: ≤2 windows per war per
 * rolling week, 72h same-target gap, one live operation per attacker and per
 * defender (JC-27).
 */
public final class InvasionOps {

    public static final long NOTICE_MILLIS = 24L * 3600_000L;
    public static final long WINDOW_MILLIS = 4L * 3600_000L;
    public static final long SCHEDULE_MAX_MILLIS = 7L * 24 * 3600_000L;
    public static final double BOND = 500.0;
    public static final int DEFENDERS_REQUIRED = 2;
    public static final long GRACE_MILLIS = 15L * 60_000L;
    public static final int KILL_SCORE_MULTIPLIER = 2;
    public static final int NPC_DEFENDERS_REQUIRED = 3;
    public static final int MAX_WINDOWS_PER_WAR_WEEK = 2;
    public static final long SAME_TARGET_GAP_MILLIS = 72L * 3600_000L;
    public static final long WEEK_MILLIS = 7L * 24 * 3600_000L;
    public static final int TARGET_RADIUS_CHUNKS = 3;

    private InvasionOps() { }

    /**
     * §13 config view (fix wave, audit S-A2): every value the brief puts in the
     * invasion: config block, carried into the runtime instead of the hardcoded
     * constants above (which remain the brief defaults). UnitaryConfig builds
     * this from the live config; the no-config overloads delegate with defaults.
     */
    public static final class Config {
        public long noticeMillis = NOTICE_MILLIS;
        public long windowMillis = WINDOW_MILLIS;
        public long scheduleMaxMillis = SCHEDULE_MAX_MILLIS;
        public double bond = BOND;
        public int defendersRequired = DEFENDERS_REQUIRED;
        public Rank defenderMinRank = Rank.MEMBER;
        public long graceMillis = GRACE_MILLIS;
        public int killScoreMultiplier = KILL_SCORE_MULTIPLIER;
        public int npcDefendersRequired = NPC_DEFENDERS_REQUIRED;
        public int maxWindowsPerWarWeek = MAX_WINDOWS_PER_WAR_WEEK;
        public long sameTargetGapMillis = SAME_TARGET_GAP_MILLIS;
        public int targetRadiusChunks = TARGET_RADIUS_CHUNKS;
        public static Config defaults() { return new Config(); }
    }

    /** The named refusal for a declarer who could not declare the underlying war (§12.2). */
    public static final String WAR_AUTHORITY_REFUSAL =
            "Only a faction authority who could declare war — the leader or an officer — may declare an invasion operation";

    /**
     * Declaration authorization (§12.2, fix wave A-3): whoever the invader's
     * government authorizes to declare war may declare an operation. Under the
     * shipped war rules that is the leader (decree governments) or an officer
     * (officers propose war in vote governments and declare for an absent Junta
     * commander) — never an ordinary member or recruit.
     */
    public static boolean mayDeclareWar(Rank rank) {
        return rank != null && rank.atLeast(Rank.OFFICER);
    }

    public enum BondState { HELD, RETURNED, FORFEIT_PENDING, FORFEIT_PAID }
    public enum Outcome { WIN, LOSS, DRAW }

    public static final class Op {
        public String id;
        public UUID attackerId;
        public UUID defenderId;
        public String targetServer = "";
        public String targetKind = "";       // TOWN | CLUSTER
        public String targetRef = "";        // town id, or anchor chunk "world:x:z"
        public int targetRadiusChunks = TARGET_RADIUS_CHUNKS;
        public long declaredAt;
        public long windowOpensAt;
        public long windowClosesAt;
        public double bond = BOND;
        public BondState bondState = BondState.HELD;
        public int chunksTaken;
        public double attackerScore;         // in-window, in-target scoring only (§12.5)
        public double defenderScore;
        public boolean railsEverOpened;
        /**
         * Grace deadline (fix wave 2, A-3): a fact of the OPERATION RECORD,
         * not of any runtime instance. Written (through the revision-checked
         * mutation) at the first judgement that observes presence lost during
         * a live window: deadline = loss-moment + grace. 0 = no grace running.
         * Every judgement — heartbeat, overclaim gate, a fresh runtime after
         * a restart — reads the deadline from here, so the grace can never be
         * restarted by constructing a new tracker. Presence returning
         * in-window clears it to 0 (JC-18).
         */
        public long graceEndsAt;
        public boolean settled;
        public String outcome = "";

        public String encode() {
            return String.join(";", id, attackerId.toString(), defenderId.toString(), targetServer, targetKind,
                    targetRef, Integer.toString(targetRadiusChunks), Long.toString(declaredAt),
                    Long.toString(windowOpensAt), Long.toString(windowClosesAt),
                    Double.toString(bond), bondState.name(), Integer.toString(chunksTaken),
                    Double.toString(attackerScore), Double.toString(defenderScore),
                    Boolean.toString(railsEverOpened), Boolean.toString(settled), outcome,
                    Long.toString(graceEndsAt));
        }

        public static Op decode(String s) {
            String[] p = s.split(";", -1);
            Op o = new Op();
            o.id = p[0];
            o.attackerId = UUID.fromString(p[1]);
            o.defenderId = UUID.fromString(p[2]);
            o.targetServer = p[3];
            o.targetKind = p[4];
            o.targetRef = p[5];
            o.targetRadiusChunks = Integer.parseInt(p[6]);
            o.declaredAt = Long.parseLong(p[7]);
            o.windowOpensAt = Long.parseLong(p[8]);
            o.windowClosesAt = Long.parseLong(p[9]);
            o.bond = Double.parseDouble(p[10]);
            o.bondState = BondState.valueOf(p[11]);
            o.chunksTaken = Integer.parseInt(p[12]);
            o.attackerScore = Double.parseDouble(p[13]);
            o.defenderScore = Double.parseDouble(p[14]);
            o.railsEverOpened = Boolean.parseBoolean(p[15]);
            o.settled = Boolean.parseBoolean(p[16]);
            o.outcome = p.length > 17 ? p[17] : "";
            // Absent-safe (house pattern): records written before fix wave 2
            // carry no grace field — they decode with no grace running.
            o.graceEndsAt = p.length > 18 ? Long.parseLong(p[18]) : 0;
            return o;
        }
    }

    /** One refusal sentence per cause (T15) — GUI and text legs use these verbatim. */
    public record DeclarationCheck(boolean ok, String refusal) {
        static DeclarationCheck pass() { return new DeclarationCheck(true, ""); }
        static DeclarationCheck refuse(String s) { return new DeclarationCheck(false, s); }
    }

    /**
     * Declaration validation (§12.2/§12.8). {@code history} = every operation
     * ever declared on this war pair (both directions as relevant); the caller
     * loads them fresh from the attacker's and defender's shared records.
     */
    public static DeclarationCheck checkDeclaration(
            boolean territorialWarLive, SharedRecord attacker, SharedRecord defender,
            String targetServer, String targetKind, String targetRef, long windowOpensAt, long now,
            List<Op> warHistory) {
        return checkDeclaration(territorialWarLive, attacker, defender, targetServer, targetKind,
                targetRef, windowOpensAt, now, warHistory, Config.defaults());
    }

    public static DeclarationCheck checkDeclaration(
            boolean territorialWarLive, SharedRecord attacker, SharedRecord defender,
            String targetServer, String targetKind, String targetRef, long windowOpensAt, long now,
            List<Op> warHistory, Config cfg) {
        if (attacker != null && "NPC".equals(attacker.kind)) {
            return DeclarationCheck.refuse("NPC factions never initiate invasions (JC-21)");
        }
        if (!territorialWarLive) {
            return DeclarationCheck.refuse("An invasion is an operation inside a live TERRITORIAL war — there is no such war with that faction");
        }
        if (targetRef == null || targetRef.isBlank() || targetServer == null || targetServer.isBlank()) {
            return DeclarationCheck.refuse("An invasion must name its target: a town or a claim cluster, and the server it stands on");
        }
        if (windowOpensAt < now + cfg.noticeMillis) {
            return DeclarationCheck.refuse("The window cannot open inside the 24-hour notice period — invasions are never secret (JC-14)");
        }
        if (windowOpensAt > now + cfg.scheduleMaxMillis) {
            return DeclarationCheck.refuse("The window must open no later than 7 days from declaration (JC-16)");
        }
        if (attacker.treasury < cfg.bond) {
            return DeclarationCheck.refuse("No bond, no operation: the invasion bond is 500 from the faction treasury (JC-15)");
        }
        int windowsThisWeek = 0;
        for (Op past : warHistory) {
            if (!past.settled && past.attackerId.equals(attacker.id)) {
                return DeclarationCheck.refuse("Your faction already has a live invasion operation standing");
            }
            if (!past.settled && past.defenderId.equals(defender.id)) {
                return DeclarationCheck.refuse("That faction already has an invasion operation standing against it");
            }
            if (past.declaredAt >= now - WEEK_MILLIS) windowsThisWeek++;
            if (past.attackerId.equals(attacker.id) && past.targetRef.equals(targetRef)
                    && now - past.declaredAt < cfg.sameTargetGapMillis) {
                return DeclarationCheck.refuse("The same target cannot be invaded again inside 72 hours (JC-27)");
            }
        }
        if (windowsThisWeek >= cfg.maxWindowsPerWarWeek) {
            return DeclarationCheck.refuse("This war has used its 2 invasion windows for the rolling week (JC-27)");
        }
        return DeclarationCheck.pass();
    }

    /** Declare: reserves the bond inside the one treasury's accounting (§12.2) — spendable balance drops, no second account. */
    public static Op declare(SharedRecord attacker, SharedRecord defender, String targetServer, String targetKind,
                             String targetRef, long windowOpensAt, long now) {
        return declare(attacker, defender, targetServer, targetKind, targetRef, windowOpensAt, now, Config.defaults());
    }

    public static Op declare(SharedRecord attacker, SharedRecord defender, String targetServer, String targetKind,
                             String targetRef, long windowOpensAt, long now, Config cfg) {
        Op op = new Op();
        op.id = UUID.randomUUID().toString();
        op.attackerId = attacker.id;
        op.defenderId = defender.id;
        op.targetServer = targetServer;
        op.targetKind = targetKind;
        op.targetRef = targetRef;
        op.targetRadiusChunks = cfg.targetRadiusChunks;
        op.bond = cfg.bond;
        op.declaredAt = now;
        op.windowOpensAt = windowOpensAt;
        op.windowClosesAt = windowOpensAt + cfg.windowMillis;
        attacker.treasury -= op.bond; // reserved: bond-state HELD on the op carries the accounting
        attacker.invasions.put(op.id, op.encode());
        return op;
    }

    // ------------------------------------------------------------- presence

    /** Count qualifying defenders: rank Member+ (level ≥ MEMBER), online on the TARGET server only (JC-17). */
    public static int countDefenders(Map<UUID, Rank> roster, Map<UUID, String> onlineServerByPlayer, String targetServer) {
        return countDefenders(roster, onlineServerByPlayer, targetServer, Rank.MEMBER);
    }

    public static int countDefenders(Map<UUID, Rank> roster, Map<UUID, String> onlineServerByPlayer,
                                     String targetServer, Rank minRank) {
        int n = 0;
        for (var e : roster.entrySet()) {
            if (e.getValue() != null && e.getValue().atLeast(minRank == null ? Rank.MEMBER : minRank)
                    && targetServer.equals(onlineServerByPlayer.get(e.getKey()))) {
                n++;
            }
        }
        return n;
    }

    /**
     * The rails state machine (§12.3/§12.7). Feed it window facts + presence on
     * every join/quit and on the 60s heartbeat; it returns whether rails are
     * live NOW. STATELESS OVER THE OPERATION RECORD (fix wave 2, A-3): every
     * temporal fact the judgement depends on — whether rails ever opened and
     * the grace deadline — lives on {@link Op} (persisted), never in tracker
     * fields, so a tracker constructed fresh for a single judgement (the
     * overclaim gate builds one per attempt) reaches exactly the verdict a
     * long-lived heartbeat tracker reaches. The fields below are mirrors of
     * the record state after the last evaluation, kept for readers/tests;
     * they are never consulted as a source of truth.
     */
    public static final class PresenceTracker {
        public boolean railsLive;
        public long graceEndsAt;       // mirror of op.graceEndsAt after the last evaluation (0 = no grace running)
        public boolean openedLawfully; // mirror of op.railsEverOpened after the last evaluation
        private final Config cfg;

        public PresenceTracker() { this(Config.defaults()); }
        public PresenceTracker(Config cfg) { this.cfg = cfg == null ? Config.defaults() : cfg; }
        public Config config() { return cfg; }

        /** Player-defender evaluation. */
        public boolean evaluate(Op op, long now, int defendersPresent) {
            if (now < op.windowOpensAt || now >= op.windowClosesAt) {
                railsLive = false; graceEndsAt = 0; op.graceEndsAt = 0;
                openedLawfully = op.railsEverOpened;
                return false;
            }
            if (defendersPresent >= cfg.defendersRequired) {
                // Presence stands (or returned in-window, JC-18): any running
                // grace deadline is cleared on the record; rails are open.
                railsLive = true; graceEndsAt = 0; op.graceEndsAt = 0;
                openedLawfully = true; op.railsEverOpened = true;
                return true;
            }
            if (!op.railsEverOpened) { railsLive = false; openedLawfully = false; return false; }
            openedLawfully = true;
            // Mid-window log-off: 15-minute grace with rails live, then close
            // (JC-18). The deadline is anchored ON THE RECORD at the first
            // observed loss; later judgements read it, never move it.
            if (op.graceEndsAt == 0) op.graceEndsAt = now + cfg.graceMillis;
            graceEndsAt = op.graceEndsAt;
            if (now < op.graceEndsAt) { railsLive = true; return true; }
            railsLive = false;
            return false;
        }

        /** NPC-defender evaluation (JC-22): the opening check is the whole law — attrition never closes opened rails. */
        public boolean evaluateNpc(Op op, long now, int embodiedGuards) {
            if (op.railsEverOpened) openedLawfully = true; // record is the source of truth, as in evaluate()
            if (now < op.windowOpensAt || now >= op.windowClosesAt) { railsLive = false; return false; }
            if (!openedLawfully) {
                if (embodiedGuards >= cfg.npcDefendersRequired) {
                    openedLawfully = true; railsLive = true; op.railsEverOpened = true;
                    return true;
                }
                railsLive = false;
                return false;
            }
            railsLive = true;
            return true;
        }
    }

    /** In-window kills inside the target score double (JC-19); everything else scores as shipped (×1). */
    public static double scoreForKill(boolean inWindow, boolean insideTarget) {
        return scoreForKill(inWindow, insideTarget, KILL_SCORE_MULTIPLIER);
    }

    public static double scoreForKill(boolean inWindow, boolean insideTarget, int multiplier) {
        return (inWindow && insideTarget) ? multiplier : 1.0;
    }

    /**
     * Is a chunk key ("world:cx:cz") inside this operation's named target?
     * CLUSTER: within targetRadiusChunks of the anchor chunk on both axes.
     * TOWN: Factions cannot resolve NPCs town bounds, so a town operation gates
     * the defender's ground on the target server as a whole (conservative —
     * named in the §U1 fix addendum).
     */
    public static boolean insideTarget(Op op, String chunkKey) {
        if (op == null || chunkKey == null) return false;
        if (!"CLUSTER".equalsIgnoreCase(op.targetKind)) return true;
        String[] a = op.targetRef == null ? new String[0] : op.targetRef.split(":");
        String[] c = chunkKey.split(":");
        if (a.length != 3 || c.length != 3 || !a[0].equals(c[0])) return false;
        try {
            int dx = Math.abs(Integer.parseInt(c[1]) - Integer.parseInt(a[1]));
            int dz = Math.abs(Integer.parseInt(c[2]) - Integer.parseInt(a[2]));
            return dx <= op.targetRadiusChunks && dz <= op.targetRadiusChunks;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    // ------------------------------------------------------------ settlement

    public static Outcome judgeOutcome(Op op) {
        if (op.chunksTaken > 0) return Outcome.WIN;
        if (op.attackerScore > op.defenderScore) return Outcome.WIN;
        if (op.attackerScore < op.defenderScore) return Outcome.LOSS;
        // Level scores: a chunk-less level operation is a draw ONLY if both sides actually fought (JC-20);
        // a no-show (rails never opened / no score at all) is a loss — the bond prices a cried-wolf threat.
        if (op.attackerScore == 0.0 && op.defenderScore == 0.0) return Outcome.LOSS;
        return Outcome.DRAW;
    }

    /**
     * Settle at window close (§12.5). Bond movement is idempotent by bond-state:
     * WIN/DRAW returns the bond to the attacker's spendable treasury; LOSS moves
     * it HELD → FORFEIT_PENDING, and {@link #completeForfeit} performs the actual
     * transfer exactly once (reconciliation completes a crashed transfer, §14).
     */
    public static Outcome settle(Op op, SharedRecord attacker) {
        if (op.settled) return Outcome.valueOf(op.outcome);
        Outcome o = judgeOutcome(op);
        op.outcome = o.name();
        op.settled = true;
        if (o == Outcome.LOSS) {
            op.bondState = BondState.FORFEIT_PENDING;
        } else {
            attacker.treasury += op.bond;
            op.bondState = BondState.RETURNED;
        }
        attacker.invasions.put(op.id, op.encode());
        return o;
    }

    /** Exactly-once forfeit transfer (§14): safe to call from reconciliation any number of times. */
    public static boolean completeForfeit(Op op, SharedRecord attacker, SharedRecord defender) {
        if (op.bondState != BondState.FORFEIT_PENDING) return false;
        defender.treasury += op.bond;
        op.bondState = BondState.FORFEIT_PAID;
        attacker.invasions.put(op.id, op.encode());
        return true;
    }

    public static List<Op> decodeAll(SharedRecord rec) {
        List<Op> out = new ArrayList<>();
        for (String s : rec.invasions.values()) {
            try { out.add(Op.decode(s)); } catch (RuntimeException ignored) { }
        }
        return out;
    }
}

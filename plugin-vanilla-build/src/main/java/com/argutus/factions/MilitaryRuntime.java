package com.argutus.factions;

import com.argutus.factions.hook.FactionEvents;
import com.argutus.factions.logic.CrisisMath;
import com.argutus.factions.logic.MilitaryMath;
import com.argutus.factions.logic.MusterMath;
import com.argutus.factions.logic.PrestigeMath;
import com.argutus.factions.model.Faction;
import com.argutus.factions.model.Soldier;
import com.argutus.factions.model.WarParty;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Phase 9 military RUNTIME (SPEC military addendum + muster/war-goals
 * addendum). All tuning reads config `military.*`. Player enlistment only —
 * citizen soldiers are NPCs-tracked; the math is shared via MilitaryHook.
 * Director NEVER list: nothing here is callable by a Director path; player
 * promotion past Captain requires the faction LEADER (approvePromotion).
 */
public final class MilitaryRuntime {
    private final FactionManager m;
    public MilitaryRuntime(FactionManager m) { this.m = m; }
    private FileConfiguration cfg() { return m.plugin().getConfig(); }
    private double d(String k, double def) { return cfg().getDouble("military." + k, def); }
    private int i(String k, int def) { return cfg().getInt("military." + k, def); }
    private long days(long n) { return n * 24L * 60 * 60 * 1000; }

    public Soldier soldier(Faction f, UUID player) { return f == null ? null : f.military().soldiers().get(player); }

    // ---------------- enlistment ----------------
    public String enlist(Faction f, UUID player) {
        if (f == null || !f.members().containsKey(player)) return "You must be a faction member to enlist.";
        Soldier s = soldier(f, player);
        if (s != null && s.status() == Soldier.Status.ACTIVE) return "You are already enlisted.";
        // Theocracy: faith-gated (Faith hook when present, else faction members — already required above).
        if ("theocracy".equals(f.governmentId()) && m.faithHook().available()) {
            String state = m.faithHook().stateFaithOf(f.id());
            String mine = m.faithHook().majorityFaithOf(f.id());
            if (!state.isEmpty() && mine.isEmpty()) return "Temple-guard enlistment requires the state faith (ArgutusFaith).";
        }
        int cap = MilitaryMath.standingCap(Math.max(f.memberCount(), citizenPopulation(f)), f.governmentId());
        if (!"anarchist".equals(f.governmentId()) && f.military().activeSoldiers() >= cap)
            return "The standing army is at its cap (" + cap + ") for this government and population.";
        long now = System.currentTimeMillis();
        if (s == null) { s = new Soldier(player, MilitaryMath.Rank.RECRUIT, now); f.military().soldiers().put(player, s); }
        s.setStatus(Soldier.Status.ACTIVE); s.setEnlistedAt(now);
        if ("republic".equals(f.governmentId())) s.setTermEndAt(now + days(i("republic-term-days", 30)));
        m.save();
        return null;
    }
    /** Citizen population is NPCs-side; without NPCs data the cap uses player members only (honest fallback). */
    private int citizenPopulation(Faction f) { return 0; }

    public String discharge(Faction f, UUID player, boolean byLeader) {
        Soldier s = soldier(f, player);
        if (s == null || s.status() != Soldier.Status.ACTIVE) return "That soldier is not on active service.";
        boolean atWar = m.atWar(f);
        if (atWar && !byLeader) {
            // Wartime desertion: dishonor record (demotion cause ledger) + reserve barred.
            s.setStatus(Soldier.Status.DISCHARGED);
            s.setLastDemotionCause("Wartime desertion " + LocalDate.now(ZoneId.of(cfg().getString("timezone", "America/Detroit"))));
            FactionEvents.emit(m.plugin(), "military_desertion", f, FactionManager.nameOf(player), "Deserted in wartime");
        } else {
            s.setStatus(Soldier.Status.RESERVE); // mustered-out veterans become reserves
            if ("republic".equals(f.governmentId()) && !s.pensionCredited()) {
                double pension = d("republic-pension", 100);
                if (f.treasury().withdraw(pension)) { m.deposit(player, pension); s.setPensionCredited(true); }
            }
        }
        s.setPostingKind(""); s.setPostingTarget("");
        m.save();
        return null;
    }

    public String recallReserve(Faction f, UUID player) {
        Soldier s = soldier(f, player);
        if (s == null || s.status() != Soldier.Status.RESERVE) return "Only a mustered-out veteran (reserve) can be recalled.";
        if (!m.atWar(f)) return "Reserves are recalled only in a declared war.";
        s.setStatus(Soldier.Status.ACTIVE); // returns at muster-out rank — rank field untouched
        m.save(); return null;
    }

    // ---------------- promotion ----------------
    public int skillTotal(UUID player) { int t = m.skillsHook().totalLevel(player); return Math.max(0, t); }
    public double score(Faction f, Soldier s) { return s.score(f.governmentId(), skillTotal(s.player())); }

    /** Daily-cycle auto-promotion. Citizens (NPCs-side) use the same ceiling via MilitaryHook. */
    public void tryAutoPromote(Faction f, Soldier s) {
        if (s.status() != Soldier.Status.ACTIVE) return;
        if ("technocracy".equals(f.governmentId())) {
            int need = i("technocracy-officer-skill-threshold", 100);
            MilitaryMath.Rank next = next(s.rank());
            if (next != null && MilitaryMath.isOfficer(next) && skillTotal(s.player()) < need) return; // skill-gated
        }
        MilitaryMath.Rank next = next(s.rank());
        if (next == null) return;
        if (!MilitaryMath.eligibleForPromotion(s.rank(), score(f, s), f.governmentId())) return;
        // Player promotion past Captain is LEADER-only: park as pending approval instead.
        if (next.ordinal() > MilitaryMath.Rank.CAPTAIN.ordinal()) { s.setPromotionApprovalPending(true); return; }
        s.setRank(next);
        m.announce(f, "&e" + FactionManager.nameOf(s.player()) + " promoted to "
                + MilitaryMath.rankName(f.governmentId(), next) + ".");
    }
    public static MilitaryMath.Rank next(MilitaryMath.Rank r) {
        return r.ordinal() + 1 < MilitaryMath.Rank.values().length ? MilitaryMath.Rank.values()[r.ordinal() + 1] : null;
    }
    /** Leader-only approval surface (GUI + command share this). */
    public String approvePromotion(Faction f, UUID actor, UUID target) {
        if (!f.leader().equals(actor)) return "Only the faction leader approves promotion past Captain.";
        Soldier s = soldier(f, target);
        if (s == null || !s.promotionApprovalPending()) return "No pending promotion approval for that soldier.";
        MilitaryMath.Rank n = next(s.rank()); if (n == null) return "Already at the top of the ladder.";
        s.setRank(n); s.setPromotionApprovalPending(false); m.save();
        m.announce(f, "&e" + FactionManager.nameOf(target) + " promoted to " + MilitaryMath.rankName(f.governmentId(), n) + " by the leader.");
        return null;
    }
    public String demote(Faction f, UUID actor, UUID target, String cause) {
        if (!f.leader().equals(actor)) return "Only the faction leader demotes for cause.";
        Soldier s = soldier(f, target);
        if (s == null || s.rank() == MilitaryMath.Rank.RECRUIT) return "That soldier cannot be demoted further.";
        s.setRank(MilitaryMath.Rank.values()[s.rank().ordinal() - 1]);
        s.setLastDemotionCause(cause == null || cause.isBlank() ? "Demoted for cause" : cause);
        m.save(); return null;
    }
    public String commend(Faction f, UUID actor, UUID target) {
        if (!f.leader().equals(actor)) return "Only the faction leader commends.";
        String today = LocalDate.now(ZoneId.of(cfg().getString("timezone", "America/Detroit"))).toString();
        if (!today.equals(f.military().commendDay())) { f.military().setCommendDay(today); f.military().setCommendationsToday(0); }
        if (f.military().commendationsToday() >= i("commendations-per-day", 3)) return "Commendation cap reached for today (config military.commendations-per-day).";
        Soldier s = soldier(f, target);
        if (s == null) return "That player is not enlisted.";
        s.setCommendations(s.commendations() + 1); f.military().setCommendationsToday(f.military().commendationsToday() + 1);
        m.save(); return null;
    }
    public String train(Faction f, UUID actor, UUID target) {
        Soldier s = soldier(f, target);
        if (s == null) return "That player is not enlisted.";
        if (!actor.equals(target) && !f.leader().equals(actor)
                && !(soldier(f, actor) != null && MilitaryMath.isOfficer(soldier(f, actor).rank()))) return "Training is self-run or officer-led.";
        s.setTrainingCycles(s.trainingCycles() + 1); m.save(); return null;
    }

    // ---------------- postings ----------------
    public String post(Faction f, UUID actor, UUID target, String kind, String targetKey) {
        Soldier s = soldier(f, target);
        if (s == null || s.status() != Soldier.Status.ACTIVE) return "That soldier is not on active service.";
        if (!actor.equals(target) && !f.leader().equals(actor)
                && !(soldier(f, actor) != null && MilitaryMath.isOfficer(soldier(f, actor).rank()))) return "Postings are set by the leader, an officer, or the soldier themself.";
        if ("GARRISON".equals(kind) && !f.claims().contains(targetKey)) return "Garrison postings must be one of your claims (world:x:z).";
        s.setPostingKind(kind); s.setPostingTarget(targetKey);
        s.setRoyalGuard("monarchy".equals(f.governmentId()) && kind.equals("GARRISON")
                && targetKey.equals(capitalClaim(f)) && s.rank().ordinal() >= MilitaryMath.Rank.COMMANDER.ordinal());
        m.save(); return null;
    }
    public String capitalClaim(Faction f) {
        if (f.hasHome()) return FactionManager.chunkKey(f.homeWorld(), (int) Math.floor(f.homeX()) >> 4, (int) Math.floor(f.homeZ()) >> 4);
        return f.claims().isEmpty() ? "" : f.claims().iterator().next();
    }
    public int expectedDefenders(Faction f, String claimKey) {
        int posted = 0;
        for (Soldier s : f.military().soldiers().values())
            if (s.status() == Soldier.Status.ACTIVE && "GARRISON".equals(s.postingKind()) && claimKey.equals(s.postingTarget())) posted++;
        // Audit fix E-2: Iron Discipline holders get garrison expected-defenders
        // x1.1, applied here at the computation site (was effectSummary-only).
        boolean ironDiscipline = f.holdsTradition("iron_discipline");
        return (int) Math.round(MusterMath.expectedDefendersScaled(posted, 0, ironDiscipline)); // citizen postings are NPCs-side records, added there
    }

    /**
     * Audit fix E-2: command presence for a dispatched party, resolved from the
     * party's persisted leader/officer flags via the LOCKED PresenceMath values
     * (config military.presence.*, defaults +8/+4, hard cap +12). Was inert:
     * the flags were recorded and persisted but never converted into the bonus.
     */
    public double presenceBonus(WarParty p) {
        if (p == null) return 0.0;
        return com.argutus.factions.logic.PresenceMath.presenceBonus(p.leaderPresent(), p.officerPresent(),
                d("presence.leader-bonus", 0.08), d("presence.officer-bonus", 0.04), d("presence.hard-cap", 0.12));
    }

    // ---------------- musters & dispatch ----------------
    public String muster(Faction f, UUID actor, String rally) {
        Soldier a = soldier(f, actor);
        if (!f.leader().equals(actor) && !(a != null && MilitaryMath.isOfficer(a.rank()))) return "Musters are called by the leader or an officer.";
        f.military().setLastMusterAt(System.currentTimeMillis());
        f.military().setRallyPoint(rally == null || rally.isBlank() ? capitalClaim(f) : rally);
        for (Soldier s : f.military().soldiers().values()) if (s.status() == Soldier.Status.ACTIVE) {
            s.setMustersCalled(s.mustersCalled() + 1); s.setMusterAlertPending(true);
            Player p = Bukkit.getPlayer(s.player()); if (p != null) m.msg(p, "&cMUSTER! &eRally: &f" + f.military().rallyPoint() + " &7- answer with /f military answer");
        }
        m.save(); return null;
    }
    public String answerMuster(Faction f, UUID player) {
        Soldier s = soldier(f, player);
        if (s == null || !s.musterAlertPending()) return "No open muster for you.";
        s.setMusterAlertPending(false); s.setMustersAnswered(s.mustersAnswered() + 1); m.save(); return null;
    }
    public String dispatch(Faction f, UUID actor, String actorName, MusterMath.OrderType order, MusterMath.Roe roe,
                           String target, String fieldCommander, List<String> members, boolean leaderPresent, boolean officerPresent) {
        Soldier a = soldier(f, actor);
        if (!f.leader().equals(actor) && !(a != null && MilitaryMath.isOfficer(a.rank()))) return "Dispatch is a leader/officer power.";
        boolean warOrder = order == MusterMath.OrderType.RAID;
        if (warOrder && !m.atWar(f)) return "RAID dispatches require a declared war.";
        MilitaryMath.Rank cmdRank = f.leader().equals(actor) ? MilitaryMath.Rank.GENERAL : (a == null ? MilitaryMath.Rank.RECRUIT : a.rank());
        if (!MusterMath.partyLegal(members.size(), f.military().activeSoldiers(), cmdRank, m.atWar(f),
                i("party-base-cap", 4), i("party-per-rank-step", 2), i("peacetime-honor-guard-cap", 2)))
            return "War party exceeds its cap for the commander's rank / peacetime honor-guard cap.";
        WarParty p = new WarParty(UUID.randomUUID(), f.id(), actor, actorName, System.currentTimeMillis());
        p.setOrder(order); p.setRoe(roe); p.setTarget(target); p.setFieldCommander(fieldCommander);
        p.members().addAll(members); p.setLeaderPresent(leaderPresent); p.setOfficerPresent(officerPresent);
        f.military().parties().add(p);
        FactionEvents.emit(m.plugin(), "military_dispatch", f, actorName,
                order + " party of " + members.size() + " dispatched to " + target + " (ROE " + roe + ", ordered by " + actorName + ")");
        m.plugin().getLogger().info("GAZETTE|military_dispatch|" + f.name() + "|" + order + " to " + target + " ordered by " + actorName);
        m.save(); return null;
    }
    public void fileReport(Faction f, UUID partyId, int returned, int casualties, String result) {
        WarParty p = null; for (WarParty x : f.military().parties()) if (x.id().equals(partyId)) p = x;
        if (p == null) return;
        p.setStatus("RETURNED");
        f.military().reports().add(System.currentTimeMillis() + "|" + p.id() + "|" + p.issuerName() + "|" + p.order() + "|" + p.target()
                + "|" + p.members().size() + "|" + returned + "|" + casualties + "|" + (result == null ? "" : result.replace("|", "/")));
        while (f.military().reports().size() > 50) f.military().reports().remove(0);
        m.save();
    }

    // ---------------- daily cycle: service, payroll, arrears, promotions, levy, crisis ----------------
    public void dailyCycle() {
        String today = LocalDate.now(ZoneId.of(cfg().getString("timezone", "America/Detroit"))).toString();
        for (Faction f : new ArrayList<>(m.factions().values())) {
            double base = d("base-pay", 10);
            double totalDue = 0; boolean met = true;
            for (Soldier s : new ArrayList<>(f.military().soldiers().values())) {
                if (s.status() != Soldier.Status.ACTIVE) continue;
                s.setServiceDays(s.serviceDays() + 1);
                double pay;
                if ("anarchist".equals(f.governmentId())) pay = s.musterAlertPending() || f.military().lastMusterAt() > 0
                        && System.currentTimeMillis() - f.military().lastMusterAt() < days(1) ? d("anarchist-muster-pay", 10) : 0;
                else pay = MilitaryMath.dailyPay(s.rank(), f.governmentId(), base, s.royalGuard());
                totalDue += pay;
                if (pay > 0) {
                    if (f.treasury().withdraw(pay)) { m.deposit(s.player(), pay); s.setArrears(MilitaryMath.arrearsAfter(s.arrears(), pay, true)); if (s.arrears() == 0) s.setArrearsDays(0); }
                    else { met = false; s.setArrears(MilitaryMath.arrearsAfter(s.arrears(), pay, false)); s.setArrearsDays(s.arrearsDays() + 1); }
                }
                tryAutoPromote(f, s);
                // Republic rotation: term end -> reserve with pension credit (handled in discharge path).
                if ("republic".equals(f.governmentId()) && s.termEndAt() > 0 && System.currentTimeMillis() >= s.termEndAt()) {
                    discharge(f, s.player(), true);
                    Player p = Bukkit.getPlayer(s.player()); if (p != null) m.msg(p, "&eYour Republic service term ended - you muster out to the reserves with pension credit. Re-enlist any time.");
                }
            }
            f.military().setLastPayrollTotal(Math.round(totalDue * 100.0) / 100.0);
            f.military().setLastPayrollMet(met);
            if (!met) FactionEvents.emit(m.plugin(), "military_arrears", f, null,
                    "Military payroll UNMET (" + FactionManager.money(totalDue) + " due) - arrears feed coup pressure");
            // Feudal levy: quota per claim; unmet levy = tax surcharge on the treasury.
            if ("feudal".equals(f.governmentId())) {
                int quota = i("feudal-levy-per-claims", 5) <= 0 ? 0 : (int) Math.ceil((double) f.claimCount() / i("feudal-levy-per-claims", 5));
                int missing = Math.max(0, quota - f.military().activeSoldiers());
                if (missing > 0) { double surcharge = missing * d("feudal-unmet-levy-surcharge", 25); if (f.treasury().withdraw(surcharge)) { f.creditRealmFund(surcharge); m.announce(f, "&eFeudal levy short by " + missing + " - surcharge " + FactionManager.money(surcharge) + " paid into the realm public-works fund (the crown's works endowment)."); } }
            }
            refreshPrestige(f);
        }
        m.save();
    }
    public void refreshPrestige(Faction f) {
        int tier = Math.min(5, f.claimCount() / 10);
        double score = PrestigeMath.prestigeScore(f.military().warsWon(), f.military().warsLost(), f.military().monuments(), tier, 0, 0)
                + PrestigeMath.humiliationPenalty(f.military().humiliated());
        f.military().setPrestige(score);
    }
    /** Arrears pressure 0..1 — the PoliticsEngine coup-trigger input (wired in PoliticsEngine.coupPercent). */
    public double arrearsPressure(Faction f) {
        double due = Math.max(1, f.military().lastPayrollTotal());
        return Math.max(0, Math.min(1, f.military().totalArrears() / due));
    }

    // ---------------- coup approaches ----------------
    public void openApproach(Faction f, UUID coupId) {
        f.military().setApproachActive(true); f.military().setApproachCoupId(coupId);
        f.military().approachChoices().clear();
        for (Soldier s : f.military().soldiers().values()) if (s.status() == Soldier.Status.ACTIVE) {
            f.military().approachChoices().put(s.player(), "");
            Player p = Bukkit.getPlayer(s.player());
            if (p != null) m.msg(p, "&5THE APPROACH: &7a plot ripens in the barracks. /f military approach join|loyal|aside - your choice is secret.");
        }
        m.save();
    }
    public String answerApproach(Faction f, UUID player, String choice) {
        if (!f.military().approachActive() || !f.military().approachChoices().containsKey(player)) return "No approach awaits your answer.";
        f.military().approachChoices().put(player, choice.toUpperCase());
        m.save(); return null;
    }
    /** Resolution weights from the secret choices (called by PoliticsEngine at coup resolution). */
    public double[] approachWeights(Faction f) {
        int offAligned = 0, offLoyal = 0, offTotal = 0; double sentiment = 0; int answered = 0;
        for (var e : f.military().approachChoices().entrySet()) {
            Soldier s = soldier(f, e.getKey()); if (s == null) continue;
            boolean officer = MilitaryMath.isOfficer(s.rank());
            if (officer) offTotal++;
            if (e.getValue().isEmpty()) continue;
            answered++;
            if ("JOIN".equals(e.getValue())) { sentiment += 1; if (officer) offAligned++; }
            if ("LOYAL".equals(e.getValue())) { sentiment -= 1; if (officer) offLoyal++; }
        }
        double sent = answered == 0 ? 0.5 : 0.5 + 0.5 * (sentiment / Math.max(1, answered));
        double plot = MilitaryMath.coupWeight(offAligned, Math.max(1, offTotal), 0, 1, false, sent, false);
        double regime = MilitaryMath.regimeWeight(offLoyal, Math.max(1, offTotal), royalGuardStrength(f), 0.5, 0);
        return new double[]{plot, regime};
    }
    private double royalGuardStrength(Faction f) {
        if (!"monarchy".equals(f.governmentId())) return 0;
        for (Soldier s : f.military().soldiers().values()) if (s.royalGuard() && s.status() == Soldier.Status.ACTIVE) return 1.0;
        return 0;
    }
    public void closeApproach(Faction f) { f.military().setApproachActive(false); f.military().approachChoices().clear(); }

    // ---------------- constitutional crisis (hourly) ----------------
    public void evaluateCrises() {
        long now = System.currentTimeMillis();
        for (Faction f : m.factions().values()) {
            boolean successionDue = f.interimSince() > 0 && now - f.interimSince() >= days(cfg().getLong("succession.succession-days", 30));
            double grievance = Math.max(f.instabilityUntil() > now ? 0.8 : 0, f.inciteUntil() > now ? 0.6 : 0);
            CrisisMath.Crisis c = CrisisMath.evaluate(f.governmentId(), successionDue, f.interimSince() > 0,
                    arrearsPressure(f), grievance, false, now < f.identityCrisisUntil());
            String kind = c.kind().name();
            if (!kind.equals(f.military().crisisKind())) {
                f.military().setCrisisKind(kind); f.military().setCrisisPath(c.resolutionPath()); f.military().setCrisisSince(now);
                if (c.kind() != CrisisMath.CrisisKind.NONE) {
                    FactionEvents.emit(m.plugin(), "constitutional_crisis", f, null, "Crisis: " + kind + " - resolution: " + c.resolutionPath() + " (coup class " + c.coupClass() + ")");
                    m.plugin().getLogger().info("GAZETTE|constitutional_crisis|" + f.name() + "|" + kind + "|" + c.resolutionPath());
                    m.announce(f, "&5CONSTITUTIONAL CRISIS: &e" + kind + " &7- resolution path: " + c.resolutionPath());
                }
            }
        }
        m.save();
    }
}

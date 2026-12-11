package com.argutus.factions.logic;

import com.argutus.factions.model.Coup;
import com.argutus.factions.model.Rank;

/**
 * Display gating for the faction management GUI (SPEC: ADDENDUM
 * 2026-11-27 — GUI mandate): which panels and buttons
 * are SHOWN to a player. This mirrors the command handlers' rules for
 * presentation only - every GUI action still dispatches through the
 * command layer, which enforces the real permissions. The GUI never
 * grants a power the commands would deny.
 */
public final class GuiAccess {

    /** Government-specific quick actions shown on the Government panel. */
    public enum GovAction {
        ELECT, CHALLENGE, CROWN, DEPUTY, RITE, SECEDE, BOARD, COUNCIL
    }

    private GuiAccess() {
    }

    public static boolean isLeader(Rank rank) {
        return rank == Rank.LEADER;
    }

    /** Invite button: the government's own invite rank decides (as in /f invite). */
    public static boolean canInvite(Rank rank, Rank inviteRank) {
        return rank != null && inviteRank != null && rank.atLeast(inviteRank);
    }

    /** Claim/unclaim/sethome buttons: Officer+, as in the commands. */
    public static boolean canManageClaims(Rank rank) {
        return rank != null && rank.atLeast(Rank.OFFICER);
    }

    /** Description editing: Officer+, as in /f desc. */
    public static boolean canEditDescription(Rank rank) {
        return rank != null && rank.atLeast(Rank.OFFICER);
    }

    /** Rank changes are leader-only, as in /f promote and /f demote. */
    public static boolean canChangeRanks(Rank rank) {
        return isLeader(rank);
    }

    /** Kick button: Officer+ normally; in vote-kick governments any member may propose. */
    public static boolean canKick(Rank rank, boolean voteKickGovernment) {
        if (voteKickGovernment) {
            return rank != null;
        }
        return rank != null && rank.atLeast(Rank.OFFICER);
    }

    /** Trust management (grant/revoke): Officer+, as in /f trust and /f untrust (the kick gate). */
    public static boolean canTrust(Rank rank) {
        return rank != null && rank.atLeast(Rank.OFFICER);
    }

    /** Watch toggle: Officer+, as in /f watch. */
    public static boolean canRunWatch(Rank rank) {
        return rank != null && rank.atLeast(Rank.OFFICER);
    }

    /** Diplomacy buttons are leader-only, as in /f ally, /f war and friends. */
    public static boolean canDiplomacy(Rank rank) {
        return isLeader(rank);
    }

    // v1.6.8 (GUI-flow): Politics / War Orders display gates, mirroring
    // the PoliticsEngine / MilitaryRuntime handler rules exactly - the
    // panels used to render every button to every rank and let the
    // handlers refuse in chat (the shape V17 removed from Relation and
    // Government in 1.6.4).

    /** Palace coup button: Officer+ plots - but never the leader (startCoup refuses the leader). */
    public static boolean canPlotPalace(Rank rank) {
        return rank != null && rank != Rank.LEADER && rank.atLeast(Rank.OFFICER);
    }

    /** Popular revolt button: Member+ petitions - never the leader, never a Recruit. */
    public static boolean canRevolt(Rank rank) {
        return rank != null && rank != Rank.LEADER && rank.atLeast(Rank.MEMBER);
    }

    /** No-confidence button: a Junta mechanism, moved by its officers - never the leader. */
    public static boolean canNoConfidence(Rank rank, String governmentId) {
        return "junta".equals(governmentId) && canPlotPalace(rank);
    }

    /**
     * Sign-the-Plot button: only while a plot is GATHERING, and never for
     * the plotter or the leader. v1.6.10 (flow-train audit NEW-2): the
     * route rule joins the mirror - PoliticsEngine.signCoup additionally
     * refuses non-officers on a JUNTA_NOCONFIDENCE plot ("Only officers
     * sign a no-confidence motion"), so the button renders only for
     * officers on that route; PALACE / POPULAR keep the any-member rule
     * the handler has. (Tenure and already-signed stay handler-only,
     * like every other display predicate here.)
     */
    public static boolean canSignPlot(boolean gathering, boolean isPlotter, boolean isLeader,
                                      Coup.Route route, Rank rank) {
        if (!gathering || isPlotter || isLeader) {
            return false;
        }
        return route != Coup.Route.JUNTA_NOCONFIDENCE
                || (rank != null && rank.atLeast(Rank.OFFICER));
    }

    /** Espionage buttons (spy missions, planting infiltrators): Officer+, as in PoliticsEngine. */
    public static boolean canRunEspionage(Rank rank) {
        return rank != null && rank.atLeast(Rank.OFFICER);
    }

    /** Traitor judgement (exile / pardon pickers): the leader alone, as in exileOrPardon. */
    public static boolean canJudgeTraitors(Rank rank) {
        return isLeader(rank);
    }

    /** Army command (dispatch, muster): the faction leader, or an enlisted military officer. */
    public static boolean canCommandArmy(boolean factionLeader, boolean militaryOfficer) {
        return factionLeader || militaryOfficer;
    }

    /** Whether a government-specific quick action belongs to a government. */
    public static boolean govActionVisible(GovAction action, String governmentId) {
        if (action == null || governmentId == null) {
            return false;
        }
        return switch (action) {
            case ELECT -> governmentId.equals("republic");
            case CHALLENGE -> governmentId.equals("warband");
            case CROWN -> governmentId.equals("monarchy");
            case DEPUTY -> governmentId.equals("fascist");
            case RITE -> governmentId.equals("theocracy");
            case SECEDE -> governmentId.equals("feudal");
            case BOARD -> governmentId.equals("oligarchy");
            case COUNCIL -> governmentId.equals("technocracy");
        };
    }
}

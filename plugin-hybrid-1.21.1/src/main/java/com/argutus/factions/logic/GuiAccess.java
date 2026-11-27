package com.argutus.factions.logic;

import com.argutus.factions.model.Rank;

/**
 * Display gating for the faction management GUI: which panels and buttons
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

    /** Watch toggle: Officer+, as in /f watch. */
    public static boolean canRunWatch(Rank rank) {
        return rank != null && rank.atLeast(Rank.OFFICER);
    }

    /** Diplomacy buttons are leader-only, as in /f ally, /f war and friends. */
    public static boolean canDiplomacy(Rank rank) {
        return isLeader(rank);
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

package com.argutus.factions.logic;

import java.util.List;

/**
 * Pure logic for the diplomacy FORM choice (Letters SPEC section L14,
 * second bullet; Phase 10 Job 5). No Bukkit types.
 *
 * INSTANT is the historical declaration path, untouched. LETTER routes
 * the act through ArgutusLetters (Tier 2 DECLARATION instrument),
 * earning the section L7 package - UNLESS the channel is a guaranteed-
 * delivery channel (the diplomatic pouch), which earns ZERO bonuses
 * (R61): the package is paid for risk.
 */
public final class DiplomacyForm {

    private DiplomacyForm() {}

    public enum Form { INSTANT, LETTER }

    /** Parse a form token from a command or GUI action; null when unrecognized. */
    public static Form parse(String token) {
        if (token == null) return null;
        return switch (token.trim().toLowerCase()) {
            case "instant" -> Form.INSTANT;
            case "letter", "by-letter", "byletter" -> Form.LETTER;
            default -> null;
        };
    }

    /** Letters channel names (LetterMath.Channel), in panel order. */
    public static final String[] CHANNELS = {"NPC_COURIER", "PLAYER_CARRIER", "CONTRACT_COURIER", "DIPLOMATIC_POUCH"};

    /** Normalize a channel token to a Letters channel name; null when unrecognized. */
    public static String channelFor(String token) {
        if (token == null) return null;
        String t = token.trim().toUpperCase().replace('-', '_');
        if (t.equals("POUCH")) t = "DIPLOMATIC_POUCH";
        for (String c : CHANNELS) if (c.equals(t)) return c;
        return null;
    }

    /** R61: guaranteed-delivery channels earn ZERO section L7 bonuses. */
    public static boolean guaranteedChannel(String channelName) {
        return "DIPLOMATIC_POUCH".equals(channelFor(channelName));
    }

    /** The warning every pouch offer must carry (R61). */
    public static String r61Warning(String channelName) {
        return guaranteedChannel(channelName)
                ? "Guaranteed delivery earns ZERO section L7 bonuses (R61) - the package is paid for risk."
                : "";
    }

    // ---------------------------------------------------------------
    // Letter declarations (GUI-flow fix 1.6.8): the channel pick used
    // to dispatch the declaration on the click, with the war KIND
    // riding invisibly in the menu holder. The kind now has a label,
    // the confirm screen restates kind + channel before anything is
    // declared, and the dispatched argument list is built here - one
    // pure source the confirm and the tests both read.
    // ---------------------------------------------------------------

    /** Display label for a declaration kind token (plain/religious/territorial/dual). */
    public static String warKindLabel(String kind) {
        return switch (kind == null ? "plain" : kind) {
            case "religious" -> "RELIGIOUS";
            case "territorial" -> "TERRITORIAL";
            case "dual" -> "RELIGIOUS + TERRITORIAL";
            default -> "PLAIN";
        };
    }

    /**
     * The /f war argument list a CONFIRMED letter declaration dispatches,
     * per kind - byte-identical to the lists the pre-1.6.8 channel click
     * dispatched directly.
     */
    public static String[] letterDeclarationArgs(String targetName, String kind, String channel) {
        return switch (kind == null ? "plain" : kind) {
            case "religious" -> new String[]{"war", targetName, "religious", "letter", channel};
            case "territorial" -> new String[]{"war", targetName, "territorial", "letter", channel};
            case "dual" -> new String[]{"war", targetName, "religious", "territorial", "letter", channel};
            default -> new String[]{"war", targetName, "letter", channel};
        };
    }

    /** Confirm-screen title for a letter declaration - restates the kind and the target. */
    public static String letterConfirmTitle(String targetName, String kind) {
        return "Declare " + warKindLabel(kind) + " war on " + targetName + " BY LETTER";
    }

    /** Confirm-screen lines for a letter declaration: kind, channel, and what confirming does. */
    public static List<String> letterConfirmLines(String kind, String channel) {
        String risk = guaranteedChannel(channel)
                ? "&cR61: the DIPLOMATIC_POUCH is guaranteed delivery - it earns ZERO section L7 bonuses."
                : "The section L7 package is paid only if it arrives intact and honor is kept.";
        return List.of(
                "War kind: &f" + warKindLabel(kind) + " &7- the letter carries this declaration.",
                "Channel: &f" + channel + " &7(ArgutusLetters Tier 2 DECLARATION).",
                risk,
                "Confirming declares the war - your government may turn it into a vote instead.");
    }
}

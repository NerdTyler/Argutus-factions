package com.argutus.factions.logic;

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
}

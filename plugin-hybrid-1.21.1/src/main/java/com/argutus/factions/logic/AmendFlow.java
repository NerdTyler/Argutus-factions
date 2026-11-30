package com.argutus.factions.logic;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Two-stage constitution-amend flow state (GUI-flow fix 1.6.8).
 * SPEC: CONSTITUTIONS addendum (amendment mechanics); this state machine
 * is the 1.6.8 GUI-flow fix recorded in the SPEC changelog.
 *
 * The GUI amend anvil works in two stages: the player names an article,
 * then types the amendment text. The staged article lives here - one
 * small state machine instead of a bare map in the menu - so the
 * lifecycle is explicit and testable:
 *
 *   stage()  - an article was named; its text is expected next.
 *   take()   - the text arrived; the article is consumed by the dispatch.
 *   clear()  - the anvil was CLOSED without submitting; the staged
 *              article is dropped, so a later, unrelated amend input can
 *              never be misread as this stage's text (the pre-1.6.8 bug:
 *              ESC-ing the second anvil left the article staged forever,
 *              and the player's NEXT amend input was dispatched as the
 *              amendment text for the stale article).
 *
 * No Bukkit types; the menu wires the close event to clear().
 */
public final class AmendFlow {

    private final Map<UUID, String> staged = new HashMap<>();

    /**
     * Split a stage-1 combined input ("article text...") into
     * {article, text} - the article lower-cased, the text trimmed.
     * Returns null for a single-token input (an article alone, whose
     * text is staged for instead).
     */
    public static String[] splitCombined(String input) {
        if (input == null) {
            return null;
        }
        int sp = input.indexOf(' ');
        if (sp <= 0) {
            return null;
        }
        String text = input.substring(sp + 1).trim();
        if (text.isEmpty()) {
            return null;
        }
        return new String[]{input.substring(0, sp).toLowerCase(), text};
    }

    /** Stage an article awaiting its amendment text. */
    public void stage(UUID player, String article) {
        staged.put(player, article);
    }

    /** The staged article for a player, or null. */
    public String staged(UUID player) {
        return staged.get(player);
    }

    public boolean hasStaged(UUID player) {
        return staged.containsKey(player);
    }

    /** Consume the staged article (the amendment text arrived). */
    public String take(UUID player) {
        return staged.remove(player);
    }

    /** Drop any staged article without dispatching (the anvil closed). */
    public void clear(UUID player) {
        staged.remove(player);
    }
}

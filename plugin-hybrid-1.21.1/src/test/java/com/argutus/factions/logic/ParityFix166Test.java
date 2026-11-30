package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * v1.6.6 pre-deploy fix guards (parity PRE-DEPLOY audit 2026-11-29,
 * Factions part). Source-wiring tests in the ParityFix165Test pattern,
 * pinning the four SMALL findings of the pre-deploy sweep:
 *  PD-1 - help's confirmations list (and the confirmText javadoc set)
 *         must name every confirmation the code demands, settlement
 *         terms + military dispatch included (REGRESSION from 1.6.5).
 *  PD-2 - /f title completes the viewer's government titles, the same
 *         closed set title() prints and accepts.
 *  PD-3 - the "enemy" / "army" aliases resolve to the same deeper
 *         completion branches as "war" / "military".
 *  PD-4 - text dispatch joins the commander remainder instead of
 *         truncating it to one token like the pre-fix args[5] read.
 */
class ParityFix166Test {

    private String src(String rel) throws Exception {
        java.nio.file.Path p = java.nio.file.Path.of("src/main/java/com/argutus/factions", rel);
        assertTrue(java.nio.file.Files.exists(p), "missing source " + rel);
        return java.nio.file.Files.readString(p);
    }

    private String command() throws Exception {
        return src("command/FCommand.java");
    }

    private String completer() throws Exception {
        String cmd = command();
        int start = cmd.indexOf("public List<String> onTabComplete");
        assertTrue(start >= 0, "onTabComplete must exist");
        return cmd.substring(start);
    }

    private static int count(String haystack, String needle) {
        int n = 0;
        for (int i = haystack.indexOf(needle); i >= 0; i = haystack.indexOf(needle, i + 1)) {
            n++;
        }
        return n;
    }

    // ---------- PD-1: help names every confirmation the code demands ----------

    @Test
    void helpConfirmationsListNamesSettlementAndDispatch() throws Exception {
        String cmd = command();
        int start = cmd.indexOf("&eConfirmations:");
        assertTrue(start >= 0, "the help confirmations line must exist");
        String line = cmd.substring(start, cmd.indexOf("\n", start));
        assertTrue(line.contains("settlement terms"),
                "help must name the settlement-terms confirmation added in 1.6.5");
        assertTrue(line.contains("military dispatch"),
                "help must name the military-dispatch confirmation added in 1.6.5");
    }

    @Test
    void confirmTextJavadocSetMatchesTheCode() throws Exception {
        String cmd = command();
        int start = cmd.indexOf("repeat-to-confirm for the destructive text commands");
        int end = cmd.indexOf("private boolean confirmText");
        assertTrue(start >= 0 && end > start, "the confirmText javadoc must precede the helper");
        String doc = cmd.substring(start, end);
        assertTrue(doc.contains("settlement") && doc.contains("military dispatch"),
                "the javadoc set list must cover settlement terms + military dispatch");
    }

    // ---------- PD-2: /f title completes the viewer's government titles ----------

    @Test
    void titleCompletionOffersTheViewerGovernmentTitles() throws Exception {
        String tab = completer();
        int start = tab.indexOf("args[0].equalsIgnoreCase(\"title\")");
        assertTrue(start >= 0, "onTabComplete must carry a title branch");
        String branch = tab.substring(start, tab.indexOf("else if", start));
        assertTrue(branch.contains("m().govOf(tf)"),
                "title completion must read the viewer's own government module");
        assertTrue(branch.contains("tgov.titles()"),
                "title completion must offer exactly the titles title() accepts");
    }

    // ---------- PD-3: aliases resolve to the primary names' branches ----------

    @Test
    void enemyAliasCompletesLikeWar() throws Exception {
        String tab = completer();
        assertTrue(tab.contains("(args[0].equalsIgnoreCase(\"war\") || args[0].equalsIgnoreCase(\"enemy\"))"),
                "the war flag/goal branch must key on the enemy alias too");
        assertTrue(tab.contains("\"joinwar\", \"war\", \"enemy\""),
                "the faction-name branch must offer names after /f enemy");
    }

    @Test
    void armyAliasCompletesLikeMilitary() throws Exception {
        String tab = completer();
        assertTrue(count(tab, "equalsIgnoreCase(\"army\")") >= 6,
                "every military branch (subcommands, commend/post, dispatch order + ROE, approach) "
                        + "must key on the army alias too; found " + count(tab, "equalsIgnoreCase(\"army\")"));
    }

    // ---------- PD-4: dispatch joins the commander remainder ----------

    @Test
    void dispatchJoinsCommanderRemainder() throws Exception {
        String cmd = command();
        int start = cmd.indexOf("case \"dispatch\" ->");
        int end = cmd.indexOf("case \"parties\" ->");
        assertTrue(start >= 0 && end > start, "the dispatch case must exist before the parties case");
        String body = cmd.substring(start, end);
        assertTrue(body.contains("String.join(\" \", java.util.Arrays.copyOfRange(args, 5, args.length))"),
                "the commander must join every remaining token, mirroring muster's rally join");
        assertTrue(body.contains("\" under commander \" + commander"),
                "the confirm line must print the joined commander it parsed");
        assertTrue(body.contains("commander, members"),
                "rt.dispatch must receive the joined commander string");
        assertFalse(body.contains("args.length > 5 ? args[5] : \"\""),
                "the single-token truncation must never return");
    }
}

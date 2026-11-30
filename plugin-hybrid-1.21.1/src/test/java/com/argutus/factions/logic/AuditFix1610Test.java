package com.argutus.factions.logic;

import com.argutus.factions.model.Coup;
import com.argutus.factions.model.Rank;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * v1.6.10 audit-fix guards (flow-train audit 2026-11-29, Factions part;
 * Tyler's ruling: fix all 40 findings). The three Factions NEW items:
 *  NEW-1 - text /f joinwar executed immediately (treasury charge + war
 *          declaration on one run) while the GUI leg confirmed; it now
 *          goes through confirmText like every other war commitment.
 *  NEW-2 - GuiAccess.canSignPlot did not mirror signCoup's Junta route
 *          rule, so a non-officer Junta member was shown a Sign the
 *          Plot button the handler would only refuse.
 *  NEW-3 - no PlayerQuitEvent handler existed anywhere; wizard /
 *          confirm / draft session state survived relogging in memory
 *          (verified inert, but the class rule is: nothing armed
 *          survives relog). Each state owner now clears its own maps.
 */
class AuditFix1610Test {

    private String src(String rel) throws Exception {
        java.nio.file.Path p = java.nio.file.Path.of("src/main/java/com/argutus/factions", rel);
        assertTrue(java.nio.file.Files.exists(p), "missing source " + rel);
        return java.nio.file.Files.readString(p);
    }

    private String body(String source, String marker) {
        int start = source.indexOf(marker);
        assertTrue(start >= 0, "marker must exist: " + marker);
        int end = source.indexOf("\n    private ", start + marker.length());
        assertTrue(end > start, "body must be isolable: " + marker);
        return source.substring(start, end);
    }

    // ---------- NEW-1: text joinwar confirms, before any coin moves ----------

    @Test
    void joinwarConfirmsThroughConfirmTextBeforeTheWithdraw() throws Exception {
        String joinwar = body(src("command/FCommand.java"), "private void joinwar(");
        int confirm = joinwar.indexOf("confirmText(player, \"joinwar:\" + String.join(\" \", args).toLowerCase()");
        assertTrue(confirm >= 0, "joinwar must confirm through confirmText, keyed on the exact command string");
        int withdraw = joinwar.indexOf("f.treasury().withdraw(cost)");
        assertTrue(withdraw > confirm, "the confirm must precede the treasury withdraw");
        int declare = joinwar.indexOf("m().declareWar(");
        assertTrue(declare > confirm, "the confirm must precede the war declaration");
    }

    @Test
    void joinwarIsListedInTheHelpConfirmationsLine() throws Exception {
        String help = body(src("command/FCommand.java"), "private void help(");
        assertTrue(help.contains("war, joinwar, spy missions"),
                "the /f help Confirmations line names joinwar in the repeat-to-confirm set");
    }

    // ---------- NEW-2: the sign-plot display gate mirrors the Junta route rule ----------

    @Test
    void signPlotHidesFromNonOfficersOnANoConfidencePlot() {
        assertFalse(GuiAccess.canSignPlot(true, false, false, Coup.Route.JUNTA_NOCONFIDENCE, Rank.MEMBER),
                "signCoup refuses a Member on a no-confidence plot - the button must not render");
        assertFalse(GuiAccess.canSignPlot(true, false, false, Coup.Route.JUNTA_NOCONFIDENCE, Rank.RECRUIT));
        assertFalse(GuiAccess.canSignPlot(true, false, false, Coup.Route.JUNTA_NOCONFIDENCE, null),
                "an unknown rank never sees the button on the Junta route");
        assertTrue(GuiAccess.canSignPlot(true, false, false, Coup.Route.JUNTA_NOCONFIDENCE, Rank.OFFICER),
                "officers sign a no-confidence motion (signCoup)");
    }

    @Test
    void signPlotKeepsTheAnyMemberRuleOnTheOtherRoutes() {
        assertTrue(GuiAccess.canSignPlot(true, false, false, Coup.Route.PALACE, Rank.RECRUIT),
                "signCoup has no rank floor for signing a palace plot");
        assertTrue(GuiAccess.canSignPlot(true, false, false, Coup.Route.POPULAR, Rank.MEMBER));
        assertTrue(GuiAccess.canSignPlot(true, false, false, null, Rank.MEMBER),
                "no route read (no plot) behaves as before when gathering/plotter/leader pass");
        assertFalse(GuiAccess.canSignPlot(false, false, false, Coup.Route.JUNTA_NOCONFIDENCE, Rank.OFFICER),
                "not gathering: nobody signs, whatever the route");
        assertFalse(GuiAccess.canSignPlot(true, true, false, Coup.Route.JUNTA_NOCONFIDENCE, Rank.OFFICER),
                "the plotter never signs, whatever the route");
        assertFalse(GuiAccess.canSignPlot(true, false, true, Coup.Route.JUNTA_NOCONFIDENCE, Rank.OFFICER),
                "the leader never signs, whatever the route");
    }

    @Test
    void politicsPanelPassesTheRouteAndRankToTheSignGate() throws Exception {
        String politics = body(src("gui/FactionMenu.java"), "private void openPolitics(");
        assertTrue(politics.contains("coup == null ? null : coup.route(), myRank"),
                "openPolitics must hand canSignPlot the active plot's route and the viewer's rank");
    }

    // ---------- NEW-3: quit clears every per-player session map ----------

    @Test
    void pickMenuClearsItsWizardStateOnQuit() throws Exception {
        String pick = src("gui/PickMenu.java");
        int start = pick.indexOf("public void onQuit(PlayerQuitEvent event)");
        assertTrue(start >= 0, "PickMenu must handle PlayerQuitEvent");
        int end = pick.indexOf("@EventHandler", start);
        assertTrue(end > start, "the quit handler must be isolable");
        assertTrue(pick.substring(start, end).contains("pending.remove("),
                "the quit handler drops the staged founding picks");
    }

    @Test
    void factionMenuClearsEveryPerPlayerMapOnQuit() throws Exception {
        String quit = body(src("gui/FactionMenu.java"), "public void onQuit(");
        assertTrue(quit.contains("confirms.remove("), "armed GUI confirms die on quit");
        assertTrue(quit.contains("infos.remove("), "info state dies on quit");
        assertTrue(quit.contains("goalPicks.remove("), "goal picks die on quit");
        assertTrue(quit.contains("dispatchDrafts.remove("), "dispatch drafts die on quit");
        assertTrue(quit.contains("amendFlow.clear("), "a staged AMEND article dies on quit, as on anvil close");
    }

    @Test
    void fCommandClearsConfirmsAndChallengesOnQuitAndIsRegistered() throws Exception {
        String cmd = src("command/FCommand.java");
        assertTrue(cmd.contains("implements CommandExecutor, TabCompleter, Listener"),
                "FCommand must be a Listener to hear quits");
        String quit = body(cmd, "public void onQuit(");
        assertTrue(quit.contains("textConfirms.remove("), "a pending repeat-to-confirm dies on quit");
        assertTrue(quit.contains("challenges.remove("), "a challenge addressed to the quitter dies on quit");
        assertTrue(quit.contains("challenges.values().removeIf("),
                "a challenge BY the quitter dies on quit (accept already refused an offline challenger)");
        assertTrue(src("ArgutusFactions.java").contains("registerEvents(command, this)"),
                "onEnable must register FCommand's quit handler");
    }
}

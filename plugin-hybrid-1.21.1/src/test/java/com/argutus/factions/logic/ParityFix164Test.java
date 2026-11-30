package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * v1.6.4 interface-parity fix guards (audit 2026-11-29, Factions part).
 * Source-wiring tests in the AuditSweep162 pattern: each SMALL violation's
 * fix is pinned so a future refactor cannot silently drop a leg again.
 *  V1 heir GUI - V2 constitution amend GUI - V3 settlement terms GUI -
 *  V4 war goals + territorial/dual GUI (LARGE, Tyler: "fix them all") -
 *  V5/V6 exact-value anvils - V7 tradition replace any slot -
 *  V8 dispatch wizard (LARGE) - V9 commend/approve/demote - V10 patrol/unpost -
 *  V11 parties list - V12 veto list - V13 claims list unification -
 *  V14 info field set - V15 tab completion - V16 help - V17 display gating -
 *  V18 text confirmations (POLICY: text gained the GUI's confirmations).
 */
class ParityFix164Test {

    private String src(String rel) throws Exception {
        java.nio.file.Path p = java.nio.file.Path.of("src/main/java/com/argutus/factions", rel);
        assertTrue(java.nio.file.Files.exists(p), "missing source " + rel);
        return java.nio.file.Files.readString(p);
    }

    private String menu() throws Exception {
        return src("gui/FactionMenu.java");
    }

    private String command() throws Exception {
        return src("command/FCommand.java");
    }

    private static int count(String haystack, String needle) {
        int n = 0;
        for (int i = haystack.indexOf(needle); i >= 0; i = haystack.indexOf(needle, i + 1)) {
            n++;
        }
        return n;
    }

    // ---------- V1: heir GUI leg ----------

    @Test
    void heirHasPickerLegAndClearButton() throws Exception {
        String menu = menu();
        assertTrue(menu.contains("\"picker:HEIR\""), "government panel must offer the heir picker");
        assertTrue(menu.contains("case \"HEIR\""), "picker + pick handler must know HEIR");
        assertTrue(menu.contains("\"do:heirclear\"") || menu.contains("case \"heirclear\""),
                "clear-heir action must exist");
        assertTrue(menu.contains("act(player, \"heir\", name)"), "heir pick must dispatch the text handler");
        assertTrue(menu.contains("act(player, \"heir\", \"clear\")"), "clear must dispatch /f heir clear");
    }

    // ---------- V2: constitution amend GUI leg ----------

    @Test
    void amendHasAnvilLeg() throws Exception {
        String menu = menu();
        assertTrue(menu.contains("AMEND"), "AnvilMode.AMEND must exist");
        assertTrue(menu.contains("\"anvil:AMEND\""), "hub must offer the Amend button");
        assertTrue(menu.contains("act(player, \"constitution\", \"amend\""),
                "amend must dispatch the text handler with article + text");
    }

    // ---------- V3: settlement terms GUI leg ----------

    @Test
    void settlementTermsHavePanelLeg() throws Exception {
        String menu = menu();
        assertTrue(menu.contains("\"panel:SETTLEMENT\""), "relation panel must open the terms panel");
        for (String term : new String[]{"TEMPLE_HANDOVER", "HOLY_SITE_CUSTODIANSHIP", "FORCED_FREEDOM",
                "FORCED_CONVERSION", "REPARATIONS", "PRISONER_RELEASE", "LIFT_BLOCKADE"}) {
            assertTrue(menu.contains(term), "settlement panel must offer " + term);
        }
        assertTrue(menu.contains("\"setterm:\"") || menu.contains("setterm:"),
                "term buttons must route through a confirm into /f settlement");
        assertTrue(menu.contains("act(player, \"settlement\", \"LIFT_BLOCKADE\", input)"),
                "the indemnity anvil must dispatch LIFT_BLOCKADE with the amount");
    }

    // ---------- V4 (LARGE): war goals + territorial/dual GUI legs ----------

    @Test
    void warGoalsAndTerritorialHaveGuiLegs() throws Exception {
        String menu = menu();
        assertTrue(menu.contains("\"panel:WAR_GOALS\""), "relation panel must open the goals panel");
        assertTrue(menu.contains("\"goalpick:\"") || menu.contains("goalpick:"),
                "goal buttons must route to the goal pick handler");
        for (String goal : new String[]{"TRIBUTE", "EXPLOITATION", "TOLL", "STOCKPILE",
                "ACKNOWLEDGMENT", "MONUMENT", "FLAG"}) {
            assertTrue(menu.contains(goal), "goals panel must offer " + goal);
        }
        assertTrue(menu.contains("act(player, \"war\", target.name(), \"goal\", goal, input)"),
                "resource goals must dispatch with their typed detail");
        assertTrue(menu.contains("act(player, \"war\", target.name(), \"goal\", goal)"),
                "prestige goals must dispatch without detail");
        assertTrue(menu.contains("\"rel:TWAR\"") && menu.contains("\"rel:DWAR\""),
                "territorial and dual declaration buttons must exist");
        assertTrue(menu.contains("\"territorial\"") && menu.contains("\"dual\""),
                "the Letters form flow must carry territorial/dual kinds");
    }

    // ---------- V5/V6: exact-value paths ----------

    @Test
    void amountsAndTaxHaveExactValuePaths() throws Exception {
        String menu = menu();
        assertTrue(menu.contains("\"anvil:AMOUNT_DEPOSIT\"") || menu.contains("anvil:AMOUNT_DEPOSIT"),
                "deposit must offer a custom amount");
        assertTrue(menu.contains("AMOUNT_WITHDRAW"), "withdraw must offer a custom amount");
        assertTrue(menu.contains("\"anvil:TAX\"") || menu.contains("anvil:TAX"),
                "set-tax must offer a custom percent");
        assertTrue(menu.contains("doAmount(player, deposit, amount)"),
                "presets, ALL and the anvil must share one amount path");
        assertTrue(menu.contains("act(player, \"settax\", input)"),
                "custom percent must dispatch the text handler");
    }

    // ---------- V7: tradition replace - any slot ----------

    @Test
    void traditionReplaceIsNotHardCodedToSlotZero() throws Exception {
        String menu = menu();
        assertFalse(menu.contains("traditionreplace:0:"), "slot 0 must no longer be hard-coded");
        assertTrue(menu.contains("\"traditionslot:\"") || menu.contains("traditionslot:"),
                "held traditions must open the per-slot replacement picker");
        assertTrue(menu.contains("TRADITION_REPLACE"), "the replacement picker panel must exist");
        assertTrue(menu.contains("\"traditionreplace:\" + slotIdx + \":\" + t.id"),
                "the picker must carry the CHOSEN slot into the confirm-routed action");
    }

    // ---------- V8 (LARGE): dispatch wizard parity ----------

    @Test
    void dispatchWizardReplacesHardCodedDispatch() throws Exception {
        String menu = menu();
        assertFalse(menu.contains("act(player, \"military\", \"dispatch\", order, \"SOLDIERS_ONLY\""),
                "the hard-coded SOLDIERS_ONLY + capital dispatch must be gone");
        assertTrue(menu.contains("DISPATCH_ROE") && menu.contains("DISPATCH_TARGET")
                && menu.contains("DISPATCH_COMMAND"), "the three wizard panels must exist");
        assertTrue(menu.contains("\"disproe:\"") || menu.contains("disproe:"), "ROE picks must route");
        assertTrue(menu.contains("\"disptarget:\"") || menu.contains("disptarget:"), "target picks must route");
        assertTrue(menu.contains("act(player, \"military\", \"dispatch\", draft.order(), draft.roe(), draft.target())"),
                "the wizard must dispatch the picked ROE + target");
        assertTrue(menu.contains("draft.target(), commander"),
                "the wizard must pass the named citizen commander through");
        for (String roe : new String[]{"WEAPONS_FREE", "SOLDIERS_ONLY", "CAPTURE_PREFERRED"}) {
            assertTrue(menu.contains(roe), "wizard must offer ROE " + roe);
        }
    }

    // ---------- V9/V10/V11: military GUI legs ----------

    @Test
    void militaryActionsHaveGuiLegs() throws Exception {
        String menu = menu();
        assertTrue(menu.contains("\"do:mil-commend\"") || menu.contains("mil-commend"), "commend button");
        assertTrue(menu.contains("mil-approve"), "approve-promotion button");
        assertTrue(menu.contains("mil-demote"), "demote button");
        assertTrue(menu.contains("act(player, \"military\", sub, FactionManager.nameOf(holder.targetPlayer))"),
                "member-detail military buttons must dispatch the text handlers");
        assertTrue(menu.contains("\"anvil:PATROL\"") || menu.contains("anvil:PATROL"), "patrol posting button");
        assertTrue(menu.contains("act(player, \"military\", \"post\", \"patrol\", input)"),
                "patrol must dispatch with the typed route");
        assertTrue(menu.contains("\"do:mil-unpost\"") || menu.contains("mil-unpost"), "unpost button");
        assertTrue(menu.contains("War Parties"), "the parties list must render in War Orders");
        assertTrue(menu.contains("p.issuerName()"), "parties lines must mirror the text format");
    }

    // ---------- V12: veto list GUI leg ----------

    @Test
    void vetoListHasGuiLeg() throws Exception {
        String menu = menu();
        assertTrue(menu.contains("\"info:vetoes\"") || menu.contains("info:vetoes"),
                "traditions panel must offer the veto list");
        assertTrue(menu.contains("case \"vetoes\""), "the vetoes info page must exist");
        assertTrue(menu.contains("d.heldBy(f.id(), player.getUniqueId())"),
                "the GUI list must use the same held-by derivation as /f veto");
        assertTrue(menu.contains("\"vetorelease\""), "release stays its own separate button");
    }

    // ---------- V13: claims list unification ----------

    @Test
    void claimsListUsesClaimMapDerivation() throws Exception {
        String menu = menu();
        int start = menu.indexOf("private void openClaimsList");
        int end = menu.indexOf("private void openClaimMap");
        assertTrue(start >= 0 && end > start, "openClaimsList must exist before openClaimMap");
        String body = menu.substring(start, end);
        assertTrue(body.contains("ClaimMap.parseAll(f.claims())"), "GUI must sort via ClaimMap.parseAll");
        assertTrue(body.contains("ClaimMap.claimLine(c)"), "GUI must render ClaimMap.claimLine");
        assertFalse(body.contains("claims.sort(String::compareTo)"), "raw-key sort must be gone");
        assertFalse(body.contains("key.split(\":\")"), "hand-parsing must be gone");
    }

    // ---------- V14: info field set ----------

    @Test
    void overviewCarriesFullInfoFieldSet() throws Exception {
        String menu = menu();
        int start = menu.indexOf("private List<String> overviewLines");
        int end = menu.indexOf("private List<Faction> sortedFactions");
        assertTrue(start >= 0 && end > start, "overviewLines must exist");
        String body = menu.substring(start, end);
        for (String field : new String[]{"Prestige:", "Army:", "Crisis:", "Traditions:", "Heir:",
                "Constitution:", "Successions on record:", "INTERIM:", "Members: &f" + "\" + roster"}) {
            assertTrue(body.contains(field), "overview must carry " + field);
        }
        assertTrue(body.contains("traditionsVisibleTo"), "traditions must use the text leg's visibility gate");
        assertTrue(body.contains("boardOf(f)"), "oligarchy board line must be present");
        assertTrue(body.contains("f.council()"), "technocracy council line must be present");
    }

    // ---------- V15/V16: tab completion + help ----------

    @Test
    void tabCompletionCoversNamesAndEnums() throws Exception {
        String cmd = command();
        assertTrue(cmd.contains("completeOnlinePlayers"), "player-name completion helper must exist");
        assertTrue(cmd.contains("completeFactionNames"), "faction-name completion helper must exist");
        assertTrue(cmd.contains("args[2].equalsIgnoreCase(\"goal\")"),
                "war goal names must complete after 'goal'");
        assertTrue(cmd.contains("\"ACKNOWLEDGMENT\""), "goal names must be offered");
        assertTrue(cmd.contains("SETTLEMENT_TERMS"), "settlement terms must complete");
        assertTrue(cmd.contains("\"enemy\"") && cmd.contains("\"army\"") && cmd.contains("\"merc\""),
                "dispatch-accepted top-level aliases must complete");
    }

    @Test
    void helpCoversPreviouslyOmittedForms() throws Exception {
        String cmd = command();
        assertTrue(cmd.contains("[palace|noconfidence|sign|stepdown|vote|refuse]"),
                "coup help must name noconfidence");
        assertTrue(cmd.contains("/f tradition progress"), "help must name tradition progress");
        assertTrue(cmd.contains("/f military unpost"), "help must name military unpost");
        assertTrue(cmd.contains("reports|parties|reserves"), "help must name military reserves");
        assertTrue(cmd.contains("settlement LIFT_BLOCKADE [amount]"), "help must name the indemnity form");
    }

    // ---------- V17: display gating ----------

    @Test
    void relationAndDeputyAreLeaderGatedInDisplay() throws Exception {
        String menu = menu();
        int relStart = menu.indexOf("private void openRelation");
        int relEnd = menu.indexOf("private void openWarGoals");
        assertTrue(relStart >= 0 && relEnd > relStart, "openRelation must exist");
        String rel = menu.substring(relStart, relEnd);
        assertTrue(rel.contains("GuiAccess.isLeader(mine.rankOf(player.getUniqueId()))"),
                "relation buttons must be display-gated to the leader");
        assertTrue(rel.contains("Only the leader sets relations."),
                "non-leaders must see the note instead of dead buttons");
        assertTrue(menu.contains("GuiAccess.govActionVisible(GuiAccess.GovAction.DEPUTY, govId)")
                        && menu.contains("GuiAccess.isLeader(f.rankOf(player.getUniqueId()))"),
                "the deputy picker must be leader-gated in display");
    }

    // ---------- V18 (POLICY): text confirmations ----------

    @Test
    void textCommandsConfirmLikeTheGui() throws Exception {
        String cmd = command();
        assertTrue(cmd.contains("private boolean confirmText"), "the confirm helper must exist");
        assertTrue(cmd.contains("guiDispatch = true"), "GUI dispatch must bypass the double gate");
        assertTrue(count(cmd, "confirmText(player,") >= 14,
                "at least the 14 audited destructive actions must confirm; found "
                        + count(cmd, "confirmText(player,"));
        for (String key : new String[]{"\"disband\"", "\"leave\"", "\"unclaim:", "\"overclaim\"",
                "\"doctrine:", "\"war:", "\"spy:", "\"exile:", "\"rite\"", "\"withdraw:full\""}) {
            assertTrue(cmd.contains("confirmText(player, " + key) || cmd.contains("confirmText(player, \"" + key),
                    "confirmation must cover " + key);
        }
        assertTrue(cmd.contains("30 seconds"), "the confirm prompt must state the window");
    }
}

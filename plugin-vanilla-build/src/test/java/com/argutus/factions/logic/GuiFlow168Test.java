package com.argutus.factions.logic;

import com.argutus.factions.model.Rank;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * v1.6.8 GUI-flow fix guards (GUI-flow audit 2026-11-29, Factions part;
 * Tyler's (B) ruling: fix all 151 findings). Pins the Factions items:
 *  LARGE - a war declared BY LETTER goes through the shared confirm,
 *         and the committing screen restates the war kind (the kind
 *         used to ride invisibly in the holder payload).
 *  SMALL - the dead LIFT-BLOCKADE relation branch is removed; JOINWAR
 *         and tradition TAKE/FOUNDING confirm; Back targets are the
 *         true parents; list back-lore names the real destination;
 *         Politics/War Orders render only what the viewer's rank can
 *         use (the V17 pattern); PickMenu creation ends in a founding
 *         confirm and every wizard stage has a Cancel; a staged AMEND
 *         article is cleared when the anvil closes (ESC), so it can
 *         never swallow the player's next input.
 */
class GuiFlow168Test {

    private String src(String rel) throws Exception {
        java.nio.file.Path p = java.nio.file.Path.of("src/main/java/com/argutus/factions", rel);
        assertTrue(java.nio.file.Files.exists(p), "missing source " + rel);
        return java.nio.file.Files.readString(p);
    }

    private String menu() throws Exception {
        return src("gui/FactionMenu.java");
    }

    private String body(String source, String marker) {
        int start = source.indexOf(marker);
        assertTrue(start >= 0, "marker must exist: " + marker);
        int end = source.indexOf("\n    private ", start + marker.length());
        assertTrue(end > start, "body must be isolable: " + marker);
        return source.substring(start, end);
    }

    // ---------- LARGE: the letter-war confirm ----------

    @Test
    void warKindLabelRestatesEveryKind() {
        assertEquals("RELIGIOUS", DiplomacyForm.warKindLabel("religious"));
        assertEquals("TERRITORIAL", DiplomacyForm.warKindLabel("territorial"));
        assertEquals("RELIGIOUS + TERRITORIAL", DiplomacyForm.warKindLabel("dual"));
        assertEquals("PLAIN", DiplomacyForm.warKindLabel("plain"));
        assertEquals("PLAIN", DiplomacyForm.warKindLabel(null));
        assertEquals("PLAIN", DiplomacyForm.warKindLabel("anything-else"));
    }

    @Test
    void letterDeclarationArgsMatchTheHistoricalDispatch() {
        assertArrayEquals(new String[]{"war", "Rivia", "religious", "letter", "COURIER"},
                DiplomacyForm.letterDeclarationArgs("Rivia", "religious", "COURIER"));
        assertArrayEquals(new String[]{"war", "Rivia", "territorial", "letter", "COURIER"},
                DiplomacyForm.letterDeclarationArgs("Rivia", "territorial", "COURIER"));
        assertArrayEquals(new String[]{"war", "Rivia", "religious", "territorial", "letter", "COURIER"},
                DiplomacyForm.letterDeclarationArgs("Rivia", "dual", "COURIER"));
        assertArrayEquals(new String[]{"war", "Rivia", "letter", "COURIER"},
                DiplomacyForm.letterDeclarationArgs("Rivia", "plain", "COURIER"));
        assertArrayEquals(new String[]{"war", "Rivia", "letter", "COURIER"},
                DiplomacyForm.letterDeclarationArgs("Rivia", null, "COURIER"));
    }

    @Test
    void letterConfirmScreenRestatesKindTargetAndChannel() {
        String title = DiplomacyForm.letterConfirmTitle("Rivia", "dual");
        assertTrue(title.contains("RELIGIOUS + TERRITORIAL"), title);
        assertTrue(title.contains("Rivia"), title);
        assertTrue(title.contains("BY LETTER"), title);
        List<String> lines = DiplomacyForm.letterConfirmLines("religious", "DIPLOMATIC_POUCH");
        assertTrue(lines.get(0).contains("RELIGIOUS"), lines.get(0));
        assertTrue(lines.stream().anyMatch(l -> l.contains("DIPLOMATIC_POUCH")), lines.toString());
        assertTrue(lines.stream().anyMatch(l -> l.contains("R61")),
                "a guaranteed channel carries the R61 warning on the confirm");
        List<String> risky = DiplomacyForm.letterConfirmLines("plain", "NPC_COURIER");
        assertTrue(risky.stream().noneMatch(l -> l.contains("R61")),
                "a risked channel does not carry the R61 line");
    }

    @Test
    void letterChannelClickConfirmsAndNeverDispatchesDirectly() throws Exception {
        String menu = menu();
        int start = menu.indexOf("action.startsWith(\"letterchannel:\")");
        assertTrue(start >= 0, "the letterchannel route must exist");
        String block = menu.substring(start, menu.indexOf("action.startsWith(\"traditiontake:\")", start));
        assertTrue(block.contains("askConfirm"), "the channel click must open the shared confirm");
        assertTrue(block.contains("letterConfirmTitle"), "the confirm restates the war kind");
        assertTrue(block.contains("letterDeclarationArgs"), "the dispatch args come from the pure rule");
        assertFalse(block.contains("act(player, \"war\""),
                "no direct war dispatch may survive in the letter route");
    }

    // ---------- SMALL: dead branch, JOINWAR + tradition confirms ----------

    @Test
    void deadLiftBlockadeRelationBranchIsGone() throws Exception {
        String relation = body(menu(), "private void handleRelation");
        assertFalse(relation.contains("relation.equals(\"LIFTBLOCKADE\")"),
                "the unreachable branch must stay deleted");
        assertTrue(menu().contains("\"setterm:LIFT_BLOCKADE\""),
                "the settlement panel's live path stays");
    }

    @Test
    void joinWarConfirms() throws Exception {
        String relation = body(menu(), "private void handleRelation");
        int start = relation.indexOf("relation.equals(\"JOINWAR\")");
        assertTrue(start >= 0, "the JOINWAR case must exist");
        String block = relation.substring(start, Math.min(relation.length(), start + 900));
        assertTrue(block.contains("askConfirm"), "joining a religious war must confirm");
        assertTrue(block.contains("act(player, \"joinwar\", name)"),
                "the confirm dispatches the same handler call");
    }

    @Test
    void traditionTakeAndFoundingConfirm() throws Exception {
        String menu = menu();
        int take = menu.indexOf("action.startsWith(\"traditiontake:\")");
        int founding = menu.indexOf("action.startsWith(\"traditionfounding:\")");
        int replace = menu.indexOf("action.startsWith(\"traditionreplace:\")");
        assertTrue(take >= 0 && founding > take && replace > founding, "the tradition routes must exist");
        assertTrue(menu.substring(take, founding).contains("askConfirm"), "TAKE must confirm");
        assertTrue(menu.substring(founding, replace).contains("askConfirm"), "FOUNDING must confirm");
    }

    // ---------- SMALL: true-parent Back targets + honest list lore ----------

    @Test
    void backTargetsAreTheTrueParents() throws Exception {
        String back = body(menu(), "private Panel backTarget");
        assertTrue(back.contains("case WAR_GOALS, SETTLEMENT -> Panel.RELATION"), back);
        assertTrue(back.contains("case DIPLOMACY_FORM, LETTER_CHANNEL -> Panel.RELATION"), back);
        assertTrue(back.contains("case RELATION -> Panel.DIPLOMACY"), back);
        assertTrue(back.contains("case CLAIMS_LIST, CLAIM_MAP -> Panel.CLAIMS"), back);
        assertTrue(back.contains("case WAR_ORDERS, COUP_APPROACH -> Panel.MILITARY"), back);
        assertTrue(back.contains("case DISPATCH_TARGET -> Panel.DISPATCH_ROE"), back);
        assertTrue(back.contains("case DISPATCH_COMMAND -> Panel.DISPATCH_TARGET"), back);
        assertTrue(back.contains("case DISPATCH_ROE -> Panel.WAR_ORDERS"), back);
    }

    @Test
    void listBackLoreNamesTheRealDestination() throws Exception {
        String menu = menu();
        assertTrue(menu.contains("fillList(inv, items, page, \"Back to the previous panel.\")"),
                "the default lore is the honest generic");
        assertTrue(menu.contains("\"Back to Claims.\""), "claims list");
        assertTrue(menu.contains("\"Back to Traditions.\""), "tradition replace list");
        assertTrue(menu.contains("\"Back to Spy Missions.\""), "spy targets list");
        assertTrue(menu.contains("\"Back to the ROE step.\""), "dispatch target list");
    }

    @Test
    void pickerBackHonoursItsOrigin() throws Exception {
        String menu = menu();
        assertTrue(menu.contains("h.origin = holder.panel"),
                "opening a picker records the panel it came from");
        assertTrue(menu.contains("holder.panel == Panel.PICKER && holder.origin != null"),
                "nav:back routes a picker to its origin");
    }

    // ---------- SMALL: Politics / War Orders hide-what-you-can't-use ----------

    @Test
    void politicsAndWarOrdersGateTheirButtons() throws Exception {
        String politics = body(menu(), "private void openPolitics");
        assertTrue(politics.contains("GuiAccess.canPlotPalace"), politics.substring(0, 200));
        assertTrue(politics.contains("GuiAccess.canRevolt"));
        assertTrue(politics.contains("GuiAccess.canNoConfidence"));
        assertTrue(politics.contains("GuiAccess.canSignPlot"));
        assertTrue(politics.contains("GuiAccess.canRunWatch"));
        assertTrue(politics.contains("GuiAccess.canRunEspionage"));
        assertTrue(politics.contains("GuiAccess.canJudgeTraitors"));
        String orders = body(menu(), "private void openWarOrders");
        assertTrue(orders.contains("GuiAccess.canCommandArmy"),
                "dispatch/muster render only for command ranks");
    }

    @Test
    void guiAccessMirrorsTheHandlerRules() {
        assertTrue(GuiAccess.canPlotPalace(Rank.OFFICER));
        assertFalse(GuiAccess.canPlotPalace(Rank.LEADER));
        assertFalse(GuiAccess.canPlotPalace(Rank.MEMBER));
        assertFalse(GuiAccess.canPlotPalace(null));
        assertTrue(GuiAccess.canRevolt(Rank.MEMBER));
        assertTrue(GuiAccess.canRevolt(Rank.OFFICER));
        assertFalse(GuiAccess.canRevolt(Rank.RECRUIT));
        assertFalse(GuiAccess.canRevolt(Rank.LEADER));
        assertTrue(GuiAccess.canNoConfidence(Rank.OFFICER, "junta"));
        assertFalse(GuiAccess.canNoConfidence(Rank.OFFICER, "republic"));
        assertFalse(GuiAccess.canNoConfidence(Rank.MEMBER, "junta"));
        // v1.6.10: canSignPlot gained the route + rank (audit NEW-2);
        // PALACE + MEMBER reproduces these four pre-1.6.10 verdicts.
        assertTrue(GuiAccess.canSignPlot(true, false, false, com.argutus.factions.model.Coup.Route.PALACE, Rank.MEMBER));
        assertFalse(GuiAccess.canSignPlot(false, false, false, com.argutus.factions.model.Coup.Route.PALACE, Rank.MEMBER));
        assertFalse(GuiAccess.canSignPlot(true, true, false, com.argutus.factions.model.Coup.Route.PALACE, Rank.MEMBER));
        assertFalse(GuiAccess.canSignPlot(true, false, true, com.argutus.factions.model.Coup.Route.PALACE, Rank.MEMBER));
        assertTrue(GuiAccess.canRunEspionage(Rank.OFFICER));
        assertFalse(GuiAccess.canRunEspionage(Rank.MEMBER));
        assertTrue(GuiAccess.canJudgeTraitors(Rank.LEADER));
        assertFalse(GuiAccess.canJudgeTraitors(Rank.OFFICER));
        assertTrue(GuiAccess.canCommandArmy(true, false));
        assertTrue(GuiAccess.canCommandArmy(false, true));
        assertFalse(GuiAccess.canCommandArmy(false, false));
    }

    // ---------- SMALL: stale AMEND state cleared on anvil close ----------

    @Test
    void amendFlowStagesTakesAndClears() {
        AmendFlow flow = new AmendFlow();
        UUID id = UUID.randomUUID();
        assertFalse(flow.hasStaged(id));
        assertNull(flow.take(id));
        flow.stage(id, "wages");
        assertTrue(flow.hasStaged(id));
        assertEquals("wages", flow.staged(id));
        assertEquals("wages", flow.take(id), "take returns and consumes the staged article");
        assertFalse(flow.hasStaged(id));
        flow.stage(id, "war");
        flow.clear(id);
        assertFalse(flow.hasStaged(id), "clear drops a staged article (the ESC path)");
        assertNull(flow.take(id), "nothing staged means the next input starts fresh");
    }

    @Test
    void amendSplitCombinedMatchesTheOldInlineRule() {
        assertArrayEquals(new String[]{"wages", "pay rises for all"},
                AmendFlow.splitCombined("wages pay rises for all"));
        assertArrayEquals(new String[]{"wages", "pay rises"},
                AmendFlow.splitCombined("Wages pay rises"));
        assertNull(AmendFlow.splitCombined("wages"), "a bare article is stage 1, not a combined input");
        assertNull(AmendFlow.splitCombined("wages "));
        assertNull(AmendFlow.splitCombined(""));
        assertNull(AmendFlow.splitCombined(null));
    }

    @Test
    void amendAnvilUsesTheFlowAndCloseClearsIt() throws Exception {
        String menu = menu();
        String anvil = body(menu(), "private void handleAnvilClick");
        assertTrue(anvil.contains("amendFlow.take(player.getUniqueId())"),
                "the AMEND case consumes the staged article through the flow");
        assertTrue(anvil.contains("amendFlow.stage(player.getUniqueId(), article)"),
                "stage 1 stages through the flow");
        assertFalse(anvil.contains("amendArticles"), "the raw map is gone");
        assertTrue(menu.contains("public void onInventoryClose(InventoryCloseEvent event)"),
                "closing the anvil is handled");
        String closer = body(menu(), "public void onInventoryClose");
        assertTrue(closer.contains("amendFlow.clear(id)"),
                "the close handler clears the staged article");
        assertTrue(closer.contains("AnvilMode.AMEND"), "only AMEND anvils are affected");
    }

    // ---------- SMALL: PickMenu founding confirm + cancel ----------

    @Test
    void pickMenuCreatesOnlyFromTheFoundingConfirm() throws Exception {
        String pick = src("gui/PickMenu.java");
        assertTrue(pick.contains("TITLE_LIST, TITLE_CONFIRM, DOCTRINE_LIST"),
                "the wizard has a founding-confirm stage");
        int creations = pick.split("manager.createFaction\\(", -1).length - 1;
        assertEquals(1, creations, "createFaction is called exactly once in the wizard");
        assertTrue(pick.indexOf("manager.createFaction(") > pick.indexOf("case TITLE_CONFIRM"),
                "the single creation sits behind the confirm");
        int titleList = pick.indexOf("case TITLE_LIST");
        int titleConfirm = pick.indexOf("case TITLE_CONFIRM");
        assertTrue(pick.substring(titleList, titleConfirm).contains("openTitleConfirm"),
                "the title click stages the title and opens the confirm");
        assertTrue(pick.contains("Material.BARRIER") && pick.contains("cancelItem()"),
                "every stage carries the explicit cancel item");
    }

    // ---------- SMALL: signposts + nav on dead-end screens ----------

    @Test
    void signpostsAndDeadEndNavExist() throws Exception {
        String menu = menu();
        assertTrue(menu.contains("Invite-only"), "invite-only factions explain themselves");
        assertTrue(menu.contains("Officers manage claims"), "claims panel signposts for members");
        String titles = body(menu(), "private void openTitles");
        assertTrue(titles.contains("backItem(Panel.GOVERNMENT)") && titles.contains("closeItem()"),
                "the null-government titles screen has a way out");
        String tax = body(menu(), "private void openSetTax");
        assertTrue(tax.contains("backItem(Panel.TREASURY)") && tax.contains("closeItem()"),
                "the null-government tax screen has a way out");
    }
}

package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * v1.6.9 GUI-flow tail fix (GUI-flow RE-AUDIT 2026-11-29, Factions
 * NEW-1; Tyler's (A) ruling: fix the tail, then ship). One defect,
 * pre-existing (byte-identical in the 1.6.7 HEAD): route()'s
 * confirm:no opened the confirm's back panel with
 * new Holder(Panel.HUB) regardless of the panel actually opened, so
 * the landed panel's holder claimed to be the HUB and a subsequent
 * Back resolved backTarget(HUB) - wrong for every confirm back whose
 * own parent is not the HUB (the dispatch confirm's WAR_ORDERS,
 * whose parent is MILITARY, is the named case). Every panel opener
 * currently rebuilds its own holder, which masked the lie; the
 * cancel path now opens the back panel with a holder OF that panel,
 * the shape nav:infoback already used. The confirm backs in use
 * across all askConfirm sites were audited for this fix: WAR_ORDERS,
 * DIPLOMACY, DOCTRINES, TRADITIONS, POLITICS, TREASURY, MEMBERS,
 * CLAIMS, GOVERNMENT, HUB - all return through this one site, so the
 * one corrected line covers every one of them.
 */
class GuiFlow169Test {

    private String menu() throws Exception {
        java.nio.file.Path p = java.nio.file.Path.of(
                "src/main/java/com/argutus/factions/gui/FactionMenu.java");
        assertTrue(java.nio.file.Files.exists(p), "missing FactionMenu source");
        return java.nio.file.Files.readString(p);
    }

    private String body(String source, String marker) {
        int start = source.indexOf(marker);
        assertTrue(start >= 0, "marker must exist: " + marker);
        int end = source.indexOf("\n    private ", start + marker.length());
        assertTrue(end > start, "body must be isolable: " + marker);
        return source.substring(start, end);
    }

    private String confirmNoBlock(String menu) {
        String route = body(menu, "private void route(");
        int start = route.indexOf("action.equals(\"confirm:no\")");
        assertTrue(start >= 0, "the confirm:no route must exist");
        int end = route.indexOf("if (action.startsWith(\"panel:\")", start);
        assertTrue(end > start, "the confirm:no block must be isolable");
        return route.substring(start, end);
    }

    // ---------- The fix: the cancel path's holder IS the back panel ----------

    @Test
    void confirmCancelOpensTheBackPanelWithItsOwnHolder() throws Exception {
        String block = confirmNoBlock(menu());
        assertTrue(block.contains("Panel back = state == null ? Panel.HUB : state.back()"),
                "the cancel path resolves the back panel once (HUB only when no confirm was open)");
        assertTrue(block.contains("openPanel(player, back, new Holder(back))"),
                "the landed panel gets a holder OF that panel");
        assertFalse(block.contains("new Holder(Panel.HUB)"),
                "the HUB holder lie must not return");
    }

    @Test
    void noOpenPanelSitePairsAPanelWithAnotherPanelsHolder() throws Exception {
        // The invariant the defect broke, pinned at the exact old
        // expression: no site may open state.back() under a HUB holder.
        assertFalse(menu().contains("state.back(), new Holder(Panel.HUB)"),
                "a panel must never be opened under a different panel's holder");
    }

    @Test
    void infoBackIsTheTemplateTheCancelPathNowMatches() throws Exception {
        String route = body(menu(), "private void route(");
        int start = route.indexOf("action.equals(\"nav:infoback\")");
        assertTrue(start >= 0, "the nav:infoback route must exist");
        String block = route.substring(start, route.indexOf("if (action.equals(\"confirm:yes\")", start));
        assertTrue(block.contains("openPanel(player, back, new Holder(back))"),
                "nav:infoback already built the holder from its back panel - the shape confirm:no now shares");
    }

    // ---------- The named case: dispatch confirm -> War Orders -> Military ----------

    @Test
    void warOrdersCancelChainLandsBackOnMilitary() throws Exception {
        String menu = menu();
        // 1. The dispatch confirm's back panel is WAR_ORDERS.
        String dispatch = body(menu, "private void finishDispatch");
        assertTrue(dispatch.contains("Panel.WAR_ORDERS"),
                "the dispatch confirm returns to War Orders");
        // 2. Cancelling opens that back panel under Holder(WAR_ORDERS)
        //    (pinned by confirmCancelOpensTheBackPanelWithItsOwnHolder).
        // 3. WAR_ORDERS' own Back parent is MILITARY, so the Back click
        //    after a cancelled dispatch confirm lands on Military -
        //    before the fix the holder said HUB and Back went there.
        String back = body(menu, "private Panel backTarget");
        assertTrue(back.contains("case WAR_ORDERS, COUP_APPROACH -> Panel.MILITARY"), back);
    }

    // ---------- No collateral: the confirm path itself is unchanged ----------

    @Test
    void confirmYesStillRunsTheRunnable() throws Exception {
        String route = body(menu(), "private void route(");
        int start = route.indexOf("action.equals(\"confirm:yes\")");
        assertTrue(start >= 0, "the confirm:yes route must exist");
        String block = route.substring(start, route.indexOf("action.equals(\"confirm:no\")", start));
        assertTrue(block.contains("confirms.remove(player.getUniqueId())"),
                "confirm:yes consumes the stored state");
        assertTrue(block.contains("state.onConfirm().run()"),
                "confirm:yes still dispatches the confirmed action");
    }
}

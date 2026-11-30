package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * v1.6.5 mop-up guards (parity RE-AUDIT 2026-11-29, Factions part).
 * Source-wiring tests in the ParityFix164Test pattern, pinning the two
 * residuals the re-audit left open:
 *  V18-part - settlement terms + military dispatch text confirmations, and
 *             the GUI INDEMNITY anvil's in-panel confirm.
 *  N1       - member-detail military Demote must never be silently dropped:
 *             the military actions render on their own row at fixed slots.
 */
class ParityFix165Test {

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

    // ---------- V18 residual: settlement terms confirm in text ----------

    @Test
    void settlementTermsConfirmInTextBeforeApplying() throws Exception {
        String cmd = command();
        int start = cmd.indexOf("private void settlement(Player player, String[] args)");
        int end = cmd.indexOf("private void liftBlockadeSettlement");
        assertTrue(start >= 0 && end > start, "settlement() must exist before liftBlockadeSettlement");
        String body = cmd.substring(start, end);
        assertTrue(body.contains("confirmText(player, \"settlement:\""),
                "settlement() must gate term application behind confirmText");
        int confirmAt = body.indexOf("confirmText(player, \"settlement:\"");
        assertTrue(confirmAt < body.indexOf("liftBlockadeSettlement(player, f, args)"),
                "the confirm must precede the LIFT_BLOCKADE delegation");
        assertTrue(confirmAt < body.indexOf("applyReligiousSettlement"),
                "the confirm must precede any term application");
    }

    // ---------- V18 residual: military dispatch confirms in text ----------

    @Test
    void militaryDispatchConfirmsInTextBeforeDispatching() throws Exception {
        String cmd = command();
        int start = cmd.indexOf("case \"dispatch\" ->");
        int end = cmd.indexOf("case \"parties\" ->");
        assertTrue(start >= 0 && end > start, "the dispatch case must exist before the parties case");
        String body = cmd.substring(start, end);
        assertTrue(body.contains("confirmText(player, \"military:dispatch:\""),
                "text dispatch must gate behind confirmText like the GUI wizard's final step");
        assertTrue(body.indexOf("confirmText(player, \"military:dispatch:\"") < body.indexOf("rt.dispatch("),
                "the confirm must precede rt.dispatch");
    }

    // ---------- V18 residual: the INDEMNITY anvil confirms in-panel ----------

    @Test
    void indemnityAnvilConfirmsInPanel() throws Exception {
        String menu = menu();
        int start = menu.indexOf("case INDEMNITY -> {");
        int end = menu.indexOf("case DISPATCH_TARGET -> {", start);
        assertTrue(start >= 0 && end > start, "the INDEMNITY anvil case must exist");
        String body = menu.substring(start, end);
        assertTrue(body.contains("askConfirm("),
                "the indemnity form must confirm in-panel like its sibling settlement buttons");
        assertTrue(body.contains("act(player, \"settlement\", \"LIFT_BLOCKADE\", input)"),
                "the confirmed action must still dispatch LIFT_BLOCKADE with the typed amount");
        assertTrue(body.indexOf("askConfirm(") < body.indexOf("act(player, \"settlement\", \"LIFT_BLOCKADE\", input)"),
                "the dispatch must sit inside the confirm, not beside it");
    }

    // ---------- N1: military Demote can never be silently dropped ----------

    @Test
    void memberDetailMilitaryActionsHaveTheirOwnRow() throws Exception {
        String menu = menu();
        int start = menu.indexOf("private void openMemberDetail");
        int end = menu.indexOf("private void openPicker");
        assertTrue(start >= 0 && end > start, "openMemberDetail must exist before openPicker");
        String body = menu.substring(start, end);
        assertFalse(body.contains("slot < 17"),
                "the shared slot<17 guard that silently dropped Demote must never return");
        assertTrue(body.contains("open(player, h, 36"),
                "the panel must be 36 slots so the military row fits");
        assertTrue(body.contains("inv.setItem(19, item(Material.IRON_SWORD"),
                "Commend must render at its fixed slot 19");
        assertTrue(body.contains("inv.setItem(20, item(Material.GOLDEN_HELMET"),
                "Approve Promotion must render at its fixed slot 20");
        assertTrue(body.contains("inv.setItem(21, item(Material.WOODEN_SWORD"),
                "Demote must render at its fixed slot 21, unconditionally for a soldier target");
        assertTrue(body.contains("inv.setItem(27, backItem(Panel.MEMBERS))"),
                "back moves to slot 27 in the 36-slot layout");
        assertTrue(body.contains("inv.setItem(35, closeItem())"),
                "close moves to slot 35 in the 36-slot layout");
    }
}

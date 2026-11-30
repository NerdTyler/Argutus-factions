package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * v1.6.7 full-audit fix guards (parity FULL audit 2026-11-29, Factions
 * part). Source-wiring tests in the ParityFix166Test pattern, pinning
 * the three SMALL findings of the full sweep - all NEW, all in the
 * text leg's input fidelity:
 *  FA-NEW-1 - text "military post patrol" truncated a multi-word
 *         route to its first token while the GUI anvil recorded it
 *         whole; text now joins args[3..] for patrol (garrison keeps
 *         its single claim-key token).
 *  FA-NEW-2 - player-name completion offered online players only at
 *         member-name positions whose handlers accept OFFLINE
 *         members; those positions now complete the sender's own
 *         faction member set (invite stays online-only by design).
 *  FA-NEW-3 - a bare /f desc silently cleared the description while
 *         the GUI anvil refused empty input; bare desc is now a
 *         usage refusal and "clear" is an explicit token on both legs.
 */
class ParityFix167Test {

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

    private String descBody() throws Exception {
        String cmd = command();
        int start = cmd.indexOf("private void desc(Player player");
        assertTrue(start >= 0, "desc() must exist");
        int end = cmd.indexOf("\n    private ", start + 10);
        assertTrue(end > start, "desc() body must be isolable");
        return cmd.substring(start, end);
    }

    // ---------- FA-NEW-1: patrol route joins the remainder ----------

    @Test
    void postPatrolJoinsTheWholeRoute() throws Exception {
        String cmd = command();
        int start = cmd.indexOf("case \"post\" ->");
        assertTrue(start >= 0, "the military post case must exist");
        String post = cmd.substring(start, cmd.indexOf("case \"unpost\"", start));
        assertTrue(post.contains("copyOfRange(args, 3, args.length)"),
                "patrol must join args[3..] - the whole route, as the GUI anvil records it");
        assertTrue(post.contains("String.join(\" \", java.util.Arrays.copyOfRange(args, 3, args.length))"),
                "the patrol target is the joined remainder, not a single token");
    }

    @Test
    void postGarrisonKeepsItsSingleClaimKeyToken() throws Exception {
        String cmd = command();
        int start = cmd.indexOf("case \"post\" ->");
        String post = cmd.substring(start, cmd.indexOf("case \"unpost\"", start));
        assertTrue(post.contains("kind.equals(\"GARRISON\") ? args[3]"),
                "garrison keeps args[3] alone - a claim key is single-token by construction");
    }

    // ---------- FA-NEW-2: member-name completion covers offline members ----------

    @Test
    void memberCompleterIteratesTheFullMemberSet() throws Exception {
        String cmd = command();
        int start = cmd.indexOf("private void completeMemberNames(");
        assertTrue(start >= 0, "the member-name completer must exist");
        String helper = cmd.substring(start, cmd.indexOf("\n    }", start));
        assertTrue(helper.contains("f.members().keySet()"),
                "member completion iterates the sender's own faction members - offline included");
        assertTrue(helper.contains("FactionManager.nameOf(id)"),
                "member names resolve through the same nameOf the GUI panels use");
    }

    @Test
    void memberPositionsCompleteMembersNotOnlinePlayers() throws Exception {
        String tab = completer();
        int branch = tab.indexOf("List.of(\"kick\", \"promote\", \"demote\", \"elect\", \"deputy\", \"exile\", \"pardon\")");
        assertTrue(branch >= 0, "the member-verb completion branch must exist");
        String slice = tab.substring(branch, tab.indexOf("}", tab.indexOf("completeMemberNames", branch)));
        assertTrue(slice.contains("completeMemberNames"),
                "kick/promote/demote/elect/deputy/exile/pardon complete the member set");
        assertFalse(tab.substring(branch, branch + 120).contains("\"invite\""),
                "invite must NOT ride the member branch - it is not a member position");
    }

    @Test
    void inviteStaysOnlineOnly() throws Exception {
        String tab = completer();
        int branch = tab.indexOf("args[0].equalsIgnoreCase(\"invite\")");
        assertTrue(branch >= 0, "the invite completion branch must exist");
        String slice = tab.substring(branch, tab.indexOf("completeMemberNames", branch));
        assertTrue(slice.contains("completeOnlinePlayers"),
                "invite keeps online-player completion - its handler requires a live player");
    }

    @Test
    void heirPlantAndMilitaryPositionsCompleteMembers() throws Exception {
        String tab = completer();
        int heir = tab.indexOf("args[0].equalsIgnoreCase(\"heir\")");
        assertTrue(heir >= 0, "the heir completion branch must exist");
        assertTrue(tab.substring(heir, tab.indexOf("}", tab.indexOf("completeMemberNames", heir)))
                        .contains("completeMemberNames"),
                "heir completes the member set (its handler matches by name over f.members())");
        int plant = tab.indexOf("args[1].equalsIgnoreCase(\"plant\")");
        assertTrue(plant >= 0, "the spy plant completion branch must exist");
        assertTrue(tab.substring(plant, tab.indexOf("}", tab.indexOf("completeMemberNames", plant)))
                        .contains("completeMemberNames"),
                "spy plant completes the member set (plantInfiltrator resolves over all members)");
        int mil = tab.indexOf("List.of(\"commend\", \"approve\", \"demote\")");
        assertTrue(mil >= 0, "the military commend/approve/demote completion branch must exist");
        assertTrue(tab.substring(mil, tab.indexOf("}", tab.indexOf("completeMemberNames", mil)))
                        .contains("completeMemberNames"),
                "military commend/approve/demote complete members (handlers use getOfflinePlayer)");
    }

    // ---------- FA-NEW-3: bare desc refuses; "clear" is the explicit token ----------

    @Test
    void bareDescIsAUsageRefusalBeforeAnyWrite() throws Exception {
        String body = descBody();
        int guard = body.indexOf("args.length < 2");
        assertTrue(guard >= 0, "desc() must refuse a bare invocation");
        int write = body.indexOf("f.setDescription(String.join");
        assertTrue(write > guard, "the usage refusal must precede the description write");
        assertTrue(body.substring(guard, write).contains("Usage: /f desc"),
                "the refusal is a usage line naming the set and clear forms");
    }

    @Test
    void descClearTokenClearsDeliberately() throws Exception {
        String body = descBody();
        assertTrue(body.contains("args[1].equalsIgnoreCase(\"clear\")"),
                "the single token 'clear' is the explicit clear on the text leg");
        assertTrue(body.contains("f.setDescription(\"\")"),
                "the clear branch empties the description deliberately");
        assertTrue(body.contains("Description cleared."),
                "the clear branch reports the clear instead of claiming a set");
    }

    @Test
    void descClearIsNamedInHelpCompletionAndGuiLore() throws Exception {
        String cmd = command();
        assertTrue(cmd.contains("/f desc <text>|clear"),
                "help names the clear token beside the set form");
        String tab = completer();
        int branch = tab.indexOf("args[0].equalsIgnoreCase(\"desc\")");
        assertTrue(branch >= 0, "desc must complete its clear token");
        assertTrue(tab.substring(branch, branch + 200).contains("\"clear\""),
                "the desc completion offers 'clear'");
        String menu = src("gui/FactionMenu.java");
        assertTrue(menu.contains("Type &fclear &7in the anvil to remove it."),
                "the GUI Set Description button discloses the anvil 'clear' token");
    }
}

package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * §10 parity mop-up guards (quest-train audit 2026-11-30, Factions
 * SMALL-7 / SMALL-8). Source-wiring tests in the ParityFix166Test
 * pattern, pinning the discoverability legs the quest family shipped
 * without in 1.6.12:
 *  SMALL-7 - /f quest appeared in neither /f help nor tab completion;
 *         help now carries the quest line and the completer covers the
 *         quest subcommands, the F1-F5 families, and the sender's OWN
 *         faction posting ids at the cancel position. The same pass
 *         completes the other two dispatched-but-uncompleted §U
 *         subcommands (link, invasion) and stops offering "admin" to
 *         senders the admin leg would refuse.
 *  SMALL-8 - the F-1 SPEC notes never named that NPC-faction quest
 *         posting does not exist on the Factions side; the notes now
 *         say the Factions side ships leader/officer posting only.
 */
class ParityMopup1612Test {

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

    private String helpBody() throws Exception {
        String cmd = command();
        int start = cmd.indexOf("private void help(Player player)");
        assertTrue(start >= 0, "help() must exist");
        int end = cmd.indexOf("\n    private ", start + 10);
        assertTrue(end > start, "help() body must be isolable");
        return cmd.substring(start, end);
    }

    // ---------- SMALL-7a: help carries the quest family ----------

    @Test
    void helpCarriesTheQuestLine() throws Exception {
        String help = helpBody();
        assertTrue(help.contains("/f quest post <F1|F2|F3|F4|F5> <reward>"),
                "/f help must show the quest post form");
        assertTrue(help.contains("/f quest cancel <id>"),
                "/f help must show the quest cancel form");
        assertTrue(help.contains("quest postings (decrees)"),
                "/f help must name the quest postings surface");
    }

    @Test
    void helpConfirmationsNameQuestPostAndCancel() throws Exception {
        assertTrue(helpBody().contains("quest post/cancel"),
                "quest post/cancel use the confirm arm - the confirmations line must say so");
    }

    // ---------- SMALL-7b: top-level completion covers the §U surface ----------

    @Test
    void topLevelCompletionOffersQuestLinkInvasion() throws Exception {
        String comp = completer();
        int warBranch = comp.indexOf("args.length >= 3");
        assertTrue(warBranch > 0, "completer structure must be isolable");
        String topLevel = comp.substring(0, warBranch);
        assertTrue(topLevel.contains("\"quest\""), "top-level completion must offer quest");
        assertTrue(topLevel.contains("\"link\""), "top-level completion must offer link");
        assertTrue(topLevel.contains("\"invasion\""), "top-level completion must offer invasion");
    }

    @Test
    void adminCompletionIsPermissionFiltered() throws Exception {
        assertTrue(completer().contains("s.equals(\"admin\") && !sender.hasPermission(\"argutusfactions.admin\")"),
                "admin must be offered only to senders holding argutusfactions.admin");
    }

    // ---------- SMALL-7c: quest argument completion ----------

    @Test
    void questSubcommandsComplete() throws Exception {
        String comp = completer();
        assertTrue(comp.contains("args[0].equalsIgnoreCase(\"quest\")"),
                "the completer must carry a quest branch");
        assertTrue(comp.contains("List.of(\"list\", \"post\", \"cancel\")"),
                "quest must complete list/post/cancel");
    }

    @Test
    void questPostCompletesTheFamilies() throws Exception {
        assertTrue(completer().contains("com.argutus.factions.logic.QuestLogic.Family.values()"),
                "quest post must complete the F1-F5 family tokens from the enum");
    }

    @Test
    void questCancelCompletionIsScopedToTheSendersOwnFaction() throws Exception {
        String cmd = command();
        assertTrue(cmd.contains("completeQuestPostingIds(out, questSender, args[2])"),
                "quest cancel must route through the own-faction id completer");
        int start = cmd.indexOf("private void completeQuestPostingIds");
        assertTrue(start >= 0, "completeQuestPostingIds must exist");
        String helper = cmd.substring(start, cmd.indexOf("\n    private ", start + 10));
        assertTrue(helper.contains("Faction f = own(player);"),
                "the id completer must resolve the SENDER's faction");
        assertTrue(helper.contains("hook.contractsOf(f.id())"),
                "the id completer must read only that faction's contracts");
        assertTrue(helper.contains("QuestLogic.isQuestDescription"),
                "the id completer must offer quest postings only, not every contract");
        assertTrue(helper.contains("substring(0, 8)"),
                "ids are offered in the 8-char display form /f quest list prints");
    }

    @Test
    void linkAndInvasionComplete() throws Exception {
        String comp = completer();
        assertTrue(comp.contains("List.of(\"enter\", \"decline\", \"status\", \"reconsider\")"),
                "link must complete its subcommands");
        assertTrue(comp.contains("args[1].equalsIgnoreCase(\"declare\")"),
                "invasion declare positions must complete (faction name, town|cluster)");
    }

    // ---------- SMALL-8: the SPEC names the absence ----------

    @Test
    void specNamesTheNpcPostingAbsence() throws Exception {
        java.nio.file.Path dir = java.nio.file.Path.of("").toAbsolutePath();
        java.nio.file.Path spec = null;
        for (int i = 0; i < 5 && dir != null; i++) {
            java.nio.file.Path candidate = dir.resolve("SPEC.md");
            if (java.nio.file.Files.exists(candidate)
                    && java.nio.file.Files.readString(candidate).contains("ArgutusFactions")) {
                spec = candidate;
                break;
            }
            dir = dir.getParent();
        }
        assertTrue(spec != null, "SPEC.md must be findable from the build tree");
        String text = java.nio.file.Files.readString(spec);
        assertTrue(text.contains("NPC-faction posting — named absence (questtrain SMALL-8)"),
                "the F-1 notes must carry the SMALL-8 naming");
        assertTrue(text.contains("leader/officer posting only"),
                "the notes must say the Factions side ships leader/officer posting only");
        assertTrue(text.contains("Directors post city quests through the NPCs pass"),
                "the notes must name where NPC-faction posting lives (the NPCs pass, IA-3)");
    }
}

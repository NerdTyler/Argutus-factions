package com.argutus.factions.logic;

import com.argutus.factions.model.Rank;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** F-1 (1.6.12) pins: IA-3 authority/caps, posting-flow order, F1 war gate. */
class QuestLogicTest {

    private static final String[] GOVS = {"monarchy", "republic", "theocracy", "oligarchy", "warband",
            "collective", "fascist", "junta", "anarchist", "feudal", "technocracy"};

    @Test void descriptionIsTheExactMachineKey() {
        assertEquals("Quest: F1 — Argutus", QuestLogic.description(QuestLogic.Family.F1, "Argutus"));
        assertEquals("Quest: F5 — Argutus", QuestLogic.description(QuestLogic.Family.F5, "Argutus"));
        assertTrue(QuestLogic.isQuestDescription("Quest: F2 — X"));
        assertFalse(QuestLogic.isQuestDescription("Director materials for X"));
    }

    @Test void leaderPostsAnyFamilyUpToCapInEveryGovernment() {
        for (String gov : GOVS) {
            assertEquals(QuestLogic.PostVerdict.OK, QuestLogic.checkPost(
                    Rank.LEADER, gov, false, QuestLogic.Family.F2, 1000, false, 1000, 2), gov);
            assertEquals(QuestLogic.PostVerdict.OVER_CAP, QuestLogic.checkPost(
                    Rank.LEADER, gov, false, QuestLogic.Family.F2, 1000.01, false, 1000, 2), gov);
            assertEquals(1000.0, QuestLogic.capFor(Rank.LEADER, gov, false, 1000, 2), gov);
        }
    }

    @Test void officerSpendTableOnlyTechnocracyCouncilGrants() {
        for (String gov : GOVS) {
            boolean expected = "technocracy".equals(gov);
            assertEquals(expected, QuestLogic.officerSpendGranted(gov, true), gov + " council");
            assertFalse(QuestLogic.officerSpendGranted(gov, false), gov + " non-council");
        }
        assertFalse(QuestLogic.officerSpendGranted("unknown-gov", true));
        assertFalse(QuestLogic.officerSpendGranted(null, true));
    }

    @Test void officerCapIsHalfAndOnlyWhereGranted() {
        assertEquals(500.0, QuestLogic.capFor(Rank.OFFICER, "technocracy", true, 1000, 2));
        assertEquals(QuestLogic.PostVerdict.OK, QuestLogic.checkPost(
                Rank.OFFICER, "technocracy", true, QuestLogic.Family.F3, 500, false, 1000, 2));
        assertEquals(QuestLogic.PostVerdict.OVER_CAP, QuestLogic.checkPost(
                Rank.OFFICER, "technocracy", true, QuestLogic.Family.F3, 501, false, 1000, 2));
        for (String gov : GOVS) {
            if ("technocracy".equals(gov)) continue;
            assertEquals(0.0, QuestLogic.capFor(Rank.OFFICER, gov, true, 1000, 2), gov);
            assertEquals(QuestLogic.PostVerdict.OFFICER_NO_SPEND_RIGHT, QuestLogic.checkPost(
                    Rank.OFFICER, gov, true, QuestLogic.Family.F3, 10, false, 1000, 2), gov);
        }
        assertEquals(QuestLogic.PostVerdict.OFFICER_NO_SPEND_RIGHT, QuestLogic.checkPost(
                Rank.OFFICER, "technocracy", false, QuestLogic.Family.F3, 10, false, 1000, 2));
    }

    @Test void membersAndRecruitsNeverPost() {
        for (Rank r : new Rank[]{Rank.MEMBER, Rank.RECRUIT}) {
            assertEquals(QuestLogic.PostVerdict.RANK_TOO_LOW, QuestLogic.checkPost(
                    r, "technocracy", true, QuestLogic.Family.F2, 10, false, 1000, 2));
            assertEquals(0.0, QuestLogic.capFor(r, "technocracy", true, 1000, 2));
        }
        assertEquals(QuestLogic.PostVerdict.NOT_IN_FACTION, QuestLogic.checkPost(
                null, "monarchy", false, QuestLogic.Family.F2, 10, false, 1000, 2));
        assertEquals(QuestLogic.PostVerdict.REWARD_INVALID, QuestLogic.checkPost(
                Rank.LEADER, "monarchy", false, QuestLogic.Family.F2, 0, false, 1000, 2));
    }

    @Test void f1WarGate() {
        assertEquals(QuestLogic.PostVerdict.WAR_GATE, QuestLogic.checkPost(
                Rank.LEADER, "monarchy", false, QuestLogic.Family.F1, 100, false, 1000, 2));
        assertEquals(QuestLogic.PostVerdict.OK, QuestLogic.checkPost(
                Rank.LEADER, "monarchy", false, QuestLogic.Family.F1, 100, true, 1000, 2));
        // other families are not war-gated
        assertEquals(QuestLogic.PostVerdict.OK, QuestLogic.checkPost(
                Rank.LEADER, "monarchy", false, QuestLogic.Family.F4, 100, false, 1000, 2));
    }

    @Test void flowOrderMmoAbsentFailsClosedBeforeEscrow() {
        assertEquals(QuestLogic.FlowStep.REFUSE_MMO_ABSENT,
                QuestLogic.decideFlow(true, false, true, true, true, true));
        assertEquals(QuestLogic.FlowStep.REFUSE_BUDGET,
                QuestLogic.decideFlow(true, true, true, true, false, true));
        assertEquals(QuestLogic.FlowStep.REFUSE_FAMILY_UNKNOWN,
                QuestLogic.decideFlow(true, true, true, false, true, true));
        assertEquals(QuestLogic.FlowStep.REFUSE_COMPANIES_ABSENT,
                QuestLogic.decideFlow(true, true, false, true, true, true));
        assertEquals(QuestLogic.FlowStep.REFUSE_TREASURY,
                QuestLogic.decideFlow(true, true, true, true, true, false));
        assertEquals(QuestLogic.FlowStep.REFUSE_DISABLED,
                QuestLogic.decideFlow(false, true, true, true, true, true));
        assertEquals(QuestLogic.FlowStep.PROCEED,
                QuestLogic.decideFlow(true, true, true, true, true, true));
    }

    @Test void registerFalseCancelsAndRefunds() {
        assertEquals(QuestLogic.AfterPost.KEEP, QuestLogic.afterPost(true, true));
        assertEquals(QuestLogic.AfterPost.CANCEL_AND_REFUND, QuestLogic.afterPost(true, false));
        assertEquals(QuestLogic.AfterPost.CANCEL_AND_REFUND, QuestLogic.afterPost(false, true));
        assertEquals(QuestLogic.AfterPost.CANCEL_AND_REFUND, QuestLogic.afterPost(false, false));
    }

    @Test void chunkSetAndClaimKeyCentre() {
        assertEquals(9, QuestLogic.chunkSet(5, -2, 1).size());
        assertEquals(1, QuestLogic.chunkSet(5, -2, 0).size());
        assertEquals(25, QuestLogic.chunkSet(0, 0, 2).size());
        assertTrue(QuestLogic.chunkSet(5, -2, 1).contains("4,-3"));
        int[] c = QuestLogic.claimKeyCentre("world:3:-2");
        assertNotNull(c); assertEquals(56, c[0]); assertEquals(-24, c[1]);
        assertEquals("world", QuestLogic.claimKeyWorld("world:3:-2"));
        assertNull(QuestLogic.claimKeyCentre("the north field"));
        assertNull(QuestLogic.claimKeyCentre(null));
    }

    @Test void familyTokens() {
        assertEquals(QuestLogic.Family.F1, QuestLogic.Family.fromToken("f1"));
        assertEquals(QuestLogic.Family.F2, QuestLogic.Family.fromToken("scout"));
        assertEquals(QuestLogic.Family.F5, QuestLogic.Family.fromToken("road"));
        assertNull(QuestLogic.Family.fromToken("F9"));
        assertNull(QuestLogic.Family.fromToken(null));
    }
}

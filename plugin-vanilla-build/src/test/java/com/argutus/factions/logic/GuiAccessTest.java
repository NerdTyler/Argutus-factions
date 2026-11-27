package com.argutus.factions.logic;

import com.argutus.factions.model.Rank;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GuiAccessTest {

    @Test
    void leaderOnlyGates() {
        assertTrue(GuiAccess.isLeader(Rank.LEADER));
        assertFalse(GuiAccess.isLeader(Rank.OFFICER));
        assertFalse(GuiAccess.isLeader(null));
        assertTrue(GuiAccess.canChangeRanks(Rank.LEADER));
        assertFalse(GuiAccess.canChangeRanks(Rank.OFFICER));
        assertTrue(GuiAccess.canDiplomacy(Rank.LEADER));
        assertFalse(GuiAccess.canDiplomacy(Rank.MEMBER));
    }

    @Test
    void officerGates() {
        assertTrue(GuiAccess.canManageClaims(Rank.OFFICER));
        assertTrue(GuiAccess.canManageClaims(Rank.LEADER));
        assertFalse(GuiAccess.canManageClaims(Rank.MEMBER));
        assertFalse(GuiAccess.canManageClaims(null));
        assertTrue(GuiAccess.canRunWatch(Rank.OFFICER));
        assertFalse(GuiAccess.canRunWatch(Rank.RECRUIT));
        assertTrue(GuiAccess.canEditDescription(Rank.OFFICER));
        assertFalse(GuiAccess.canEditDescription(Rank.RECRUIT));
    }

    @Test
    void inviteUsesTheGovernmentRank() {
        assertTrue(GuiAccess.canInvite(Rank.OFFICER, Rank.OFFICER));
        assertFalse(GuiAccess.canInvite(Rank.MEMBER, Rank.OFFICER));
        // Anarchist-style: anyone may invite when the government says Recruit.
        assertTrue(GuiAccess.canInvite(Rank.RECRUIT, Rank.RECRUIT));
        assertFalse(GuiAccess.canInvite(null, Rank.OFFICER));
    }

    @Test
    void kickGateDiffersForVoteKickGovernments() {
        assertTrue(GuiAccess.canKick(Rank.OFFICER, false));
        assertFalse(GuiAccess.canKick(Rank.MEMBER, false));
        assertTrue(GuiAccess.canKick(Rank.MEMBER, true));
        assertFalse(GuiAccess.canKick(null, true));
    }

    @Test
    void govActionsMapToTheirGovernments() {
        assertTrue(GuiAccess.govActionVisible(GuiAccess.GovAction.ELECT, "republic"));
        assertFalse(GuiAccess.govActionVisible(GuiAccess.GovAction.ELECT, "monarchy"));
        assertTrue(GuiAccess.govActionVisible(GuiAccess.GovAction.CHALLENGE, "warband"));
        assertTrue(GuiAccess.govActionVisible(GuiAccess.GovAction.CROWN, "monarchy"));
        assertTrue(GuiAccess.govActionVisible(GuiAccess.GovAction.DEPUTY, "fascist"));
        assertTrue(GuiAccess.govActionVisible(GuiAccess.GovAction.RITE, "theocracy"));
        assertTrue(GuiAccess.govActionVisible(GuiAccess.GovAction.SECEDE, "feudal"));
        assertTrue(GuiAccess.govActionVisible(GuiAccess.GovAction.BOARD, "oligarchy"));
        assertTrue(GuiAccess.govActionVisible(GuiAccess.GovAction.COUNCIL, "technocracy"));
        assertFalse(GuiAccess.govActionVisible(GuiAccess.GovAction.BOARD, null));
        assertFalse(GuiAccess.govActionVisible(null, "republic"));
    }
}

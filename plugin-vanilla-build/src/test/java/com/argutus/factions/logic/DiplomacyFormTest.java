package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DiplomacyFormTest {
    @Test void formParsing() {
        assertEquals(DiplomacyForm.Form.INSTANT, DiplomacyForm.parse("instant"));
        assertEquals(DiplomacyForm.Form.LETTER, DiplomacyForm.parse("letter"));
        assertEquals(DiplomacyForm.Form.LETTER, DiplomacyForm.parse("BY-LETTER"));
        assertNull(DiplomacyForm.parse("pigeon"));
        assertNull(DiplomacyForm.parse(null));
    }

    @Test void r61PouchIsGuaranteedAndWarns() {
        assertTrue(DiplomacyForm.guaranteedChannel("DIPLOMATIC_POUCH"));
        assertTrue(DiplomacyForm.guaranteedChannel("pouch"));
        assertFalse(DiplomacyForm.guaranteedChannel("NPC_COURIER"));
        assertFalse(DiplomacyForm.guaranteedChannel("PLAYER_CARRIER"));
        assertFalse(DiplomacyForm.guaranteedChannel("CONTRACT_COURIER"));
        assertTrue(DiplomacyForm.r61Warning("DIPLOMATIC_POUCH").contains("ZERO"));
        assertEquals("", DiplomacyForm.r61Warning("NPC_COURIER"));
    }

    @Test void channelNormalization() {
        assertEquals("DIPLOMATIC_POUCH", DiplomacyForm.channelFor("diplomatic-pouch"));
        assertEquals("NPC_COURIER", DiplomacyForm.channelFor("npc_courier"));
        assertNull(DiplomacyForm.channelFor("teleport"));
    }
}

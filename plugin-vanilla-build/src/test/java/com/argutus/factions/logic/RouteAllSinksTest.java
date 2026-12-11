package com.argutus.factions.logic;

import com.argutus.factions.model.Faction;
import com.argutus.factions.unitary.SharedRecord;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 1.6.19 route all sinks: realm fund additive, conserved, old records clean. */
class RouteAllSinksTest {

    @Test
    void realmFundCreditsAccumulateAndIgnoreNonPositive() {
        Faction f = new Faction(UUID.randomUUID(), "Realm", "monarchy", "Kingdom",
                UUID.randomUUID(), 1L);
        assertEquals(0, f.realmFund(), 1e-9);
        f.creditRealmFund(25);   // Watch day
        f.creditRealmFund(500);  // government change
        f.creditRealmFund(0);
        f.creditRealmFund(-10);
        assertEquals(525, f.realmFund(), 1e-9);
    }

    @Test
    void upkeepDebitEqualsRealmFundCredit() {
        Faction f = new Faction(UUID.randomUUID(), "Realm", "monarchy", "Kingdom",
                UUID.randomUUID(), 1L);
        f.treasury().deposit(1000);
        double upkeep = UpkeepMath.dailyUpkeep(20, 0, 20, 2, 40, 5, 10);
        org.junit.jupiter.api.Assertions.assertTrue(f.treasury().withdraw(upkeep));
        f.creditRealmFund(upkeep);
        assertEquals(1000, f.treasury().balance() + f.realmFund(), 1e-9);
    }

    @Test
    void sharedRecordRoundTripsRealmFund() {
        SharedRecord r = new SharedRecord(UUID.randomUUID());
        r.treasury = 700;
        r.realmFund = 123.45;
        SharedRecord back = SharedRecord.decode(r.encode());
        assertEquals(700, back.treasury, 1e-9);
        assertEquals(123.45, back.realmFund, 1e-9);
    }

    @Test
    void oldSharedRecordLoadsWithZeroRealmFund() {
        SharedRecord r = new SharedRecord(UUID.randomUUID());
        Map<String, String> fields = r.encode();
        fields.remove("realm-fund");
        assertEquals(0, SharedRecord.decode(fields).realmFund, 1e-9);
    }
}

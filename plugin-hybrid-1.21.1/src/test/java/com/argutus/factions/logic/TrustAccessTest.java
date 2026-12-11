package com.argutus.factions.logic;

import com.argutus.factions.model.Faction;
import com.argutus.factions.model.Rank;
import com.argutus.factions.unitary.SharedRecord;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TRUST (v1.6.16, Tyler's order 2026-12-09): faction-level trust grants an
 * outsider build/open access to the faction's claims — and nothing else.
 * Covers the pure access rule, grant validation, idempotence, the scope
 * pin (no PvP / no faction rights), the empty old-data default, the
 * unitary shared-record round-trip (trust syncs beside the roster), and
 * the store / listener / command / GUI wiring.
 */
class TrustAccessTest {

    private static final UUID OWNER_MEMBER = UUID.randomUUID();
    private static final UUID OUTSIDER = UUID.randomUUID();
    private static final UUID ENEMY_MEMBER = UUID.randomUUID();

    private static Faction faction() {
        return new Faction(UUID.randomUUID(), "Resurection", "monarchy", "Kingdom", OWNER_MEMBER, 1_000L);
    }

    // ---- the access rule (ProtectionListener.canBuild delegates here) ----

    @Test
    void trustedOutsiderCanBuildAndOpen() {
        Set<UUID> trusted = new LinkedHashSet<>(Set.of(OUTSIDER));
        assertTrue(TrustAccess.canAccess(trusted, OUTSIDER, false));
        assertTrue(TrustAccess.isTrusted(trusted, OUTSIDER));
    }

    @Test
    void untrustedOutsiderCannotAccess() {
        Set<UUID> trusted = new LinkedHashSet<>(Set.of(OUTSIDER));
        assertFalse(TrustAccess.canAccess(trusted, UUID.randomUUID(), false));
        assertFalse(TrustAccess.canAccess(new LinkedHashSet<>(), OUTSIDER, false));
        assertFalse(TrustAccess.canAccess(null, OUTSIDER, false));
        assertFalse(TrustAccess.canAccess(trusted, null, false));
    }

    @Test
    void memberAccessUnaffectedByTrustSet() {
        // Members get in on membership alone — empty trust set, and even a
        // trust set that (redundantly) contains them, changes nothing.
        assertTrue(TrustAccess.canAccess(new LinkedHashSet<>(), OWNER_MEMBER, true));
        assertTrue(TrustAccess.canAccess(Set.of(OWNER_MEMBER), OWNER_MEMBER, true));
        assertFalse(TrustAccess.isTrusted(new LinkedHashSet<>(), OWNER_MEMBER));
    }

    @Test
    void trustedEnemyFactionMemberStillGetsAccess() {
        // The whole point (Josh trusting Tyler): the rule never consults the
        // visitor's faction or its relation to the owner — membership in an
        // ENEMY faction is modelled here as simply "not a member of owner".
        Set<UUID> trusted = new LinkedHashSet<>(Set.of(ENEMY_MEMBER));
        assertTrue(TrustAccess.canAccess(trusted, ENEMY_MEMBER, false));
    }

    // ---- scope pin: trust is access ONLY ----

    @Test
    void trustGrantsNoPvpExemptionAndNoFactionRights() {
        assertFalse(TrustAccess.grantsPvpExemption(),
                "claim PvP must keep reading relations only - trust never exempts");
        assertFalse(TrustAccess.grantsFactionRights(),
                "trust must never confer rank/treasury/claim/management rights");
    }

    @Test
    void trustedPlayerHasNoRankAndIsNotAMember() {
        Faction f = faction();
        f.trustedPlayers().add(OUTSIDER);
        assertTrue(f.trusts(OUTSIDER));
        assertNull(f.rankOf(OUTSIDER), "a trusted outsider holds no rank");
        assertFalse(f.members().containsKey(OUTSIDER), "a trusted outsider is not a member");
        assertEquals(0, f.memberCount());
    }

    // ---- grant validation (the /f trust checks) ----

    @Test
    void grantValidationRejectsSelfMemberAndDuplicate() {
        Faction f = faction();
        f.members().put(OWNER_MEMBER, new Faction.MemberData(Rank.LEADER, 1_000L));
        assertEquals(TrustAccess.GrantCheck.SELF,
                TrustAccess.checkGrant(f.trustedPlayers(), OWNER_MEMBER, OWNER_MEMBER, true));
        UUID member = UUID.randomUUID();
        assertEquals(TrustAccess.GrantCheck.ALREADY_MEMBER,
                TrustAccess.checkGrant(f.trustedPlayers(), OWNER_MEMBER, member, true));
        f.trustedPlayers().add(OUTSIDER);
        assertEquals(TrustAccess.GrantCheck.ALREADY_TRUSTED,
                TrustAccess.checkGrant(f.trustedPlayers(), OWNER_MEMBER, OUTSIDER, false));
        assertEquals(TrustAccess.GrantCheck.OK,
                TrustAccess.checkGrant(f.trustedPlayers(), OWNER_MEMBER, UUID.randomUUID(), false));
    }

    @Test
    void grantAndRevokeAreIdempotent() {
        Set<UUID> trusted = new LinkedHashSet<>();
        assertTrue(TrustAccess.grant(trusted, OUTSIDER));
        assertFalse(TrustAccess.grant(trusted, OUTSIDER), "re-grant is a no-op");
        assertEquals(1, trusted.size());
        assertTrue(TrustAccess.revoke(trusted, OUTSIDER));
        assertFalse(TrustAccess.revoke(trusted, OUTSIDER), "re-revoke is a no-op");
        assertTrue(trusted.isEmpty());
        assertFalse(TrustAccess.grant(null, OUTSIDER));
        assertFalse(TrustAccess.revoke(trusted, null));
    }

    // ---- defaults: old data has no trust ----

    @Test
    void newFactionTrustsNobodyByDefault() {
        Faction f = faction();
        assertTrue(f.trustedPlayers().isEmpty());
        assertFalse(f.trusts(OUTSIDER));
    }

    @Test
    void sharedRecordWithoutTrustKeysDecodesEmpty() {
        // A pre-1.6.16 shared record carries no trusted.* keys at all.
        SharedRecord old = new SharedRecord(UUID.randomUUID());
        old.name = "Resurection";
        Map<String, String> encoded = old.encode();
        assertTrue(encoded.keySet().stream().noneMatch(k -> k.startsWith("trusted.")));
        SharedRecord decoded = SharedRecord.decode(encoded);
        assertTrue(decoded.trusted.isEmpty(), "absent trust keys must default to an empty set");
    }

    // ---- unitary sync: trust rides the shared record beside the roster ----

    @Test
    void sharedRecordRoundTripsTrustSet() {
        SharedRecord r = new SharedRecord(UUID.randomUUID());
        r.trusted.add(OUTSIDER);
        r.trusted.add(ENEMY_MEMBER);
        SharedRecord decoded = SharedRecord.decode(r.encode());
        assertEquals(Set.of(OUTSIDER, ENEMY_MEMBER), decoded.trusted);
    }

    @Test
    void unitaryWiringCarriesTrustBothWays() throws Exception {
        String svc = Files.readString(Path.of(
                "src/main/java/com/argutus/factions/unitary/UnitaryService.java"));
        assertTrue(svc.contains("r.trusted.addAll(f.trustedPlayers())"),
                "snapshot must project the live trust set into the shared record");
        assertTrue(svc.contains("f.trustedPlayers().addAll(r.trusted)"),
                "applyTo must restore the trust set from the shared record");
        assertTrue(svc.contains("cur.trusted.remove(t)"),
                "the three-way merge must propagate revocations");
        String store = Files.readString(Path.of(
                "src/main/java/com/argutus/factions/store/FactionStore.java"));
        assertTrue(store.contains("key.equals(\"trusted-players\")"),
                "trusted-players must be a suppressed shared field while unitary is on");
    }

    // ---- persistence + surface wiring ----

    @Test
    void storePersistenceWiringMirrorsTaxedThisCycle() throws Exception {
        String store = Files.readString(Path.of(
                "src/main/java/com/argutus/factions/store/FactionStore.java"));
        assertTrue(store.contains("yaml.set(base + \"trusted-players\", trusted)"),
                "store must save trusted-players");
        assertTrue(store.contains("f.trustedPlayers().add(UUID.fromString(t))"),
                "store must load trusted-players (absent list = empty default)");
    }

    @Test
    void protectionListenerConsultsTrustAfterOwnFaction() throws Exception {
        String listener = Files.readString(Path.of(
                "src/main/java/com/argutus/factions/listener/ProtectionListener.java"));
        assertTrue(listener.contains("TrustAccess.canAccess(owner.trustedPlayers()"),
                "canBuild must grant trusted outsiders");
        assertFalse(listener.contains("onClaimPvp") && listener
                        .substring(listener.indexOf("onClaimPvp")).contains("TrustAccess"),
                "the claim PvP handler must never consult trust");
    }

    @Test
    void commandAndGuiWiringExists() throws Exception {
        String cmd = Files.readString(Path.of(
                "src/main/java/com/argutus/factions/command/FCommand.java"));
        assertTrue(cmd.contains("case \"trust\" -> trust(player, args, true)"));
        assertTrue(cmd.contains("case \"untrust\" -> trust(player, args, false)"));
        assertTrue(cmd.contains("case \"trustlist\", \"trusted\" -> trustList(player)"));
        assertTrue(cmd.contains("Officers and above manage trust."),
                "the trust gate is kick's plain Officer+ rule");
        String menu = Files.readString(Path.of(
                "src/main/java/com/argutus/factions/gui/FactionMenu.java"));
        assertTrue(menu.contains("Panel.TRUST") || menu.contains("TRUST"), "GUI must expose the Trust panel");
        assertTrue(menu.contains("picker:TRUST"), "GUI must expose the trust picker");
        assertTrue(menu.contains("\"untrust:\"") || menu.contains("untrust:"),
                "trust panel heads must revoke on click");
        String access = Files.readString(Path.of(
                "src/main/java/com/argutus/factions/logic/GuiAccess.java"));
        assertTrue(access.contains("canTrust"), "GuiAccess must carry the trust display gate");
    }

    // ------------------------------------------------------------------
    // GROUP TRUST (v1.6.17, Tyler's order 2026-12-10)
    // ------------------------------------------------------------------

    private static final UUID TRUSTED_FACTION = UUID.randomUUID();
    private static final UUID TRUSTED_COMPANY = UUID.randomUUID();

    @Test
    void groupTrustGrantsFactionMembersAndCompanyEmployees() {
        // Member of a trusted faction, employee of a trusted company: in.
        assertTrue(TrustAccess.groupCanAccess(true, false, false));
        assertTrue(TrustAccess.groupCanAccess(false, true, false));
        assertTrue(TrustAccess.groupCanAccess(true, true, false));
        // Neither: out.
        assertFalse(TrustAccess.groupCanAccess(false, false, false));
    }

    @Test
    void warOverridesGroupTrustOnBothPaths() {
        // Tyler's ruling: enemy/war suspends group trust - faction path,
        // company path, and both together.
        assertFalse(TrustAccess.groupCanAccess(true, false, true),
                "war must suspend faction trust");
        assertFalse(TrustAccess.groupCanAccess(false, true, true),
                "war must suspend company trust for an enemy-faction employee");
        assertFalse(TrustAccess.groupCanAccess(true, true, true));
    }

    @Test
    void perPlayerTrustStillBeatsWarWhileGroupTrustSuspends() {
        // The same visitor: personally trusted AND group-trusted, at war.
        // Personal vouch (v1.6.16, unchanged) still grants; group path is off.
        Set<UUID> trusted = new LinkedHashSet<>(Set.of(ENEMY_MEMBER));
        assertTrue(TrustAccess.canAccess(trusted, ENEMY_MEMBER, false),
                "per-player trust must keep beating relations");
        assertFalse(TrustAccess.groupCanAccess(true, true, true),
                "group trust must suspend under war for the same visitor");
    }

    @Test
    void groupGrantValidationRejectsOwnFactionAndDuplicates() {
        Faction f = faction();
        assertEquals(TrustAccess.GroupGrantCheck.OWN_FACTION,
                TrustAccess.checkGroupGrant(f.trustedFactions(), f.id(), true));
        f.trustedFactions().add(TRUSTED_FACTION);
        assertEquals(TrustAccess.GroupGrantCheck.ALREADY_TRUSTED,
                TrustAccess.checkGroupGrant(f.trustedFactions(), TRUSTED_FACTION, false));
        f.trustedCompanies().add(TRUSTED_COMPANY);
        assertEquals(TrustAccess.GroupGrantCheck.ALREADY_TRUSTED,
                TrustAccess.checkGroupGrant(f.trustedCompanies(), TRUSTED_COMPANY, false));
        assertEquals(TrustAccess.GroupGrantCheck.OK,
                TrustAccess.checkGroupGrant(f.trustedFactions(), UUID.randomUUID(), false));
        // Grant/revoke idempotence carries over to the group sets.
        assertTrue(TrustAccess.grant(f.trustedCompanies(), UUID.randomUUID()));
        assertFalse(TrustAccess.revoke(f.trustedCompanies(), UUID.randomUUID()));
    }

    @Test
    void ambiguousNameRefusesAndPrefixPinsTheKind() {
        // "Argutus" the faction and "Argutus" the company: a bare name is
        // ambiguous and must grant NOTHING; the prefix pins one kind.
        var factionCand = new TrustAccess.Candidate(
                TrustAccess.Kind.FACTION, TRUSTED_FACTION, "Argutus");
        var companyCand = new TrustAccess.Candidate(
                TrustAccess.Kind.COMPANY, TRUSTED_COMPANY, "Argutus");
        var playerCand = new TrustAccess.Candidate(
                TrustAccess.Kind.PLAYER, OUTSIDER, "Argutus");
        assertEquals(TrustAccess.Resolution.AMBIGUOUS,
                TrustAccess.resolve(java.util.List.of(factionCand, companyCand)));
        assertEquals(TrustAccess.Resolution.AMBIGUOUS,
                TrustAccess.resolve(java.util.List.of(playerCand, factionCand, companyCand)));
        assertEquals(TrustAccess.Resolution.ONE,
                TrustAccess.resolve(java.util.List.of(factionCand)));
        assertEquals(TrustAccess.Resolution.NONE,
                TrustAccess.resolve(java.util.List.of()),
                "nonexistent name resolves to nothing - refused as not found");
        assertEquals("faction:Argutus", factionCand.typedForm());
        assertEquals("company:Argutus", companyCand.typedForm());

        var pinned = TrustAccess.parsePrefix("company:MecCorp");
        assertEquals(TrustAccess.Kind.COMPANY, pinned.kind());
        assertEquals("MecCorp", pinned.name());
        assertEquals(TrustAccess.Kind.FACTION, TrustAccess.parsePrefix("Faction:Argutus").kind());
        assertEquals(TrustAccess.Kind.PLAYER, TrustAccess.parsePrefix("player:nerdtyler").kind());
        var bare = TrustAccess.parsePrefix("Argutus");
        assertNull(bare.kind(), "bare name resolves across all kinds");
        assertEquals("Argutus", bare.name());
        // A colon that is not a kind prefix stays part of the name.
        var colonName = TrustAccess.parsePrefix("House: Argutus");
        assertNull(colonName.kind());
        assertEquals("House: Argutus", colonName.name());
        // Multi-word names survive the prefix split.
        assertEquals("Mec Corp Ltd", TrustAccess.parsePrefix("company:Mec Corp Ltd").name());
    }

    @Test
    void disbandedTrustedGroupIsInert() {
        // The trusted faction disbands / company dissolves: the id stays in
        // the set but no living membership can match it, so access is gone
        // and nothing errors. Leaving a group is the same shape: membership
        // reads false, access ends immediately.
        Faction f = faction();
        f.trustedFactions().add(TRUSTED_FACTION);
        f.trustedCompanies().add(TRUSTED_COMPANY);
        boolean memberOfDisbanded = false; // no live faction to be a member of
        boolean employeeOfDissolved = false; // hook byId null -> not a member
        assertFalse(TrustAccess.groupCanAccess(memberOfDisbanded, employeeOfDissolved, false));
        // The stale entries remain revocable by id (command resolves them).
        assertTrue(TrustAccess.revoke(f.trustedFactions(), TRUSTED_FACTION));
        assertTrue(TrustAccess.revoke(f.trustedCompanies(), TRUSTED_COMPANY));
    }

    @Test
    void newFactionGroupTrustsNobodyByDefault() {
        Faction f = faction();
        assertTrue(f.trustedFactions().isEmpty());
        assertTrue(f.trustedCompanies().isEmpty());
    }

    @Test
    void sharedRecordRoundTripsGroupTrust() {
        SharedRecord r = new SharedRecord(UUID.randomUUID());
        r.trusted.add(OUTSIDER);
        r.trustedFactions.add(TRUSTED_FACTION);
        r.trustedCompanies.add(TRUSTED_COMPANY);
        Map<String, String> encoded = r.encode();
        assertTrue(encoded.containsKey("trusted-faction." + TRUSTED_FACTION));
        assertTrue(encoded.containsKey("trusted-company." + TRUSTED_COMPANY));
        SharedRecord decoded = SharedRecord.decode(encoded);
        assertEquals(Set.of(OUTSIDER), decoded.trusted,
                "group keys must not leak into the per-player set");
        assertEquals(Set.of(TRUSTED_FACTION), decoded.trustedFactions);
        assertEquals(Set.of(TRUSTED_COMPANY), decoded.trustedCompanies);
    }

    @Test
    void sharedRecordWithoutGroupTrustKeysDecodesEmpty() {
        // A pre-1.6.17 record: per-player trust present, no group keys.
        SharedRecord old = new SharedRecord(UUID.randomUUID());
        old.trusted.add(OUTSIDER);
        Map<String, String> encoded = old.encode();
        assertTrue(encoded.keySet().stream().noneMatch(k -> k.startsWith("trusted-faction.")));
        assertTrue(encoded.keySet().stream().noneMatch(k -> k.startsWith("trusted-company.")));
        SharedRecord decoded = SharedRecord.decode(encoded);
        assertEquals(Set.of(OUTSIDER), decoded.trusted);
        assertTrue(decoded.trustedFactions.isEmpty(), "absent group keys default empty");
        assertTrue(decoded.trustedCompanies.isEmpty(), "absent group keys default empty");
    }

    @Test
    void groupTrustWiringExists() throws Exception {
        String svc = Files.readString(Path.of(
                "src/main/java/com/argutus/factions/unitary/UnitaryService.java"));
        assertTrue(svc.contains("r.trustedFactions.addAll(f.trustedFactions())"));
        assertTrue(svc.contains("r.trustedCompanies.addAll(f.trustedCompanies())"));
        assertTrue(svc.contains("f.trustedFactions().addAll(r.trustedFactions)"));
        assertTrue(svc.contains("f.trustedCompanies().addAll(r.trustedCompanies)"));
        assertTrue(svc.contains("cur.trustedFactions.remove(t)"),
                "merge must propagate group revocations");
        assertTrue(svc.contains("cur.trustedCompanies.remove(t)"));
        String store = Files.readString(Path.of(
                "src/main/java/com/argutus/factions/store/FactionStore.java"));
        assertTrue(store.contains("key.equals(\"trusted-factions\")"));
        assertTrue(store.contains("key.equals(\"trusted-companies\")"));
        assertTrue(store.contains("yaml.set(base + \"trusted-factions\", trustedFactions)"));
        assertTrue(store.contains("yaml.set(base + \"trusted-companies\", trustedCompanies)"));
        String listener = Files.readString(Path.of(
                "src/main/java/com/argutus/factions/listener/ProtectionListener.java"));
        assertTrue(listener.contains("TrustAccess.groupCanAccess(viaFaction, viaCompany, warSuspended)"),
                "canBuild must route group trust through the war-override rule");
        assertTrue(listener.contains("Relation.ENEMY"),
                "war suspension must read the enemy relation");
        assertFalse(listener.substring(listener.indexOf("onClaimPvp")).contains("groupCanAccess"),
                "claim PvP must never consult group trust");
        String cmd = Files.readString(Path.of(
                "src/main/java/com/argutus/factions/command/FCommand.java"));
        assertTrue(cmd.contains("Ambiguous:"),
                "command must refuse ambiguous names, never grant the wrong entity");
        assertTrue(cmd.contains("cannot trust itself"),
                "command must refuse trusting your own faction");
        String menu = Files.readString(Path.of(
                "src/main/java/com/argutus/factions/gui/FactionMenu.java"));
        assertTrue(menu.contains("picker:TRUST_FACTION"), "GUI must offer trust-a-faction");
        assertTrue(menu.contains("picker:TRUST_COMPANY"), "GUI must offer trust-a-company");
        assertTrue(menu.contains("untrustfaction:"), "GUI group entries must revoke on click");
        assertTrue(menu.contains("untrustcompany:"), "GUI group entries must revoke on click");
        String hook = Files.readString(Path.of(
                "src/main/java/com/argutus/factions/hook/CompaniesHook.java"));
        assertTrue(hook.contains("isMemberOfAny"),
                "company membership must resolve through the reflective hook, fail-closed");
    }
}

package com.argutus.factions.logic;

import java.util.Set;
import java.util.UUID;

/**
 * TRUST (v1.6.16, Tyler's order 2026-12-09): a faction may TRUST an
 * outsider, granting that one player build/open access to the faction's
 * claims — break/place blocks, open containers, doors, trapdoors and
 * fence gates (the ProtectionListener.canBuild seam). Trust is
 * per-faction and per-player: it is granted by the CLAIM OWNER's faction,
 * never by the visitor's, and it works even when the trusted player
 * belongs to an ENEMY faction (that is the point: Josh's Resurection
 * trusting Tyler's Argutus, so Tyler can work inside Resurection claims).
 *
 * Scope pin (deliberate, tested): trust is claim ACCESS only. A trusted
 * player is NOT a member — no rank, no treasury, no claim/unclaim, no
 * faction management, no member benefits — and trust changes NOTHING
 * about PvP: the claim PvP rule and the enemy-raid path read relations,
 * never the trust set, in both directions.
 *
 * Pure logic (no Bukkit): the listener, commands and GUI delegate here
 * so the rule is stated, and unit-tested, in one place.
 */
public final class TrustAccess {

    /** Outcome of a grant attempt, in the order the command checks them. */
    public enum GrantCheck {
        OK,
        /** You cannot trust yourself — you already have member access. */
        SELF,
        /** Target already belongs to the granting faction — members need no trust. */
        ALREADY_MEMBER,
        /** Target is already in the granting faction's trust set. */
        ALREADY_TRUSTED
    }

    private TrustAccess() {
    }

    // ------------------------------------------------------------------
    // GROUP TRUST (v1.6.17, Tyler's order 2026-12-10)
    // ------------------------------------------------------------------
    // A faction may also trust a whole FACTION or a whole COMPANY: every
    // current member/employee of the trusted group gets the same
    // build/open access a trusted player gets, read live from membership
    // (leaving the group ends the access immediately). Scope pins, both
    // Tyler's rulings of 2026-12-10:
    //  - WAR OVERRIDES group trust: while the visitor's own faction stands
    //    in ENEMY relation or active war/invasion with the grantor,
    //    group-trust access is SUSPENDED (both the faction and the company
    //    path) until relations are no longer enemy/war. Per-player trust
    //    (v1.6.16) is UNCHANGED - a personal vouch still beats relations.
    //  - FACTION LAND ONLY: companies are grantees, never grantors; there
    //    is no trust on company land.
    // Group trust confers no more than per-player trust: no rank, treasury,
    // claim/unclaim, management, member benefits, and no PvP consequence.

    /** What kind of entity a trust grant names. */
    public enum Kind { PLAYER, FACTION, COMPANY }

    /** One entity a typed trust name could mean. */
    public record Candidate(Kind kind, UUID id, String name) {
        /** The explicit disambiguated form, e.g. "faction:Argutus". */
        public String typedForm() {
            return kind.name().toLowerCase(java.util.Locale.ROOT) + ":" + name;
        }
    }

    /** A typed trust argument split into its optional kind prefix and the name. */
    public record ParsedName(Kind kind, String name) {}

    /**
     * Split "faction:Argutus" / "company:MecCorp" / "player:nerdtyler"
     * (prefix case-insensitive) from a bare name (kind null = resolve
     * across all kinds, refusing on ambiguity). A colon whose head is not
     * a known kind is part of the name.
     */
    public static ParsedName parsePrefix(String raw) {
        if (raw == null) return new ParsedName(null, "");
        String s = raw.trim();
        int colon = s.indexOf(':');
        if (colon > 0) {
            String head = s.substring(0, colon).trim().toLowerCase(java.util.Locale.ROOT);
            Kind kind = switch (head) {
                case "player" -> Kind.PLAYER;
                case "faction" -> Kind.FACTION;
                case "company" -> Kind.COMPANY;
                default -> null;
            };
            if (kind != null) {
                return new ParsedName(kind, s.substring(colon + 1).trim());
            }
        }
        return new ParsedName(null, s);
    }

    /** Resolution outcome for a typed trust name: never grant on ambiguity. */
    public enum Resolution { NONE, ONE, AMBIGUOUS }

    public static Resolution resolve(java.util.List<Candidate> candidates) {
        if (candidates == null || candidates.isEmpty()) return Resolution.NONE;
        return candidates.size() == 1 ? Resolution.ONE : Resolution.AMBIGUOUS;
    }

    /**
     * The group-trust access rule ProtectionListener delegates to: access
     * when the visitor is a member of a trusted faction OR of a trusted
     * company, UNLESS war overrides (Tyler's ruling: enemy relation or
     * active war/invasion between the visitor's faction and the grantor
     * suspends group trust on BOTH paths). Membership inputs are read
     * live by the caller - this rule holds no state.
     */
    public static boolean groupCanAccess(boolean memberOfTrustedFaction,
                                         boolean memberOfTrustedCompany,
                                         boolean warSuspended) {
        return (memberOfTrustedFaction || memberOfTrustedCompany) && !warSuspended;
    }

    /** Outcome of a group grant attempt, in the order the command checks them. */
    public enum GroupGrantCheck {
        OK,
        /** A faction cannot trust itself - its members already have access. */
        OWN_FACTION,
        /** The group is already in the granting faction's trust set. */
        ALREADY_TRUSTED
    }

    /** Validate a faction/company grant before applying it (command + GUI share this). */
    public static GroupGrantCheck checkGroupGrant(Set<UUID> trustedGroupIds, UUID targetId,
                                                  boolean targetIsGrantingFaction) {
        if (targetIsGrantingFaction) {
            return GroupGrantCheck.OWN_FACTION;
        }
        if (isTrusted(trustedGroupIds, targetId)) {
            return GroupGrantCheck.ALREADY_TRUSTED;
        }
        return GroupGrantCheck.OK;
    }

    /** True when the player is in the given faction trust set (null-safe). */
    public static boolean isTrusted(Set<UUID> trustedPlayers, UUID player) {
        return trustedPlayers != null && player != null && trustedPlayers.contains(player);
    }

    /**
     * The one access rule ProtectionListener delegates to: a player may
     * build/open in a claim when they are a MEMBER of the owning faction
     * or TRUSTED by it. Relation between the visitor's faction and the
     * owner is never consulted — an enemy the owner trusts still gets in,
     * and an ally the owner does not trust does not.
     */
    public static boolean canAccess(Set<UUID> ownerTrustedPlayers, UUID player, boolean isMemberOfOwner) {
        return isMemberOfOwner || isTrusted(ownerTrustedPlayers, player);
    }

    /** Validate a grant before applying it (command + GUI share this). */
    public static GrantCheck checkGrant(Set<UUID> trustedPlayers, UUID caller, UUID target,
                                        boolean targetIsMemberOfGrantingFaction) {
        if (target != null && target.equals(caller)) {
            return GrantCheck.SELF;
        }
        if (targetIsMemberOfGrantingFaction) {
            return GrantCheck.ALREADY_MEMBER;
        }
        if (isTrusted(trustedPlayers, target)) {
            return GrantCheck.ALREADY_TRUSTED;
        }
        return GrantCheck.OK;
    }

    /** Grant trust: true when the set changed (idempotent — re-granting is a no-op). */
    public static boolean grant(Set<UUID> trustedPlayers, UUID target) {
        return trustedPlayers != null && target != null && trustedPlayers.add(target);
    }

    /** Revoke trust: true when the set changed (idempotent — revoking a non-trusted player is a no-op). */
    public static boolean revoke(Set<UUID> trustedPlayers, UUID target) {
        return trustedPlayers != null && target != null && trustedPlayers.remove(target);
    }

    /**
     * Scope pin: trust NEVER exempts anyone from the claim PvP rule
     * (ProtectionListener.onClaimPvp reads faction relations only).
     * Declarative, like HomelandSynergy's factors — stated here so the
     * boundary is executable spec, not just a comment.
     */
    public static boolean grantsPvpExemption() {
        return false;
    }

    /**
     * Scope pin: trust NEVER grants faction rights — no rank, treasury,
     * claim/unclaim, or management power comes with it. Membership is
     * the only road to those.
     */
    public static boolean grantsFactionRights() {
        return false;
    }
}

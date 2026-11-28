package com.argutus.factions.logic;

import java.util.UUID;

/**
 * The war half of the Factions veto seam (Crown SPEC section C11 remainder
 * R1): a registered callback consulted on EVERY war-declaration path
 * (direct, voted, religious, goal wars). Return a non-null, non-empty
 * reason to REFUSE the declaration, or null to allow it. Crown registers
 * its personal-union war-assent rule here; Factions owns the seam.
 */
@FunctionalInterface
public interface WarDeclarationVeto {
    String vetoReason(UUID declarerFactionId, UUID targetFactionId);
}

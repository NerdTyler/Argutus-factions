package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CrisisIdentityTest {
    @Test void repudiationFilesAnIdentityCrisisInput() {
        // R37's crisis half: while the identity-crisis stamp runs, the hourly
        // evaluation classifies an IDENTITY crisis alongside the older inputs.
        var c = CrisisMath.evaluate("monarchy", false, false, 0, 0, false, true);
        assertEquals(CrisisMath.CrisisKind.IDENTITY, c.kind());
        // Without the input, the same calm faction has no crisis (old behavior preserved).
        var calm = CrisisMath.evaluate("monarchy", false, false, 0, 0, false, false);
        assertEquals(CrisisMath.CrisisKind.NONE, calm.kind());
        // The 6-arg overload delegates with no identity input.
        assertEquals(CrisisMath.CrisisKind.NONE,
                CrisisMath.evaluate("monarchy", false, false, 0, 0, false).kind());
    }
}

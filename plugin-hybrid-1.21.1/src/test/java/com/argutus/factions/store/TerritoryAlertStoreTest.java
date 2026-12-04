package com.argutus.factions.store;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Territory alerts (1.6.13): the toggle defaults ON, an opt-out
 * persists across a reload (a fresh store over the same file), and
 * players are independent.
 */
class TerritoryAlertStoreTest {

    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-0000000000c2");

    private TerritoryAlertStore store(Path dir) {
        TerritoryAlertStore s = new TerritoryAlertStore(dir.resolve("territory-alerts.yml").toFile(),
                Logger.getLogger("test"));
        s.load();
        return s;
    }

    @Test
    void defaultIsOn(@TempDir Path dir) {
        TerritoryAlertStore s = store(dir);
        assertTrue(s.alertsOn(A));
        assertTrue(s.alertsOn(B));
    }

    @Test
    void optOutPersistsAcrossReload(@TempDir Path dir) {
        TerritoryAlertStore s = store(dir);
        s.setAlerts(A, false);
        assertFalse(s.alertsOn(A));

        TerritoryAlertStore reloaded = store(dir);
        assertFalse(reloaded.alertsOn(A));
        assertTrue(reloaded.alertsOn(B));
    }

    @Test
    void optingBackInPersists(@TempDir Path dir) {
        TerritoryAlertStore s = store(dir);
        s.setAlerts(A, false);
        s.setAlerts(A, true);
        assertTrue(s.alertsOn(A));
        assertTrue(store(dir).alertsOn(A));
    }

    @Test
    void playersAreIndependent(@TempDir Path dir) {
        TerritoryAlertStore s = store(dir);
        s.setAlerts(A, false);
        assertFalse(s.alertsOn(A));
        assertTrue(s.alertsOn(B));
        s.setAlerts(B, false);
        assertFalse(store(dir).alertsOn(B));
    }

    @Test
    void corruptLinesDoNotBreakTheFile(@TempDir Path dir) throws Exception {
        File f = dir.resolve("territory-alerts.yml").toFile();
        Files.write(f.toPath(), List.of("alerts-off:", "  - not-a-uuid", "  - " + A));
        TerritoryAlertStore s = store(dir);
        assertFalse(s.alertsOn(A));
        assertTrue(s.alertsOn(B));
    }
}

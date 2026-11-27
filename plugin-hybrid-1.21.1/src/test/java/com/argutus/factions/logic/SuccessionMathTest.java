package com.argutus.factions.logic;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
import com.argutus.factions.logic.SuccessionMath.*;
/** Succession ladder, fallback rules, interim caps (v1.4.0). */
class SuccessionMathTest {
    @Test void stageLadder() {
        assertEquals(Stage.NONE, SuccessionMath.stageFor(0, 7, 14, 30));
        assertEquals(Stage.NONE, SuccessionMath.stageFor(6, 7, 14, 30));
        assertEquals(Stage.NOTICE, SuccessionMath.stageFor(7, 7, 14, 30));
        assertEquals(Stage.NOTICE, SuccessionMath.stageFor(13, 7, 14, 30));
        assertEquals(Stage.INTERIM, SuccessionMath.stageFor(14, 7, 14, 30));
        assertEquals(Stage.INTERIM, SuccessionMath.stageFor(29, 7, 14, 30));
        assertEquals(Stage.SUCCESSION_DUE, SuccessionMath.stageFor(30, 7, 14, 30));
        assertEquals(Stage.SUCCESSION_DUE, SuccessionMath.stageFor(90, 7, 14, 30));
    }
    @Test void stageFromMillis() {
        long now = 100L * 86_400_000L;
        assertEquals(Stage.NONE, SuccessionMath.stageForMillis(now - 3L * 86_400_000L, now, 7, 14, 30));
        assertEquals(Stage.INTERIM, SuccessionMath.stageForMillis(now - 20L * 86_400_000L, now, 7, 14, 30));
        assertEquals(Stage.SUCCESSION_DUE, SuccessionMath.stageForMillis(0, now, 7, 14, 30));
    }
    @Test void fallbackRules() {
        assertEquals(FallbackRule.ELECTION, SuccessionMath.fallbackRule("republic"));
        assertEquals(FallbackRule.ELECTION, SuccessionMath.fallbackRule("collective"));
        assertEquals(FallbackRule.HEIR_CHAIN, SuccessionMath.fallbackRule("monarchy"));
        assertEquals(FallbackRule.SECOND, SuccessionMath.fallbackRule("fascist"));
        assertEquals(FallbackRule.CHALLENGE, SuccessionMath.fallbackRule("warband"));
        assertEquals(FallbackRule.SENIOR_OFFICER, SuccessionMath.fallbackRule("theocracy"));
        assertEquals(FallbackRule.SENIOR_OFFICER, SuccessionMath.fallbackRule("oligarchy"));
        assertEquals(FallbackRule.SENIOR_OFFICER, SuccessionMath.fallbackRule("junta"));
        assertEquals(FallbackRule.SENIOR_OFFICER, SuccessionMath.fallbackRule("anarchist"));
        assertEquals(FallbackRule.SENIOR_OFFICER, SuccessionMath.fallbackRule("feudal"));
        assertEquals(FallbackRule.SENIOR_OFFICER, SuccessionMath.fallbackRule("technocracy"));
    }
    @Test void interimCaps() {
        assertFalse(SuccessionMath.interimAllowed("government-change"));
        assertFalse(SuccessionMath.interimAllowed("amendment"));
        assertTrue(SuccessionMath.interimAllowed("claim"));
        assertTrue(SuccessionMath.interimAllowed("treasury-spend", 200, 0, 200));
        assertTrue(SuccessionMath.interimAllowed("treasury-spend", 50, 150, 200));
        assertFalse(SuccessionMath.interimAllowed("treasury-spend", 51, 150, 200));
        assertFalse(SuccessionMath.interimAllowed("treasury-spend", 201, 0, 200));
        assertEquals(50.0, SuccessionMath.interimRemaining(150, 200), 0.001);
        assertEquals(0.0, SuccessionMath.interimRemaining(250, 200), 0.001);
    }
}

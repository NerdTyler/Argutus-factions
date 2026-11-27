package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GuiMathTest {

    @Test
    void pageCountRoundsUp() {
        assertEquals(1, GuiMath.pageCount(0, 45));
        assertEquals(1, GuiMath.pageCount(1, 45));
        assertEquals(1, GuiMath.pageCount(45, 45));
        assertEquals(2, GuiMath.pageCount(46, 45));
        assertEquals(3, GuiMath.pageCount(91, 45));
    }

    @Test
    void pageCountRejectsBadSize() {
        assertThrows(IllegalArgumentException.class, () -> GuiMath.pageCount(5, 0));
    }

    @Test
    void clampPageStaysInRange() {
        assertEquals(0, GuiMath.clampPage(-3, 100, 45));
        assertEquals(0, GuiMath.clampPage(0, 100, 45));
        assertEquals(2, GuiMath.clampPage(99, 100, 45));
        assertEquals(0, GuiMath.clampPage(5, 0, 45));
    }

    @Test
    void pageSliceReturnsTheRightWindow() {
        List<Integer> items = IntStream.range(0, 100).boxed().toList();
        assertEquals(IntStream.range(0, 45).boxed().toList(), GuiMath.pageSlice(items, 0, 45));
        assertEquals(IntStream.range(45, 90).boxed().toList(), GuiMath.pageSlice(items, 1, 45));
        assertEquals(IntStream.range(90, 100).boxed().toList(), GuiMath.pageSlice(items, 2, 45));
        // Out-of-range pages clamp to the last page instead of exploding.
        assertEquals(GuiMath.pageSlice(items, 2, 45), GuiMath.pageSlice(items, 77, 45));
    }

    @Test
    void pageSliceOfEmptyIsEmpty() {
        assertTrue(GuiMath.pageSlice(List.of(), 0, 45).isEmpty());
        assertTrue(GuiMath.pageSlice(List.of(), 4, 45).isEmpty());
    }

    @Test
    void amountPresetsAreAscendingAndPositive() {
        List<Double> presets = GuiMath.amountPresets();
        assertTrue(presets.size() >= 6);
        for (int i = 0; i < presets.size(); i++) {
            assertTrue(presets.get(i) > 0);
            if (i > 0) {
                assertTrue(presets.get(i) > presets.get(i - 1));
            }
        }
    }

    @Test
    void taxStepsCoverTheWholeRangeWhenFew() {
        assertEquals(List.of(5, 6, 7, 8, 9, 10), GuiMath.taxSteps(0.05, 0.10, 9));
    }

    @Test
    void taxStepsThinOutButKeepBothEnds() {
        List<Integer> steps = GuiMath.taxSteps(0.0, 0.50, 9);
        assertTrue(steps.size() <= 9);
        assertEquals(0, steps.get(0));
        assertEquals(50, steps.get(steps.size() - 1));
        for (int i = 1; i < steps.size(); i++) {
            assertTrue(steps.get(i) > steps.get(i - 1), "steps must be strictly ascending");
        }
    }

    @Test
    void taxStepsHandleDegenerateRange() {
        assertEquals(List.of(12), GuiMath.taxSteps(0.12, 0.12, 9));
    }
}

package com.argutus.factions.logic;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure layout math for the faction management GUI (SPEC: ADDENDUM
 * 2026-11-27 — GUI mandate): pagination, treasury amount presets and
 * tax-rate steps. No Bukkit types - unit-testable.
 */
public final class GuiMath {

    private GuiMath() {
    }

    /** Number of pages needed (always at least 1, even for an empty list). */
    public static int pageCount(int totalItems, int pageSize) {
        if (pageSize <= 0) {
            throw new IllegalArgumentException("pageSize must be positive");
        }
        if (totalItems <= 0) {
            return 1;
        }
        return (totalItems + pageSize - 1) / pageSize;
    }

    /** Clamp a requested page index into [0, pageCount-1]. */
    public static int clampPage(int page, int totalItems, int pageSize) {
        int max = pageCount(totalItems, pageSize) - 1;
        return Math.max(0, Math.min(page, max));
    }

    /** Index of the first item on a page. */
    public static int pageStart(int page, int pageSize) {
        return Math.max(0, page) * pageSize;
    }

    /** Exclusive end index of a page, capped at the list size. */
    public static int pageEnd(int page, int pageSize, int totalItems) {
        return Math.min(totalItems, pageStart(page, pageSize) + pageSize);
    }

    /** The items visible on a (clamped) page, as a new list. */
    public static <T> List<T> pageSlice(List<T> items, int page, int pageSize) {
        int p = clampPage(page, items.size(), pageSize);
        return new ArrayList<>(items.subList(pageStart(p, pageSize), pageEnd(p, pageSize, items.size())));
    }

    /** Preset treasury amounts offered by the deposit/withdraw panel. */
    public static List<Double> amountPresets() {
        return List.of(10.0, 50.0, 100.0, 250.0, 500.0, 1000.0, 2500.0, 5000.0);
    }

    /**
     * Whole-percent tax steps spanning [minRate, maxRate] inclusive, thinned
     * to at most maxSteps entries (both ends always included, ascending,
     * no duplicates).
     */
    public static List<Integer> taxSteps(double minRate, double maxRate, int maxSteps) {
        int lo = (int) Math.ceil(minRate * 100.0 - 1e-9);
        int hi = (int) Math.floor(maxRate * 100.0 + 1e-9);
        if (hi < lo) {
            hi = lo;
        }
        List<Integer> all = new ArrayList<>();
        for (int p = lo; p <= hi; p++) {
            all.add(p);
        }
        if (all.size() <= maxSteps) {
            return all;
        }
        List<Integer> out = new ArrayList<>();
        double step = (all.size() - 1) / (double) (maxSteps - 1);
        for (int i = 0; i < maxSteps; i++) {
            int v = all.get((int) Math.round(i * step));
            if (!out.contains(v)) {
                out.add(v);
            }
        }
        return out;
    }
}

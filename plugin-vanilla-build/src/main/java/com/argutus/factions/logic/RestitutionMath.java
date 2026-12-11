package com.argutus.factions.logic;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure UNBURN restitution logic (1.6.20, Tyler's doctrine: credit-only
 * unburn, never double-pay; audit and fix future burns).
 *
 * <p>Restitution repays money that a past sink burned: the credit is
 * minted against the documented burn, there is NO payer debit. The
 * never-double-pay guarantee is the manifest id: once a manifest id is
 * recorded as applied, the whole manifest is skipped forever. Failed
 * credits are never silent and never dropped — they queue as pending
 * and retry on enable.
 *
 * <p>Manifest line format (one entry per line, blank lines and
 * {@code #} comments ignored):
 * <pre>manifestId|kind|recipientUuid|recipientName|amount|evidence</pre>
 * kind is {@code FACTION} (credit that faction's treasury) or
 * {@code PLAYER} (Vault depositPlayer). Evidence is free text and may
 * itself contain {@code |}. Amounts must be positive, finite, and exact
 * to the cent.
 */
public final class RestitutionMath {

    private RestitutionMath() {
    }

    public enum Kind { FACTION, PLAYER }

    /** One restitution credit. Validated on construction. */
    public record Entry(String manifestId, Kind kind, UUID recipientId,
                        String recipientName, double amount, String evidence) {
        public Entry {
            if (manifestId == null || !manifestId.matches("[A-Za-z0-9][A-Za-z0-9._-]*")) {
                throw new IllegalArgumentException("bad manifestId: " + manifestId);
            }
            if (kind == null) throw new IllegalArgumentException("kind is required");
            if (recipientId == null) throw new IllegalArgumentException("recipientId is required");
            if (recipientName == null || recipientName.isBlank() || recipientName.contains("|")) {
                throw new IllegalArgumentException("bad recipientName: " + recipientName);
            }
            requireValidAmount(amount);
            recipientName = recipientName.trim();
            evidence = evidence == null ? "" : evidence.trim();
        }

        /** Amount in exact cents. */
        public long amountCents() {
            return Math.round(amount * 100.0);
        }

        /** Pipe line, round-trips through {@link #parseLine(String)}. */
        public String toLine() {
            return manifestId + "|" + kind + "|" + recipientId + "|" + recipientName
                    + "|" + BigDecimal.valueOf(amount).stripTrailingZeros().toPlainString()
                    + "|" + evidence;
        }
    }

    /** What a transfer must do next so no money burns and none doubles. */
    public enum Verdict {
        /** Debit and credit balance (or nothing moved): done. */
        OK,
        /** Debit landed, credit failed, payer is known: give it back. */
        REFUND_PAYER,
        /** Credit failed and there is no payer to refund (credit-only
         *  restitution, or payer gone): queue pending and retry loudly. */
        QUEUE_PENDING
    }

    // ---------- amount validation / conservation ----------

    /** Positive, finite, exact to the cent. */
    public static boolean isValidAmount(double amount) {
        return Double.isFinite(amount) && amount > 0
                && Math.abs(amount * 100.0 - Math.rint(amount * 100.0)) < 1e-6;
    }

    public static void requireValidAmount(double amount) {
        if (!isValidAmount(amount)) {
            throw new IllegalArgumentException(
                    "amount must be positive, finite and exact to the cent: " + amount);
        }
    }

    private static long cents(double amount) {
        if (!Double.isFinite(amount) || amount < 0) {
            throw new IllegalStateException("non-conservable amount: " + amount);
        }
        return Math.round(amount * 100.0);
    }

    /**
     * Conservation guardrail: a transfer's debit must equal its credit
     * to the cent. Throws (loudly, at the call site) on any mismatch —
     * a silent mismatch is exactly how money burns or mints.
     */
    public static void assertConserved(double debit, double credit) {
        if (cents(debit) != cents(credit)) {
            throw new IllegalStateException(
                    "money not conserved: debit " + debit + " != credit " + credit);
        }
    }

    public static boolean isConserved(double debit, double credit) {
        return Double.isFinite(debit) && Double.isFinite(credit)
                && debit >= 0 && credit >= 0 && cents(debit) == cents(credit);
    }

    /**
     * Verdict for a transfer attempt. Credit landed (or no debit was
     * taken, so nothing moved and nothing burned) is OK. A landed debit
     * with a failed credit refunds the payer when one is known;
     * otherwise the credit queues pending — it is never dropped.
     */
    public static Verdict verdict(boolean debitLanded, boolean creditLanded, boolean payerKnown) {
        if (creditLanded || !debitLanded) return Verdict.OK;
        return payerKnown ? Verdict.REFUND_PAYER : Verdict.QUEUE_PENDING;
    }

    /** Amount form: partial credit of a landed debit is a failed credit. */
    public static Verdict verdict(double debit, double credit, boolean payerKnown) {
        if (isConserved(debit, credit) || cents(debit) == 0) return Verdict.OK;
        return payerKnown ? Verdict.REFUND_PAYER : Verdict.QUEUE_PENDING;
    }

    // ---------- manifest parsing ----------

    /** Parse one pipe line. Throws IllegalArgumentException with the reason. */
    public static Entry parseLine(String line) {
        if (line == null) throw new IllegalArgumentException("null line");
        String[] p = line.trim().split("\\|", 6);
        if (p.length < 5) {
            throw new IllegalArgumentException(
                    "expected manifestId|kind|uuid|name|amount|evidence, got: " + line);
        }
        Kind kind;
        try {
            kind = Kind.valueOf(p[1].trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("kind must be FACTION or PLAYER: " + p[1].trim());
        }
        UUID recipient;
        try {
            recipient = UUID.fromString(p[2].trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("bad recipient uuid: " + p[2].trim());
        }
        double amount;
        try {
            // BigDecimal first: exact-cents is judged on the written text,
            // not on binary floating point (0.1-style amounts stay legal).
            BigDecimal bd = new BigDecimal(p[4].trim());
            if (bd.stripTrailingZeros().scale() > 2) {
                throw new IllegalArgumentException("amount is not exact to the cent: " + p[4].trim());
            }
            amount = bd.doubleValue();
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("bad amount: " + p[4].trim());
        }
        return new Entry(p[0].trim(), kind, recipient, p[3].trim(), amount,
                p.length > 5 ? p[5] : "");
    }

    /**
     * Parse a whole manifest. Blank lines and {@code #} comments are
     * skipped. Any bad line aborts the whole parse (line number named)
     * so a manifest is never half-applied by accident.
     */
    public static List<Entry> parseLines(List<String> lines) {
        List<Entry> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String raw = lines.get(i);
            if (raw == null || raw.isBlank() || raw.trim().startsWith("#")) continue;
            try {
                out.add(parseLine(raw));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("line " + (i + 1) + ": " + e.getMessage());
            }
        }
        return out;
    }

    // ---------- idempotency / planning ----------

    /** Distinct manifest ids in first-seen order. */
    public static Set<String> manifestIds(List<Entry> entries) {
        Set<String> ids = new LinkedHashSet<>();
        for (Entry e : entries) ids.add(e.manifestId());
        return ids;
    }

    /** Entries grouped by manifest id, first-seen order preserved. */
    public static Map<String, List<Entry>> byManifest(List<Entry> entries) {
        Map<String, List<Entry>> grouped = new LinkedHashMap<>();
        for (Entry e : entries) grouped.computeIfAbsent(e.manifestId(), k -> new ArrayList<>()).add(e);
        return grouped;
    }

    /** A manifest applies only if its id was never applied before. */
    public static boolean shouldApply(String manifestId, Set<String> appliedIds) {
        return manifestId != null && !appliedIds.contains(manifestId);
    }

    /**
     * The entries that may be credited now: every entry whose manifest
     * id is not already applied. Already-applied manifests contribute
     * nothing — that is the never-double-pay rule.
     */
    public static List<Entry> planApply(List<Entry> entries, Set<String> appliedIds) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries) if (shouldApply(e.manifestId(), appliedIds)) out.add(e);
        return out;
    }

    /** Total of a set of entries, exact to the cent. */
    public static double total(List<Entry> entries) {
        long cents = 0;
        for (Entry e : entries) cents += e.amountCents();
        return cents / 100.0;
    }
}

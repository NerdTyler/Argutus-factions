package com.argutus.factions.model;

import java.util.ArrayList;
import java.util.List;

/**
 * A faction's constitution (v1.4.0). Pure model - no Bukkit types.
 * The article TEXT lives in logic.ConstitutionText (generated from the
 * government); this record holds identity, provenance, amendments,
 * a pending (delayed) amendment, and archived prior constitutions.
 */
public final class Constitution {

    public enum AdoptedVia { FOUNDING, MIGRATION, CONVENTION }

    public record Amendment(String article, String text, String via, long at) {}
    public record PendingAmendment(String article, String text, String via, long applyAt, String proposer) {}

    private String government;
    private String docKind;
    private AdoptedVia adoptedVia;
    private long adoptedAt;
    private final List<Amendment> amendments = new ArrayList<>();
    private final List<Constitution> archived = new ArrayList<>();
    private boolean reviewPending;
    private PendingAmendment pendingAmendment;
    private int sunsetExtensions;

    public Constitution(String government, String docKind, AdoptedVia adoptedVia, long adoptedAt) {
        this.government = government;
        this.docKind = docKind;
        this.adoptedVia = adoptedVia;
        this.adoptedAt = adoptedAt;
    }

    // Identity (government, doc kind, provenance, adoption time) is set once
    // by the constructor — at adoption, at store load, and in snapshot() —
    // and never mutated afterwards (the 1.6.11 pass removed the four
    // never-called setters that suggested otherwise).
    public String government() { return government; }
    public String docKind() { return docKind; }
    public AdoptedVia adoptedVia() { return adoptedVia; }
    public long adoptedAt() { return adoptedAt; }
    public List<Amendment> amendments() { return amendments; }
    public List<Constitution> archived() { return archived; }
    public boolean reviewPending() { return reviewPending; }
    public void setReviewPending(boolean v) { this.reviewPending = v; }
    public PendingAmendment pendingAmendment() { return pendingAmendment; }
    public void setPendingAmendment(PendingAmendment v) { this.pendingAmendment = v; }
    public int sunsetExtensions() { return sunsetExtensions; }
    public void setSunsetExtensions(int v) { this.sunsetExtensions = v; }

    /** Republic ban article (Justice §J13 gate input): an amendment banning private prisons. */
    public boolean republicBanArticle() {
        for (Amendment a : amendments) {
            if (a.article() != null && a.article().equalsIgnoreCase("private-prisons")
                    && a.text() != null && a.text().toLowerCase().contains("ban")) {
                return true;
            }
        }
        return false;
    }

    /** Deep copy used when archiving on government change (archived copies carry no nested archives). */
    public Constitution snapshot() {
        Constitution c = new Constitution(government, docKind, adoptedVia, adoptedAt);
        c.amendments.addAll(amendments);
        c.sunsetExtensions = sunsetExtensions;
        return c;
    }
}

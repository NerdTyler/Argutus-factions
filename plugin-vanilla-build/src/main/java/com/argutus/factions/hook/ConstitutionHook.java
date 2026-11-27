package com.argutus.factions.hook;

import com.argutus.factions.FactionManager;
import com.argutus.factions.logic.ConstitutionMath;
import com.argutus.factions.model.Constitution;
import com.argutus.factions.model.Faction;

import java.util.UUID;

/**
 * Constitution gate API (v1.4.0) - the house reflective-hook pattern.
 * Other plugins (Justice law-editor/sentencing, Phase 9 crisis runtime)
 * read a faction's constitutional gates through here; every answer
 * delegates to ConstitutionMath with the faction's CURRENT government
 * plus its live amendment record (e.g. a republic private-prison ban).
 */
public final class ConstitutionHook {

    /** Immutable view of one faction's constitutional gates. */
    public record ConstitutionView(String factionId, String government, String docKind,
                                   double nationalizationCashFraction,
                                   boolean imprisonmentAllowed, boolean courtReviewPower,
                                   boolean reviewPending) {
        public boolean statusOffenseAllowed(String offenseId) {
            return ConstitutionMath.statusOffenseAllowed(government, offenseId);
        }
    }

    private final FactionManager manager;

    public ConstitutionHook(FactionManager manager) {
        this.manager = manager;
    }

    public ConstitutionView constitutionOf(UUID factionId) {
        Faction f = manager.byId(factionId);
        if (f == null) return null;
        Constitution c = f.constitution();
        String gov = f.governmentId();
        return new ConstitutionView(f.id().toString(), gov,
                c != null ? c.docKind() : ConstitutionMath.docKind(gov).name(),
                ConstitutionMath.nationalizationCashFraction(gov),
                ConstitutionMath.imprisonmentAllowed(gov),
                ConstitutionMath.courtReviewPower(gov),
                c != null && c.reviewPending());
    }

    public boolean statusOffenseAllowed(UUID factionId, String offenseId) {
        Faction f = manager.byId(factionId);
        return f != null && ConstitutionMath.statusOffenseAllowed(f.governmentId(), offenseId);
    }

    public boolean privatePrisonAllowed(UUID factionId, boolean banArticleOverride) {
        Faction f = manager.byId(factionId);
        if (f == null) return false;
        boolean ban = banArticleOverride
                || (f.constitution() != null && f.constitution().republicBanArticle());
        return ConstitutionMath.privatePrisonAllowed(f.governmentId(), ban);
    }

    public boolean commutationAllowed(UUID factionId, boolean seriousOffense) {
        Faction f = manager.byId(factionId);
        return f != null && ConstitutionMath.commutationAllowed(f.governmentId(), seriousOffense);
    }

    public boolean imprisonmentAllowed(UUID factionId) {
        Faction f = manager.byId(factionId);
        return f != null && ConstitutionMath.imprisonmentAllowed(f.governmentId());
    }

    public boolean courtReviewPower(UUID factionId) {
        Faction f = manager.byId(factionId);
        return f != null && ConstitutionMath.courtReviewPower(f.governmentId());
    }

    public double nationalizationCashFraction(UUID factionId) {
        Faction f = manager.byId(factionId);
        return f == null ? 0.0 : ConstitutionMath.nationalizationCashFraction(f.governmentId());
    }
}

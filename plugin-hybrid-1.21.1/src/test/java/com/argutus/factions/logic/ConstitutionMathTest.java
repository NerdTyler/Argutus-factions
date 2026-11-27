package com.argutus.factions.logic;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
import com.argutus.factions.logic.ConstitutionMath.*;
/** Constitutional gates (SPEC addendum 2026-11-27). Values must match Justice §J2/J13 + Companies §17. */
class ConstitutionMathTest {
    @Test void docKinds() {
        assertEquals(DocKind.BINDING, ConstitutionMath.docKind("republic"));
        assertEquals(DocKind.LEADER_OVERRIDDEN, ConstitutionMath.docKind("fascist"));
        assertEquals(DocKind.CHARTER_WEB, ConstitutionMath.docKind("feudal"));
        assertEquals(DocKind.UNWRITTEN, ConstitutionMath.docKind("warband"));
        assertEquals(DocKind.NONE, ConstitutionMath.docKind("anarchist"));
        assertTrue(ConstitutionMath.binds("republic"));
        assertFalse(ConstitutionMath.binds("fascist")); // the Leader article overrides — it does not bind him
        assertFalse(ConstitutionMath.binds("warband"));
    }
    @Test void articleGatesMatchJustice() {
        assertFalse(ConstitutionMath.statusOffenseAllowed("republic", "sedition"));
        assertTrue(ConstitutionMath.statusOffenseAllowed("theocracy", "heresy"));
        assertTrue(ConstitutionMath.statusOffenseAllowed("junta", "sedition"));
        assertTrue(ConstitutionMath.statusOffenseAllowed("republic", "theft"));
        assertFalse(ConstitutionMath.privatePrisonAllowed("collective", false));
        assertFalse(ConstitutionMath.privatePrisonAllowed("republic", true));
        assertTrue(ConstitutionMath.privatePrisonAllowed("republic", false));
        assertFalse(ConstitutionMath.commutationAllowed("collective", true));
        assertTrue(ConstitutionMath.commutationAllowed("oligarchy", true));
        assertFalse(ConstitutionMath.imprisonmentAllowed("anarchist"));
    }
    @Test void compensationFloorsMatchCompanies17() {
        assertEquals(1.0, ConstitutionMath.nationalizationCashFraction("republic"), 0.001);  // mandatory 100% market cash
        assertEquals(0.2, ConstitutionMath.nationalizationCashFraction("fascist"), 0.001);   // book value: 20% cash / 80% bonds
        assertEquals(0.1, ConstitutionMath.nationalizationCashFraction("junta"), 0.001);     // token 10%
        assertEquals(1.0, ConstitutionMath.nationalizationCashFraction("oligarchy"), 0.001); // highest floors
        assertEquals(0.0, ConstitutionMath.nationalizationCashFraction("warband"), 0.001);   // spoils
        assertFalse(ConstitutionMath.hasNationalizationPower("anarchist"));
        assertTrue(ConstitutionMath.hasNationalizationPower("warband"));
        assertTrue(ConstitutionMath.contractSanctityEntrenched("oligarchy"));
        assertFalse(ConstitutionMath.contractSanctityEntrenched("fascist"));
    }
    @Test void reviewAndAmendment() {
        assertTrue(ConstitutionMath.courtReviewPower("republic"));
        assertTrue(ConstitutionMath.courtReviewPower("theocracy"));
        assertFalse(ConstitutionMath.courtReviewPower("fascist"));
        assertFalse(ConstitutionMath.courtReviewPower("junta"));
        assertEquals(AmendmentRule.SUPERMAJORITY_DELAY, ConstitutionMath.amendmentRule("republic"));
        assertEquals(AmendmentRule.LEADER_DECREE, ConstitutionMath.amendmentRule("fascist"));
        assertEquals(AmendmentRule.OATH_RENEGOTIATION, ConstitutionMath.amendmentRule("feudal"));
        assertEquals(AmendmentRule.TENET_BOUND, ConstitutionMath.amendmentRule("theocracy"));
    }
    @Test void eternityClauses() {
        assertTrue(ConstitutionMath.isEternityClause("republic", "elections"));
        assertTrue(ConstitutionMath.isEternityClause("republic", "no-status-crimes"));
        assertFalse(ConstitutionMath.isEternityClause("republic", "tax-band"));
        assertTrue(ConstitutionMath.isEternityClause("oligarchy", "contract-sanctity"));
        assertTrue(ConstitutionMath.isEternityClause("theocracy", "tenets"));
        assertFalse(ConstitutionMath.isEternityClause("fascist", "elections")); // nothing is eternal under the Leader article
    }
    @Test void crisisClassification() {
        assertEquals(CoupClass.RESTORATION, ConstitutionMath.classifyCoup("republic", true));
        assertEquals(CoupClass.TREASON, ConstitutionMath.classifyCoup("republic", false));
        assertEquals(CoupClass.CUSTOM, ConstitutionMath.classifyCoup("warband", true));  // nothing to break
        assertEquals(CoupClass.CUSTOM, ConstitutionMath.classifyCoup("fascist", true));  // paper doesn't bind him
        assertEquals(0.5, ConstitutionMath.coupGrievanceMultiplier(CoupClass.RESTORATION), 0.001);
        assertEquals(1.0, ConstitutionMath.coupGrievanceMultiplier(CoupClass.TREASON), 0.001);
        assertTrue(ConstitutionMath.legitimacyCostPerViolation("republic")
                > ConstitutionMath.legitimacyCostPerViolation("fascist"));
    }
}

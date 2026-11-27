package com.argutus.factions.logic;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
import com.argutus.factions.model.Constitution;
import java.util.List;
/** Constitution generation + records (v1.4.0): docKind per government, six books, eternity, round-trip. */
class ConstitutionGenerationTest {
    static final String[] GOVS = {"monarchy","republic","theocracy","oligarchy","warband","collective",
            "fascist","junta","anarchist","feudal","technocracy"};
    @Test void docKindForAllEleven() {
        for (String g : GOVS) {
            Constitution c = ConstitutionText.generate(g, Constitution.AdoptedVia.FOUNDING, 123L);
            assertEquals(ConstitutionMath.docKind(g).name(), c.docKind(), g);
            assertEquals(g, c.government());
            assertEquals(Constitution.AdoptedVia.FOUNDING, c.adoptedVia());
            assertEquals(123L, c.adoptedAt());
        }
        assertEquals("UNWRITTEN", ConstitutionText.generate("warband", Constitution.AdoptedVia.FOUNDING, 0).docKind());
        assertEquals("NONE", ConstitutionText.generate("anarchist", Constitution.AdoptedVia.FOUNDING, 0).docKind());
        assertEquals("CHARTER_WEB", ConstitutionText.generate("feudal", Constitution.AdoptedVia.FOUNDING, 0).docKind());
    }
    @Test void sixBooksTwoToFourArticlesEach() {
        for (String g : GOVS) {
            for (int book = 1; book <= 6; book++) {
                List<ConstitutionText.ArticleDef> arts = ConstitutionText.book(g, book);
                assertTrue(arts.size() >= 2 && arts.size() <= 4, g + " book " + book + " has " + arts.size());
                for (var a : arts) {
                    assertFalse(a.text().isBlank(), g + "/" + a.id());
                    assertTrue(a.citation().startsWith("Art. " + ConstitutionText.roman(book) + "."), a.citation());
                }
            }
        }
    }
    @Test void eternityArticlesExistWhereEntrenched() {
        // The eternity ids ConstitutionMath protects must be real articles in those governments.
        assertTrue(ConstitutionText.bookOf("republic", "elections") == 1);
        assertTrue(ConstitutionText.bookOf("republic", "jury-trial") == 3);
        assertTrue(ConstitutionText.bookOf("republic", "no-status-crimes") == 2);
        assertTrue(ConstitutionText.bookOf("oligarchy", "compensation-floor") == 4);
        assertTrue(ConstitutionText.bookOf("oligarchy", "contract-sanctity") == 4);
        assertTrue(ConstitutionText.bookOf("theocracy", "tenets") == 5);
        assertTrue(ConstitutionMath.isEternityClause("theocracy", "tenets"));
        assertEquals(0, ConstitutionText.bookOf("republic", "no-such-article"));
    }
    @Test void amendmentAndArchiveRoundTrip() {
        Constitution c = ConstitutionText.generate("republic", Constitution.AdoptedVia.MIGRATION, 5L);
        c.setReviewPending(true);
        c.amendments().add(new Constitution.Amendment("tax-band", "Rates sit between 5 and 20 percent.", "SUPERMAJORITY_DELAY", 9L));
        c.amendments().add(new Constitution.Amendment("private-prisons", "Private prisons are a ban on profiting from cells.", "SUPERMAJORITY_DELAY", 10L));
        assertTrue(c.republicBanArticle()); // the Justice gate input flips with the record
        Constitution snap = c.snapshot();
        assertEquals(2, snap.amendments().size());
        assertEquals("tax-band", snap.amendments().get(0).article());
        Constitution next = ConstitutionText.generate("monarchy", Constitution.AdoptedVia.CONVENTION, 20L);
        next.archived().add(snap);
        assertEquals(1, next.archived().size());
        assertEquals("republic", next.archived().get(0).government());
        assertEquals("CHARTER", next.docKind());
        // Pending amendment record round-trips its fields.
        c.setPendingAmendment(new Constitution.PendingAmendment("war", "War needs two readings.", "SUPERMAJORITY_DELAY", 99L, "Ada"));
        assertEquals(99L, c.pendingAmendment().applyAt());
        assertEquals("Ada", c.pendingAmendment().proposer());
    }
}

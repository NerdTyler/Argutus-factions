package com.argutus.factions.logic;

import com.argutus.factions.model.Constitution;

import java.util.ArrayList;
import java.util.List;

/**
 * The article table (v1.4.0). SPEC: "CONSTITUTIONS — implementation
 * (v1.4.0)" addendum. Six books, 2-4 short player-readable
 * articles per book, generated from the government. Article ids are
 * stable slugs; the eternity-clause ids from ConstitutionMath
 * (elections, jury-trial, no-status-crimes, tenets, compensation-floor,
 * contract-sanctity) appear verbatim where that government has them.
 * Pure logic - no Bukkit types.
 */
public final class ConstitutionText {

    private ConstitutionText() {}

    public record ArticleDef(String id, int book, int number, String title, String text) {
        public String citation() { return "Art. " + roman(book) + "." + number; }
    }

    public static final String[] BOOK_TITLES = {
            "", "Government & Succession", "Rights", "Law & Justice",
            "Property & Economy", "Faith", "Military"};

    public static String roman(int n) {
        return switch (n) { case 1 -> "I"; case 2 -> "II"; case 3 -> "III";
            case 4 -> "IV"; case 5 -> "V"; case 6 -> "VI"; default -> "?"; };
    }

    private static String display(String gov) {
        return switch (gov) {
            case "monarchy" -> "Crown"; case "republic" -> "Republic"; case "theocracy" -> "Church";
            case "oligarchy" -> "Board"; case "warband" -> "Warband"; case "collective" -> "Collective";
            case "fascist" -> "Leader"; case "junta" -> "Command"; case "anarchist" -> "Commune";
            case "feudal" -> "Pact"; case "technocracy" -> "Directorate"; default -> "Faction";
        };
    }

    /** Generate a fresh constitution for a government. */
    public static Constitution generate(String governmentId, Constitution.AdoptedVia via, long now) {
        String gov = governmentId == null ? "monarchy" : governmentId.trim().toLowerCase();
        return new Constitution(gov, ConstitutionMath.docKind(gov).name(), via, now);
    }

    /** All articles for a government, in book order. Every book has 2-4 articles. */
    public static List<ArticleDef> articles(String governmentId) {
        String gov = governmentId == null ? "monarchy" : governmentId.trim().toLowerCase();
        List<ArticleDef> out = new ArrayList<>();
        // Book I - Government & Succession
        out.add(a(gov, 1, 1, "government", "Form of rule",
                "This faction is governed as a " + gov + ", led through its " + display(gov) + "."));
        out.add(a(gov, 1, 2, "succession", "Succession",
                gov.equals("warband") ? "The Warlord holds the band until a challenger takes it by right of arms."
                : gov.equals("republic") || gov.equals("collective") ? "When the leader is gone 30 days, the members elect the next leader; a named heir takes precedence if one is set."
                : gov.equals("monarchy") ? "The Crown passes to the named heir, else down the heir chain to the longest-serving officer."
                : "When the leader is gone 30 days, leadership passes by the succession rule of this government; a named heir takes precedence."));
        if (gov.equals("republic")) out.add(a(gov, 1, 3, "elections", "Elections",
                "Leaders are chosen by member election for a fixed term. This article is entrenched and cannot be amended away."));
        if (gov.equals("junta")) out.add(a(gov, 1, 3, "sunset", "Emergency sunset",
                "This provisional charter rules by emergency extension; each council extension is counted and recorded."));
        // Book II - Rights
        out.add(a(gov, 2, 1, "membership", "Membership",
                "Members may speak in faction chat, hold rank, and leave freely unless lawfully exiled."));
        out.add(a(gov, 2, 2, "petition", "Petition",
                gov.equals("anarchist") ? "Anyone may raise anything with anyone. Nothing here binds anyone - that is the point."
                : "Members may petition the " + display(gov) + " and be heard before a decision that names them."));
        if (gov.equals("republic")) out.add(a(gov, 2, 3, "no-status-crimes", "No status crimes",
                "No member may be punished for belief, faith, or speech alone. This article is entrenched."));
        // Book III - Law & Justice
        out.add(a(gov, 3, 1, "offenses", "Offenses",
                ConstitutionMath.statusOffenseAllowed(gov, "sedition")
                        ? "Treason and sedition against the faction are punishable offenses."
                        : "Offenses are acts, not statuses: theft, griefing, and betrayal in war are punishable; belief is not."));
        if (gov.equals("republic")) out.add(a(gov, 3, 2, "jury-trial", "Jury trial",
                "The accused face a jury of members, not a decree. This article is entrenched."));
        else out.add(a(gov, 3, 2, "trial", "Trial",
                gov.equals("anarchist") ? "There are no courts and no sentences; wrongs are settled by restitution agreed face to face."
                : "The accused are told the charge and may answer it before sentence is passed."));
        out.add(a(gov, 3, 3, "imprisonment", "Imprisonment",
                gov.equals("anarchist") ? "Imprisonment does not exist here. Restitution is the only remedy."
                : gov.equals("collective") ? "Imprisonment is a public sentence only; no private prisons may hold members."
                : "Lawful sentences may include imprisonment; commutation follows the rules of this government."));
        // Book IV - Property & Economy
        if (gov.equals("oligarchy")) {
            out.add(a(gov, 4, 1, "compensation-floor", "Compensation floor",
                    "Seized property is paid for in full, in cash, at market value. This article is entrenched."));
            out.add(a(gov, 4, 2, "contract-sanctity", "Contract sanctity",
                    "Contracts and escrow are sacred: the state does not rewrite a signed deal. This article is entrenched."));
        } else {
            out.add(a(gov, 4, 1, "nationalization", "Nationalization",
                    gov.equals("anarchist") ? "There is no state, so there is no seizure power. What is yours stays yours."
                    : gov.equals("warband") ? "Spoils law: what the band takes in war is the band's. No compensation article exists."
                    : "Property taken for the faction is compensated at no less than the constitutional cash fraction of market value."));
            out.add(a(gov, 4, 2, "contracts", "Contracts",
                    "Deals made in the faction's name are honoured by the faction."));
        }
        out.add(a(gov, 4, 3, "private-prisons", "Private prisons",
                gov.equals("collective") || gov.equals("anarchist") ? "Private imprisonment is forbidden."
                : "Company-run imprisonment follows the Justice gates of this constitution."));
        // Book V - Faith
        if (gov.equals("theocracy")) out.add(a(gov, 5, 1, "tenets", "The tenets",
                "The state faith's tenets sit ABOVE this document and can never be amended away. This article is entrenched."));
        out.add(a(gov, 5, gov.equals("theocracy") ? 2 : 1, "faith", "Faith",
                gov.equals("theocracy") ? "The state faith guides law and war; its clergy hold the council."
                : gov.equals("warband") ? "The band honours its own rites. No priest rules the Warlord."
                : "Members keep their own faiths; the faction takes no side except in a declared religious war."));
        out.add(a(gov, 5, gov.equals("theocracy") ? 3 : 2, "settlement", "Settlement",
                "Faithful settlement and holy ground follow the faith's authority where this constitution grants it."));
        // Book VI - Military
        out.add(a(gov, 6, 1, "war", "War powers",
                "War is declared by the authority this government names, and every declaration is recorded."));
        out.add(a(gov, 6, 2, "defense", "Defense",
                "Every member owes the faction defense of its claims when war comes."));
        if (gov.equals("warband")) out.add(a(gov, 6, 3, "challenge-right", "Challenge-right",
                "Any warrior may challenge for leadership. The band follows the winner. This is the whole law of succession here."));
        return out;
    }

    private static ArticleDef a(String gov, int book, int num, String id, String title, String text) {
        return new ArticleDef(id, book, num, title, text);
    }

    public static List<ArticleDef> book(String governmentId, int book) {
        List<ArticleDef> out = new ArrayList<>();
        for (ArticleDef d : articles(governmentId)) if (d.book() == book) out.add(d);
        return out;
    }

    /** Book number (1-6) an article id belongs to for a government, or 0 if unknown. */
    public static int bookOf(String governmentId, String articleId) {
        if (articleId == null) return 0;
        for (ArticleDef d : articles(governmentId)) {
            if (d.id().equalsIgnoreCase(articleId.trim())) return d.book();
        }
        return 0;
    }

    /** One-line flavour note for the document kind, shown under the title. */
    public static String docKindNote(ConstitutionMath.DocKind kind) {
        return switch (kind) {
            case BINDING -> "A binding constitution: entrenched articles cannot be amended away.";
            case CHARTER -> "A crown charter: granted by the Crown, who remains its source.";
            case ASSEMBLY -> "An assembly document: the members amend it by supermajority.";
            case SUBORDINATE -> "Subordinate to the tenets of the state faith, which sit above it.";
            case CHARTER_REVIEW -> "A charter under scheduled council-score review.";
            case PROPERTY_FIRST -> "Property is entrenched above persons in this charter.";
            case LEADER_OVERRIDDEN -> "A paper constitution - the Leader article overrides it.";
            case PROVISIONAL -> "A provisional emergency charter, kept alive by counted extensions.";
            case CHARTER_WEB -> "Not one document: a web of per-fief charters bound by the oath-chain (summary shown).";
            case UNWRITTEN -> "UNWRITTEN: the warband's oral code. Nothing is entrenched because nothing is written.";
            case NONE -> "NON-BINDING: principles the commune holds by consent. Nothing here coerces anyone.";
        };
    }
}

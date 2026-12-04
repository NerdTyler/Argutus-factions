package com.argutus.factions.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Territory alerts (1.6.13, Tyler's order 2026-12-03): the pure
 * boundary-crossing logic behind the personal action-bar line a player
 * gets when they enter or leave claimed land.
 *
 * A position's TERRITORY is two levels: the FACTION owning the chunk
 * (FactionManager.claimOwnerAt) and the COMPANY claiming the chunk
 * (CompanyManager.companyAt via CompaniesHook). A company claim sits ON
 * land — usually a faction's (its landlord), sometimes wilderness — so
 * the two levels are independent facts, and a chunk can carry both.
 *
 * PRECEDENCE (the one notification path): the company level is the
 * inner, more specific territory and takes the headline. When the
 * company level changes, its lines are the notification; the faction
 * level is announced only when the player ends the crossing OFF company
 * land (so stepping off a company plot into a DIFFERENT faction's bare
 * land still names the faction entered, while a landlord change under
 * an unchanged company is silent — you never left company land).
 * Owners compare by id only: a rename under a standing player is not a
 * border crossing. Wilderness has no "entered" line of its own —
 * leaving the last claim says so ("Left X territory"), and that is the
 * whole of it.
 *
 * Lines are raw &-coded strings (FactionManager.color idiom); the
 * listener renders them on the action bar. At most two lines, leave
 * before enter, so a direct A-to-B crossing reads in travel order.
 */
public final class TerritoryLogic {

    private TerritoryLogic() {
    }

    /** One claim owner at one level; a null id is "no owner" (wilderness at that level). */
    public record Owner(UUID id, String name) {
        public static final Owner NONE = new Owner(null, null);

        public boolean present() {
            return id != null;
        }
    }

    /** The two-level territory of one chunk. */
    public record Territory(Owner faction, Owner company) {
        public static final Territory WILDERNESS = new Territory(Owner.NONE, Owner.NONE);

        public Territory {
            if (faction == null) faction = Owner.NONE;
            if (company == null) company = Owner.NONE;
        }
    }

    /** Owners are the same when their ids match — names are display only. */
    public static boolean sameOwner(Owner a, Owner b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (a.id() == null || b.id() == null) return a.id() == b.id();
        return a.id().equals(b.id());
    }

    public static boolean sameTerritory(Territory a, Territory b) {
        return sameOwner(a.faction(), b.faction()) && sameOwner(a.company(), b.company());
    }

    /**
     * The ordered action-bar lines for moving from one territory to
     * another. Empty when the territory did not change (the no-spam
     * rule: movement inside one claim never notifies).
     */
    public static List<String> transition(Territory from, Territory to) {
        if (from == null) from = Territory.WILDERNESS;
        if (to == null) to = Territory.WILDERNESS;
        List<String> lines = new ArrayList<>(2);
        if (!sameOwner(from.company(), to.company())) {
            if (from.company().present()) lines.add(leaveLine(from.company(), false));
            if (to.company().present()) lines.add(enterLine(to.company(), false));
        }
        if (!sameOwner(from.faction(), to.faction()) && !to.company().present()) {
            if (from.faction().present() && !from.company().present()) {
                lines.add(leaveLine(from.faction(), true));
            }
            if (to.faction().present()) {
                lines.add(enterLine(to.faction(), true));
            }
        }
        return lines;
    }

    /** "Entered <Name> territory" (faction) / "Entered <Name> land" (company). */
    public static String enterLine(Owner owner, boolean faction) {
        return "&eEntered &6" + owner.name() + (faction ? " &eterritory" : " &eland");
    }

    /** "Left <Name> territory" (faction) / "Left <Name> land" (company). */
    public static String leaveLine(Owner owner, boolean faction) {
        return "&7Left &6" + owner.name() + (faction ? " &7territory" : " &7land");
    }
}

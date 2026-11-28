package com.argutus.factions.gui;

import com.argutus.factions.ArgutusFactions;
import com.argutus.factions.FactionManager;
import com.argutus.factions.gov.GovernmentModule;
import com.argutus.factions.logic.ClaimMap;
import com.argutus.factions.logic.GuiAccess;
import com.argutus.factions.logic.GuiMath;
import com.argutus.factions.model.Faction;
import com.argutus.factions.model.Rank;
import com.argutus.factions.model.Relation;
import com.argutus.factions.model.SpyAction;
import com.argutus.factions.model.Vote;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.AnvilInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Full management GUI for ArgutusFactions (Tyler's GUI mandate, 2026-11-27):
 * every player-facing management action from /f is mirrored here - hub,
 * members/roles, treasury & taxes, claims, government & doctrines,
 * diplomacy, politics & espionage, voting.
 *
 * The GUI is a presentation layer only: every click dispatches through
 * FCommand.guiAction, i.e. the exact command handlers, which enforce all
 * rank/government rules. Display gating (GuiAccess) only hides buttons a
 * player could not use anyway; it never grants power.
 *
 * Free-text inputs (faction name, rename, description, secession name) use
 * an anvil rename field - still a GUI, never a chat command.
 */
public final class FactionMenu implements Listener {

    public enum Panel {
        HUB, FACTION_LIST, FACTION_INFO, MEMBERS, MEMBER_DETAIL, PICKER,
        TREASURY, AMOUNT, SETTAX, CLAIMS, CLAIMS_LIST, CLAIM_MAP, GOVERNMENT, GOV_LIST,
        GOV_DETAIL, TITLES, DOCTRINES, DIPLOMACY, RELATION, POLITICS,
        SPY_ACTIONS, SPY_TARGETS, VOTE, INFO, CONFIRM, MILITARY, WAR_ORDERS, COUP_APPROACH, TRADITIONS, DIPLOMACY_FORM, LETTER_CHANNEL
    }

    public enum AnvilMode { CREATE, RENAME, DESC, SECEDE }

    public static final class Holder implements InventoryHolder {
        final Panel panel;
        int page;
        UUID targetPlayer;
        UUID targetFaction;
        String mode;    // picker mode / amount mode / spy action id
        String payload; // gov id for GOV_DETAIL

        Holder(Panel panel) {
            this.panel = panel;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static final class AnvilHolder implements InventoryHolder {
        final AnvilMode mode;

        AnvilHolder(AnvilMode mode) {
            this.mode = mode;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private record ConfirmState(String title, List<String> lines, Runnable onConfirm, Panel back) {
    }

    private record InfoState(String title, List<String> lines, Panel back) {
    }

    private static final int PAGE_SIZE = 45;

    private final ArgutusFactions plugin;
    private final NamespacedKey actionKey;
    private final Map<UUID, ConfirmState> confirms = new HashMap<>();
    private final Map<UUID, InfoState> infos = new HashMap<>();

    public FactionMenu(ArgutusFactions plugin) {
        this.plugin = plugin;
        this.actionKey = new NamespacedKey(plugin, "menu_action");
    }

    private FactionManager m() {
        return plugin.manager();
    }

    /** Run a management action through the real command handlers. */
    private void act(Player player, String... args) {
        plugin.fcommand().guiAction(player, args);
    }

    /** Reopen a panel next tick (after a dispatched action changed state). */
    private void reopen(Player player, Panel panel) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                openPanel(player, panel, new Holder(panel));
            }
        });
    }

    private void reopen(Player player, Panel panel, Holder holder) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                openPanel(player, panel, holder);
            }
        });
    }

    // ------------------------------------------------------------------
    // Item helpers (house style, same as PickMenu)
    // ------------------------------------------------------------------

    private ItemStack item(Material material, String name, List<String> lore, String action) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(FactionManager.color(name));
            List<String> colored = new ArrayList<>();
            for (String line : lore) {
                colored.add(FactionManager.color(line.startsWith("&") ? line : "&7" + line));
            }
            meta.setLore(colored);
            if (action != null) {
                meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private ItemStack head(UUID playerId, String name, List<String> lore, String action) {
        ItemStack stack = new ItemStack(Material.PLAYER_HEAD);
        if (stack.getItemMeta() instanceof SkullMeta skull) {
            skull.setOwningPlayer(Bukkit.getOfflinePlayer(playerId));
            skull.setDisplayName(FactionManager.color(name));
            List<String> colored = new ArrayList<>();
            for (String line : lore) {
                colored.add(FactionManager.color(line.startsWith("&") ? line : "&7" + line));
            }
            skull.setLore(colored);
            if (action != null) {
                skull.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
            }
            stack.setItemMeta(skull);
        }
        return stack;
    }

    private String actionOf(ItemStack stack) {
        if (stack == null || stack.getItemMeta() == null) {
            return null;
        }
        return stack.getItemMeta().getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
    }

    private ItemStack backItem(Panel ignored) {
        return item(Material.ARROW, "&e< Back", List.of("Return to the previous panel."), "nav:back");
    }

    private ItemStack closeItem() {
        return item(Material.BARRIER, "&cClose", List.of("Close the menu."), "nav:close");
    }

    /** Fill a 54-slot list inventory: content rows 0-44, nav row with prev/back/next. */
    private void fillList(Inventory inv, List<ItemStack> items, int page) {
        int p = GuiMath.clampPage(page, items.size(), PAGE_SIZE);
        List<ItemStack> slice = GuiMath.pageSlice(items, p, PAGE_SIZE);
        for (int i = 0; i < slice.size(); i++) {
            inv.setItem(i, slice.get(i));
        }
        int pages = GuiMath.pageCount(items.size(), PAGE_SIZE);
        if (p > 0) {
            inv.setItem(45, item(Material.ARROW, "&e< Previous page", List.of(), "nav:prev"));
        }
        inv.setItem(49, item(Material.PAPER, "&ePage " + (p + 1) + " of " + pages,
                List.of("Back to the faction hub."), "nav:back"));
        if (p < pages - 1) {
            inv.setItem(53, item(Material.ARROW, "&eNext page >", List.of(), "nav:next"));
        }
    }

    private Inventory open(Player player, Holder holder, int size, String title) {
        Inventory inv = Bukkit.createInventory(holder, size, FactionManager.color(title));
        player.openInventory(inv);
        return inv;
    }

    // ------------------------------------------------------------------
    // Panel dispatch
    // ------------------------------------------------------------------

    public void openHub(Player player) {
        openPanel(player, Panel.HUB, new Holder(Panel.HUB));
    }

    private void openPanel(Player player, Panel panel, Holder holder) {
        switch (panel) {
            case HUB -> openHubPanel(player);
            case FACTION_LIST -> openFactionList(player, holder);
            case FACTION_INFO -> openFactionInfo(player, holder);
            case MEMBERS -> openMembers(player, holder);
            case MEMBER_DETAIL -> openMemberDetail(player, holder);
            case PICKER -> openPicker(player, holder);
            case TREASURY -> openTreasury(player);
            case AMOUNT -> openAmount(player, holder);
            case SETTAX -> openSetTax(player);
            case CLAIMS -> openClaims(player);
            case CLAIMS_LIST -> openClaimsList(player, holder);
            case CLAIM_MAP -> openClaimMap(player);
            case GOVERNMENT -> openGovernment(player);
            case GOV_LIST -> openGovList(player);
            case GOV_DETAIL -> openGovDetail(player, holder);
            case TITLES -> openTitles(player);
            case DOCTRINES -> openDoctrines(player);
            case DIPLOMACY -> openDiplomacy(player, holder);
            case RELATION -> openRelation(player, holder);
            case POLITICS -> openPolitics(player);
            case MILITARY -> openMilitary(player);
            case WAR_ORDERS -> openWarOrders(player);
            case COUP_APPROACH -> openCoupApproach(player);
            case TRADITIONS -> openTraditions(player, holder);
            case DIPLOMACY_FORM -> openDiplomacyForm(player, holder);
            case LETTER_CHANNEL -> openLetterChannel(player, holder);
            case SPY_ACTIONS -> openSpyActions(player);
            case SPY_TARGETS -> openSpyTargets(player, holder);
            case VOTE -> openVote(player);
            case INFO -> openInfoPanel(player);
            case CONFIRM -> openConfirmPanel(player);
        }
    }

    private Panel backTarget(Panel panel) {
        return switch (panel) {
            case FACTION_INFO -> Panel.FACTION_LIST;
            case MEMBER_DETAIL, PICKER -> Panel.MEMBERS;
            case AMOUNT, SETTAX -> Panel.TREASURY;
            case CLAIM_MAP -> Panel.CLAIMS;
            case SPY_TARGETS -> Panel.SPY_ACTIONS;
            case MILITARY, WAR_ORDERS -> Panel.HUB;
            case COUP_APPROACH -> Panel.POLITICS;
            case TRADITIONS -> Panel.HUB;
            case DIPLOMACY_FORM, LETTER_CHANNEL -> Panel.DIPLOMACY;
            case RELATION -> Panel.DIPLOMACY;
            case GOV_DETAIL -> Panel.GOV_LIST;
            default -> Panel.HUB;
        };
    }

    // ------------------------------------------------------------------
    // Hub
    // ------------------------------------------------------------------

    private void openHubPanel(Player player) {
        Faction f = m().factionOf(player.getUniqueId());
        if (f == null) {
            openHubFactionless(player);
            return;
        }
        Rank rank = f.rankOf(player.getUniqueId());
        Holder holder = new Holder(Panel.HUB);
        Inventory inv = open(player, holder, 54, "&6" + f.name() + " &7- " + m().governmentDisplay(f));
        inv.setItem(4, item(Material.WHITE_BANNER, "&6" + f.name() + " &7- " + f.title(),
                overviewLines(player, f), null));
        int slot = 19;
        inv.setItem(slot++, item(Material.PLAYER_HEAD, "&eMembers &7(" + f.memberCount() + "/" + m().memberCap(f) + ")",
                List.of("Ranks, invites, kicks, promotions."), "panel:MEMBERS"));
        inv.setItem(slot++, item(Material.GOLD_INGOT, "&eTreasury &7(" + FactionManager.money(f.treasury().balance()) + ")",
                List.of("Deposit, withdraw, taxes."), "panel:TREASURY"));
        inv.setItem(slot++, item(Material.GRASS_BLOCK, "&eClaims &7(" + f.claimCount() + "/" + m().claimLimit(f) + ")",
                List.of("Claim land, set home, overclaim."), "panel:CLAIMS"));
        inv.setItem(slot++, item(Material.WRITABLE_BOOK, "&eGovernment",
                List.of("Government, title, doctrine, composition."), "panel:GOVERNMENT"));
        inv.setItem(slot++, item(Material.FILLED_MAP, "&eDiplomacy",
                List.of("Alliances, truces, war."), "panel:DIPLOMACY"));
        inv.setItem(slot, item(Material.ENDER_EYE, "&ePolitics & Espionage",
                List.of("Coups, the Watch, spies, exile."), "panel:POLITICS"));
        inv.setItem(32, item(Material.IRON_SWORD, "&eMilitary & War",
                List.of("Enlistment, ranks, payroll, postings, musters, dispatch, prestige" + (f.military().approachActive() ? " - THE APPROACH AWAITS" : "") + "."), "panel:MILITARY"));
        inv.setItem(34, item(Material.WRITTEN_BOOK, "&eConstitution",
                List.of("Read your faction's constitution (or /f constitution).",
                        f.constitution() != null && f.constitution().reviewPending()
                                ? "&6Drafted by migration - read it once to clear the highlight." : "Amendments: /f constitution amend"),
                "do:constitution"));
        inv.setItem(36, item(Material.BOOK, "&eTraditions &7(" + f.traditions().size() + "/" + m().traditionSlots(f) + ")",
                List.of("Who your faction IS: held traditions, deed progress,",
                        "available traditions, replacement, visibility (R39)."), "panel:TRADITIONS"));
        slot = 37;
        Vote v = m().activeVoteFor(f);
        if (v != null) {
            inv.setItem(slot++, item(Material.PAPER, "&e&lACTIVE VOTE: &f" + v.description(),
                    List.of(v.yesCount() + " yes / " + v.noCount() + " no so far.", "Click to vote."), "panel:VOTE"));
        }
        GovernmentModule gov = m().govOf(f);
        if (gov != null && gov.homeTeleportAllowed()) {
            inv.setItem(slot++, item(Material.RED_BED, "&eFaction Home",
                    List.of("Teleport to the faction home."), "do:home"));
        }
        FactionManager.ChatMode mode = m().chatModes().getOrDefault(player.getUniqueId(), FactionManager.ChatMode.PUBLIC);
        inv.setItem(slot++, item(Material.NAME_TAG, "&eChat: " + mode.name().toLowerCase(),
                List.of("Click to cycle public / faction / ally chat."), "do:chatcycle"));
        inv.setItem(slot++, item(Material.BOOK, "&eAll Factions",
                List.of("Browse every faction on the server."), "panel:FACTION_LIST"));
        inv.setItem(45, item(Material.IRON_DOOR, "&cLeave Faction",
                List.of("Walk away from " + f.name() + "."), "do:leave"));
        if (GuiAccess.isLeader(rank)) {
            inv.setItem(53, item(Material.TNT, "&cDisband Faction",
                    List.of("Destroy " + f.name() + " forever. No undo."), "do:disband"));
        }
    }

    private void openHubFactionless(Player player) {
        Holder holder = new Holder(Panel.HUB);
        Inventory inv = open(player, holder, 27, "&6Factions");
        inv.setItem(4, item(Material.COMPASS, "&eYou are factionless",
                List.of("No land security: anyone can raid your base.",
                        "Higher market fees, no organised-labour bonus.",
                        "Respawn at world spawn costs " + FactionManager.money(
                                plugin.getConfig().getDouble("respawn.factionless-fee", 50)) + ".",
                        "Join a faction, or found your own."), null));
        inv.setItem(11, item(Material.EMERALD, "&aFound a Faction",
                List.of("Pick a name, then choose your government."), "do:create"));
        inv.setItem(13, item(Material.FILLED_MAP, "&eScout the Land",
                List.of("Open the claim map around you and see",
                        "whose land is whose before you settle."), "panel:CLAIM_MAP"));
        inv.setItem(15, item(Material.BOOK, "&eBrowse Factions",
                List.of("See every faction; open ones can be joined."), "panel:FACTION_LIST"));
        FactionManager.Invite invite = m().invites().get(player.getUniqueId());
        if (invite != null && invite.expires > System.currentTimeMillis()) {
            Faction f = m().byId(invite.factionId);
            if (f != null) {
                inv.setItem(21, item(Material.LIME_WOOL, "&aAccept invite to " + f.name(),
                        List.of("You were invited - it expires soon."), "do:accept"));
                inv.setItem(23, item(Material.RED_WOOL, "&cDeny invite",
                        List.of("Decline the invitation."), "do:deny"));
            }
        }
    }

    /** The /f info summary as lore lines (display only; same data the command prints). */
    private List<String> overviewLines(Player viewer, Faction f) {
        List<String> lines = new ArrayList<>();
        if (!f.description().isEmpty()) {
            lines.add("&7" + f.description());
        }
        lines.add("Leader: &f" + FactionManager.nameOf(f.leader()));
        lines.add("Members: &f" + f.memberCount() + "/" + m().memberCap(f)
                + " &7| Claims: &f" + f.claimCount() + "/" + m().claimLimit(f));
        lines.add("Treasury: &f" + FactionManager.money(f.treasury().balance())
                + " &7| Tax: &f" + Math.round(m().effectiveRate(f) * 100) + "%/week");
        lines.add("Upkeep: &f" + FactionManager.money(m().upkeepFor(f)) + "/day"
                + " &7| Doctrine: &f" + com.argutus.factions.model.Doctrine.fromId(f.doctrineId()).display());
        lines.add("Composition: &f" + m().compositionOf(f).display()
                + (f.compositionRace() != null ? " (" + f.compositionRace() + " "
                + Math.round(f.compositionShare() * 100) + "%)" : ""));
        if (com.argutus.factions.logic.CompositionMath.nearLine(m().compositionOf(f), f.compositionShare(),
                plugin.getConfig().getDouble("composition.near-line-band", 0.10))) {
            lines.add("&eNear the line: a few departures \u2014 or a single cure \u2014 could end your "
                    + m().compositionOf(f).display() + ".");
        }
        if (f.vampireWelcome()) {
            lines.add("&dPolicy: vampires of any race are welcome here.");
        }
        lines.add("Watch: &f" + (plugin.politics().watchActive(f) ? "on" : "off")
                + " &7| Recruitment: &f" + (f.open() ? "open" : "invite-only"));
        long now = System.currentTimeMillis();
        if (now < f.instabilityUntil()) {
            lines.add("&5INSTABILITY: no government buffs, upkeep +25%.");
        }
        if (now < f.decapitatedUntil()) {
            lines.add("&4Leadership in chaos (Decapitate): buffs OFF.");
        }
        if (now < f.sabotageUntil()) {
            lines.add("&4Sabotaged: upkeep doubled, Watch blind.");
        }
        if (m().isRegency(f)) {
            lines.add("&cREGENCY: buffs off, upkeep +25%.");
        }
        if (f.inTransition(now)) {
            lines.add("&eGovernment transition in progress - buffs off.");
        }
        if (viewer != null && f.id().equals(m().factionOf(viewer.getUniqueId()) == null
                ? null : m().factionOf(viewer.getUniqueId()).id())) {
            lines.add("&7Your rank: &f" + f.rankOf(viewer.getUniqueId()).display());
        }
        return lines;
    }

    // ------------------------------------------------------------------
    // Faction list / info
    // ------------------------------------------------------------------

    private List<Faction> sortedFactions() {
        List<Faction> all = new ArrayList<>(m().factions().values());
        all.sort(Comparator.comparing(Faction::name, String.CASE_INSENSITIVE_ORDER));
        return all;
    }

    private void openFactionList(Player player, Holder holder) {
        Holder h = new Holder(Panel.FACTION_LIST);
        h.page = holder.page;
        Inventory inv = open(player, h, 54, "&6All Factions");
        List<ItemStack> items = new ArrayList<>();
        for (Faction f : sortedFactions()) {
            List<String> lore = new ArrayList<>();
            lore.add(m().governmentDisplay(f) + " - " + f.title());
            lore.add("Members: " + f.memberCount() + " | Claims: " + f.claimCount());
            lore.add(f.open() ? "&aOpen recruitment" : "&7Invite-only");
            Faction mine = m().factionOf(player.getUniqueId());
            if (mine != null && !mine.id().equals(f.id())) {
                lore.add("Relation: &f" + m().relationBetween(mine, f).name());
            }
            items.add(item(Material.WHITE_BANNER, "&e" + f.name(), lore, "viewfaction:" + f.id()));
        }
        if (items.isEmpty()) {
            items.add(item(Material.PAPER, "&7No factions exist yet", List.of("Found the first one from the hub."), null));
        }
        fillList(inv, items, h.page);
        h.page = GuiMath.clampPage(h.page, items.size(), PAGE_SIZE);
    }

    private void openFactionInfo(Player player, Holder holder) {
        Faction f = holder.targetFaction == null ? null : m().byId(holder.targetFaction);
        if (f == null) {
            openPanel(player, Panel.FACTION_LIST, new Holder(Panel.FACTION_LIST));
            return;
        }
        Holder h = new Holder(Panel.FACTION_INFO);
        h.targetFaction = f.id();
        Inventory inv = open(player, h, 27, "&6" + f.name());
        inv.setItem(4, item(Material.WHITE_BANNER, "&6" + f.name() + " &7- " + f.title()
                + ", " + m().governmentDisplay(f), overviewLines(player, f), null));
        Faction mine = m().factionOf(player.getUniqueId());
        int slot = 11;
        if (mine == null && f.open()) {
            inv.setItem(slot++, item(Material.LIME_WOOL, "&aJoin " + f.name(),
                    List.of("Open recruitment - click to join."), "do:join"));
        }
        if (mine != null && !mine.id().equals(f.id()) && GuiAccess.isLeader(mine.rankOf(player.getUniqueId()))) {
            inv.setItem(slot, item(Material.FILLED_MAP, "&eSet Relation",
                    List.of("Ally, truce, neutral - or war."), "panel:RELATION"));
        }
        inv.setItem(18, backItem(Panel.FACTION_LIST));
        inv.setItem(26, closeItem());
    }

    // ------------------------------------------------------------------
    // Members
    // ------------------------------------------------------------------

    private List<UUID> sortedMembers(Faction f) {
        List<UUID> members = new ArrayList<>(f.members().keySet());
        members.sort(Comparator
                .comparingInt((UUID u) -> -f.rankOf(u).level())
                .thenComparingLong(u -> f.members().get(u).joinedAt));
        return members;
    }

    private void openMembers(Player player, Holder holder) {
        Faction f = m().factionOf(player.getUniqueId());
        if (f == null) {
            openHub(player);
            return;
        }
        Holder h = new Holder(Panel.MEMBERS);
        h.page = holder.page;
        Inventory inv = open(player, h, 54, "&6Members of " + f.name());
        List<ItemStack> items = new ArrayList<>();
        SimpleDateFormat date = new SimpleDateFormat("yyyy-MM-dd");
        for (UUID member : sortedMembers(f)) {
            Faction.MemberData data = f.members().get(member);
            List<String> lore = new ArrayList<>();
            lore.add("Rank: &f" + data.rank.display());
            lore.add("Joined: " + date.format(new Date(data.joinedAt)));
            lore.add("Contributed: " + FactionManager.money(data.lifetimeContribution));
            if (f.traitors().getOrDefault(member, 0L) > System.currentTimeMillis()) {
                lore.add("&cMarked TRAITOR");
            }
            lore.add("Click for rank / kick / exile options.");
            items.add(head(member, "&e" + FactionManager.nameOf(member), lore, "member:" + member));
        }
        fillList(inv, items, h.page);
        h.page = GuiMath.clampPage(h.page, items.size(), PAGE_SIZE);
        Rank myRank = f.rankOf(player.getUniqueId());
        GovernmentModule gov = m().govOf(f);
        if (gov != null && GuiAccess.canInvite(myRank, gov.inviteRank())) {
            inv.setItem(46, item(Material.EMERALD, "&aInvite Player",
                    List.of("Pick an online player to invite."), "picker:INVITE"));
        }
        if (GuiAccess.canEditDescription(myRank)) {
            inv.setItem(50, item(Material.WRITABLE_BOOK, "&eSet Description",
                    List.of("Current: " + (f.description().isEmpty() ? "(none)" : f.description())), "anvil:DESC"));
        }
        if (GuiAccess.isLeader(myRank)) {
            inv.setItem(52, item(Material.NAME_TAG, "&eRename Faction",
                    List.of("Current name: " + f.name()), "anvil:RENAME"));
            inv.setItem(48, item(f.open() ? Material.LIME_WOOL : Material.RED_WOOL,
                    f.open() ? "&aRecruitment: OPEN" : "&cRecruitment: invite-only",
                    List.of("Click to toggle open recruitment."), "do:toggleopen"));
        }
    }

    private void openMemberDetail(Player player, Holder holder) {
        Faction f = m().factionOf(player.getUniqueId());
        if (f == null || holder.targetPlayer == null) {
            openHub(player);
            return;
        }
        UUID target = holder.targetPlayer;
        Faction.MemberData data = f.members().get(target);
        if (data == null) {
            openPanel(player, Panel.MEMBERS, new Holder(Panel.MEMBERS));
            return;
        }
        Holder h = new Holder(Panel.MEMBER_DETAIL);
        h.targetPlayer = target;
        Inventory inv = open(player, h, 27, "&6" + FactionManager.nameOf(target));
        String targetName = FactionManager.nameOf(target);
        inv.setItem(4, head(target, "&e" + targetName,
                List.of("Rank: &f" + data.rank.display(),
                        "Contributed: " + FactionManager.money(data.lifetimeContribution)), null));
        Rank myRank = f.rankOf(player.getUniqueId());
        boolean voteKick = "anarchist".equals(f.governmentId()) || "collective".equals(f.governmentId());
        int slot = 10;
        if (GuiAccess.canChangeRanks(myRank) && data.rank != Rank.LEADER) {
            inv.setItem(slot++, item(Material.LIME_WOOL, "&aPromote",
                    List.of("Raise " + targetName + " one rank."), "do:promote"));
            inv.setItem(slot++, item(Material.RED_WOOL, "&cDemote",
                    List.of("Lower " + targetName + " one rank."), "do:demote"));
        }
        if (!target.equals(player.getUniqueId()) && data.rank != Rank.LEADER
                && GuiAccess.canKick(myRank, voteKick)) {
            inv.setItem(slot++, item(Material.IRON_DOOR, "&cKick",
                    List.of(voteKick ? "Starts a binding kick vote." : "Remove " + targetName + " from the faction."),
                    "do:kick"));
        }
        if (GuiAccess.isLeader(myRank)
                && f.traitors().getOrDefault(target, 0L) > System.currentTimeMillis()) {
            inv.setItem(slot++, item(Material.BARRIER, "&cExile Traitor",
                    List.of("Exile the marked traitor (14-day no-rejoin)."), "do:exile"));
            inv.setItem(slot, item(Material.PAPER, "&ePardon Traitor",
                    List.of("Lift the traitor mark."), "do:pardon"));
        }
        inv.setItem(18, backItem(Panel.MEMBERS));
        inv.setItem(26, closeItem());
    }

    // ------------------------------------------------------------------
    // Player picker (invite / elect / deputy / plant / exile / pardon)
    // ------------------------------------------------------------------

    private void openPicker(Player player, Holder holder) {
        Faction f = m().factionOf(player.getUniqueId());
        if (f == null) {
            openHub(player);
            return;
        }
        String mode = holder.mode == null ? "INVITE" : holder.mode;
        Holder h = new Holder(Panel.PICKER);
        h.mode = mode;
        h.page = holder.page;
        String title = switch (mode) {
            case "INVITE" -> "&6Invite a player";
            case "ELECT" -> "&6Elect a President";
            case "DEPUTY" -> "&6Appoint the Deputy";
            case "PLANT" -> "&6Choose your plant";
            case "EXILE" -> "&6Exile a traitor";
            case "PARDON" -> "&6Pardon a traitor";
            default -> "&6Pick a player";
        };
        Inventory inv = open(player, h, 54, title);
        List<ItemStack> items = new ArrayList<>();
        switch (mode) {
            case "INVITE" -> {
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (online.getUniqueId().equals(player.getUniqueId())
                            || m().factionOf(online.getUniqueId()) != null) {
                        continue;
                    }
                    items.add(head(online.getUniqueId(), "&e" + online.getName(),
                            List.of("Click to invite to " + f.name() + "."), "pick:" + online.getUniqueId()));
                }
            }
            case "ELECT", "DEPUTY", "PLANT" -> {
                for (UUID member : sortedMembers(f)) {
                    List<String> lore = new ArrayList<>();
                    lore.add("Rank: &f" + f.rankOf(member).display());
                    lore.add(switch (mode) {
                        case "ELECT" -> "Click to start the election.";
                        case "DEPUTY" -> "Click to appoint as Deputy.";
                        default -> "Click to flag as your plant in their NEXT faction.";
                    });
                    items.add(head(member, "&e" + FactionManager.nameOf(member), lore, "pick:" + member));
                }
            }
            case "EXILE", "PARDON" -> {
                long now = System.currentTimeMillis();
                for (UUID member : sortedMembers(f)) {
                    if (f.traitors().getOrDefault(member, 0L) <= now) {
                        continue;
                    }
                    items.add(head(member, "&c" + FactionManager.nameOf(member),
                            List.of("Marked traitor.",
                                    mode.equals("EXILE") ? "Click to exile (14-day no-rejoin)." : "Click to pardon."),
                            "pick:" + member));
                }
            }
            default -> {
            }
        }
        if (items.isEmpty()) {
            items.add(item(Material.PAPER, "&7Nobody available",
                    List.of("No players match this list right now."), null));
        }
        fillList(inv, items, h.page);
        h.page = GuiMath.clampPage(h.page, items.size(), PAGE_SIZE);
    }

    // ------------------------------------------------------------------
    // Treasury & taxes
    // ------------------------------------------------------------------

    private void openTreasury(Player player) {
        Faction f = m().factionOf(player.getUniqueId());
        if (f == null) {
            openHub(player);
            return;
        }
        Holder h = new Holder(Panel.TREASURY);
        Inventory inv = open(player, h, 36, "&6Treasury of " + f.name());
        List<String> lines = new ArrayList<>();
        lines.add("Balance: &f" + FactionManager.money(f.treasury().balance()));
        lines.add("Upkeep: &f" + FactionManager.money(m().upkeepFor(f)) + "/day");
        lines.add("Tax rate: &f" + Math.round(m().effectiveRate(f) * 100) + "%/week");
        if ("feudal".equals(f.governmentId()) && f.fiefFund(player.getUniqueId()) > 0) {
            lines.add("Your fief fund: &f" + FactionManager.money(f.fiefFund(player.getUniqueId())));
        }
        inv.setItem(4, item(Material.GOLD_BLOCK, "&6Treasury", lines, null));
        inv.setItem(11, item(Material.GOLD_INGOT, "&aDeposit",
                List.of("Move your own money into the treasury."), "amountmode:deposit"));
        inv.setItem(13, item(Material.IRON_INGOT, "&eWithdraw",
                List.of("Your government's rules decide who may spend,",
                        "and whether it needs a vote."), "amountmode:withdraw"));
        inv.setItem(15, item(Material.LEVER, "&eSet Tax Rate",
                List.of("Current: " + Math.round(f.taxRate() * 100) + "%/week."), "panel:SETTAX"));
        inv.setItem(21, item(Material.PAPER, "&eYour Tax Projection",
                List.of("What the weekly levy takes from YOU."), "info:tax"));
        if ("oligarchy".equals(f.governmentId())) {
            inv.setItem(23, item(Material.BOOK, "&eThe Board",
                    List.of("The 3 richest contributors rule spending."), "info:board"));
        }
        if ("technocracy".equals(f.governmentId())) {
            inv.setItem(23, item(Material.BOOK, "&eThe Council",
                    List.of("The highest Skills levels rule spending."), "info:council"));
        }
        inv.setItem(27, backItem(Panel.HUB));
        inv.setItem(35, closeItem());
    }

    private void openAmount(Player player, Holder holder) {
        Faction f = m().factionOf(player.getUniqueId());
        if (f == null) {
            openHub(player);
            return;
        }
        boolean deposit = !"withdraw".equals(holder.mode);
        Holder h = new Holder(Panel.AMOUNT);
        h.mode = deposit ? "deposit" : "withdraw";
        Inventory inv = open(player, h, 27,
                deposit ? "&6Deposit - choose an amount" : "&6Withdraw - choose an amount");
        inv.setItem(4, item(Material.PAPER, deposit ? "&aDeposit" : "&eWithdraw",
                List.of(deposit
                                ? "Your balance: " + FactionManager.money(m().balance(player.getUniqueId()))
                                : "Treasury: " + FactionManager.money(f.treasury().balance()),
                        "Government spending rules still apply on click."), null));
        int slot = 9;
        for (double preset : GuiMath.amountPresets()) {
            if (slot > 16) {
                break;
            }
            inv.setItem(slot++, item(deposit ? Material.GOLD_NUGGET : Material.IRON_NUGGET,
                    "&e" + FactionManager.money(preset), List.of("Click to " + (deposit ? "deposit" : "withdraw") + "."),
                    "amount:" + preset));
        }
        inv.setItem(17, item(Material.SUNFLOWER, "&eALL",
                List.of(deposit ? "Deposit everything you carry." : "Withdraw the whole treasury."),
                "amount:ALL"));
        inv.setItem(18, backItem(Panel.TREASURY));
        inv.setItem(26, closeItem());
    }

    private void openSetTax(Player player) {
        Faction f = m().factionOf(player.getUniqueId());
        if (f == null) {
            openHub(player);
            return;
        }
        GovernmentModule gov = m().govOf(f);
        Holder h = new Holder(Panel.SETTAX);
        Inventory inv = open(player, h, 27, "&6Set Tax Rate");
        if (gov == null) {
            inv.setItem(13, item(Material.PAPER, "&cNo government", List.of(), null));
            return;
        }
        if (gov.taxMode() == GovernmentModule.DecisionMode.FIXED) {
            inv.setItem(13, item(Material.PAPER, "&eFixed tax",
                    List.of("Your government's tax is fixed at "
                            + Math.round(gov.defaultTaxRate() * 100) + "% - it cannot be set."), null));
            inv.setItem(18, backItem(Panel.TREASURY));
            inv.setItem(26, closeItem());
            return;
        }
        inv.setItem(4, item(Material.PAPER, "&eTax rate",
                List.of("Current: &f" + Math.round(f.taxRate() * 100) + "%/week",
                        "Allowed: " + Math.round(gov.minTaxRate() * 100) + "% - "
                                + Math.round(gov.maxTaxRate() * 100) + "%",
                        gov.taxMode() == GovernmentModule.DecisionMode.VOTE
                                ? "Choosing a rate starts your government's vote."
                                : "The leader sets the rate instantly."), null));
        int slot = 9;
        for (int pct : GuiMath.taxSteps(gov.minTaxRate(), gov.maxTaxRate(), 9)) {
            if (slot > 17) {
                break;
            }
            boolean current = pct == Math.round(f.taxRate() * 100);
            inv.setItem(slot++, item(Material.LEVER, (current ? "&a" : "&e") + pct + "%",
                    List.of(current ? "Current rate." : "Set the tax rate to " + pct + "%."), "tax:" + pct));
        }
        inv.setItem(18, backItem(Panel.TREASURY));
        inv.setItem(26, closeItem());
    }

    // ------------------------------------------------------------------
    // Claims
    // ------------------------------------------------------------------

    private void openClaims(Player player) {
        Faction f = m().factionOf(player.getUniqueId());
        if (f == null) {
            openHub(player);
            return;
        }
        Holder h = new Holder(Panel.CLAIMS);
        Inventory inv = open(player, h, 36, "&6Claims of " + f.name());
        Rank rank = f.rankOf(player.getUniqueId());
        Faction here = m().claimOwnerAt(player.getLocation());
        List<String> lines = new ArrayList<>();
        lines.add("Claims: &f" + f.claimCount() + "/" + m().claimLimit(f));
        lines.add("Upkeep: &f" + FactionManager.money(m().upkeepFor(f)) + "/day");
        lines.add("You are standing in: &f" + (here == null ? "wilderness"
                : here.id().equals(f.id()) ? "your land" : here.name() + "'s land"));
        lines.add("Faction home: &f" + (f.hasHome() ? "set" : "not set"));
        inv.setItem(4, item(Material.GRASS_BLOCK, "&6Land", lines, null));
        int slot = 10;
        if (GuiAccess.canManageClaims(rank)) {
            inv.setItem(slot++, item(Material.GRASS_BLOCK, "&aClaim This Chunk",
                    List.of("Claim the chunk you are standing in."), "do:claim"));
            inv.setItem(slot++, item(Material.DIRT, "&cUnclaim This Chunk",
                    List.of("Give up the chunk you are standing in."), "do:unclaim"));
            inv.setItem(slot++, item(Material.RED_BED, "&eSet Faction Home Here",
                    List.of("Must be inside your own claim."), "do:sethome"));
        }
        GovernmentModule gov = m().govOf(f);
        if (gov != null && gov.homeTeleportAllowed()) {
            inv.setItem(slot++, item(Material.COMPASS, "&eGo Home",
                    List.of("Teleport to the faction home."), "do:home"));
        }
        inv.setItem(slot++, item(Material.FILLED_MAP, "&eList Claims",
                List.of("Every claimed chunk, paginated."), "panel:CLAIMS_LIST"));
        inv.setItem(slot++, item(Material.MAP, "&eChunk Map",
                List.of("A chunk-by-chunk map of the land around you.",
                        "North-up; the marked center is your position."), "panel:CLAIM_MAP"));
        if (m().atWar(f)) {
            inv.setItem(slot, item(Material.IRON_SWORD, "&cOverclaim",
                    List.of("Seize the enemy border chunk you stand on (war only)."), "do:overclaim"));
        }
        inv.setItem(27, backItem(Panel.HUB));
        inv.setItem(35, closeItem());
    }

    private void openClaimsList(Player player, Holder holder) {
        Faction f = m().factionOf(player.getUniqueId());
        if (f == null) {
            openHub(player);
            return;
        }
        Holder h = new Holder(Panel.CLAIMS_LIST);
        h.page = holder.page;
        Inventory inv = open(player, h, 54, "&6Claims of " + f.name());
        List<String> claims = new ArrayList<>(f.claims());
        claims.sort(String::compareTo);
        List<ItemStack> items = new ArrayList<>();
        SimpleDateFormat date = new SimpleDateFormat("yyyy-MM-dd");
        for (String key : claims) {
            String[] parts = key.split(":");
            List<String> lore = new ArrayList<>();
            if (parts.length == 3) {
                lore.add("Chunk: " + parts[1] + ", " + parts[2] + " (blocks "
                        + (Integer.parseInt(parts[1]) * 16) + ", " + (Integer.parseInt(parts[2]) * 16) + ")");
            }
            Long when = f.claimTimes().get(key);
            if (when != null) {
                lore.add("Claimed: " + date.format(new Date(when)));
            }
            if (f.claimLords().containsKey(key)) {
                lore.add("Fief of: " + FactionManager.nameOf(f.claimLords().get(key)));
            }
            items.add(item(Material.GRASS_BLOCK, "&e" + key, lore, null));
        }
        if (items.isEmpty()) {
            items.add(item(Material.PAPER, "&7No claims yet", List.of("Claim your first chunk from the Claims panel."), null));
        }
        fillList(inv, items, h.page);
        h.page = GuiMath.clampPage(h.page, items.size(), PAGE_SIZE);
    }

    /** Wool colors for OTHER factions on the claim map, in ClaimMap's deterministic faction order. */
    private static final Material[] MAP_PALETTE = {
            Material.WHITE_WOOL, Material.ORANGE_WOOL, Material.MAGENTA_WOOL,
            Material.LIGHT_BLUE_WOOL, Material.YELLOW_WOOL, Material.PINK_WOOL,
            Material.GRAY_WOOL, Material.CYAN_WOOL, Material.PURPLE_WOOL,
            Material.BLUE_WOOL, Material.BROWN_WOOL, Material.GREEN_WOOL,
            Material.RED_WOOL, Material.BLACK_WOOL
    };

    /**
     * Claim viewer (v1.5.1): a north-up chunk grid centered on the player's
     * chunk, colored by owning faction - lime for the viewer's own faction,
     * light gray for unclaimed, a stable palette color per other faction.
     * Open to members and the factionless alike (scouting). Same data and
     * window as /f map; all derivation lives in ClaimMap.
     */
    private void openClaimMap(Player player) {
        Holder h = new Holder(Panel.CLAIM_MAP);
        Inventory inv = open(player, h, 54, "&6Claim Map");
        Faction ownF = m().factionOf(player.getUniqueId());
        UUID ownId = ownF == null ? null : ownF.id();
        String world = player.getWorld().getName();
        int ccx = player.getLocation().getBlockX() >> 4;
        int ccz = player.getLocation().getBlockZ() >> 4;
        int halfW = ClaimMap.clampHalfWidth(plugin.getConfig().getInt("land.map-half-width", 4));
        int halfH = ClaimMap.clampHalfHeight(plugin.getConfig().getInt("land.map-half-height", 2));
        Map<UUID, String> names = new HashMap<>();
        Map<UUID, java.util.Collection<String>> claimsByFaction = new HashMap<>();
        for (Faction f : m().factions().values()) {
            names.put(f.id(), f.name());
            claimsByFaction.put(f.id(), f.claims());
        }
        List<List<ClaimMap.Cell>> grid = ClaimMap.grid(world, ccx, ccz, halfW, halfH,
                ClaimMap.ownerIndex(claimsByFaction), names);
        List<UUID> others = ClaimMap.otherFactions(grid, ownId, names);
        int rows = grid.size();
        int cols = rows == 0 ? 0 : grid.get(0).size();
        int rowOffset = (5 - rows) / 2;
        int colOffset = (9 - cols) / 2;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                inv.setItem((rowOffset + r) * 9 + colOffset + c,
                        mapCellItem(grid.get(r).get(c), ownId, others));
            }
        }
        List<String> info = new ArrayList<>();
        info.add("Centered on chunk &f" + ccx + ", " + ccz + " &7in &f" + world + "&7.");
        info.add("North is up. The marked center cell is your position.");
        info.add("&aLime&7 = your faction" + (ownF == null ? " (you have none)" : " (" + ownF.name() + ")") + ".");
        info.add("&7Light gray = unclaimed. Other colors = other");
        info.add("factions - hover any chunk to see whose it is.");
        inv.setItem(45, backItem(Panel.CLAIMS));
        inv.setItem(49, item(Material.PAPER, "&eClaim Map", info, null));
        inv.setItem(53, closeItem());
    }

    private ItemStack mapCellItem(ClaimMap.Cell cell, UUID ownId, List<UUID> others) {
        Material material = switch (cell.kind(ownId)) {
            case OWN -> Material.LIME_WOOL;
            case UNCLAIMED -> Material.LIGHT_GRAY_WOOL;
            case OTHER -> MAP_PALETTE[Math.floorMod(others.indexOf(cell.ownerId()), MAP_PALETTE.length)];
        };
        ClaimMap.Coord coord = cell.coord();
        List<String> lore = new ArrayList<>();
        lore.add("Chunk: &f" + coord.cx() + ", " + coord.cz());
        lore.add("Blocks: &f" + coord.blockX() + ", " + coord.blockZ() + " to "
                + (coord.blockX() + 15) + ", " + (coord.blockZ() + 15));
        lore.add(cell.ownerName() == null ? "Owner: &funclaimed wilderness"
                : "Owner: &f" + cell.ownerName());
        if (cell.center()) {
            lore.add("&eYour position - the center of this map.");
        }
        lore.add("&8North is up on this map.");
        String name = cell.center() ? "&eYou are here"
                : cell.ownerName() == null ? "&7Unclaimed" : "&f" + cell.ownerName();
        return item(material, name, lore, null);
    }

    // ------------------------------------------------------------------
    // Government & doctrines
    // ------------------------------------------------------------------

    private void openGovernment(Player player) {
        Faction f = m().factionOf(player.getUniqueId());
        if (f == null) {
            openHub(player);
            return;
        }
        GovernmentModule gov = m().govOf(f);
        Holder h = new Holder(Panel.GOVERNMENT);
        Inventory inv = open(player, h, 45, "&6Government - " + m().governmentDisplay(f));
        if (gov != null) {
            List<String> lines = new ArrayList<>(gov.menuLines());
            lines.add("Title: &f" + f.title());
            lines.add("Doctrine: &f" + com.argutus.factions.model.Doctrine.fromId(f.doctrineId()).display());
            inv.setItem(4, item(Material.WRITABLE_BOOK, "&6" + gov.display(), lines, null));
        }
        int slot = 19;
        inv.setItem(slot++, item(Material.BOOK, "&eChange Government",
                List.of("Costs " + FactionManager.money(plugin.getConfig().getDouble("government-change.cost", 500))
                        + " from the treasury, 7-day cooldown,",
                        "24h transition with no buffs."), "panel:GOV_LIST"));
        inv.setItem(slot++, item(Material.NAME_TAG, "&eChange Title",
                List.of("Costs " + FactionManager.money(plugin.getConfig().getDouble("government-change.title-change-cost", 100))
                        + ", shares the government cooldown."), "panel:TITLES"));
        inv.setItem(slot++, item(Material.ENCHANTED_BOOK, "&eDoctrine",
                List.of("Current: " + com.argutus.factions.model.Doctrine.fromId(f.doctrineId()).display()), "panel:DOCTRINES"));
        inv.setItem(slot++, item(Material.PLAYER_HEAD, "&eComposition",
                List.of("Your faction's racial composition status."), "info:composition"));
        if (GuiAccess.isLeader(f.rankOf(player.getUniqueId()))) {
            inv.setItem(slot++, item(Material.REDSTONE,
                    "&dVampires Welcome: " + (f.vampireWelcome() ? "&aON" : "&7OFF"),
                    List.of("Policy: vampires of any race are welcome here.",
                            "Currently: " + (f.vampireWelcome() ? "ON - vampires welcome." : "OFF - no standing welcome."),
                            "Leader only - click to toggle."),
                    "do:vampiretoggle"));
        }
        // Government-specific quick actions (visibility mirrors the commands).
        String govId = f.governmentId();
        int q = 28;
        if (GuiAccess.govActionVisible(GuiAccess.GovAction.ELECT, govId)) {
            inv.setItem(q++, item(Material.PAPER, "&eCall an Election",
                    List.of("Republic: start a presidential election."), "picker:ELECT"));
        }
        if (GuiAccess.govActionVisible(GuiAccess.GovAction.CHALLENGE, govId)) {
            inv.setItem(q++, item(Material.IRON_SWORD, "&eChallenge the Warlord",
                    List.of("Leadership by duel, in faction land."), "do:challenge"));
            inv.setItem(q++, item(Material.SHIELD, "&eAccept Challenge",
                    List.of("Warlord: accept a pending challenge."), "do:challengeaccept"));
        }
        if (GuiAccess.govActionVisible(GuiAccess.GovAction.CROWN, govId)) {
            inv.setItem(q++, item(Material.GOLDEN_HELMET, "&eTake the Crown",
                    List.of("During a Regency, an officer may be crowned ("
                            + FactionManager.money(plugin.getConfig().getDouble("governments.monarchy.crown-cost", 1000)) + ")."),
                    "do:crown"));
        }
        if (GuiAccess.govActionVisible(GuiAccess.GovAction.DEPUTY, govId)) {
            inv.setItem(q++, item(Material.IRON_CHESTPLATE, "&eAppoint Deputy",
                    List.of("Current: " + (f.deputy() == null ? "none" : FactionManager.nameOf(f.deputy()))),
                    "picker:DEPUTY"));
        }
        if (GuiAccess.govActionVisible(GuiAccess.GovAction.RITE, govId)) {
            inv.setItem(q++, item(Material.FLINT_AND_STEEL, "&cDesecration Rite",
                    List.of("Theocracy: begin the rite at a rival altar."), "do:rite"));
        }
        if (GuiAccess.govActionVisible(GuiAccess.GovAction.SECEDE, govId)) {
            inv.setItem(q++, item(Material.OAK_DOOR, "&eSecede",
                    List.of("Feudal lord: break away with your fief."), "anvil:SECEDE"));
        }
        if (GuiAccess.govActionVisible(GuiAccess.GovAction.BOARD, govId)) {
            inv.setItem(q++, item(Material.BOOK, "&eThe Board",
                    List.of("Who rules spending in the Oligarchy."), "info:board"));
        }
        if (GuiAccess.govActionVisible(GuiAccess.GovAction.COUNCIL, govId)) {
            inv.setItem(q, item(Material.BOOK, "&eThe Council",
                    List.of("Who rules in the Technocracy."), "info:council"));
        }
        inv.setItem(36, backItem(Panel.HUB));
        inv.setItem(44, closeItem());
    }

    private void openGovList(Player player) {
        Faction f = m().factionOf(player.getUniqueId());
        if (f == null) {
            openHub(player);
            return;
        }
        Holder h = new Holder(Panel.GOV_LIST);
        Inventory inv = open(player, h, 36, "&6Choose a government");
        int slot = 0;
        for (GovernmentModule gov : m().govs().all()) {
            if (slot >= 27) {
                break;
            }
            List<String> lore = new ArrayList<>();
            lore.add("Tax default: " + Math.round(gov.defaultTaxRate() * 100) + "%");
            if (gov.id().equals(f.governmentId())) {
                lore.add("&aYour current government.");
            }
            lore.add("Click for the full rundown before you commit.");
            inv.setItem(slot++, item(Material.WRITABLE_BOOK, "&e" + gov.display(), lore, "gov:" + gov.id()));
        }
        inv.setItem(27, backItem(Panel.GOVERNMENT));
        inv.setItem(35, closeItem());
    }

    private void openGovDetail(Player player, Holder holder) {
        GovernmentModule gov = holder.payload == null ? null : m().govs().get(holder.payload);
        if (gov == null) {
            openPanel(player, Panel.GOV_LIST, new Holder(Panel.GOV_LIST));
            return;
        }
        Holder h = new Holder(Panel.GOV_DETAIL);
        h.payload = gov.id();
        Inventory inv = open(player, h, 27, "&6" + gov.display());
        List<String> lines = new ArrayList<>(gov.menuLines());
        lines.add("Change cost: &f" + FactionManager.money(plugin.getConfig().getDouble("government-change.cost", 500))
                + " from the treasury, 7-day cooldown, 24h transition.");
        lines.add("Your current government decides how this is approved (decree or vote).");
        inv.setItem(4, item(Material.PAPER, "&e" + gov.display(), lines, null));
        inv.setItem(11, item(Material.LIME_WOOL, "&aCONFIRM " + gov.display(),
                List.of("Start the change to " + gov.display() + "."), "govconfirm:" + gov.id()));
        inv.setItem(15, item(Material.RED_WOOL, "&cBack", List.of("See the other governments."), "nav:back"));
        inv.setItem(18, backItem(Panel.GOV_LIST));
        inv.setItem(26, closeItem());
    }

    private void openTitles(Player player) {
        Faction f = m().factionOf(player.getUniqueId());
        if (f == null) {
            openHub(player);
            return;
        }
        GovernmentModule gov = m().govOf(f);
        Holder h = new Holder(Panel.TITLES);
        Inventory inv = open(player, h, 27, "&6Choose your title");
        if (gov == null) {
            return;
        }
        int slot = 0;
        for (String title : gov.titles()) {
            if (slot >= 18) {
                break;
            }
            boolean current = title.equals(f.title());
            inv.setItem(slot++, item(Material.NAME_TAG, (current ? "&a" : "&e") + title,
                    List.of("Your faction will be styled a " + title + ".",
                            current ? "Current title." : "Leader only; costs "
                                    + FactionManager.money(plugin.getConfig().getDouble("government-change.title-change-cost", 100)) + "."),
                    "title:" + title));
        }
        inv.setItem(18, backItem(Panel.GOVERNMENT));
        inv.setItem(26, closeItem());
    }

    private void openDoctrines(Player player) {
        Faction f = m().factionOf(player.getUniqueId());
        if (f == null) {
            openHub(player);
            return;
        }
        Holder h = new Holder(Panel.DOCTRINES);
        Inventory inv = open(player, h, 27, "&6Choose your doctrine");
        int slot = 0;
        for (com.argutus.factions.model.Doctrine doctrine : com.argutus.factions.model.Doctrine.values()) {
            if (slot >= 18) {
                break;
            }
            boolean current = doctrine.id().equals(f.doctrineId());
            List<String> lore = new ArrayList<>(doctrine.menuLines());
            lore.add(current ? "&aCurrent doctrine." : "Leader only; change costs "
                    + FactionManager.money(plugin.getConfig().getDouble("doctrines.change-cost", 250)) + ", 7d cooldown.");
            inv.setItem(slot++, item(Material.BOOK, (current ? "&a" : "&e") + doctrine.display(), lore,
                    "doctrine:" + doctrine.id()));
        }
        inv.setItem(18, backItem(Panel.GOVERNMENT));
        inv.setItem(26, closeItem());
    }



    // ------------------------------------------------------------------
    // Diplomacy FORM choice (Letters section L14, Phase 10 Job 5)
    // Renders ONLY when ArgutusLetters is present; INSTANT is untouched.
    // ------------------------------------------------------------------

    private void openDiplomacyForm(Player player, Holder holder) {
        Faction target = holder.targetFaction == null ? null : m().byId(holder.targetFaction);
        if (target == null) { openPanel(player, Panel.DIPLOMACY, new Holder(Panel.DIPLOMACY)); return; }
        Holder h = new Holder(Panel.DIPLOMACY_FORM);
        h.targetFaction = target.id();
        h.payload = holder.payload == null ? "plain" : holder.payload;
        Inventory inv = open(player, h, 27, "&6Declaration form vs " + target.name());
        inv.setItem(11, item(Material.IRON_SWORD, "&cINSTANT declaration",
                List.of("The declaration lands NOW, exactly as it always has.",
                        "&7Its price: the section L7.6 ambush stigma - an instant",
                        "declaration is entered in the record as what it was."), "forminstant:" + h.payload));
        inv.setItem(15, item(Material.WRITABLE_BOOK, "&6BY LETTER (ArgutusLetters)",
                List.of("A Tier 2 DECLARATION rides a courier to " + target.name() + ".",
                        "&aThe section L7 package: Crown legitimacy credit, reduced",
                        "&aopening exhaustion, the defender's honest warning - paid",
                        "&aonly if it arrives intact and honor is kept (section L7.4).",
                        "Pick the channel next; the pouch carries the R61 warning."), "formletter:" + h.payload));
        inv.setItem(18, backItem(Panel.DIPLOMACY));
        inv.setItem(26, closeItem());
    }

    private void openLetterChannel(Player player, Holder holder) {
        Faction target = holder.targetFaction == null ? null : m().byId(holder.targetFaction);
        if (target == null) { openPanel(player, Panel.DIPLOMACY, new Holder(Panel.DIPLOMACY)); return; }
        Holder h = new Holder(Panel.LETTER_CHANNEL);
        h.targetFaction = target.id();
        h.payload = holder.payload == null ? "plain" : holder.payload;
        Inventory inv = open(player, h, 27, "&6Letter channel to " + target.name());
        int slot = 10;
        for (String channel : com.argutus.factions.logic.DiplomacyForm.CHANNELS) {
            boolean guaranteed = com.argutus.factions.logic.DiplomacyForm.guaranteedChannel(channel);
            List<String> lore = new ArrayList<>();
            if (guaranteed) {
                lore.add("&cR61 WARNING: guaranteed delivery earns ZERO");
                lore.add("&csection L7 bonuses. The package is paid for risk.");
            } else {
                lore.add("A real road, a real courier, a real risk -");
                lore.add("and the full section L7 package if it arrives intact.");
            }
            inv.setItem(slot++, item(guaranteed ? Material.ENDER_CHEST : Material.PAPER,
                    (guaranteed ? "&e" : "&6") + channel, lore, "letterchannel:" + channel + ":" + h.payload));
        }
        inv.setItem(18, backItem(Panel.DIPLOMACY));
        inv.setItem(26, closeItem());
    }

    // ------------------------------------------------------------------
    // Traditions (Phase 10) - parity with /f tradition
    // ------------------------------------------------------------------

    private void openTraditions(Player player, Holder holder) {
        Faction f = m().factionOf(player.getUniqueId());
        if (f == null) {
            openHub(player);
            return;
        }
        Holder h = new Holder(Panel.TRADITIONS);
        h.page = holder.page;
        Inventory inv = open(player, h, 54, "&6Traditions of " + f.name());
        int pop = m().traditionPopulation(f);
        List<ItemStack> items = new ArrayList<>();
        items.add(item(Material.NETHER_STAR, "&6Slots: &f" + f.traditions().size() + "/" + m().traditionSlots(f)
                        + " &7(" + com.argutus.factions.logic.TraditionMath.tierName(pop) + " tier)",
                List.of("Population " + pop + " = " + f.memberCount() + " players + " + (pop - f.memberCount())
                                + " citizens, counted TOGETHER (R35).",
                        "Decision rule: " + com.argutus.factions.logic.TraditionMath.decisionRule(f.governmentId())
                                + " | Legacy slot: " + (f.legacySlotEarned() ? "earned" : "not yet earned (feat)"),
                        "Visibility: " + f.traditionsVisibility() + " (R39)"), null));
        // Held traditions - click a held tradition with a takeable replacement target cycles to replace choices below.
        for (var slot : f.traditions()) {
            var t = com.argutus.factions.logic.TraditionMath.Trad.byId(slot.traditionId());
            if (t == null) continue;
            items.add(item(Material.ENCHANTED_BOOK, "&aSlot " + slot.slot() + ": " + t.display,
                    List.of("&o\"" + t.flavor + "\"",
                            com.argutus.factions.logic.TraditionMath.effectSummary(t),
                            "Acquired via " + slot.via() + ". To replace: click an AVAILABLE",
                            "tradition below and choose this slot in chat-free flow -",
                            "replacements run through the confirm screen."), null));
        }
        // Available / gate-met / founding traditions - clickable takes.
        var ctx = m().traditionGateContext(f);
        boolean foundingOpen = f.traditions().isEmpty();
        for (var t : com.argutus.factions.logic.TraditionMath.Trad.values()) {
            if (f.holdsTradition(t.id)) continue;
            boolean available = f.traditionAvailable().containsKey(t.id);
            boolean takeable = available || com.argutus.factions.logic.TraditionMath.takeable(t, ctx, m().traditionProgressOf(f, t));
            boolean founding = foundingOpen && com.argutus.factions.logic.TraditionMath.foundingEligible(t, ctx);
            double prog = m().traditionProgressOf(f, t);
            List<String> lore = new ArrayList<>();
            lore.add("&o\"" + t.flavor + "\"");
            lore.add("Gate/deed: " + t.gateText);
            if (t.deedKey != null) lore.add("Progress: " + Math.round(prog) + " / " + t.deedThreshold + " (" + t.deedKey + ")");
            lore.add(com.argutus.factions.logic.TraditionMath.effectSummary(t));
            String action = null;
            if (founding) { lore.add("&aFOUNDING PICK - click to found your identity on this."); action = "traditionfounding:" + t.id; }
            else if (takeable && f.traditions().size() < m().traditionSlots(f)) { lore.add("&aAVAILABLE - click to take it (your government's decision rule applies)."); action = "traditiontake:" + t.id; }
            else if (takeable) { lore.add("&eTakeable, but no free slot - replacement (slot 0 shown; use /f tradition replace <slot> " + t.id + " for other slots):"); action = "traditionreplace:0:" + t.id; }
            else lore.add("&7Not yet earned - progress is the faction's own and always private.");
            items.add(item(takeable || founding ? Material.WRITABLE_BOOK : Material.BOOK,
                    (takeable || founding ? "&e" : "&7") + t.display, lore, action));
        }
        items.add(item(f.traditionsHidden() ? Material.ENDER_EYE : Material.ENDER_PEARL,
                "&eVisibility: " + f.traditionsVisibility(),
                List.of("R39: PUBLIC = anyone reads your held traditions in /f info;",
                        "HIDDEN = members only, outsiders need espionage. Leader only - click to toggle."), "traditionvisibility"));
        items.add(item(Material.OAK_SIGN, "&eFirst-refusal vetoes",
                List.of("Your registered discoveries and their windows: /f veto",
                        "Stand in a vetoed chunk and click to release YOUR veto there."), "vetorelease"));
        fillList(inv, items, h.page);
        h.page = GuiMath.clampPage(h.page, items.size(), PAGE_SIZE);
    }

    // ------------------------------------------------------------------
    // Diplomacy
    // ------------------------------------------------------------------

    private void openDiplomacy(Player player, Holder holder) {
        Faction mine = m().factionOf(player.getUniqueId());
        if (mine == null) {
            openHub(player);
            return;
        }
        Holder h = new Holder(Panel.DIPLOMACY);
        h.page = holder.page;
        Inventory inv = open(player, h, 54, "&6Diplomacy");
        List<ItemStack> items = new ArrayList<>();
        for (Faction f : sortedFactions()) {
            if (f.id().equals(mine.id())) {
                continue;
            }
            Relation rel = m().relationBetween(mine, f);
            List<String> lore = new ArrayList<>();
            lore.add(m().governmentDisplay(f) + " - " + f.title());
            lore.add("Members: " + f.memberCount() + " | Claims: " + f.claimCount());
            lore.add("Relation: &f" + rel.name() + (m().atWar(mine) && rel == Relation.ENEMY ? " (at war)" : ""));
            lore.add(GuiAccess.isLeader(mine.rankOf(player.getUniqueId()))
                    ? "Click to set the relation." : "Only the leader sets relations.");
            items.add(item(Material.WHITE_BANNER, "&e" + f.name(), lore, "viewrelation:" + f.id()));
        }
        if (items.isEmpty()) {
            items.add(item(Material.PAPER, "&7No other factions exist", List.of(), null));
        }
        fillList(inv, items, h.page);
        h.page = GuiMath.clampPage(h.page, items.size(), PAGE_SIZE);
    }

    private void openRelation(Player player, Holder holder) {
        Faction mine = m().factionOf(player.getUniqueId());
        Faction target = holder.targetFaction == null ? null : m().byId(holder.targetFaction);
        if (mine == null || target == null || target.id().equals(mine.id())) {
            openPanel(player, Panel.DIPLOMACY, new Holder(Panel.DIPLOMACY));
            return;
        }
        Holder h = new Holder(Panel.RELATION);
        h.targetFaction = target.id();
        Inventory inv = open(player, h, 27, "&6Relation with " + target.name());
        Relation rel = m().relationBetween(mine, target);
        inv.setItem(4, item(Material.WHITE_BANNER, "&6" + target.name(),
                List.of("Government: " + m().governmentDisplay(target),
                        "Current relation: &f" + rel.name(),
                        "Leader only - your government's war rules apply."), null));
        int slot = 10;
        inv.setItem(slot++, item(Material.LIME_WOOL, "&aAlly",
                List.of("Propose alliance (sets your side)."), "rel:ALLY"));
        inv.setItem(slot++, item(Material.YELLOW_WOOL, "&eTruce",
                List.of("Stand down hostilities."), "rel:TRUCE"));
        inv.setItem(slot++, item(Material.WHITE_WOOL, "&fNeutral",
                List.of("No stance either way."), "rel:NEUTRAL"));
        inv.setItem(slot++, item(Material.WHITE_BANNER, "&ePeace",
                List.of("End the war with a truce."), "rel:PEACE"));
        inv.setItem(slot, item(Material.RED_WOOL, "&cDeclare War",
                List.of("Your government may require a vote."), "rel:WAR"));
        inv.setItem(15, item(Material.GOLD_BLOCK, "&6Declare RELIGIOUS war",
                List.of("Needs ArgutusFaith + a religious casus belli.",
                        "Evidence is shown in chat; your government's",
                        "authorization (vote or leader) is the confirm."), "rel:RWAR"));
        // Call to the Faithful: show a join button when the viewed faction wages an open-call religious war.
        for (Map.Entry<String, FactionManager.WarData> e : m().wars().entrySet()) {
            if (e.getKey().contains(target.id().toString()) && e.getValue().isReligious() && e.getValue().callOpen
                    && m().relationBetween(mine, target) != Relation.ENEMY) {
                inv.setItem(16, item(Material.BELL, "&eAnswer the Call to the Faithful",
                        List.of("Join " + target.name() + "'s religious war.",
                                "Co-religionists only."), "rel:JOINWAR"));
                break;
            }
        }
        // LIFT BLOCKADE settlement term (Blockades B8.4 door 1): shown while at war with the target.
        if (rel == Relation.ENEMY && m().warData(mine, target) != null) {
            inv.setItem(17, item(Material.IRON_BARS, "&6Settlement: LIFT BLOCKADE",
                    List.of("Winner's term, chosen BEFORE peace: lifts all YOUR",
                            "blockades in this war. Indemnity: name one in chat via",
                            "/f settlement LIFT_BLOCKADE <amount>, or click for none."), "rel:LIFTBLOCKADE"));
        }
        inv.setItem(18, backItem(Panel.DIPLOMACY));
        inv.setItem(26, closeItem());
    }

    // ------------------------------------------------------------------
    // Politics & espionage
    // ------------------------------------------------------------------

    private void openPolitics(Player player) {
        Faction f = m().factionOf(player.getUniqueId());
        if (f == null) {
            openHub(player);
            return;
        }
        Holder h = new Holder(Panel.POLITICS);
        Inventory inv = open(player, h, 54, "&6Politics & Espionage");
        com.argutus.factions.model.Coup coup = plugin.politics().activeCoupFor(f);
        List<String> coupLines = new ArrayList<>();
        if (coup == null) {
            coupLines.add("No active plot.");
            coupLines.add("Bond: " + FactionManager.money(plugin.getConfig().getDouble("coups.bond", 250)));
        } else {
            coupLines.add("Route: &f" + coup.route().name() + " &7| State: &f" + coup.state().name());
            coupLines.add("Secret signatures: &f" + coup.supporters().size());
            coupLines.add("Plotter: &f" + (coup.discovered() ? FactionManager.nameOf(coup.plotter()) : "unknown"));
            if (coup.state() == com.argutus.factions.model.Coup.State.AWAITING_LEADER) {
                coupLines.add("&cThe revolt waits on the LEADER: step down, call a vote, or refuse (civil war).");
            }
        }
        inv.setItem(4, item(Material.PAPER, "&5Coups", coupLines, null));
        int slot = 19;
        inv.setItem(slot++, item(Material.IRON_SWORD, "&cPalace Coup",
                List.of("Officers gather secret support against the leader."), "do:couppalace"));
        inv.setItem(slot++, item(Material.WOODEN_SWORD, "&cPopular Revolt",
                List.of("Any member petitions against the leader."), "do:couprevolt"));
        inv.setItem(slot++, item(Material.SHIELD, "&cNo-Confidence",
                List.of("Junta officers only."), "do:coupnoconf"));
        inv.setItem(slot++, item(Material.PAPER, "&eSign the Plot",
                List.of("Secretly sign the active coup."), "do:coupsign"));
        if (coup != null && coup.state() == com.argutus.factions.model.Coup.State.AWAITING_LEADER) {
            inv.setItem(slot++, item(Material.LIME_WOOL, "&aStep Down",
                    List.of("Leader: yield to the revolt."), "do:stepdown"));
            inv.setItem(slot++, item(Material.PAPER, "&eCall Confidence Vote",
                    List.of("Leader: put it to the faction."), "do:coupvote"));
            inv.setItem(slot, item(Material.RED_WOOL, "&cRefuse - Civil War",
                    List.of("Leader: refuse and fight it out."), "do:couprefuse"));
        }
        slot = 28;
        boolean watchOn = f.watchEnabled();
        inv.setItem(slot++, item(Material.SPYGLASS, watchOn ? "&aWatch: FUNDED" : "&7Watch: stood down",
                List.of("Costs " + FactionManager.money(plugin.getConfig().getDouble("espionage.watch-daily-cost", 25))
                                + "/day, +" + plugin.getConfig().getInt("espionage.watch-defence", 20) + " espionage defence.",
                        "Active now: " + (plugin.politics().watchActive(f) ? "yes" : "no") + ". Officers+ toggle."),
                "do:watchtoggle"));
        inv.setItem(slot++, item(Material.ENDER_EYE, "&eSpy Missions",
                List.of("Paid covert actions against other factions."), "panel:SPY_ACTIONS"));
        inv.setItem(slot++, item(Material.WRITABLE_BOOK, "&ePlant an Infiltrator",
                List.of("Flag one of your members as a plant."), "picker:PLANT"));
        inv.setItem(slot++, item(Material.BOOK, "&eFile Spy Report",
                List.of("Planted agents: file your intel report."), "do:spyreport"));
        inv.setItem(slot++, item(Material.BARRIER, "&cExile Traitor",
                List.of("Judge a marked traitor (leader only)."), "picker:EXILE"));
        inv.setItem(slot, item(Material.PAPER, "&ePardon Traitor",
                List.of("Lift a traitor mark (leader only)."), "picker:PARDON"));
        com.argutus.factions.model.CivilWar war = plugin.politics().civilWarOf(f);
        if (war != null) {
            Faction other = m().byId(war.loyalistId().equals(f.id()) ? war.rebelId() : war.loyalistId());
            List<String> warLines = new ArrayList<>();
            warLines.add("Against: &f" + (other == null ? "?" : other.name()));
            if (war.inSettlement()) {
                warLines.add("&eIn settlement - the losing leader chooses: amnesty, exile, or survive.");
            } else {
                warLines.add("Hold time - loyalists: " + (war.loyalistHoldMillis() / 60000) + "m, rebels: "
                        + (war.rebelHoldMillis() / 60000) + "m.");
            }
            inv.setItem(40, item(Material.NETHERITE_SWORD, "&4Civil War", warLines, null));
            if (war.inSettlement() && f.id().equals(war.loserId())) {
                inv.setItem(42, item(Material.LIME_WOOL, "&aAmnesty",
                        List.of("Forgive the rebels and reunite."), "do:civilwar:amnesty"));
                inv.setItem(43, item(Material.BARRIER, "&cExile",
                        List.of("Cast the rebels out."), "do:civilwar:exile"));
                inv.setItem(44, item(Material.SHIELD, "&eSurvive",
                        List.of("Endure as the rump faction."), "do:civilwar:survive"));
            }
        }
        inv.setItem(45, backItem(Panel.HUB));
        inv.setItem(53, closeItem());
    }

    // ---------------- Phase 9 panels ----------------
    private void finish(Inventory inv, Holder h) {
        int sz = inv.getSize();
        inv.setItem(sz - 9, backItem(h.panel));
        inv.setItem(sz - 1, closeItem());
    }
    private void openMilitary(Player player) {
        Faction f = m().factionOf(player.getUniqueId());
        Holder h = new Holder(Panel.MILITARY);
        Inventory inv = open(player, h, 54, "&6Military");
        if (f == null) { inv.setItem(4, item(Material.PAPER, "&7You are factionless", List.of(), null)); finish(inv, h); return; }
        var s = m().soldier(f, player.getUniqueId());
        var rt = m().militaryRuntime();
        List<String> lines = new ArrayList<>();
        lines.add("Standing: " + f.military().activeSoldiers() + "/" + com.argutus.factions.logic.MilitaryMath.standingCap(Math.max(1, f.memberCount()), f.governmentId()));
        lines.add("Payroll: " + (f.military().lastPayrollMet() ? "MET" : "UNMET") + " - last " + FactionManager.money(f.military().lastPayrollTotal()) + " (visible on purpose)");
        lines.add("Prestige: " + f.military().prestige() + " (" + com.argutus.factions.logic.PrestigeMath.rating(f.military().prestige()) + ")");
        lines.add("Crisis: " + f.military().crisisKind());
        if (s != null) {
            lines.add("You: " + com.argutus.factions.logic.MilitaryMath.rankName(f.governmentId(), s.rank()) + " [" + s.status() + "] score " + Math.round(rt.score(f, s)));
            lines.add("Musters " + s.mustersAnswered() + "/" + s.mustersCalled() + " | training " + s.trainingCycles() + " | commendations " + s.commendations());
            lines.add("Arrears owed to you: " + FactionManager.money(s.arrears()));
            if (!s.postingKind().isEmpty()) lines.add("Posting: " + s.postingKind() + " " + s.postingTarget());
            if (s.musterAlertPending()) lines.add("MUSTER OPEN - rally " + f.military().rallyPoint());
        } else lines.add("You are not enlisted.");
        inv.setItem(4, item(Material.IRON_CHESTPLATE, "&6" + f.name() + " Army", lines, null));
        int slot = 19;
        if (s == null || s.status() != com.argutus.factions.model.Soldier.Status.ACTIVE)
            inv.setItem(slot++, item(Material.LIME_WOOL, "&aEnlist", List.of("Join the standing army at Recruit."), "do:mil-enlist"));
        if (s != null && s.status() == com.argutus.factions.model.Soldier.Status.ACTIVE) {
            inv.setItem(slot++, item(Material.RED_WOOL, "&cDischarge", List.of("Peacetime: muster out to the reserves. Wartime: desertion record."), "do:mil-discharge"));
            inv.setItem(slot++, item(Material.BOOK, "&eTrain", List.of("Run a training cycle (+promotion score)."), "do:mil-train"));
            inv.setItem(slot++, item(Material.GRASS_BLOCK, "&eGarrison This Claim", List.of("Post yourself to the claim you stand in."), "do:mil-garrison"));
            inv.setItem(slot++, item(Material.COMPASS, "&eAnswer Muster", List.of("Answer an open muster call."), "do:mil-answer"));
        }
        if (s != null && s.status() == com.argutus.factions.model.Soldier.Status.RESERVE)
            inv.setItem(slot++, item(Material.YELLOW_WOOL, "&eRecall to Service", List.of("Declared war only; returns at muster-out rank."), "do:mil-recall"));
        inv.setItem(slot++, item(Material.FILLED_MAP, "&eWar Orders", List.of("Dispatch parties, ROE, after-action reports, expected defenders."), "panel:WAR_ORDERS"));
        inv.setItem(slot++, item(Material.GOLD_INGOT, "&eMercenary Board", List.of("Opens the ArgutusNPCs mercenary board when present."), "do:mil-merc"));
        if (f.military().approachActive())
            inv.setItem(slot, item(Material.ENDER_EYE, "&5THE APPROACH", List.of("A plot ripens. Your answer is secret until resolution."), "panel:COUP_APPROACH"));
        // Reserves + pending approvals summary
        List<String> extra = new ArrayList<>();
        for (var sol : f.military().soldiers().values()) {
            if (sol.status() == com.argutus.factions.model.Soldier.Status.RESERVE) extra.add("Reserve: " + FactionManager.nameOf(sol.player()) + " (" + com.argutus.factions.logic.MilitaryMath.rankName(f.governmentId(), sol.rank()) + ")");
            if (sol.promotionApprovalPending()) extra.add("AWAITING LEADER APPROVAL: " + FactionManager.nameOf(sol.player()) + " (past Captain)");
        }
        if (!extra.isEmpty()) inv.setItem(49, item(Material.PAPER, "&eReserves & Approvals", extra, null));
        finish(inv, h);
    }
    private void openWarOrders(Player player) {
        Faction f = m().factionOf(player.getUniqueId());
        Holder h = new Holder(Panel.WAR_ORDERS);
        Inventory inv = open(player, h, 54, "&6War Orders");
        if (f == null) { finish(inv, h); return; }
        List<String> def = new ArrayList<>();
        for (String claim : f.claims()) { int dcount = m().militaryRuntime().expectedDefenders(f, claim); if (dcount > 0) def.add(claim + ": " + dcount + " posted defenders"); }
        if (def.isEmpty()) def.add("No garrison postings - expected defenders come from REAL postings only.");
        inv.setItem(4, item(Material.SHIELD, "&6Expected Defenders", def, null));
        int slot = 19;
        for (String order : List.of("DEFEND", "PATROL", "RAID", "ESCORT", "GARRISON_RELIEF")) {
            inv.setItem(slot++, item(Material.IRON_SWORD, "&eDispatch " + order, List.of("ROE: soldiers-only (change via /f military dispatch).", "Party = all active soldiers, capped by commander rank.", "Orders carry YOUR name into the ledger."), "do:mil-dispatch-" + order));
        }
        inv.setItem(slot++, item(Material.BELL, "&eCall Muster", List.of("Alerts every enlisted member (GUI + login notice)."), "do:mil-muster"));
        List<String> reps = new ArrayList<>();
        for (String r : f.military().reports()) reps.add(r);
        if (reps.isEmpty()) reps.add("No after-action reports yet.");
        inv.setItem(49, item(Material.WRITTEN_BOOK, "&eAfter-Action Reports", reps, null));
        finish(inv, h);
    }
    private void openCoupApproach(Player player) {
        Holder h = new Holder(Panel.COUP_APPROACH);
        Inventory inv = open(player, h, 27, "&5The Approach");
        inv.setItem(4, item(Material.PAPER, "&5A plot ripens in the barracks", List.of("Your choice is SECRET until resolution.", "Officers' choices weigh most; a General is a kingmaker."), null));
        inv.setItem(11, item(Material.RED_WOOL, "&cJOIN the plot", List.of(), "do:mil-approach-JOIN"));
        inv.setItem(13, item(Material.LIME_WOOL, "&aStay LOYAL", List.of("Report it - the leader is warned; the plot may abort or accelerate."), "do:mil-approach-LOYAL"));
        inv.setItem(15, item(Material.WHITE_WOOL, "&fSTAND ASIDE", List.of(), "do:mil-approach-ASIDE"));
        finish(inv, h);
    }

    private void openSpyActions(Player player) {
        Holder h = new Holder(Panel.SPY_ACTIONS);
        Inventory inv = open(player, h, 27, "&6Spy Missions");
        int slot = 9;
        for (SpyAction action : SpyAction.values()) {
            double cost = plugin.getConfig().getDouble("espionage.cost-" + action.id(), action.baseCost());
            List<String> lore = new ArrayList<>();
            lore.add("Cost: " + FactionManager.money(cost) + " from the treasury");
            lore.add("Base success: " + Math.round(action.baseChance() * 100) + "%");
            lore.add(action.hostile() ? "&cHostile - risks exposure and alert immunity." : "Quiet work.");
            lore.add("Officers+ run missions. 24h cooldown per target.");
            inv.setItem(slot++, item(Material.ENDER_EYE, "&e" + action.display(), lore, "spyaction:" + action.id()));
        }
        inv.setItem(18, backItem(Panel.POLITICS));
        inv.setItem(26, closeItem());
    }

    private void openSpyTargets(Player player, Holder holder) {
        Faction mine = m().factionOf(player.getUniqueId());
        SpyAction action = holder.mode == null ? null : SpyAction.fromId(holder.mode);
        if (mine == null || action == null) {
            openPanel(player, Panel.POLITICS, new Holder(Panel.POLITICS));
            return;
        }
        Holder h = new Holder(Panel.SPY_TARGETS);
        h.mode = action.id();
        h.page = holder.page;
        Inventory inv = open(player, h, 54, "&6Target for " + action.display());
        List<ItemStack> items = new ArrayList<>();
        for (Faction f : sortedFactions()) {
            if (f.id().equals(mine.id())) {
                continue;
            }
            items.add(item(Material.WHITE_BANNER, "&e" + f.name(),
                    List.of(m().governmentDisplay(f), "Members: " + f.memberCount() + " | Claims: " + f.claimCount(),
                            "Click to review and confirm the mission."), "spytarget:" + f.id()));
        }
        if (items.isEmpty()) {
            items.add(item(Material.PAPER, "&7No other factions exist", List.of(), null));
        }
        fillList(inv, items, h.page);
        h.page = GuiMath.clampPage(h.page, items.size(), PAGE_SIZE);
    }

    // ------------------------------------------------------------------
    // Vote
    // ------------------------------------------------------------------

    private void openVote(Player player) {
        Faction f = m().factionOf(player.getUniqueId());
        Vote v = f == null ? null : m().activeVoteFor(f);
        if (v == null) {
            openHub(player);
            return;
        }
        Holder h = new Holder(Panel.VOTE);
        Inventory inv = open(player, h, 27, "&6Active Vote");
        long hours = Math.max(0, (v.endsAt() - System.currentTimeMillis()) / 3600000);
        List<String> lines = new ArrayList<>();
        lines.add("&f" + v.description());
        lines.add("Type: " + v.type().name() + " | Proposed by " + FactionManager.nameOf(v.proposer()));
        lines.add("So far: &a" + v.yesCount() + " yes &7/ &c" + v.noCount() + " no");
        lines.add("Ends in ~" + hours + "h (or when everyone eligible has voted).");
        lines.add(v.canVote(player.getUniqueId()) ? "You are eligible to vote." : "&cRestricted vote - you are not eligible.");
        inv.setItem(4, item(Material.PAPER, "&eVote", lines, null));
        if (v.canVote(player.getUniqueId())) {
            boolean mine = v.ballots().getOrDefault(player.getUniqueId(), false);
            boolean cast = v.ballots().containsKey(player.getUniqueId());
            inv.setItem(11, item(Material.LIME_WOOL, "&aVote YES",
                    List.of(cast && mine ? "Your current ballot." : "Cast your ballot."), "do:voteyes"));
            inv.setItem(15, item(Material.RED_WOOL, "&cVote NO",
                    List.of(cast && !mine ? "Your current ballot." : "Cast your ballot."), "do:voteno"));
        }
        inv.setItem(18, backItem(Panel.HUB));
        inv.setItem(26, closeItem());
    }

    // ------------------------------------------------------------------
    // Info & confirm panels
    // ------------------------------------------------------------------

    private void showInfo(Player player, String title, List<String> lines, Panel back) {
        infos.put(player.getUniqueId(), new InfoState(title, lines, back));
        openPanel(player, Panel.INFO, new Holder(Panel.INFO));
    }

    private void openInfoPanel(Player player) {
        InfoState state = infos.get(player.getUniqueId());
        if (state == null) {
            openHub(player);
            return;
        }
        Holder h = new Holder(Panel.INFO);
        Inventory inv = open(player, h, 27, state.title());
        inv.setItem(13, item(Material.PAPER, state.title(), state.lines(), null));
        inv.setItem(18, item(Material.ARROW, "&e< Back", List.of(), "nav:infoback"));
        inv.setItem(26, closeItem());
    }

    private void askConfirm(Player player, String title, List<String> lines, Runnable onConfirm, Panel back) {
        confirms.put(player.getUniqueId(), new ConfirmState(title, lines, onConfirm, back));
        openPanel(player, Panel.CONFIRM, new Holder(Panel.CONFIRM));
    }

    private void openConfirmPanel(Player player) {
        ConfirmState state = confirms.get(player.getUniqueId());
        if (state == null) {
            openHub(player);
            return;
        }
        Holder h = new Holder(Panel.CONFIRM);
        Inventory inv = open(player, h, 27, "&cConfirm: " + state.title());
        inv.setItem(4, item(Material.PAPER, "&e" + state.title(), state.lines(), null));
        inv.setItem(11, item(Material.LIME_WOOL, "&aCONFIRM", List.of("This cannot be undone."), "confirm:yes"));
        inv.setItem(15, item(Material.RED_WOOL, "&cCancel", List.of("Back away."), "confirm:no"));
    }

    /** Build the read-only info pages (same data the chat commands print). */
    private void openInfoKey(Player player, String key) {
        Faction f = m().factionOf(player.getUniqueId());
        if (f == null) {
            openHub(player);
            return;
        }
        switch (key) {
            case "tax" -> {
                double floor = plugin.getConfig().getDouble("tax.floor", 250);
                List<Double> snaps = m().snapshots().getOrDefault(player.getUniqueId(), List.of());
                double avg = snaps.isEmpty() ? m().balance(player.getUniqueId())
                        : com.argutus.factions.logic.TaxMath.averageBalance(snaps);
                showInfo(player, "&eYour Tax Projection", List.of(
                        "Tax rate: &f" + Math.round(f.taxRate() * 100) + "%/week on your average balance above "
                                + FactionManager.money(floor) + ".",
                        "Your balance: &f" + FactionManager.money(m().balance(player.getUniqueId())),
                        "Week average: &f" + FactionManager.money(avg),
                        "Projected levy: &f" + FactionManager.money(m().projectedLevy(f, player.getUniqueId()))),
                        Panel.TREASURY);
            }
            case "board" -> {
                List<String> lines = new ArrayList<>();
                lines.add("The Board (richest by lifetime contributions; the Chairman breaks ties):");
                for (UUID member : m().boardOf(f)) {
                    Faction.MemberData data = f.members().get(member);
                    lines.add(" - " + FactionManager.nameOf(member) + ": "
                            + FactionManager.money(data == null ? 0 : data.lifetimeContribution) + " contributed");
                }
                showInfo(player, "&eThe Board", lines, Panel.GOVERNMENT);
            }
            case "council" -> {
                List<String> lines = new ArrayList<>();
                if (f.council().isEmpty()) {
                    lines.add("No Council yet - it is recalculated at each weekly tax collection from ArgutusCore Skills levels.");
                } else {
                    lines.add("The Council (highest total Skills levels; the first is Director):");
                    for (UUID member : f.council()) {
                        int level = m().skillsHook().totalLevel(member);
                        lines.add(" - " + FactionManager.nameOf(member) + ": total level " + (level < 0 ? "?" : level));
                    }
                }
                showInfo(player, "&eThe Council", lines, Panel.GOVERNMENT);
            }
            case "composition" -> {
                com.argutus.factions.model.CompositionStatus status = m().compositionOf(f);
                List<String> lines = new ArrayList<>();
                lines.add("Composition: &f" + status.display()
                        + (f.compositionRace() != null ? " - state race " + f.compositionRace()
                        + " at " + Math.round(f.compositionShare() * 100) + "%" : "")
                        + ", " + f.compositionDistinctRaces() + " races present (weekly calculation).");
                switch (status) {
                    case ETHNOSTATE -> lines.add("FULL homeland synergy for the state race, cohesion +15 vs coups, "
                            + "upkeep -10%, tax collection +10%. Honorary citizens: no synergy, +5 tax points, no Officer rank.");
                    case DOMINANT -> lines.add("HALF homeland synergy for the state race, cohesion +5 vs coups.");
                    case MELTING_POT -> lines.add("HALF homeland synergy for EVERY member, diversity dividend on jobs, "
                            + "open recruitment - but coups are easier against you (-10) and the treasury keeps only 90% of the levy.");
                    default -> lines.add("No composition effects at this size/mix. 4+ members to count; "
                            + "90%+ one race = Ethnostate, 75-89% = Dominant, 4+ races none above 40% = Melting Pot.");
                }
                if (com.argutus.factions.logic.CompositionMath.nearLine(status, f.compositionShare(),
                        plugin.getConfig().getDouble("composition.near-line-band", 0.10))) {
                    lines.add("&eNear the line: a few departures \u2014 or a single cure \u2014 could end your "
                            + status.display() + ".");
                }
                if (f.vampireWelcome()) {
                    lines.add("&dPolicy: vampires of any race are welcome here.");
                }
                if (m().isCursed(f)) {
                    lines.add("&5Your Theocracy is CURSED: Strength at the Cursed Altar, +25% vs living mobs, "
                            + "fire-resistant rebirth - and holy ground burns you.");
                }
                showInfo(player, "&eComposition", lines, Panel.GOVERNMENT);
            }
            default -> openHub(player);
        }
    }

    // ------------------------------------------------------------------
    // Anvil text input (create / rename / description / secede)
    // ------------------------------------------------------------------

    private void openAnvil(Player player, AnvilMode mode, String title, String placeholder) {
        Inventory inv = Bukkit.createInventory(new AnvilHolder(mode), InventoryType.ANVIL,
                FactionManager.color(title));
        if (inv instanceof AnvilInventory anvil) {
            anvil.setRepairCost(0);
        }
        ItemStack paper = new ItemStack(Material.PAPER);
        ItemMeta meta = paper.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(placeholder);
            paper.setItemMeta(meta);
        }
        inv.setItem(0, paper);
        player.openInventory(inv);
    }

    private void handleAnvilClick(InventoryClickEvent event, AnvilHolder holder) {
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getRawSlot() != 2) {
            return;
        }
        String text = null;
        if (event.getInventory() instanceof AnvilInventory anvil) {
            text = anvil.getRenameText();
        }
        if (text == null || text.trim().isEmpty()) {
            ItemStack result = event.getCurrentItem();
            if (result != null && result.getItemMeta() != null) {
                text = org.bukkit.ChatColor.stripColor(result.getItemMeta().getDisplayName());
            }
        }
        if (text == null) {
            return;
        }
        text = text.trim();
        if (text.isEmpty()) {
            return;
        }
        final String input = text;
        switch (holder.mode) {
            case CREATE -> {
                if (m().factionOf(player.getUniqueId()) != null) {
                    m().msg(player, "&cLeave your current faction first.");
                    player.closeInventory();
                    return;
                }
                if (input.length() < 3 || input.length() > 16 || !input.matches("[A-Za-z0-9_]+")) {
                    m().msg(player, "&cFaction names are 3-16 letters/numbers/underscores.");
                    return;
                }
                if (m().byName(input) != null) {
                    m().msg(player, "&cThat name is taken.");
                    return;
                }
                player.closeInventory();
                plugin.pickMenu().begin(player, input);
            }
            case RENAME -> {
                player.closeInventory();
                act(player, "rename", input);
                reopen(player, Panel.MEMBERS);
            }
            case DESC -> {
                player.closeInventory();
                act(player, "desc", input);
                reopen(player, Panel.MEMBERS);
            }
            case SECEDE -> {
                player.closeInventory();
                act(player, "secede", input);
                reopen(player, Panel.GOVERNMENT);
            }
        }
    }

    // ------------------------------------------------------------------
    // Click routing
    // ------------------------------------------------------------------

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        Object holder = event.getInventory().getHolder();
        if (holder instanceof Holder || holder instanceof AnvilHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (event.getInventory().getHolder() instanceof AnvilHolder anvilHolder) {
            handleAnvilClick(event, anvilHolder);
            return;
        }
        if (!(event.getInventory().getHolder() instanceof Holder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getRawSlot() < 0 || event.getRawSlot() >= event.getInventory().getSize()) {
            return;
        }
        String action = actionOf(event.getCurrentItem());
        if (action == null) {
            return;
        }
        route(player, holder, action);
    }

    private void route(Player player, Holder holder, String action) {
        Faction f = m().factionOf(player.getUniqueId());
        if (action.equals("nav:close")) {
            player.closeInventory();
            return;
        }
        if (action.equals("nav:back")) {
            openPanel(player, backTarget(holder.panel), new Holder(backTarget(holder.panel)));
            return;
        }
        if (action.equals("nav:prev") || action.equals("nav:next")) {
            Holder h = new Holder(holder.panel);
            h.page = holder.page + (action.equals("nav:next") ? 1 : -1);
            h.mode = holder.mode;
            h.targetFaction = holder.targetFaction;
            openPanel(player, holder.panel, h);
            return;
        }
        if (action.equals("nav:infoback")) {
            InfoState state = infos.get(player.getUniqueId());
            openPanel(player, state == null ? Panel.HUB : state.back(), new Holder(Panel.HUB));
            return;
        }
        if (action.equals("confirm:yes")) {
            ConfirmState state = confirms.remove(player.getUniqueId());
            player.closeInventory();
            if (state != null) {
                state.onConfirm().run();
            }
            return;
        }
        if (action.equals("confirm:no")) {
            ConfirmState state = confirms.remove(player.getUniqueId());
            openPanel(player, state == null ? Panel.HUB : state.back(), new Holder(Panel.HUB));
            return;
        }
        if (action.startsWith("panel:")) {
            Panel panel = Panel.valueOf(action.substring("panel:".length()));
            Holder h = new Holder(panel);
            h.targetFaction = holder.targetFaction;
            openPanel(player, panel, h);
            return;
        }
        if (action.startsWith("viewfaction:")) {
            Holder h = new Holder(Panel.FACTION_INFO);
            h.targetFaction = UUID.fromString(action.substring("viewfaction:".length()));
            openPanel(player, Panel.FACTION_INFO, h);
            return;
        }
        if (action.startsWith("viewrelation:")) {
            Holder h = new Holder(Panel.RELATION);
            h.targetFaction = UUID.fromString(action.substring("viewrelation:".length()));
            openPanel(player, Panel.RELATION, h);
            return;
        }
        if (action.startsWith("member:")) {
            Holder h = new Holder(Panel.MEMBER_DETAIL);
            h.targetPlayer = UUID.fromString(action.substring("member:".length()));
            openPanel(player, Panel.MEMBER_DETAIL, h);
            return;
        }
        if (action.startsWith("picker:")) {
            Holder h = new Holder(Panel.PICKER);
            h.mode = action.substring("picker:".length());
            openPanel(player, Panel.PICKER, h);
            return;
        }
        if (action.startsWith("pick:")) {
            handlePick(player, holder, UUID.fromString(action.substring("pick:".length())));
            return;
        }
        if (action.startsWith("amountmode:")) {
            Holder h = new Holder(Panel.AMOUNT);
            h.mode = action.substring("amountmode:".length());
            openPanel(player, Panel.AMOUNT, h);
            return;
        }
        if (action.startsWith("amount:")) {
            handleAmount(player, holder, action.substring("amount:".length()));
            return;
        }
        if (action.startsWith("tax:")) {
            act(player, "settax", action.substring("tax:".length()));
            reopen(player, Panel.TREASURY);
            return;
        }
        if (action.startsWith("govconfirm:")) {
            act(player, "gov", action.substring("govconfirm:".length()));
            reopen(player, Panel.GOVERNMENT);
            return;
        }
        if (action.startsWith("gov:")) {
            Holder h = new Holder(Panel.GOV_DETAIL);
            h.payload = action.substring("gov:".length());
            openPanel(player, Panel.GOV_DETAIL, h);
            return;
        }
        if (action.startsWith("title:")) {
            act(player, "title", action.substring("title:".length()));
            reopen(player, Panel.GOVERNMENT);
            return;
        }
        if (action.startsWith("doctrine:")) {
            String doctrineId = action.substring("doctrine:".length());
            if (f != null && doctrineId.equals(f.doctrineId())) {
                m().msg(player, "&cThat is already your doctrine.");
                return;
            }
            var doctrine = com.argutus.factions.model.Doctrine.fromId(doctrineId);
            askConfirm(player, "Change doctrine to " + doctrine.display(),
                    List.of("Costs " + FactionManager.money(plugin.getConfig().getDouble("doctrines.change-cost", 250))
                            + " from the treasury, 7-day cooldown."),
                    () -> {
                        act(player, "doctrine", doctrineId);
                        reopen(player, Panel.GOVERNMENT);
                    }, Panel.DOCTRINES);
            return;
        }
        if (action.startsWith("rel:")) {
            handleRelation(player, holder, action.substring("rel:".length()));
            return;
        }
        if (action.startsWith("spyaction:")) {
            Holder h = new Holder(Panel.SPY_TARGETS);
            h.mode = action.substring("spyaction:".length());
            openPanel(player, Panel.SPY_TARGETS, h);
            return;
        }
        if (action.startsWith("spytarget:")) {
            handleSpyTarget(player, holder, UUID.fromString(action.substring("spytarget:".length())));
            return;
        }
        if (action.startsWith("info:")) {
            openInfoKey(player, action.substring("info:".length()));
            return;
        }
        if (action.startsWith("anvil:")) {
            AnvilMode mode = AnvilMode.valueOf(action.substring("anvil:".length()));
            switch (mode) {
                case CREATE -> openAnvil(player, mode, "&6Name your faction", "New faction name");
                case RENAME -> openAnvil(player, mode, "&6Rename faction", f == null ? "" : f.name());
                case DESC -> openAnvil(player, mode, "&6Faction description",
                        f == null || f.description().isEmpty() ? "Description" : f.description());
                case SECEDE -> openAnvil(player, mode, "&6Name your new faction", "New faction name");
            }
            return;
        }
        if (action.startsWith("forminstant:")) {
            // INSTANT: the historical confirm + declaration, byte-identical.
            Holder h = new Holder(Panel.RELATION);
            h.targetFaction = holder.targetFaction;
            String kind = action.substring("forminstant:".length());
            Faction target = holder.targetFaction == null ? null : m().byId(holder.targetFaction);
            if (target == null) { openPanel(player, Panel.DIPLOMACY, new Holder(Panel.DIPLOMACY)); return; }
            if (kind.equals("religious")) {
                askConfirm(player, "Declare RELIGIOUS war on " + target.name(),
                        List.of("Needs ArgutusFaith and a religious casus belli.",
                                "Casus belli evidence will be shown in chat.",
                                "Treasury is charged on declaration."),
                        () -> { act(player, "war", target.name(), "religious"); reopen(player, Panel.DIPLOMACY); }, Panel.DIPLOMACY);
            } else {
                askConfirm(player, "Declare war on " + target.name(),
                        List.of("War enables PvP and overclaiming between your factions.",
                                "Your government may turn this into a vote instead.",
                                "&7Instant form: entered as what it was - the section L7.6 ambush stigma is the price of speed."),
                        () -> { act(player, "war", target.name()); reopen(player, Panel.DIPLOMACY); }, Panel.DIPLOMACY);
            }
            return;
        }
        if (action.startsWith("formletter:")) {
            Holder h = new Holder(Panel.LETTER_CHANNEL);
            h.targetFaction = holder.targetFaction;
            h.payload = action.substring("formletter:".length());
            openPanel(player, Panel.LETTER_CHANNEL, h);
            return;
        }
        if (action.startsWith("letterchannel:")) {
            String[] parts = action.substring("letterchannel:".length()).split(":");
            String channel = parts[0];
            String kind = parts.length > 1 ? parts[1] : "plain";
            Faction target = holder.targetFaction == null ? null : m().byId(holder.targetFaction);
            if (target == null) { openPanel(player, Panel.DIPLOMACY, new Holder(Panel.DIPLOMACY)); return; }
            if (kind.equals("religious")) act(player, "war", target.name(), "religious", "letter", channel);
            else act(player, "war", target.name(), "letter", channel);
            reopen(player, Panel.DIPLOMACY);
            return;
        }
        if (action.startsWith("traditiontake:")) {
            String id = action.substring("traditiontake:".length());
            act(player, "tradition", "take", id);
            reopen(player, Panel.TRADITIONS);
            return;
        }
        if (action.startsWith("traditionfounding:")) {
            String id = action.substring("traditionfounding:".length());
            act(player, "tradition", "founding", id);
            reopen(player, Panel.TRADITIONS);
            return;
        }
        if (action.startsWith("traditionreplace:")) {
            // traditionreplace:<slot>:<newId> - replacement carries cost + possible REPUDIATION (R37): confirm first.
            String[] parts = action.substring("traditionreplace:".length()).split(":");
            String slotIdx = parts[0];
            String newId = parts.length > 1 ? parts[1] : "";
            var cur = f == null ? null : f.traditionAt(Integer.parseInt(slotIdx));
            boolean repudiation = cur != null && com.argutus.factions.logic.TraditionMath.isRepudiation(
                    "FOUNDING".equals(cur.via()),
                    Math.max(0, (System.currentTimeMillis() - cur.acquiredAt()) / 86_400_000L),
                    plugin.getConfig().getLong("traditions.identity-crisis-held-days", 90));
            askConfirm(player, "Replace tradition in slot " + slotIdx,
                    List.of("Costs " + FactionManager.money(plugin.getConfig().getDouble("traditions.replace-cost", 500))
                                    + " from the treasury; 30-day slot cooldown.",
                            repudiation ? "&5REPUDIATION: this files a crisis input AND a Crown TRADITION_REPUDIATED legitimacy event (R37)."
                                    : "An ordinary swap - Factions-internal only."),
                    () -> { act(player, "tradition", "replace", slotIdx, newId); reopen(player, Panel.TRADITIONS); },
                    Panel.TRADITIONS);
            return;
        }
        if (action.equals("traditionvisibility")) {
            act(player, "tradition", "visibility", f != null && f.traditionsHidden() ? "public" : "hidden");
            reopen(player, Panel.TRADITIONS);
            return;
        }
        if (action.equals("vetorelease")) {
            act(player, "veto", "release");
            reopen(player, Panel.TRADITIONS);
            return;
        }
        if (action.startsWith("do:")) {
            handleDo(player, holder, action.substring("do:".length()));
            return;
        }
    }

    private void handlePick(Player player, Holder holder, UUID picked) {
        String name = FactionManager.nameOf(picked);
        String mode = holder.mode == null ? "" : holder.mode;
        switch (mode) {
            case "INVITE" -> {
                act(player, "invite", name);
                Holder h = new Holder(Panel.PICKER);
                h.mode = "INVITE";
                h.page = holder.page;
                reopen(player, Panel.PICKER, h);
            }
            case "ELECT" -> {
                act(player, "elect", name);
                reopen(player, Panel.GOVERNMENT);
            }
            case "DEPUTY" -> {
                act(player, "deputy", name);
                reopen(player, Panel.GOVERNMENT);
            }
            case "PLANT" -> {
                act(player, "spy", "plant", name);
                reopen(player, Panel.POLITICS);
            }
            case "EXILE" -> askConfirm(player, "Exile " + name,
                    List.of("Exile the marked traitor " + name + " (14-day no-rejoin)."),
                    () -> {
                        act(player, "exile", name);
                        reopen(player, Panel.POLITICS);
                    }, Panel.POLITICS);
            case "PARDON" -> {
                act(player, "pardon", name);
                reopen(player, Panel.POLITICS);
            }
            default -> {
            }
        }
    }

    private void handleAmount(Player player, Holder holder, String value) {
        Faction f = m().factionOf(player.getUniqueId());
        if (f == null) {
            openHub(player);
            return;
        }
        boolean deposit = !"withdraw".equals(holder.mode);
        double amount;
        if (value.equals("ALL")) {
            amount = deposit ? m().balance(player.getUniqueId()) : f.treasury().balance();
        } else {
            amount = Double.parseDouble(value);
        }
        if (amount <= 0) {
            m().msg(player, deposit ? "&cYou have nothing to deposit." : "&cThe treasury is empty.");
            return;
        }
        final double chosen = amount;
        if (!deposit && chosen >= f.treasury().balance() - 1e-9) {
            askConfirm(player, "Empty the treasury?",
                    List.of("Withdrawing " + FactionManager.money(chosen) + " takes the treasury to zero.",
                            "Your government's spending rules still apply."),
                    () -> {
                        act(player, "withdraw", String.valueOf(chosen));
                        reopen(player, Panel.TREASURY);
                    }, Panel.TREASURY);
            return;
        }
        act(player, deposit ? "deposit" : "withdraw", String.valueOf(chosen));
        reopen(player, Panel.TREASURY);
    }

    private void handleRelation(Player player, Holder holder, String relation) {
        Faction target = holder.targetFaction == null ? null : m().byId(holder.targetFaction);
        if (target == null) {
            openPanel(player, Panel.DIPLOMACY, new Holder(Panel.DIPLOMACY));
            return;
        }
        String name = target.name();
        if (relation.equals("RWAR") && m().lettersHook().present()) {
            Holder h = new Holder(Panel.DIPLOMACY_FORM);
            h.targetFaction = target.id();
            h.payload = "religious";
            openPanel(player, Panel.DIPLOMACY_FORM, h);
            return;
        }
        if (relation.equals("RWAR")) {
            askConfirm(player, "Declare RELIGIOUS war on " + name,
                    List.of("Needs ArgutusFaith and a religious casus belli.",
                            "Casus belli evidence will be shown in chat.",
                            "Treasury is charged on declaration."),
                    () -> {
                        act(player, "war", name, "religious");
                        reopen(player, Panel.DIPLOMACY);
                    }, Panel.DIPLOMACY);
            return;
        }
        if (relation.equals("LIFTBLOCKADE")) {
            askConfirm(player, "Settlement term: LIFT BLOCKADE vs " + name,
                    List.of("Chosen BEFORE peace. Lifts all YOUR blockades in this war.",
                            "No indemnity on a click - name one via /f settlement LIFT_BLOCKADE <amount>.",
                            "Only the WINNER's leader may impose terms."),
                    () -> {
                        act(player, "settlement", "LIFT_BLOCKADE");
                        reopen(player, Panel.DIPLOMACY);
                    }, Panel.DIPLOMACY);
            return;
        }
        if (relation.equals("JOINWAR")) {
            act(player, "joinwar", name);
            reopen(player, Panel.DIPLOMACY);
            return;
        }
        if (relation.equals("WAR") && m().lettersHook().present()) {
            Holder h = new Holder(Panel.DIPLOMACY_FORM);
            h.targetFaction = target.id();
            h.payload = "plain";
            openPanel(player, Panel.DIPLOMACY_FORM, h);
            return;
        }
        if (relation.equals("WAR")) {
            askConfirm(player, "Declare war on " + name,
                    List.of("War enables PvP and overclaiming between your factions.",
                            "Your government may turn this into a vote instead."),
                    () -> {
                        act(player, "war", name);
                        reopen(player, Panel.DIPLOMACY);
                    }, Panel.DIPLOMACY);
            return;
        }
        String sub = switch (relation) {
            case "ALLY" -> "ally";
            case "TRUCE" -> "truce";
            case "PEACE" -> "peace";
            default -> "neutral";
        };
        act(player, sub, name);
        Holder h = new Holder(Panel.RELATION);
        h.targetFaction = target.id();
        reopen(player, Panel.RELATION, h);
    }

    private void handleSpyTarget(Player player, Holder holder, UUID targetId) {
        Faction target = m().byId(targetId);
        SpyAction spyAction = holder.mode == null ? null : SpyAction.fromId(holder.mode);
        if (target == null || spyAction == null) {
            openPanel(player, Panel.POLITICS, new Holder(Panel.POLITICS));
            return;
        }
        double cost = plugin.getConfig().getDouble("espionage.cost-" + spyAction.id(), spyAction.baseCost());
        askConfirm(player, spyAction.display() + " on " + target.name(),
                List.of("Cost: " + FactionManager.money(cost) + " from your treasury.",
                        "Base success chance: " + Math.round(spyAction.baseChance() * 100)
                                + "% (the Watch and distance modify it).",
                        spyAction.hostile() ? "&cHostile: failure can expose your faction." : "Quiet work."),
                () -> {
                    act(player, "spy", spyAction.id(), target.name());
                    reopen(player, Panel.POLITICS);
                }, Panel.POLITICS);
    }

    private void handleDo(Player player, Holder holder, String verb) {
        Faction f = m().factionOf(player.getUniqueId());
        switch (verb) {
            case "constitution" -> {
                player.closeInventory();
                org.bukkit.Bukkit.dispatchCommand(player, "f constitution");
            }
            case "create" -> openAnvil(player, AnvilMode.CREATE, "&6Name your faction", "New faction name");
            case "accept" -> {
                act(player, "accept");
                reopen(player, Panel.HUB);
            }
            case "deny" -> {
                act(player, "deny");
                reopen(player, Panel.HUB);
            }
            case "join" -> {
                Faction target = holder.targetFaction == null ? null : m().byId(holder.targetFaction);
                if (target != null) {
                    act(player, "join", target.name());
                }
                reopen(player, Panel.HUB);
            }
            case "home" -> {
                player.closeInventory();
                act(player, "home");
            }
            case "chatcycle" -> {
                FactionManager.ChatMode mode = m().chatModes()
                        .getOrDefault(player.getUniqueId(), FactionManager.ChatMode.PUBLIC);
                FactionManager.ChatMode next = switch (mode) {
                    case PUBLIC -> FactionManager.ChatMode.FACTION;
                    case FACTION -> FactionManager.ChatMode.ALLY;
                    case ALLY -> FactionManager.ChatMode.PUBLIC;
                };
                act(player, "chat", next.name().toLowerCase());
                reopen(player, Panel.HUB);
            }
            case "leave" -> askConfirm(player, "Leave " + (f == null ? "your faction" : f.name()),
                    List.of("You lose your rank, claims access and faction home."),
                    () -> {
                        act(player, "leave");
                        reopen(player, Panel.HUB);
                    }, Panel.HUB);
            case "disband" -> askConfirm(player, "DISBAND " + (f == null ? "" : f.name()),
                    List.of("&cThis destroys the faction: all claims, the treasury",
                            "&cand every member's membership. There is NO undo."),
                    () -> {
                        act(player, "disband");
                        reopen(player, Panel.HUB);
                    }, Panel.HUB);
            case "toggleopen" -> {
                if (f != null) {
                    act(player, f.open() ? "close" : "open");
                }
                reopen(player, Panel.MEMBERS);
            }
            case "promote", "demote" -> {
                if (holder.targetPlayer != null) {
                    act(player, verb, FactionManager.nameOf(holder.targetPlayer));
                }
                Holder h = new Holder(Panel.MEMBER_DETAIL);
                h.targetPlayer = holder.targetPlayer;
                reopen(player, Panel.MEMBER_DETAIL, h);
            }
            case "kick" -> {
                UUID target = holder.targetPlayer;
                askConfirm(player, "Kick " + (target == null ? "" : FactionManager.nameOf(target)),
                        List.of("Remove this member from the faction.",
                                "In vote-kick governments this starts the binding vote instead."),
                        () -> {
                            if (target != null) {
                                act(player, "kick", FactionManager.nameOf(target));
                            }
                            reopen(player, Panel.MEMBERS);
                        }, Panel.MEMBERS);
            }
            case "exile" -> {
                UUID target = holder.targetPlayer;
                askConfirm(player, "Exile " + (target == null ? "" : FactionManager.nameOf(target)),
                        List.of("Exile the marked traitor (14-day no-rejoin)."),
                        () -> {
                            if (target != null) {
                                act(player, "exile", FactionManager.nameOf(target));
                            }
                            reopen(player, Panel.MEMBERS);
                        }, Panel.MEMBERS);
            }
            case "pardon" -> {
                if (holder.targetPlayer != null) {
                    act(player, "pardon", FactionManager.nameOf(holder.targetPlayer));
                }
                Holder h = new Holder(Panel.MEMBER_DETAIL);
                h.targetPlayer = holder.targetPlayer;
                reopen(player, Panel.MEMBER_DETAIL, h);
            }
            case "claim" -> {
                act(player, "claim");
                reopen(player, Panel.CLAIMS);
            }
            case "unclaim" -> askConfirm(player, "Unclaim this chunk",
                    List.of("The faction gives up the chunk you are standing in.",
                            "Anything built here loses faction protection."),
                    () -> {
                        act(player, "unclaim");
                        reopen(player, Panel.CLAIMS);
                    }, Panel.CLAIMS);
            case "sethome" -> {
                act(player, "sethome");
                reopen(player, Panel.CLAIMS);
            }
            case "overclaim" -> askConfirm(player, "Overclaim this chunk",
                    List.of("Seize the enemy border chunk you are standing on.",
                            "War only - this is an act of war."),
                    () -> {
                        act(player, "overclaim");
                        reopen(player, Panel.CLAIMS);
                    }, Panel.CLAIMS);
            case "challenge" -> {
                act(player, "challenge");
                reopen(player, Panel.GOVERNMENT);
            }
            case "challengeaccept" -> {
                act(player, "challenge", "accept");
                reopen(player, Panel.GOVERNMENT);
            }
            case "crown" -> {
                act(player, "crown");
                reopen(player, Panel.GOVERNMENT);
            }
            case "rite" -> askConfirm(player, "Begin the Desecration Rite",
                    List.of("A hostile Theocracy rite at a rival altar."),
                    () -> {
                        act(player, "rite");
                        reopen(player, Panel.GOVERNMENT);
                    }, Panel.GOVERNMENT);
            case "mil-enlist" -> { act(player, "military", "enlist"); reopen(player, Panel.MILITARY); }
            case "mil-discharge" -> { act(player, "military", "discharge"); reopen(player, Panel.MILITARY); }
            case "mil-recall" -> { act(player, "military", "recall"); reopen(player, Panel.MILITARY); }
            case "mil-train" -> { act(player, "military", "train"); reopen(player, Panel.MILITARY); }
            case "mil-answer" -> { act(player, "military", "answer"); reopen(player, Panel.MILITARY); }
            case "mil-merc" -> { act(player, "mercenary"); reopen(player, Panel.MILITARY); }
            case "mil-muster" -> { act(player, "military", "muster"); reopen(player, Panel.WAR_ORDERS); }
            case "mil-garrison" -> {
                if (f != null) {
                    String key = FactionManager.chunkKey(player.getLocation().getChunk());
                    if (f.claims().contains(key)) act(player, "military", "post", "garrison", key);
                    else m().msg(player, "&cStand in one of your faction's claims to garrison it.");
                }
                reopen(player, Panel.MILITARY);
            }
            case "watchtoggle" -> {
                if (f != null) {
                    act(player, "watch", f.watchEnabled() ? "off" : "on");
                }
                reopen(player, Panel.POLITICS);
            }
            case "vampiretoggle" -> {
                if (f != null) {
                    act(player, "policy", "vampirewelcome", f.vampireWelcome() ? "off" : "on");
                }
                reopen(player, Panel.GOVERNMENT);
            }
            case "couppalace" -> askConfirm(player, "Start a palace coup",
                    List.of("Bond: " + FactionManager.money(plugin.getConfig().getDouble("coups.bond", 250))
                            + ". Officers gather secret signatures against the leader."),
                    () -> {
                        act(player, "coup", "palace");
                        reopen(player, Panel.POLITICS);
                    }, Panel.POLITICS);
            case "couprevolt" -> askConfirm(player, "Start a popular revolt",
                    List.of("Bond: " + FactionManager.money(plugin.getConfig().getDouble("coups.bond", 250))
                            + ". Any member may sign the petition."),
                    () -> {
                        act(player, "revolt");
                        reopen(player, Panel.POLITICS);
                    }, Panel.POLITICS);
            case "coupnoconf" -> askConfirm(player, "Call no-confidence",
                    List.of("Junta officers: force a confidence vote on the Commander."),
                    () -> {
                        act(player, "coup", "noconfidence");
                        reopen(player, Panel.POLITICS);
                    }, Panel.POLITICS);
            case "coupsign" -> {
                act(player, "coup", "sign");
                reopen(player, Panel.POLITICS);
            }
            case "stepdown" -> askConfirm(player, "Step down",
                    List.of("Yield leadership to the revolt. The plotter takes over."),
                    () -> {
                        act(player, "coup", "stepdown");
                        reopen(player, Panel.POLITICS);
                    }, Panel.POLITICS);
            case "coupvote" -> {
                act(player, "coup", "vote");
                reopen(player, Panel.POLITICS);
            }
            case "couprefuse" -> askConfirm(player, "Refuse the revolt",
                    List.of("&cRefusing a successful revolt starts a CIVIL WAR."),
                    () -> {
                        act(player, "coup", "refuse");
                        reopen(player, Panel.POLITICS);
                    }, Panel.POLITICS);
            case "spyreport" -> {
                act(player, "spy", "report");
                reopen(player, Panel.POLITICS);
            }
            case "voteyes" -> {
                act(player, "vote", "yes");
                reopen(player, Panel.HUB);
            }
            case "voteno" -> {
                act(player, "vote", "no");
                reopen(player, Panel.HUB);
            }
            default -> {
                if (verb.startsWith("mil-dispatch-")) {
                    String order = verb.substring("mil-dispatch-".length());
                    askConfirm(player, "Dispatch " + order,
                            List.of("ROE soldiers-only; your name enters the ledger as the ordering authority.", "Risk: a present leader/officer is a body on the field - killable and capturable."),
                            () -> { act(player, "military", "dispatch", order, "SOLDIERS_ONLY", f == null ? "" : m().militaryRuntime().capitalClaim(f)); reopen(player, Panel.WAR_ORDERS); }, Panel.WAR_ORDERS);
                } else if (verb.startsWith("mil-approach-")) {
                    act(player, "military", "approach", verb.substring("mil-approach-".length()).toLowerCase());
                    reopen(player, Panel.HUB);
                } else if (verb.startsWith("civilwar:")) {
                    String choice = verb.substring("civilwar:".length());
                    askConfirm(player, "Civil war settlement: " + choice,
                            List.of("This settles the civil war for your faction. Final."),
                            () -> {
                                act(player, "civilwar", choice);
                                reopen(player, Panel.POLITICS);
                            }, Panel.POLITICS);
                }
            }
        }
    }
}

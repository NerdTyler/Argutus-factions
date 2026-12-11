package com.argutus.factions.command;

import com.argutus.factions.ArgutusFactions;
import com.argutus.factions.FactionManager;
import com.argutus.factions.gov.GovernmentModule;
import com.argutus.factions.gov.MonarchyModule;
import com.argutus.factions.gov.RepublicModule;
import com.argutus.factions.logic.ClaimMap;
import com.argutus.factions.model.Faction;
import com.argutus.factions.model.Rank;
import com.argutus.factions.model.Relation;
import com.argutus.factions.model.Vote;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class FCommand implements CommandExecutor, TabCompleter, Listener {

    private final ArgutusFactions plugin;

    /** Pending Warband leadership challenges, keyed by the Warlord's uuid. */
    private record Challenge(UUID challenger, long expires) {
    }

    private final Map<UUID, Challenge> challenges = new HashMap<>();

    /**
     * v1.6.4 parity fix (audit V18, POLICY DECISION - flagged for Tyler):
     * the GUI confirms destructive actions in-panel (FactionMenu.askConfirm)
     * while the text leg executed immediately. Direction taken: the STRICTER
     * leg wins - text commands now confirm by repetition (run the same
     * command twice within 30s). guiAction() sets guiDispatch so GUI clicks,
     * which already passed the GUI's own confirm panel, are not double-gated.
     */
    private boolean guiDispatch;
    private record TextConfirm(String key, long expires) {
    }

    private final Map<UUID, TextConfirm> textConfirms = new HashMap<>();

    public FCommand(ArgutusFactions plugin) {
        this.plugin = plugin;
    }

    /**
     * v1.6.10 (flow-train audit NEW-3): nothing armed survives relog.
     * A pending repeat-to-confirm dies with the session (it also expired
     * on its own 30s clock), and a Warband leadership challenge ends
     * when either fighter logs off: accept already refused an offline
     * challenger, so the entry now goes too instead of lingering to its
     * 5-minute expiry or reviving on a quick relog. Registered as a
     * listener in ArgutusFactions.onEnable for this handler.
     */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        textConfirms.remove(id);
        challenges.remove(id);
        challenges.values().removeIf(c -> c.challenger().equals(id));
    }

    private FactionManager m() {
        return plugin.manager();
    }

    private Faction own(Player player) {
        return m().factionOf(player.getUniqueId());
    }

    private Rank rank(Player player, Faction f) {
        return f == null ? null : f.rankOf(player.getUniqueId());
    }

    private boolean needFaction(Player player) {
        if (own(player) == null) {
            m().msg(player, "&cYou are not in a faction.");
            return true;
        }
        return false;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("admin")) {
            return admin(sender, args);
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Players only (except /f admin).");
            return true;
        }
        // v1.4.0: any /f command by the leader counts as leader activity.
        m().touchLeaderActivity(player.getUniqueId());
        if (args.length == 0) {
            // Migration review highlight: once per leader until they read /f constitution.
            Faction ownF = own(player);
            if (ownF != null && rank(player, ownF) == Rank.LEADER && ownF.constitution() != null
                    && ownF.constitution().reviewPending()) {
                m().msg(player, "&6Your faction's constitution was drafted from your government "
                        + "when constitutions arrived - read it with &f/f constitution&6. "
                        + "Gates don't change until Justice/Phase 9 consume the articles.");
            }
            openMenu(player);
            return true;
        }
        dispatch(player, args);
        return true;
    }

    /** Bare /f opens the management GUI; /f help keeps the text list. */
    private void openMenu(Player player) {
        if (plugin.menu() != null) {
            plugin.menu().openHub(player);
        } else {
            help(player);
        }
    }

    /**
     * GUI entry point (FactionMenu): runs a player subcommand through the
     * exact same handlers as chat, so every rank/government rule is enforced
     * identically. Never routes "admin".
     */
    public void guiAction(Player player, String... args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("admin")) {
            return;
        }
        guiDispatch = true;
        try {
            dispatch(player, args);
        } finally {
            guiDispatch = false;
        }
    }

    /**
     * v1.6.4 (V18): repeat-to-confirm for the destructive text commands -
     * the same set the GUI confirms in-panel (disband, leave, kick, unclaim,
     * overclaim, doctrine change, war declaration, spy mission, exile, coup
     * starts and revolt responses, rite, civil-war settlement, settlement
     * terms, military dispatch, tradition replace, full-treasury withdraw).
     * (Settlement terms + military dispatch joined the set in v1.6.5; this
     * list and the help line were brought up to date in v1.6.6, PD-1.
     * Joinwar joined the set in v1.6.10, flow-train audit NEW-1.)
     * Returns true when the action may
     * proceed: either the GUI already confirmed it (guiDispatch), or the
     * player just repeated the identical command inside the 30s window.
     * The key must identify the exact action (command + target + options).
     */
    private boolean confirmText(Player player, String key, String what) {
        if (guiDispatch) {
            return true;
        }
        long now = System.currentTimeMillis();
        TextConfirm pending = textConfirms.get(player.getUniqueId());
        if (pending != null && pending.key().equals(key) && now < pending.expires()) {
            textConfirms.remove(player.getUniqueId());
            return true;
        }
        textConfirms.put(player.getUniqueId(), new TextConfirm(key, now + 30_000L));
        m().msg(player, "&e&lCONFIRM: &e" + what + " &7- repeat the same command within 30 seconds to confirm. "
                + "(The GUI confirms these in-panel; the text leg now matches it.)");
        return false;
    }

    private void dispatch(Player player, String[] args) {
        switch (args[0].toLowerCase()) {
            case "menu", "gui" -> openMenu(player);
            case "help" -> help(player);
            case "create" -> create(player, args);
            case "disband" -> disband(player);
            case "info" -> info(player, args);
            case "list" -> list(player);
            case "invite" -> invite(player, args);
            case "accept" -> acceptInvite(player);
            case "deny" -> denyInvite(player);
            case "join" -> join(player, args);
            case "leave" -> leave(player);
            case "kick" -> kick(player, args);
            case "trust" -> trust(player, args, true);
            case "untrust" -> trust(player, args, false);
            case "trustlist", "trusted" -> trustList(player);
            case "promote" -> changeRank(player, args, true);
            case "demote" -> changeRank(player, args, false);
            case "claim" -> claim(player);
            case "unclaim" -> unclaim(player);
            case "claims" -> claims(player);
            case "map" -> map(player);
            case "territory" -> territory(player, args);
            case "home" -> home(player);
            case "sethome" -> sethome(player);
            case "desc" -> desc(player, args);
            case "rename" -> rename(player, args);
            case "open" -> setOpen(player, true);
            case "close" -> setOpen(player, false);
            case "tax" -> tax(player);
            case "settax" -> setTax(player, args);
            case "deposit" -> deposit(player, args);
            case "withdraw" -> withdraw(player, args);
            case "balance", "bal" -> balance(player);
            case "gov" -> gov(player, args);
            case "title" -> title(player, args);
            case "chat" -> chat(player, args);
            case "ally" -> relation(player, args, Relation.ALLY);
            case "truce" -> relation(player, args, Relation.TRUCE);
            case "neutral" -> relation(player, args, Relation.NEUTRAL);
            case "enemy", "war" -> war(player, args);
            case "peace" -> relation(player, args, Relation.TRUCE);
            case "vote" -> vote(player, args);
            case "elect" -> elect(player, args);
            case "challenge" -> challenge(player, args);
            case "crown" -> crown(player);
            case "doctrine" -> doctrine(player, args);
            case "coup" -> coup(player, args);
            case "revolt" -> revolt(player);
            case "exile" -> exilePardon(player, args, true);
            case "pardon" -> exilePardon(player, args, false);
            case "spy" -> spy(player, args);
            case "watch" -> watch(player, args);
            case "composition" -> composition(player);
            case "policy" -> policy(player, args);
            case "rite" -> rite(player);
            case "deputy" -> deputy(player, args);
            case "board" -> board(player);
            case "council" -> council(player);
            case "secede" -> secede(player, args);
            case "civilwar" -> civilwar(player, args);
            case "overclaim" -> overclaim(player);
            case "joinwar" -> joinwar(player, args);
            case "settlement" -> settlement(player, args);
            case "heir" -> heir(player, args);
            case "military", "army" -> military(player, args);
            case "mercenary", "merc" -> mercenary(player);
            case "constitution" -> constitution(player, args);
            case "tradition", "traditions" -> tradition(player, args);
            case "veto" -> veto(player, args);
            case "quest" -> quest(player, args);
            case "link" -> link(player, args);
            case "invasion" -> invasion(player, args);
            default -> {
                m().msg(player, "&cUnknown command. /f help");
            }
        }
    }

    private void help(Player player) {
        String[] lines = {
                "&e/f &7- open the faction management GUI (every action below is in it)",
                "&e/f create <name> &7- found a faction (government pick menu)",
                "&e/f info [faction] &7- faction details   &e/f list &7- all factions",
                "&e/f invite <player> &7/ &eaccept &7/ &edeny   &e/f join <faction> &7(open factions)",
                "&e/f leave &7/ &ekick <player> &7/ &epromote &7/ &edemote <player>",
                "&e/f trust <player|faction|company> &7/ &euntrust &7/ &etrustlist &7- trusted outsiders may build/open in your claims (officers+; prefix player:/faction:/company: pins the kind, war suspends group trust)",
                "&e/f claim &7/ &eunclaim &7/ &eclaims &7/ &ehome &7/ &esethome",
                "&e/f map &7- chunk map around you (north-up; also in the GUI: Claims > Chunk Map)",
                "&e/f territory on|off &7- personal alert when you enter/leave claimed land (default on)",
                "&e/f tax &7- your projected weekly levy   &e/f settax <pct>",
                "&e/f deposit <amt> &7/ &ewithdraw <amt> &7/ &ebalance &7- treasury",
                "&e/f gov <government> &7- change government (500, 7d cooldown)",
                "&e/f title <title> &7- change style title (100, shares gov cooldown)",
                "&e/f chat [public|faction|ally] &7- chat channel",
                "&e/f ally|truce|neutral|peace <faction> &7/ &e/f war <faction> [religious] [territorial] [letter [channel]] &7- letter = declare BY LETTER via ArgutusLetters (section L7 package; pouch earns ZERO, R61)",
                "&e/f joinwar <faction> &7- answer a Call to the Faithful (co-religionists) &7/ &e/f settlement [term] &7- religious-war peace terms &7/ &e/f settlement LIFT_BLOCKADE [amount] &7- lift your blockades in a war you are winning (optional indemnity)",
                "&e/f vote yes|no &7/ &e/f elect <player> &7(Republic) &7/ &e/f challenge &7(Warband) &7/ &e/f crown &7(Monarchy regency)",
                "&e/f doctrine [name] &7- view/change the faction doctrine (250, 7d cooldown)",
                "&e/f coup [palace|noconfidence|sign|stepdown|vote|refuse] &7/ &e/f revolt &7/ &e/f exile|pardon <player>",
                "&e/f spy <recon|map|steal|sabotage|incite|decapitate> <faction> &7/ &e/f spy plant <player> &7/ &e/f spy report",
                "&e/f watch on|off &7- counter-espionage Watch (25/day)   &e/f composition &7- racial composition status",
                "&e/f rite &7(Theocracy) &7/ &e/f deputy <player> &7(Fascist) &7/ &e/f board &7(Oligarchy) &7/ &e/f council &7(Technocracy)",
                "&e/f secede <name> &7(Feudal lord) &7/ &e/f civilwar amnesty|exile|survive &7/ &e/f overclaim &7(war only)",
                "&e/f desc <text>|clear &7/ &erename <name> &7/ &eopen &7/ &eclose &7/ &edisband",
                "&e/f policy vampirewelcome on|off &7- vampires of any race welcome here (leader)",
                "&e/f policy werewolfwelcome on|off &7- werewolves of any race welcome here (leader)",
                "&e/f heir <player> &7- name your succession heir (leader) &7/ &e/f heir clear",
                "&e/f constitution &7- read your constitution &7/ &e/f constitution amend <article> <text>",
                "&e/f military &7- your service record, payroll, postings, musters, reserves, crisis & prestige",
                "&e/f military enlist|discharge|recall|train|commend <player>|approve <player>|demote <player> <cause>",
                "&e/f military post garrison <claim>|patrol <route> &7/ &e/f military unpost &7/ &e/f military muster [rally] &7/ &e/f military answer",
                "&e/f military dispatch <DEFEND|PATROL|RAID|ESCORT|GARRISON_RELIEF> <ROE> <target> [commander] &7/ &e/f military reports|parties|reserves|approach join|loyal|aside",
                "&e/f war <faction> goal <TRIBUTE|EXPLOITATION|TOLL|STOCKPILE|ACKNOWLEDGMENT|MONUMENT|FLAG> <detail...> &7- LIMITED war goals (each with its own CB line)",
                "&e/f mercenary &7- open the mercenary board (ArgutusNPCs door)",
                "&e/f tradition &7- your traditions and slots   &e/f tradition info <id> &7- one tradition   &e/f tradition progress &7- deed progress",
                "&e/f tradition take <id> &7/ &e/f tradition founding <id> &7(founder's pick) &7/ &e/f tradition replace <slot> <id>",
                "&e/f tradition visibility public|hidden &7- R39: who may read your held traditions (leader)",
                "&e/f tradition propose <id> &7- Anarchist general assembly: propose a take/replacement by consensus (R40)",
                "&e/f veto &7- first-refusal vetoes over your discoveries   &e/f veto release &7- release the veto on the chunk you stand in (holder)",
                "&e/f quest &7- your faction's quest postings (decrees)   &e/f quest post <F1|F2|F3|F4|F5> <reward> &7(leader; officers only where their government grants treasury spend)   &e/f quest cancel <id>",
                "&e/f link &7- link your faction across servers (leader; 8-char code, 24h)   &e/f link enter <code> &7/ &edecline &7/ &estatus &7/ &ereconsider",
                "&e/f invasion &7- invasion operations in your wars   &e/f invasion declare <faction> <town|cluster> <target> <hours> &7(500 bond, 24h public notice, 4h window)",
                "&eConfirmations: &7destructive text commands (disband, leave, kick, unclaim, overclaim, doctrine, war, joinwar, spy missions, exile, coups, rite, civilwar, tradition replace, settlement terms, military dispatch, quest post/cancel, emptying the treasury) ask you to repeat the command within 30s - the GUI confirms the same actions in-panel (v1.6.4 parity)",
        };
        for (String line : lines) {
            player.sendMessage(FactionManager.color(line));
        }
    }

    private void create(Player player, String[] args) {
        if (own(player) != null) {
            m().msg(player, "&cLeave your current faction first.");
            return;
        }
        if (args.length < 2) {
            m().msg(player, "&cUsage: /f create <name>");
            return;
        }
        String name = args[1];
        if (name.length() < 3 || name.length() > 16 || !name.matches("[A-Za-z0-9_]+")) {
            m().msg(player, "&cFaction names are 3-16 letters/numbers/underscores.");
            return;
        }
        if (m().byName(name) != null) {
            m().msg(player, "&cThat name is taken.");
            return;
        }
        plugin.pickMenu().begin(player, name);
    }

    private void disband(Player player) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        if (rank(player, f) != Rank.LEADER) {
            m().msg(player, "&cOnly the leader can disband.");
            return;
        }
        if (!confirmText(player, "disband", "Disband " + f.name() + " forever")) {
            return;
        }
        String gate = m().structuralGate(f, "disband");
        if (gate != null) {
            m().msg(player, "&c" + gate);
            return;
        }
        m().announce(f, "&cThe faction has been disbanded by its leader.");
        m().disbandFaction(f);
    }

    private void info(Player player, String[] args) {
        Faction f = args.length >= 2 ? m().byName(args[1]) : own(player);
        if (f == null) {
            m().msg(player, "&cFaction not found.");
            return;
        }
        GovernmentModule gov = m().govOf(f);
        player.sendMessage(FactionManager.color("&6=== " + f.name() + " &7- " + f.title() + ", "
                + m().governmentDisplay(f) + " &6==="));
        if (!f.description().isEmpty()) {
            player.sendMessage(FactionManager.color("&7" + f.description()));
        }
        player.sendMessage(FactionManager.color("&7Leader: &f" + FactionManager.nameOf(f.leader())
                + " &7| Members: &f" + f.memberCount() + "/" + m().memberCap(f)
                + " &7| Claims: &f" + f.claimCount() + "/" + m().claimLimit(f)));
        player.sendMessage(FactionManager.color("&7Treasury: &f" + FactionManager.money(f.treasury().balance())
                + " &7| Tax: &f" + Math.round(m().effectiveRate(f) * 100) + "%/week"
                + " &7| Upkeep: &f" + FactionManager.money(m().upkeepFor(f)) + "/day (to the realm fund)"
                + " &7| Realm fund: &f" + FactionManager.money(f.realmFund())));
        player.sendMessage(FactionManager.color("&7Doctrine: &f"
                + com.argutus.factions.model.Doctrine.fromId(f.doctrineId()).display()
                + " &7| Composition: &f" + m().compositionOf(f).display()
                + (f.compositionRace() != null ? " (" + f.compositionRace() + " "
                + Math.round(f.compositionShare() * 100) + "%)" : "")
                + " &7| Watch: &f" + (plugin.politics().watchActive(f) ? "on" : "off")));
        if (m().traditionsVisibleTo(f, player.getUniqueId())) {
            StringBuilder tr = new StringBuilder();
            for (var slot : f.traditions()) {
                if (tr.length() > 0) tr.append(", ");
                var tt = com.argutus.factions.logic.TraditionMath.Trad.byId(slot.traditionId());
                tr.append(tt != null ? tt.display : slot.traditionId());
            }
            player.sendMessage(FactionManager.color("&7Traditions: &f" + (tr.length() == 0 ? "(none yet)" : tr.toString())
                    + " &7(" + f.traditions().size() + "/" + m().traditionSlots(f) + " slots, "
                    + com.argutus.factions.logic.TraditionMath.tierName(m().traditionPopulation(f)) + " tier)"));
        } else {
            player.sendMessage(FactionManager.color("&7Traditions: &8(hidden - this faction keeps its identity behind espionage)"));
        }
        player.sendMessage(FactionManager.color("&7Prestige: &f" + f.military().prestige()
                + " (" + com.argutus.factions.logic.PrestigeMath.rating(f.military().prestige()) + ")"
                + " &7| Army: &f" + f.military().activeSoldiers() + " standing"
                + " &7| Crisis: &f" + f.military().crisisKind()));
        if (f.vampireWelcome()) {
            player.sendMessage(FactionManager.color("&dPolicy: vampires of any race are welcome here."));
        }
        if (f.werewolfWelcome()) {
            player.sendMessage(FactionManager.color("&dPolicy: werewolves of any race are welcome here."));
        }
        if ("oligarchy".equals(f.governmentId())) {
            StringBuilder board = new StringBuilder();
            for (UUID member : m().boardOf(f)) {
                if (board.length() > 0) {
                    board.append(", ");
                }
                board.append(FactionManager.nameOf(member));
            }
            player.sendMessage(FactionManager.color("&7Board: &f" + board));
        }
        if ("technocracy".equals(f.governmentId()) && !f.council().isEmpty()) {
            StringBuilder council = new StringBuilder();
            for (UUID member : f.council()) {
                if (council.length() > 0) {
                    council.append(", ");
                }
                council.append(FactionManager.nameOf(member));
            }
            player.sendMessage(FactionManager.color("&7Council: &f" + council));
        }
        long nowMs = System.currentTimeMillis();
        if (nowMs < f.instabilityUntil()) {
            player.sendMessage(FactionManager.color("&5INSTABILITY: no government buffs, upkeep +25%."));
        }
        if (nowMs < f.decapitatedUntil()) {
            player.sendMessage(FactionManager.color("&4Leadership in chaos (Decapitate): government buffs are OFF."));
        }
        if (nowMs < f.sabotageUntil()) {
            player.sendMessage(FactionManager.color("&4Sabotaged: upkeep doubled, Watch blind."));
        }
        StringBuilder members = new StringBuilder();
        for (UUID member : f.members().keySet()) {
            if (members.length() > 0) {
                members.append("&7, &f");
            }
            members.append(FactionManager.nameOf(member)).append(" &8(")
                    .append(f.rankOf(member).display()).append(")");
        }
        player.sendMessage(FactionManager.color("&7Members: &f" + members));
        player.sendMessage(FactionManager.color("&7Heir: &f"
                + (f.heirUuid() == null ? "(none)" : FactionManager.nameOf(f.heirUuid()))
                + " &7| Constitution: &f" + (f.constitution() == null ? "(none)"
                        : f.constitution().docKind() + " (" + f.constitution().adoptedVia() + ")")
                + " &7- /f constitution"));
        if (f.interimSince() > 0) {
            player.sendMessage(FactionManager.color("&eINTERIM: an officer council holds capped powers "
                    + "while the leader is absent."));
        }
        if (!f.successionHistory().isEmpty()) {
            player.sendMessage(FactionManager.color("&7Successions on record: &f"
                    + f.successionHistory().size() + " &7(last by "
                    + f.successionHistory().get(f.successionHistory().size() - 1).split("\\|")[3] + ")"));
        }
        if (m().isRegency(f)) {
            player.sendMessage(FactionManager.color("&cThis Monarchy is in REGENCY - buffs off, upkeep +25%."));
        }
        if (f.inTransition(System.currentTimeMillis())) {
            player.sendMessage(FactionManager.color("&eGovernment transition in progress - buffs are off."));
        }
    }

    // ---------- v1.4.0: succession heir + constitution ----------

    private void heir(Player player, String[] args) {
        if (needFaction(player)) return;
        Faction f = own(player);
        if (args.length < 2) {
            m().msg(player, "Heir: " + (f.heirUuid() == null ? "&7(none - the government fallback rule applies)"
                    : "&f" + FactionManager.nameOf(f.heirUuid())) + " &7- set with /f heir <player> (leader only)");
            return;
        }
        if (rank(player, f) != Rank.LEADER) {
            m().msg(player, "&cOnly the leader names an heir.");
            return;
        }
        if (args[1].equalsIgnoreCase("clear")) {
            f.setHeirUuid(null);
            m().save();
            m().msg(player, "Heir cleared. The government fallback rule applies.");
            return;
        }
        UUID target = null;
        for (UUID member : f.members().keySet()) {
            if (FactionManager.nameOf(member).equalsIgnoreCase(args[1])) target = member;
        }
        if (target == null) {
            m().msg(player, "&cYour heir must be a member of the faction: " + args[1]);
            return;
        }
        if (target.equals(player.getUniqueId())) {
            m().msg(player, "&cYou cannot be your own heir.");
            return;
        }
        f.setHeirUuid(target);
        m().save();
        m().announce(f, "&e" + player.getName() + " named &f" + FactionManager.nameOf(target)
                + " &eas heir - they succeed first if the leader falls silent for "
                + plugin.getConfig().getInt("succession.succession-days", 30) + " days.");
    }

    private void constitution(Player player, String[] args) {
        if (needFaction(player)) return;
        Faction f = own(player);
        if (f.constitution() == null) {
            m().generateConstitution(f, com.argutus.factions.model.Constitution.AdoptedVia.MIGRATION);
            m().save();
        }
        var c = f.constitution();
        if (args.length >= 2 && args[1].equalsIgnoreCase("amend")) {
            amendConstitution(player, f, args);
            return;
        }
        // Reading it clears the one-time migration review flag for the leader.
        if (rank(player, f) == Rank.LEADER && c.reviewPending()) {
            c.setReviewPending(false);
            m().save();
        }
        var kind = com.argutus.factions.logic.ConstitutionMath.docKind(f.governmentId());
        player.sendMessage(FactionManager.color("&6=== The Constitution of " + f.name()
                + " &7(" + f.governmentId() + ") &6==="));
        player.sendMessage(FactionManager.color("&7Kind: &f" + c.docKind() + " &7| Adopted: &f"
                + c.adoptedVia() + " &7| " + com.argutus.factions.logic.ConstitutionText.docKindNote(kind)));
        if (c.reviewPending()) {
            player.sendMessage(FactionManager.color("&6Drafted by migration from your current government. "
                    + "Gates don't change until Justice/Phase 9 consume the articles."));
        }
        for (int book = 1; book <= 6; book++) {
            player.sendMessage(FactionManager.color("&eBook " + com.argutus.factions.logic.ConstitutionText.roman(book)
                    + " - " + com.argutus.factions.logic.ConstitutionText.BOOK_TITLES[book]));
            for (var a : com.argutus.factions.logic.ConstitutionText.book(f.governmentId(), book)) {
                String suffix = "";
                for (var am : c.amendments()) {
                    if (am.article().equalsIgnoreCase(a.id())) suffix = " &8[amended: " + am.text() + "]";
                }
                player.sendMessage(FactionManager.color("&f" + a.citation() + " &7(" + a.id() + ") &e"
                        + a.title() + "&f: " + a.text() + suffix));
            }
        }
        if (!c.amendments().isEmpty()) {
            player.sendMessage(FactionManager.color("&eAmendments:"));
            for (var am : c.amendments()) {
                player.sendMessage(FactionManager.color("&7- " + am.article() + ": &f" + am.text()
                        + " &8(" + am.via() + ")"));
            }
        }
        if (c.pendingAmendment() != null) {
            player.sendMessage(FactionManager.color("&ePending amendment: &f" + c.pendingAmendment().article()
                    + " &7takes effect " + new java.util.Date(c.pendingAmendment().applyAt())));
        }
        if (c.sunsetExtensions() > 0) {
            player.sendMessage(FactionManager.color("&7Emergency extensions used: &f" + c.sunsetExtensions()));
        }
        if (!c.archived().isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (var old : c.archived()) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(old.government()).append(" (").append(old.docKind()).append(", ")
                        .append(old.amendments().size()).append(" amendments)");
            }
            player.sendMessage(FactionManager.color("&7Archived constitutions: &f" + sb));
        }
        player.sendMessage(FactionManager.color("&7Amend with &f/f constitution amend <article> <text>"));
    }

    private void amendConstitution(Player player, Faction f, String[] args) {
        var c = f.constitution();
        if (args.length < 4) {
            m().msg(player, "&cUsage: /f constitution amend <articleId> <text...>");
            return;
        }
        String article = args[2].toLowerCase();
        String text = String.join(" ", java.util.Arrays.copyOfRange(args, 3, args.length));
        if (text.length() > 200) text = text.substring(0, 200);
        // Interim council cannot amend.
        if (f.interimSince() > 0) {
            m().msg(player, "&cThe interim officer council cannot amend the constitution.");
            return;
        }
        // Eternity clauses refuse everywhere.
        if (com.argutus.factions.logic.ConstitutionMath.isEternityClause(f.governmentId(), article)) {
            m().msg(player, "&cThat article is ENTRENCHED - an eternity clause. It cannot be amended away.");
            return;
        }
        var rule = com.argutus.factions.logic.ConstitutionMath.amendmentRule(f.governmentId());
        switch (rule) {
            case CUSTOM -> { m().msg(player, "&cThe warband's code is UNWRITTEN - there is nothing to amend. Win it by challenge-right instead."); return; }
            case NONE -> { m().msg(player, "&cThese principles are NON-BINDING - nobody can amend what binds nobody. Persuade the commune."); return; }
            default -> { }
        }
        switch (rule) {
            case LEADER_DECREE, CROWN_DECREE -> {
                if (rank(player, f) != Rank.LEADER) { m().msg(player, "&cOnly the leader amends by decree."); return; }
                m().applyAmendment(f, article, text, rule.name(), player.getName());
                m().msg(player, "Amendment decreed.");
            }
            case OATH_RENEGOTIATION -> {
                if (rank(player, f) != Rank.LEADER) { m().msg(player, "&cOnly the lord amends - by renegotiating the oath."); return; }
                m().applyAmendment(f, article, text, rule.name(), player.getName());
                m().msg(player, "The oath is renegotiated - the amendment stands.");
            }
            case COUNCIL_EXTENSION -> {
                if (rank(player, f) != Rank.LEADER) { m().msg(player, "&cOnly the leader extends the emergency charter."); return; }
                c.setSunsetExtensions(c.sunsetExtensions() + 1);
                m().applyAmendment(f, article, text, rule.name(), player.getName());
                m().msg(player, "Emergency extension #" + c.sunsetExtensions() + " recorded with the amendment.");
            }
            case TENET_BOUND -> {
                if (rank(player, f) != Rank.LEADER) { m().msg(player, "&cOnly the head of the faith amends."); return; }
                // Tenet checking lights up with ArgutusFaith; the live gate is the eternity article above.
                m().applyAmendment(f, article, text, rule.name(), player.getName());
                m().msg(player, "Amendment stands - it does not touch the tenets.");
            }
            case PROPERTY_ENTRENCHED -> {
                if (m().activeVoteFor(f) != null) { m().msg(player, "&cA vote is already running."); return; }
                java.util.List<UUID> board = m().boardOf(f);
                if (board.isEmpty()) { m().applyAmendment(f, article, text, rule.name(), player.getName()); return; }
                Vote v = m().startVote(f, Vote.Type.AMENDMENT, player.getUniqueId(),
                        article + "|" + text, "Board vote: amend " + article + " - " + text, 60L * 60 * 1000);
                v.eligibleVoters().addAll(board);
                m().save();
                m().msg(player, "Board amendment vote started (property is entrenched - the owners decide).");
            }
            case COUNCIL_SCORE -> {
                if (!rank(player, f).atLeast(Rank.OFFICER) && !f.council().contains(player.getUniqueId())) {
                    m().msg(player, "&cOfficers and the Council propose amendments."); return;
                }
                if (m().activeVoteFor(f) != null) { m().msg(player, "&cA vote is already running."); return; }
                Vote v = m().startVote(f, Vote.Type.AMENDMENT, player.getUniqueId(),
                        article + "|" + text, "Council vote: amend " + article + " - " + text, 60L * 60 * 1000);
                for (Map.Entry<UUID, Faction.MemberData> e : f.members().entrySet()) {
                    if (e.getValue().rank.atLeast(Rank.OFFICER)) v.eligibleVoters().add(e.getKey());
                }
                v.eligibleVoters().addAll(f.council());
                m().save();
                m().msg(player, "Council amendment vote started.");
            }
            case SUPERMAJORITY_DELAY, ASSEMBLY_SUPERMAJORITY -> {
                if (m().activeVoteFor(f) != null) { m().msg(player, "&cA vote is already running."); return; }
                if (c.pendingAmendment() != null) { m().msg(player, "&cAn amendment is already pending its delay."); return; }
                Vote v = m().startVote(f, Vote.Type.AMENDMENT, player.getUniqueId(),
                        article + "|" + text, "Amendment (2/3 supermajority): " + article + " - " + text,
                        24L * 60 * 60 * 1000);
                v.setRequiredYesFraction(2.0 / 3.0);
                m().save();
                m().msg(player, rule == com.argutus.factions.logic.ConstitutionMath.AmendmentRule.SUPERMAJORITY_DELAY
                        ? "Amendment vote started - if it passes by 2/3 it applies after the delay."
                        : "Assembly amendment vote started - 2/3 of votes cast required.");
            }
            default -> m().msg(player, "&cThis government has no amendment path.");
        }
    }

    private void list(Player player) {
        if (m().factions().isEmpty()) {
            m().msg(player, "&7No factions exist yet.");
            return;
        }
        for (Faction f : m().factions().values()) {
            GovernmentModule gov = m().govOf(f);
            player.sendMessage(FactionManager.color("&e" + f.name() + " &7- " + f.title() + ", "
                    + (gov == null ? f.governmentId() : gov.display()) + " - " + f.memberCount()
                    + " members, " + f.claimCount() + " claims" + (f.open() ? " &a(open)" : "")));
        }
    }

    private void invite(Player player, String[] args) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        GovernmentModule inviteGov = m().govOf(f);
        Rank needed = inviteGov == null ? Rank.OFFICER : inviteGov.inviteRank();
        if (!rank(player, f).atLeast(needed)) {
            m().msg(player, "&c" + needed.display() + " rank and above can invite in this government.");
            return;
        }
        if (args.length < 2) {
            m().msg(player, "&cUsage: /f invite <player>");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            m().msg(player, "&cPlayer not online: " + args[1]);
            return;
        }
        if (m().factionOf(target.getUniqueId()) != null) {
            m().msg(player, "&cThat player is already in a faction.");
            return;
        }
        if (f.memberCount() >= m().memberCap(f)) {
            m().msg(player, "&cYour faction is full.");
            return;
        }
        m().invites().put(target.getUniqueId(),
                new FactionManager.Invite(f.id(), System.currentTimeMillis() + 10 * 60 * 1000));
        m().msg(player, "Invited " + target.getName() + " (10 minutes to accept).");
        m().msg(target, "&e" + player.getName() + " invited you to &f" + f.name() + "&e. /f accept or /f deny");
    }

    private void acceptInvite(Player player) {
        FactionManager.Invite invite = m().invites().get(player.getUniqueId());
        if (invite == null || invite.expires < System.currentTimeMillis()) {
            m().msg(player, "&cNo pending invite.");
            return;
        }
        Faction f = m().byId(invite.factionId);
        if (f == null) {
            m().invites().remove(player.getUniqueId());
            m().msg(player, "&cThat faction is gone.");
            return;
        }
        if (own(player) != null) {
            m().msg(player, "&cYou are already in a faction.");
            return;
        }
        if (f.memberCount() >= m().memberCap(f)) {
            m().msg(player, "&cThat faction is full.");
            return;
        }
        finishJoin(player, f);
    }

    /** Shared join path: exile gate, Oligarchy entry fee, membership, infiltrator conversion. */
    private void finishJoin(Player player, Faction f) {
        if (m().rejoinBlocked(f, player.getUniqueId())) {
            m().msg(player, "&cYou are exiled from " + f.name() + " and cannot rejoin yet.");
            return;
        }
        if (m().govOf(f) instanceof com.argutus.factions.gov.OligarchyModule oligarchy) {
            double fee = oligarchy.joinFee();
            if (fee > 0) {
                if (!m().withdraw(player.getUniqueId(), fee)) {
                    m().msg(player, "&cJoining a Merchant Oligarchy costs a " + FactionManager.money(fee)
                            + " entry fee to the treasury - you cannot afford it.");
                    return;
                }
                f.treasury().deposit(fee);
                m().msg(player, "Entry fee paid: " + FactionManager.money(fee) + " to the treasury.");
            }
        }
        m().addMember(f, player.getUniqueId(), Rank.RECRUIT);
        if (m().govOf(f) instanceof com.argutus.factions.gov.OligarchyModule oligarchy && oligarchy.joinFee() > 0) {
            Faction.MemberData data = f.members().get(player.getUniqueId());
            if (data != null) {
                data.lifetimeContribution += oligarchy.joinFee();
            }
        }
        m().announce(f, player.getName() + " joined the faction.");
        plugin.politics().onPlayerJoinFaction(player.getUniqueId(), f);
    }

    private void denyInvite(Player player) {
        m().invites().remove(player.getUniqueId());
        m().msg(player, "Invite declined.");
    }

    private void join(Player player, String[] args) {
        if (own(player) != null) {
            m().msg(player, "&cYou are already in a faction.");
            return;
        }
        if (args.length < 2) {
            m().msg(player, "&cUsage: /f join <faction>");
            return;
        }
        Faction f = m().byName(args[1]);
        if (f == null) {
            m().msg(player, "&cFaction not found.");
            return;
        }
        if (!f.open()) {
            m().msg(player, "&cThat faction is invite-only.");
            return;
        }
        if (f.memberCount() >= m().memberCap(f)) {
            m().msg(player, "&cThat faction is full.");
            return;
        }
        finishJoin(player, f);
    }

    private void leave(Player player) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        GovernmentModule gov = m().govOf(f);
        if (gov != null && gov.leaveBlockedAtWar() && m().atWar(f)) {
            m().msg(player, "&cMembers of a Fascist Regime cannot leave while the faction is at war.");
            return;
        }
        if (rank(player, f) == Rank.LEADER) {
            // Anarchist/Collective "leaders" are powerless rotating spokespeople - they may walk,
            // and the role passes to the next member by seniority.
            if (("anarchist".equals(f.governmentId()) || "collective".equals(f.governmentId()))
                    && f.memberCount() > 1) {
                if (!confirmText(player, "leave", "Leave " + f.name())) {
                    return;
                }
                m().announce(f, player.getName() + " left the faction.");
                m().removeMember(f, player.getUniqueId());
                UUID next = f.members().entrySet().stream()
                        .min(java.util.Comparator.comparingLong(e -> e.getValue().joinedAt))
                        .map(Map.Entry::getKey).orElse(null);
                if (next != null) {
                    m().setLeader(f, next);
                    m().announce(f, FactionManager.nameOf(next) + " takes the rotating spokesperson role.");
                }
                return;
            }
            m().msg(player, "&cThe leader cannot leave - disband or hand over leadership first.");
            return;
        }
        if (!confirmText(player, "leave", "Leave " + f.name())) {
            return;
        }
        m().announce(f, player.getName() + " left the faction.");
        m().removeMember(f, player.getUniqueId());
    }

    private void kick(Player player, String[] args) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        boolean voteKick = "anarchist".equals(f.governmentId()) || "collective".equals(f.governmentId());
        if (!voteKick && !rank(player, f).atLeast(Rank.OFFICER)) {
            m().msg(player, "&cOfficers and above can kick.");
            return;
        }
        if (args.length < 2) {
            m().msg(player, "&cUsage: /f kick <player>");
            return;
        }
        OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
        Rank targetRank = f.rankOf(target.getUniqueId());
        if (targetRank == null) {
            m().msg(player, "&cThat player is not in your faction.");
            return;
        }
        if (targetRank == Rank.LEADER) {
            m().msg(player, "&cYou cannot kick the leader.");
            return;
        }
        if (!confirmText(player, "kick:" + target.getUniqueId(), "Kick " + args[1] + " from " + f.name())) {
            return;
        }
        // Anarchist/Collective: kicks are binding decisions - they need a vote
        // (75% supermajority for the Association, simple majority for the Collective).
        if ("anarchist".equals(f.governmentId()) || "collective".equals(f.governmentId())) {
            if (m().activeVoteFor(f) != null) {
                m().msg(player, "&cA vote is already running.");
                return;
            }
            Vote v = m().startVote(f, Vote.Type.KICK, player.getUniqueId(), target.getUniqueId().toString(),
                    "Kick " + args[1] + " from the faction", 24L * 60 * 60 * 1000);
            if ("anarchist".equals(f.governmentId())
                    && m().govOf(f) instanceof com.argutus.factions.gov.AnarchistModule anarchist) {
                v.setRequiredYesFraction(anarchist.kickVoteFraction());
            }
            m().save();
            return;
        }
        if (rank(player, f) != Rank.LEADER && targetRank.atLeast(rank(player, f))) {
            m().msg(player, "&cYou can only kick ranks below yours.");
            return;
        }
        m().announce(f, args[1] + " was kicked by " + player.getName() + ".");
        m().removeMember(f, target.getUniqueId());
    }

    /**
     * v1.6.16 TRUST (Tyler's order 2026-12-09) + v1.6.17 GROUP TRUST
     * (Tyler's order 2026-12-10): grant/revoke claim access for an outsider
     * player, a whole faction, or a whole company. The gate mirrors kick's
     * plain Officer+ rule. A bare name resolves across all three kinds and
     * REFUSES on ambiguity - it must never grant the wrong entity; the
     * explicit player:/faction:/company: prefix (or a full UUID) pins the
     * kind. Trust is NOT membership: no rank, no treasury, no claim rights,
     * no PvP change (logic.TrustAccess). Group trust is suspended while the
     * visitor's faction is at enemy/war with the grantor (war overrides);
     * per-player trust still beats relations.
     */
    private void trust(Player player, String[] args, boolean grant) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        if (!rank(player, f).atLeast(Rank.OFFICER)) {
            m().msg(player, "&cOfficers and above manage trust.");
            return;
        }
        if (args.length < 2) {
            m().msg(player, "&cUsage: /f " + (grant ? "trust" : "untrust")
                    + " <player|faction|company> &7(prefix player:/faction:/company: to pin the kind)");
            return;
        }
        // Names may contain spaces (factions/companies) - the rest is the name.
        String raw = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
        var parsed = com.argutus.factions.logic.TrustAccess.parsePrefix(raw);
        if (parsed.name().isBlank()) {
            m().msg(player, "&cUsage: /f " + (grant ? "trust" : "untrust") + " <player|faction|company>");
            return;
        }
        if (parsed.kind() == com.argutus.factions.logic.TrustAccess.Kind.COMPANY
                && !m().companiesHook().available()) {
            m().msg(player, "&cThe Companies board is not available - company trust cannot be resolved.");
            return;
        }
        var candidates = trustCandidates(f, parsed, grant);
        switch (com.argutus.factions.logic.TrustAccess.resolve(candidates)) {
            case NONE -> {
                m().msg(player, "&cNot found: " + raw
                        + " &7(no player who has played, faction, or company by that name)");
                return;
            }
            case AMBIGUOUS -> {
                StringBuilder forms = new StringBuilder();
                for (var c : candidates) {
                    if (forms.length() > 0) forms.append("&7, &f");
                    forms.append(c.typedForm());
                    // Same kind + same name twice: the short id tells them apart;
                    // the full UUID (faction:<uuid> / company:<uuid>) pins one.
                    long twins = candidates.stream()
                            .filter(o -> o.kind() == c.kind() && o.name().equalsIgnoreCase(c.name())).count();
                    if (twins > 1) {
                        forms.append(" &7(").append(c.id().toString(), 0, 8).append(")&f");
                    }
                }
                m().msg(player, "&cAmbiguous: &f" + raw + " &cmatches " + forms
                        + " &c- nothing granted. Re-run with the explicit form.");
                return;
            }
            case ONE -> {
            }
        }
        var target = candidates.get(0);
        switch (target.kind()) {
            case PLAYER -> trustPlayer(player, f, target, grant);
            case FACTION -> trustGroup(player, f, target, grant, true);
            case COMPANY -> trustGroup(player, f, target, grant, false);
        }
    }

    /** Every entity a typed trust name could mean, kind-filtered by any prefix. */
    private List<com.argutus.factions.logic.TrustAccess.Candidate> trustCandidates(
            Faction f, com.argutus.factions.logic.TrustAccess.ParsedName parsed, boolean grant) {
        List<com.argutus.factions.logic.TrustAccess.Candidate> out = new ArrayList<>();
        String name = parsed.name();
        UUID asUuid = null;
        try {
            asUuid = UUID.fromString(name);
        } catch (IllegalArgumentException ignored) {
        }
        // Player: offline who has played (kick's resolution). On untrust, a
        // trusted UUID also resolves even if the name record is gone.
        if (parsed.kind() == null || parsed.kind() == com.argutus.factions.logic.TrustAccess.Kind.PLAYER) {
            if (asUuid != null) {
                OfflinePlayer op = Bukkit.getOfflinePlayer(asUuid);
                if (op.hasPlayedBefore() || op.isOnline() || f.trustedPlayers().contains(asUuid)) {
                    out.add(new com.argutus.factions.logic.TrustAccess.Candidate(
                            com.argutus.factions.logic.TrustAccess.Kind.PLAYER, asUuid,
                            op.getName() != null ? op.getName() : name));
                }
            } else {
                OfflinePlayer op = Bukkit.getOfflinePlayer(name);
                boolean known = op.hasPlayedBefore() || op.isOnline();
                if (known || (!grant && f.trustedPlayers().contains(op.getUniqueId()))) {
                    out.add(new com.argutus.factions.logic.TrustAccess.Candidate(
                            com.argutus.factions.logic.TrustAccess.Kind.PLAYER, op.getUniqueId(),
                            op.getName() != null ? op.getName() : name));
                }
            }
        }
        // Factions: every live faction by that name (duplicates stay ambiguous).
        if (parsed.kind() == null || parsed.kind() == com.argutus.factions.logic.TrustAccess.Kind.FACTION) {
            if (asUuid != null) {
                Faction hit = m().byId(asUuid);
                if (hit != null) {
                    out.add(new com.argutus.factions.logic.TrustAccess.Candidate(
                            com.argutus.factions.logic.TrustAccess.Kind.FACTION, hit.id(), hit.name()));
                } else if (!grant && f.trustedFactions().contains(asUuid)) {
                    // Disbanded but still trusted: resolvable for revocation.
                    out.add(new com.argutus.factions.logic.TrustAccess.Candidate(
                            com.argutus.factions.logic.TrustAccess.Kind.FACTION, asUuid, "(disbanded faction)"));
                }
            } else {
                for (Faction other : m().factions().values()) {
                    if (other.name().equalsIgnoreCase(name)) {
                        out.add(new com.argutus.factions.logic.TrustAccess.Candidate(
                                com.argutus.factions.logic.TrustAccess.Kind.FACTION, other.id(), other.name()));
                    }
                }
            }
        }
        // Companies: Companies' own ambiguity-aware name match (fail closed
        // when the hook is down - no candidates, never a wrong grant).
        if (parsed.kind() == null || parsed.kind() == com.argutus.factions.logic.TrustAccess.Kind.COMPANY) {
            var hook = m().companiesHook();
            if (asUuid != null) {
                var hit = hook.companyById(asUuid);
                if (hit != null) {
                    out.add(new com.argutus.factions.logic.TrustAccess.Candidate(
                            com.argutus.factions.logic.TrustAccess.Kind.COMPANY, hit.id(), hit.name()));
                } else if (!grant && f.trustedCompanies().contains(asUuid)) {
                    out.add(new com.argutus.factions.logic.TrustAccess.Candidate(
                            com.argutus.factions.logic.TrustAccess.Kind.COMPANY, asUuid, "(dissolved company)"));
                }
            } else {
                for (var co : hook.companiesNamed(name)) {
                    out.add(new com.argutus.factions.logic.TrustAccess.Candidate(
                            com.argutus.factions.logic.TrustAccess.Kind.COMPANY, co.id(), co.name()));
                }
            }
        }
        return out;
    }

    /** v1.6.16 per-player grant/revoke, unchanged semantics. */
    private void trustPlayer(Player player, Faction f,
                             com.argutus.factions.logic.TrustAccess.Candidate target, boolean grant) {
        UUID targetId = target.id();
        String targetName = target.name();
        if (grant) {
            switch (com.argutus.factions.logic.TrustAccess.checkGrant(
                    f.trustedPlayers(), player.getUniqueId(), targetId, f.members().containsKey(targetId))) {
                case SELF -> {
                    m().msg(player, "&cYou are already a member of your own faction - you need no trust.");
                    return;
                }
                case ALREADY_MEMBER -> {
                    m().msg(player, "&c" + targetName + " is already a member of " + f.name() + " - members already have claim access.");
                    return;
                }
                case ALREADY_TRUSTED -> {
                    m().msg(player, "&c" + targetName + " is already trusted by " + f.name() + ".");
                    return;
                }
                case OK -> {
                }
            }
            com.argutus.factions.logic.TrustAccess.grant(f.trustedPlayers(), targetId);
            m().announce(f, targetName + " is now trusted by " + f.name() + " (claim access granted by " + player.getName() + ").");
            Player online = Bukkit.getPlayer(targetId);
            if (online != null) {
                m().msg(online, "&a" + f.name() + " now trusts you - you may build and open doors/chests in their claims.");
            }
        } else {
            if (!com.argutus.factions.logic.TrustAccess.revoke(f.trustedPlayers(), targetId)) {
                m().msg(player, "&c" + targetName + " is not trusted by " + f.name() + ".");
                return;
            }
            m().announce(f, targetName + " is no longer trusted by " + f.name() + " (revoked by " + player.getName() + ").");
            Player online = Bukkit.getPlayer(targetId);
            if (online != null) {
                m().msg(online, "&c" + f.name() + " no longer trusts you - your access to their claims is revoked.");
            }
        }
        m().save();
    }

    /** v1.6.17 group grant/revoke: a whole faction or a whole company. */
    private void trustGroup(Player player, Faction f,
                            com.argutus.factions.logic.TrustAccess.Candidate target, boolean grant,
                            boolean factionKind) {
        java.util.Set<UUID> set = factionKind ? f.trustedFactions() : f.trustedCompanies();
        String kindWord = factionKind ? "faction" : "company";
        String memberWord = factionKind ? "members" : "employees";
        if (grant) {
            switch (com.argutus.factions.logic.TrustAccess.checkGroupGrant(
                    set, target.id(), factionKind && target.id().equals(f.id()))) {
                case OWN_FACTION -> {
                    m().msg(player, "&c" + f.name() + " cannot trust itself - your members already have claim access.");
                    return;
                }
                case ALREADY_TRUSTED -> {
                    m().msg(player, "&cThe " + kindWord + " " + target.name() + " is already trusted by " + f.name() + ".");
                    return;
                }
                case OK -> {
                }
            }
            com.argutus.factions.logic.TrustAccess.grant(set, target.id());
            m().announce(f, "The " + kindWord + " " + target.name() + " is now trusted by " + f.name()
                    + " - its " + memberWord + " may build and open doors/chests in " + f.name()
                    + " claims (granted by " + player.getName() + "). War suspends group trust.");
        } else {
            if (!com.argutus.factions.logic.TrustAccess.revoke(set, target.id())) {
                m().msg(player, "&cThe " + kindWord + " " + target.name() + " is not trusted by " + f.name() + ".");
                return;
            }
            m().announce(f, "The " + kindWord + " " + target.name() + " is no longer trusted by " + f.name()
                    + " (revoked by " + player.getName() + ").");
        }
        m().save();
    }

    /** v1.6.16 + v1.6.17: who this faction trusts with claim access (any member may look). */
    private void trustList(Player player) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        int total = f.trustedPlayers().size() + f.trustedFactions().size() + f.trustedCompanies().size();
        if (total == 0) {
            m().msg(player, "&7" + f.name() + " trusts no outsiders. Officers can grant claim access with /f trust <player|faction|company>.");
            return;
        }
        StringBuilder names = new StringBuilder();
        for (UUID trusted : f.trustedPlayers()) {
            if (names.length() > 0) names.append(", ");
            names.append(FactionManager.nameOf(trusted));
        }
        for (UUID trusted : f.trustedFactions()) {
            if (names.length() > 0) names.append(", ");
            Faction other = m().byId(trusted);
            names.append("faction:").append(other != null ? other.name()
                    : "(disbanded " + trusted.toString().substring(0, 8) + ")");
        }
        for (UUID trusted : f.trustedCompanies()) {
            if (names.length() > 0) names.append(", ");
            var co = m().companiesHook().companyById(trusted);
            names.append("company:").append(co != null ? co.name()
                    : "(dissolved " + trusted.toString().substring(0, 8) + ")");
        }
        m().msg(player, "&eTrusted by " + f.name() + " &7(" + total + ")&e: &f" + names);
    }

    private void changeRank(Player player, String[] args, boolean promote) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        if (rank(player, f) != Rank.LEADER) {
            m().msg(player, "&cOnly the leader changes ranks.");
            return;
        }
        if (args.length < 2) {
            m().msg(player, "&cUsage: /f " + (promote ? "promote" : "demote") + " <player>");
            return;
        }
        OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
        Faction.MemberData data = f.members().get(target.getUniqueId());
        if (data == null) {
            m().msg(player, "&cThat player is not in your faction.");
            return;
        }
        if (data.rank == Rank.LEADER) {
            m().msg(player, "&cYou cannot change the leader's rank.");
            return;
        }
        Rank[] order = {Rank.RECRUIT, Rank.MEMBER, Rank.OFFICER};
        int idx = java.util.Arrays.asList(order).indexOf(data.rank);
        idx = promote ? Math.min(order.length - 1, idx + 1) : Math.max(0, idx - 1);
        // Ethnostate honorary citizens are second-class by mechanic: no Officer rank or higher.
        if (promote && order[idx].atLeast(Rank.OFFICER)
                && m().compositionOf(f) == com.argutus.factions.model.CompositionStatus.ETHNOSTATE
                && f.compositionRace() != null) {
            String race = m().racesHook().raceIdOf(target.getUniqueId());
            if (race != null && !race.equals(f.compositionRace())) {
                m().msg(player, "&cHonorary citizens of an ethnostate cannot hold Officer rank.");
                return;
            }
        }
        data.rank = order[idx];
        m().save();
        m().announce(f, args[1] + " is now a " + data.rank.display() + ".");
    }

    private void claim(Player player) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        if (!rank(player, f).atLeast(Rank.OFFICER)) {
            m().msg(player, "&cOfficers and above can claim.");
            return;
        }
        String error = m().claimChunk(player, f, player.getLocation().getChunk());
        if (error != null) {
            m().msg(player, "&c" + error);
        } else {
            m().msg(player, "&aChunk claimed. (" + f.claimCount() + "/" + m().claimLimit(f) + ")");
        }
    }

    private void unclaim(Player player) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        if (!rank(player, f).atLeast(Rank.OFFICER)) {
            m().msg(player, "&cOfficers and above can unclaim.");
            return;
        }
        if (!confirmText(player, "unclaim:" + FactionManager.chunkKey(player.getLocation().getWorld().getName(),
                player.getLocation().getBlockX() >> 4, player.getLocation().getBlockZ() >> 4),
                "Unclaim this chunk")) {
            return;
        }
        // Feudal: the King cannot govern inside a lord's fief. Trying to strip one is a civil war trigger.
        if ("feudal".equals(f.governmentId()) && rank(player, f) == Rank.LEADER) {
            String key = FactionManager.chunkKey(player.getLocation().getWorld().getName(),
                    player.getLocation().getBlockX() >> 4, player.getLocation().getBlockZ() >> 4);
            UUID lord = f.claimLords().get(key);
            if (lord != null && !lord.equals(player.getUniqueId()) && f.members().containsKey(lord)) {
                plugin.politics().kingStripsFief(f, lord);
                return;
            }
        }
        String error = m().unclaimChunk(f, player.getLocation().getChunk());
        if (error != null) {
            m().msg(player, "&c" + error);
        } else {
            m().msg(player, "&aChunk unclaimed.");
        }
    }

    /** /f claims: the faction's claims as labelled coordinates - the same data as the GUI claims list. */
    private void claims(Player player) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        m().msg(player, "Claims: " + f.claimCount() + "/" + m().claimLimit(f)
                + " - upkeep " + FactionManager.money(m().upkeepFor(f)) + "/day");
        if (f.claimCount() == 0) {
            m().msg(player, "&7No claims yet - claim a chunk with /f claim.");
            return;
        }
        SimpleDateFormat date = new SimpleDateFormat("yyyy-MM-dd");
        for (ClaimMap.Coord c : ClaimMap.parseAll(f.claims())) {
            StringBuilder line = new StringBuilder("&7 - " + ClaimMap.claimLine(c));
            Long when = f.claimTimes().get(c.key());
            if (when != null) {
                line.append(" &8(claimed ").append(date.format(new Date(when))).append(")");
            }
            UUID lord = f.claimLords().get(c.key());
            if (lord != null) {
                line.append(" &8(fief of ").append(FactionManager.nameOf(lord)).append(")");
            }
            player.sendMessage(FactionManager.color(line.toString()));
        }
    }

    /**
     * /f map: ASCII chunk map around the player - same window, orientation
     * and claim data as the GUI Claim Map panel, with a legend. Open to
     * everyone, the factionless included (scouting). All derivation lives
     * in ClaimMap; this is rendering only.
     */
    /**
     * Territory alerts (1.6.13): /f territory [on|off] — the personal
     * action-bar line on crossing into or out of claimed land (faction
     * or company). Default on; the choice persists per player
     * (TerritoryAlertStore). No argument reports the current state.
     */
    private void territory(Player player, String[] args) {
        com.argutus.factions.store.TerritoryAlertStore store = plugin.territoryAlerts();
        if (store == null) {
            m().msg(player, "&cTerritory alerts are not available right now.");
            return;
        }
        if (!plugin.getConfig().getBoolean("territory-alerts.enabled", true)) {
            m().msg(player, "&7Territory alerts are disabled on this server.");
            return;
        }
        if (args.length < 2) {
            m().msg(player, "&7Territory alerts are " + (store.alertsOn(player.getUniqueId())
                    ? "&aON &7- you are told when you enter or leave claimed land. &e/f territory off &7to silence them."
                    : "&cOFF &7- border crossings are silent for you. &e/f territory on &7to hear them again."));
            return;
        }
        switch (args[1].toLowerCase()) {
            case "on" -> {
                store.setAlerts(player.getUniqueId(), true);
                m().msg(player, "&aTerritory alerts ON &7- entering or leaving claimed land will tell you.");
            }
            case "off" -> {
                store.setAlerts(player.getUniqueId(), false);
                m().msg(player, "&7Territory alerts OFF &7- border crossings are silent for you.");
            }
            default -> m().msg(player, "&cUsage: /f territory [on|off]");
        }
    }

    private void map(Player player) {
        Location loc = player.getLocation();
        String world = loc.getWorld().getName();
        int ccx = loc.getBlockX() >> 4;
        int ccz = loc.getBlockZ() >> 4;
        int halfW = ClaimMap.clampHalfWidth(plugin.getConfig().getInt("land.map-half-width", 4));
        int halfH = ClaimMap.clampHalfHeight(plugin.getConfig().getInt("land.map-half-height", 2));
        Faction ownF = own(player);
        UUID ownId = ownF == null ? null : ownF.id();
        Map<UUID, String> names = new HashMap<>();
        for (Faction f : m().factions().values()) {
            names.put(f.id(), f.name());
        }
        // 1.6.11: read the manager's maintained claim-owner index directly
        // (was rebuilt from every faction's claim set on every /f map).
        List<List<ClaimMap.Cell>> grid = ClaimMap.grid(world, ccx, ccz, halfW, halfH,
                m().claimOwnerIndex(), names);
        List<UUID> others = ClaimMap.otherFactions(grid, ownId, names);
        Map<UUID, Character> symbols = ClaimMap.symbols(others, names);
        List<String> chatColors = List.of("&b", "&c", "&d", "&6", "&3", "&5", "&2", "&9");
        Map<Character, String> symbolColor = new HashMap<>();
        symbolColor.put(ClaimMap.CENTER_SYMBOL, "&e");
        symbolColor.put(ClaimMap.OWN_SYMBOL, "&a");
        symbolColor.put(ClaimMap.UNCLAIMED_SYMBOL, "&7");
        for (int i = 0; i < others.size(); i++) {
            Character sym = symbols.get(others.get(i));
            if (sym != null) {
                symbolColor.put(sym, chatColors.get(i % chatColors.size()));
            }
        }
        m().msg(player, "&6Claim map &7- " + world + ", centered on chunk (" + ccx + ", " + ccz + "). North is up.");
        for (List<ClaimMap.Cell> row : grid) {
            StringBuilder sb = new StringBuilder();
            for (ClaimMap.Cell cell : row) {
                char sym = cell.center() ? ClaimMap.CENTER_SYMBOL
                        : cell.ownerId() == null ? ClaimMap.UNCLAIMED_SYMBOL
                        : cell.ownerId().equals(ownId) ? ClaimMap.OWN_SYMBOL
                        : symbols.getOrDefault(cell.ownerId(), '?');
                sb.append(symbolColor.getOrDefault(sym, "&f")).append(sym);
            }
            player.sendMessage(FactionManager.color(sb.toString()));
        }
        for (ClaimMap.LegendEntry e : ClaimMap.legend(grid, ownId, names, symbols)) {
            m().msg(player, symbolColor.getOrDefault(e.symbol(), "&f") + e.symbol() + " &7= " + e.label());
        }
        m().msg(player, "&7GUI version: /f, then Claims > Chunk Map.");
    }

    private void home(Player player) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        GovernmentModule gov = m().govOf(f);
        if (gov != null && !gov.homeTeleportAllowed()) {
            m().msg(player, "&cYour government has no /f home. You walk.");
            return;
        }
        if (!f.hasHome()) {
            m().msg(player, "&cNo faction home set.");
            return;
        }
        org.bukkit.World world = Bukkit.getWorld(f.homeWorld());
        if (world == null) {
            m().msg(player, "&cFaction home world is missing.");
            return;
        }
        player.teleport(new org.bukkit.Location(world, f.homeX(), f.homeY(), f.homeZ(), f.homeYaw(), f.homePitch()));
        m().msg(player, "Teleported to the faction home.");
    }

    private void sethome(Player player) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        if (!rank(player, f).atLeast(Rank.OFFICER)) {
            m().msg(player, "&cOfficers and above can set the home.");
            return;
        }
        Faction owner = m().claimOwnerAt(player.getLocation());
        if (owner == null || !owner.id().equals(f.id())) {
            m().msg(player, "&cThe faction home must be in your own claim.");
            return;
        }
        org.bukkit.Location loc = player.getLocation();
        f.setHome(loc.getWorld().getName(), loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch());
        m().save();
        m().announce(f, "Faction home set by " + player.getName() + ".");
    }

    private void desc(Player player, String[] args) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        if (!rank(player, f).atLeast(Rank.OFFICER)) {
            m().msg(player, "&cOfficers and above set the description.");
            return;
        }
        // v1.6.7 (FA-NEW-3): a bare /f desc used to join an empty range
        // and silently CLEAR the description, while the GUI DESC anvil
        // refuses empty input outright - the two legs disagreed on the
        // reachable value range. NAMED CHOICE: clearing is an explicit
        // token on both legs. A bare /f desc is a usage refusal that
        // changes nothing, and the single token "clear" clears
        // deliberately - typed as "/f desc clear", or typed into the
        // GUI anvil, whose handler forwards any non-empty input whole
        // into this method. A description that is literally the word
        // "clear" can no longer be set; the token wins (the same
        // trade-off the heir command already makes with its "clear").
        if (args.length < 2) {
            m().msg(player, "&cUsage: /f desc <text> — or /f desc clear to remove the description.");
            return;
        }
        if (args.length == 2 && args[1].equalsIgnoreCase("clear")) {
            f.setDescription("");
            m().save();
            m().msg(player, "Description cleared.");
            return;
        }
        f.setDescription(String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length)));
        m().save();
        m().msg(player, "Description set.");
    }

    private void rename(Player player, String[] args) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        if (rank(player, f) != Rank.LEADER) {
            m().msg(player, "&cOnly the leader renames.");
            return;
        }
        if (args.length < 2 || !args[1].matches("[A-Za-z0-9_]{3,16}")) {
            m().msg(player, "&cUsage: /f rename <3-16 letters/numbers>");
            return;
        }
        if (m().byName(args[1]) != null) {
            m().msg(player, "&cThat name is taken.");
            return;
        }
        f.setName(args[1]);
        m().save();
        m().announce(f, "&eThe faction is now called " + f.name() + ".");
    }

    private void setOpen(Player player, boolean open) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        if (rank(player, f) != Rank.LEADER) {
            m().msg(player, "&cOnly the leader toggles open recruitment.");
            return;
        }
        f.setOpen(open);
        m().save();
        m().announce(f, "Recruitment is now " + (open ? "OPEN to anyone." : "invite-only."));
    }

    private void tax(Player player) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        double floor = plugin.getConfig().getDouble("tax.floor", 250);
        List<Double> snaps = m().snapshots().getOrDefault(player.getUniqueId(), List.of());
        double avg = snaps.isEmpty() ? m().balance(player.getUniqueId())
                : com.argutus.factions.logic.TaxMath.averageBalance(snaps);
        m().msg(player, "Tax rate: " + Math.round(f.taxRate() * 100) + "%/week on your average balance above "
                + FactionManager.money(floor) + ".");
        m().msg(player, "Your balance: " + FactionManager.money(m().balance(player.getUniqueId()))
                + " | Week average: " + FactionManager.money(avg)
                + " | Projected levy: " + FactionManager.money(m().projectedLevy(f, player.getUniqueId())));
    }

    private void setTax(Player player, String[] args) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        GovernmentModule gov = m().govOf(f);
        if (gov == null) {
            return;
        }
        if (args.length < 2) {
            m().msg(player, "&cUsage: /f settax <percent>");
            return;
        }
        double pct;
        try {
            pct = Double.parseDouble(args[1]);
        } catch (NumberFormatException e) {
            m().msg(player, "&cNot a number: " + args[1]);
            return;
        }
        double rate = com.argutus.factions.logic.TaxMath.clampRate(pct / 100.0, gov.minTaxRate(), gov.maxTaxRate());
        switch (gov.taxMode()) {
            case FIXED -> m().msg(player, "&cYour government's tax is fixed at "
                    + Math.round(gov.defaultTaxRate() * 100) + "%.");
            case LEADER_INSTANT -> {
                if (rank(player, f) != Rank.LEADER) {
                    m().msg(player, "&cOnly the leader sets the tax.");
                    return;
                }
                f.setTaxRate(rate);
                m().save();
                m().announce(f, "&eTax rate set to " + Math.round(rate * 100) + "% by the leader.");
            }
            case VOTE -> {
                Vote existing = m().activeVoteFor(f);
                if (existing != null) {
                    m().msg(player, "&cA vote is already running: " + existing.description());
                    return;
                }
                // Oligarchy: the Board votes (1h). Technocracy: the Council votes (1h, 2 of 3).
                // Republic: everybody votes (24h).
                if (gov instanceof com.argutus.factions.gov.OligarchyModule oligarchy) {
                    List<UUID> board = m().boardOf(f);
                    if (!board.contains(player.getUniqueId())) {
                        m().msg(player, "&cOnly Board members (the 3 richest contributors) set the tax.");
                        return;
                    }
                    Vote v = m().startVote(f, Vote.Type.TAX, player.getUniqueId(), String.valueOf(rate),
                            "Board vote: set tax to " + Math.round(rate * 100) + "%",
                            oligarchy.boardVoteWindowHours() * 60L * 60 * 1000);
                    v.eligibleVoters().addAll(board);
                    m().save();
                    return;
                }
                if (gov instanceof com.argutus.factions.gov.TechnocracyModule techno) {
                    if (!f.council().contains(player.getUniqueId())) {
                        m().msg(player, "&cOnly Council members (the highest Skills levels) set the tax.");
                        return;
                    }
                    Vote v = m().startVote(f, Vote.Type.TAX, player.getUniqueId(), String.valueOf(rate),
                            "Council vote: set tax to " + Math.round(rate * 100) + "%",
                            techno.councilVoteWindowHours() * 60L * 60 * 1000);
                    v.eligibleVoters().addAll(f.council());
                    v.setRequiredYesFraction(2.0 / 3.0);
                    m().save();
                    return;
                }
                long window = (gov instanceof RepublicModule republic)
                        ? republic.voteWindowHours() * 60L * 60 * 1000 : 24L * 60 * 60 * 1000;
                m().startVote(f, Vote.Type.TAX, player.getUniqueId(), String.valueOf(rate),
                        "Set tax to " + Math.round(rate * 100) + "%", window);
            }
        }
    }

    private void deposit(Player player, String[] args) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        double amount = parseAmount(player, args);
        if (amount <= 0) {
            return;
        }
        if (!m().withdraw(player.getUniqueId(), amount)) {
            m().msg(player, "&cYou cannot afford that.");
            return;
        }
        f.treasury().deposit(amount);
        Faction.MemberData data = f.members().get(player.getUniqueId());
        if (data != null) {
            data.lifetimeContribution += amount;
        }
        m().save();
        m().msg(player, "Deposited " + FactionManager.money(amount) + ". Treasury: "
                + FactionManager.money(f.treasury().balance()));
    }

    private void withdraw(Player player, String[] args) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        double amount = parseAmount(player, args);
        if (amount <= 0) {
            return;
        }
        // v1.6.4 (V18): emptying the treasury confirms first - the GUI's
        // amount panel has always confirmed exactly this case before dispatch.
        if (amount >= f.treasury().balance() - 1e-9
                && !confirmText(player, "withdraw:full",
                        "Withdraw the ENTIRE treasury (" + FactionManager.money(amount) + ")")) {
            return;
        }
        // v1.4.0 interim cap: direct withdrawals are the council's main spend path.
        if (f.interimSince() > 0 && !m().interimSpendAllowed(f, amount)) {
            m().msg(player, "&cInterim cap: the officer council may spend at most "
                    + FactionManager.money(plugin.getConfig().getDouble("succession.interim-treasury-cap", 200))
                    + "/day from the treasury.");
            return;
        }
        GovernmentModule gov = m().govOf(f);
        // Feudal: a lord withdraws from their OWN fief fund, not the royal treasury.
        if (gov != null && "feudal".equals(gov.id()) && rank(player, f) != Rank.LEADER
                && f.fiefFund(player.getUniqueId()) > 0) {
            if (!f.withdrawFief(player.getUniqueId(), amount)) {
                m().msg(player, "&cYour fief fund is short (it holds "
                        + FactionManager.money(f.fiefFund(player.getUniqueId())) + ").");
                return;
            }
            m().deposit(player.getUniqueId(), amount);
            m().save();
            m().msg(player, "Withdrew " + FactionManager.money(amount) + " from your fief fund.");
            return;
        }
        // Oligarchy: spending is a Board decision (fast 1h board vote).
        if (gov != null && "oligarchy".equals(gov.id())) {
            List<UUID> board = m().boardOf(f);
            if (!board.contains(player.getUniqueId())) {
                m().msg(player, "&cOnly Board members move treasury money.");
                return;
            }
            if (m().activeVoteFor(f) != null) {
                m().msg(player, "&cA vote is already running.");
                return;
            }
            Vote v = m().startVote(f, Vote.Type.SPEND, player.getUniqueId(),
                    amount + ":" + player.getUniqueId(),
                    "Board vote: pay " + FactionManager.money(amount) + " from the treasury to " + player.getName(),
                    ((com.argutus.factions.gov.OligarchyModule) gov).boardVoteWindowHours() * 60L * 60 * 1000);
            v.eligibleVoters().addAll(board);
            m().save();
            m().msg(player, "Board vote started.");
            return;
        }
        // Collective / Anarchist: the spokesperson holds no purse - spends are member votes.
        if (gov != null && ("collective".equals(gov.id()) || "anarchist".equals(gov.id()))) {
            if (m().activeVoteFor(f) != null) {
                m().msg(player, "&cA vote is already running.");
                return;
            }
            m().startVote(f, Vote.Type.SPEND, player.getUniqueId(),
                    amount + ":" + player.getUniqueId(),
                    "Pay " + FactionManager.money(amount) + " from the treasury to " + player.getName(),
                    24L * 60 * 60 * 1000);
            m().msg(player, "Spend proposed - the members decide.");
            return;
        }
        // Technocracy: the Council controls the treasury.
        if (gov != null && "technocracy".equals(gov.id())) {
            if (!f.council().contains(player.getUniqueId()) && rank(player, f) != Rank.LEADER) {
                m().msg(player, "&cOnly the Council moves treasury money.");
                return;
            }
            if (!f.treasury().withdraw(amount)) {
                m().msg(player, "&cTreasury is short.");
                return;
            }
            m().noteInterimSpend(f, amount);
            m().deposit(player.getUniqueId(), amount);
            m().save();
            m().msg(player, "Withdrew " + FactionManager.money(amount) + " (Council authority).");
            return;
        }
        if (gov != null && "republic".equals(gov.id())) {
            RepublicModule republic = (RepublicModule) gov;
            String today = LocalDate.now(ZoneId.of(plugin.getConfig().getString("timezone", "America/Detroit"))).toString();
            if (rank(player, f) == Rank.LEADER) {
                double already = f.presidentSpendOn(today);
                if (already + amount <= republic.presidentSoloSpendPerDay()) {
                    if (f.treasury().withdraw(amount)) {
                        m().noteInterimSpend(f, amount);
                        f.recordPresidentSpend(today, amount);
                        m().deposit(player.getUniqueId(), amount);
                        m().save();
                        m().msg(player, "Withdrew " + FactionManager.money(amount) + " (President's solo allowance).");
                    } else {
                        m().msg(player, "&cTreasury is short.");
                    }
                    return;
                }
            }
            // Above the solo allowance (or not the President): needs a passed SPEND vote.
            if (m().activeVoteFor(f) != null) {
                m().msg(player, "&cA vote is already running.");
                return;
            }
            m().startVote(f, Vote.Type.SPEND, player.getUniqueId(),
                    amount + ":" + player.getUniqueId(),
                    "Pay " + FactionManager.money(amount) + " from the treasury to " + player.getName(),
                    republic.voteWindowHours() * 60L * 60 * 1000);
            m().msg(player, "That spend needs a vote - started one.");
            return;
        }
        // Monarchy / Warband: the leader controls the treasury.
        if (rank(player, f) != Rank.LEADER) {
            m().msg(player, "&cOnly the leader withdraws from the treasury.");
            return;
        }
        if (!f.treasury().withdraw(amount)) {
            m().msg(player, "&cTreasury is short.");
            return;
        }
        m().noteInterimSpend(f, amount);
        m().deposit(player.getUniqueId(), amount);
        m().save();
        m().msg(player, "Withdrew " + FactionManager.money(amount) + ". Treasury: "
                + FactionManager.money(f.treasury().balance()));
    }

    private double parseAmount(Player player, String[] args) {
        if (args.length < 2) {
            m().msg(player, "&cUsage: /f " + args[0] + " <amount>");
            return -1;
        }
        try {
            double v = Double.parseDouble(args[1]);
            if (v <= 0) {
                throw new NumberFormatException();
            }
            return v;
        } catch (NumberFormatException e) {
            m().msg(player, "&cBad amount: " + args[1]);
            return -1;
        }
    }


    // ---------- F-1 (1.6.12): faction quests (§10 IA-3) ----------

    private void quest(Player player, String[] args) {
        if (needFaction(player)) return;
        Faction f = own(player);
        if (args.length < 2 || args[1].equalsIgnoreCase("list")) { questList(player, f); return; }
        switch (args[1].toLowerCase()) {
            case "post" -> questPost(player, f, args);
            case "cancel" -> questCancel(player, f, args);
            default -> {
                m().msg(player, "&eDecrees of " + f.name() + " &7- /f quest list | /f quest post <F1|F2|F3|F4|F5> <reward> | /f quest cancel <id>");
                m().msg(player, "&7Families: &fF1 war service (declared war only) · F2 scout the marches · F3 muster duty · F4 hold the site · F5 the patron's road");
            }
        }
    }

    private void questList(Player player, Faction f) {
        var hook = m().companiesHook();
        if (!hook.available()) { m().msg(player, "&cThe Companies board is not available - quest postings cannot be listed."); return; }
        var mine = hook.contractsOf(f.id());
        m().msg(player, "&6Decrees of " + f.name() + " &7- live quest postings:");
        int shown = 0;
        for (var ct : mine) {
            if (!com.argutus.factions.logic.QuestLogic.isQuestDescription(ct.description())) continue;
            shown++;
            m().msg(player, "&e" + ct.id().toString().substring(0, 8) + " &f" + ct.description()
                    + " &7- " + FactionManager.money(ct.reward()) + ", " + ct.state()
                    + ", expires " + new java.text.SimpleDateFormat("MMM d HH:mm").format(new java.util.Date(ct.expiresAt())));
        }
        if (shown == 0) m().msg(player, "&7None. Post one: /f quest post <family> <reward>");
    }

    private void questPost(Player player, Faction f, String[] args) {
        var cfg = plugin.getConfig();
        if (args.length < 4) { m().msg(player, "&cUsage: /f quest post <F1|F2|F3|F4|F5> <reward>"); return; }
        var family = com.argutus.factions.logic.QuestLogic.Family.fromToken(args[2]);
        double reward;
        try { reward = Double.parseDouble(args[3]); } catch (NumberFormatException e) {
            m().msg(player, "&cBad reward: " + args[3]); return; }
        Rank myRank = rank(player, f);
        boolean onCouncil = f.council().contains(player.getUniqueId());
        double cap = cfg.getDouble("quests.per-quest-cap", 1000);
        int divisor = cfg.getInt("quests.officer-cap-divisor", 2);
        var verdict = com.argutus.factions.logic.QuestLogic.checkPost(myRank, f.governmentId(), onCouncil,
                family, reward, m().atWar(f), cap, divisor);
        switch (verdict) {
            case FAMILY_UNKNOWN -> { m().msg(player, "&cUnknown quest family '" + args[2] + "'. Families: F1 F2 F3 F4 F5."); return; }
            case RANK_TOO_LOW -> { m().msg(player, "&cOnly the leader (and officers whose government grants treasury spend) may issue decrees."); return; }
            case OFFICER_NO_SPEND_RIGHT -> { m().msg(player, "&cYour government's rules do not grant officers treasury spend - only the leader issues decrees here."); return; }
            case REWARD_INVALID -> { m().msg(player, "&cThe reward must be a positive amount."); return; }
            case OVER_CAP -> { m().msg(player, "&cThat exceeds your per-quest cap of " + FactionManager.money(
                    com.argutus.factions.logic.QuestLogic.capFor(myRank, f.governmentId(), onCouncil, cap, divisor)) + "."); return; }
            case WAR_GATE -> { m().msg(player, "&cWar service (F1) can only be decreed while " + f.name() + " has a declared war."); return; }
            case NOT_IN_FACTION -> { return; }
            case OK -> { }
        }
        // Build the objective spec BEFORE the confirm arm, so a spec refusal never arms.
        java.util.Map<String, Object> spec = questSpec(player, f, family);
        if (spec == null) return; // questSpec already messaged the refusal
        if (!confirmText(player, "quest:post:" + family.name() + ":" + reward,
                "Decree of " + f.name() + " - issue '" + family.display() + "' for " + FactionManager.money(reward) + " from the faction treasury")) return;
        var mmo = m().mmoHook();
        var board = m().companiesHook();
        var flow = com.argutus.factions.logic.QuestLogic.decideFlow(
                cfg.getBoolean("quests.enabled", true), mmo.available(), board.available(),
                family != null && mmo.questFamilyKnown(family.name()),
                mmo.questPostingAllowed(f.id(), "FACTION", reward),
                f.treasury().canAfford(reward));
        switch (flow) {
            case REFUSE_DISABLED -> { m().msg(player, "&cQuest decrees are disabled in config."); return; }
            case REFUSE_MMO_ABSENT -> { m().msg(player, "&cNo decree can be issued: ArgutusMmo (the quest judge) is not present. A quest without its judge must not post."); return; }
            case REFUSE_COMPANIES_ABSENT -> { m().msg(player, "&cThe Companies board is not available - the decree cannot be posted."); return; }
            case REFUSE_FAMILY_UNKNOWN -> { m().msg(player, "&cThe quest judge does not know family " + family.name() + " - the decree cannot be posted."); return; }
            case REFUSE_BUDGET -> { m().msg(player, "&cThe quest judge refuses this posting (daily quest budget reached for " + f.name() + "). No treasury money moved."); return; }
            case REFUSE_TREASURY -> { m().msg(player, "&cThe faction treasury cannot afford " + FactionManager.money(reward) + "."); return; }
            case PROCEED -> { }
        }
        // Escrow: treasury -> board, then register the objective with the judge.
        if (!f.treasury().withdraw(reward)) { m().msg(player, "&cThe faction treasury cannot afford " + FactionManager.money(reward) + "."); return; }
        String description = com.argutus.factions.logic.QuestLogic.description(family, f.name());
        UUID contractId = board.postContract("FACTION", f.id(), f.name(), f.governmentId(),
                "SERVICE", null, 0, description, reward, true, 72);
        boolean registered = contractId != null && mmo.registerQuest(family.name(), contractId, f.id(),
                "FACTION", player.getUniqueId(), spec);
        if (com.argutus.factions.logic.QuestLogic.afterPost(contractId != null, registered)
                == com.argutus.factions.logic.QuestLogic.AfterPost.CANCEL_AND_REFUND) {
            if (contractId != null) board.cancelOpenContract(contractId);
            f.treasury().deposit(reward);
            m().save();
            m().msg(player, "&cThe decree could not be registered with the quest judge - posting cancelled and " + FactionManager.money(reward) + " refunded to the treasury in full.");
            return;
        }
        m().save();
        m().announce(f, "&6Decree of " + f.name() + " &e- a commission is posted on the Companies board: &f"
                + family.display() + " &efor " + FactionManager.money(reward) + " (id " + contractId.toString().substring(0, 8) + ").");
    }

    /** Family objective specs (§10.3). Returns null (after messaging) when the family cannot be specified here/now. */
    private java.util.Map<String, Object> questSpec(Player player, Faction f,
                                                    com.argutus.factions.logic.QuestLogic.Family family) {
        var cfg = plugin.getConfig();
        java.util.Map<String, Object> spec = new java.util.LinkedHashMap<>();
        spec.put("family", family.name());
        spec.put("posterFactionId", f.id().toString());
        var loc = player.getLocation();
        switch (family) {
            case F1 -> spec.put("count", cfg.getInt("quests.f1-count", 3));
            case F2 -> {
                int r = cfg.getInt("quests.f2-radius", 1);
                int cx = loc.getBlockX() >> 4, cz = loc.getBlockZ() >> 4;
                var chunks = com.argutus.factions.logic.QuestLogic.chunkSet(cx, cz, r);
                spec.put("world", loc.getWorld().getName());
                spec.put("chunks", String.join(";", chunks));
                spec.put("count", chunks.size());
            }
            case F3 -> {
                // Muster point: the military rally point when it names a claim;
                // otherwise the faction home claim centre (named choice, SPEC F-1).
                String rally = f.military().rallyPoint();
                int[] centre = com.argutus.factions.logic.QuestLogic.claimKeyCentre(rally);
                if (centre != null) {
                    spec.put("world", com.argutus.factions.logic.QuestLogic.claimKeyWorld(rally));
                    spec.put("x", centre[0]); spec.put("z", centre[1]);
                    spec.put("y", 64); spec.put("source", "RALLY");
                } else if (f.hasHome()) {
                    spec.put("world", f.homeWorld());
                    spec.put("x", (int) Math.floor(f.homeX())); spec.put("y", (int) Math.floor(f.homeY())); spec.put("z", (int) Math.floor(f.homeZ()));
                    spec.put("source", "HOME");
                } else {
                    m().msg(player, "&cNo muster point and no faction home - set a home (/f sethome) before decreeing muster duty.");
                    return null;
                }
                spec.put("minutes", cfg.getInt("quests.f3-minutes", 10));
            }
            case F4 -> {
                spec.put("world", loc.getWorld().getName());
                spec.put("x", loc.getBlockX()); spec.put("y", loc.getBlockY()); spec.put("z", loc.getBlockZ());
                spec.put("radius", cfg.getInt("quests.f4-radius", 16));
                spec.put("minutes", cfg.getInt("quests.f4-minutes", 10));
            }
            case F5 -> {
                String temple = m().faithHook().templeLocationOf(f.id());
                if (temple != null) {
                    String[] p = temple.split(";");
                    if (p.length == 4) {
                        spec.put("world", p[0]);
                        try {
                            spec.put("x", Integer.parseInt(p[1].trim())); spec.put("y", Integer.parseInt(p[2].trim())); spec.put("z", Integer.parseInt(p[3].trim()));
                        } catch (NumberFormatException ignored) { }
                        spec.put("source", "TEMPLE");
                        spec.put("faithId", m().faithHook().stateFaithOf(f.id()));
                    }
                }
                if (!spec.containsKey("world")) {
                    // No resolvable state-faith temple: the poster stands at the destination.
                    spec.put("world", loc.getWorld().getName());
                    spec.put("x", loc.getBlockX()); spec.put("y", loc.getBlockY()); spec.put("z", loc.getBlockZ());
                    spec.put("source", "LEADER_LOCATION");
                    m().msg(player, "&7No temple of your state faith could be resolved - this decree's destination is where you stand.");
                }
            }
        }
        return spec;
    }

    private void questCancel(Player player, Faction f, String[] args) {
        if (args.length < 3) { m().msg(player, "&cUsage: /f quest cancel <id> (ids are shown by /f quest list)"); return; }
        Rank myRank = rank(player, f);
        boolean onCouncil = f.council().contains(player.getUniqueId());
        if (myRank != Rank.LEADER && !(myRank == Rank.OFFICER
                && com.argutus.factions.logic.QuestLogic.officerSpendGranted(f.governmentId(), onCouncil))) {
            m().msg(player, "&cOnly the leader (or an officer with treasury spend) may withdraw a decree."); return; }
        var board = m().companiesHook();
        if (!board.available()) { m().msg(player, "&cThe Companies board is not available."); return; }
        String wanted = args[2].toLowerCase();
        com.argutus.factions.hook.CompaniesHook.ContractInfo target = null;
        for (var ct : board.contractsOf(f.id())) {
            if (!com.argutus.factions.logic.QuestLogic.isQuestDescription(ct.description())) continue;
            if (ct.id().toString().startsWith(wanted)) { target = ct; break; }
        }
        if (target == null) { m().msg(player, "&cNo live quest posting of " + f.name() + " matches '" + args[2] + "'."); return; }
        if (!"OPEN".equals(target.state())) { m().msg(player, "&cThat decree is " + target.state() + " - only OPEN postings can be withdrawn."); return; }
        if (!confirmText(player, "quest:cancel:" + target.id(),
                "Withdraw the decree '" + target.description() + "' and refund " + FactionManager.money(target.reward()) + " to the treasury")) return;
        if (!board.cancelOpenContract(target.id())) { m().msg(player, "&cThe board refused the withdrawal (already taken or settled)."); return; }
        f.treasury().deposit(target.reward());
        m().save();
        m().announce(f, "&eDecree withdrawn: &f" + target.description() + " &e- " + FactionManager.money(target.reward()) + " refunded to the treasury.");
    }

    // ------------------------------------------------- §U1: cross-server link (§8)

    private void link(Player player, String[] args) {
        var unitary = plugin.unitary();
        if (unitary == null || !unitary.enabled() || unitary.store() == null) {
            m().msg(player, "&cCross-server linking is not enabled on this server.");
            return;
        }
        if (needFaction(player)) return;
        Faction ownFaction = own(player);
        var store = unitary.store();
        String sub = args.length > 1 ? args[1].toLowerCase() : "";
        long now = System.currentTimeMillis();
        try {
            if (sub.equals("enter") && args.length > 2) {
                // Confirm on Server B: find the record whose pending link names MY faction.
                for (java.util.UUID id : store.listIds()) {
                    var rec = store.loadFresh(id).orElse(null);
                    if (rec != null && "LINK-PENDING".equals(rec.linkState)
                            && ownFaction.id().toString().equals(rec.linkPeerId)) {
                        m().msg(player, "&e" + com.argutus.factions.unitary.LinkProof.DISCLOSURE);
                        var result = com.argutus.factions.unitary.LinkProof.ConfirmResult.VOIDED_AFTER_ATTEMPTS;
                        final String code = args[2];
                        final java.util.UUID pid = player.getUniqueId();
                        // Fix wave (audit S-A3): the proof binds leaders on BOTH
                        // records — the entering player must lead the Server-B
                        // (candidate) record too, judged on ITS fresh record.
                        final var candidateRec = store.loadFresh(ownFaction.id()).orElse(null);
                        store.mutate(id, r -> {
                            var res = com.argutus.factions.unitary.LinkProof.confirm(r, candidateRec, pid, code, now,
                                    unitary.config().linkCodeMaxAttempts);
                            // stash result via a one-off field on the record's writer line is wrong; use thread-local below
                            LINK_CONFIRM_RESULT.set(res);
                            return r;
                        });
                        result = LINK_CONFIRM_RESULT.get();
                        if (result == com.argutus.factions.unitary.LinkProof.ConfirmResult.PROVEN) {
                            store.mutate(ownFaction.id(), r -> { r.linkState = "PROVEN"; r.linkPeerId = id.toString(); return r; });
                            com.argutus.factions.hook.FactionEvents.linkProven(plugin, ownFaction, player.getName(), id.toString());
                            m().msg(player, "&aLink PROVEN. These two factions are one — the merge itself runs offline with backups; nothing changes until then.");
                        } else if (result == com.argutus.factions.unitary.LinkProof.ConfirmResult.EXPIRED) {
                            m().msg(player, "&cThat link code has expired (24 hours). The leader may re-initiate it on the other server.");
                        } else if (result == com.argutus.factions.unitary.LinkProof.ConfirmResult.VOIDED_AFTER_ATTEMPTS) {
                            m().msg(player, "&cWrong code — three failed entries void the pending link. It may be re-initiated on the other server.");
                        } else if (result == com.argutus.factions.unitary.LinkProof.ConfirmResult.NOT_THE_LEADER) {
                            m().msg(player, "&cOnly the leader both factions name can confirm a link.");
                        } else {
                            m().msg(player, "&cWrong code.");
                        }
                        return;
                    }
                }
                m().msg(player, "&cNo pending link is waiting for your faction.");
                return;
            }
            if (sub.equals("decline")) {
                for (java.util.UUID id : store.listIds()) {
                    var rec = store.loadFresh(id).orElse(null);
                    if (rec != null && "LINK-PENDING".equals(rec.linkState)
                            && ownFaction.id().toString().equals(rec.linkPeerId)) {
                        var mine = store.loadFresh(ownFaction.id()).orElse(null);
                        if (mine != null && !com.argutus.factions.unitary.LinkProof.mayDecline(mine, player.getUniqueId())) {
                            // Fix wave (audit S-A3): decline is the B-side leader's act — a member cannot veto a link.
                            m().msg(player, "&cOnly the leader of this server's faction can decline a cross-server link.");
                            return;
                        }
                        if (mine != null) {
                            store.mutate(id, r -> { com.argutus.factions.unitary.LinkProof.decline(r, mine, now); return r; });
                            store.mutate(ownFaction.id(), r -> { r.declinedPairId = id.toString(); r.declinedAt = now; return r; });
                            m().msg(player, "&aLink declined. That pair stays separate — permanently, unless you clear the decline and re-initiate from zero (/f link reconsider). No prompt will ever be shown again unbidden.");
                            return;
                        }
                    }
                }
                m().msg(player, "&cNo pending link is waiting for your faction.");
                return;
            }
            if (sub.equals("reconsider")) {
                var mine = store.loadFresh(ownFaction.id()).orElse(null);
                if (mine == null || mine.declinedPairId == null) {
                    m().msg(player, "&cYour faction has no declined link to reconsider.");
                    return;
                }
                java.util.UUID peer = java.util.UUID.fromString(mine.declinedPairId);
                store.mutate(ownFaction.id(), r -> { r.declinedPairId = null; r.declinedAt = 0; return r; });
                store.loadFresh(peer).ifPresent(p -> store.mutate(peer, r -> {
                    if (ownFaction.id().toString().equals(r.declinedPairId)) { r.declinedPairId = null; r.declinedAt = 0; }
                    return r;
                }));
                m().msg(player, "&aDecline cleared. You may now initiate the link again from zero with /f link.");
                return;
            }
            if (sub.equals("status")) {
                var mine = store.loadFresh(ownFaction.id()).orElse(null);
                if (mine == null) { m().msg(player, "&7Link status: no shared record yet."); return; }
                String line = switch (mine.linkState) {
                    case "LINK-PENDING" -> "pending — code expires " + new java.util.Date(mine.linkExpiresAt);
                    case "PROVEN" -> "proven — awaiting the offline merge";
                    case "MERGED-INTO" -> "merged into " + mine.linkPeerId;
                    default -> "unlinked";
                };
                if (mine.declinedPairId != null) line += " | declined pair " + mine.declinedPairId + " on " + new java.util.Date(mine.declinedAt);
                m().msg(player, "&7Link status: " + line);
                return;
            }
            // Initiate (leader only — the player UUID both records must name).
            if (!player.getUniqueId().equals(ownFaction.leader())) {
                m().msg(player, "&cOnly the faction leader can initiate a cross-server link.");
                return;
            }
            var mine = store.loadFresh(ownFaction.id()).orElse(null);
            if (mine == null) {
                m().msg(player, "&cYour faction has no shared record yet — try again after the next save.");
                return;
            }
            com.argutus.factions.unitary.SharedRecord candidate = null;
            for (java.util.UUID id : store.listIds()) {
                if (id.equals(ownFaction.id())) continue;
                var rec = store.loadFresh(id).orElse(null);
                if (rec != null && com.argutus.factions.unitary.LinkProof.judgeCandidate(mine, rec)
                        == com.argutus.factions.unitary.LinkProof.CandidateVerdict.OK) { candidate = rec; break; }
            }
            if (candidate == null) {
                m().msg(player, "&cThere is nothing to link: no faction on the other server shares your faction's name AND its leader. Name equality alone is never evidence.");
                return;
            }
            final com.argutus.factions.unitary.SharedRecord cand = candidate;
            String[] codeOut = new String[1];
            store.mutate(ownFaction.id(), r -> {
                codeOut[0] = com.argutus.factions.unitary.LinkProof.initiate(r, cand, unitary.serverId(), now,
                        unitary.config().linkExpiryMillis()).orElse(null);
                return codeOut[0] == null ? null : r;
            });
            if (codeOut[0] == null) {
                m().msg(player, "&cThe link could not be initiated (a declined pair stays declined until cleared with /f link reconsider).");
                return;
            }
            m().msg(player, "&6&lLINK CODE: &e" + codeOut[0] + " &7— shown only to you, stored nowhere (hash only).");
            m().msg(player, "&7Log into the other server and run &f/f link enter " + codeOut[0] + " &7within "
                    + unitary.config().linkCodeExpiryHours + " hours. " + unitary.config().linkCodeMaxAttempts + " wrong entries void it.");
            m().msg(player, "&7Candidate: " + cand.name + " (" + cand.governmentId + ", " + cand.members.size() + " members, treasury "
                    + FactionManager.money(cand.treasury) + ") on " + com.argutus.factions.unitary.UnitaryLaw.ownerOf(cand) + ".");
        } catch (RuntimeException ex) {
            m().msg(player, "&c" + ex.getMessage());
        }
    }

    private static final ThreadLocal<com.argutus.factions.unitary.LinkProof.ConfirmResult> LINK_CONFIRM_RESULT = new ThreadLocal<>();

    // ------------------------------------------------- §U1: invasion (§12)

    private void invasion(Player player, String[] args) {
        var unitary = plugin.unitary();
        if (unitary == null || !unitary.enabled() || unitary.store() == null) {
            m().msg(player, "&cInvasions are not enabled on this server.");
            return;
        }
        if (needFaction(player)) return;
        Faction ownFaction = own(player);
        var store = unitary.store();
        String sub = args.length > 1 ? args[1].toLowerCase() : "list";
        try {
            if (sub.equals("declare")) {
                // /f invasion declare <faction> <town|cluster> <targetRef> <hoursUntilWindow>
                if (args.length < 6) {
                    m().msg(player, "&cUsage: /f invasion declare <faction> <town|cluster> <targetRef> <hours until window opens>");
                    return;
                }
                Faction target = m().byName(args[2]);
                if (target == null) { m().msg(player, "&cNo faction named " + args[2] + "."); return; }
                // §5 judging reads, load-fresh: war state and both records are
                // judged on the shared records, never on stale local copies.
                unitary.freshApply(ownFaction, m());
                unitary.freshApply(target, m());
                var war = m().warData(ownFaction, target);
                boolean warLive = war != null && war.hasType("TERRITORIAL") && war.endedAt == 0;
                var atk = store.loadFresh(ownFaction.id()).orElse(null);
                var def = store.loadFresh(target.id()).orElse(null);
                if (atk == null || def == null) { m().msg(player, "&cShared records are not available for both factions yet."); return; }
                // §12.2 (fix wave A-3): declaration authorization — only a faction
                // authority who could declare the underlying war (leader/officer
                // under the shipped war rules), judged on the FRESH roster.
                var atkRow = atk.members.get(player.getUniqueId());
                if (!com.argutus.factions.unitary.InvasionOps.mayDeclareWar(atkRow == null ? null : atkRow.rank)) {
                    m().msg(player, "&c" + com.argutus.factions.unitary.InvasionOps.WAR_AUTHORITY_REFUSAL + ".");
                    return;
                }
                long now = System.currentTimeMillis();
                long opensAt = now + Long.parseLong(args[5]) * 3600_000L;
                java.util.List<com.argutus.factions.unitary.InvasionOps.Op> history = new java.util.ArrayList<>();
                history.addAll(com.argutus.factions.unitary.InvasionOps.decodeAll(atk));
                history.addAll(com.argutus.factions.unitary.InvasionOps.decodeAll(def));
                var invCfg = unitary.invasionConfig();
                var check = com.argutus.factions.unitary.InvasionOps.checkDeclaration(
                        warLive, atk, def, unitary.serverId().equals("vanilla") ? "hybrid" : "vanilla",
                        args[3].toUpperCase(), args[4], opensAt, now, history, invCfg);
                if (!check.ok()) { m().msg(player, "&c" + check.refusal()); return; }
                String targetServer = unitary.serverId().equals("vanilla") ? "hybrid" : "vanilla";
                com.argutus.factions.unitary.InvasionOps.Op[] opOut = new com.argutus.factions.unitary.InvasionOps.Op[1];
                String[] revalRefusal = new String[1];
                store.mutate(ownFaction.id(), r -> {
                    // Re-validate INSIDE the revision-checked mutation (audit A-3):
                    // the bond and the live-operation caps are judged on the record
                    // as it stands at write time, not on the pre-mutate snapshot.
                    var freshCheck = com.argutus.factions.unitary.InvasionOps.checkDeclaration(
                            warLive, r, def, targetServer, args[3].toUpperCase(), args[4], opensAt, now,
                            com.argutus.factions.unitary.InvasionOps.decodeAll(r), invCfg);
                    if (!freshCheck.ok()) {
                        revalRefusal[0] = freshCheck.refusal();
                        return null;
                    }
                    opOut[0] = com.argutus.factions.unitary.InvasionOps.declare(r, def, targetServer,
                            args[3].toUpperCase(), args[4], opensAt, now, invCfg);
                    return r;
                });
                if (opOut[0] == null) { m().msg(player, "&c" + revalRefusal[0]); return; }
                com.argutus.factions.hook.FactionEvents.invasionDeclared(plugin, ownFaction, target, player.getName(),
                        targetServer, args[4], new java.util.Date(opensAt).toString());
                m().msg(player, "&aInvasion declared. Bond of " + FactionManager.money(invCfg.bond) + " reserved from the faction treasury. "
                        + "Public notice is out: target " + args[4] + " on " + targetServer + ", window opens "
                        + new java.util.Date(opensAt) + " for " + unitary.config().invasionWindowHours + " hours. No secret invasions.");
                return;
            }
            // list
            var mine = store.loadFresh(ownFaction.id()).orElse(null);
            boolean any = false;
            if (mine != null) {
                for (var op : com.argutus.factions.unitary.InvasionOps.decodeAll(mine)) {
                    m().msg(player, "&7[attacker] vs " + op.defenderId + " target " + op.targetRef + " on " + op.targetServer
                            + " window " + new java.util.Date(op.windowOpensAt) + " bond " + op.bondState
                            + (op.settled ? " outcome " + op.outcome : ""));
                    any = true;
                }
            }
            for (java.util.UUID id : store.listIds()) {
                if (id.equals(ownFaction.id())) continue;
                var rec = store.loadFresh(id).orElse(null);
                if (rec == null) continue;
                for (var op : com.argutus.factions.unitary.InvasionOps.decodeAll(rec)) {
                    if (op.defenderId.equals(ownFaction.id())) {
                        m().msg(player, "&c[defender] " + rec.name + " invades target " + op.targetRef + " on " + op.targetServer
                                + " — window opens " + new java.util.Date(op.windowOpensAt) + ". Muster on that server: "
                                + unitary.config().invasionDefendersRequired + " members of rank "
                                + unitary.config().invasionDefenderMinRank.display()
                                + " or above must stand there or the rails stay closed.");
                        any = true;
                    }
                }
            }
            if (!any) m().msg(player, "&7No invasion operations involve your faction.");
        } catch (RuntimeException ex) {
            m().msg(player, "&c" + ex.getMessage());
        }
    }

    private void balance(Player player) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        m().msg(player, "Treasury: " + FactionManager.money(f.treasury().balance())
                + " | Upkeep: " + FactionManager.money(m().upkeepFor(f)) + "/day");
    }

    private void gov(Player player, String[] args) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        if (args.length < 2) {
            StringBuilder ids = new StringBuilder();
            for (GovernmentModule g : m().govs().all()) {
                if (ids.length() > 0) {
                    ids.append("|");
                }
                ids.append(g.id());
            }
            m().msg(player, "Government: " + m().governmentDisplay(f)
                    + ". Change with /f gov <" + ids + "> ("
                    + FactionManager.money(plugin.getConfig().getDouble("government-change.cost", 500)) + " from treasury"
                    + (System.currentTimeMillis() < f.freeGovChangeUntil() ? ", FREE right now - coup takeover window" : "")
                    + ").");
            return;
        }
        String target = args[1].toLowerCase();
        if (!m().govs().exists(target)) {
            m().msg(player, "&cUnknown government. /f gov lists the eleven.");
            return;
        }
        if (target.equals(f.governmentId())) {
            m().msg(player, "&cYou already are a " + target + ".");
            return;
        }
        GovernmentModule current = m().govOf(f);
        // Theocracy: government change needs the clergy council (2 of 3, 1h).
        if (current instanceof com.argutus.factions.gov.TheocracyModule theocracy) {
            if (m().activeVoteFor(f) != null) {
                m().msg(player, "&cA vote is already running.");
                return;
            }
            Vote v = m().startVote(f, Vote.Type.GOVCHANGE, player.getUniqueId(), target,
                    "Clergy vote: change government to " + target,
                    theocracy.warVoteWindowHours() * 60L * 60 * 1000);
            for (Map.Entry<UUID, Faction.MemberData> e : f.members().entrySet()) {
                if (e.getValue().rank.atLeast(Rank.OFFICER)) {
                    v.eligibleVoters().add(e.getKey());
                }
            }
            v.setRequiredYesFraction(2.0 / 3.0);
            m().save();
            return;
        }
        if (current != null && current.taxMode() == GovernmentModule.DecisionMode.VOTE) {
            if (m().activeVoteFor(f) != null) {
                m().msg(player, "&cA vote is already running.");
                return;
            }
            long window = current instanceof RepublicModule republic
                    ? republic.voteWindowHours() * 60L * 60 * 1000 : 24L * 60 * 60 * 1000;
            m().startVote(f, Vote.Type.GOVCHANGE, player.getUniqueId(), target,
                    "Change government to " + target, window);
            return;
        }
        if (rank(player, f) != Rank.LEADER) {
            m().msg(player, "&cOnly the leader changes the government.");
            return;
        }
        String error = m().changeGovernment(f, target, true, player.getName());
        if (error != null) {
            m().msg(player, "&c" + error);
        }
    }

    private void title(Player player, String[] args) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        GovernmentModule gov = m().govOf(f);
        if (gov == null) {
            return;
        }
        if (args.length < 2) {
            m().msg(player, "Title: " + f.title() + ". Options: " + String.join(", ", gov.titles()));
            return;
        }
        if (rank(player, f) != Rank.LEADER) {
            m().msg(player, "&cOnly the leader changes the title.");
            return;
        }
        String wanted = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
        String match = null;
        for (String t : gov.titles()) {
            if (t.equalsIgnoreCase(wanted)) {
                match = t;
            }
        }
        if (match == null) {
            m().msg(player, "&cNot a title for your government. Options: " + String.join(", ", gov.titles()));
            return;
        }
        long now = System.currentTimeMillis();
        if (now < f.govChangeCooldownUntil()) {
            m().msg(player, "&cTitle changes share the government-change cooldown.");
            return;
        }
        double cost = plugin.getConfig().getDouble("government-change.title-change-cost", 100);
        if (!f.treasury().withdraw(cost)) {
            m().msg(player, "&cTreasury cannot afford the " + FactionManager.money(cost) + " title change.");
            return;
        }
        f.creditRealmFund(cost); // 1.6.19: title fee endows the realm fund
        f.setTitle(match);
        f.setGovChangeCooldownUntil(now + plugin.getConfig().getLong("government-change.cooldown-days", 7) * 24L * 60 * 60 * 1000);
        m().save();
        m().announce(f, "&eThe faction is now styled a " + match + ". (Fee " + FactionManager.money(cost)
                + " to the realm public-works fund.)");
    }

    private void chat(Player player, String[] args) {
        if (needFaction(player)) {
            return;
        }
        if (args.length < 2) {
            FactionManager.ChatMode mode = m().chatModes().getOrDefault(player.getUniqueId(), FactionManager.ChatMode.PUBLIC);
            m().msg(player, "Chat mode: " + mode.name().toLowerCase());
            return;
        }
        try {
            FactionManager.ChatMode mode = FactionManager.ChatMode.valueOf(args[1].toUpperCase());
            m().chatModes().put(player.getUniqueId(), mode);
            m().msg(player, "Chat mode: " + mode.name().toLowerCase());
        } catch (IllegalArgumentException e) {
            m().msg(player, "&cModes: public, faction, ally");
        }
    }

    private void relation(Player player, String[] args, Relation relation) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        if (rank(player, f) != Rank.LEADER) {
            m().msg(player, "&cOnly the leader sets relations.");
            return;
        }
        if (args.length < 2) {
            m().msg(player, "&cUsage: /f " + args[0] + " <faction>");
            return;
        }
        Faction target = m().byName(args[1]);
        if (target == null || target.id().equals(f.id())) {
            m().msg(player, "&cFaction not found.");
            return;
        }
        if (relation == Relation.ALLY) {
            String blocked = m().allianceBlockReason(f, target);
            if (blocked != null) {
                m().msg(player, "&c" + blocked);
                return;
            }
        }
        if (relation == Relation.TRUCE && m().relationBetween(f, target) == Relation.ENEMY) {
            FactionManager.WarData wd = m().warData(f, target);
            if (wd != null && wd.isReligious() && wd.appliedTerms.isEmpty()
                    && com.argutus.factions.logic.ReligiousWarMath.winnerSide(wd.scoreA, wd.scoreB) != 0) {
                m().msg(player, "&eNote: this religious war has a winner but no settlement term was chosen. "
                        + "Settlement terms must be applied with /f settlement <term> BEFORE peace - they are now lost.");
            }
        }
        m().setRelation(f, target, relation);
        m().announce(f, "Relation with " + target.name() + " is now " + relation.name() + ".");
        m().announce(target, f.name() + " set their relation with you to " + relation.name() + ".");
    }

    private void war(Player player, String[] args) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        if (args.length < 2) {
            m().msg(player, "&cUsage: /f war <faction>");
            return;
        }
        Faction target = m().byName(args[1]);
        if (target == null || target.id().equals(f.id())) {
            m().msg(player, "&cFaction not found.");
            return;
        }
        // v1.6.4 (V18): every war form (plain / religious / territorial / dual /
        // by letter / limited goal) confirms first, exactly as the GUI does.
        if (!confirmText(player, "war:" + String.join(" ", args).toLowerCase(),
                "Declare war on " + target.name())) {
            return;
        }
        GovernmentModule gov = m().govOf(f);
        // Phase 9 LIMITED war goals: /f war <faction> goal <GOAL> <detail...>
        if (args.length >= 4 && args[2].equalsIgnoreCase("goal")) {
            if (rank(player, f) != Rank.LEADER) { m().msg(player, "&cOnly the leader declares war."); return; }
            String goal = args[3].toUpperCase();
            java.util.Set<String> resource = java.util.Set.of("TRIBUTE", "EXPLOITATION", "TOLL", "STOCKPILE");
            java.util.Set<String> prestige = java.util.Set.of("ACKNOWLEDGMENT", "MONUMENT", "FLAG");
            if (!resource.contains(goal) && !prestige.contains(goal)) { m().msg(player, "&cGoals: TRIBUTE EXPLOITATION TOLL STOCKPILE ACKNOWLEDGMENT MONUMENT FLAG"); return; }
            String detail = args.length > 4 ? String.join(" ", java.util.Arrays.copyOfRange(args, 4, args.length)) : "";
            if (resource.contains(goal) && detail.isBlank()) { m().msg(player, "&cResource goals name their target: /f war <faction> goal " + goal + " <resource claim / route / warehouse>"); return; }
            m().declareWarWithGoals(f, target, player.getName(), java.util.Set.of(goal), detail,
                    "declared in the /f war goal command by " + player.getName() + " (per-goal CB recorded at declaration)");
            return;
        }
        if ("anarchist".equals(f.governmentId())) {
            m().msg(player, "&cAn Anarchist Free Association cannot declare formal war. Members PvP as individuals.");
            return;
        }
        // ---- Religious war pre-validation (ArgutusFaith) ----
        boolean religious = false, dual = false;
        // ---- Diplomacy FORM choice (Letters section L14, Phase 10 Job 5):
        // "letter" + an optional Letters channel. INSTANT (no flag) is byte-identical to before.
        boolean letter = false;
        String letterChannel = "CONTRACT_COURIER";
        for (int i = 2; i < args.length; i++) {
            if (args[i].equalsIgnoreCase("religious")) religious = true;
            if (args[i].equalsIgnoreCase("territorial")) dual = true;
            if (com.argutus.factions.logic.DiplomacyForm.parse(args[i]) == com.argutus.factions.logic.DiplomacyForm.Form.LETTER) letter = true;
            String ch = com.argutus.factions.logic.DiplomacyForm.channelFor(args[i]);
            if (ch != null) letterChannel = ch;
        }
        if (letter && !m().lettersHook().present()) {
            m().msg(player, "&cArgutusLetters is not present - declarations by letter are unavailable. The INSTANT form remains: /f war " + target.name());
            return;
        }
        if (letter && com.argutus.factions.logic.DiplomacyForm.guaranteedChannel(letterChannel)) {
            m().msg(player, "&eChannel " + letterChannel + ": &c" + com.argutus.factions.logic.DiplomacyForm.r61Warning(letterChannel));
        }
        String faithId = "";
        if (religious) {
            if (!m().faithHook().available()) {
                m().msg(player, "&cReligious wars require ArgutusFaith, which is not present on this server.");
                return;
            }
            List<String> cbs = m().faithHook().religiousCBs(f.id(), target.id());
            if (cbs.isEmpty()) {
                m().msg(player, "&cNo religious casus belli against " + target.name() + ".");
                return;
            }
            String stateFaith = m().faithHook().stateFaithOf(f.id());
            String majorityFaith = m().faithHook().majorityFaithOf(f.id());
            // CB lines are "KEY: text" evidence and do not carry a faith id; the CB faith is
            // therefore taken as the declarer's state faith, falling back to its majority faith.
            faithId = !stateFaith.isEmpty() ? stateFaith : majorityFaith;
            var gate = com.argutus.factions.logic.ReligiousWarMath.declarationGate(
                    stateFaith, majorityFaith, "theocracy".equals(f.governmentId()), faithId);
            if (!gate.allowed()) {
                m().msg(player, "&c" + gate.reason());
                return;
            }
            m().msg(player, "&eReligious casus belli against " + target.name() + ":");
            for (String line : cbs) m().msg(player, "&7- " + line);
            double total = m().religiousDeclarationTotal(f);
            if (!f.treasury().canAfford(total)) {
                m().msg(player, "&cThe treasury cannot afford the " + FactionManager.money(total)
                        + " religious-war declaration (declaration + Call to the Faithful).");
                return;
            }
        }
        if (gov != null && gov.warMode() == GovernmentModule.DecisionMode.VOTE) {
            if (!rank(player, f).atLeast(Rank.OFFICER)) {
                m().msg(player, "&cOfficers and above can propose war.");
                return;
            }
            if (m().activeVoteFor(f) != null) {
                m().msg(player, "&cA vote is already running.");
                return;
            }
            long window = gov instanceof RepublicModule republic
                    ? republic.voteWindowHours() * 60L * 60 * 1000 : 24L * 60 * 60 * 1000;
            List<UUID> eligible = null;
            double fraction = 0.5;
            if (gov instanceof com.argutus.factions.gov.TheocracyModule theocracy) {
                // Council of clergy: leader + officers, fast 1h window, 2 of 3 must agree.
                window = theocracy.warVoteWindowHours() * 60L * 60 * 1000;
                eligible = new ArrayList<>();
                for (Map.Entry<UUID, Faction.MemberData> e : f.members().entrySet()) {
                    if (e.getValue().rank.atLeast(Rank.OFFICER)) {
                        eligible.add(e.getKey());
                    }
                }
                fraction = 2.0 / 3.0;
            } else if (gov instanceof com.argutus.factions.gov.OligarchyModule oligarchy) {
                window = oligarchy.boardVoteWindowHours() * 60L * 60 * 1000;
                eligible = m().boardOf(f);
            } else if (gov instanceof com.argutus.factions.gov.TechnocracyModule techno) {
                window = techno.councilVoteWindowHours() * 60L * 60 * 1000;
                eligible = new ArrayList<>(f.council());
            }
            Vote v = m().startVote(f, Vote.Type.WAR, player.getUniqueId(), target.id().toString(),
                    (religious ? "Declare RELIGIOUS war on " : "Declare war on ") + target.name() + (letter ? " (BY LETTER, " + letterChannel + ")" : ""), window);
            if (letter) m().setPendingLetterWar(f.id(), target.id(), letterChannel);
            else if (religious) m().setPendingReligiousWar(f.id(), faithId, dual);
            if (eligible != null) {
                v.eligibleVoters().addAll(eligible);
            }
            if (fraction > 0.5) {
                v.setRequiredYesFraction(fraction);
            }
            m().save();
            return;
        }
        // Junta: an officer majority can also declare (1h vote) when the Commander is absent.
        if ("junta".equals(f.governmentId()) && rank(player, f) != Rank.LEADER
                && rank(player, f).atLeast(Rank.OFFICER)
                && Bukkit.getPlayer(f.leader()) == null) {
            if (m().activeVoteFor(f) != null) {
                m().msg(player, "&cA vote is already running.");
                return;
            }
            Vote v = m().startVote(f, Vote.Type.WAR, player.getUniqueId(), target.id().toString(),
                    "Officers' vote: declare war on " + target.name() + (letter ? " (BY LETTER)" : ""), 60L * 60 * 1000);
            if (letter) m().setPendingLetterWar(f.id(), target.id(), letterChannel);
            else if (religious) m().setPendingReligiousWar(f.id(), faithId, dual);
            for (Map.Entry<UUID, Faction.MemberData> e : f.members().entrySet()) {
                if (e.getValue().rank.atLeast(Rank.OFFICER)) {
                    v.eligibleVoters().add(e.getKey());
                }
            }
            m().save();
            return;
        }
        if (rank(player, f) != Rank.LEADER) {
            m().msg(player, "&cOnly the leader declares war.");
            return;
        }
        if (letter) {
            // LETTER form: the act is handed to ArgutusLetters' dispatch surface.
            // No instant declaration, no instant religious charge - the war opens
            // through the letter's delivery (Letters section L7 package applies).
            String letterId = m().dispatchDeclarationLetter(player, f, target, letterChannel);
            if (letterId == null) {
                m().msg(player, "&cThe declaration letter could not be dispatched: " + m().lettersHook().lastError());
                return;
            }
            m().msg(player, "&6Declaration BY LETTER dispatched to " + target.name() + " (letter " + letterId + ", channel " + letterChannel + ")."
                    + (religious ? " Religious casus belli was shown above; the war and its costs open on delivery." : ""));
            m().announce(target, "&e" + f.name() + " has dispatched a declaration of war BY LETTER. It is on the road.");
            plugin.getLogger().info("GAZETTE|declaration_letter|" + f.name() + "|" + target.name() + "|" + letterId + "|" + letterChannel);
            return;
        }
        if (religious) {
            double total = m().religiousDeclarationTotal(f);
            if (!f.treasury().withdraw(total)) {
                m().msg(player, "&cThe treasury cannot afford the " + FactionManager.money(total) + " religious-war declaration.");
                return;
            }
            // 1.6.19: declaration + Call costs land in the opposing
            // (victim) faction's treasury, never burned.
            target.treasury().deposit(total);
            m().announce(f, "Religious-war cost " + FactionManager.money(total) + " paid to " + target.name() + " treasury.");
            java.util.Set<String> types = dual
                    ? java.util.Set.of("RELIGIOUS", "TERRITORIAL") : java.util.Set.of("RELIGIOUS");
            // v1: every religious declaration opens a Call to the Faithful (free for Theocracies, paid by others above).
            m().declareWar(f, target, player.getName(), types, faithId, true);
            return;
        }
        m().declareWar(f, target, player.getName());
    }

    /** Answer a Call to the Faithful: join an open-call religious war on the declarer's side. */
    private void joinwar(Player player, String[] args) {
        if (needFaction(player)) return;
        Faction f = own(player);
        if (rank(player, f) != Rank.LEADER) { m().msg(player, "&cOnly the leader answers a Call to the Faithful."); return; }
        if (args.length < 2) { m().msg(player, "&cUsage: /f joinwar <faction waging an open-call religious war>"); return; }
        Faction belligerent = m().byName(args[1]);
        if (belligerent == null || belligerent.id().equals(f.id())) { m().msg(player, "&cFaction not found."); return; }
        if (!m().faithHook().available()) { m().msg(player, "&cReligious wars require ArgutusFaith, which is not present."); return; }
        Faction target = null;
        FactionManager.WarData war = null;
        for (Map.Entry<String, FactionManager.WarData> e : m().wars().entrySet()) {
            if (!e.getKey().contains(belligerent.id().toString())) continue;
            FactionManager.WarData w = e.getValue();
            if (!w.isReligious() || !w.callOpen) continue;
            String[] ids = e.getKey().split("\\|");
            UUID otherId = UUID.fromString(ids[0].equals(belligerent.id().toString()) ? ids[1] : ids[0]);
            Faction other = m().byId(otherId);
            if (other != null && !other.id().equals(f.id())) { target = other; war = w; break; }
        }
        if (target == null) { m().msg(player, "&c" + belligerent.name() + " has no open-call religious war you can join."); return; }
        if (m().relationBetween(f, target) == Relation.ENEMY) { m().msg(player, "&cYou are already at war with " + target.name() + "."); return; }
        String stateFaith = m().faithHook().stateFaithOf(f.id());
        String majorityFaith = m().faithHook().majorityFaithOf(f.id());
        if (!com.argutus.factions.logic.ReligiousWarMath.joinEligible(stateFaith, majorityFaith, war.faithId)) {
            m().msg(player, "&cOnly co-religionists of " + m().faithHook().religionName(war.faithId)
                    + " may answer this Call to the Faithful. Your faith does not match.");
            return;
        }
        double cost = plugin.getConfig().getDouble("war.religious-join-cost", 100);
        // v1.6.10 (flow-train audit NEW-1): the GUI confirms JOINWAR
        // in-panel (1.6.8) but the text leg executed on one run - the one
        // war commitment that slipped the V18 confirm set. It confirms
        // now, keyed on the exact command string, before any coin moves;
        // the GUI path is not double-gated (guiDispatch, as everywhere).
        if (!confirmText(player, "joinwar:" + String.join(" ", args).toLowerCase(),
                "Answer the Call to the Faithful: join " + belligerent.name() + "'s religious war against "
                        + target.name() + " (" + FactionManager.money(cost) + " from the treasury)")) {
            return;
        }
        if (!f.treasury().withdraw(cost)) { m().msg(player, "&cThe treasury cannot afford the " + FactionManager.money(cost) + " war-joining cost."); return; }
        // 1.6.19: the joining cost lands in the opposing faction's treasury.
        target.treasury().deposit(cost);
        m().msg(player, "War-joining cost " + FactionManager.money(cost) + " paid to " + target.name() + " treasury.");
        m().declareWar(f, target, player.getName(), java.util.Set.of("RELIGIOUS"), war.faithId, false);
        m().announce(belligerent, "&e" + f.name() + " answered the Call to the Faithful against " + target.name() + "!");
    }

    private static final List<String> SETTLEMENT_TERMS = List.of("TEMPLE_HANDOVER", "HOLY_SITE_CUSTODIANSHIP",
            "FORCED_FREEDOM", "FORCED_CONVERSION", "REPARATIONS", "PRISONER_RELEASE",
            // Phase 10 Job 4 (Blockades section B8.4, first door): lifts all the winner's
            // blockades in that war; may carry an indemnity. Applies to ANY war, not
            // religious wars only - blockades are not a religious instrument.
            "LIFT_BLOCKADE");

    /** Religious-war settlement. v1: terms are chosen by the winner's leader BEFORE peace (see SPEC). */
    private void settlement(Player player, String[] args) {
        if (needFaction(player)) return;
        Faction f = own(player);
        if (rank(player, f) != Rank.LEADER) { m().msg(player, "&cOnly the leader settles a religious war."); return; }
        // Find this faction's religious wars.
        List<Map.Entry<Faction, FactionManager.WarData>> mine = new ArrayList<>();
        for (Map.Entry<String, FactionManager.WarData> e : m().wars().entrySet()) {
            if (!e.getKey().contains(f.id().toString()) || !e.getValue().isReligious()) continue;
            String[] ids = e.getKey().split("\\|");
            Faction other = m().byId(UUID.fromString(ids[0].equals(f.id().toString()) ? ids[1] : ids[0]));
            if (other != null) mine.add(Map.entry(other, e.getValue()));
        }
        if (mine.isEmpty() && (args.length < 2 || !args[1].equalsIgnoreCase("LIFT_BLOCKADE"))) {
            m().msg(player, "&cYour faction is not in a religious war. (LIFT_BLOCKADE also settles territorial wars: /f settlement LIFT_BLOCKADE [amount])");
            return;
        }
        if (args.length < 2) {
            m().msg(player, "&eReligious-war settlement terms: &f" + String.join(", ", SETTLEMENT_TERMS));
            for (Map.Entry<Faction, FactionManager.WarData> e : mine) {
                FactionManager.WarData w = e.getValue();
                String key = FactionManager.pairKey(f.id(), e.getKey().id());
                double myScore = w.scoreFor(key, f.id());
                double theirScore = w.scoreFor(key, e.getKey().id());
                m().msg(player, "&7vs " + e.getKey().name() + " (" + m().faithHook().religionName(w.faithId)
                        + "): score " + FactionManager.money(myScore) + " - " + FactionManager.money(theirScore)
                        + (myScore > theirScore ? " &a(you are winning - /f settlement <term>)" : " &c(not winning)")
                        + (w.appliedTerms.isEmpty() ? "" : " &7applied: " + w.appliedTerms));
            }
            m().msg(player, "&7Terms must be applied BEFORE /f peace. REPARATIONS moves "
                    + FactionManager.money(plugin.getConfig().getDouble("war.faith-reparations", 500)) + " from the loser's treasury (via ArgutusFaith).");
            m().msg(player, "&7LIFT_BLOCKADE [amount] applies to ANY war you are winning (not just religious): it lifts all YOUR blockades in that war; the optional amount is the indemnity the loser pays your treasury.");
            for (Map.Entry<String, FactionManager.WarData> e : m().wars().entrySet()) {
                if (!e.getKey().contains(f.id().toString()) || e.getValue().isReligious()) continue;
                String[] ids = e.getKey().split("\\|");
                Faction other = m().byId(UUID.fromString(ids[0].equals(f.id().toString()) ? ids[1] : ids[0]));
                if (other == null) continue;
                double myS = e.getValue().scoreFor(e.getKey(), f.id());
                double theirS = e.getValue().scoreFor(e.getKey(), other.id());
                m().msg(player, "&7vs " + other.name() + " (territorial): score " + FactionManager.money(myS) + " - " + FactionManager.money(theirS)
                        + (myS > theirS ? " &a(winning - LIFT_BLOCKADE available)" : " &c(not winning)"));
            }
            return;
        }
        String term = args[1].toUpperCase();
        if (!SETTLEMENT_TERMS.contains(term)) { m().msg(player, "&cUnknown term. /f settlement lists the terms."); return; }
        // v1.6.5 (V18 residual): settlement terms confirm first, exactly as
        // the GUI's term clicks do - the key covers the full argument string,
        // so a LIFT_BLOCKADE indemnity amount is part of what is confirmed.
        if (!confirmText(player, "settlement:" + String.join(" ", args).toLowerCase(),
                "Impose settlement term " + term
                        + (term.equals("LIFT_BLOCKADE") && args.length >= 3 ? " with indemnity " + args[2] : ""))) {
            return;
        }
        if (term.equals("LIFT_BLOCKADE")) { liftBlockadeSettlement(player, f, args); return; }
        if (!m().faithHook().available()) { m().msg(player, "&cArgutusFaith is not present - settlements cannot be applied."); return; }
        for (Map.Entry<Faction, FactionManager.WarData> e : mine) {
            Faction loser = e.getKey();
            FactionManager.WarData w = e.getValue();
            String key = FactionManager.pairKey(f.id(), loser.id());
            double myScore = w.scoreFor(key, f.id());
            double theirScore = w.scoreFor(key, loser.id());
            if (myScore <= theirScore) continue; // not the winner of this war
            if (!com.argutus.factions.logic.ReligiousWarMath.canApplyTerm(w.appliedTerms, term)) {
                m().msg(player, "&c" + term + " cannot be applied to the war with " + loser.name()
                        + " (already applied, or mutually exclusive with an applied term).");
                return;
            }
            if (term.equals("FORCED_CONVERSION") && !com.argutus.factions.logic.ReligiousWarMath.overwhelming(
                    myScore, theirScore,
                    plugin.getConfig().getDouble("war.forced-conversion-score-ratio", 2.0),
                    plugin.getConfig().getDouble("war.forced-conversion-min-score", 50))) {
                m().msg(player, "&cFORCED_CONVERSION requires an overwhelming victory (score ratio "
                        + plugin.getConfig().getDouble("war.forced-conversion-score-ratio", 2.0) + "x, min score "
                        + FactionManager.money(plugin.getConfig().getDouble("war.forced-conversion-min-score", 50)) + ").");
                return;
            }
            String result = m().faithHook().applyReligiousSettlement(term, f.id(), loser.id(), w.faithId);
            w.addAppliedTerm(term);
            m().save();
            String line = "&eSettlement term &f" + term + "&e imposed by " + f.name() + " on " + loser.name()
                    + (result == null || result.isEmpty() ? "." : ": " + result);
            m().announce(f, line);
            m().announce(loser, line);
            return;
        }
        m().msg(player, "&cYou are not the winning side of any religious war - only the winner's leader imposes terms.");
    }


    /**
     * LIFT BLOCKADE (Phase 10 Job 4 - Blockades SPEC section B8.4, first door):
     * a settlement term for ANY war the leader's faction is winning. Lifts all
     * the WINNER's blockades in that war through Blockades' public surface
     * (hook contract in hook/BlockadesHook); an optional indemnity
     * (/f settlement LIFT_BLOCKADE [amount]) moves loser-treasury -> winner-
     * treasury as the term's price. Chosen BEFORE peace, like every term.
     */
    private void liftBlockadeSettlement(Player player, Faction f, String[] args) {
        if (!m().blockadesHook().present()) {
            m().msg(player, "&cArgutusBlockades is not present - there are no blockades to lift.");
            return;
        }
        Double requested = null;
        if (args.length >= 3) {
            try { requested = Double.parseDouble(args[2]); }
            catch (NumberFormatException e) { m().msg(player, "&cIndemnity must be a number: /f settlement LIFT_BLOCKADE [amount]"); return; }
        }
        double indemnity = com.argutus.factions.logic.SettlementMath.resolveIndemnity(requested,
                plugin.getConfig().getDouble("war.lift-blockade-default-indemnity", 0));
        for (Map.Entry<String, FactionManager.WarData> e : m().wars().entrySet()) {
            if (!e.getKey().contains(f.id().toString())) continue;
            FactionManager.WarData w = e.getValue();
            String[] ids = e.getKey().split("\\|");
            Faction loser = m().byId(UUID.fromString(ids[0].equals(f.id().toString()) ? ids[1] : ids[0]));
            if (loser == null) continue;
            double myScore = w.scoreFor(e.getKey(), f.id());
            double theirScore = w.scoreFor(e.getKey(), loser.id());
            if (myScore <= theirScore) continue; // winner only
            if (!com.argutus.factions.logic.ReligiousWarMath.canApplyTerm(w.appliedTerms, "LIFT_BLOCKADE")) {
                m().msg(player, "&cLIFT_BLOCKADE was already applied to the war with " + loser.name() + ".");
                return;
            }
            if (indemnity > 0 && !loser.treasury().canAfford(indemnity)) {
                m().msg(player, "&c" + loser.name() + "'s treasury cannot pay the " + FactionManager.money(indemnity)
                        + " indemnity - the term is NOT applied. Lower the amount or settle without one.");
                return;
            }
            String warId = com.argutus.factions.logic.SettlementMath.warId(e.getKey());
            int lifted = m().blockadesHook().liftBlockadesForWar(warId, f.id(), indemnity);
            if (indemnity > 0) {
                loser.treasury().withdraw(indemnity);
                f.treasury().deposit(indemnity);
            }
            w.addAppliedTerm("LIFT_BLOCKADE");
            m().save();
            String liftLine = lifted >= 0
                    ? lifted + " blockade(s) lifted immediately through ArgutusBlockades."
                    : "lift ordered through the settlement record (Blockades lift-by-war API not exposed in this build - the blockades stand down under Blockades' own war-end closure when peace lands; see the Factions-Blockades hook contract).";
            String line = "&eSettlement term &fLIFT_BLOCKADE&e imposed by " + f.name() + " on " + loser.name()
                    + ": " + liftLine
                    + (indemnity > 0 ? " Indemnity: " + FactionManager.money(indemnity) + " paid by " + loser.name() + " to " + f.name() + "." : " No indemnity.");
            com.argutus.factions.hook.FactionEvents.emit(plugin, "lift_blockade", f, player.getName(),
                    "war=" + warId + " loser=" + loser.name() + " indemnity=" + indemnity + " lifted=" + lifted);
            plugin.getLogger().info("GAZETTE|lift_blockade|" + f.name() + "|" + loser.name() + "|war=" + warId + "|indemnity=" + indemnity + "|lifted=" + lifted);
            m().announce(f, line);
            m().announce(loser, line);
            return;
        }
        m().msg(player, "&cYou are not the winning side of any war - only the winner's leader imposes LIFT_BLOCKADE.");
    }

    private void vote(Player player, String[] args) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        Vote v = m().activeVoteFor(f);
        if (v == null) {
            m().msg(player, "&7No active vote.");
            return;
        }
        if (args.length < 2 || !(args[1].equalsIgnoreCase("yes") || args[1].equalsIgnoreCase("no"))) {
            m().msg(player, "Active vote: " + v.description() + " (" + v.yesCount() + " yes / "
                    + v.noCount() + " no) - /f vote yes|no");
            // Republic: the voter list is public in the faction.
            if ("republic".equals(f.governmentId()) && !v.ballots().isEmpty()) {
                StringBuilder voters = new StringBuilder();
                for (Map.Entry<UUID, Boolean> b : v.ballots().entrySet()) {
                    if (voters.length() > 0) {
                        voters.append(", ");
                    }
                    voters.append(FactionManager.nameOf(b.getKey())).append("=").append(b.getValue() ? "yes" : "no");
                }
                m().msg(player, "&7Ballots: " + voters);
            }
            return;
        }
        if (!v.canVote(player.getUniqueId())) {
            m().msg(player, "&cThis vote is restricted (council/board/clergy) - you are not an eligible voter.");
            return;
        }
        v.ballots().put(player.getUniqueId(), args[1].equalsIgnoreCase("yes"));
        m().save();
        m().msg(player, "Vote recorded: " + args[1].toLowerCase() + ".");
        int eligibleCount = v.eligibleVoters().isEmpty() ? f.memberCount() : v.eligibleVoters().size();
        if (v.allVoted(eligibleCount)) {
            m().resolveVote(v);
        }
    }

    private void elect(Player player, String[] args) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        if (!"republic".equals(f.governmentId())) {
            m().msg(player, "&cElections are a Republic thing.");
            return;
        }
        if (args.length < 2) {
            m().msg(player, "&cUsage: /f elect <player>");
            return;
        }
        OfflinePlayer candidate = Bukkit.getOfflinePlayer(args[1]);
        if (!f.members().containsKey(candidate.getUniqueId())) {
            m().msg(player, "&cThe candidate must be a faction member.");
            return;
        }
        if (m().activeVoteFor(f) != null) {
            m().msg(player, "&cA vote is already running.");
            return;
        }
        GovernmentModule gov = m().govOf(f);
        long window = gov instanceof RepublicModule republic
                ? republic.voteWindowHours() * 60L * 60 * 1000 : 24L * 60 * 60 * 1000;
        m().startVote(f, Vote.Type.ELECTION, player.getUniqueId(), candidate.getUniqueId().toString(),
                "Elect " + args[1] + " as President", window);
    }

    private void challenge(Player player, String[] args) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        if (!"warband".equals(f.governmentId())) {
            m().msg(player, "&cLeadership duels are a Warband thing.");
            return;
        }
        if (args.length >= 2 && args[1].equalsIgnoreCase("accept")) {
            if (rank(player, f) != Rank.LEADER) {
                m().msg(player, "&cOnly the Warlord accepts a challenge.");
                return;
            }
            Challenge c = challenges.get(player.getUniqueId());
            if (c == null || c.expires() < System.currentTimeMillis()) {
                m().msg(player, "&cNo pending challenge.");
                return;
            }
            Player challenger = Bukkit.getPlayer(c.challenger());
            if (challenger == null) {
                m().msg(player, "&cThe challenger is offline.");
                return;
            }
            Faction hereP = m().claimOwnerAt(player.getLocation());
            Faction hereC = m().claimOwnerAt(challenger.getLocation());
            if (hereP == null || !hereP.id().equals(f.id()) || hereC == null || !hereC.id().equals(f.id())) {
                m().msg(player, "&cBoth fighters must stand in faction land for the duel.");
                return;
            }
            challenges.remove(player.getUniqueId());
            FactionManager.Duel duel = new FactionManager.Duel(c.challenger(), player.getUniqueId(),
                    f.id(), System.currentTimeMillis() + 10 * 60 * 1000);
            m().duels().put(c.challenger(), duel);
            m().duels().put(player.getUniqueId(), duel);
            m().announce(f, "&cLEADERSHIP DUEL: " + challenger.getName() + " vs " + player.getName()
                    + "! Winner leads the warband.");
            return;
        }
        if (rank(player, f) == Rank.LEADER) {
            m().msg(player, "&cYou ARE the Warlord.");
            return;
        }
        challenges.put(f.leader(), new Challenge(player.getUniqueId(),
                System.currentTimeMillis() + 5 * 60 * 1000));
        Player warlord = Bukkit.getPlayer(f.leader());
        if (warlord != null) {
            m().msg(warlord, "&c" + player.getName() + " challenges your leadership! Stand in faction land and /f challenge accept (5 min).");
        }
        m().msg(player, "Challenge issued to the Warlord.");
    }

    private void crown(Player player) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        if (!"monarchy".equals(f.governmentId())) {
            m().msg(player, "&cCrowns are a Monarchy thing.");
            return;
        }
        if (!rank(player, f).atLeast(Rank.OFFICER)) {
            m().msg(player, "&cOnly an officer can take the crown in a Regency.");
            return;
        }
        if (!m().isRegency(f)) {
            m().msg(player, "&cNo Regency - your ruler is not long-absent.");
            return;
        }
        GovernmentModule gov = m().govOf(f);
        double cost = gov instanceof MonarchyModule monarchy ? monarchy.crownCost() : 1000;
        if (!m().withdraw(player.getUniqueId(), cost)) {
            m().msg(player, "&cYou cannot afford the " + FactionManager.money(cost) + " crowning.");
            return;
        }
        // 1.6.19: the crowning price is paid into the royal treasury.
        f.treasury().deposit(cost);
        m().setLeader(f, player.getUniqueId());
        m().announce(f, "&e" + player.getName() + " has taken the crown. The Regency is over. ("
                + FactionManager.money(cost) + " paid into the royal treasury.)");
    }

    // ================= Phase 2/3/4 commands =================

    private void doctrine(Player player, String[] args) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        if (args.length < 2) {
            m().msg(player, "Doctrine: " + com.argutus.factions.model.Doctrine.fromId(f.doctrineId()).display()
                    + ". Options: none, militarist, mercantile, agrarian, industrial, scholarly, ascetic"
                    + " (change: " + FactionManager.money(plugin.getConfig().getDouble("doctrines.change-cost", 250))
                    + ", 7d cooldown).");
            for (com.argutus.factions.model.Doctrine d : com.argutus.factions.model.Doctrine.values()) {
                if (d != com.argutus.factions.model.Doctrine.NONE) {
                    player.sendMessage(FactionManager.color("&e" + d.display() + " &7- "
                            + String.join(" ", d.menuLines())));
                }
            }
            return;
        }
        com.argutus.factions.model.Doctrine wanted = com.argutus.factions.model.Doctrine.fromId(args[1]);
        if (wanted.name().equalsIgnoreCase(args[1]) == false && !"none".equalsIgnoreCase(args[1])) {
            // fromId falls back to NONE on garbage; only accept real ids.
            boolean real = false;
            for (com.argutus.factions.model.Doctrine d : com.argutus.factions.model.Doctrine.values()) {
                if (d.id().equalsIgnoreCase(args[1])) {
                    real = true;
                }
            }
            if (!real) {
                m().msg(player, "&cUnknown doctrine: " + args[1]);
                return;
            }
        }
        if (rank(player, f) != Rank.LEADER) {
            m().msg(player, "&cOnly the leader sets the doctrine.");
            return;
        }
        if (wanted.id().equals(f.doctrineId())) {
            m().msg(player, "&cThat is already your doctrine.");
            return;
        }
        GovernmentModule gov = m().govOf(f);
        if (wanted == com.argutus.factions.model.Doctrine.ASCETIC && gov != null) {
            double floorForCheck = gov.taxMode() == GovernmentModule.DecisionMode.FIXED
                    ? gov.defaultTaxRate() : gov.minTaxRate();
            if (!com.argutus.factions.logic.DoctrineEffects.asceticAllowed(gov.id(), floorForCheck, gov.defaultTaxRate())) {
                m().msg(player, "&cAscetic is unavailable: your government's tax is fixed/floored above the 12% cap.");
                return;
            }
        }
        long now = System.currentTimeMillis();
        // The creation pick is free (PickMenu sets it directly); every /f doctrine change costs.
        if (now < f.doctrineCooldownUntil()) {
            m().msg(player, "&cDoctrine change is on cooldown.");
            return;
        }
        if (!confirmText(player, "doctrine:" + wanted.id(), "Change doctrine to " + wanted.display())) {
            return;
        }
        double cost = plugin.getConfig().getDouble("doctrines.change-cost", 250);
        if (!f.treasury().withdraw(cost)) {
            m().msg(player, "&cTreasury cannot afford the " + FactionManager.money(cost) + " doctrine change.");
            return;
        }
        f.creditRealmFund(cost); // 1.6.19: doctrine fee endows the realm fund
        f.setDoctrineId(wanted.id());
        f.setDoctrineCooldownUntil(now + plugin.getConfig().getLong("doctrines.change-cooldown-days", 7) * 24L * 60 * 60 * 1000);
        m().save();
        m().announce(f, "&eDoctrine set to " + wanted.display() + ". (Fee " + FactionManager.money(cost)
                + " to the realm public-works fund.)");
    }

    private void coup(Player player, String[] args) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        com.argutus.factions.model.Coup active = plugin.politics().activeCoupFor(f);
        if (args.length < 2) {
            if (active == null) {
                m().msg(player, "&7No active plot. Start one: /f coup palace (officers), /f revolt (any member), "
                        + "/f coup noconfidence (Junta officers). Bond: "
                        + FactionManager.money(plugin.getConfig().getDouble("coups.bond", 250)) + ".");
            } else {
                m().msg(player, "&5Active plot (" + active.route().name() + ", " + active.state().name()
                        + "): " + active.supporters().size() + " secret signatures. /f coup sign to sign.");
            }
            return;
        }
        // v1.6.4 (V18): coup starts and the destructive revolt responses
        // (stepdown / refuse) confirm first, as in the GUI; sign and vote do not.
        switch (args[1].toLowerCase()) {
            case "palace", "noconfidence", "stepdown", "refuse" -> {
                if (!confirmText(player, "coup:" + args[1].toLowerCase(),
                        "coup " + args[1].toLowerCase() + " against " + f.name() + "'s leadership")) {
                    return;
                }
            }
            default -> {
            }
        }
        String error = switch (args[1].toLowerCase()) {
            case "palace" -> plugin.politics().startCoup(player, f, com.argutus.factions.model.Coup.Route.PALACE);
            case "noconfidence" -> plugin.politics().startCoup(player, f, com.argutus.factions.model.Coup.Route.JUNTA_NOCONFIDENCE);
            case "sign" -> plugin.politics().signCoup(player, f);
            case "stepdown", "vote", "refuse" -> plugin.politics().respondToRevolt(player, f, args[1]);
            default -> "&cUsage: /f coup [palace|noconfidence|sign|stepdown|vote|refuse]";
        };
        if (error != null) {
            m().msg(player, error.startsWith("&") ? error : "&c" + error);
        }
    }

    private void revolt(Player player) {
        if (needFaction(player)) {
            return;
        }
        if (!confirmText(player, "revolt", "Start a popular revolt")) {
            return;
        }
        String error = plugin.politics().startCoup(player, own(player),
                com.argutus.factions.model.Coup.Route.POPULAR);
        if (error != null) {
            m().msg(player, "&c" + error);
        }
    }

    private void exilePardon(Player player, String[] args, boolean exile) {
        if (needFaction(player)) {
            return;
        }
        if (args.length < 2) {
            m().msg(player, "&cUsage: /f " + (exile ? "exile" : "pardon") + " <player>");
            return;
        }
        // Exile confirms (the GUI confirms it too); pardon does not - neither leg does.
        if (exile && !confirmText(player, "exile:" + args[1].toLowerCase(),
                "Exile the marked traitor " + args[1] + " (14-day no-rejoin)")) {
            return;
        }
        String error = plugin.politics().exileOrPardon(player, own(player), args[1], exile);
        if (error != null) {
            m().msg(player, "&c" + error);
        }
    }

    private void spy(Player player, String[] args) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        if (args.length < 2) {
            m().msg(player, "&e/f spy <recon|map|steal|sabotage|incite|decapitate> <faction> &7- paid covert actions (officers).");
            m().msg(player, "&e/f spy plant <player> &7- flag one of your members as a plant. &e/f spy report &7- a planted agent files intel.");
            for (com.argutus.factions.model.SpyAction action : com.argutus.factions.model.SpyAction.values()) {
                double cost = plugin.getConfig().getDouble("espionage.cost-" + action.id(), action.baseCost());
                m().msg(player, "&7 - " + action.display() + ": " + FactionManager.money(cost)
                        + ", base " + Math.round(action.baseChance() * 100) + "% success, 24h cooldown per target.");
            }
            return;
        }
        if (args[1].equalsIgnoreCase("plant")) {
            if (args.length < 3) {
                m().msg(player, "&cUsage: /f spy plant <player>");
                return;
            }
            String error = plugin.politics().plantInfiltrator(player, f, args[2]);
            if (error != null) {
                m().msg(player, "&c" + error);
            }
            return;
        }
        if (args[1].equalsIgnoreCase("report")) {
            String error = plugin.politics().fileReport(player);
            if (error != null) {
                m().msg(player, "&c" + error);
            }
            return;
        }
        com.argutus.factions.model.SpyAction action = com.argutus.factions.model.SpyAction.fromId(args[1]);
        if (action == null || args.length < 3) {
            m().msg(player, "&cUsage: /f spy <recon|map|steal|sabotage|incite|decapitate> <faction>");
            return;
        }
        Faction target = m().byName(args[2]);
        if (target == null) {
            m().msg(player, "&cFaction not found: " + args[2]);
            return;
        }
        if (!confirmText(player, "spy:" + action.id() + ":" + target.id(),
                action.display() + " on " + target.name())) {
            return;
        }
        String error = plugin.politics().runSpyMission(player, f, action, target);
        if (error != null) {
            m().msg(player, "&c" + error);
        }
    }

    private void watch(Player player, String[] args) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        if (args.length < 2) {
            m().msg(player, "Watch: " + (plugin.politics().watchActive(f) ? "ON" : "OFF")
                    + " (funded: " + f.watchEnabled() + "). Costs "
                    + FactionManager.money(plugin.getConfig().getDouble("espionage.watch-daily-cost", 25))
                    + "/day, +" + plugin.getConfig().getInt("espionage.watch-defence", 20)
                    + " espionage defence, can identify attackers. /f watch on|off");
            return;
        }
        if (!rank(player, f).atLeast(Rank.OFFICER)) {
            m().msg(player, "&cOfficers and above run the Watch.");
            return;
        }
        boolean on = args[1].equalsIgnoreCase("on");
        f.setWatchEnabled(on);
        m().save();
        m().announce(f, "The Watch is " + (on ? "FUNDED (25/day from the treasury, wages to the realm public-works fund)." : "stood down."));
    }

    private void composition(Player player) {
        Faction f = own(player);
        if (f == null) {
            m().msg(player, "&7You are factionless. The citizenship baseline: no land security (anyone can raid your base), "
                    + "+10 points AuctionHouse fees and -5% market sell prices where hooks allow, no +5% organised-labour bonus, "
                    + "world-spawn respawn costs " + FactionManager.money(plugin.getConfig().getDouble("respawn.factionless-fee", 50))
                    + ", and the entire political layer (coups, espionage, dividends) is closed to you.");
            return;
        }
        com.argutus.factions.model.CompositionStatus status = m().compositionOf(f);
        m().msg(player, "Composition: " + status.display()
                + (f.compositionRace() != null ? " - state race " + f.compositionRace()
                + " at " + Math.round(f.compositionShare() * 100) + "%" : "")
                + ", " + f.compositionDistinctRaces() + " races present (weekly calculation).");
        switch (status) {
            case ETHNOSTATE -> m().msg(player, "&7FULL homeland synergy for the state race, cohesion +15 vs coups, "
                    + "upkeep -10%, tax collection +10%. Honorary citizens: no synergy, +5 tax points, no Officer rank. "
                    + "Kinship lock: no alliances with other races' ethnostates.");
            case DOMINANT -> m().msg(player, "&7HALF homeland synergy for the state race, cohesion +5 vs coups.");
            case MELTING_POT -> m().msg(player, "&7HALF homeland synergy for EVERY member, diversity dividend on jobs, "
                    + "open recruitment - but coups are easier against you (-10) and the treasury keeps only 90% of the levy.");
            default -> m().msg(player, "&7No composition effects at this size/mix. 4+ members to count; "
                    + "90%+ one race = Ethnostate, 75-89% = Dominant, 4+ races none above 40% = Melting Pot.");
        }
        double band = plugin.getConfig().getDouble("composition.near-line-band", 0.10);
        if (com.argutus.factions.logic.CompositionMath.nearLine(status, f.compositionShare(), band)) {
            m().msg(player, "&eNear the line: a few departures \u2014 or a single cure \u2014 could end your "
                    + status.display() + ".");
        }
        if (f.vampireWelcome()) {
            m().msg(player, "&dPolicy: vampires of any race are welcome here.");
        }
        if (f.werewolfWelcome()) {
            m().msg(player, "&dPolicy: werewolves of any race are welcome here.");
        }
        if (m().isCursed(f)) {
            m().msg(player, "&5Your Theocracy is CURSED: Strength at the Cursed Altar, +25% vs living mobs, "
                    + "fire-resistant rebirth - and holy ground burns you.");
        }
    }

    /**
     * Faction policies (v1.4.1; werewolf parity v1.6.15). vampirewelcome -
     * vampires of any race are welcome here; werewolfwelcome - werewolves of
     * any race are welcome here. The two policies are independent booleans
     * with identical shape and defaults. Leader only.
     */
    private void policy(Player player, String[] args) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        boolean vampire = args.length >= 2 && args[1].equalsIgnoreCase("vampirewelcome");
        boolean werewolf = args.length >= 2 && args[1].equalsIgnoreCase("werewolfwelcome");
        if (!vampire && !werewolf) {
            m().msg(player, "&cUsage: /f policy vampirewelcome|werewolfwelcome <on|off> - vampirewelcome currently "
                    + (f.vampireWelcome() ? "ON" : "OFF") + ", werewolfwelcome currently "
                    + (f.werewolfWelcome() ? "ON" : "OFF") + ".");
            return;
        }
        String key = vampire ? "vampirewelcome" : "werewolfwelcome";
        boolean current = vampire ? f.vampireWelcome() : f.werewolfWelcome();
        if (rank(player, f) != Rank.LEADER) {
            m().msg(player, "&cOnly the leader sets faction policy.");
            return;
        }
        if (args.length < 3 || !(args[2].equalsIgnoreCase("on") || args[2].equalsIgnoreCase("off"))) {
            m().msg(player, "&cUsage: /f policy " + key + " <on|off> - currently "
                    + (current ? "ON" : "OFF") + ".");
            return;
        }
        boolean on = args[2].equalsIgnoreCase("on");
        if (vampire) {
            f.setVampireWelcome(on);
        } else {
            f.setWerewolfWelcome(on);
        }
        m().save();
        if (vampire) {
            m().msg(player, "&dVampire policy: vampires of any race are "
                    + (on ? "WELCOME here (vampirewelcome ON)." : "no longer welcome here (vampirewelcome OFF)."));
        } else {
            m().msg(player, "&dWerewolf policy: werewolves of any race are "
                    + (on ? "WELCOME here (werewolfwelcome ON)." : "no longer welcome here (werewolfwelcome OFF)."));
        }
    }

    private void rite(Player player) {
        if (needFaction(player)) {
            return;
        }
        if (!confirmText(player, "rite", "Begin the Desecration Rite")) {
            return;
        }
        String error = plugin.politics().beginDesecrationRite(player, own(player));
        if (error != null) {
            m().msg(player, "&c" + error);
        }
    }

    private void deputy(Player player, String[] args) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        if (!"fascist".equals(f.governmentId())) {
            m().msg(player, "&cDeputies are a Fascist Regime mechanism.");
            return;
        }
        if (rank(player, f) != Rank.LEADER) {
            m().msg(player, "&cOnly the Supreme Leader appoints the Deputy.");
            return;
        }
        if (args.length < 2) {
            m().msg(player, "Deputy: " + (f.deputy() == null ? "none" : FactionManager.nameOf(f.deputy()))
                    + ". /f deputy <player>");
            return;
        }
        OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
        if (!f.members().containsKey(target.getUniqueId())) {
            m().msg(player, "&cThe Deputy must be a faction member.");
            return;
        }
        f.setDeputy(target.getUniqueId());
        m().save();
        m().announce(f, args[1] + " is appointed Deputy - they succeed instantly if the Leader vanishes.");
    }

    private void board(Player player) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        if (!"oligarchy".equals(f.governmentId())) {
            m().msg(player, "&cBoards are a Merchant Oligarchy mechanism.");
            return;
        }
        m().msg(player, "The Board (richest by lifetime contributions; the Chairman breaks ties):");
        for (UUID member : m().boardOf(f)) {
            Faction.MemberData data = f.members().get(member);
            m().msg(player, "&7 - " + FactionManager.nameOf(member) + ": "
                    + FactionManager.money(data == null ? 0 : data.lifetimeContribution) + " contributed");
        }
    }

    private void council(Player player) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        if (!"technocracy".equals(f.governmentId())) {
            m().msg(player, "&cCouncils are a Technocracy mechanism.");
            return;
        }
        if (f.council().isEmpty()) {
            m().msg(player, "&7No Council yet - it is recalculated at each weekly tax collection from ArgutusCore Skills levels.");
            return;
        }
        m().msg(player, "The Council (highest total Skills levels; the first is Director):");
        for (UUID member : f.council()) {
            int level = m().skillsHook().totalLevel(member);
            m().msg(player, "&7 - " + FactionManager.nameOf(member) + ": total level " + (level < 0 ? "?" : level));
        }
    }

    private void secede(Player player, String[] args) {
        if (needFaction(player)) {
            return;
        }
        if (args.length < 2) {
            m().msg(player, "&cUsage: /f secede <new faction name>");
            return;
        }
        String error = plugin.politics().secede(player, own(player), args[1]);
        if (error != null) {
            m().msg(player, "&c" + error);
        }
    }

    private void civilwar(Player player, String[] args) {
        if (needFaction(player)) {
            return;
        }
        if (args.length < 2) {
            m().msg(player, "&cUsage: /f civilwar amnesty|exile|survive (losing leader, during settlement)");
            return;
        }
        if (List.of("amnesty", "exile", "survive").contains(args[1].toLowerCase())
                && !confirmText(player, "civilwar:" + args[1].toLowerCase(),
                        "Civil war settlement: " + args[1].toLowerCase())) {
            return;
        }
        String error = plugin.politics().settleCivilWar(player, own(player), args[1]);
        if (error != null) {
            m().msg(player, "&c" + error);
        }
    }

    private void overclaim(Player player) {
        if (needFaction(player)) {
            return;
        }
        if (!confirmText(player, "overclaim", "Overclaim the enemy border chunk you stand on")) {
            return;
        }
        String error = plugin.politics().overclaim(player, own(player));
        if (error != null) {
            m().msg(player, "&c" + error);
        }
    }

    // ---------------- Phase 9: military ----------------
    private void military(Player player, String[] args) {
        if (needFaction(player)) return;
        Faction f = own(player);
        var rt = m().militaryRuntime();
        if (args.length < 2) { militaryInfo(player, f); return; }
        switch (args[1].toLowerCase()) {
            case "enlist" -> err(player, rt.enlist(f, player.getUniqueId()));
            case "discharge" -> err(player, rt.discharge(f, player.getUniqueId(), false));
            case "recall" -> err(player, rt.recallReserve(f, player.getUniqueId()));
            case "answer" -> err(player, rt.answerMuster(f, player.getUniqueId()));
            case "train" -> err(player, rt.train(f, player.getUniqueId(), player.getUniqueId()));
            case "muster" -> err(player, rt.muster(f, player.getUniqueId(), args.length > 2 ? String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length)) : ""));
            case "commend", "approve", "demote" -> {
                if (args.length < 3) { m().msg(player, "&cUsage: /f military " + args[1] + " <player>"); return; }
                OfflinePlayer t = Bukkit.getOfflinePlayer(args[2]);
                if (args[1].equalsIgnoreCase("commend")) err(player, rt.commend(f, player.getUniqueId(), t.getUniqueId()));
                else if (args[1].equalsIgnoreCase("approve")) err(player, rt.approvePromotion(f, player.getUniqueId(), t.getUniqueId()));
                else err(player, rt.demote(f, player.getUniqueId(), t.getUniqueId(), args.length > 3 ? String.join(" ", java.util.Arrays.copyOfRange(args, 3, args.length)) : "Demoted for cause"));
            }
            case "post" -> {
                if (args.length < 4) { m().msg(player, "&cUsage: /f military post garrison <world:x:z> | patrol <route>"); return; }
                String kind = args[2].equalsIgnoreCase("garrison") ? "GARRISON" : "PATROL";
                // v1.6.7 (FA-NEW-1): a patrol route is free text - the GUI
                // PATROL anvil hands the handler the whole typed route as
                // one string, so text joins args[3..] the same way muster
                // joins its rally point and dispatch its commander. The
                // pre-fix read took args[3] alone and silently cut a route
                // like "north road" to "north". A garrison target stays
                // the single positional token: it is a claim key
                // (world:x:z), single-token by construction.
                String target = kind.equals("GARRISON") ? args[3]
                        : String.join(" ", java.util.Arrays.copyOfRange(args, 3, args.length));
                err(player, rt.post(f, player.getUniqueId(), player.getUniqueId(), kind, target));
            }
            case "unpost" -> err(player, rt.post(f, player.getUniqueId(), player.getUniqueId(), "", ""));
            case "dispatch" -> {
                if (args.length < 5) { m().msg(player, "&cUsage: /f military dispatch <DEFEND|PATROL|RAID|ESCORT|GARRISON_RELIEF> <WEAPONS_FREE|SOLDIERS_ONLY|CAPTURE_PREFERRED> <target> [citizen commander]"); return; }
                try {
                    var order = com.argutus.factions.logic.MusterMath.OrderType.valueOf(args[2].toUpperCase());
                    var roe = com.argutus.factions.logic.MusterMath.Roe.valueOf(args[3].toUpperCase());
                    // v1.6.5 (V18 residual): text dispatch confirms first,
                    // exactly as the GUI wizard's final step does.
                    // v1.6.6 (PD-4): the commander joins every remaining
                    // token, mirroring muster's rally join - the GUI anvils
                    // hand the wizard whole strings, so text must not cut a
                    // multi-word commander to its first token and silently
                    // drop the rest. The target stays the single positional
                    // token of the wizard's field order (order, ROE, target,
                    // commander), and the confirm line below prints the
                    // parse before anything is recorded.
                    String commander = args.length > 5
                            ? String.join(" ", java.util.Arrays.copyOfRange(args, 5, args.length)) : "";
                    if (!confirmText(player, "military:dispatch:" + String.join(" ", args).toLowerCase(),
                            "Dispatch " + order + " (ROE " + roe + ") to " + args[4]
                                    + (!commander.isEmpty() ? " under commander " + commander : ""))) {
                        return;
                    }
                    java.util.List<String> members = new ArrayList<>();
                    for (var s : f.military().soldiers().values()) if (s.status() == com.argutus.factions.model.Soldier.Status.ACTIVE) members.add(s.player().toString());
                    err(player, rt.dispatch(f, player.getUniqueId(), player.getName(), order, roe, args[4],
                            commander, members, f.leader().equals(player.getUniqueId()),
                            m().soldier(f, player.getUniqueId()) != null && com.argutus.factions.logic.MilitaryMath.isOfficer(m().soldier(f, player.getUniqueId()).rank())));
                } catch (IllegalArgumentException e) { m().msg(player, "&cUnknown order or ROE."); }
            }
            case "parties" -> {
                if (f.military().parties().isEmpty()) { m().msg(player, "&7No war parties."); return; }
                for (var p : f.military().parties()) m().msg(player, "&e" + p.order() + " &7-> &f" + p.target() + " &7ROE " + p.roe() + ", " + p.members().size() + " soldiers, ordered by " + p.issuerName() + " [" + p.status() + "]");
            }
            case "reports" -> {
                if (f.military().reports().isEmpty()) { m().msg(player, "&7No after-action reports."); return; }
                for (String r : f.military().reports()) m().msg(player, "&7AAR: &f" + r);
            }
            case "approach" -> {
                if (args.length < 3) { m().msg(player, "&cUsage: /f military approach join|loyal|aside"); return; }
                String c = switch (args[2].toLowerCase()) { case "join" -> "JOIN"; case "loyal" -> "LOYAL"; case "aside" -> "ASIDE"; default -> ""; };
                if (c.isEmpty()) { m().msg(player, "&cChoices: join, loyal, aside."); return; }
                err(player, rt.answerApproach(f, player.getUniqueId(), c));
                if (f.military().approachChoices().getOrDefault(player.getUniqueId(), "").equals(c)) m().msg(player, "&5Answer recorded in secret.");
            }
            case "reserves" -> {
                for (var s : f.military().soldiers().values()) if (s.status() == com.argutus.factions.model.Soldier.Status.RESERVE)
                    m().msg(player, "&eReserve: &f" + FactionManager.nameOf(s.player()) + " &7(" + com.argutus.factions.logic.MilitaryMath.rankName(f.governmentId(), s.rank()) + ") - /f military recall in war");
            }
            default -> militaryInfo(player, f);
        }
    }
    private void err(Player player, String error) { if (error != null) m().msg(player, "&c" + error); else m().msg(player, "&aDone."); }
    private void militaryInfo(Player player, Faction f) {
        var rt = m().militaryRuntime();
        var s = m().soldier(f, player.getUniqueId());
        m().msg(player, "&6=== Military - " + f.name() + " ===");
        m().msg(player, "&ePrestige: &f" + f.military().prestige() + " (" + com.argutus.factions.logic.PrestigeMath.rating(f.military().prestige()) + ") &7| Standing: &f" + f.military().activeSoldiers() + "/" + com.argutus.factions.logic.MilitaryMath.standingCap(Math.max(1, f.memberCount()), f.governmentId()));
        m().msg(player, "&ePayroll: &f" + (f.military().lastPayrollMet() ? "MET" : "&cUNMET") + " &7last total " + FactionManager.money(f.military().lastPayrollTotal()) + " - soldiers can see this on purpose.");
        m().msg(player, "&eCrisis: &f" + f.military().crisisKind() + (f.military().crisisPath().isEmpty() ? "" : " &7- " + f.military().crisisPath()));
        if (s == null) { m().msg(player, "&7You are not enlisted. /f military enlist"); return; }
        double score = rt.score(f, s);
        var next = com.argutus.factions.MilitaryRuntime.next(s.rank());
        m().msg(player, "&eYou: &f" + com.argutus.factions.logic.MilitaryMath.rankName(f.governmentId(), s.rank()) + " &7[" + s.status() + "] score " + Math.round(score)
                + (next == null ? " (top of ladder)" : " / " + Math.round(com.argutus.factions.logic.MilitaryMath.promotionThreshold(s.rank(), f.governmentId())) + " for " + next));
        m().msg(player, "&7Service " + s.serviceDays() + "d | musters " + s.mustersAnswered() + "/" + s.mustersCalled() + " | battles " + s.battles() + " | defense " + s.defenseEvents() + " | training " + s.trainingCycles() + " | commendations " + s.commendations());
        m().msg(player, "&7Arrears owed to you: &f" + FactionManager.money(s.arrears()) + (s.postingKind().isEmpty() ? "" : " &7| Posting: " + s.postingKind() + " " + s.postingTarget()));
        if (s.promotionApprovalPending()) m().msg(player, "&ePromotion past Captain awaits the LEADER's approval (/f military approve).");
        if (s.musterAlertPending()) m().msg(player, "&cMUSTER OPEN - rally " + f.military().rallyPoint() + " - /f military answer");
        for (String claim : f.claims()) { int def = rt.expectedDefenders(f, claim); if (def > 0) m().msg(player, "&7Expected defenders at " + claim + ": &f" + def + " (real postings)"); }
    }
    private void mercenary(Player player) {
        if (m().npcsHook().openMercenaryBoard(player)) return;
        m().msg(player, "&7The mercenary board is unavailable - ArgutusNPCs (or its board) is not present on this server yet.");
    }


    // ---------- Phase 10: traditions (text parity for the Traditions panel) ----------
    private void tradition(Player player, String[] args) {
        if (needFaction(player)) return;
        Faction f = own(player);
        String sub = args.length >= 2 ? args[1].toLowerCase() : "list";
        var TM = com.argutus.factions.logic.TraditionMath.class;
        switch (sub) {
            case "list" -> {
                int pop = m().traditionPopulation(f);
                m().msg(player, "&6=== Traditions of " + f.name() + " &7- " + f.traditions().size() + "/" + m().traditionSlots(f)
                        + " slots (" + com.argutus.factions.logic.TraditionMath.tierName(pop) + " tier: " + f.memberCount()
                        + " players + " + (pop - f.memberCount()) + " citizens = " + pop + ") &6===");
                for (var slot : f.traditions()) {
                    var t = com.argutus.factions.logic.TraditionMath.Trad.byId(slot.traditionId());
                    m().msg(player, "&eSlot " + slot.slot() + ": &f" + (t != null ? t.display : slot.traditionId())
                            + " &7(via " + slot.via() + ") - " + (t != null ? com.argutus.factions.logic.TraditionMath.effectSummary(t) : ""));
                }
                if (!f.traditionAvailable().isEmpty()) {
                    m().msg(player, "&6Available to take: &f" + String.join(", ", f.traditionAvailable().keySet()) + " &7- /f tradition take <id>");
                }
                m().msg(player, "&7Visibility: &f" + f.traditionsVisibility() + " &7| Decision rule: &f"
                        + com.argutus.factions.logic.TraditionMath.decisionRule(f.governmentId())
                        + " &7| Legacy slot: &f" + (f.legacySlotEarned() ? "earned" : "not yet earned"));
            }
            case "info" -> {
                if (args.length < 3) { m().msg(player, "&cUsage: /f tradition info <id>"); return; }
                var t = com.argutus.factions.logic.TraditionMath.Trad.byId(args[2]);
                if (t == null) { m().msg(player, "&cUnknown tradition. Ids: " + traditionIds()); return; }
                m().msg(player, "&6" + t.display + " &7- &o\"" + t.flavor + "\"");
                m().msg(player, "&7Gate/deed: &f" + t.gateText);
                m().msg(player, "&7Effect: &f" + com.argutus.factions.logic.TraditionMath.effectSummary(t));
                m().msg(player, "&7Your progress: &f" + (t.deedKey == null ? "(gate tradition - no deed)"
                        : Math.round(m().traditionProgressOf(f, t)) + " / " + t.deedThreshold + " (" + t.deedKey + ")")
                        + " &7| Held: &f" + f.holdsTradition(t.id) + " &7| Available: &f" + f.traditionAvailable().containsKey(t.id));
            }
            case "progress" -> {
                m().msg(player, "&6Deed progress of " + f.name() + " &7(faction-level - the whole faction earns these, never one pair of hands):");
                for (var t : com.argutus.factions.logic.TraditionMath.Trad.values()) {
                    if (t.deedKey == null) continue;
                    double prog = m().traditionProgressOf(f, t);
                    m().msg(player, "&e" + t.display + ": &f" + Math.round(prog) + " / " + t.deedThreshold
                            + (com.argutus.factions.logic.TraditionMath.deedComplete(t, prog) ? " &a(DEED COMPLETE)" : ""));
                }
            }
            case "take", "propose" -> {
                if (args.length < 3) { m().msg(player, "&cUsage: /f tradition " + sub + " <id>"); return; }
                String err = m().startTakeTradition(f, player.getUniqueId(), args[2].toLowerCase(), false);
                m().msg(player, err == null ? "&aTradition decision started (or applied, per your government's rule)." : "&c" + err);
            }
            case "founding" -> {
                if (rank(player, f) != Rank.LEADER) { m().msg(player, "&cThe founding pick is the founder's."); return; }
                if (args.length < 3) { m().msg(player, "&cUsage: /f tradition founding <id>"); return; }
                String err = m().startTakeTradition(f, player.getUniqueId(), args[2].toLowerCase(), true);
                m().msg(player, err == null ? "&aFounding tradition set." : "&c" + err);
            }
            case "replace" -> {
                if (args.length < 4) { m().msg(player, "&cUsage: /f tradition replace <slot> <id>"); return; }
                int slot;
                try { slot = Integer.parseInt(args[2]); } catch (NumberFormatException e) { m().msg(player, "&cSlot must be a number."); return; }
                var cur = f.traditionAt(slot);
                boolean repudiation = cur != null && com.argutus.factions.logic.TraditionMath.isRepudiation("FOUNDING".equals(cur.via()),
                        Math.max(0, (System.currentTimeMillis() - cur.acquiredAt()) / 86_400_000L),
                        plugin.getConfig().getLong("traditions.identity-crisis-held-days", 90));
                if (repudiation) m().msg(player, "&5Warning: &ereplacing " + cur.traditionId() + " is a REPUDIATION - it files a crisis input and a Crown TRADITION_REPUDIATED legitimacy event (R37).");
                if (!confirmText(player, "tradition:replace:" + slot + ":" + args[3].toLowerCase(),
                        "Replace the tradition in slot " + slot + " with " + args[3])) {
                    return;
                }
                String err = m().startReplaceTradition(f, player.getUniqueId(), slot, args[3].toLowerCase());
                m().msg(player, err == null ? "&aReplacement decision started (or applied, per your government's rule)." : "&c" + err);
            }
            case "visibility" -> {
                if (rank(player, f) != Rank.LEADER) { m().msg(player, "&cOnly the leader sets tradition visibility (R39)."); return; }
                if (args.length < 3 || !(args[2].equalsIgnoreCase("public") || args[2].equalsIgnoreCase("hidden"))) {
                    m().msg(player, "&cUsage: /f tradition visibility public|hidden"); return;
                }
                f.setTraditionsVisibility(args[2].toUpperCase());
                m().save();
                m().msg(player, "&aTradition visibility is now " + f.traditionsVisibility() + ".");
            }
            default -> m().msg(player, "&cUsage: /f tradition list|info <id>|progress|take <id>|founding <id>|replace <slot> <id>|visibility public|hidden|propose <id>");
        }
    }

    private String traditionIds() {
        StringBuilder sb = new StringBuilder();
        for (var t : com.argutus.factions.logic.TraditionMath.Trad.values()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(t.id);
        }
        return sb.toString();
    }

    // ---------- Phase 10: first-refusal veto (text parity) ----------
    private void veto(Player player, String[] args) {
        if (args.length >= 2 && args[1].equalsIgnoreCase("release")) {
            // Release the veto over the chunk the holder stands in.
            String key = FactionManager.chunkKey(player.getLocation().getWorld().getName(),
                    player.getLocation().getBlockX() >> 4, player.getLocation().getBlockZ() >> 4);
            Faction f = own(player);
            boolean ok = m().releaseClaimVeto(key, f != null ? f.id() : null, player.getUniqueId());
            m().msg(player, ok ? "&aFirst-refusal veto over " + key + " released. Anyone may claim it now."
                    : "&cYou hold no active veto over the chunk you are standing in (" + key + ").");
            return;
        }
        // List vetoes: mine (as holder) and any currently blocking me here.
        Faction f = own(player);
        m().msg(player, "&6=== First-refusal vetoes (R15) &6===");
        int shown = 0;
        for (var d : m().claimDiscoveries()) {
            boolean mine = d.heldBy(f != null ? f.id() : null, player.getUniqueId());
            if (!mine) continue;
            shown++;
            m().msg(player, "&e" + d.claimKey() + " &7charter " + d.charterId() + " - window "
                    + (d.windowRunning(System.currentTimeMillis()) ? "&arunning until " + new java.util.Date(d.windowEndsAt()) : "&cclosed")
                    + (d.released() ? " &7(released)" : "") + " &7- stand in the chunk and /f veto release to release it");
        }
        if (shown == 0) m().msg(player, "&7You hold no registered discoveries. (Crown registers them when a charter records a discovery.)");
        String here = FactionManager.chunkKey(player.getLocation().getWorld().getName(),
                player.getLocation().getBlockX() >> 4, player.getLocation().getBlockZ() >> 4);
        var blocking = m().activeClaimVeto(here, f != null ? f.id() : null, player.getUniqueId());
        if (blocking != null) m().msg(player, "&cThe chunk you stand in is under " + m().holderDisplay(blocking) + "'s first refusal - claims are refused until the window lapses.");
    }

    private boolean admin(CommandSender sender, String[] args) {
        if (!sender.hasPermission("argutusfactions.admin")) {
            sender.sendMessage("No permission.");
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage("/f admin restitution <file>|restitution status|reload|setgov <faction> <gov>|disband <faction>|bypass|military status|payroll|crisis <faction>|tradition status|grant|revoke|progress|legacy <faction> ...|veto list|veto register|veto charter <id> on|off");
            return true;
        }
        switch (args[1].toLowerCase()) {
            case "merge" -> {
                // §U1 §7.2: the merge is an OFFLINE operator procedure (both servers
                // stopped, backups first, merge report printed before anything
                // installs). It is NEVER a live in-game act; the tooling lives in
                // com.argutus.factions.unitary.FactionMerge + MergeTool.
                sender.sendMessage("Merges run OFFLINE with both servers stopped and backups taken first (SPEC U1 section 7.2). "
                        + "Use the merge tooling to print the merge report; nothing is merged from in-game.");
            }
            case "reload" -> {
                plugin.reloadConfig();
                sender.sendMessage("ArgutusFactions config reloaded.");
            }
            case "setgov" -> {
                if (args.length < 4) {
                    sender.sendMessage("Usage: /f admin setgov <faction> <government id>");
                    return true;
                }
                Faction f = m().byName(args[2]);
                if (f == null) {
                    sender.sendMessage("Faction not found.");
                    return true;
                }
                String error = m().changeGovernment(f, args[3].toLowerCase(), false);
                sender.sendMessage(error == null ? "Government set (no cost/cooldown charged, transition still applies)." : error);
            }
            case "disband" -> {
                if (args.length < 3) {
                    sender.sendMessage("Usage: /f admin disband <faction>");
                    return true;
                }
                Faction f = m().byName(args[2]);
                if (f == null) {
                    sender.sendMessage("Faction not found.");
                    return true;
                }
                String gate = m().structuralGate(f, "disband");
                if (gate != null) {
                    sender.sendMessage(gate);
                    return true;
                }
                m().announce(f, "&cThe faction was disbanded by an admin.");
                m().disbandFaction(f);
                sender.sendMessage("Disbanded.");
            }
            case "bypass" -> {
                if (sender instanceof Player p) {
                    if (m().bypass().contains(p.getUniqueId())) {
                        m().bypass().remove(p.getUniqueId());
                        sender.sendMessage("Claim bypass OFF.");
                    } else {
                        m().bypass().add(p.getUniqueId());
                        sender.sendMessage("Claim bypass ON.");
                    }
                } else {
                    sender.sendMessage("Players only.");
                }
            }
            case "military" -> {
                if (args.length < 3) { sender.sendMessage("Usage: /f admin military status|payroll|crisis <faction>"); return true; }
                Faction f = args.length > 3 ? m().byName(args[3]) : null;
                if (args[2].equalsIgnoreCase("status")) {
                    if (f == null) { sender.sendMessage("Faction not found."); return true; }
                    sender.sendMessage(f.name() + ": soldiers " + f.military().activeSoldiers() + ", arrears " + f.military().totalArrears()
                            + ", payroll " + (f.military().lastPayrollMet() ? "MET" : "UNMET") + ", prestige " + f.military().prestige() + ", crisis " + f.military().crisisKind());
                } else if (args[2].equalsIgnoreCase("payroll")) {
                    m().militaryRuntime().dailyCycle(); sender.sendMessage("Military daily cycle (payroll/promotions/levy) run for all factions.");
                } else if (args[2].equalsIgnoreCase("crisis")) {
                    m().militaryRuntime().evaluateCrises(); sender.sendMessage("Constitutional crisis evaluation run for all factions.");
                } else sender.sendMessage("Usage: /f admin military status|payroll|crisis <faction>");
            }
            case "tradition" -> {
                if (args.length < 4) { sender.sendMessage("Usage: /f admin tradition status|grant|revoke|progress|legacy <faction> ..."); return true; }
                Faction f = m().byName(args[3]);
                if (f == null) { sender.sendMessage("Faction not found."); return true; }
                switch (args[2].toLowerCase()) {
                    case "status" -> {
                        sender.sendMessage(f.name() + " traditions (" + f.traditions().size() + "/" + m().traditionSlots(f)
                                + " slots, pop " + m().traditionPopulation(f) + " = " + f.memberCount() + " players + citizens, "
                                + com.argutus.factions.logic.TraditionMath.tierName(m().traditionPopulation(f)) + ", visibility " + f.traditionsVisibility() + "):");
                        for (var slot : f.traditions()) sender.sendMessage("  slot " + slot.slot() + ": " + slot.traditionId() + " via " + slot.via());
                        for (var e : f.traditionAvailable().entrySet()) sender.sendMessage("  AVAILABLE: " + e.getKey());
                        for (var e : f.traditionProgress().entrySet()) sender.sendMessage("  progress " + e.getKey() + " = " + e.getValue());
                    }
                    case "grant" -> {
                        if (args.length < 5) { sender.sendMessage("Usage: /f admin tradition grant <faction> <tradition id>"); return true; }
                        String err = m().applyTakeTradition(f, args[4].toLowerCase(), "DEED");
                        sender.sendMessage(err == null ? "Granted " + args[4] + " to " + f.name() + "." : err);
                    }
                    case "revoke" -> {
                        if (args.length < 5) { sender.sendMessage("Usage: /f admin tradition revoke <faction> <slot>"); return true; }
                        String err = m().adminRevokeTradition(f, Integer.parseInt(args[4]));
                        sender.sendMessage(err == null ? "Revoked slot " + args[4] + " of " + f.name() + "." : err);
                    }
                    case "progress" -> {
                        if (args.length < 6) { sender.sendMessage("Usage: /f admin tradition progress <faction> <deed key> <delta> [npc]"); return true; }
                        String err = m().recordTraditionProgress(f, args[4].toLowerCase(), Double.parseDouble(args[5]),
                                args.length > 6 && args[6].equalsIgnoreCase("npc"));
                        sender.sendMessage(err == null ? "Progress recorded for " + f.name() + " (" + args[4] + " = " + f.traditionProgress().getOrDefault(args[4].toLowerCase(), 0.0) + ")." : err);
                    }
                    case "legacy" -> {
                        if (args.length < 5) { sender.sendMessage("Usage: /f admin tradition legacy <faction> <war_won|cathedral|prestige>"); return true; }
                        m().recordLegacyFeat(f, args[4].toLowerCase());
                        sender.sendMessage("Legacy feat " + args[4] + " recorded for " + f.name() + " (legacy slot earned: " + f.legacySlotEarned() + ").");
                    }
                    default -> sender.sendMessage("Usage: /f admin tradition status|grant|revoke|progress|legacy <faction> ...");
                }
            }
            case "veto" -> {
                if (args.length < 3) { sender.sendMessage("Usage: /f admin veto list|register|charter"); return true; }
                switch (args[2].toLowerCase()) {
                    case "list" -> {
                        sender.sendMessage("Registered discoveries (first-refusal veto seam): " + m().claimDiscoveries().size());
                        long now = System.currentTimeMillis();
                        for (var d : m().claimDiscoveries()) sender.sendMessage("  " + d.claimKey() + " holder=" + m().holderDisplay(d)
                                + " charter=" + d.charterId() + " active=" + d.charterActive() + " released=" + d.released()
                                + " windowEnds=" + new java.util.Date(d.windowEndsAt()) + (d.windowRunning(now) ? " (WINDOW RUNNING)" : ""));
                        sender.sendMessage("Registered war-declaration vetoes: " + m().warVetoes().size());
                    }
                    case "register" -> {
                        // /f admin veto register <claimKey> <holderFaction|player:Name> <charterId> [windowDays]
                        if (args.length < 6) { sender.sendMessage("Usage: /f admin veto register <world:cx:cz> <holder faction name> <charter id> [window days]"); return true; }
                        Faction holder = m().byName(args[4]);
                        if (holder == null) { sender.sendMessage("Holder faction not found."); return true; }
                        long days = args.length > 6 ? Long.parseLong(args[6]) : 0;
                        long ends = days > 0 ? System.currentTimeMillis() + days * 86_400_000L : 0;
                        m().registerDiscovery(args[3], holder.id(), null, args[5], ends);
                        sender.sendMessage("Discovery registered: " + args[3] + " under charter " + args[5] + " for " + holder.name() + ".");
                    }
                    case "charter" -> {
                        if (args.length < 5) { sender.sendMessage("Usage: /f admin veto charter <charter id> on|off"); return true; }
                        m().setCharterActive(args[3], args[4].equalsIgnoreCase("on"));
                        sender.sendMessage("Charter " + args[3] + " active=" + args[4] + ".");
                    }
                    default -> sender.sendMessage("Usage: /f admin veto list|register|charter");
                }
            }
            case "restitution" -> {
                // 1.6.20 UNBURN: console-safe. <file> is a manifest in the
                // plugin data folder; status lists applied ids + pending.
                if (args.length < 3) {
                    sender.sendMessage("Usage: /f admin restitution <manifest file>|status");
                    return true;
                }
                if (args[2].equalsIgnoreCase("status")) {
                    for (String line : m().restitutionStatus().split("\n")) sender.sendMessage(line);
                    return true;
                }
                String name = args[2];
                if (name.contains("/") || name.contains("\\") || name.contains("..")) {
                    sender.sendMessage("Manifest must be a plain file name in the plugin data folder.");
                    return true;
                }
                java.io.File file = new java.io.File(plugin.getDataFolder(), name);
                if (!file.isFile()) {
                    sender.sendMessage("Manifest not found in plugin data folder: " + name);
                    return true;
                }
                try {
                    var entries = com.argutus.factions.logic.RestitutionMath.parseLines(
                            java.nio.file.Files.readAllLines(file.toPath()));
                    if (entries.isEmpty()) {
                        sender.sendMessage("Manifest " + name + " has no entries; nothing applied.");
                        return true;
                    }
                    for (String line : m().applyRestitution(entries).split("\n")) sender.sendMessage(line);
                } catch (IllegalArgumentException e) {
                    sender.sendMessage("Manifest refused, nothing applied: " + e.getMessage());
                } catch (java.io.IOException e) {
                    sender.sendMessage("Could not read manifest " + name + ": " + e.getMessage());
                }
            }
            default -> sender.sendMessage("Unknown admin command.");
        }
        return true;
    }

    /** v1.6.4 (V15): prefix-filtered online player names for tab completion. */
    private void completeOnlinePlayers(List<String> out, String prefix) {
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.getName().toLowerCase().startsWith(prefix.toLowerCase())) {
                out.add(online.getName());
            }
        }
    }

    /**
     * v1.6.7 (FA-NEW-2): prefix-filtered names of the sender's OWN
     * faction members, offline members included. The handlers at the
     * member-name positions (kick / promote / demote / elect / deputy /
     * exile / pardon / heir, spy plant, military commend / approve /
     * demote) resolve names over the full member set -
     * Bukkit.getOfflinePlayer plus a membership check, or a by-name
     * match over f.members() - and the GUI pickers list every member
     * by click, so completion offers the same set the acts accept.
     * "invite" is NOT a member position: its handler requires a live
     * player (Bukkit.getPlayerExact), so it keeps completeOnlinePlayers.
     */
    private void completeMemberNames(List<String> out, Player player, String prefix) {
        Faction f = own(player);
        if (f == null) {
            return;
        }
        for (UUID id : f.members().keySet()) {
            String name = FactionManager.nameOf(id);
            if (name != null && name.toLowerCase().startsWith(prefix.toLowerCase())) {
                out.add(name);
            }
        }
    }

    /** v1.6.16 + v1.6.17: prefix-filtered TRUST set of the sender's faction
     *  (the /f untrust target set) - players bare, groups in their pinned
     *  faction:/company: form so completion never reintroduces ambiguity. */
    private void completeTrustedNames(List<String> out, Player player, String prefix) {
        Faction f = own(player);
        if (f == null) {
            return;
        }
        String low = prefix.toLowerCase();
        for (UUID id : f.trustedPlayers()) {
            String name = FactionManager.nameOf(id);
            if (name != null && name.toLowerCase().startsWith(low)) {
                out.add(name);
            }
        }
        for (UUID id : f.trustedFactions()) {
            Faction other = m().byId(id);
            String form = "faction:" + (other != null ? other.name() : id);
            if (form.toLowerCase().startsWith(low)) {
                out.add(form);
            }
        }
        for (UUID id : f.trustedCompanies()) {
            var co = m().companiesHook().companyById(id);
            String form = "company:" + (co != null ? co.name() : id);
            if (form.toLowerCase().startsWith(low)) {
                out.add(form);
            }
        }
    }

    /**
     * §10 mop-up (questtrain SMALL-7): prefix-filtered ids of the sender's
     * OWN faction's live quest postings, in the 8-char display form
     * /f quest list prints and questCancel prefix-matches. Own faction
     * only - another faction's postings are never offered to anyone.
     */
    private void completeQuestPostingIds(List<String> out, Player player, String prefix) {
        Faction f = own(player);
        if (f == null) {
            return;
        }
        var hook = m().companiesHook();
        if (!hook.available()) {
            return;
        }
        for (var ct : hook.contractsOf(f.id())) {
            if (!com.argutus.factions.logic.QuestLogic.isQuestDescription(ct.description())) {
                continue;
            }
            String id = ct.id().toString().substring(0, 8);
            if (id.startsWith(prefix.toLowerCase())) {
                out.add(id);
            }
        }
    }

    /** v1.6.4 (V15): prefix-filtered faction names for tab completion. */
    private void completeFactionNames(List<String> out, String prefix) {
        for (Faction f : m().factions().values()) {
            if (f.name().toLowerCase().startsWith(prefix.toLowerCase())) {
                out.add(f.name());
            }
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("menu", "gui", "help", "create", "disband", "info", "list", "invite", "accept", "deny",
                    "join", "leave", "kick", "trust", "untrust", "trustlist", "trusted", "promote", "demote", "claim", "unclaim", "claims", "map", "territory", "home",
                    "sethome", "desc", "rename", "open", "close", "tax", "settax", "deposit", "withdraw",
                    "balance", "gov", "title", "chat", "ally", "truce", "neutral", "war", "peace", "vote",
                    "elect", "challenge", "crown", "doctrine", "coup", "revolt", "exile", "pardon", "spy",
                    "watch", "composition", "rite", "deputy", "board", "council", "secede", "civilwar",
                    "overclaim", "joinwar", "settlement", "heir", "constitution", "policy", "military", "mercenary", "enemy", "army", "merc", "tradition", "traditions", "veto", "quest", "link", "invasion", "admin")) {
                // §10 mop-up: "admin" is offered only to senders the admin leg
                // would actually serve - admin() refuses anyone without
                // argutusfactions.admin, so completion no longer over-offers it.
                if (s.equals("admin") && !sender.hasPermission("argutusfactions.admin")) {
                    continue;
                }
                if (s.startsWith(args[0].toLowerCase())) {
                    out.add(s);
                }
            }
        } else if (args.length >= 3 && (args[0].equalsIgnoreCase("war") || args[0].equalsIgnoreCase("enemy"))) {
            // v1.6.4 (V15): after "goal", complete the goal NAMES (the detail
            // that follows is free text - no completion); otherwise complete
            // the flag tokens, "goal" itself included.
            // v1.6.6 (PD-3): keyed on war OR its "enemy" alias - dispatch()
            // maps both to war(), so both complete the same branches.
            if (args[2].equalsIgnoreCase("goal")) {
                if (args.length == 4) {
                    for (String g : List.of("TRIBUTE", "EXPLOITATION", "TOLL", "STOCKPILE",
                            "ACKNOWLEDGMENT", "MONUMENT", "FLAG")) {
                        if (g.startsWith(args[3].toUpperCase())) out.add(g);
                    }
                }
            } else {
                for (String tok : List.of("religious", "territorial", "letter", "goal", "NPC_COURIER", "PLAYER_CARRIER", "CONTRACT_COURIER", "DIPLOMATIC_POUCH")) {
                    if (tok.toLowerCase().startsWith(args[args.length - 1].toLowerCase())) out.add(tok);
                }
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("trust")) {
            // v1.6.17: trust resolves players, factions and companies. Offer
            // online players (the practical per-player grant set) plus faction
            // and company names in pinned form - never a bare ambiguous name.
            completeOnlinePlayers(out, args[1]);
            String low = args[1].toLowerCase();
            for (Faction other : m().factions().values()) {
                String form = "faction:" + other.name();
                if (form.toLowerCase().startsWith(low)) out.add(form);
            }
            for (var co : m().companiesHook().allCompanies()) {
                String form = "company:" + co.name();
                if (form.toLowerCase().startsWith(low)) out.add(form);
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("untrust") && sender instanceof Player trustSender) {
            // untrust accepts exactly the sender's faction trust set - offer it.
            completeTrustedNames(out, trustSender, args[1]);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("invite")) {
            // invite's handler requires a live player (getPlayerExact) -
            // online-only on both legs by design (v1.6.7, FA-NEW-2).
            completeOnlinePlayers(out, args[1]);
        } else if (args.length == 2 && List.of("kick", "promote", "demote", "elect", "deputy", "exile", "pardon")
                .contains(args[0].toLowerCase()) && sender instanceof Player memberSender) {
            // v1.6.7 (FA-NEW-2): these handlers accept OFFLINE members
            // (getOfflinePlayer + membership, or a by-name member match)
            // and the GUI pickers list them - offer the member set.
            completeMemberNames(out, memberSender, args[1]);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("heir") && sender instanceof Player heirSender) {
            completeMemberNames(out, heirSender, args[1]);
            if ("clear".startsWith(args[1].toLowerCase()) && !args[1].isEmpty()) out.add("clear");
        } else if (args.length == 2 && args[0].equalsIgnoreCase("desc")) {
            // v1.6.7 (FA-NEW-3): the deliberate clear token completes.
            if ("clear".startsWith(args[1].toLowerCase()) && !args[1].isEmpty()) out.add("clear");
        } else if (args.length == 2 && List.of("info", "join", "ally", "truce", "neutral", "peace", "joinwar", "war", "enemy")
                .contains(args[0].toLowerCase())) {
            completeFactionNames(out, args[1]);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("vote")) {
            for (String s : List.of("yes", "no")) {
                if (s.startsWith(args[1].toLowerCase())) out.add(s);
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("watch")) {
            for (String s : List.of("on", "off")) {
                if (s.startsWith(args[1].toLowerCase())) out.add(s);
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("territory")) {
            for (String s : List.of("on", "off")) {
                if (s.startsWith(args[1].toLowerCase())) out.add(s);
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("chat")) {
            for (String s : List.of("public", "faction", "ally")) {
                if (s.startsWith(args[1].toLowerCase())) out.add(s);
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("settlement")) {
            for (String s : SETTLEMENT_TERMS) {
                if (s.toLowerCase().startsWith(args[1].toLowerCase())) out.add(s);
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("civilwar")) {
            for (String s : List.of("amnesty", "exile", "survive")) {
                if (s.startsWith(args[1].toLowerCase())) out.add(s);
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("challenge")) {
            if ("accept".startsWith(args[1].toLowerCase()) && !args[1].isEmpty()) out.add("accept");
        } else if (args.length == 2 && args[0].equalsIgnoreCase("constitution")) {
            if ("amend".startsWith(args[1].toLowerCase()) && !args[1].isEmpty()) out.add("amend");
        } else if (args.length == 3 && args[0].equalsIgnoreCase("spy") && args[1].equalsIgnoreCase("plant")
                && sender instanceof Player plantSender) {
            // v1.6.7 (FA-NEW-2): plant resolves its target by name over
            // the full member set - offer members, offline included.
            completeMemberNames(out, plantSender, args[2]);
        } else if (args.length == 3 && args[0].equalsIgnoreCase("spy") && !args[1].equalsIgnoreCase("report")) {
            completeFactionNames(out, args[2]);
        } else if (args.length == 3 && (args[0].equalsIgnoreCase("military") || args[0].equalsIgnoreCase("army"))
                && List.of("commend", "approve", "demote").contains(args[1].toLowerCase())
                && sender instanceof Player milSender) {
            // v1.6.7 (FA-NEW-2): commend/approve/demote resolve via
            // Bukkit.getOfflinePlayer - offline members are accepted.
            completeMemberNames(out, milSender, args[2]);
        } else if (args.length == 3 && (args[0].equalsIgnoreCase("military") || args[0].equalsIgnoreCase("army")) && args[1].equalsIgnoreCase("post")) {
            for (String s : List.of("garrison", "patrol")) {
                if (s.startsWith(args[2].toLowerCase())) out.add(s);
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("constitution") && args[1].equalsIgnoreCase("amend")
                && sender instanceof Player cp) {
            Faction cf = own(cp);
            if (cf != null) {
                for (int book = 1; book <= 6; book++) {
                    for (var article : com.argutus.factions.logic.ConstitutionText.book(cf.governmentId(), book)) {
                        if (article.id().startsWith(args[2].toLowerCase())) out.add(article.id());
                    }
                }
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("gov")) {
            for (GovernmentModule g : m().govs().all()) {
                if (g.id().startsWith(args[1].toLowerCase())) {
                    out.add(g.id());
                }
            }
        } else if (args.length >= 2 && args[0].equalsIgnoreCase("title") && sender instanceof Player tp) {
            // v1.6.6 (PD-2): title() joins every token after "title" and
            // matches the viewer's government titles - a closed set the
            // handler itself prints - and multi-word titles exist ("Holy
            // Order"). Offer the not-yet-typed remainder of each matching
            // title: the whole title at the first position, the remaining
            // words once the first word is fully typed.
            Faction tf = own(tp);
            if (tf != null) {
                GovernmentModule tgov = m().govOf(tf);
                if (tgov != null) {
                    String typed = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length - 1));
                    String partial = args[args.length - 1];
                    for (String t : tgov.titles()) {
                        String rest;
                        if (typed.isEmpty()) {
                            rest = t;
                        } else {
                            if (!t.toLowerCase().startsWith((typed + " ").toLowerCase())) {
                                continue;
                            }
                            rest = t.substring(typed.length() + 1);
                        }
                        if (rest.toLowerCase().startsWith(partial.toLowerCase())) {
                            out.add(rest);
                        }
                    }
                }
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("spy")) {
            for (String s : List.of("recon", "map", "steal", "sabotage", "incite", "decapitate", "plant", "report")) {
                if (s.startsWith(args[1].toLowerCase())) {
                    out.add(s);
                }
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("doctrine")) {
            for (com.argutus.factions.model.Doctrine d : com.argutus.factions.model.Doctrine.values()) {
                if (d.id().startsWith(args[1].toLowerCase())) {
                    out.add(d.id());
                }
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("coup")) {
            for (String s : List.of("palace", "noconfidence", "sign", "stepdown", "vote", "refuse")) {
                if (s.startsWith(args[1].toLowerCase())) {
                    out.add(s);
                }
            }
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("military") || args[0].equalsIgnoreCase("army"))) {
            for (String s : List.of("enlist", "discharge", "recall", "answer", "train", "muster", "commend", "approve", "demote", "post", "unpost", "dispatch", "parties", "reports", "approach", "reserves")) {
                if (s.startsWith(args[1].toLowerCase())) out.add(s);
            }
        } else if (args.length == 3 && (args[0].equalsIgnoreCase("military") || args[0].equalsIgnoreCase("army")) && args[1].equalsIgnoreCase("dispatch")) {
            for (String s : List.of("DEFEND", "PATROL", "RAID", "ESCORT", "GARRISON_RELIEF")) if (s.startsWith(args[2].toUpperCase())) out.add(s);
        } else if (args.length == 4 && (args[0].equalsIgnoreCase("military") || args[0].equalsIgnoreCase("army")) && args[1].equalsIgnoreCase("dispatch")) {
            for (String s : List.of("WEAPONS_FREE", "SOLDIERS_ONLY", "CAPTURE_PREFERRED")) if (s.startsWith(args[3].toUpperCase())) out.add(s);
        } else if (args.length == 3 && (args[0].equalsIgnoreCase("military") || args[0].equalsIgnoreCase("army")) && args[1].equalsIgnoreCase("approach")) {
            for (String s : List.of("join", "loyal", "aside")) if (s.startsWith(args[2].toLowerCase())) out.add(s);
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("tradition") || args[0].equalsIgnoreCase("traditions"))) {
            for (String sub : List.of("list", "info", "progress", "take", "founding", "replace", "visibility", "propose")) {
                if (sub.startsWith(args[1].toLowerCase())) out.add(sub);
            }
        } else if (args.length == 3 && (args[0].equalsIgnoreCase("tradition") || args[0].equalsIgnoreCase("traditions"))
                && List.of("info", "take", "founding", "propose").contains(args[1].toLowerCase())) {
            for (var t : com.argutus.factions.logic.TraditionMath.Trad.values()) {
                if (t.id.startsWith(args[2].toLowerCase())) out.add(t.id);
            }
        } else if (args.length == 4 && (args[0].equalsIgnoreCase("tradition") || args[0].equalsIgnoreCase("traditions"))
                && args[1].equalsIgnoreCase("replace")) {
            for (var t : com.argutus.factions.logic.TraditionMath.Trad.values()) {
                if (t.id.startsWith(args[3].toLowerCase())) out.add(t.id);
            }
        } else if (args.length == 3 && (args[0].equalsIgnoreCase("tradition") || args[0].equalsIgnoreCase("traditions"))
                && args[1].equalsIgnoreCase("visibility")) {
            for (String v : List.of("public", "hidden")) if (v.startsWith(args[2].toLowerCase())) out.add(v);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("veto")) {
            if ("release".startsWith(args[1].toLowerCase())) out.add("release");
        } else if (args.length == 2 && args[0].equalsIgnoreCase("policy")) {
            if ("vampirewelcome".startsWith(args[1].toLowerCase())) {
                out.add("vampirewelcome");
            }
            if ("werewolfwelcome".startsWith(args[1].toLowerCase())) {
                out.add("werewolfwelcome");
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("policy")
                && (args[1].equalsIgnoreCase("vampirewelcome") || args[1].equalsIgnoreCase("werewolfwelcome"))) {
            for (String s : List.of("on", "off")) {
                if (s.startsWith(args[2].toLowerCase())) {
                    out.add(s);
                }
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("quest")) {
            // §10 mop-up (questtrain SMALL-7): the quest family shipped in
            // 1.6.12 with no completion at all - offer its subcommands.
            for (String s : List.of("list", "post", "cancel")) {
                if (s.startsWith(args[1].toLowerCase())) out.add(s);
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("quest") && args[1].equalsIgnoreCase("post")) {
            for (var fam : com.argutus.factions.logic.QuestLogic.Family.values()) {
                if (fam.name().startsWith(args[2].toUpperCase())) out.add(fam.name());
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("quest") && args[1].equalsIgnoreCase("cancel")
                && sender instanceof Player questSender) {
            // The reward at post position 4 is a free amount - no completion.
            // Cancel completes the sender's OWN faction postings only.
            completeQuestPostingIds(out, questSender, args[2]);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("link")) {
            for (String s : List.of("enter", "decline", "status", "reconsider")) {
                if (s.startsWith(args[1].toLowerCase())) out.add(s);
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("invasion")) {
            if ("declare".startsWith(args[1].toLowerCase()) && !args[1].isEmpty()) out.add("declare");
        } else if (args.length == 3 && args[0].equalsIgnoreCase("invasion") && args[1].equalsIgnoreCase("declare")) {
            completeFactionNames(out, args[2]);
        } else if (args.length == 4 && args[0].equalsIgnoreCase("invasion") && args[1].equalsIgnoreCase("declare")) {
            for (String s : List.of("town", "cluster")) {
                if (s.startsWith(args[3].toLowerCase())) out.add(s);
            }
        }
        return out;
    }
}

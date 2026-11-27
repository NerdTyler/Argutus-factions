package com.argutus.factions.command;

import com.argutus.factions.ArgutusFactions;
import com.argutus.factions.FactionManager;
import com.argutus.factions.gov.GovernmentModule;
import com.argutus.factions.gov.MonarchyModule;
import com.argutus.factions.gov.RepublicModule;
import com.argutus.factions.model.Faction;
import com.argutus.factions.model.Rank;
import com.argutus.factions.model.Relation;
import com.argutus.factions.model.Vote;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class FCommand implements CommandExecutor, TabCompleter {

    private final ArgutusFactions plugin;

    /** Pending Warband leadership challenges, keyed by the Warlord's uuid. */
    private record Challenge(UUID challenger, long expires) {
    }

    private final Map<UUID, Challenge> challenges = new HashMap<>();

    public FCommand(ArgutusFactions plugin) {
        this.plugin = plugin;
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
        if (args.length == 0) {
            help(player);
            return true;
        }
        switch (args[0].toLowerCase()) {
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
            case "promote" -> changeRank(player, args, true);
            case "demote" -> changeRank(player, args, false);
            case "claim" -> claim(player);
            case "unclaim" -> unclaim(player);
            case "claims" -> claims(player);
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
            case "rite" -> rite(player);
            case "deputy" -> deputy(player, args);
            case "board" -> board(player);
            case "council" -> council(player);
            case "secede" -> secede(player, args);
            case "civilwar" -> civilwar(player, args);
            case "overclaim" -> overclaim(player);
            default -> {
                m().msg(player, "&cUnknown command. /f help");
            }
        }
        return true;
    }

    private void help(Player player) {
        String[] lines = {
                "&e/f create <name> &7- found a faction (government pick menu)",
                "&e/f info [faction] &7- faction details   &e/f list &7- all factions",
                "&e/f invite <player> &7/ &eaccept &7/ &edeny   &e/f join <faction> &7(open factions)",
                "&e/f leave &7/ &ekick <player> &7/ &epromote &7/ &edemote <player>",
                "&e/f claim &7/ &eunclaim &7/ &eclaims &7/ &ehome &7/ &esethome",
                "&e/f tax &7- your projected weekly levy   &e/f settax <pct>",
                "&e/f deposit <amt> &7/ &ewithdraw <amt> &7/ &ebalance &7- treasury",
                "&e/f gov <government> &7- change government (500, 7d cooldown)",
                "&e/f title <title> &7- change style title (100, shares gov cooldown)",
                "&e/f chat [public|faction|ally] &7- chat channel",
                "&e/f ally|truce|neutral|peace <faction> &7/ &e/f war <faction>",
                "&e/f vote yes|no &7/ &e/f elect <player> &7(Republic) &7/ &e/f challenge &7(Warband) &7/ &e/f crown &7(Monarchy regency)",
                "&e/f doctrine [name] &7- view/change the faction doctrine (250, 7d cooldown)",
                "&e/f coup [palace|sign|stepdown|vote|refuse] &7/ &e/f revolt &7/ &e/f exile|pardon <player>",
                "&e/f spy <recon|map|steal|sabotage|incite|decapitate> <faction> &7/ &e/f spy plant <player> &7/ &e/f spy report",
                "&e/f watch on|off &7- counter-espionage Watch (25/day)   &e/f composition &7- racial composition status",
                "&e/f rite &7(Theocracy) &7/ &e/f deputy <player> &7(Fascist) &7/ &e/f board &7(Oligarchy) &7/ &e/f council &7(Technocracy)",
                "&e/f secede <name> &7(Feudal lord) &7/ &e/f civilwar amnesty|exile|survive &7/ &e/f overclaim &7(war only)",
                "&e/f desc <text> &7/ &erename <name> &7/ &eopen &7/ &eclose &7/ &edisband",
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
                + " &7| Upkeep: &f" + FactionManager.money(m().upkeepFor(f)) + "/day"));
        player.sendMessage(FactionManager.color("&7Doctrine: &f"
                + com.argutus.factions.model.Doctrine.fromId(f.doctrineId()).display()
                + " &7| Composition: &f" + m().compositionOf(f).display()
                + (f.compositionRace() != null ? " (" + f.compositionRace() + " "
                + Math.round(f.compositionShare() * 100) + "%)" : "")
                + " &7| Watch: &f" + (plugin.politics().watchActive(f) ? "on" : "off")));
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
        if (m().isRegency(f)) {
            player.sendMessage(FactionManager.color("&cThis Monarchy is in REGENCY - buffs off, upkeep +25%."));
        }
        if (f.inTransition(System.currentTimeMillis())) {
            player.sendMessage(FactionManager.color("&eGovernment transition in progress - buffs are off."));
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

    private void claims(Player player) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        m().msg(player, "Claims: " + f.claimCount() + "/" + m().claimLimit(f)
                + " - upkeep " + FactionManager.money(m().upkeepFor(f)) + "/day");
        for (String claim : f.claims()) {
            player.sendMessage(FactionManager.color("&7 - " + claim));
        }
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
        f.setTitle(match);
        f.setGovChangeCooldownUntil(now + plugin.getConfig().getLong("government-change.cooldown-days", 7) * 24L * 60 * 60 * 1000);
        m().save();
        m().announce(f, "&eThe faction is now styled a " + match + ".");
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
        GovernmentModule gov = m().govOf(f);
        if ("anarchist".equals(f.governmentId())) {
            m().msg(player, "&cAn Anarchist Free Association cannot declare formal war. Members PvP as individuals.");
            return;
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
                    "Declare war on " + target.name(), window);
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
                    "Officers' vote: declare war on " + target.name(), 60L * 60 * 1000);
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
        m().declareWar(f, target, player.getName());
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
        m().setLeader(f, player.getUniqueId());
        m().announce(f, "&e" + player.getName() + " has taken the crown. The Regency is over.");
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
        double cost = plugin.getConfig().getDouble("doctrines.change-cost", 250);
        if (!f.treasury().withdraw(cost)) {
            m().msg(player, "&cTreasury cannot afford the " + FactionManager.money(cost) + " doctrine change.");
            return;
        }
        f.setDoctrineId(wanted.id());
        f.setDoctrineCooldownUntil(now + plugin.getConfig().getLong("doctrines.change-cooldown-days", 7) * 24L * 60 * 60 * 1000);
        m().save();
        m().announce(f, "&eDoctrine set to " + wanted.display() + ".");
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
        m().announce(f, "The Watch is " + (on ? "FUNDED (25/day from the treasury)." : "stood down."));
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
        if (m().isCursed(f)) {
            m().msg(player, "&5Your Theocracy is CURSED: Strength at the Cursed Altar, +25% vs living mobs, "
                    + "fire-resistant rebirth - and holy ground burns you.");
        }
    }

    private void rite(Player player) {
        if (needFaction(player)) {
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
        String error = plugin.politics().settleCivilWar(player, own(player), args[1]);
        if (error != null) {
            m().msg(player, "&c" + error);
        }
    }

    private void overclaim(Player player) {
        if (needFaction(player)) {
            return;
        }
        String error = plugin.politics().overclaim(player, own(player));
        if (error != null) {
            m().msg(player, "&c" + error);
        }
    }

    private boolean admin(CommandSender sender, String[] args) {
        if (!sender.hasPermission("argutusfactions.admin")) {
            sender.sendMessage("No permission.");
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage("/f admin reload|setgov <faction> <gov>|disband <faction>|bypass");
            return true;
        }
        switch (args[1].toLowerCase()) {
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
            default -> sender.sendMessage("Unknown admin command.");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("help", "create", "disband", "info", "list", "invite", "accept", "deny",
                    "join", "leave", "kick", "promote", "demote", "claim", "unclaim", "claims", "home",
                    "sethome", "desc", "rename", "open", "close", "tax", "settax", "deposit", "withdraw",
                    "balance", "gov", "title", "chat", "ally", "truce", "neutral", "war", "peace", "vote",
                    "elect", "challenge", "crown", "doctrine", "coup", "revolt", "exile", "pardon", "spy",
                    "watch", "composition", "rite", "deputy", "board", "council", "secede", "civilwar",
                    "overclaim", "admin")) {
                if (s.startsWith(args[0].toLowerCase())) {
                    out.add(s);
                }
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("gov")) {
            for (GovernmentModule g : m().govs().all()) {
                if (g.id().startsWith(args[1].toLowerCase())) {
                    out.add(g.id());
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
        }
        return out;
    }
}

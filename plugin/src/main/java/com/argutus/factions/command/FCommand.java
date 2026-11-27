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
                + (gov == null ? f.governmentId() : gov.display()) + " &6==="));
        if (!f.description().isEmpty()) {
            player.sendMessage(FactionManager.color("&7" + f.description()));
        }
        player.sendMessage(FactionManager.color("&7Leader: &f" + FactionManager.nameOf(f.leader())
                + " &7| Members: &f" + f.memberCount() + "/" + m().memberCap(f)
                + " &7| Claims: &f" + f.claimCount() + "/" + m().claimLimit(f)));
        player.sendMessage(FactionManager.color("&7Treasury: &f" + FactionManager.money(f.treasury().balance())
                + " &7| Tax: &f" + Math.round(f.taxRate() * 100) + "%/week"
                + " &7| Upkeep: &f" + FactionManager.money(m().upkeepFor(f)) + "/day"));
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
        if (!rank(player, f).atLeast(Rank.OFFICER)) {
            m().msg(player, "&cOfficers and above can invite.");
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
        m().addMember(f, player.getUniqueId(), Rank.RECRUIT);
        m().announce(f, player.getName() + " joined the faction.");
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
        m().addMember(f, player.getUniqueId(), Rank.RECRUIT);
        m().announce(f, player.getName() + " joined the faction.");
    }

    private void leave(Player player) {
        if (needFaction(player)) {
            return;
        }
        Faction f = own(player);
        if (rank(player, f) == Rank.LEADER) {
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
        if (!rank(player, f).atLeast(Rank.OFFICER)) {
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
            GovernmentModule current = m().govOf(f);
            m().msg(player, "Government: " + (current == null ? f.governmentId() : current.display())
                    + ". Change with /f gov <monarchy|republic|warband> ("
                    + FactionManager.money(plugin.getConfig().getDouble("government-change.cost", 500)) + " from treasury).");
            return;
        }
        String target = args[1].toLowerCase();
        if (!m().govs().exists(target)) {
            m().msg(player, "&cPhase 1 governments: monarchy, republic, warband.");
            return;
        }
        if (target.equals(f.governmentId())) {
            m().msg(player, "&cYou already are a " + target + ".");
            return;
        }
        GovernmentModule current = m().govOf(f);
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
        String error = m().changeGovernment(f, target, true);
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
        if (relation == Relation.ALLY && "warband".equals(f.governmentId())) {
            m().msg(player, "&cWarbands cannot ally. Truces only (max "
                    + plugin.getConfig().getInt("war.truce-max-days-warband", 3) + " days).");
            return;
        }
        if (relation == Relation.ALLY && "warband".equals(target.governmentId())) {
            m().msg(player, "&cWarbands cannot ally.");
            return;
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
            m().startVote(f, Vote.Type.WAR, player.getUniqueId(), target.id().toString(),
                    "Declare war on " + target.name(), window);
            return;
        }
        if (rank(player, f) != Rank.LEADER) {
            m().msg(player, "&cOnly the leader declares war.");
            return;
        }
        m().declareWar(f, target);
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
            return;
        }
        v.ballots().put(player.getUniqueId(), args[1].equalsIgnoreCase("yes"));
        m().save();
        m().msg(player, "Vote recorded: " + args[1].toLowerCase() + ".");
        if (v.allVoted(f.memberCount())) {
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
                    sender.sendMessage("Usage: /f admin setgov <faction> <monarchy|republic|warband>");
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
                    "elect", "challenge", "crown", "admin")) {
                if (s.startsWith(args[0].toLowerCase())) {
                    out.add(s);
                }
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("gov")) {
            for (String s : List.of("monarchy", "republic", "warband")) {
                if (s.startsWith(args[1].toLowerCase())) {
                    out.add(s);
                }
            }
        }
        return out;
    }
}

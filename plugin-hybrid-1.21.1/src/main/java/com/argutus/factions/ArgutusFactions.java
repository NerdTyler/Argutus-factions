package com.argutus.factions;

import com.argutus.factions.command.FCommand;
import com.argutus.factions.gov.GovRegistry;
import com.argutus.factions.gui.PickMenu;
import com.argutus.factions.listener.ChatListener;
import com.argutus.factions.listener.MechanicsListener;
import com.argutus.factions.listener.ProtectionListener;
import com.argutus.factions.model.Faction;
import com.argutus.factions.model.Vote;
import com.argutus.factions.store.FactionStore;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;

/**
 * ArgutusFactions: core factions + all 11 governments, doctrines, coups,
 * espionage, racial composition, civil wars, infiltrators (Phases 2/3) and
 * raiding/overclaim + BlueMap claim overlay + MC Bridge event lines (Phase 4).
 */
public final class ArgutusFactions extends JavaPlugin {

    private FactionManager manager;
    private com.argutus.factions.unitary.UnitaryService unitary;
    private com.argutus.factions.unitary.InvasionRuntime invasionRuntime;
    private PoliticsEngine politics;
    private PickMenu pickMenu;
    private FCommand fcommand;
    private com.argutus.factions.store.TerritoryAlertStore territoryAlertStore;
    private com.argutus.factions.gui.FactionMenu menu;
    private com.argutus.factions.hook.BlueMapHook blueMapHook;
    private com.argutus.factions.hook.ConstitutionHook constitutionHook;
    private final org.bukkit.NamespacedKey luckKey =
            new org.bukkit.NamespacedKey("argutusfactions", "republic_luck");

    @Override
    public void onEnable() {
        saveDefaultConfig();

        Economy economy = null;
        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp != null) {
            economy = rsp.getProvider();
        }
        if (economy == null) {
            getLogger().severe("Vault economy provider not found - ArgutusFactions cannot run money systems. Disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        getLogger().info("Vault economy hooked: " + economy.getName());

        GovRegistry govs = new GovRegistry(getConfig());
        FactionStore store = new FactionStore(new File(getDataFolder(), "factions.yml"));
        manager = new FactionManager(this, govs, store);
        manager.setEconomy(economy);
        // §U1 (1.6.12): the unitary Shard-and-Refresh service must exist BEFORE
        // load() so the store's load path can refresh shared fields load-fresh.
        unitary = new com.argutus.factions.unitary.UnitaryService(
                getConfig().getBoolean("unitary.enabled", true), getDataFolder(), getConfig(),
                getDescription().getVersion(), getLogger());
        manager.load();
        // 1.6.20 UNBURN: restitution applied/pending state + pending retry.
        manager.loadRestitution();
        // v1.4.0: constitution migration (MIGRATION + reviewPending) + succession activity grace.
        manager.migrateConstitutionsAndSuccession();
        constitutionHook = new com.argutus.factions.hook.ConstitutionHook(manager);
        politics = new PoliticsEngine(this);
        blueMapHook = new com.argutus.factions.hook.BlueMapHook(getLogger());
        getLogger().info("Loaded " + manager.factions().size() + " faction(s).");

        pickMenu = new PickMenu(this);
        getServer().getPluginManager().registerEvents(pickMenu, this);
        getServer().getPluginManager().registerEvents(new ProtectionListener(this), this);
        getServer().getPluginManager().registerEvents(new ChatListener(this), this);
        getServer().getPluginManager().registerEvents(new MechanicsListener(this), this);

        // Territory alerts (1.6.13): personal action-bar line when a
        // player crosses into or out of faction/company claimed land.
        territoryAlertStore = new com.argutus.factions.store.TerritoryAlertStore(
                new File(getDataFolder(), "territory-alerts.yml"), getLogger());
        territoryAlertStore.load();
        getServer().getPluginManager().registerEvents(
                new com.argutus.factions.listener.TerritoryListener(this, territoryAlertStore), this);

        FCommand command = new FCommand(this);
        this.fcommand = command;
        // v1.6.10 (flow-train audit NEW-3): FCommand listens for quits to
        // clear its per-player confirm/challenge state.
        getServer().getPluginManager().registerEvents(command, this);
        menu = new com.argutus.factions.gui.FactionMenu(this);
        getServer().getPluginManager().registerEvents(menu, this);
        if (getCommand("f") != null) {
            getCommand("f").setExecutor(command);
            getCommand("f").setTabCompleter(command);
        }
        if (getCommand("faction") != null) {
            getCommand("faction").setExecutor(command);
            getCommand("faction").setTabCompleter(command);
        }

        // §U1 §12 (fix wave A-3): the invasion runtime heartbeat — presence is
        // re-evaluated on the §13 invasion.presence-check-seconds cadence,
        // windows settle at close, and crashed forfeit transfers reconcile.
        // Boot reconciliation runs once shortly after enable (§14).
        if (unitary != null && unitary.enabled()) {
            invasionRuntime = new com.argutus.factions.unitary.InvasionRuntime(unitary);
            invasionRuntime.setEvents(new com.argutus.factions.unitary.InvasionRuntime.Events() {
                @Override public void railsChanged(com.argutus.factions.unitary.InvasionOps.Op op, boolean live, int defenders) {
                    Faction atk = manager.byId(op.attackerId);
                    Faction def = manager.byId(op.defenderId);
                    String line = live
                            ? "&cThe invasion rails are LIVE — " + defenders + " defenders stand on this server."
                            : "&eThe invasion rails have CLOSED — the defenders have left the field.";
                    if (atk != null) manager.announce(atk, line);
                    if (def != null) manager.announce(def, line);
                }
                @Override public void settled(com.argutus.factions.unitary.InvasionOps.Op op,
                                              com.argutus.factions.unitary.InvasionOps.Outcome outcome) {
                    Faction atk = manager.byId(op.attackerId);
                    Faction def = manager.byId(op.defenderId);
                    if (atk != null && def != null) {
                        com.argutus.factions.hook.FactionEvents.invasionSettled(
                                ArgutusFactions.this, atk, def, outcome.name(), op.chunksTaken, op.bond);
                        String line = "&eInvasion settled: " + outcome.name() + " — " + op.chunksTaken
                                + " chunk(s) taken, bond " + FactionManager.money(op.bond)
                                + (outcome == com.argutus.factions.unitary.InvasionOps.Outcome.LOSS
                                        ? " forfeited to the defender." : " returned.");
                        manager.announce(atk, line);
                        manager.announce(def, line);
                    }
                }
            });
            long periodTicks = Math.max(20L, unitary.config().invasionPresenceCheckSeconds * 20L);
            Bukkit.getScheduler().runTaskTimer(this, this::invasionTick, periodTicks, periodTicks);
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (invasionRuntime != null) {
                    int done = invasionRuntime.reconcileForfeits();
                    if (done > 0) getLogger().info("[unitary] boot reconciliation completed " + done + " pending invasion forfeit(s).");
                }
            }, 100L);
        }

        // Minute tick: schedule checks (upkeep/tax in Detroit time), vote resolution, luck sync, duel expiry.
        Bukkit.getScheduler().runTaskTimer(this, this::minuteTick, 1200L, 1200L);
        // Hourly tick (v1.4.0): succession stages + due pending constitution amendments.
        Bukkit.getScheduler().runTaskTimer(this, () -> manager.hourlySuccessionAndAmendments(),
                3600L, 72000L);
        // Safety save every 10 minutes.
        Bukkit.getScheduler().runTaskTimer(this, () -> manager.save(), 12000L, 12000L);
        // BlueMap claim overlay refresh every 5 minutes (Phase 4).
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (blueMapHook != null && blueMapHook.available()) {
                blueMapHook.refresh(manager);
            }
        }, 6000L, 6000L);

        getLogger().info("ArgutusFactions enabled: all 11 governments, coups, espionage, composition, civil wars, overclaim.");
    }

    @Override
    public void onDisable() {
        if (manager != null) {
            manager.save();
        }
    }

    public FactionManager manager() {
        return manager;
    }

    /** Territory alerts (1.6.13): the per-player border-alert toggle store (/f territory). */
    public com.argutus.factions.store.TerritoryAlertStore territoryAlerts() {
        return territoryAlertStore;
    }

    /** §U1: the unitary service (inert when unitary.enabled is false). */
    public com.argutus.factions.unitary.UnitaryService unitary() {
        return unitary;
    }

    /** §U1 §10 seam (NPCs Director claim-first reflects on this): the fresh shared record, or null when it cannot be judged. */
    public com.argutus.factions.unitary.SharedRecord unitarySharedRecordFresh(java.util.UUID factionId) {
        return unitary == null ? null : unitary.sharedRecordFresh(factionId);
    }

    /** §U1 §10 seam: claim a faction-global Director act in the shared record first; false = refuse-don't-guess. */
    public boolean unitaryClaimDirectorAct(java.util.UUID factionId, String actKey, String dayStamp) {
        return unitary != null && unitary.claimDirectorAct(factionId, actKey, dayStamp);
    }

    public PoliticsEngine politics() {
        return politics;
    }

    /** §U1 §12 (fix wave A-3): the wired invasion runtime (null when unitary is off). */
    public com.argutus.factions.unitary.InvasionRuntime invasionRuntime() {
        return invasionRuntime;
    }

    /** Invasion heartbeat: presence judged LIVE — the online map is this server's players, on this server. */
    private void invasionTick() {
        if (invasionRuntime == null || unitary == null) return;
        java.util.Map<java.util.UUID, String> online = new java.util.HashMap<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            online.put(p.getUniqueId(), unitary.serverId());
        }
        invasionRuntime.tick(System.currentTimeMillis(), online, null);
    }

    public com.argutus.factions.hook.BlueMapHook blueMapHook() {
        return blueMapHook;
    }

    /** Constitution gate API (v1.4.0) - see hook.ConstitutionHook. */
    private com.argutus.factions.hook.MilitaryHook militaryHook;
    /** Phase 9 public military API for other plugins (NPCs wave). */
    public com.argutus.factions.hook.MilitaryHook militaryHook() {
        if (militaryHook == null && manager != null) militaryHook = new com.argutus.factions.hook.MilitaryHook(manager);
        return militaryHook;
    }
    /** Phase 9 espionage seam: best access level of one faction inside a target. */
    public com.argutus.factions.logic.EspionageAccess espionageAccessLevel(java.util.UUID actor, java.util.UUID target) {
        return manager == null ? com.argutus.factions.logic.EspionageAccess.NONE : manager.espionageAccessLevel(actor, target);
    }

    // ======================================================================
    // Phase 10 PUBLISHED API - the VETO SEAM (Factions OWNS it; Crown CITES it,
    // Crown SPEC section C12.4 right 3 / C12.7 / section C11 remainder R1) and
    // the Traditions read API. See SPEC.md Phase 10 implementation record for
    // the full contract. All methods are install-order independent and safe
    // to call from Crown's onEnable.
    //
    // HIGH-4 sibling (audit sweep 1.6.2): EVERY published entry point below
    // null-guards `manager` (and `constitutionHook` where it dereferences
    // one) and degrades to 0/false/empty/no-op when called before the
    // manager exists or after a failed enable - the ArgutusArtifacts /
    // ArgutusJustice pattern. No entry point may throw an NPE.
    // ======================================================================

    /** R15: register a discovered structure for first-refusal claim veto. windowEndsAt<=0 = now + veto.refusal-window-days. */
    public void registerDiscovery(String claimKey, java.util.UUID holderFactionId, java.util.UUID holderPlayerId, String charterId, long windowEndsAt) {
        if (manager == null) return;
        manager.registerDiscovery(claimKey, holderFactionId, holderPlayerId, charterId, windowEndsAt);
    }

    /** R15: mark a charter active/inactive (expiry/void/transfer stops its vetoes). */
    public void setCharterActive(String charterId, boolean active) { if (manager != null) manager.setCharterActive(charterId, active); }

    /** R15: the holder releases the first-refusal veto over one structure early. */
    public boolean releaseClaimVeto(String claimKey, java.util.UUID holderFactionId, java.util.UUID holderPlayerId) {
        return manager != null && manager.releaseClaimVeto(claimKey, holderFactionId, holderPlayerId);
    }

    /** R15: the discovery currently vetoing this claim for this claimer, or null. claimKey = "world:cx:cz" (ClaimMap store format). */
    public com.argutus.factions.logic.ClaimVeto.Discovery activeClaimVeto(String claimKey, java.util.UUID claimerFactionId, java.util.UUID claimerPlayerId) {
        return manager == null ? null : manager.activeClaimVeto(claimKey, claimerFactionId, claimerPlayerId);
    }

    /** R1: register a war-declaration veto, consulted on EVERY declaration path. Return a reason to refuse, null to allow. */
    public void registerWarDeclarationVeto(com.argutus.factions.logic.WarDeclarationVeto veto) { if (manager != null) manager.registerWarDeclarationVeto(veto); }

    /** R1: remove a previously registered war-declaration veto. */
    public boolean unregisterWarDeclarationVeto(com.argutus.factions.logic.WarDeclarationVeto veto) { return manager != null && manager.unregisterWarDeclarationVeto(veto); }

    /** R1: first veto reason for a would-be declaration, or null when allowed. */
    public String warDeclarationVetoReason(java.util.UUID declarerFactionId, java.util.UUID targetFactionId) {
        return manager == null ? null : manager.warDeclarationVetoReason(declarerFactionId, targetFactionId);
    }

    /** Traditions: held tradition ids of a faction (empty when unknown). */
    public java.util.List<String> traditionIdsOf(java.util.UUID factionId) {
        if (manager == null) return java.util.List.of();
        var f = manager.byId(factionId);
        if (f == null) return java.util.List.of();
        java.util.List<String> out = new java.util.ArrayList<>();
        for (var t : f.traditions()) out.add(t.traditionId());
        return out;
    }

    /** Traditions R39: may this viewer see the faction's held traditions (visibility choice / espionage)? */
    public boolean traditionsVisibleTo(java.util.UUID factionId, java.util.UUID viewer) {
        if (manager == null) return false;
        var f = manager.byId(factionId);
        return f != null && manager.traditionsVisibleTo(f, viewer);
    }

    /** Traditions: feed a faction-level deed counter (zero-build: ledgers call this, never a named player's hands). npcFaction applies the 0.7x R41 pace. */
    public String recordTraditionProgress(java.util.UUID factionId, String deedKey, double delta, boolean npcFaction) {
        if (manager == null) return "Unknown faction.";
        var f = manager.byId(factionId);
        return f == null ? "Unknown faction." : manager.recordTraditionProgress(f, deedKey, delta, npcFaction);
    }

    public com.argutus.factions.hook.ConstitutionHook constitutionHook() {
        return constitutionHook;
    }

    public com.argutus.factions.hook.ConstitutionHook.ConstitutionView constitutionOf(java.util.UUID factionId) {
        return constitutionHook == null ? null : constitutionHook.constitutionOf(factionId);
    }

    public PickMenu pickMenu() {
        return pickMenu;
    }

    public FCommand fcommand() {
        return fcommand;
    }

    public com.argutus.factions.gui.FactionMenu menu() {
        return menu;
    }

    private void minuteTick() {
        ZoneId zone = ZoneId.of(getConfig().getString("timezone", "America/Detroit"));
        ZonedDateTime now = ZonedDateTime.now(zone);
        LocalTime upkeepTime = LocalTime.parse(getConfig().getString("upkeep-time", "04:00"));
        String today = LocalDate.now(zone).toString();

        if (!now.toLocalTime().isBefore(upkeepTime) && !today.equals(manager.lastUpkeepDate())) {
            manager.setLastUpkeepDate(today);
            getLogger().info("Running daily upkeep + balance snapshots.");
            manager.runDailyUpkeep();
        }
        boolean taxDay = now.getDayOfWeek().name().equalsIgnoreCase(getConfig().getString("tax-day", "SUNDAY"));
        LocalTime taxTime = LocalTime.parse(getConfig().getString("tax-time", "04:00"));
        if (taxDay && !now.toLocalTime().isBefore(taxTime) && !today.equals(manager.lastTaxDate())) {
            manager.setLastTaxDate(today);
            getLogger().info("Running weekly tax collection.");
            manager.runWeeklyTax();
        }

        // Vote resolution (expired votes).
        for (Vote v : new ArrayList<>(manager.votes())) {
            if (!v.resolved() && v.expired(System.currentTimeMillis())) {
                manager.resolveVote(v);
            }
        }
        // Duel expiry.
        long nowMs = System.currentTimeMillis();
        var duels = manager.duels();
        if (!duels.isEmpty()) {
            FactionManager.Duel any = duels.values().iterator().next();
            if (any.expires < nowMs) {
                duels.clear();
                Faction f = manager.byId(any.factionId);
                if (f != null) {
                    manager.announce(f, "&eThe leadership duel expired with no winner.");
                }
            }
        }
        syncLuck();
        // Phase 2/3/4 minute work: truce expiry, civil-war contest clock, altar auras.
        manager.sweepRelationExpiries();
        if (politics != null) {
            politics.tickCivilWars();
        }
        syncAltars();
        syncHomelandSpeed();
    }

    /**
     * Theocracy altar auras (Phase 2): members near their altar in their own land
     * get Regen I (holy) or Strength I (Cursed); Cursed members standing in a
     * normal Theocracy's altar radius suffer Weakness I. Holy Homeland synergy
     * (Theocracy + Ethnostate) doubles the radius.
     */
    private void syncAltars() {
        long now = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) {
            Faction mine = manager.factionOf(player.getUniqueId());
            // Weakness on holy ground for the cursed.
            if (mine != null && manager.isCursed(mine)) {
                Faction owner = manager.claimOwnerAt(player.getLocation());
                if (owner != null && "theocracy".equals(owner.governmentId()) && !manager.isCursed(owner)
                        && owner.altarClaim() != null && nearClaim(player, owner.altarClaim(), altarRadius(owner))) {
                    player.addPotionEffect(new org.bukkit.potion.PotionEffect(
                            org.bukkit.potion.PotionEffectType.WEAKNESS, 80, 0, true, false));
                }
                continue;
            }
            if (mine == null || !"theocracy".equals(mine.governmentId()) || !manager.buffsActive(mine)) {
                continue;
            }
            boolean cursed = manager.isCursed(mine);
            String altar = cursed ? mine.cursedAltarClaim() : mine.altarClaim();
            if (altar == null) {
                continue;
            }
            Faction owner = manager.claimOwnerAt(player.getLocation());
            if (owner == null || !owner.id().equals(mine.id())) {
                continue;
            }
            if (!nearClaim(player, altar, altarRadius(mine))) {
                continue;
            }
            player.addPotionEffect(new org.bukkit.potion.PotionEffect(
                    cursed ? org.bukkit.potion.PotionEffectType.STRENGTH
                            : org.bukkit.potion.PotionEffectType.REGENERATION,
                    80, 0, true, false));
        }
    }

    private int altarRadius(Faction f) {
        int radius = 16;
        if (manager.govOf(f) instanceof com.argutus.factions.gov.TheocracyModule theocracy) {
            radius = theocracy.altarRadius();
        }
        if (manager.compositionOf(f) == com.argutus.factions.model.CompositionStatus.ETHNOSTATE) {
            radius *= 2; // Holy Homeland synergy
        }
        return radius;
    }

    private boolean nearClaim(Player player, String claimKey, int radiusBlocks) {
        String[] parts = claimKey.split(":");
        if (parts.length != 3 || !parts[0].equals(player.getWorld().getName())) {
            return false;
        }
        double cx = Integer.parseInt(parts[1]) * 16.0 + 8;
        double cz = Integer.parseInt(parts[2]) * 16.0 + 8;
        double dx = player.getLocation().getX() - cx;
        double dz = player.getLocation().getZ() - cz;
        return dx * dx + dz * dz <= (double) radiusBlocks * radiusBlocks;
    }

    /** Homeland synergy (Elf): +5% movement speed in own land, scaled by composition strength. */
    private final org.bukkit.NamespacedKey homelandSpeedKey =
            new org.bukkit.NamespacedKey("argutusfactions", "homeland_speed");

    private void syncHomelandSpeed() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            var attribute = player.getAttribute(Attribute.GENERIC_MOVEMENT_SPEED);
            if (attribute == null) {
                continue;
            }
            boolean has = attribute.getModifiers().stream().anyMatch(mod -> mod.getKey().equals(homelandSpeedKey));
            double bonus = 0.0;
            Faction f = manager.factionOf(player.getUniqueId());
            if (f != null && manager.buffsActive(f)) {
                String race = manager.racesHook().raceIdOf(player.getUniqueId());
                Faction owner = manager.claimOwnerAt(player.getLocation());
                if ("elf".equals(race) && owner != null && owner.id().equals(f.id())) {
                    double strength = com.argutus.factions.logic.HomelandSynergy.strengthFor(
                            manager.compositionOf(f), f.compositionRace(), race);
                    bonus = com.argutus.factions.logic.HomelandSynergy.scaled(
                            com.argutus.factions.logic.HomelandSynergy.ELF_SPEED_BONUS, strength);
                }
            }
            if (bonus > 0 && !has) {
                attribute.addModifier(new AttributeModifier(homelandSpeedKey, bonus,
                        AttributeModifier.Operation.ADD_SCALAR));
            } else if (bonus <= 0 && has) {
                attribute.getModifiers().stream()
                        .filter(mod -> mod.getKey().equals(homelandSpeedKey))
                        .toList()
                        .forEach(attribute::removeModifier);
            }
        }
    }

    /** Republic tax-morale Luck +1 while luckUntil is in the future. */
    private void syncLuck() {
        long now = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) {
            var attribute = player.getAttribute(Attribute.GENERIC_LUCK);
            if (attribute == null) {
                continue;
            }
            boolean has = attribute.getModifiers().stream().anyMatch(mod -> mod.getKey().equals(luckKey));
            Faction f = manager.factionOf(player.getUniqueId());
            boolean should = f != null && "republic".equals(f.governmentId())
                    && manager.buffsActive(f) && f.luckUntil() > now;
            if (should && !has) {
                attribute.addModifier(new AttributeModifier(luckKey, 1.0, AttributeModifier.Operation.ADD_NUMBER));
            } else if (!should && has) {
                attribute.getModifiers().stream()
                        .filter(mod -> mod.getKey().equals(luckKey))
                        .toList()
                        .forEach(attribute::removeModifier);
            }
        }
    }
}

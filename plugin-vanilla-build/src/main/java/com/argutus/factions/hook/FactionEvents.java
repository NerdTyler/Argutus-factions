package com.argutus.factions.hook;

import com.argutus.factions.model.Faction;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

/**
 * Phase 4: MC Bridge faction-event posts. The bridge already tails the hybrid
 * server log; the plugin therefore emits ONE structured log line per faction
 * event and the bridge renders/posts it. Format (pipe-delimited, stable):
 *
 *   FACTION_EVENT|type=founded|faction=<name>|gov=<governmentId>|actor=<playerName or ->|detail=<free text, no pipes>
 *
 * Types: founded, war_declared, coup, government_change, civil_war_start,
 * civil_war_end. This class is the ONLY emitter - keep the format stable.
 */
public final class FactionEvents {

    private FactionEvents() {
    }

    public static void emit(JavaPlugin plugin, String type, Faction faction, String actorName, String detail) {
        String safeDetail = detail == null ? "" : detail.replace("|", "/").replace("\n", " ");
        plugin.getLogger().info("FACTION_EVENT|type=" + type
                + "|faction=" + (faction == null ? "-" : faction.name())
                + "|gov=" + (faction == null ? "-" : faction.governmentId())
                + "|actor=" + (actorName == null ? "-" : actorName)
                + "|detail=" + safeDetail);
    }

    /** §U1 §12.2: invasion notice is fully public — Bridge war-events post via this existing event path (no Bridge patch needed). */
    public static void invasionDeclared(JavaPlugin plugin, Faction aggressor, Faction target, String actorName,
                                        String targetServer, String targetRef, String windowText) {
        emit(plugin, "invasion_declared", aggressor, actorName,
                "INVASION: " + aggressor.name() + " will invade " + target.name() + " on " + targetServer
                        + " — target: " + targetRef + " — window: " + windowText + " (24h public notice, JC-14)");
    }

    /** §U1 §12.5: invasion outcome post (Bridge war-events channel + both factions' chats read this line). */
    public static void invasionSettled(JavaPlugin plugin, Faction aggressor, Faction target, String outcome,
                                       int chunksTaken, double bond) {
        emit(plugin, "invasion_settled", aggressor, null,
                "INVASION SETTLED: " + aggressor.name() + " vs " + target.name() + " — outcome " + outcome
                        + ", chunks taken " + chunksTaken + ", bond " + String.format(java.util.Locale.ROOT, "%.0f", bond)
                        + ("LOSS".equals(outcome) ? " forfeited to the defender" : " returned"));
    }

    /** §U1 §8: a cross-server link proof completed — eligibility only; the merge itself runs offline (§7.2). */
    public static void linkProven(JavaPlugin plugin, Faction f, String actorName, String peerId) {
        emit(plugin, "link_proven", f, actorName,
                "Cross-server link PROVEN for " + f.name() + " with record " + peerId
                        + " — eligible for the offline merge procedure; nothing changes until then");
    }

    public static void founded(JavaPlugin plugin, Faction f, String founderName) {
        emit(plugin, "founded", f, founderName, "A new faction rises: " + f.name()
                + " (" + f.title() + ", " + f.governmentId() + ")");
    }

    public static void warDeclared(JavaPlugin plugin, Faction aggressor, Faction target, String actorName) {
        emit(plugin, "war_declared", aggressor, actorName,
                aggressor.name() + " declared war on " + target.name());
    }

    public static void religiousWarDeclared(JavaPlugin plugin, Faction aggressor, Faction target, String actorName, String faithId) {
        emit(plugin, "religious_war_declared", aggressor, actorName,
                aggressor.name() + " declared a RELIGIOUS war on " + target.name()
                        + " (faith: " + (faithId == null || faithId.isEmpty() ? "?" : faithId) + ")");
    }

    public static void coup(JavaPlugin plugin, Faction f, UUID newLeader, String leaderName) {
        emit(plugin, "coup", f, leaderName,
                "Coup in " + f.name() + ": " + leaderName + " takes power");
    }

    public static void governmentChange(JavaPlugin plugin, Faction f, String actorName, String fromGov, String toGov) {
        emit(plugin, "government_change", f, actorName,
                f.name() + " changed government: " + fromGov + " -> " + toGov);
    }

    public static void civilWarStart(JavaPlugin plugin, Faction loyalists, Faction rebels) {
        emit(plugin, "civil_war_start", loyalists, null,
                "Civil war: " + rebels.name() + " rebels against " + loyalists.name());
    }

    public static void succession(JavaPlugin plugin, Faction f, String actorName, String detail) {
        emit(plugin, "succession", f, actorName, detail);
    }

    public static void successionNotice(JavaPlugin plugin, Faction f, String detail) {
        emit(plugin, "succession_notice", f, null, detail);
    }

    public static void successionInterim(JavaPlugin plugin, Faction f, String detail) {
        emit(plugin, "succession_interim", f, null, detail);
    }

    public static void successionReclaim(JavaPlugin plugin, Faction f, String leaderName) {
        emit(plugin, "succession_reclaim", f, leaderName,
                "The leader of " + f.name() + " returned during the interim - the officer council stands down.");
    }

    public static void constitutionAmended(JavaPlugin plugin, Faction f, String actorName, String article, String via) {
        emit(plugin, "constitution_amended", f, actorName,
                f.name() + " amended " + article + " (" + via + ")");
    }

    public static void civilWarEnd(JavaPlugin plugin, Faction winner, Faction loser, String how) {
        emit(plugin, "civil_war_end", winner, null,
                "Civil war over: " + winner.name() + " defeated " + loser.name() + " (" + how + ")");
    }
}

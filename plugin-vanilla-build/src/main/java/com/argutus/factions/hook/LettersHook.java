package com.argutus.factions.hook;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective door into ArgutusLetters (softdepend) for the diplomacy
 * FORM choice (Letters SPEC section L14; Phase 10 Job 5).
 *
 * Dispatch contract (resolved tolerantly by name/shape, house style):
 * Letters' manager exposes
 *   createDraft(Player, int tier, String instrument, boolean, String recipientKey,
 *               String recipientName, UUID recipientFaction, String terms, String bodyText)
 *   dispatch(Player, LetterRec, LetterMath.Channel, String carrierKey, boolean sealed, double escortStrength) -> String ("" = ok)
 * A Tier 2 DECLARATION draft is created and dispatched on the chosen
 * channel; the returned letter id keys Letters' public API
 * (letterState / declarationBonus / reportHostileAct on the plugin class).
 * When Letters is absent, present() is false and the LETTER option
 * simply does not render - the INSTANT path is untouched either way.
 */
public final class LettersHook {
    private final Logger logger;
    private Object lettersPlugin;
    private Object manager;
    private Method createDraft;
    private Method dispatch;
    private Class<?> channelEnum;
    private boolean resolved;

    public LettersHook(Logger logger) { this.logger = logger; }

    public boolean present() {
        return Bukkit.getPluginManager().getPlugin("ArgutusLetters") != null;
    }

    private boolean resolve() {
        if (resolved) return manager != null && createDraft != null && dispatch != null;
        resolved = true;
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusLetters");
            if (p == null) { logger.info("ArgutusLetters not present - diplomacy form choice is INSTANT only."); return false; }
            lettersPlugin = p;
            manager = p.getClass().getMethod("manager").invoke(p);
            if (manager == null) return false;
            createDraft = manager.getClass().getMethod("createDraft", Player.class, int.class, String.class, boolean.class,
                    String.class, String.class, UUID.class, String.class, String.class);
            channelEnum = Class.forName("com.argutus.letters.logic.LetterMath$Channel", true, manager.getClass().getClassLoader());
            dispatch = manager.getClass().getMethod("dispatch", Player.class,
                    Class.forName("com.argutus.letters.model.LetterRec", true, manager.getClass().getClassLoader()),
                    channelEnum, String.class, boolean.class, double.class);
            logger.info("ArgutusLetters hooked for the diplomacy LETTER form.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusLetters hook failed (" + e.getMessage() + ") - LETTER form unavailable.");
            manager = null;
            return false;
        }
    }

    public boolean available() { return present() && resolve(); }

    /**
     * Create + dispatch a Tier 2 DECLARATION letter. Returns the letter id
     * on success, or null with the reason logged/returned via lastError.
     */
    private String lastError = "";
    public String lastError() { return lastError; }

    public String dispatchDeclaration(Player sender, UUID recipientFaction, String recipientName,
                                      String channelName, String bodyText) {
        if (!resolve()) { lastError = "ArgutusLetters is not available."; return null; }
        try {
            Object rec = createDraft.invoke(manager, sender, 2, "DECLARATION", false,
                    "faction:" + recipientFaction, recipientName, recipientFaction, "", bodyText == null ? "" : bodyText);
            if (rec == null) { lastError = "Letters refused the draft."; return null; }
            Object channel = Enum.valueOf((Class<Enum>) channelEnum,
                    com.argutus.factions.logic.DiplomacyForm.channelFor(channelName) == null
                            ? "CONTRACT_COURIER" : com.argutus.factions.logic.DiplomacyForm.channelFor(channelName));
            Object result = dispatch.invoke(manager, sender, rec, channel, "", true, 0.0);
            String err = result == null ? "" : result.toString();
            if (!err.isEmpty()) { lastError = err; return null; }
            Object id = rec.getClass().getField("id").get(rec);
            return id == null ? "" : id.toString();
        } catch (ReflectiveOperationException | RuntimeException e) {
            lastError = "Letters dispatch failed: " + e.getMessage();
            logger.warning(lastError);
            return null;
        }
    }

    /** Letters public API passthrough: the section L7 verdict string for a letter, or "" when unavailable. */
    public String declarationBonus(String letterId) {
        if (!present() || lettersPlugin == null) return "";
        try {
            Object r = lettersPlugin.getClass().getMethod("declarationBonus", String.class).invoke(lettersPlugin, letterId);
            return r == null ? "" : r.toString();
        } catch (ReflectiveOperationException e) { return ""; }
    }
}

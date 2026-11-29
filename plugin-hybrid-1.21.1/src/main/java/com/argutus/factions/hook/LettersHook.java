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
 *
 * Audit sweep 1.6.2 (HIGH-1/MED-16): hook resolution discipline, following
 * the proven ArgutusNPCs 1.4.2 RetryableHook pattern - TRANSIENT outcomes
 * (target plugin absent, present but not yet enabled, or its manager still
 * null) are NEVER latched and retry on the next call; a partial success
 * never latches the missing remainder; only a GENUINE reflective signature
 * failure against an ENABLED target hard-caches, logged as a genuine
 * failure so it is distinguishable from a transient miss.
 */
public final class LettersHook {
    private final Logger logger;
    private Object lettersPlugin;
    private Object manager;
    private Method createDraft;
    private Method dispatch;
    private Class<?> channelEnum;
    private boolean resolved;
    private Method declarationBonusMethod;
    private final boolean[] absentWarned = {false};
    private final boolean[] notReadyWarned = {false};

    public LettersHook(Logger logger) { this.logger = logger; }

    public boolean present() {
        return Bukkit.getPluginManager().getPlugin("ArgutusLetters") != null;
    }

    private boolean resolve() {
        if (resolved) return manager != null && createDraft != null && dispatch != null;
        Plugin p = HookResolution.presentEnabled(logger, "ArgutusLetters", "ArgutusLetters",
                absentWarned, notReadyWarned,
                "diplomacy form choice is INSTANT only (will retry).", "letters hook will retry.");
        if (p == null) return false; // TRANSIENT - never latched
        try {
            Object mgr = p.getClass().getMethod("manager").invoke(p);
            if (mgr == null) {
                logger.fine("ArgutusLetters manager() not ready yet - letters hook retries on next use.");
                return false; // TRANSIENT manager-null - never latched
            }
            // All-or-nothing: resolve into locals, commit only on full success.
            Method mCreateDraft = mgr.getClass().getMethod("createDraft", Player.class, int.class, String.class, boolean.class,
                    String.class, String.class, UUID.class, String.class, String.class);
            Class<?> mChannelEnum = Class.forName("com.argutus.letters.logic.LetterMath$Channel", true, mgr.getClass().getClassLoader());
            Method mDispatch = mgr.getClass().getMethod("dispatch", Player.class,
                    Class.forName("com.argutus.letters.model.LetterRec", true, mgr.getClass().getClassLoader()),
                    mChannelEnum, String.class, boolean.class, double.class);
            Method mBonus = null;
            try { mBonus = p.getClass().getMethod("declarationBonus", String.class); } catch (NoSuchMethodException ignored) {}
            lettersPlugin = p;
            manager = mgr;
            createDraft = mCreateDraft;
            channelEnum = mChannelEnum;
            dispatch = mDispatch;
            declarationBonusMethod = mBonus;
            resolved = true;
            logger.info("ArgutusLetters hooked for the diplomacy LETTER form.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            resolved = true; // GENUINE failure against an ENABLED plugin - hard-cache
            logger.warning("ArgutusLetters hook GENUINE failure against the enabled plugin (" + e.getMessage()
                    + ") - signature mismatch cached; LETTER form unavailable until restart.");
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

    /**
     * Letters public API passthrough: the section L7 verdict string for a
     * letter, or "" when unavailable.
     *
     * LOW-5 (audit sweep 1.6.2): this accessor previously read lettersPlugin
     * WITHOUT ever calling resolve(), so it returned "" forever when it was
     * the first Letters touch. It now resolves lazily (with the HIGH-1
     * discipline) so the first real caller gets the true value.
     */
    public String declarationBonus(String letterId) {
        if (!resolve() || lettersPlugin == null) return "";
        try {
            Method m = declarationBonusMethod;
            if (m == null) {
                m = lettersPlugin.getClass().getMethod("declarationBonus", String.class);
                declarationBonusMethod = m;
            }
            Object r = m.invoke(lettersPlugin, letterId);
            return r == null ? "" : r.toString();
        } catch (ReflectiveOperationException e) { return ""; }
    }
}

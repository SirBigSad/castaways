package com.castaway.sim;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Castaway Codex user preferences (CODEX-DESIGN.md 5.12).
 *
 * <p>The single owner of user prefs, all in the established
 * SharedPreferences file {@code "castaway-ui"} — the same file
 * MainActivity, CodexSearch and CodexSurvivor already use. This class
 * only ever reads/writes its own keys below; it never touches the
 * existing keys in that file ({@code watch:*}, {@code note:*},
 * {@code watched_keys}, {@code pinned_keys}, recents), so existing
 * watch/note/pin state is never clobbered.
 *
 * <p>Key names are part of the v1.8.11 chunk contract — other chunks
 * code against them, so do not rename. Defaults match the design doc
 * (5.12) and the v1.8.11 brief.
 *
 * <p>Pause contract: {@code paused} is the live pause flag. Setting it
 * to true records the pause-start wall time (internal key
 * {@code pause_started_ms}); setting it to false deliberately leaves
 * that start in place — {@link SimStore} consumes it on resume by
 * shifting the sim time anchor forward by the paused span, so the
 * paused wall time is never caught up as sim time. Callers that
 * resume must go through {@link SimStore#setPaused(boolean)};
 * {@link SimStore#advanceToNow()} also reconciles a stale start, so
 * a resume that happened while the process was dead still shifts the
 * anchor correctly on the next catch-up.
 */
public final class CodexPrefs {

    private CodexPrefs() {}

    /** SharedPreferences file — the established "castaway-ui" file. */
    public static final String PREFS_NAME = "castaway-ui";

    private static final String KEY_TEXT_SCALE = "text_scale";
    private static final String KEY_REDUCE_MOTION = "reduce_motion";
    private static final String KEY_SINCE_YOU_LEFT = "since_you_left";
    private static final String KEY_ROSTER_GROUPING = "roster_grouping";
    private static final String KEY_CARD_STATS = "card_stats";
    private static final String KEY_ALERT_CRITICAL = "alert_critical";
    private static final String KEY_ALERT_WARNING = "alert_warning";
    private static final String KEY_WATER_CRITICAL_BELOW = "water_critical_below";
    private static final String KEY_PAUSE_ON_CRITICAL = "pause_on_critical";
    private static final String KEY_INTRO_SEEN = "intro_seen";
    private static final String KEY_PAUSED = "paused";

    /** Internal: wall-clock ms the current pause started (0 = not paused / consumed). */
    private static final String KEY_PAUSE_STARTED_MS = "pause_started_ms";

    /** Text size scale: Small 0.9 / Default 1.0 / Large 1.15. */
    public static final float TEXT_SCALE_SMALL = 0.9f;
    public static final float TEXT_SCALE_DEFAULT = 1.0f;
    public static final float TEXT_SCALE_LARGE = 1.15f;

    /** Roster grouping values (doc 4.5). */
    public static final String GROUPING_STATUS = "status";
    public static final String GROUPING_PLACE = "place";
    public static final String GROUPING_FACTION = "faction";
    public static final String GROUPING_ROLE = "role";

    /** Alert delivery values. Push is not offered: the app has no push
     *  infrastructure, only the quiet foreground-service notification. */
    public static final String ALERT_OFF = "off";
    public static final String ALERT_IN_APP = "in-app";

    /** Default card stats (doc 5.12: health, water, food, energy).
     *  Stored under the brief's names; "Energy" is the fifth pickable stat. */
    public static final Set<String> DEFAULT_CARD_STATS = new HashSet<>(Arrays.asList(
            "Health", "Water", "Food", "Morale"));

    private static SharedPreferences prefs(Context ctx) {
        // Always the application-level instance: Activity, Service and
        // SimStore (application context) must share one in-memory
        // instance, or a flag written from one context would not be
        // visible to another until a disk round-trip. (On a device the
        // framework cache already shares it; normalising here makes
        // the guarantee explicit and keeps Robolectric honest too.)
        Context app = ctx.getApplicationContext();
        if (app == null) {
            app = ctx;
        }
        return app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------ text scale

    public static float getTextScale(Context ctx) {
        return prefs(ctx).getFloat(KEY_TEXT_SCALE, TEXT_SCALE_DEFAULT);
    }

    public static void setTextScale(Context ctx, float scale) {
        prefs(ctx).edit().putFloat(KEY_TEXT_SCALE, scale).apply();
    }

    // ----------------------------------------------------------- reduce motion

    public static boolean isReduceMotion(Context ctx) {
        return prefs(ctx).getBoolean(KEY_REDUCE_MOTION, false);
    }

    public static void setReduceMotion(Context ctx, boolean reduceMotion) {
        prefs(ctx).edit().putBoolean(KEY_REDUCE_MOTION, reduceMotion).apply();
    }

    // --------------------------------------------------------- since you left

    public static boolean isSinceYouLeftShown(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SINCE_YOU_LEFT, true);
    }

    public static void setSinceYouLeftShown(Context ctx, boolean shown) {
        prefs(ctx).edit().putBoolean(KEY_SINCE_YOU_LEFT, shown).apply();
    }

    // -------------------------------------------------------- roster grouping

    public static String getRosterGrouping(Context ctx) {
        return prefs(ctx).getString(KEY_ROSTER_GROUPING, GROUPING_STATUS);
    }

    public static void setRosterGrouping(Context ctx, String grouping) {
        prefs(ctx).edit().putString(KEY_ROSTER_GROUPING,
                grouping == null ? GROUPING_STATUS : grouping).apply();
    }

    // -------------------------------------------------------------- card stats

    /** Defensive copy of the stored card stats (max 4 — enforced by the
     *  chipPicker maxSelect in Settings, not here). */
    public static Set<String> getCardStats(Context ctx) {
        Set<String> stored = prefs(ctx).getStringSet(KEY_CARD_STATS, null);
        if (stored == null) {
            return new HashSet<>(DEFAULT_CARD_STATS);
        }
        return new HashSet<>(stored);
    }

    public static void setCardStats(Context ctx, Set<String> stats) {
        Set<String> copy = stats == null
                ? new HashSet<String>(DEFAULT_CARD_STATS) : new HashSet<>(stats);
        prefs(ctx).edit().putStringSet(KEY_CARD_STATS, copy).apply();
    }

    // ------------------------------------------------------------------ alerts

    public static String getAlertCritical(Context ctx) {
        return prefs(ctx).getString(KEY_ALERT_CRITICAL, ALERT_OFF);
    }

    public static void setAlertCritical(Context ctx, String level) {
        prefs(ctx).edit().putString(KEY_ALERT_CRITICAL,
                level == null ? ALERT_OFF : level).apply();
    }

    public static String getAlertWarning(Context ctx) {
        return prefs(ctx).getString(KEY_ALERT_WARNING, ALERT_IN_APP);
    }

    public static void setAlertWarning(Context ctx, String level) {
        prefs(ctx).edit().putString(KEY_ALERT_WARNING,
                level == null ? ALERT_IN_APP : level).apply();
    }

    /** Water-critical threshold (doc 5.12: restore defaults in one tap).
     *  Default 25 — the same value as {@link CodexTheme#STATUS_CRITICAL_AT}. */
    public static int getWaterCriticalBelow(Context ctx) {
        return prefs(ctx).getInt(KEY_WATER_CRITICAL_BELOW, CodexTheme.STATUS_CRITICAL_AT);
    }

    public static void setWaterCriticalBelow(Context ctx, int below) {
        prefs(ctx).edit().putInt(KEY_WATER_CRITICAL_BELOW, below).apply();
    }

    // -------------------------------------------------------- pause on critical

    public static boolean isPauseOnCritical(Context ctx) {
        return prefs(ctx).getBoolean(KEY_PAUSE_ON_CRITICAL, false);
    }

    public static void setPauseOnCritical(Context ctx, boolean pauseOnCritical) {
        prefs(ctx).edit().putBoolean(KEY_PAUSE_ON_CRITICAL, pauseOnCritical).apply();
    }

    // ------------------------------------------------------------------- intro

    public static boolean isIntroSeen(Context ctx) {
        return prefs(ctx).getBoolean(KEY_INTRO_SEEN, false);
    }

    public static void setIntroSeen(Context ctx, boolean seen) {
        prefs(ctx).edit().putBoolean(KEY_INTRO_SEEN, seen).apply();
    }

    /** Clear the intro flag so the first-run tour replays on next launch. */
    public static void clearIntroSeen(Context ctx) {
        setIntroSeen(ctx, false);
    }

    // ------------------------------------------------------------------- pause

    /** The live pause flag. Default false. */
    public static boolean isPaused(Context ctx) {
        return prefs(ctx).getBoolean(KEY_PAUSED, false);
    }

    /**
     * Set the live pause flag. Pausing records the pause-start wall
     * time; resuming deliberately leaves it in place for
     * {@link SimStore} to consume (anchor shift). See the class doc.
     */
    public static void setPaused(Context ctx, boolean paused) {
        SharedPreferences p = prefs(ctx);
        if (paused && !p.getBoolean(KEY_PAUSED, false)) {
            p.edit().putBoolean(KEY_PAUSED, true)
                    .putLong(KEY_PAUSE_STARTED_MS, System.currentTimeMillis())
                    .apply();
        } else if (!paused) {
            p.edit().putBoolean(KEY_PAUSED, false).apply();
        }
    }

    // ------------------------------------------- pause-start (SimStore only)

    /** Wall-clock ms the current pause started, or 0 if none recorded.
     *  Package-private: only {@link SimStore} consumes it. */
    static long pauseStartedMs(Context ctx) {
        return prefs(ctx).getLong(KEY_PAUSE_STARTED_MS, 0L);
    }

    /** Package-private test/consume hook: set the pause-start directly. */
    static void setPauseStartedMs(Context ctx, long startedMs) {
        prefs(ctx).edit().putLong(KEY_PAUSE_STARTED_MS, startedMs).apply();
    }

    /** Package-private: clear the recorded pause-start once consumed. */
    static void clearPauseStartedMs(Context ctx) {
        prefs(ctx).edit().remove(KEY_PAUSE_STARTED_MS).apply();
    }
}

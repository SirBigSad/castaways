package com.castaway.sim;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.castaway.sim.engine.EventLog;
import com.castaway.sim.engine.Sim;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * SimStore — the single owner of the Castaway world state.
 *
 * <p>Owns the in-memory {@link Sim} and its on-disk JSON. The UI agent and
 * the service agent both code against exactly this class.
 *
 * <h2>Thread-safety</h2>
 * The foreground service ticks on a background thread while the UI reads
 * the same world on the main thread. ALL access to the {@link Sim} — every
 * method here, and every direct read of the object returned by {@link #sim()}
 * — is guarded by the single static lock {@link #LOCK}. Callers that read
 * the world (UI rendering, notification text) must hold {@code SimStore.LOCK}
 * for the whole read and keep the locked section short: a tick is ~1
 * sim-minute of engine work (milliseconds), a catch-up of a whole day is
 * ~2–9 ms on desktop JVM, a few seconds at most on a phone for a very long
 * gap. Never hold the lock across I/O, a Binder call, or a UI operation.
 *
 * <h2>Time</h2>
 * v1.8.9: wall time becomes sim minutes at real time, always — one
 * wall minute is one sim minute, through the anchor in {@link Sim}
 * (see the time section there). The v1.8.8 speed layer (pause,
 * 1x/2x/4x/8x, the Control dock) was removed at Pedro's request, so
 * there is no rate to change and no paused state to survive: a save
 * from v1.8.8 that was paused or at 2x/4x/8x loads playing at 1x.
 * The island clock's <em>time-of-day</em> follows the device local
 * clock ({@link Sim#alignClockToDevice()} runs on load, creation
 * and every catch-up, so 3:04 PM on the phone is 3:04 PM on the
 * island). The state's clock is otherwise the engine's own
 * ({@code startEpochMillis + elapsedMinutes * 60000}).
 * {@link #advanceToNow()} advances by the minutes owed at real time
 * since the state's anchor; it never advances a negative amount
 * (clock going backwards is ignored), and it is idempotent — calling
 * it twice in a row advances zero minutes the second time. It does
 * NOT save: the caller saves on its own schedule. That is safe
 * because the owed time is recomputed from the wall clock against
 * the persisted anchor on the next call, so time is never lost even
 * if the process dies before a save.
 *
 * <h2>Persistence</h2>
 * State lives at {@code <filesDir>/castaway-state.json}. Saves are atomic:
 * the JSON is written to {@code castaway-state.json.tmp} and then renamed
 * over the live file, so a service killed mid-save can never corrupt the
 * state — at worst the previous good file survives. The engine's own
 * {@code Sim.saveToFile()} writes in place and is deliberately NOT used.
 * {@code lastViewedMs} (when the user last looked) lives separately in
 * SharedPreferences so it can be updated without rewriting the world.
 */
public final class SimStore {
    private static final String TAG = "SimStore";

    /** The one lock guarding all Sim access. See the class javadoc. */
    public static final Object LOCK = new Object();

    private static final String STATE_FILE = "castaway-state.json";
    private static final String STATE_TMP = "castaway-state.json.tmp";
    private static final String PREFS_NAME = "castaway-prefs";
    private static final String KEY_LAST_VIEWED_MS = "last_viewed_ms";

    private static Context appContext; // application context, set by init()
    private static Sim sim;            // guarded by LOCK; null until first load

    private SimStore() { }

    /**
     * Must be called once with an application context before any other
     * method (SimService.onCreate and CastawayApp.onCreate both do this).
     * Idempotent.
     */
    public static void init(Context context) {
        if (appContext == null && context != null) {
            appContext = context.getApplicationContext();
        }
    }

    /** Current world: loaded from disk, or a fresh world on first run. */
    public static Sim sim() {
        synchronized (LOCK) {
            return simLocked();
        }
    }

    /** Persist state now (atomic: write temp file, then rename). */
    public static void save() {
        synchronized (LOCK) {
            saveLocked();
        }
    }

    /**
     * Catch-up: advance the engine by the minutes owed at real time
     * (one wall minute is one sim minute, v1.8.9) since the state's
     * anchor. Never advances a negative amount. Does not save — the
     * caller persists on its own schedule.
     * Delegates to {@link Sim#advanceToNow(long)}, which advances FIRST
     * and aligns after — the old order here (align, then advance)
     * double-counted the gap in the time-of-day and put the island a
     * whole gap ahead of the device, which is how "First light" fired
     * at 11:56 PM (v1.8.2). The align inside advanceToNow is a no-op
     * unless the device clock itself changed.
     *
     * <p>v1.8.11 pause: while {@link CodexPrefs#isPaused} is true this
     * is a no-op — sim time is frozen and the anchor is left exactly
     * where it was, so no wall time accrues as owed sim time. On the
     * first call after a resume, {@link #reconcilePauseLocked(long)}
     * shifts the anchor forward by the paused wall span first, so the
     * paused span is never caught up.
     */
    /** True while a long catch-up is running; lets the main thread avoid waiting on LOCK. */
    public static volatile boolean catchingUp;

    public static void advanceToNow() {
        // v2.0: at ten island days per real day a long absence is a lot
        // of simulating. Do it one island day per lock hold, so the main
        // thread (screen, service start) never waits more than a moment.
        // Holding the lock for the whole catch-up froze the app and got
        // the background service killed after a few weeks away.
        long target = System.currentTimeMillis();
        for (int guard = 0; guard < 366; guard++) {
            long upTo;
            synchronized (LOCK) {
                Sim s = simLocked();
                if (appContext != null && CodexPrefs.isPaused(appContext)) break;
                final long dayMs = Sim.DAY_MINUTES * s.wallMsPerMinute();
                if (target - s.speedAnchorWallMillis <= 2 * dayMs) break;
                catchingUp = true;
                upTo = s.speedAnchorWallMillis + dayMs;
                s.advanceToNow(upTo);
            }
            Thread.yield();
        }
        catchingUp = false;
        synchronized (LOCK) {
            Sim s = simLocked();
            long now = System.currentTimeMillis();
            if (appContext != null && CodexPrefs.isPaused(appContext)) {
                // Frozen: do not advance, do not move the anchor, do not
                // align — the island clock freezes with the sim.
                return;
            }
            reconcilePauseLocked(now);
            // The backwards-clock guard is on the anchor (wall time).
            if (now < s.speedAnchorWallMillis) {
                Log.w(TAG, "advanceToNow: wall clock went backwards by "
                        + ((s.speedAnchorWallMillis - now) / 60000L) + " real min; ignoring");
                return;
            }
            long before = s.elapsedMinutes;
            s.advanceToNow(now);
            long advanced = s.elapsedMinutes - before;
            // v2.0: back to real time, once. An island from before the
            // speed switch was running fast; the time away is caught up
            // at that speed (above), and from here it keeps real time
            // unless Pedro switches it back under More.
            if (appContext != null) {
                android.content.SharedPreferences sp = appContext.getSharedPreferences("castaway-extras", Context.MODE_PRIVATE);
                if (!sp.getBoolean("speed-real-time-default", false)) {
                    if (s.timeScale != 1) { s.setTimeScale(now, 1); saveLocked(); }
                    sp.edit().putBoolean("speed-real-time-default", true).apply();
                }
            }
            if (advanced > 0) {
                Log.i(TAG, "advanceToNow: advanced " + advanced + " min; now day "
                        + (s.dayNumber() + 1) + " " + s.hourOfDay() + ":"
                        + String.format("%02d", s.minuteOfDay() % 60));
            }
        }
    }

    /**
     * The pause/resume entry point (v1.8.11). All pause changes go
     * through here — never through {@link CodexPrefs#setPaused}
     * directly — so the time anchor is shifted at the moment of
     * resume. Pausing only sets the flag (the start wall time is
     * recorded by CodexPrefs); resuming shifts
     * {@code speedAnchorWallMillis} forward by (now - pauseStart) and
     * clears the recorded start, so the paused wall span is never
     * owed as sim time. {@code speedAnchorElapsedMinutes} is untouched
     * (it always equals {@code elapsedMinutes}, which does not move).
     * A no-op when the flag already has the requested value. Safe to
     * call before the world is loaded: resume with no world just
     * clears the flag/start, and the next load anchors fresh.
     */
    public static void setPaused(boolean paused) {
        synchronized (LOCK) {
            if (appContext == null) {
                Log.w(TAG, "setPaused: SimStore.init() not called");
                return;
            }
            if (CodexPrefs.isPaused(appContext) == paused) {
                return;
            }
            if (paused) {
                CodexPrefs.setPaused(appContext, true);
                Log.i(TAG, "sim paused");
                return;
            }
            CodexPrefs.setPaused(appContext, false);
            if (sim != null) {
                reconcilePauseLocked(System.currentTimeMillis());
            } else {
                // No world loaded yet: nothing to shift; drop the stale
                // start so a later world does not inherit the span.
                CodexPrefs.clearPauseStartedMs(appContext);
            }
            Log.i(TAG, "sim resumed");
        }
    }

    /**
     * Consume a recorded pause-start (LOCK held, sim loaded): shift the
     * wall anchor forward by the paused span so that span is never
     * owed as sim time, then clear the start. Called from
     * {@link #advanceToNow()} (covers a resume that happened while the
     * process was dead, or a flag cleared outside {@link #setPaused})
     * and from {@link #setPaused(boolean)} itself. No-op when no start
     * is recorded.
     */
    private static void reconcilePauseLocked(long now) {
        if (appContext == null || sim == null) {
            return;
        }
        long start = CodexPrefs.pauseStartedMs(appContext);
        if (start <= 0) {
            return;
        }
        long shift = now - start;
        if (shift > 0) {
            sim.speedAnchorWallMillis += shift;
            Log.i(TAG, "resume: shifted time anchor forward by "
                    + (shift / 60000L) + " min (paused span not counted)");
        }
        CodexPrefs.clearPauseStartedMs(appContext);
    }

    /** The world's seed, for the Codex World section (seed row). */
    public static long seed() {
        synchronized (LOCK) {
            return simLocked().seed;
        }
    }

    /**
     * Reload the world from disk, discarding unsaved in-memory state.
     * Returns false (and keeps the in-memory world) when there is
     * nothing saved to load or the file is unreadable — a bad reload
     * must never nuke a live world.
     */
    public static boolean reload() {
        synchronized (LOCK) {
            File stateFile;
            try {
                stateFile = stateFile();
            } catch (Exception e) {
                Log.e(TAG, "reload: no state file", e);
                return false;
            }
            if (stateFile == null || !stateFile.exists()) return false;
            try {
                Sim loaded = Sim.loadFromFile(stateFile.toPath());
                sim = loaded;
                Log.i(TAG, "reloaded state from disk: day " + (sim.dayNumber() + 1)
                        + ", " + sim.aliveCount() + " alive, log "
                        + sim.log.size() + " entries");
                return true;
            } catch (Exception e) {
                Log.e(TAG, "reload failed, keeping in-memory world", e);
                return false;
            }
        }
    }

    /**
     * Start a fresh world (random seed), replacing the current one.
     * The old world is gone — callers confirm first.
     */
    public static void resetWorld() {
        synchronized (LOCK) {
            sim = Sim.createDefault();
            sim.alignClockToDevice();
            saveLocked();
            Log.i(TAG, "reset world, new seed " + sim.seed);
        }
    }

    /** Start a fresh world with the given seed, replacing the current one. */
    public static void resetWorld(long seed) {
        synchronized (LOCK) {
            sim = Sim.create(seed, System.currentTimeMillis());
            sim.alignClockToDevice();
            saveLocked();
            Log.i(TAG, "reset world with seed " + seed);
        }
    }

    /** Epoch ms the user last looked (persisted separately). 0 = never. */
    public static long lastViewedMs() {
        SharedPreferences prefs = prefs();
        return prefs == null ? 0L : prefs.getLong(KEY_LAST_VIEWED_MS, 0L);
    }

    /** Set lastViewedMs to now. */
    public static void markViewed() {
        SharedPreferences prefs = prefs();
        if (prefs != null) {
            prefs.edit().putLong(KEY_LAST_VIEWED_MS, System.currentTimeMillis()).apply();
        }
    }

    /**
     * Log entries after the given epoch time (strictly after — an entry
     * stamped exactly at that instant is not included). Returns a copy, so
     * the caller can iterate it without holding {@link #LOCK}.
     */
    /** The speed the island is running at: 1 = real time, Sim.TIME_SCALE = fast. */
    public static int speed() {
        synchronized (LOCK) { return simLocked().timeScale; }
    }

    /** Switch speed. Whatever is owed at the old speed is lived first, so the island clock never jumps. */
    public static void setSpeed(int scale) {
        advanceToNow();
        synchronized (LOCK) {
            Sim s = simLocked();
            s.setTimeScale(Math.max(System.currentTimeMillis(), s.speedAnchorWallMillis), scale);
            saveLocked();
        }
    }

    public static List<EventLog.Entry> eventsSince(long epochMs) {
        synchronized (LOCK) {
            Sim s = simLocked();
            // v2.0: island time runs Sim.TIME_SCALE times faster than
            // ours, so count back from now rather than forward from the start.
            long minute = Math.max(0, s.elapsedMinutes
                    - Math.max(0, System.currentTimeMillis() - epochMs) / s.wallMsPerMinute());
            // EventLog.since() is inclusive ("from a minute onwards");
            // minute + 1 gives strictly-after semantics.
            return new ArrayList<>(s.log.since(minute + 1));
        }
    }

    // ---- internals (all called with LOCK held) ----

    private static Sim simLocked() {
        if (sim != null) return sim;
        File stateFile = stateFile();
        if (stateFile != null && stateFile.exists()) {
            try {
                sim = Sim.loadFromFile(stateFile.toPath());
                // v1.8.2: NO align on load. The old load-time align shifted
                // the offset while elapsed was still stale, and the next
                // advanceToNow then advanced by the gap as well — the island
                // ended up a whole gap ahead of the device ("First light"
                // at 11:56 PM). advanceToNow() runs before the first render
                // (onCreate/onResume) and aligns after advancing, so the
                // world still reads the device time on open.
                Log.i(TAG, "loaded state: day " + (sim.dayNumber() + 1)
                        + ", " + sim.aliveCount() + " alive, log "
                        + sim.log.size() + " entries");
                return sim;
            } catch (Exception e) {
                // Corrupt/unreadable state must not brick the app: fall
                // through to a fresh world (the corrupt file is left on
                // disk for diagnosis; the next save overwrites it).
                Log.e(TAG, "state file unreadable, starting a fresh world", e);
            }
        }
        sim = Sim.createDefault();
        // v1.6: a fresh world starts at the device local time-of-day.
        sim.alignClockToDevice();
        Log.i(TAG, "created fresh world, seed " + sim.seed);
        return sim;
    }

    private static void saveLocked() {
        if (sim == null || appContext == null) return;
        File dir = appContext.getFilesDir();
        Path tmp = new File(dir, STATE_TMP).toPath();
        Path live = new File(dir, STATE_FILE).toPath();
        try {
            Files.write(tmp, sim.toJson().getBytes(StandardCharsets.UTF_8));
            try {
                Files.move(tmp, live, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, live, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            Log.e(TAG, "failed to save state", e);
        }
    }

    private static File stateFile() {
        if (appContext == null) {
            throw new IllegalStateException("SimStore.init() not called");
        }
        return new File(appContext.getFilesDir(), STATE_FILE);
    }

    private static SharedPreferences prefs() {
        if (appContext == null) {
            Log.w(TAG, "SimStore.init() not called; lastViewedMs unavailable");
            return null;
        }
        return appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
}

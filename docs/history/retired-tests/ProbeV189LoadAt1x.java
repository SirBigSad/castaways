package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.8.9 real-time probe — the Control dock and the speed layer are
 * gone (Pedro, Nov 28 ~2:48 PM: "We can get rid of the time change
 * bar"), so the time layer they stood on must be proved again with a
 * virtual wall clock. Replaces ProbeV188Speed, which is deleted.
 * Drives {@link Sim#advanceToNow} with fake "now" instants; no real
 * time passes.
 *
 * <p>Proves:
 * <ul>
 *   <li>a v1.8.8 save that was PAUSED (saved "speed" 0) loads playing
 *       at 1x: the gap since its anchor is caught up at 1x by the
 *       first advanceToNow, and the island clock moves with it — it
 *       is never stuck paused;</li>
 *   <li>a v1.8.8 save that was at 2x/4x/8x (saved "speed" 4) loads
 *       playing at 1x: the same gap advances 1:1, not 4:1;</li>
 *   <li>a fresh world runs at 1x, and the 366-sim-day per-call
 *       catch-up cap still applies and is progressive;</li>
 *   <li>determinism: same seed, same advanceToNow schedule, gives
 *       byte-identical logs (the 1x align is part of the schedule,
 *       so both arms use it);</li>
 *   <li>legacy saves (no anchor keys at all) still load with a
 *       zero-jump anchor and advance 1:1.</li>
 * </ul>
 *
 * <p>NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeV189LoadAt1x {

    /** 2026-11-27 08:00 UTC — the ProbeV182 epoch, so the wall clock
     *  and the island clock agree at elapsed 0 (START_HOUR 08:00) and
     *  the 1x align is a no-op unless the test moves it. */
    private static final long START_EPOCH = 1795766400000L;
    private static final long MIN = 60_000L;
    private static final long DAY_MS = 1440L * MIN;

    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    public static void main(String[] args) throws Exception {
        pausedSaveLoadsAt1x();
        atSpeedSaveLoadsAt1x();
        freshWorldIs1x();
        catchUpCap();
        determinism();
        legacySaveLoadsAt1x();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------- paused save

    /** A v1.8.8 world saved while paused (speed 0, resume 4x). */
    private static void pausedSaveLoadsAt1x() {
        Sim a = Sim.create(20261127L, START_EPOCH);
        a.advance(120); // 2 sim-hours; the anchor sits at START + 120 min
        check(a.elapsedMinutes == 120, "setup: elapsed must be 120, got " + a.elapsedMinutes);
        long anchor = a.speedAnchorWallMillis;
        check(anchor == START_EPOCH + 120L * MIN,
                "setup: anchor must be START + 120 min, got " + anchor);

        // The v1.8.8 save as it was written: speed 0, resume 4.
        Map<String, Object> saved = a.toJsonMap();
        saved.put("speed", 0L);
        saved.put("speedBeforePause", 4L);
        Sim b = Sim.fromJsonMap(new HashMap<>(saved));
        check(b.elapsedMinutes == 120, "paused save must keep elapsed 120, got " + b.elapsedMinutes);
        check(b.speedAnchorWallMillis == anchor,
                "paused save must keep the anchor, got " + b.speedAnchorWallMillis);
        check(b.speedAnchorElapsedMinutes == 120,
                "paused save must keep anchor elapsed 120, got " + b.speedAnchorElapsedMinutes);

        // The gap since the anchor is caught up at 1x — NOT frozen.
        b.advanceToNow(anchor + 60L * MIN);
        check(b.elapsedMinutes == 180,
                "paused save must advance 1:1 (+60), got " + b.elapsedMinutes);
        check(b.minuteOfDay() == deviceMinuteOf(anchor + 60L * MIN),
                "paused save island clock must land on the device time after catch-up");
        b.advanceToNow(anchor + 120L * MIN);
        check(b.elapsedMinutes == 240,
                "paused save must keep playing at 1x (+60 more), got " + b.elapsedMinutes);
        System.out.println("paused save: 0 -> 120 -> 180 -> 240 at 1x (never stuck paused)");
    }

    // ------------------------------------------------------ at-speed save

    /** A v1.8.8 world saved while running at 4x. */
    private static void atSpeedSaveLoadsAt1x() {
        Sim a = Sim.create(20261127L, START_EPOCH);
        a.advance(120);
        long anchor = a.speedAnchorWallMillis;

        Map<String, Object> saved = a.toJsonMap();
        saved.put("speed", 4L);
        saved.put("speedBeforePause", 4L);
        Sim b = Sim.fromJsonMap(new HashMap<>(saved));
        check(b.elapsedMinutes == 120, "4x save must keep elapsed 120, got " + b.elapsedMinutes);

        // 60 wall-min after the anchor: +60 sim-min, NOT +240.
        b.advanceToNow(anchor + 60L * MIN);
        check(b.elapsedMinutes == 180,
                "4x save must advance 1:1 (+60, not +240), got " + b.elapsedMinutes);
        System.out.println("4x save: 120 -> 180 at 1x (speed key ignored on load)");
    }

    // ---------------------------------------------------------- fresh 1x

    private static void freshWorldIs1x() {
        Sim sim = Sim.create(20261127L, START_EPOCH);
        sim.advanceToNow(START_EPOCH + 60L * MIN);
        check(sim.elapsedMinutes == 60, "fresh world: 60 wall-min must advance 60, got " + sim.elapsedMinutes);
        sim.advanceToNow(START_EPOCH + 600L * MIN);
        check(sim.elapsedMinutes == 600, "fresh world: 600 wall-min must advance 600, got " + sim.elapsedMinutes);
        System.out.println("fresh world: 60 then 600 wall-min = 60 then 600 sim-min at 1x");
    }

    // ---------------------------------------------------------- catch-up

    private static void catchUpCap() {
        Sim sim = Sim.create(20261127L, START_EPOCH);
        // 400 wall-days owed; the cap is 366 sim-days per call.
        sim.advanceToNow(START_EPOCH + 400L * DAY_MS);
        check(sim.elapsedMinutes == 366L * Sim.DAY_MINUTES,
                "cap: first catch-up must advance exactly 366 sim-days, got "
                        + (sim.elapsedMinutes / Sim.DAY_MINUTES) + " days");
        sim.advanceToNow(START_EPOCH + 400L * DAY_MS);
        check(sim.elapsedMinutes == 400L * Sim.DAY_MINUTES,
                "cap: second catch-up must finish the remaining 34 sim-days, got "
                        + (sim.elapsedMinutes / Sim.DAY_MINUTES) + " days");
        System.out.println("cap: 400 sim-days owed -> 366 then 34 (progressive, nothing discarded)");
    }

    // ------------------------------------------------------- determinism

    private static List<String> logSignature(Sim sim) {
        List<String> out = new ArrayList<>();
        for (EventLog.Entry e : sim.log.entries()) {
            out.add(e.minute + "|" + e.category + "|" + e.personId + "|" + e.text);
        }
        return out;
    }

    private static void determinism() {
        final long seed = 20261127L;
        final long total = 7L * Sim.DAY_MINUTES; // 10080 sim-minutes
        Sim a = Sim.create(seed, START_EPOCH);
        Sim b = Sim.create(seed, START_EPOCH);
        for (long t = 60L * MIN; t <= total * MIN; t += 60L * MIN) {
            a.advanceToNow(START_EPOCH + t);
            b.advanceToNow(START_EPOCH + t);
        }
        check(a.elapsedMinutes == total && b.elapsedMinutes == total,
                "determinism setup: both arms must total " + total + ", got "
                        + a.elapsedMinutes + "/" + b.elapsedMinutes);
        List<String> sigA = logSignature(a);
        List<String> sigB = logSignature(b);
        check(sigA.equals(sigB), "determinism: identical schedules must give identical logs ("
                + sigA.size() + " vs " + sigB.size() + " entries)");
        check(a.aliveCount() == b.aliveCount(),
                "determinism: alive counts must match (" + a.aliveCount()
                        + "/" + b.aliveCount() + ")");
        check(a.rng.getState() == b.rng.getState(),
                "determinism: world RNG state must match");
        check(a.thoughtRng.getState() == b.thoughtRng.getState(),
                "determinism: thought RNG state must match");
        check(a.ecologyRng.getState() == b.ecologyRng.getState(),
                "determinism: ecology RNG state must match");
        System.out.println("determinism: 7d, same 1x schedule twice, " + sigA.size()
                + " log entries byte-identical, " + a.aliveCount() + " alive");
    }

    // --------------------------------------------------------- legacy save

    private static void legacySaveLoadsAt1x() {
        Sim a = Sim.create(20261127L, START_EPOCH);
        a.advance(120);
        Map<String, Object> legacy = new HashMap<>(a.toJsonMap());
        legacy.remove("speedAnchorWallMillis");
        legacy.remove("speedAnchorElapsedMinutes");
        Sim c = Sim.fromJsonMap(legacy);
        long legacyAnchor = c.startEpochMillis + c.elapsedMinutes * 60_000L;
        check(c.speedAnchorWallMillis == legacyAnchor,
                "legacy anchor must be startEpoch + elapsed (1:1 clock), got " + c.speedAnchorWallMillis);
        check(c.speedAnchorElapsedMinutes == c.elapsedMinutes,
                "legacy anchor elapsed must equal elapsed");
        c.advanceToNow(legacyAnchor + 60L * MIN);
        check(c.elapsedMinutes == 180, "legacy world must advance 1:1 (+60), got " + c.elapsedMinutes);
        System.out.println("legacy save: zero-jump anchor, 120 -> 180 at 1x");
    }

    private static int deviceMinuteOf(long epochMs) {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(epochMs);
        return cal.get(java.util.Calendar.HOUR_OF_DAY) * 60
                + cal.get(java.util.Calendar.MINUTE);
    }
}

package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * v1.8.2 fix-release probe: time-of-day coherence.
 *
 * <p>NOT shipped in the APK — lives in sim/test/. Run on a /tmp copy
 * of the tree: {@code cd sim && javac --release 17 -d /tmp/v182time
 * $(find src test -name '*.java') && java -cp /tmp/v182time
 * com.castaway.sim.engine.ProbeV182TimeOfDay}
 *
 * <p>Pedro's 5:52 AM bug report: "First light" at 11:56 PM, day
 * summaries stamped at 11 PM, people active at 3–4 AM, the front
 * page saying "(night)" at 5:50 AM while the log said "First light".
 * The root cause was the clock double-count: SimStore aligned the
 * island clock BEFORE advancing the catch-up gap, so the island ended
 * up exactly the gap ahead of the device and dawn systems fired at
 * true-night hours. The fix is Sim.advanceToNow (advance first, then
 * align). This probe gates it:
 * <ul>
 *   <li>T1 — clock invariant (staged): after a 400-minute service gap
 *       driven through advanceToNow(fakeNow), the island time-of-day
 *       equals the fake device time-of-day exactly — not the gap ahead
 *       — and exactly 400 minutes advanced. A second, 1500-minute gap
 *       (over a day boundary) checks the same.</li>
 *   <li>T2 — dawn language (live, 5 seeds x 3d): every rendered log
 *       line containing "first light" renders at hour 6–8 (true dawn;
 *       night is hour &lt; 6). Hour 5 is pre-dawn, not first light.</li>
 *   <li>T3 — day summaries (live, 5 seeds x 30d): raft day-summary
 *       lines ("worked on the raft all day", "spent the day on the
 *       raft", "went badly") render in daylight hours 6–21,
 *       never at night.</li>
 *   <li>T4 — build starts (live, same runs): "has started building a
 *       raft" renders in daylight hours 6–17 — nobody starts a big
 *       build at night.</li>
 *   <li>T5 — night activity (live, 5 seeds x 3d): no waking-category
 *       log line (MIND, SOCIAL, CRAFT, DIALOGUE, MOMENT) renders at
 *       hour 0–4, except lines by the night watcher (kept awake on
 *       TEND_FIRE by NightSenses) and dream entries (DREAM category,
 *       not counted here). This is the rendered-hours twin of
 *       ProbeSleepCoherence, which checks the write-time activity —
 *       the two together catch both the sleep leak and the clock
 *       shift that exposes it at the wrong hour.</li>
 * </ul>
 */
public final class ProbeV182TimeOfDay {

    // 2026-11-27 08:00 UTC — deliberately 08:00, not the midnight epoch
    // the other probes use. The island starts at START_HOUR 08:00, so
    // the wall clock and the island clock must agree at elapsed 0, or
    // advanceToNow's align would shift every render by the 8-hour
    // START_HOUR difference and the hour checks below would measure
    // the probe's own epoch, not the sim. (Proven the hard way: with
    // the midnight epoch the gap align set offset 960 and a 09:00
    // morning summary rendered at 01:00.)
    private static final long START_EPOCH = 1795766400000L;
    private static final long[] SEEDS = {20261127L, 7L, 42L, 99L, 1234L};
    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    private static int deviceMinuteOf(long epochMs) {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(epochMs);
        return cal.get(java.util.Calendar.HOUR_OF_DAY) * 60
                + cal.get(java.util.Calendar.MINUTE);
    }

    public static void main(String[] args) {
        // ---- T1: clock invariant across a service gap ----
        Sim sim = Sim.create(20261127L, START_EPOCH);
        sim.advance(1440); // one full day, service alive
        int beforeMinute = sim.minuteOfDay();
        long beforeElapsed = sim.elapsedMinutes;
        long fakeNow = sim.currentTimeMillis() + 400L * 60_000L;
        sim.advanceToNow(fakeNow);
        check(sim.elapsedMinutes - beforeElapsed == 400,
                "T1: 400-min gap advanced " + (sim.elapsedMinutes - beforeElapsed) + " min, expected 400");
        check(sim.minuteOfDay() == deviceMinuteOf(fakeNow),
                "T1: after a 400-min gap the island reads " + sim.hourOfDay() + ":"
                        + String.format("%02d", sim.minuteOfDay() % 60)
                        + " but the device reads minute " + deviceMinuteOf(fakeNow)
                        + " (old align-then-advance order lands a whole gap ahead)");
        // A gap over a day boundary.
        long fakeNow2 = sim.currentTimeMillis() + 1500L * 60_000L;
        sim.advanceToNow(fakeNow2);
        check(sim.minuteOfDay() == deviceMinuteOf(fakeNow2),
                "T1b: after a 1500-min gap the island reads minute " + sim.minuteOfDay()
                        + " but the device reads " + deviceMinuteOf(fakeNow2));

        // ---- T2–T5: live runs ----
        int firstLightBad = 0;
        int daySummaryBad = 0;
        int raftStartBad = 0;
        int nightActivityBad = 0;
        List<String> samples = new ArrayList<>();
        for (long seed : SEEDS) {
            Sim s = Sim.create(seed, START_EPOCH);
            s.advance(1 * 1440);
            // Pedro's overnight case: the service died and the app
            // caught up 400 minutes later. With the v1.8.2 clock fix
            // the catch-up must not manufacture night activity — the
            // island time after advanceToNow is the device time, and
            // dawn systems fire at dawn, not at true-night hours.
            s.advanceToNow(s.currentTimeMillis() + 400L * 60_000L);
            s.advance(2 * 1440);
            int watcher = s.nightSenses == null ? -1 : s.nightSenses.lastWatcherId;
            for (EventLog.Entry e : s.log.entries()) {
                if (e.text == null) continue;
                int h = s.hourOfMinute(e.minute);
                String low = e.text.toLowerCase();
                if (low.contains("first light")) {
                    if (h < 6 || h > 8) {
                        firstLightBad++;
                        if (samples.size() < 5) samples.add("seed " + seed + " h" + h + ": " + e.text);
                    }
                }
                if (low.contains("worked on the raft all day")
                        || low.contains("spent the day on the raft")
                        || low.contains("went badly")) {
                    if (h < 6 || h > 21) {
                        daySummaryBad++;
                        if (samples.size() < 10) samples.add("seed " + seed + " h" + h + ": " + e.text);
                    }
                }
                if (low.contains("has started building a raft")) {
                    if (h < 6 || h > 17) {
                        raftStartBad++;
                        if (samples.size() < 15) samples.add("seed " + seed + " h" + h + ": " + e.text);
                    }
                }
                // T5: waking-category lines rendered in the small hours.
                if (h < 5 && e.personId >= 0 && e.personId != watcher) {
                    String cat = String.valueOf(e.category);
                    if (cat.equals("MIND") || cat.equals("SOCIAL") || cat.equals("CRAFT")
                            || cat.equals("DIALOGUE") || cat.equals("MOMENT")) {
                        nightActivityBad++;
                        if (samples.size() < 20) samples.add("seed " + seed + " h" + h + " " + cat + ": " + e.text);
                    }
                }
            }
            // Longer run for the raft checks (raft work takes days to start).
            s.advance(27 * 1440);
            for (EventLog.Entry e : s.log.entries()) {
                if (e.text == null) continue;
                int h = s.hourOfMinute(e.minute);
                String low = e.text.toLowerCase();
                if (low.contains("worked on the raft all day")
                        || low.contains("spent the day on the raft")
                        || low.contains("went badly")) {
                    if (h < 6 || h > 21) {
                        daySummaryBad++;
                        if (samples.size() < 25) samples.add("seed " + seed + " h" + h + ": " + e.text);
                    }
                }
                if (low.contains("has started building a raft")) {
                    if (h < 6 || h > 17) {
                        raftStartBad++;
                        if (samples.size() < 30) samples.add("seed " + seed + " h" + h + ": " + e.text);
                    }
                }
            }
        }
        for (String smp : samples) System.out.println("  sample: " + smp);
        check(firstLightBad == 0, "T2: " + firstLightBad + " 'first light' lines render outside hour 6-8");
        check(daySummaryBad == 0, "T3: " + daySummaryBad + " raft day-summary lines render outside hour 6-21");
        check(raftStartBad == 0, "T4: " + raftStartBad + " raft starts render outside hour 6-17");
        check(nightActivityBad == 0, "T5: " + nightActivityBad + " waking-category lines render at hour 0-4 (not the watcher)");

        System.out.println(failures == 0
                ? "TIME-OF-DAY PROBE DONE"
                : "TIME-OF-DAY PROBE FAILED: " + failures + " checks failed");
        if (failures > 0) System.exit(1);
    }
}

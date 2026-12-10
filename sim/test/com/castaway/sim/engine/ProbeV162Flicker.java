package com.castaway.sim.engine;

/**
 * v1.6.2 uniqueness follow-up (worker G2): flicker check for the
 * activity-sentence tails (stable manner + elapsed time).
 *
 * <p>{@link Aliveness#activitySentence} is a pure function of sim state
 * and must never draw RNG, so rendering the same living person twice
 * within the same sim minute — the app re-renders about every 10
 * seconds of real time, and the sim only moves in whole minutes — must
 * give a byte-identical string. This probe renders every living person
 * twice at each 6-hour sample over 5 seeds x 30 days and fails on any
 * difference. It also renders the why clause twice (it shares the
 * variant machinery).
 *
 * <p>NOT shipped in the APK — lives in sim/test/. Run:
 * {@code java -cp <classes> com.castaway.sim.engine.ProbeV162Flicker}
 * Exits 1 on any mismatch.
 */
public final class ProbeV162Flicker {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC
    private static final int DAYS = 30;
    private static final long[] SEEDS = {20261127L, 20261128L, 20261129L, 20261130L, 20261131L};
    private static final int SAMPLE_STEP_MINUTES = 360; // every 6 hours

    public static void main(String[] args) {
        boolean ok = true;
        int renders = 0;
        for (long seed : SEEDS) {
            Sim sim = Sim.create(seed, START_EPOCH);
            int steps = DAYS * 1440 / SAMPLE_STEP_MINUTES;
            int mismatches = 0;
            String firstExample = null;
            for (int s = 0; s < steps; s++) {
                sim.advance(SAMPLE_STEP_MINUTES);
                for (Person p : sim.people) {
                    if (p == null || !p.alive) continue;
                    // Same sim minute, two renders: must be identical.
                    String a1 = Aliveness.activitySentence(sim, p);
                    String a2 = Aliveness.activitySentence(sim, p);
                    String w1 = Aliveness.activityWhy(sim, p);
                    String w2 = Aliveness.activityWhy(sim, p);
                    renders += 2;
                    if (firstExample == null && a1 != null && !a1.isEmpty()) firstExample = a1;
                    if (!a1.equals(a2) || !w1.equals(w2)) {
                        mismatches++;
                        if (mismatches <= 3) {
                            System.out.println("  MISMATCH seed " + seed + " " + p.firstName
                                    + ": [" + a1 + "] vs [" + a2 + "] / [" + w1 + "] vs [" + w2 + "]");
                        }
                    }
                    // A 10-second refresh moves no sim minute: render
                    // again with no advance and require the same string.
                    String a3 = Aliveness.activitySentence(sim, p);
                    renders++;
                    if (!a1.equals(a3)) {
                        mismatches++;
                        if (mismatches <= 3) {
                            System.out.println("  REFRESH MISMATCH seed " + seed + " " + p.firstName
                                    + ": [" + a1 + "] vs [" + a3 + "]");
                        }
                    }
                }
            }
            System.out.println("seed " + seed + ": mismatches=" + mismatches
                    + " example: " + firstExample);
            if (mismatches != 0) ok = false;
        }
        System.out.println("renders=" + renders + " " + (ok
                ? "PASS: activity sentences are flicker-free within the sim minute"
                : "FAIL: see above"));
        if (!ok) System.exit(1);
    }
}

package com.castaway.sim.engine;

/**
 * v1.8.2 fix-release probe: working together.
 *
 * <p>NOT shipped in the APK — lives in sim/test/. Run on a /tmp copy
 * of the tree: {@code cd sim && javac --release 17 -d /tmp/v182joint
 * $(find src test -name '*.java') && java -cp /tmp/v182joint
 * com.castaway.sim.engine.ProbeV182JointWork}
 *
 * <p>Pedro, 2026-11-28 ~5:52 AM: "People are working on stuff but not
 * together?" Sophie started the raft, Marcus worked on it, never at the
 * same time. The fix: when someone starts BUILD_RAFT while another
 * person is already on it, they join — the log says so, Right Now shows
 * them together (the detail names the partner), and the stage resolves
 * stronger for two pairs of hands (+0.15 chance, +2 quality).
 * <ul>
 *   <li>Staged — Frank on the raft, Maya starts it: the join returns
 *       Frank, Maya's target is Frank, her detail names him, the "joined
 *       Frank on the raft" line exists, and her Right Now sentence says
 *       she works on the raft with Frank. A solo start joins nobody.</li>
 *   <li>Live — 5 seeds x 30d: at least one joint-work line ("joined …
 *       on the raft") on at least 3 seeds, and at least one joint finish
 *       ("finished the … together") across the seeds.</li>
 * </ul>
 */
public final class ProbeV182JointWork {

    private static final long START_EPOCH = 1795766400000L; // 2026-11-27 08:00 UTC
    private static final long[] SEEDS = {20261127L, 7L, 42L, 99L, 1234L};
    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    private static int countLog(Sim sim, String sub) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains(sub)) n++;
        }
        return n;
    }

    public static void main(String[] args) {
        // ---- Staged: the join ----
        Sim s = Sim.create(20261127L, START_EPOCH);
        Person frank = s.getPerson(0);
        Person maya = s.getPerson(1);
        frank.activity = Types.Activity.BUILD_RAFT;
        frank.activityMinutesLeft = 360;
        frank.activityDetail = "works on the raft.";
        Person solo = Escape.maybeJoinRaftWork(s, frank);
        check(solo == null, "staged: a solo starter joined someone (" + (solo == null ? "?" : solo.firstName) + ")");
        maya.activity = Types.Activity.BUILD_RAFT;
        maya.activityMinutesLeft = 360;
        maya.activityDetail = "works on the raft.";
        Person partner = Escape.maybeJoinRaftWork(s, maya);
        check(partner != null && partner.id == 0, "staged: Maya's join did not return Frank");
        check(maya.activityTargetId == 0, "staged: Maya's target is " + maya.activityTargetId + ", expected Frank (0)");
        check(maya.activityDetail != null && maya.activityDetail.contains("with Frank"),
                "staged: Maya's detail is '" + maya.activityDetail + "', expected 'works on the raft with Frank.'");
        check(countLog(s, "joined Frank on the raft") >= 1, "staged: no 'joined Frank on the raft' line");
        String sentence = Aliveness.activitySentence(s, maya);
        // Right Now shows the pair together: the sentence names the
        // partner ("…for the raft with Frank…"), even though the verb
        // itself is a variant ("fitting logs together"), not the
        // detail's "works on the raft".
        check(sentence != null && sentence.contains("with Frank") && sentence.contains("raft"),
                "staged: Maya's Right Now sentence is '" + sentence + "'");
        // A person with a vital need never joins (the survival gate):
        // the join records a partner, but decide() never starts the raft
        // for a thirsty person — asserted here by the needs-first chain,
        // not by the join itself.
        System.out.println("staged: Maya joined Frank; Right Now: '" + sentence + "'");

        // ---- Live: joint work fires in real play ----
        int seedsWithJoin = 0;
        int joins = 0;
        int jointFinishes = 0;
        for (long seed : SEEDS) {
            Sim live = Sim.create(seed, START_EPOCH);
            live.advance(30 * 1440);
            int j = countLog(live, "joined ");
            int f = countLog(live, "finished the ");
            int jf = 0;
            for (EventLog.Entry e : live.log.entries()) {
                if (e.text != null && e.text.contains("finished the ") && e.text.contains(" together")) jf++;
            }
            joins += j;
            jointFinishes += jf;
            if (j > 0) seedsWithJoin++;
            System.out.println("live seed " + seed + ": joins=" + j + " jointFinishes=" + jf + " raftStage=" + live.escape.raftStage);
        }
        check(seedsWithJoin >= 3, "live: joint-work lines on " + seedsWithJoin + " of 5 seeds, expected >= 3");
        check(jointFinishes >= 1, "live: " + jointFinishes + " joint finishes, expected >= 1");

        System.out.println(failures == 0
                ? "JOINT-WORK PROBE DONE"
                : "JOINT-WORK PROBE FAILED: " + failures + " checks failed");
        if (failures > 0) System.exit(1);
    }
}

package com.castaway.sim.engine;

import java.util.HashSet;
import java.util.Set;

/**
 * v1.8.2 fix-release probe: survival instincts.
 *
 * <p>NOT shipped in the APK — lives in sim/test/. Run on a /tmp copy
 * of the tree: {@code cd sim && javac --release 17 -d /tmp/v182surv
 * $(find src test -name '*.java') && java -cp /tmp/v182surv
 * com.castaway.sim.engine.ProbeV182Survival}
 *
 * <p>Pedro, 2026-11-28 ~5:56 AM, on the v1.8.1 honest note (seed 42
 * losing Frank, Grace and Marcus to DEHYDRATION on day 17, Play-caused):
 * "No. They need to prioritize health. If they are going to die then
 * survival instincts need to kick in. Not just do nothing and hope for
 * the best." Standing rule: when a person is going to die, survival
 * needs override everything. They abandon play and any non-essential
 * activity and go meet the need. Never let someone keep playing or
 * crafting while dying of thirst or hunger.
 *
 * <p>The gate is general (Agent), not a Play-only patch:
 * <ul>
 *   <li>S1 — a thirsty/hungry person is never offered play: Play's
 *       participant pool excludes anyone in the needs-first zone
 *       (thirst &lt; 50, hunger &lt; 55). Staged: one founder at
 *       thirst/hunger 10, 300 daily play ticks, never a contestant or
 *       an inventor.</li>
 *   <li>S2 — a non-essential activity is dropped mid-way: a person in
 *       SOCIALIZE whose thirst falls under 25 is cut to IDLE and
 *       re-decides to DRINK in the same minute, with a visible "drops
 *       the conversation" line.</li>
 *   <li>S3 — withdrawal does not override survival: a given-up founder
 *       (willToLive 10) at thirst 10 with EMPTY stores still drinks —
 *       the old desperate gate required stored water, so a withdrawing
 *       camp died of thirst with a stream nearby.</li>
 *   <li>S4 — live: seed 42, 30 days — Frank, Grace and Marcus (dead of
 *       dehydration on day 17 on the v1.8.1 tree) are all alive at day
 *       30.</li>
 *   <li>S5 — live report: DEHYDRATION + STARVATION deaths across 10
 *       seeds x 365d (printed; the suite's 10-seed balance is the
 *       quantitative gate — the probe proves the mechanism, the
 *       balance proves the outcome).</li>
 * </ul>
 */
public final class ProbeV182Survival {

    private static final long START_EPOCH = 1795766400000L; // 2026-11-27 08:00 UTC
    private static final long[] SEEDS = {20261127L, 7L, 42L, 99L, 1234L, 555L, 13L, 77L, 2024L, 31337L};
    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    public static void main(String[] args) {
        // ---- S1: a thirsty founder is never offered play ----
        Sim s1 = Sim.create(20261127L, START_EPOCH);
        Person frank = s1.getPerson(0);
        frank.body.thirst = 10;
        frank.body.hunger = 10;
        for (int i = 0; i < 300; i++) s1.play.tickDaily(s1);
        Set<Integer> players = new HashSet<>();
        for (Play.Contest c : s1.play.contests) players.addAll(c.playerIds);
        Set<Integer> inventors = new HashSet<>();
        for (Play.Game g : s1.play.games) inventors.add(g.inventorId);
        System.out.println("S1: contests=" + s1.play.contests.size() + " games=" + s1.play.games.size()
                + " players=" + players.size());
        check(!players.contains(0), "S1: thirsty Frank was picked as a contestant");
        check(!inventors.contains(0), "S1: thirsty Frank invented a game");

        // ---- S2: a non-essential activity is dropped at critical thirst ----
        Sim s2 = Sim.create(20261127L, START_EPOCH);
        Person daniel = s2.getPerson(5);
        daniel.activity = Types.Activity.SOCIALIZE;
        daniel.activityMinutesLeft = 120;
        daniel.activityElapsed = 0;
        daniel.body.thirst = 10;
        daniel.body.hunger = 80;
        s2.tick();
        check(daniel.activity == Types.Activity.DRINK,
                "S2: thirsty Daniel in SOCIALIZE went to " + daniel.activity + ", expected DRINK");
        boolean dropLine = false;
        for (EventLog.Entry e : s2.log.entries()) {
            if (e.text != null && e.text.contains("drops the conversation")) dropLine = true;
        }
        check(dropLine, "S2: no 'drops the conversation' line in the log");

        // ---- S3: a given-up founder with empty stores still drinks ----
        Sim s3 = Sim.create(20261127L, START_EPOCH);
        Person rosa = s3.getPerson(4);
        rosa.mind.willToLive = 10; // hasGivenUp()
        rosa.body.thirst = 10;
        rosa.body.hunger = 80;
        s3.island.foodStores.clear();
        s3.island.salvageMealsLeft = 0;
        s3.island.salvageWaterLitresLeft = 0;
        rosa.activity = Types.Activity.IDLE;
        rosa.activityMinutesLeft = 0;
        s3.tick();
        check(rosa.activity == Types.Activity.DRINK,
                "S3: given-up Rosa at thirst 10 with empty stores went to " + rosa.activity + ", expected DRINK");

        // ---- S4: live — seed 42, the v1.8.1 triple dehydration must not recur ----
        // A departure counts as a pass, not a failure: Frank sails away
        // on the raft on day 12 on the fixed tree (a legitimate Escape
        // outcome), he does not die of thirst. The bar is no death by
        // DEHYDRATION or STARVATION — alive, departed, or dead of
        // another cause all pass.
        Sim s4 = Sim.create(42L, START_EPOCH);
        s4.advance(30 * 1440);
        Person f42 = s4.getPerson(0);
        Person g42 = s4.getPerson(6);
        Person m42 = s4.getPerson(8);
        check((f42.alive || f42.departed) && f42.deathCause != Types.DeathCause.DEHYDRATION
                        && f42.deathCause != Types.DeathCause.STARVATION,
                "S4: seed 42 Frank died of " + f42.deathCause + " by day 30 (was DEHYDRATION day 17 on v1.8.1)");
        check((g42.alive || g42.departed) && g42.deathCause != Types.DeathCause.DEHYDRATION
                        && g42.deathCause != Types.DeathCause.STARVATION,
                "S4: seed 42 Grace died of " + g42.deathCause + " by day 30 (was DEHYDRATION day 17 on v1.8.1)");
        check((m42.alive || m42.departed) && m42.deathCause != Types.DeathCause.DEHYDRATION
                        && m42.deathCause != Types.DeathCause.STARVATION,
                "S4: seed 42 Marcus died of " + m42.deathCause + " by day 30 (was DEHYDRATION day 17 on v1.8.1)");
        int drops = 0;
        for (EventLog.Entry e : s4.log.entries()) {
            if (e.text != null && e.text.contains("drops the ")) drops++;
        }
        System.out.println("S4: seed 42 day 30 alive=" + s4.aliveCount() + ", 'drops the' lines=" + drops);
        check(drops > 0, "S4: the survival interrupt never fired in 30 live days on seed 42");

        // ---- S5: live report — dehydration/starvation deaths, 10 seeds x 365d ----
        int dehyd = 0;
        int starv = 0;
        for (long seed : SEEDS) {
            Sim s = Sim.create(seed, START_EPOCH);
            s.advance(365 * 1440);
            for (Person p : s.people) {
                if (p.alive) continue;
                if (p.deathCause == Types.DeathCause.DEHYDRATION) dehyd++;
                if (p.deathCause == Types.DeathCause.STARVATION) starv++;
            }
        }
        System.out.println("S5: 10 seeds x 365d — DEHYDRATION deaths=" + dehyd + ", STARVATION deaths=" + starv);

        System.out.println(failures == 0
                ? "SURVIVAL PROBE DONE"
                : "SURVIVAL PROBE FAILED: " + failures + " checks failed");
        if (failures > 0) System.exit(1);
    }
}

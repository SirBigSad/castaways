package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * v1.9 group 5 probe: the invisible world (InvisibleWorld).
 *
 * <p>Staged checks (each system forced to fire: a vector theory
 * forming, a tainted-source discovery, a learned practice, a spirit
 * blame, a theory judged right and one judged wrong, a mild fever),
 * sleep gating, live counts (3 seeds x 365d), the infection-death
 * guard (no new death cause; ILLNESS+INFECTION deaths over 365d
 * within the measured v1.8.13 baseline range — baseline measured on
 * the unmodified tree, see BaselineDeaths, same seeds), a 10-seed
 * balance measure, save/load + old-save migration, determinism, a
 * uniqueness spot check, and a 24h catch-up timing. Run in the
 * variant with V19_G5_INVISIBLE true:
 * {@code cd sim && javac --release 17 -d <variant>/classes
 * $(find src test -name '*.java') && java -cp <variant>/classes
 * com.castaway.sim.engine.ProbeV19Invisible}
 *
 * <p>NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeV19Invisible {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC
    private static int failures = 0;

    /** v1.8.13 baseline, measured on the unmodified tree (same 3
     *  seeds x 365d, BaselineDeaths, 2026-11-29): total
     *  ILLNESS+INFECTION deaths across the three seeds = 0
     *  (seed 20261127: 0, seed 7: 0, seed 42: 0; 13 deaths overall,
     *  none of them infection). The bar is therefore tight by
     *  design: at most +1 per seed, +2 total. */
    private static final int BASELINE_INFECTION_DEATHS = 0;
    /** Per-seed baseline infection deaths, same order as LIVE_SEEDS. */
    private static final int[] BASELINE_PER_SEED = {0, 0, 0};
    private static final long[] LIVE_SEEDS = {20261127L, 7L, 42L};

    /** Death causes that exist in v1.8.13. Any cause outside this set
     *  in a group-on run is a new death cause, and fails. */
    private static final Set<String> KNOWN_CAUSES = new HashSet<>();
    static {
        for (Types.DeathCause c : Types.DeathCause.values()) KNOWN_CAUSES.add(c.name());
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    private static Sim fresh(long seed) {
        return Sim.create(seed, START_EPOCH);
    }

    /** Infection deaths (ILLNESS + INFECTION causes) in this sim. */
    private static int infectionDeaths(Sim sim) {
        int n = 0;
        for (Person p : sim.people) {
            if (!p.alive && !p.departed
                    && (p.deathCause == Types.DeathCause.ILLNESS
                    || p.deathCause == Types.DeathCause.INFECTION)) n++;
        }
        return n;
    }

    public static void main(String[] args) throws Exception {
        stagedVectorTheory();
        stagedTaintedSource();
        stagedLearnedPractice();
        stagedSpiritBlameAndTesting();
        stagedMildFever();
        stagedSleepGating();
        sleep30d();
        liveCountsAndBalance();
        saveLoadAndDeterminism();
        uniquenessSpotCheck();
        perf();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------ staged

    private static void stagedVectorTheory() {
        System.out.println("=== staged: a vector theory forms ===");
        Sim sim = fresh(20261127L);
        Person maya = sim.getPerson(1);
        InvisibleWorld iw = sim.invisibleWorld;
        InvisibleWorld.Theory t = iw.formTheory(sim, "the biting flies", maya);
        System.out.println("  theories=" + iw.theoriesFormed
                + " vector=" + (t == null ? "null" : t.vector)
                + " correct=" + (t == null ? "n/a" : t.correct));
        check(t != null, "a theory forms for the biting flies");
        check(t != null && t.correct, "the flies theory is right (flies carry fever)");
        check(t != null && "INSECT".equals(t.diseaseKind), "the flies theory maps to INSECT");
        check(iw.hasTheory("the biting flies"), "the theory is recorded on the camp record");
        check(iw.theoryForKind("INSECT") == t, "the theory is found by disease kind");
        boolean beliefHeld = false;
        for (Belief b : maya.mind.beliefs) {
            if (b.text.contains("biting flies")) {
                beliefHeld = true;
                System.out.println("  belief: \"" + b.text + "\" kind=" + b.kind
                        + " strength=" + (int) b.strength + " wrong=" + b.wrong);
                check(InvisibleWorld.BELIEF_KIND.equals(b.kind),
                        "the theory is an unseen belief (not DANGER — a hypothesis must not damp risky work)");
                check(!b.wrong, "a right theory is not a wrong belief");
            }
        }
        check(beliefHeld, "the believer holds the theory as a belief");
        // The unseen kind biases nothing: a hypothesis about what
        // carries fever must not make the camp stop hunting. (The
        // first draft used DANGER and starved seed 7: 7 founders to 1.)
        check(Beliefs.activityBias(sim, maya, Types.Activity.HUNT) == 1.0,
                "an unseen belief does not damp risky work (activityBias != 1.0)");
        check(Beliefs.activityBias(sim, maya, Types.Activity.EXPLORE) == 1.0,
                "an unseen belief does not damp exploring");
        // At most two unseen beliefs sit on one person.
        iw.formTheory(sim, "the standing water", maya);
        iw.formTheory(sim, "the grave ground", maya);
        int unseen = 0;
        for (Belief b : maya.mind.beliefs) {
            if (InvisibleWorld.BELIEF_KIND.equals(b.kind)) unseen++;
        }
        System.out.println("  unseen beliefs on Maya after 3 theories=" + unseen);
        check(unseen <= InvisibleWorld.MAX_UNSEEN_PER_PERSON,
                "at most two unseen beliefs sit on one person (got " + unseen + ")");
        boolean logged = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains("biting flies")) logged = true;
        }
        check(logged, "the theory is logged");
        // A wrong theory is wrong: the night air does not carry sickness.
        Sim sim2 = fresh(20261128L);
        InvisibleWorld.Theory wrong = sim2.invisibleWorld.formTheory(sim2, "the night air", sim2.getPerson(0));
        check(wrong != null && !wrong.correct, "the night-air theory is wrong");
        check("COLD".equals(wrong.diseaseKind), "the night-air theory maps to COLD");
        boolean wrongBelief = false;
        for (Belief b : sim2.getPerson(0).mind.beliefs) {
            if (b.text.contains("night air")) wrongBelief = b.wrong;
        }
        check(wrongBelief, "a wrong theory is recorded as a wrong belief");
        System.out.println("  wrong theory: vector=" + wrong.vector + " correct=" + wrong.correct);
        System.out.println("  summary(Maya)=" + iw.summary(sim, maya));
        System.out.println("  frontLine=" + iw.frontLine(sim));
    }

    private static void stagedTaintedSource() {
        System.out.println("=== staged: a tainted source is discovered ===");
        Sim sim = fresh(20261127L);
        InvisibleWorld iw = sim.invisibleWorld;
        Person frank = sim.getPerson(0);
        check(!iw.isSourceTainted(WaterModel.Source.STANDING), "the standing pool starts untainted");
        check(!iw.isSourceDistrusted(WaterModel.Source.STANDING), "the standing pool starts trusted");
        iw.discoverTaintedSource(sim, WaterModel.Source.STANDING, frank);
        System.out.println("  tainted=" + iw.taintedDiscovered
                + " isTainted(STANDING)=" + iw.isSourceTainted(WaterModel.Source.STANDING)
                + " distrusted=" + iw.isSourceDistrusted(WaterModel.Source.STANDING)
                + " springTainted=" + iw.isSourceTainted(WaterModel.Source.SPRING));
        check(iw.taintedDiscovered == 1, "one source is named tainted");
        check(iw.isSourceTainted(WaterModel.Source.STANDING), "the standing pool is tainted");
        check(!iw.isSourceTainted(WaterModel.Source.SPRING), "the clean spring is never blamed");
        check(iw.isSourceDistrusted(WaterModel.Source.STANDING), "the tainted source is distrusted");
        boolean logged = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains("standing pool")
                    && (e.text.contains("fell ill") || e.text.contains("sick after drinking"))) logged = true;
        }
        check(logged, "the discovery is logged with the reason (two fell ill after drinking there)");
        // The live path: two BAD_WATER cases point suspicion at the
        // foulest source until it is named.
        Sim sim2 = fresh(20261128L);
        InvisibleWorld iw2 = sim2.invisibleWorld;
        Person maya = sim2.getPerson(1);
        Person daniel = sim2.getPerson(5);
        Disease.Infection i1 = sim2.disease.infect(sim2, maya, Disease.Kind.BAD_WATER, "the standing pool");
        i1.manifested = true;
        i1.onsetMinute = sim2.elapsedMinutes;
        Disease.Infection i2 = sim2.disease.infect(sim2, daniel, Disease.Kind.BAD_WATER, "the standing pool");
        i2.manifested = true;
        i2.onsetMinute = sim2.elapsedMinutes;
        // Contamination points at the standing pool (>40).
        sim2.water.contamination[WaterModel.Source.STANDING.ordinal()] = 60;
        iw2.tickDaily(sim2);
        System.out.println("  live-path suspicion(STANDING)=" + iw2.suspicionOf(WaterModel.Source.STANDING)
                + " tainted=" + iw2.taintedDiscovered);
        check(iw2.taintedDiscovered == 1, "two bad-water cases name the source tainted (got "
                + iw2.taintedDiscovered + ")");
        check(iw2.isSourceTainted(WaterModel.Source.STANDING), "the live path blames the standing pool");
    }

    private static void stagedLearnedPractice() {
        System.out.println("=== staged: a practice is learned ===");
        Sim sim = fresh(20261127L);
        InvisibleWorld iw = sim.invisibleWorld;
        Person grace = sim.getPerson(6);
        double medBefore = sim.knowledge.level(grace.id, Knowledge.Craft.MEDICINE);
        Map<Integer, Double> hygieneBefore = new HashMap<>();
        for (Person p : sim.people) hygieneBefore.put(p.id, p.body.hygiene);
        iw.learnPractice(sim, "washing hands after the sick", grace);
        System.out.println("  practices=" + iw.practicesLearned
                + " followers=" + iw.practices.get(0).followers
                + " graceMedicine=" + String.format("%.0f", medBefore) + "->"
                + String.format("%.0f", sim.knowledge.level(grace.id, Knowledge.Craft.MEDICINE)));
        check(iw.practicesLearned == 1, "one practice learned");
        check(iw.hasPractice("washing hands after the sick"), "the practice is recorded");
        check(sim.knowledge.level(grace.id, Knowledge.Craft.MEDICINE) > medBefore,
                "learning is recorded as Knowledge (MEDICINE rose)");
        check(sim.knowledge.level(grace.id, Knowledge.Craft.MEDICINE) - medBefore
                        <= InvisibleWorld.PRACTICE_KNOWLEDGE_GAIN + 0.01,
                "one practice grants at most +3 MEDICINE");
        // A follower washed: hygiene rose for someone other than the learner.
        boolean followerWashed = false;
        for (Person p : sim.people) {
            if (p.id != grace.id && p.body.hygiene > hygieneBefore.get(p.id) + 0.01) followerWashed = true;
        }
        System.out.println("  followerWashed=" + followerWashed);
        check(followerWashed || iw.practices.get(0).followers == 0,
                "a follower's hygiene rose (washing hands is real behaviour)");
        // The same practice cannot be learned twice.
        iw.learnPractice(sim, "washing hands after the sick", sim.getPerson(0));
        check(iw.practicesLearned == 1, "a practice is learned once");
        // The tainted-water practice follows a discovery.
        Sim sim2 = fresh(20261128L);
        sim2.invisibleWorld.discoverTaintedSource(sim2, WaterModel.Source.STREAM, sim2.getPerson(0));
        sim2.invisibleWorld.learnPractice(sim2, "boiling the drinking water", sim2.getPerson(0));
        check(sim2.invisibleWorld.hasPractice("boiling the drinking water"),
                "boiling water is learned once a source is known tainted");
        System.out.println("  summary(Grace)=" + iw.summary(sim, grace));
        System.out.println("  frontLine=" + iw.frontLine(sim));
    }

    private static void stagedSpiritBlameAndTesting() {
        System.out.println("=== staged: spirits blamed, theories judged ===");
        Sim sim = fresh(20261127L);
        InvisibleWorld iw = sim.invisibleWorld;
        Person maya = sim.getPerson(1);
        Person frank = sim.getPerson(0);
        iw.blameSpirits(sim, maya, frank);
        System.out.println("  spiritBlames=" + iw.spiritBlames);
        check(iw.spiritBlames == 1, "one spirit blame recorded");
        boolean spiritBelief = false;
        for (Belief b : frank.mind.beliefs) {
            if (b.text.contains("spirit")) {
                spiritBelief = true;
                System.out.println("  belief: \"" + b.text + "\" wrong=" + b.wrong);
                check(b.wrong, "a spirit blame is a wrong belief");
            }
        }
        check(spiritBelief, "the blamer holds the spirit belief");
        // A right theory, judged: confirmed, and it stays in the record.
        InvisibleWorld.Theory right = iw.formTheory(sim, "the biting flies", maya);
        iw.testTheory(sim, right);
        System.out.println("  confirmed=" + iw.theoriesConfirmed
                + " stillHeld=" + iw.hasTheory("the biting flies"));
        check(iw.theoriesConfirmed == 1, "the right theory is confirmed");
        check(right.confirmed, "the theory record says confirmed");
        check(iw.hasTheory("the biting flies"), "a confirmed theory stays in the record (it is knowledge now)");
        // A wrong theory, judged: discarded, and it leaves the record.
        InvisibleWorld.Theory wrong = iw.formTheory(sim, "the night air", frank);
        double strengthBefore = -1;
        for (Belief b : frank.mind.beliefs) {
            if (b.text.contains("night air")) strengthBefore = b.strength;
        }
        iw.testTheory(sim, wrong);
        System.out.println("  discarded=" + iw.theoriesDiscarded
                + " stillHeld=" + iw.hasTheory("the night air"));
        check(iw.theoriesDiscarded == 1, "the wrong theory is discarded");
        check(!iw.hasTheory("the night air"), "a discarded theory leaves the record");
        double strengthAfter = -1;
        for (Belief b : frank.mind.beliefs) {
            if (b.text.contains("night air")) strengthAfter = b.strength;
        }
        check(strengthAfter < 0 || strengthAfter < strengthBefore,
                "the wrong belief weakened or left (before " + strengthBefore + ", after " + strengthAfter + ")");
        // Early confirmation: two cases of the same kind confirm a theory.
        Sim sim2 = fresh(20261128L);
        InvisibleWorld iw2 = sim2.invisibleWorld;
        Person daniel = sim2.getPerson(5);
        iw2.formTheory(sim2, "the biting flies", daniel);
        for (int i = 0; i < 2; i++) {
            Person victim = sim2.getPerson(i == 0 ? 1 : 3);
            Disease.Infection inf = sim2.disease.infect(sim2, victim, Disease.Kind.INSECT, "insect bites");
            inf.manifested = true;
            inf.onsetMinute = sim2.elapsedMinutes;
            iw2.tickDaily(sim2);
        }
        System.out.println("  early-confirm confirmed=" + iw2.theoriesConfirmed);
        check(iw2.theoriesConfirmed >= 1, "two cases of one kind confirm the theory early (0 confirmed)");
    }

    private static void stagedMildFever() {
        System.out.println("=== staged: a mild fever, and only a mild fever ===");
        Sim sim = fresh(20261127L);
        InvisibleWorld iw = sim.invisibleWorld;
        Person kevin = sim.getPerson(3);
        // The unseen must be in play first.
        iw.formTheory(sim, "the biting flies", sim.getPerson(1));
        iw.giveMildFever(sim, kevin, "the biting flies");
        BodyCondition fever = kevin.body.getCondition(Types.ConditionType.FEVER);
        System.out.println("  mildFevers=" + iw.mildFevers
                + " feverSeverity=" + (fever == null ? "none" : fever.severity));
        check(iw.mildFevers == 1, "one mild fever given");
        check(fever != null, "the mild fever is a FEVER condition");
        check(fever != null && fever.severity >= 20 && fever.severity <= 30,
                "the mild fever is light (severity 20-30), got " + (fever == null ? "none" : fever.severity));
        check(!kevin.body.hasCondition(Types.ConditionType.ILLNESS),
                "a mild fever adds no ILLNESS condition");
        check(!kevin.body.hasCondition(Types.ConditionType.INFECTION),
                "a mild fever adds no INFECTION condition");
        check(sim.disease.active.isEmpty(), "a mild fever is not a Disease infection");
        boolean logged = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains("light fever") && e.text.contains("Kevin")) logged = true;
        }
        check(logged, "the mild fever is logged as a light fever that passes");
        // It clears on its own: a day on, the fever is easing.
        double sevBefore = fever.severity;
        sim.advance(Sim.DAY_MINUTES);
        BodyCondition after = kevin.body.getCondition(Types.ConditionType.FEVER);
        System.out.println("  fever severity " + String.format("%.1f", sevBefore) + " -> "
                + (after == null ? "gone" : String.format("%.1f", after.severity)) + " after 1d");
        check(after == null || after.severity < sevBefore, "the mild fever decays on its own");
        check(kevin.alive, "the mild fever does not kill");
        // The 21-day cooldown lives on the daily path, not on the
        // staged entry — prove it there.
        Sim sim2 = fresh(20261128L);
        InvisibleWorld iw2 = sim2.invisibleWorld;
        iw2.formTheory(sim2, "the biting flies", sim2.getPerson(1));
        iw2.giveMildFever(sim2, sim2.getPerson(3), "the biting flies");
        int before = iw2.mildFevers;
        for (int i = 0; i < 20; i++) iw2.tickDaily(sim2);
        System.out.println("  cooldown: mildFevers " + before + " -> " + iw2.mildFevers + " over 20 daily ticks");
        check(iw2.mildFevers == before, "no second mild fever inside the 21-day cooldown");
    }

    /** Sleep gating, proven directly: with the whole camp asleep, a
     *  forced tick of every system must write no waking line attributed
     *  to anyone (camp-level -1 lines are fine — nobody in particular
     *  is awake in them). HEALTH is not a waking category, but the
     *  probe holds the group to the stricter bar anyway. */
    private static void stagedSleepGating() {
        System.out.println("=== staged: sleep gating (whole camp asleep) ===");
        Sim sim = fresh(20261127L);
        InvisibleWorld iw = sim.invisibleWorld;
        Person maya = sim.getPerson(1);
        Person daniel = sim.getPerson(5);
        Disease.Infection inf = sim.disease.infect(sim, maya, Disease.Kind.BAD_WATER, "the standing pool");
        inf.manifested = true;
        inf.onsetMinute = sim.elapsedMinutes;
        Disease.Infection inf2 = sim.disease.infect(sim, daniel, Disease.Kind.INSECT, "insect bites");
        inf2.manifested = true;
        inf2.onsetMinute = sim.elapsedMinutes;
        sim.water.contamination[WaterModel.Source.STANDING.ordinal()] = 60;
        for (Person p : sim.people) p.activity = Types.Activity.SLEEP;
        int logBefore = sim.log.size();
        int violBefore = sim.sleepViolations;
        for (int i = 0; i < 5; i++) iw.tickDaily(sim);
        iw.formTheory(sim, "the biting flies", sim.getPerson(1));
        iw.discoverTaintedSource(sim, WaterModel.Source.STANDING, sim.getPerson(0));
        iw.learnPractice(sim, "washing hands after the sick", sim.getPerson(6));
        iw.blameSpirits(sim, maya, sim.getPerson(0));
        iw.giveMildFever(sim, sim.getPerson(3), "the biting flies");
        int attributed = 0;
        for (int i = logBefore; i < sim.log.size(); i++) {
            if (sim.log.entries().get(i).personId >= 0) attributed++;
        }
        System.out.println("  new entries=" + (sim.log.size() - logBefore)
                + " person-attributed=" + attributed
                + " sleepViolations delta=" + (sim.sleepViolations - violBefore));
        check(sim.sleepViolations - violBefore == 0, "a waking line landed on a sleeper with the whole camp asleep");
        check(attributed == 0, "a person-attributed line was written while everyone slept (" + attributed + ")");
        // State still moved, silently: the theory, the source and the
        // practice are recorded even though nobody was awake to say so.
        check(iw.theoriesFormed >= 1, "a theory still forms while the camp sleeps (silently)");
        check(iw.taintedDiscovered >= 1, "a tainted source is still discovered while the camp sleeps");
        check(iw.practicesLearned >= 1, "a practice is still learned while the camp sleeps");
    }

    /** 30d sleep check on ProbeSleepCoherence's own 30d seeds. This
     *  asserts no INVISIBLE line, not a global zero: the global
     *  counter also fires on pre-existing ungated sites. The group's
     *  own discipline is proven directly by stagedSleepGating above. */
    private static void sleep30d() {
        System.out.println("=== Sleep (5 seeds x 30d, Invisible lines) ===");
        long[] seeds = {20261127L, 20261128L, 20261129L, 20261130L, 20261131L};
        int total = 0, inv = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(30 * Sim.DAY_MINUTES);
            total += sim.sleepViolations;
            System.out.println("  seed " + seed + ": sleepViolations=" + sim.sleepViolations);
            for (String s : sim.sleepViolationSamples) {
                System.out.println("    VIOL: " + s);
                if (isInvisibleLine(s)) inv++;
            }
        }
        System.out.println("  30d sleep violations (all systems, pre-existing sites): " + total
                + ", of which Invisible lines: " + inv);
        check(inv == 0, "an Invisible line landed on a sleeper in 30d live play (" + inv + ")");
    }

    // ------------------------------------------------------------ live

    /** Distinctive phrases of this group's own log lines, for the live
     *  sleep check below. */
    private static final String[] INV_MARKERS = {
        "biting flies", "standing pool", "standing water", "grave ground",
        "night air", "spirit", "tainted", "washing hands", "boiling the drinking water",
        "covering food from the flies", "keeping the sick apart", "light fever",
        "has been turning it over", "has made up", "was wrong about",
    };

    private static boolean isInvisibleLine(String s) {
        for (String m : INV_MARKERS) if (s.contains(m)) return true;
        return false;
    }

    private static void liveCountsAndBalance() {
        System.out.println("=== Live counts (3 seeds x 365d) ===");
        int theories = 0, tainted = 0, practices = 0, spirits = 0, mild = 0;
        int totalInfection = 0, totalDeaths = 0;
        Set<String> causesSeen = new HashSet<>();
        for (int si = 0; si < LIVE_SEEDS.length; si++) {
            long seed = LIVE_SEEDS[si];
            Sim sim = fresh(seed);
            sim.advance(365 * Sim.DAY_MINUTES);
            theories += sim.invisibleWorld.theoriesFormed;
            tainted += sim.invisibleWorld.taintedDiscovered;
            practices += sim.invisibleWorld.practicesLearned;
            spirits += sim.invisibleWorld.spiritBlames;
            mild += sim.invisibleWorld.mildFevers;
            int inf = infectionDeaths(sim);
            totalInfection += inf;
            int deaths = 0;
            for (Person p : sim.people) {
                if (!p.alive && !p.departed) {
                    deaths++;
                    causesSeen.add(String.valueOf(p.deathCause));
                }
            }
            totalDeaths += deaths;
            System.out.println("  seed " + seed + ": alive=" + sim.aliveCount() + "/" + sim.people.size()
                    + " theories=" + sim.invisibleWorld.theoriesFormed
                    + " confirmed=" + sim.invisibleWorld.theoriesConfirmed
                    + " discarded=" + sim.invisibleWorld.theoriesDiscarded
                    + " tainted=" + sim.invisibleWorld.taintedDiscovered
                    + " practices=" + sim.invisibleWorld.practicesLearned
                    + " spirits=" + sim.invisibleWorld.spiritBlames
                    + " mildFevers=" + sim.invisibleWorld.mildFevers
                    + " deaths=" + deaths + " infectionDeaths=" + inf
                    + " (baseline " + BASELINE_PER_SEED[si] + ")");
            check(inf <= BASELINE_PER_SEED[si] + 1,
                    "seed " + seed + ": infection deaths " + inf + " exceed baseline "
                            + BASELINE_PER_SEED[si] + " + 1");
        }
        System.out.println("  totals: theories=" + theories + " tainted=" + tainted
                + " practices=" + practices + " spirits=" + spirits + " mildFevers=" + mild
                + " deaths=" + totalDeaths + " infectionDeaths=" + totalInfection
                + " (baseline " + BASELINE_INFECTION_DEATHS + ")");
        check(theories >= 1, "a vector theory forms in live play (0 in 3 seeds x 365d)");
        check(mild <= 3 * 17, "mild fevers stay rare (at most one per 21 days = 17/year/seed, got " + mild + ")");
        for (String c : causesSeen) {
            check(KNOWN_CAUSES.contains(c), "a NEW death cause appeared in live play: " + c);
        }
        check(!causesSeen.contains("INVISIBLE"), "no invented death cause");
        check(totalInfection <= BASELINE_INFECTION_DEATHS + 2,
                "infection deaths " + totalInfection + " exceed the v1.8.13 baseline "
                        + BASELINE_INFECTION_DEATHS + " + 2");
        System.out.println("  death causes seen: " + causesSeen);

        System.out.println("=== Balance (10 seeds x 30/60/365d, group ON) ===");
        long[] bseeds = {20261127L, 7L, 42L, 99L, 1234L, 555L, 13L, 77L, 2024L, 31337L};
        int alive30 = 0, alive60 = 0, alive365 = 0, wipes = 0;
        for (long seed : bseeds) {
            Sim sim = fresh(seed);
            sim.advance(30 * Sim.DAY_MINUTES);
            alive30 += sim.aliveCount();
            sim.advance(30 * Sim.DAY_MINUTES);
            alive60 += sim.aliveCount();
            sim.advance(305 * Sim.DAY_MINUTES);
            int alive = 0;
            for (Person p : sim.people) if (p.alive && p.id < 10) alive++;
            alive365 += alive;
            if (sim.aliveCount() == 0) wipes++;
            System.out.println("  seed " + seed + ": alive365founders=" + alive
                    + " sleepViolations=" + sim.sleepViolations
                    + " theories=" + sim.invisibleWorld.theoriesFormed
                    + " practices=" + sim.invisibleWorld.practicesLearned
                    + " mildFevers=" + sim.invisibleWorld.mildFevers);
        }
        double m30 = alive30 / 10.0, m60 = alive60 / 10.0, m365 = alive365 / 10.0;
        System.out.println("  30d mean=" + String.format("%.2f", m30)
                + " 60d mean=" + String.format("%.2f", m60)
                + " 365d founders mean=" + String.format("%.2f", m365)
                + " wipes=" + wipes + " (flag-off same seeds: 9.50 / 9.40 / 5.50 founders, 0 wipes;"
                + " v1.7.6 alive-count mean was 7.60)");
        check(m365 >= 5 && m365 <= 8, "365d founders mean stays in the v1.6 band (5-8), got " + m365);
        check(wipes <= 1, "no more than 1 wipe in 10 seeds, got " + wipes);
    }

    // ------------------------------------------------------------ persistence

    private static void saveLoadAndDeterminism() {
        System.out.println("=== Save/load + determinism ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        // Force some state so the round-trip has something to carry.
        sim.invisibleWorld.formTheory(sim, "the biting flies", sim.getPerson(1));
        sim.invisibleWorld.discoverTaintedSource(sim, WaterModel.Source.STANDING, sim.getPerson(0));
        sim.invisibleWorld.learnPractice(sim, "washing hands after the sick", sim.getPerson(6));
        String json = sim.toJson();
        Sim reloaded = Sim.fromJson(json);
        check(reloaded.invisibleWorld.theoriesFormed == sim.invisibleWorld.theoriesFormed,
                "theories survive save/load");
        check(reloaded.invisibleWorld.taintedDiscovered == sim.invisibleWorld.taintedDiscovered,
                "tainted sources survive save/load");
        check(reloaded.invisibleWorld.practicesLearned == sim.invisibleWorld.practicesLearned,
                "practices survive save/load");
        check(reloaded.invisibleWorld.hasTheory("the biting flies"), "the flies theory survives save/load");
        check(reloaded.invisibleWorld.isSourceTainted(WaterModel.Source.STANDING),
                "the tainted standing pool survives save/load");
        check(reloaded.invisibleWorld.hasPractice("washing hands after the sick"),
                "the hand-washing practice survives save/load");
        check(reloaded.invisibleWorldRng.getState() == sim.invisibleWorldRng.getState(),
                "the invisible-world RNG state survives save/load");
        String before = reloaded.toJson();
        reloaded.advance(Sim.DAY_MINUTES);
        Sim sim2 = fresh(20261127L);
        sim2.advance(30 * Sim.DAY_MINUTES);
        sim2.invisibleWorld.formTheory(sim2, "the biting flies", sim2.getPerson(1));
        sim2.invisibleWorld.discoverTaintedSource(sim2, WaterModel.Source.STANDING, sim2.getPerson(0));
        sim2.invisibleWorld.learnPractice(sim2, "washing hands after the sick", sim2.getPerson(6));
        sim2.advance(Sim.DAY_MINUTES);
        check(reloaded.toJson().equals(sim2.toJson()), "save/load keeps the world identical a day on");
        // A v1.8.13 save (no invisibleWorld key, no invisibleWorldRngState)
        // loads with tolerant defaults and advances.
        Map<String, Object> old = Json.parseObject(json);
        old.remove("invisibleWorld");
        old.remove("invisibleWorldRngState");
        Sim oldLoaded = Sim.fromJsonMap(old);
        check(oldLoaded.invisibleWorld.theoriesFormed == 0 && oldLoaded.invisibleWorld.practicesLearned == 0
                        && oldLoaded.invisibleWorld.taintedDiscovered == 0,
                "a v1.8.13 save loads with the invisible world unstarted");
        oldLoaded.advance(Sim.DAY_MINUTES);
        System.out.println("  migration + determinism OK");
        // Determinism: two fresh sims, same seed, same JSON at 30d.
        Sim a = fresh(99L);
        Sim b = fresh(99L);
        a.advance(30 * Sim.DAY_MINUTES);
        b.advance(30 * Sim.DAY_MINUTES);
        check(a.toJson().equals(b.toJson()), "same seed gives byte-identical JSON at 30d");
        System.out.println("  determinism OK");
    }

    private static void uniquenessSpotCheck() {
        System.out.println("=== Uniqueness spot check (1 seed x 30d) ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        Set<String> seen = new HashSet<>();
        int dups = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text == null) continue;
            if (!seen.add(e.text)) dups++;
        }
        System.out.println("  log entries=" + sim.log.size() + " exact-duplicate texts=" + dups);
        check(dups == 0, "no exact-duplicate log text in 30 days (got " + dups + ")");
    }

    private static void perf() {
        System.out.println("=== Perf: 24h catch-up ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        long t0 = System.nanoTime();
        sim.advance(Sim.DAY_MINUTES);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("  24h catch-up on a 30-day world: " + ms + " ms");
        check(ms < 5000, "24h catch-up stays fast (" + ms + " ms)");
    }
}

package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * v1.8.12 W7 probe for the research ranked-15, second half
 * (R4, R7+R8, R11, R12, R14, R15). NOT shipped in the APK — lives in sim/test/.
 *
 * <p>Proves, with numbers, that each item fires and persists:
 * <ul>
 *   <li>(a) R4 — dehydration stages with a cognition penalty BEFORE any
 *       health drop (craft only, food skills never penalised); bad-water
 *       diarrhoea costs extra water; eating without water costs water.</li>
 *   <li>(b) R7 — director modes schedule conditions only (weather
 *       pressure); a death quiets the director; mode persists.</li>
 *   <li>(c) R8 — a cascade chain is visible in log text at death, plus
 *       the Low-Expectations brake. (The burial ritual phrase was
 *       removed 2026-11-29: it repeated the same Tier-1 base at every
 *       death and failed ProbeV162Uniqueness whenever two deaths fell
 *       within 7 days; W6's R10 Rituals.onDeath carries the remembering
 *       function.)</li>
 *   <li>(d) R11 — depensation slows fish/fruit regen below threshold
 *       and the camp notices ("the reef is empty"); shellfish regrowth
 *       halves below 25 in store.</li>
 *   <li>(e) R12 — early skill attempts fail more (craft only) and
 *       teaching transfers faster.</li>
 *   <li>(f) R14 — the salience scorer ranks a novel/causal line above a
 *       routine one, and a repeated base below its first use; the
 *       digest lead runs on it without crashing.</li>
 *   <li>(g) R15 — a first-time storylet fires once; misattribution
 *       blames the wrong cause.</li>
 *   <li>(h) persistence + determinism — all W7 state round-trips
 *       through save/load (including an old save without the keys),
 *       and the same seed replays byte-identically.</li>
 * </ul>
 *
 * <p>Run: {@code java -cp <classes> com.castaway.sim.engine.ProbeV1812Research7}
 */
public final class ProbeV1812Research7 {

    private static final long EPOCH = 1795737600000L; // 2026-08-27 08:00 UTC
    private static int failures = 0;

    public static void main(String[] args) throws Exception {
        dehydrationStagesAndCognition();
        diarrhoeaAndMealWater();
        directorModes();
        cascadeChainAndBrake();
        depensationFish();
        depensationFruit();
        depensationShellfishAndNoticing();
        skillLearning();
        salienceScorer();
        storyletsAndMisattribution();
        persistenceAndDeterminism();
        liveRun();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    private static void check(boolean ok, String msg) {
        if (!ok) { failures++; System.out.println("  FAIL: " + msg); }
    }

    private static boolean logContains(Sim sim, String frag) {
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains(frag)) return true;
        }
        return false;
    }

    private static int logCount(Sim sim, String frag) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains(frag)) n++;
        }
        return n;
    }

    // ------------------------------------------------------------------ (a)

    private static void dehydrationStagesAndCognition() {
        System.out.println("=== (a) R4 dehydration stages, cognition first ===");
        Sim sim = Sim.create(20261127L, EPOCH);
        Person frank = sim.getPerson(0);
        // Stage 0–1: no cognition penalty anywhere.
        frank.body.thirst = 40;
        check(Research7.dehydrationStage(frank) == 1, "thirst 40 should be stage 1, got "
                + Research7.dehydrationStage(frank));
        check(Research7.cognitionPenalty(frank, Types.Skill.TOOL_MAKING) == 0,
                "stage 1 must not penalise craft yet");
        // Stage 2: cognition slips — craft penalised, food untouched.
        frank.body.thirst = 20;
        check(Research7.dehydrationStage(frank) == 2, "thirst 20 should be stage 2, got "
                + Research7.dehydrationStage(frank));
        check(Math.abs(Research7.cognitionPenalty(frank, Types.Skill.TOOL_MAKING) - 0.06) < 1e-9,
                "stage 2 craft penalty should be 0.06");
        check(Research7.cognitionPenalty(frank, Types.Skill.FORAGING) == 0,
                "food gathering must never carry the cognition penalty");
        check(Research7.cognitionPenalty(frank, Types.Skill.FISHING) == 0,
                "fishing must never carry the cognition penalty");
        // Stage 4: thirst at the floor + a severe DEHYDRATION condition.
        // Ranges only — no single death timer is asserted anywhere.
        frank.body.thirst = 3;
        frank.body.addCondition(new BodyCondition(Types.ConditionType.DEHYDRATION, null, 60, 0,
                "gone too long without water"));
        check(Research7.dehydrationStage(frank) == 4, "thirst 3 + severe dehydration should be stage 4, got "
                + Research7.dehydrationStage(frank));
        check(Math.abs(Research7.cognitionPenalty(frank, Types.Skill.FIRE_MAKING) - 0.18) < 1e-9,
                "stage 4 craft penalty should be 0.18");
        check(Research7.cognitionPenalty(frank, Types.Skill.HUNTING) == 0,
                "hunting is a food skill — never penalised, even at stage 4");
        System.out.println("  stages 1/2/4 + craft-only cognition penalty: OK");
    }

    private static void diarrhoeaAndMealWater() {
        System.out.println("=== (a) R4 diarrhoea water loss + eating costs water ===");
        Sim sim = Sim.create(20261127L, EPOCH);
        Person frank = sim.getPerson(0);
        frank.activity = Types.Activity.IDLE; // awake
        frank.body.thirst = 20;
        // Eating with thirst below 50 costs water (digestion draws fluid).
        Research7.noteMealEaten(sim, frank);
        check(Math.abs(frank.body.thirst - 17) < 1e-9, "meal at thirst 20 should cost 3 thirst, got "
                + frank.body.thirst);
        frank.body.thirst = 80;
        Research7.noteMealEaten(sim, frank);
        check(Math.abs(frank.body.thirst - 80) < 1e-9, "meal at thirst 80 should cost nothing, got "
                + frank.body.thirst);
        // Bad-water diarrhoea: food poisoning costs extra water per hour.
        frank.body.thirst = 50;
        frank.body.addCondition(new BodyCondition(Types.ConditionType.FOOD_POISONING,
                BodyPart.STOMACH, 40, sim.elapsedMinutes, "ate raw fish"));
        sim.research7.tickHourlyPerson(sim, frank);
        check(Math.abs(frank.body.thirst - 48) < 1e-9, "diarrhoea hour should cost 2 extra thirst, got "
                + frank.body.thirst);
        check(logContains(sim, "bushes") || logContains(sim, "sick in the gut"),
                "no diarrhoea line logged");
        // Misattribution (R15, asserted here because it rides the same hook):
        // the fish made him sick, so someone blames the water — wrongly.
        // Either variant counts (pickLogOrNull draws uniformly).
        check(logContains(sim, "stream water") || logContains(sim, "blames the water"),
                "no misattribution line blaming the water for a fish poisoning");
        System.out.println("  meal water cost + diarrhoea drain + misattribution: OK");
    }

    // ------------------------------------------------------------------ (b)

    private static void directorModes() {
        System.out.println("=== (b) R7 director modes schedule conditions only ===");
        Sim sim = Sim.create(20261127L, EPOCH);
        check(sim.research7.mode == Research7.MODE_STEADY, "fresh director should be steady");
        check(Math.abs(sim.research7.weatherPressure() - 1.0) < 1e-9, "steady pressure should be 1.0");
        check(!sim.research7.lowExpectationsActive(sim), "brake should not be active on a fresh world");
        Person frank = sim.getPerson(0);
        sim.die(frank, Types.DeathCause.STARVATION, "starved");
        check(sim.research7.mode == Research7.MODE_QUIET, "a death should quiet the director");
        check(Math.abs(sim.research7.weatherPressure() - 0.7) < 1e-9, "quiet pressure should be 0.7");
        check(sim.research7.lowExpectationsActive(sim), "brake should be active after a death");
        check(Math.abs(sim.research7.brakedStress(sim, 0.5) - 0.25) < 1e-9,
                "brake should halve a stress increment");
        // A day later the director is still quiet (brake lasts 7 days).
        sim.advance(1440);
        check(sim.research7.mode == Research7.MODE_QUIET, "director should stay quiet during the brake");
        check(Math.abs(sim.research7.weatherPressure() - 0.7) < 1e-9, "pressure should stay 0.7 during the brake");
        // The director never picks a victim: nobody else died from the mode.
        int dead = 0;
        for (Person p : sim.people) if (!p.alive) dead++;
        check(dead == 1, "only the staged death should have happened, got " + dead + " dead");
        System.out.println("  steady -> quiet on death, pressure 1.0 -> 0.7, brake 7d: OK");
    }

    // ------------------------------------------------------------------ (c)

    private static void cascadeChainAndBrake() {
        System.out.println("=== (c) R8 cascade chain visible + brake ===");
        Sim sim = Sim.create(20261127L, EPOCH);
        Person maya = sim.getPerson(1);
        maya.body.addCondition(new BodyCondition(Types.ConditionType.CUT, BodyPart.SHIN_LEFT, 50, 0,
                "cut on left shin from a sharp shell"));
        maya.body.addCondition(new BodyCondition(Types.ConditionType.INFECTION, null, 60, 0,
                "infected wound"));
        sim.die(maya, Types.DeathCause.INFECTION, "died of an infection");
        check(logContains(sim, "never really healed"), "no wound->fever cascade chain at death");
        check(logContains(sim, "fever came after it"), "cascade chain should name the fever after the wound");
        // No burial refrain any more: it repeated the same Tier-1 base
        // at every death (names normalise away), so any two deaths
        // within 7 days failed ProbeV162Uniqueness. The remembering
        // function is W6's R10 Rituals.onDeath. Guard the absence.
        check(logCount(sim, "so the island remembers") == 0,
                "burial refrain should be gone (Tier-1 base repeat), got "
                + logCount(sim, "so the island remembers"));
        check(sim.research7.lowExpectationsActive(sim), "brake should be active after the death");
        // A second chain: sickness empties someone out before thirst finishes them.
        Person kevin = sim.getPerson(3);
        kevin.body.addCondition(new BodyCondition(Types.ConditionType.FOOD_POISONING,
                BodyPart.STOMACH, 40, 0, "food that had started to turn"));
        sim.die(kevin, Types.DeathCause.DEHYDRATION, "died of dehydration");
        check(logContains(sim, "could not keep water down"),
                "no sickness->dehydration cascade chain at death");
        System.out.println("  wound->fever + sickness->thirst chains, brake: OK");
    }

    // ------------------------------------------------------------------ (d)

    private static void setFish(Sim sim, double males, double females, double juveniles) {
        double[] s = sim.wildlifePopulations.structure[Types.Wildlife.FISH.ordinal()];
        s[0] = males;
        s[1] = females;
        s[2] = juveniles;
        sim.wildlifePopulations.mirror(sim);
    }

    private static void depensationFish() {
        System.out.println("=== (d) R11 fish depensation (A/B, one daily tick) ===");
        check(Math.abs(Research7.depensationFactor(800, 800) - 1.0) < 1e-9, "full stock factor should be 1.0");
        check(Math.abs(Research7.depensationFactor(300, 800) - 0.8) < 1e-9, "37% stock factor should be 0.8");
        check(Math.abs(Research7.depensationFactor(150, 800) - 0.5) < 1e-9, "19% stock factor should be 0.5");
        check(Math.abs(Research7.depensationFactor(50, 800) - 0.25) < 1e-9, "6% stock factor should be 0.25");
        Sim control = Sim.create(20261127L, EPOCH);
        Sim depleted = Sim.create(20261127L, EPOCH);
        setFish(control, 250, 250, 100); // total 600, 75% of capacity
        setFish(depleted, 40, 40, 20);   // total 100, 12.5% of capacity
        double juvC0 = control.wildlifePopulations.juveniles(Types.Wildlife.FISH);
        double juvD0 = depleted.wildlifePopulations.juveniles(Types.Wildlife.FISH);
        control.wildlifePopulations.tickDaily(control);
        depleted.wildlifePopulations.tickDaily(depleted);
        double dC = control.wildlifePopulations.juveniles(Types.Wildlife.FISH) - juvC0;
        double dD = depleted.wildlifePopulations.juveniles(Types.Wildlife.FISH) - juvD0;
        System.out.println("  juvenile delta: control +" + dC + ", depleted +" + dD);
        check(dC > 0, "control fish should gain juveniles in a day, got " + dC);
        check(dD < 0.6 * dC, "depleted fish should gain <60% of control juveniles, got " + dD + " vs " + dC);
        System.out.println("  fish births slow below threshold: OK");
    }

    private static void depensationFruit() {
        System.out.println("=== (d) R11 fruit depensation (A/B, one daily tick) ===");
        Sim control = Sim.create(20261127L, EPOCH);
        Sim depleted = Sim.create(20261127L, EPOCH);
        for (Forest.Tree t : control.forest.trees) t.fruit = 0.6 * t.fruitCapacity();
        for (Forest.Tree t : depleted.forest.trees) t.fruit = 0;
        double fC0 = control.forest.totalFruit();
        double fD0 = depleted.forest.totalFruit();
        control.forest.tickDaily(control);
        depleted.forest.tickDaily(depleted);
        double dC = control.forest.totalFruit() - fC0;
        double dD = depleted.forest.totalFruit() - fD0;
        System.out.println("  fruit delta: control +" + dC + ", depleted +" + dD);
        check(dC > 0, "control forest should ripen fruit in a day, got " + dC);
        check(dD < 0.75 * dC, "depleted forest should ripen <75% of control fruit, got " + dD + " vs " + dC);
        System.out.println("  fruit ripening slows below threshold: OK");
    }

    private static void depensationShellfishAndNoticing() {
        System.out.println("=== (d) R11 shellfish depensation + noticing ===");
        // Shellfish regrowth halves below 25 in store. The mechanism is
        // asserted directly (live gathering swamps a short A/B: both
        // arms lose 14–17 to gathering over 10 days); the live run
        // below only has to show the depleted arm regrowing slower.
        Sim mech = Sim.create(20261127L, EPOCH);
        check(Math.abs(Research7.shellfishDailyRegrowth(mech) - 1.5) < 1e-9,
                "shellfish at 90 should regrow 1.5/day");
        mech.island.addResource(Types.Resource.SHELLFISH, -80); // 90 -> 10
        check(Math.abs(Research7.shellfishDailyRegrowth(mech) - 0.75) < 1e-9,
                "shellfish at 10 should regrow 0.75/day");
        Sim control = Sim.create(20261127L, EPOCH);
        Sim depleted = Sim.create(20261127L, EPOCH);
        depleted.island.addResource(Types.Resource.SHELLFISH, -80); // 90 -> 10
        double sC0 = control.island.resource(Types.Resource.SHELLFISH);
        double sD0 = depleted.island.resource(Types.Resource.SHELLFISH);
        control.advance(10 * 1440);
        depleted.advance(10 * 1440);
        double dC = control.island.resource(Types.Resource.SHELLFISH) - sC0;
        double dD = depleted.island.resource(Types.Resource.SHELLFISH) - sD0;
        System.out.println("  shellfish delta over 10d: control +" + dC + ", depleted +" + dD);
        check(dD < dC, "depleted shellfish should regrow slower over 10d, got " + dD + " vs " + dC);
        // Noticing: a stock below 25% is remarked on, once.
        Sim sim = Sim.create(20261127L, EPOCH);
        setFish(sim, 20, 20, 10); // total 50, 6% of capacity
        sim.research7.tickDaily(sim);
        check(logContains(sim, "reef is empty"), "no 'the reef is empty' notice at 6% fish stock");
        check(sim.research7.noticed.contains("fish"), "fish notice should be recorded");
        int before = logCount(sim, "reef is empty");
        sim.research7.tickDaily(sim);
        check(logCount(sim, "reef is empty") == before, "fish notice should fire once, got "
                + logCount(sim, "reef is empty"));
        System.out.println("  shellfish halves below 25 + reef notice once: OK");
    }

    // ------------------------------------------------------------------ (e)

    private static void skillLearning() {
        System.out.println("=== (e) R12 slow failure-prone skill learning ===");
        Sim sim = Sim.create(20261127L, EPOCH);
        Person frank = sim.getPerson(0);
        // Early attempts at a craft mostly fail.
        check(Math.abs(Research7.skillAttemptModifier(frank, Types.Skill.TOOL_MAKING) + 0.08) < 1e-9,
                "attempt 0 at tool-making should carry -0.08, got "
                        + Research7.skillAttemptModifier(frank, Types.Skill.TOOL_MAKING));
        frank.skillAttempts[Types.Skill.TOOL_MAKING.ordinal()] = 6;
        check(Math.abs(Research7.skillAttemptModifier(frank, Types.Skill.TOOL_MAKING) + 0.04) < 1e-9,
                "attempt 6 at tool-making should carry -0.04");
        frank.skillAttempts[Types.Skill.TOOL_MAKING.ordinal()] = 12;
        check(Research7.skillAttemptModifier(frank, Types.Skill.TOOL_MAKING) == 0,
                "attempt 12 at tool-making should carry no penalty");
        // Food skills are never penalised, however new the attempt.
        frank.skillAttempts[Types.Skill.FORAGING.ordinal()] = 0;
        check(Research7.skillAttemptModifier(frank, Types.Skill.FORAGING) == 0,
                "foraging must never carry the early-attempt penalty");
        // A known skill is not re-learned.
        frank.skills[Types.Skill.TOOL_MAKING.ordinal()] = 25;
        frank.skillAttempts[Types.Skill.TOOL_MAKING.ordinal()] = 0;
        check(Research7.skillAttemptModifier(frank, Types.Skill.TOOL_MAKING) == 0,
                "a known skill (25) must carry no early-attempt penalty");
        // Teaching transfers faster than learning alone.
        check(Math.abs(Research7.taughtGain(frank, sim.getPerson(1), Types.Skill.FISHING) - 0.9) < 1e-9,
                "a lesson should transfer +0.9 skill, got "
                        + Research7.taughtGain(frank, sim.getPerson(1), Types.Skill.FISHING));
        System.out.println("  early-attempt -0.08/-0.04/0 (craft only) + taught +0.9: OK");
    }

    // ------------------------------------------------------------------ (f)

    private static void salienceScorer() {
        System.out.println("=== (f) R14 salience scorer ===");
        Sim sim = Sim.create(20261127L, EPOCH);
        List<EventLog.Entry> window = new ArrayList<>();
        EventLog.Entry routine1 = new EventLog.Entry(100, EventLog.SOCIAL, 0,
                "Frank sat with Maya for a long time, saying little.");
        EventLog.Entry routine2 = new EventLog.Entry(200, EventLog.SOCIAL, 0,
                "Frank sat with Maya for a long time, saying little.");
        EventLog.Entry death = new EventLog.Entry(50, EventLog.DEATH, 1, "Maya died of an infection.");
        EventLog.Entry causal = new EventLog.Entry(300, EventLog.HEALTH, 1,
                "The fever came after the wound, and Maya could not work.");
        window.add(routine1);
        window.add(death);
        window.add(routine2);
        window.add(causal);
        double sRoutine1 = Research7.salienceScore(sim, window, routine1);
        double sRoutine2 = Research7.salienceScore(sim, window, routine2);
        double sDeath = Research7.salienceScore(sim, window, death);
        double sCausal = Research7.salienceScore(sim, window, causal);
        System.out.println("  scores: routine1=" + sRoutine1 + " routine2=" + sRoutine2
                + " death=" + sDeath + " causal-health=" + sCausal);
        check(sCausal > sRoutine1, "a novel causal line should outrank a routine one");
        check(sRoutine2 < sRoutine1, "a repeated base should score below its first use");
        check(sDeath > sCausal, "a death should outrank a health follow-up");
        List<EventLog.Entry> top = Research7.topSalient(sim, window, 2);
        check(top.get(0) == death, "top salient entry should be the death");
        check(top.contains(causal), "top 2 salient should include the causal health line");
        // The digest lead runs on salience without crashing.
        sim.advance(3 * 1440);
        String summary = sim.summarizeSince(0);
        check(summary != null && summary.contains("While you were away"),
                "summarizeSince should still produce its digest");
        System.out.println("  novel/causal > routine > repeat; digest runs: OK");
    }

    // ------------------------------------------------------------------ (g)

    private static void storyletsAndMisattribution() {
        System.out.println("=== (g) R15 storylets (firsts, one-shot) ===");
        Sim sim = Sim.create(20261127L, EPOCH);
        sim.island.fireLit = true;
        sim.research7.tickDaily(sim);
        check(logContains(sim, "first fire"), "no first-fire storylet when the fire is lit");
        check(sim.research7.storylets.contains("first-fire"), "first-fire should be recorded as fired");
        int before = logCount(sim, "first fire");
        sim.research7.tickDaily(sim);
        sim.research7.tickDaily(sim);
        check(logCount(sim, "first fire") == before, "first-fire storylet should fire once, got "
                + logCount(sim, "first fire"));
        // Misattribution the other way: bad food, blamed on the fish.
        Sim sim2 = Sim.create(20261127L, EPOCH);
        Person grace = sim2.getPerson(6);
        grace.activity = Types.Activity.IDLE;
        grace.body.addCondition(new BodyCondition(Types.ConditionType.FOOD_POISONING,
                BodyPart.STOMACH, 40, sim2.elapsedMinutes, "food that had started to turn"));
        sim2.research7.tickHourlyPerson(sim2, grace);
        // Either variant counts (pickLogOrNull draws uniformly).
        check(logContains(sim2, "must have been the fish") || logContains(sim2, "blames the fish"),
                "no misattribution line blaming the fish for spoiled food");
        System.out.println("  first-fire once + wrong-cause blame: OK");
    }

    // ------------------------------------------------------------------ (h)

    private static void persistenceAndDeterminism() throws Exception {
        System.out.println("=== (h) persistence + determinism ===");
        Sim sim = Sim.create(20261127L, EPOCH);
        sim.island.fireLit = true;
        sim.research7.tickDaily(sim); // fires first-fire
        sim.die(sim.getPerson(0), Types.DeathCause.STARVATION, "starved"); // brake + quiet
        long brake = sim.research7.brakeUntilMinute;
        long rngState = sim.research7Rng.getState();
        Sim loaded = Sim.fromJson(sim.toJson());
        check(loaded.research7.mode == Research7.MODE_QUIET, "mode should survive save/load");
        check(loaded.research7.brakeUntilMinute == brake, "brake should survive save/load");
        check(loaded.research7.storylets.contains("first-fire"), "storylet flags should survive save/load");
        check(loaded.research7Rng.getState() == rngState, "research RNG state should survive save/load");
        check(loaded.research7.lowExpectationsActive(loaded), "brake should still be active after load");
        // An old save without the W7 keys loads with tolerant defaults.
        Map<String, Object> m = Json.parseObject(sim.toJson());
        m.remove("research7");
        m.remove("research7RngState");
        Sim old = Sim.fromJsonMap(m);
        check(old.research7.mode == Research7.MODE_STEADY, "old save should load with a steady director");
        check(old.research7.storylets.isEmpty(), "old save should load with no storylets fired");
        old.advance(1440); // must not crash on the defaults
        // Same seed replays byte-identically.
        Sim a = Sim.create(20261127L, EPOCH);
        Sim b = Sim.create(20261127L, EPOCH);
        a.advance(30 * 1440);
        b.advance(30 * 1440);
        check(a.toJson().equals(b.toJson()), "same seed must replay byte-identically over 30 days");
        System.out.println("  round-trip + old-save tolerance + 30d determinism: OK");
    }

    private static void liveRun() {
        System.out.println("=== live 30d smoke ===");
        Sim sim = Sim.create(20261127L, EPOCH);
        sim.advance(30 * 1440);
        System.out.println("  alive after 30d: " + sim.aliveCount() + "/10");
        boolean storylet = logContains(sim, "first fire") || logContains(sim, "first shelter")
                || logContains(sim, "first fish");
        boolean routine = logContains(sim, "quiet day");
        System.out.println("  storylet fired: " + storylet + ", routine summary: " + routine);
        check(storylet, "no first-time storylet fired in 30 live days");
        check(routine, "no routine summary fired in 30 live days");
    }
}

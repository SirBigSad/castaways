package com.castaway.sim.engine;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * v1.8.12 W6 probe for the research ranked-15, second half
 * (R1-bounded, R2, R3, R5+R13, R9, R10). NOT shipped in the APK —
 * lives in sim/test/.
 *
 * <p>Proves, with numbers, that each item really fires and persists:
 * <ul>
 *   <li>(a) R1: the utility scorer orders jobs by need deficit and
 *       personality, and stays inside [0.5, 1.6];</li>
 *   <li>(b) R2: nightly reflection compresses important memories into
 *       durable beliefs, which survive save/load;</li>
 *   <li>(c) R3: stress rises on a death, decays slowly, and breaks
 *       down past 90 (with a trait change);</li>
 *   <li>(d) R5: itemised entries are written by the store, gossip
 *       passes a weaker copy to a third person, entries expire;</li>
 *   <li>(e) R13: a moral act leaves guilt in the actor and a trust
 *       memory in the witness, person-specific;</li>
 *   <li>(f) R9: routine_strength moves with shared meals/work/sleep,
 *       and a purpose is chosen by council once routine is strong;</li>
 *   <li>(g) R10: a death offers a remembering choice, skipping it
 *       leaves unresolved grief that resurfaces on the anniversary,
 *       and the camp invents rituals when hope is low;</li>
 *   <li>(h) persistence + determinism: all new state survives
 *       save/load, and the same seed replays identically.</li>
 * </ul>
 *
 * <p>Run: {@code java -cp <classes> com.castaway.sim.engine.ProbeV1812Research6}
 */
public final class ProbeV1812Research6 {

    private static int failures = 0;

    public static void main(String[] args) throws Exception {
        scorerOrdersByNeed();
        beliefsFormAfterReflection();
        stressIntegral();
        gossipAndItems();
        moralCost();
        routineAndPurpose();
        ritualAndGrief();
        persistenceAndDeterminism();
        liveRun();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------------ (a)

    private static void scorerOrdersByNeed() {
        System.out.println("=== (a) R1 utility scorer: need, personality, bounds ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        Person frank = sim.getPerson(0);
        frank.body.hunger = 20;
        double hungryForage = UtilityScorer.factor(sim, frank, Types.Activity.FORAGE);
        frank.body.hunger = 90;
        double fullForage = UtilityScorer.factor(sim, frank, Types.Activity.FORAGE);
        check(hungryForage > fullForage,
                "hungry forage factor not above full: " + hungryForage + " vs " + fullForage);
        frank.body.hunger = 80;
        frank.mind.conscientiousness = 90;
        double diligent = UtilityScorer.factor(sim, frank, Types.Activity.BUILD_SHELTER);
        frank.mind.conscientiousness = 10;
        double lax = UtilityScorer.factor(sim, frank, Types.Activity.BUILD_SHELTER);
        check(diligent > lax,
                "conscientious shelter factor not above lax: " + diligent + " vs " + lax);
        for (Types.Activity a : Types.Activity.values()) {
            double f = UtilityScorer.factor(sim, frank, a);
            check(f >= 0.5 && f <= 1.6, "scorer out of bounds for " + a + ": " + f);
        }
        System.out.println("  hungry forage " + round(hungryForage) + " > full " + round(fullForage)
                + "; diligent " + round(diligent) + " > lax " + round(lax) + "; all in [0.5, 1.6]: OK");
    }

    // ------------------------------------------------------------------ (b)

    private static void beliefsFormAfterReflection() {
        System.out.println("=== (b) R2 beliefs form after reflection ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        Person maya = sim.getPerson(1);
        Person frank = sim.getPerson(0);
        maya.mind.rememberEvent("Frank shared his water with me when I had none.",
                Memory.KINDNESS_RECEIVED, 80, 0, frank.id);
        maya.mind.rememberEvent("Frank gave me the last of his food.",
                Memory.KINDNESS_RECEIVED, 80, 10, frank.id);
        maya.mind.rememberEvent("We got through the first storm together.",
                Memory.SURVIVAL, 70, 20);
        maya.activity = Types.Activity.IDLE;
        Beliefs.reflectNightly(sim, maya);
        check(!maya.mind.beliefs.isEmpty(), "no belief formed after reflection over heavy memories");
        boolean trustsFrank = false;
        for (Belief b : maya.mind.beliefs) {
            if (Belief.TRUST.equals(b.kind) && b.subjectId == frank.id) trustsFrank = true;
        }
        check(trustsFrank, "no TRUST belief about Frank after two kindnesses: " + beliefsText(maya));
        // Beliefs bias help: Maya's help score toward Frank rises with the belief.
        String formed = beliefsText(maya);
        double withBelief = maya.mind.helpScore(maya, frank.id);
        maya.mind.beliefs.clear();
        double withoutBelief = maya.mind.helpScore(maya, frank.id);
        check(withBelief > withoutBelief,
                "belief did not lift helpScore: " + withBelief + " vs " + withoutBelief);
        System.out.println("  beliefs: " + formed + "; helpScore "
                + round(withoutBelief) + " -> " + round(withBelief) + ": OK");
    }

    private static String beliefsText(Person p) {
        StringBuilder sb = new StringBuilder();
        for (Belief b : p.mind.beliefs) {
            if (sb.length() > 0) sb.append("; ");
            sb.append("\"").append(b.text).append("\" (").append(b.kind)
                    .append(", ").append((int) b.strength).append(")");
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ (c)

    private static void stressIntegral() {
        System.out.println("=== (c) R3 stress as integral: death shock, decay, breakdown ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        Person frank = sim.getPerson(0);
        Person maya = sim.getPerson(1);
        double before = frank.mind.stressLoad;
        sim.die(maya, Types.DeathCause.STARVATION, "starved");
        check(frank.mind.stressLoad > before,
                "death did not raise survivor stressLoad: " + before + " -> " + frank.mind.stressLoad);
        // Slow decay: a comfortable day brings the load down a little.
        frank.body.hunger = 80;
        frank.body.thirst = 80;
        frank.mind.grief = 0;
        frank.body.pain = 0;
        frank.mind.willToLive = 80;
        double loaded = frank.mind.stressLoad;
        frank.mind.stressLoad = 50;
        Stress.dailyTick(sim, frank);
        double decayed = frank.mind.stressLoad;
        check(decayed < 50 && decayed >= 45,
                "stressLoad did not decay slowly: 50 -> " + decayed);
        // Breakdown: past 90, with the cooldown clear.
        frank.mind.stressLoad = 95;
        frank.mind.lastBreakdownMinute = -100000;
        frank.activity = Types.Activity.IDLE;
        double neuroBefore = frank.mind.neuroticism;
        int breakdownsBefore = frank.mind.breakdowns;
        Stress.dailyTick(sim, frank);
        check(frank.mind.breakdowns == breakdownsBefore + 1, "no breakdown past 90");
        check(frank.mind.stressLoad < 95, "breakdown did not release load: " + frank.mind.stressLoad);
        check(frank.mind.neuroticism > neuroBefore,
                "breakdown left no trait mark: neuroticism " + neuroBefore + " -> " + frank.mind.neuroticism);
        System.out.println("  death " + round(before) + " -> " + round(loaded)
                + "; decay 50 -> " + round(decayed)
                + "; breakdown #1, neuroticism up: OK");
    }

    // ------------------------------------------------------------------ (d)

    private static void gossipAndItems() {
        System.out.println("=== (d) R5 gossip + itemised entries ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        Person frank = sim.getPerson(0), maya = sim.getPerson(1), rosa = sim.getPerson(4);
        sim.relationships.noteKindness(sim, frank, maya, 10);
        Relationship frankMaya = sim.relationships.relationship(sim, frank, maya);
        check(!frankMaya.items.isEmpty(), "noteKindness wrote no itemised entry");
        boolean kindnessItem = false;
        for (RelEntry e : frankMaya.items) {
            if (RelEntry.KINDNESS.equals(e.kind)) kindnessItem = true;
        }
        check(kindnessItem, "no KINDNESS item on the pair");
        // Gossip: Frank tells Rosa about Maya; Rosa gets a weaker copy.
        RelEntry item = frankMaya.items.get(0);
        double rosaTrustBefore = sim.relationships.relationship(sim, rosa, maya).trust;
        Gossip.passOn(sim, frank, rosa, maya, item);
        Relationship rosaMaya = sim.relationships.relationship(sim, rosa, maya);
        boolean gossipItem = false;
        for (RelEntry e : rosaMaya.items) {
            if (RelEntry.GOSSIP.equals(e.kind) && "Frank".equals(e.heardFrom)) gossipItem = true;
        }
        check(gossipItem, "gossip left no itemised copy marked heard-from-Frank");
        check(sim.relationships.relationship(sim, rosa, maya).trust != rosaTrustBefore
                        || !rosaMaya.items.isEmpty(),
                "gossip copy had no effect at all");
        // Expiry: an entry past its day is pruned.
        sim.relationships.noteItem(sim, rosa, maya, RelEntry.ARGUMENT,
                "Rosa argued with Maya", 50, 0);
        sim.relationships.pruneItems(sim);
        boolean staleGone = true;
        for (RelEntry e : rosaMaya.items) {
            if ("Rosa argued with Maya".equals(e.text)) staleGone = false;
        }
        check(staleGone, "expired entry was not pruned");
        System.out.println("  kindness item written; gossip copy to Rosa (heard from Frank); expiry prunes: OK");
    }

    // ------------------------------------------------------------------ (e)

    private static void moralCost() {
        System.out.println("=== (e) R13 moral cost: guilt + witness trust ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        Person frank = sim.getPerson(0), maya = sim.getPerson(1);
        double trustBefore = maya.trustTo(frank.id);
        MoralCost.record(sim, frank, MoralCost.BAD,
                "took the last meal while Maya went hungry", List.of(maya));
        check(frank.mind.guilt == 25, "bad act did not add guilt 25: " + frank.mind.guilt);
        check(maya.trustTo(frank.id) < trustBefore,
                "witness trust did not fall: " + trustBefore + " -> " + maya.trustTo(frank.id));
        boolean regret = false;
        boolean moralItem = false;
        for (Memory m : frank.mind.episodic) {
            if (Memory.REGRET.equals(m.kind)) regret = true;
        }
        for (RelEntry e : sim.relationships.relationship(sim, maya, frank).items) {
            if (RelEntry.MORAL.equals(e.kind)) moralItem = true;
        }
        check(regret, "no REGRET memory in the actor");
        check(moralItem, "no MORAL item on the witness pair");
        // A good act eases guilt.
        MoralCost.record(sim, frank, MoralCost.GOOD,
                "gave Maya the last meal when we were both hungry", List.of(maya));
        check(frank.mind.guilt == 15, "good act did not ease guilt 25 -> 15: " + frank.mind.guilt);
        // Guilt decays slowly, a little a day.
        MoralCost.dailyTick(sim, frank);
        check(frank.mind.guilt == 13, "guilt did not decay 2/day: " + frank.mind.guilt);
        System.out.println("  guilt 0 -> 25 -> 15 -> 13; witness trust down; REGRET + MORAL item: OK");
    }

    // ------------------------------------------------------------------ (f)

    private static void routineAndPurpose() {
        System.out.println("=== (f) R9 routine + shared purpose ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        // A fresh camp has eaten and slept but not worked: routine frays.
        sim.routine.routineStrength = 50;
        sim.routine.tickDaily(sim);
        check(sim.routine.routineStrength == 47,
                "routine did not fall 50 -> 47 on a workless day: " + sim.routine.routineStrength);
        // With a strong routine the council chooses a purpose.
        sim.routine.routineStrength = 80;
        sim.routine.purposeKind = "";
        // Everyone has worked today now, so the routine holds.
        for (Person p : sim.people) p.skillLastPracticedMinute[0] = sim.elapsedMinutes;
        sim.routine.tickDaily(sim);
        check(sim.routine.purposeKind != null && !sim.routine.purposeKind.isEmpty(),
                "no purpose chosen at routine 80");
        check(sim.routine.purposeChairId >= 0, "purpose has no chair");
        // The purpose biases the scorer toward its jobs — but only
        // once the camp has a day's food stored (hunger gate: a
        // starving camp does not watch the sea). First assert the gate
        // on the fresh sim's empty stores, then stock the camp and
        // assert the lift.
        Person frank = sim.getPerson(0);
        String kind = sim.routine.purposeKind;
        Types.Activity purposeJob = Routine.PURPOSE_FIRE.equals(kind) ? Types.Activity.MAKE_FIRE
                : Routine.PURPOSE_RAFT.equals(kind) ? Types.Activity.BUILD_RAFT
                : Routine.PURPOSE_RESCUE.equals(kind) ? Types.Activity.WATCH_SEA
                : Types.Activity.FORAGE;
        double gated = UtilityScorer.factor(sim, frank, purposeJob);
        sim.routine.purposeKind = "";
        double withoutPurpose = UtilityScorer.factor(sim, frank, purposeJob);
        if (!Routine.PURPOSE_FOOD.equals(kind)) {
            check(gated == withoutPurpose,
                    "hunger gate did not hold on empty stores: " + withoutPurpose + " -> " + gated);
        }
        sim.routine.purposeKind = kind;
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.FISH_COOKED, 12,
                sim.elapsedMinutes + 2 * Sim.DAY_MINUTES));
        double withPurpose = UtilityScorer.factor(sim, frank, purposeJob);
        check(withPurpose > withoutPurpose,
                "purpose did not lift its job: " + withoutPurpose + " -> " + withPurpose);
        System.out.println("  routine 50 -> 47 workless; purpose \"" + sim.routine.purpose
                + "\" (" + kind + "), chair " + sim.routine.purposeChairId
                + "; gate holds starving (" + round(withoutPurpose) + " -> " + round(gated)
                + "), scorer " + round(withoutPurpose) + " -> " + round(withPurpose) + " fed: OK");
    }

    // ------------------------------------------------------------------ (g)

    private static void ritualAndGrief() {
        System.out.println("=== (g) R10 remembering choice, unresolved grief, invented ritual ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        Person maya = sim.getPerson(1);
        sim.die(maya, Types.DeathCause.STARVATION, "starved");
        String remembrance = sim.rituals.remembranceByDeadId.get(maya.id);
        check(remembrance != null, "death left no remembering choice");
        check(logContains(sim, "cairn") || logContains(sim, "Maya's name")
                        || logContains(sim, "kept something"),
                "no remembering line logged for Maya");
        boolean lossMemory = false;
        for (Person p : sim.people) {
            if (!p.alive || p.id == maya.id) continue;
            for (Memory m : p.mind.episodic) {
                if (Memory.LOSS.equals(m.kind) && m.text.contains("remembered Maya")) lossMemory = true;
            }
        }
        check(lossMemory, "no LOSS remembering memory in the survivors");
        // Skipping: a camp too broken to mark it.
        Sim sim2 = Sim.create(777L, 1795737600000L);
        for (Person p : sim2.people) p.mind.willToLive = 20;
        Person rosa = sim2.getPerson(4);
        sim2.die(rosa, Types.DeathCause.STARVATION, "starved");
        check(sim2.rituals.unresolvedDeadIds.contains(rosa.id),
                "broken camp did not leave the death unresolved");
        check(!sim2.rituals.remembranceByDeadId.containsKey(rosa.id),
                "broken camp still chose a remembering");
        check(logContains(sim2, "Nobody had the strength to mark Rosa"),
                "no skip line for the unmarked death");
        // Anniversary: a year on, the grief resurfaces. Advance 365 real
        // days — the anniversary fires in daily() at the day boundary
        // (deathMinute stays a real minute, never faked negative).
        sim2.advance(365 * Sim.DAY_MINUTES);
        check(logContains(sim2, "A year since Rosa died"),
                "no anniversary resurfacing line");
        // Invented ritual: strong routine, low hope.
        Sim sim3 = Sim.create(20261127L, 1795737600000L);
        sim3.routine.routineStrength = 80;
        for (Person p : sim3.people) p.mind.hope = 40;
        sim3.rituals.lastInventedMinute = -100000;
        sim3.rituals.tickDaily(sim3);
        check(!sim3.rituals.inventedKinds.isEmpty(), "no ritual invented at routine 80, hope 40");
        check(sim3.getPerson(0).mind.hope > 40, "invented ritual did not lift hope");
        System.out.println("  remembering: " + remembrance + "; skip leaves unresolved; anniversary resurfaces; "
                + "invented: " + sim3.rituals.inventedKinds + ": OK");
    }

    // ------------------------------------------------------------------ (h)

    private static void persistenceAndDeterminism() throws Exception {
        System.out.println("=== (h) persistence + determinism ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        Person maya = sim.getPerson(1);
        Person frank = sim.getPerson(0);
        maya.mind.rememberEvent("Frank shared his water with me when I had none.",
                Memory.KINDNESS_RECEIVED, 80, 0, frank.id);
        maya.mind.rememberEvent("Frank gave me the last of his food.",
                Memory.KINDNESS_RECEIVED, 80, 10, frank.id);
        maya.mind.rememberEvent("We got through the first storm together.",
                Memory.SURVIVAL, 70, 20);
        maya.activity = Types.Activity.IDLE;
        Beliefs.reflectNightly(sim, maya);
        frank.mind.stressLoad = 63.5;
        frank.mind.guilt = 25;
        frank.mind.breakdowns = 1;
        sim.routine.routineStrength = 77;
        sim.routine.purposeKind = Routine.PURPOSE_FIRE;
        sim.routine.purpose = "keep the fire going";
        sim.routine.purposeChairId = 0;
        sim.relationships.noteKindness(sim, frank, maya, 10);
        sim.rituals.inventedKinds.add("song");
        Path tmp = Files.createTempFile("castaway-w6", ".json");
        try {
            sim.saveToFile(tmp);
            Sim reloaded = Sim.loadFromFile(tmp);
            Person rMaya = reloaded.getPerson(1);
            Person rFrank = reloaded.getPerson(0);
            check(!rMaya.mind.beliefs.isEmpty(), "beliefs lost across save/load");
            check(rFrank.mind.stressLoad == 63.5, "stressLoad lost: " + rFrank.mind.stressLoad);
            check(rFrank.mind.guilt == 25, "guilt lost: " + rFrank.mind.guilt);
            check(rFrank.mind.breakdowns == 1, "breakdowns lost: " + rFrank.mind.breakdowns);
            check(reloaded.routine.routineStrength == 77, "routine lost: " + reloaded.routine.routineStrength);
            check(Routine.PURPOSE_FIRE.equals(reloaded.routine.purposeKind), "purpose lost");
            check(reloaded.routine.purposeChairId == 0, "purpose chair lost");
            check(!reloaded.relationships.relationship(reloaded, rFrank, rMaya).items.isEmpty(),
                    "itemised entries lost across save/load");
            check(reloaded.rituals.inventedKinds.contains("song"), "invented rituals lost");
            System.out.println("  beliefs/stress/guilt/breakdowns/routine/purpose/items/rituals survive: OK");
        } finally {
            Files.deleteIfExists(tmp);
        }
        // Determinism: same seed, same days, byte-identical JSON.
        Sim a = Sim.create(20261127L, 1795737600000L);
        a.advance(7 * Sim.DAY_MINUTES);
        Sim b = Sim.create(20261127L, 1795737600000L);
        b.advance(7 * Sim.DAY_MINUTES);
        check(a.toJson().equals(b.toJson()), "same-seed 7d runs are not byte-identical");
        System.out.println("  same-seed 7d replay byte-identical: OK");
    }

    // ------------------------------------------------------------------ live

    private static void liveRun() {
        System.out.println("=== live run: 7 days, seeds 20261127 + 777 ===");
        for (long seed : new long[]{20261127L, 777L}) {
            Sim sim = Sim.create(seed, 1795737600000L);
            sim.advance(7 * Sim.DAY_MINUTES);
            int beliefs = 0;
            int gossipItems = 0;
            int moralMemories = 0;
            for (Person p : sim.people) {
                beliefs += p.mind.beliefs.size();
                for (Memory m : p.mind.episodic) {
                    if (Memory.REGRET.equals(m.kind)) moralMemories++;
                }
            }
            for (Person p : sim.people) {
                for (Person q : sim.people) {
                    if (p.id == q.id) continue;
                    for (RelEntry e : sim.relationships.relationship(sim, p, q).items) {
                        if (RelEntry.GOSSIP.equals(e.kind)) gossipItems++;
                    }
                }
            }
            check(sim.sleepViolations == 0,
                    "seed " + seed + ": sleep violations in 7d: " + sim.sleepViolations);
            check(sim.routine.routineStrength >= 0 && sim.routine.routineStrength <= 100,
                    "seed " + seed + ": routine out of range: " + sim.routine.routineStrength);
            for (Person p : sim.people) {
                check(p.mind.stressLoad >= 0 && p.mind.stressLoad <= 100,
                        "seed " + seed + ": stressLoad out of range for " + p.firstName);
                check(p.mind.guilt >= 0 && p.mind.guilt <= 100,
                        "seed " + seed + ": guilt out of range for " + p.firstName);
            }
            System.out.println("  seed " + seed + ": alive=" + sim.aliveCount()
                    + ", beliefs=" + beliefs + ", gossipItems=" + gossipItems
                    + ", regretMemories=" + moralMemories
                    + ", routine=" + round(sim.routine.routineStrength)
                    + ", purpose=\"" + sim.routine.purposeKind + "\""
                    + ", sleepViolations=" + sim.sleepViolations);
        }
    }

    // ------------------------------------------------------------------ util

    private static boolean logContains(Sim sim, String needle) {
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains(needle)) return true;
        }
        return false;
    }

    private static double round(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + message);
        }
    }
}

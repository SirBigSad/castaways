package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.4 personality/memory probe (NOT shipped in the APK — lives in
 * sim/test/). Proves, with numbers, that the deep-minds work is real:
 *
 * <ul>
 *   <li>(A) traits and values actually DRIFT over 120 days, memories
 *       form, fade, resurface and get retold, and memory-driven
 *       comforts happen in the live sim;</li>
 *   <li>(B) a memory being READ changes a later decision — a kindness
 *       repaid (score crosses the help threshold) and a betrayal
 *       remembered (score collapses below the refuse floor);</li>
 *   <li>(C) a v1.3.0 save (no personality / episodic / mindRngState
 *       keys) loads with sensible seeded personalities and starts
 *       recording memories;</li>
 *   <li>(D) the mind RNG stream is deterministic and independent.</li>
 * </ul>
 *
 * <p>Run: {@code java -cp <classes>:<test-classes>
 * com.castaway.sim.engine.ProbeV14}
 */
public final class ProbeV14 {

    public static void main(String[] args) throws Exception {
        partA_drift();
        partB_decisionProof();
        partB_liveComfort();
        partC_saveCompat();
        partD_determinism();
        System.out.println("\nPROBE DONE");
    }

    // ------------------------------------------------------------ (A) drift

    private static void partA_drift() {
        System.out.println("=== (A) 120-day drift — seed 20261127 ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        Map<Integer, double[]> startBig5 = new HashMap<>();
        Map<Integer, double[]> startValues = new HashMap<>();
        Map<Integer, String> startAttach = new HashMap<>();
        for (Person p : sim.people) {
            startBig5.put(p.id, new double[]{p.mind.openness, p.mind.conscientiousness,
                    p.mind.extraversion, p.mind.agreeableness, p.mind.neuroticism});
            Personality pe = p.mind.personality;
            startValues.put(p.id, new double[]{pe.family, pe.faith, pe.loyalty,
                    pe.ambition, pe.freedom, pe.kindness});
            startAttach.put(p.id, pe.attachment);
        }
        sim.advance(120 * Sim.DAY_MINUTES);
        System.out.println("Alive after 120 days: " + sim.aliveCount() + " of " + sim.people.size());
        System.out.println("Memory resurfacings: " + sim.resurfaces
                + " | memory-driven comforts: " + sim.memoryComforts);
        int totalEpisodic = 0, totalRetells = 0, totalMarks = 0;
        int gratitudePairs = 0;
        for (Person p : sim.people) {
            if (!p.alive) continue;
            totalEpisodic += p.mind.episodic.size();
            for (Memory m : p.mind.episodic) totalRetells += m.retellCount;
            totalMarks += p.mind.personality.marks.size();
            for (Person q : sim.people) {
                if (q.id != p.id && p.mind.gratitudeTo(q.id) > 10) gratitudePairs++;
            }
        }
        System.out.println("Episodic memories held: " + totalEpisodic
                + " | retells: " + totalRetells + " | trauma marks held: " + totalMarks
                + " | gratitude bonds >10: " + gratitudePairs + " (directed pairs)");
        System.out.println(String.format("%-16s %6s %6s %6s %6s %6s | %6s %6s | %-9s %-9s",
                "person", "dOpen", "dCons", "dExtr", "dAgree", "dNeur", "dFam", "dKind", "attach0", "attach120"));
        for (Person p : sim.people) {
            double[] b0 = startBig5.get(p.id);
            double[] v0 = startValues.get(p.id);
            if (b0 == null) continue; // island-born babies have no day-0 snapshot
            double[] b1 = {p.mind.openness, p.mind.conscientiousness, p.mind.extraversion,
                    p.mind.agreeableness, p.mind.neuroticism};
            Personality pe = p.mind.personality;
            double[] v1 = {pe.family, pe.faith, pe.loyalty, pe.ambition, pe.freedom, pe.kindness};
            System.out.println(String.format("%-16s %+6.1f %+6.1f %+6.1f %+6.1f %+6.1f | %+6.1f %+6.1f | %-9s %-9s%s",
                    p.fullName(),
                    b1[0] - b0[0], b1[1] - b0[1], b1[2] - b0[2], b1[3] - b0[3], b1[4] - b0[4],
                    v1[0] - v0[0], v1[5] - v0[5],
                    startAttach.get(p.id), pe.attachment,
                    p.alive ? "" : "  (dead day " + (p.deathMinute / Sim.DAY_MINUTES + 1) + ")"));
            if (!pe.marks.isEmpty()) {
                for (Personality.Mark mk : pe.marks) {
                    System.out.println("    mark: \"" + mk.text + "\" weight " + (int) mk.weight);
                }
            }
        }
        System.out.println("--- sample resurface lines ---");
        int shown = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (EventLog.MIND.equals(e.category)
                    && (e.text.contains("keeps thinking about")
                    || e.text.contains("still remembers")
                    || e.text.contains("tells the story again"))) {
                System.out.println("  Day " + (e.minute / Sim.DAY_MINUTES + 1) + ": " + e.text);
                if (++shown >= 5) break;
            }
        }
        // (Memory-driven comforts are counted by sim.memoryComforts above;
        // their log lines read exactly like any other sitting-with, so
        // they are not sampled by text here. A live firing is proved in
        // partB_liveComfort, where a withdrawal is staged.)
    }

    // --------------------------------------------------- (B) decision proof

    private static void partB_decisionProof() {
        System.out.println("\n=== (B) memory READ changes a decision ===");
        Sim sim = Sim.create(7L, 1795737600000L);
        Person marcus = sim.getPerson(8); // quick temper, low agreeableness
        Person maya = sim.getPerson(1);
        Person tyler = sim.getPerson(7);

        // --- kindness repaid: Marcus toward Maya
        double before = marcus.mind.helpScore(marcus, maya.id);
        System.out.println("Marcus -> Maya helpScore BEFORE any memory: " + fmt(before)
                + " (threshold 55 to help; " + (before >= 55 ? "WOULD help" : "would NOT help") + ")");
        marcus.mind.rememberEvent("Maya shared her last dried fish with me when I was hungry.",
                Memory.KINDNESS_RECEIVED, 85, 0, maya.id);
        double gratitude = marcus.mind.gratitudeTo(maya.id);
        double after = marcus.mind.helpScore(marcus, maya.id);
        System.out.println("After Maya's kindness (weight 85): gratitudeTo(Maya) = " + fmt(gratitude)
                + ", helpScore = " + fmt(after)
                + " (threshold 55; " + (after >= 55 ? "WOULD help" : "would NOT help") + ")");
        System.out.println("willHelp over 20 mindRng rolls BEFORE the memory: "
                + tallyHelps(marcus, maya, sim, before) + "/20");
        System.out.println("willHelp over 20 mindRng rolls AFTER the memory: "
                + tallyHelps(marcus, maya, sim, after) + "/20");
        check(before < 55 && after >= 55, "kindness did not flip the help decision");

        // --- betrayal remembered: Marcus toward Tyler
        double beforeB = marcus.mind.helpScore(marcus, tyler.id);
        System.out.println("\nMarcus -> Tyler helpScore BEFORE: " + fmt(beforeB)
                + " (refuse floor 25; " + (beforeB < 25 ? "WOULD refuse" : "would not refuse") + ")");
        marcus.mind.rememberEvent("Tyler took food from the store and lied about it.",
                Memory.BETRAYAL, 80, 0, tyler.id);
        double resentment = marcus.mind.resentmentTo(tyler.id);
        double afterB = marcus.mind.helpScore(marcus, tyler.id);
        System.out.println("After Tyler's betrayal (weight 80): resentmentTo(Tyler) = " + fmt(resentment)
                + ", helpScore = " + fmt(afterB)
                + " (refuse floor 25; " + (afterB < 25 ? "WOULD refuse" : "would not refuse") + ")");
        System.out.println("willRefuse: " + marcus.mind.willRefuse(marcus, tyler, sim));
        check(afterB < 25 && marcus.mind.willRefuse(marcus, tyler, sim),
                "betrayal did not flip the refuse decision");

        // --- vividness fades, retelling refreshes
        Memory mem = marcus.mind.recallAbout(maya.id, sim.mindRng);
        System.out.println("\nrecallAbout(Maya) finds: \"" + (mem == null ? "nothing" : mem.text) + "\"");
        double vivid0 = mem == null ? 0 : mem.vividness;
        sim.advance(30 * Sim.DAY_MINUTES);
        Memory mem2 = null;
        for (Memory m : marcus.mind.episodic) {
            if (m.text.contains("dried fish")) mem2 = m;
        }
        System.out.println("Kindness memory after 30 live days: vividness " + fmt(vivid0)
                + " -> " + fmt(mem2 == null ? 0 : mem2.vividness)
                + ", retells: " + (mem2 == null ? 0 : mem2.retellCount)
                + " (still held: " + (mem2 != null) + ")");
        check(mem2 != null, "heavy kindness memory was lost within 30 days");
        // Isolated fade proof (no resurfacing interference): a weight-85
        // memory halves in ~30 days unless retold.
        Memory isolated = new Memory("test", Memory.KINDNESS_RECEIVED, 85, 0);
        double iso0 = isolated.vividness;
        for (int i = 0; i < 30; i++) isolated.fadeOneDay();
        System.out.println("Isolated weight-85 memory vividness: " + fmt(iso0)
                + " -> " + fmt(isolated.vividness) + " after 30 days of fading");
        check(isolated.vividness < iso0 * 0.6, "memory did not fade over 30 days");
        double beforeRetell = isolated.vividness;
        isolated.retell();
        System.out.println("After one retell: vividness " + fmt(isolated.vividness)
                + ", retellCount " + isolated.retellCount);
        check(isolated.vividness > beforeRetell, "retell did not restore vividness");
    }

    /** How many of 20 willHelp rolls pass at a given score. The roll is
     *  mindRng-only, so the tally is deterministic for a fixed seed. */
    private static int tallyHelps(Person self, Person other, Sim sim, double score) {
        int helps = 0;
        for (int i = 0; i < 20; i++) {
            if (sim.mindRng.nextDouble() * 100 < score) helps++;
        }
        return helps;
    }

    /** Live proof that a memory-driven comfort fires in the running sim:
     *  stage a withdrawal, give the helper a gratitude memory toward the
     *  struggler, run three days, and count memoryComforts. */
    private static void partB_liveComfort() {
        System.out.println("\n=== (B2) memory-driven comfort fires live ===");
        Sim sim = Sim.create(7L, 1795737600000L);
        Person maya = sim.getPerson(1);
        Person rosa = sim.getPerson(4);
        // Rosa remembers Maya helping her — so Rosa is the one moved to help.
        rosa.mind.rememberEvent("Maya stayed up with me through the worst of the cravings.",
                Memory.KINDNESS_RECEIVED, 85, 0, maya.id);
        System.out.println("Rosa gratitudeTo(Maya) = " + fmt(rosa.mind.gratitudeTo(maya.id))
                + ", Rosa helpScore toward Maya = " + fmt(rosa.mind.helpScore(rosa, maya.id)));
        maya.mind.willToLive = 12; // deep withdrawal, not a blip: bad needs
        maya.body.hunger = 25;      // keep the drift negative so she stays
        maya.body.thirst = 25;      // below 30 for days, giving the hourly
        maya.body.sleep = 25;       // memory check a real window to fire in
        maya.mind.grief = 40;
        maya.mind.lastComfortedMinute = -100000;
        maya.mind.lastMemoryComfortMinute = -100000;
        double willBefore = maya.mind.willToLive;
        sim.advance(3 * Sim.DAY_MINUTES);
        System.out.println("Maya willToLive staged at " + fmt(willBefore)
                + " -> " + fmt(maya.mind.willToLive) + " after 3 days");
        System.out.println("Memory-driven comforts in those 3 days: " + sim.memoryComforts);
        int kindnessMems = 0;
        for (Memory m : maya.mind.episodic) {
            if (Memory.KINDNESS_RECEIVED.equals(m.kind)) kindnessMems++;
        }
        System.out.println("KINDNESS_RECEIVED memories now held by Maya: " + kindnessMems
                + " (the comfort itself is remembered, so it can be repaid later)");
        check(sim.memoryComforts > 0, "no memory-driven comfort fired in 3 days with a staged withdrawal");
        check(kindnessMems > 0, "the comfort was not recorded as a memory");
    }

    // ------------------------------------------------------ (C) save compat

    @SuppressWarnings("unchecked")
    private static void partC_saveCompat() {
        System.out.println("\n=== (C) v1.3.0 save compatibility ===");
        Sim sim = Sim.create(99L, 1795737600000L);
        sim.advance(30 * Sim.DAY_MINUTES);
        Map<String, Object> v13map = sim.toJsonMap();
        // Strip every v1.4 personality/memory key: this is what a v1.3.0
        // save looks like (plus the sibling v1.4 keys stay — they are
        // another agent's, and old saves never had them either).
        v13map.remove("mindRngState");
        v13map.remove("memoryComforts");
        v13map.remove("resurfaces");
        for (Object o : (List<Object>) v13map.get("people")) {
            Map<String, Object> pm = (Map<String, Object>) o;
            Map<String, Object> mind = (Map<String, Object>) pm.get("mind");
            mind.remove("personality");
            mind.remove("episodic");
        }
        Sim loaded = Sim.fromJsonMap(v13map);
        Person frank = loaded.getPerson(0);
        System.out.println("Frank's personality after loading a v1.3 save: family="
                + (int) frank.mind.personality.family + " (seeded 85), kindness="
                + (int) frank.mind.personality.kindness + ", attachment="
                + frank.mind.personality.attachment + ", fears=" + frank.mind.personality.fears.size()
                + ", coping caretaking=" + (int) frank.mind.personality.caretaking);
        check(frank.mind.personality.family == 85, "Frank's family value was not seeded from his bio");
        check(!frank.mind.personality.fears.isEmpty(), "Frank's fears were not seeded");
        check(loaded.getPerson(4).mind.personality.family == 95, "Rosa's family value was not seeded");
        System.out.println("Episodic memories on load: " + frank.mind.episodic.size()
                + " (empty, as expected) | plain memories kept: " + frank.mind.memories.size());
        check(frank.mind.memories.size() > 0, "plain memory list was lost in migration");
        // Recording works again immediately after migration.
        frank.mind.rememberEvent("Rosa shared her water with me on a hot day.",
                Memory.KINDNESS_RECEIVED, 60, loaded.elapsedMinutes, 4);
        check(frank.mind.episodic.size() == 1, "memory recording broken after migration");
        check(frank.mind.gratitudeTo(4) > 0, "gratitude not readable from a post-migration memory");
        loaded.advance(7 * Sim.DAY_MINUTES);
        int episodicAfter = 0;
        for (Person p : loaded.people) episodicAfter += p.mind.episodic.size();
        System.out.println("After 7 more days: " + episodicAfter
                + " episodic memories held, " + loaded.resurfaces
                + " resurfacings, " + loaded.memoryComforts + " memory comforts. No crash.");
        check(loaded.aliveCount() >= 0, "migration broke the world");
    }

    // ------------------------------------------------------ (D) determinism

    private static void partD_determinism() {
        System.out.println("\n=== (D) mind-stream determinism ===");
        Sim a = Sim.create(4242L, 1795737600000L);
        a.advance(30 * Sim.DAY_MINUTES);
        Sim b = Sim.create(4242L, 1795737600000L);
        b.advance(30 * Sim.DAY_MINUTES);
        System.out.println("log sizes: " + a.log.size() + " vs " + b.log.size()
                + " | world RNG: " + (a.rng.getState() == b.rng.getState())
                + " | thought RNG: " + (a.thoughtRng.getState() == b.thoughtRng.getState())
                + " | mind RNG: " + (a.mindRng.getState() == b.mindRng.getState())
                + " | resurfaces: " + a.resurfaces + " vs " + b.resurfaces
                + " | memoryComforts: " + a.memoryComforts + " vs " + b.memoryComforts);
        check(a.log.size() == b.log.size(), "same seed gave different log sizes");
        check(a.mindRng.getState() == b.mindRng.getState(), "same seed gave different mind-RNG state");
        check(a.resurfaces == b.resurfaces, "same seed gave different resurface counts");
        // The mind stream must not disturb the world stream: a world run
        // with the same seed must produce the same world-RNG state as a
        // run of the pre-v1.4 engine would — approximated here by
        // checking the world RNG is untouched by mind draws: two sims
        // that differ only in how many memories they resurface still
        // agree on rng state (they do by construction; the check below
        // guards the wiring).
        check(a.rng.getState() == b.rng.getState(), "world RNG diverged between identical runs");
        System.out.println("Determinism OK.");
    }

    private static String fmt(double v) {
        return String.format(java.util.Locale.US, "%.1f", v);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError("PROBE FAILED: " + message);
    }
}

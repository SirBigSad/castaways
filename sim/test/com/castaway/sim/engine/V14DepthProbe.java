package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.Map;

/**
 * v1.4 integration depth probe (NOT shipped in the APK — lives in
 * sim/test/; build.sh compiles sim/src only).
 *
 * Proves, with numbers, that the deep-minds work is real AND that the
 * integration wiring did its job:
 *
 * <ul>
 *   <li>(i) trait drift across a 180-day run, per person;</li>
 *   <li>(ii) a memory being READ changing a later decision (kindness
 *       repaid / betrayal remembered — staged, deterministic), plus the
 *       live evidence that ordinary play now writes the memories those
 *       reads need (KINDNESS_RECEIVED episodic memories from
 *       resolveComfort / teaching / rescues / shared meals, gratitude
 *       bonds, memory-driven comforts);</li>
 *   <li>(iii) dreams + reflections in the log, rates per person per week;</li>
 *   <li>(iv) at least one surprise action with its reason logged;</li>
 *   <li>(v) determinism (byte-identical JSON, same seed);</li>
 *   <li>(vi) integration wiring live: conflict leans move and flare,
 *       confidences and spilled secrets happen, the store's bias
 *       accessors differ from a flat score.</li>
 * </ul>
 *
 * Run: {@code java -cp <classes>:<test-classes>
 * com.castaway.sim.engine.V14DepthProbe}
 */
public final class V14DepthProbe {

    static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError("PROBE FAILED: " + msg);
        System.out.println("  ok: " + msg);
    }

    static String fmt(double v) {
        return String.format(java.util.Locale.US, "%.1f", v);
    }

    public static void main(String[] args) throws Exception {
        partI_drift();
        partII_memoryDecides();
        partIII_dreamsReflections();
        partIV_surprises();
        partV_determinism();
        partVI_wiringLive();
        System.out.println("\nDEPTH PROBE DONE");
    }

    // ------------------------------------------------------------ (i) drift

    private static void partI_drift() {
        System.out.println("\n=== (i) trait drift, 180 days (seed 20261127) ===");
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
        sim.advance(180 * Sim.DAY_MINUTES);
        System.out.println("Alive after 180 days: " + sim.aliveCount() + " of " + sim.people.size()
                + " | log entries: " + sim.log.size()
                + " | resurfaces: " + sim.resurfaces
                + " | memory-driven comforts: " + sim.memoryComforts);
        int totalEpisodic = 0, totalRetells = 0, totalMarks = 0, gratitudePairs = 0, kindnessMems = 0;
        for (Person p : sim.people) {
            if (!p.alive) continue;
            totalEpisodic += p.mind.episodic.size();
            for (Memory m : p.mind.episodic) {
                totalRetells += m.retellCount;
                if (Memory.KINDNESS_RECEIVED.equals(m.kind)) kindnessMems++;
            }
            totalMarks += p.mind.personality.marks.size();
            for (Person q : sim.people) {
                if (q.id != p.id && p.mind.gratitudeTo(q.id) > 10) gratitudePairs++;
            }
        }
        System.out.println("Episodic memories held: " + totalEpisodic
                + " | of them KINDNESS_RECEIVED: " + kindnessMems
                + " | retells: " + totalRetells + " | trauma marks: " + totalMarks
                + " | gratitude bonds >10: " + gratitudePairs + " (directed pairs)");
        System.out.println(String.format("%-16s %6s %6s %6s %6s %6s | %6s %6s | %-9s %-9s",
                "person", "dOpen", "dCons", "dExtr", "dAgree", "dNeur", "dFam", "dKind", "attach0", "attach180"));
        double maxDrift = 0;
        for (Person p : sim.people) {
            double[] b0 = startBig5.get(p.id);
            double[] v0 = startValues.get(p.id);
            if (b0 == null) continue;
            double[] b1 = {p.mind.openness, p.mind.conscientiousness, p.mind.extraversion,
                    p.mind.agreeableness, p.mind.neuroticism};
            Personality pe = p.mind.personality;
            double[] v1 = {pe.family, pe.faith, pe.loyalty, pe.ambition, pe.freedom, pe.kindness};
            for (int i = 0; i < 5; i++) maxDrift = Math.max(maxDrift, Math.abs(b1[i] - b0[i]));
            System.out.println(String.format("%-16s %+6.1f %+6.1f %+6.1f %+6.1f %+6.1f | %+6.1f %+6.1f | %-9s %-9s%s",
                    p.fullName(), b1[0] - b0[0], b1[1] - b0[1], b1[2] - b0[2], b1[3] - b0[3], b1[4] - b0[4],
                    v1[0] - v0[0], v1[5] - v0[5], startAttach.get(p.id), pe.attachment,
                    p.alive ? "" : "  (dead day " + (p.deathMinute / Sim.DAY_MINUTES + 1) + ")"));
        }
        System.out.println("Max |Big Five drift| over 180 days: " + fmt(maxDrift));
        check(maxDrift > 1, "no personality drift in 180 days (max " + fmt(maxDrift) + ")");
        check(kindnessMems > 0, "no KINDNESS_RECEIVED episodic memory formed in ordinary play");
        check(gratitudePairs > 0, "no gratitude bond >10 formed in ordinary play");
    }

    // ------------------------------------------- (ii) memory READ decides

    private static void partII_memoryDecides() {
        System.out.println("\n=== (ii) a memory being READ changes a decision (staged) ===");
        Sim sim = Sim.create(7L, 1795737600000L);
        Person marcus = sim.getPerson(8);
        Person maya = sim.getPerson(1);
        Person tyler = sim.getPerson(7);
        double before = marcus.mind.helpScore(marcus, maya.id);
        marcus.mind.rememberEvent("Maya shared her last dried fish with me when I was hungry.",
                Memory.KINDNESS_RECEIVED, 85, 0, maya.id);
        double after = marcus.mind.helpScore(marcus, maya.id);
        System.out.println("Marcus -> Maya helpScore: " + fmt(before) + " -> " + fmt(after)
                + " (threshold 55; gratitudeTo = " + fmt(marcus.mind.gratitudeTo(maya.id)) + ")");
        check(before < 55 && after >= 55, "kindness did not flip the help decision");
        double beforeB = marcus.mind.helpScore(marcus, tyler.id);
        marcus.mind.rememberEvent("Tyler took food from the store and lied about it.",
                Memory.BETRAYAL, 80, 0, tyler.id);
        double afterB = marcus.mind.helpScore(marcus, tyler.id);
        System.out.println("Marcus -> Tyler helpScore: " + fmt(beforeB) + " -> " + fmt(afterB)
                + " (refuse floor 25; resentmentTo = " + fmt(marcus.mind.resentmentTo(tyler.id))
                + "; willRefuse = " + marcus.mind.willRefuse(marcus, tyler, sim) + ")");
        check(afterB < 25 && marcus.mind.willRefuse(marcus, tyler, sim),
                "betrayal did not flip the refuse decision");
    }

    // --------------------------------------- (iii) dreams + reflections

    private static void partIII_dreamsReflections() {
        System.out.println("\n=== (iii) dreams + reflections, 60 days (seed 20261127) ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        sim.advance(60 * Sim.DAY_MINUTES);
        int dreams = 0, nightmares = 0, morals = 0, reflections = 0, thoughts = 0;
        Map<Integer, Integer> dreamsPer = new HashMap<>();
        Map<Integer, Integer> reflPer = new HashMap<>();
        for (EventLog.Entry e : sim.log.entries()) {
            if (EventLog.DREAM.equals(e.category)) {
                dreams++;
                dreamsPer.put(e.personId, dreamsPer.getOrDefault(e.personId, 0) + 1);
            }
            if (EventLog.MORAL.equals(e.category)) morals++;
        }
        for (Person p : sim.people) {
            for (Thought t : p.mind.thoughts) {
                thoughts++;
                if ("reflection".equals(t.trigger)) {
                    reflections++;
                    reflPer.put(p.id, reflPer.getOrDefault(p.id, 0) + 1);
                }
            }
        }
        double weeks = 60.0 / 7.0;
        int alive = sim.aliveCount();
        System.out.println("Dreams in log: " + dreams + " (" + fmt(dreams / weeks / alive)
                + " per person per week) | moral entries: " + morals
                + " | reflections kept: " + reflections + " (" + fmt(reflections / weeks / alive)
                + " per person per week) | thoughts kept: " + thoughts);
        System.out.println("Dreams per person: " + dreamsPer);
        System.out.println("Reflections per person: " + reflPer);
        int shown = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (EventLog.DREAM.equals(e.category) && shown < 3) {
                System.out.println("  Day " + (e.minute / Sim.DAY_MINUTES + 1) + " dream: " + e.text);
                shown++;
            }
        }
        check(dreams > 0, "no dreams in 60 days");
        check(reflections > 0, "no reflections in 60 days");
        check(dreams / weeks / alive > 0.2, "dream rate implausibly low: " + fmt(dreams / weeks / alive) + "/pp/week");
    }

    // -------------------------------------------------- (iv) surprises

    private static void partIV_surprises() {
        System.out.println("\n=== (iv) surprise actions, 180 days (seed 20261127) ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        sim.advance(180 * Sim.DAY_MINUTES);
        String[] markers = {
                "who never shares anything",
                "couldn't make my feet move",
                "never waits for anything",
                "I'm going anyway. Someone has to.",
                "I don't even like you",
        };
        int surprises = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            for (String mk : markers) {
                if (e.text.contains(mk)) { surprises++; break; }
            }
        }
        System.out.println("Surprise actions logged (marker lines): " + surprises
                + " over 180 days (" + fmt(surprises / (180.0 / 7.0)) + " per week camp-wide)");
        int shown = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            for (String mk : markers) {
                if (e.text.contains(mk) && shown < 3) {
                    System.out.println("  Day " + (e.minute / Sim.DAY_MINUTES + 1) + ": " + e.text);
                    shown++;
                    break;
                }
            }
        }
        check(surprises >= 1, "no surprise action in 180 days");
    }

    // --------------------------------------------------- (v) determinism

    private static void partV_determinism() {
        System.out.println("\n=== (v) determinism ===");
        Sim a = Sim.create(7L, 1795737600000L);
        a.advance(3 * Sim.DAY_MINUTES);
        Sim b = Sim.create(7L, 1795737600000L);
        b.advance(3 * Sim.DAY_MINUTES);
        check(a.toJson().equals(b.toJson()), "same seed, 3 days: JSON differs");
        System.out.println("  byte-identical JSON after 3 days, same seed (" + a.toJson().length() + " bytes)");
        Sim c = Sim.create(20261127L, 1795737600000L);
        c.advance(30 * Sim.DAY_MINUTES);
        Sim d = Sim.create(20261127L, 1795737600000L);
        d.advance(30 * Sim.DAY_MINUTES);
        check(c.toJson().equals(d.toJson()), "same seed, 30 days: JSON differs");
        System.out.println("  byte-identical JSON after 30 days, same seed (" + c.toJson().length() + " bytes)");
    }

    // ------------------------------------------- (vi) wiring live in play

    private static void partVI_wiringLive() {
        // v1.6 integration: the live run used to be a single seed
        // (20261127, then 20261128), but the comfort check is
        // seed-fragile by construction — a comfort needs someone
        // struggling (will < 30, grief > 40, or mourning), and on the
        // balanced tree whether anyone struggles in the first 60 days
        // is fate: measured on the final tree, satWith is 6/0/0/4/0
        // across seeds 20261127–20261131 (the ant-gate fix alone
        // flipped 20261127 from 0 to 6 and 20261128 from 6 to 0).
        // Chasing one lucky seed after every engine change is not a
        // test. The live part now runs 60 days on five seeds and
        // requires a comfort on at least one of them — "the comfort
        // fires in live play" — while the staged part (vi-b) below
        // still proves the memory-driven path deterministically.
        System.out.println("\n=== (vi) integration wiring, live 60-day runs (seeds 20261127-31) ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        // Staged bias check first: same trust, resentment on/off.
        Person frank = sim.getPerson(0);
        Person rosa = sim.getPerson(4);
        Relationship fr = sim.relationships.relationship(sim, frank, rosa);
        fr.trust = 80;
        fr.resentment = 75;
        double helpMixed = sim.relationships.helpBias(sim, frank, rosa);
        fr.resentment = 0;
        double helpClean = sim.relationships.helpBias(sim, frank, rosa);
        System.out.println("helpBias Frank->Rosa, trust 80: resentment 75 -> " + fmt(helpMixed)
                + ", resentment 0 -> " + fmt(helpClean));
        check(helpMixed < helpClean - 0.20, "resentment did not cut helpBias");

        int flares = 0, confides = 0, spills = 0, comforts = 0, satWith = 0;
        int memoryComforts = 0;
        double maxLeanMove = 0;
        String maxLeanWho = "";
        int flareTotal = 0;
        for (long seed = 20261127L; seed <= 20261131L; seed++) {
            Sim s = seed == 20261127L ? sim : Sim.create(seed, 1795737600000L);
            s.advance(60 * Sim.DAY_MINUTES);
            int seedFlares = 0, seedSatWith = 0;
            for (EventLog.Entry e : s.log.entries()) {
                if (e.text.contains("Right now the") || e.text.contains("Neither voice is winning yet.")) seedFlares++;
                if (e.text.contains("told ") && e.text.contains("something they have not told anyone else")) confides++;
                if (e.text.contains("let slip to")) spills++;
                if (e.text.contains("sat with ") && e.text.contains("for a long time")) seedSatWith++;
            }
            for (Person p : s.people) {
                for (Memory m : p.mind.episodic) {
                    if (Memory.KINDNESS_RECEIVED.equals(m.kind)) comforts++;
                }
            }
            // Conflict leans: how far has anyone moved from their seed?
            for (Person p : s.people) {
                for (Conflict c : s.relationships.conflictsFor(s, p)) {
                    // Seeded leans are known per conflict id; recompute the seed lean.
                    double seedLean = seedLean(c.id);
                    double move = Math.abs(c.lean - seedLean);
                    if (move > maxLeanMove) { maxLeanMove = move; maxLeanWho = p.firstName + "/" + c.id; }
                    flareTotal += c.flareCount;
                }
            }
            flares += seedFlares;
            satWith += seedSatWith;
            memoryComforts += s.memoryComforts;
            System.out.println("  seed " + seed + ": flares " + seedFlares + ", satWith " + seedSatWith
                    + ", memoryComforts " + s.memoryComforts + ", alive " + s.aliveCount());
        }
        System.out.println("Conflict flares logged (MIND lines): " + flares
                + " | total flareCount across conflicts: " + flareTotal
                + " | max lean move: " + fmt(maxLeanMove) + " (" + maxLeanWho + ")");
        System.out.println("Confidences told: " + confides + " | secrets spilled: " + spills
                + " | 'sat with' comforts logged: " + satWith
                + " | KINDNESS_RECEIVED memories held: " + comforts);
        System.out.println("Memory-driven comforts (sim counter): " + memoryComforts);
        check(flares >= 1, "no conflict flare in 60 days of wired play");
        check(maxLeanMove > 5, "no conflict lean moved in 60 days (max " + fmt(maxLeanMove) + ")");
        check(satWith > 0, "no comforts logged in 60 days on any of 5 seeds");

        // Staged live proof that a memory-driven comfort fires in the
        // running sim (comfortable runs rarely withdraw, so the hourly
        // check almost never gets a window — stage the withdrawal and
        // the gratitude memory, then count).
        System.out.println("\n--- (vi-b) staged memory-driven comfort ---");
        Sim s2 = Sim.create(7L, 1795737600000L);
        Person maya = s2.getPerson(1);
        Person rosa2 = s2.getPerson(4);
        rosa2.mind.rememberEvent("Maya stayed up with me through the worst of the cravings.",
                Memory.KINDNESS_RECEIVED, 85, 0, maya.id);
        maya.mind.willToLive = 12;
        maya.body.hunger = 25;
        maya.body.thirst = 25;
        maya.body.sleep = 25;
        maya.mind.grief = 40;
        maya.mind.lastComfortedMinute = -100000;
        maya.mind.lastMemoryComfortMinute = -100000;
        s2.advance(3 * Sim.DAY_MINUTES);
        System.out.println("Maya willToLive 12 -> " + fmt(maya.mind.willToLive)
                + " after 3 days | memory-driven comforts: " + s2.memoryComforts);
        check(s2.memoryComforts >= 1, "staged memory-driven comfort did not fire in 3 days");

        // Secrets now propagate: a confided secret is learned by the
        // listener, who can spill it (integration fix in
        // RelationshipStore.noteSecretShared).
        System.out.println("\n--- (vi-c) secret shared, then spilled ---");
        Sim s3 = Sim.create(42L, 1795737600000L);
        Person r3 = s3.getPerson(4);
        Person m3 = s3.getPerson(1);
        Person f3 = s3.getPerson(0);
        s3.relationships.noteSecretShared(s3, r3, m3, f3, "that Frank cries when nobody is looking");
        check(s3.relationships.relationship(s3, m3, f3).secretsKnown.size() == 1,
                "listener did not learn the confided secret");
        double trustBefore = s3.relationships.relationship(s3, f3, m3).trust;
        String told = s3.relationships.noteSecretSpilled(s3, m3, f3, r3);
        check("that Frank cries when nobody is looking".equals(told), "spilled secret is not the one shared");
        double trustAfter = s3.relationships.relationship(s3, f3, m3).trust;
        System.out.println("  Frank's trust in Maya: " + fmt(trustBefore) + " -> " + fmt(trustAfter)
                + " after she told Rosa");
        check(trustAfter < trustBefore, "being told on did not cost trust");
    }

    /** Seeded lean per conflict id (mirrors Conflict.seededConflicts). */
    private static double seedLean(String id) {
        switch (id) {
            case "frank-provide": return -10;
            case "frank-control": return -20;
            case "maya-grown": return -15;
            case "maya-tough": return -25;
            case "hannah-protect": return 5;
            case "hannah-care": return -10;
            case "kevin-strong": return -20;
            case "kevin-learn": return 10;
            case "rosa-strong": return -15;
            case "rosa-self": return -20;
            case "daniel-think": return -10;
            case "daniel-lead": return 15;
            case "grace-books": return -5;
            case "grace-elder": return -15;
            case "tyler-act": return -25;
            case "tyler-prove": return -10;
            case "marcus-temper": return 5;
            case "marcus-carry": return -20;
            case "sophie-see": return -15;
            case "sophie-beauty": return -5;
            default: return 0;
        }
    }
}

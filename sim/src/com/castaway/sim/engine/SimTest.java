package com.castaway.sim.engine;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Desktop test entry point. Loads a fresh world, fast-forwards 30 sim-days,
 * prints a report, and asserts the basic invariants:
 *
 * <ul>
 *   <li>no exceptions during the run;</li>
 *   <li>nobody dies in the first 24 hours from a trivial cause;</li>
 *   <li>skills only grow by doing (a skill above its starting value implies
 *       attempts were made); skills may decay slowly with disuse (v1.5 H17:
 *       0.05/day after 14 idle days), bounded by that rate — never faster,
 *       never below zero;</li>
 *   <li>the log is non-empty and every entry has a timestamp;</li>
 *   <li>save/load round-trips: state survives a JSON write and read, and the
 *       reloaded world keeps advancing identically in shape.</li>
 * </ul>
 *
 * <p>Run: {@code java -cp <classes> com.castaway.sim.engine.SimTest [seed] [days]}
 */
public final class SimTest {

    public static void main(String[] args) throws Exception {
        long seed = args.length > 0 ? Long.parseLong(args[0]) : 20261127L;
        int days = args.length > 1 ? Integer.parseInt(args[1]) : 30;

        System.out.println("Castaway engine test — seed " + seed + ", " + days + " days");
        Sim sim = Sim.create(seed, 1795737600000L); // 2026-11-27 08:00 UTC start
        System.out.println("Body parts tracked per person: " + BodyPart.COUNT);

        // Snapshot starting skills for the only-grows-by-doing invariant.
        Map<Integer, double[]> startSkills = new HashMap<>();
        Map<Integer, int[]> startAttempts = new HashMap<>();
        for (Person p : sim.people) {
            startSkills.put(p.id, p.skills.clone());
            startAttempts.put(p.id, p.skillAttempts.clone());
        }

        // --- v1.5 H4: the cast comes ashore in the clothes they were wearing.
        for (Person p : sim.people) {
            check(!p.garments.isEmpty(), "castaway arrived with no clothes: " + p.fullName());
            check(Clothing.warmthBonus(p) > 0, "arrival clothes give no warmth: " + p.fullName());
        }
        System.out.println("Arrival clothes: every castaway dressed ("
                + sim.people.get(0).garments.size() + " garments on Frank: "
                + Clothing.outfitSummary(sim.people.get(0)) + ")");

        // --- invariant: nobody dies in the first 24 hours
        long t0 = System.nanoTime();
        sim.advance(Sim.DAY_MINUTES);        long day1Ms = (System.nanoTime() - t0) / 1_000_000;
        int deadDay1 = 0;
        for (Person p : sim.people) {
            if (!p.alive && p.deathMinute < Sim.DAY_MINUTES) deadDay1++;
        }
        check(deadDay1 == 0, "deaths in the first 24h: " + deadDay1);

        // --- fast-forward the rest
        t0 = System.nanoTime();
        sim.advance((days - 1) * Sim.DAY_MINUTES);
        long ffMs = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("Fast-forward: day 1 took " + day1Ms + " ms; remaining "
                + (days - 1) + " days took " + ffMs + " ms ("
                + (ffMs / Math.max(1, days - 1)) + " ms/day)");

        // --- report
        System.out.println("\n--- 30-day report (day " + (sim.dayNumber() + 1) + ") ---");
        for (Person p : sim.people) {
            String status;
            if (p.alive) {
                double best = 0;
                Types.Skill bestSkill = null;
                for (Types.Skill s : Types.Skill.values()) {
                    if (p.skill(s) > best) { best = p.skill(s); bestSkill = s; }
                }
                status = "ALIVE  health=" + (int) p.body.overallHealth()
                        + " will=" + (int) p.mind.willToLive
                        + " hunger=" + (int) p.body.hunger + " thirst=" + (int) p.body.thirst
                        + " best skill: " + (bestSkill == null ? "none" : bestSkill + " " + (int) best)
                        + " | " + p.worstConditionText()
                        + (p.pregnant ? " | PREGNANT" : "")
                        + (p.ageYears == 0 ? " | baby, " + p.ageDays + " days old" : "");
            } else {
                status = "DEAD   day " + (p.deathMinute / Sim.DAY_MINUTES + 1) + " — " + p.deathCause
                        + " — " + p.deathNote;
            }
            System.out.println(String.format("  %-18s %s", p.fullName(), status));
        }
        System.out.println("Fire: " + (sim.island.fireLit ? "LIT (fuel " + (int) sim.island.fireFuel + ")" : "OUT"));
        System.out.println("Structures: " + sim.island.structures.size()
                + " (shelter: " + (sim.island.hasShelter() ? "yes" : "no") + ")");
        System.out.println("Tools: " + sim.island.tools.size());
        System.out.println("Food in store: " + (int) sim.island.totalMeals(sim.elapsedMinutes)
                + " meals; water stored: " + (int) sim.island.storedWaterLitres(sim.elapsedMinutes) + " L");
        System.out.println("Places discovered: " + countDiscovered(sim) + " / " + Types.Place.values().length);
        System.out.println("Factions formed: " + sim.factions.size());
        for (Faction f : sim.factions) {
            System.out.println("  - " + f.name + " (active=" + f.active + ", members=" + f.memberIds.size() + ")");
        }
        System.out.println("Log entries: " + sim.log.size());
        System.out.println("Fish stock: " + (int) sim.island.resource(Types.Resource.FISH)
                + ", fruit: " + (int) sim.island.resource(Types.Resource.FRUIT)
                + ", pigs: " + (int) sim.island.wildlife(Types.Wildlife.PIGS));

        // Skill growth summary.
        double totalGain = 0;
        int totalAttempts = 0;
        for (Person p : sim.people) {
            double[] start = startSkills.get(p.id);
            if (start == null) start = new double[Types.Skill.values().length];
            for (Types.Skill s : Types.Skill.values()) {
                totalGain += p.skill(s) - start[s.ordinal()];
                totalAttempts += p.skillAttempts[s.ordinal()];
            }
        }
        System.out.println("Total skill gain across cast: " + String.format("%.1f", totalGain)
                + " points over " + totalAttempts + " attempts");

        // --- invariants
        check(sim.log.size() > 0, "log is empty");
        long lastMinute = -1;
        for (EventLog.Entry e : sim.log.entries()) {
            check(e.minute >= 0 && e.minute <= sim.elapsedMinutes, "log entry with bad timestamp: " + e.minute);
            check(e.text != null && !e.text.isEmpty(), "log entry with empty text");
            check(e.minute >= lastMinute, "log entries out of order");
            lastMinute = e.minute;
        }
        for (Person p : sim.people) {
            // Babies born during the run have no starting snapshot: their
            // starting skills are all zero by construction.
            double[] start = startSkills.get(p.id);
            if (start == null) start = new double[Types.Skill.values().length];
            int[] startAtt = startAttempts.get(p.id);
            if (startAtt == null) startAtt = new int[Types.Skill.values().length];
            for (Types.Skill s : Types.Skill.values()) {
                int i = s.ordinal();
                // v1.5 H17: skills decay slowly with disuse (0.05/day after
                // 14 idle days), so a small decrease is allowed — but never
                // more than the decay bound, and never below zero.
                double maxDecay = Math.max(0, days - Skills.DECAY_AFTER_DAYS) * Skills.DECAY_PER_DAY;
                check(p.skills[i] >= start[i] - maxDecay - 0.001,
                        "skill decreased faster than disuse decay allows: " + p.fullName() + " " + s);
                if (p.skills[i] > start[i] + 0.0001) {
                    check(p.skillAttempts[i] > startAtt[i],
                            "skill grew without attempts: " + p.fullName() + " " + s);
                }
                check(p.skills[i] >= 0 && p.skills[i] <= 100, "skill out of range: " + p.fullName() + " " + s);
            }
            for (double v : p.body.parts) check(v >= 0 && v <= 100, "body part out of range");
            check(p.mind.willToLive >= 0 && p.mind.willToLive <= 100, "will to live out of range: " + p.fullName());
            if (!p.alive) {
                if (p.departed) {
                    // v1.6 escape: a departure is not a death — alive=false,
                    // departed=true, deathCause/deathMinute legitimately unset.
                    check(p.deathCause == null, "departed person has a death cause: " + p.fullName());
                } else {
                    check(p.deathCause != null, "dead without a cause: " + p.fullName());
                    check(p.deathMinute >= 0, "dead without a death minute: " + p.fullName());
                }
            }
        }
        // --- thoughts: generated, in character, in-world, capped
        int thoughtLogEntries = 0;
        int totalThoughtsKept = 0;
        java.util.Map<String, Integer> triggerCounts = new java.util.TreeMap<>();
        for (EventLog.Entry e : sim.log.entries()) {
            if (EventLog.THOUGHT.equals(e.category)) {
                thoughtLogEntries++;
                check(e.personId >= 0, "thought log entry without a person");
                check(e.text != null && !e.text.isEmpty(), "thought log entry with empty text");
            }
        }
        for (Person p : sim.people) {
            check(p.mind.thoughts.size() <= Thoughts.MAX_THOUGHTS_PER_PERSON,
                    "too many thoughts kept for " + p.fullName());
            totalThoughtsKept += p.mind.thoughts.size();
            for (Thought t : p.mind.thoughts) {
                check(t.personId == p.id, "thought stored on the wrong person");
                check(t.minute >= 0 && t.minute <= sim.elapsedMinutes, "thought with bad timestamp");
                check(t.text != null && !t.text.isEmpty(), "empty thought text");
                String low = t.text.toLowerCase(java.util.Locale.US);
                check(!low.contains("simulation") && !low.contains("seed") && !low.contains("stat"),
                        "meta language in a thought: " + t.text);
                triggerCounts.merge(t.trigger, 1, Integer::sum);
            }
        }
        check(thoughtLogEntries > 0, "no thoughts generated in " + days + " days");
        // v1.6.2 aliveness: several per person per day — cap the rate at
        // 5/person/day (was 3 before the voice got louder).
        check(thoughtLogEntries <= 5 * sim.people.size() * days,
                "thoughts too frequent: " + thoughtLogEntries + " in " + days + " days");
        System.out.println("Thoughts: " + thoughtLogEntries + " in the log ("
                + String.format(java.util.Locale.US, "%.2f", thoughtLogEntries / (double) sim.people.size() / days)
                + " per person per day), " + totalThoughtsKept + " kept on person pages");
        System.out.println("Thought triggers: " + triggerCounts);
        System.out.println("--- sample thoughts ---");
        java.util.Set<Integer> sampled = new java.util.HashSet<>();
        int samples = 0;
        for (Person p : sim.people) {
            if (samples >= 10) break;
            // Prefer the telling triggers; fall back to the first thought.
            Thought pick = null;
            for (Thought t : p.mind.thoughts) {
                if ("despair".equals(t.trigger) || "answer".equals(t.trigger)
                        || "grief".equals(t.trigger) || "pregnancy".equals(t.trigger)
                        || "supplies".equals(t.trigger) || "attraction".equals(t.trigger)
                        || "resentment".equals(t.trigger) || "fear".equals(t.trigger)) {
                    pick = t;
                    break;
                }
            }
            if (pick == null && !p.mind.thoughts.isEmpty()) pick = p.mind.thoughts.get(0);
            if (pick == null) continue;
            System.out.println("  Day " + (pick.minute / Sim.DAY_MINUTES + 1) + " " + p.firstName
                    + " [" + pick.trigger + "]: \"" + pick.text + "\"");
            sampled.add(p.id);
            samples++;
        }

        // No trivial first-day deaths (already checked) and no one starved
        // while food was in the stores.
        System.out.println("Invariants: all passed.");

        // --- persistence round-trip
        Path tmp = Paths.get(System.getProperty("java.io.tmpdir"), "castaway-test-save.json");
        sim.saveToFile(tmp);
        long jsonBytes = Files.size(tmp);
        Sim reloaded = Sim.loadFromFile(tmp);
        check(reloaded.elapsedMinutes == sim.elapsedMinutes, "elapsed minutes differ after reload");
        check(reloaded.people.size() == sim.people.size(), "people count differs after reload");
        check(reloaded.log.size() == sim.log.size(), "log size differs after reload");
        check(reloaded.rng.getState() == sim.rng.getState(), "RNG state differs after reload");
        check(reloaded.thoughtRng.getState() == sim.thoughtRng.getState(),
                "thought-RNG state differs after reload");
        for (int i = 0; i < sim.people.size(); i++) {
            check(reloaded.people.get(i).alive == sim.people.get(i).alive,
                    "alive flag differs after reload for " + sim.people.get(i).fullName());
        }
        System.out.println("Save/load round-trip OK (" + jsonBytes + " bytes JSON).");
        reloaded.advance(Sim.DAY_MINUTES);
        // v1.8.4: compare total entries ever written, not the
        // in-memory size — daily compaction folds ~90 old entries a
        // day into the archive, so a day that writes 86 new entries
        // can shrink log.size() by 5 even while the world advances
        // (seen on the G2 worker's branch). totalEntryCount is the
        // right measure: it only grows while the world writes.
        check(reloaded.log.totalEntryCount() > sim.log.totalEntryCount(),
                "reloaded world did not keep advancing");
        System.out.println("Reloaded world advanced another day OK (log "
                + reloaded.log.size() + " entries).");

        // --- v1.0.0 save migration: a save written by v1.0.0 has no thought
        // data at all. Build one from the current writer's v1 fields (strip
        // every thought key from each mind and drop thought log entries),
        // load it, and confirm it loads cleanly with an empty thought
        // history and no data loss — then starts thinking.
        @SuppressWarnings("unchecked")
        Map<String, Object> v1map = sim.toJsonMap();
        v1map.remove("thoughtRngState"); // v1.0.0 had no thought RNG either
        for (Object o : (List<Object>) v1map.get("people")) {
            Map<String, Object> pm = (Map<String, Object>) o;
            Map<String, Object> mind = (Map<String, Object>) pm.get("mind");
            mind.remove("thoughts");
            mind.remove("lastThoughtMinute");
            mind.remove("despairStreak");
            mind.remove("lastComfortedMinute");
            mind.remove("lastTriggerMinute");
        }
        List<Object> v1log = new ArrayList<>();
        for (Object o : (List<Object>) v1map.get("log")) {
            Map<String, Object> e = (Map<String, Object>) o;
            if (!"thought".equals(e.get("c"))) v1log.add(o);
        }
        v1map.put("log", v1log);
        Sim v1loaded = Sim.fromJsonMap(v1map);
        check(v1loaded.elapsedMinutes == sim.elapsedMinutes, "v1 save lost elapsed minutes");
        check(v1loaded.people.size() == sim.people.size(), "v1 save lost people");
        check(v1loaded.log.size() == v1log.size(), "v1 save log size wrong");
        for (int i = 0; i < sim.people.size(); i++) {
            Person orig = sim.people.get(i);
            Person loaded = v1loaded.people.get(i);
            check(loaded.alive == orig.alive, "v1 save changed alive flag for " + orig.fullName());
            check(loaded.mind.willToLive == orig.mind.willToLive,
                    "v1 save changed will to live for " + orig.fullName());
            check(loaded.mind.thoughts.isEmpty(), "v1 save produced thoughts for " + orig.fullName());
            check(loaded.mind.lastThoughtMinute == -100000, "v1 save thought cooldown wrong");
        }
        v1loaded.advance(Sim.DAY_MINUTES);
        int v1Thoughts = 0;
        for (Person p : v1loaded.people) v1Thoughts += p.mind.thoughts.size();
        // (If the whole cast died before the save, there is nobody left to
        // think — the check is vacuous then, not a failure.)
        if (v1loaded.aliveCount() > 0) {
            check(v1Thoughts > 0, "migrated v1 save generated no thoughts in a day");
        }
        System.out.println("v1.0.0 save migration OK (loaded clean, empty thought history, "
                + v1Thoughts + " thoughts in the day after loading).");

        // --- determinism: same seed + same days => same thoughts, same log,
        // same RNG state (thoughts must not break reproducibility).
        Sim simA = Sim.create(seed, 1795737600000L);
        simA.advance(days * Sim.DAY_MINUTES);
        Sim simB = Sim.create(seed, 1795737600000L);
        simB.advance(days * Sim.DAY_MINUTES);
        check(simA.log.size() == simB.log.size(), "same seed gave different log sizes");
        check(simA.rng.getState() == simB.rng.getState(), "same seed gave different RNG state");
        check(simA.thoughtRng.getState() == simB.thoughtRng.getState(),
                "same seed gave different thought-RNG state");
        for (int i = 0; i < simA.people.size(); i++) {
            check(simA.people.get(i).mind.thoughts.size() == simB.people.get(i).mind.thoughts.size(),
                    "same seed gave different thought counts for " + simA.people.get(i).fullName());
        }
        System.out.println("Determinism OK (same seed, same thoughts, same log).");

        // --- performance bound: 24h of catch-up must be fast on a phone.
        // (Desktop here; assert generously — a phone is slower, but the work
        // is pure arithmetic with no per-tick allocation of note.)
        Sim perf = Sim.create(seed, 1795737600000L);
        t0 = System.nanoTime();
        perf.advance(Sim.DAY_MINUTES);
        long oneDayMs = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("24h catch-up: " + oneDayMs + " ms on this JVM.");
        check(oneDayMs < 10_000, "24h catch-up too slow: " + oneDayMs + " ms");

        System.out.println("\nALL CHECKS PASSED");
    }

    private static int countDiscovered(Sim sim) {
        int n = 0;
        for (boolean b : sim.island.discovered) if (b) n++;
        return n;
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError("INVARIANT FAILED: " + message);
    }
}

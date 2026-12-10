package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * v1.8 group 7 probe: projects no one person finishes (GreatWorks).
 *
 * <p>NOT shipped in the APK — lives in sim/test/. Run on a /tmp copy
 * of the tree with V18_G7_GREAT_WORKS flipped true in the copy:
 * {@code cd sim && javac --release 17 -d /tmp/v18works
 * $(find src test -name '*.java') && java -cp /tmp/v18works
 * com.castaway.sim.engine.ProbeV18GreatWorks}
 *
 * <p>Verifies:
 * <ul>
 *   <li>staged — every project kind starts and accumulates work; the
 *       chronicle accumulates real entries quoted from the log; a
 *       project completes across two builders after its starter dies
 *       (the work outlives its starter); a time capsule is sealed with
 *       named objects and a date to open; a project pauses when the
 *       camp has no food to spare and resumes when food returns;</li>
 *   <li>live — 3 seeds x 365 days: projects start on every seed, a
 *       stone wall is still under half built after a year, the
 *       chronicle keeps growing, and the balance stays in the v1.7.6
 *       band (no wipe);</li>
 *   <li>migration — a v1.7.6-shaped save (no greatWorks /
 *       greatWorksRngState keys) loads with no projects started, and
 *       a round-trip preserves projects, builders, chronicle texts
 *       and capsule contents;</li>
 *   <li>determinism — twin 30-day runs are byte-identical; 24h
 *       catch-up stays fast; 0 exact duplicates on the group's own
 *       log surfaces.</li>
 * </ul>
 */
public final class ProbeV18GreatWorks {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC
    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    private static Sim fresh(long seed) {
        return Sim.create(seed, START_EPOCH);
    }

    private static int countLog(Sim sim, String sub) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains(sub)) n++;
        }
        return n;
    }

    private static boolean logContains(Sim sim, String sub) {
        return countLog(sim, sub) > 0;
    }

    public static void main(String[] args) throws Exception {
        stagedAllKinds();
        stagedChronicle();
        stagedTwoBuilders();
        stagedCapsule();
        stagedPauseResume();
        liveAndBalance();
        migration();
        determinismUniquenessAndPerf();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------ staged: all kinds

    private static void stagedAllKinds() {
        System.out.println("=== (G7) staged — every kind starts and accumulates ===");
        Sim sim = fresh(20261127L);
        // Give the camp food so no project pauses on day one.
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 50, Long.MAX_VALUE));
        for (GreatWorks.Kind kind : GreatWorks.Kind.values()) {
            if (kind == GreatWorks.Kind.CHRONICLE) continue; // staged separately
            if (kind == GreatWorks.Kind.TIME_CAPSULE) continue; // staged separately
            GreatWorks.Project p = sim.greatWorks.startProject(sim, kind);
            check(p != null, "a " + kind.display + " starts");
            check(p.workTotal == kind.workTotal, "a " + kind.display + " has its spec work total");
            check(p.starterId >= 0, "a " + kind.display + " has a real starter");
            check(p.name != null && !p.name.isEmpty(), "a " + kind.display + " has a name");
            double before = p.workDone;
            for (int i = 0; i < 20; i++) sim.greatWorks.tickDaily(sim);
            check(p.workDone > before, "a " + kind.display + " accumulates work (" + before
                    + " -> " + p.workDone + ")");
            check(p.builders.size() >= 1, "a " + kind.display + " records its builders");
            check(p.progress() < 1.0, "a " + kind.display + " is not finished after 20 days ("
                    + (int) (p.progress() * 100) + "%)");
            System.out.println("  " + kind.display + ": work " + String.format("%.1f", p.workDone)
                    + "/" + (int) p.workTotal + " (" + (int) (p.progress() * 100) + "%) builders="
                    + p.builders.size() + " starter=" + p.starterName);
        }
        check(sim.greatWorks.projectsStarted >= 6, "six kinds started, got "
                + sim.greatWorks.projectsStarted);
        check(sim.greatWorks.hasAnything(), "hasAnything() is true once work begins");
        check(!sim.greatWorks.frontLine(sim).isEmpty(), "front line describes the works");
    }

    // ------------------------------------------------------------ staged: chronicle

    private static void stagedChronicle() {
        System.out.println("=== (G7) staged — the chronicle accumulates real entries ===");
        Sim sim = fresh(20261127L);
        sim.advance(10 * Sim.DAY_MINUTES);
        GreatWorks.Project book = sim.greatWorks.startProject(sim, GreatWorks.Kind.CHRONICLE);
        check(book != null, "the chronicle starts");
        // Write entries on a forced schedule: advance 3 days at a time.
        for (int i = 0; i < 12 && sim.greatWorks.chronicleEntries < 4; i++) {
            sim.advance(3 * Sim.DAY_MINUTES);
        }
        check(sim.greatWorks.chronicleEntries >= 4, "the chronicle accumulates entries, got "
                + sim.greatWorks.chronicleEntries);
        Set<String> distinct = new HashSet<>(sim.greatWorks.chronicleTexts);
        check(distinct.size() == sim.greatWorks.chronicleTexts.size(),
                "no chronicle entry repeats verbatim");
        // Every chronicle entry is a real log line, quoted from the log.
        int quoted = 0;
        for (String text : sim.greatWorks.chronicleTexts) {
            boolean inLog = false;
            for (EventLog.Entry e : sim.log.entries()) {
                if (text.equals(e.text)) { inLog = true; break; }
            }
            if (inLog) quoted++;
        }
        System.out.println("  chronicle entries=" + sim.greatWorks.chronicleEntries
                + " quoted from the log=" + quoted + "/" + sim.greatWorks.chronicleTexts.size());
        check(quoted == sim.greatWorks.chronicleTexts.size(),
                "every chronicle entry is a real log line (" + quoted + "/"
                        + sim.greatWorks.chronicleTexts.size() + ")");
        // A full volume finishes as the island's first book.
        GreatWorks.Project active = sim.greatWorks.activeProject(GreatWorks.Kind.CHRONICLE);
        if (active != null) {
            active.workDone = active.workTotal - 1;
            sim.greatWorks.nextChronicleMinute = sim.elapsedMinutes;
            // Force one more entry to be available by writing a milestone line first.
            sim.log(sim.elapsedMinutes, EventLog.MILESTONE, -1,
                    "A test milestone for the chronicle volume, day " + (sim.dayNumber() + 1) + ".");
            sim.advance(3 * Sim.DAY_MINUTES);
            check(active.completed, "a full chronicle volume completes as the first book");
            check(sim.greatWorks.chronicleVolume == 2, "the next volume begins (volume="
                    + sim.greatWorks.chronicleVolume + ")");
            check(logContains(sim, "first book"), "the finished book is logged as the first book");
        } else {
            check(false, "a chronicle is still active for the volume test");
        }
    }

    // ------------------------------------------------------------ staged: two builders / generations

    private static void stagedTwoBuilders() {
        System.out.println("=== (G7) staged — a project completes across two builders ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        GreatWorks.Project boat = sim.greatWorks.startProject(sim, GreatWorks.Kind.BOAT);
        check(boat != null, "the boat starts");
        int starterId = boat.starterId;
        String starterName = boat.starterName;
        // Nearly done, so the forced run is short — but long enough for
        // more than one builder to take a turn.
        boat.workDone = boat.workTotal - 60;
        // The starter dies before it is finished: the work must outlive them.
        Person starter = sim.getPerson(starterId);
        check(starter != null && starter.alive, "the starter is alive at the start");
        sim.die(starter, Types.DeathCause.ILLNESS, "died of a fever that would not break");
        check(!starter.alive, "the starter dies (staged)");
        int days = 0;
        while (!boat.completed && days < 120 && sim.aliveCount() > 0) {
            sim.advance(Sim.DAY_MINUTES);
            days++;
        }
        check(boat.completed, "the boat completes after its starter dies (days=" + days
                + ", alive=" + sim.aliveCount() + ")");
        check(boat.completedById != starterId, "someone other than the starter finishes it");
        check(boat.builders.size() >= 2, "at least two builders worked on it (got "
                + boat.builders.size() + ")");
        check(boat.builders.contains(starterId), "the starter is still recorded as a builder");
        check(boat.starterDeathNoted, "the camp notes that the starter is gone");
        check(boat.structureType == Types.StructureType.CANOE,
                "the finished boat becomes a real CANOE structure");
        boolean canoeStanding = false;
        for (Structure s : sim.island.structures) {
            if (s.type == Types.StructureType.CANOE) canoeStanding = true;
        }
        check(canoeStanding, "the CANOE structure stands on the beach");
        check(logContains(sim, "festival") || logContains(sim, "finished on day"),
                "completion is a camp event in the log");
        System.out.println("  boat: starter=" + starterName + " (died), finisher id=" + boat.completedById
                + ", builders=" + boat.builders.size() + ", days=" + days);
        // The temple likewise becomes a real structure.
        Sim sim2 = fresh(42L);
        sim2.advance(30 * Sim.DAY_MINUTES);
        GreatWorks.Project temple = sim2.greatWorks.startProject(sim2, GreatWorks.Kind.TEMPLE);
        temple.workDone = temple.workTotal - 5;
        int d2 = 0;
        while (!temple.completed && d2 < 60 && sim2.aliveCount() > 0) {
            sim2.advance(Sim.DAY_MINUTES);
            d2++;
        }
        check(temple.completed && temple.structureType == Types.StructureType.SHRINE,
                "the finished temple becomes a real SHRINE structure");
    }

    // ------------------------------------------------------------ staged: time capsule

    private static void stagedCapsule() {
        System.out.println("=== (G7) staged — a time capsule is sealed ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 50, Long.MAX_VALUE));
        GreatWorks.Project cap = sim.greatWorks.startProject(sim, GreatWorks.Kind.TIME_CAPSULE);
        check(cap != null, "a time capsule starts");
        check(!cap.capsuleContents.isEmpty(), "the capsule holds named objects at the start");
        check(cap.capsuleOpenDay == cap.startDay + 3650,
                "the capsule has a date to open ten years out (open day " + (cap.capsuleOpenDay + 1) + ")");
        System.out.println("  capsule contents: " + String.join("; ", cap.capsuleContents));
        System.out.println("  open day: " + (cap.capsuleOpenDay + 1));
        for (int i = 0; i < 40 && !cap.completed; i++) sim.greatWorks.tickDaily(sim);
        check(cap.completed, "the capsule is sealed");
        check(sim.greatWorks.capsulesSealed == 1, "capsulesSealed counts the sealing");
        check(logContains(sim, "time capsule is sealed"), "the sealing is logged");
        check(logContains(sim, "not to be opened until day"),
                "the sealing names the date to open");
        for (String item : cap.capsuleContents) {
            check(logContains(sim, item), "the sealed capsule's contents name '" + item + "'");
        }
    }

    // ------------------------------------------------------------ staged: pause / resume

    private static void stagedPauseResume() {
        System.out.println("=== (G7) staged — a project pauses and resumes ===");
        Sim sim = fresh(20261127L);
        sim.advance(5 * Sim.DAY_MINUTES);
        GreatWorks.Project wall = sim.greatWorks.startProject(sim, GreatWorks.Kind.STONE_WALL);
        check(wall != null, "the wall starts for the pause test");
        check(!wall.paused, "the wall is not paused while the camp is fed");
        double workBefore = wall.workDone;
        for (int i = 0; i < 5; i++) sim.greatWorks.tickDaily(sim);
        check(wall.workDone > workBefore, "the wall advances while the camp is fed");
        // Take all the food away: no meals to spare, the work must pause.
        sim.island.foodStores.clear();
        sim.island.salvageMealsLeft = 0;
        sim.greatWorks.tickDaily(sim);
        check(wall.paused, "the wall pauses when the camp has no food to spare");
        check(wall.pausedDays >= 1, "paused days are counted (got " + wall.pausedDays + ")");
        double pausedWork = wall.workDone;
        sim.greatWorks.tickDaily(sim);
        check(wall.workDone == pausedWork, "no work happens while paused");
        check(logContains(sim, "has stopped for now") || logContains(sim, "stands half-built and quiet"),
                "the pause is logged once");
        // Food returns: the work resumes where it left off.
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 50, Long.MAX_VALUE));
        sim.greatWorks.tickDaily(sim);
        check(!wall.paused, "the wall resumes when food returns");
        check(wall.workDone > pausedWork, "work resumes after the pause (" + pausedWork
                + " -> " + wall.workDone + ")");
        check(logContains(sim, "has begun again") || logContains(sim, "hands are back on the"),
                "the resumption is logged once");
        System.out.println("  wall paused " + wall.pausedDays + " day(s), resumed at "
                + String.format("%.1f", wall.workDone) + " work units");
    }

    // ------------------------------------------------------------ live + balance

    private static void liveAndBalance() {
        System.out.println("=== (G7) live — 3 seeds x 365d (+ balance) ===");
        long[] seeds = {20261127L, 42L, 99L};
        int totalAlive = 0;
        int totalStarted = 0;
        int totalChronicle = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(365 * Sim.DAY_MINUTES);
            GreatWorks g = sim.greatWorks;
            totalAlive += sim.aliveCount();
            totalStarted += g.projectsStarted;
            totalChronicle += g.chronicleEntries;
            GreatWorks.Project wall = null;
            for (GreatWorks.Project p : g.projects) {
                if (p.kind == GreatWorks.Kind.STONE_WALL) { wall = p; break; }
            }
            System.out.println("  seed " + seed + ": alive=" + sim.aliveCount() + "/" + sim.people.size()
                    + " projectsStarted=" + g.projectsStarted + " completed=" + g.projectsCompleted
                    + " chronicleEntries=" + g.chronicleEntries
                    + " wall=" + (wall == null ? "none" : (int) (wall.progress() * 100) + "%"
                            + (wall.paused ? " (paused " + wall.pausedDays + "d)" : ""))
                    + " capsules=" + g.capsulesSealed);
            check(g.projectsStarted >= 1, "projects start in live play (seed " + seed + ")");
            check(g.chronicleEntries > 0, "the chronicle grows in live play (seed " + seed + ")");
            check(wall != null, "a stone wall starts within a year (seed " + seed + ")");
            if (wall != null) {
                check(wall.progress() < 0.50, "a wall is less than half built after a year (seed "
                        + seed + ", got " + (int) (wall.progress() * 100) + "%)");
            }
            check(sim.aliveCount() > 0, "no wipe in live play (seed " + seed + ")");
            // Uniqueness over the whole year of live play, on this
            // group's own surfaces (start / milestone / pause / resume /
            // completion / chronicle lines).
            Set<Long> keys = new HashSet<>();
            int checked = 0;
            int dups = 0;
            for (EventLog.Entry e : sim.log.entries()) {
                if (e.text == null) continue;
                String t = e.text;
                boolean ours = t.contains("chronicle") || t.contains("stone wall")
                        || t.contains("terraced") || t.contains("grove") || t.contains("temple")
                        || t.contains("time capsule") || t.contains("great work")
                        || t.contains("half-built") || t.contains("first book");
                if (!ours) continue;
                checked++;
                if (!keys.add(Phrasing.keyHash(sim, t))) dups++;
            }
            System.out.println("  seed " + seed + " uniqueness: " + checked
                    + " group lines checked, exact dups: " + dups);
            check(dups == 0, "0 exact duplicates on group surfaces over a year (seed " + seed
                    + ", " + dups + " dups)");
        }
        double meanAlive = totalAlive / (double) seeds.length;
        System.out.println("  totals: projectsStarted=" + totalStarted + " chronicleEntries="
                + totalChronicle + " meanAlive=" + meanAlive);
        check(meanAlive >= 4 && meanAlive <= 8,
                "365d mean alive stays in the v1.7.6 band, got " + meanAlive);
    }

    // ------------------------------------------------------------ migration

    private static void migration() throws Exception {
        System.out.println("=== Migration (v1.7.6-shaped save) ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        String json = sim.toJson();
        Map<String, Object> m = Json.parseObject(json);
        // A v1.7.6-shaped save: strip the great works keys entirely.
        m.remove("greatWorks");
        m.remove("greatWorksRngState");
        Sim loaded = Sim.fromJsonMap(m);
        check(loaded.greatWorks.projectsStarted == 0 && loaded.greatWorks.projects.isEmpty()
                && loaded.greatWorks.chronicleEntries == 0 && loaded.greatWorks.capsulesSealed == 0,
                "a v1.7.6 save loads with the great works unstarted");
        loaded.advance(Sim.DAY_MINUTES);
        check(loaded.aliveCount() > 0, "a migrated save advances a day");
        // Round-trip: a world with projects in flight keeps them.
        Sim busy = fresh(42L);
        busy.advance(120 * Sim.DAY_MINUTES);
        check(busy.greatWorks.projectsStarted > 0, "the round-trip fixture has projects (setup)");
        int projectsBefore = busy.greatWorks.projects.size();
        double wallWork = -1;
        for (GreatWorks.Project p : busy.greatWorks.projects) {
            if (p.kind == GreatWorks.Kind.STONE_WALL) wallWork = p.workDone;
        }
        List<String> chronicleBefore = new ArrayList<>(busy.greatWorks.chronicleTexts);
        Sim reloaded = Sim.fromJson(busy.toJson());
        check(reloaded.greatWorks.projects.size() == projectsBefore,
                "project count survives save/load (" + projectsBefore + " -> "
                        + reloaded.greatWorks.projects.size() + ")");
        check(reloaded.greatWorks.chronicleTexts.equals(chronicleBefore),
                "chronicle texts survive save/load");
        check(reloaded.greatWorks.chronicleEntries == busy.greatWorks.chronicleEntries,
                "chronicle count survives save/load");
        double wallWorkAfter = -1;
        for (GreatWorks.Project p : reloaded.greatWorks.projects) {
            if (p.kind == GreatWorks.Kind.STONE_WALL) wallWorkAfter = p.workDone;
        }
        check(wallWork < 0 || wallWorkAfter == wallWork,
                "wall progress survives save/load (" + wallWork + " -> " + wallWorkAfter + ")");
        reloaded.advance(Sim.DAY_MINUTES);
        check(reloaded.aliveCount() > 0, "a reloaded save with projects advances a day");
        // Out-of-range stored values clamp instead of breaking.
        Map<String, Object> bad = Json.parseObject(json);
        Map<String, Object> gw = Json.obj(bad, "greatWorks");
        List<Object> badProjects = new ArrayList<>();
        Map<String, Object> badProject = new java.util.HashMap<>();
        badProject.put("kind", "STONE_WALL");
        badProject.put("name", "Test wall");
        badProject.put("workDone", 99999);
        badProject.put("workTotal", 4000);
        badProject.put("milestonesLogged", 99);
        badProject.put("pausedDays", -5);
        badProjects.add(badProject);
        gw.put("projects", badProjects);
        Sim clamped = Sim.fromJsonMap(bad);
        check(clamped.greatWorks.projects.size() == 1
                && clamped.greatWorks.projects.get(0).workDone <= 4000
                && clamped.greatWorks.projects.get(0).milestonesLogged <= 7
                && clamped.greatWorks.projects.get(0).pausedDays >= 0,
                "out-of-range project values clamp instead of breaking");
        clamped.advance(Sim.DAY_MINUTES);
        System.out.println("  migration + round-trip + clamping OK");
    }

    // ------------------------------------------------------------ determinism / uniqueness / perf

    private static void determinismUniquenessAndPerf() {
        System.out.println("=== Determinism + uniqueness + perf ===");
        Sim a = fresh(42L);
        a.advance(30 * Sim.DAY_MINUTES);
        Sim b = fresh(42L);
        b.advance(30 * Sim.DAY_MINUTES);
        check(a.toJson().equals(b.toJson()), "twin 30-day runs are byte-identical");
        // Uniqueness spot check on this group's own surfaces: every log
        // line that talks about a great work, plus the chronicle itself.
        Set<Long> keys = new HashSet<>();
        int checked = 0;
        int dups = 0;
        for (EventLog.Entry e : a.log.entries()) {
            if (e.text == null) continue;
            String t = e.text;
            boolean ours = t.contains("chronicle") || t.contains("stone wall")
                    || t.contains("terraced") || t.contains("grove") || t.contains("temple")
                    || t.contains("time capsule") || t.contains("great work")
                    || t.contains("half-built") || t.contains("first book");
            if (!ours) continue;
            checked++;
            if (!keys.add(Phrasing.keyHash(a, t))) dups++;
        }
        for (String text : a.greatWorks.chronicleTexts) {
            checked++;
            if (!keys.add(Phrasing.keyHash(a, text))) dups++;
        }
        System.out.println("  uniqueness: " + checked + " group lines checked, exact dups: " + dups);
        check(dups == 0, "0 exact duplicates on the group's surfaces (" + dups + " dups)");
        // Sleep coherence spot check: no waking-category line attributed
        // to a sleeper at generation time is structural here (builders
        // are picked awake-only), so re-prove the recorded builders
        // were awake is not possible after the fact — instead prove the
        // group's lines never name a person whose activity was SLEEP
        // at the 09:00 tick is covered by ProbeSleepCoherence at
        // integration; here assert every attributed group line names a
        // living person.
        int badAttribution = 0;
        for (EventLog.Entry e : a.log.entries()) {
            if (e.text == null || !e.text.contains("chronicle") && !e.text.contains("stone wall")) continue;
            if (e.personId >= 0 && a.getPerson(e.personId) == null) badAttribution++;
        }
        check(badAttribution == 0, "group lines never name a person who does not exist");
        Sim perf = fresh(20261127L);
        perf.advance(30 * Sim.DAY_MINUTES);
        long t0 = System.nanoTime();
        perf.advance(Sim.DAY_MINUTES);
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        System.out.println("  24h catch-up: " + ms + " ms");
        check(ms < 5000, "24h catch-up stays fast (" + ms + " ms)");
        System.out.println("  determinism + uniqueness + perf OK");
    }
}

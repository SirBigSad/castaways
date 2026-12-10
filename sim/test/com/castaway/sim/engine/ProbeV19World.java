package com.castaway.sim.engine;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * v1.9 group 7 probe: world moving on (WorldMovingOn).
 *
 * <p>Staged checks (a mainland-news fragment arriving, a passing ship
 * that does not stop and never rescues, an island-aging change),
 * live counts (3 seeds x 365d), a 10-seed balance measure, save/load
 * + old-save migration, determinism, a uniqueness spot check, and a
 * 24h catch-up timing. Run on the variant tree:
 * {@code cd sim && javac --release 17 -d <variant>/classes
 * $(find src test -name '*.java') && java -cp <variant>/classes
 * com.castaway.sim.engine.ProbeV19World}
 *
 * <p>NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeV19World {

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

    public static void main(String[] args) throws Exception {
        stagedNews();
        stagedPassingShip();
        stagedIslandAging();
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

    private static void stagedNews() {
        System.out.println("=== staged: mainland news fragment arrives (rumor-grade) ===");
        Sim sim = fresh(20261127L);
        sim.worldMovingOn.receiveNews(sim, "war", "a trader's tale");
        sim.worldMovingOn.receiveNews(sim, "recovery", "a floating newspaper fragment");
        sim.worldMovingOn.receiveNews(sim, "harvest", "smoke on the horizon");
        System.out.println("  news=" + sim.worldMovingOn.newsFragments
                + " war=" + sim.worldMovingOn.warNews
                + " recovery=" + sim.worldMovingOn.recoveryNews
                + " smoke=" + sim.worldMovingOn.smokeSightings);
        for (WorldMovingOn.NewsFragment f : sim.worldMovingOn.news) {
            System.out.println("    [" + f.kind + " / " + f.source + "] " + f.text);
        }
        check(sim.worldMovingOn.newsFragments == 3, "three fragments recorded, got "
                + sim.worldMovingOn.newsFragments);
        check(sim.worldMovingOn.warNews == 1, "one war fragment");
        check(sim.worldMovingOn.recoveryNews == 1, "one recovery fragment");
        check(sim.worldMovingOn.smokeSightings == 1, "the smoke fragment is counted as a smoke sighting");
        // Every fragment is hearsay in its own line — never a reliable picture.
        for (WorldMovingOn.NewsFragment f : sim.worldMovingOn.news) {
            boolean hearsay = f.text.contains("or so they say") || f.text.contains("If the tale is true")
                    || f.text.contains("So it is said") || f.text.contains("A tale, and maybe a true one")
                    || f.text.contains("a rumour is all it is");
            check(hearsay, "fragment carries no hearsay marker: " + f.text);
            check(f.text != null && f.text.length() > 40, "fragment is a real sentence: " + f.text);
        }
        Set<String> texts = new HashSet<>();
        for (WorldMovingOn.NewsFragment f : sim.worldMovingOn.news) {
            check(texts.add(f.text), "fragment texts distinct (" + f.text + " twice)");
        }
        boolean logged = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains("mainland")) logged = true;
        }
        check(logged, "a news fragment is in the log");
        System.out.println("  frontLine=" + sim.worldMovingOn.frontLine(sim));
        check(sim.worldMovingOn.frontLine(sim).contains("hearsay"),
                "the front line says the news is hearsay");
        // All six kinds produce a fragment.
        Sim sim2 = fresh(20261128L);
        for (String kind : new String[]{"war", "recovery", "harvest", "sickness", "storm", "ruler"}) {
            sim2.worldMovingOn.receiveNews(sim2, kind);
        }
        check(sim2.worldMovingOn.newsFragments == 6, "all six news kinds arrive, got "
                + sim2.worldMovingOn.newsFragments);
    }

    private static void stagedPassingShip() {
        System.out.println("=== staged: a passing ship that does not stop ===");
        Sim sim = fresh(20261127L);
        int peopleBefore = sim.people.size();
        int patrolsBefore = sim.arrivals.patrolsArrived;
        int rescuesBefore = sim.arrivals.rescuesOffered;
        int departedBefore = sim.arrivals.peopleDeparted;
        double hopeBefore = sim.getPerson(0).mind.hope;
        sim.worldMovingOn.triggerPassingShip(sim, "freighter");
        sim.worldMovingOn.triggerPassingShip(sim, "warship");
        System.out.println("  ships=" + sim.worldMovingOn.passingShips
                + " unanswered=" + sim.worldMovingOn.shipsUnanswered
                + " people=" + peopleBefore + "->" + sim.people.size()
                + " hope(Frank)=" + (int) hopeBefore + "->" + (int) sim.getPerson(0).mind.hope);
        for (WorldMovingOn.PassingShip s : sim.worldMovingOn.ships) {
            System.out.println("    " + s.kind + " / " + s.response + " / watcher=" + s.watcherId);
        }
        check(sim.worldMovingOn.passingShips == 2, "two passing ships recorded, got "
                + sim.worldMovingOn.passingShips);
        check(sim.people.size() == peopleBefore, "a passing ship brings no one ashore");
        check(sim.arrivals.patrolsArrived == patrolsBefore,
                "a passing ship is not a patrol (patrols " + patrolsBefore + "->" + sim.arrivals.patrolsArrived + ")");
        check(sim.arrivals.rescuesOffered == rescuesBefore,
                "a passing ship never offers rescue (rescues " + rescuesBefore + "->" + sim.arrivals.rescuesOffered + ")");
        check(sim.arrivals.peopleDeparted == departedBefore, "nobody departs on a passing ship");
        check(sim.getPerson(0).mind.hope == hopeBefore - 2,
                "a passing ship costs 2 hope net (2 ships x -1), got " + (int) hopeBefore + "->" + (int) sim.getPerson(0).mind.hope);
        boolean sawShip = false, unanswered = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains("ship")) sawShip = true;
            if (e.text != null && e.text.contains("did not turn")) unanswered = true;
        }
        check(sawShip, "the ship is in the log");
        check(unanswered, "the ship sailing on unanswered is in the log");
        // Even with a signal built, a passing ship is not a rescue:
        // rescue stays gated on Arrivals' own rules.
        Sim sim2 = fresh(20261128L);
        sim2.escape.signalBuilt = true;
        sim2.escape.signalFireLit = true;
        sim2.worldMovingOn.triggerPassingShip(sim2, "liner");
        check(sim2.arrivals.rescuesOffered == 0,
                "a passing ship never rescues, even with a signal lit");
        check(!Arrivals.rescueAvailable(sim2) || sim2.dayNumber() < Arrivals.RESCUE_EARLIEST_DAY,
                "rescue gating itself is untouched by the passing ship");
        System.out.println("  summary(Frank)=" + sim.worldMovingOn.summary(sim, sim.getPerson(0)));
    }

    private static void stagedIslandAging() {
        System.out.println("=== staged: island aging — cliff fall, beach drift, forest swallowing ===");
        Sim sim = fresh(20261127L);
        // A cliff fall since the last check is recorded as a shore change.
        sim.worldMovingOn.tickDaily(sim); // learns the island's shape
        sim.erosion.collapses++;
        sim.worldMovingOn.tickDaily(sim);
        System.out.println("  cliffFalls=" + sim.worldMovingOn.cliffFallsRecorded
                + " shoreChanges=" + sim.worldMovingOn.shoreChangesCount
                + " lookout=" + sim.worldMovingOn.placeNamed("the old lookout on the north point").status);
        check(sim.worldMovingOn.cliffFallsRecorded == 1, "one cliff fall recorded, got "
                + sim.worldMovingOn.cliffFallsRecorded);
        check(sim.worldMovingOn.shoreChangesCount >= 1, "the cliff fall is a recorded shore change");
        check("fallen".equals(sim.worldMovingOn.placeNamed("the old lookout on the north point").status),
                "the cliff fall took the old lookout with it");
        boolean cliffLogged = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains("cliff came down")) cliffLogged = true;
        }
        check(cliffLogged, "the cliff fall's full story is in the log");
        // A beach that shrank 6 metres since the last record is recorded.
        Sim sim2 = fresh(20261128L);
        sim2.worldMovingOn.tickDaily(sim2);
        sim2.erosion.beachWidthMetres -= 6;
        sim2.worldMovingOn.tickDaily(sim2);
        System.out.println("  beachDrift shoreChanges=" + sim2.worldMovingOn.shoreChangesCount
                + " kind=" + (sim2.worldMovingOn.shoreChanges.isEmpty() ? "none"
                        : sim2.worldMovingOn.shoreChanges.get(0).kind));
        check(sim2.worldMovingOn.shoreChangesCount >= 1, "a 6m beach shrink is recorded");
        check("beach narrowed".equals(sim2.worldMovingOn.shoreChanges.get(0).kind),
                "the beach change is a narrowing, got "
                        + sim2.worldMovingOn.shoreChanges.get(0).kind);
        // A beach that grew is recorded too, the other way.
        Sim sim3 = fresh(20261129L);
        sim3.worldMovingOn.tickDaily(sim3);
        sim3.erosion.beachWidthMetres += 6;
        sim3.worldMovingOn.tickDaily(sim3);
        check(sim3.worldMovingOn.shoreChangesCount >= 1
                && "beach grew".equals(sim3.worldMovingOn.shoreChanges.get(0).kind),
                "a 6m beach growth is recorded as growth");
        // The forest swallows a named place, one step at a time, with its story told.
        Sim sim4 = fresh(20261130L);
        sim4.worldMovingOn.triggerIslandAging(sim4);
        System.out.println("  place1=" + sim4.worldMovingOn.placeNamed("the landing beach").status
                + " overgrown=" + sim4.worldMovingOn.placesOvergrown);
        check("overgrown".equals(sim4.worldMovingOn.placeNamed("the landing beach").status),
                "the first aging step overgrows the landing beach");
        sim4.worldMovingOn.triggerIslandAging(sim4);
        check("swallowed".equals(sim4.worldMovingOn.placeNamed("the landing beach").status),
                "the second aging step swallows the landing beach");
        check(sim4.worldMovingOn.placesSwallowed == 1, "one place swallowed");
        boolean swallowedLogged = false;
        for (EventLog.Entry e : sim4.log.entries()) {
            if (e.text != null && e.text.contains("swallowed") && e.text.contains("landing beach")) swallowedLogged = true;
        }
        check(swallowedLogged, "the swallowing is in the log, by name");
        // Aging changes no one's fate: no deaths, no free resources from any of it.
        check(sim4.aliveCount() == 10, "island aging kills nobody (alive " + sim4.aliveCount() + "/10)");
        System.out.println("  shoreSummary=" + sim.worldMovingOn.shoreSummary(sim));
        System.out.println("  outsideSeason=" + WorldMovingOn.outsideSeasonLine(sim));
    }

    /** Sleep gating, proven directly: with the whole camp asleep, a
     *  forced tick of every system must write no waking line attributed
     *  to anyone (camp-level -1 lines are fine — nobody in particular
     *  is awake in them). */
    private static void stagedSleepGating() {
        System.out.println("=== staged: sleep gating (whole camp asleep) ===");
        Sim sim = fresh(20261127L);
        for (Person p : sim.people) p.activity = Types.Activity.SLEEP;
        int logBefore = sim.log.size();
        int violBefore = sim.sleepViolations;
        for (int i = 0; i < 5; i++) sim.worldMovingOn.tickDaily(sim);
        sim.worldMovingOn.receiveNews(sim, "war");
        sim.worldMovingOn.triggerPassingShip(sim, "freighter");
        sim.worldMovingOn.triggerIslandAging(sim);
        // A cliff fall with everyone asleep must still be recorded, with no sleeper named.
        sim.erosion.collapses++;
        sim.worldMovingOn.tickDaily(sim);
        int attributed = 0;
        for (int i = logBefore; i < sim.log.size(); i++) {
            if (sim.log.entries().get(i).personId >= 0) attributed++;
        }
        System.out.println("  new entries=" + (sim.log.size() - logBefore)
                + " person-attributed=" + attributed
                + " sleepViolations=" + violBefore + "->" + sim.sleepViolations
                + " cliffFalls=" + sim.worldMovingOn.cliffFallsRecorded);
        check(sim.sleepViolations == violBefore, "a waking line landed on a sleeper with the whole camp asleep");
        check(attributed == 0, "a person-attributed line was written while everyone slept (" + attributed + ")");
        check(sim.worldMovingOn.cliffFallsRecorded == 1,
                "the cliff fall is still recorded with everyone asleep");
        check(sim.worldMovingOn.passingShips == 1,
                "the ship is still recorded with everyone asleep (unseen, unremarked)");
    }

    /** 30d sleep check: no WorldMovingOn line lands on a sleeper. */
    private static void sleep30d() {
        System.out.println("=== Sleep (5 seeds x 30d, WorldMovingOn lines) ===");
        long[] seeds = {20261127L, 20261128L, 20261129L, 20261130L, 20261131L};
        int total = 0, ours = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(30 * Sim.DAY_MINUTES);
            total += sim.sleepViolations;
            System.out.println("  seed " + seed + ": sleepViolations=" + sim.sleepViolations);
            for (String s : sim.sleepViolationSamples) {
                System.out.println("    VIOL: " + s);
                if (isWorldLine(s)) ours++;
            }
        }
        System.out.println("  30d sleep violations (all systems, pre-existing sites): " + total
                + ", of which WorldMovingOn lines: " + ours);
        check(ours == 0, "a WorldMovingOn line landed on a sleeper in 30d live play (" + ours + ")");
    }

    private static final String[] WORLD_MARKERS = {
        "mainland", "trader's tale", "newspaper fragment", "landing beach",
        "campfire circle", "old lookout", "wreck's bones", "far off",
        "did not turn", "walking the shore", "swallowed", "last measured it",
    };

    private static boolean isWorldLine(String s) {
        for (String m : WORLD_MARKERS) if (s.contains(m)) return true;
        return false;
    }

    // ------------------------------------------------------------ live

    private static void liveCountsAndBalance() {
        System.out.println("=== Live counts (3 seeds x 365d) ===");
        long[] seeds = {20261127L, 7L, 42L};
        int news = 0, ships = 0, shore = 0, places = 0;
        int ours = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(365 * Sim.DAY_MINUTES);
            news += sim.worldMovingOn.newsFragments;
            ships += sim.worldMovingOn.passingShips;
            shore += sim.worldMovingOn.shoreChangesCount;
            places += sim.worldMovingOn.placesLost();
            for (String s : sim.sleepViolationSamples) {
                for (String m : WORLD_MARKERS) {
                    if (s.contains(m)) { ours++; break; }
                }
            }
            System.out.println("  seed " + seed + ": alive=" + sim.aliveCount() + "/" + sim.people.size()
                    + " news=" + sim.worldMovingOn.newsFragments
                    + " ships=" + sim.worldMovingOn.passingShips
                    + " shore=" + sim.worldMovingOn.shoreChangesCount
                    + " placesLost=" + sim.worldMovingOn.placesLost()
                    + " cliffFalls=" + sim.worldMovingOn.cliffFallsRecorded
                    + " smoke=" + sim.worldMovingOn.smokeSightings
                    + " rescuesOffered=" + sim.arrivals.rescuesOffered
                    + " sleepViolations=" + sim.sleepViolations);
            check(sim.arrivals.rescuesOffered == 0 || sim.dayNumber() >= Arrivals.RESCUE_EARLIEST_DAY,
                    "seed " + seed + ": a rescue was offered before day 540");
        }
        System.out.println("  totals: news=" + news + " ships=" + ships + " shore=" + shore + " places=" + places);
        check(news >= 1, "mainland news arrives in live play (0 in 3 seeds x 365d)");
        check(ships >= 1, "a passing ship is seen in live play (0 in 3 seeds x 365d)");
        check(shore >= 1, "a shore change is recorded in live play (0 in 3 seeds x 365d)");
        check(places >= 1, "a named place is lost in live play (0 in 3 seeds x 365d)");
        check(ours == 0, "a WorldMovingOn line landed on a sleeping person (" + ours + ")");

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
                    + " news=" + sim.worldMovingOn.newsFragments
                    + " ships=" + sim.worldMovingOn.passingShips
                    + " shore=" + sim.worldMovingOn.shoreChangesCount);
        }
        double m30 = alive30 / 10.0, m60 = alive60 / 10.0, m365 = alive365 / 10.0;
        System.out.println("  30d mean=" + String.format("%.2f", m30)
                + " 60d mean=" + String.format("%.2f", m60)
                + " 365d founders mean=" + String.format("%.2f", m365)
                + " wipes=" + wipes + " (v1.8.13 reference, same seeds: 365d founders mean 5.30, floor 5.00)");
        check(m365 >= 5 && m365 <= 8, "365d founders mean stays in the v1.6 band (5-8), got " + m365);
        check(wipes <= 1, "no more than 1 wipe in 10 seeds, got " + wipes);
    }

    // ------------------------------------------------------------ persistence

    private static void saveLoadAndDeterminism() {
        System.out.println("=== Save/load + determinism ===");
        Sim sim = fresh(20261127L);
        sim.worldMovingOn.receiveNews(sim, "war", "a trader's tale");
        sim.worldMovingOn.triggerPassingShip(sim, "freighter");
        sim.worldMovingOn.triggerIslandAging(sim);
        sim.advance(30 * Sim.DAY_MINUTES);
        String json = sim.toJson();
        Sim reloaded = Sim.fromJson(json);
        check(reloaded.worldMovingOn.newsFragments == sim.worldMovingOn.newsFragments, "news survives save/load");
        check(reloaded.worldMovingOn.passingShips == sim.worldMovingOn.passingShips, "ships survive save/load");
        check(reloaded.worldMovingOn.shoreChangesCount == sim.worldMovingOn.shoreChangesCount, "shore changes survive save/load");
        check(reloaded.worldMovingOn.placesLost() == sim.worldMovingOn.placesLost(), "lost places survive save/load");
        check(reloaded.worldMovingOn.placeNamed("the landing beach").status
                        .equals(sim.worldMovingOn.placeNamed("the landing beach").status),
                "a place's status survives save/load");
        String before = reloaded.toJson();
        reloaded.advance(Sim.DAY_MINUTES);
        Sim sim2 = fresh(20261127L);
        sim2.worldMovingOn.receiveNews(sim2, "war", "a trader's tale");
        sim2.worldMovingOn.triggerPassingShip(sim2, "freighter");
        sim2.worldMovingOn.triggerIslandAging(sim2);
        sim2.advance(30 * Sim.DAY_MINUTES);
        sim2.advance(Sim.DAY_MINUTES);
        check(reloaded.toJson().equals(sim2.toJson()), "save/load keeps the world identical a day on");
        // A v1.8.13 save (no worldMovingOn key, no worldMovingOnRngState) loads
        // with tolerant defaults and advances.
        Map<String, Object> old = Json.parseObject(json);
        old.remove("worldMovingOn");
        old.remove("worldMovingOnRngState");
        Sim oldLoaded = Sim.fromJsonMap(old);
        check(oldLoaded.worldMovingOn.newsFragments == 0 && oldLoaded.worldMovingOn.passingShips == 0
                        && oldLoaded.worldMovingOn.placesLost() == 0,
                "a v1.8.13 save loads with the world moving on unstarted");
        check(oldLoaded.loadedVersion == 3, "a v1.8.13 save still loads as version 3, got " + oldLoaded.loadedVersion);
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

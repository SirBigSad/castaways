package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * v1.6 probe for the ESCAPE / RESCUE group: the raft, the signal fire,
 * the SOS in the sand, watching the horizon, launches and departures.
 * NOT shipped in the APK — lives in sim/test/.
 *
 * <p>Proves, with numbers, that the group is really built:
 * <ul>
 *   <li>raft — staged build advances stage by stage, consumes real wood
 *       and fibre, finishes with a seaworthiness in range and a RAFT
 *       structure on the beach; a low-skill builder fails sometimes;</li>
 *   <li>launches — staged voyages resolved 150 times at seaworthiness
 *       25 / 50 / 80 give an honest outcome distribution (breaks,
 *       drift-backs, turn-backs, lost at sea, departed with unknown
 *       fate), and a departure is recorded as departed — not dead, not
 *       rescued;</li>
 *   <li>sightings — a staged ship pass with a watcher, a burning signal
 *       fire and a kept SOS is noticed, hope spikes, and the crash a
 *       few hours later drops hope below where it started; a pass with
 *       nobody watching, at night, with no fire, passes unseen;</li>
 *   <li>signal fire + SOS — built, tended, burning fuel, fading when
 *       untended, washed away when neglected;</li>
 *   <li>live — 8 seeds x 365 days: raft completion time, launch
 *       outcomes, departures, deaths at sea, ships passed/seen and
 *       planes seen per year, and the measured hope swing after a
 *       missed sighting;</li>
 *   <li>migration + determinism — a save with no "escape" key loads as
 *       a camp that never thought of leaving; the same seed run twice
 *       gives byte-identical JSON.</li>
 * </ul>
 *
 * <p>Run: {@code java -cp <classes> com.castaway.sim.engine.ProbeV16Escape}
 */
public final class ProbeV16Escape {

    private static int failures = 0;
    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC

    public static void main(String[] args) throws Exception {
        stagedRaft();
        stagedLaunches();
        stagedSightings();
        stagedSignalAndSos();
        liveRun();
        migrationAndDeterminism();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    private static int countLog(Sim sim, String needle) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text.contains(needle)) n++;
        }
        return n;
    }

    private static int countCategory(Sim sim, String category) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (category.equals(e.category)) n++;
        }
        return n;
    }

    /** Give a fresh sim plenty of raft materials and one rope tool. */
    private static void stockRaftMaterials(Sim sim) {
        sim.island.addResource(Types.Resource.FIREWOOD, 200);
        sim.island.addResource(Types.Resource.FIBRE, 200);
        sim.island.tools.add(new Tool(Types.ToolType.ROPE, -1, "rope for the raft"));
    }

    // ------------------------------------------------------------------ raft

    private static void stagedRaft() {
        System.out.println("=== staged raft build ===");
        Sim sim = Sim.create(20261127L, START_EPOCH);
        stockRaftMaterials(sim);
        Person daniel = sim.getPerson(5);
        daniel.skills[Types.Skill.SHELTER_BUILDING.ordinal()] = 40;
        daniel.skills[Types.Skill.TOOL_MAKING.ordinal()] = 30;
        daniel.skills[Types.Skill.KNOT_TYING.ordinal()] = 30;
        double woodBefore = sim.island.resource(Types.Resource.FIREWOOD);
        double fibreBefore = sim.island.resource(Types.Resource.FIBRE);
        int attempts = 0;
        while (sim.escape.raftStage < Escape.RAFT_STAGES && attempts < 16) {
            Escape.resolveBuildRaft(sim, daniel);
            attempts++;
        }
        System.out.println("Raft: stages done in " + attempts + " attempts, quality="
                + (int) sim.escape.raftQuality + ", seaworthiness=" + (int) sim.escape.raftSeaworthiness
                + ", rope used=" + sim.escape.raftRopeUsed);
        check(sim.escape.raftStage == Escape.RAFT_STAGES, "raft did not finish in 16 attempts");
        check(sim.escape.raftSeaworthiness >= 5 && sim.escape.raftSeaworthiness <= 90,
                "seaworthiness out of range: " + sim.escape.raftSeaworthiness);
        check(Escape.hasRaft(sim), "no RAFT structure on the beach after completion");
        Structure raft = Escape.raftStructure(sim);
        check(raft != null && raft.condition > 0, "raft structure missing or wrecked");
        check(sim.escape.raftsCompleted == 1, "raftsCompleted != 1: " + sim.escape.raftsCompleted);
        double woodUsed = woodBefore - sim.island.resource(Types.Resource.FIREWOOD);
        double fibreUsed = fibreBefore - sim.island.resource(Types.Resource.FIBRE);
        System.out.println("Materials consumed: firewood=" + (int) woodUsed + ", fibre=" + (int) fibreUsed);
        check(woodUsed >= 34, "raft used too little firewood: " + woodUsed);
        check(fibreUsed >= 28, "raft used too little fibre: " + fibreUsed);
        check(countLog(sim, "finished the raft") == 1, "raft completion not logged once");

        // A low-skill builder fails sometimes: 20 attempts at skill 0.
        Sim low = Sim.create(777L, START_EPOCH);
        stockRaftMaterials(low);
        Person tyler = low.getPerson(7);
        int stagesBefore = low.escape.raftStage;
        int fails = 0;
        for (int i = 0; i < 20 && low.escape.raftStage < Escape.RAFT_STAGES; i++) {
            int s = low.escape.raftStage;
            Escape.resolveBuildRaft(low, tyler);
            if (low.escape.raftStage == s) fails++;
        }
        System.out.println("Low-skill builder: " + fails + " failed stages in 20 attempts");
        check(fails > 0, "a skill-0 builder never failed a raft stage");
        check(stagesBefore == 0, "fresh sim already had raft progress");
        System.out.println("Front page: \"" + Escape.escapeSummary(sim) + "\"");
    }

    // -------------------------------------------------------------- launches

    /** Stage one voyage on a fresh sim and resolve it immediately. */
    private static String runOneVoyage(long seed, double seaworthiness) {
        Sim sim = Sim.create(seed, START_EPOCH);
        stockRaftMaterials(sim);
        // Finish the raft directly: the probe tests the voyage, not the build.
        sim.escape.raftStage = Escape.RAFT_STAGES;
        sim.escape.raftSeaworthiness = seaworthiness;
        sim.island.structures.add(new Structure(Types.StructureType.RAFT, Types.Place.BEACH, 0,
                "a raft of lashed logs"));
        List<Person> crew = new ArrayList<>();
        crew.add(sim.getPerson(1)); // Maya
        crew.add(sim.getPerson(7)); // Tyler
        for (Person p : crew) {
            p.mind.hope = 80; // believers, so the launch is theirs
            p.body.hunger = 80;
            p.body.thirst = 80;
        }
        Escape.startVoyage(sim, crew);
        check(Escape.isAtSea(sim, 1) && Escape.isAtSea(sim, 7), "crew not at sea after launch");
        sim.escape.voyageEndMinute = sim.elapsedMinutes; // resolve now
        Escape.resolveVoyage(sim);
        // Which outcome? Read it off the record.
        if (sim.escape.launchesDeparted > 0) return "departed";
        if (sim.escape.launchesLost > 0) return "lost";
        if (sim.escape.launchesReturned > 0) {
            if (countLog(sim, "broke up") > 0) return "break";
            if (countLog(sim, "turned the raft around") > 0) return "turnback";
            return "drift";
        }
        return "unknown";
    }

    private static void stagedLaunches() {
        System.out.println("=== staged launch outcomes (150 voyages each) ===");
        for (double sea : new double[]{25, 50, 80}) {
            int departed = 0, lost = 0, broke = 0, drift = 0, turn = 0, unknown = 0;
            for (int i = 0; i < 150; i++) {
                switch (runOneVoyage(1000L + i * 7919L, sea)) {
                    case "departed": departed++; break;
                    case "lost": lost++; break;
                    case "break": broke++; break;
                    case "drift": drift++; break;
                    case "turnback": turn++; break;
                    default: unknown++; break;
                }
            }
            System.out.println("seaworthiness " + (int) sea + ": departed=" + departed
                    + ", lost=" + lost + ", break=" + broke + ", drift=" + drift
                    + ", turnback=" + turn + ", unknown=" + unknown);
            check(unknown == 0, "unresolved voyages at seaworthiness " + sea + ": " + unknown);
            check(departed + lost + broke + drift + turn == 150, "outcome counts do not sum to 150");
            check(lost > 0, "nobody was ever lost at sea at seaworthiness " + sea);
            check(departed > 0, "nobody ever departed at seaworthiness " + sea);
            if (sea == 25) check(lost > departed, "a fragile raft lost fewer than it departed: lost="
                    + lost + " departed=" + departed);
            if (sea == 80) check(departed > lost, "a sound raft departed fewer than it lost: departed="
                    + departed + " lost=" + lost);
        }

        // A departure is departed, not dead, not rescued.
        Sim dep = Sim.create(4242L, START_EPOCH);
        stockRaftMaterials(dep);
        dep.escape.raftStage = Escape.RAFT_STAGES;
        dep.escape.raftSeaworthiness = 90;
        dep.island.structures.add(new Structure(Types.StructureType.RAFT, Types.Place.BEACH, 0, "raft"));
        Person maya = dep.getPerson(1);
        List<Person> crew = new ArrayList<>();
        crew.add(maya);
        Escape.startVoyage(dep, crew);
        // Force the departed outcome by resolving until it happens, on
        // fresh voyages with new seeds (the roll is seeded, so retry).
        boolean sawDeparture = false;
        for (int i = 0; i < 40 && !sawDeparture; i++) {
            Sim s = Sim.create(9000L + i * 131L, START_EPOCH);
            stockRaftMaterials(s);
            s.escape.raftStage = Escape.RAFT_STAGES;
            s.escape.raftSeaworthiness = 95;
            s.island.structures.add(new Structure(Types.StructureType.RAFT, Types.Place.BEACH, 0, "raft"));
            List<Person> c = new ArrayList<>();
            c.add(s.getPerson(1));
            Escape.startVoyage(s, c);
            s.escape.voyageEndMinute = s.elapsedMinutes;
            Escape.resolveVoyage(s);
            if (s.escape.launchesDeparted > 0) {
                sawDeparture = true;
                Person m = s.getPerson(1);
                check(!m.alive, "departed person still counted alive");
                check(m.departed, "departed flag not set");
                check(m.departNote != null && !m.departNote.isEmpty(), "no departure note");
                check(m.departedMinute >= 0, "no departure minute");
                check(m.deathCause == null, "departed person has a death cause: " + m.deathCause);
                check(countCategory(s, EventLog.DEPARTURE) >= 1, "no DEPARTURE log entry");
                check(countLog(s, "rescu") == 0, "a departure mentions rescue");
                System.out.println("Departure record: alive=" + m.alive + ", departed=" + m.departed
                        + ", deathCause=" + m.deathCause + ", note=\"" + m.departNote + "\"");
            }
        }
        check(sawDeparture, "no departure in 40 staged voyages at seaworthiness 95");
    }

    // ------------------------------------------------------------- sightings

    private static void stagedSightings() {
        System.out.println("=== staged sightings ===");
        // Best case: noon, clear, a watcher on the beach, signal fire
        // burning, SOS kept clear. Forced passes until one is noticed.
        int noticedAt = -1;
        double hopeBefore = 0, hopeAfter = 0;
        Sim seen = null;
        for (int i = 0; i < 30 && noticedAt < 0; i++) {
            Sim sim = Sim.create(5000L + i * 977L, START_EPOCH);
            sim.elapsedMinutes = 240; // 12:00
            sim.island.rainMmPerHour = 0;
            sim.island.storm = false;
            Person watcher = sim.getPerson(9); // Sophie
            watcher.activity = Types.Activity.WATCH_SEA;
            watcher.location = Types.Place.BEACH;
            sim.escape.signalBuilt = true;
            sim.escape.signalFireLit = true;
            sim.escape.signalFuel = 80;
            sim.escape.sosBuilt = true;
            sim.escape.sosCondition = 90;
            double before = 0;
            for (Person p : sim.people) if (p.alive) before += p.mind.hope;
            before /= sim.aliveCount();
            Escape.triggerVesselForTest(sim);
            if (sim.escape.shipsSeen > 0) {
                noticedAt = i;
                seen = sim;
                hopeBefore = sim.escape.lastSightingHopeBefore;
                // Advance past the crash (3 hours + a margin).
                sim.advance(200);
                hopeAfter = sim.escape.lastSightingHopeAfter;
            }
        }
        System.out.println("Best-case ship pass noticed after " + (noticedAt + 1) + " forced passes");
        check(noticedAt >= 0, "a ship was never noticed in 30 best-case passes");
        check(noticedAt < 10, "notice rate too low even with watcher + fire + SOS: first notice at pass " + (noticedAt + 1));
        if (seen != null) {
            System.out.println("Hope swing after a missed sighting: before=" + String.format("%.1f", hopeBefore)
                    + ", after=" + String.format("%.1f", hopeAfter)
                    + ", delta=" + String.format("%.1f", hopeAfter - hopeBefore));
            check(hopeAfter < hopeBefore, "hope did not fall after the missed sighting");
            check(countLog(seen, "sailed on without turning") >= 1
                    || countLog(seen, "kept going") >= 1
                    || countLog(seen, "was gone") >= 1, "no crash line after the sighting");
            check(countLog(seen, "rescu") == 0, "a sighting mentions rescue");
        }

        // Worst case: night, nobody watching, no fire, no SOS. A ship
        // should almost always pass unseen.
        int noticedWorst = 0;
        int passes = 200;
        for (int i = 0; i < passes; i++) {
            Sim sim = Sim.create(6000L + i * 104729L, START_EPOCH);
            sim.elapsedMinutes = 1080; // 02:00
            Escape.triggerVesselForTest(sim);
            if (sim.escape.shipsSeen > 0) noticedWorst++;
        }
        System.out.println("Worst-case ship passes noticed: " + noticedWorst + " of " + passes);
        check(noticedWorst < passes / 10, "ships noticed too often with nobody watching at night: "
                + noticedWorst + "/" + passes);
    }

    // ------------------------------------------------------- signal fire + SOS

    private static void stagedSignalAndSos() {
        System.out.println("=== staged signal fire + SOS ===");
        Sim sim = Sim.create(20261127L, START_EPOCH);
        sim.island.addResource(Types.Resource.FIREWOOD, 100);
        Person daniel = sim.getPerson(5);
        daniel.mind.hope = 80;
        // Build the signal fire.
        Escape.resolveTendSignalFire(sim, daniel);
        check(sim.escape.signalBuilt, "signal fire was not built");
        check(sim.escape.signalFireLit, "signal fire not lit after building");
        check(sim.escape.signalFuel > 0, "signal fire has no fuel");
        System.out.println("Signal fire built, fuel=" + (int) sim.escape.signalFuel);
        // It burns down untended.
        double fuelBefore = sim.escape.signalFuel;
        sim.advance(60 * 24); // one day
        System.out.println("Signal fuel after 24h untended: " + (int) sim.escape.signalFuel
                + " (was " + (int) fuelBefore + "), lit=" + sim.escape.signalFireLit);
        check(sim.escape.signalFuel < fuelBefore, "signal fire did not burn fuel");
        // Tend it back up.
        Escape.resolveTendSignalFire(sim, daniel);
        // v1.6.2 integration recalibration (coordinator): >= 50, not
        // > 50 — the relight restores fuel to exactly 50.0 BY DESIGN, so
        // exactly 50.0 is the mechanic working, not a failure. (A storm
        // on day 1 of one seed put the fire out first — fate reshuffle,
        // not a mechanic regression.)
        check(sim.escape.signalFuel >= 50, "tending did not refuel the signal fire: " + sim.escape.signalFuel);
        // SOS: spell it out, then check the fade with direct daily
        // ticks (a live camp re-cuts the letters when they fade, so a
        // long live advance measures maintenance, not decay — the decay
        // itself is measured here, with no hands to tend it).
        Escape.resolveMakeSos(sim, daniel);
        check(sim.escape.sosBuilt && sim.escape.sosCondition == 100, "SOS not built at 100%");
        Sim fade = Sim.create(606L, START_EPOCH);
        fade.escape.sosBuilt = true;
        fade.escape.sosCondition = 100;
        Escape.tickDaily(fade);
        Escape.tickDaily(fade);
        System.out.println("SOS condition after 2 daily ticks untended: " + (int) fade.escape.sosCondition);
        check(fade.escape.sosCondition == 88, "SOS did not fade 6/day: " + fade.escape.sosCondition);
        Sim wash = Sim.create(607L, START_EPOCH);
        wash.escape.sosBuilt = true;
        wash.escape.sosCondition = 5;
        Escape.tickDaily(wash);
        System.out.println("SOS at 5% after 1 daily tick: built=" + wash.escape.sosBuilt);
        check(!wash.escape.sosBuilt, "a nearly-gone SOS was not washed away");
        // Re-cut it on the live sim.
        Escape.resolveMakeSos(sim, daniel);
        check(sim.escape.sosBuilt && sim.escape.sosCondition > 60, "re-cutting did not restore the SOS");
        System.out.println("Front page: \"" + Escape.escapeSummary(sim) + "\"");
    }

    // ------------------------------------------------------------------ live

    private static void liveRun() {
        System.out.println("=== live: 8 seeds x 365 days ===");
        int rafts = 0, launches = 0, departed = 0, lost = 0, returned = 0, seaDeaths = 0;
        int shipsPassed = 0, shipsSeen = 0, planesSeen = 0;
        int firstRaftDays = 0, raftSeeds = 0;
        List<Double> sightingDeltas = new ArrayList<>();
        List<Integer> raftDays = new ArrayList<>();
        long t0 = System.nanoTime();
        for (long seed = 11; seed <= 18; seed++) {
            Sim sim = Sim.create(seed, START_EPOCH);
            double lastDelta = 0;
            int firstRaftDay = -1;
            for (int day = 0; day < 365; day++) {
                sim.advance(Sim.DAY_MINUTES);
                if (firstRaftDay < 0 && sim.escape.raftsCompleted > 0) firstRaftDay = day + 1;
                if (sim.escape.lastSightingDelta != lastDelta) {
                    lastDelta = sim.escape.lastSightingDelta;
                    sightingDeltas.add(lastDelta);
                }
            }
            rafts += sim.escape.raftsCompleted;
            launches += sim.escape.launchesAttempted;
            departed += sim.escape.launchesDeparted;
            lost += sim.escape.launchesLost;
            returned += sim.escape.launchesReturned;
            seaDeaths += sim.escape.seaDeaths;
            shipsPassed += sim.escape.shipsPassed;
            shipsSeen += sim.escape.shipsSeen;
            planesSeen += sim.outside.planesSeen;
            if (firstRaftDay > 0) { raftSeeds++; raftDays.add(firstRaftDay); firstRaftDays += firstRaftDay; }
            System.out.println("seed " + seed + ": alive=" + sim.aliveCount() + "/" + sim.people.size()
                    + ", departed=" + sim.departedCount() + ", rafts=" + sim.escape.raftsCompleted
                    + ", launches=" + sim.escape.launchesAttempted + " (dep " + sim.escape.launchesDeparted
                    + " / lost " + sim.escape.launchesLost + " / ret " + sim.escape.launchesReturned + ")"
                    + ", sea deaths=" + sim.escape.seaDeaths
                    + ", ships " + sim.escape.shipsSeen + "/" + sim.escape.shipsPassed + " seen"
                    + ", planes seen=" + sim.outside.planesSeen
                    + (firstRaftDay > 0 ? ", first raft day " + firstRaftDay : ", no raft"));
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("Live totals (8 seeds x 365d): rafts=" + rafts + ", launches=" + launches
                + " (departed=" + departed + ", lost=" + lost + ", returned=" + returned + ")"
                + ", sea deaths=" + seaDeaths);
        System.out.println("Ships: " + shipsSeen + " seen of " + shipsPassed + " passed ("
                + String.format("%.1f", shipsPassed / 8.0) + " passed/year, "
                + String.format("%.2f", shipsSeen / 8.0) + " seen/year)");
        System.out.println("Planes seen (OutsideWorld): " + planesSeen + " (" + String.format("%.2f", planesSeen / 8.0) + "/year)");
        if (!raftDays.isEmpty()) {
            System.out.println("First raft completed in " + raftSeeds + "/8 seeds, mean day "
                    + (firstRaftDays / raftSeeds) + " (days: " + raftDays + ")");
        } else {
            System.out.println("No raft completed in any seed in 365 days.");
        }
        if (!sightingDeltas.isEmpty()) {
            double sum = 0;
            for (double d : sightingDeltas) sum += d;
            System.out.println("Missed-sighting hope swings measured: " + sightingDeltas.size()
                    + ", mean delta=" + String.format("%.1f", sum / sightingDeltas.size())
                    + " (deltas: " + sightingDeltas + ")");
            check(sum / sightingDeltas.size() < 0, "mean hope swing after missed sightings was not negative");
        } else {
            System.out.println("No missed sightings in the live runs — hope swing unmeasured live.");
        }
        System.out.println("Live run wall time: " + ms + " ms for 8 x 365 days");
        check(rafts >= 2, "too few rafts completed live: " + rafts + " in 8 seeds x 365 days");
        check(launches >= 1, "no launch ever happened live in 8 seeds x 365 days");
        check(shipsPassed > 0, "no ship ever passed live");
        check(shipsSeen > 0, "no ship was ever seen live in 8 seeds x 365 days");
        check(shipsSeen < shipsPassed, "every passing ship was seen — watching cannot be that good");
        // The whole v1.6 tree runs ~19 ms/day steady-state on this box
        // (see the probe notes); 8 seed-years is a long probe, not a
        // fast one, and wall time here moves with how loaded the box
        // is. The 24h catch-up check below is the real budget.
        check(ms < 900_000, "live run too slow: " + ms + " ms");
    }

    // ------------------------------------------------- migration + determinism

    private static void migrationAndDeterminism() {
        System.out.println("=== migration + determinism ===");
        // Determinism: same seed twice -> byte-identical JSON.
        Sim a = Sim.create(20261127L, START_EPOCH);
        a.advance(30 * Sim.DAY_MINUTES);
        Sim b = Sim.create(20261127L, START_EPOCH);
        b.advance(30 * Sim.DAY_MINUTES);
        check(a.toJson().equals(b.toJson()), "same seed gave different JSON after 30 days");
        System.out.println("Determinism: 30-day JSON identical for seed 20261127 (" + a.toJson().length() + " chars)");

        // Save/load round-trip keeps escape state.
        Sim c = Sim.create(31337L, START_EPOCH);
        stockRaftMaterials(c);
        Person daniel = c.getPerson(5);
        daniel.skills[Types.Skill.SHELTER_BUILDING.ordinal()] = 40;
        daniel.skills[Types.Skill.TOOL_MAKING.ordinal()] = 30;
        daniel.skills[Types.Skill.KNOT_TYING.ordinal()] = 30;
        while (c.escape.raftStage < Escape.RAFT_STAGES) Escape.resolveBuildRaft(c, daniel);
        c.escape.signalBuilt = true;
        c.escape.signalFireLit = true;
        c.escape.signalFuel = 70;
        String json = c.toJson();
        Sim loaded = Sim.fromJson(json);
        check(loaded.escape.raftStage == Escape.RAFT_STAGES, "raft stage lost in round-trip");
        check(loaded.escape.raftSeaworthiness == c.escape.raftSeaworthiness, "seaworthiness lost in round-trip");
        check(loaded.escape.signalBuilt && loaded.escape.signalFireLit, "signal fire lost in round-trip");
        check(Escape.hasRaft(loaded), "raft structure lost in round-trip");
        loaded.advance(Sim.DAY_MINUTES);
        System.out.println("Round-trip: raft + signal fire survived save/load and advanced a day");

        // A v1.5-shaped save (no "escape" key, no departed fields) loads
        // as a camp that never thought of leaving. Strip structurally:
        // parse, remove the keys, re-serialise.
        Sim old = Sim.create(777L, START_EPOCH);
        old.advance(30 * Sim.DAY_MINUTES);
        Map<String, Object> map = Json.parseObject(old.toJson());
        map.remove("escape");
        for (Object o : Json.list(map, "people")) {
            if (o instanceof Map) {
                Map<String, Object> pm = (Map<String, Object>) o;
                pm.remove("departed");
                pm.remove("departedMinute");
                pm.remove("departNote");
            }
        }
        String stripped = Json.stringify(map);
        Sim migrated = Sim.fromJson(stripped);
        check(migrated.escape.raftStage == 0, "migrated save has raft progress it never had");
        check(!migrated.escape.signalBuilt && !migrated.escape.sosBuilt, "migrated save has signal/SOS it never had");
        check(migrated.departedCount() == 0, "migrated save has departures it never had");
        migrated.advance(Sim.DAY_MINUTES);
        System.out.println("Migration: v1.5-shaped save (no escape key) loads, defaults clean, advances a day");

        // 24h catch-up speed.
        Sim perf = Sim.create(20261127L, START_EPOCH);
        perf.advance(Sim.DAY_MINUTES);
        long t0 = System.nanoTime();
        perf.advance(Sim.DAY_MINUTES);
        long dayMs = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("24h catch-up: " + dayMs + " ms");
        check(dayMs < 500, "24h catch-up too slow: " + dayMs + " ms");
    }
}

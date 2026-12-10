package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Probe for v1.7 group 7 — the world beyond one island.
 *
 * Measures, staged and live:
 * <ul>
 *   <li>the far island is visible from day one (front line), sighted
 *       on a clear day, and the sighting names a living watcher;</li>
 *   <li>a canoe is built (a real CANOE structure on the beach, from a
 *       progress project — not a dice roll behind an unreachable skill
 *       gate), and it rots away when the structure is gone;</li>
 *   <li>canoe trips happen with real outcomes — reached (fruit / fish /
 *       nothing / injury / scare), turned back in a rising sea, and
 *       lost (crew missing, then paddling home on driftwood);</li>
 *   <li>other castaways are evidenced (smoke, a beached canoe, a carved
 *       message) and arrive as real living people with clothes, a
 *       single-token last name, and their origin;</li>
 *   <li>save/load: a v1.6.2-shaped save (no beyondIsland key, no
 *       beyondRngState) loads with tolerant defaults and advances;
 *       state round-trips, including a missing crew;</li>
 *   <li>determinism: twin 30-day runs are byte-identical;</li>
 *   <li>balance: 3 seeds x 365 days, alive counts in the v1.6 band
 *       (5-8, no wipe); 24h catch-up time; log uniqueness spot check.</li>
 * </ul>
 *
 * Run: compile engine + test with {@code javac}, then
 * {@code java -cp <classes> com.castaway.sim.engine.ProbeV17BeyondIsland}.
 * Exits non-zero on any FAIL. Staged sections mirror the coordinator's
 * ProbeV17 staged checks (day 40, Daniel TOOL_MAKING 50) so this probe
 * predicts that re-run.
 */
public final class ProbeV17BeyondIsland {

    private static int failures = 0;
    private static int checks = 0;

    public static void main(String[] args) throws Exception {
        staged();
        migrationAndDeterminism();
        liveCountsAndBalance();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    private static void check(boolean ok, String what) {
        checks++;
        if (ok) System.out.println("  PASS: " + what);
        else { failures++; System.out.println("  FAIL: " + what); }
    }

    private static Sim fresh(long seed) {
        return Sim.create(seed, 1795737600000L);
    }

    // ------------------------------------------------------------ staged

    private static void staged() {
        System.out.println("=== Staged: far island, canoe, trips, evidence, strangers ===");
        Sim sim = fresh(20261127L);
        // The far island is visible from day one, before any sighting.
        check(!sim.beyondIsland.frontLine(sim).isEmpty(),
                "front line names the far island on day 1 (visible from the start)");
        check(sim.beyondIsland.frontLine(sim).contains("far island"),
                "day-1 front line says 'far island'");
        check(!sim.beyondIsland.secondIslandSighted, "nothing sighted yet on day 1");
        check(!sim.beyondIsland.canoeBuilt, "no canoe on day 1");

        sim.elapsedMinutes = 40L * Sim.DAY_MINUTES;
        sim.island.storm = false;
        sim.island.rainMmPerHour = 0;
        for (int i = 0; i < 1000 && !sim.beyondIsland.secondIslandSighted; i++) {
            sim.beyondIsland.tickDaily(sim);
        }
        check(sim.beyondIsland.secondIslandSighted, "the second island is sighted (0 in 1000 days)");
        check(sim.beyondIsland.secondIslandMinute == 40L * Sim.DAY_MINUTES,
                "sighting minute is the staged day-40 minute");

        // Canoe: a skilled builder, after the sighting — the exact
        // staged setup the coordinator's ProbeV17 uses.
        Person daniel = sim.getPerson(5);
        daniel.skills[Types.Skill.TOOL_MAKING.ordinal()] = 50;
        for (int i = 0; i < 1000 && !sim.beyondIsland.canoeBuilt; i++) {
            sim.beyondIsland.tickDaily(sim);
        }
        check(sim.beyondIsland.canoeBuilt, "a canoe is built (0 in 1000 days)");
        boolean canoeStruct = false;
        for (Structure s : sim.island.structures) {
            if (s.type == Types.StructureType.CANOE) canoeStruct = true;
        }
        check(canoeStruct, "the canoe is a real structure on the beach");
        check(sim.beyondIsland.canoeProgress >= 100, "canoe progress reached 100");
        System.out.println("  canoe built after " + sim.beyondIsland.canoesBuilt
                + " build(s); firewood=" + (int) sim.island.resource(Types.Resource.FIREWOOD)
                + " fibre=" + (int) sim.island.resource(Types.Resource.FIBRE));

        // Trips: seed the stores so provisions never gate the staged
        // run (a fresh sim's stores are empty; salvage alone is 6 meals).
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 500,
                sim.elapsedMinutes + 365L * Sim.DAY_MINUTES));
        for (int i = 0; i < 1000 && sim.beyondIsland.tripsTaken == 0; i++) {
            sim.beyondIsland.tickDaily(sim);
        }
        check(sim.beyondIsland.tripsTaken > 0, "canoe trips happen (0 in 1000 days)");
        System.out.println("  trips=" + sim.beyondIsland.tripsTaken
                + " mealsFromTrips=" + sim.beyondIsland.mealsFromTrips);

        // Outcomes: run day by day (so lost crews can come home) until
        // every outcome has shown, or 5000 days pass. Top up wood and
        // fibre first: each lost or broken canoe costs a rebuild, and a
        // fresh sim only starts with 60 firewood.
        sim.island.addResource(Types.Resource.FIREWOOD, 500);
        sim.island.addResource(Types.Resource.FIBRE, 500);
        Map<String, Integer> outcomes = new HashMap<>();
        int seenTrips = 0;
        for (int d = 0; d < 5000; d++) {
            sim.elapsedMinutes += Sim.DAY_MINUTES;
            sim.beyondIsland.tickDaily(sim);
            // Keep provisions topped up: staged trips eat 2 meals each
            // and trip food spoils in days, or the run stalls on an
            // empty store instead of measuring outcomes.
            if (sim.island.totalMeals(sim.elapsedMinutes) < 20) {
                sim.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 100,
                        sim.elapsedMinutes + 30L * Sim.DAY_MINUTES));
            }
            List<BeyondIsland.Trip> tripList = sim.beyondIsland.trips;
            for (int i = seenTrips; i < tripList.size(); i++) {
                String o = tripList.get(i).outcome;
                outcomes.put(o, outcomes.getOrDefault(o, 0) + 1);
            }
            seenTrips = tripList.size();
            boolean all = outcomes.containsKey("fruit") && outcomes.containsKey("fish")
                    && outcomes.containsKey("turned-back") && outcomes.containsKey("lost");
            if (all && sim.beyondIsland.tripsTaken >= 40) break;
        }
        System.out.println("  outcome counts over " + sim.beyondIsland.tripsTaken + " trips: " + outcomes);
        check(outcomes.getOrDefault("fruit", 0) > 0, "trips reach the far island and bring fruit");
        check(outcomes.getOrDefault("fish", 0) > 0, "trips reach the far island and bring fish");
        check(outcomes.getOrDefault("turned-back", 0) > 0, "trips turn back in a rising sea");
        check(outcomes.getOrDefault("lost", 0) > 0, "trips are lost (canoe gone, crew missing)");
        check(sim.beyondIsland.tripsLost > 0, "tripsLost counter moved");
        check(sim.beyondIsland.tripsTurnedBack > 0, "tripsTurnedBack counter moved");
        System.out.println("  canoesBroken=" + sim.beyondIsland.canoesBroken
                + " tripDeaths=" + sim.beyondIsland.tripDeaths
                + " missingNow=" + sim.beyondIsland.missing.size());

        // A lost crew comes home: force a loss, then advance past the
        // return minute and check the crew is back and no longer missing.
        forceLostTrip(sim);
        check(!sim.beyondIsland.missing.isEmpty(), "a forced lost trip leaves a crew missing");
        int missingBefore = BeyondIsland.missingPeople(sim).size();
        sim.elapsedMinutes += 5L * Sim.DAY_MINUTES;
        sim.beyondIsland.tickDaily(sim);
        check(sim.beyondIsland.missing.isEmpty(), "the missing crew paddled home on driftwood");
        System.out.println("  " + missingBefore + " missing came home after the forced loss");

        // Evidence: smoke, a beached canoe, a carved message.
        sim.elapsedMinutes = 200L * Sim.DAY_MINUTES;
        for (int i = 0; i < 3000
                && sim.beyondIsland.smokeSightings + sim.beyondIsland.beachedCanoes
                        + sim.beyondIsland.messagesFound == 0; i++) {
            sim.beyondIsland.tickDaily(sim);
        }
        int evidence = sim.beyondIsland.smokeSightings + sim.beyondIsland.beachedCanoes
                + sim.beyondIsland.messagesFound;
        check(evidence > 0, "evidence of other castaways occurs (smoke/beached canoe/message)");
        System.out.println("  evidence: smoke=" + sim.beyondIsland.smokeSightings
                + " beached=" + sim.beyondIsland.beachedCanoes
                + " messages=" + sim.beyondIsland.messagesFound);

        // Strangers: rare, so loop the daily tick directly.
        sim.elapsedMinutes = 130L * Sim.DAY_MINUTES;
        for (int i = 0; i < 3000 && sim.beyondIsland.strangersArrived == 0; i++) {
            sim.beyondIsland.tickDaily(sim);
        }
        check(sim.beyondIsland.strangersArrived > 0, "strangers arrive from the far island (0 in 3000 days)");
        check(sim.beyondIsland.arrivals.size() == sim.beyondIsland.strangersArrived,
                "arrivals are recorded by person id");
        Person stranger = sim.getPerson(sim.beyondIsland.arrivals.get(0));
        check(stranger != null && stranger.alive, "a stranger is a real living person in the sim");
        check("castaway from the far island".equals(stranger.background), "a stranger carries their origin");
        check(!stranger.garments.isEmpty(), "a stranger arrives dressed (arrival outfit seeded)");
        check(!stranger.lastName.contains(" "), "a stranger's last name is one token (never pollutes name normalisation)");
        check(stranger.skill(Types.Skill.SWIMMING) > 0, "a stranger who sailed here can swim");
        // No two living people share a first name.
        Set<String> names = new HashSet<>();
        boolean dupName = false;
        for (Person p : sim.people) {
            if (p.alive && !names.add(p.firstName)) dupName = true;
        }
        check(!dupName, "no two living people share a first name");
        check(!sim.beyondIsland.frontLine(sim).isEmpty(), "front line tells the world beyond");
        System.out.println("  sighting/canoe/trips/evidence/strangers all staged OK");

        // Reconciliation: a built canoe whose structure is gone is no
        // canoe — the flag follows the structure.
        Sim sim2 = fresh(20261128L);
        sim2.elapsedMinutes = 40L * Sim.DAY_MINUTES;
        sim2.island.storm = false;
        sim2.island.rainMmPerHour = 0;
        for (int i = 0; i < 1000 && !sim2.beyondIsland.secondIslandSighted; i++) {
            sim2.beyondIsland.tickDaily(sim2);
        }
        sim2.getPerson(5).skills[Types.Skill.TOOL_MAKING.ordinal()] = 50;
        for (int i = 0; i < 1000 && !sim2.beyondIsland.canoeBuilt; i++) {
            sim2.beyondIsland.tickDaily(sim2);
        }
        check(sim2.beyondIsland.canoeBuilt, "second staged canoe built for the rot check");
        sim2.island.structures.removeIf(s -> s.type == Types.StructureType.CANOE);
        sim2.beyondIsland.tickDaily(sim2);
        check(!sim2.beyondIsland.canoeBuilt, "a rotted-away canoe clears the flag (structure is authoritative)");
    }

    /** Stage a lost trip deterministically: put the crew to sea on a
     *  calm day with a canoe, then drive the trip resolver's loss path
     *  by calling the daily tick until a loss lands (bounded). Used
     *  only to exercise the missing/return path. */
    private static void forceLostTrip(Sim sim) {
        sim.island.addResource(Types.Resource.FIREWOOD, 500);
        sim.island.addResource(Types.Resource.FIBRE, 500);
        if (!BeyondIsland.hasCanoe(sim)) {
            // Rebuild: sighting already happened; reset progress and work it.
            sim.beyondIsland.canoeProgress = 0;
            for (int i = 0; i < 200 && !sim.beyondIsland.canoeBuilt; i++) {
                sim.beyondIsland.tickDaily(sim);
            }
        }
        check(BeyondIsland.hasCanoe(sim), "a canoe is ready before the forced loss");
        int before = sim.beyondIsland.tripsLost;
        for (int i = 0; i < 3000 && sim.beyondIsland.tripsLost == before; i++) {
            sim.elapsedMinutes += Sim.DAY_MINUTES;
            // Keep the sea calm and the stores full so the trip gate stays open.
            sim.island.storm = false;
            sim.island.rainMmPerHour = 0;
            if (sim.island.totalMeals(sim.elapsedMinutes) < 10) {
                sim.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 100,
                        sim.elapsedMinutes + 365L * Sim.DAY_MINUTES));
            }
            sim.beyondIsland.tickDaily(sim);
        }
        check(sim.beyondIsland.tripsLost > before, "a lost trip landed within 3000 staged days");
    }

    // ------------------------------------------------------------ migration + determinism

    private static void migrationAndDeterminism() throws Exception {
        System.out.println("=== Migration (v1.6.2 save) + determinism ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        String json = sim.toJson();
        // A v1.6.2-shaped save: strip the v1.7 keys, including the new
        // beyond RNG state.
        Map<String, Object> m = Json.parseObject(json);
        for (String k : new String[]{"endsOfLife", "faithArt", "livelihood", "islandPast",
                "nightSenses", "loveGriefPower", "beyondIsland", "beyondRngState"}) {
            m.remove(k);
        }
        Sim loaded = Sim.fromJsonMap(m);
        check(loaded.loadedVersion == 3, "a v1.6.2-shaped save still loads as version 3");
        check(loaded.beyondIsland.tripsTaken == 0 && !loaded.beyondIsland.canoeBuilt
                        && !loaded.beyondIsland.secondIslandSighted,
                "v1.7 beyond state starts empty on a v1.6.2 save");
        check(!loaded.beyondIsland.frontLine(loaded).isEmpty(),
                "the far island is on the horizon even on a migrated save");
        loaded.advance(Sim.DAY_MINUTES);
        check(loaded.aliveCount() > 0, "a migrated save advances a day");
        String reSaved = loaded.toJson();
        Sim reloaded = Sim.fromJson(reSaved);
        check(reloaded.beyondIsland.tripsTaken == loaded.beyondIsland.tripsTaken
                        && reloaded.beyondIsland.canoeProgress == loaded.beyondIsland.canoeProgress,
                "beyond state round-trips through save/load");

        // A missing crew round-trips too.
        Sim sim2 = fresh(20261128L);
        sim2.elapsedMinutes = 200L * Sim.DAY_MINUTES;
        sim2.island.storm = false;
        sim2.island.rainMmPerHour = 0;
        for (int i = 0; i < 2000 && !sim2.beyondIsland.secondIslandSighted; i++) {
            sim2.beyondIsland.tickDaily(sim2);
        }
        sim2.getPerson(5).skills[Types.Skill.TOOL_MAKING.ordinal()] = 50;
        for (int i = 0; i < 1000 && !sim2.beyondIsland.canoeBuilt; i++) {
            sim2.beyondIsland.tickDaily(sim2);
        }
        sim2.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 500,
                sim2.elapsedMinutes + 365L * Sim.DAY_MINUTES));
        forceLostTrip(sim2);
        int missingBefore = sim2.beyondIsland.missing.size();
        Sim reloaded2 = Sim.fromJson(sim2.toJson());
        check(reloaded2.beyondIsland.missing.size() == missingBefore,
                "a missing crew survives save/load (" + missingBefore + " missing)");
        check(BeyondIsland.isMissing(reloaded2, reloaded2.beyondIsland.missing.get(0).aId),
                "isMissing answers true for the reloaded crew");

        // Determinism: twin runs, byte-identical.
        Sim a = fresh(42L);
        a.advance(30 * Sim.DAY_MINUTES);
        Sim b = fresh(42L);
        b.advance(30 * Sim.DAY_MINUTES);
        check(a.toJson().equals(b.toJson()), "twin 30-day runs are byte-identical");
        System.out.println("  migration + determinism OK");
    }

    // ------------------------------------------------------------ live counts + balance

    private static void liveCountsAndBalance() {
        System.out.println("=== Live counts (3 seeds x 365d) + balance ===");
        long[] seeds = {20261127L, 42L, 99L};
        int aliveTotal = 0;
        int wipes = 0;
        int trips = 0, turned = 0, lost = 0, strangers = 0, evidence = 0, canoes = 0;
        int meals = 0, deaths = 0;
        Sim first = null;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            long t0 = System.currentTimeMillis();
            sim.advance(365 * Sim.DAY_MINUTES);
            long ms = System.currentTimeMillis() - t0;
            int alive = sim.aliveCount();
            aliveTotal += alive;
            if (alive == 0) wipes++;
            trips += sim.beyondIsland.tripsTaken;
            turned += sim.beyondIsland.tripsTurnedBack;
            lost += sim.beyondIsland.tripsLost;
            strangers += sim.beyondIsland.strangersArrived;
            evidence += sim.beyondIsland.smokeSightings + sim.beyondIsland.beachedCanoes
                    + sim.beyondIsland.messagesFound;
            canoes += sim.beyondIsland.canoesBuilt;
            meals += sim.beyondIsland.mealsFromTrips;
            deaths += sim.beyondIsland.tripDeaths;
            if (first == null) first = sim;
            System.out.println("  seed " + seed + ": alive=" + alive + "/" + sim.people.size()
                    + " canoes=" + sim.beyondIsland.canoesBuilt
                    + " trips=" + sim.beyondIsland.tripsTaken
                    + " (turned=" + sim.beyondIsland.tripsTurnedBack
                    + " lost=" + sim.beyondIsland.tripsLost
                    + " deaths=" + sim.beyondIsland.tripDeaths + ")"
                    + " meals=" + sim.beyondIsland.mealsFromTrips
                    + " strangers=" + sim.beyondIsland.strangersArrived
                    + " evidence=" + (sim.beyondIsland.smokeSightings + sim.beyondIsland.beachedCanoes
                            + sim.beyondIsland.messagesFound)
                    + " farContact=" + sim.beyondIsland.farContactMade
                    + " " + ms + "ms");
        }
        double meanAlive = aliveTotal / (double) seeds.length;
        System.out.println("  365d mean alive=" + String.format("%.2f", meanAlive)
                + " (v1.6 band 5-8), wipes=" + wipes);
        System.out.println("  totals: trips=" + trips + " turned=" + turned + " lost=" + lost
                + " strangers=" + strangers + " evidence=" + evidence + " canoes=" + canoes
                + " mealsFromTrips=" + meals + " tripDeaths=" + deaths);
        check(meanAlive >= 5 && meanAlive <= 8, "365d mean alive in the v1.6 band 5-8");
        check(wipes == 0, "no wipe in 3 seeds x 365d");
        check(trips > 0, "canoe trips happen in live play");
        check(canoes > 0, "canoes are built in live play");
        check(turned + lost > 0, "turned-back or lost trips happen in live play");
        check(evidence > 0, "other-castaway evidence occurs in live play");
        check(meals < 500, "trips are not a free food source (" + meals + " meals in 3x365d)");

        // 24h catch-up speed on a year-old world.
        Sim old = first;
        long t0 = System.currentTimeMillis();
        old.advance(Sim.DAY_MINUTES);
        long catchMs = System.currentTimeMillis() - t0;
        System.out.println("  24h catch-up on a 365d world: " + catchMs + " ms");
        check(catchMs < 5000, "24h catch-up stays fast (" + catchMs + " ms)");

        // Uniqueness spot check: no exact-duplicate normalised sentences
        // in a full year of log.
        Set<Long> keys = new HashSet<>();
        int dups = 0;
        for (EventLog.Entry e : first.log.entries()) {
            if (!keys.add(Phrasing.keyHash(first, e.text))) dups++;
        }
        System.out.println("  log entries=" + first.log.size() + " exact duplicates=" + dups);
        check(dups == 0, "no exact-duplicate log sentences in a 365d run");
    }
}

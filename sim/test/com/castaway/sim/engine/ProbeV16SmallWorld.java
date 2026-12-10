package com.castaway.sim.engine;

import java.util.List;
import java.util.Map;

/**
 * v1.6 probe for THE SMALL WORLD (group 4): individuals, not counts.
 * NOT shipped in the APK — lives in sim/test/.
 *
 * <p>Proves, with numbers, that each piece is really built:
 * <ul>
 *   <li>pigs — 12 individuals seeded from the population structure, with
 *       sexes and ages, consistent with the population total; a named pig
 *       hunted drops the population by exactly one and is logged by name;
 *       piglets are born and the old die, and the individual list stays
 *       in step with the structure over a live run;</li>
 *   <li>trees — a planted tree is named ("Maya's mango"), grows through
 *       sapling → young → bearing → old → dead, firewood gathering cuts
 *       an anonymous tree while one stands, and a planted tree outliving
 *       its planter is logged;</li>
 *   <li>ant colonies — three named colonies seeded; one steals food from
 *       the stores and one bites a sleeper at night, live as well as
 *       staged;</li>
 *   <li>notable fish — two seeded (reef, catchable; cove pool, never
 *       caught); a staged catch marks the reef fish caught by name
 *       without moving the population total; the cove fish is never
 *       caught;</li>
 *   <li>camp birds — a bird starts visiting, gets a name, and becomes a
 *       regular;</li>
 *   <li>save/load — a round-trip preserves pigs (names included),
 *       colonies, fish, birds and named trees; a save with no
 *       "smallWorld" key at all loads with the defaults;</li>
 *   <li>determinism — two worlds from the same seed produce identical
 *       JSON after 30 days.</li>
 * </ul>
 *
 * <p>Run: {@code java -cp <classes> com.castaway.sim.engine.ProbeV16SmallWorld}
 */
public final class ProbeV16SmallWorld {

    private static int failures = 0;
    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC
    private static final long SEED = 20261127L;

    public static void main(String[] args) throws Exception {
        pigsSeededAndConsistent();
        namedPigHunt();
        plantedTree();
        antColonies();
        notableFish();
        campBirds();
        saveLoad();
        liveRun();
        determinism();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("  FAIL: " + msg);
        }
    }

    private static int countLogContaining(Sim sim, String needle) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text.contains(needle)) n++;
        }
        return n;
    }

    // ------------------------------------------------------------------ pigs

    private static void pigsSeededAndConsistent() {
        System.out.println("=== pigs: individuals, consistent with the population ===");
        Sim sim = Sim.create(SEED, START_EPOCH);
        check(sim.smallWorld.pigs.isEmpty(), "pigs should seed lazily, not at construction");
        sim.smallWorld.ensurePigsSeeded(sim);
        sim.smallWorld.syncPigsFromStructure(sim);
        int total = sim.smallWorld.pigs.size();
        double pop = sim.wildlifePopulations.total(Types.Wildlife.PIGS);
        System.out.println("  pigs: " + total + " individuals (males " + sim.smallWorld.countAdultMales()
                + ", females " + sim.smallWorld.countAdultFemales()
                + ", juveniles " + sim.smallWorld.countJuveniles()
                + "), population total " + pop);
        check(total == 12, "pigs should seed to 12 individuals, was " + total);
        check(sim.smallWorld.countAdultMales() == 5, "should seed 5 adult males");
        check(sim.smallWorld.countAdultFemales() == 5, "should seed 5 adult females");
        check(sim.smallWorld.countJuveniles() == 2, "should seed 2 juveniles");
        check(total == (int) Math.round(pop), "individual count should equal the rounded population total");
        int named = 0;
        boolean agesSane = true;
        for (SmallWorld.Pig p : sim.smallWorld.pigs) {
            if (p.isNamed()) named++;
            if (p.isAdult() && p.ageDays < 120) agesSane = false;
            if (!p.isAdult() && p.ageDays >= 120) agesSane = false;
        }
        check(named == 0, "seeded pigs should start unnamed, " + named + " named");
        check(agesSane, "adult/juvenile ages should match the 120-day line");
        check(sim.island.wildlife(Types.Wildlife.PIGS) == pop, "island mirror should equal the structure total");
    }

    private static void namedPigHunt() {
        System.out.println("=== pigs: a named pig hunted ===");
        Sim sim = Sim.create(SEED, START_EPOCH);
        sim.smallWorld.ensurePigsSeeded(sim);
        Person maya = sim.getPerson(1);
        Person marcus = sim.getPerson(8);
        SmallWorld.Pig boar = sim.smallWorld.oldestAdultMale();
        check(boar != null, "there should be an oldest adult male to name");
        sim.smallWorld.namePig(sim, boar, maya, "Bristle");
        check("Bristle".equals(boar.name), "the pig should be named Bristle");
        check(boar.namedBy == maya.id, "Bristle's namer should be Maya");
        double before = sim.wildlifePopulations.total(Types.Wildlife.PIGS);
        int individualsBefore = sim.smallWorld.pigs.size();
        marcus.activity = Types.Activity.HUNT;
        boolean ok = sim.wildlifePopulations.take(sim, Types.Wildlife.PIGS, 1);
        double after = sim.wildlifePopulations.total(Types.Wildlife.PIGS);
        int individualsAfter = sim.smallWorld.pigs.size();
        System.out.println("  hunt: population " + (int) before + " -> " + (int) after
                + ", individuals " + individualsBefore + " -> " + individualsAfter);
        check(ok, "hunting one pig should succeed");
        check(after == before - 1, "population should drop by exactly one, was " + before + " -> " + after);
        check(individualsAfter == individualsBefore - 1, "individuals should drop by exactly one");
        check(individualsAfter == (int) Math.round(after), "individuals should still equal the rounded total");
        boolean bristleGone = true;
        for (SmallWorld.Pig p : sim.smallWorld.pigs) if ("Bristle".equals(p.name)) bristleGone = false;
        check(bristleGone, "Bristle should be gone from the individual list");
        check(countLogContaining(sim, "Bristle") > 0, "hunting a named pig should be logged by name");
        // The last breeding pair is still never hunted.
        Sim sim2 = Sim.create(SEED, START_EPOCH);
        sim2.wildlifePopulations.structure[Types.Wildlife.PIGS.ordinal()][0] = 1;
        sim2.wildlifePopulations.structure[Types.Wildlife.PIGS.ordinal()][1] = 1;
        sim2.wildlifePopulations.structure[Types.Wildlife.PIGS.ordinal()][2] = 0;
        check(!sim2.wildlifePopulations.take(sim2, Types.Wildlife.PIGS, 1),
                "taking the last breeding pair should still be refused");
    }

    // ----------------------------------------------------------------- trees

    private static void plantedTree() {
        System.out.println("=== trees: named, staged, outliving the planter ===");
        Sim sim = Sim.create(SEED, START_EPOCH);
        Person maya = sim.getPerson(1);
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 2, sim.elapsedMinutes + 3 * 1440));
        boolean planted = sim.forest.plantTree(sim, maya, Types.Place.JUNGLE);
        check(planted, "planting should succeed with fruit in the stores");
        Forest.Tree sapling = null;
        for (Forest.Tree t : sim.forest.trees) if (t.planterId == maya.id) sapling = t;
        check(sapling != null, "the planted tree should be in the forest");
        System.out.println("  planted: " + sapling.displayName() + ", stage " + sapling.stageName()
                + ", planter " + maya.firstName);
        check("Maya's mango".equals(sapling.name) || sapling.name.startsWith("Maya's "),
                "a planted tree should be named after its planter, was '" + sapling.name + "'");
        check("sapling".equals(sapling.stageName()), "a new planting should be a sapling");
        sapling.ageDays = 400;
        check("young".equals(sapling.stageName()), "400 days should be young, was " + sapling.stageName());
        sapling.ageDays = 1200;
        check("bearing".equals(sapling.stageName()), "1200 days should be bearing, was " + sapling.stageName());
        sapling.ageDays = 10000;
        check("old".equals(sapling.stageName()), "10000 days should be old, was " + sapling.stageName());
        sapling.alive = false;
        check("dead".equals(sapling.stageName()), "a dead tree should stage as dead");
        // Firewood gathering cuts an anonymous tree while one stands.
        Sim sim2 = Sim.create(SEED, START_EPOCH);
        Forest.Tree named = sim2.forest.trees.get(0);
        named.name = "Maya's mango";
        named.planterId = 1;
        sim2.forest.fallenWood = 0;
        Person marcus = sim2.getPerson(8);
        double wood = sim2.forest.gatherFirewood(sim2, marcus);
        check(wood > 0, "gathering should cut a tree when nothing has fallen");
        check(named.alive, "the named tree should survive while anonymous mature trees stand");
        int cutNamed = 0;
        for (Forest.Tree t : sim2.forest.trees) if (!t.alive && t.isNamed()) cutNamed++;
        check(cutNamed == 0, "no named tree should have been cut, " + cutNamed + " were");
        // A planted tree outliving its planter is logged.
        sapling.alive = true;
        sapling.ageDays = 400;
        sim.die(maya, Types.DeathCause.STARVATION, "starved (probe staging)");
        sim.forest.tickDaily(sim);
        check(sapling.planterDeathNoted, "the outlived tree should be marked noted");
        check(countLogContaining(sim, "still stands") > 0,
                "a planted tree outliving its planter should be logged");
        System.out.println("  forest summary: " + sim.forest.summary());
    }

    // ------------------------------------------------------------------ ants

    private static void antColonies() {
        System.out.println("=== ant colonies ===");
        Sim sim = Sim.create(SEED, START_EPOCH);
        check(sim.smallWorld.colonies.size() == 3, "three colonies should seed, was "
                + sim.smallWorld.colonies.size());
        SmallWorld.AntColony beach = null;
        for (SmallWorld.AntColony c : sim.smallWorld.colonies) {
            System.out.println("  colony: " + c.name + " at " + c.place + ", size " + c.size);
            if (c.place == Types.Place.BEACH) beach = c;
        }
        check(beach != null, "a colony should live at the beach camp");
        // Staged theft: one meal, from the stores.
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 5, sim.elapsedMinutes + 3 * 1440));
        double mealsBefore = sim.island.totalMeals(sim.elapsedMinutes);
        sim.smallWorld.stealFromStores(sim, beach);
        double mealsAfter = sim.island.totalMeals(sim.elapsedMinutes);
        System.out.println("  theft: meals " + (int) mealsBefore + " -> " + (int) mealsAfter
                + ", stolen count " + sim.smallWorld.antMealsStolen);
        check(mealsAfter == mealsBefore - 1, "one theft should take exactly one meal");
        check(sim.smallWorld.antMealsStolen == 1, "theft counter should be 1");
        check(countLogContaining(sim, "Ants got into the food stores") > 0, "theft should be logged");
        // Staged bite: call the 22:00 hourly hook until it fires.
        sim.elapsedMinutes = 840; // 22:00 on day 1
        int calls = 0;
        while (sim.smallWorld.antBites == 0 && calls < 40) {
            sim.smallWorld.tickHourly(sim);
            calls++;
        }
        System.out.println("  bite: fired after " + calls + " nightly rolls, bites " + sim.smallWorld.antBites);
        check(sim.smallWorld.antBites > 0, "a night bite should fire within 40 rolls");
        check(countLogContaining(sim, "ant bites") > 0, "the bite should be logged");
    }

    // ------------------------------------------------------------------ fish

    private static void notableFish() {
        System.out.println("=== notable fish ===");
        Sim sim = Sim.create(SEED, START_EPOCH);
        check(sim.smallWorld.notableFish.size() == 2, "two notable fish should seed, was "
                + sim.smallWorld.notableFish.size());
        SmallWorld.NotableFish reef = null;
        SmallWorld.NotableFish cove = null;
        for (SmallWorld.NotableFish f : sim.smallWorld.notableFish) {
            System.out.println("  fish: " + f.name + " at " + f.place + ", " + f.sizeCm + "cm");
            if (f.place == Types.Place.BEACH) reef = f;
            if (f.place == Types.Place.COVE) cove = f;
        }
        check(reef != null && !reef.caught, "the reef fish should seed uncaught");
        check(cove != null && !cove.caught, "the cove-pool fish should seed uncaught");
        double popBefore = sim.wildlifePopulations.total(Types.Wildlife.FISH);
        Person maya = sim.getPerson(1);
        maya.activity = Types.Activity.FISH;
        int calls = 0;
        while (!reef.caught && calls < 300) {
            sim.smallWorld.noteFishCaught(sim, 1);
            calls++;
        }
        double popAfter = sim.wildlifePopulations.total(Types.Wildlife.FISH);
        System.out.println("  catch: reef fish caught after " + calls + " takes, by "
                + (reef.caughtBy >= 0 ? sim.getPerson(reef.caughtBy).firstName : "nobody")
                + "; fish population " + (int) popBefore + " -> " + (int) popAfter);
        check(reef.caught, "the reef fish should be caught within 300 takes");
        check(reef.caughtBy == maya.id, "the fisher should be recorded as the catcher");
        check(popBefore == popAfter, "catching the notable fish must not move the population total");
        check(countLogContaining(sim, "big one off the reef") > 0, "the catch should be logged by name");
        check(!cove.caught, "the cove-pool fish should never be caught by a beach take");
        // Spotting is a live, daily thing.
        int spottedBefore = countLogContaining(sim, "saw the big one");
        for (int i = 0; i < 60; i++) sim.smallWorld.tickFishDaily(sim);
        int spottedAfter = countLogContaining(sim, "saw the big one");
        System.out.println("  spotting: " + (spottedAfter - spottedBefore) + " sightings in 60 daily ticks");
        check(spottedAfter > spottedBefore, "notable fish should be spotted over 60 days");
    }

    // ----------------------------------------------------------------- birds

    private static void campBirds() {
        System.out.println("=== camp birds ===");
        Sim sim = Sim.create(SEED, START_EPOCH);
        check(sim.smallWorld.campBirds.isEmpty(), "no bird should visit camp on day one");
        int calls = 0;
        while (sim.smallWorld.campBirds.isEmpty() && calls < 200) {
            sim.smallWorld.tickBirdsDaily(sim);
            calls++;
        }
        System.out.println("  first visit after " + calls + " daily ticks");
        check(!sim.smallWorld.campBirds.isEmpty(), "a bird should start visiting within 200 days");
        SmallWorld.CampBird bird = sim.smallWorld.campBirds.get(0);
        check("Pip".equals(bird.name), "the first camp bird should be Pip, was " + bird.name);
        check(countLogContaining(sim, "calling it Pip") > 0, "the naming should be logged");
        calls = 0;
        while (!bird.regular && calls < 200 && sim.smallWorld.campBirds.contains(bird)) {
            sim.smallWorld.tickBirdsDaily(sim);
            calls++;
        }
        System.out.println("  regular after " + calls + " more ticks, visits " + bird.visits);
        check(bird.regular, "a visiting bird should become a regular after 3 visits");
        check(countLogContaining(sim, "as if it lives here now") > 0, "becoming a regular should be logged");
    }

    // -------------------------------------------------------------- save/load

    private static void saveLoad() throws Exception {
        System.out.println("=== save/load round-trip ===");
        Sim sim = Sim.create(SEED, START_EPOCH);
        sim.advance(30 * Sim.DAY_MINUTES);
        Person maya = sim.getPerson(1);
        SmallWorld.Pig boar = sim.smallWorld.oldestAdultMale();
        if (boar != null) sim.smallWorld.namePig(sim, boar, maya, "Bristle");
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 2, sim.elapsedMinutes + 3 * 1440));
        sim.forest.plantTree(sim, maya, Types.Place.JUNGLE);
        String json = sim.toJson();
        Sim loaded = Sim.fromJson(json);
        System.out.println("  pigs " + sim.smallWorld.pigs.size() + " -> " + loaded.smallWorld.pigs.size()
                + ", colonies " + sim.smallWorld.colonies.size() + " -> " + loaded.smallWorld.colonies.size()
                + ", fish " + sim.smallWorld.notableFish.size() + " -> " + loaded.smallWorld.notableFish.size()
                + ", birds " + sim.smallWorld.campBirds.size() + " -> " + loaded.smallWorld.campBirds.size());
        check(loaded.smallWorld.pigs.size() == sim.smallWorld.pigs.size(), "round-trip should keep every pig");
        boolean bristleKept = false;
        for (SmallWorld.Pig p : loaded.smallWorld.pigs) {
            if ("Bristle".equals(p.name)) bristleKept = true;
        }
        check(bristleKept, "round-trip should keep the named pig Bristle");
        check(loaded.smallWorld.colonies.size() == sim.smallWorld.colonies.size(),
                "round-trip should keep every colony");
        check(loaded.smallWorld.notableFish.size() == sim.smallWorld.notableFish.size(),
                "round-trip should keep every notable fish");
        check(loaded.smallWorld.campBirds.size() == sim.smallWorld.campBirds.size(),
                "round-trip should keep every camp bird");
        boolean treeKept = false;
        for (Forest.Tree t : loaded.forest.trees) {
            if (t.isPlanted() && t.planterId == maya.id && t.isNamed()) treeKept = true;
        }
        check(treeKept, "round-trip should keep the named planted tree");
        check(loaded.rng.getState() == sim.rng.getState(), "round-trip should keep the RNG state");
        check(loaded.smallWorldRng.getState() == sim.smallWorldRng.getState(),
                "round-trip should keep the small-world RNG state");
        loaded.advance(Sim.DAY_MINUTES);
        double pop = loaded.wildlifePopulations.total(Types.Wildlife.PIGS);
        System.out.println("  after load + 1 day: pigs " + loaded.smallWorld.pigs.size()
                + ", population " + pop + ", alive " + loaded.aliveCount());
        check(loaded.smallWorld.pigs.size() == (int) Math.round(pop),
                "pigs should stay consistent with the population after load + 1 day");
        // A save with no "smallWorld" key at all (an older save) loads
        // with the defaults: seeded colonies and fish, pigs from the structure.
        Map<String, Object> map = Json.parseObject(json);
        map.remove("smallWorld");
        Sim oldSave = Sim.fromJson(Json.stringify(map));
        check(oldSave.smallWorld.colonies.size() == 3, "an old save should seed 3 colonies, was "
                + oldSave.smallWorld.colonies.size());
        check(oldSave.smallWorld.notableFish.size() == 2, "an old save should seed 2 notable fish");
        oldSave.advance(Sim.DAY_MINUTES);
        double oldPop = oldSave.wildlifePopulations.total(Types.Wildlife.PIGS);
        System.out.println("  old-save load (30-day world): colonies " + oldSave.smallWorld.colonies.size()
                + ", fish " + oldSave.smallWorld.notableFish.size()
                + ", pigs after 1 day " + oldSave.smallWorld.pigs.size() + " vs population " + oldPop);
        check(oldSave.smallWorld.pigs.size() == (int) Math.round(oldPop),
                "an old save should seed pigs matching its own population, was "
                        + oldSave.smallWorld.pigs.size() + " vs " + oldPop);
        // A fresh old save (minute 0, full population) seeds the full 12.
        Sim fresh = Sim.create(SEED, START_EPOCH);
        Map<String, Object> freshMap = Json.parseObject(fresh.toJson());
        freshMap.remove("smallWorld");
        Sim freshOld = Sim.fromJson(Json.stringify(freshMap));
        freshOld.advance(Sim.DAY_MINUTES);
        check(freshOld.smallWorld.pigs.size() == 12, "a fresh old save should seed 12 pigs on the first day, was "
                + freshOld.smallWorld.pigs.size());
    }

    // -------------------------------------------------------------- live runs

    private static void liveRun() {
        System.out.println("=== live 60-day run ===");
        Sim sim = Sim.create(SEED, START_EPOCH);
        long t0 = System.nanoTime();
        sim.advance(60 * Sim.DAY_MINUTES);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        double pop = sim.wildlifePopulations.total(Types.Wildlife.PIGS);
        int pigs = sim.smallWorld.pigs.size();
        System.out.println("  60 days in " + ms + " ms; alive " + sim.aliveCount() + " of " + sim.people.size());
        System.out.println("  pigs: " + pigs + " individuals vs population " + pop
                + " (island mirror " + sim.island.wildlife(Types.Wildlife.PIGS) + ")");
        System.out.println("  named pigs: " + countNamedPigs(sim) + "; ant meals stolen "
                + sim.smallWorld.antMealsStolen + "; ant bites " + sim.smallWorld.antBites);
        System.out.println("  fish sightings: " + countLogContaining(sim, "saw the big one")
                + "; camp birds named " + sim.smallWorld.birdsNamed
                + "; small-world summary: " + sim.smallWorld.summary(sim));
        check(Math.abs(pigs - pop) <= 1.0, "individual pigs should track the population within 1, was "
                + pigs + " vs " + pop);
        check(sim.island.wildlife(Types.Wildlife.PIGS) == pop, "island mirror should equal the structure total");
        check(sim.smallWorld.colonies.size() >= 3 && sim.smallWorld.colonies.size() <= 4,
                "colonies should stay between 3 and 4, was " + sim.smallWorld.colonies.size());
        check(sim.smallWorld.notableFish.size() >= 2 && sim.smallWorld.notableFish.size() <= 3,
                "notable fish should stay between 2 and 3, was " + sim.smallWorld.notableFish.size());
        check(sim.smallWorld.campBirds.size() <= 3, "camp birds should stay at most 3");
        check(sim.smallWorld.antMealsStolen > 0, "ants should steal food over 60 days");
        check(countLogContaining(sim, "saw the big one") > 0, "notable fish should be spotted over 60 days");
        check(sim.smallWorld.birdsNamed > 0, "a camp bird should visit within 60 days");
        check(ms < 60_000, "60 days should advance in well under a minute, took " + ms + " ms");
    }

    private static int countNamedPigs(Sim sim) {
        int n = 0;
        for (SmallWorld.Pig p : sim.smallWorld.pigs) if (p.isNamed()) n++;
        return n;
    }

    // ----------------------------------------------------------- determinism

    private static void determinism() {
        System.out.println("=== determinism ===");
        Sim a = Sim.create(SEED, START_EPOCH);
        a.advance(30 * Sim.DAY_MINUTES);
        Sim b = Sim.create(SEED, START_EPOCH);
        b.advance(30 * Sim.DAY_MINUTES);
        String ja = a.toJson();
        String jb = b.toJson();
        System.out.println("  30-day JSON identical: " + ja.equals(jb) + " (" + ja.length() + " chars)");
        check(ja.equals(jb), "same seed should give byte-identical JSON after 30 days");
    }
}

package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * v1.8 group 4 probe: ecology as a web (Ecology).
 *
 * <p>Staged checks (each system forced to fire), live counts (10 seeds
 * x 365d — the first 3 seeds are the live-count set, all 10 are the
 * balance set), save/load + old-save migration, determinism, a
 * uniqueness spot check, sleep-coherence on ProbeSleepCoherence's
 * seed set (0 violations with the group on), and a 24h catch-up
 * timing. Run on a copy of the tree with
 * V18_G4_ECOLOGY flipped true:
 * {@code cd sim && javac --release 17 -d /tmp/v18eco
 * $(find src test -name '*.java') && java -cp /tmp/v18eco
 * com.castaway.sim.engine.ProbeV18Ecology}
 *
 * <p>NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeV18Ecology {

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

    /** Founders alive (ids 0-9) — births and strangers are growth, not gentleness. */
    private static int foundersAlive(Sim sim) {
        int n = 0;
        for (Person p : sim.people) {
            if (p.id < 10 && p.alive) n++;
        }
        return n;
    }

    public static void main(String[] args) throws Exception {
        stagedWebPressure();
        stagedRats();
        stagedInvasive();
        stagedPredator();
        stagedBleaching();
        stagedTurtles();
        stagedGuano();
        stagedWhale();
        stagedWreckReef();
        stagedRegrowth();
        liveCountsAndBalance();
        sleepCoherence();
        saveLoadAndDeterminism();
        uniquenessSpotCheck();
        perf();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------ staged

    private static void stagedWebPressure() {
        System.out.println("=== staged: food web pressure shifts a population ===");
        Sim sim = fresh(20261127L);
        // Many birds press the fish down: raise the bird structure.
        double[] birds = sim.wildlifePopulations.structure[Types.Wildlife.BIRDS.ordinal()];
        birds[0] = 60; birds[1] = 60; birds[2] = 30;
        double fishBefore = sim.wildlifePopulations.total(Types.Wildlife.FISH);
        sim.ecology.tickDaily(sim);
        double fishMod = sim.ecology.webModifier(Types.Wildlife.FISH);
        double effFish = sim.ecology.effectiveTotal(sim, Types.Wildlife.FISH);
        System.out.println("  birds=150 fishMod=" + String.format("%.2f", fishMod)
                + " fish=" + (int) fishBefore + " effectiveFish=" + (int) effFish
                + " fishEatenByBirds=" + (int) sim.ecology.fishEatenByBirds);
        check(fishMod < 1.0, "many birds press the fish modifier below 1 (" + fishMod + ")");
        check(effFish < fishBefore, "effective fish sits below the base total under bird pressure");
        // Birds eat fish for real: 30 web days take fish out of the sea.
        double fishStart = sim.wildlifePopulations.total(Types.Wildlife.FISH);
        for (int i = 0; i < 30; i++) sim.ecology.tickDaily(sim);
        double fishEnd = sim.wildlifePopulations.total(Types.Wildlife.FISH);
        System.out.println("  fish after 30 web days: " + (int) fishStart + " -> " + (int) fishEnd
                + " eatenByBirds=" + (int) sim.ecology.fishEatenByBirds);
        check(sim.ecology.fishEatenByBirds > 0, "birds eat fish (0 taken in 30 days)");
        check(fishEnd < fishStart, "bird pressure really takes fish out of the sea");
        check(sim.ecology.webShifts > 0, "web modifiers move (0 shifts)");
    }

    private static void stagedRats() {
        System.out.println("=== staged: rats arrive, drain stores, can be trapped ===");
        Sim sim = fresh(20261127L);
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.MEAT, 20, Long.MAX_VALUE));
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 20, Long.MAX_VALUE));
        sim.ecology.forceRatArrival(sim, 12);
        check(sim.ecology.rats == 12, "rat arrival lands 12 rats");
        check(sim.ecology.ratArrivals == 1, "rat arrival counted");
        double storesBefore = sim.island.totalMeals(sim.elapsedMinutes);
        for (int i = 0; i < 30; i++) sim.ecology.tickDaily(sim);
        double storesAfter = sim.island.totalMeals(sim.elapsedMinutes);
        System.out.println("  rats=" + String.format("%.1f", sim.ecology.rats)
                + " ratMealsEaten=" + String.format("%.2f", sim.ecology.ratMealsEaten)
                + " ratsTrapped=" + sim.ecology.ratsTrapped
                + " stores=" + String.format("%.1f", storesBefore) + "->" + String.format("%.1f", storesAfter)
                + " drain/day=" + String.format("%.2f", sim.ecology.ratMealsEaten / 30.0));
        check(sim.ecology.ratMealsEaten > 0.5, "rats eat stored food (drain " + sim.ecology.ratMealsEaten + " in 30d)");
        check(sim.ecology.ratMealsEaten / 30.0 <= 2.0, "rat drain stays capped (<=2 meals/day)");
        // Trapping: 200 days of trying must catch some.
        for (int i = 0; i < 200; i++) sim.ecology.tickDaily(sim);
        System.out.println("  after 230d: rats=" + String.format("%.1f", sim.ecology.rats)
                + " ratsTrapped=" + sim.ecology.ratsTrapped
                + " ratMealsEaten=" + String.format("%.1f", sim.ecology.ratMealsEaten));
        check(sim.ecology.ratsTrapped > 0, "rats can be trapped (0 in 230 days)");
    }

    private static void stagedInvasive() {
        System.out.println("=== staged: invasive species spreads and competes ===");
        Sim sim = fresh(20261127L);
        double soilBefore = sim.soil.quality(Types.Place.JUNGLE);
        sim.ecology.forceInvasive(sim, "a thorny vine");
        check(sim.ecology.invasiveActive, "invasive arrival lands");
        check(sim.ecology.invasiveArrivals == 1, "invasive arrival counted");
        for (int i = 0; i < 100; i++) sim.ecology.tickDaily(sim);
        double soilAfter = sim.soil.quality(Types.Place.JUNGLE);
        System.out.println("  spread=" + String.format("%.0f", sim.ecology.invasiveSpread)
                + " jungleSoil=" + String.format("%.1f", soilBefore) + "->" + String.format("%.1f", soilAfter));
        check(sim.ecology.invasiveSpread > 50, "the invasive spreads (spread " + sim.ecology.invasiveSpread + " in 100d)");
        check(soilAfter < soilBefore - 5, "the invasive thins jungle soil (competition is real)");
    }

    private static void stagedPredator() {
        System.out.println("=== staged: predator hunts (dog, bird, shark) ===");
        String[] kinds = {"wild dog", "big bird", "shark"};
        boolean anyBite = false;
        for (String kind : kinds) {
            Sim sim = fresh(20261127L);
            double pigsBefore = sim.wildlifePopulations.total(Types.Wildlife.PIGS);
            sim.ecology.forcePredator(sim, kind);
            check(sim.ecology.predatorActive, "predator (" + kind + ") lands");
            for (int i = 0; i < 100; i++) sim.ecology.tickDaily(sim);
            boolean bitten = false;
            for (Person p : sim.people) {
                if (p.body.hasCondition(Types.ConditionType.BITE)) bitten = true;
            }
            if (bitten) anyBite = true;
            double pigsAfter = sim.wildlifePopulations.total(Types.Wildlife.PIGS);
            System.out.println("  " + kind + ": events=" + sim.ecology.predatorEvents
                    + " pigs=" + (int) pigsBefore + "->" + (int) pigsAfter
                    + " pigsTaken=" + sim.ecology.pigsTakenByPredators + " bitten=" + bitten);
            check(sim.ecology.predatorEvents > 0, "the " + kind + " hunts (0 events in 100 days)");
            check(!sim.ecology.predatorActive, "the " + kind + " moves on after a few days");
        }
        check(anyBite, "a predator rarely injures someone (no bite in 300 predator-days)");
    }

    private static void stagedBleaching() {
        System.out.println("=== staged: reef bleaching cuts fish ===");
        Sim sim = fresh(20261127L);
        double fishBefore = sim.wildlifePopulations.total(Types.Wildlife.FISH);
        sim.ecology.forceBleaching(sim);
        check(sim.ecology.bleachingActive, "bleaching starts");
        check(sim.ecology.reefBleachings == 1, "bleaching counted");
        // The modifier is recomputed in updateWeb, so one tick first.
        sim.ecology.tickDaily(sim);
        double modDuring = sim.ecology.webModifier(Types.Wildlife.FISH);
        for (int i = 0; i < 60; i++) sim.ecology.tickDaily(sim);
        double fishAfter = sim.wildlifePopulations.total(Types.Wildlife.FISH);
        System.out.println("  fish=" + (int) fishBefore + "->" + (int) fishAfter
                + " fishLostToBleach=" + (int) sim.ecology.fishLostToBleach
                + " fishModDuring=" + String.format("%.2f", modDuring));
        check(sim.ecology.fishLostToBleach > 0, "bleaching really takes fish (0 lost in 60d)");
        check(fishAfter < fishBefore, "fish stocks fall while the reef is bleached");
        // Run it out: the reef recovers and the modifier lifts again.
        for (int i = 0; i < 120 && sim.ecology.bleachingActive; i++) sim.ecology.tickDaily(sim);
        check(!sim.ecology.bleachingActive, "the reef recovers after its season");
        sim.ecology.tickDaily(sim);
        System.out.println("  fishModAfter=" + String.format("%.2f", sim.ecology.webModifier(Types.Wildlife.FISH)));
        check(sim.ecology.webModifier(Types.Wildlife.FISH) > modDuring,
                "the fish modifier recovers after the bleaching ends");
    }

    private static void stagedTurtles() {
        System.out.println("=== staged: turtle nesting — eggs now vs turtles later ===");
        // Fed camp protects the nests.
        Sim sim = fresh(20261127L);
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.MEAT, 50, Long.MAX_VALUE));
        sim.ecology.forceTurtleSeason(sim);
        int nests = sim.ecology.turtleNests;
        for (int i = 0; i < 30; i++) sim.ecology.tickDaily(sim);
        System.out.println("  fed camp: nests=" + nests + " protected=" + sim.ecology.turtleEggsProtected
                + " harvested=" + (int) sim.ecology.turtleEggsHarvested
                + " returns=" + sim.ecology.turtleReturns);
        check(sim.ecology.turtleEggsProtected > 0, "a fed camp protects turtle nests (0 in 30d)");
        check(sim.ecology.turtleReturns > 0, "protected nests pay back as more turtles next year");
        // Hungry camp harvests the eggs.
        Sim sim2 = fresh(20261128L);
        sim2.ecology.forceTurtleSeason(sim2);
        double mealsBefore = sim2.island.totalMeals(sim2.elapsedMinutes);
        for (int i = 0; i < 30; i++) sim2.ecology.tickDaily(sim2);
        System.out.println("  hungry camp: harvested=" + (int) sim2.ecology.turtleEggsHarvested
                + " meals " + String.format("%.1f", mealsBefore) + " + eggs in stores");
        check(sim2.ecology.turtleEggsHarvested > 0, "a hungry camp harvests turtle eggs (0 in 30d)");
        check(sim2.ecology.turtleSeasons == 1, "turtle season counted");
    }

    private static void stagedGuano() {
        System.out.println("=== staged: seabird guano fertilizes soil ===");
        Sim sim = fresh(20261127L);
        // A big bird colony: raise the bird structure.
        double[] birds = sim.wildlifePopulations.structure[Types.Wildlife.BIRDS.ordinal()];
        birds[0] = 50; birds[1] = 50; birds[2] = 20;
        double soilBefore = sim.soil.quality(Types.Place.BEACH);
        for (int i = 0; i < 60; i++) sim.ecology.tickDaily(sim);
        check(sim.ecology.guanoColonies > 0, "seabird colonies form while birds are plentiful");
        check(sim.ecology.guanoCompostGiven > 0, "guano is given as compost (" + sim.ecology.guanoCompostGiven + ")");
        // The boost is real: work the compost in and the soil beats a control.
        Sim control = fresh(20261127L);
        for (int i = 0; i < 10; i++) {
            sim.soil.tickDaily(sim);
            control.soil.tickDaily(control);
        }
        double soilAfter = sim.soil.quality(Types.Place.BEACH);
        double controlAfter = control.soil.quality(Types.Place.BEACH);
        System.out.println("  guanoCompost=" + String.format("%.1f", sim.ecology.guanoCompostGiven)
                + " beachSoil=" + String.format("%.1f", soilBefore) + "->" + String.format("%.1f", soilAfter)
                + " control=" + String.format("%.1f", controlAfter));
        check(soilAfter > controlAfter + 1, "guano really lifts beach soil vs a no-guano control");
    }

    private static void stagedWhale() {
        System.out.println("=== staged: beached whale — butchering yields meals ===");
        Sim sim = fresh(20261127L);
        sim.ecology.forceWhale(sim);
        double total = sim.ecology.whaleMealsTotal;
        check(sim.ecology.whalesBeached == 1, "whale beaching counted");
        int days = 0;
        while (sim.ecology.whaleActive && days < 40) {
            sim.ecology.tickDaily(sim);
            days++;
        }
        System.out.println("  whaleMealsTotal=" + (int) total + " butchered=" + (int) sim.ecology.whaleMealsButchered
                + " days=" + days + " bones=" + sim.ecology.whaleBonesMade);
        check(!sim.ecology.whaleActive, "the whale is butchered through in under 40 days");
        check(sim.ecology.whaleMealsButchered >= total - 0.01,
                "butchering yields the whole whale (" + sim.ecology.whaleMealsButchered + "/" + total + ")");
        check(sim.ecology.whaleBonesMade == 2, "whale bones become tools (2 expected)");
        int boneTools = 0;
        for (Tool t : sim.island.tools) {
            if (t.description != null && t.description.contains("whale bone")) boneTools++;
        }
        check(boneTools == 2, "two whale-bone tools stand in the camp (" + boneTools + ")");
    }

    private static void stagedWreckReef() {
        System.out.println("=== staged: wreck becoming a reef lifts fish ===");
        Sim sim = fresh(20261127L);
        double fishModBefore = sim.ecology.webModifier(Types.Wildlife.FISH);
        sim.ecology.wreckReefProgress = 90;
        sim.ecology.tickDaily(sim);
        double fishModAfter = sim.ecology.webModifier(Types.Wildlife.FISH);
        double eff = sim.ecology.effectiveTotal(sim, Types.Wildlife.FISH);
        double base = sim.wildlifePopulations.total(Types.Wildlife.FISH);
        System.out.println("  fishMod " + String.format("%.2f", fishModBefore) + "->" + String.format("%.2f", fishModAfter)
                + " effectiveFish=" + (int) eff + " baseFish=" + (int) base);
        check(fishModAfter > fishModBefore, "a grown wreck-reef lifts the fish modifier");
        check(eff > base, "effective fish near the wreck-reef sits above the base total");
        // Milestones log as the reef grows.
        Sim sim2 = fresh(20261128L);
        sim2.ecology.wreckReefProgress = 24;
        for (int i = 0; i < 30; i++) sim2.ecology.tickDaily(sim2);
        System.out.println("  reefGrowths=" + sim2.ecology.reefGrowths
                + " progress=" + String.format("%.1f", sim2.ecology.wreckReefProgress));
        check(sim2.ecology.reefGrowths >= 1, "the wreck-reef logs a growth milestone");
        check(sim2.ecology.wreckReefProgress > 24, "the wreck-reef grows over time");
    }

    private static void stagedRegrowth() {
        System.out.println("=== staged: cut forest regrows ===");
        Sim sim = fresh(20261127L);
        int cut = 0;
        for (Forest.Tree t : sim.forest.trees) {
            if (cut < 14) { t.alive = false; cut++; }
        }
        int treesBefore = sim.forest.treeCount();
        for (int i = 0; i < 200; i++) sim.ecology.tickDaily(sim);
        int treesAfter = sim.forest.treeCount();
        System.out.println("  trees " + treesBefore + "->" + treesAfter
                + " saplingsRegrown=" + sim.ecology.saplingsRegrown);
        check(sim.ecology.saplingsRegrown > 0, "saplings regrow where the forest was cut (0 in 200d)");
        check(treesAfter > treesBefore, "the forest regrows over time");
    }

    // ------------------------------------------------------------ live + balance

    private static void liveCountsAndBalance() {
        System.out.println("=== Live counts + balance (10 seeds x 365d, group ON) ===");
        long[] seeds = {20261127L, 7L, 42L, 99L, 1234L, 555L, 13L, 77L, 2024L, 31337L};
        int foundersTotal = 0, wipes = 0;
        int ratArrivals = 0, bleachings = 0, turtleSeasons = 0;
        int predatorEvents = 0, invasiveArrivals = 0, whales = 0;
        double ratDrain = 0, whaleMeals = 0, guano = 0;
        int saplings = 0, reefGrowths = 0, sleepViolTotal = 0;
        for (int s = 0; s < seeds.length; s++) {
            long seed = seeds[s];
            Sim sim = fresh(seed);
            sim.advance(365 * Sim.DAY_MINUTES);
            int founders = foundersAlive(sim);
            foundersTotal += founders;
            if (founders == 0) wipes++;
            ratArrivals += sim.ecology.ratArrivals;
            bleachings += sim.ecology.reefBleachings;
            turtleSeasons += sim.ecology.turtleSeasons;
            predatorEvents += sim.ecology.predatorEvents;
            invasiveArrivals += sim.ecology.invasiveArrivals;
            whales += sim.ecology.whalesBeached;
            ratDrain += sim.ecology.ratMealsEaten;
            whaleMeals += sim.ecology.whaleMealsButchered;
            guano += sim.ecology.guanoCompostGiven;
            saplings += sim.ecology.saplingsRegrown;
            reefGrowths += sim.ecology.reefGrowths;
            sleepViolTotal += sim.sleepViolations;
            // Sleep violations are reported, not asserted, here: the
            // tree baseline on these seeds is nonzero with the group
            // OFF too (control run: 26 over 9 seeds), and the release
            // gate is ProbeSleepCoherence's own seed set, asserted in
            // sleepCoherence() below with the group ON.
            if (s < 3) {
                System.out.println("  seed " + seed + ": founders=" + founders + "/" + sim.people.size()
                        + " rats=" + sim.ecology.ratArrivals + " bleach=" + sim.ecology.reefBleachings
                        + " turtles=" + sim.ecology.turtleSeasons + " pred=" + sim.ecology.predatorEvents
                        + " invas=" + sim.ecology.invasiveArrivals + " whales=" + sim.ecology.whalesBeached
                        + " guano=" + String.format("%.0f", sim.ecology.guanoCompostGiven)
                        + " saplings=" + sim.ecology.saplingsRegrown
                        + " ratDrain=" + String.format("%.1f", sim.ecology.ratMealsEaten)
                        + " sleepViol=" + sim.sleepViolations);
            } else {
                System.out.println("  seed " + seed + ": founders=" + founders + "/" + sim.people.size()
                        + " rats=" + sim.ecology.ratArrivals + " bleach=" + sim.ecology.reefBleachings
                        + " turtles=" + sim.ecology.turtleSeasons + " pred=" + sim.ecology.predatorEvents
                        + " invas=" + sim.ecology.invasiveArrivals + " whales=" + sim.ecology.whalesBeached
                        + " ratDrain=" + String.format("%.1f", sim.ecology.ratMealsEaten)
                        + " sleepViol=" + sim.sleepViolations);
            }
        }
        double meanFounders = foundersTotal / (double) seeds.length;
        System.out.println("  365d founders mean=" + String.format("%.2f", meanFounders)
                + " (band 5-8), wipes=" + wipes);
        System.out.println("  totals: ratArrivals=" + ratArrivals + " bleachings=" + bleachings
                + " turtleSeasons=" + turtleSeasons + " predatorEvents=" + predatorEvents
                + " invasiveArrivals=" + invasiveArrivals + " whales=" + whales
                + " ratDrain=" + String.format("%.1f", ratDrain) + " (mean "
                + String.format("%.2f", ratDrain / seeds.length) + "/seed/yr)"
                + " whaleMeals=" + String.format("%.0f", whaleMeals)
                + " guano=" + String.format("%.0f", guano) + " saplings=" + saplings
                + " reefGrowths=" + reefGrowths + " sleepViolTotal=" + sleepViolTotal);
        check(meanFounders >= 5 && meanFounders <= 8,
                "365d founders mean stays in band (5-8), got " + String.format("%.2f", meanFounders));
        check(wipes <= 1, "no more than 1 wipe in 10 seeds, got " + wipes);
        check(ratArrivals >= 1, "rats arrive in live play (0 in 3 seeds x 365d)");
        check(bleachings >= 1, "reef bleaching fires in live play (0 in 3 seeds x 365d)");
        check(turtleSeasons >= 1, "turtle season fires in live play (0 in 3 seeds x 365d)");
    }

    // ------------------------------------------------------------ sleep

    /** Sleep coherence with the group ON, on ProbeSleepCoherence's own
     *  seed set (5 x 30d + 1 x 365d): the generation-time counter must
     *  be 0. The group's tick runs at 09:00 and every attributed line
     *  names someone awake, so its own lines cannot violate; this
     *  proves the group does not tip the tree's sleep coherence over
     *  on the release gate's seeds. */
    private static void sleepCoherence() {
        System.out.println("=== Sleep coherence, group ON (ProbeSleepCoherence seed set) ===");
        long[] seeds30 = {20261127L, 20261128L, 20261129L, 20261130L, 20261131L};
        for (long seed : seeds30) {
            Sim sim = fresh(seed);
            sim.advance(30 * Sim.DAY_MINUTES);
            System.out.println("  seed " + seed + " x 30d: sleepViolations=" + sim.sleepViolations);
            check(sim.sleepViolations == 0, "seed " + seed + " x 30d: sleep violations (got " + sim.sleepViolations + ")");
            for (String s : sim.sleepViolationSamples) System.out.println("    VIOL " + s);
        }
        Sim year = fresh(20261127L);
        year.advance(365 * Sim.DAY_MINUTES);
        System.out.println("  seed 20261127 x 365d: sleepViolations=" + year.sleepViolations);
        check(year.sleepViolations == 0, "seed 20261127 x 365d: sleep violations (got " + year.sleepViolations + ")");
        for (String s : year.sleepViolationSamples) System.out.println("    VIOL " + s);
    }

    // ------------------------------------------------------------ persistence

    private static void saveLoadAndDeterminism() {
        System.out.println("=== Save/load + determinism ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        String json = sim.toJson();
        Sim reloaded = Sim.fromJson(json);
        check(reloaded.ecology.ratArrivals == sim.ecology.ratArrivals, "rat arrivals survive save/load");
        check(reloaded.ecology.reefBleachings == sim.ecology.reefBleachings, "bleachings survive save/load");
        check(reloaded.ecology.turtleSeasons == sim.ecology.turtleSeasons, "turtle seasons survive save/load");
        check(reloaded.ecology.wreckReefProgress == sim.ecology.wreckReefProgress, "wreck-reef progress survives save/load");
        check(reloaded.ecology.rats == sim.ecology.rats, "rat population survives save/load");
        check(reloaded.ecology.webModifier(Types.Wildlife.FISH) == sim.ecology.webModifier(Types.Wildlife.FISH),
                "web modifiers survive save/load");
        // The reloaded world keeps advancing identically (RNG state kept).
        reloaded.advance(Sim.DAY_MINUTES);
        Sim sim2 = fresh(20261127L);
        sim2.advance(30 * Sim.DAY_MINUTES);
        sim2.advance(Sim.DAY_MINUTES);
        check(reloaded.toJson().equals(sim2.toJson()), "save/load keeps the world identical a day on");
        // A v1.7.6 save (no ecology key, no ecologyRngState) loads with
        // tolerant defaults and advances with the group unstarted.
        Map<String, Object> old = Json.parseObject(json);
        old.remove("ecology");
        old.remove("ecologyRngState");
        Sim oldLoaded = Sim.fromJsonMap(old);
        check(oldLoaded.ecology.ratArrivals == 0 && oldLoaded.ecology.reefBleachings == 0
                && oldLoaded.ecology.turtleSeasons == 0 && oldLoaded.ecology.rats == 0
                && oldLoaded.ecology.wreckReefProgress == 0,
                "a v1.7.6 save loads with ecology unstarted");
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
        System.out.println("=== Uniqueness spot check (1 seed x 30d + ecology lines over 365d) ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        Set<String> seen = new HashSet<>();
        int dups = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text == null) continue;
            if (!seen.add(e.text)) dups++;
        }
        System.out.println("  30d log entries=" + sim.log.size() + " exact-duplicate texts=" + dups);
        check(dups == 0, "no exact-duplicate log text in 30 days (got " + dups + ")");
        // Ecology surfaces over a full year: every ecology line must be unique.
        Sim year = fresh(20261127L);
        year.advance(365 * Sim.DAY_MINUTES);
        Set<String> ecoSeen = new HashSet<>();
        int ecoLines = 0, ecoDups = 0;
        for (EventLog.Entry e : year.log.entries()) {
            if (e.text == null) continue;
            String t = e.text.toLowerCase();
            if (t.contains("rat") || t.contains("whale") || t.contains("turtle")
                    || t.contains("reef") || t.contains("guano") || t.contains("invasive")
                    || t.contains("predator") || t.contains("shark") || t.contains("wild dog")
                    || t.contains("big bird") || t.contains("sapling") || t.contains("wreck")) {
                ecoLines++;
                if (!ecoSeen.add(e.text)) ecoDups++;
            }
        }
        System.out.println("  365d ecology lines in live log=" + ecoLines + " exact-duplicate texts=" + ecoDups);
        check(ecoDups == 0, "no exact-duplicate ecology text in a year (got " + ecoDups + ")");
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

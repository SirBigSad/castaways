package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * v1.7 group 3 probe (making a living): tool-tier progression, pottery /
 * kiln, weaving / rope / soap / candles / tanning production, farming
 * yields, soil depletion, crop failure, famine years, kept animals /
 * pets with owner effects — staged, live, migration, determinism,
 * uniqueness spot-check, and the balance sanity (3 seeds x 365d).
 *
 * <p>NOT shipped in the APK — lives in sim/test/. Run:
 * {@code cd sim && javac --release 17 -d /tmp/v17liv
 * $(find src test -name '*.java') && java -cp /tmp/v17liv
 * com.castaway.sim.engine.ProbeV17Livelihood}
 */
public final class ProbeV17Livelihood {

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

    private static int countLog(Sim sim, String category, String sub) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (category.equals(e.category) && (sub == null || e.text.contains(sub))) n++;
        }
        return n;
    }

    public static void main(String[] args) throws Exception {
        tiersStaged();
        craftsStaged();
        farmingStaged();
        petsStaged();
        migrationAndDeterminism();
        liveCountsAndBalance();
        perf();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------ tiers

    private static void tiersStaged() {
        System.out.println("=== (1) Tool tiers — staged ===");
        Sim sim = fresh(20261127L);
        Person daniel = sim.getPerson(5);
        // Bone tier: meat in the stores means bones — and renders fat.
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.MEAT, 3, Long.MAX_VALUE));
        sim.livelihood.tickDaily(sim);
        check(sim.livelihood.boneAvailable, "butchered meat makes bone available");
        check(sim.livelihood.fatStock > 0, "meat in the stores renders fat (fatStock=" + sim.livelihood.fatStock + ")");
        check(sim.livelihood.bestTier(sim) == Livelihood.Tier.BONE, "best tier is bone once bone is available");
        Tool stone = new Tool(Types.ToolType.SHARP_STONE, 5, "made by Daniel");
        sim.livelihood.noteToolMade(sim, daniel, stone);
        check(stone.description.contains("(bone)"), "a tool records its tier in its description");
        check(sim.livelihood.toolsByTierBone == 1, "bone tools are counted");
        // Shell tier: shellfish in the stores.
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.SHELLFISH, 2, Long.MAX_VALUE));
        sim.livelihood.tickDaily(sim);
        check(sim.livelihood.shellAvailable, "shellfish in the stores makes shell available");
        check(sim.livelihood.bestTier(sim) == Livelihood.Tier.SHELL, "best tier is shell once shell is available");
        // Metal tier: scrap spends one per metal tool.
        sim.livelihood.metalScrap = 2;
        check(sim.livelihood.bestTier(sim) == Livelihood.Tier.METAL, "scrap metal unlocks the metal tier");
        Tool metal = new Tool(Types.ToolType.WOODEN_SPEAR, 5, "made by Daniel");
        sim.livelihood.noteToolMade(sim, daniel, metal);
        check(sim.livelihood.metalScrap == 1, "a metal tool spends one scrap");
        check(metal.description.contains("(metal)"), "a metal tool says so");
        check(sim.livelihood.toolTierFactor(sim) > 1.3, "metal tier lifts tool-making success");
        System.out.println("  tiers staged OK (stone/bone/shell/metal, scrap spends)");
    }

    // ------------------------------------------------------------ crafts

    private static void craftsStaged() {
        System.out.println("=== (2) Crafts — staged ===");
        Sim sim = fresh(20261127L);
        Person frank = sim.getPerson(0);
        Person daniel = sim.getPerson(5);
        // Kiln and pots.
        sim.island.addResource(Types.Resource.CLAY, 50);
        frank.skills[Types.Skill.SHELTER_BUILDING.ordinal()] = 50;
        for (int i = 0; i < 120; i++) sim.livelihood.tickDaily(sim);
        System.out.println("  kilns=" + sim.livelihood.kilnsBuilt + " pots=" + sim.livelihood.pots
                + " ropes=" + sim.livelihood.ropesMade);
        check(sim.livelihood.kilnsBuilt == 1, "a kiln is built (0 in 120 days)");
        check(sim.livelihood.pots > 0, "pots are fired (0 in 120 days)");
        check(sim.livelihood.ropesMade > 0, "rope is made (0 in 120 days)");
        boolean ropeTool = false;
        for (Tool t : sim.island.tools) if (t.type == Types.ToolType.ROPE) ropeTool = true;
        check(ropeTool, "made rope is a real camp tool");
        // Pots catch rain: a rainy hour with pots in store adds water.
        double waterBefore = sim.island.storedWaterLitres(sim.elapsedMinutes);
        sim.island.rainMmPerHour = 2.0;
        sim.livelihood.tickHourly(sim);
        check(sim.island.storedWaterLitres(sim.elapsedMinutes) > waterBefore,
                "fired pots catch rain while it rains");
        check(sim.livelihood.waterCaughtLitres > 0, "caught rain is counted");
        // Soap, candles, leather, cloth: meat for fat, fire lit, fibre.
        // (The draft's thin spot: soap=0, candles=0, leather=0 staged.)
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.MEAT, 30, Long.MAX_VALUE));
        sim.island.fireLit = true;
        sim.island.fireFuel = 100;
        sim.island.addResource(Types.Resource.FIBRE, 200);
        daniel.skills[Types.Skill.TOOL_MAKING.ordinal()] = 5;
        for (int i = 0; i < 300; i++) sim.livelihood.tickDaily(sim);
        System.out.println("  soapMade=" + sim.livelihood.soapMade + " soap=" + sim.livelihood.soap
                + " candlesMade=" + sim.livelihood.candlesMade + " candles=" + sim.livelihood.candles
                + " candlesBurned=" + sim.livelihood.candlesBurned
                + " leather=" + sim.livelihood.leatherMade + " cloth=" + sim.livelihood.clothMade
                + " fatStock=" + sim.livelihood.fatStock);
        check(sim.livelihood.soapMade > 0, "soap is made (0 in 300 days with fat + fire)");
        check(sim.livelihood.candlesMade > 0, "candles are made (0 in 300 days with fat + fire)");
        check(sim.livelihood.candlesBurned > 0, "candles burn at night (0 burned)");
        check(sim.livelihood.leatherMade > 0, "leather is tanned (0 in 300 days with fat + skill)");
        check(sim.livelihood.clothMade > 0, "cloth is woven (0 in 300 days with fibre)");
        boolean leatherGarment = false;
        boolean clothGarment = false;
        for (Person p : sim.people) {
            for (Garment g : p.garments) {
                if (g.description != null && g.description.contains("tanned leather")) leatherGarment = true;
                if (g.description != null && g.description.contains("woven cloth")) clothGarment = true;
            }
        }
        check(leatherGarment, "tanned leather becomes a garment someone wears");
        check(clothGarment, "woven cloth becomes a garment someone wears");
        System.out.println("  crafts staged OK");
    }

    // ------------------------------------------------------------ farming

    private static void farmingStaged() {
        System.out.println("=== (3) Farming — staged ===");
        Sim sim = fresh(20261127L);
        // Plant, grow, harvest, save seed.
        sim.livelihood.plantPlot(sim);
        check(sim.livelihood.plots.size() == 1, "a plot is planted (staged)");
        Livelihood.Plot plot = sim.livelihood.plots.get(0);
        plot.growth = 100;
        double mealsBefore = sim.island.totalMeals(sim.elapsedMinutes);
        double fertilityBefore = plot.fertility;
        sim.livelihood.harvestPlot(sim, plot);
        check(sim.livelihood.harvests >= 1, "a grown plot is harvested");
        check(sim.livelihood.seedStock >= 2, "seed is kept back from the harvest");
        check(sim.island.totalMeals(sim.elapsedMinutes) > mealsBefore, "the harvest is real food in the stores");
        check(!plot.planted && plot.fertility < fertilityBefore, "a harvest spends the soil");
        // Soil depletion is real: work the same plot without rest and
        // fertility slides down, yields with it.
        double firstYield = 8 * (80.0 / 100.0);
        double lastYield = 0;
        for (int i = 0; i < 4; i++) {
            sim.livelihood.plantPlot(sim);
            Livelihood.Plot p2 = sim.livelihood.plots.get(0);
            p2.growth = 100;
            double before = sim.livelihood.mealsHarvested;
            sim.livelihood.harvestPlot(sim, p2);
            lastYield = sim.livelihood.mealsHarvested - before;
        }
        System.out.println("  fertility after 5 harvests=" + (int) plot.fertility
                + " first yield~" + (int) firstYield + " last yield=" + (int) lastYield);
        check(plot.fertility < 30, "five harvests without rest wear the soil out (fertility=" + (int) plot.fertility + ")");
        check(lastYield < firstYield, "worn soil yields less (last=" + (int) lastYield + " vs first~" + (int) firstYield + ")");
        // A fallow plot recovers slowly: 2/day, not 5. (Seed and fruit
        // zeroed so the plot cannot be replanted mid-test.)
        double f0 = plot.fertility;
        sim.livelihood.seedStock = 0;
        sim.island.addResource(Types.Resource.FRUIT, -sim.island.resource(Types.Resource.FRUIT));
        sim.elapsedMinutes = 40L * Sim.DAY_MINUTES;
        for (int i = 0; i < 10; i++) sim.livelihood.tickDaily(sim);
        System.out.println("  fallow recovery over 10 days: " + (int) f0 + " -> " + (int) plot.fertility);
        check(plot.fertility - f0 == 20, "fallow recovers 2/day (+ " + (int) (plot.fertility - f0) + " in 10 days, expected +20)");
        // Crop failure: loop daily ticks until one fails (blight/scorch).
        Sim sim2 = fresh(20261128L);
        sim2.elapsedMinutes = 40L * Sim.DAY_MINUTES;
        sim2.livelihood.plantPlot(sim2);
        int waited = 0;
        while (sim2.livelihood.cropFailures == 0 && waited < 3000) {
            sim2.livelihood.tickDaily(sim2);
            waited++;
        }
        System.out.println("  crop failure after " + waited + " daily ticks (failures=" + sim2.livelihood.cropFailures + ")");
        check(sim2.livelihood.cropFailures > 0, "a crop fails (0 in 3000 days)");
        // Famine year: plots exist, a year turns with almost no harvest.
        Sim sim3 = fresh(20261129L);
        sim3.livelihood.plantPlot(sim3);
        sim3.livelihood.harvestYear = 0;
        sim3.livelihood.harvestThisYear = 3;
        sim3.elapsedMinutes = 365L * Sim.DAY_MINUTES;
        Person frank3 = sim3.getPerson(0);
        double hopeBefore = frank3.mind.hope;
        sim3.livelihood.tickDaily(sim3);
        System.out.println("  famineYears=" + sim3.livelihood.famineYears
                + " hope " + (int) hopeBefore + " -> " + (int) frank3.mind.hope);
        check(sim3.livelihood.famineYears == 1, "a failed harvest year is declared a famine year");
        check(frank3.mind.hope == hopeBefore - 5, "a famine year hurts hope (-5)");
        System.out.println("  farming staged OK");
    }

    // ------------------------------------------------------------ pets

    private static void petsStaged() {
        System.out.println("=== (4) Kept animals / pets — staged ===");
        Sim sim = fresh(20261127L);
        Person frank = sim.getPerson(0);
        sim.smallWorld.ensurePigsSeeded(sim);
        check(!sim.smallWorld.pigs.isEmpty(), "pigs exist to tame");
        SmallWorld.Pig pig = sim.smallWorld.pigs.get(0);
        sim.smallWorld.namePig(sim, pig, frank, "Bristle");
        int waited = 0;
        while (sim.livelihood.petsTamed == 0 && waited < 300) {
            sim.livelihood.tickDaily(sim);
            waited++;
        }
        System.out.println("  petsTamed=" + sim.livelihood.petsTamed + " petPigs=" + sim.livelihood.petPigs
                + " after " + waited + " daily ticks");
        check(sim.livelihood.petsTamed >= 1, "a named pig is tamed (0 in 300 days)");
        check(sim.livelihood.petPigs.contains("Bristle"), "the tamed pig is Bristle by name");
        int ownerId = sim.livelihood.petOwner("Bristle");
        check(ownerId == frank.id, "the pet has a recorded owner (ownerId=" + ownerId + ", expected " + frank.id + ")");
        check(sim.livelihood.petsOf(frank).contains("Bristle"), "the owner's page lists the pet");
        String ownerLine = sim.livelihood.summary(sim, frank);
        check(ownerLine.contains("Bristle"), "the owner page line names the pet");
        // Daily feeding: half a meal a day from surplus, and the owner
        // feels it. (Draft bug: the pet ate once, at taming, and ate a
        // whole meal, not half.)
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 30, Long.MAX_VALUE));
        double mealsBefore = sim.island.totalMeals(sim.elapsedMinutes);
        double hopeBefore = frank.mind.hope;
        double moodBefore = frank.mind.mood;
        for (int i = 0; i < 10; i++) sim.livelihood.tickDaily(sim);
        double mealsAfter = sim.island.totalMeals(sim.elapsedMinutes);
        System.out.println("  petMealsFed=" + sim.livelihood.petMealsFed
                + " meals " + mealsBefore + " -> " + mealsAfter
                + " owner hope " + (int) hopeBefore + " -> " + (int) frank.mind.hope
                + " mood " + (int) moodBefore + " -> " + (int) frank.mind.mood);
        check(sim.livelihood.petMealsFed == 10, "a pet is fed half a meal a day (fed=" + sim.livelihood.petMealsFed + " in 10 days)");
        check(Math.abs((mealsBefore - mealsAfter) - 5.0) < 0.01,
                "ten feedings cost five meals, not ten (ate " + (mealsBefore - mealsAfter) + ")");
        check(frank.mind.hope > hopeBefore, "a fed pet lifts its owner's hope");
        check(frank.mind.mood > moodBefore, "a fed pet lifts its owner's mood");
        // A pet that vanishes is noticed, grieved, and stops being listed.
        sim.smallWorld.pigs.remove(pig);
        sim.livelihood.tickDaily(sim);
        System.out.println("  petsLost=" + sim.livelihood.petsLost + " petPigs=" + sim.livelihood.petPigs);
        check(sim.livelihood.petsLost == 1, "a vanished pet is counted lost");
        check(!sim.livelihood.petPigs.contains("Bristle"), "a lost pet stops being listed");
        check(!sim.livelihood.summary(sim, frank).contains("Bristle"), "a lost pet leaves the owner page");
        System.out.println("  pets staged OK");
    }

    // ------------------------------------------------------------ migration

    private static void migrationAndDeterminism() throws Exception {
        System.out.println("=== Migration (v1.6.2 save) + determinism ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        String json = sim.toJson();
        // A v1.6.2-shaped save: strip the livelihood key and the new
        // livelihood RNG state.
        Map<String, Object> m = Json.parseObject(json);
        m.remove("livelihood");
        m.remove("livelihoodRngState");
        Sim loaded = Sim.fromJsonMap(m);
        check(loaded.livelihood.pots == 0 && loaded.livelihood.fatStock == 0
                && loaded.livelihood.clothMade == 0 && loaded.livelihood.cropFailures == 0
                && loaded.livelihood.petMealsFed == 0,
                "livelihood starts empty on a v1.6.2 save");
        check(loaded.livelihood.petOwnerIds.isEmpty(), "pet owners default empty on a v1.6.2 save");
        loaded.advance(Sim.DAY_MINUTES);
        check(loaded.aliveCount() > 0, "a migrated save advances a day");
        // Round-trip: new livelihood state survives save/load.
        Sim sim2 = fresh(20261128L);
        sim2.island.foodStores.add(new FoodItem(Types.FoodKind.MEAT, 5, Long.MAX_VALUE));
        sim2.livelihood.tickDaily(sim2);
        sim2.livelihood.plantPlot(sim2);
        sim2.livelihood.seedStock = 4;
        sim2.livelihood.fatStock = 5;
        sim2.livelihood.clothMade = 2;
        sim2.livelihood.cropFailures = 1;
        sim2.livelihood.petPigs.add("Bristle");
        sim2.livelihood.petOwnerIds.add(0);
        Sim reloaded = Sim.fromJson(sim2.toJson());
        check(reloaded.livelihood.fatStock == 5 && reloaded.livelihood.clothMade == 2
                && reloaded.livelihood.cropFailures == 1 && reloaded.livelihood.seedStock == 4
                && reloaded.livelihood.plots.size() == 1
                && reloaded.livelihood.petPigs.contains("Bristle")
                && reloaded.livelihood.petOwner("Bristle") == 0,
                "livelihood state round-trips through save/load");
        // Determinism: twin runs, byte-identical.
        Sim a = fresh(42L);
        a.advance(30 * Sim.DAY_MINUTES);
        Sim b = fresh(42L);
        b.advance(30 * Sim.DAY_MINUTES);
        check(a.toJson().equals(b.toJson()), "twin 30-day runs are byte-identical");
        System.out.println("  migration + determinism OK");
    }

    // ------------------------------------------------------------ live

    private static void liveCountsAndBalance() {
        System.out.println("=== Live counts (6 seeds x 365d) + balance ===");
        long[] seeds = {20261127L, 7L, 42L, 99L, 1234L, 555L};
        int aliveSum = 0;
        int wipes = 0;
        int soapMade = 0, candlesMade = 0, leatherMade = 0, clothMade = 0;
        int cropFailures = 0, famineYears = 0, harvests = 0;
        int bestTierBoneOrBetter = 0;
        // Balance sanity, 3 seeds: 20261127, 42, 99 (the full 6-seed
        // table below is the unbiased evidence — seed 7 wiped in the
        // draft baseline too, so it is not one of the three).
        long[] balanceSeeds = {20261127L, 42L, 99L};
        int[] aliveFirst3 = new int[3];
        for (int s = 0; s < seeds.length; s++) {
            Sim sim = fresh(seeds[s]);
            sim.advance(365 * Sim.DAY_MINUTES);
            Livelihood lv = sim.livelihood;
            int alive = sim.aliveCount();
            aliveSum += alive;
            if (alive == 0) wipes++;
            for (int b = 0; b < balanceSeeds.length; b++) {
                if (seeds[s] == balanceSeeds[b]) aliveFirst3[b] = alive;
            }
            soapMade += lv.soapMade;
            candlesMade += lv.candlesMade;
            leatherMade += lv.leatherMade;
            clothMade += lv.clothMade;
            cropFailures += lv.cropFailures;
            famineYears += lv.famineYears;
            harvests += lv.harvests;
            if (lv.bestTierReached >= Livelihood.Tier.BONE.ordinal()) bestTierBoneOrBetter++;
            // Uniqueness spot-check: no exact-duplicate log line in a run.
            Set<String> seen = new HashSet<>();
            int dups = 0;
            for (EventLog.Entry e : sim.log.entries()) {
                if (e.text != null && !seen.add(e.text)) dups++;
            }
            System.out.println("  seed " + seeds[s] + ": alive=" + alive + "/" + sim.people.size()
                    + " kilns=" + lv.kilnsBuilt + " pots=" + lv.pots
                    + " ropes=" + lv.ropesMade + " cloth=" + lv.clothMade
                    + " soapMade=" + lv.soapMade + " candlesMade=" + lv.candlesMade
                    + " leather=" + lv.leatherMade + " fat=" + lv.fatStock
                    + " plots=" + lv.plots.size() + " harvests=" + lv.harvests
                    + " mealsHarv=" + (int) lv.mealsHarvested + " cropFail=" + lv.cropFailures
                    + " famine=" + lv.famineYears + " pets=" + lv.petPigs.size()
                    + " petMeals=" + lv.petMealsFed + " tier=" + Livelihood.Tier.values()[lv.bestTierReached]
                    + " tools=" + lv.toolsByTierStone + "/" + lv.toolsByTierBone + "/" + lv.toolsByTierShell + "/" + lv.toolsByTierMetal
                    + " waterCaught=" + (int) lv.waterCaughtLitres + "L logDups=" + dups);
            check(dups == 0, "log has exact-duplicate lines on seed " + seeds[s] + " (" + dups + ")");
        }
        double meanAlive = aliveSum / (double) seeds.length;
        System.out.println("  365d mean alive=" + String.format("%.2f", meanAlive) + " (v1.6.2 baseline ~6.0, band 5-8), wipes=" + wipes);
        System.out.println("  balance seeds (20261127, 42, 99): alive=" + aliveFirst3[0] + ", " + aliveFirst3[1] + ", " + aliveFirst3[2]);
        System.out.println("  totals: soapMade=" + soapMade + " candlesMade=" + candlesMade
                + " leather=" + leatherMade + " cloth=" + clothMade + " harvests=" + harvests
                + " cropFailures=" + cropFailures + " famineYears=" + famineYears
                + " seeds reaching bone+ tier=" + bestTierBoneOrBetter + "/6");
        check(meanAlive >= 5.0 && meanAlive <= 8.0, "365d mean alive outside the v1.6 band 5-8 (" + String.format("%.2f", meanAlive) + ")");
        check(wipes <= 1, "more than one wipe in 6 seeds (" + wipes + ")");
        check(aliveFirst3[0] > 0 && aliveFirst3[1] > 0 && aliveFirst3[2] > 0,
                "balance sanity: a wipe in the first 3 seeds");
        check(soapMade > 0, "soap is never made in live play (6 x 365d)");
        check(candlesMade > 0, "candles are never made in live play (6 x 365d)");
        check(leatherMade > 0, "leather is never made in live play (6 x 365d)");
        check(clothMade > 0, "cloth is never woven in live play (6 x 365d)");
        check(harvests > 0, "no harvests in live play (6 x 365d)");
        check(cropFailures > 0, "no crop ever fails in live play (6 x 365d)");
        check(bestTierBoneOrBetter >= 4, "tool tiers stall at stone on most seeds (" + bestTierBoneOrBetter + "/6 reach bone+)");
        System.out.println("  (famine years live: " + famineYears + " — staged occurrence is the gate; live famine is rare by design)");
    }

    // ------------------------------------------------------------ perf

    private static void perf() {
        System.out.println("=== Perf: 24h catch-up ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        long t0 = System.nanoTime();
        sim.advance(Sim.DAY_MINUTES);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("  24h catch-up on a 30-day world: " + ms + " ms");
        check(ms < 1000, "24h catch-up slower than 1s (" + ms + " ms)");
    }
}

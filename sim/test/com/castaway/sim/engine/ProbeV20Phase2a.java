package com.castaway.sim.engine;

import java.util.List;
import java.util.Map;

/**
 * v2.0 Phase 2a gate probe: Valley farming + new stocks.
 *
 * <p>Staged: compile once against the NEW tree, then run against the OLD
 * tree classes (must FAIL) and the NEW tree classes (must PASS). Each
 * section is wrapped so a missing enum constant / method on the old tree
 * is recorded as a FAIL, not a crash that hides the other sections.
 *
 * <p>Run: {@code java -cp <classes> com.castaway.sim.engine.ProbeV20Phase2a}
 */
public final class ProbeV20Phase2a {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 00:00 UTC
    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        } else {
            System.out.println("ok: " + msg);
        }
    }

    public static void main(String[] args) throws Exception {
        Sim fresh = Sim.create(20261127L, START_EPOCH);

        // --- 1. Enum shape -------------------------------------------------
        try {
            check(Types.Wildlife.values().length == 10,
                    "Wildlife.values().length == 10 (got " + Types.Wildlife.values().length + ")");
            check(Types.Wildlife.BIRDS.ordinal() == 0 && Types.Wildlife.CRABS.ordinal() == 1
                            && Types.Wildlife.FISH.ordinal() == 2 && Types.Wildlife.PIGS.ordinal() == 3
                            && Types.Wildlife.SNAKES.ordinal() == 4 && Types.Wildlife.INSECTS.ordinal() == 5,
                    "original 6 Wildlife ordinals unchanged");
            check(Types.Wildlife.REEF_FISH.ordinal() == 6 && Types.Wildlife.MUDFISH.ordinal() == 7
                            && Types.Wildlife.MANGROVE_CRAB.ordinal() == 8 && Types.Wildlife.FRUIT_BAT.ordinal() == 9,
                    "new 4 appended in order REEF_FISH..FRUIT_BAT");
            check(Forest.Species.values().length == 5,
                    "Forest.Species.values().length == 5 (got " + Forest.Species.values().length + ")");
            check(Forest.Species.COCONUT.ordinal() == 0 && Forest.Species.BREADFRUIT.ordinal() == 1
                            && Forest.Species.MANGO.ordinal() == 2
                            && Forest.Species.BANANA.ordinal() == 3 && Forest.Species.CHESTNUT.ordinal() == 4,
                    "original 3 Species ordinals unchanged, BANANA/CHESTNUT appended");
            check(Types.Activity.TEND_FARM != null, "Activity.TEND_FARM exists");
            check(Types.isNonEssential(Types.Activity.TEND_FARM),
                    "TEND_FARM is non-essential (a dying person drops it)");
            check(Sim.VERSION == 3, "Sim.VERSION stays 3 (got " + Sim.VERSION + ")");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: enum shape threw " + t);
        }

        // --- 2. Valley plots: terrace quality, harvest season, tending ----
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            // Staged clock: "tended 4 days ago" needs a positive minute
            // (elapsedMinutes starts at 0, so day offsets go negative).
            s.elapsedMinutes = 10 * Sim.DAY_MINUTES;
            s.island.discovered[Types.Place.VALLEY.ordinal()] = true;
            s.livelihood.seedStock = 1;
            check(Livelihood.terraceQuality(1) == 91.0,
                    "terraceQuality(1) == 91 (85 + 6, got " + Livelihood.terraceQuality(1) + ")");
            check(Livelihood.terraceQuality(4) == 76.0,
                    "terraceQuality(4) == 76 (85 - 9, got " + Livelihood.terraceQuality(4) + ")");
            s.livelihood.plantPlot(s);
            check(s.livelihood.plots.size() == 1, "one plot planted");
            Livelihood.Plot plot = s.livelihood.plots.get(0);
            check(plot.quality >= 75 && plot.quality <= 95,
                    "terrace quality in 75..95 (got " + plot.quality + ")");
            check(plot.quality == Livelihood.terraceQuality(plot.id),
                    "plot quality derives from Soil + id (" + plot.quality + ")");
            check(plot.plantSeason == Seasons.seasonIndex(s),
                    "plantSeason is the current season (" + plot.plantSeason + ")");
            check(plot.crop != null && (plot.crop.equals("yam") || plot.crop.equals("taro")
                            || plot.crop.equals("fruit")),
                    "crop is yam/taro/fruit (got " + plot.crop + ")");
            // Tending: staged entry.
            Person tender = s.alivePeople().get(0);
            double growthBefore = plot.growth;
            s.livelihood.tendPlot(s, tender, plot);
            check(plot.tendedDays == 1 && plot.lastTendedMinute == s.elapsedMinutes,
                    "tendPlot records the session");
            check(plot.growth == growthBefore + 8,
                    "tendPlot grows the crop +8 (" + growthBefore + " -> " + plot.growth + ")");
            check(!Livelihood.needsTending(s), "no plot needs tending right after a session");
            // Failure chance: tended halves, long-untended doubles. The
            // reference plot must be neither (tended 4 days ago), since a
            // never-tended plot is itself long-untended and runs at 2x.
            double tendedChance = Livelihood.cropFailureChance(s, plot);
            Livelihood.Plot fresh2 = new Livelihood.Plot();
            fresh2.id = 2;
            fresh2.planted = true;
            fresh2.lastTendedMinute = s.elapsedMinutes - 4 * Sim.DAY_MINUTES;
            double baseChance = Livelihood.cropFailureChance(s, fresh2);
            check(tendedChance == baseChance * 0.5,
                    "tended plot fails half as often (" + tendedChance + " vs " + baseChance + ")");
            fresh2.lastTendedMinute = s.elapsedMinutes - 8 * Sim.DAY_MINUTES;
            double staleChance = Livelihood.cropFailureChance(s, fresh2);
            check(staleChance == baseChance * 2.0,
                    "long-untended plot fails twice as often (" + staleChance + " vs " + baseChance + ")");
            plot.lastTendedMinute = s.elapsedMinutes - 8 * Sim.DAY_MINUTES;
            check(Livelihood.needsTending(s), "a stale plot needs tending again");
            // Harvest season: fully grown in its planting season waits.
            plot.growth = 100;
            plot.lastTendedMinute = -1; // untended, so no tend log interferes
            int harvestsBefore = s.livelihood.harvests;
            s.livelihood.tickDaily(s);
            check(plot.planted && s.livelihood.harvests == harvestsBefore,
                    "grown plot in its planting season does NOT harvest yet");
            // Next season: the harvest lands.
            double fertBefore = plot.fertility;
            s.island.seasonDay = 100; // hot season
            s.livelihood.tickDaily(s);
            check(!plot.planted && s.livelihood.harvests == harvestsBefore + 1,
                    "grown plot harvests in a later season");
            check(s.livelihood.mealsHarvested > 0, "harvest yields meals (" + s.livelihood.mealsHarvested + ")");
            // Yield carries the terrace quality: fertility 80, quality
            // 91 yields 8 * 0.8 * 1.41 = 9.024, above the old flat 6.4
            // at the same fertility.
            double expected = 8 * (fertBefore / 100.0) * (0.5 + plot.quality / 100.0);
            check(Math.abs(s.livelihood.mealsHarvested - expected) < 0.001,
                    "yield uses terrace quality (" + s.livelihood.mealsHarvested + " vs " + expected + ")");
            // Valley Codex lines name the terrace.
            List<String> valleyLines = s.livelihood.valleyCodexLines(s);
            String joined = String.join(" ", valleyLines);
            check(joined.contains("Terrace 1") && joined.contains("soil 91"),
                    "valleyCodexLines names terrace + quality: \"" + joined + "\"");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: valley plots threw " + t);
            t.printStackTrace(System.out);
        }

        // --- 3. New stocks: capacity, season, pair floor, births --------
        try {
            check(WildlifePopulations.capacity(Types.Wildlife.REEF_FISH) == 400,
                    "REEF_FISH capacity 400");
            check(WildlifePopulations.capacity(Types.Wildlife.MUDFISH) == 200,
                    "MUDFISH capacity 200");
            check(WildlifePopulations.capacity(Types.Wildlife.MANGROVE_CRAB) == 80,
                    "MANGROVE_CRAB capacity 80");
            check(WildlifePopulations.capacity(Types.Wildlife.FRUIT_BAT) == 100,
                    "FRUIT_BAT capacity 100");
            Sim s = Sim.create(20261127L, START_EPOCH);
            s.island.seasonDay = 0; // wet
            check(WildlifePopulations.inBreedingSeason(s, Types.Wildlife.MUDFISH),
                    "MUDFISH breeds in the wet season");
            check(WildlifePopulations.inBreedingSeason(s, Types.Wildlife.FRUIT_BAT),
                    "FRUIT_BAT breeds in the wet season");
            check(WildlifePopulations.inBreedingSeason(s, Types.Wildlife.REEF_FISH),
                    "REEF_FISH breeds year-round (wet)");
            s.island.seasonDay = 300; // storm
            check(!WildlifePopulations.inBreedingSeason(s, Types.Wildlife.MUDFISH),
                    "MUDFISH does not breed in the storm season");
            check(!WildlifePopulations.inBreedingSeason(s, Types.Wildlife.FRUIT_BAT),
                    "FRUIT_BAT does not breed in the storm season");
            check(WildlifePopulations.inBreedingSeason(s, Types.Wildlife.REEF_FISH),
                    "REEF_FISH breeds year-round (storm)");
            check(WildlifePopulations.inBreedingSeason(s, Types.Wildlife.MANGROVE_CRAB),
                    "MANGROVE_CRAB breeds year-round (storm)");
            // Pair floor: the last breeding pair is never taken.
            double[] mud = s.wildlifePopulations.structure[Types.Wildlife.MUDFISH.ordinal()];
            mud[0] = 1; mud[1] = 1; mud[2] = 0;
            check(!s.wildlifePopulations.take(s, Types.Wildlife.MUDFISH, 1),
                    "take(MUDFISH,1) refuses the last breeding pair");
            check(s.wildlifePopulations.total(Types.Wildlife.MUDFISH) == 2,
                    "refused take removes nothing (total still 2)");
            // Largest-remainder whole-take accounting on the new fish.
            double[] reef = s.wildlifePopulations.structure[Types.Wildlife.REEF_FISH.ordinal()];
            reef[0] = 100; reef[1] = 100; reef[2] = 50;
            check(s.wildlifePopulations.take(s, Types.Wildlife.REEF_FISH, 5),
                    "take(REEF_FISH,5) succeeds");
            check(s.wildlifePopulations.total(Types.Wildlife.REEF_FISH) == 245,
                    "take(REEF_FISH,5) removes exactly 5 (got "
                            + s.wildlifePopulations.total(Types.Wildlife.REEF_FISH) + ")");
            // Males-first path on the new crab: males go first.
            double[] crab = s.wildlifePopulations.structure[Types.Wildlife.MANGROVE_CRAB.ordinal()];
            crab[0] = 10; crab[1] = 10; crab[2] = 5;
            check(s.wildlifePopulations.take(s, Types.Wildlife.MANGROVE_CRAB, 3),
                    "take(MANGROVE_CRAB,3) succeeds");
            check(s.wildlifePopulations.males(Types.Wildlife.MANGROVE_CRAB) == 7
                            && s.wildlifePopulations.total(Types.Wildlife.MANGROVE_CRAB) == 22,
                    "crab take is males-first, exactly 3 (males "
                            + s.wildlifePopulations.males(Types.Wildlife.MANGROVE_CRAB) + ")");
            // Births in season, none out of season.
            s.island.seasonDay = 0;
            double[] mud2 = s.wildlifePopulations.structure[Types.Wildlife.MUDFISH.ordinal()];
            mud2[0] = 10; mud2[1] = 10; mud2[2] = 0;
            double before = s.wildlifePopulations.total(Types.Wildlife.MUDFISH);
            s.wildlifePopulations.tickDaily(s);
            check(s.wildlifePopulations.juveniles(Types.Wildlife.MUDFISH) > 0,
                    "MUDFISH births in season (juveniles "
                            + s.wildlifePopulations.juveniles(Types.Wildlife.MUDFISH) + ")");
            check(s.wildlifePopulations.total(Types.Wildlife.MUDFISH) > before,
                    "MUDFISH total grows in season");
            s.island.seasonDay = 300;
            mud2[0] = 10; mud2[1] = 10; mud2[2] = 0;
            s.wildlifePopulations.tickDaily(s);
            check(s.wildlifePopulations.juveniles(Types.Wildlife.MUDFISH) == 0,
                    "MUDFISH has no births out of season");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: new stocks threw " + t);
            t.printStackTrace(System.out);
        }

        // --- 4. New trees ripen; planting in the Deep Jungle --------------
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            int bananas = 0, chestnuts = 0;
            for (Forest.Tree t : s.forest.trees) {
                if (t.place == Types.Place.DEEP_JUNGLE && t.alive) {
                    if (t.species == Forest.Species.BANANA) bananas++;
                    if (t.species == Forest.Species.CHESTNUT) chestnuts++;
                }
            }
            check(bananas == 4, "seed forest has 4 BANANA at DEEP_JUNGLE (got " + bananas + ")");
            check(chestnuts == 3, "seed forest has 3 CHESTNUT at DEEP_JUNGLE (got " + chestnuts + ")");
            Forest.Tree banana = null;
            for (Forest.Tree t : s.forest.trees) {
                if (t.species == Forest.Species.BANANA && t.bearsFruit()) { banana = t; break; }
            }
            check(banana != null, "a bearing BANANA exists to ripen");
            banana.fruit = 0;
            s.forest.tickDaily(s);
            check(banana.fruit > 0, "BANANA ripens on the existing per-tree tick (fruit " + banana.fruit + ")");
            // Planting in the Deep Jungle grows the new species.
            Person planter = s.alivePeople().get(0);
            s.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 5,
                    s.elapsedMinutes + 3 * Sim.DAY_MINUTES));
            int before = s.forest.trees.size();
            check(s.forest.plantTree(s, planter, Types.Place.DEEP_JUNGLE),
                    "plantTree at DEEP_JUNGLE succeeds");
            Forest.Tree planted = s.forest.trees.get(s.forest.trees.size() - 1);
            check(s.forest.trees.size() == before + 1
                            && (planted.species == Forest.Species.BANANA
                            || planted.species == Forest.Species.CHESTNUT),
                    "planted tree is BANANA or CHESTNUT (got " + planted.species + ")");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: new trees threw " + t);
            t.printStackTrace(System.out);
        }

        // --- 5. Fishing shore choice ---------------------------------------
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            check(Agent.fishingStock(s) == Types.Wildlife.FISH,
                    "undiscovered shores -> beach FISH");
            check(Agent.fishingShore(Types.Wildlife.REEF_FISH) == Types.Place.FAR_BEACH,
                    "REEF_FISH fishes from FAR_BEACH");
            check(Agent.fishingShore(Types.Wildlife.MUDFISH) == Types.Place.MANGROVE,
                    "MUDFISH fishes from MANGROVE");
            s.island.discovered[Types.Place.FAR_BEACH.ordinal()] = true;
            int reefTrips = 0;
            for (int i = 0; i < 20; i++) {
                Types.Wildlife w = Agent.fishingStock(s);
                if (w == Types.Wildlife.REEF_FISH) reefTrips++;
                else check(w == Types.Wildlife.FISH, "far-beach trips are FISH or REEF_FISH (got " + w + ")");
            }
            check(reefTrips >= 1, "some fishing trips go to the far beach (" + reefTrips + "/20)");
            s.island.discovered[Types.Place.FAR_BEACH.ordinal()] = false;
            s.island.discovered[Types.Place.MANGROVE.ordinal()] = true;
            int mudTrips = 0;
            for (int i = 0; i < 20; i++) {
                if (Agent.fishingStock(s) == Types.Wildlife.MUDFISH) mudTrips++;
            }
            check(mudTrips >= 1, "some fishing trips go to the mangrove (" + mudTrips + "/20)");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: fishing shore threw " + t);
            t.printStackTrace(System.out);
        }

        // --- 6. Turtle / reef Codex lines + TEND_FARM sentence -------------
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            List<String> lines = s.ecology.wildlifeCodexLines(s);
            String joined = String.join(" ", lines);
            check(joined.contains("reef fish") && joined.contains("mudfish")
                            && joined.contains("mangrove crabs") && joined.contains("fruit bats"),
                    "wildlifeCodexLines names all four new stocks");
            check(joined.contains("Turtle nesting — the far beach"),
                    "wildlifeCodexLines names the turtle nesting ground");
            check(joined.contains("Reef life"),
                    "wildlifeCodexLines has the reef-life line");
            s.ecology.forceTurtleSeason(s);
            String joined2 = String.join(" ", s.ecology.wildlifeCodexLines(s));
            check(joined2.contains("nests are in the sand now"),
                    "turtle line reports nests in season: \"" + joined2 + "\"");
            check(Island.signatureWildlife(Types.Place.FAR_BEACH) == Types.Wildlife.REEF_FISH,
                    "FAR_BEACH signature wildlife is REEF_FISH");
            check(Island.signatureWildlife(Types.Place.MANGROVE) == Types.Wildlife.CRABS,
                    "MANGROVE signature wildlife stays CRABS (Phase 1 probe pin)");
            // TEND_FARM renders as a valley sentence.
            Person p = s.alivePeople().get(0);
            p.activity = Types.Activity.TEND_FARM;
            p.location = Types.Place.VALLEY;
            String sentence = Aliveness.activitySentence(s, p);
            check(sentence != null && sentence.toLowerCase(java.util.Locale.US).contains("valley"),
                    "TEND_FARM sentence names the valley: \"" + sentence + "\"");
            String why = Aliveness.activityWhy(s, p);
            check(why != null && !why.isEmpty(), "TEND_FARM has a why clause: \"" + why + "\"");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: codex lines threw " + t);
            t.printStackTrace(System.out);
        }

        // --- 7. Old-save shape: tolerant defaults, round-trip --------------
        try {
            Sim s = Sim.create(20261127L, START_EPOCH);
            s.island.discovered[Types.Place.VALLEY.ordinal()] = true;
            s.livelihood.seedStock = 1;
            s.livelihood.plantPlot(s);
            String json = s.toJson();
            Map<String, Object> m = Json.parseObject(json);
            m.remove("valleyRngState"); // a Phase 1 save has no such key
            Map<String, Object> liv = Json.obj(m, "livelihood");
            for (Object o : Json.list(liv, "plots")) {
                if (o instanceof Map) {
                    Map<String, Object> plot = (Map<String, Object>) o;
                    plot.remove("quality");
                    plot.remove("plantSeason");
                    plot.remove("lastTendedMinute");
                    plot.remove("tendedDays");
                }
            }
            liv.remove("lastTendLogMinute");
            liv.remove("tendSessions");
            Map<String, Object> wp = Json.obj(m, "wildlifePopulations");
            java.util.List<Object> st = Json.list(wp, "structure");
            java.util.List<Object> shortSt = new java.util.ArrayList<>(st.subList(0, 6));
            wp.put("structure", shortSt);
            Map<String, Object> isl = Json.obj(m, "island");
            java.util.List<Object> wild = Json.list(isl, "wildlife");
            java.util.List<Object> shortWild = new java.util.ArrayList<>(wild.subList(0, 6));
            isl.put("wildlife", shortWild);
            Sim loaded = Sim.fromJsonMap(m);
            check(loaded.livelihood.plots.size() == 1, "old-shape save: plot survives load");
            Livelihood.Plot lp = loaded.livelihood.plots.get(0);
            check(lp.quality == Livelihood.terraceQuality(lp.id),
                    "old-shape save: plot quality derives from id (" + lp.quality + ")");
            check(lp.plantSeason == -1 && lp.lastTendedMinute == -1 && lp.tendedDays == 0,
                    "old-shape save: plantSeason/tending default to never");
            check(loaded.wildlifePopulations.total(Types.Wildlife.REEF_FISH) > 0,
                    "old-shape save: REEF_FISH seeds from the constructor ("
                            + loaded.wildlifePopulations.total(Types.Wildlife.REEF_FISH) + ")");
            check(loaded.wildlifePopulations.total(Types.Wildlife.MUDFISH) > 0,
                    "old-shape save: MUDFISH seeds from the constructor");
            check(loaded.wildlifePopulations.total(Types.Wildlife.FRUIT_BAT) > 0,
                    "old-shape save: FRUIT_BAT seeds from the constructor");
            long expectedValley = new Rng(20261127L ^ 0x56414C4C45595247L).getState();
            check(loaded.valleyRng.getState() == expectedValley,
                    "old-shape save: valleyRng starts seed-derived");
            String json2 = loaded.toJson();
            Sim reloaded = Sim.fromJson(json2);
            check(json2.equals(reloaded.toJson()), "save->load->save JSON identical");
        } catch (Throwable t) {
            failures++;
            System.out.println("FAIL: old-save shape threw " + t);
            t.printStackTrace(System.out);
        }

        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }
}

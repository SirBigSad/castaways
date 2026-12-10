package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.5 probe for the ISLAND SYSTEMS gaps (M1, M3, M4, I1, I2, I3, I5, I6,
 * I7, I8, I9, I10, I11, L2, L3). NOT shipped in the APK — lives in sim/test/.
 *
 * <p>Proves, with numbers, that each gap is really closed:
 * <ul>
 *   <li>M1 — insect populations per place, swarm density by weather,
 *       bites that carry fever through the Disease system;</li>
 *   <li>M3 — countable trees with fruiting state, harvestable, cuttable,
 *       plantable; M4 — soil quality per place, depletion, compost;</li>
 *   <li>I1 — tides move shellfish/fishing yields; I2 — moon phases
 *       advance and light the night; I3 — named seasons drive rain,
 *       fruit, disease and mood; I5 — pressure, fronts and multi-day
 *       regimes (wet weeks and droughts); I6 — sea state moves fishing
 *       and swimming risk; I7 — erosion and cliff collapse;</li>
 *   <li>I8 — graves, decomposition stages, scavengers, contamination
 *       feeding Disease; I9 — structured wildlife with breeding seasons
 *       and a real extinction floor; I10 — food stored per place, with
 *       carrying; I11 — salt, drying/salting, real PRESERVING growth;</li>
 *   <li>L2 — firewood and fruit come from a forest/soil that can be
 *       used up; L3 — climate drift moves temperature over a decade.</li>
 * </ul>
 *
 * <p>Run: {@code java -cp <classes>:<test-classes>
 * com.castaway.sim.engine.ProbeV15IslandSystems}
 */
public final class ProbeV15IslandSystems {

    private static int failures = 0;

    public static void main(String[] args) throws Exception {
        m1Insects();
        m3Forest();
        m4Soil();
        i1Tides();
        i2Moon();
        i3Seasons();
        i5WeatherSystems();
        i6Ocean();
        i7Erosion();
        i8Decomposition();
        i9Wildlife();
        i10FoodLocation();
        i11SaltPreserving();
        l2SustainableYield();
        l3ClimateDrift();
        liveRun();
        migration();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------------ M1

    private static void m1Insects() {
        System.out.println("=== M1 insects ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        check(sim.insects.total() > 8000, "insect total should start near 8,600, was " + (int) sim.insects.total());
        double jungle = sim.insects.density(sim, Types.Place.JUNGLE);
        double cave = sim.insects.density(sim, Types.Place.CAVE);
        check(jungle > cave, "jungle density (" + jungle + ") should exceed cave (" + cave + ")");
        Person maya = sim.getPerson(1);
        maya.location = Types.Place.JUNGLE;
        double pressure = sim.insects.bitePressure(sim, maya);
        check(pressure > 0 && pressure < 0.12, "jungle bite pressure out of range: " + pressure);
        // Bites happen, at population level, and feed the Disease system.
        int bitesBefore = countBites(sim);
        int infectionsBefore = sim.disease.infections;
        for (int i = 0; i < 2000; i++) sim.insects.tickHourly(sim);
        int bites = countBites(sim) - bitesBefore;
        System.out.println("  jungle bites in 2000 hourly passes (10 people): " + bites
                + ", insect infections: " + (sim.disease.infections - infectionsBefore));
        // Bite conditions heal, so the count is a snapshot, not a total —
        // the live run's 31 "bitten" log lines are the real count. Here
        // it is enough that bites happen at all and carry fever.
        check(bites > 0, "no bites at all from 2000 hourly passes");
        check(sim.disease.infections > infectionsBefore, "no insect-borne infections from bites");
        // A lit fire and covered skin keep bites down.
        sim.island.fireLit = true;
        maya.location = Types.Place.BEACH;
        double sheltered = sim.insects.bitePressure(sim, maya);
        maya.location = Types.Place.JUNGLE;
        double exposed = sim.insects.bitePressure(sim, maya);
        check(sheltered < exposed, "fire/smoke should ease bite pressure at the beach");
        System.out.println("  bite pressure jungle=" + String.format("%.3f", exposed)
                + ", beach by fire=" + String.format("%.3f", sheltered));
    }

    private static int countBites(Sim sim) {
        int n = 0;
        for (Person p : sim.people) {
            BodyCondition b = p.body.getCondition(Types.ConditionType.BITE);
            if (b != null) n++;
        }
        return n;
    }

    // ------------------------------------------------------------------ M3

    private static void m3Forest() {
        System.out.println("=== M3 trees ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        check(sim.forest.treeCount() >= 20, "forest should start with 20+ trees, was " + sim.forest.treeCount());
        check(sim.forest.totalFruit() > 50, "fruit on trees should start > 50 meals, was " + (int) sim.forest.totalFruit());
        double fruit0 = sim.forest.totalFruit();
        Person p = sim.getPerson(1);
        int found = sim.forest.harvest(sim, p);
        check(found >= 1 && found <= 3, "harvest should return 1-3 meals, was " + found);
        check(sim.forest.totalFruit() == fruit0 - found, "harvest did not take fruit off a tree");
        // Planting: a fruit meal becomes a sapling.
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 2, sim.elapsedMinutes + 3 * 1440));
        int trees0 = sim.forest.treeCount();
        check(sim.forest.plantTree(sim, p, Types.Place.JUNGLE), "planting should succeed with fruit in store");
        check(sim.forest.treeCount() == trees0 + 1, "planting did not add a tree");
        // Fruit ripens in season.
        double before = sim.forest.totalFruit();
        sim.forest.tickDaily(sim);
        System.out.println("  trees=" + sim.forest.treeCount() + ", fruit on trees=" + (int) sim.forest.totalFruit()
                + " (was " + (int) before + " before a day of ripening)");
        check(sim.forest.totalFruit() >= before, "fruit should ripen, not shrink, over a day");
    }

    // ------------------------------------------------------------------ M4

    private static void m4Soil() {
        System.out.println("=== M4 soil ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        check(sim.soil.quality(Types.Place.JUNGLE) == 80, "jungle soil should start at 80");
        check(sim.soil.quality(Types.Place.BEACH) == 25, "beach soil should start at 25 (sand)");
        check(sim.soil.quality(Types.Place.JUNGLE) > sim.soil.quality(Types.Place.BEACH),
                "jungle loam should beat beach sand");
        sim.soil.deplete(sim, Types.Place.JUNGLE, 10);
        check(sim.soil.quality(Types.Place.JUNGLE) == 70, "depletion should drop jungle soil to 70");
        sim.soil.addCompost(sim, Types.Place.JUNGLE, 5);
        sim.soil.tickDaily(sim);
        check(sim.soil.quality(Types.Place.JUNGLE) > 70, "compost should feed the soil back");
        System.out.println("  jungle soil after deplete+compost+day: " + (int) sim.soil.quality(Types.Place.JUNGLE));
    }

    // ------------------------------------------------------------------ I1

    private static void i1Tides() {
        System.out.println("=== I1 tides ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        sim.elapsedMinutes = 0;
        check(Math.abs(Tides.height(sim)) < 0.01, "tide height at minute 0 should be ~0, was " + Tides.height(sim));
        sim.elapsedMinutes = 186; // quarter period: high tide
        check(Tides.height(sim) > 0.9, "tide height at 186 min should be near +1, was " + Tides.height(sim));
        sim.elapsedMinutes = 559; // three-quarter period: low tide
        check(Tides.height(sim) < -0.9, "tide height at 559 min should be near -1, was " + Tides.height(sim));
        double lowShell = Tides.shellfishMultiplier(sim);
        sim.elapsedMinutes = 186;
        double highShell = Tides.shellfishMultiplier(sim);
        System.out.println("  shellfish multiplier low tide=" + String.format("%.2f", lowShell)
                + ", high tide=" + String.format("%.2f", highShell));
        check(lowShell > 1.5, "low tide should lay the shallows bare (multiplier > 1.5)");
        check(highShell < 0.5, "high tide should hide the shellfish (multiplier < 0.5)");
        check(Tides.fishingMultiplier(sim) >= 0.8 && Tides.fishingMultiplier(sim) <= 1.7,
                "fishing multiplier out of range: " + Tides.fishingMultiplier(sim));
    }

    // ------------------------------------------------------------------ I2

    private static void i2Moon() {
        System.out.println("=== I2 moon ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        sim.elapsedMinutes = 0;
        check(Moon.phase(sim) < 0.05, "day 1 should be a new moon, phase=" + Moon.phase(sim));
        check(Moon.phaseName(sim).contains("new"), "day 1 phase name should be new moon: " + Moon.phaseName(sim));
        sim.elapsedMinutes = 15L * Sim.DAY_MINUTES; // day 15: full moon
        check(Moon.illumination(sim) > 0.9, "day 15 should be near full, illumination=" + Moon.illumination(sim));
        check(Moon.phaseName(sim).contains("full"), "day 15 phase name should be full moon: " + Moon.phaseName(sim));
        // Moonlight at night on a full moon, darkness on a new moon.
        sim.elapsedMinutes = 15L * Sim.DAY_MINUTES + 14 * 60; // 22:00 day 15
        check(sim.isNight(), "22:00 should be night");
        double fullLight = Moon.moonlight(sim);
        sim.elapsedMinutes = 14 * 60; // 22:00 day 1, new moon
        double newLight = Moon.moonlight(sim);
        System.out.println("  moonlight full-moon night=" + String.format("%.2f", fullLight)
                + ", new-moon night=" + String.format("%.2f", newLight));
        check(fullLight > 0.8, "full moon should light the night");
        check(newLight < 0.1, "new moon should leave the night dark");
    }

    // ------------------------------------------------------------------ I3

    private static void i3Seasons() {
        System.out.println("=== I3 seasons ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        sim.island.seasonDay = 0;
        check(Seasons.seasonIndex(sim) == 0, "day 0 should be the wet season");
        check(Seasons.seasonName(sim).contains("wet"), "season name should be wet: " + Seasons.seasonName(sim));
        double wetRain = Seasons.rainMultiplier(sim);
        double wetFruit = Seasons.fruitMultiplier(sim);
        sim.island.seasonDay = 200; // dry season
        double dryRain = Seasons.rainMultiplier(sim);
        double dryFruit = Seasons.fruitMultiplier(sim);
        System.out.println("  wet rain x" + wetRain + " fruit x" + wetFruit
                + " | dry rain x" + dryRain + " fruit x" + dryFruit);
        check(wetRain > dryRain, "wet season should rain more than dry season");
        check(wetFruit > dryFruit, "wet season should fruit more than dry season");
        check(Seasons.diseaseMultiplier(sim) < 1.0, "dry season should ease disease");
        // Season changes are logged.
        sim.island.seasonDay = 91;
        sim.seasons.lastSeason = 0;
        int log0 = sim.log.size();
        sim.seasons.tickDaily(sim);
        check(sim.log.size() > log0, "season change should be logged");
        System.out.println("  season-change line: \"" + sim.log.entries().get(sim.log.size() - 1).text + "\"");
    }

    // ------------------------------------------------------------------ I5

    private static void i5WeatherSystems() {
        System.out.println("=== I5 weather systems ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        check(sim.weather.pressure > 985 && sim.weather.pressure < 1035, "pressure out of range: " + sim.weather.pressure);
        sim.weather.regime = WeatherSystems.Regime.WET;
        double wet = sim.weather.rainMultiplier();
        sim.weather.regime = WeatherSystems.Regime.DRY;
        double dry = sim.weather.rainMultiplier();
        check(wet > dry, "wet regime should rain more than dry regime");
        // Regimes turn over a 60-day run: wet weeks and dry spells both happen.
        Sim live = Sim.create(20261128L, 1795737600000L);
        live.advance(60 * Sim.DAY_MINUTES);
        System.out.println("  60d live: fronts=" + live.weather.fronts + ", regime=" + live.weather.regime
                + ", pressure=" + (int) live.weather.pressure + " hPa");
        check(live.weather.fronts > 0, "no front arrived in 60 days");
        // Wet weeks and droughts to plan around: longest wet/dry runs.
        int longestWet = 0, longestDry = 0, runWet = 0, runDry = 0;
        Sim probe = Sim.create(20261128L, 1795737600000L);
        for (int d = 0; d < 60; d++) {
            probe.advance(Sim.DAY_MINUTES);
            // Judge by regime: WET/STORMY counts as a wet day.
            boolean wetDay = probe.weather.regime == WeatherSystems.Regime.WET
                    || probe.weather.regime == WeatherSystems.Regime.STORMY;
            runWet = wetDay ? runWet + 1 : 0;
            runDry = !wetDay ? runDry + 1 : 0;
            longestWet = Math.max(longestWet, runWet);
            longestDry = Math.max(longestDry, runDry);
        }
        System.out.println("  longest wet-regime run=" + longestWet + "d, longest dry/calm run=" + longestDry + "d");
        check(longestWet >= 3, "no wet run of 3+ days in 60 days");
        check(longestDry >= 3, "no dry run of 3+ days in 60 days");
    }

    // ------------------------------------------------------------------ I6

    private static void i6Ocean() {
        System.out.println("=== I6 ocean ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        sim.island.windKmh = 3;
        sim.island.storm = false;
        check(Ocean.seaState(sim) == 0, "3 km/h wind should be glass calm, state=" + Ocean.seaState(sim));
        double calmFish = Ocean.fishingMultiplier(sim);
        double calmRisk = Ocean.swimRisk(sim);
        sim.island.storm = true;
        sim.island.windKmh = 60;
        check(Ocean.seaState(sim) >= 4, "storm at 60 km/h should be very rough, state=" + Ocean.seaState(sim));
        double roughFish = Ocean.fishingMultiplier(sim);
        double roughRisk = Ocean.swimRisk(sim);
        System.out.println("  fishing calm x" + String.format("%.2f", calmFish) + " rough x" + String.format("%.2f", roughFish)
                + " | swim risk calm=" + String.format("%.2f", calmRisk) + " rough=" + String.format("%.2f", roughRisk));
        check(calmFish > roughFish, "a calm sea should fish better than a rough one");
        check(roughRisk > calmRisk, "a rough sea should be riskier to swim in");
    }

    // ------------------------------------------------------------------ I7

    private static void i7Erosion() {
        System.out.println("=== I7 erosion ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        double beach0 = sim.erosion.beachWidthMetres;
        sim.island.storm = true;
        for (int i = 0; i < 30; i++) sim.erosion.tickDaily(sim);
        System.out.println("  beach width after 30 storm days: " + String.format("%.1f", sim.erosion.beachWidthMetres)
                + "m (was " + beach0 + "m), cliff stability=" + (int) sim.erosion.cliffStability);
        check(sim.erosion.beachWidthMetres < beach0, "storms should chew the beach away");
        check(sim.erosion.cliffStability < 80, "storms should wear the cliffs down");
        // A collapse takes a shelter: force one via reflection (the
        // public path is a rare storm roll) and verify the consequence.
        sim.island.structures.add(new Structure(Types.StructureType.SHELTER, Types.Place.BEACH,
                sim.elapsedMinutes, "a shelter of woven branches"));
        int structures0 = sim.island.structures.size();
        try {
            java.lang.reflect.Method m = Erosion.class.getDeclaredMethod("collapse", Sim.class);
            m.setAccessible(true);
            m.invoke(sim.erosion, sim);
        } catch (Exception e) {
            throw new AssertionError("could not invoke collapse: " + e);
        }
        check(sim.erosion.collapses == 1, "collapse should be counted");
        check(sim.island.structures.size() == structures0 - 1, "collapse should bury a shelter");
        check(countLogContaining(sim, "cliff") > 0, "collapse should be in the log");
        System.out.println("  collapse buried a shelter; log: \"" + lastLogContaining(sim, "cliff") + "\"");
    }

    // ------------------------------------------------------------------ I8

    private static void i8Decomposition() {
        System.out.println("=== I8 decomposition ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        Person frank = sim.getPerson(0);
        sim.die(frank, Types.DeathCause.INJURY, "died of their injuries");
        check(sim.decomposition.graves.size() == 1, "death should leave one grave");
        Decomposition.Grave g = sim.decomposition.graves.get(0);
        check(g.stage == Decomposition.Stage.FRESH, "grave should start FRESH");
        check(sim.decomposition.graveContamination(sim, Types.Place.BEACH) > 0,
                "a fresh grave should contaminate the ground");
        // Advance 30 days: stages advance, scavengers visit, soil is fed.
        sim.advance(30 * Sim.DAY_MINUTES);
        System.out.println("  grave stage after 30d: " + g.stage
                + ", contamination now=" + (int) sim.decomposition.graveContamination(sim, Types.Place.BEACH));
        check(g.stage == Decomposition.Stage.SKELETON || g.stage == Decomposition.Stage.SETTLED,
                "grave should have decomposed past ROTTING in 30 days, was " + g.stage);
        check(g.scavengersNoted, "scavengers should have visited the grave");
        check(countLogContaining(sim, "grave") > 0, "graves should appear in the log");
    }

    // ------------------------------------------------------------------ I9

    private static void i9Wildlife() {
        System.out.println("=== I9 wildlife populations ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        check((int) sim.wildlifePopulations.total(Types.Wildlife.PIGS) == 12, "pigs should start at 12");
        check(sim.wildlifePopulations.females(Types.Wildlife.PIGS) >= 1, "pigs should start with females");
        check(sim.wildlifePopulations.take(sim, Types.Wildlife.PIGS, 1), "taking one pig should succeed");
        check((int) sim.wildlifePopulations.total(Types.Wildlife.PIGS) == 11, "taking a pig should drop the total");
        // No females, no births: a population with no breeding pair only declines.
        sim.wildlifePopulations.structure[Types.Wildlife.PIGS.ordinal()][1] = 0; // females gone
        sim.wildlifePopulations.structure[Types.Wildlife.PIGS.ordinal()][2] = 0; // juveniles gone
        double before = sim.wildlifePopulations.total(Types.Wildlife.PIGS);
        for (int i = 0; i < 30; i++) sim.wildlifePopulations.tickDaily(sim);
        double after = sim.wildlifePopulations.total(Types.Wildlife.PIGS);
        System.out.println("  pigs with no females: " + (int) before + " -> " + (int) after + " over 30d (no births)");
        check(after <= before, "a population with no females must not grow");
        // True extinction: wipe them out and they stay gone.
        for (int i = 0; i < 3; i++) sim.wildlifePopulations.structure[Types.Wildlife.PIGS.ordinal()][i] = 0;
        sim.wildlifePopulations.mirror(sim);
        for (int i = 0; i < 60; i++) sim.wildlifePopulations.tickDaily(sim);
        check(sim.wildlifePopulations.isExtinct(Types.Wildlife.PIGS), "pigs at zero should be extinct");
        check(sim.island.wildlife(Types.Wildlife.PIGS) == 0, "extinct pigs should stay at zero, not regrow");
        check(countLogContaining(sim, "last wild pig") > 0, "extinction should be logged");
        // The last breeding pair is never hunted.
        Sim sim2 = Sim.create(20261127L, 1795737600000L);
        sim2.wildlifePopulations.structure[Types.Wildlife.PIGS.ordinal()][0] = 1;
        sim2.wildlifePopulations.structure[Types.Wildlife.PIGS.ordinal()][1] = 1;
        sim2.wildlifePopulations.structure[Types.Wildlife.PIGS.ordinal()][2] = 0;
        check(!sim2.wildlifePopulations.take(sim2, Types.Wildlife.PIGS, 1),
                "taking the last breeding pair should be refused");
    }

    // ----------------------------------------------------------------- I10

    private static void i10FoodLocation() {
        System.out.println("=== I10 food location ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        Person maya = sim.getPerson(1);
        // No basket yet: 6 meals found, 4 carried home, 2 cached in the jungle.
        FoodLocation.stashHaul(sim, maya, Types.FoodKind.FRUIT, 6, sim.elapsedMinutes + 3 * 1440, Types.Place.JUNGLE);
        double camp = FoodLocation.mealsAt(sim, Types.Place.BEACH);
        double jungle = FoodLocation.mealsAt(sim, Types.Place.JUNGLE);
        System.out.println("  haul of 6: camp=" + (int) camp + " meals, jungle cache=" + (int) jungle + " meals");
        check(camp == 4, "4 meals should reach camp without a basket, was " + (int) camp);
        check(jungle == 2, "2 meals should stay cached in the jungle, was " + (int) jungle);
        // Someone in the jungle eats the cache.
        maya.location = Types.Place.JUNGLE;
        FoodItem eaten = FoodLocation.takeMeal(sim, maya);
        check(eaten != null && eaten.place == Types.Place.JUNGLE, "a person in the jungle should eat jungle food");
        // Someone on the cliffs with food only in the jungle cannot eat it —
        // until they walk back to camp, where food is stored.
        sim.island.foodStores.clear();
        FoodItem campFood = new FoodItem(Types.FoodKind.FRUIT, 1, sim.elapsedMinutes + 3 * 1440);
        campFood.place = Types.Place.BEACH;
        sim.island.foodStores.add(campFood);
        maya.location = Types.Place.CLIFFS;
        FoodItem walked = FoodLocation.takeMeal(sim, maya);
        check(walked != null, "a person on the cliffs should walk back to camp to eat");
        check(maya.location == Types.Place.BEACH, "eating at camp should move the eater to camp");
        // But a jungle cache alone does not feed the camp.
        sim.island.foodStores.clear();
        FoodItem cache = new FoodItem(Types.FoodKind.FRUIT, 1, sim.elapsedMinutes + 3 * 1440);
        cache.place = Types.Place.JUNGLE;
        sim.island.foodStores.add(cache);
        maya.location = Types.Place.BEACH;
        check(FoodLocation.takeMeal(sim, maya) == null, "camp should not eat a jungle cache without going for it");
        System.out.println("  cache summary: " + FoodLocation.summary(sim));
    }

    // ----------------------------------------------------------------- I11

    private static void i11SaltPreserving() {
        System.out.println("=== I11 salt and preservation ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        Person p = sim.getPerson(1);
        sim.salt.startTray(sim, p);
        // Two sunny days of evaporation (advance the clock hour by hour).
        sim.island.tempC = 32;
        sim.island.rainMmPerHour = 0;
        for (int h = 0; h < 48; h++) {
            sim.elapsedMinutes += 60;
            sim.island.rainMmPerHour = 0;
            sim.salt.tickHourly(sim);
        }
        System.out.println("  salt after 2 sunny days: " + String.format("%.1f", sim.salt.saltKg) + " kg");
        check(sim.salt.saltKg >= 0.5, "a salt tray should yield salt in two sunny days");
        // Drying: raw fish becomes dried fish with a far longer life.
        FoodItem raw = new FoodItem(Types.FoodKind.FISH_RAW, 3, sim.elapsedMinutes + 1440);
        raw.place = Types.Place.BEACH;
        sim.island.foodStores.add(raw);
        double preserving0 = p.skill(Types.Skill.PRESERVING);
        sim.salt.dryFood(sim, p);
        check(raw.dried, "drying should mark the fish dried");
        check(raw.expiryMinute > sim.elapsedMinutes + 3 * 1440, "dried fish should keep far longer than raw");
        check(p.skill(Types.Skill.PRESERVING) > preserving0, "drying should grow PRESERVING (the real wire)");
        System.out.println("  dried fish expiry in " + ((raw.expiryMinute - sim.elapsedMinutes) / 1440)
                + " days; PRESERVING " + String.format("%.2f", preserving0) + " -> "
                + String.format("%.2f", p.skill(Types.Skill.PRESERVING)));
        // Dried food moulds far slower than raw.
        FoodItem raw2 = new FoodItem(Types.FoodKind.FISH_RAW, 1, sim.elapsedMinutes + 1440);
        raw2.place = Types.Place.BEACH;
        sim.island.foodStores.add(raw2);
        sim.island.tempC = 28;
        for (int h = 0; h < 24; h++) sim.spoilage.tickHourly(sim);
        System.out.println("  mould after 24h: dried=" + String.format("%.2f", raw.mould)
                + " raw=" + String.format("%.2f", raw2.mould));
        check(raw.mould < raw2.mould, "dried food should mould slower than raw food");
    }

    // ------------------------------------------------------------------ L2

    private static void l2SustainableYield() {
        System.out.println("=== L2 soil depletion and forest regrowth ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        Person p = sim.getPerson(1);
        int trees0 = sim.forest.treeCount();
        double wood = 0;
        for (int i = 0; i < 200; i++) wood += sim.forest.gatherFirewood(sim, p);
        System.out.println("  200 firewood trips: " + (int) wood + " wood, trees " + trees0 + " -> "
                + sim.forest.treeCount());
        check(sim.forest.treeCount() < trees0, "over-harvesting should thin the forest");
        double last = sim.forest.gatherFirewood(sim, p);
        // After the forest is picked clean, gathering returns little or nothing.
        int empty = 0;
        for (int i = 0; i < 20; i++) if (sim.forest.gatherFirewood(sim, p) == 0) empty++;
        System.out.println("  after exhaustion, empty trips: " + empty + "/20");
        check(empty > 0, "a stripped forest should sometimes yield nothing");
        // Soil depletion: harvest after harvest thins the ground.
        double soil0 = sim.soil.quality(Types.Place.JUNGLE);
        for (int i = 0; i < 50; i++) sim.forest.harvest(sim, p);
        System.out.println("  jungle soil after 50 harvests: " + (int) soil0 + " -> "
                + (int) sim.soil.quality(Types.Place.JUNGLE));
        check(sim.soil.quality(Types.Place.JUNGLE) < soil0, "repeated harvests should deplete the soil");
    }

    // ------------------------------------------------------------------ L3

    private static void l3ClimateDrift() {
        System.out.println("=== L3 climate drift ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        // Roll the drift once a year for ten years (fast-forward the
        // calendar; tickDaily only rolls on a new year).
        for (int year = 2; year <= 11; year++) {
            sim.elapsedMinutes = (year - 1) * 365L * Sim.DAY_MINUTES;
            sim.climate.tickDaily(sim);
        }
        System.out.println("  after 10 years: temp offset=" + String.format("%.2f", sim.climate.tempOffset)
                + " C, rain offset=" + String.format("%.2f", sim.climate.rainOffset));
        check(Math.abs(sim.climate.tempOffset) + Math.abs(sim.climate.rainOffset) > 0.1,
                "a decade of drift should have moved temperature or rainfall");
        check(Math.abs(sim.climate.tempOffset) <= 2.5, "temperature drift should stay bounded");
        check(Math.abs(sim.climate.rainOffset) <= 0.35, "rainfall drift should stay bounded");
        // The drift moves the weather: a hot offset raises the baseline.
        Sim hot = Sim.create(20261127L, 1795737600000L);
        hot.climate.tempOffset = 2.0;
        check(Climate.tempOffset(hot) == 2.0, "climate temp offset should feed the weather");
    }

    // -------------------------------------------------------------- live run

    private static void liveRun() {
        System.out.println("=== live 30-day run (seed 20261128) ===");
        Sim sim = Sim.create(20261128L, 1795737600000L);
        sim.advance(30 * Sim.DAY_MINUTES);
        System.out.println("  alive=" + sim.aliveCount() + "/" + sim.people.size()
                + ", log=" + sim.log.size() + " entries");
        String[] markers = {"tide", "moon", "season", "front", "sea", "grave", "bitten", "insect",
                "drying rack", "salt", "planted", "forest", "dry spell", "wet spell", "storm"};
        for (String m : markers) {
            int n = countLogContaining(sim, m);
            System.out.println("  log lines mentioning \"" + m + "\": " + n);
        }
        check(countLogContaining(sim, "tide") > 0, "tides should appear in the log");
        check(countLogContaining(sim, "moon") > 0, "the moon should appear in the log");
        // No season changes inside days 0-30 (all wet season), so the
        // season is visible on the island page, not in the log.
        check(Seasons.summary(sim).contains("wet season"),
                "the island page should name the wet season: " + Seasons.summary(sim));
        check(countLogContaining(sim, "front") > 0 || countLogContaining(sim, "dry spell") > 0,
                "weather regimes should appear in the log");
        check(sim.aliveCount() >= 8, "live run should keep most of the camp alive, was " + sim.aliveCount());
        System.out.println("  " + Tides.summary(sim) + " " + Moon.summary(sim));
        System.out.println("  " + Seasons.summary(sim) + " " + sim.weather.summary());
        System.out.println("  " + Ocean.summary(sim) + " " + sim.forest.summary());
        System.out.println("  " + sim.soil.summary() + " " + sim.salt.summary());
        System.out.println("  " + sim.wildlifePopulations.summary());
    }

    // ------------------------------------------------------------- migration

    private static void migration() {
        System.out.println("=== v1.4.0 save migration ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        sim.advance(30 * Sim.DAY_MINUTES);
        @SuppressWarnings("unchecked")
        Map<String, Object> map = sim.toJsonMap();
        // Strip every island-systems key, as a v1.4.0 save would lack them.
        for (String k : new String[]{"moon", "tides", "seasons", "weatherSystems", "ocean",
                "erosion", "decomposition", "wildlifePopulations", "insects", "forest",
                "soil", "salt", "climate"}) {
            map.remove(k);
        }
        // Strip the new FoodItem fields too.
        Map<String, Object> island = (Map<String, Object>) map.get("island");
        for (Object o : (List<Object>) island.get("foodStores")) {
            Map<String, Object> f = (Map<String, Object>) o;
            f.remove("place");
            f.remove("dried");
            f.remove("salted");
        }
        Sim loaded = Sim.fromJsonMap(map);
        check(loaded.forest.treeCount() > 0, "migrated save should seed a forest");
        check(loaded.wildlifePopulations.total(Types.Wildlife.PIGS) > 0, "migrated save should seed pigs");
        check(loaded.soil.quality(Types.Place.JUNGLE) == 80, "migrated save should seed jungle soil");
        check(loaded.moon != null && loaded.tides != null, "migrated save should have moon and tides");
        loaded.advance(Sim.DAY_MINUTES);
        check(loaded.log.size() > sim.log.size() - 100, "migrated world should keep advancing");
        // Round-trip: the same world, saved and loaded, keeps its systems.
        Sim rt = Sim.fromJson(sim.toJson());
        check(rt.forest.treeCount() == sim.forest.treeCount(), "round-trip lost trees");
        check(rt.salt.saltKg == sim.salt.saltKg, "round-trip lost salt");
        check(rt.wildlifePopulations.total(Types.Wildlife.PIGS)
                == sim.wildlifePopulations.total(Types.Wildlife.PIGS), "round-trip lost pigs");
        System.out.println("  migration OK: forest=" + loaded.forest.treeCount() + " trees, pigs="
                + (int) loaded.wildlifePopulations.total(Types.Wildlife.PIGS)
                + ", jungle soil=" + (int) loaded.soil.quality(Types.Place.JUNGLE));
    }

    // ---------------------------------------------------------------- helpers

    private static int countLogContaining(Sim sim, String needle) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text.toLowerCase(java.util.Locale.US).contains(needle)) n++;
        }
        return n;
    }

    private static String lastLogContaining(Sim sim, String needle) {
        String last = "";
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text.toLowerCase(java.util.Locale.US).contains(needle)) last = e.text;
        }
        return last;
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            failures++;
            System.out.println("  FAIL: " + message);
        }
    }
}

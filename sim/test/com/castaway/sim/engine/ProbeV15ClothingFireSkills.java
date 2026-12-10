package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.5 probe for the CLOTHING / TOOLS / FIRE / SKILLS gaps (H4, H17, H18,
 * H20, H21, H23). NOT shipped in the APK — lives in sim/test/.
 *
 * <p>Proves, with numbers, that each gap is really closed:
 * <ul>
 *   <li>H4 — the cast arrives dressed, clothes raise warmth and blunt
 *       rain/sun/insects, garments wear out over weeks, and new clothes
 *       get woven from fibre;</li>
 *   <li>H18 — tools wear with use, degrade below usability, and get
 *       repaired back into service;</li>
 *   <li>H20 — a dying ember does not cook, warm or boil like a roaring fire;</li>
 *   <li>H21 — wind and rain burn fuel faster, heavy rain drags the fire
 *       down, and a storm can kill it outright;</li>
 *   <li>H23 — a roaring fire in dry wind can spread to a shelter or the
 *       jungle, and cannot chain;</li>
 *   <li>H17 — SWIMMING and PRESERVING can grow, and an unused skill decays.</li>
 * </ul>
 *
 * <p>Run: {@code java -cp <classes>:<test-classes>
 * com.castaway.sim.engine.ProbeV15ClothingFireSkills}
 */
public final class ProbeV15ClothingFireSkills {

    private static int failures = 0;

    public static void main(String[] args) throws Exception {
        h4Clothing();
        h18ToolWear();
        h20FireIntensity();
        h21FireWeather();
        h23FireSpread();
        h17Skills();
        liveRun();
        migration();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------------ H4

    private static void h4Clothing() {
        System.out.println("=== H4 clothing ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        int garments = 0;
        for (Person p : sim.people) {
            garments += p.garments.size();
            check(p.garments.size() >= 2, p.fullName() + " arrived with fewer than 2 garments");
            check(Clothing.warmthBonus(p) > 0, p.fullName() + " gets no warmth from clothes");
            check(Clothing.hasSlot(p, "upper"), p.fullName() + " has no upper garment");
            check(Clothing.hasSlot(p, "lower"), p.fullName() + " has no lower garment");
        }
        System.out.println("Arrival clothes: " + garments + " garments across 10 people ("
                + sim.people.get(0).fullName() + ": " + Clothing.outfitSummary(sim.people.get(0)) + ")");
        Person frank = sim.getPerson(0);
        double clothedWarmth = Clothing.warmthBonus(frank);
        double clothedRain = Clothing.rainProtection(frank);
        double clothedSun = Clothing.sunProtection(frank);
        double clothedInsects = Clothing.insectProtection(frank);
        System.out.println("Frank clothed: warmth +" + (int) clothedWarmth + ", rain " + (int) clothedRain
                + ", sun " + (int) clothedSun + ", insects " + (int) clothedInsects);
        // Strip him: the protection must vanish with the clothes.
        frank.garments.clear();
        check(Clothing.warmthBonus(frank) == 0, "naked Frank still gets warmth");
        check(Clothing.rainProtection(frank) == 0, "naked Frank still gets rain protection");
        check(Clothing.outfitSummary(frank).contains("nothing"), "naked Frank summary wrong: "
                + Clothing.outfitSummary(frank));
        System.out.println("Frank stripped: warmth +0, rain 0 — protection comes from the clothes, not the person.");
        // A ragged garment protects little.
        Garment rag = new Garment(Garment.Kind.SHIRT, 5, 0, "rags");
        frank.garments.add(rag);
        check(rag.effectiveWarmth() < 3, "ragged shirt still warms: " + rag.effectiveWarmth());
        System.out.println("Ragged shirt (condition 5) effective warmth: "
                + String.format("%.1f", rag.effectiveWarmth()) + " vs 6.0 new.");
        // Wear over weeks: hourly wear for 60 days, dry weather. At the
        // tuned rate (0.012/hr dry) a shirt loses ~17 points in 60 days —
        // clothes last a season, not two months.
        Sim wear = Sim.create(20261127L, 1795737600000L);
        Person maya = wear.getPerson(1);
        double startCond = maya.garments.get(0).condition;
        for (int h = 0; h < 60 * 24; h++) Clothing.hourlyWear(wear, maya);
        double endCond = maya.garments.get(0).condition;
        System.out.println("Maya's shirt after 60 dry days of wear: " + (int) startCond
                + " -> " + String.format("%.1f", endCond) + " (expect ~-17 at 0.012/hr)");
        check(endCond < startCond - 10 && endCond > startCond - 25,
                "clothes wore at the wrong rate in 60 days: " + endCond);
        // Staged ruin: a garment at death's door falls apart, and losing
        // the last lower covering is a modesty moment in the log.
        Sim ruin = Sim.create(20261127L, 1795737600000L);
        Person marcus = ruin.getPerson(8);
        marcus.garments.clear();
        marcus.garments.add(new Garment(Garment.Kind.TROUSERS, 0.01, 90, "trousers"));
        marcus.garments.add(new Garment(Garment.Kind.SHIRT, 80, 0, "a work shirt"));
        Clothing.hourlyWear(ruin, marcus);
        check(marcus.garments.size() == 1, "ruined trousers were not removed");
        check(countLog(ruin, "gave out") == 1, "ruin was not logged");
        check(countLog(ruin, "nothing left to wear below the waist") == 1,
                "modesty line missing when the last lower garment gave out");
        System.out.println("Marcus's trousers gave out; log: \""
                + lastLogContaining(ruin, "nothing left") + "\"");
        // Making clothes from fibre.
        Sim make = Sim.create(20261127L, 1795737600000L);
        Person tyler = make.getPerson(7);
        tyler.garments.clear(); // naked: most in need
        double fibreBefore = make.island.resource(Types.Resource.FIBRE);
        Clothing.makeClothes(make, tyler);
        check(tyler.garments.size() == 1, "making clothes produced no garment");
        check(make.island.resource(Types.Resource.FIBRE) == fibreBefore - Clothing.FIBRE_PER_GARMENT,
                "making clothes did not cost fibre");
        System.out.println("Tyler (naked) wove: " + tyler.garments.get(0).kind.displayName()
                + " for " + (int) Clothing.FIBRE_PER_GARMENT + " fibre. Outfit now: "
                + Clothing.outfitSummary(tyler));
    }

    // ----------------------------------------------------------------- H18

    private static void h18ToolWear() {
        System.out.println("=== H18 tool wear and repair ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        Person maya = sim.getPerson(1);
        Tool line = new Tool(Types.ToolType.FISHING_LINE, maya.id, "made by Maya");
        sim.island.tools.add(line);
        check(sim.hasTool(Types.ToolType.FISHING_LINE), "new line not usable");
        // Wear it with use: 1.0 per fishing trip.
        for (int i = 0; i < 40; i++) ToolWear.wearTool(sim, maya, Types.ToolType.FISHING_LINE, 1);
        System.out.println("Fishing line after 40 trips: condition " + (int) line.condition);
        check(line.condition == 60, "line wear wrong: " + line.condition);
        for (int i = 0; i < 55; i++) ToolWear.wearTool(sim, maya, Types.ToolType.FISHING_LINE, 1);
        System.out.println("Fishing line after 95 trips: condition " + (int) line.condition
                + " (broken below 10: " + !sim.hasTool(Types.ToolType.FISHING_LINE) + ")");
        check(line.condition <= ToolWear.BROKEN_AT, "line should be broken: " + line.condition);
        check(!sim.hasTool(Types.ToolType.FISHING_LINE), "broken line still counts as usable");
        check(line.condition >= ToolWear.WEAR_FLOOR, "wear destroyed the tool outright: " + line.condition);
        // Repair it back into service.
        int repairs = 0;
        while (line.condition <= ToolWear.BROKEN_AT && repairs < 10) {
            ToolWear.repairWorstTool(sim, maya);
            repairs++;
        }
        System.out.println("Repair took " + repairs + " MAINTAIN pass(es); line now " + (int) line.condition
                + ", usable again: " + sim.hasTool(Types.ToolType.FISHING_LINE));
        check(sim.hasTool(Types.ToolType.FISHING_LINE), "repaired line still unusable");
        System.out.println("Tool summary: " + ToolWear.describeTools(sim));
    }

    // ----------------------------------------------------------------- H20

    private static void h20FireIntensity() {
        System.out.println("=== H20 fire intensity ===");
        check(Fire.cookingPower(freshFire(0, 0)) == 0, "no fire still cooks");
        Sim ember = freshFire(80, 15);
        Sim low = freshFire(80, 45);
        Sim roaring = freshFire(80, 85);
        System.out.println("Cooking power: ember(15)=" + String.format("%.2f", Fire.cookingPower(ember))
                + ", low(45)=" + String.format("%.2f", Fire.cookingPower(low))
                + ", roaring(85)=" + String.format("%.2f", Fire.cookingPower(roaring)));
        check(!Fire.boilsWater(ember), "embers boil water");
        check(Fire.boilsWater(low), "a low fire should boil water");
        check(Fire.warmthFactor(ember) < 0.2, "embers warm like a real fire");
        check(Fire.warmthFactor(roaring) > 0.8, "roaring fire does not warm");
        System.out.println("Fire summary: ember=\"" + Fire.fireSummary(ember)
                + "\", roaring=\"" + Fire.fireSummary(roaring) + "\"");
        // Staged cooking: same fish, three fires.
        int cookedEmber = stagedCook(15, 4);
        int cookedLow = stagedCook(45, 4);
        int cookedRoaring = stagedCook(85, 4);
        System.out.println("Fish cooked from 4 raw: ember=" + cookedEmber
                + ", low=" + cookedLow + ", roaring=" + cookedRoaring);
        check(cookedEmber == 0, "embers cooked fish: " + cookedEmber);
        check(cookedLow == 2, "low fire should cook half: " + cookedLow);
        check(cookedRoaring == 4, "roaring fire should cook all: " + cookedRoaring);
        // Intensity drifts toward fuel: a fire lit at 70 with only 10 fuel fades.
        Sim fading = freshFire(10, 70);
        for (int i = 0; i < 2000; i++) Fire.driftIntensity(fading);
        System.out.println("Intensity lit at 70 with fuel 10, after drift: "
                + (int) fading.island.fireIntensity);
        check(fading.island.fireIntensity < 30, "starving fire stayed hot: "
                + fading.island.fireIntensity);
    }

    /** Fresh sim with a lit fire at the given fuel/intensity. */
    private static Sim freshFire(double fuel, double intensity) {
        Sim sim = Sim.create(20261127L, 1795737600000L);
        sim.island.fireLit = true;
        sim.island.fireFuel = fuel;
        sim.island.fireIntensity = intensity;
        return sim;
    }

    /** Stage one COOK activity with 4 raw fish and a fire at `intensity`;
     *  returns how many fish came out cooked. */
    private static int stagedCook(double intensity, int rawMeals) {
        Sim sim = freshFire(80, intensity);
        Person cook = sim.getPerson(1);
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.FISH_RAW, rawMeals,
                sim.elapsedMinutes + 1440));
        cook.activity = Types.Activity.COOK;
        cook.activityMinutesLeft = 1;
        sim.advance(1);
        int cooked = 0;
        for (FoodItem f : sim.island.foodStores) {
            if (f.kind == Types.FoodKind.FISH_COOKED) cooked += (int) f.meals;
        }
        return cooked;
    }

    // ----------------------------------------------------------------- H21

    private static void h21FireWeather() {
        System.out.println("=== H21 fire and weather ===");
        Sim calm = freshFire(100, 70);
        calm.island.windKmh = 5;
        calm.island.rainMmPerHour = 0;
        Sim windy = freshFire(100, 70);
        windy.island.windKmh = 40;
        windy.island.rainMmPerHour = 0;
        Sim rainy = freshFire(100, 70);
        rainy.island.windKmh = 10;
        rainy.island.rainMmPerHour = 10;
        System.out.println("Burn multiplier: calm=" + String.format("%.2f", Fire.burnMultiplier(calm))
                + ", wind 40=" + String.format("%.2f", Fire.burnMultiplier(windy))
                + ", rain 10mm/h=" + String.format("%.2f", Fire.burnMultiplier(rainy)));
        check(Math.abs(Fire.burnMultiplier(calm) - 1.08) < 0.01, "calm burn multiplier wrong");
        check(Fire.burnMultiplier(windy) > 1.6, "wind does not speed the burn");
        check(Fire.burnMultiplier(rainy) > 2.0, "rain does not speed the burn");
        // Fuel over 6 hours, storm vs calm (same seed, forced weather).
        double calmFuel = fuelAfterHours(20261127L, false);
        double stormFuel = fuelAfterHours(20261127L, true);
        System.out.println("Fuel after 6h from 100: calm=" + String.format("%.1f", calmFuel)
                + ", storm=" + String.format("%.1f", stormFuel));
        check(stormFuel < calmFuel - 5, "storm did not burn fuel faster");
        // A storm can kill the fire: 200 forced storm-hours, re-lit each time.
        Sim sim = Sim.create(20261127L, 1795737600000L);
        int kills = 0;
        for (int i = 0; i < 200; i++) {
            sim.island.fireLit = true;
            sim.island.fireFuel = 80;
            sim.island.fireIntensity = 80;
            sim.island.storm = true;
            sim.island.rainMmPerHour = 20;
            Fire.hourlyFire(sim);
            if (!sim.island.fireLit) kills++;
        }
        System.out.println("Storm killed the fire in " + kills + " of 200 forced storm-hours"
                + " (expect ~10 at 5%/hour)");
        check(kills >= 3 && kills <= 25, "storm-kill rate off: " + kills + "/200");
        check(countLog(sim, "storm killed the fire") == kills, "storm-kill log lines mismatch");
    }

    /** Fuel left after 6 hours from a full fire, calm or forced storm.
     *  Ticks minute by minute with the weather re-asserted each tick, so
     *  the hourly weather update cannot undo the staging. */
    private static double fuelAfterHours(long seed, boolean storm) {
        Sim sim = Sim.create(seed, 1795737600000L);
        sim.island.fireLit = true;
        sim.island.fireFuel = 100;
        sim.island.fireIntensity = 70;
        for (int m = 0; m < 6 * 60; m++) {
            if (storm) {
                sim.island.storm = true;
                sim.island.rainMmPerHour = 20;
                sim.island.windKmh = 60;
            } else {
                sim.island.storm = false;
                sim.island.rainMmPerHour = 0;
                sim.island.windKmh = 5;
            }
            // A storm-kill mid-run would stop the burn and spoil the
            // comparison, so re-light before each tick (the kill roll
            // itself is measured separately, below).
            sim.island.fireLit = true;
            sim.tick();
        }
        return sim.island.fireFuel;
    }

    // ----------------------------------------------------------------- H23

    private static void h23FireSpread() {
        System.out.println("=== H23 fire spread ===");
        // Staged: roaring fire, dry wind, a lean-to at camp.
        Sim sim = Sim.create(20261127L, 1795737600000L);
        sim.island.structures.add(new Structure(Types.StructureType.LEAN_TO, Types.Place.BEACH, 0,
                "a lean-to of branches and leaves"));
        int spreads = 0;
        int structuresLost = 0;
        for (int i = 0; i < 10000; i++) {
            sim.island.fireLit = true;
            sim.island.fireFuel = 90;
            sim.island.fireIntensity = 95;
            sim.island.rainMmPerHour = 0;
            sim.island.humidity = 70;
            sim.island.windKmh = 40;
            int before = sim.island.structures.size();
            Fire.maybeSpread(sim);
            if (sim.island.fireIntensity < 95 - 30) spreads++; // spread spends 35 intensity
            if (sim.island.structures.size() < before) structuresLost++;
            // Rebuild the lean-to if it burned, so later trials still have a target.
            if (sim.island.structures.isEmpty()) {
                sim.island.structures.add(new Structure(Types.StructureType.LEAN_TO,
                        Types.Place.BEACH, sim.elapsedMinutes, "a lean-to of branches and leaves"));
            }
        }
        System.out.println("Spreads in 10000 dry/windy/roaring hours: " + spreads
                + " (expect ~5 at 0.0004*1.36*1.33/hr); shelters lost: " + structuresLost);
        check(spreads >= 1 && spreads <= 20, "spread rate off: " + spreads + "/10000");
        check(countLog(sim, "jumped to") + countLog(sim, "sparks into") == spreads,
                "spread log lines mismatch");
        // Wet, calm, or low fire: no spread at all.
        Sim wet = Sim.create(20261127L, 1795737600000L);
        int wetSpreads = 0;
        for (int i = 0; i < 10000; i++) {
            wet.island.fireLit = true;
            wet.island.fireIntensity = 95;
            wet.island.rainMmPerHour = 5;
            wet.island.humidity = 90;
            wet.island.windKmh = 40;
            double before = wet.island.fireIntensity;
            Fire.maybeSpread(wet);
            if (wet.island.fireIntensity < before - 30) wetSpreads++;
        }
        System.out.println("Spreads in 10000 wet hours: " + wetSpreads + " (expect 0)");
        check(wetSpreads == 0, "fire spread in the rain: " + wetSpreads);
    }

    // ----------------------------------------------------------------- H17

    private static void h17Skills() {
        System.out.println("=== H17 skills: SWIMMING, PRESERVING, decay ===");
        // SWIMMING grows from the reachable wash activity.
        Sim swim = Sim.create(20261127L, 1795737600000L);
        Person maya = swim.getPerson(1);
        double swimBefore = maya.skill(Types.Skill.SWIMMING);
        maya.activity = Types.Activity.SWIM;
        maya.activityMinutesLeft = 1;
        swim.advance(1);
        double swimAfter = maya.skill(Types.Skill.SWIMMING);
        System.out.println("SWIMMING after one wash: " + swimBefore + " -> "
                + String.format("%.2f", swimAfter) + " (attempts "
                + maya.skillAttempts[Types.Skill.SWIMMING.ordinal()] + ")");
        check(swimAfter > swimBefore, "SWIMMING did not grow from swimming");
        // PRESERVING grows from drying and salting real food (I11), not
        // from cooking — the interim cooking wire was retired by the
        // island-systems agent (see SaltAndPreserving.dryFood and the
        // comment in Agent.resolveCook). Probe the real wire: DRY_FOOD.
        Sim dry = Sim.create(20261127L, 1795737600000L);
        Person grace = dry.getPerson(6);
        double presBefore = grace.skill(Types.Skill.PRESERVING);
        dry.island.foodStores.add(new FoodItem(Types.FoodKind.FISH_RAW, 2,
                dry.elapsedMinutes + 1440));
        grace.activity = Types.Activity.DRY_FOOD;
        grace.activityMinutesLeft = 1;
        dry.advance(1);
        double presAfter = grace.skill(Types.Skill.PRESERVING);
        System.out.println("PRESERVING after drying fish: " + presBefore + " -> "
                + String.format("%.2f", presAfter));
        check(presAfter > presBefore, "PRESERVING did not grow from drying");
        // Decay: a skill at 40, untouched for 60 days, fades 0.05/day.
        // Isolated: call the daily pass directly while stepping the clock,
        // so no live activity can re-practise the skill mid-test. (The
        // clock must first be 60 days in, or "60 days ago" is a negative
        // minute — the "never practised" sentinel — and nothing decays.)
        Sim decay = Sim.create(20261127L, 1795737600000L);
        decay.elapsedMinutes = 60L * Sim.DAY_MINUTES;
        Person frank = decay.getPerson(0);
        frank.skills[Types.Skill.FISHING.ordinal()] = 40;
        frank.skillLastPracticedMinute[Types.Skill.FISHING.ordinal()] = 0;
        for (int d = 0; d < 30; d++) {
            decay.elapsedMinutes += Sim.DAY_MINUTES;
            Skills.dailyDecay(decay);
        }
        double decayed = frank.skill(Types.Skill.FISHING);
        System.out.println("FISHING 40, untouched 60 days, after 30 more days: "
                + String.format("%.2f", decayed) + " (expect exactly 38.50)");
        check(Math.abs(decayed - 38.5) < 0.001, "unused skill decay wrong: " + decayed);
        // A skill practised yesterday does not decay.
        Sim fresh = Sim.create(20261127L, 1795737600000L);
        Person rosa = fresh.getPerson(4);
        rosa.skills[Types.Skill.FORAGING.ordinal()] = 20;
        rosa.skillLastPracticedMinute[Types.Skill.FORAGING.ordinal()] = fresh.elapsedMinutes;
        for (int d = 0; d < 5; d++) {
            fresh.elapsedMinutes += Sim.DAY_MINUTES;
            Skills.dailyDecay(fresh);
        }
        double kept = rosa.skill(Types.Skill.FORAGING);
        System.out.println("FORAGING 20, practised yesterday, after 5 days: "
                + String.format("%.2f", kept) + " (no decay inside the 14-day grace)");
        check(kept >= 20 - 0.001, "recently used skill decayed: " + kept);
    }

    // -------------------------------------------------------------- live run

    private static void liveRun() {
        System.out.println("=== Live 60-day run (seed 20261127) ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        sim.advance(60 * Sim.DAY_MINUTES);
        System.out.println("Alive: " + sim.aliveCount() + "/" + sim.people.size()
                + " | log entries: " + sim.log.size()
                + " | fire: " + Fire.fireSummary(sim) + " (intensity " + (int) sim.island.fireIntensity + ")");
        System.out.println("Clothes log: falling-apart=" + countLog(sim, "falling apart")
                + ", gave-out=" + countLog(sim, "gave out")
                + ", wove-new=" + countLog(sim, "wove a new")
                + ", nothing-left=" + countLog(sim, "nothing left to wear"));
        System.out.println("Tool log: wearing-out=" + countLog(sim, "wearing out")
                + ", bad-shape=" + countLog(sim, "bad shape")
                + ", broke=" + countLog(sim, "broke. It is useless")
                + ", patched-up=" + countLog(sim, "patched up"));
        System.out.println("Fire log: embers=" + countLog(sim, "burned down to embers")
                + ", roaring=" + countLog(sim, "burning strong")
                + ", storm-killed=" + countLog(sim, "storm killed the fire")
                + ", spread=" + (countLog(sim, "jumped to") + countLog(sim, "sparks into")));
        System.out.println("Skill log: feel-going=" + countLog(sim, "feel of it is going"));
        double maxSwim = 0, maxPres = 0;
        int garments = 0;
        double minGarmentCond = 100;
        for (Person p : sim.people) {
            if (!p.alive) continue;
            maxSwim = Math.max(maxSwim, p.skill(Types.Skill.SWIMMING));
            maxPres = Math.max(maxPres, p.skill(Types.Skill.PRESERVING));
            garments += p.garments.size();
            for (Garment g : p.garments) minGarmentCond = Math.min(minGarmentCond, g.condition);
        }
        System.out.println("Best SWIMMING in camp: " + String.format("%.1f", maxSwim)
                + " | best PRESERVING: " + String.format("%.1f", maxPres));
        System.out.println("Garments left on the living: " + garments
                + " | worst garment condition: " + String.format("%.1f", minGarmentCond));
        Map<Types.ToolType, Integer> tools = new HashMap<>();
        for (Tool t : sim.island.tools) tools.merge(t.type, 1, Integer::sum);
        System.out.println("Tools in camp: " + sim.island.tools.size() + " " + tools
                + " | " + ToolWear.describeTools(sim));
        check(maxSwim > 0, "nobody learned any SWIMMING in 60 days");
        check(maxPres > 0, "nobody learned any PRESERVING in 60 days");
        check(countLog(sim, "wearing out") + countLog(sim, "bad shape")
                + countLog(sim, "broke. It is useless") > 0, "no tool wear visible in 60 days");
    }

    // -------------------------------------------------------------- migration

    private static void migration() throws Exception {
        System.out.println("=== v1.4.0 save migration ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        sim.advance(30 * Sim.DAY_MINUTES);
        @SuppressWarnings("unchecked")
        Map<String, Object> map = sim.toJsonMap();
        // A v1.4.0 save has no "garments" and no "skillLastPracticed" keys.
        for (Object o : (List<Object>) map.get("people")) {
            Map<String, Object> pm = (Map<String, Object>) o;
            pm.remove("garments");
            pm.remove("skillLastPracticed");
        }
        Sim loaded = Sim.fromJsonMap(map);
        int garments = 0;
        for (Person p : loaded.people) garments += p.garments.size();
        System.out.println("Migrated save: " + loaded.people.size() + " people, "
                + garments + " garments seeded (arrival outfits), log " + loaded.log.size());
        check(garments > 0, "migration left the cast naked");
        for (Person p : loaded.people) {
            if (p.ageYears == 0) continue;
            check(!p.garments.isEmpty(), "migrated castaway has no clothes: " + p.fullName());
        }
        loaded.advance(Sim.DAY_MINUTES);
        System.out.println("Migrated world advanced another day OK (log " + loaded.log.size() + ").");
    }

    // ---------------------------------------------------------------- helpers

    private static int countLog(Sim sim, String needle) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text.contains(needle)) n++;
        }
        return n;
    }

    private static String lastLogContaining(Sim sim, String needle) {
        String found = "";
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text.contains(needle)) found = e.text;
        }
        return found;
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            failures++;
            System.out.println("  CHECK FAILED: " + message);
        }
    }
}

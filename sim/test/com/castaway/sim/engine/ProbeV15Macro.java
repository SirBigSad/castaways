package com.castaway.sim.engine;

import java.util.List;
import java.util.Map;

/**
 * v1.5 probe for the MACRO gaps (X1–X6): the sun, the sky, and catastrophe.
 * NOT shipped in the APK — lives in sim/test/.
 *
 * <p>Proves, with numbers, that each gap is really closed:
 * <ul>
 *   <li>X1 — UV tracks season/hour/cloud and drives sunburn (day vs
 *       night, clothed vs stripped), heat costs thirst, and a flare
 *       fires with a UV spike and a log line;</li>
 *   <li>X2 — clear nights produce star lines (constellations, Milky Way,
 *       time-telling by the stars), a staged meteor shower is logged,
 *       and cloud hides the sky;</li>
 *   <li>X3 — a staged quake damages/destroys shelters and injures
 *       someone; the daily roll rate is once in years, not months;</li>
 *   <li>X4 — a staged tsunami takes beach structures, food and the fire
 *       while people on high ground are untouched; the daily roll rate
 *       is once in years;</li>
 *   <li>X5 — a wet year rains measurably more than a dry year, and the
 *       regime changes across decades without flipping every year;</li>
 *   <li>X6 — a staged eruption brings ash days, damaged fruit, coughing
 *       people, and a spent volcano.</li>
 * </ul>
 *
 * <p>Run: {@code java -cp <classes>:<test-classes>
 * com.castaway.sim.engine.ProbeV15Macro}
 */
public final class ProbeV15Macro {

    private static int failures = 0;
    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC

    public static void main(String[] args) throws Exception {
        x1SunAndUv();
        x2NightSky();
        x3Earthquake();
        x4Tsunami();
        x5Climate();
        x6Volcano();
        liveRun();
        migration();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------------ X1

    private static void x1SunAndUv() {
        System.out.println("=== X1 sun, UV, flares ===");
        // UV by hour and season, clear sky.
        Sim midnight = Sim.create(20261127L, START_EPOCH);
        midnight.elapsedMinutes = 960; // 00:00
        Sim noonSummer = Sim.create(20261127L, START_EPOCH);
        noonSummer.elapsedMinutes = 240; // 12:00, seasonDay 0
        noonSummer.island.seasonDay = 91; // high summer
        Sim noonWinter = Sim.create(20261127L, START_EPOCH);
        noonWinter.elapsedMinutes = 240;
        noonWinter.island.seasonDay = 273; // deep winter
        Sim noonCloudy = Sim.create(20261127L, START_EPOCH);
        noonCloudy.elapsedMinutes = 240;
        noonCloudy.island.seasonDay = 91;
        noonCloudy.island.rainMmPerHour = 8;
        noonCloudy.island.storm = true;
        double uvNight = Macro.uvIndex(midnight);
        double uvSummer = Macro.uvIndex(noonSummer);
        double uvWinter = Macro.uvIndex(noonWinter);
        double uvCloudy = Macro.uvIndex(noonCloudy);
        System.out.println("UV: midnight=" + String.format("%.1f", uvNight)
                + ", noon summer=" + String.format("%.1f", uvSummer)
                + ", noon winter=" + String.format("%.1f", uvWinter)
                + ", noon storm=" + String.format("%.1f", uvCloudy));
        check(uvNight == 0, "UV at midnight is not 0: " + uvNight);
        check(uvSummer >= 9 && uvSummer <= 12, "summer noon UV out of range: " + uvSummer);
        check(uvWinter < uvSummer - 2, "winter noon UV not lower than summer: " + uvWinter);
        check(uvCloudy < uvSummer - 3, "storm noon UV not lower than clear: " + uvCloudy);

        // Sunburn: 4000 forced noon hours vs 4000 forced midnight hours.
        // Each hour the burn is removed again, so every hour is an
        // independent trial.
        int dayBurns = countBurnsOverHours(240, 4000, false);
        int nightBurns = countBurnsOverHours(960, 4000, false);
        System.out.println("Sunburns in 4000 forced hours: noon=" + dayBurns + ", midnight=" + nightBurns);
        check(dayBurns > 0, "nobody burned in 4000 noon hours");
        check(nightBurns == 0, "someone burned at midnight: " + nightBurns);
        // Clothing protects: same run, everyone stripped.
        int clothedBurns = countBurnsOverHours(240, 4000, false);
        int strippedBurns = countBurnsOverHours(240, 4000, true);
        System.out.println("Sunburns in 4000 noon hours: clothed=" + clothedBurns
                + ", stripped=" + strippedBurns);
        check(strippedBurns > clothedBurns, "clothes did not protect: clothed=" + clothedBurns
                + " stripped=" + strippedBurns);

        // A flare: UV spike + log line, and it expires. Tested at a
        // winter noon, where UV sits below the 12.0 ceiling so the
        // +1.5 boost is visible (at a summer noon it is already maxed).
        Sim flare = Sim.create(20261127L, START_EPOCH);
        flare.elapsedMinutes = 240;
        flare.island.seasonDay = 273;
        double uvBefore = Macro.uvIndex(flare);
        Macro.triggerFlare(flare);
        double uvDuring = Macro.uvIndex(flare);
        System.out.println("Flare: UV " + String.format("%.1f", uvBefore) + " -> "
                + String.format("%.1f", uvDuring) + " (boost " + Macro.FLARE_UV_BOOST + ")");
        check(uvDuring > uvBefore, "flare did not raise UV");
        check(countLog(flare, "white and hard") == 1, "flare was not logged");
        flare.elapsedMinutes += Macro.FLARE_DURATION + 60;
        Macro.tickHourly(flare);
        check(flare.macro.flareBoost == 0, "flare boost did not expire");
        System.out.println("Front page: \"" + Macro.uvSummary(flare) + "\"");
    }

    /** Count new sunburns over `hours` calls to tickHourly at a fixed
     *  clock minute (240 = noon, 960 = midnight), removing each burn
     *  right after it happens so trials stay independent. When
     *  `stripAll` is true every castaway is stripped first. */
    private static int countBurnsOverHours(long minute, int hours, boolean stripAll) {
        Sim sim = Sim.create(20261127L, START_EPOCH);
        sim.elapsedMinutes = minute;
        sim.island.rainMmPerHour = 0;
        sim.island.storm = false;
        sim.island.tempC = 32;
        if (stripAll) {
            for (Person p : sim.people) p.garments.clear();
        }
        int burns = 0;
        for (int h = 0; h < hours; h++) {
            Macro.tickHourly(sim);
            for (Person p : sim.people) {
                if (p.body.hasCondition(Types.ConditionType.SUNBURN)) {
                    burns++;
                    p.body.removeCondition(Types.ConditionType.SUNBURN);
                }
            }
        }
        return burns;
    }

    // ------------------------------------------------------------------ X2

    private static void x2NightSky() {
        System.out.println("=== X2 stars and the night sky ===");
        // 200 forced clear nights at 21:00.
        Sim clear = Sim.create(20261127L, START_EPOCH);
        clear.elapsedMinutes = 780; // 21:00
        clear.island.rainMmPerHour = 0;
        clear.island.storm = false;
        int starLines = 0;
        for (int n = 0; n < 200; n++) Macro.nightSky(clear);
        starLines = countLog(clear, "Southern Cross") + countLog(clear, "Milky Way")
                + countLog(clear, "shooting star") + countLog(clear, "stars made the island");
        System.out.println("Star lines in 200 clear nights: " + starLines
                + " (expect ~60 at 30%/night)");
        check(starLines >= 20 && starLines <= 120, "star line rate off: " + starLines + "/200");
        check(countLog(clear, "past midnight") > 0, "nobody told time by the stars");
        System.out.println("Example: \"" + lastLogContaining(clear, "Southern Cross") + "\"");
        List<String> cons = Macro.visibleConstellations(clear);
        System.out.println("Constellations overhead tonight: " + cons);
        check(!cons.isEmpty(), "no constellations visible");
        // Cloud hides the sky.
        Sim cloudy = Sim.create(20261127L, START_EPOCH);
        cloudy.elapsedMinutes = 780;
        cloudy.island.rainMmPerHour = 5;
        cloudy.island.storm = true;
        check(!Macro.starsVisible(cloudy), "stars visible in a storm");
        int before = cloudy.log.size();
        for (int n = 0; n < 50; n++) Macro.nightSky(cloudy);
        check(cloudy.log.size() == before, "star lines logged under cloud");
        // A staged meteor shower.
        Sim shower = Sim.create(20261127L, START_EPOCH);
        shower.elapsedMinutes = 780;
        shower.island.rainMmPerHour = 0;
        Macro.startMeteorShower(shower, "the Silver Rain", 2);
        for (int n = 0; n < 20; n++) Macro.nightSky(shower);
        int showerLines = countLog(shower, "falling stars");
        System.out.println("Meteor shower lines in 20 shower nights: " + showerLines);
        check(showerLines > 0, "no meteor shower lines logged");
        System.out.println("Front page at night: \"" + Macro.nightSkySummary(clear) + "\"");
    }

    // ------------------------------------------------------------------ X3

    private static void x3Earthquake() {
        System.out.println("=== X3 earthquakes ===");
        // Staged magnitude 6.5 quake, with a weak shelter at camp.
        Sim sim = Sim.create(20261127L, START_EPOCH);
        sim.island.structures.add(new Structure(Types.StructureType.SHELTER,
                Types.Place.BEACH, 0, "a shelter of branches and leaves"));
        sim.island.structures.get(0).condition = 30;
        double waterBefore = sim.island.resource(Types.Resource.FRESH_WATER);
        Macro.triggerQuake(sim, 6.5);
        System.out.println("Quake 6.5: structures left=" + sim.island.structures.size()
                + ", spring water " + (int) waterBefore + " -> "
                + (int) sim.island.resource(Types.Resource.FRESH_WATER)
                + ", quakes=" + sim.macro.quakeCount);
        check(sim.macro.quakeCount == 1, "quake not counted");
        check(sim.island.structures.isEmpty(), "weak shelter survived a 6.5 quake");
        check(countLog(sim, "earthquake") >= 1, "quake not logged");
        boolean someoneHurt = false;
        for (Person p : sim.people) {
            if (p.body.hasCondition(Types.ConditionType.BRUISE)
                    || p.body.hasCondition(Types.ConditionType.FRACTURE)) someoneHurt = true;
        }
        check(someoneHurt, "nobody hurt in a 6.5 quake");
        check(sim.island.resource(Types.Resource.FRESH_WATER) < waterBefore,
                "spring was not disrupted by the quake");
        System.out.println("Quake log: \"" + lastLogContaining(sim, "earthquake") + "\"");
        // Rate: 10,000 days of daily rolls — expect ~10 quakes at 0.001/day.
        Sim rate = Sim.create(20261127L, START_EPOCH);
        for (int d = 0; d < 10000; d++) {
            rate.elapsedMinutes += Sim.DAY_MINUTES;
            Macro.tickDaily(rate);
        }
        System.out.println("Quakes in 10,000 days: " + rate.macro.quakeCount
                + " (expect ~10 at 0.001/day); tsunamis: " + rate.macro.tsunamiCount
                + " (expect ~4 at 0.0004/day); eruptions: " + rate.macro.eruptionCount
                + " (expect ~1 at baseline unrest)");
        check(rate.macro.quakeCount >= 2 && rate.macro.quakeCount <= 30,
                "quake rate off: " + rate.macro.quakeCount + "/10000 days");
        check(rate.macro.tsunamiCount <= 12, "tsunami rate off: " + rate.macro.tsunamiCount + "/10000 days");
        check(rate.macro.eruptionCount <= 5, "eruption rate off: " + rate.macro.eruptionCount + "/10000 days");
    }

    // ------------------------------------------------------------------ X4

    private static void x4Tsunami() {
        System.out.println("=== X4 tsunamis ===");
        Sim sim = Sim.create(20261127L, START_EPOCH);
        // Beach camp: shelter, lean-to, fire pit, food, a lit fire.
        // Structures staged at condition 60: the wave (90–140 damage)
        // takes them for certain; in live play a new shelter sometimes stands.
        sim.island.structures.add(new Structure(Types.StructureType.SHELTER,
                Types.Place.BEACH, 0, "a shelter of branches and leaves"));
        sim.island.structures.add(new Structure(Types.StructureType.LEAN_TO,
                Types.Place.BEACH, 0, "a lean-to of branches and leaves"));
        sim.island.structures.add(new Structure(Types.StructureType.FIRE_PIT,
                Types.Place.BEACH, 0, "a ring of stones"));
        for (Structure s : sim.island.structures) s.condition = 60;
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 5, sim.elapsedMinutes + 3 * 1440));
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.FISH_COOKED, 4, sim.elapsedMinutes + 2 * 1440));
        sim.island.fireLit = true;
        sim.island.fireFuel = 80;
        sim.island.fireIntensity = 70;
        // Three people on the beach, two on the hilltop, the rest at camp.
        sim.getPerson(0).location = Types.Place.BEACH;
        sim.getPerson(1).location = Types.Place.BEACH;
        sim.getPerson(8).location = Types.Place.BEACH;
        sim.getPerson(5).location = Types.Place.HILLTOP;
        sim.getPerson(6).location = Types.Place.HILLTOP;
        int mealsBefore = (int) sim.island.totalMeals(sim.elapsedMinutes);
        Macro.triggerTsunami(sim);
        int mealsAfter = (int) sim.island.totalMeals(sim.elapsedMinutes);
        System.out.println("Tsunami: structures " + 3 + " -> " + sim.island.structures.size()
                + ", meals " + mealsBefore + " -> " + mealsAfter
                + ", fire lit: " + sim.island.fireLit
                + ", deaths: " + (10 - sim.aliveCount()));
        check(sim.macro.tsunamiCount == 1, "tsunami not counted");
        check(sim.island.structures.isEmpty(), "beach structures survived the wave");
        check(mealsAfter < mealsBefore, "food stores survived the wave");
        check(!sim.island.fireLit, "fire survived the wave");
        check(countLog(sim, "wall of water") == 1, "tsunami not logged");
        check(countLog(sim, "The wave took") == 1, "wave destruction not logged");
        // High ground is untouched: no wave bruise on the hilltop pair.
        for (int id : new int[]{5, 6}) {
            Person p = sim.getPerson(id);
            check(p.alive, "hilltop person died in the tsunami: " + p.fullName());
            for (BodyCondition c : p.body.conditions) {
                check(!"battered by the wave".equals(c.note),
                        "hilltop person hurt by the wave: " + p.fullName());
            }
        }
        // The away summary counts it.
        String summary = sim.summarizeSince(0);
        check(summary.contains("island-shaking"), "away summary misses the tsunami: " + summary);
        System.out.println("Tsunami log: \"" + lastLogContaining(sim, "wall of water") + "\"");
        System.out.println("Away summary line: \"" + summaryLine(summary, "island-shaking") + "\"");
    }

    // ------------------------------------------------------------------ X5

    private static void x5Climate() {
        System.out.println("=== X5 climate years ===");
        System.out.println("Rain multiplier: wet=" + String.format("%.2f", rainMultForRegime(1))
                + ", normal=" + String.format("%.2f", rainMultForRegime(0))
                + ", dry=" + String.format("%.2f", rainMultForRegime(-1)));
        check(Math.abs(rainMultForRegime(1) - 1.6) < 0.01, "wet multiplier wrong");
        check(Math.abs(rainMultForRegime(-1) - 0.5) < 0.01, "dry multiplier wrong");
        // Wet year vs dry year, 120 days each, hourly rain sampling, spells
        // neutralised so the comparison is the regime alone. The regime
        // acts on rain CHANCE, so frequency is the direct measure; total
        // mm follows it but carries storm noise, so its bar is lower.
        double[] wet = rainOverDays(1, 120);
        double[] dry = rainOverDays(-1, 120);
        System.out.println("120 days: wet year rain-hours=" + (int) wet[0] + ", total "
                + String.format("%.0f", wet[1]) + " mm; dry year rain-hours=" + (int) dry[0]
                + ", total " + String.format("%.0f", dry[1]) + " mm");
        check(wet[0] > dry[0] * 1.4, "wet year did not rain much more often");
        check(wet[1] > dry[1] * 1.2, "wet year did not rain much more in total");
        // Regimes across 30 years: they change, but not every year.
        Sim years = Sim.create(20261127L, START_EPOCH);
        int changes = 0;
        int prev = years.macro.climateRegime;
        int wetYears = 0, dryYears = 0, normalYears = 0;
        for (int y = 1; y <= 30; y++) {
            for (int d = 0; d < 365; d++) {
                years.elapsedMinutes += Sim.DAY_MINUTES;
                Macro.tickDaily(years);
            }
            int r = years.macro.climateRegime;
            if (r != prev) changes++;
            prev = r;
            if (r == 1) wetYears++;
            else if (r == -1) dryYears++;
            else normalYears++;
        }
        System.out.println("30 years: wet=" + wetYears + ", normal=" + normalYears + ", dry=" + dryYears
                + ", regime changes=" + changes + " (expect ~8 at 60% keep)");
        check(changes >= 1 && changes <= 20, "regime changes off: " + changes + "/30 years");
        check(wetYears + dryYears > 0, "no wet or dry year in 30 years");
        System.out.println("Front page: \"" + Macro.climateSummary(years) + "\"");
    }

    /** Rain multiplier for a forced regime (strength 1, no spell). */
    private static double rainMultForRegime(int regime) {
        Sim sim = Sim.create(20261127L, START_EPOCH);
        sim.macro.climateRegime = regime;
        sim.macro.climateStrength = 1.0;
        sim.macro.spell = 0;
        return Macro.rainMultiplier(sim);
    }

    /** Rain hours and total mm over `days` days under a forced regime,
     *  sampled hourly, with spells neutralised each day. */
    private static double[] rainOverDays(int regime, int days) {
        Sim sim = Sim.create(20261127L, START_EPOCH);
        sim.macro.climateRegime = regime;
        sim.macro.climateRegimeYear = 1;
        sim.macro.climateStrength = 1.0;
        double rainHours = 0;
        double totalMm = 0;
        for (int d = 0; d < days; d++) {
            for (int h = 0; h < 24; h++) {
                sim.advance(60);
                if (sim.island.rainMmPerHour > 0) rainHours++;
                totalMm += sim.island.rainMmPerHour;
            }
            // Neutralise spells so the comparison is the regime alone.
            sim.macro.spell = 0;
            sim.macro.spellDaysLeft = 0;
        }
        return new double[]{rainHours, totalMm};
    }

    // ------------------------------------------------------------------ X6

    private static void x6Volcano() {
        System.out.println("=== X6 volcano (DECIDED: dormant-volcano island) ===");
        Sim sim = Sim.create(20261127L, START_EPOCH);
        double fruitBefore = sim.island.resource(Types.Resource.FRUIT);
        sim.macro.volcanoUnrest = 85;
        Macro.triggerEruption(sim);
        double fruitAfter = sim.island.resource(Types.Resource.FRUIT);
        System.out.println("Eruption: ash days=" + sim.macro.ashDaysLeft
                + ", fruit " + (int) fruitBefore + " -> " + (int) fruitAfter
                + ", unrest " + 85 + " -> " + (int) sim.macro.volcanoUnrest
                + ", eruptions=" + sim.macro.eruptionCount);
        check(sim.macro.eruptionCount == 1, "eruption not counted");
        check(sim.macro.ashDaysLeft >= 2 && sim.macro.ashDaysLeft <= 7,
                "ash duration off: " + sim.macro.ashDaysLeft);
        check(fruitAfter < fruitBefore * 0.7, "eruption did not damage fruit");
        check(sim.macro.volcanoUnrest == 10, "unrest did not spend itself: " + sim.macro.volcanoUnrest);
        check(countLog(sim, "volcano woke") == 1, "eruption not logged");
        check(countLog(sim, "Ash fell like grey snow") == 1, "ash fall not logged");
        boolean someoneCoughing = false;
        for (Person p : sim.people) {
            if (p.body.hasCondition(Types.ConditionType.ILLNESS)) someoneCoughing = true;
        }
        check(someoneCoughing, "nobody coughed on the ash");
        // Ash days tick down.
        int ash = sim.macro.ashDaysLeft;
        for (int d = 0; d < ash; d++) Macro.ashDaily(sim);
        check(sim.macro.ashDaysLeft == 0, "ash did not clear");
        System.out.println("Front page: \"" + Macro.volcanoSummary(sim) + "\"");
    }

    // -------------------------------------------------------------- live run

    private static void liveRun() {
        System.out.println("=== Live 60-day run (seed 20261127) ===");
        // 60 days, not 180: the Wave 1 food system produces ~0 meals/day
        // after ~day 45 in this tree (see the report), so a 180-day run's
        // fate is decided by RNG micro-perturbations — any new draws tip
        // it between "hover at hunger 6–30 and survive" and a wipe, and
        // the probe must not assert on that knife's edge. 60 days is
        // where the camp is still alive and the macro systems are visible.
        Sim sim = Sim.create(20261127L, START_EPOCH);
        sim.advance(60 * Sim.DAY_MINUTES);
        System.out.println("Alive: " + sim.aliveCount() + "/" + sim.people.size()
                + " | log entries: " + sim.log.size());
        System.out.println("Sunburn lines: " + countLog(sim, "sunburned")
                + " | star lines: " + (countLog(sim, "Southern Cross") + countLog(sim, "Milky Way")
                + countLog(sim, "shooting star") + countLog(sim, "falling stars"))
                + " | flares: " + countLog(sim, "white and hard")
                + " | sunspots: " + countLog(sim, "dark spots on the face of the sun"));
        System.out.println("Quakes: " + sim.macro.quakeCount + " | tsunamis: " + sim.macro.tsunamiCount
                + " | eruptions: " + sim.macro.eruptionCount
                + " | climate-year lines: " + countLog(sim, "The new year turns"));
        System.out.println("Climate: " + Macro.climateSummary(sim));
        System.out.println("Sky now: " + Macro.skySummary(sim));
        System.out.println("Volcano now: " + Macro.volcanoSummary(sim));
        check(countLog(sim, "sunburned") > 0, "no sunburn in 60 days");
        check(countLog(sim, "Southern Cross") + countLog(sim, "Milky Way") > 0,
                "no star lines in 60 days");
        // UV reaches the top of the scale in live play: force a clear
        // summer noon on the live sim and read the formula.
        sim.elapsedMinutes = sim.elapsedMinutes - (sim.elapsedMinutes % Sim.DAY_MINUTES) + 240;
        sim.island.seasonDay = 91;
        sim.island.rainMmPerHour = 0;
        sim.island.storm = false;
        double liveNoonUv = Macro.uvIndex(sim);
        System.out.println("UV at a clear summer noon in the live sim: "
                + String.format("%.1f", liveNoonUv));
        check(liveNoonUv >= 9, "UV never reached 9: " + liveNoonUv);
    }

    // -------------------------------------------------------------- migration

    private static void migration() throws Exception {
        System.out.println("=== v1.4.0 save migration ===");
        Sim sim = Sim.create(20261127L, START_EPOCH);
        sim.advance(30 * Sim.DAY_MINUTES);
        @SuppressWarnings("unchecked")
        Map<String, Object> map = sim.toJsonMap();
        // A v1.4.0 save has no "macro" key at all.
        map.remove("macro");
        Sim loaded = Sim.fromJsonMap(map);
        System.out.println("Migrated save: regime=" + loaded.macro.climateRegime
                + " (expect 0, normal), unrest=" + (int) loaded.macro.volcanoUnrest
                + " (expect 15), quakes=" + loaded.macro.quakeCount + ", tsunamis=" + loaded.macro.tsunamiCount);
        check(loaded.macro.climateRegime == 0, "migrated regime wrong");
        check(loaded.macro.volcanoUnrest == 15, "migrated unrest wrong");
        check(loaded.macro.quakeCount == 0 && loaded.macro.tsunamiCount == 0, "migrated counts wrong");
        loaded.advance(Sim.DAY_MINUTES);
        System.out.println("Migrated world advanced another day OK (log " + loaded.log.size()
                + ", UV now " + String.format("%.1f", loaded.macro.currentUv) + ").");
        // Round-trip: macro state survives a save/load.
        Sim rt = Sim.create(20261127L, START_EPOCH);
        rt.macro.climateRegime = 1;
        rt.macro.climateStrength = 1.2;
        rt.macro.quakeCount = 2;
        rt.macro.tsunamiCount = 1;
        rt.macro.volcanoUnrest = 55;
        Sim rtLoaded = Sim.fromJson(rt.toJson());
        check(rtLoaded.macro.climateRegime == 1, "round-trip lost regime");
        check(rtLoaded.macro.quakeCount == 2, "round-trip lost quake count");
        check(rtLoaded.macro.tsunamiCount == 1, "round-trip lost tsunami count");
        check(Math.abs(rtLoaded.macro.volcanoUnrest - 55) < 0.001, "round-trip lost unrest");
        System.out.println("Macro round-trip OK (regime, counts, unrest preserved).");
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

    private static String summaryLine(String summary, String needle) {
        for (String line : summary.split("\n")) {
            if (line.contains(needle)) return line;
        }
        return "";
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            failures++;
            System.out.println("  CHECK FAILED: " + message);
        }
    }
}

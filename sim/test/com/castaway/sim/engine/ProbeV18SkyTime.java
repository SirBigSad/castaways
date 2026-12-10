package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * v1.8 group 2 probe: sky and deep time (SkyTime).
 *
 * <p>Staged checks (each system forced to fire), live counts (3 seeds x
 * 365d), a navigation measurement (Monte Carlo through the trip-roll
 * mirror, same rolls both arms), a staged 50-year proof (the daily tick
 * driven 18,250 times with the clock advanced — every long-cycle state
 * moves only in tickDaily, so this IS the 50-year behaviour of the
 * group; a real minute-by-minute 50-year advance is not run in-probe
 * because a single 365-day advance already takes minutes on this box),
 * save/load + old-save migration, determinism, a uniqueness spot check,
 * and a 24h catch-up timing. Run on a copy of the tree with
 * V18_G2_SKY_TIME flipped true (the real tree ships the flag false
 * until integration):
 * {@code cd sim && javac --release 17 -d /tmp/v18sky $(find src test -name '*.java')
 * && java -cp /tmp/v18sky com.castaway.sim.engine.ProbeV18SkyTime}
 *
 * <p>NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeV18SkyTime {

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

    /** True when any log entry's text contains the needle (case-insensitive:
     *  several sky lines open with a capitalised "Comet"/"Solstice"). */
    private static boolean logContains(Sim sim, String needle) {
        String n = needle.toLowerCase(java.util.Locale.US);
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.toLowerCase(java.util.Locale.US).contains(n)) return true;
        }
        return false;
    }

    /** Drive the daily tick directly at 09:00 on the given day number
     *  (staged checks that would otherwise need a long real advance). */
    private static void tickDay(Sim sim, int day) {
        sim.elapsedMinutes = (long) day * Sim.DAY_MINUTES + 540;
        sim.skyTime.tickDaily(sim);
    }

    public static void main(String[] args) throws Exception {
        stagedEclipse();
        stagedComet();
        stagedMeteor();
        stagedSolstice();
        stagedStorm();
        stagedVolcanoStir();
        stagedNewLand();
        stagedSeaLevel();
        stagedEpoch();
        stagedNavigation();
        liveCounts();
        navigationMeasurement();
        fiftyYearProof();
        saveLoadAndDeterminism();
        uniquenessSpotCheck();
        perf();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------ staged

    private static void stagedEclipse() {
        System.out.println("=== staged: eclipse (lunar + solar) ===");
        Sim sim = fresh(20261127L);
        sim.skyTime.nextLunarDay = 0;
        sim.skyTime.nextSolarDay = 1;
        sim.advance(3 * Sim.DAY_MINUTES);
        System.out.println("  eclipsesSeen=" + sim.skyTime.eclipsesSeen
                + " lastKind=" + sim.skyTime.lastEclipseKind
                + " nextLunar=" + sim.skyTime.nextLunarDay
                + " nextSolar=" + sim.skyTime.nextSolarDay);
        check(sim.skyTime.eclipsesSeen == 2, "lunar + solar eclipse fire on schedule (got "
                + sim.skyTime.eclipsesSeen + ")");
        check("solar".equals(sim.skyTime.lastEclipseKind), "last eclipse is the solar one");
        check(logContains(sim, "moon went") || logContains(sim, "moon eclipsed")
                || logContains(sim, "blood moon") || logContains(sim, "moon turned red")
                || logContains(sim, "moon darkened") || logContains(sim, "earth got between"),
                "a lunar eclipse line is in the log");
        check(logContains(sim, "sun went dark") || logContains(sim, "sun eclipsed")
                || logContains(sim, "moon crossed the sun") || logContains(sim, "moon ate the sun")
                || logContains(sim, "sun went out") || logContains(sim, "sun darkened")
                || logContains(sim, "sun a black") || logContains(sim, "solar eclipse"),
                "a solar eclipse line is in the log");
    }

    private static void stagedComet() {
        System.out.println("=== staged: comet appears, hangs, fades ===");
        Sim sim = fresh(20261127L);
        int appearedAt = -1;
        for (int d = 0; d < 1500 && !sim.skyTime.cometVisible; d++) {
            tickDay(sim, d);
            if (sim.skyTime.cometVisible) appearedAt = d;
        }
        System.out.println("  appeared day=" + appearedAt + " cometsSeen=" + sim.skyTime.cometsSeen
                + " name=" + sim.skyTime.cometName + " nightsLeft=" + sim.skyTime.cometNightsLeft);
        check(appearedAt >= 0, "a comet appears within 1500 daily ticks (0 in 1500 days)");
        check(sim.skyTime.cometsSeen == 1, "comet counted once on appearance");
        check(sim.skyTime.cometName != null && !sim.skyTime.cometName.isEmpty(),
                "the comet has a name");
        check(logContains(sim, "comet") || logContains(sim, "tailed star"),
                "a comet first-sighting line is in the log");
        int nights = sim.skyTime.cometNightsSeen;
        for (int d = appearedAt + 1; d < appearedAt + 40 && sim.skyTime.cometVisible; d++) tickDay(sim, d);
        System.out.println("  nightsSeen=" + sim.skyTime.cometNightsSeen + " (was " + nights
                + ") visible=" + sim.skyTime.cometVisible);
        check(!sim.skyTime.cometVisible, "the comet fades within 40 days of appearing");
        check(sim.skyTime.cometNightsSeen >= 14, "the comet hangs for weeks (>= 14 nights, got "
                + sim.skyTime.cometNightsSeen + ")");
        check(logContains(sim, "comet is gone") || logContains(sim, "comet has faded")
                || logContains(sim, "No comet") || logContains(sim, "tailed star is gone"),
                "a comet farewell line is in the log");
    }

    private static void stagedMeteor() {
        System.out.println("=== staged: meteor shower, named after the season ===");
        Sim sim = fresh(20261127L);
        sim.skyTime.nextMeteorDay = 0;
        sim.advance(5 * Sim.DAY_MINUTES);
        System.out.println("  showers=" + sim.skyTime.meteorShowers
                + " name=" + sim.skyTime.lastShowerName
                + " nightsLeft=" + sim.skyTime.showerNightsLeft);
        check(sim.skyTime.meteorShowers == 1, "a meteor shower fires on schedule (got "
                + sim.skyTime.meteorShowers + ")");
        check(sim.skyTime.lastShowerName.startsWith("the ")
                && (sim.skyTime.lastShowerName.contains("Season")),
                "the shower is named after the season (" + sim.skyTime.lastShowerName + ")");
        check(sim.skyTime.showerNightsLeft == 0, "the shower ends after its nights");
        check(logContains(sim, sim.skyTime.lastShowerName), "the shower name is in the log");
        check(logContains(sim, "shower has passed") || logContains(sim, "is over")
                || logContains(sim, "No more meteors"), "a shower farewell line is in the log");
    }

    private static void stagedSolstice() {
        System.out.println("=== staged: solstices as holy days ===");
        Sim sim = fresh(20261127L);
        tickDay(sim, 171);
        System.out.println("  after June: solstices=" + sim.skyTime.solsticesHeld
                + " name=" + sim.skyTime.lastSolsticeName);
        check(sim.skyTime.solsticesHeld == 1, "the June solstice fires (got "
                + sim.skyTime.solsticesHeld + ")");
        check("the long day".equals(sim.skyTime.lastSolsticeName), "June is the long day");
        check(logContains(sim, "solstice"), "a solstice line is in the log");
        tickDay(sim, 354);
        System.out.println("  after December: solstices=" + sim.skyTime.solsticesHeld
                + " name=" + sim.skyTime.lastSolsticeName);
        check(sim.skyTime.solsticesHeld == 2, "the December solstice fires (got "
                + sim.skyTime.solsticesHeld + ")");
        check("the long night".equals(sim.skyTime.lastSolsticeName), "December is the long night");
        // FaithArt hook, read-only: a camp that has sung marks the holy
        // day with song. (FaithArt state is read, never written, here.)
        Sim sim2 = fresh(20261128L);
        sim2.faithArt.songs = 3;
        tickDay(sim2, 171);
        check(logContains(sim2, "sang") || logContains(sim2, "singing"),
                "a singing camp marks the solstice with song");
        System.out.println("  faithArt hook: songs=3 -> solstice line mentions singing");
    }

    private static void stagedStorm() {
        System.out.println("=== staged: fifty-year storm ===");
        Sim sim = fresh(20261127L);
        sim.island.foodStores.add(new FoodItem(Types.FoodKind.MEAT, 30, Long.MAX_VALUE));
        sim.island.structures.add(new Structure(Types.StructureType.SHELTER,
                Types.Place.BEACH, 0, "a beach shelter"));
        Structure shelter = sim.island.structures.get(sim.island.structures.size() - 1);
        shelter.condition = 80;
        sim.island.fireLit = true;
        sim.island.fireFuel = 50;
        sim.island.fireIntensity = 50;
        double mealsBefore = sim.island.totalMeals(0);
        sim.skyTime.forceStorm(sim);
        // Direct daily tick (not a real advance): the storm's own effect
        // is measured exactly — a real advance would let the camp eat
        // and gather in the meantime and blur the halving.
        tickDay(sim, 0);
        double mealsAfter = sim.island.totalMeals(sim.elapsedMinutes);
        System.out.println("  stormsSurvived=" + sim.skyTime.stormsSurvived
                + " meals=" + mealsBefore + "->" + mealsAfter
                + " fireLit=" + sim.island.fireLit
                + " shelterCond=80->" + (int) shelter.condition);
        check(sim.skyTime.stormsSurvived == 1, "the fifty-year storm fires and counts (got "
                + sim.skyTime.stormsSurvived + ")");
        check(Math.abs(mealsAfter - mealsBefore / 2) < 1.0,
                "the storm takes about half the stored food (" + mealsBefore + "->" + mealsAfter + ")");
        check(!sim.island.fireLit, "the storm drowns the fire");
        check(shelter.condition <= 45, "the storm damages the beach shelter (80->"
                + (int) shelter.condition + ")");
        check(logContains(sim, "fifty-year storm") || logContains(sim, "great storm")
                || logContains(sim, "once-in-a-generation"),
                "a storm line is in the log");
        // tickHourly holds the storm flag for the whole storm day.
        Sim sim2 = fresh(20261128L);
        sim2.skyTime.forceStorm(sim2);
        tickDay(sim2, 0);
        sim2.skyTime.tickHourly(sim2);
        check(sim2.island.storm, "tickHourly holds island.storm on the storm day");
        System.out.println("  storm-day flag held by tickHourly: " + sim2.island.storm);
    }

    private static void stagedVolcanoStir() {
        System.out.println("=== staged: volcano stirring ===");
        // Ordinary stirring: a high stir level spends itself within ~1000 days.
        // A climb usually ends in a great stirring at 90 instead, so
        // either kind of stirring counts here — the volcano stirred.
        Sim sim = fresh(20261127L);
        sim.skyTime.stirLevel = 75;
        int firedAt = -1;
        for (int d = 0; d < 3000
                && sim.skyTime.volcanoStirrings + sim.skyTime.greatStirrings == 0; d++) {
            tickDay(sim, d);
            if (sim.skyTime.volcanoStirrings + sim.skyTime.greatStirrings > 0) firedAt = d;
        }
        System.out.println("  stirring day=" + firedAt
                + " stirrings=" + sim.skyTime.volcanoStirrings
                + " great=" + sim.skyTime.greatStirrings
                + " levelAfter=" + (int) sim.skyTime.stirLevel);
        check(firedAt >= 0, "a stirring fires within 3000 days at level 75");
        check(logContains(sim, "volcano") && (logContains(sim, "Smoke") || logContains(sim, "smoke")),
                "a stirring line (smoke) is in the log");
        // Great stirring: forced to the top, it fires at once.
        Sim sim2 = fresh(20261128L);
        sim2.skyTime.forceStir(sim2);
        tickDay(sim2, 0);
        System.out.println("  great stirrings=" + sim2.skyTime.greatStirrings
                + " levelAfter=" + (int) sim2.skyTime.stirLevel);
        check(sim2.skyTime.greatStirrings == 1, "a great stirring fires when forced (got "
                + sim2.skyTime.greatStirrings + ")");
        check(logContains(sim2, "volcano is waking") || logContains(sim2, "old cone is awake")
                || logContains(sim2, "volcano stirred hard") || logContains(sim2, "Smoke and tremors"),
                "a great-stirring line is in the log");
    }

    private static void stagedNewLand() {
        System.out.println("=== staged: new land rises ===");
        // Direct entry.
        Sim sim = fresh(20261127L);
        double shellBefore = sim.island.resource(Types.Resource.SHELLFISH);
        sim.skyTime.forceNewLand(sim);
        System.out.println("  isletFormed=" + sim.skyTime.isletFormed
                + " name=" + sim.skyTime.isletName
                + " shellfish=" + shellBefore + "->" + sim.island.resource(Types.Resource.SHELLFISH));
        check(sim.skyTime.isletFormed, "new land forms (staged entry)");
        check(sim.skyTime.newLandFormed == 1, "new land counted once");
        check(sim.island.resource(Types.Resource.SHELLFISH) == shellBefore + 30,
                "new shallows add shellfish");
        check(logContains(sim, "New land has risen"), "a new-land line is in the log");
        // Eruption path: Macro erupts, SkyTime notices, and the seabed
        // may rise — loop until it does (0.6 per eruption).
        Sim sim2 = fresh(20261128L);
        int tries = 0;
        while (!sim2.skyTime.isletFormed && tries < 12) {
            Macro.triggerEruption(sim2);
            tickDay(sim2, tries);
            tries++;
        }
        System.out.println("  eruption path: isletFormed=" + sim2.skyTime.isletFormed
                + " after " + tries + " eruption(s), macroEruptionsSeen="
                + sim2.skyTime.lastMacroEruptions);
        check(sim2.skyTime.isletFormed, "new land rises after an eruption within 12 tries");
        check(sim2.skyTime.lastMacroEruptions >= 1, "SkyTime noticed the Macro eruption");
    }

    private static void stagedSeaLevel() {
        System.out.println("=== staged: sea level floods the beach, then new sand ===");
        // Flood: a year step with the sea already at +90 mm.
        Sim sim = fresh(20261127L);
        sim.island.structures.add(new Structure(Types.StructureType.SHELTER,
                Types.Place.BEACH, 0, "a beach shelter"));
        Structure shelter = sim.island.structures.get(sim.island.structures.size() - 1);
        shelter.condition = 80;
        sim.skyTime.seaLevelMm = 90;
        sim.skyTime.lastSeaYear = 0;
        tickDay(sim, 365);
        System.out.println("  flood: seaLevelMm=" + String.format("%.1f", sim.skyTime.seaLevelMm)
                + " beachFlooded=" + sim.skyTime.beachFlooded
                + " shelterCond=80->" + (int) shelter.condition);
        check(sim.skyTime.beachFlooded, "the beach floods when the sea is +80 mm");
        check(sim.skyTime.seaLevelEvents >= 1, "the flood counts as a sea-level event");
        check(shelter.condition <= 65, "the flood damages the beach shelter (80->"
                + (int) shelter.condition + ")");
        check(logContains(sim, "sea has crept") || logContains(sim, "sea level has risen")
                || logContains(sim, "sea has taken") || logContains(sim, "beach is shrinking"),
                "a flood line is in the log");
        // Gain: a year step with the sea at -90 mm.
        Sim sim2 = fresh(20261128L);
        double shellBefore = sim2.island.resource(Types.Resource.SHELLFISH);
        sim2.skyTime.seaLevelMm = -90;
        sim2.skyTime.lastSeaYear = 0;
        tickDay(sim2, 365);
        System.out.println("  gain: seaLevelMm=" + String.format("%.1f", sim2.skyTime.seaLevelMm)
                + " newSand=" + sim2.skyTime.newSandGained
                + " shellfish=" + shellBefore + "->" + sim2.island.resource(Types.Resource.SHELLFISH));
        check(sim2.skyTime.newSandGained, "new sand appears when the sea is -80 mm");
        check(sim2.island.resource(Types.Resource.SHELLFISH) == shellBefore + 20,
                "new sand brings new shellfish beds");
    }

    private static void stagedEpoch() {
        System.out.println("=== staged: climate epoch rolls over ===");
        Sim sim = fresh(20261127L);
        tickDay(sim, 0);
        sim.skyTime.epochEndDay = 0;
        tickDay(sim, 0);
        System.out.println("  epochsSeen=" + sim.skyTime.epochsSeen
                + " kind=" + sim.skyTime.epochKind
                + " strength=" + String.format("%.2f", sim.skyTime.epochStrength)
                + " rainMult=" + String.format("%.3f", SkyTime.rainMultiplier(sim))
                + " fruitMult=" + String.format("%.3f", SkyTime.fruitMultiplier(sim)));
        check(sim.skyTime.epochsSeen == 1, "an epoch rolls over (got " + sim.skyTime.epochsSeen + ")");
        double rain = SkyTime.rainMultiplier(sim);
        double fruit = SkyTime.fruitMultiplier(sim);
        check(rain >= 0.85 && rain <= 1.15, "epoch rain multiplier stays small (got " + rain + ")");
        check(fruit >= 0.90 && fruit <= 1.10, "epoch fruit multiplier stays small (got " + fruit + ")");
        // Exact bounds, forced kinds.
        sim.skyTime.epochKind = 1;
        sim.skyTime.epochStrength = 1;
        check(SkyTime.rainMultiplier(sim) == 1.15 && SkyTime.fruitMultiplier(sim) == 1.10,
                "a full wet epoch is rain 1.15x, fruit 1.10x");
        sim.skyTime.epochKind = -1;
        check(SkyTime.rainMultiplier(sim) == 0.85 && SkyTime.fruitMultiplier(sim) == 0.90,
                "a full dry epoch is rain 0.85x, fruit 0.90x");
        sim.skyTime.epochKind = 0;
        check(SkyTime.rainMultiplier(sim) == 1.0 && SkyTime.fruitMultiplier(sim) == 1.0,
                "a normal epoch is 1.0x");
    }

    private static void stagedNavigation() {
        System.out.println("=== staged: celestial navigation ===");
        Sim sim = fresh(20261127L);
        Person daniel = sim.getPerson(5);
        check(sim.skyTime.navigatorId(sim) == -1, "nobody navigates at the start");
        check(sim.skyTime.tripRiskFactor(sim, 5, 1) == 1.0, "no navigator, no trip bonus");
        sim.skyTime.navigationLevels.put(5, 50.0);
        check(sim.skyTime.navigatorId(sim) == 5, "Daniel (level 50) is the navigator");
        check(sim.skyTime.hasNavigator(sim), "the camp has a navigator");
        check(sim.skyTime.tripRiskFactor(sim, 5, 1) == 0.7, "a navigator aboard cuts trip risk to 0.7x");
        check(sim.skyTime.tripRiskFactor(sim, 1, 7) == 1.0, "a crew without the navigator gets no bonus");
        check(sim.skyTime.summary(sim, daniel).contains("navigator"),
                "the navigator's page names the skill");
        // Learning from a sailed trip: a crew member at level 8 crosses
        // the threshold on one trip home.
        Sim sim2 = fresh(20261128L);
        Person d2 = sim2.getPerson(5);
        d2.activity = Types.Activity.IDLE;
        sim2.skyTime.navigationLevels.put(5, 8.0);
        BeyondIsland.Trip t = new BeyondIsland.Trip();
        t.aId = 5;
        t.bId = 1;
        t.day = 1;
        t.outcome = "fruit";
        sim2.beyondIsland.trips.add(t);
        tickDay(sim2, 0);
        System.out.println("  danielNav=8->" + sim2.skyTime.navigationLevel(5)
                + " navigator=" + sim2.skyTime.navigatorId(sim2)
                + " navigatorsNamed=" + sim2.skyTime.navigatorsNamed);
        check(sim2.skyTime.navigationLevel(5) == 10.0, "one trip teaches 2 navigation (8->10)");
        check(sim2.skyTime.navigatorId(sim2) == 5, "the trip makes Daniel the navigator");
        check(logContains(sim2, "read the stars"), "crossing the threshold is logged");
    }

    // ------------------------------------------------------------ live

    private static void liveCounts() {
        System.out.println("=== Live counts (3 seeds x 365d) ===");
        long[] seeds = {20261127L, 7L, 42L};
        int aliveTotal = 0, wipes = 0;
        int meteors = 0, solstices = 0, eclipses = 0, comets = 0, storms = 0, stirrings = 0;
        int navigators = 0;
        double maxNav = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(365 * Sim.DAY_MINUTES);
            int alive = sim.aliveCount();
            aliveTotal += alive;
            if (alive == 0) wipes++;
            meteors += sim.skyTime.meteorShowers;
            solstices += sim.skyTime.solsticesHeld;
            eclipses += sim.skyTime.eclipsesSeen;
            comets += sim.skyTime.cometsSeen;
            storms += sim.skyTime.stormsSurvived;
            stirrings += sim.skyTime.volcanoStirrings;
            if (sim.skyTime.hasNavigator(sim)) navigators++;
            for (double lv : sim.skyTime.navigationLevels.values()) maxNav = Math.max(maxNav, lv);
            System.out.println("  seed " + seed + ": alive=" + alive + "/" + sim.people.size()
                    + " meteors=" + sim.skyTime.meteorShowers
                    + " solstices=" + sim.skyTime.solsticesHeld
                    + " eclipses=" + sim.skyTime.eclipsesSeen
                    + " comets=" + sim.skyTime.cometsSeen
                    + " storms=" + sim.skyTime.stormsSurvived
                    + " stirrings=" + sim.skyTime.volcanoStirrings
                    + " navigator=" + (sim.skyTime.navigatorId(sim) < 0 ? "none"
                            : sim.getPerson(sim.skyTime.navigatorId(sim)).firstName)
                    + " sleepViolations=" + sim.sleepViolations);
            check(sim.skyTime.meteorShowers >= 2, "seed " + seed + ": meteor showers >= 2/year (got "
                    + sim.skyTime.meteorShowers + ")");
            check(sim.skyTime.solsticesHeld == 2, "seed " + seed + ": solstices 2/year (got "
                    + sim.skyTime.solsticesHeld + ")");
            check(sim.skyTime.eclipsesSeen >= 1, "seed " + seed + ": a lunar eclipse fires in year 1 (got "
                    + sim.skyTime.eclipsesSeen + ")");
            check(sim.skyTime.stormsSurvived == 0, "seed " + seed + ": no fifty-year storm in year 1");
            // Sleep: the engine's global counter is dirty in the BASE
            // tree on these seeds (proven flag-off in dev: seed 7 has 5,
            // seed 42 has 4, all SOCIAL lines from Customs/DarkDeeds —
            // wills, food-theft and lying accusations, scapegoating,
            // jealousy — while ProbeSleepCoherence only covers 20261127
            // for 365d). What this group must prove is that NONE of the
            // violations is a SkyTime line: this group writes exactly two
            // attributed kinds (navigator SKILL lines, storm HEALTH
            // lines — HEALTH is not a waking category, so it cannot be
            // sampled at all). The samples cap at 10; counts here are <= 6.
            boolean skyClean = true;
            for (String s : sim.sleepViolationSamples) {
                String low = s.toLowerCase(java.util.Locale.US);
                if (low.contains("great storm") || low.contains("read the stars")
                        || low.contains("learned the sky") || low.contains("steer by them")
                        || low.contains("navigator")) skyClean = false;
            }
            check(skyClean, "seed " + seed + ": no sleep violation is a SkyTime line (samples="
                    + sim.sleepViolationSamples.size() + ")");
            System.out.println("    (note: global sleepViolations=" + sim.sleepViolations
                    + " on this seed, pre-existing base-tree dirt — see probe comment)");
        }
        double meanAlive = aliveTotal / (double) seeds.length;
        System.out.println("  365d mean alive=" + String.format("%.2f", meanAlive) + ", wipes=" + wipes);
        System.out.println("  totals: meteors=" + meteors + " solstices=" + solstices
                + " eclipses=" + eclipses + " comets=" + comets + " storms=" + storms
                + " stirrings=" + stirrings + " seedsWithNavigator=" + navigators
                + " maxNavLevel=" + (int) maxNav);
        check(comets >= 1, "a comet appears in live play across 3 seeds (got " + comets + ")");
        check(meanAlive >= 4 && meanAlive <= 9,
                "365d survival stays in a sane band (4-9), got " + String.format("%.2f", meanAlive));
        check(wipes <= 1, "no more than 1 wipe in 3 seeds, got " + wipes);
    }

    // ------------------------------------------------------------ navigation measurement

    private static void navigationMeasurement() {
        System.out.println("=== Navigation measurement (Monte Carlo, 20000 rolls/arm) ===");
        // Same rolls, same sea, both arms: the only difference is the
        // navigator aboard. Sea state 1, current 0.4 kn, swim risk 0.2
        // (a calm day — the kind a canoe sails on).
        Sim noNav = fresh(20261127L);
        Sim withNav = fresh(20261127L);
        withNav.skyTime.navigationLevels.put(5, 50.0);
        int n = 20000;
        int reachedNo = 0, lostNo = 0, turnedNo = 0;
        int reachedYes = 0, lostYes = 0, turnedYes = 0;
        for (int i = 0; i < n; i++) {
            Rng rng = new Rng(12345L + i);
            double roll = rng.nextDouble();
            switch (SkyTime.resolveTripOutcome(noNav, roll, 1, 0.4, 0.2, 5, 1)) {
                case "reached": reachedNo++; break;
                case "lost": lostNo++; break;
                default: turnedNo++; break;
            }
            switch (SkyTime.resolveTripOutcome(withNav, roll, 1, 0.4, 0.2, 5, 1)) {
                case "reached": reachedYes++; break;
                case "lost": lostYes++; break;
                default: turnedYes++; break;
            }
        }
        double reachNo = 100.0 * reachedNo / n, reachYes = 100.0 * reachedYes / n;
        double lostNoPct = 100.0 * lostNo / n, lostYesPct = 100.0 * lostYes / n;
        System.out.println("  no navigator:  reached=" + String.format("%.1f", reachNo)
                + "% turned-back=" + String.format("%.1f", 100.0 * turnedNo / n)
                + "% lost=" + String.format("%.1f", lostNoPct) + "%");
        System.out.println("  with navigator: reached=" + String.format("%.1f", reachYes)
                + "% turned-back=" + String.format("%.1f", 100.0 * turnedYes / n)
                + "% lost=" + String.format("%.1f", lostYesPct) + "%");
        System.out.println("  delta: reached +" + String.format("%.1f", reachYes - reachNo)
                + "pp, lost " + String.format("%.1f", lostYesPct - lostNoPct) + "pp");
        check(reachYes > reachNo + 3.0, "a navigator raises the reached rate by > 3pp (got +"
                + String.format("%.1f", reachYes - reachNo) + "pp)");
        check(lostYesPct < lostNoPct, "a navigator lowers the lost rate (" + lostNoPct + "% -> "
                + lostYesPct + "%)");
        check(turnedYes < turnedNo, "a navigator lowers the turned-back rate");
    }

    // ------------------------------------------------------------ 50-year proof

    private static void fiftyYearProof() {
        System.out.println("=== Staged 50-year proof (daily ticks, 3 seeds) ===");
        long[] seeds = {20261127L, 7L, 42L};
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(30 * Sim.DAY_MINUTES);
            // Fast-forward: every long-cycle state moves only in
            // tickDaily, so 18,250 daily ticks with the clock advanced
            // is the 50-year behaviour of this group.
            for (int d = 30; d < 50 * 365; d++) tickDay(sim, d);
            System.out.println("  seed " + seed + ": storms=" + sim.skyTime.stormsSurvived
                    + " stirrings=" + sim.skyTime.volcanoStirrings
                    + " greatStirrings=" + sim.skyTime.greatStirrings
                    + " newLand=" + sim.skyTime.newLandFormed
                    + " islet=" + sim.skyTime.isletName
                    + " seaLevelMm=" + String.format("%.0f", sim.skyTime.seaLevelMm)
                    + " seaEvents=" + sim.skyTime.seaLevelEvents
                    + " epochs=" + sim.skyTime.epochsSeen
                    + " eclipses=" + sim.skyTime.eclipsesSeen
                    + " meteors=" + sim.skyTime.meteorShowers
                    + " solstices=" + sim.skyTime.solsticesHeld
                    + " comets=" + sim.skyTime.cometsSeen);
            check(sim.skyTime.stormsSurvived >= 1, "seed " + seed + ": the fifty-year storm fires in 50 years");
            check(sim.skyTime.volcanoStirrings >= 1, "seed " + seed + ": the volcano stirs in 50 years");
            check(sim.skyTime.greatStirrings >= 1, "seed " + seed + ": a great stirring fires in 50 years");
            check(sim.skyTime.newLandFormed == 1, "seed " + seed + ": new land rises once in 50 years");
            check(sim.skyTime.isletFormed && sim.skyTime.isletName != null
                    && !sim.skyTime.isletName.isEmpty(), "seed " + seed + ": the islet has a name");
            check(Math.abs(sim.skyTime.seaLevelMm) >= 50, "seed " + seed + ": the sea moves >= 50 mm in 50 years (got "
                    + String.format("%.0f", sim.skyTime.seaLevelMm) + " mm)");
            check(sim.skyTime.seaLevelEvents >= 1, "seed " + seed + ": a sea-level event fires in 50 years");
            check(sim.skyTime.solsticesHeld == 100, "seed " + seed + ": 100 solstices in 50 years (got "
                    + sim.skyTime.solsticesHeld + ")");
            check(sim.skyTime.meteorShowers >= 100, "seed " + seed + ": meteor showers keep coming (got "
                    + sim.skyTime.meteorShowers + ")");
            check(logContains(sim, sim.skyTime.isletName) || logContains(sim, "New land has risen"),
                    "seed " + seed + ": the new land is in the log");
        }
    }

    // ------------------------------------------------------------ persistence

    private static void saveLoadAndDeterminism() {
        System.out.println("=== Save/load + determinism ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        String json = sim.toJson();
        Sim reloaded = Sim.fromJson(json);
        check(reloaded.skyTime.meteorShowers == sim.skyTime.meteorShowers, "showers survive save/load");
        check(reloaded.skyTime.solsticesHeld == sim.skyTime.solsticesHeld, "solstices survive save/load");
        check(reloaded.skyTime.nextLunarDay == sim.skyTime.nextLunarDay, "eclipse schedule survives save/load");
        check(reloaded.skyTime.nextStormDay == sim.skyTime.nextStormDay, "storm schedule survives save/load");
        check(reloaded.skyTime.epochKind == sim.skyTime.epochKind
                && reloaded.skyTime.epochEndDay == sim.skyTime.epochEndDay, "epoch survives save/load");
        check(reloaded.skyTime.seaLevelMm == sim.skyTime.seaLevelMm, "sea level survives save/load");
        check(reloaded.skyTime.navigationLevels.equals(sim.skyTime.navigationLevels),
                "navigation levels survive save/load");
        check(reloaded.skyTime.cometName.equals(sim.skyTime.cometName), "comet name survives save/load");
        // The reloaded world keeps advancing identically (RNG state kept).
        reloaded.advance(Sim.DAY_MINUTES);
        Sim sim2 = fresh(20261127L);
        sim2.advance(30 * Sim.DAY_MINUTES);
        sim2.advance(Sim.DAY_MINUTES);
        check(reloaded.toJson().equals(sim2.toJson()), "save/load keeps the world identical a day on");
        // A v1.7.6 save (no skyTime key, no skyTimeRngState) loads with
        // tolerant defaults and advances.
        Map<String, Object> old = Json.parseObject(json);
        old.remove("skyTime");
        old.remove("skyTimeRngState");
        Sim oldLoaded = Sim.fromJsonMap(old);
        check(oldLoaded.skyTime.eclipsesSeen == 0 && oldLoaded.skyTime.meteorShowers == 0
                && oldLoaded.skyTime.nextLunarDay == -1,
                "a v1.7.6 save loads with the sky unstarted");
        oldLoaded.advance(Sim.DAY_MINUTES);
        check(oldLoaded.skyTime.nextLunarDay > 0, "the sky schedules itself on the first day after load");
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
        System.out.println("=== Uniqueness spot check (3 seeds x 30d) ===");
        long[] seeds = {20261127L, 7L, 42L};
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(30 * Sim.DAY_MINUTES);
            Set<String> seen = new HashSet<>();
            int dups = 0;
            for (EventLog.Entry e : sim.log.entries()) {
                if (e.text == null) continue;
                if (!seen.add(e.text)) dups++;
            }
            System.out.println("  seed " + seed + ": log entries=" + sim.log.size()
                    + " exact-duplicate texts=" + dups);
            check(dups == 0, "seed " + seed + ": no exact-duplicate log text in 30 days (got " + dups + ")");
        }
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

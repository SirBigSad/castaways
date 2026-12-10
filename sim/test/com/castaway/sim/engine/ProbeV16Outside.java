package com.castaway.sim.engine;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * v1.6 probe for group 7 — THE OUTSIDE WORLD TOUCHING THE ISLAND.
 * NOT shipped in the APK — lives in sim/test/.
 *
 * <p>Proves, with numbers, that each piece is really built:
 * <ul>
 *   <li>driftwood — arrivals per simulated year, counts by kind
 *       (wood / rope / bottle / crate / fishing gear / shoe / life
 *       vest), crates split useful / junk / water-damaged;</li>
 *   <li>bottles — distinct real message texts, read and logged;</li>
 *   <li>planes — flyovers per simulated year, and the hope swing after
 *       one passes unseen (spike +6, dash −10, net −4);</li>
 *   <li>multi-year storm patterns — hurricane seasons and drought years
 *       over 30 simulated years, and their rain/storm effect, with the
 *       no-double-counting proof (the shared rain multiplier is one
 *       product, each term once) and wet/dry rain totals still
 *       separating cleanly;</li>
 *   <li>sharks, rip tides, reef cuts — staged paths (attack injures
 *       but never kills, rip rescue and rip drowning, reef cut worse
 *       barefoot and at low tide) and counts in long runs.</li>
 * </ul>
 *
 * <p>Run: {@code java -cp <classes> com.castaway.sim.engine.ProbeV16Outside}
 */
public final class ProbeV16Outside {

    private static int failures = 0;
    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC

    public static void main(String[] args) throws Exception {
        stagedDriftwood();
        stagedBottles();
        stagedPlane();
        stagedSeaHazards();
        climateExtremes();
        liveRuns();
        determinism();
        migration();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------ driftwood

    private static void stagedDriftwood() {
        System.out.println("=== Driftwood (staged: 100 forced arrivals) ===");
        Sim sim = Sim.create(20261127L, START_EPOCH);
        for (int i = 0; i < 100; i++) OutsideWorld.triggerDriftwood(sim);
        int wood = countLog(sim, "found driftwood on the beach");
        int rope = countLog(sim, "found a length of rope");
        int bottle = countLog(sim, "found a bottle on the beach");
        int crate = countLog(sim, "dragged a crate out of the surf");
        int gear = countLog(sim, "found fishing line and hooks");
        int shoe = countLog(sim, "found a single shoe on the beach");
        int vest = countLog(sim, "found a life vest washed up");
        System.out.println("Arrivals: " + sim.outside.driftwoodCount
                + " (wood=" + wood + " rope=" + rope + " bottle=" + bottle
                + " crate=" + crate + " gear=" + gear + " shoe=" + shoe + " vest=" + vest + ")");
        System.out.println("Crates: found=" + sim.outside.cratesFound
                + " useful=" + sim.outside.cratesUseful + " junk=" + sim.outside.cratesJunk
                + " water-damaged=" + sim.outside.cratesDamaged
                + " | disputes=" + sim.outside.disputes);
        check(sim.outside.driftwoodCount == 100, "driftwood count wrong: " + sim.outside.driftwoodCount);
        check(wood > 0 && rope > 0 && bottle > 0 && crate > 0 && gear > 0 && shoe > 0 && vest > 0,
                "a driftwood kind never arrived");
        check(sim.outside.cratesUseful + sim.outside.cratesJunk + sim.outside.cratesDamaged
                == sim.outside.cratesFound, "crate split does not add up");
        check(sim.outside.cratesUseful > 0 && sim.outside.cratesJunk > 0,
                "crate split has no useful or no junk");
        check(sim.outside.bottlesFound == bottle, "bottle counter disagrees with the log");
        // A useful crate is at most 4 meals: driftwood can never become
        // a supply pipeline.
        check(sim.outside.cratesUseful <= 100, "impossible crate count");
        System.out.println("Front page: \"" + OutsideWorld.summary(sim) + "\"");
    }

    // -------------------------------------------------------------- bottles

    private static void stagedBottles() {
        System.out.println("=== Bottles (staged: all 14 messages) ===");
        Sim sim = Sim.create(20261127L, START_EPOCH);
        Person finder = sim.getPerson(0);
        for (int i = 0; i < OutsideWorld.BOTTLE_MESSAGES.length; i++) {
            OutsideWorld.triggerBottle(sim, finder);
        }
        Set<String> distinct = new HashSet<>(sim.outside.keptBottles);
        System.out.println("Bottles kept: " + sim.outside.keptBottles.size()
                + ", distinct texts: " + distinct.size()
                + " (pool: " + OutsideWorld.BOTTLE_MESSAGES.length + ")");
        check(sim.outside.keptBottles.size() == OutsideWorld.BOTTLE_MESSAGES.length,
                "not every forced bottle was kept");
        check(distinct.size() == OutsideWorld.BOTTLE_MESSAGES.length,
                "bottle texts repeated before the pool ran out: " + distinct.size() + " distinct");
        boolean allFromPool = true;
        for (String t : sim.outside.keptBottles) {
            boolean inPool = false;
            for (String p : OutsideWorld.BOTTLE_MESSAGES) if (p.equals(t)) inPool = true;
            if (!inPool) allFromPool = false;
        }
        check(allFromPool, "a kept bottle text is not in the pool");
        // The message is really in the log, readable, in-world.
        String first = sim.outside.keptBottles.get(0);
        check(countLog(sim, first) >= 1, "bottle message text never reached the log");
        check(!first.toLowerCase(java.util.Locale.US).contains("simulation"),
                "a bottle message is meta");
        System.out.println("Example kept message: \"" + first + "\"");
    }

    // ---------------------------------------------------------------- planes

    private static void stagedPlane() {
        System.out.println("=== Planes (staged flyover) ===");
        Sim sim = Sim.create(20261127L, START_EPOCH);
        Person maya = sim.getPerson(1);
        double hopeBefore = maya.mind.hope;
        double moraleBefore = maya.mind.morale;
        int logBefore = sim.log.size();
        OutsideWorld.triggerPlane(sim);
        double hopeDelta = maya.mind.hope - hopeBefore;
        double moraleDelta = maya.mind.morale - moraleBefore;
        System.out.println("Flyover: planesSeen=" + sim.outside.planesSeen
                + ", Maya hope " + String.format("%.0f", hopeBefore) + " -> "
                + String.format("%.0f", maya.mind.hope) + " (delta " + String.format("%+.0f", hopeDelta) + ")"
                + ", morale delta " + String.format("%+.0f", moraleDelta));
        System.out.println("Plane log lines: " + countLog(sim, "plane")
                + " (log grew by " + (sim.log.size() - logBefore) + " entries)");
        check(sim.outside.planesSeen == 1, "plane not counted");
        check(Math.abs(hopeDelta - (-4)) < 0.001,
                "plane hope swing is not the +6/−10 shape (net −4): " + hopeDelta);
        check(Math.abs(moraleDelta - (-2)) < 0.001,
                "plane morale swing is not the +2/−4 shape (net −2): " + moraleDelta);
        // Three lines are logged (sound, run to the beach, pass unseen);
        // only the first always contains the word "plane" — the other
        // two say it in only some variants, so count entries, not the word.
        check(sim.log.size() - logBefore == 3, "flyover did not log exactly three lines");
        check(countLog(sim, "plane") >= 1, "no plane line in the log");
        check(countLog(sim, "did not turn") + countLog(sim, "flew on, steady") + countLog(sim, "sound faded") >= 1,
                "no pass-unseen line");
    }

    // --------------------------------------------------------- sea hazards

    private static void stagedSeaHazards() {
        System.out.println("=== Sharks, rip tides, reef cuts (staged) ===");
        // Shark attack: injury, never a kill.
        Sim attack = Sim.create(20261127L, START_EPOCH);
        Person marcus = attack.getPerson(8);
        OutsideWorld.triggerSharkAttack(attack, marcus);
        System.out.println("Shark attack: attacks=" + attack.outside.sharkAttacks
                + ", Marcus alive=" + marcus.alive
                + ", has BITE=" + marcus.body.hasCondition(Types.ConditionType.BITE));
        check(attack.outside.sharkAttacks == 1, "shark attack not counted");
        check(marcus.alive, "a shark attack killed outright — it must never do that");
        check(marcus.body.hasCondition(Types.ConditionType.BITE), "shark attack left no bite");
        check(countLog(attack, "shark") >= 1, "shark attack not logged");

        // Rip tide with a rescuer nearby: someone notices and helps.
        boolean sawRescue = false;
        for (int i = 0; i < 20 && !sawRescue; i++) {
            Sim s = Sim.create(1000L + i, START_EPOCH);
            Person swimmer = s.getPerson(8);
            s.getPerson(1).activity = Types.Activity.FISH; // Maya also in the water
            swimmer.activity = Types.Activity.FISH;
            OutsideWorld.triggerRipTide(s, swimmer);
            if (s.outside.ripRescues == 1) sawRescue = true;
        }
        System.out.println("Rip tide with rescuer nearby: rescue observed=" + sawRescue + " (20 tries max)");
        check(sawRescue, "no rip-tide rescue in 20 staged tries (75% per try)");

        // Rip tide alone and weak: the drowning path exists.
        boolean sawDrowning = false;
        for (int i = 0; i < 20 && !sawDrowning; i++) {
            Sim s = Sim.create(2000L + i, START_EPOCH);
            Person swimmer = s.getPerson(8);
            swimmer.body.energy = 5; // weak: no self-rescue bonus
            swimmer.activity = Types.Activity.FISH;
            for (Person q : s.people) {
                if (q.id != swimmer.id && q.alive) q.location = Types.Place.JUNGLE; // alone
            }
            OutsideWorld.triggerRipTide(s, swimmer);
            if (s.outside.ripDrownings == 1) sawDrowning = true;
        }
        System.out.println("Rip tide alone and weak: drowning observed=" + sawDrowning + " (20 tries max)");
        check(sawDrowning, "no rip-tide drowning in 20 staged tries (weak and alone)");

        // Reef cut: a cut foot, worse barefoot, worse at low tide.
        Sim reef = Sim.create(20261127L, START_EPOCH);
        Person maya = reef.getPerson(1);
        double shod = OutsideWorld.reefCutChance(reef, maya);
        maya.garments.removeIf(g -> g.kind == Garment.Kind.SHOES); // barefoot
        double bare = OutsideWorld.reefCutChance(reef, maya);
        System.out.println("Reef-cut chance per fish-hour: shod=" + String.format("%.4f", shod)
                + ", barefoot=" + String.format("%.4f", bare) + " (ratio " + String.format("%.2f", bare / shod) + ")");
        check(Math.abs(bare / shod - 2.2) < 0.01, "barefoot is not 2.2x the reef-cut risk");
        OutsideWorld.triggerReefCut(reef, maya);
        System.out.println("Reef cut: cuts=" + reef.outside.reefCuts
                + ", Maya has CUT=" + maya.body.hasCondition(Types.ConditionType.CUT));
        check(reef.outside.reefCuts == 1, "reef cut not counted");
        check(maya.body.hasCondition(Types.ConditionType.CUT), "reef cut left no cut");
        // Low tide makes it worse: same person, same shoes, low vs high tide.
        Sim low = Sim.create(20261127L, START_EPOCH);
        Sim high = Sim.create(20261127L, START_EPOCH);
        low.elapsedMinutes = 559; // ~17:19 — tide near low (12.42h cycle)
        high.elapsedMinutes = 186; // ~11:06 — tide near high
        double cLow = OutsideWorld.reefCutChance(low, low.getPerson(1));
        double cHigh = OutsideWorld.reefCutChance(high, high.getPerson(1));
        System.out.println("Reef-cut chance: low tide=" + String.format("%.4f", cLow)
                + ", high tide=" + String.format("%.4f", cHigh)
                + " (low tide height " + String.format("%.2f", Tides.height(low))
                + ", high " + String.format("%.2f", Tides.height(high)) + ")");
        check(cLow > cHigh, "low tide did not raise the reef-cut chance");
    }

    // ------------------------------------------------------- climate extremes

    private static void climateExtremes() {
        System.out.println("=== Hurricane seasons and drought years ===");
        // No double-counting: the shared multiplier is one product, each
        // term once. Forced values, strength 1, no spell.
        check(Math.abs(multFor(1, 1) - 2.56) < 0.001,
                "wet+hurricane multiplier is not 1.6x1.6: " + multFor(1, 1));
        check(Math.abs(multFor(-1, 2) - 0.25) < 0.001,
                "dry+drought multiplier is not 0.5x0.5: " + multFor(-1, 2));
        check(Math.abs(multFor(0, 0) - 1.0) < 0.001, "ordinary multiplier is not 1.0");
        check(Math.abs(tempFor(1, 1) - (-1.0)) < 0.001, "wet+hurricane temp delta wrong: " + tempFor(1, 1));
        check(Math.abs(tempFor(-1, 2) - 1.8) < 0.001, "dry+drought temp delta wrong: " + tempFor(-1, 2));
        System.out.println("Rain multiplier: wet+hurricane=" + multFor(1, 1)
                + ", ordinary=" + multFor(0, 0) + ", dry+drought=" + multFor(-1, 2));
        System.out.println("Temp delta: wet+hurricane=" + tempFor(1, 1)
                + ", dry+drought=" + tempFor(-1, 2));

        // Rain totals over 120 days in the wet season (the X5 method):
        // wet years still rain far more than dry ones — the X5
        // separation survives the year-type extension.
        double[] wet = rainOverDays(1, 0, 120, 0);
        double[] dry = rainOverDays(-1, 0, 120, 0);
        System.out.println("Rain over 120 wet-season days (hours / mm): wet year "
                + (int) wet[0] + " / " + (int) wet[1]
                + " | dry year " + (int) dry[0] + " / " + (int) dry[1]);
        check(wet[0] > dry[0] * 1.4, "wet year did not rain much more often than dry (X5 separation lost)");
        check(wet[1] > dry[1] * 1.2, "wet year did not rain much more in total (X5 separation lost)");

        // The year-type rain effect, measured where the signal lives:
        // in the dry season the rain-chance cap never binds, so the
        // multiplier differences show as rain hours. (In the wet season
        // the 0.45 cap saturates and storm millimetres are clamped to
        // 1.6×, so a wet-season total cannot separate a hurricane season
        // from a wet year — measured and documented, not asserted.)
        double[] hurricaneDry = rainOverDays(1, 1, 120, 182);
        double[] wetDry = rainOverDays(1, 0, 120, 182);
        double[] dryDry = rainOverDays(-1, 0, 120, 182);
        double[] droughtDry = rainOverDays(-1, 2, 120, 182);
        System.out.println("Rain hours over 120 dry-season days: hurricane-season wet year "
                + (int) hurricaneDry[0] + " | wet year " + (int) wetDry[0]
                + " | dry year " + (int) dryDry[0] + " | drought year " + (int) droughtDry[0]);
        check(hurricaneDry[0] > wetDry[0], "hurricane season did not rain more often than a plain wet year");
        check(wetDry[0] > dryDry[0] * 1.4, "wet year did not rain much more often than dry in the dry season");
        check(dryDry[0] > droughtDry[0], "drought year did not rain less often than a plain dry year");

        // A hurricane is a stronger storm, measured paired: the same
        // seed, one sim with a hurricane passing and one without, storm
        // hours over the next 48 hours.
        int trigStormHours = 0, ctrlStormHours = 0;
        for (long seed : new long[]{20261127L, 11L, 22L, 33L, 44L}) {
            Sim trig = Sim.create(seed, START_EPOCH);
            trig.island.storm = false;
            OutsideWorld.triggerHurricane(trig);
            for (int h = 0; h < 48; h++) {
                trig.advance(60);
                if (trig.island.storm) trigStormHours++;
            }
            Sim ctrl = Sim.create(seed, START_EPOCH);
            ctrl.island.storm = false;
            for (int h = 0; h < 48; h++) {
                ctrl.advance(60);
                if (ctrl.island.storm) ctrlStormHours++;
            }
        }
        System.out.println("Storm hours in the 48h after a hurricane passes (5 seeds): with hurricane="
                + trigStormHours + ", without=" + ctrlStormHours);
        check(trigStormHours > ctrlStormHours,
                "a hurricane pass did not bring more storm hours than no hurricane");

        // A drought year starves the stream: the stream is fed by rain,
        // so low rain means low flow with no extra plumbing.
        double flowWet = streamFlowAfter(1, 0, 120);
        double flowDrought = streamFlowAfter(-1, 2, 120);
        System.out.println("Stream flow after 120 days: wet year " + (int) flowWet
                + " L/day, drought year " + (int) flowDrought + " L/day");
        check(flowDrought < flowWet, "drought year did not lower stream flow");

        // Occurrence over 30 years, 3 seeds: both extremes happen, and
        // regimes still change at the X5 pace (not every year).
        int hurricaneYears = 0, droughtYears = 0, changes = 0, years = 0;
        for (long seed : new long[]{20261127L, 11L, 22L}) {
            Sim sim = Sim.create(seed, START_EPOCH);
            int prev = sim.macro.climateRegime;
            for (int y = 1; y <= 30; y++) {
                for (int d = 0; d < 365; d++) {
                    sim.elapsedMinutes += Sim.DAY_MINUTES;
                    Macro.tickDaily(sim);
                }
                int r = sim.macro.climateRegime;
                if (r != prev) changes++;
                prev = r;
                if (sim.macro.yearType == 1) hurricaneYears++;
                else if (sim.macro.yearType == 2) droughtYears++;
                years++;
            }
        }
        System.out.println("90 simulated years: hurricane seasons=" + hurricaneYears
                + ", drought years=" + droughtYears + ", regime changes=" + changes);
        check(hurricaneYears >= 3, "too few hurricane seasons in 90 years: " + hurricaneYears);
        check(droughtYears >= 3, "too few drought years in 90 years: " + droughtYears);
        check(changes >= 3 && changes <= 60, "regime changes off: " + changes + "/90 years");

        // A staged hurricane: a real storm, a hard wind, battered beach.
        Sim storm = Sim.create(20261127L, START_EPOCH);
        storm.island.structures.add(new Structure(Types.StructureType.SHELTER,
                Types.Place.BEACH, 0, "a shelter of woven branches"));
        OutsideWorld.triggerHurricane(storm);
        System.out.println("Hurricane: passed=" + storm.outside.hurricanesPassed
                + ", storm=" + storm.island.storm + ", wind=" + (int) storm.island.windKmh + " km/h");
        check(storm.outside.hurricanesPassed == 1, "hurricane not counted");
        check(storm.island.storm, "hurricane did not set the storm flag");
        check(storm.island.windKmh >= 70, "hurricane wind too low: " + storm.island.windKmh);
        check(countLog(storm, "hurricane") >= 1, "hurricane not logged");
        System.out.println("Front page: \"" + Macro.climateSummary(storm) + "\"");
    }

    /** Rain multiplier for a forced (regime, yearType), strength 1, no spell. */
    private static double multFor(int regime, int yearType) {
        Sim sim = Sim.create(20261127L, START_EPOCH);
        sim.macro.climateRegime = regime;
        sim.macro.climateStrength = 1.0;
        sim.macro.spell = 0;
        sim.macro.yearType = yearType;
        return Macro.rainMultiplier(sim);
    }

    /** Temp delta for a forced (regime, yearType), strength 1, no spell. */
    private static double tempFor(int regime, int yearType) {
        Sim sim = Sim.create(20261127L, START_EPOCH);
        sim.macro.climateRegime = regime;
        sim.macro.climateStrength = 1.0;
        sim.macro.spell = 0;
        sim.macro.yearType = yearType;
        return Macro.tempDelta(sim);
    }

    /** Rain hours and total mm over `days` days under a forced
     *  (regime, yearType), starting at `seasonDayStart`, sampled
     *  hourly, with spells neutralised each day — the X5 method,
     *  extended to the year type and the season. */
    private static double[] rainOverDays(int regime, int yearType, int days, int seasonDayStart) {
        Sim sim = Sim.create(20261127L, START_EPOCH);
        sim.macro.climateRegime = regime;
        sim.macro.climateRegimeYear = 1;
        sim.macro.climateStrength = 1.0;
        sim.macro.yearType = yearType;
        sim.macro.yearTypeYear = 1;
        sim.island.seasonDay = seasonDayStart;
        double rainHours = 0;
        double totalMm = 0;
        for (int d = 0; d < days; d++) {
            for (int h = 0; h < 24; h++) {
                sim.advance(60);
                if (sim.island.rainMmPerHour > 0) rainHours++;
                totalMm += sim.island.rainMmPerHour;
            }
            sim.macro.spell = 0;
            sim.macro.spellDaysLeft = 0;
        }
        return new double[]{rainHours, totalMm};
    }

    /** Stream flow after `days` days under a forced (regime, yearType). */
    private static double streamFlowAfter(int regime, int yearType, int days) {
        Sim sim = Sim.create(20261127L, START_EPOCH);
        sim.macro.climateRegime = regime;
        sim.macro.climateRegimeYear = 1;
        sim.macro.climateStrength = 1.0;
        sim.macro.yearType = yearType;
        sim.macro.yearTypeYear = 1;
        for (int d = 0; d < days; d++) {
            for (int h = 0; h < 24; h++) sim.advance(60);
            sim.macro.spell = 0;
            sim.macro.spellDaysLeft = 0;
        }
        return sim.water.streamFlow;
    }

    // -------------------------------------------------------------- live runs

    private static void liveRuns() {
        System.out.println("=== Live runs: 5 seeds x 365 days ===");
        long[] seeds = {20261127L, 11L, 22L, 33L, 44L};
        int aliveTot = 0, peopleTot = 0;
        int dw = 0, bot = 0, crates = 0, cu = 0, cj = 0, cd = 0;
        int pl = 0, ss = 0, se = 0, sa = 0, rt = 0, rr = 0, rd = 0, rc = 0;
        for (long seed : seeds) {
            Sim sim = Sim.create(seed, START_EPOCH);
            sim.advance(365 * Sim.DAY_MINUTES);
            aliveTot += sim.aliveCount();
            peopleTot += sim.people.size();
            dw += sim.outside.driftwoodCount;
            bot += sim.outside.bottlesFound;
            crates += sim.outside.cratesFound;
            cu += sim.outside.cratesUseful;
            cj += sim.outside.cratesJunk;
            cd += sim.outside.cratesDamaged;
            pl += sim.outside.planesSeen;
            ss += sim.outside.sharkSightings;
            se += sim.outside.sharkEncounters;
            sa += sim.outside.sharkAttacks;
            rt += sim.outside.ripTides;
            rr += sim.outside.ripRescues;
            rd += sim.outside.ripDrownings;
            rc += sim.outside.reefCuts;
            System.out.println("seed " + seed + ": alive " + sim.aliveCount() + "/" + sim.people.size()
                    + " | driftwood " + sim.outside.driftwoodCount + " (bottles " + sim.outside.bottlesFound
                    + ", crates " + sim.outside.cratesFound + " u" + sim.outside.cratesUseful
                    + "/j" + sim.outside.cratesJunk + "/d" + sim.outside.cratesDamaged + ")"
                    + " | planes " + sim.outside.planesSeen
                    + " | sharks " + sim.outside.sharkSightings + "/" + sim.outside.sharkEncounters
                    + "/" + sim.outside.sharkAttacks
                    + " | rips " + sim.outside.ripTides + " (rescued " + sim.outside.ripRescues
                    + ", drowned " + sim.outside.ripDrownings + ")"
                    + " | reef cuts " + sim.outside.reefCuts
                    + " | hurricanes " + sim.outside.hurricanesPassed);
        }
        System.out.println("TOTALS (5 years): alive " + aliveTot + "/" + peopleTot
                + " | driftwood " + dw + " (" + String.format("%.1f", dw / 5.0) + "/year)"
                + " bottles " + bot + " crates " + crates + " (useful " + cu + ", junk " + cj
                + ", damaged " + cd + ")"
                + " | planes " + pl + " (" + String.format("%.1f", pl / 5.0) + "/year)"
                + " | sharks " + ss + "/" + se + "/" + sa
                + " | rips " + rt + " (rescued " + rr + ", drowned " + rd + ")"
                + " | reef cuts " + rc);
        check(dw >= 60 && dw <= 250, "driftwood per 5 years off: " + dw);
        check(bot >= 5, "too few bottles in 5 years: " + bot);
        check(cu > 0 && cj > 0, "crate split missing useful or junk in 5 years");
        // Driftwood is seasoning, not a pipeline: at most 4 meals per
        // useful crate, a handful of useful crates a year.
        check(cu <= 30, "too many useful crates in 5 years — driftwood is feeding the camp: " + cu);
        check(pl >= 2 && pl <= 30, "planes per 5 years off: " + pl);
        check(ss >= 10, "too few shark sightings in 5 years: " + ss);
        check(rc >= 20, "too few reef cuts in 5 years: " + rc);
        check(rt >= 2, "too few rip tides in 5 years: " + rt);
        // The outside world must not collapse the camp: the v1.5 band
        // was 5–8 alive at 365 days per seed (of 10 + babies). Hold the
        // floor, not the ceiling.
        check(aliveTot >= 20, "outside world collapsed the camp: " + aliveTot + "/" + peopleTot + " alive");
    }

    // ------------------------------------------------------------- determinism

    private static void determinism() {
        System.out.println("=== Determinism (same seed, 30 days) ===");
        Sim a = Sim.create(99L, START_EPOCH);
        a.advance(30 * Sim.DAY_MINUTES);
        Sim b = Sim.create(99L, START_EPOCH);
        b.advance(30 * Sim.DAY_MINUTES);
        String ja = a.toJson();
        String jb = b.toJson();
        System.out.println("JSON identical: " + ja.equals(jb)
                + " (length " + ja.length() + ", driftwood " + a.outside.driftwoodCount
                + ", planes " + a.outside.planesSeen + ")");
        check(ja.equals(jb), "same seed did not produce byte-identical JSON");
    }

    // -------------------------------------------------------------- migration

    private static void migration() throws Exception {
        System.out.println("=== v1.5 save migration (no outside / year-type keys) ===");
        Sim sim = Sim.create(20261127L, START_EPOCH);
        sim.advance(30 * Sim.DAY_MINUTES);
        @SuppressWarnings("unchecked")
        Map<String, Object> map = sim.toJsonMap();
        // A v1.5 save has no "outside" key at all, and no year-type
        // keys inside "macro".
        map.remove("outside");
        @SuppressWarnings("unchecked")
        Map<String, Object> macro = (Map<String, Object>) map.get("macro");
        macro.remove("yearType");
        macro.remove("yearTypeYear");
        macro.remove("hurricaneSeasonCount");
        macro.remove("droughtYearCount");
        macro.remove("lastHurricaneMinute");
        macro.remove("lastDroughtMinute");
        Sim loaded = Sim.fromJsonMap(map);
        System.out.println("Migrated save: driftwood=" + loaded.outside.driftwoodCount
                + " (expect 0), bottles=" + loaded.outside.bottlesFound
                + " (expect 0), yearType=" + loaded.macro.yearType + " (expect 0, ordinary)");
        check(loaded.outside.driftwoodCount == 0, "migrated driftwood wrong");
        check(loaded.outside.keptBottles.isEmpty(), "migrated bottles wrong");
        check(loaded.macro.yearType == 0, "migrated year type wrong");
        loaded.advance(Sim.DAY_MINUTES);
        System.out.println("Migrated world advanced another day OK (log " + loaded.log.size()
                + ", driftwood now " + loaded.outside.driftwoodCount + ").");
        // Round-trip: outside state + year type survive a save/load.
        Sim rt = Sim.create(20261127L, START_EPOCH);
        rt.outside.driftwoodCount = 7;
        rt.outside.bottlesFound = 2;
        rt.outside.keptBottles.add(OutsideWorld.BOTTLE_MESSAGES[0]);
        rt.outside.planesSeen = 1;
        rt.outside.sharkAttacks = 1;
        rt.outside.reefCuts = 3;
        rt.macro.yearType = 2;
        rt.macro.hurricaneSeasonCount = 1;
        Sim rtLoaded = Sim.fromJson(rt.toJson());
        check(rtLoaded.outside.driftwoodCount == 7, "round-trip lost driftwood");
        check(rtLoaded.outside.keptBottles.size() == 1
                && rtLoaded.outside.keptBottles.get(0).equals(OutsideWorld.BOTTLE_MESSAGES[0]),
                "round-trip lost a kept bottle");
        check(rtLoaded.outside.planesSeen == 1, "round-trip lost planes");
        check(rtLoaded.outside.sharkAttacks == 1, "round-trip lost shark attacks");
        check(rtLoaded.outside.reefCuts == 3, "round-trip lost reef cuts");
        check(rtLoaded.macro.yearType == 2, "round-trip lost year type");
        check(rtLoaded.macro.hurricaneSeasonCount == 1, "round-trip lost hurricane count");
        System.out.println("Outside + year-type round-trip OK.");
    }

    // ---------------------------------------------------------------- helpers

    private static int countLog(Sim sim, String needle) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text.contains(needle)) n++;
        }
        return n;
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            failures++;
            System.out.println("  CHECK FAILED: " + message);
        }
    }
}

package com.castaway.sim.engine;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * v1.7 group 5 probe: night, sleep and the senses — the deprivation
 * link measured in live play, not only staged.
 *
 * <p>Measures: night-watch occurrences (and that the watcher really
 * stays up and comes up short); insomnia (and that it interrupts
 * sleep); sleep-deprivation levels and their measured effect on
 * decisions (forage/fish/hunt success deprived vs rested, plus
 * mistake counts); moonlight-work events; place smell/sound
 * identities; deafness growing with age (and the deaf missing a call
 * for help); save/load round-trip and old-save tolerance;
 * determinism; and a 3-seed x 365-day balance sanity.
 *
 * <p>NOT shipped in the APK — lives in sim/test/. Run:
 * {@code cd sim && javac --release 17 -d /tmp/v17night
 * $(find src test -name '*.java') && java -cp /tmp/v17night
 * com.castaway.sim.engine.ProbeV17NightSenses}
 */
public final class ProbeV17NightSenses {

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

    public static void main(String[] args) throws Exception {
        stagedWatchIsReal();
        stagedInsomniaInterruptsSleep();
        stagedDebtLevels();
        stagedMoonlight();
        stagedDeafness();
        placeIdentities();
        migrationAndDeterminism();
        liveDeprivationEffect();
        balanceSanity();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------ staged

    private static void stagedWatchIsReal() {
        System.out.println("=== staged: the night watch is real ===");
        Sim sim = fresh(20261127L);
        // 22:00 on day 1.
        sim.elapsedMinutes = 14 * 60;
        sim.nightSenses.tickHourly(sim);
        check(sim.nightSenses.watchNights == 1, "a night watch starts at 22:00");
        Person watcher = sim.getPerson(sim.nightSenses.lastWatcherId);
        check(watcher != null && watcher.alive, "the watcher is a real person");
        // The watcher is kept awake, not sent to bed.
        check(watcher.activity == Types.Activity.TEND_FIRE
                        && watcher.activityMinutesLeft == 300,
                "the watcher stays up tending the fire (got " + watcher.activity
                        + " " + watcher.activityMinutesLeft + " min)");
        check("is on night watch.".equals(watcher.activityDetail),
                "the watch shows in the right-now line");
        // Rotation: someone else watches the next night.
        sim.elapsedMinutes = 14 * 60 + Sim.DAY_MINUTES;
        sim.nightSenses.tickHourly(sim);
        check(sim.nightSenses.lastWatcherId != watcher.id || sim.nightSenses.watchNights == 1,
                "the watch rotates to someone else the next night");
        // The first watcher comes up short: advance to the next morning
        // and read the night back. (Fresh sim, day 2 08:00.)
        Sim sim2 = fresh(20261127L);
        sim2.elapsedMinutes = 14 * 60;
        sim2.nightSenses.tickHourly(sim2);
        Person w2 = sim2.getPerson(sim2.nightSenses.lastWatcherId);
        sim2.advance(10 * 60); // 22:00 -> 08:00
        NightSenses.NightState ws = sim2.nightSenses.stateFor(w2.id);
        System.out.println("  watcher=" + w2.firstName + " shortNights after watch night=" + ws.shortNights
                + " shortNightsTotal=" + sim2.nightSenses.shortNightsTotal);
        check(ws.shortNights >= 1, "the watcher comes up short the morning after the watch");
    }

    private static void stagedInsomniaInterruptsSleep() {
        System.out.println("=== staged: insomnia interrupts sleep ===");
        Sim sim = fresh(20261127L);
        Person frank = sim.getPerson(0);
        frank.mind.stress = 90;
        frank.activity = Types.Activity.SLEEP;
        frank.activityMinutesLeft = 420;
        frank.activityDetail = "sleeps.";
        sim.elapsedMinutes = 15 * 60; // 23:00
        int calls = 0;
        while (sim.nightSenses.insomniaEvents == 0 && calls < 300) {
            sim.nightSenses.tickHourly(sim);
            calls++;
        }
        System.out.println("  insomnia fired after " + calls + " night hours; activity now=" + frank.activity);
        check(sim.nightSenses.insomniaEvents == 1, "a stressed sleeper lies awake (0 in 300 night hours)");
        check(frank.activity == Types.Activity.IDLE,
                "insomnia interrupts the sleep itself (activity=" + frank.activity + ")");
        check(frank.body.sleep < 100, "insomnia costs real sleep");
        // One bad night per person per night, at most.
        for (int i = 0; i < 200; i++) sim.nightSenses.tickHourly(sim);
        check(sim.nightSenses.insomniaEvents == 1,
                "insomnia fires at most once per person per night (got "
                        + sim.nightSenses.insomniaEvents + ")");
    }

    private static void stagedDebtLevels() {
        System.out.println("=== staged: deprivation levels ===");
        Sim sim = fresh(20261127L);
        Person daniel = sim.getPerson(5);
        NightSenses.NightState s = sim.nightSenses.stateFor(daniel.id);
        check(sim.nightSenses.deprivationLevel(sim, daniel) == 0, "rested is level 0");
        s.shortNights = 1;
        check(sim.nightSenses.deprivationLevel(sim, daniel) == 1, "one short night is level 1");
        s.shortNights = 2;
        check(sim.nightSenses.deprivationLevel(sim, daniel) == 1, "two short nights is still level 1");
        s.shortNights = 3;
        check(sim.nightSenses.deprivationLevel(sim, daniel) == 2, "three short nights is level 2");
        s.shortNights = 0;
        daniel.body.sleep = 10;
        check(sim.nightSenses.deprivationLevel(sim, daniel) == 1,
                "running on an empty sleep need is level 1 even after a good night");
        daniel.body.sleep = 80;
        daniel.body.addCondition(new BodyCondition(Types.ConditionType.EXHAUSTION, null, 30,
                sim.elapsedMinutes, "exhaustion"));
        check(sim.nightSenses.deprivationLevel(sim, daniel) == 2,
                "carrying the exhaustion condition is level 2");
        // Sleep debt: three short nights bring exhaustion (coordinator's staged shape).
        Sim sim2 = fresh(20261127L);
        Person frank = sim2.getPerson(0);
        for (int i = 0; i < 5; i++) {
            frank.body.sleep = 10;
            sim2.nightSenses.tickDaily(sim2);
        }
        check(sim2.nightSenses.exhaustionFromDebt >= 1, "three short nights bring exhaustion");
        check(frank.body.hasCondition(Types.ConditionType.EXHAUSTION),
                "the exhaustion condition is really on the body");
    }

    private static void stagedMoonlight() {
        System.out.println("=== staged: moonlight work ===");
        Sim sim = fresh(20261127L);
        Person daniel = sim.getPerson(5);
        daniel.skills[Types.Skill.FISHING.ordinal()] = 50;
        sim.island.addResource(Types.Resource.FISH, 100);
        // Day 15, 23:00 — the first full moon.
        sim.elapsedMinutes = 14L * Sim.DAY_MINUTES + 15 * 60;
        System.out.println("  illumination=" + String.format("%.2f", Moon.illumination(sim))
                + " moonlight=" + String.format("%.2f", Moon.moonlight(sim)));
        check(Moon.illumination(sim) > 0.9, "day 15 is a full moon");
        int calls = 0;
        while (sim.nightSenses.moonlightCatches == 0 && calls < 200) {
            sim.nightSenses.tickHourly(sim);
            calls++;
        }
        System.out.println("  moonlight catch after " + calls + " bright hours; catches="
                + sim.nightSenses.moonlightCatches);
        check(sim.nightSenses.moonlightCatches > 0, "someone fishes by moonlight on a full moon (0 in 200 hours)");
        boolean fishInStore = false;
        for (FoodItem f : sim.island.foodStores) {
            if (f.kind == Types.FoodKind.FISH_RAW) fishInStore = true;
        }
        check(fishInStore, "the moonlight catch is real food in the stores");
        // A new moon catches nothing.
        Sim sim2 = fresh(20261127L);
        Person daniel2 = sim2.getPerson(5);
        daniel2.skills[Types.Skill.FISHING.ordinal()] = 50;
        sim2.island.addResource(Types.Resource.FISH, 100);
        sim2.elapsedMinutes = 15 * 60; // day 1, 23:00 — new moon
        for (int i = 0; i < 100; i++) sim2.nightSenses.tickHourly(sim2);
        check(sim2.nightSenses.moonlightCatches == 0, "no moonlight fishing on a new moon (got "
                + sim2.nightSenses.moonlightCatches + ")");
    }

    private static void stagedDeafness() {
        System.out.println("=== staged: deafness with age ===");
        Sim sim = fresh(20261127L);
        Person frank = sim.getPerson(0);
        Person maya = sim.getPerson(1);
        frank.ageYears = 80;
        for (int i = 0; i < 400; i++) sim.nightSenses.tickDaily(sim);
        System.out.println("  frank hearingLoss after 400 days at 80=" + String.format("%.1f", sim.nightSenses.hearingLossOf(frank))
                + " notices=" + sim.nightSenses.hearingNotices);
        check(sim.nightSenses.hearingLossOf(frank) > 25, "hearing fades past the first threshold with age");
        check(sim.nightSenses.hearingNotices >= 1, "crossing a hearing threshold is noticed and logged");
        check(sim.nightSenses.hearingLossOf(maya) == 0, "the young hear fine");
        // A damaged ear fades faster.
        Sim sim2 = fresh(20261127L);
        Person frank2 = sim2.getPerson(0);
        frank2.ageYears = 80;
        frank2.body.damagePart(BodyPart.EAR_LEFT, 60);
        for (int i = 0; i < 100; i++) sim2.nightSenses.tickDaily(sim2);
        Sim sim3 = fresh(20261127L);
        Person frank3 = sim3.getPerson(0);
        frank3.ageYears = 80;
        for (int i = 0; i < 100; i++) sim3.nightSenses.tickDaily(sim3);
        System.out.println("  100 days at 80: damaged ear=" + String.format("%.1f", sim2.nightSenses.hearingLossOf(frank2))
                + " vs sound ears=" + String.format("%.1f", sim3.nightSenses.hearingLossOf(frank3)));
        check(sim2.nightSenses.hearingLossOf(frank2) > sim3.nightSenses.hearingLossOf(frank3),
                "a damaged ear loses hearing faster");
        // The deaf miss a call for help: everyone deaf, someone withdrawing.
        Sim sim4 = fresh(20261127L);
        for (Person p : sim4.people) {
            if (p.ageYears > 0) sim4.nightSenses.stateFor(p.id).hearingLoss = 80;
        }
        Person rosa = sim4.getPerson(4);
        rosa.mind.willToLive = 20;
        rosa.mind.grief = 80;
        sim4.advance(30 * Sim.DAY_MINUTES);
        System.out.println("  all-deaf camp, 30d: missedNotices=" + sim4.nightSenses.missedNotices);
        check(sim4.nightSenses.missedNotices > 0, "a deaf camp misses calls for help (0 in 30 days)");
    }

    private static void placeIdentities() {
        System.out.println("=== staged: place smell/sound identities ===");
        Sim sim = fresh(20261127L);
        Set<String> seen = new HashSet<>();
        for (Types.Place place : Types.Place.values()) {
            String a = NightSenses.atmosphere(sim, place);
            check(!a.isEmpty(), "every place has an atmosphere line: " + place);
            seen.add(a);
        }
        System.out.println("  distinct atmospheres across 8 places: " + seen.size());
        check(seen.size() == 8, "each place smells and sounds like itself (got " + seen.size() + " distinct)");
        String beachA = NightSenses.atmosphere(sim, Types.Place.BEACH);
        String beachB = NightSenses.atmosphere(sim, Types.Place.BEACH);
        check(beachA.equals(beachB), "a place reads the same under the same sky (no flicker)");
        // The second sentence follows the weather, not a template.
        sim.island.rainMmPerHour = 5;
        String rainy = NightSenses.atmosphere(sim, Types.Place.BEACH);
        check(rainy.contains("Rain"), "rain changes what the beach smells/sounds like: " + rainy);
        sim.island.rainMmPerHour = 0;
        String dry = NightSenses.atmosphere(sim, Types.Place.BEACH);
        check(!dry.contains("Rain drums"), "no rain line on a dry day");
        // Person-page sleep state and front-page night line exist.
        Person daniel = sim.getPerson(5);
        sim.nightSenses.stateFor(daniel.id).shortNights = 2;
        String summary = sim.nightSenses.summary(sim, daniel);
        System.out.println("  person summary (2 short nights): " + summary);
        check(summary.contains("Tired"), "the person page says tired after short nights");
        check("tired".equals(NightSenses.sleepWord(sim, daniel)), "sleepWord says tired");
        sim.nightSenses.watchNights = 1;
        sim.nightSenses.lastWatcherId = daniel.id;
        sim.nightSenses.lastWatchDay = sim.dayNumber();
        String front = sim.nightSenses.frontLine(sim);
        check(front != null && front.contains("Night"), "the front page gets a night line: " + front);
        String night = sim.nightSenses.nightSummary(sim);
        check(night.contains("Moon"), "the night section names the moon: " + night);
    }

    private static void migrationAndDeterminism() throws Exception {
        System.out.println("=== migration + determinism ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        String json = sim.toJson();
        Sim loaded = Sim.fromJson(json);
        check(loaded.nightSenses.watchNights == sim.nightSenses.watchNights, "round-trip keeps watchNights");
        check(loaded.nightSenses.insomniaEvents == sim.nightSenses.insomniaEvents, "round-trip keeps insomniaEvents");
        check(loaded.nightSenses.workAttemptsRested == sim.nightSenses.workAttemptsRested, "round-trip keeps work counters");
        check(loaded.nightRng.getState() == sim.nightRng.getState(), "round-trip keeps the night RNG state");
        loaded.advance(Sim.DAY_MINUTES);
        sim.advance(Sim.DAY_MINUTES);
        check(loaded.toJson().equals(sim.toJson()), "a reloaded world advances identically");
        // Old save: no nightSenses key, no nightRngState — loads with
        // everyone hearing fine and no watch roster yet, then runs.
        Map<String, Object> old = Json.parseObject(json);
        old.remove("nightSenses");
        old.remove("nightRngState");
        Sim migrated = Sim.fromJsonMap(old);
        check(migrated.nightSenses.watchNights == 0, "an old save loads with no watch roster");
        check(migrated.nightSenses.hearingLossOf(migrated.getPerson(0)) == 0, "an old save loads with everyone hearing fine");
        migrated.advance(2 * Sim.DAY_MINUTES);
        check(migrated.nightSenses.watchNights > 0, "a migrated save starts watching");
        // Determinism: same seed, same days, byte-identical JSON.
        Sim a = fresh(7L);
        Sim b = fresh(7L);
        a.advance(60 * Sim.DAY_MINUTES);
        b.advance(60 * Sim.DAY_MINUTES);
        check(a.toJson().equals(b.toJson()), "same seed + same days is byte-identical after 60 days");
        System.out.println("  round-trip + old-save + determinism OK");
    }

    // ------------------------------------------------------------ live

    private static void liveDeprivationEffect() {
        System.out.println("=== live: deprivation -> decisions (6 seeds x 365d) ===");
        long[] seeds = {20261127L, 7L, 42L, 99L, 1234L, 555L};
        int aliveTotal = 0;
        int watch = 0, insomnia = 0, sounds = 0, moon = 0, shortN = 0, exh = 0, mis = 0, morn = 0, missed = 0;
        int attR = 0, sucR = 0, attD = 0, sucD = 0;
        double frankLoss = 0, maxLoss = 0;
        int wipes = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(365 * Sim.DAY_MINUTES);
            int alive = sim.aliveCount();
            aliveTotal += alive;
            if (alive == 0) wipes++;
            watch += sim.nightSenses.watchNights;
            insomnia += sim.nightSenses.insomniaEvents;
            sounds += sim.nightSenses.nightSounds;
            moon += sim.nightSenses.moonlightCatches;
            shortN += sim.nightSenses.shortNightsTotal;
            exh += sim.nightSenses.exhaustionFromDebt;
            mis += sim.nightSenses.mistakesFromDebt;
            morn += sim.nightSenses.morningNotices;
            missed += sim.nightSenses.missedNotices;
            attR += sim.nightSenses.workAttemptsRested;
            sucR += sim.nightSenses.workSuccessRested;
            attD += sim.nightSenses.workAttemptsDeprived;
            sucD += sim.nightSenses.workSuccessDeprived;
            Person frank = sim.getPerson(0);
            double fl = sim.nightSenses.hearingLossOf(frank);
            frankLoss += fl;
            for (Person p : sim.people) maxLoss = Math.max(maxLoss, sim.nightSenses.hearingLossOf(p));
            System.out.println("  seed " + seed + ": alive=" + alive + "/" + sim.people.size()
                    + " watch=" + sim.nightSenses.watchNights
                    + " insomnia=" + sim.nightSenses.insomniaEvents
                    + " sounds=" + sim.nightSenses.nightSounds
                    + " moon=" + sim.nightSenses.moonlightCatches
                    + " shortNights=" + sim.nightSenses.shortNightsTotal
                    + " exhDebt=" + sim.nightSenses.exhaustionFromDebt
                    + " mistakes=" + sim.nightSenses.mistakesFromDebt
                    + " frankHearing=" + String.format("%.1f", fl));
        }
        double restedRate = attR == 0 ? 0 : 100.0 * sucR / attR;
        double deprivedRate = attD == 0 ? 0 : 100.0 * sucD / attD;
        System.out.println("  TOTALS: watchNights=" + watch + " insomnia=" + insomnia + " nightSounds=" + sounds
                + " moonlightCatches=" + moon + " shortNights=" + shortN + " exhaustionFromDebt=" + exh
                + " mistakesFromDebt=" + mis + " morningNotices=" + morn + " missedNotices=" + missed);
        System.out.println("  WORK: rested " + sucR + "/" + attR + " = " + String.format("%.1f", restedRate) + "%"
                + " | deprived " + sucD + "/" + attD + " = " + String.format("%.1f", deprivedRate) + "%"
                + " | gap " + String.format("%.1f", restedRate - deprivedRate) + " points");
        System.out.println("  HEARING: mean Frank loss=" + String.format("%.1f", frankLoss / seeds.length)
                + " max loss anyone=" + String.format("%.1f", maxLoss));
        System.out.println("  alive mean=" + String.format("%.2f", aliveTotal / (double) seeds.length) + " wipes=" + wipes);
        check(watch > 0, "the night watch fires in live play");
        check(insomnia > 0, "insomnia fires in live play");
        check(sounds > 0, "night sounds fire in live play");
        check(moon > 0, "moonlight fishing fires in live play");
        check(shortN > 0, "short nights happen in live play");
        check(exh > 0, "sleep debt brings exhaustion in live play");
        check(attD > 100, "deprived people work enough to measure (got " + attD + " attempts)");
        check(attR > 100, "rested people work enough to measure (got " + attR + " attempts)");
        check(deprivedRate < restedRate, "deprived workers succeed less often (rested "
                + String.format("%.1f", restedRate) + "% vs deprived " + String.format("%.1f", deprivedRate) + "%)");
        check(frankLoss / seeds.length > 0, "the oldest founder's hearing fades in live play");
        // Coordinator's baseline band: the draft tree wiped 1 seed in 6
        // and v1.6.2 shipped at 1 wipe in 20 — one wipe in six is the
        // accepted envelope, not a failure of this group.
        check(wipes <= 1, "at most one wipe in 6 seeds, got " + wipes);
    }

    private static void balanceSanity() {
        System.out.println("=== balance sanity (3 seeds x 365d) ===");
        long[] seeds = {20261127L, 7L, 42L};
        int total = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            long t0 = System.nanoTime();
            sim.advance(365 * Sim.DAY_MINUTES);
            long ms = (System.nanoTime() - t0) / 1_000_000;
            int alive = sim.aliveCount();
            total += alive;
            System.out.println("  seed " + seed + ": alive=" + alive + "/" + sim.people.size()
                    + " in " + ms + " ms; log=" + sim.log.size()
                    + " exhDebt=" + sim.nightSenses.exhaustionFromDebt
                    + " mistakes=" + sim.nightSenses.mistakesFromDebt);
            check(alive > 0, "seed " + seed + " wiped");
        }
        double mean = total / (double) seeds.length;
        System.out.println("  365d mean alive=" + String.format("%.2f", mean) + " (v1.6.2 baseline ~6.0)");
        check(mean >= 5 && mean <= 8, "365d survival stays in the v1.6 band (5-8), got " + mean);
    }
}

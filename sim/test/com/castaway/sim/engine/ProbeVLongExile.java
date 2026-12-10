package com.castaway.sim.engine;

/**
 * v1.9.1 longevity round-4 M1 probe: exile survival.
 *
 * <p>Spec: suite-vlongevity/round4-m1-spec.md §7. Every check uses full
 * {@code Sim.advance} — never {@code customsDay}, which never runs
 * {@code decayNeeds} and is precisely how this bug shipped (the staged
 * {@code ProbeV16Customs} exile batches are blind to it).
 *
 * <p>Run:
 * {@code cd sim && javac --release 17 -d <classes> $(find src test -name '*.java')
 * && java -cp <classes> com.castaway.sim.engine.ProbeVLongExile}
 *
 * <p>NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeVLongExile {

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

    /**
     * Stage an exile: set the three values, then cast out. Marcus
     * (id 8) throughout, as in ProbeV16Customs. Reason strings must be
     * exact: "murder" for the murder arm (the bar string in
     * upkeepExiles), "theft" for the return arm.
     */
    private static Person exileStaged(Sim sim, int personId, String reason,
            double hunger, double thirst, double willToLive) {
        Person p = sim.getPerson(personId);
        p.body.hunger = hunger;
        p.body.thirst = thirst;
        p.mind.willToLive = willToLive;
        Customs.exile(sim, p, reason);
        return p;
    }

    /** Same average as Customs.avgAffinityFromCamp (private): mean
     *  affinity to the exile across living non-infant camp members. */
    private static double avgAffinityFromCamp(Sim sim, Person p) {
        double total = 0;
        int n = 0;
        for (Person q : sim.people) {
            if (!q.alive || q.id == p.id || q.ageYears == 0) continue;
            total += q.affinityTo(p.id);
            n++;
        }
        return n == 0 ? 0 : total / n;
    }

    // ------------------------------------------------------------ lottery-odds
    // sampling (Arm D, measured inside Arms A/B under Sim.advance)

    private static int hungerClassified = 0, hungerWins = 0;
    private static int thirstClassified = 0, thirstWins = 0;
    private static int daysSkipped = 0;

    /** One day's lottery sample: snapshot before/after a 1440-minute
     *  advance. Classify a day iff the exile is alive at both
     *  snapshots, the before-value is in the no-clamp band, and the
     *  delta is exactly a lottery outcome (hunger +25/-15; thirst
     *  +20/-15). All other days are skipped (clamped at 0/100, or
     *  moved by a residual drain such as Macro sun / mourning). */
    private static void sampleLotteryDay(Sim sim, Person marcus) {
        boolean aliveBefore = marcus.alive;
        double h0 = marcus.body.hunger;
        double t0 = marcus.body.thirst;
        sim.advance(Sim.DAY_MINUTES);
        if (!aliveBefore || !marcus.alive) {
            daysSkipped++;
            return;
        }
        double dh = marcus.body.hunger - h0;
        double dt = marcus.body.thirst - t0;
        boolean hClass = h0 >= 15 && h0 <= 75 && (dh == 25 || dh == -15);
        boolean tClass = t0 >= 15 && t0 <= 80 && (dt == 20 || dt == -15);
        if (hClass) {
            hungerClassified++;
            if (dh == 25) hungerWins++;
        }
        if (tClass) {
            thirstClassified++;
            if (dt == 20) thirstWins++;
        }
        if (!hClass || !tClass) daysSkipped++;
    }

    // ------------------------------------------------------------ Arm A

    private static void armAHealthyMurder() {
        System.out.println("=== Arm A: healthy murder-exiles survive (seeds 201-212, 90d) ===");
        int alive30 = 0, alive60 = 0, alive90 = 0, stillExiled60 = 0, returns90 = 0;
        int deadStarv = 0, deadDehy = 0, deadGiveUp = 0, deadOther = 0;
        for (long seed = 201; seed <= 212; seed++) {
            Sim sim = fresh(seed);
            Person marcus = exileStaged(sim, 8, "murder", 70, 70, 70);
            boolean everReturned = false;
            for (int day = 1; day <= 90; day++) {
                sampleLotteryDay(sim, marcus);
                if (marcus.alive && !marcus.exiled) everReturned = true;
                if (day == 30 && marcus.alive) alive30++;
                if (day == 60) {
                    if (marcus.alive) {
                        alive60++;
                        if (marcus.exiled) stillExiled60++;
                    }
                }
                if (day == 90 && marcus.alive) alive90++;
            }
            if (everReturned) returns90++;
            if (!marcus.alive) {
                if (marcus.deathCause == Types.DeathCause.STARVATION) deadStarv++;
                else if (marcus.deathCause == Types.DeathCause.DEHYDRATION) deadDehy++;
                else if (marcus.deathCause == Types.DeathCause.GIVING_UP) deadGiveUp++;
                else deadOther++;
            }
            System.out.println("  seed " + seed + ": final alive=" + marcus.alive + " exiled=" + marcus.exiled
                    + " cause=" + marcus.deathCause + " deathDay="
                    + (marcus.deathMinute < 0 ? "-" : marcus.deathMinute / Sim.DAY_MINUTES));
        }
        System.out.println("  alive at 30d: " + alive30 + "/12, at 60d: " + alive60
                + "/12 (still exiled: " + stillExiled60 + "), at 90d: " + alive90 + "/12");
        System.out.println("  returns by 90d: " + returns90
                + "; deaths by cause: STARVATION=" + deadStarv + " DEHYDRATION=" + deadDehy
                + " GIVING_UP=" + deadGiveUp + " other=" + deadOther);
        check(alive30 >= 9, "A1: healthy murder-exiles alive at 30d (got " + alive30 + "/12, need >= 9)");
        check(alive60 >= 7, "A2: healthy murder-exiles alive at 60d (got " + alive60 + "/12, need >= 7)");
        check(stillExiled60 == alive60, "A2: all alive at 60d still exiled (got " + stillExiled60 + " of " + alive60 + ")");
        check(returns90 == 0, "A3: murder-exiles never return (got " + returns90 + " returns by 90d)");
        check(alive90 >= 5, "A4: healthy murder-exiles alive at 90d (got " + alive90 + "/12, need >= 5)");
    }

    // ------------------------------------------------------------ Arm B

    private static void armBHealthyTheft() {
        System.out.println("=== Arm B: healthy theft-exiles survive AND return (seeds 221-232, 60d) ===");
        int alive30 = 0, returned60 = 0;
        for (long seed = 221; seed <= 232; seed++) {
            Sim sim = fresh(seed);
            Person marcus = exileStaged(sim, 8, "theft", 70, 70, 70);
            boolean everReturned = false;
            boolean aliveAt30 = false;
            for (int day = 1; day <= 60; day++) {
                sampleLotteryDay(sim, marcus);
                if (marcus.alive && !marcus.exiled) everReturned = true;
                if (day == 30 && marcus.alive) aliveAt30 = true;
            }
            if (aliveAt30) alive30++;
            if (everReturned) returned60++;
            System.out.println("  seed " + seed + ": alive30=" + aliveAt30 + " returned60=" + everReturned
                    + " final alive=" + marcus.alive + " exiled=" + marcus.exiled
                    + " avgCampAffinity60=" + String.format("%.1f", avgAffinityFromCamp(sim, marcus)));
        }
        System.out.println("  alive at 30d: " + alive30 + "/12, returned by 60d: " + returned60 + "/12");
        check(alive30 >= 9, "B1: healthy theft-exiles alive at 30d (got " + alive30 + "/12, need >= 9)");
        check(returned60 >= 6, "B2: healthy theft-exiles returned by 60d (got " + returned60 + "/12, need >= 6)");
        check(returned60 >= 1, "B3: at least one healthy theft-exile returned (got " + returned60 + ")");
    }

    // ------------------------------------------------------------ Arm C

    private static void armCWeak() {
        System.out.println("=== Arm C: weak exiles still die (seeds 301-312, 30d) ===");
        int deadByDay2 = 0, deadByDay30 = 0, earlyStarvDehy = 0;
        for (long seed = 301; seed <= 312; seed++) {
            Sim sim = fresh(seed);
            Person marcus = exileStaged(sim, 8, "theft", 15, 15, 12);
            for (int day = 1; day <= 30; day++) {
                sim.advance(Sim.DAY_MINUTES);
            }
            boolean dead2 = !marcus.alive && marcus.deathMinute <= 2L * Sim.DAY_MINUTES;
            boolean dead30 = !marcus.alive;
            if (dead2) {
                deadByDay2++;
                if (marcus.deathCause == Types.DeathCause.STARVATION
                        || marcus.deathCause == Types.DeathCause.DEHYDRATION) earlyStarvDehy++;
            }
            if (dead30) deadByDay30++;
            System.out.println("  seed " + seed + ": dead=" + dead30 + " deathDay="
                    + (marcus.deathMinute < 0 ? "-" : marcus.deathMinute / Sim.DAY_MINUTES)
                    + " cause=" + marcus.deathCause);
        }
        System.out.println("  dead by end of day 2: " + deadByDay2 + "/12, dead by day 30: " + deadByDay30
                + "/12, day-1/2 STARVATION/DEHYDRATION: " + earlyStarvDehy);
        check(deadByDay2 >= 5, "C1: weak exiles dead by end of day 2 (got " + deadByDay2 + "/12, need >= 5)");
        check(deadByDay30 >= 10, "C2: weak exiles dead by day 30 (got " + deadByDay30 + "/12, need >= 10)");
        check(earlyStarvDehy >= 3, "C3: day-1/2 deaths by STARVATION/DEHYDRATION (got " + earlyStarvDehy + ", need >= 3)");
    }

    // ------------------------------------------------------------ Arm D

    private static void armDLotteryOdds() {
        System.out.println("=== Arm D: lottery odds unchanged (sampled inside Arms A/B) ===");
        double hWin = hungerClassified == 0 ? 0 : (double) hungerWins / hungerClassified;
        double tWin = thirstClassified == 0 ? 0 : (double) thirstWins / thirstClassified;
        System.out.println("  hunger: classified=" + hungerClassified + " wins=" + hungerWins
                + " winFraction=" + String.format("%.3f", hWin) + " (true 0.55, bar [0.45, 0.65])");
        System.out.println("  thirst: classified=" + thirstClassified + " wins=" + thirstWins
                + " winFraction=" + String.format("%.3f", tWin) + " (true 0.70, bar [0.60, 0.80])");
        System.out.println("  days skipped (clamped / residual-drain / dead): " + daysSkipped);
        check(hungerClassified >= 100, "D1: >= 100 classified hunger-days (got " + hungerClassified + ")");
        check(hWin >= 0.45 && hWin <= 0.65, "D1: hunger win fraction in [0.45, 0.65] (got " + String.format("%.3f", hWin) + ")");
        check(thirstClassified >= 100, "D2: >= 100 classified thirst-days (got " + thirstClassified + ")");
        check(tWin >= 0.60 && tWin <= 0.80, "D2: thirst win fraction in [0.60, 0.80] (got " + String.format("%.3f", tWin) + ")");
    }

    // ------------------------------------------------------------ Arm E

    private static void armESick() {
        System.out.println("=== Arm E: sick exile may still die (seeds 401-402, 7d; REPORTED, not a bar) ===");
        for (long seed = 401; seed <= 402; seed++) {
            Sim sim = fresh(seed);
            Person marcus = exileStaged(sim, 8, "murder", 70, 70, 70);
            marcus.body.addCondition(new BodyCondition(Types.ConditionType.FOOD_POISONING, null, 50,
                    sim.elapsedMinutes, "sick: food poisoning at exile"));
            sim.advance(7 * Sim.DAY_MINUTES);
            System.out.println("  seed " + seed + ": alive=" + marcus.alive + " cause=" + marcus.deathCause
                    + " deathDay=" + (marcus.deathMinute < 0 ? "-" : marcus.deathMinute / Sim.DAY_MINUTES));
        }
    }

    // ------------------------------------------------------------ Arm F

    private static void armFAgentAndSaveLoad() {
        System.out.println("=== Arm F: Agent gate + save/load ===");
        Sim sim = fresh(20261127L);
        Person marcus = exileStaged(sim, 8, "theft", 70, 70, 70);
        sim.advance(Sim.DAY_MINUTES);
        System.out.println("  live exile after 1 day: location=" + marcus.location
                + " activity=" + marcus.activity + " detail=\"" + marcus.activityDetail + "\"");
        check(marcus.location == Types.Place.CLIFFS, "F1: live exile left the cliffs");
        check(marcus.activityDetail.contains("cliffs"),
                "F1: live exile is not sitting alone at the cliffs: " + marcus.activityDetail);

        Sim sim2 = fresh(20261127L);
        Person m2 = exileStaged(sim2, 8, "murder", 70, 70, 70);
        sim2.advance(30 * Sim.DAY_MINUTES);
        String json = sim2.toJson();
        Sim loaded = Sim.fromJson(json);
        Person lm = loaded.getPerson(8);
        System.out.println("  after save/load at 30d: alive=" + lm.alive + " exiled=" + lm.exiled);
        check(lm.alive, "F2: murder-exile died before the save/load round-trip");
        check(lm.exiled, "F2: murder-exile lost the exiled flag in save/load");
        loaded.advance(30 * Sim.DAY_MINUTES);
        System.out.println("  after +30d post-load: alive=" + lm.alive + " exiled=" + lm.exiled
                + " (murder must never return)");
        check(lm.exiled || !lm.alive, "F2: murder-exile returned after save/load");
        if (lm.alive) check(lm.exiled, "F2: living murder-exile is no longer exiled after save/load + 30d");
    }

    public static void main(String[] args) throws Exception {
        long t0 = System.currentTimeMillis();
        armAHealthyMurder();
        armBHealthyTheft();
        armCWeak();
        armDLotteryOdds();
        armESick();
        armFAgentAndSaveLoad();
        System.out.println("  (wall " + ((System.currentTimeMillis() - t0) / 1000) + "s)");
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }
}

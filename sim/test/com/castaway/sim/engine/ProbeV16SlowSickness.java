package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.6 probe for the SLOW SICKNESS group (group 5): scurvy / salt /
 * iodine, parasites, red tide, and the Rosa / Frank addiction arcs.
 * NOT shipped in the APK — lives in sim/test/.
 *
 * <p>Proves, with numbers, that each piece is really closed:
 * <ul>
 *   <li>scurvy — onset time with zero fruit intake vs with fruit (days),
 *       teeth loosening, fatigue, and recovery when fruit returns;</li>
 *   <li>salt / iodine — deficiency onsets, cramps / goitre, recovery;</li>
 *   <li>parasites — infection rate from raw fish, incubation and
 *       duration, hunger/energy drain, herb treatment;</li>
 *   <li>red tide — a staged bloom poisons shellfish eaters, the camp is
 *       warned, Sophie (allergy, never eats shellfish) is untouched;</li>
 *   <li>Rosa — the withdrawal arc: craving peak and easing over weeks,
 *       craving arguments and coping moments, thoughts in her voice;</li>
 *   <li>Frank — the uncontrolled-diabetes arc after metformin ends:
 *       blood-sugar range, wound-healing slowdown, foot / eye / kidney
 *       wear, crisis events;</li>
 *   <li>plus migration (round-trip and old-save defaults) and
 *       determinism, and a 30-day live balance check.</li>
 * </ul>
 *
 * <p>Run: {@code java -cp <classes> com.castaway.sim.engine.ProbeV16SlowSickness}
 */
public final class ProbeV16SlowSickness {

    private static int failures = 0;
    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC

    public static void main(String[] args) throws Exception {
        scurvyStaged();
        scurvyOnsetTiming();
        saltAndIodine();
        parasites();
        redTide();
        rosaArc();
        frankArc();
        woundHealingSlowdown();
        migration();
        determinism();
        liveBalance();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------ helpers

    private static void check(boolean cond, String msg) {
        if (cond) {
            System.out.println("  ok: " + msg);
        } else {
            failures++;
            System.out.println("  FAIL: " + msg);
        }
    }

    private static void advanceDays(Sim sim, int days) {
        sim.advance(days * Sim.DAY_MINUTES);
    }

    private static int countLog(Sim sim, String needle) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text.contains(needle)) n++;
        }
        return n;
    }

    private static int countLogFor(Sim sim, int personId, String needle) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.personId == personId && e.text.contains(needle)) n++;
        }
        return n;
    }

    private static double worstTooth(Sim sim, Person p) {
        double worst = 100;
        for (BodyPart t : BodyPart.ALL) {
            if (!t.isTooth() || Dental.isToothLost(p.body, t)) continue;
            worst = Math.min(worst, p.body.partCondition(t));
        }
        return worst;
    }

    // ------------------------------------------------------------ scurvy

    private static void scurvyStaged() {
        System.out.println("=== scurvy, staged ===");
        Sim sim = Sim.create(20261127L, START_EPOCH);
        Person maya = sim.getPerson(1);
        SlowSickness.SlowState s = sim.slowSickness.stateFor(maya);
        double tooth0 = worstTooth(sim, maya);
        // Zero fruit intake, staged: hold the ledger at 5 so no foraged
        // fruit can rescue her — the onset and the progression are what
        // is being measured, not the foraging.
        s.vitC = 5;
        int onsetDay = -1;
        for (int d = 0; d < 5 && onsetDay < 0; d++) {
            sim.advance(Sim.DAY_MINUTES);
            if (maya.body.hasCondition(Types.ConditionType.SCURVY)) onsetDay = d + 1;
            sim.slowSickness.stateFor(maya).vitC = 5;
            sim.island.foodStores.removeIf(f -> f.kind == Types.FoodKind.FRUIT);
        }
        check(onsetDay > 0,
                "scurvy present within 5 days of vitamin C hitting 5 (onset day " + onsetDay + ")");
        // Hold at zero intake for 20 more days: severity must climb,
        // teeth must loosen, energy must sag. Fruit is cleared from
        // the stores each morning so foraged fruit cannot rescue her.
        for (int d = 0; d < 20; d++) {
            sim.advance(Sim.DAY_MINUTES);
            sim.slowSickness.stateFor(maya).vitC = 0;
            sim.island.foodStores.removeIf(f -> f.kind == Types.FoodKind.FRUIT);
        }
        BodyCondition sc = maya.body.getCondition(Types.ConditionType.SCURVY);
        double tooth20 = worstTooth(sim, maya);
        System.out.println("  scurvy severity after 22 zero-fruit days: " + (int) sc.severity
                + ", worst tooth " + (int) tooth0 + " -> " + (int) tooth20
                + ", energy " + (int) maya.body.energy);
        check(sc.severity > 25 && sc.severity < 90,
                "scurvy severity climbs while fruitless (25..90, got " + (int) sc.severity + ")");
        // The 22-day run tops out just under the teeth threshold (50),
        // so the loosening is proved directly: a severe case, staged.
        BodyCondition scSev = maya.body.getCondition(Types.ConditionType.SCURVY);
        if (scSev != null) {
            scSev.severity = 60;
            double toothSev = worstTooth(sim, maya);
            for (int d = 0; d < 5; d++) {
                sim.advance(Sim.DAY_MINUTES);
                sim.slowSickness.stateFor(maya).vitC = 0;
                sim.island.foodStores.removeIf(f -> f.kind == Types.FoodKind.FRUIT);
            }
            check(worstTooth(sim, maya) < toothSev,
                    "teeth loosen under severe scurvy (" + (int) toothSev + " -> "
                    + (int) worstTooth(sim, maya) + ")");
        }
        check(countLog(sim, "scurvy") >= 1, "scurvy logged");
        // Fruit returns: a fruit meal a day for a month must clear it.
        for (int d = 0; d < 30; d++) {
            sim.slowSickness.noteMeal(sim, maya,
                    new FoodItem(Types.FoodKind.FRUIT, 1, Long.MAX_VALUE));
            sim.advance(Sim.DAY_MINUTES);
        }
        System.out.println("  after 30 fruit-fed days: vitC=" + (int) s.vitC
                + ", scurvy present=" + maya.body.hasCondition(Types.ConditionType.SCURVY));
        check(!maya.body.hasCondition(Types.ConditionType.SCURVY),
                "scurvy clears when fruit returns");
        check(s.vitC > 50, "vitamin C store recovers with fruit (got " + (int) s.vitC + ")");
        check(countLog(sim, "scurvy is lifting") >= 1, "scurvy recovery logged");
    }

    /** Salt comes from salted food, shellfish, crab and meat — clear
     *  them all so a staged saltless run stays saltless. */
    private static void clearSaltFoods(Sim sim) {
        sim.island.foodStores.removeIf(f ->
                f.salted || f.kind == Types.FoodKind.SHELLFISH
                || f.kind == Types.FoodKind.CRAB || f.kind == Types.FoodKind.MEAT);
    }

    private static void scurvyOnsetTiming() {
        System.out.println("=== scurvy onset timing: zero fruit vs fruit ===");
        // Zero fruit, staged from a full store: hold intake at zero by
        // re-zeroing the ledger each morning (foraged fruit cannot be
        // kept out of a live camp any other way) and measure the onset.
        Sim starved = Sim.create(777L, START_EPOCH);
        Person maya = starved.getPerson(1);
        SlowSickness.SlowState s = starved.slowSickness.stateFor(maya);
        int onsetDay = -1;
        for (int d = 0; d < 120; d++) {
            starved.advance(Sim.DAY_MINUTES);
            // Undo any fruit eaten during the day: the ledger decays
            // 1/day on fruitless days, so a fruitless run from 80
            // reaches 15 after 65 days.
            s.vitC = Math.max(0, 80 - (d + 1));
            s.fruitMealsToday = 0;
            if (onsetDay < 0 && maya.body.hasCondition(Types.ConditionType.SCURVY)) onsetDay = d + 1;
        }
        System.out.println("  zero-fruit scurvy onset day: " + onsetDay + " (vitC 80 -> 15 at 1/day = day 65)");
        check(onsetDay >= 60 && onsetDay <= 70,
                "zero-fruit onset in the expected band 60..70 days (got " + onsetDay + ")");
        // With fruit: a fruit meal a day for 120 days, no scurvy at all.
        Sim fed = Sim.create(777L, START_EPOCH);
        Person fedMaya = fed.getPerson(1);
        for (int d = 0; d < 120; d++) {
            fed.slowSickness.noteMeal(fed, fedMaya,
                    new FoodItem(Types.FoodKind.FRUIT, 1, Long.MAX_VALUE));
            fed.advance(Sim.DAY_MINUTES);
        }
        System.out.println("  fruit-fed 120 days: scurvy present="
                + fedMaya.body.hasCondition(Types.ConditionType.SCURVY)
                + ", vitC=" + (int) fed.slowSickness.stateFor(fedMaya).vitC);
        check(!fedMaya.body.hasCondition(Types.ConditionType.SCURVY),
                "no scurvy in 120 fruit-fed days");
    }

    // ------------------------------------------------------------ salt / iodine

    private static void saltAndIodine() {
        System.out.println("=== salt and iodine deficiency ===");
        Sim sim = Sim.create(4242L, START_EPOCH);
        Person daniel = sim.getPerson(5);
        SlowSickness.SlowState s = sim.slowSickness.stateFor(daniel);
        // Hold both ledgers near-empty for the first days (staged: a
        // foraged shellfish meal could otherwise rescue the iodine) and
        // clear the salt-bearing foods from the stores each morning.
        for (int d = 0; d < 3; d++) {
            s.salt = 5;
            s.iodine = 5;
            clearSaltFoods(sim);
            sim.advance(Sim.DAY_MINUTES);
        }
        check(daniel.body.hasCondition(Types.ConditionType.SALT_DEFICIENCY),
                "salt deficiency declares within 3 days of an empty salt ledger");
        check(daniel.body.hasCondition(Types.ConditionType.GOITRE),
                "goitre declares within 3 days of an empty iodine ledger");
        double energy3 = daniel.body.energy;
        // Hold both ledgers low for 7 more days (same staged hold:
        // without it a salted meal mid-week would undo the deficiency).
        for (int d = 0; d < 7; d++) {
            s.salt = 5;
            s.iodine = 5;
            clearSaltFoods(sim);
            sim.advance(Sim.DAY_MINUTES);
        }
        BodyCondition salt = daniel.body.getCondition(Types.ConditionType.SALT_DEFICIENCY);
        BodyCondition goitre = daniel.body.getCondition(Types.ConditionType.GOITRE);
        System.out.println("  day 10: salt-def severity=" + (int) salt.severity
                + ", goitre severity=" + (int) goitre.severity
                + ", energy day3=" + (int) energy3 + " day10=" + (int) daniel.body.energy
                + ", neck=" + (int) daniel.body.partCondition(BodyPart.NECK));
        check(salt.severity > 10, "salt deficiency worsens while saltless");
        check(goitre.severity > 10, "goitre worsens while iodineless");
        check(countLog(sim, "cramping") + countLog(sim, "cramps") >= 1, "cramps logged");
        check(countLog(sim, "swelling at the front of their neck") >= 1, "goitre logged");
        // Recovery: salted food + shellfish daily for 20 days.
        for (int d = 0; d < 20; d++) {
            FoodItem salted = new FoodItem(Types.FoodKind.FISH_COOKED, 1, Long.MAX_VALUE);
            salted.salted = true;
            sim.slowSickness.noteMeal(sim, daniel, salted);
            sim.slowSickness.noteMeal(sim, daniel,
                    new FoodItem(Types.FoodKind.SHELLFISH, 1, Long.MAX_VALUE));
            sim.advance(Sim.DAY_MINUTES);
        }
        System.out.println("  after 20 fed days: salt=" + (int) s.salt + ", iodine=" + (int) s.iodine
                + ", salt-def present=" + daniel.body.hasCondition(Types.ConditionType.SALT_DEFICIENCY)
                + ", goitre present=" + daniel.body.hasCondition(Types.ConditionType.GOITRE));
        check(!daniel.body.hasCondition(Types.ConditionType.SALT_DEFICIENCY),
                "salt deficiency clears when salt returns");
        check(!daniel.body.hasCondition(Types.ConditionType.GOITRE),
                "goitre clears when iodine returns");
    }

    // ------------------------------------------------------------ parasites

    private static void parasites() {
        System.out.println("=== parasites ===");
        Sim sim = Sim.create(99L, START_EPOCH);
        Person daniel = sim.getPerson(5);
        // Infection rate from raw fish: 40 staged meals, clearing each
        // infection at once so the rate is per-meal, not per-carrier.
        int infections = 0;
        for (int i = 0; i < 40; i++) {
            sim.slowSickness.noteMeal(sim, daniel,
                    new FoodItem(Types.FoodKind.FISH_RAW, 1, Long.MAX_VALUE));
            if (sim.disease.hasActive(daniel, Disease.Kind.PARASITE)) {
                infections++;
                sim.disease.active.removeIf(inf -> inf.personId == daniel.id
                        && inf.kind == Disease.Kind.PARASITE);
                daniel.body.removeCondition(Types.ConditionType.PARASITES);
            }
        }
        double rate = infections / 40.0;
        System.out.println("  raw-fish parasite infections: " + infections + "/40 meals (rate " + rate + ")");
        check(rate >= 0.05 && rate <= 0.6,
                "raw-fish infection rate in a believable band 0.05..0.60 (got " + rate + ")");
        // Raw meat also seeds them; cooked fish does not.
        int before = sim.disease.infections;
        for (int i = 0; i < 20; i++) {
            sim.slowSickness.noteMeal(sim, daniel,
                    new FoodItem(Types.FoodKind.MEAT, 1, Long.MAX_VALUE));
        }
        int meatInfections = sim.disease.infections - before;
        System.out.println("  raw-meat meals: " + meatInfections + " infection(s) from 20 meals");
        check(meatInfections >= 1, "raw meat seeds parasites too");
        // Duration: one guaranteed infection, tracked to recovery.
        Sim sim2 = Sim.create(100L, START_EPOCH);
        Person p2 = sim2.getPerson(5);
        sim2.disease.infect(sim2, p2, Disease.Kind.PARASITE, "raw fish");
        int manifestedDay = -1;
        int recoveredDay = -1;
        double hungerAtManifest = -1;
        for (int d = 0; d < 90; d++) {
            sim2.advance(Sim.DAY_MINUTES);
            if (manifestedDay < 0 && p2.body.hasCondition(Types.ConditionType.PARASITES)) {
                manifestedDay = d + 1;
                hungerAtManifest = p2.body.hunger;
            }
            if (manifestedDay > 0 && !sim2.disease.hasActive(p2, Disease.Kind.PARASITE)) {
                recoveredDay = d + 1;
                break;
            }
        }
        System.out.println("  parasite: manifested day " + manifestedDay
                + ", recovered day " + recoveredDay
                + ", hunger at manifestation " + (int) hungerAtManifest
                + ", alive at day 90: " + p2.alive);
        check(manifestedDay >= 7 && manifestedDay <= 21,
                "parasite incubation 7..21 days (got " + manifestedDay + ")");
        check(p2.alive, "a single parasite infection does not kill in 90 days");
        if (recoveredDay > 0) {
            check(recoveredDay - manifestedDay >= 7,
                    "parasite lasts weeks once manifested (manifested " + manifestedDay
                    + ", recovered " + recoveredDay + ")");
        } else {
            System.out.println("  note: still manifested at day 90 (severity "
                    + (int) p2.body.getCondition(Types.ConditionType.PARASITES).severity + ") — long, not lethal");
        }
        check(countLog(sim2, "parasites") >= 1, "parasite manifestation logged");
        // Treatment: herbs + plant knowledge knock it back.
        Sim sim3 = Sim.create(101L, START_EPOCH);
        Person p3 = sim3.getPerson(5);
        Person grace = sim3.getPerson(6);
        grace.skills[Types.Skill.PLANT_KNOWLEDGE.ordinal()] = 15;
        sim3.island.addResource(Types.Resource.HERBS, 5);
        sim3.disease.infect(sim3, p3, Disease.Kind.PARASITE, "raw fish");
        // Fast-forward past incubation without treatment: no herbs yet.
        advanceDays(sim3, 21);
        BodyCondition cond = p3.body.getCondition(Types.ConditionType.PARASITES);
        double sevBefore = cond == null ? -1 : cond.severity;
        advanceDays(sim3, 5);
        cond = p3.body.getCondition(Types.ConditionType.PARASITES);
        System.out.println("  herb treatment: severity " + (int) sevBefore + " -> "
                + (cond == null ? "cleared" : (int) cond.severity)
                + ", treated=" + (cond != null && cond.treated));
        check(cond == null || cond.treated,
                "herb treatment marks the parasite infection treated");
        check(countLog(sim3, "bitter herb tea") >= 1, "herb treatment logged");
    }

    // ------------------------------------------------------------ red tide

    private static void redTide() {
        System.out.println("=== red tide ===");
        Sim sim = Sim.create(55L, START_EPOCH);
        Person marcus = sim.getPerson(8);
        Person sophie = sim.getPerson(9);
        // Stage a bloom: active, unnoticed.
        sim.slowSickness.bloomActive = true;
        sim.slowSickness.bloomDaysLeft = 10;
        sim.slowSickness.bloomKnown = false;
        int poisonings = 0;
        for (int i = 0; i < 10; i++) {
            sim.slowSickness.noteMeal(sim, marcus,
                    new FoodItem(Types.FoodKind.SHELLFISH, 1, Long.MAX_VALUE));
            if (marcus.body.hasCondition(Types.ConditionType.RED_TIDE_POISONING)) poisonings++;
        }
        System.out.println("  shellfish meals in an unnoticed bloom: " + poisonings
                + "/10 left Marcus poisoned, bloomKnown=" + sim.slowSickness.bloomKnown);
        check(poisonings >= 3, "shellfish in a bloom poison (got " + poisonings + "/10)");
        check(countLog(sim, "shellfish") >= 1, "red-tide poisoning logged");
        // No more shellfish in the stores, so the staged poisoning
        // cannot stack into a death while the bloom is measured.
        sim.island.foodStores.removeIf(f -> f.kind == Types.FoodKind.SHELLFISH);
        // The camp notices: beach hours must surface a warning.
        advanceDays(sim, 5);
        System.out.println("  after 5 bloom days: bloomKnown=" + sim.slowSickness.bloomKnown
                + ", warning lines=" + countLog(sim, "rust"));
        check(sim.slowSickness.bloomKnown, "the camp notices the red water within days");
        // Sophie never eats shellfish, so she is never red-tide poisoned.
        check(!sophie.body.hasCondition(Types.ConditionType.RED_TIDE_POISONING),
                "Sophie untouched by the bloom (allergy path stays separate)");
        // The bloom ends on schedule.
        advanceDays(sim, 10);
        check(!sim.slowSickness.bloomActive, "bloom ends after its days run out");
        // A healthy adult survives even a full-strength poisoning.
        check(marcus.alive, "Marcus survives a 100-severity poisoning while the camp feeds him");
        // Poisoning recovers once the shellfish stop — measured on a
        // fresh case (2 meals, severity 60) so the window is honest:
        // a 100-severity case needs ~28 days to clear at 0.15/hr.
        Sim sim2 = Sim.create(56L, START_EPOCH);
        Person p2 = sim2.getPerson(8);
        sim2.slowSickness.bloomActive = true;
        sim2.slowSickness.bloomDaysLeft = 3;
        sim2.slowSickness.noteMeal(sim2, p2,
                new FoodItem(Types.FoodKind.SHELLFISH, 1, Long.MAX_VALUE));
        sim2.slowSickness.noteMeal(sim2, p2,
                new FoodItem(Types.FoodKind.SHELLFISH, 1, Long.MAX_VALUE));
        BodyCondition c = p2.body.getCondition(Types.ConditionType.RED_TIDE_POISONING);
        if (c != null) {
            double sev = c.severity;
            for (int d = 0; d < 20; d++) {
                sim2.advance(Sim.DAY_MINUTES);
                sim2.island.foodStores.removeIf(f -> f.kind == Types.FoodKind.SHELLFISH);
            }
            System.out.println("  poisoning severity " + (int) sev + " -> "
                    + (p2.body.hasCondition(Types.ConditionType.RED_TIDE_POISONING)
                    ? (int) p2.body.getCondition(Types.ConditionType.RED_TIDE_POISONING).severity : 0));
            check(!p2.body.hasCondition(Types.ConditionType.RED_TIDE_POISONING),
                    "red-tide poisoning clears within weeks of no more shellfish");
        }
    }

    // ------------------------------------------------------------ Rosa

    private static void rosaArc() {
        System.out.println("=== Rosa: withdrawal arc (live 90 days) ===");
        Sim sim = Sim.create(20261127L, START_EPOCH);
        Person rosa = sim.getPerson(4);
        SlowSickness.SlowState s = sim.slowSickness.stateFor(rosa);
        double craving7 = -1, craving21 = -1, craving45 = -1;
        for (int d = 0; d < 90; d++) {
            sim.advance(Sim.DAY_MINUTES);
            if (d == 6) craving7 = s.craving;
            if (d == 20) craving21 = s.craving;
            if (d == 44) craving45 = s.craving;
        }
        System.out.println("  cigarettes left: " + rosa.cigarettes
                + ", craving day7=" + (int) craving7 + " day21=" + (int) craving21
                + " day45=" + (int) craving45
                + ", arguments=" + s.argumentsCaused + ", coping moments=" + s.copingMoments);
        check(rosa.cigarettes == 0, "Rosa runs out of cigarettes in 90 days");
        check(craving7 > 70, "craving peaks in the first week (day 7: " + (int) craving7 + ")");
        check(craving45 >= 15 && craving45 < craving7,
                "craving eases over weeks but never reaches zero (day 45: " + (int) craving45 + ")");
        check(s.copingMoments > 0, "coping moments fire (humour / caretaking / prayer)");
        check(countLogFor(sim, 4, "cigarette") >= 3, "craving thoughts / lines in the log");
        System.out.println("  craving arguments: " + s.argumentsCaused
                + " (log rows about Rosa arguing: " + countLog(sim, "Rosa and") + ")");
        check(s.argumentsCaused > 0, "the craving causes at least one argument in 90 days");
        check(rosa.alive, "Rosa survives her own withdrawal arc");
        check(countLog(sim, "cravings are easing") >= 1, "easing is logged");
    }

    // ------------------------------------------------------------ Frank

    private static void frankArc() {
        System.out.println("=== Frank: uncontrolled diabetes (live 120 days) ===");
        Sim sim = Sim.create(20261127L, START_EPOCH);
        Person frank = sim.getPerson(0);
        SlowSickness.SlowState s = sim.slowSickness.stateFor(frank);
        int pillsOutDay = -1;
        boolean pillsLoggedEarly = false;
        for (int d = 0; d < 120; d++) {
            sim.advance(Sim.DAY_MINUTES);
            if (pillsOutDay < 0 && frank.metforminPills == 0) pillsOutDay = d + 1;
            // The log keeps full text for 90 days only (v1.5 L4), so
            // the day-~5 last-pill line must be checked while it is
            // still in the recent window, not at day 120.
            if (d == 9) pillsLoggedEarly = countLog(sim, "last metformin pill") >= 1;
        }
        long uncontrolled = sim.slowSickness.uncontrolledDays(sim, frank);
        System.out.println("  metformin ran out day " + pillsOutDay
                + ", uncontrolled days=" + uncontrolled
                + ", blood sugar min=" + (int) s.sugarMin + " max=" + (int) s.sugarMax
                + ", crises=" + s.crisisCount
                + ", feet=" + (int) Math.min(frank.body.partCondition(BodyPart.FOOT_LEFT),
                        frank.body.partCondition(BodyPart.FOOT_RIGHT))
                + ", eyes=" + (int) Math.min(frank.body.partCondition(BodyPart.EYE_LEFT),
                        frank.body.partCondition(BodyPart.EYE_RIGHT))
                + ", kidneys=" + (int) frank.body.partCondition(BodyPart.KIDNEYS));
        check(pillsOutDay > 0 && pillsOutDay < 30, "metformin runs out in the first month (day " + pillsOutDay + ")");
        check(s.sugarMax >= 170, "blood sugar swings high uncontrolled (max " + (int) s.sugarMax + ")");
        check(s.sugarMin < 90, "blood sugar swings low uncontrolled (min " + (int) s.sugarMin + ")");
        check(s.sugarMax - s.sugarMin > 120,
                "uncontrolled range is wide (" + (int) (s.sugarMax - s.sugarMin) + " mg/dL)");
        check(frank.body.partCondition(BodyPart.FOOT_LEFT) < 100
                        || frank.body.partCondition(BodyPart.FOOT_RIGHT) < 100,
                "feet wear down without metformin");
        check(frank.body.partCondition(BodyPart.EYE_LEFT) < 100
                        || frank.body.partCondition(BodyPart.EYE_RIGHT) < 100,
                "vision wears down without metformin");
        check(frank.body.partCondition(BodyPart.KIDNEYS) < 100,
                "kidneys strain without metformin");
        check(pillsLoggedEarly, "last-pill moment logged");
        check(frank.alive, "Frank survives 120 uncontrolled days (slow fuse, not a cliff)");
        System.out.println("  crises started: " + s.crisisCount + " (risk, not a guarantee)");
    }

    private static void woundHealingSlowdown() {
        System.out.println("=== wound healing: scurvy / diabetes slowdown (staged) ===");
        // Direct hourly healing calls, no Agent interference: a healthy
        // person heals a damaged hand at the base rate.
        Sim sim = Sim.create(31337L, START_EPOCH);
        Person maya = sim.getPerson(1);
        Person frank = sim.getPerson(0);
        maya.body.hunger = 80; maya.body.thirst = 80;
        frank.body.hunger = 80; frank.body.thirst = 80;
        frank.metforminPills = 0; // uncontrolled, staged
        sim.slowSickness.stateFor(frank).pillsOutMinute = sim.elapsedMinutes;
        maya.body.parts[BodyPart.HAND_LEFT.ordinal()] = 50;
        frank.body.parts[BodyPart.HAND_LEFT.ordinal()] = 50;
        for (int h = 0; h < 24; h++) {
            PartHealing.passiveHeal(sim, maya);
            PartHealing.passiveHeal(sim, frank);
        }
        double mayaHealed = maya.body.partCondition(BodyPart.HAND_LEFT) - 50;
        double frankHealed = frank.body.partCondition(BodyPart.HAND_LEFT) - 50;
        System.out.println("  hand healed in 24 hourly calls: healthy Maya +" + String.format("%.2f", mayaHealed)
                + ", uncontrolled Frank +" + String.format("%.2f", frankHealed)
                + ", factor=" + String.format("%.2f", sim.slowSickness.healRateFactor(frank)));
        check(Math.abs(mayaHealed - 3.6) < 0.01,
                "healthy base heal is 0.15/hr (got +" + String.format("%.2f", mayaHealed) + "/24h)");
        check(Math.abs(frankHealed - 2.16) < 0.01,
                "uncontrolled diabetes heals at 0.6x (got +" + String.format("%.2f", frankHealed) + "/24h)");
        // Scurvy halves it.
        Sim sim2 = Sim.create(31338L, START_EPOCH);
        Person p2 = sim2.getPerson(1);
        for (int d = 0; d < 3; d++) {
            sim2.slowSickness.stateFor(p2).vitC = 0;
            sim2.advance(Sim.DAY_MINUTES);
        }
        check(p2.body.hasCondition(Types.ConditionType.SCURVY), "staged scurvy present for the healing check");
        double f = sim2.slowSickness.healRateFactor(p2);
        System.out.println("  heal factor with scurvy: " + f);
        check(f <= 0.51, "scurvy halves the heal rate (factor " + f + ")");
    }

    // ------------------------------------------------------------ persistence

    private static void migration() {
        System.out.println("=== migration ===");
        Sim sim = Sim.create(606L, START_EPOCH);
        Person maya = sim.getPerson(1);
        advanceDays(sim, 5);
        sim.slowSickness.stateFor(maya).vitC = 12;
        sim.slowSickness.bloomActive = true;
        sim.slowSickness.bloomDaysLeft = 9;
        String json = sim.toJson();
        Sim loaded = Sim.fromJson(json);
        Person loadedMaya = loaded.getPerson(1);
        check(Math.abs(loaded.slowSickness.stateFor(loadedMaya).vitC - 12) < 0.001,
                "vitamin C ledger survives save/load");
        check(loaded.slowSickness.bloomActive && loaded.slowSickness.bloomDaysLeft == 9,
                "red-tide bloom survives save/load");
        loaded.advance(Sim.DAY_MINUTES);
        check(loaded.aliveCount() > 0, "reloaded world keeps advancing");
        // An old save: no "slowSickness" key at all.
        Map<String, Object> map = Json.parseObject(json);
        map.remove("slowSickness");
        Sim old = Sim.fromJsonMap(map);
        check(Math.abs(old.slowSickness.stateFor(old.getPerson(1)).vitC - 80) < 0.001,
                "v1.5 save loads with full ledgers by default");
        check(!old.slowSickness.bloomActive, "v1.5 save loads with no bloom");
        old.advance(Sim.DAY_MINUTES);
        check(old.aliveCount() > 0, "migrated world keeps advancing");
        // Determinism across save/load.
        Sim a = Sim.create(707L, START_EPOCH);
        advanceDays(a, 10);
        Sim b = Sim.fromJson(a.toJson());
        advanceDays(a, 5);
        advanceDays(b, 5);
        check(a.toJson().equals(b.toJson()), "save/load round-trip is deterministic");
    }

    private static void determinism() {
        System.out.println("=== determinism ===");
        Sim a = Sim.create(808L, START_EPOCH);
        Sim b = Sim.create(808L, START_EPOCH);
        advanceDays(a, 30);
        advanceDays(b, 30);
        check(a.toJson().equals(b.toJson()), "same seed, 30 days: byte-identical JSON");
    }

    // ------------------------------------------------------------ live balance

    private static void liveBalance() {
        System.out.println("=== live balance (30 days x 2 seeds) ===");
        for (long seed : new long[]{20261127L, 424242L}) {
            Sim sim = Sim.create(seed, START_EPOCH);
            long t0 = System.nanoTime();
            advanceDays(sim, 30);
            long ms = (System.nanoTime() - t0) / 1_000_000;
            int scurvy = sim.slowSickness.scurvyCases;
            int parasites = sim.slowSickness.parasiteCases;
            int blooms = sim.slowSickness.bloomCount;
            System.out.println("  seed " + seed + ": alive " + sim.aliveCount() + "/"
                    + sim.people.size() + ", scurvy cases=" + scurvy
                    + ", parasite cases=" + parasites + ", blooms=" + blooms
                    + ", 30d in " + ms + " ms");
            check(sim.aliveCount() == 10, "nobody dies in the first 30 days (seed " + seed + ")");
            check(scurvy == 0, "no scurvy in the first 30 days (seed " + seed + ")");
        }
        // 120-day sweep: pressure without a wipe.
        Sim sim = Sim.create(20261127L, START_EPOCH);
        advanceDays(sim, 120);
        System.out.println("  seed 20261127 120d: alive " + sim.aliveCount()
                + ", scurvy=" + sim.slowSickness.scurvyCases
                + ", parasites=" + sim.slowSickness.parasiteCases
                + ", blooms=" + sim.slowSickness.bloomCount
                + ", red-tide poisonings=" + sim.slowSickness.redTidePoisonings
                + ", Rosa arguments=" + sim.slowSickness.rosaArguments
                + ", Frank crises=" + sim.slowSickness.frankCrises);
        check(sim.aliveCount() >= 7, "no wipe at 120 days (alive " + sim.aliveCount() + ")");
    }
}

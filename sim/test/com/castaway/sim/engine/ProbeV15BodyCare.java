package com.castaway.sim.engine;

/**
 * v1.5 body &amp; care probe (NOT shipped in the APK — lives in sim/test/).
 * Proves, with numbers, that each of the eight BODY &amp; CARE gaps is
 * really closed:
 *
 * <ul>
 *   <li>H7 wound care: a cleaned + bandaged cut infects far less often
 *       than an uncleaned one (paired seeds); a splinted fracture knits
 *       while an unsplinted one worsens;</li>
 *   <li>H8 blood: an untreated deep cut bleeds a person out; blood
 *       pressure falls as blood is lost;</li>
 *   <li>H11 teeth: a dead tooth gets pulled and the ache ends; a leaf
 *       chewed against an aching tooth eases it; a rotting tooth is
 *       lost;</li>
 *   <li>H13 part healing: a cut hand recovers, a damaged pelvis knits
 *       with no condition on it, and teeth never heal;</li>
 *   <li>H14 dead conditions: fractures, burns, sprains, exhaustion,
 *       grief, drowning and allergic reactions all fire — and Sophie's
 *       EpiPen saves her once;</li>
 *   <li>H12 organs: a failing liver/heart/brain/kidneys kills, while a
 *       broken finger does not; damaged intestines absorb less food;</li>
 *   <li>H9 immunity: baselines differ by age, surviving an infection
 *       leaves acquired immunity, and trauma marks count;</li>
 *   <li>H10 pain: pain is derived from conditions, forces rest, and
 *       slows work and sleep;</li>
 *   <li>plus a v1.4.0 save (no v1.5 keys) loads cleanly with defaults.</li>
 * </ul>
 *
 * <p>Run: {@code java -cp <classes>:<test-classes>
 * com.castaway.sim.engine.ProbeV15BodyCare}
 */
public final class ProbeV15BodyCare {

    private static final long EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC

    public static void main(String[] args) {
        h7WoundCare();
        h8Blood();
        h11Teeth();
        h13PartHealing();
        h14DeadConditions();
        h12Organs();
        h9Immunity();
        h10Pain();
        migrationV14();
        System.out.println("\nPROBE V15 BODY & CARE DONE — ALL CHECKS PASSED");
    }

    // ------------------------------------------------------------------- H7

    private static void h7WoundCare() {
        System.out.println("=== H7 wound care ===");
        // Paired seeds: same world, same cut — only the dressing differs.
        int uncleanedInfections = 0, cleanedInfections = 0;
        int seeds = 40;
        for (int s = 0; s < seeds; s++) {
            long seed = 1000 + s;
            // Uncleaned arm: no fibre, so nobody can tend the wound.
            Sim a = Sim.create(seed, EPOCH);
            a.island.resources[Types.Resource.FIBRE.ordinal()] = 0;
            Person mayaA = a.getPerson(1);
            mayaA.body.addCondition(new BodyCondition(Types.ConditionType.CUT, BodyPart.HAND_LEFT,
                    60, 0, "staged deep cut"));
            a.advance(30 * Sim.DAY_MINUTES);
            if (logContains(a, 1, "looks infected")) uncleanedInfections++;
            // Cleaned arm: the same cut, washed and bound.
            Sim b = Sim.create(seed, EPOCH);
            Person mayaB = b.getPerson(1);
            BodyCondition cut = new BodyCondition(Types.ConditionType.CUT, BodyPart.HAND_LEFT,
                    60, 0, "staged deep cut");
            cut.cleaned = true;
            cut.bandaged = true;
            mayaB.body.addCondition(cut);
            b.advance(30 * Sim.DAY_MINUTES);
            if (logContains(b, 1, "looks infected")) cleanedInfections++;
        }
        System.out.println("  infections in 30d, " + seeds + " paired seeds: uncleaned="
                + uncleanedInfections + " cleaned+bandaged=" + cleanedInfections);
        check(uncleanedInfections >= 8, "uncleaned cuts should infect often (" + uncleanedInfections + ")");
        check(cleanedInfections < uncleanedInfections,
                "cleaned wounds should infect less often (" + cleanedInfections + " vs " + uncleanedInfections + ")");
        // The care factors themselves, direct.
        BodyCondition c = new BodyCondition(Types.ConditionType.CUT, BodyPart.HAND_LEFT, 30, 0, "x");
        check(Math.abs(WoundCare.infectionChanceFactor(c) - 1.0) < 0.001, "untended factor should be 1.0");
        c.cleaned = true;
        check(Math.abs(WoundCare.infectionChanceFactor(c) - 0.35) < 0.001, "cleaned factor should be 0.35");
        c.bandaged = true;
        check(Math.abs(WoundCare.infectionChanceFactor(c) - 0.1925) < 0.001, "cleaned+bandaged factor should be 0.1925");
        check(Math.abs(WoundCare.bleedFactor(c) - 0.15) < 0.001, "bandaged bleed factor should be 0.15");
        // Splint: a splinted fracture knits, an unsplinted one worsens.
        Sim u = Sim.create(7, EPOCH);
        u.island.resources[Types.Resource.FIBRE.ordinal()] = 0;
        Person mu = u.getPerson(1);
        mu.body.damagePart(BodyPart.SHIN_LEFT, 25);
        mu.body.addCondition(new BodyCondition(Types.ConditionType.FRACTURE, BodyPart.SHIN_LEFT, 40, 0, "staged break"));
        u.advance(5 * Sim.DAY_MINUTES);
        BodyCondition fu = mu.body.getCondition(Types.ConditionType.FRACTURE);
        double fuSev = fu == null ? 0 : fu.severity;
        double fuPart = mu.body.partCondition(BodyPart.SHIN_LEFT);
        Sim s = Sim.create(7, EPOCH);
        Person ms = s.getPerson(1);
        ms.body.damagePart(BodyPart.SHIN_LEFT, 25);
        BodyCondition fs = new BodyCondition(Types.ConditionType.FRACTURE, BodyPart.SHIN_LEFT, 40, 0, "staged break");
        fs.splinted = true;
        ms.body.addCondition(fs);
        s.advance(5 * Sim.DAY_MINUTES);
        BodyCondition fs2 = ms.body.getCondition(Types.ConditionType.FRACTURE);
        double fsSev = fs2 == null ? 0 : fs2.severity;
        double fsPart = ms.body.partCondition(BodyPart.SHIN_LEFT);
        System.out.println("  fracture 5d: unsplinted severity " + (int) fuSev + " shin " + (int) fuPart
                + " | splinted severity " + (int) fsSev + " shin " + (int) fsPart);
        check(fuSev > 40, "unsplinted fracture should worsen (" + fuSev + ")");
        check(fsSev < 40, "splinted fracture should knit (" + fsSev + ")");
        check(fsPart > fuPart, "splinted shin should heal more (" + fsPart + " vs " + fuPart + ")");
    }

    // ------------------------------------------------------------------- H8

    private static void h8Blood() {
        System.out.println("=== H8 blood and bleeding ===");
        // An untreated deep cut bleeds a person out.
        Sim sim = Sim.create(11, EPOCH);
        sim.island.resources[Types.Resource.FIBRE.ordinal()] = 0; // no bandage possible
        Person maya = sim.getPerson(1);
        maya.body.addCondition(new BodyCondition(Types.ConditionType.CUT, BodyPart.HAND_LEFT,
                90, 0, "staged deep cut"));
        int deathDay = -1;
        for (int d = 0; d < 10 && maya.alive; d++) {
            sim.advance(Sim.DAY_MINUTES);
            if (!maya.alive) deathDay = d + 1;
        }
        System.out.println("  deep untreated cut: Maya died day " + deathDay
                + " cause=" + maya.deathCause + " — " + maya.deathNote);
        check(!maya.alive, "an untreated deep cut should kill by blood loss");
        check(maya.deathCause == Types.DeathCause.INJURY, "blood-loss death should be INJURY, was " + maya.deathCause);
        check(maya.deathNote.contains("bled out"), "death note should say bled out: " + maya.deathNote);
        // Blood pressure falls as blood is lost.
        Sim bled = Sim.create(12, EPOCH);
        Person pb = bled.getPerson(1);
        pb.body.bloodVolumeMl = 2500; // half the blood gone
        pb.body.hunger = 0; // starving: slow blood regeneration
        pb.body.thirst = 0;
        bled.advance(Sim.DAY_MINUTES);
        Sim whole = Sim.create(12, EPOCH);
        whole.advance(Sim.DAY_MINUTES);
        double sysBled = bled.getPerson(1).body.systolic;
        double sysWhole = whole.getPerson(1).body.systolic;
        double hrBled = bled.getPerson(1).body.heartRate;
        System.out.println("  after 1d: bled systolic=" + (int) sysBled + " heartRate=" + (int) hrBled
                + " | whole systolic=" + (int) sysWhole);
        check(sysBled < 105, "bled-out systolic should fall below 105 (" + (int) sysBled + ")");
        check(sysWhole > 112, "healthy systolic should stay near 120 (" + (int) sysWhole + ")");
        check(hrBled > 75, "bled-out heart should race (" + (int) hrBled + ")");
        // A shallow cut does not drain a person.
        Sim shallow = Sim.create(13, EPOCH);
        Person ps = shallow.getPerson(1);
        ps.body.addCondition(new BodyCondition(Types.ConditionType.CUT, BodyPart.HAND_LEFT,
                20, 0, "staged shallow cut"));
        shallow.advance(7 * Sim.DAY_MINUTES);
        System.out.println("  shallow cut 7d: blood=" + (int) ps.body.bloodVolumeMl + "ml alive=" + ps.alive);
        check(ps.alive && ps.body.bloodVolumeMl > 4000,
                "a shallow cut should not drain a person (" + (int) ps.body.bloodVolumeMl + "ml)");
    }

    // ------------------------------------------------------------------ H11

    private static void h11Teeth() {
        System.out.println("=== H11 teeth ===");
        // A dead tooth gets pulled and the ache ends.
        Sim sim = Sim.create(21, EPOCH);
        Person maya = sim.getPerson(1);
        setNeedsFine(maya);
        BodyPart tooth = BodyPart.TOOTH_U_R_MOLAR1;
        maya.body.damagePart(tooth, 85); // condition 15: dead
        maya.body.addCondition(new BodyCondition(Types.ConditionType.TOOTHACHE, tooth, 60, 0, "staged dead tooth"));
        sim.advance(3 * Sim.DAY_MINUTES);
        System.out.println("  dead tooth 3d: lost=" + Dental.isToothLost(maya.body, tooth)
                + " toothache=" + maya.body.hasCondition(Types.ConditionType.TOOTHACHE)
                + " pulled-log=" + logContains(sim, 1, "pulled"));
        check(Dental.isToothLost(maya.body, tooth), "a dead tooth should be pulled");
        check(!maya.body.hasCondition(Types.ConditionType.TOOTHACHE), "the ache should end with the tooth");
        check(logContains(sim, 1, "pulled"), "the pull should be in the log");
        // A leaf chewed against an aching tooth eases it.
        Sim sim2 = Sim.create(22, EPOCH);
        Person daniel = sim2.getPerson(5);
        setNeedsFine(daniel);
        BodyPart tooth2 = BodyPart.TOOTH_U_L_MOLAR1;
        daniel.body.addCondition(new BodyCondition(Types.ConditionType.TOOTHACHE, tooth2, 50, 0, "staged ache"));
        sim2.advance(3 * Sim.DAY_MINUTES);
        BodyCondition ache = daniel.body.getCondition(Types.ConditionType.TOOTHACHE);
        System.out.println("  aching tooth 3d: severity=" + (ache == null ? 0 : (int) ache.severity)
                + " chewed-log=" + logContains(sim2, 5, "chewed a bitter leaf")
                + " lost=" + Dental.isToothLost(daniel.body, tooth2));
        check(logContains(sim2, 5, "chewed a bitter leaf"), "someone should chew a leaf against the ache");
        check(!Dental.isToothLost(daniel.body, tooth2), "a living tooth should not be pulled");
        check(ache == null || ache.severity < 50, "the ache should ease after chewing");
        // A rotting tooth is lost. Mechanism first, deterministic: with
        // hygiene pinned at 0, the worst tooth must rot away quickly.
        Sim mech = Sim.create(23, EPOCH);
        Person frankMech = mech.getPerson(0);
        BodyPart mechTooth = BodyPart.TOOTH_L_L_MOLAR1;
        frankMech.body.damagePart(mechTooth, 95); // condition 5: nearly gone
        int mechCalls = 0;
        while (mechCalls < 2000 && !Dental.isToothLost(frankMech.body, mechTooth)) {
            frankMech.body.hygiene = 0;
            Dental.tickHourly(mech, frankMech);
            mechCalls++;
        }
        System.out.println("  decay mechanism: tooth lost after " + mechCalls + " hourly ticks at hygiene 0");
        check(Dental.isToothLost(frankMech.body, mechTooth), "a rotting tooth should be lost by decay");
        // Then live: two nearly-gone teeth, two months of island life.
        Sim sim3 = Sim.create(23, EPOCH);
        Person frank = sim3.getPerson(0);
        BodyPart tooth3 = BodyPart.TOOTH_L_L_MOLAR1;
        BodyPart tooth4 = BodyPart.TOOTH_L_L_MOLAR2;
        frank.body.damagePart(tooth3, 95); // condition 5: nearly gone
        frank.body.damagePart(tooth4, 95); // condition 5: nearly gone
        frank.body.hygiene = 0;
        sim3.advance(60 * Sim.DAY_MINUTES);
        System.out.println("  rotting teeth 60d live: lostCount=" + Dental.lostTeethCount(frank.body));
        check(Dental.lostTeethCount(frank.body) >= 1, "a rotting tooth should be lost within 60 days");
    }

    // ------------------------------------------------------------------ H13

    private static void h13PartHealing() {
        System.out.println("=== H13 part-condition healing ===");
        // A cut hand recovers as the cut closes.
        Sim sim = Sim.create(31, EPOCH);
        Person maya = sim.getPerson(1);
        maya.body.damagePart(BodyPart.HAND_LEFT, 30); // hand at 70
        maya.body.addCondition(new BodyCondition(Types.ConditionType.CUT, BodyPart.HAND_LEFT,
                20, 0, "staged cut"));
        sim.advance(10 * Sim.DAY_MINUTES);
        double hand = maya.body.partCondition(BodyPart.HAND_LEFT);
        System.out.println("  cut hand 10d: condition " + (int) hand + " (was 70)");
        check(hand >= 90, "a cut hand should mostly heal in 10 days (" + (int) hand + ")");
        // A damaged part with no condition on it knits on its own.
        Sim sim2 = Sim.create(32, EPOCH);
        Person maya2 = sim2.getPerson(1);
        maya2.body.damagePart(BodyPart.PELVIS, 20); // pelvis at 80, no condition
        sim2.advance(10 * Sim.DAY_MINUTES);
        double pelvis = maya2.body.partCondition(BodyPart.PELVIS);
        System.out.println("  pelvis 10d: condition " + (int) pelvis + " (was 80, no condition)");
        check(pelvis >= 95, "an unconditioned part should knit on its own (" + (int) pelvis + ")");
        // Teeth never heal.
        Sim sim3 = Sim.create(33, EPOCH);
        Person maya3 = sim3.getPerson(1);
        maya3.body.hygiene = 80;
        BodyPart tooth = BodyPart.TOOTH_U_L_MOLAR1;
        maya3.body.damagePart(tooth, 20); // tooth at 80
        sim3.advance(10 * Sim.DAY_MINUTES);
        double toothCond = maya3.body.partCondition(tooth);
        System.out.println("  tooth 10d: condition " + (int) toothCond + " (was 80 — must never rise)");
        check(toothCond <= 80.01, "teeth must never heal (" + toothCond + ")");
    }

    // ------------------------------------------------------------------ H14

    private static void h14DeadConditions() {
        System.out.println("=== H14 dead condition types ===");
        // Live counts across seeds: falls, burns and sprains should happen.
        // (Count "ankle" for sprains — every sprain line mentions the ankle;
        // count fracture phrases, not bare "shin", which also matches
        // "fishing line".)
        int fractures = 0, burns = 0, sprains = 0;
        for (int s = 0; s < 5; s++) {
            Sim sim = Sim.create(2000 + s, EPOCH);
            sim.advance(60 * Sim.DAY_MINUTES);
            fractures += countLog(sim, "broke their shin") + countLog(sim, "broken shin")
                    + countLog(sim, "shin is broken");
            burns += countLog(sim, "burned their hand");
            sprains += countLog(sim, "ankle");
        }
        System.out.println("  live 5 seeds x 60d: fractures=" + fractures + " burns=" + burns + " sprains=" + sprains);
        check(fractures >= 1, "fractures should happen in live play");
        check(burns >= 1, "burns should happen in live play");
        check(sprains >= 1, "sprains should happen in live play");
        // Staged falls and burns: the triggers can produce both outcomes.
        Sim fallSim = Sim.create(41, EPOCH);
        Person faller = fallSim.getPerson(1);
        int fallCalls = 0;
        boolean sawFracture = false, sawSprain = false;
        while (fallCalls < 1000 && !(sawFracture && sawSprain)) {
            faller.body.removeCondition(Types.ConditionType.FRACTURE);
            faller.body.removeCondition(Types.ConditionType.SPRAIN);
            InjuryEvents.maybeFall(fallSim, faller, Types.Activity.EXPLORE);
            fallCalls++;
            if (faller.body.hasCondition(Types.ConditionType.FRACTURE)) sawFracture = true;
            if (faller.body.hasCondition(Types.ConditionType.SPRAIN)) sawSprain = true;
        }
        System.out.println("  staged falls: fracture after " + fallCalls + " calls, sprain seen=" + sawSprain);
        check(sawFracture, "a fall should be able to break a bone");
        check(sawSprain, "a fall should be able to sprain an ankle");
        Sim burnSim = Sim.create(42, EPOCH);
        burnSim.island.fireLit = true;
        Person burner = burnSim.getPerson(1);
        int burnCalls = 0;
        while (burnCalls < 1000 && !burner.body.hasCondition(Types.ConditionType.BURN)) {
            InjuryEvents.maybeBurn(burnSim, burner, Types.Activity.TEND_FIRE);
            burnCalls++;
        }
        System.out.println("  staged burns: burn after " + burnCalls + " calls");
        check(burner.body.hasCondition(Types.ConditionType.BURN), "tending fire should be able to burn a hand");
        // Sophie's EpiPen: exposure fires, the pen saves her, once.
        int exposureAttempts = 0;
        Sim epiSim = null;
        Person sophie = null;
        for (long seed = 1; seed < 500; seed++) {
            Sim trial = Sim.create(seed, EPOCH);
            trial.island.foodStores.add(new FoodItem(Types.FoodKind.SHELLFISH, 2, 5000));
            Person s = trial.getPerson(9);
            InjuryEvents.maybeShellfishExposure(trial, s);
            exposureAttempts++;
            if (s.body.hasCondition(Types.ConditionType.ALLERGIC_REACTION)) {
                epiSim = trial;
                sophie = s;
                break;
            }
        }
        check(epiSim != null, "handling shellfish should be able to trigger Sophie's allergy");
        System.out.println("  shellfish exposure fired after " + exposureAttempts + " staged cooks");
        check(sophie.hasEpiPen, "Sophie should still have the EpiPen at the reaction's start");
        epiSim.advance(Sim.DAY_MINUTES);
        BodyCondition reaction = sophie.body.getCondition(Types.ConditionType.ALLERGIC_REACTION);
        // A pen-treated reaction (severity 25, decaying 0.05/min) heals
        // fully in under a day, so by now the condition is usually gone
        // entirely — that IS the pen working. Accept gone, or still
        // present but treated and capped.
        System.out.println("  after EpiPen: hasPen=" + sophie.hasEpiPen + " treated=" + (reaction != null && reaction.treated)
                + " severity=" + (reaction == null ? 0 : (int) reaction.severity) + " alive=" + sophie.alive
                + " penLog=" + logContains(epiSim, 9, "EpiPen"));
        check(!sophie.hasEpiPen, "the EpiPen should be used up");
        check(reaction == null || (reaction.treated && reaction.severity <= 35), "the reaction should be capped by the pen");
        check(logContains(epiSim, 9, "EpiPen"), "the EpiPen use should be in the log");
        check(sophie.alive, "Sophie should survive with the EpiPen");
        // Without the pen, the same reaction kills.
        Sim noPen = Sim.create(43, EPOCH);
        Person sophie2 = noPen.getPerson(9);
        sophie2.hasEpiPen = false;
        InjuryEvents.startAllergicReaction(noPen, sophie2, "staged exposure, no pen");
        noPen.advance(3 * Sim.DAY_MINUTES);
        System.out.println("  no EpiPen: alive=" + sophie2.alive + " cause=" + sophie2.deathCause);
        check(!sophie2.alive && sophie2.deathCause == Types.DeathCause.ALLERGIC_REACTION,
                "an untreated allergic reaction should kill");
        // Drowning: weak and alone in rough water.
        Sim drown = Sim.create(44, EPOCH);
        for (Person p : drown.people) {
            if (p.id != 1) p.location = Types.Place.JUNGLE;
        }
        Person maya = drown.getPerson(1);
        maya.location = Types.Place.BEACH;
        maya.body.energy = 10;
        drown.island.storm = true;
        int drownCalls = 0;
        while (drownCalls < 1000 && maya.alive) {
            InjuryEvents.maybeDrowning(drown, maya);
            drownCalls++;
        }
        System.out.println("  drowning: swept in after " + drownCalls + " calls, cause=" + maya.deathCause);
        check(!maya.alive && maya.deathCause == Types.DeathCause.DROWNING,
                "a weak person alone in rough water should drown");
        // Exhaustion from running on empty; grief from a death.
        Sim exh = Sim.create(45, EPOCH);
        Person me = exh.getPerson(1);
        me.body.sleep = 0;
        exh.advance(60);
        System.out.println("  exhaustion: present=" + me.body.hasCondition(Types.ConditionType.EXHAUSTION));
        check(me.body.hasCondition(Types.ConditionType.EXHAUSTION), "running on empty should become exhaustion");
        Sim griefSim = Sim.create(46, EPOCH);
        griefSim.die(griefSim.getPerson(0), Types.DeathCause.INJURY, "staged death");
        int grieving = 0;
        for (Person p : griefSim.people) {
            if (p.alive && p.body.hasCondition(Types.ConditionType.GRIEF)) grieving++;
        }
        System.out.println("  grief: " + grieving + " survivors carry a GRIEF condition");
        check(grieving >= 5, "a death should leave grief as a condition on the living");
    }

    // ------------------------------------------------------------------ H12

    private static void h12Organs() {
        System.out.println("=== H12 organs with distinct functions ===");
        // Each failing organ kills in its own way.
        checkOrganDeath(51, BodyPart.LIVER, Types.DeathCause.ILLNESS, "liver");
        checkOrganDeath(52, BodyPart.HEART, Types.DeathCause.INJURY, "heart");
        checkOrganDeath(53, BodyPart.BRAIN, Types.DeathCause.INJURY, "brain");
        checkOrganDeath(54, BodyPart.KIDNEYS, Types.DeathCause.ILLNESS, "kidneys");
        // A broken finger does not kill.
        Sim finger = Sim.create(55, EPOCH);
        Person pf = finger.getPerson(1);
        pf.body.damagePart(BodyPart.FINGER_L_INDEX, 90);
        finger.advance(10 * Sim.DAY_MINUTES);
        System.out.println("  broken finger 10d: alive=" + pf.alive + " health=" + (int) pf.body.overallHealth());
        check(pf.alive, "a broken finger must not kill");
        // Damaged intestines absorb less food.
        Sim gutSim = Sim.create(56, EPOCH);
        gutSim.island.salvageMealsLeft = 0;
        Person pg = gutSim.getPerson(1);
        pg.body.damagePart(BodyPart.INTESTINES, 100); // gut at 0
        pg.body.hunger = 0;
        gutSim.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 5, 5000));
        pg.activity = Types.Activity.EAT;
        pg.activityMinutesLeft = 1;
        gutSim.advance(2);
        double hungerGut = pg.body.hunger;
        Sim wholeSim = Sim.create(56, EPOCH);
        wholeSim.island.salvageMealsLeft = 0;
        Person pw = wholeSim.getPerson(1);
        pw.body.hunger = 0;
        wholeSim.island.foodStores.add(new FoodItem(Types.FoodKind.FRUIT, 5, 5000));
        pw.activity = Types.Activity.EAT;
        pw.activityMinutesLeft = 1;
        wholeSim.advance(2);
        double hungerWhole = pw.body.hunger;
        System.out.println("  one fruit meal: ruined gut hunger=" + (int) hungerGut + " healthy gut hunger=" + (int) hungerWhole);
        check(hungerGut < hungerWhole * 0.75, "a ruined gut should absorb far less (" + (int) hungerGut + " vs " + (int) hungerWhole + ")");
    }

    private static void checkOrganDeath(long seed, BodyPart organ, Types.DeathCause cause, String name) {
        Sim sim = Sim.create(seed, EPOCH);
        Person p = sim.getPerson(1);
        p.body.damagePart(organ, 95); // organ at 5: failing fast
        sim.advance(2 * Sim.DAY_MINUTES);
        System.out.println("  " + name + " at 5%: alive=" + p.alive + " cause=" + p.deathCause + " — " + p.deathNote);
        check(!p.alive, "a failed " + name + " should kill");
        check(p.deathCause == cause, name + " failure should be " + cause + ", was " + p.deathCause);
    }

    // ------------------------------------------------------------------- H9

    private static void h9Immunity() {
        System.out.println("=== H9 immune system ===");
        double mayaBase = ImmuneSystem.baseline(19, false, false);
        double frankBase = ImmuneSystem.baseline(63, true, false);
        System.out.println("  baseline immunity: Maya(19)=" + (int) mayaBase + " Frank(63, diabetic)=" + (int) frankBase);
        check(mayaBase > 70 && frankBase < 60, "the young should start stronger than the old and diabetic");
        // Surviving an infection leaves acquired immunity.
        Sim sim = Sim.create(61, EPOCH);
        Person maya = sim.getPerson(1);
        BodyCondition inf = new BodyCondition(Types.ConditionType.INFECTION, BodyPart.HAND_LEFT, 30, 0, "staged infection");
        inf.treated = true; // herb poultice: it clears in about a day
        maya.body.addCondition(inf);
        sim.advance(2 * Sim.DAY_MINUTES);
        System.out.println("  after infection: gone=" + !maya.body.hasCondition(Types.ConditionType.INFECTION)
                + " immunities=" + maya.body.immunities + " immuneStrength=" + (int) maya.body.immuneStrength);
        check(!maya.body.hasCondition(Types.ConditionType.INFECTION), "a treated infection should clear");
        check(maya.body.immunities.contains("infected wound"), "surviving should leave acquired immunity");
        // Immunity and strength change the numbers, not just the story.
        Sim s2 = Sim.create(62, EPOCH);
        Person p2 = s2.getPerson(1);
        p2.body.immuneStrength = 30;
        double weakGrowth = ImmuneSystem.growthFactor(s2, p2, "infected wound");
        p2.body.immuneStrength = 90;
        double strongGrowth = ImmuneSystem.growthFactor(s2, p2, "infected wound");
        p2.body.immunities.add("infected wound");
        double immuneGrowth = ImmuneSystem.growthFactor(s2, p2, "infected wound");
        System.out.println("  infection growth factor: weak=" + String.format("%.2f", weakGrowth)
                + " strong=" + String.format("%.2f", strongGrowth)
                + " strong+immune=" + String.format("%.2f", immuneGrowth));
        check(strongGrowth < weakGrowth, "a strong immune system should slow an infection");
        check(immuneGrowth < strongGrowth, "acquired immunity should slow it further");
        // Trauma marks count: a body that nearly died has been tested.
        double before = ImmuneSystem.resistance(s2, p2);
        p2.mind.personality.addMark(s2, p2, "nearly died", 80);
        double after = ImmuneSystem.resistance(s2, p2);
        System.out.println("  resistance: before mark=" + (int) before + " after 'nearly died' mark=" + (int) after);
        check(after > before, "a 'nearly died' mark should raise resistance");
    }

    // ------------------------------------------------------------------ H10

    private static void h10Pain() {
        System.out.println("=== H10 pain ===");
        Sim sim = Sim.create(71, EPOCH);
        sim.island.resources[Types.Resource.FIBRE.ordinal()] = 0; // no splint: the break stays painful
        Person maya = sim.getPerson(1);
        setNeedsFine(maya);
        maya.body.damagePart(BodyPart.SHIN_LEFT, 25);
        maya.body.addCondition(new BodyCondition(Types.ConditionType.FRACTURE, BodyPart.SHIN_LEFT,
                80, 0, "staged break"));
        maya.activity = Types.Activity.IDLE;
        maya.activityMinutesLeft = 0;
        sim.advance(1); // one tick: pain is derived, then decide runs
        System.out.println("  fractured shin: pain=" + (int) maya.body.pain
                + " activity=" + maya.activity + " — " + maya.activityDetail);
        check(maya.body.pain >= 70, "a bad fracture should hurt (>=70), was " + (int) maya.body.pain);
        check(maya.activity == Types.Activity.REST, "a person in agony should lie down, not work (was " + maya.activity + ")");
        check(maya.worstConditionText().contains("in pain"), "the worst-condition line should say they are in pain");
        double work = Pain.workFactor(maya);
        double sleep = Pain.sleepFactor(maya);
        System.out.println("  work factor=" + String.format("%.2f", work) + " sleep factor=" + String.format("%.2f", sleep));
        check(work < 0.8, "pain should slow strenuous work");
        check(sleep < 0.7, "pain should spoil sleep");
        // No pain, no problem: a healthy person works.
        Sim sim2 = Sim.create(72, EPOCH);
        Person maya2 = sim2.getPerson(1);
        Pain.update(sim2, maya2);
        System.out.println("  healthy: pain=" + (int) maya2.body.pain + " work factor=" + String.format("%.2f", Pain.workFactor(maya2)));
        check(maya2.body.pain < 10, "a healthy person should be nearly pain-free");
        check(Math.abs(Pain.workFactor(maya2) - 1.0) < 0.05, "a pain-free person should work at full speed");
    }

    // -------------------------------------------------------------- migration

    private static void migrationV14() {
        System.out.println("=== v1.4.0 save migration ===");
        Sim sim = Sim.create(81, EPOCH);
        sim.advance(5 * Sim.DAY_MINUTES);
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> map = sim.toJsonMap();
        // Strip every v1.5 key, as a v1.4.0 save would lack them.
        for (Object o : (java.util.List<Object>) map.get("people")) {
            java.util.Map<String, Object> pm = (java.util.Map<String, Object>) o;
            java.util.Map<String, Object> body = (java.util.Map<String, Object>) pm.get("body");
            body.remove("bloodVolumeMl");
            body.remove("bloodWarnLevel");
            body.remove("pain");
            body.remove("immuneStrength");
            body.remove("immunities");
            body.remove("teethLostMask");
            for (Object co : (java.util.List<Object>) body.get("conditions")) {
                java.util.Map<String, Object> cm = (java.util.Map<String, Object>) co;
                cm.remove("cleaned");
                cm.remove("bandaged");
                cm.remove("splinted");
            }
        }
        Sim loaded = Sim.fromJsonMap(map);
        Person maya = loaded.getPerson(1);
        System.out.println("  loaded: alive=" + loaded.aliveCount() + " blood=" + (int) maya.body.bloodVolumeMl
                + " pain=" + (int) maya.body.pain + " immune=" + (int) maya.body.immuneStrength
                + " teethLost=" + maya.body.teethLostMask);
        check(loaded.aliveCount() == sim.aliveCount(), "migration must not lose people");
        check(maya.body.bloodVolumeMl == 5000, "blood should default to 5000");
        check(maya.body.pain == 0, "pain should default to 0");
        check(maya.body.immuneStrength == 70, "immunity should default to 70");
        check(maya.body.teethLostMask == 0, "no teeth should be lost by default");
        loaded.advance(Sim.DAY_MINUTES);
        check(loaded.log.size() > sim.log.size(), "migrated world should keep advancing");
        System.out.println("  migrated world advanced a day OK (log " + loaded.log.size() + ")");
    }

    // ---------------------------------------------------------------- helpers

    /** Needs high enough that decide() reaches the body-care branches. */
    private static void setNeedsFine(Person p) {
        p.body.hunger = 80;
        p.body.thirst = 80;
        p.body.sleep = 80;
        p.body.warmth = 80;
        p.body.energy = 80;
        p.body.shelter = 80;
    }

    private static boolean logContains(Sim sim, int personId, String text) {
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.personId == personId && e.text.contains(text)) return true;
        }
        return false;
    }

    private static int countLog(Sim sim, String text) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text.contains(text)) n++;
        }
        return n;
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError("PROBE FAILED: " + message);
    }
}

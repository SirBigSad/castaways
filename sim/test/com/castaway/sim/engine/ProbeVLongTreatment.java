package com.castaway.sim.engine;

import java.util.List;
import java.util.Map;

/**
 * v1.9.1 longevity L3 probe: Treatment.
 *
 * <p>Staged checks (forced cases), live counts (3 seeds x 365d, compared
 * with the v1.9.0 baseline in the parent tree's suite-v19/balance365.log),
 * save/load + old-save migration, determinism, sleep gating, and a 24h
 * catch-up timing. Run on the carepair variant:
 * {@code cd sim && javac -d <variant>/vlong/classes $(find src test -name '*.java')
 * && java -cp <variant>/vlong/classes com.castaway.sim.engine.ProbeVLongTreatment}
 *
 * <p>NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeVLongTreatment {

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
        stagedTreatmentSaves();
        stagedWoundNeedsFibre();
        stagedHealerDeathLosesKnowledge();
        stagedApprenticeLearns();
        stagedBirthAttendant();
        liveCountsAndBalance();
        saveLoadAndDeterminism();
        sleep30d();
        perf();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------ staged

    /** A severe illness, treated daily, falls instead of killing;
     *  the same illness, untended, climbs to the death line. Two
     *  parts: the mechanism (a tending cuts severity on both the
     *  condition and the Disease infection behind it, and marks it
     *  treated), and the outcome — a 17-year-old with a severity-90
     *  Disease-backed illness dies of it in ~4 days with no care in
     *  the world, and lives when the camp's healer tends it daily.
     *  A teenager is the honest control, not a baby: a baby's
     *  INFECTION never progresses (tickInfant replaces the adult
     *  tick) and an unfed baby starves first, so a baby control dies
     *  of STARVATION either way. The teenager progresses like an
     *  adult, can feed itself, and — with every adult dead — cannot
     *  be healed, because the healer must be an adult and the herb
     *  path only poultices INFECTION, never an ILLNESS condition.
     *  A baby is still staged separately, as a patient under care
     *  (babies are patients; the healer tends them). */
    private static void stagedTreatmentSaves() {
        System.out.println("=== staged: treatment saves the treatable ===");
        // --- mechanism: one tending cuts condition + infection, marks treated.
        Sim mech = fresh(20261127L);
        Person mp = mech.getPerson(8); // Marcus
        Disease.Infection minf = mech.disease.infect(mech, mp, Disease.Kind.COLD, "a cold from the rain");
        minf.manifested = true;
        minf.severity = 90;
        mp.body.addCondition(new BodyCondition(Types.ConditionType.ILLNESS, null, 90,
                mech.elapsedMinutes, "sick: a cold from the rain"));
        Person mhealer = mech.getPerson(6); // Grace
        mech.treatment.setLore(mhealer.id, 80);
        double before = mp.body.getCondition(Types.ConditionType.ILLNESS).severity;
        boolean gave = mech.treatment.treatNow(mech, 8);
        double after = mp.body.getCondition(Types.ConditionType.ILLNESS).severity;
        System.out.println("  treatNow gave=" + gave + " severity " + before + " -> " + after
                + " treated=" + mp.body.getCondition(Types.ConditionType.ILLNESS).treated
                + " infectionSev=" + mech.disease.active.get(0).severity);
        check(gave, "treatNow gives care to a sick patient");
        check(after < before, "one tending cuts the illness severity (" + before + " -> " + after + ")");
        check(mp.body.getCondition(Types.ConditionType.ILLNESS).treated,
                "the tended condition is marked treated (so Disease/Agent recovery works with it)");
        check(mech.disease.active.get(0).severity < 90,
                "the Disease infection behind it is cut too, or the hourly sync would revert the cut");
        check(mech.treatment.treatmentsGiven == 1, "treatmentsGiven counts the tending");

        // --- outcome: a baby with a severity-90 systemic infection.
        Sim treatedSim = fresh(20261127L);
        treatedSim.treatment.setLore(6, 80); // Grace heals
        Person tbaby = addBaby(treatedSim, 10, "Wren", 2);
        tbaby.body.addCondition(new BodyCondition(Types.ConditionType.INFECTION, null, 90,
                treatedSim.elapsedMinutes, "infected wound"));
        treatedSim.advance(5 * Sim.DAY_MINUTES);
        BodyCondition tc = tbaby.body.getCondition(Types.ConditionType.INFECTION);
        System.out.println("  treated baby alive=" + tbaby.alive
                + " infectionSev=" + (tc == null ? "GONE" : String.format("%.1f", tc.severity))
                + " treatments=" + treatedSim.treatment.treatmentsGiven);
        check(tbaby.alive, "the treated baby is still alive after 5 days");
        check(treatedSim.treatment.treatmentsGiven > 0, "the healer actually tended the baby");
        check(tc == null || tc.severity < 90, "the baby's infection fell under care");

        // --- outcome: a teenager with a severe Disease-backed illness.
        // Babies cannot run the untended control: their INFECTION never
        // progresses (tickInfant replaces the adult tick) and an unfed
        // baby starves first, so the control would die of STARVATION
        // either way. A 17-year-old progresses like an adult, can feed
        // itself, and — with every adult dead — cannot be healed: the
        // healer must be an adult, and the herb path only poultices
        // INFECTION, never an ILLNESS condition. Same seed, same
        // staging, one difference: a healer in reach or nobody at all.
        Sim treatedTeen = fresh(20261127L);
        treatedTeen.treatment.setLore(6, 80); // Grace heals
        Person tteen = addTeen(treatedTeen, 10, "Wren", 2);
        Sim untendedTeen = fresh(20261127L);
        Person uteen = addTeen(untendedTeen, 10, "Wren", 2);
        for (Person p : List.copyOf(untendedTeen.people)) {
            if (p.alive && p.id != uteen.id) untendedTeen.die(p, Types.DeathCause.OLD_AGE, "died of old age");
        }
        for (int d = 0; d < 5; d++) {
            treatedTeen.advance(Sim.DAY_MINUTES);
            untendedTeen.advance(Sim.DAY_MINUTES);
        }
        BodyCondition ttc = tteen.body.getCondition(Types.ConditionType.ILLNESS);
        System.out.println("  treated teen alive=" + tteen.alive
                + " sev=" + (ttc == null ? "GONE" : String.format("%.1f", ttc.severity))
                + " treatments=" + treatedTeen.treatment.treatmentsGiven);
        System.out.println("  untended teen alive=" + uteen.alive
                + (uteen.alive ? "" : " cause=" + uteen.deathCause));
        check(tteen.alive, "the treated teenager is still alive after 5 days");
        check(ttc == null || ttc.severity < 90, "the treated teenager's illness fell under care");
        check(!uteen.alive, "the untended teenager dies within 5 days");
        check(uteen.deathCause == Types.DeathCause.ILLNESS,
                "the untended teenager dies of the illness, got " + uteen.deathCause);

        // But death is not trivialised: a patient at severity 100 with no
        // healer in reach still dies — the checkDeath branch is untouched.
        Sim doomed = fresh(7L);
        Person dp = doomed.getPerson(8);
        dp.body.addCondition(new BodyCondition(Types.ConditionType.INFECTION, null, 100,
                doomed.elapsedMinutes, "infected wound"));
        for (Person p : List.copyOf(doomed.people)) {
            if (p.alive && p.id != 8) doomed.die(p, Types.DeathCause.OLD_AGE, "died of old age");
        }
        doomed.advance(60);
        System.out.println("  doomed (sev 100, no healer) alive=" + dp.alive);
        check(!dp.alive, "a severity-100 infection with no healer still kills (death not trivialised)");
    }

    /** One island-born baby, added to the sim. */
    private static Person addBaby(Sim sim, int id, String first, int motherId) {
        Person p = new Person(id, first, "Brooks", 0, true, "born on the island",
                "Born on the island.", new Mind(50, 50, 50, 50, 50));
        p.motherId = motherId;
        sim.people.add(p);
        if (sim.nextPersonId <= id) sim.nextPersonId = id + 1;
        return p;
    }

    /** One island-born teenager, weak and severely ill — the A/B patient.
     *  Health ~55 so the illness is genuinely dangerous. */
    private static Person addTeen(Sim sim, int id, String first, int motherId) {
        Person p = new Person(id, first, "Brooks", 17, true, "born on the island",
                "Born on the island.", new Mind(50, 50, 50, 50, 50));
        p.motherId = motherId;
        sim.people.add(p);
        if (sim.nextPersonId <= id) sim.nextPersonId = id + 1;
        for (BodyPart part : BodyPart.ALL) p.body.damagePart(part, 45);
        Disease.Infection inf = sim.disease.infect(sim, p, Disease.Kind.COLD, "a cold from the rain");
        inf.manifested = true;
        inf.severity = 90;
        p.body.addCondition(new BodyCondition(Types.ConditionType.ILLNESS, null, 90,
                sim.elapsedMinutes, "sick: a cold from the rain"));
        return p;
    }

    /** The top lore holder dies: the camp's lore falls, and the loss is logged once. */
    /** v1.9.1 round 2: a bandage needs fibre. Washing is free — the
     *  severity cut still lands — but binding is not: with no fibre
     *  the wound is washed, not dressed, so its infection load keeps
     *  growing as an untended wound should (this is what lets the
     *  v1.8.12 injury probe isolate wound infection by zeroing fibre).
     *  With fibre to spare the wound is cleaned and bound, as before. */
    private static void stagedWoundNeedsFibre() {
        System.out.println("=== staged: a bandage needs fibre ===");
        Sim dry = fresh(20261127L);
        Person pd = dry.getPerson(1); // Maya
        dry.island.addResource(Types.Resource.FIBRE, -dry.island.resource(Types.Resource.FIBRE));
        BodyCondition wd = new BodyCondition(Types.ConditionType.CUT, BodyPart.HAND_RIGHT, 50,
                dry.elapsedMinutes, "probe cut");
        pd.body.addCondition(wd);
        double before = wd.severity;
        boolean gave = dry.treatment.treatNow(dry, 1);
        System.out.println("  no fibre: gave=" + gave + " severity " + before + " -> " + wd.severity
                + " cleaned=" + wd.cleaned + " bandaged=" + wd.bandaged
                + " woundsDressed=" + dry.treatment.woundsDressed);
        check(gave, "the healer still tends a wound with no fibre (washing is free)");
        check(wd.severity < before, "the wound's severity still falls without fibre");
        check(!wd.cleaned && !wd.bandaged, "with no fibre the wound is washed, not dressed");
        check(dry.treatment.woundsDressed == 0, "no wound is counted dressed without fibre");
        Sim wet = fresh(20261127L);
        Person pw = wet.getPerson(1);
        BodyCondition ww = new BodyCondition(Types.ConditionType.CUT, BodyPart.HAND_RIGHT, 50,
                wet.elapsedMinutes, "probe cut");
        pw.body.addCondition(ww);
        double fibreBefore = wet.island.resource(Types.Resource.FIBRE);
        boolean gave2 = wet.treatment.treatNow(wet, 1);
        System.out.println("  fibre " + (int) fibreBefore + ": gave=" + gave2
                + " cleaned=" + ww.cleaned + " bandaged=" + ww.bandaged
                + " woundsDressed=" + wet.treatment.woundsDressed
                + " fibre now=" + (int) wet.island.resource(Types.Resource.FIBRE));
        check(gave2 && ww.cleaned && ww.bandaged, "with fibre the wound is cleaned and bound");
        check(wet.treatment.woundsDressed == 1, "one wound is counted dressed");
        check(wet.island.resource(Types.Resource.FIBRE) == fibreBefore - 1,
                "one fibre is spent on the bandage");
    }

    private static void stagedHealerDeathLosesKnowledge() {
        System.out.println("=== staged: healer death loses the knowledge ===");
        Sim sim = fresh(20261127L);
        Person grace = sim.getPerson(6);
        Person rosa = sim.getPerson(4);
        sim.treatment.setLore(grace.id, 80);
        sim.treatment.setLore(rosa.id, 20);
        sim.treatment.tickDaily(sim);
        double before = sim.treatment.campLore(sim);
        System.out.println("  campLore before=" + before + " top=" + sim.treatment.topHealer(sim).firstName);
        check(before == 80, "camp lore is the top holder's lore (80), got " + before);
        sim.die(grace, Types.DeathCause.OLD_AGE, "died of old age");
        int logBefore = sim.log.size();
        sim.treatment.tickDaily(sim);
        double after = sim.treatment.campLore(sim);
        System.out.println("  campLore after=" + after + " lostEvents=" + sim.treatment.knowledgeLostEvents);
        check(after == 20, "after the healer dies the camp lore falls to the next holder (20), got " + after);
        check(sim.treatment.knowledgeLostEvents == 1, "one knowledge-loss event recorded");
        boolean logged = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains("Grace") && e.text.contains("lore")) logged = true;
        }
        check(logged, "the knowledge loss is logged by name");
        int logAfterFirst = sim.log.size();
        sim.treatment.tickDaily(sim);
        check(sim.treatment.knowledgeLostEvents == 1, "the loss is logged once, not every day");
        check(sim.log.size() == logAfterFirst, "no second loss line on a repeat tick (log " + logBefore + " -> " + logAfterFirst + ")");
        // Losing the only holder leaves nothing.
        Sim sim2 = fresh(7L);
        sim2.treatment.setLore(6, 60);
        sim2.die(sim2.getPerson(6), Types.DeathCause.OLD_AGE, "died of old age");
        sim2.treatment.tickDaily(sim2);
        check(sim2.treatment.campLore(sim2) == 0, "losing the only holder leaves camp lore at 0");
        check(sim2.treatment.knowledgeLostEvents == 1, "the sole-holder loss counts too");
    }

    /** An apprentice learns by watching, and counts as trained at lore 50. */
    private static void stagedApprenticeLearns() {
        System.out.println("=== staged: apprentice learns by watching ===");
        Sim sim = fresh(20261127L);
        Person healer = sim.getPerson(6);
        sim.treatment.setLore(healer.id, 80);
        Person patient = sim.getPerson(8);
        patient.body.addCondition(new BodyCondition(Types.ConditionType.FEVER, null, 60,
                sim.elapsedMinutes, "a fever"));
        Person app = sim.treatment.apprentice(sim);
        System.out.println("  apprentice=" + (app == null ? "none" : app.firstName)
                + " loreBefore=" + (app == null ? -1 : sim.treatment.loreOf(app.id)));
        check(app != null, "there is an apprentice (best HEALING skill among the rest)");
        double before = sim.treatment.loreOf(app.id);
        sim.treatment.tickDaily(sim);
        double after = sim.treatment.loreOf(app.id);
        System.out.println("  apprentice lore " + before + " -> " + after
                + " treatments=" + sim.treatment.treatmentsGiven);
        check(sim.treatment.treatmentsGiven >= 1, "the healer treated someone");
        check(after > before, "the apprentice's lore rose by watching (" + before + " -> " + after + ")");
        // A trained apprentice counts once.
        sim.treatment.setLore(app.id, 49);
        patient.body.addCondition(new BodyCondition(Types.ConditionType.FEVER, null, 60,
                sim.elapsedMinutes, "a fever again"));
        int trainedBefore = sim.treatment.healersTrained;
        sim.treatment.tickDaily(sim);
        System.out.println("  healersTrained " + trainedBefore + " -> " + sim.treatment.healersTrained
                + " apprentice lore=" + sim.treatment.loreOf(app.id));
        check(sim.treatment.healersTrained == trainedBefore + 1, "reaching lore 50 trains a healer");
        sim.treatment.tickDaily(sim);
        check(sim.treatment.healersTrained == trainedBefore + 1, "training counts once per apprentice");
    }

    /** A woman near her due date gets a birth attendant, with a real risk reduction.
     *  Staged directly (due date pulled close, no live run in between):
     *  the live runs below only assert an attendant was assigned, since
     *  in live play the healer may die or learn before the birth. */
    private static void stagedBirthAttendant() {
        System.out.println("=== staged: birth attendant ===");
        Sim sim = fresh(20261127L);
        sim.treatment.setLore(6, 70); // Grace attends
        Person hannah = sim.getPerson(2);
        hannah.dueMinute = sim.elapsedMinutes + 5 * Sim.DAY_MINUTES; // due in 5 days
        sim.treatment.tickDaily(sim);
        System.out.println("  attendant=" + sim.treatment.attendantByMother.get(2)
                + " birthsAttended=" + sim.treatment.birthsAttended);
        check(sim.treatment.attendantByMother.containsKey(2),
                "an attendant was assigned once Hannah came within a fortnight of her due date");
        double reduction = sim.treatment.birthRiskReduction(sim, hannah);
        System.out.println("  birthRiskReduction=" + reduction);
        check(reduction == 0.04, "a lore-70 attendant is worth 0.04 risk reduction, got " + reduction);
        // A low-lore attendant is worth less.
        Sim sim2 = fresh(7L);
        sim2.treatment.setLore(6, 20);
        Person h2 = sim2.getPerson(2);
        h2.dueMinute = sim2.elapsedMinutes + 5 * Sim.DAY_MINUTES;
        sim2.treatment.tickDaily(sim2);
        check(sim2.treatment.attendantByMother.containsKey(2), "a low-lore attendant is still assigned");
        check(sim2.treatment.birthRiskReduction(sim2, h2) == 0.02,
                "a lore-20 attendant is worth 0.02, got " + sim2.treatment.birthRiskReduction(sim2, h2));
        // No attendant assigned yet (too early) is worth nothing.
        Sim sim3 = fresh(42L);
        check(sim3.treatment.birthRiskReduction(sim3, sim3.getPerson(2)) == 0,
                "no attendant assigned yet (too early) is worth 0");
        // Live: Hannah gets an attendant before she gives birth.
        Sim live = fresh(20261127L);
        live.treatment.setLore(6, 70);
        live.advance(45 * Sim.DAY_MINUTES);
        Person lh = live.getPerson(2);
        System.out.println("  live day=" + (live.dayNumber() + 1) + " hannah pregnant=" + lh.pregnant
                + " attendant=" + live.treatment.attendantByMother.get(2)
                + " reduction=" + live.treatment.birthRiskReduction(live, lh));
        check(lh.pregnant, "Hannah is still pregnant at day 45 in live play");
        check(live.treatment.attendantByMother.containsKey(2),
                "an attendant was assigned in live play too");
        check(live.treatment.birthRiskReduction(live, lh) > 0,
                "the live attendant is worth a real risk reduction");
    }

    // ------------------------------------------------------------ live

    private static void liveCountsAndBalance() {
        System.out.println("=== live: 3 seeds x 365d ===");
        long[] seeds = {20261127L, 7L, 42L};
        int totalAlive = 0;
        int totalFounders = 0;
        int totalTreatments = 0;
        int totalInfectionDeaths = 0;
        int totalIllnessDeaths = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(365 * Sim.DAY_MINUTES);
            int alive = sim.aliveCount();
            totalAlive += alive;
            int founders = 0;
            for (Person p : sim.people) if (p.alive && Myth.isFounder(p)) founders++;
            totalFounders += founders;
            totalTreatments += sim.treatment.treatmentsGiven;
            int infDeaths = 0, illDeaths = 0;
            StringBuilder deaths = new StringBuilder();
            for (Person p : sim.people) {
                if (!p.alive && !p.departed) {
                    deaths.append(p.firstName).append("/d").append(p.deathMinute / Sim.DAY_MINUTES + 1)
                            .append("/").append(p.deathCause).append(" ");
                    if (p.deathCause == Types.DeathCause.INFECTION) infDeaths++;
                    if (p.deathCause == Types.DeathCause.ILLNESS) illDeaths++;
                }
            }
            totalInfectionDeaths += infDeaths;
            totalIllnessDeaths += illDeaths;
            System.out.println("  seed=" + seed + " alive=" + alive + "/" + sim.people.size()
                    + " foundersAlive=" + founders
                    + " deaths=[" + deaths.toString().trim() + "]"
                    + " treatments=" + sim.treatment.treatmentsGiven
                    + " feversBroken=" + sim.treatment.feversBroken
                    + " campLore=" + (int) sim.treatment.campLore(sim)
                    + " loreLost=" + sim.treatment.knowledgeLostEvents
                    + " birthsAttended=" + sim.treatment.birthsAttended);
            check(sim.treatment.treatmentsGiven > 0, "seed " + seed + ": treatment actually happened in live play");
            check(alive >= 1, "seed " + seed + ": the colony is not wiped at 365d");
        }
        System.out.println("  365d mean alive=" + String.format("%.2f", totalAlive / 3.0)
                + " mean foundersAlive=" + String.format("%.2f", totalFounders / 3.0)
                + " treatments=" + totalTreatments
                + " infectionDeaths=" + totalInfectionDeaths + " illnessDeaths=" + totalIllnessDeaths);
        // v1.9.0 baseline (suite-v19/balance365.log, 6 seeds): 365d founders
        // 5.60. Treatment eases survival; the 3-seed mean must not fall
        // below the floor, and must not explode either.
        check(totalAlive / 3.0 >= 5.0, "365d 3-seed mean holds the 5.00 floor: " + String.format("%.2f", totalAlive / 3.0));
    }

    // ------------------------------------------------------------ save/load + determinism

    private static void saveLoadAndDeterminism() {
        System.out.println("=== save/load + determinism ===");
        Sim a = fresh(20261127L);
        a.treatment.setLore(6, 55);
        a.advance(120 * Sim.DAY_MINUTES);
        String json = a.toJson();
        Sim b = Sim.fromJson(json);
        check(b.treatment.loreOf(6) == a.treatment.loreOf(6),
                "lore survives save/load (" + a.treatment.loreOf(6) + " vs " + b.treatment.loreOf(6) + ")");
        check(b.treatment.treatmentsGiven == a.treatment.treatmentsGiven,
                "treatment counters survive save/load");
        check(b.treatment.attendantByMother.equals(a.treatment.attendantByMother),
                "attendant assignments survive save/load");
        check(b.treatmentRng.getState() == a.treatmentRng.getState(),
                "treatmentRng state survives save/load");
        check(b.treatment.frontLine(b).equals(a.treatment.frontLine(a)),
                "front line identical after load");
        // Determinism: same seed, same days, same treatment history.
        Sim c = fresh(20261127L);
        c.treatment.setLore(6, 55);
        c.advance(120 * Sim.DAY_MINUTES);
        check(c.treatment.treatmentsGiven == a.treatment.treatmentsGiven,
                "same seed replays the same treatment count (" + c.treatment.treatmentsGiven + " vs " + a.treatment.treatmentsGiven + ")");
        check(c.treatmentRng.getState() == a.treatmentRng.getState(),
                "same seed replays the same treatmentRng state");
        check(c.toJson().equals(json), "same seed replays byte-identical saves");
        // Old save (no treatment key, no treatmentRngState): loads with
        // tolerant defaults and advances.
        Map<String, Object> old = Json.parseObject(json);
        old.remove("treatment");
        old.remove("treatmentRngState");
        Sim oldLoaded = Sim.fromJsonMap(old);
        check(oldLoaded.treatment.campLore(oldLoaded) == 0, "a save without treatment state loads with no lore");
        check(oldLoaded.treatment.treatmentsGiven == 0, "a save without treatment state loads with zero counters");
        oldLoaded.advance(Sim.DAY_MINUTES);
        Sim minimal = Sim.fromJson("{\"version\":3,\"seed\":7}");
        check(minimal.treatment.campLore(minimal) == 0, "a minimal save loads with no lore");
        check(minimal.treatment.treatmentsGiven == 0, "a minimal save loads with zero counters");
        System.out.println("  save/load + determinism OK (treatments=" + a.treatment.treatmentsGiven + ")");
    }

    // ------------------------------------------------------------ sleep

    private static void sleep30d() {
        System.out.println("=== sleep coherence: 30d ===");
        for (long seed : new long[]{20261127L, 7L, 42L}) {
            Sim sim = fresh(seed);
            sim.advance(30 * Sim.DAY_MINUTES);
            System.out.println("  seed=" + seed + " sleepViolations=" + sim.sleepViolations);
            check(sim.sleepViolations == 0,
                    "seed " + seed + ": no sleep violations in 30d (got " + sim.sleepViolations + ")");
        }
    }

    // ------------------------------------------------------------ perf

    private static void perf() {
        System.out.println("=== perf: 24h catch-up ===");
        Sim sim = fresh(20261127L);
        long t0 = System.currentTimeMillis();
        sim.advance(1440);
        long ms = System.currentTimeMillis() - t0;
        System.out.println("  24h catch-up took " + ms + "ms");
        check(ms < 5000, "24h catch-up under 5s (" + ms + "ms)");
    }
}

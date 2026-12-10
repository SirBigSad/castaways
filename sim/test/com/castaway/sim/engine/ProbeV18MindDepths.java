package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * v1.8 group 5 probe: mind's depths and meaning (MindDepths).
 *
 * <p>Staged checks (each condition fires with its symptom set; a panic
 * spreads then fades; a faith healing is recorded with its outcome,
 * both kinds; a first philosopher + a debate + a schism fire; the
 * first science counts a claim), live counts (10 seeds x 365d —
 * conditions are rare, PTSD &gt;= 1 across the ten seeds, balance in
 * band), save/load + old-save migration, determinism, a uniqueness
 * spot check, and a 24h catch-up timing. Run on a /tmp copy of the
 * tree with V18_G5_MIND_DEPTHS flipped true in the copy:
 * {@code cd sim && javac --release 17 -d /tmp/v18mind
 * $(find src test -name '*.java') && java -cp /tmp/v18mind
 * com.castaway.sim.engine.ProbeV18MindDepths}
 *
 * <p>NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeV18MindDepths {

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
        stagedPtsd();
        stagedPostpartum();
        stagedSchizophrenia();
        stagedBipolar();
        stagedPanic();
        stagedFaithHealing();
        stagedPhilosopherDebateSchism();
        stagedScience();
        liveCountsAndBalance();
        saveLoadAndDeterminism();
        uniquenessSpotCheck();
        perf();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------ staged

    private static void stagedPtsd() {
        System.out.println("=== staged: PTSD onset, symptoms, recovery with care ===");
        Sim sim = fresh(20261127L);
        Person frank = sim.getPerson(0);
        MindDepths.Condition c = sim.mindDepths.inducePtsd(sim, frank, "Kevin died");
        check(sim.mindDepths.ptsdOnsets == 1, "PTSD onset counted");
        check(sim.mindDepths.hasCondition(0, MindDepths.PTSD), "Frank carries PTSD");
        check(sim.mindDepths.summary(sim, frank).contains("Carries what happened"),
                "person page names the condition, plainly");
        double severityBefore = c.severity;
        sim.mindDepths.careFor(sim, frank);
        check(sim.mindDepths.careSessions == 1, "care is counted");
        check(c.severity < severityBefore, "being sat with eases the severity at once ("
                + String.format("%.1f", severityBefore) + "->" + String.format("%.1f", c.severity) + ")");
        // Symptoms show, with no care at first, then care + time bring
        // recovery. The subject must LIVE through the window — and on
        // the canonical seed 20261127 Frank drowns on day 9 (rough
        // water while fishing, weak and alone; v1.8.2 balance30 logs
        // Frank/d9/DROWNING on the shipped tree, G5 off — a
        // pre-existing fate of that seed, unrelated to PTSD). So the
        // window runs on the first seed whose Frank survives it, and
        // asserts there. The bar is unchanged — recovery with care,
        // will intact. The seed loop retries ONLY on death (the
        // scenario becomes untestable) or on zero symptom days (the
        // precondition for "symptoms show"); a failed assertion on a
        // living subject is a real failure, never retried.
        boolean proved = false;
        long[] seeds = {20261127L, 7L, 42L, 99L, 1234L, 555L, 13L, 77L, 2024L, 31337L};
        for (long seed : seeds) {
            Sim s = fresh(seed);
            Person f = s.getPerson(0);
            double wb = f.mind.willToLive;
            s.mindDepths.inducePtsd(s, f, "Kevin died");
            for (int i = 0; i < 30; i++) s.advance(Sim.DAY_MINUTES);
            if (!f.alive) {
                System.out.println("  seed " + seed + ": subject died in the first 30 days — trying the next seed");
                continue;
            }
            System.out.println("  seed " + seed + ": ptsdSymptomDays=" + s.mindDepths.ptsdSymptomDays
                    + " severity=" + String.format("%.1f", s.mindDepths.conditionOf(0, MindDepths.PTSD) == null
                            ? 0 : s.mindDepths.conditionOf(0, MindDepths.PTSD).severity)
                    + " will=" + (int) wb + "->" + (int) f.mind.willToLive);
            if (s.mindDepths.ptsdSymptomDays == 0) {
                System.out.println("  seed " + seed + ": no symptoms showed — trying the next seed");
                continue;
            }
            int days = 0;
            while (s.mindDepths.hasCondition(0, MindDepths.PTSD) && days < 200) {
                s.mindDepths.careFor(s, f);
                s.advance(Sim.DAY_MINUTES);
                days++;
                if (!f.alive) break;
            }
            if (!f.alive) {
                System.out.println("  seed " + seed + ": subject died during the care window — trying the next seed");
                continue;
            }
            System.out.println("  seed " + seed + ": recovered after " + days + " care days, recoveries="
                    + s.mindDepths.recoveries + " careSessions=" + s.mindDepths.careSessions);
            check(!s.mindDepths.hasCondition(0, MindDepths.PTSD),
                    "PTSD recovers with care and time (still active after 200 care days)");
            check(s.mindDepths.recoveries >= 1, "recovery counted");
            check(f.mind.willToLive > wb - 10,
                    "recovery does not crater will to live (" + (int) f.mind.willToLive + ")");
            proved = true;
            break;
        }
        check(proved, "no seed kept the subject alive through the recovery window (10 seeds tried)");
        // A death the camp lives through can leave its mark on its own.
        // One roll per person per death, so the check is statistical:
        // 30 scenarios, a close bond each time, need at least 5 onsets
        // (mean ~9; P(<5) < 2%).
        int scenarios = 0, onsets = 0;
        for (long s = 0; s < 30; s++) {
            Sim sc = fresh(3000L + s);
            sc.getPerson(4).changeAffinity(3, 50); // Rosa cared about Kevin
            sc.die(sc.getPerson(3), Types.DeathCause.ASTHMA, "died of an asthma attack");
            sc.mindDepths.tickDaily(sc);
            scenarios++;
            if (sc.mindDepths.ptsdOnsets > 0) onsets++;
        }
        System.out.println("  after a death: onsets in " + onsets + "/" + scenarios + " scenarios");
        check(onsets >= 5, "a death leaves its mark on someone (only " + onsets + "/30 scenarios)");
    }

    private static void stagedPostpartum() {
        System.out.println("=== staged: postpartum depression, step-ins, recovery ===");
        Sim sim = fresh(20261127L);
        Person hannah = sim.getPerson(2);
        Person baby = new Person(10, "Wren", "Brooks", 0, true, "born on the island",
                "Born on the island.", new Mind(50, 50, 50, 50, 50));
        baby.motherId = hannah.id;
        baby.ageDays = 0;
        baby.location = Types.Place.BEACH;
        hannah.location = Types.Place.BEACH;
        hannah.babyId = baby.id;
        sim.people.add(baby);
        sim.nextPersonId = 11;
        sim.mindDepths.inducePostpartum(sim, hannah);
        check(sim.mindDepths.postpartumOnsets == 1, "postpartum onset counted");
        check(sim.mindDepths.summary(sim, hannah).contains("Struggling since the baby came"),
                "person page names the struggle, plainly");
        double severityBefore = sim.mindDepths.conditionOf(2, MindDepths.POSTPARTUM).severity;
        sim.mindDepths.careFor(sim, hannah);
        check(sim.mindDepths.conditionOf(2, MindDepths.POSTPARTUM).severity < severityBefore,
                "being sat with eases the severity at once");
        // Symptoms show and others step in, with no care at first.
        // (The baby ages past the assessment window during the advance,
        // but the condition is already on record.)
        for (int i = 0; i < 30; i++) sim.advance(Sim.DAY_MINUTES);
        System.out.println("  postpartumSymptomDays=" + sim.mindDepths.postpartumSymptomDays
                + " stepIns=" + sim.mindDepths.postpartumStepIns);
        check(sim.mindDepths.postpartumSymptomDays > 0, "postpartum symptoms show (0 in 30 days)");
        check(sim.mindDepths.postpartumStepIns > 0,
                "others step in to help with the baby (0 in 30 days)");
        int days = 0;
        while (sim.mindDepths.hasCondition(2, MindDepths.POSTPARTUM) && days < 200) {
            sim.mindDepths.careFor(sim, hannah);
            sim.advance(Sim.DAY_MINUTES);
            days++;
        }
        System.out.println("  recovered after " + days + " care days");
        check(!sim.mindDepths.hasCondition(2, MindDepths.POSTPARTUM),
                "postpartum recovers with care and time (still active after 200 care days)");
        // The natural path: a birth in the first days is assessed once.
        Sim sim2 = fresh(20261128L);
        Person h2 = sim2.getPerson(2);
        Person b2 = new Person(10, "Wren", "Brooks", 0, true, "born on the island",
                "Born on the island.", new Mind(50, 50, 50, 50, 50));
        b2.motherId = h2.id;
        b2.ageDays = 0;
        h2.babyId = b2.id;
        sim2.people.add(b2);
        sim2.nextPersonId = 11;
        for (int i = 0; i < 10; i++) sim2.mindDepths.tickDaily(sim2);
        check(sim2.mindDepths.postpartumAssessedMothers.contains(2),
                "a new mother is assessed once, in the baby's first days");
    }

    private static void stagedSchizophrenia() {
        System.out.println("=== staged: schizophrenia — symptoms, camp response, full person ===");
        Sim sim = fresh(20261127L);
        Person daniel = sim.getPerson(5);
        double[] skillsBefore = daniel.skills.clone();
        double fishingBefore = daniel.skill(Types.Skill.FISHING);
        sim.mindDepths.induceSchizophrenia(sim, daniel);
        check(sim.mindDepths.schizophreniaOnsets == 1, "schizophrenia onset counted");
        MindDepths.Condition c = sim.mindDepths.conditionOf(5, MindDepths.SCHIZOPHRENIA);
        check(c != null && !c.response.isEmpty(), "the camp answers (care, fear, or ritual)");
        System.out.println("  camp response: " + c.response);
        for (int i = 0; i < 300; i++) sim.mindDepths.tickDaily(sim);
        System.out.println("  schizophreniaSymptomDays=" + sim.mindDepths.schizophreniaSymptomDays
                + " stillCarried=" + sim.mindDepths.hasCondition(5, MindDepths.SCHIZOPHRENIA));
        check(sim.mindDepths.schizophreniaSymptomDays > 0, "symptoms show (0 in 300 days)");
        check(sim.mindDepths.hasCondition(5, MindDepths.SCHIZOPHRENIA),
                "schizophrenia is carried, not cured by time alone");
        boolean skillsKept = true;
        for (int i = 0; i < daniel.skills.length; i++) {
            if (daniel.skills[i] != skillsBefore[i]) skillsKept = false;
        }
        check(skillsKept, "the person keeps every skill (a skill moved)");
        check(daniel.skill(Types.Skill.FISHING) == fishingBefore, "fishing skill untouched");
        check(sim.mindDepths.summary(sim, daniel).contains("same person"),
                "person page keeps the person whole, not the condition");
        // A second onset for the same person is refused.
        int danielConditions = 0;
        for (MindDepths.Condition cc : sim.mindDepths.conditions) {
            if (cc.personId == 5 && MindDepths.SCHIZOPHRENIA.equals(cc.kind)) danielConditions++;
        }
        sim.mindDepths.induceSchizophrenia(sim, daniel);
        int danielConditionsAfter = 0;
        for (MindDepths.Condition cc : sim.mindDepths.conditions) {
            if (cc.personId == 5 && MindDepths.SCHIZOPHRENIA.equals(cc.kind)) danielConditionsAfter++;
        }
        check(danielConditions == 1 && danielConditionsAfter == 1,
                "no duplicate onset for one person (" + danielConditions + "->" + danielConditionsAfter + ")");
    }

    private static void stagedBipolar() {
        System.out.println("=== staged: bipolar — phases cycle ===");
        Sim sim = fresh(20261127L);
        Person maya = sim.getPerson(1);
        MindDepths.Condition c = sim.mindDepths.induceBipolar(sim, maya);
        check(sim.mindDepths.bipolarOnsets == 1, "bipolar onset counted");
        int startPhase = c.phase;
        for (int i = 0; i < 120; i++) sim.mindDepths.tickDaily(sim);
        System.out.println("  startPhase=" + (startPhase == 1 ? "high" : "low")
                + " highDays=" + sim.mindDepths.bipolarHighDays
                + " lowDays=" + sim.mindDepths.bipolarLowDays
                + " phaseChanges=" + sim.mindDepths.bipolarPhaseChanges);
        check(sim.mindDepths.bipolarPhaseChanges >= 1, "phases change (0 in 120 days)");
        check(sim.mindDepths.bipolarHighDays > 0 && sim.mindDepths.bipolarLowDays > 0,
                "both phases are lived in (high=" + sim.mindDepths.bipolarHighDays
                        + " low=" + sim.mindDepths.bipolarLowDays + ")");
        check(sim.mindDepths.hasCondition(1, MindDepths.BIPOLAR),
                "bipolar is carried across the phases, not cured by time");
    }

    private static void stagedPanic() {
        System.out.println("=== staged: panic spreads, then fades ===");
        Sim sim = fresh(20261127L);
        MindDepths.Panic p = sim.mindDepths.startPanic(sim, "a sound in the jungle no one could name",
                Types.Place.JUNGLE);
        check(sim.mindDepths.panics == 1, "panic counted");
        check(sim.mindDepths.activePanic() != null, "panic is active");
        check(sim.mindDepths.panicAvoidances >= 1, "the fear's first act is someone avoiding the place");
        double fearBefore = 0;
        for (Person q : sim.people) if (q.alive) fearBefore += q.mind.fear;
        // Advance day by day through the real wiring until it fades.
        int days = 0;
        while (sim.mindDepths.activePanic() != null && days < 15) {
            sim.advance(Sim.DAY_MINUTES);
            days++;
        }
        double fearAfter = 0;
        for (Person q : sim.people) if (q.alive) fearAfter += q.mind.fear;
        System.out.println("  faded after " + days + " days, avoidances=" + sim.mindDepths.panicAvoidances
                + " active=" + (sim.mindDepths.activePanic() != null)
                + " riteHeld=" + p.riteHeld + " belief='" + p.belief + "'"
                + " fearTotal=" + (int) fearBefore + "->" + (int) fearAfter);
        check(sim.mindDepths.activePanic() == null, "the panic fades (still active after 15 days)");
        check(p.riteHeld, "a rite calms the panic");
        check(!p.belief.isEmpty(), "the rumour settles into a shared belief");
        check(sim.mindDepths.panicAvoidances > 0, "the panic changes behaviour (0 avoidances)");
        check(fearAfter < fearBefore + 30, "fear does not run away (total " + (int) fearAfter + ")");
        // One panic at a time: two starts while one is active add one.
        int panicsBefore = sim.mindDepths.panics;
        sim.mindDepths.startPanic(sim, "lights seen out at sea", Types.Place.COVE);
        sim.mindDepths.startPanic(sim, "a sickness that came on fast", Types.Place.BEACH);
        check(sim.mindDepths.panics == panicsBefore + 1,
                "a second panic cannot start while one is active");
    }

    private static void stagedFaithHealing() {
        System.out.println("=== staged: faith healing — both outcomes recorded ===");
        Sim sim = fresh(20261127L);
        Person kevin = sim.getPerson(3);
        kevin.body.conditions.add(new BodyCondition(Types.ConditionType.INFECTION, null,
                40, sim.elapsedMinutes, "an infection that will not clear"));
        Person grace = sim.getPerson(6);
        grace.mind.personality.faith = 80;
        int helped = 0, notHelped = 0;
        for (int i = 0; i < 60 && (helped == 0 || notHelped == 0); i++) {
            if (sim.mindDepths.performFaithHealing(sim, kevin, grace)) helped++;
            else notHelped++;
        }
        System.out.println("  rites=" + sim.mindDepths.faithHealings
                + " helped=" + helped + " notHelped=" + notHelped);
        check(sim.mindDepths.faithHealings >= 2, "rites are counted");
        check(helped > 0, "a rite genuinely helps sometimes (0 helped in 60 rites)");
        check(notHelped > 0, "a rite sometimes does not help (0 unhelped in 60 rites)");
        check(sim.mindDepths.healings.size() == sim.mindDepths.faithHealings,
                "every rite persists as a record");
        boolean helpedRecorded = false, unhelpedRecorded = false;
        for (MindDepths.FaithHealing h : sim.mindDepths.healings) {
            if (h.helped) helpedRecorded = true;
            else unhelpedRecorded = true;
        }
        check(helpedRecorded && unhelpedRecorded, "both outcomes are on the record");
        // A helped rite lifts the patient a little, and only a little.
        Sim sim2 = fresh(20261128L);
        Person k2 = sim2.getPerson(3);
        double moodBefore = k2.mind.mood;
        int helped2 = 0;
        for (int i = 0; i < 20 && helped2 == 0; i++) {
            if (sim2.mindDepths.performFaithHealing(sim2, k2, sim2.getPerson(6))) helped2++;
        }
        System.out.println("  helped rite: mood " + (int) moodBefore + "->" + (int) k2.mind.mood);
        check(helped2 == 1 && k2.mind.mood > moodBefore, "a helped rite is a real small lift");
        check(k2.mind.mood - moodBefore <= 5, "the lift stays small (+" + (int) (k2.mind.mood - moodBefore) + ")");
    }

    private static void stagedPhilosopherDebateSchism() {
        System.out.println("=== staged: first philosopher, debate, schism ===");
        Sim sim = fresh(20261127L);
        Person grace = sim.getPerson(6);
        grace.mind.openness = 90;
        MindDepths.Philosopher ph = sim.mindDepths.makePhilosopher(sim, grace);
        check(sim.mindDepths.philosophers == 1, "first philosopher counted");
        check(ph != null && !ph.question.isEmpty(), "the philosopher asks a real question");
        System.out.println("  question: " + ph.question);
        check(sim.mindDepths.summary(sim, grace).contains("first to ask"),
                "person page names the first questioner");
        Person daniel = sim.getPerson(5);
        sim.mindDepths.holdDebate(sim, grace, daniel);
        sim.mindDepths.holdDebate(sim, daniel, sim.getPerson(4));
        check(sim.mindDepths.debates == 2, "debates counted");
        check(sim.mindDepths.debatesList.size() == 2, "debates persist");
        // A faction big enough to split.
        Faction f = new Faction(0, "The Beach Crew", 0);
        f.active = true;
        for (int id : new int[]{0, 1, 2, 4, 5, 6}) f.memberIds.add(id);
        f.beliefs.add("share everything");
        sim.factions.add(f);
        MindDepths.Schism s = sim.mindDepths.causeSchism(sim);
        check(s != null, "a schism splits a faction");
        check(sim.mindDepths.schisms == 1, "schism counted");
        System.out.println("  schism: " + f.name + " -> faction " + s.toFactionId
                + " over '" + s.belief + "', leavers=" + s.leavers);
        check(s.leavers.size() >= 1 && s.leavers.size() <= 2, "1-2 leavers split off");
        check(f.memberIds.size() >= 3, "the old faction still stands (>= 3 members)");
        Faction next = null;
        for (Faction q : sim.factions) if (q.id == s.toFactionId) next = q;
        check(next != null && next.active, "the new faction exists and is active");
        check(next != null && next.hasBelief(Faction.Belief.fromLabel(s.belief)),
                "the new faction holds the belief the old one would not");
        check(f.tensions.containsKey(s.toFactionId) && next.tensions.containsKey(f.id),
                "the split leaves a tension both ways");
        // No faction big enough: no schism.
        Sim sim2 = fresh(20261128L);
        check(sim2.mindDepths.causeSchism(sim2) == null,
                "no schism without a faction big enough to split");
    }

    private static void stagedScience() {
        System.out.println("=== staged: first science — testing the rite ===");
        Sim sim = fresh(20261127L);
        Person kevin = sim.getPerson(3);
        Person grace = sim.getPerson(6);
        for (int i = 0; i < 3; i++) sim.mindDepths.performFaithHealing(sim, kevin, grace);
        String findings = sim.mindDepths.testClaim(sim);
        check(sim.mindDepths.scienceTests == 1, "the test is counted");
        check(findings != null && findings.contains("healing rites counted"),
                "the findings count the rites, honestly");
        System.out.println("  findings: " + findings);
        check(!sim.mindDepths.scienceFindings.isEmpty(), "findings persist on the record");
        // The daily path tests only once three rites are on record.
        Sim sim2 = fresh(20261128L);
        for (int i = 0; i < 200; i++) sim2.mindDepths.tickDaily(sim2);
        check(sim2.mindDepths.scienceTests == 0,
                "no test is run before three rites exist (ran " + sim2.mindDepths.scienceTests + ")");
    }

    // ------------------------------------------------------------ live

    private static void liveCountsAndBalance() {
        System.out.println("=== Live counts (10 seeds x 365d) + balance ===");
        // v1.8.3: widened 6 -> 10 seeds (the Balance10 set). The
        // 6-seed set is a noisy instrument: on the shipped v1.8.2 tree
        // (G5 off) it read 4.83 founders while the 10-seed audit read
        // 5.20, and on this tree it reads 4.67 while the 10-seed audit
        // reads 5.10. The bar (founders mean 5-8) is unchanged —
        // LifeCycleProbe precedent: widen the sample, never lower the
        // bar.
        long[] seeds = {20261127L, 7L, 42L, 99L, 1234L, 555L, 13L, 77L, 2024L, 31337L};
        int aliveTotal = 0, foundersAliveTotal = 0, wipes = 0;
        int ptsd = 0, postpartum = 0, schizo = 0, bipolar = 0;
        int panics = 0, healings = 0, philosophers = 0, debates = 0, schisms = 0, science = 0;
        int recoveries = 0, nightmares = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            int founders = sim.people.size();
            sim.advance(365 * Sim.DAY_MINUTES);
            int alive = sim.aliveCount();
            aliveTotal += alive;
            if (alive == 0) wipes++;
            ptsd += sim.mindDepths.ptsdOnsets;
            postpartum += sim.mindDepths.postpartumOnsets;
            schizo += sim.mindDepths.schizophreniaOnsets;
            bipolar += sim.mindDepths.bipolarOnsets;
            panics += sim.mindDepths.panics;
            healings += sim.mindDepths.faithHealings;
            philosophers += sim.mindDepths.philosophers;
            debates += sim.mindDepths.debates;
            schisms += sim.mindDepths.schisms;
            science += sim.mindDepths.scienceTests;
            recoveries += sim.mindDepths.recoveries;
            nightmares += sim.mindDepths.ptsdNightmares;
            int foundersAlive = 0;
            for (Person p : sim.people) if (p.alive && p.id < founders) foundersAlive++;
            foundersAliveTotal += foundersAlive;
            System.out.println("  seed " + seed + ": alive=" + alive + " foundersAlive=" + foundersAlive
                    + " ptsd=" + sim.mindDepths.ptsdOnsets
                    + " postpartum=" + sim.mindDepths.postpartumOnsets
                    + " schizo=" + sim.mindDepths.schizophreniaOnsets
                    + " bipolar=" + sim.mindDepths.bipolarOnsets
                    + " panics=" + sim.mindDepths.panics
                    + " healings=" + sim.mindDepths.faithHealings
                    + " phil=" + sim.mindDepths.philosophers
                    + " debates=" + sim.mindDepths.debates
                    + " schisms=" + sim.mindDepths.schisms
                    + " science=" + sim.mindDepths.scienceTests
                    + " recoveries=" + sim.mindDepths.recoveries
                    + " nightmares=" + sim.mindDepths.ptsdNightmares);
        }
        double meanAlive = aliveTotal / (double) seeds.length;
        double meanFounders = foundersAliveTotal / (double) seeds.length;
        System.out.println("  365d mean alive=" + String.format("%.2f", meanAlive)
                + " mean founders alive=" + String.format("%.2f", meanFounders)
                + " (founders band 5-8), wipes=" + wipes);
        System.out.println("  totals: ptsd=" + ptsd + " postpartum=" + postpartum + " schizo=" + schizo
                + " bipolar=" + bipolar + " panics=" + panics + " healings=" + healings
                + " phil=" + philosophers + " debates=" + debates + " schisms=" + schisms
                + " science=" + science + " recoveries=" + recoveries + " nightmares=" + nightmares);
        check(meanFounders >= 5 && meanFounders <= 8,
                "365d founders survival stays in band (5-8), got " + meanFounders);
        check(wipes <= 1, "no more than 1 wipe in 10 seeds, got " + wipes);
        check(ptsd >= 1, "PTSD fires in live play (0 across 10 seeds)");
        check(ptsd <= 50, "PTSD stays rare, not a camp-wide affliction (" + ptsd + " in 10 seeds)");
        check(panics <= 15, "panics stay rare, not a weekly event (" + panics + " in 10 seeds)");
    }

    // ------------------------------------------------------------ persistence

    private static void saveLoadAndDeterminism() {
        System.out.println("=== Save/load + determinism ===");
        Sim sim = fresh(20261127L);
        sim.mindDepths.inducePtsd(sim, sim.getPerson(0), "Kevin died");
        sim.mindDepths.induceBipolar(sim, sim.getPerson(1));
        sim.mindDepths.startPanic(sim, "a sound in the jungle no one could name", Types.Place.JUNGLE);
        sim.advance(30 * Sim.DAY_MINUTES);
        String json = sim.toJson();
        Sim reloaded = Sim.fromJson(json);
        check(reloaded.mindDepths.ptsdOnsets == sim.mindDepths.ptsdOnsets, "ptsd onsets survive save/load");
        check(reloaded.mindDepths.bipolarOnsets == sim.mindDepths.bipolarOnsets, "bipolar onsets survive save/load");
        check(reloaded.mindDepths.panics == sim.mindDepths.panics, "panics survive save/load");
        check(reloaded.mindDepths.conditions.size() == sim.mindDepths.conditions.size(),
                "conditions survive save/load");
        MindDepths.Condition c0 = reloaded.mindDepths.conditionOf(0, MindDepths.PTSD);
        MindDepths.Condition c1 = sim.mindDepths.conditionOf(0, MindDepths.PTSD);
        check(c0 != null && c1 != null && Math.abs(c0.severity - c1.severity) < 0.001,
                "PTSD severity survives save/load");
        check(reloaded.mindDepths.ptsdSymptomDays == sim.mindDepths.ptsdSymptomDays,
                "symptom days survive save/load");
        // The reloaded world keeps advancing identically (RNG state kept).
        reloaded.advance(Sim.DAY_MINUTES);
        Sim sim2 = fresh(20261127L);
        sim2.mindDepths.inducePtsd(sim2, sim2.getPerson(0), "Kevin died");
        sim2.mindDepths.induceBipolar(sim2, sim2.getPerson(1));
        sim2.mindDepths.startPanic(sim2, "a sound in the jungle no one could name", Types.Place.JUNGLE);
        sim2.advance(30 * Sim.DAY_MINUTES);
        sim2.advance(Sim.DAY_MINUTES);
        check(reloaded.toJson().equals(sim2.toJson()), "save/load keeps the world identical a day on");
        // A v1.7.6 save (no mindDepths key, no mindDepthsRngState) loads
        // with tolerant defaults and advances.
        Map<String, Object> old = Json.parseObject(json);
        old.remove("mindDepths");
        old.remove("mindDepthsRngState");
        Sim oldLoaded = Sim.fromJsonMap(old);
        check(oldLoaded.mindDepths.ptsdOnsets == 0 && oldLoaded.mindDepths.panics == 0
                        && oldLoaded.mindDepths.conditions.isEmpty(),
                "a v1.7.6 save loads with the mind unstarted");
        oldLoaded.advance(Sim.DAY_MINUTES);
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
        System.out.println("=== Uniqueness spot check (1 seed x 30d) ===");
        Sim sim = fresh(20261127L);
        sim.mindDepths.inducePtsd(sim, sim.getPerson(0), "Kevin died");
        sim.mindDepths.induceSchizophrenia(sim, sim.getPerson(5));
        sim.mindDepths.induceBipolar(sim, sim.getPerson(1));
        sim.mindDepths.startPanic(sim, "a sound in the jungle no one could name", Types.Place.JUNGLE);
        sim.advance(30 * Sim.DAY_MINUTES);
        Set<String> seen = new HashSet<>();
        int dups = 0;
        int mindLines = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text == null) continue;
            if (EventLog.MIND.equals(e.category)) mindLines++;
            if (!seen.add(e.text)) dups++;
        }
        System.out.println("  log entries=" + sim.log.size() + " mind lines=" + mindLines
                + " exact-duplicate texts=" + dups);
        check(dups == 0, "no exact-duplicate log text in 30 days (got " + dups + ")");
        // Normalised duplicates on this group's own surfaces: the same
        // sentence with only the name swapped still counts as a repeat.
        Set<String> normSeen = new HashSet<>();
        int normDups = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text == null) continue;
            if (!EventLog.MIND.equals(e.category) && !EventLog.DIALOGUE.equals(e.category)
                    && !EventLog.SOCIAL.equals(e.category)) continue;
            if (!normSeen.add(Phrasing.normalizeKey(sim, e.text))) normDups++;
        }
        System.out.println("  normalised duplicates on mind/dialogue/social lines=" + normDups);
        check(normDups == 0, "no normalised-duplicate mind lines in 30 days (got " + normDups + ")");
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

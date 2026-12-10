package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * v1.9 group 3 probe: war and civilization's shadow (WarShadow).
 *
 * <p>Staged checks (each system forced to fire), live counts (3 seeds x
 * 365d + one 800d seed for a live raid), a 10-seed balance measure,
 * save/load + old-save migration, determinism, a uniqueness spot
 * check, and a 24h catch-up timing. Run on the variant tree:
 * {@code cd sim && javac --release 17 -d <variant>/classes
 * $(find src test -name '*.java') && java -cp <variant>/classes
 * com.castaway.sim.engine.ProbeV19War}
 *
 * <p>NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeV19War {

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
        stagedDisputeEscalationToTrial();
        stagedLawCitingTrialAndNoLawBehaviour();
        stagedTributeGrudgeAndEnforcement();
        stagedTelegraphedRaid();
        stagedRaidOutcomes();
        stagedWeakRaidDeathBound();
        stagedSleepGating();
        sleep30d();
        liveCountsAndBalance();
        saveLoadAndDeterminism();
        uniquenessSpotCheck();
        perf();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------ staged

    private static void stagedDisputeEscalationToTrial() {
        System.out.println("=== staged: dispute escalates to a trial ===");
        Sim sim = fresh(20261127L);
        sim.customs.councils = 1;
        sim.civilization.writeLaws(sim);
        Person a = sim.getPerson(0); // Frank
        Person b = sim.getPerson(8); // Marcus
        int trialsBefore = sim.customs.trials;
        int resolvedBefore = sim.warShadow.disputesResolvedTrial;
        int reconciledBefore = sim.warShadow.disputesReconciled;
        boolean wentToTrial = false;
        for (int attempt = 0; attempt < 15 && !wentToTrial; attempt++) {
            WarShadow.Dispute d = sim.warShadow.stageDispute(sim, a, b, "food");
            if (d == null) break;
            d.heat = 84;
            for (int i = 0; i < 10 && sim.warShadow.disputes.contains(d); i++) {
                sim.warShadow.tickDaily(sim);
            }
            if (sim.warShadow.disputesResolvedTrial > resolvedBefore) wentToTrial = true;
        }
        System.out.println("  disputesOpened=" + sim.warShadow.disputesOpened
                + " toTrial=" + sim.warShadow.disputesResolvedTrial
                + " reconciled=" + sim.warShadow.disputesReconciled
                + " faded=" + sim.warShadow.disputesFaded
                + " customsTrials=" + sim.customs.trials + " (was " + trialsBefore + ")");
        check(sim.warShadow.disputesOpened >= 1, "a dispute opened (0)");
        check(wentToTrial, "no staged dispute went to trial in 15 attempts");
        check(sim.customs.trials > trialsBefore, "the trial reached Customs (0 new trials)");
        // The dispute is visible on the person page while open, and in the front line.
        Sim sim2 = fresh(20261128L);
        sim2.warShadow.stageDispute(sim2, sim2.getPerson(0), sim2.getPerson(8), "shells");
        String summary = sim2.warShadow.summary(sim2, sim2.getPerson(0));
        System.out.println("  summary(Frank)=" + summary);
        check(summary.contains("dispute") && summary.contains("Marcus"),
                "the person page names the open dispute: " + summary);
        check(sim2.warShadow.frontLine(sim2).contains("dispute"),
                "the front line names the open dispute");
    }

    private static void stagedLawCitingTrialAndNoLawBehaviour() {
        System.out.println("=== staged: law-citing trial (hook) + no-law behaviour ===");
        // WITH laws: the trial resolves and is cited by law name, once.
        Sim sim = fresh(20261127L);
        sim.customs.councils = 1;
        sim.civilization.writeLaws(sim);
        Person accuser = sim.getPerson(0);
        Person accused = sim.getPerson(8);
        Customs.maybeOpenTrial(sim, accuser, accused, "theft", "strong");
        check(sim.customs.trials == 1, "trial opened (staged)");
        sim.advance(3 * Sim.DAY_MINUTES);
        Customs.Trial t = sim.customs.trialRecord().get(0);
        System.out.println("  with-laws verdict=" + t.verdict
                + " trialCitations=" + sim.civilization.trialCitations);
        check(!"pending".equals(t.verdict), "the trial resolved in 3 days (still pending)");
        check(sim.civilization.trialCitations == 1,
                "the resolved trial is cited exactly once, got " + sim.civilization.trialCitations);
        boolean cited = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains("the food law")) cited = true;
        }
        check(cited, "the citation names the food law in the log");
        // No double citation over the following days (the citeTrials
        // morning pass must skip the hook-cited trial).
        sim.advance(5 * Sim.DAY_MINUTES);
        check(sim.civilization.trialCitations == 1,
                "the trial was cited twice (citations " + sim.civilization.trialCitations + ")");
        // WITHOUT laws: the hook is a no-op — the trial still resolves
        // exactly as before, with no citation and no law named.
        Sim bare = fresh(20261128L);
        bare.customs.councils = 1;
        Customs.maybeOpenTrial(bare, bare.getPerson(0), bare.getPerson(8), "theft", "strong");
        bare.advance(3 * Sim.DAY_MINUTES);
        Customs.Trial t2 = bare.customs.trialRecord().get(0);
        System.out.println("  no-laws verdict=" + t2.verdict
                + " trialCitations=" + bare.civilization.trialCitations);
        check(!"pending".equals(t2.verdict), "the no-law trial resolved in 3 days (still pending)");
        check(bare.civilization.trialCitations == 0,
                "a trial with no laws written was cited (" + bare.civilization.trialCitations + ")");
        // No citation may name a law: a citation always contains both
        // "trial" and a law name (all five citeTrial templates do), so
        // scan for that shape — the bare "law" substring also matches
        // lines the hook never writes (the camp writing its first laws,
        // the rationing-law stash discovery, dream lines about a lawn).
        boolean lawCited = false;
        for (EventLog.Entry e : bare.log.entries()) {
            if (e.text != null && e.text.contains("trial") && e.text.contains("law")) lawCited = true;
        }
        check(!lawCited, "a trial was cited under a law in the log of a lawless camp");
    }

    private static void stagedTributeGrudgeAndEnforcement() {
        System.out.println("=== staged: tribute resented + inequality enforced ===");
        Sim sim = fresh(20261127L);
        sim.customs.councils = 1;
        sim.civilization.tributeCollected = 1;
        sim.civilization.lastResentfulId = 1; // Maya resents
        sim.civilization.lastResentmentMinute = sim.elapsedMinutes;
        sim.civilization.shellsHeld.put(0, 30); // Frank holds much more
        for (int i = 0; i < 100 && sim.warShadow.tributeGrudges == 0; i++) {
            sim.warShadow.stageTributeGrudge(sim);
        }
        System.out.println("  tributeGrudges=" + sim.warShadow.tributeGrudges
                + " lastGrudge=" + (sim.warShadow.lastTributeGrudgeId >= 0
                        ? sim.getPerson(sim.warShadow.lastTributeGrudgeId).firstName : "none"));
        check(sim.warShadow.tributeGrudges >= 1, "no tribute grudge fired in 100 staged attempts");
        String summary = sim.warShadow.summary(sim, sim.getPerson(1));
        check(summary.contains("tribute"), "the person page names the tribute grudge: " + summary);
        // Enforcement: a wide standing gap, over many days, asserts priority.
        Sim sim2 = fresh(20261128L);
        sim2.civilization.shellsHeld.put(0, 40);
        for (int i = 0; i < 300 && sim2.warShadow.enforcements == 0; i++) sim2.warShadow.tickDaily(sim2);
        System.out.println("  enforcements=" + sim2.warShadow.enforcements
                + " lastEnforcer=" + (sim2.warShadow.lastEnforcerId >= 0
                        ? sim2.getPerson(sim2.warShadow.lastEnforcerId).firstName : "none"));
        check(sim2.warShadow.enforcements >= 1, "no enforcement fired in 300 days");
        check(sim2.warShadow.enforcements <= 25, "enforcement is a slow burn, not a drumbeat ("
                + sim2.warShadow.enforcements + " in 300 days)");
    }

    private static void stagedTelegraphedRaid() {
        System.out.println("=== staged: telegraphed raid (sighting, then landing days later) ===");
        Sim sim = fresh(20261127L);
        sim.warShadow.stageRaidSighting(sim);
        System.out.println("  state=" + sim.warShadow.raidState
                + " sighted=" + sim.warShadow.raidsSighted
                + " landingDay=" + sim.warShadow.raidLandingDay
                + " today=" + sim.dayNumber());
        check("sighted".equals(sim.warShadow.raidState), "the sighting did not set raidState=sighted");
        check(sim.warShadow.raidsSighted == 1, "the sighting was not counted");
        check(sim.warShadow.raidLandingDay - sim.dayNumber() == WarShadow.RAID_WARNING_DAYS,
                "the landing is not " + WarShadow.RAID_WARNING_DAYS + " days after the sighting");
        boolean sighted = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains("strange boat")) sighted = true;
        }
        check(sighted, "the sighting is not in the log");
        check(sim.warShadow.frontLine(sim).contains("strange boat"),
                "the front line does not warn of the sighted boat");
        // The raid does NOT land before its day.
        sim.advance(2 * Sim.DAY_MINUTES);
        check(sim.warShadow.raidsLanded == 0, "the raid landed early (day " + sim.dayNumber() + ")");
        check("sighted".equals(sim.warShadow.raidState), "the raid state left 'sighted' early");
        sim.advance(2 * Sim.DAY_MINUTES);
        System.out.println("  after landing: landed=" + sim.warShadow.raidsLanded
                + " outcome=" + sim.warShadow.lastRaidOutcome
                + " deaths=" + sim.warShadow.raidDeaths);
        check(sim.warShadow.raidsLanded == 1, "the raid did not land on its day");
        check(!sim.warShadow.lastRaidOutcome.isEmpty(), "the landing recorded no outcome");
        check(sim.warShadow.raidDeaths <= 1, "a raid killed more than one person");
    }

    private static void stagedRaidOutcomes() {
        System.out.println("=== staged: raid outcomes (drive off / tribute / hide) ===");
        // Drive off: many adults, a lit fire, weapons in hand.
        Sim strong = fresh(20261127L);
        strong.island.fireLit = true;
        strong.island.tools.add(new Tool(Types.ToolType.WOODEN_SPEAR, 5, "a wooden spear"));
        strong.island.tools.add(new Tool(Types.ToolType.WOODEN_SPEAR, 7, "a wooden spear"));
        strong.warShadow.stageRaidLanding(strong);
        System.out.println("  strong: outcome=" + strong.warShadow.lastRaidOutcome
                + " drivenOff=" + strong.warShadow.raidsDrivenOff
                + " deaths=" + strong.warShadow.raidDeaths);
        check("driven off".equals(strong.warShadow.lastRaidOutcome),
                "a strong camp did not drive the raiders off (got " + strong.warShadow.lastRaidOutcome + ")");
        check(strong.warShadow.raidDeaths == 0, "a driven-off raid killed someone");
        // Tribute: no fire, but shells to spare.
        Sim rich = fresh(20261128L);
        rich.civilization.shellsHeld.put(1, 10);
        rich.warShadow.stageRaidLanding(rich);
        System.out.println("  rich: outcome=" + rich.warShadow.lastRaidOutcome
                + " boughtOff=" + rich.warShadow.raidsBoughtOff
                + " mayaShells=10->" + rich.civilization.shellsOf(1)
                + " deaths=" + rich.warShadow.raidDeaths);
        check("tribute".equals(rich.warShadow.lastRaidOutcome),
                "a camp with shells did not buy the raiders off (got " + rich.warShadow.lastRaidOutcome + ")");
        check(rich.civilization.shellsOf(1) == 5,
                "the tribute was not 5 shells (Maya holds " + rich.civilization.shellsOf(1) + ")");
        check(rich.warShadow.raidDeaths == 0, "a bought-off raid killed someone");
        // Hide: no fire, no shells — the camp hides, raiders take salvage only.
        Sim weak = fresh(20261129L);
        int salvageBefore = weak.island.salvageMealsLeft;
        double storeBefore = weak.island.totalMeals(weak.elapsedMinutes);
        weak.warShadow.stageRaidLanding(weak);
        System.out.println("  weak: outcome=" + weak.warShadow.lastRaidOutcome
                + " hidden=" + weak.warShadow.raidsHidden
                + " salvage=" + salvageBefore + "->" + weak.island.salvageMealsLeft
                + " store=" + String.format("%.0f", storeBefore) + "->"
                + String.format("%.0f", weak.island.totalMeals(weak.elapsedMinutes))
                + " deaths=" + weak.warShadow.raidDeaths);
        check("hidden".equals(weak.warShadow.lastRaidOutcome),
                "a weak camp with nothing to pay did not hide (got " + weak.warShadow.lastRaidOutcome + ")");
        check(weak.warShadow.raidSalvageTaken <= WarShadow.RAID_SALVAGE_TAKE,
                "raiders took more than " + WarShadow.RAID_SALVAGE_TAKE + " salvage meals");
        check(weak.island.totalMeals(weak.elapsedMinutes) >= storeBefore - 0.001,
                "raiders took food from the camp stores");
        check(weak.warShadow.raidDeaths == 0,
                "a raid killed someone in a 10-alive camp (deaths " + weak.warShadow.raidDeaths + ")");
    }

    private static void stagedWeakRaidDeathBound() {
        System.out.println("=== staged: weak-camp raid death bound (8 seeds, 4 alive) ===");
        int raids = 0, deaths = 0;
        List<String> victims = new ArrayList<>();
        for (long seed : new long[]{20261127L, 20261128L, 20261129L, 20261130L,
                20261131L, 20261132L, 20261133L, 20261134L}) {
            Sim sim = fresh(seed);
            // Kill six founders, leaving four alive: a weak camp.
            int[] dead = {0, 1, 3, 4, 5, 6};
            for (int id : dead) sim.die(sim.getPerson(id), Types.DeathCause.STARVATION,
                    "died of hunger in the staged weak camp");
            check(sim.aliveCount() == 4, "staged weak camp has " + sim.aliveCount() + " alive, expected 4");
            sim.warShadow.stageRaidLanding(sim);
            raids++;
            deaths += sim.warShadow.raidDeaths;
            check(sim.warShadow.raidDeaths <= 1,
                    "seed " + seed + ": a raid killed " + sim.warShadow.raidDeaths + " people");
            for (Person p : sim.people) {
                if (!p.alive && p.deathNote != null && p.deathNote.contains("raiders")) {
                    victims.add(p.firstName + "(age " + p.ageYears + (p.pregnant ? ", pregnant" : "") + ")");
                    check(p.ageYears >= 18, "a raid killed a child: " + p.firstName);
                    check(!p.pregnant, "a raid killed a pregnant woman: " + p.firstName);
                }
            }
        }
        System.out.println("  raids=" + raids + " raidDeaths=" + deaths + " victims=" + victims);
        check(deaths <= raids, "more raid deaths than raids");
    }

    /** Sleep gating, proven directly: with the whole camp asleep, a
     *  forced tick of every system must write no waking line attributed
     *  to anyone (camp-level -1 lines for a sighting/landing are fine —
     *  nobody in particular is awake in them). */
    private static void stagedSleepGating() {
        System.out.println("=== staged: sleep gating (whole camp asleep) ===");
        Sim sim = fresh(20261127L);
        sim.customs.councils = 1;
        sim.civilization.tributeCollected = 1;
        sim.civilization.lastResentfulId = 1;
        sim.civilization.shellsHeld.put(0, 30);
        sim.warShadow.stageDispute(sim, sim.getPerson(0), sim.getPerson(8), "food");
        for (Person p : sim.people) p.activity = Types.Activity.SLEEP;
        int logBefore = sim.log.size();
        for (int i = 0; i < 5; i++) sim.warShadow.tickDaily(sim);
        sim.warShadow.stageTributeGrudge(sim);
        sim.warShadow.stageRaidSighting(sim);
        sim.warShadow.stageRaidLanding(sim);
        int attributed = 0;
        for (int i = logBefore; i < sim.log.size(); i++) {
            if (sim.log.entries().get(i).personId >= 0) attributed++;
        }
        System.out.println("  new entries=" + (sim.log.size() - logBefore)
                + " person-attributed=" + attributed
                + " sleepViolations=" + sim.sleepViolations);
        check(sim.sleepViolations == 0, "a waking line landed on a sleeper with the whole camp asleep");
        check(attributed == 0, "a person-attributed line was written while everyone slept (" + attributed + ")");
    }

    /** 30d sleep check: no WarShadow line on a sleeper. */
    private static void sleep30d() {
        System.out.println("=== Sleep (5 seeds x 30d, WarShadow lines) ===");
        long[] seeds = {20261127L, 20261128L, 20261129L, 20261130L, 20261131L};
        int total = 0, war = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(30 * Sim.DAY_MINUTES);
            total += sim.sleepViolations;
            System.out.println("  seed " + seed + ": sleepViolations=" + sim.sleepViolations);
            for (String s : sim.sleepViolationSamples) {
                System.out.println("    VIOL: " + s);
                if (isWarLine(s)) war++;
            }
        }
        System.out.println("  30d sleep violations (all systems, pre-existing sites): " + total
                + ", of which WarShadow lines: " + war);
        check(war == 0, "a WarShadow line landed on a sleeper in 30d live play (" + war + ")");
    }

    /** Distinctive phrases of this group's own log lines. */
    private static final String[] WAR_MARKERS = {
        "quarrel", "raider", "strange boat", "fell out over", "first share",
        "made it up", "went to trial", "levy", "common store take",
    };

    private static boolean isWarLine(String s) {
        for (String m : WAR_MARKERS) if (s.contains(m)) return true;
        return false;
    }

    // ------------------------------------------------------------ live

    private static void liveCountsAndBalance() {
        System.out.println("=== Live counts (3 seeds x 365d) ===");
        long[] seeds = {20261127L, 7L, 42L};
        int disputes = 0, trials = 0, reconciled = 0, grudges = 0, enforcements = 0;
        int sleepViolations = 0, warViolations = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(365 * Sim.DAY_MINUTES);
            disputes += sim.warShadow.disputesOpened;
            trials += sim.warShadow.disputesResolvedTrial;
            reconciled += sim.warShadow.disputesReconciled;
            grudges += sim.warShadow.tributeGrudges;
            enforcements += sim.warShadow.enforcements;
            sleepViolations += sim.sleepViolations;
            for (String s : sim.sleepViolationSamples) {
                for (String m : WAR_MARKERS) {
                    if (s.contains(m)) { warViolations++; break; }
                }
            }
            System.out.println("  seed " + seed + ": alive=" + sim.aliveCount() + "/" + sim.people.size()
                    + " disputes=" + sim.warShadow.disputesOpened
                    + " toTrial=" + sim.warShadow.disputesResolvedTrial
                    + " reconciled=" + sim.warShadow.disputesReconciled
                    + " faded=" + sim.warShadow.disputesFaded
                    + " grudges=" + sim.warShadow.tributeGrudges
                    + " enforcements=" + sim.warShadow.enforcements
                    + " raidSighted=" + sim.warShadow.raidsSighted
                    + " raidLanded=" + sim.warShadow.raidsLanded
                    + " raidDeaths=" + sim.warShadow.raidDeaths
                    + " nextRaidDay=" + sim.warShadow.nextRaidSightingDay
                    + " sleepViolations=" + sim.sleepViolations);
            check(sim.warShadow.raidDeaths == 0,
                    "seed " + seed + ": a raid killed in the first year (first raid cannot land before day "
                            + WarShadow.RAID_EARLIEST_DAY + ")");
            check(sim.warShadow.raidsLanded == 0,
                    "seed " + seed + ": a raid landed in the first year");
            check(sim.warShadow.nextRaidSightingDay >= WarShadow.RAID_EARLIEST_DAY,
                    "seed " + seed + ": the first raid is scheduled before day "
                            + WarShadow.RAID_EARLIEST_DAY);
        }
        System.out.println("  totals: disputes=" + disputes + " toTrial=" + trials
                + " reconciled=" + reconciled + " grudges=" + grudges
                + " enforcements=" + enforcements);
        check(disputes >= 1, "no dispute opened in live play (0 in 3 seeds x 365d)");
        System.out.println("  365d sleep violations (all systems, pre-existing sites): "
                + sleepViolations + ", of which WarShadow lines: " + warViolations);
        check(warViolations == 0, "a WarShadow line landed on a sleeping person (" + warViolations + ")");

        // One long run: a raid must land in live play once the first
        // sighting day (365-425) is past.
        System.out.println("=== Live raid (1 seed x 800d) ===");
        Sim longSim = fresh(20261127L);
        longSim.advance(800 * Sim.DAY_MINUTES);
        System.out.println("  alive=" + longSim.aliveCount() + "/" + longSim.people.size()
                + " sighted=" + longSim.warShadow.raidsSighted
                + " landed=" + longSim.warShadow.raidsLanded
                + " outcome=" + longSim.warShadow.lastRaidOutcome
                + " deaths=" + longSim.warShadow.raidDeaths
                + " injuries=" + longSim.warShadow.raidInjuries);
        check(longSim.warShadow.raidsSighted >= 1, "no raid was sighted in 800 days");
        check(longSim.warShadow.raidsLanded >= 1, "no raid landed in 800 days");
        check(longSim.warShadow.raidDeaths <= longSim.warShadow.raidsLanded,
                "more raid deaths than raids in 800 days");

        System.out.println("=== Balance (10 seeds x 30/60/365d, group ON) ===");
        long[] bseeds = {20261127L, 7L, 42L, 99L, 1234L, 555L, 13L, 77L, 2024L, 31337L};
        int alive30 = 0, alive60 = 0, alive365 = 0, wipes = 0;
        for (long seed : bseeds) {
            Sim sim = fresh(seed);
            sim.advance(30 * Sim.DAY_MINUTES);
            alive30 += sim.aliveCount();
            sim.advance(30 * Sim.DAY_MINUTES);
            alive60 += sim.aliveCount();
            sim.advance(305 * Sim.DAY_MINUTES);
            int alive = 0;
            for (Person p : sim.people) if (p.alive && p.id < 10) alive++;
            alive365 += alive;
            if (sim.aliveCount() == 0) wipes++;
            System.out.println("  seed " + seed + ": alive365founders=" + alive
                    + " sleepViolations=" + sim.sleepViolations
                    + " disputes=" + sim.warShadow.disputesOpened
                    + " raidDeaths=" + sim.warShadow.raidDeaths);
        }
        double m30 = alive30 / 10.0, m60 = alive60 / 10.0, m365 = alive365 / 10.0;
        System.out.println("  30d mean=" + String.format("%.2f", m30)
                + " 60d mean=" + String.format("%.2f", m60)
                + " 365d founders mean=" + String.format("%.2f", m365)
                + " wipes=" + wipes + " (flag-off same seeds: 9.50 / 9.40 / 5.50 founders, 0 wipes;"
                + " v1.7.6 alive-count mean was 7.60)");
        check(m365 >= 5 && m365 <= 8, "365d founders mean stays in the v1.6 band (5-8), got " + m365);
        check(wipes <= 1, "no more than 1 wipe in 10 seeds, got " + wipes);
    }

    // ------------------------------------------------------------ persistence

    private static void saveLoadAndDeterminism() {
        System.out.println("=== Save/load + determinism ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        String json = sim.toJson();
        Sim reloaded = Sim.fromJson(json);
        check(reloaded.warShadow.disputesOpened == sim.warShadow.disputesOpened,
                "disputes survive save/load");
        check(reloaded.warShadow.nextRaidSightingDay == sim.warShadow.nextRaidSightingDay,
                "the raid schedule survives save/load");
        check(reloaded.warShadowRng.getState() == sim.warShadowRng.getState(),
                "the war-shadow RNG state survives save/load");
        reloaded.advance(Sim.DAY_MINUTES);
        Sim sim2 = fresh(20261127L);
        sim2.advance(30 * Sim.DAY_MINUTES);
        sim2.advance(Sim.DAY_MINUTES);
        check(reloaded.toJson().equals(sim2.toJson()), "save/load keeps the world identical a day on");
        // A v1.8.13 save (no warShadow key, no warShadowRngState) loads
        // with tolerant defaults and advances.
        java.util.Map<String, Object> old = Json.parseObject(json);
        old.remove("warShadow");
        old.remove("warShadowRngState");
        Sim oldLoaded = Sim.fromJsonMap(old);
        check(oldLoaded.warShadow.disputesOpened == 0 && oldLoaded.warShadow.raidsLanded == 0
                        && oldLoaded.warShadow.nextRaidSightingDay < 0,
                "a v1.8.13 save loads with war-shadow unstarted");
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
        sim.advance(30 * Sim.DAY_MINUTES);
        Set<String> seen = new HashSet<>();
        int dups = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text == null) continue;
            if (!seen.add(e.text)) dups++;
        }
        System.out.println("  log entries=" + sim.log.size() + " exact-duplicate texts=" + dups);
        check(dups == 0, "no exact-duplicate log text in 30 days (got " + dups + ")");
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

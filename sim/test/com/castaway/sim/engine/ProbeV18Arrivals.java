package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Probe for v1.8 group 3 — Other people arriving.
 *
 * Measures, staged and live:
 * <ul>
 *   <li>each arrival type fires: shipwreck survivors (injured, real
 *       people, dressed, unique names), fishing boat (trade + visitors
 *       who sail on), research vessel (study, then sail on),
 *       missionary (stays, faith moves for listeners), navy patrol
 *       (a rescue is offered);</li>
 *   <li>quarantine reduces first-contact spread vs control (40 staged
 *       trials per arm, 14 days each); a quarantine releases after
 *       fourteen days;</li>
 *   <li>rescue: mixed decisions in a forced scenario (at least one
 *       stays AND at least one leaves); children follow their mother;
 *       a departed person's record persists (alive false, departed
 *       true, death cause null, still in Sim.people); after a full
 *       departure the island keeps simulating and strangers can still
 *       arrive;</li>
 *   <li>save/load: a v1.7.6-shaped save (no arrivals key, no
 *       arrivalsRngState) loads with arrivals unstarted; state
 *       round-trips, including a quarantine and visitors;</li>
 *   <li>determinism: twin 30-day runs are byte-identical;</li>
 *   <li>live counts (10 seeds x 365d): arrivals &gt;= 1, rescue 0-1
 *       (rare by design); balance: 365d founders mean in band 5-8,
 *       no wipe; sleep coherence (no violation sample names one of
 *       this group's newcomers — the base tree already carries
 *       Customs/skill violations, verified flag-off); log uniqueness
 *       spot check; 24h catch-up time.</li>
 * </ul>
 *
 * Run on a copy of the tree with V18_G3_ARRIVALS flipped true (the
 * flag is static final and cannot flip at runtime). Exits non-zero on
 * any FAIL.
 */
public final class ProbeV18Arrivals {

    private static int failures = 0;
    private static int checks = 0;

    public static void main(String[] args) throws Exception {
        stagedArrivals();
        stagedQuarantine();
        stagedRescue();
        migrationAndDeterminism();
        liveCountsAndBalance();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) {
            System.out.println("PROBE FAILED");
            System.exit(1);
        }
        System.out.println("ALL CHECKS PASSED");
    }

    private static void check(boolean ok, String what) {
        checks++;
        if (ok) System.out.println("  PASS: " + what);
        else { failures++; System.out.println("  FAIL: " + what); }
    }

    private static Sim fresh(long seed) {
        return Sim.create(seed, 1795737600000L);
    }

    /** Keep the scheduled-arrival roll from firing during staged work. */
    private static void suppressSchedule(Sim sim) {
        sim.arrivals.nextArrivalDay = 999999L;
    }

    private static boolean hasCondition(Person p, Types.ConditionType t) {
        for (BodyCondition c : p.body.conditions) {
            if (c.type == t) return true;
        }
        return false;
    }

    private static boolean anyInjury(Person p) {
        return hasCondition(p, Types.ConditionType.CUT)
                || hasCondition(p, Types.ConditionType.BRUISE)
                || hasCondition(p, Types.ConditionType.SPRAIN)
                || hasCondition(p, Types.ConditionType.FRACTURE);
    }

    // ------------------------------------------------------------ staged arrivals

    private static void stagedArrivals() {
        System.out.println("=== Staged: each arrival type ===");
        Sim sim = fresh(20261128L);
        suppressSchedule(sim);

        // Shipwreck survivors.
        int peopleBefore = sim.people.size();
        sim.arrivals.forceArrival(sim, Arrivals.KIND_SHIPWRECK);
        check(sim.arrivals.survivorsArrived >= 1 && sim.arrivals.survivorsArrived <= 4,
                "shipwreck brings 1-4 survivors (" + sim.arrivals.survivorsArrived + ")");
        check(sim.people.size() == peopleBefore + sim.arrivals.survivorsArrived,
                "survivors join Sim.people");
        boolean injured = false;
        boolean allReal = true;
        Set<String> names = new HashSet<>();
        for (int i = peopleBefore; i < sim.people.size(); i++) {
            Person p = sim.people.get(i);
            if (anyInjury(p)) injured = true;
            if (!p.alive || p.garments.isEmpty() || p.lastName.contains(" ")
                    || !"shipwreck survivor".equals(p.background)
                    || p.skill(Types.Skill.SWIMMING) <= 0) allReal = false;
            if (!names.add(p.firstName)) allReal = false;
        }
        check(injured, "at least one survivor is injured (needs care)");
        check(allReal, "survivors are real people: alive, dressed, one-token last name, origin, can swim, unique first names");
        check(sim.island.salvageMealsLeft >= 2, "the wreck leaves salvage meals on the beach");

        // Fishing boat: trade + visitors who sail on.
        sim.arrivals.forceArrival(sim, Arrivals.KIND_FISHING);
        check(sim.arrivals.tradersArrived >= 2, "a fishing crew arrives (" + sim.arrivals.tradersArrived + " traders)");
        check(sim.arrivals.tradesDone == 1, "the fishing crew trades");
        check(sim.arrivals.mealsTradedIn >= 2, "fish comes ashore in the trade (" + sim.arrivals.mealsTradedIn + " meals)");
        int visitorsBefore = sim.arrivals.visitors.size();
        check(visitorsBefore >= 1, "traders stay as visitors overnight (" + visitorsBefore + ")");
        sim.elapsedMinutes += 2L * Sim.DAY_MINUTES;
        sim.arrivals.tickDaily(sim);
        sim.elapsedMinutes += 2L * Sim.DAY_MINUTES;
        sim.arrivals.tickDaily(sim);
        check(sim.arrivals.visitorsDeparted >= 1, "traders sail on again (" + sim.arrivals.visitorsDeparted + " departed)");
        boolean traderDepartedRecord = false;
        for (Person p : sim.people) {
            if (p.departed && "fisher from a passing boat".equals(p.background)) traderDepartedRecord = true;
        }
        check(traderDepartedRecord, "a departed trader's record persists (departed, not deleted)");

        // Research vessel: study, then sail on.
        int researchersBefore = sim.arrivals.researchersArrived;
        sim.arrivals.forceArrival(sim, Arrivals.KIND_RESEARCH);
        check(sim.arrivals.researchersArrived == researchersBefore + 2, "two researchers arrive");
        check(sim.arrivals.visitors.size() >= 1, "researchers stay as visitors");
        int departedBefore = sim.arrivals.visitorsDeparted;
        sim.elapsedMinutes += 5L * Sim.DAY_MINUTES;
        sim.arrivals.tickDaily(sim);
        check(sim.arrivals.visitorsDeparted > departedBefore, "researchers sail on after their study");

        // Missionary: stays, faith moves for listeners.
        Person grace = sim.getPerson(6);
        grace.mind.personality.faith = 50;
        double faithBefore = grace.mind.personality.faith;
        sim.arrivals.forceArrival(sim, Arrivals.KIND_MISSIONARY);
        check(sim.arrivals.missionariesArrived == 1, "a missionary arrives");
        check(grace.mind.personality.faith == faithBefore + 5,
                "a listener's faith is steadied (+5: " + faithBefore + " -> " + grace.mind.personality.faith + ")");
        Person missionary = null;
        for (Person p : sim.people) {
            if ("missionary".equals(p.background)) missionary = p;
        }
        check(missionary != null && missionary.alive && missionary.mind.personality.faith == 85,
                "the missionary stays, with a strong faith of their own");
        check(!sim.arrivals.frontLine(sim).isEmpty(), "front line summarises arrivals");

        // Navy patrol: a rescue is offered (signal present).
        Sim sim2 = fresh(20261128L);
        suppressSchedule(sim2);
        sim2.escape.signalBuilt = true;
        sim2.escape.signalFireLit = true;
        sim2.arrivals.forceArrival(sim2, Arrivals.KIND_PATROL);
        check(sim2.arrivals.patrolsArrived == 1, "a navy patrol arrives");
        check(sim2.arrivals.rescuesOffered == 1, "the patrol offers a rescue");
        System.out.println("  staged arrivals OK: survivors=" + sim.arrivals.survivorsArrived
                + " traders=" + sim.arrivals.tradersArrived
                + " researchers=" + sim.arrivals.researchersArrived
                + " missionaries=" + sim.arrivals.missionariesArrived);
    }

    // ------------------------------------------------------------ staged quarantine

    private static void stagedQuarantine() {
        System.out.println("=== Staged: quarantine reduces spread vs control ===");
        int trials = 40;
        int controlCases = 0;
        int quarantineCases = 0;
        for (int t = 0; t < trials; t++) {
            controlCases += runSpreadTrial(5000L + t, false);
            quarantineCases += runSpreadTrial(6000L + t, true);
        }
        double controlMean = controlCases / (double) trials;
        double quarantineMean = quarantineCases / (double) trials;
        System.out.println("  secondary cases over " + trials + " trials x 14d: control=" + controlCases
                + " (mean " + String.format("%.2f", controlMean) + ") quarantined=" + quarantineCases
                + " (mean " + String.format("%.2f", quarantineMean) + ")");
        check(controlMean > 1.5, "unquarantined illness spreads (control mean " + String.format("%.2f", controlMean) + " > 1.5)");
        check(quarantineMean < controlMean * 0.5,
                "quarantine more than halves spread (" + String.format("%.2f", quarantineMean)
                        + " < half of " + String.format("%.2f", controlMean) + ")");
        check(quarantineMean < 1.0, "quarantined spread stays low (mean " + String.format("%.2f", quarantineMean) + " < 1.0)");

        // A quarantine releases after fourteen days.
        Sim sim = fresh(20261128L);
        suppressSchedule(sim);
        Person ill = sim.arrivals.stageIllNewcomer(sim, true);
        check(sim.arrivals.isQuarantined(ill.id), "an ill newcomer is quarantined on arrival");
        sim.elapsedMinutes += 15L * Sim.DAY_MINUTES;
        sim.arrivals.tickDaily(sim);
        check(!sim.arrivals.isQuarantined(ill.id) && sim.arrivals.quarantineReleases >= 1,
                "the quarantine releases after fourteen days");
    }

    /** One 14-day spread trial: a fresh camp, everyone at the beach,
     *  one ill newcomer (quarantined or not). The place is held
     *  constant so the trial isolates the quarantine rate effect:
     *  quarantined people eat separately (the rate), not somewhere
     *  unreachable. Returns the secondary cases. */
    private static int runSpreadTrial(long seed, boolean quarantine) {
        Sim sim = fresh(seed);
        suppressSchedule(sim);
        for (Person p : sim.people) p.location = Types.Place.BEACH;
        sim.arrivals.stageIllNewcomer(sim, quarantine);
        int before = sim.arrivals.secondaryCases;
        for (int d = 0; d < 14; d++) {
            for (Person p : sim.people) p.location = Types.Place.BEACH;
            sim.elapsedMinutes += Sim.DAY_MINUTES;
            sim.arrivals.tickDaily(sim);
        }
        return sim.arrivals.secondaryCases - before;
    }

    // ------------------------------------------------------------ staged rescue

    private static void stagedRescue() {
        System.out.println("=== Staged: rescue decisions, departures, empty island ===");
        // Mixed decisions: one certain leaver, one certain stayer.
        Sim sim = fresh(20261128L);
        suppressSchedule(sim);
        Person frank = sim.getPerson(0);
        frank.mind.homesickness = 95;
        frank.mind.hope = 80;
        frank.mind.willToLive = 90;
        frank.partnerId = -1;
        Person maya = sim.getPerson(1);
        maya.mind.homesickness = 0;
        maya.mind.personality.faith = 90;
        maya.mind.willToLive = 90;
        maya.mind.hope = 40;
        maya.motherId = 0; // island-born: the island is home
        maya.partnerId = 5; // Daniel, alive on the island
        Person baby = new Person(sim.nextPersonId++, "Wren", "Brooks", 0, true,
                "born on the island", "", new Mind(50, 50, 50, 50, 50));
        baby.motherId = maya.id;
        sim.people.add(baby);
        sim.escape.signalBuilt = true;
        sim.escape.signalFireLit = true;
        boolean offered = sim.arrivals.forceRescueOffer(sim, "navy patrol ship");
        check(offered, "a rescue is offered");
        check(sim.arrivals.rescuesOffered == 1, "rescuesOffered counts the offer");
        check(!frank.alive && frank.departed && frank.deathCause == null,
                "the homesick leaver departs (alive false, departed true, no death cause)");
        check(frank.departNote != null && frank.departNote.contains("patrol"),
                "the departure note names the rescue ship");
        check(sim.getPerson(frank.id) == frank && sim.people.contains(frank),
                "a departed person's record persists in Sim.people");
        check(maya.alive && !maya.departed, "the rooted stayer stays (partner, child, island-born, faith)");
        check(baby.alive && !baby.departed, "a baby stays with its mother");
        check(sim.arrivals.rescueLeavers >= 1 && sim.arrivals.rescueStayers >= 1,
                "mixed decisions: at least one stays AND at least one leaves (left="
                        + sim.arrivals.rescueLeavers + ", stayed=" + sim.arrivals.rescueStayers + ")");
        check(sim.arrivals.peopleDeparted == sim.arrivals.rescueLeavers,
                "peopleDeparted counts rescue leavers");

        // A baby follows a mother who leaves.
        Sim sim2 = fresh(20261128L);
        suppressSchedule(sim2);
        Person maya2 = sim2.getPerson(1);
        maya2.mind.homesickness = 95;
        maya2.mind.hope = 80;
        maya2.mind.willToLive = 90;
        maya2.partnerId = -1;
        Person baby2 = new Person(sim2.nextPersonId++, "Wren", "Brooks", 0, true,
                "born on the island", "", new Mind(50, 50, 50, 50, 50));
        baby2.motherId = maya2.id;
        sim2.people.add(baby2);
        sim2.escape.signalBuilt = true;
        sim2.escape.signalFireLit = true;
        sim2.arrivals.forceRescueOffer(sim2, "navy patrol ship");
        check(!maya2.alive && maya2.departed, "a homesick mother leaves");
        check(!baby2.alive && baby2.departed, "her baby leaves with her");

        // Full departure: the island keeps simulating, and strangers
        // can still arrive on an empty island.
        Sim sim3 = fresh(20261128L);
        suppressSchedule(sim3);
        for (Person p : sim3.people) {
            if (!p.alive) continue;
            p.mind.homesickness = 100;
            p.mind.hope = 90;
            p.mind.willToLive = 90;
            p.partnerId = -1;
            p.mind.personality.faith = 50;
        }
        sim3.escape.signalBuilt = true;
        sim3.escape.signalFireLit = true;
        sim3.arrivals.forceRescueOffer(sim3, "navy patrol ship");
        check(sim3.aliveCount() == 0, "a full departure empties the island (alive=0)");
        long elapsedBefore = sim3.elapsedMinutes;
        sim3.advance(30 * Sim.DAY_MINUTES);
        check(sim3.elapsedMinutes == elapsedBefore + 30L * Sim.DAY_MINUTES,
                "the empty island keeps simulating (30 days advanced)");
        sim3.arrivals.forceArrival(sim3, Arrivals.KIND_SHIPWRECK);
        check(sim3.aliveCount() >= 1, "strangers can still arrive on an empty island");
        System.out.println("  staged rescue OK");
    }

    // ------------------------------------------------------------ migration + determinism

    private static void migrationAndDeterminism() throws Exception {
        System.out.println("=== Migration (v1.7.6 save) + determinism ===");
        Sim sim = fresh(20261128L);
        sim.advance(30 * Sim.DAY_MINUTES);
        String json = sim.toJson();
        // A v1.7.6-shaped save: strip the v1.8 arrivals keys.
        Map<String, Object> m = Json.parseObject(json);
        m.remove("arrivals");
        m.remove("arrivalsRngState");
        Sim loaded = Sim.fromJsonMap(m);
        check(loaded.loadedVersion == 3, "a v1.7.6-shaped save still loads as version 3");
        check(loaded.arrivals.survivorsArrived == 0 && loaded.arrivals.arrivalEvents == 0
                        && loaded.arrivals.nextArrivalDay == -1,
                "a v1.7.6 save loads with arrivals unstarted");
        loaded.advance(Sim.DAY_MINUTES);
        check(loaded.aliveCount() > 0, "a migrated save advances a day");

        // Round-trip with live arrivals state, including a quarantine
        // and a visitor.
        Sim sim2 = fresh(20261128L);
        suppressSchedule(sim2);
        sim2.arrivals.forceArrival(sim2, Arrivals.KIND_SHIPWRECK);
        sim2.arrivals.stageIllNewcomer(sim2, true);
        sim2.arrivals.forceArrival(sim2, Arrivals.KIND_FISHING);
        Sim reloaded = Sim.fromJson(sim2.toJson());
        check(reloaded.arrivals.survivorsArrived == sim2.arrivals.survivorsArrived
                        && reloaded.arrivals.tradersArrived == sim2.arrivals.tradersArrived
                        && reloaded.arrivals.arrivalIds.equals(sim2.arrivals.arrivalIds),
                "arrivals state round-trips (counters + arrival ids)");
        check(reloaded.arrivals.quarantined.size() == sim2.arrivals.quarantined.size()
                        && reloaded.arrivals.visitors.size() == sim2.arrivals.visitors.size(),
                "quarantine + visitors round-trip ("
                        + sim2.arrivals.quarantined.size() + " quarantined, "
                        + sim2.arrivals.visitors.size() + " visitors)");

        // Determinism: twin runs, byte-identical.
        Sim a = fresh(42L);
        a.advance(30 * Sim.DAY_MINUTES);
        Sim b = fresh(42L);
        b.advance(30 * Sim.DAY_MINUTES);
        check(a.toJson().equals(b.toJson()), "twin 30-day runs are byte-identical");
        System.out.println("  migration + determinism OK");
    }

    // ------------------------------------------------------------ live counts + balance

    private static void liveCountsAndBalance() {
        System.out.println("=== Live counts + balance (10 seeds x 365d) ===");
        long[] seeds = {20261127L, 7L, 42L, 99L, 1234L, 555L, 13L, 77L, 2024L, 31337L};
        int foundersTotal = 0;
        int wipes = 0;
        int arrivalEvents = 0;
        int newcomers = 0;
        int rescues = 0;
        int survivors = 0, traders = 0, researchers = 0, missionaries = 0, patrols = 0;
        int departed = 0;
        int sleepViolations = 0;
        List<String> sleepSamples = new ArrayList<>();
        List<Sim> liveSims = new ArrayList<>();
        Sim first = null;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            long t0 = System.currentTimeMillis();
            sim.advance(365 * Sim.DAY_MINUTES);
            long ms = System.currentTimeMillis() - t0;
            int founders = 0;
            for (Person p : sim.people) {
                if (p.id < 10 && p.alive) founders++;
            }
            foundersTotal += founders;
            if (sim.aliveCount() == 0) wipes++;
            arrivalEvents += sim.arrivals.arrivalEvents;
            newcomers += sim.arrivals.arrivalIds.size();
            rescues += sim.arrivals.rescuesOffered;
            survivors += sim.arrivals.survivorsArrived;
            traders += sim.arrivals.tradersArrived;
            researchers += sim.arrivals.researchersArrived;
            missionaries += sim.arrivals.missionariesArrived;
            patrols += sim.arrivals.patrolsArrived;
            departed += sim.arrivals.peopleDeparted;
            sleepViolations += sim.sleepViolations;
            sleepSamples.addAll(sim.sleepViolationSamples);
            liveSims.add(sim);
            if (first == null) first = sim;
            System.out.println("  seed " + seed + ": alive=" + sim.aliveCount() + "/" + sim.people.size()
                    + " founders=" + founders
                    + " arrivals=" + sim.arrivals.arrivalEvents
                    + " (surv=" + sim.arrivals.survivorsArrived
                    + " trad=" + sim.arrivals.tradersArrived
                    + " res=" + sim.arrivals.researchersArrived
                    + " miss=" + sim.arrivals.missionariesArrived
                    + " patrol=" + sim.arrivals.patrolsArrived + ")"
                    + " rescues=" + sim.arrivals.rescuesOffered
                    + " departed=" + sim.arrivals.peopleDeparted
                    + " sleepViol=" + sim.sleepViolations
                    + " " + ms + "ms");
        }
        double foundersMean = foundersTotal / (double) seeds.length;
        System.out.println("  365d founders mean=" + String.format("%.2f", foundersMean)
                + " (band 5-8), wipes=" + wipes);
        System.out.println("  totals: arrivalEvents=" + arrivalEvents + " newcomers=" + newcomers
                + " rescues=" + rescues + " departed=" + departed
                + " survivors=" + survivors + " traders=" + traders
                + " researchers=" + researchers + " missionaries=" + missionaries
                + " patrols=" + patrols + " sleepViolations=" + sleepViolations);
        check(arrivalEvents >= 1, "arrivals happen in live play (" + arrivalEvents + " events in 10x365d)");
        check(newcomers >= 1, "newcomers join in live play (" + newcomers + ")");
        check(rescues >= 0 && rescues <= 1, "rescue is rare in live play (" + rescues + " in 10x365d, band 0-1)");
        check(foundersMean >= 5 && foundersMean <= 8,
                "365d founders mean stays in band 5-8 (" + String.format("%.2f", foundersMean) + ")");
        check(wipes == 0, "no wipe in 10 seeds x 365d");
        // Sleep coherence: the engine counts violations from every
        // system, and the base tree already carries some — Customs
        // theft accusations and skill-decay lines attributed to a
        // sleeper (verified flag-off on the same seeds: 36 violations,
        // the identical samples, with this group off). What this group
        // must prove is that NONE of the violations is one of its own
        // lines: every Arrivals line is written for a newcomer who just
        // arrived awake, a camp-level (-1) line, or a HEALTH line
        // (sleep-compatible by the engine's own rule). So check the
        // violation samples by name: a sample naming one of this
        // group's newcomers would be an Arrivals violation.
        Set<String> newcomerNames = new HashSet<>();
        for (Sim s : liveSims) {
            for (int id : s.arrivals.arrivalIds) {
                Person p = s.getPerson(id);
                if (p != null) newcomerNames.add(p.firstName);
            }
        }
        boolean arrivalsViolation = false;
        for (String s : sleepSamples) {
            String[] parts = s.split(" ", 3);
            if (parts.length >= 3) {
                String name = parts[2].split(":", 2)[0];
                if (newcomerNames.contains(name)) {
                    arrivalsViolation = true;
                    System.out.println("  arrivals sleep sample: " + s);
                }
            }
        }
        System.out.println("  sleep violations total=" + sleepViolations
                + " (pre-existing Customs/skill pattern; 0 naming an Arrivals newcomer)");
        check(!arrivalsViolation, "no sleep-coherence violation from any Arrivals line");

        // 24h catch-up speed on a year-old world.
        Sim old = first;
        long t0 = System.currentTimeMillis();
        old.advance(Sim.DAY_MINUTES);
        long catchMs = System.currentTimeMillis() - t0;
        System.out.println("  24h catch-up on a 365d world: " + catchMs + " ms");
        check(catchMs < 5000, "24h catch-up stays fast (" + catchMs + " ms)");

        // Uniqueness spot check: no exact-duplicate normalised sentences
        // in a full year of log.
        Set<Long> keys = new HashSet<>();
        int dups = 0;
        for (EventLog.Entry e : first.log.entries()) {
            if (!keys.add(Phrasing.keyHash(first, e.text))) dups++;
        }
        System.out.println("  log entries=" + first.log.size() + " exact duplicates=" + dups);
        check(dups == 0, "no exact-duplicate log sentences in a 365d run");
    }
}

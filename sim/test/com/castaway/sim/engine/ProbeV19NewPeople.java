package com.castaway.sim.engine;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * v1.9 group 2 probe: last founder dies / a new people (NewPeople).
 *
 * <p>Staged checks (each system forced to fire by killing founders
 * with {@code sim.die(...)}), live counts (3 seeds x 365d: the group
 * is observational, so live play only has to stay alive and quiet —
 * founders rarely die that fast), a 10-seed balance measure,
 * save/load + old-save migration, determinism, a uniqueness spot
 * check, sleep gating, and a 24h catch-up timing. Run on the variant
 * copy with V19_G2_NEW_PEOPLE true:
 * {@code cd sim && javac --release 17 -d <variant>/classes
 * $(find src test -name '*.java') && java -cp <variant>/classes
 * com.castaway.sim.engine.ProbeV19NewPeople}
 *
 * <p>NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeV19NewPeople {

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

    /** Kill founders by id, leaving the named ids alive. */
    private static void killFoundersExcept(Sim sim, int... keep) {
        Set<Integer> keepSet = new HashSet<>();
        for (int id : keep) keepSet.add(id);
        for (Person p : List.copyOf(sim.people)) {
            if (Myth.isFounder(p) && p.alive && !keepSet.contains(p.id)) {
                sim.die(p, Types.DeathCause.OLD_AGE, "died of old age");
            }
        }
    }

    /** One island-born person, added to the sim. */
    private static Person addIslandBorn(Sim sim, int id, String first, int ageYears, boolean female, int motherId) {
        Person p = new Person(id, first, "Brooks", ageYears, female, "born on the island",
                "Born on the island.", new Mind(50, 50, 50, 50, 50));
        p.motherId = motherId;
        sim.people.add(p);
        if (sim.nextPersonId <= id) sim.nextPersonId = id + 1;
        return p;
    }

    public static void main(String[] args) throws Exception {
        stagedLastFounder();
        stagedFoundersGoneAndNaming();
        stagedDepartedFounderNotAncestor();
        stagedComingOfAge();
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

    private static void stagedLastFounder() {
        System.out.println("=== staged: last founder noted ===");
        Sim sim = fresh(20261127L);
        killFoundersExcept(sim, 0); // Frank Delgado, 63, is the last founder
        check(sim.newPeople.foundersAlive == 10, "foundersAlive still 10 before the tick (staged setup)");
        sim.newPeople.tickDaily(sim);
        System.out.println("  foundersAlive=" + sim.newPeople.foundersAlive
                + " lastFounderId=" + sim.newPeople.lastFounderId
                + " events=" + sim.newPeople.lastFounderEvents);
        check(sim.newPeople.foundersAlive == 1, "one founder left, got " + sim.newPeople.foundersAlive);
        check(sim.newPeople.lastFounderId == 0, "the last founder is Frank (id 0), got " + sim.newPeople.lastFounderId);
        check(sim.newPeople.lastFounderEvents == 1, "one last-founder event");
        boolean logged = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains("last founder")) logged = true;
        }
        check(logged, "the last-founder state is logged");
        String front = sim.newPeople.frontLine(sim);
        System.out.println("  frontLine=" + front);
        check(front.contains("Frank") && front.contains("last founder"),
                "the front line names the last founder: " + front);
        String summary = sim.newPeople.summary(sim, sim.getPerson(0));
        System.out.println("  summary(Frank)=" + summary);
        check(summary.contains("last founder"), "Frank's entry says he is the last founder: " + summary);
        // It fires once: a second tick does not re-log it.
        int logBefore = sim.log.size();
        sim.newPeople.tickDaily(sim);
        check(sim.newPeople.lastFounderEvents == 1, "the last-founder event fires once ("
                + sim.newPeople.lastFounderEvents + " after a second tick)");
        check(sim.log.size() == logBefore, "no second last-founder line on a repeat tick");
        // A thought from the colony: one awake survivor thought about it.
        // (Frank is the only person left alive in this staged sim, so no
        // other survivor exists to think it — the thought needs a second
        // living person, proven in the founders-gone staged test below.)
        System.out.println("  (no second survivor alive here, so no colony thought — see stagedFoundersGone)");
    }

    private static void stagedFoundersGoneAndNaming() {
        System.out.println("=== staged: founders gone, colony named, ancestors recorded ===");
        Sim sim = fresh(20261127L);
        Person wren = addIslandBorn(sim, 10, "Wren", 18, true, 2);
        Person noah = addIslandBorn(sim, 11, "Noah", 20, false, 2);
        killFoundersExcept(sim); // all ten founders die
        sim.newPeople.tickDaily(sim);
        System.out.println("  foundersAlive=" + sim.newPeople.foundersAlive
                + " foundersGone=" + sim.newPeople.foundersGone
                + " colonyName=" + sim.newPeople.colonyName
                + " ancestors=" + sim.newPeople.ancestors.size()
                + " namingEvents=" + sim.newPeople.namingEvents
                + " comingOfAge=" + sim.newPeople.comingOfAgeEvents);
        check(sim.newPeople.foundersAlive == 0, "no founders left");
        check(sim.newPeople.foundersGone, "founders-gone recorded");
        check(sim.newPeople.foundersGoneEvents == 1, "one founders-gone event");
        check(!sim.newPeople.colonyName.isEmpty(), "the colony gave itself a name");
        check(sim.newPeople.namingEvents == 1, "one naming event");
        check(sim.newPeople.ancestors.size() == 10, "all ten dead founders are ancestors, got "
                + sim.newPeople.ancestors.size());
        check(sim.newPeople.ancestors.contains("Frank"), "Frank is named among the ancestors");
        check(sim.newPeople.departedFounders.isEmpty(), "no founder departed in this staged run");
        boolean goneLogged = false, namedLogged = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains("founders are gone")) goneLogged = true;
            if (e.text != null && e.text.contains(sim.newPeople.colonyName)
                    && e.text.contains("gave the colony a name")) namedLogged = true;
        }
        check(goneLogged, "the founders-gone event is logged");
        check(namedLogged, "the naming is logged with the colony name");
        String front = sim.newPeople.frontLine(sim);
        System.out.println("  frontLine=" + front);
        check(front.contains("founders are gone") && front.contains(sim.newPeople.colonyName),
                "the front line says the founders are gone and names the colony: " + front);
        String wrenSummary = sim.newPeople.summary(sim, wren);
        System.out.println("  summary(Wren)=" + wrenSummary);
        check(wrenSummary.contains("Island-born"), "Wren's entry says island-born: " + wrenSummary);
        check(wrenSummary.contains("Came of age"), "Wren's entry marks her coming of age: " + wrenSummary);
        check(wrenSummary.contains(sim.newPeople.colonyName),
                "Wren's entry names the colony: " + wrenSummary);
        String noahSummary = sim.newPeople.summary(sim, noah);
        check(noahSummary.contains("Island-born") && noahSummary.contains(sim.newPeople.colonyName),
                "Noah's entry says island-born and names the colony: " + noahSummary);
        // A thought from the new people: one island-born adult thought it.
        int thoughts = 0;
        for (Person p : sim.people) {
            for (Thought t : p.mind.thoughts) {
                if ("reflection".equals(t.trigger) || "grief".equals(t.trigger)) thoughts++;
            }
        }
        System.out.println("  colony thoughts=" + thoughts);
        check(thoughts >= 1, "at least one thought from the new people (0)");
        // It fires once: a second tick does not re-log it or re-name.
        String name = sim.newPeople.colonyName;
        int logBefore = sim.log.size();
        sim.newPeople.tickDaily(sim);
        check(sim.newPeople.foundersGoneEvents == 1, "the founders-gone event fires once");
        check(sim.newPeople.namingEvents == 1, "the naming fires once");
        check(name.equals(sim.newPeople.colonyName), "the colony name never changes once given");
        check(sim.log.size() == logBefore, "no repeat founders-gone/naming line on a repeat tick");
        // The name is a real generated name: two island-word parts.
        boolean plausible = false;
        for (String first : NewPeople.NAME_FIRST) {
            if (name.startsWith(first)) {
                for (String second : NewPeople.NAME_SECOND) {
                    if (name.equals(first + second)) plausible = true;
                }
            }
        }
        check(plausible, "the colony name is a generated island-word name: " + name);
    }

    private static void stagedDepartedFounderNotAncestor() {
        System.out.println("=== staged: a departed founder is not an ancestor ===");
        Sim sim = fresh(20261127L);
        addIslandBorn(sim, 10, "Wren", 18, true, 2);
        Person sophie = sim.getPerson(9);
        sim.depart(sophie, "sailed away on the raft, fate unknown");
        killFoundersExcept(sim); // the other nine die
        sim.newPeople.tickDaily(sim);
        System.out.println("  ancestors=" + sim.newPeople.ancestors
                + " departed=" + sim.newPeople.departedFounders);
        check(sim.newPeople.ancestors.size() == 9, "nine dead founders are ancestors, got "
                + sim.newPeople.ancestors.size());
        check(!sim.newPeople.ancestors.contains("Sophie"), "the departed founder is not an ancestor");
        check(sim.newPeople.departedFounders.contains("Sophie"),
                "the departed founder is recorded as departed, fate unknown");
        check(sim.newPeople.foundersGone, "founders-gone still fires when the last founder departs");
        check(!sim.newPeople.colonyName.isEmpty(), "the colony still names itself");
    }

    private static void stagedComingOfAge() {
        System.out.println("=== staged: coming of age at eighteen ===");
        Sim sim = fresh(20261127L);
        Person teen = addIslandBorn(sim, 10, "Wren", 17, true, 2);
        sim.newPeople.tickDaily(sim);
        check(sim.newPeople.comingOfAgeEvents == 0, "a seventeen-year-old has not come of age ("
                + sim.newPeople.comingOfAgeEvents + " events)");
        check(!sim.newPeople.comingOfAgeIds.contains(10), "seventeen is not recorded");
        teen.ageYears = 18;
        double hopeBefore = teen.mind.hope;
        sim.newPeople.tickDaily(sim);
        System.out.println("  comingOfAge=" + sim.newPeople.comingOfAgeEvents
                + " ids=" + sim.newPeople.comingOfAgeIds
                + " hope=" + (int) hopeBefore + "->" + (int) teen.mind.hope);
        check(sim.newPeople.comingOfAgeEvents == 1, "one coming-of-age event at eighteen");
        check(sim.newPeople.comingOfAgeIds.contains(10), "Wren is recorded as come of age");
        check(teen.mind.hope > hopeBefore, "coming of age lifts hope by 1 (no lift)");
        boolean logged = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains("came of age") && e.text.contains("Wren")) logged = true;
        }
        check(logged, "the coming of age is logged with her name");
        // Recorded once: a repeat tick does not re-log it.
        int logBefore = sim.log.size();
        sim.newPeople.tickDaily(sim);
        check(sim.newPeople.comingOfAgeEvents == 1, "coming of age fires once per person");
        check(sim.log.size() == logBefore, "no repeat coming-of-age line on a repeat tick");
        // A founder's child born on the island is island-born; a founder is not.
        check(NewPeople.isIslandBorn(teen), "an island-born child is island-born");
        check(!NewPeople.isIslandBorn(sim.getPerson(0)), "a founder is not island-born");
        // An island-born person who was already an adult when the group
        // loads (an old save) is recorded on the first tick — the
        // backfill path.
        Sim sim2 = fresh(20261128L);
        Person adult = addIslandBorn(sim2, 10, "Noah", 25, false, 2);
        sim2.newPeople.tickDaily(sim2);
        check(sim2.newPeople.comingOfAgeIds.contains(10),
                "an already-adult island-born person is recorded on the first tick");
        check(sim2.newPeople.summary(sim2, adult).contains("Came of age"),
                "the backfilled adult's entry marks the coming of age");
    }

    /** Sleep gating, proven directly: with the whole camp asleep, a
     *  forced tick of every system must write no waking-category line
     *  attributed to anyone and add no thought to a sleeper.
     *  MILESTONE lines are exempt by the engine's own invariant
     *  (EventLog.isWakingCategory excludes MILESTONE — death lines
     *  and Development birthday lines are attributed the same way). */
    private static void stagedSleepGating() {
        System.out.println("=== staged: sleep gating (whole camp asleep) ===");
        Sim sim = fresh(20261127L);
        Person wren = addIslandBorn(sim, 10, "Wren", 18, true, 2);
        Person noah = addIslandBorn(sim, 11, "Noah", 20, false, 2);
        killFoundersExcept(sim, 0);
        for (Person p : sim.people) p.activity = Types.Activity.SLEEP;
        int logBefore = sim.log.size();
        int sleepBefore = sim.sleepViolations;
        for (int i = 0; i < 5; i++) sim.newPeople.tickDaily(sim);
        sim.newPeople.noteLastFounder(sim, sim.getPerson(0));
        sim.newPeople.foundersGoneEvent(sim);
        sim.newPeople.nameColony(sim);
        sim.newPeople.recordComingOfAge(sim, wren);
        int wakingAttributed = 0;
        for (int i = logBefore; i < sim.log.size(); i++) {
            EventLog.Entry e = sim.log.entries().get(i);
            if (e.personId >= 0 && EventLog.isWakingCategory(e.category)) wakingAttributed++;
        }
        int thoughtsToSleepers = 0;
        for (Person p : sim.people) {
            if (p.activity == Types.Activity.SLEEP) {
                for (Thought t : p.mind.thoughts) {
                    if (t.minute >= sim.elapsedMinutes - 5 * Sim.DAY_MINUTES
                            && ("grief".equals(t.trigger) || "reflection".equals(t.trigger))) {
                        thoughtsToSleepers++;
                    }
                }
            }
        }
        System.out.println("  new entries=" + (sim.log.size() - logBefore)
                + " waking-attributed=" + wakingAttributed
                + " thoughtsToSleepers=" + thoughtsToSleepers
                + " sleepViolations=" + (sim.sleepViolations - sleepBefore)
                + " colonyName=[" + sim.newPeople.colonyName + "] (naming defers while all asleep)");
        check(sim.sleepViolations - sleepBefore == 0, "a waking line landed on a sleeper with the whole camp asleep");
        check(wakingAttributed == 0, "a waking-category line was attributed while everyone slept (" + wakingAttributed + ")");
        check(thoughtsToSleepers == 0, "a thought was added to a sleeper (" + thoughtsToSleepers + ")");
        check(sim.newPeople.colonyName.isEmpty(), "naming defers while nobody is awake to name the colony");
        // And the deferred naming fires once someone wakes.
        for (Person p : sim.people) {
            if (p.alive) p.activity = Types.Activity.IDLE;
        }
        sim.newPeople.tickDaily(sim);
        check(!sim.newPeople.colonyName.isEmpty(), "the deferred naming fires once someone is awake");
    }

    /** 30d sleep check on ProbeSleepCoherence's own 30d seeds: no
     *  NEW-PEOPLE waking line may land on a sleeper in live play. */
    private static void sleep30d() {
        System.out.println("=== Sleep (5 seeds x 30d, NewPeople lines) ===");
        long[] seeds = {20261127L, 20261128L, 20261129L, 20261130L, 20261131L};
        int total = 0, np = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(30 * Sim.DAY_MINUTES);
            total += sim.sleepViolations;
            System.out.println("  seed " + seed + ": sleepViolations=" + sim.sleepViolations);
            for (String s : sim.sleepViolationSamples) {
                System.out.println("    VIOL: " + s);
                if (isNewPeopleLine(s)) np++;
            }
        }
        System.out.println("  30d sleep violations (all systems, pre-existing sites): " + total
                + ", of which NewPeople lines: " + np);
        check(np == 0, "a NewPeople line landed on a sleeper in 30d live play (" + np + ")");
    }

    // ------------------------------------------------------------ live

    /** Distinctive phrases of this group's own log lines. */
    private static final String[] NP_MARKERS = {
        "last founder", "founders are gone", "gave the colony a name", "came of age",
        "island-born", "the new people", "ancestors now",
    };

    private static boolean isNewPeopleLine(String s) {
        for (String m : NP_MARKERS) if (s.contains(m)) return true;
        return false;
    }

    private static void liveCountsAndBalance() {
        System.out.println("=== Live counts (3 seeds x 365d) ===");
        long[] seeds = {20261127L, 7L, 42L};
        int foundersAliveTotal = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(365 * Sim.DAY_MINUTES);
            foundersAliveTotal += sim.newPeople.foundersAlive;
            System.out.println("  seed " + seed + ": alive=" + sim.aliveCount() + "/" + sim.people.size()
                    + " foundersAlive=" + sim.newPeople.foundersAlive
                    + " lastFounderEvents=" + sim.newPeople.lastFounderEvents
                    + " foundersGone=" + sim.newPeople.foundersGone
                    + " colonyName=[" + sim.newPeople.colonyName + "]"
                    + " comingOfAge=" + sim.newPeople.comingOfAgeEvents
                    + " reflections=" + sim.newPeople.reflectionEvents
                    + " sleepViolations=" + sim.sleepViolations);
            // The group must never invent a founder death or a name.
            check(sim.newPeople.foundersAlive == countLivingFounders(sim),
                    "seed " + seed + ": tracked foundersAlive disagrees with the people list");
            if (!sim.newPeople.foundersGone) {
                check(sim.newPeople.colonyName.isEmpty(),
                        "seed " + seed + ": a colony name exists while founders still live");
            }
        }
        System.out.println("  founders alive after 365d (3 seeds): " + foundersAliveTotal);
        check(foundersAliveTotal > 0, "every founder died within a year on all 3 seeds (unexpected)");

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
                    + " foundersAlive=" + sim.newPeople.foundersAlive
                    + " comingOfAge=" + sim.newPeople.comingOfAgeEvents);
        }
        double m30 = alive30 / 10.0, m60 = alive60 / 10.0, m365 = alive365 / 10.0;
        System.out.println("  30d mean=" + String.format("%.2f", m30)
                + " 60d mean=" + String.format("%.2f", m60)
                + " 365d founders mean=" + String.format("%.2f", m365)
                + " wipes=" + wipes + " (flag-off same seeds: 9.50 / 9.40 / 5.50 founders, 0 wipes;"
                + " v1.8.13 floor is 5.00)");
        check(m365 >= 5 && m365 <= 8, "365d founders mean stays in the v1.6 band (5-8), got " + m365);
        check(wipes <= 1, "no more than 1 wipe in 10 seeds, got " + wipes);
    }

    private static int countLivingFounders(Sim sim) {
        int n = 0;
        for (Person p : sim.people) if (Myth.isFounder(p) && p.alive) n++;
        return n;
    }

    // ------------------------------------------------------------ persistence

    private static void saveLoadAndDeterminism() {
        System.out.println("=== Save/load + determinism ===");
        Sim sim = fresh(20261127L);
        addIslandBorn(sim, 10, "Wren", 18, true, 2);
        killFoundersExcept(sim, 0);
        sim.newPeople.tickDaily(sim);
        sim.advance(30 * Sim.DAY_MINUTES);
        String json = sim.toJson();
        Sim reloaded = Sim.fromJson(json);
        check(reloaded.newPeople.lastFounderId == sim.newPeople.lastFounderId, "last founder survives save/load");
        check(reloaded.newPeople.lastFounderEvents == sim.newPeople.lastFounderEvents, "last-founder events survive save/load");
        check(reloaded.newPeople.comingOfAgeIds.equals(sim.newPeople.comingOfAgeIds), "coming-of-age records survive save/load");
        check(reloaded.newPeople.colonyName.equals(sim.newPeople.colonyName), "colony name survives save/load");
        String before = reloaded.toJson();
        reloaded.advance(Sim.DAY_MINUTES);
        Sim sim2 = fresh(20261127L);
        addIslandBorn(sim2, 10, "Wren", 18, true, 2);
        killFoundersExcept(sim2, 0);
        sim2.newPeople.tickDaily(sim2);
        sim2.advance(30 * Sim.DAY_MINUTES);
        sim2.advance(Sim.DAY_MINUTES);
        check(reloaded.toJson().equals(sim2.toJson()), "save/load keeps the world identical a day on");
        // A v1.8.13 save (no newPeople key, no newPeopleRngState) loads
        // with tolerant defaults and advances.
        Map<String, Object> old = Json.parseObject(json);
        old.remove("newPeople");
        old.remove("newPeopleRngState");
        Sim oldLoaded = Sim.fromJsonMap(old);
        check(oldLoaded.newPeople.foundersAlive == 10 && !oldLoaded.newPeople.foundersGone
                        && oldLoaded.newPeople.colonyName.isEmpty(),
                "a v1.8.13 save loads with the group unstarted");
        oldLoaded.advance(Sim.DAY_MINUTES);
        System.out.println("  migration + determinism OK");
        // Determinism: two fresh sims, same seed, same JSON at 30d.
        Sim a = fresh(99L);
        Sim b = fresh(99L);
        a.advance(30 * Sim.DAY_MINUTES);
        b.advance(30 * Sim.DAY_MINUTES);
        check(a.toJson().equals(b.toJson()), "same seed gives byte-identical JSON at 30d");
        System.out.println("  determinism OK");
        // Determinism through the staged path too: two staged sims agree.
        Sim c = fresh(20261127L);
        Sim d = fresh(20261127L);
        for (Sim s : new Sim[]{c, d}) {
            addIslandBorn(s, 10, "Wren", 18, true, 2);
            killFoundersExcept(s);
            s.newPeople.tickDaily(s);
            s.advance(5 * Sim.DAY_MINUTES);
        }
        check(c.toJson().equals(d.toJson()), "same seed gives byte-identical JSON through the staged founders-gone path");
        System.out.println("  staged-path determinism OK");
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

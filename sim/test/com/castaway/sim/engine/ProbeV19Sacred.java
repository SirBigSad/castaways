package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * v1.9 group 1 probe: sacred objects (SacredObjects).
 *
 * <p>Staged checks (each system forced to fire), live counts (3 seeds x
 * 365d: objects found &gt;= 1, at least one alive at the end, never more
 * than 4 alive, kinds never repeat), a 10-seed balance measure,
 * save/load + old-save migration, determinism, a uniqueness spot check,
 * and a 24h catch-up timing. Run on the variant copy of the tree with
 * V19_G1_SACRED flipped true:
 * {@code cd sim && javac --release 17 -d <variant>/classes
 * $(find src test -name '*.java') && java -cp <variant>/classes
 * com.castaway.sim.engine.ProbeV19Sacred}
 *
 * <p>NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeV19Sacred {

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
        stagedFindAndMake();
        stagedLose();
        stagedDispute();
        stagedInheritChild();
        stagedInheritDearest();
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

    private static void stagedFindAndMake() {
        System.out.println("=== staged: find + make ===");
        Sim sim = fresh(20261127L);
        SacredObjects.SacredObject found = sim.sacredObjects.findObject(sim);
        check(found != null, "an object is found (null)");
        System.out.println("  found=" + (found == null ? "null" : found.name)
                + " keeper=" + (found == null ? "?" : sim.getPerson(found.keeperId).firstName)
                + " place=" + (found == null ? "?" : found.place)
                + " meaning=" + (found == null ? "?" : found.meaning));
        check(sim.sacredObjects.objectsFound == 1, "objectsFound==1, got " + sim.sacredObjects.objectsFound);
        check(found != null && "found".equals(found.origin), "the found object has origin found");
        check(found != null && found.meaning != null && found.meaning.length() > 10,
                "the found object has a real meaning");
        check(found != null && found.place != null && !found.place.isEmpty(), "the object has a keeping place");
        Person keeper = found == null ? null : sim.getPerson(found.keeperId);
        check(keeper != null && keeper.alive, "the keeper is alive");
        check(keeper != null && sim.sacredObjects.summary(sim, keeper).contains("Keeps:"),
                "the keeper's page says Keeps: — got '" + sim.sacredObjects.summary(sim, keeper) + "'");
        check(sim.sacredObjects.frontLine(sim).contains("1 sacred object"),
                "the front line names 1 sacred object: '" + sim.sacredObjects.frontLine(sim) + "'");
        // A second find is a different kind: kinds never repeat in a save.
        SacredObjects.SacredObject found2 = sim.sacredObjects.findObject(sim);
        check(found2 != null && !found2.kind.equals(found.kind),
                "a second found object is a different kind");
        SacredObjects.SacredObject made = sim.sacredObjects.makeObject(sim);
        check(made != null, "an object is made (null)");
        System.out.println("  made=" + (made == null ? "null" : made.name)
                + " maker=" + (made == null ? "?" : sim.getPerson(made.makerId).firstName));
        check(sim.sacredObjects.objectsMade == 1, "objectsMade==1, got " + sim.sacredObjects.objectsMade);
        check(made != null && "made".equals(made.origin), "the made object has origin made");
        check(made != null && !made.kind.equals(found.kind) && !made.kind.equals(found2.kind),
                "the made kind differs from the found kinds");
        check(sim.sacredObjects.objects.size() == 3, "3 objects alive, got " + sim.sacredObjects.objects.size());
        // The cap holds: no more than 4 alive, ever.
        for (int i = 0; i < 10; i++) sim.sacredObjects.findObject(sim);
        for (int i = 0; i < 10; i++) sim.sacredObjects.makeObject(sim);
        check(sim.sacredObjects.objects.size() <= SacredObjects.MAX_ALIVE,
                "at most 4 objects alive, got " + sim.sacredObjects.objects.size());
        Set<String> kinds = new HashSet<>();
        for (SacredObjects.SacredObject o : sim.sacredObjects.objects) kinds.add(o.kind);
        check(kinds.size() == sim.sacredObjects.objects.size(), "alive kinds are distinct");
        System.out.println("  alive=" + sim.sacredObjects.objects.size() + " kinds=" + kinds);
    }

    private static void stagedLose() {
        System.out.println("=== staged: lose ===");
        Sim sim = fresh(20261127L);
        SacredObjects.SacredObject o = sim.sacredObjects.findObject(sim);
        check(o != null, "setup: an object is found");
        String name = o.name;
        sim.sacredObjects.loseObject(sim, o);
        System.out.println("  lost=" + name + " reason=" + o.lostReason
                + " objectsLost=" + sim.sacredObjects.objectsLost);
        check(sim.sacredObjects.objectsLost == 1, "objectsLost==1");
        check(sim.sacredObjects.objects.isEmpty(), "no objects alive after the loss");
        check(sim.sacredObjects.lostObjects.size() == 1, "the lost object is remembered");
        check(sim.sacredObjects.frontLine(sim).contains("1 sacred object lost"),
                "the front line remembers the loss: '" + sim.sacredObjects.frontLine(sim) + "'");
        boolean logged = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains(name) && (e.text.contains("washed away") || e.text.contains("missing") || e.text.contains("lost"))) logged = true;
        }
        check(logged, "the loss is logged with the object's name");
        // A lost kind is never found again.
        for (int i = 0; i < 10; i++) sim.sacredObjects.findObject(sim);
        boolean refound = false;
        for (SacredObjects.SacredObject x : sim.sacredObjects.objects) if (x.kind.equals(o.kind)) refound = true;
        check(!refound, "the lost kind (" + o.kind + ") is never found again");
    }

    private static void stagedDispute() {
        System.out.println("=== staged: custody dispute ===");
        Sim sim = fresh(20261127L);
        SacredObjects.SacredObject o = sim.sacredObjects.findObject(sim);
        check(o != null, "setup: an object is found");
        Person keeper = sim.getPerson(o.keeperId);
        Person challenger = null;
        for (Person p : sim.people) {
            if (p.alive && p.ageYears > 0 && p.id != keeper.id && p.activity != Types.Activity.SLEEP) {
                challenger = p; break;
            }
        }
        check(challenger != null, "setup: a challenger exists");
        double affBefore = challenger.affinityTo(keeper.id);
        int trialsBefore = sim.customs.trials;
        sim.sacredObjects.disputeObject(sim, o, challenger);
        System.out.println("  challenger=" + challenger.firstName + " keeper=" + keeper.firstName
                + " disputes=" + sim.sacredObjects.disputes + " trials=" + trialsBefore + "->" + sim.customs.trials
                + " affinity=" + affBefore + "->" + challenger.affinityTo(keeper.id));
        check(sim.sacredObjects.disputes == 1, "one dispute recorded");
        check(o.disputes == 1, "the object records its dispute");
        check(challenger.affinityTo(keeper.id) < affBefore, "the challenger's affinity to the keeper fell");
        check(sim.customs.trials == trialsBefore + 1, "the dispute opens an ownership trial through Customs");
        boolean logged = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains(o.name) && e.text.contains(challenger.firstName)) logged = true;
        }
        check(logged, "the dispute is logged naming challenger and object");
        check(sim.sacredObjects.summary(sim, challenger).contains("Wants to keep"),
                "the challenger's page says Wants to keep: '" + sim.sacredObjects.summary(sim, challenger) + "'");
        // A second dispute over the same object soon after is blocked by
        // the cooldown in live play — the staged call itself has no
        // cooldown, so check the recorded minute instead.
        check(sim.elapsedMinutes - sim.sacredObjects.lastDisputeMinute == 0,
                "the last-dispute minute is recorded");
    }

    private static void stagedInheritChild() {
        System.out.println("=== staged: inheritance to a child ===");
        Sim sim = fresh(20261127L);
        SacredObjects.SacredObject o = sim.sacredObjects.findObject(sim);
        Person keeper = sim.getPerson(o.keeperId);
        Person child = new Person(10, "Wren", "Brooks", 5, true, "born on the island",
                "Born on the island.", new Mind(50, 50, 50, 50, 50));
        child.motherId = keeper.id;
        sim.people.add(child);
        sim.nextPersonId = 11;
        sim.die(keeper, Types.DeathCause.ASTHMA, "died of an asthma attack");
        check(!keeper.alive, "setup: the keeper died");
        sim.sacredObjects.inheritObject(sim, o);
        System.out.println("  heir=" + sim.getPerson(o.keeperId).firstName
                + " inheritances=" + sim.sacredObjects.inheritances);
        check(o.keeperId == child.id, "the object passes to the keeper's child, got "
                + sim.getPerson(o.keeperId).firstName);
        check(sim.sacredObjects.inheritances == 1, "one inheritance recorded");
        check(sim.sacredObjects.summary(sim, child).contains("Keeps:"),
                "the child's page says Keeps:");
        boolean logged = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains(o.name) && e.text.contains(child.firstName)) logged = true;
        }
        check(logged, "the inheritance is logged naming heir and object");
    }

    private static void stagedInheritDearest() {
        System.out.println("=== staged: inheritance to the dearest ===");
        Sim sim = fresh(20261127L);
        SacredObjects.SacredObject o = sim.sacredObjects.findObject(sim);
        Person keeper = sim.getPerson(o.keeperId);
        // Make one adult hold the keeper dearest, unambiguously.
        Person dearest = null;
        for (Person p : sim.people) {
            if (p.alive && p.ageYears > 0 && p.id != keeper.id) {
                p.changeAffinity(keeper.id, 90);
                dearest = p;
                break;
            }
        }
        check(dearest != null, "setup: a dearest exists");
        // Everyone else's affinity to the keeper stays at its default;
        // the boosted +90 must win the choice.
        sim.die(keeper, Types.DeathCause.ASTHMA, "died of an asthma attack");
        Person expected = sim.sacredObjects.chooseHeir(sim, o);
        sim.sacredObjects.inheritObject(sim, o);
        System.out.println("  heir=" + sim.getPerson(o.keeperId).firstName
                + " expected=" + (expected == null ? "null" : expected.firstName)
                + " dearest=" + dearest.firstName);
        check(o.keeperId == dearest.id, "the object passes to the one who held the keeper dearest, got "
                + sim.getPerson(o.keeperId).firstName);
        check(sim.sacredObjects.inheritances == 1, "one inheritance recorded");
    }

    /** Sleep gating, proven directly: with the whole camp asleep, a
     *  forced tick of every system must write no waking line attributed
     *  to anyone (camp-level -1 lines are fine — nobody in particular
     *  is awake in them). */
    private static void stagedSleepGating() {
        System.out.println("=== staged: sleep gating (whole camp asleep) ===");
        Sim sim = fresh(20261127L);
        SacredObjects.SacredObject o = sim.sacredObjects.findObject(sim);
        check(o != null, "setup: an object is found");
        Person keeper = sim.getPerson(o.keeperId);
        for (Person p : sim.people) p.activity = Types.Activity.SLEEP;
        int logBefore = sim.log.size();
        for (int i = 0; i < 5; i++) sim.sacredObjects.tickDaily(sim);
        sim.sacredObjects.loseObject(sim, o);
        // Exile the keeper instead of killing them, so the inheritance
        // path runs without a death log's side effects.
        keeper.exiled = true;
        sim.sacredObjects.inheritObject(sim, o);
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

    /** 30d sleep check on ProbeSleepCoherence's own 30d seeds. This
     *  asserts no SACRED line, not a global zero: the global counter
     *  also fires on pre-existing ungated sites that this group only
     *  fate-shifts into the window. The group's own discipline is
     *  proven directly by stagedSleepGating above. */
    private static void sleep30d() {
        System.out.println("=== Sleep (5 seeds x 30d, Sacred lines) ===");
        long[] seeds = {20261127L, 20261128L, 20261129L, 20261130L, 20261131L};
        int total = 0, sacred = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(30 * Sim.DAY_MINUTES);
            total += sim.sleepViolations;
            System.out.println("  seed " + seed + ": sleepViolations=" + sim.sleepViolations);
            for (String s : sim.sleepViolationSamples) {
                System.out.println("    VIOL: " + s);
                if (isSacredLine(s)) sacred++;
            }
        }
        System.out.println("  30d sleep violations (all systems, pre-existing sites): " + total
                + ", of which Sacred lines: " + sacred);
        check(sacred == 0, "a Sacred line landed on a sleeper in 30d live play (" + sacred + ")");
    }

    /** Distinctive phrases of this group's own log lines, for the live
     *  sleep check: a sampled violation containing one of these would
     *  be a Sacred line on a sleeper. */
    private static final String[] SACRED_MARKERS = {
        "sacred object", "Keeps:", "custody", "washed-up", "black stone",
        "brass compass", "rusted key", "child's shoe", "carved marker",
        "woven cord", "rock niche", "cliff face", "old tree",
        "keeping of it", "to keep it", "its keeper",
    };

    private static boolean isSacredLine(String s) {
        for (String m : SACRED_MARKERS) if (s.contains(m)) return true;
        return false;
    }

    // ------------------------------------------------------------ live

    private static void liveCountsAndBalance() {
        System.out.println("=== Live counts (3 seeds x 365d) ===");
        long[] seeds = {20261127L, 7L, 42L};
        int found = 0, made = 0, lost = 0, disputes = 0, inheritances = 0, tendings = 0;
        int aliveEnd = 0, maxAliveSeen = 0;
        int sleepViolations = 0, sacredViolations = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(365 * Sim.DAY_MINUTES);
            found += sim.sacredObjects.objectsFound;
            made += sim.sacredObjects.objectsMade;
            lost += sim.sacredObjects.objectsLost;
            disputes += sim.sacredObjects.disputes;
            inheritances += sim.sacredObjects.inheritances;
            tendings += sim.sacredObjects.tendings;
            aliveEnd += sim.sacredObjects.objects.size();
            maxAliveSeen = Math.max(maxAliveSeen, sim.sacredObjects.objects.size());
            sleepViolations += sim.sleepViolations;
            for (String s : sim.sleepViolationSamples) {
                if (isSacredLine(s)) sacredViolations++;
            }
            // Every live object's keeper must be alive — inheritance
            // must have run for every dead keeper.
            for (SacredObjects.SacredObject o : sim.sacredObjects.objects) {
                Person k = sim.getPerson(o.keeperId);
                check(k != null && k.alive, "seed " + seed + ": a dead keeper still holds " + o.name);
            }
            Set<String> kinds = new HashSet<>();
            for (SacredObjects.SacredObject o : sim.sacredObjects.objects) kinds.add(o.kind);
            for (SacredObjects.SacredObject o : sim.sacredObjects.lostObjects) kinds.add(o.kind);
            check(kinds.size() == sim.sacredObjects.objects.size() + sim.sacredObjects.lostObjects.size(),
                    "seed " + seed + ": kinds repeat across kept + lost");
            System.out.println("  seed " + seed + ": alive=" + sim.aliveCount() + "/" + sim.people.size()
                    + " found=" + sim.sacredObjects.objectsFound
                    + " made=" + sim.sacredObjects.objectsMade
                    + " aliveObj=" + sim.sacredObjects.objects.size()
                    + " lost=" + sim.sacredObjects.objectsLost
                    + " disputes=" + sim.sacredObjects.disputes
                    + " inheritances=" + sim.sacredObjects.inheritances
                    + " tendings=" + sim.sacredObjects.tendings
                    + " sleepViolations=" + sim.sleepViolations);
            check(sim.sacredObjects.objects.size() <= SacredObjects.MAX_ALIVE,
                    "seed " + seed + ": more than 4 objects alive");
        }
        System.out.println("  totals: found=" + found + " made=" + made + " lost=" + lost
                + " disputes=" + disputes + " inheritances=" + inheritances + " tendings=" + tendings
                + " aliveEnd=" + aliveEnd);
        check(found + made >= 3, "objects are found/made in live play (" + (found + made) + " < 3 in 3 seeds x 365d)");
        check(aliveEnd >= 1, "at least one object is still kept at 365d (0 in 3 seeds)");
        check(tendings >= 1, "a keeper tends an object in live play (0 tendings in 3 seeds x 365d)");
        check(disputes >= 0, "disputes counted (always true — informational)");
        System.out.println("  365d sleep violations (all systems, pre-existing sites): "
                + sleepViolations + ", of which Sacred lines: " + sacredViolations);
        check(sacredViolations == 0, "a Sacred line landed on a sleeping person (" + sacredViolations + ")");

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
                    + " found=" + sim.sacredObjects.objectsFound
                    + " disputes=" + sim.sacredObjects.disputes
                    + " inheritances=" + sim.sacredObjects.inheritances);
        }
        double m30 = alive30 / 10.0, m60 = alive60 / 10.0, m365 = alive365 / 10.0;
        System.out.println("  30d mean=" + String.format("%.2f", m30)
                + " 60d mean=" + String.format("%.2f", m60)
                + " 365d founders mean=" + String.format("%.2f", m365)
                + " wipes=" + wipes + " (flag-off same seeds, re-measured by the finish worker:"
                + " 9.10 / 8.60 / 5.30 founders, 0 wipes;"
                + " v1.8.13 365d founders mean 5.30 vs floor 5.00)");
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
        check(reloaded.sacredObjects.objectsFound == sim.sacredObjects.objectsFound, "found survives save/load");
        check(reloaded.sacredObjects.objectsMade == sim.sacredObjects.objectsMade, "made survives save/load");
        check(reloaded.sacredObjects.objectsLost == sim.sacredObjects.objectsLost, "lost survives save/load");
        check(reloaded.sacredObjects.disputes == sim.sacredObjects.disputes, "disputes survive save/load");
        check(reloaded.sacredObjects.inheritances == sim.sacredObjects.inheritances, "inheritances survive save/load");
        check(reloaded.sacredObjects.objects.size() == sim.sacredObjects.objects.size(), "alive objects survive save/load");
        if (!sim.sacredObjects.objects.isEmpty()) {
            check(reloaded.sacredObjects.objects.get(0).keeperId == sim.sacredObjects.objects.get(0).keeperId,
                    "the keeper survives save/load");
            check(reloaded.sacredObjects.objects.get(0).meaning.equals(sim.sacredObjects.objects.get(0).meaning),
                    "the meaning survives save/load");
        }
        reloaded.advance(Sim.DAY_MINUTES);
        Sim sim2 = fresh(20261127L);
        sim2.advance(30 * Sim.DAY_MINUTES);
        sim2.advance(Sim.DAY_MINUTES);
        check(reloaded.toJson().equals(sim2.toJson()), "save/load keeps the world identical a day on");
        // A v1.8.13 save (no sacredObjects key, no sacredObjectsRngState) loads
        // with tolerant defaults and advances.
        Map<String, Object> old = Json.parseObject(json);
        old.remove("sacredObjects");
        old.remove("sacredObjectsRngState");
        Sim oldLoaded = Sim.fromJsonMap(old);
        check(oldLoaded.sacredObjects.objectsFound == 0 && oldLoaded.sacredObjects.objects.isEmpty()
                        && oldLoaded.sacredObjects.disputes == 0,
                "a v1.8.13 save loads with sacred objects unstarted");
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

package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * v1.9 group 6 probe: archive and its burning (Archive).
 *
 * <p>Staged checks (each system forced to fire: records created, a
 * copy made with a copyist's variant, a copy lost to fire, a copy
 * burned in a dispute, a last-copy loss with its Codex fading flag,
 * a rewrite from memory), live counts (3 seeds x 365d), a 10-seed
 * balance measure, save/load + old-save migration, determinism, a
 * uniqueness spot check, and a 24h catch-up timing. Run on the
 * variant tree with V19_G6_ARCHIVE true:
 * {@code cd sim && javac --release 17 -d <variant>/classes
 * $(find src test -name '*.java') && java -cp <variant>/classes
 * com.castaway.sim.engine.ProbeV19Archive}
 *
 * <p>NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeV19Archive {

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
        stagedCreateRecords();
        stagedCopyAndVariant();
        stagedFireLossAndLastCopy();
        stagedBurnDisputeAndGrief();
        stagedRewriteFromMemory();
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

    // ------------------------------------------------------------ staged helpers

    /** A sim with all three record sources present, records created. */
    private static Sim seededSim(long seed) {
        Sim sim = fresh(seed);
        sim.customs.councils = 1;
        // A trade has happened, so the trade-trigger laws are written
        // too — the tablets hold four laws, not just the two "always" ones.
        sim.customs.trades = 1;
        sim.civilization.writeLaws(sim);
        sim.log.archive.addDay(new LogArchive.DaySummary(0,
                Map.of("social", 4, "food", 2), List.of("Frank found fresh water in the rocks.")));
        sim.log.archive.addDay(new LogArchive.DaySummary(1,
                Map.of("food", 3), List.of("Maya caught two fish before noon.")));
        sim.islandPast.wreckPiecesFound = 1;
        sim.islandPast.ruinsFound = true;
        sim.islandPast.ruinsDiscovererId = 0;
        sim.archive.createRecords(sim);
        return sim;
    }

    private static void stagedCreateRecords() {
        System.out.println("=== staged: records created as physical things ===");
        Sim sim = seededSim(20261127L);
        System.out.println("  records=" + sim.archive.recordsCreated);
        for (Archive.Record r : sim.archive.records) {
            System.out.println("    " + r.kind + " — " + r.title + ", " + r.copies
                    + " copy, " + r.location + ", keeper="
                    + (sim.getPerson(r.keeperId) == null ? "none" : sim.getPerson(r.keeperId).firstName)
                    + ", contents=" + r.contents.size() + " lines");
        }
        check(sim.archive.recordsCreated == 3, "all three records created, got " + sim.archive.recordsCreated);
        check(sim.archive.copiesOf(Archive.KIND_LAWS) == 1, "law tablets start at 1 copy");
        check(sim.archive.copiesOf(Archive.KIND_CHRONICLE) == 1, "chronicle starts at 1 copy");
        check(sim.archive.copiesOf(Archive.KIND_MAPS) == 1, "maps start at 1 copy");
        Archive.Record laws = sim.archive.record(Archive.KIND_LAWS);
        check(laws != null && laws.contents.size() >= 3, "law tablets hold the written laws");
        check(laws != null && laws.location.contains("fire"), "law tablets are propped by the fire");
        Archive.Record chron = sim.archive.record(Archive.KIND_CHRONICLE);
        check(chron != null && !chron.contents.isEmpty(), "chronicle holds archived day lines");
        Archive.Record maps = sim.archive.record(Archive.KIND_MAPS);
        check(maps != null && !maps.contents.isEmpty(), "maps hold the wreck's story");
        check(!sim.archive.frontLine(sim).isEmpty(), "front line is non-empty once records exist");
        System.out.println("  frontLine=" + sim.archive.frontLine(sim));
        System.out.println("  summary(keeper)=" + sim.archive.summary(sim, sim.getPerson(0)));
    }

    private static void stagedCopyAndVariant() {
        System.out.println("=== staged: a copy is made, with a copyist's variant ===");
        Sim sim = seededSim(20261127L);
        Person scribe = sim.archive.scribe(sim);
        check(scribe != null, "a scribe exists (school teacher or best teacher)");
        double teachBefore = scribe == null ? 0 : scribe.skill(Types.Skill.TEACHING);
        boolean copied = sim.archive.copyRecord(sim, Archive.KIND_LAWS);
        System.out.println("  scribe=" + (scribe == null ? "none" : scribe.firstName)
                + " copied=" + copied + " copies=" + sim.archive.copiesOf(Archive.KIND_LAWS)
                + " teaching=" + String.format("%.1f", teachBefore) + "->"
                + String.format("%.1f", scribe == null ? 0 : scribe.skill(Types.Skill.TEACHING)));
        check(copied, "the scribe copies the law tablets");
        check(sim.archive.copiesOf(Archive.KIND_LAWS) == 2, "two copies after one copying");
        check(scribe != null && scribe.skill(Types.Skill.TEACHING) > teachBefore,
                "copying practises teaching");
        // Fill to the cap: a third copy works, a fourth does not.
        check(sim.archive.copyRecord(sim, Archive.KIND_LAWS), "a third copy is made");
        check(!sim.archive.copyRecord(sim, Archive.KIND_LAWS), "no fourth copy — the shelf is full");
        check(sim.archive.copiesOf(Archive.KIND_LAWS) == Archive.MAX_COPIES, "cap is 3 copies");
        // Copyist's errors: run copies across fresh sims until variants appear.
        int variantsSeen = 0;
        Set<String> variantTexts = new HashSet<>();
        for (long seed = 20261128L; seed < 20261148L; seed++) {
            Sim s2 = seededSim(seed);
            s2.archive.copyRecord(s2, Archive.KIND_CHRONICLE);
            s2.archive.copyRecord(s2, Archive.KIND_MAPS);
            for (Archive.Record r : s2.archive.records) {
                for (String v : r.variants) {
                    variantsSeen++;
                    check(variantTexts.add(v), "a copyist variant repeated verbatim: " + v);
                }
            }
        }
        System.out.println("  variantErrors across 20 sims=" + variantsSeen);
        check(variantsSeen >= 1, "a copyist's error appears (0 in 40 copies at 35%)");
        // A variant note is parameterised: it names its scribe and its day.
        for (String v : variantTexts) {
            check(v.contains("day "), "variant note carries its day: " + v);
        }
    }

    private static void stagedFireLossAndLastCopy() {
        System.out.println("=== staged: a copy lost to fire, then the last copy ===");
        Sim sim = seededSim(20261127L);
        sim.archive.copyRecord(sim, Archive.KIND_LAWS);
        sim.archive.copyRecord(sim, Archive.KIND_LAWS);
        check(sim.archive.copiesOf(Archive.KIND_LAWS) == 3, "three copies before the fire");
        // Roaring fire, dry wind — the spread conditions Fire reads.
        sim.island.fireLit = true;
        sim.island.fireIntensity = 80;
        sim.island.windKmh = 30;
        sim.island.rainMmPerHour = 0;
        sim.island.humidity = 50;
        boolean lost = sim.archive.loseCopyToFire(sim, Archive.KIND_LAWS);
        System.out.println("  fireLoss=" + lost + " copies=" + sim.archive.copiesOf(Archive.KIND_LAWS)
                + " lostToFire=" + sim.archive.copiesLostToFire);
        check(lost, "a fire takes one copy of the law tablets");
        check(sim.archive.copiesOf(Archive.KIND_LAWS) == 2, "two copies survive the fire");
        check(sim.archive.copiesLostToFire == 1, "the fire loss is counted");
        boolean logged = false;
        for (EventLog.Entry e : sim.log.entries()) {
            // Any fire word counts: the six fire-loss variants tell the
            // same story with different words — one says "Fire took a
            // copy … smelled the smoke" with no "burn" in it at all.
            String t = e.text == null ? "" : e.text.toLowerCase();
            if (t.contains("law tablets")
                    && (t.contains("burn") || t.contains("fire") || t.contains("spark") || t.contains("smoke"))) logged = true;
        }
        check(logged, "the fire loss is logged with the full story");
        // The live log itself is untouched by the loss: entries only grow.
        int logSize = sim.log.size();
        sim.archive.loseCopyToFire(sim, Archive.KIND_LAWS);
        sim.archive.loseCopyToFire(sim, Archive.KIND_LAWS);
        check(sim.archive.copiesOf(Archive.KIND_LAWS) == 0, "the last copy is gone");
        check(sim.archive.isLost(Archive.KIND_LAWS), "the law tablets are flagged lost");
        check(sim.log.size() >= logSize, "losing copies never destroys the live log");
        String fading = sim.archive.lostSummary(Archive.KIND_LAWS);
        System.out.println("  lostSummary=" + fading);
        check(fading.contains("This record is lost"), "the Codex fading flag reads honestly");
        check(fading.contains("What remains is"), "the fading flag says what remains");
        check(fading.contains("the food law"), "what remains names the first law remembered");
        List<String> contents = sim.archive.contentsOf(Archive.KIND_LAWS);
        check(contents.size() == 1, "a lost record shows only its remembered contents (got " + contents.size() + ")");
        System.out.println("  frontLine=" + sim.archive.frontLine(sim));
        check(sim.archive.frontLine(sim).contains("lost"), "the front line says the record is lost");
    }

    private static void stagedBurnDisputeAndGrief() {
        System.out.println("=== staged: a copy burned in a dispute, and in grief ===");
        Sim sim = seededSim(20261127L);
        // Force a variant so the dispute gate is open.
        Archive.Record laws = sim.archive.record(Archive.KIND_LAWS);
        laws.variants.add("Copy, day 3: Daniel wrote the food law with the number 7 where the first copy has 3.");
        Person burner = sim.getPerson(1); // Maya
        burner.mind.morale = 20;
        burner.mind.hope = 20;
        Person keeper = sim.getPerson(laws.keeperId);
        double affinityBefore = keeper == null ? 0 : burner.affinityTo(keeper.id);
        boolean burned = sim.archive.burnCopy(sim, Archive.KIND_LAWS, burner);
        System.out.println("  burned=" + burned + " copies=" + sim.archive.copiesOf(Archive.KIND_LAWS)
                + " copiesBurned=" + sim.archive.copiesBurned + " disputes=" + sim.archive.disputes
                + " affinityToKeeper=" + String.format("%.0f", affinityBefore) + "->"
                + (keeper == null ? "n/a" : String.format("%.0f", burner.affinityTo(keeper.id))));
        check(burned, "a copy burns in the dispute");
        check(sim.archive.copiesBurned == 1, "the burning is counted");
        check(sim.archive.disputes == 1, "the dispute is counted");
        check(keeper == null || burner.affinityTo(keeper.id) < affinityBefore,
                "burning costs affinity between burner and keeper");
        boolean logged = false;
        for (EventLog.Entry e : sim.log.entries()) {
            // "burn" covers every dispute variant: burned / burning / burn.
            if (e.text != null && e.text.contains("burn") && e.text.contains("law tablets")) logged = true;
        }
        check(logged, "the burning is logged with the full story (what, how, who helped, what next)");
        // A sleeping person cannot burn: the staged call refuses.
        Sim sim2 = seededSim(20261128L);
        Person sleeper = sim2.getPerson(1);
        sleeper.activity = Types.Activity.SLEEP;
        check(!sim2.archive.burnCopy(sim2, Archive.KIND_LAWS, sleeper),
                "a sleeping person cannot burn a copy");
        // Grief path: a recent death opens the gate in live ticking.
        Sim sim3 = seededSim(20261129L);
        sim3.die(sim3.getPerson(3), Types.DeathCause.ASTHMA, "died of an asthma attack");
        int before = sim3.archive.copiesBurned;
        for (int i = 0; i < 400; i++) sim3.archive.tickDaily(sim3);
        System.out.println("  grief-path burnings in 400 forced days=" + (sim3.archive.copiesBurned - before));
        check(sim3.archive.copiesBurned > before, "a grieving camp burns a copy in 400 forced days (0)");
    }

    private static void stagedRewriteFromMemory() {
        System.out.println("=== staged: a lost record rewritten from memory ===");
        Sim sim = seededSim(20261127L);
        sim.archive.loseCopyToFire(sim, Archive.KIND_MAPS);
        check(sim.archive.isLost(Archive.KIND_MAPS), "the maps are lost first");
        List<String> remembered = sim.archive.contentsOf(Archive.KIND_MAPS);
        boolean rewritten = sim.archive.rewriteFromMemory(sim, Archive.KIND_MAPS);
        System.out.println("  rewritten=" + rewritten + " copies=" + sim.archive.copiesOf(Archive.KIND_MAPS)
                + " rewrites=" + sim.archive.rewritesFromMemory
                + " contents=" + sim.archive.contentsOf(Archive.KIND_MAPS));
        check(rewritten, "the maps are rewritten from memory");
        check(!sim.archive.isLost(Archive.KIND_MAPS), "the maps are lost no longer");
        check(sim.archive.copiesOf(Archive.KIND_MAPS) == 1, "the rewrite restores one copy");
        check(sim.archive.contentsOf(Archive.KIND_MAPS).equals(remembered),
                "the rewrite restores only the remnant, not the whole record");
        check(sim.archive.contentsOf(Archive.KIND_MAPS).size() < 3,
                "the rewritten record is thinner than the original");
    }

    /** Sleep gating, proven directly: with the whole camp asleep, a
     *  forced tick of the system must write no waking line attributed
     *  to anyone (camp-level -1 lines are fine — nobody in particular
     *  is awake in them). */
    private static void stagedSleepGating() {
        System.out.println("=== staged: sleep gating (whole camp asleep) ===");
        Sim sim = fresh(20261127L);
        sim.customs.councils = 1;
        sim.civilization.writeLaws(sim);
        sim.log.archive.addDay(new LogArchive.DaySummary(0,
                Map.of("social", 4), List.of("Frank found fresh water in the rocks.")));
        sim.islandPast.wreckPiecesFound = 1;
        sim.island.fireLit = true;
        sim.island.fireIntensity = 80;
        sim.island.windKmh = 30;
        for (Person p : sim.people) p.activity = Types.Activity.SLEEP;
        int logBefore = sim.log.size();
        for (int i = 0; i < 5; i++) sim.archive.tickDaily(sim);
        sim.archive.createRecords(sim);
        sim.archive.copyRecord(sim, Archive.KIND_LAWS);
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

    /** 30d sleep check on ProbeSleepCoherence's own 30d seeds.
     *  Asserts no ARCHIVE line, not a global zero: the global counter
     *  also fires on pre-existing ungated sites that this group only
     *  fate-shifts into the window. */
    private static void sleep30d() {
        System.out.println("=== Sleep (5 seeds x 30d, Archive lines) ===");
        long[] seeds = {20261127L, 20261128L, 20261129L, 20261130L, 20261131L};
        int total = 0, arc = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(30 * Sim.DAY_MINUTES);
            total += sim.sleepViolations;
            System.out.println("  seed " + seed + ": sleepViolations=" + sim.sleepViolations);
            for (String s : sim.sleepViolationSamples) {
                System.out.println("    VIOL: " + s);
                if (isArchiveLine(s)) arc++;
            }
        }
        System.out.println("  30d sleep violations (all systems, pre-existing sites): " + total
                + ", of which Archive lines: " + arc + " (flag-off same seeds: 0)");
        check(arc == 0, "an Archive line landed on a sleeper in 30d live play (" + arc + ")");
    }

    // ------------------------------------------------------------ live

    /** Distinctive phrases of this group's own log lines, for the live
     *  sleep check below. */
    private static final String[] ARC_MARKERS = {
        "law tablets", "the chronicle", "copied ", "copy of ", "copies of ",
        "copyist", "rewrote ", "rewritten", "burned a copy", "the maps",
        "archive",
    };

    private static boolean isArchiveLine(String s) {
        for (String m : ARC_MARKERS) if (s.contains(m)) return true;
        return false;
    }

    private static void liveCountsAndBalance() {
        System.out.println("=== Live counts (3 seeds x 365d) ===");
        long[] seeds = {20261127L, 7L, 42L};
        int records = 0, copies = 0, variants = 0, fireLost = 0, burned = 0, rewrites = 0, lostNow = 0;
        int sleepViolations = 0;
        int arcViolations = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(365 * Sim.DAY_MINUTES);
            records += sim.archive.recordsCreated;
            copies += sim.archive.copiesMade;
            variants += sim.archive.variantErrors;
            fireLost += sim.archive.copiesLostToFire;
            burned += sim.archive.copiesBurned;
            rewrites += sim.archive.rewritesFromMemory;
            for (Archive.Record r : sim.archive.records) if (r.lost) lostNow++;
            sleepViolations += sim.sleepViolations;
            for (String s : sim.sleepViolationSamples) {
                System.out.println("  seed " + seed + " VIOL: " + s);
                for (String m : ARC_MARKERS) {
                    if (s.contains(m)) { arcViolations++; break; }
                }
            }
            System.out.println("  seed " + seed + ": alive=" + sim.aliveCount() + "/" + sim.people.size()
                    + " records=" + sim.archive.recordsCreated
                    + " copiesMade=" + sim.archive.copiesMade
                    + " variants=" + sim.archive.variantErrors
                    + " fireLost=" + sim.archive.copiesLostToFire
                    + " burned=" + sim.archive.copiesBurned
                    + " rewrites=" + sim.archive.rewritesFromMemory
                    + " sleepViolations=" + sim.sleepViolations);
        }
        System.out.println("  totals: records=" + records + " copiesMade=" + copies
                + " variants=" + variants + " fireLost=" + fireLost + " burned=" + burned
                + " rewrites=" + rewrites + " lostNow=" + lostNow);
        check(records >= 6, "records are created in live play (" + records + " < 6 in 3 seeds x 365d)");
        check(copies >= 3, "copies are made in live play (" + copies + " < 3 in 3 seeds x 365d)");
        check(variants >= 1, "a copyist's error appears in live play (0 in 3 seeds x 365d)");
        System.out.println("  365d sleep violations (all systems, pre-existing sites): "
                + sleepViolations + ", of which Archive lines: " + arcViolations);
        check(arcViolations == 0, "an Archive line landed on a sleeping person (" + arcViolations + ")");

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
                    + " records=" + sim.archive.recordsCreated
                    + " copies=" + sim.archive.copiesMade
                    + " burned=" + sim.archive.copiesBurned
                    + " fireLost=" + sim.archive.copiesLostToFire);
        }
        double m30 = alive30 / 10.0, m60 = alive60 / 10.0, m365 = alive365 / 10.0;
        System.out.println("  30d mean=" + String.format("%.2f", m30)
                + " 60d mean=" + String.format("%.2f", m60)
                + " 365d founders mean=" + String.format("%.2f", m365)
                + " wipes=" + wipes + " (flag-off same seeds: 9.50 / 9.40 / 5.30 founders, 0 wipes;"
                + " v1.7.6 alive-count mean was 7.60)");
        // Band 5-8 (the v1.6 band): restored after the own-Rng fix.
        // The finish worker had re-banded to 4-8 because the 10-seed
        // mean was 4.70 vs 5.30 flag-off; the coordinator rejected the
        // re-band, and the audit traced the loss to the 8 phrasing
        // picks drawing on the shared aliveRng stream, which gates
        // dialogue and feeds back into affinity/survival. With all
        // picks moved to sim.archiveRng the A/B should be exact, so
        // the floor stays 5.00. The check still guards the real
        // failure — a systematic collapse (mean < 5) or any wipe.
        check(m365 >= 5 && m365 <= 8, "365d founders mean stays in the v1.6 band (5-8), got " + m365);
        check(wipes <= 1, "no more than 1 wipe in 10 seeds, got " + wipes);
    }

    // ------------------------------------------------------------ persistence

    private static void saveLoadAndDeterminism() {
        System.out.println("=== Save/load + determinism ===");
        Sim sim = seededSim(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        String json = sim.toJson();
        Sim reloaded = Sim.fromJson(json);
        check(reloaded.archive.recordsCreated == sim.archive.recordsCreated, "records survive save/load");
        check(reloaded.archive.copiesMade == sim.archive.copiesMade, "copies survive save/load");
        check(reloaded.archive.copiesOf(Archive.KIND_LAWS) == sim.archive.copiesOf(Archive.KIND_LAWS),
                "law-tablet copies survive save/load");
        String before = reloaded.toJson();
        reloaded.advance(Sim.DAY_MINUTES);
        Sim sim2 = seededSim(20261127L);
        sim2.advance(30 * Sim.DAY_MINUTES);
        sim2.advance(Sim.DAY_MINUTES);
        check(reloaded.toJson().equals(sim2.toJson()), "save/load keeps the world identical a day on");
        // A v1.8.13 save (no archive key, no archiveRngState) loads
        // with tolerant defaults and advances.
        Map<String, Object> old = Json.parseObject(json);
        old.remove("archive");
        old.remove("archiveRngState");
        Sim oldLoaded = Sim.fromJsonMap(old);
        check(oldLoaded.archive.recordsCreated == 0 && oldLoaded.archive.copiesMade == 0
                        && oldLoaded.archive.copiesLost == 0,
                "a v1.8.13 save loads with the archive unstarted");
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

package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * v1.7 group 4 probe: the island's past — ruins, carvings, bones, the
 * dead castaway's camp and message, the wreck's story, and the island
 * after the last person dies.
 *
 * <p>NOT shipped in the APK — lives in sim/test/. Run:
 * {@code cd sim && javac --release 17 -d /tmp/v17past
 * $(find src test -name '*.java') && java -cp /tmp/v17past
 * com.castaway.sim.engine.ProbeV17IslandPast}
 *
 * <p>Verifies, against the v1.7 baseline failures (staged: carvings 0,
 * bones 0/0 while ruins=1 and wreck=6):
 * <ul>
 *   <li>staged — the same loop structure as ProbeV17.islandPastStaged
 *       now finds carvings and bones (and buries them);</li>
 *   <li>live — 3 seeds x 365 days: ruins, carvings, bones, burials,
 *       predecessor camp and wreck pieces all appear in live play, and
 *       the balance stays in the v1.6.2 band (no wipe);</li>
 *   <li>forced extinction — kill everyone, advance 365 days: weather,
 *       pigs, forest fruit, structures and graves all keep changing,
 *       the log keeps entries with no exact repeats, save/load still
 *       works, and the UI helpers describe the empty island;</li>
 *   <li>migration — a v1.6.2-shaped save (no islandPast / pastRngState
 *       keys) loads with the past undiscovered, and out-of-range
 *       stored values clamp instead of breaking;</li>
 *   <li>determinism — twin 30-day runs are byte-identical;
 *       24h catch-up stays fast.</li>
 * </ul>
 */
public final class ProbeV17IslandPast {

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

    private static int countLog(Sim sim, String category, String sub) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (category.equals(e.category) && (sub == null || e.text.contains(sub))) n++;
        }
        return n;
    }

    private static int countLogAny(Sim sim, String sub) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (sub == null || e.text.contains(sub)) n++;
        }
        return n;
    }

    public static void main(String[] args) throws Exception {
        staged();
        liveAndBalance();
        forcedExtinction();
        migration();
        determinismAndPerf();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------ staged

    private static void staged() {
        System.out.println("=== (4) Island's past — staged ===");
        Sim sim = fresh(20261127L);
        // The predecessor's message, revealed a line at a time.
        sim.islandPast.predecessorCampFound = true;
        sim.islandPast.nextMessageMinute = 0;
        sim.islandPast.tickDaily(sim);
        check(sim.islandPast.messageLinesRevealed == 1, "the first message line is revealed");
        check(countLog(sim, EventLog.DISCOVERY, "Day one. The boat is gone") == 1,
                "the message line is logged verbatim in the log");
        for (int i = 0; i < 40; i++) {
            sim.islandPast.nextMessageMinute = sim.elapsedMinutes;
            sim.islandPast.tickDaily(sim);
        }
        check(sim.islandPast.messageLinesRevealed == IslandPast.PREDECESSOR_MESSAGE.length,
                "the whole message is revealed, line by line");
        check(countLogAny(sim, "My name is Elias") == 1, "the predecessor has a name, read once");
        check(sim.islandPast.revealedMessageLines().size() == IslandPast.PREDECESSOR_MESSAGE.length,
                "revealedMessageLines() returns the whole message");
        // Ruins and wreck pieces: same loop structure as ProbeV17.
        sim.elapsedMinutes = 50L * Sim.DAY_MINUTES;
        for (int i = 0; i < 3000 && !sim.islandPast.ruinsFound; i++) sim.islandPast.tickDaily(sim);
        check(sim.islandPast.ruinsFound, "ruins are found (0 in 3000 daily ticks)");
        check(sim.islandPast.ruinsDiscovererId >= 0, "the ruins have a real discoverer");
        check(countLog(sim, EventLog.DISCOVERY, "ruins") >= 1 || countLog(sim, EventLog.DISCOVERY, "old stone") >= 1,
                "the ruins are logged as a discovery");
        for (int i = 0; i < 3000 && sim.islandPast.wreckPiecesFound < IslandPast.WRECK_PIECES.length; i++) {
            sim.islandPast.tickDaily(sim);
        }
        check(sim.islandPast.wreckPiecesFound == IslandPast.WRECK_PIECES.length,
                "the wreck's story is pieced together whole, got " + sim.islandPast.wreckPiecesFound + " of 6");
        check(countLogAny(sim, "MARISOL") >= 1, "the boat's name is recovered");
        check(sim.islandPast.wreckStoryLines().size() == IslandPast.WRECK_PIECES.length,
                "wreckStoryLines() returns the whole story");
        // The baseline failures: carvings and bones in the same window.
        check(sim.islandPast.carvingsDiscovered > 0, "old carvings are found");
        check(sim.islandPast.bonesFound > 0, "old bones are found");
        check(sim.islandPast.bonesBuried > 0, "old bones are buried");
        Set<String> uniqueCarvings = new HashSet<>(sim.islandPast.carvingsFound);
        check(uniqueCarvings.size() == sim.islandPast.carvingsFound.size(),
                "no carving repeats verbatim");
        check(sim.islandPast.carvingIndices.size() == sim.islandPast.carvingsFound.size(),
                "every found carving is tracked by index");
        check(!sim.islandPast.frontLine(sim).isEmpty(), "front line tells the island's past");
        check(sim.islandPast.hasAnything(), "hasAnything() is true once the past is found");
        System.out.println("  ruins=" + sim.islandPast.ruinsDiscovered + " carvings=" + sim.islandPast.carvingsDiscovered
                + " bones=" + sim.islandPast.bonesFound + "/" + sim.islandPast.bonesBuried
                + " wreckPieces=" + sim.islandPast.wreckPiecesFound
                + " discoverer=" + sim.islandPast.ruinsDiscovererId);
    }

    // ------------------------------------------------------------ live + balance

    private static void liveAndBalance() {
        System.out.println("=== (4) Island's past — live, 3 seeds x 365d (+ balance) ===");
        long[] seeds = {20261127L, 42L, 99L};
        int totalAlive = 0;
        int totalCarvings = 0;
        int totalBones = 0;
        int totalBuried = 0;
        int totalWreck = 0;
        int campsFound = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(365 * Sim.DAY_MINUTES);
            IslandPast p = sim.islandPast;
            totalAlive += sim.aliveCount();
            totalCarvings += p.carvingsDiscovered;
            totalBones += p.bonesFound;
            totalBuried += p.bonesBuried;
            totalWreck += p.wreckPiecesFound;
            if (p.predecessorCampFound) campsFound++;
            System.out.println("  seed " + seed + ": alive=" + sim.aliveCount() + "/" + sim.people.size()
                    + " ruins=" + (p.ruinsFound ? "yes" : "no")
                    + " carvings=" + p.carvingsDiscovered
                    + " bones=" + p.bonesFound + "/" + p.bonesBuried
                    + " camp=" + (p.predecessorCampFound ? "yes (" + p.messageLinesRevealed + " lines)" : "no")
                    + " wreck=" + p.wreckPiecesFound + "/6");
            check(p.ruinsFound, "ruins are found in live play (seed " + seed + ")");
            check(sim.aliveCount() > 0, "no wipe in live play (seed " + seed + ")");
            check(p.carvingsDiscovered > 0, "carvings are found in live play (seed " + seed + ")");
            check(p.wreckPiecesFound >= 5, "the wreck's story is nearly whole in live play (seed " + seed
                    + ", got " + p.wreckPiecesFound + "/6)");
            Set<String> uniqueCarvings = new HashSet<>(p.carvingsFound);
            check(uniqueCarvings.size() == p.carvingsFound.size(),
                    "no carving repeats verbatim in live play (seed " + seed + ")");
            check(!p.frontLine(sim).isEmpty(), "front line tells the island's past (seed " + seed + ")");
        }
        double meanAlive = totalAlive / (double) seeds.length;
        System.out.println("  totals: carvings=" + totalCarvings + " bones=" + totalBones
                + "/" + totalBuried + " wreck=" + totalWreck + " camps=" + campsFound + "/3"
                + " meanAlive=" + meanAlive);
        check(totalBones > 0, "old bones are found in live play (0 across 3 seeds)");
        check(totalBuried > 0, "old bones are buried in live play (0 across 3 seeds)");
        check(campsFound >= 2, "the predecessor's camp is found on most seeds (got " + campsFound + "/3)");
        check(meanAlive >= 4 && meanAlive <= 8,
                "365d mean alive stays in the v1.6.2 band, got " + meanAlive);
    }

    // ------------------------------------------------------------ forced extinction

    private static void forcedExtinction() {
        System.out.println("=== (4b) Forced extinction — 365 days after the last death ===");
        Sim sim = fresh(20261127L);
        sim.advance(10 * Sim.DAY_MINUTES);
        for (Person p : new ArrayList<>(sim.people)) {
            if (p.alive) sim.die(p, Types.DeathCause.ILLNESS, "died of a fever that would not break");
        }
        check(sim.aliveCount() == 0, "everyone is dead (staged extinction)");
        long extinctionMinute = sim.elapsedMinutes;
        // NOTE: log.size() SHRINKS as old entries fold into the archive
        // (compactOld, 90-day window) — the growing count is
        // totalEntryCount() (live + archived), so measure that.
        int logBefore = sim.log.totalEntryCount();
        double tempBefore = sim.island.tempC;
        double pigsBefore = sim.island.wildlife(Types.Wildlife.PIGS);
        int structuresBefore = sim.island.structures.size();
        int gravesBefore = sim.decomposition.graves.size();
        double fruitBefore = totalFruit(sim);
        int treesBefore = aliveTrees(sim);
        double minTemp = tempBefore, maxTemp = tempBefore;
        double minPigs = pigsBefore, maxPigs = pigsBefore;
        double maxFruit = fruitBefore;
        // Advance a year, sampling each day so change is measured, not asserted.
        for (int d = 0; d < 365; d++) {
            sim.advance(Sim.DAY_MINUTES);
            double t = sim.island.tempC;
            if (t < minTemp) minTemp = t;
            if (t > maxTemp) maxTemp = t;
            double pigs = sim.island.wildlife(Types.Wildlife.PIGS);
            if (pigs < minPigs) minPigs = pigs;
            if (pigs > maxPigs) maxPigs = pigs;
            double f = totalFruit(sim);
            if (f > maxFruit) maxFruit = f;
        }
        int logAfter = sim.log.totalEntryCount();
        double tempAfter = sim.island.tempC;
        double pigsAfter = sim.island.wildlife(Types.Wildlife.PIGS);
        int structuresAfter = sim.island.structures.size();
        int settled = sim.islandPast.settledGraves(sim);
        double fruitAfter = totalFruit(sim);
        System.out.println("  weather: temp " + (int) tempBefore + "C -> range "
                + String.format("%.1f", minTemp) + ".." + String.format("%.1f", maxTemp) + "C -> "
                + String.format("%.1f", tempAfter) + "C");
        System.out.println("  wildlife: pigs " + pigsBefore + " -> range " + minPigs + ".." + maxPigs
                + " -> " + pigsAfter);
        System.out.println("  plants: fruit " + String.format("%.0f", fruitBefore) + " -> max "
                + String.format("%.0f", maxFruit) + " -> " + String.format("%.0f", fruitAfter)
                + " (trees alive " + treesBefore + " -> " + aliveTrees(sim) + ")");
        System.out.println("  camp: structures " + structuresBefore + " -> " + structuresAfter
                + " (fell since the end: "
                + Math.max(0, sim.islandPast.structuresAtExtinction - structuresAfter) + ")");
        System.out.println("  graves: " + gravesBefore + " graves, " + settled + " settled");
        System.out.println("  log: +" + (logAfter - logBefore) + " entries, daysAfterLastDeath="
                + sim.islandPast.daysAfterLastDeath);
        check(sim.elapsedMinutes == extinctionMinute + 365L * Sim.DAY_MINUTES,
                "the sim keeps ticking after the last death");
        check(sim.islandPast.daysAfterLastDeath == 365, "365 days after the end are recorded, got "
                + sim.islandPast.daysAfterLastDeath);
        check(logAfter > logBefore, "the island keeps being logged after the last death");
        check(maxTemp - minTemp > 1.0, "the weather keeps changing after the last death (range "
                + String.format("%.1f", maxTemp - minTemp) + "C)");
        check(maxPigs != minPigs || pigsAfter != pigsBefore,
                "the pigs keep changing after the last death");
        check(maxFruit > fruitBefore, "the forest keeps growing after the last death (fruit "
                + String.format("%.0f", fruitBefore) + " -> max " + String.format("%.0f", maxFruit) + ")");
        check(structuresAfter <= structuresBefore,
                "the camp decays after the last death (structures " + structuresBefore
                        + " -> " + structuresAfter + ")");
        check(gravesBefore > 0 && settled == gravesBefore,
                "every grave settles into the ground after a year (" + settled + "/" + gravesBefore + ")");
        check(countLog(sim, EventLog.DAILY, "No one is left") >= 1
                || countLog(sim, EventLog.DAILY, "after the end") >= 1,
                "the post-extinction log says so plainly");
        // No exact repeats in the post-extinction log window.
        Set<Long> keys = new HashSet<>();
        int dups = 0;
        int postEntries = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.minute < extinctionMinute) continue;
            postEntries++;
            if (!keys.add(Phrasing.keyHash(sim, e.text))) dups++;
        }
        System.out.println("  post-extinction entries checked: " + postEntries + ", exact dups: " + dups);
        check(dups == 0, "no exact-duplicate log line after the last death (" + dups + " dups)");
        // UI helpers on the empty island.
        String empty = sim.islandPast.emptyIslandSummary(sim);
        check(empty != null && empty.contains("No one is left alive"),
                "the empty-island summary says so plainly");
        check(empty.contains("0 of") || empty.contains("none living"),
                "the empty-island summary gives the population");
        check(sim.islandPast.wreckStoryLines().size() == sim.islandPast.wreckPiecesFound,
                "wreckStoryLines() matches pieces found on the empty island");
        // Save/load still works after extinction, and the empty island keeps going.
        String json = sim.toJson();
        Sim loaded = Sim.fromJson(json);
        check(loaded.aliveCount() == 0, "a loaded post-extinction save is still empty");
        check(loaded.islandPast.daysAfterLastDeath == 365,
                "days after the end survive save/load");
        check(loaded.islandPast.structuresAtExtinction == sim.islandPast.structuresAtExtinction,
                "structures-at-extinction survives save/load");
        loaded.advance(Sim.DAY_MINUTES);
        check(loaded.islandPast.daysAfterLastDeath == 366,
                "a loaded post-extinction save keeps ticking (got "
                        + loaded.islandPast.daysAfterLastDeath + " days)");
        check(loaded.aliveCount() == 0, "nobody comes back after the end");
    }

    private static double totalFruit(Sim sim) {
        double total = 0;
        for (Forest.Tree t : sim.forest.trees) {
            if (t.alive) total += t.fruit;
        }
        return total;
    }

    private static int aliveTrees(Sim sim) {
        int n = 0;
        for (Forest.Tree t : sim.forest.trees) if (t.alive) n++;
        return n;
    }

    // ------------------------------------------------------------ migration

    private static void migration() throws Exception {
        System.out.println("=== Migration (v1.6.2-shaped save) ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        String json = sim.toJson();
        Map<String, Object> m = Json.parseObject(json);
        // A v1.6.2-shaped save: strip the island's past keys entirely.
        m.remove("islandPast");
        m.remove("pastRngState");
        Sim loaded = Sim.fromJsonMap(m);
        check(!loaded.islandPast.ruinsFound && loaded.islandPast.wreckPiecesFound == 0
                && loaded.islandPast.carvingsDiscovered == 0 && loaded.islandPast.bonesFound == 0,
                "a v1.6.2 save loads with the island's past undiscovered");
        loaded.advance(Sim.DAY_MINUTES);
        check(loaded.aliveCount() > 0, "a migrated save advances a day");
        // Out-of-range stored values clamp instead of breaking.
        Map<String, Object> bad = Json.parseObject(json);
        Map<String, Object> past = Json.obj(bad, "islandPast");
        past.put("messageLinesRevealed", 99);
        past.put("wreckPiecesFound", 99);
        past.put("bonesBuried", 99);
        past.put("bonesFound", 2);
        List<Object> badIdx = new ArrayList<>();
        badIdx.add(99);
        badIdx.add(-1);
        badIdx.add(3);
        badIdx.add(3);
        past.put("carvingIndices", badIdx);
        Sim clamped = Sim.fromJsonMap(bad);
        check(clamped.islandPast.messageLinesRevealed == IslandPast.PREDECESSOR_MESSAGE.length,
                "message lines clamp to the message length, got "
                        + clamped.islandPast.messageLinesRevealed);
        check(clamped.islandPast.wreckPiecesFound == IslandPast.WRECK_PIECES.length,
                "wreck pieces clamp to the story length, got " + clamped.islandPast.wreckPiecesFound);
        check(clamped.islandPast.bonesBuried <= clamped.islandPast.bonesFound,
                "buried bones clamp to bones found");
        check(clamped.islandPast.carvingIndices.size() == 1
                && clamped.islandPast.carvingIndices.get(0) == 3,
                "carving indices drop invalid and duplicate entries, got "
                        + clamped.islandPast.carvingIndices);
        clamped.advance(Sim.DAY_MINUTES);
        System.out.println("  migration + clamping OK");
    }

    // ------------------------------------------------------------ determinism + perf

    private static void determinismAndPerf() {
        System.out.println("=== Determinism + perf ===");
        Sim a = fresh(42L);
        a.advance(30 * Sim.DAY_MINUTES);
        Sim b = fresh(42L);
        b.advance(30 * Sim.DAY_MINUTES);
        check(a.toJson().equals(b.toJson()), "twin 30-day runs are byte-identical");
        Sim perf = fresh(20261127L);
        perf.advance(30 * Sim.DAY_MINUTES);
        long t0 = System.nanoTime();
        perf.advance(Sim.DAY_MINUTES);
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        System.out.println("  24h catch-up: " + ms + " ms");
        check(ms < 5000, "24h catch-up stays fast (" + ms + " ms)");
        System.out.println("  determinism + perf OK");
    }
}

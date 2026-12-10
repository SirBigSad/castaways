package com.castaway.sim.engine;

import java.util.List;
import java.util.Map;

/**
 * v1.9.1 warts probe (W3): the Archive chronicle is a living record
 * (Wart A) and its loss/remnant mechanic still holds.
 *
 * <p>Staged checks: the chronicle header grows day by day to
 * "Day 1 to day 366, N entries kept" with N &gt; 141 and growing, the
 * contents stay bounded, a lost chronicle loses its contents and
 * keeps only its remnant, a rewrite restarts the chronicle from
 * today with no backfill, and save/load (including a v1.9.0-shaped
 * save without the new keys) keeps appending without duplicating a
 * day. A live 365-day check proves the same in real play.
 *
 * <p>NOT shipped in the APK — lives in sim/test/. Run on the
 * variant tree:
 * {@code cd sim && javac --release 17 -d <variant>/classes
 * $(find src test -name '*.java') && java -cp <variant>/classes
 * com.castaway.sim.engine.ProbeVLongWarts}
 */
public final class ProbeVLongWarts {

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
        stagedChronicleGrows();
        stagedChronicleLossKeepsRemnant();
        stagedChronicleRewriteRestarts();
        stagedSaveLoadContinues();
        liveChronicle365();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    /** A sim with all three record sources present, records created
     *  (same staging as ProbeV19Archive.seededSim). */
    private static Sim seededSim(long seed) {
        Sim sim = fresh(seed);
        sim.customs.councils = 1;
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

    /** Add three unique everyday entries for a 0-based day, then move
     *  the clock to the start of the next day and let the scribe
     *  append that day's line. Returns the chronicle header after. */
    private static String appendDay(Sim sim, int day) {
        for (int i = 0; i < 3; i++) {
            String cat = i == 0 ? EventLog.FOOD : i == 1 ? EventLog.SOCIAL : EventLog.SKILL;
            sim.log.add((long) day * Sim.DAY_MINUTES + 60 + i,
                    cat, -1, "Warts probe day " + (day + 1) + " entry " + i + ".");
        }
        sim.elapsedMinutes = (long) (day + 1) * Sim.DAY_MINUTES;
        sim.archive.appendChronicle(sim);
        Archive.Record chron = sim.archive.record(Archive.KIND_CHRONICLE);
        return chron == null || chron.contents.isEmpty() ? "" : chron.contents.get(0);
    }

    private static int countLinesStarting(List<String> lines, String prefix) {
        int n = 0;
        for (String l : lines) if (l.startsWith(prefix)) n++;
        return n;
    }

    private static void stagedChronicleGrows() {
        System.out.println("=== staged: chronicle grows day by day ===");
        Sim sim = seededSim(20261127L);
        Archive.Record chron = sim.archive.record(Archive.KIND_CHRONICLE);
        System.out.println("  at creation: header=" + chron.contents.get(0)
                + " lines=" + chron.contents.size());
        check("Day 1 to day 2, 9 entries kept.".equals(chron.contents.get(0)),
                "creation header is the v1.9 snapshot, got: " + chron.contents.get(0));
        String header100 = "";
        for (int day = 2; day <= 365; day++) {
            String h = appendDay(sim, day);
            if (day == 100) header100 = h;
        }
        System.out.println("  day 101: header=" + header100);
        System.out.println("  day 366: header=" + chron.contents.get(0)
                + " lines=" + chron.contents.size());
        check("Day 1 to day 101, 306 entries kept.".equals(header100),
                "header grows honestly by day 101 (9 + 99 days x 3), got: " + header100);
        check("Day 1 to day 366, 1101 entries kept.".equals(chron.contents.get(0)),
                "day-366 header reads Day 1 to day 366 with N > 141, got: " + chron.contents.get(0));
        check(chron.contents.size() == 366,
                "contents stay bounded (header + 365 day-lines), got " + chron.contents.size());
        check(countLinesStarting(chron.contents, "Day 200:") == 1,
                "each day is written exactly once (Day 200 lines: "
                        + countLinesStarting(chron.contents, "Day 200:") + ")");
        check(countLinesStarting(chron.contents, "Day 366:") == 1,
                "the last day has its line");
        String last = chron.contents.get(chron.contents.size() - 1);
        check(last.startsWith("Day 366:"), "the last line is day 366, got: " + last);
        // Five quiet days (no entries at all): the header still
        // advances, the total does not move, and no log line is
        // written by the append itself.
        int logBefore = sim.log.size();
        for (int day = 366; day <= 370; day++) {
            sim.elapsedMinutes = (long) (day + 1) * Sim.DAY_MINUTES;
            sim.archive.appendChronicle(sim);
        }
        System.out.println("  after 5 quiet days: header=" + chron.contents.get(0));
        check("Day 1 to day 371, 1101 entries kept.".equals(chron.contents.get(0)),
                "quiet days advance the header without moving the total, got: "
                        + chron.contents.get(0));
        check(sim.log.size() == logBefore,
                "appending writes no log lines (" + logBefore + " -> " + sim.log.size() + ")");
    }

    private static void stagedChronicleLossKeepsRemnant() {
        System.out.println("=== staged: a lost chronicle keeps only its remnant ===");
        Sim sim = seededSim(20261127L);
        for (int day = 2; day <= 10; day++) appendDay(sim, day);
        Archive.Record chron = sim.archive.record(Archive.KIND_CHRONICLE);
        int linesBefore = chron.contents.size();
        System.out.println("  before loss: header=" + chron.contents.get(0)
                + " lines=" + linesBefore);
        sim.archive.copyRecord(sim, Archive.KIND_CHRONICLE);
        sim.archive.copyRecord(sim, Archive.KIND_CHRONICLE);
        int logBefore = sim.log.size();
        sim.archive.loseCopyToFire(sim, Archive.KIND_CHRONICLE);
        sim.archive.loseCopyToFire(sim, Archive.KIND_CHRONICLE);
        sim.archive.loseCopyToFire(sim, Archive.KIND_CHRONICLE);
        check(sim.archive.isLost(Archive.KIND_CHRONICLE), "the chronicle is lost");
        check(sim.log.size() >= logBefore, "losing copies never destroys the live log");
        List<String> shown = sim.archive.contentsOf(Archive.KIND_CHRONICLE);
        System.out.println("  after loss: shown=" + shown + " remnant=" + chron.remnant);
        check(shown.size() == 1, "a lost chronicle shows only its remembered contents (got "
                + shown.size() + ")");
        check(!chron.remnant.isEmpty(), "the remnant survives the loss");
        check(chron.remnant.contains("remembers"), "the remnant says what the camp remembers");
        String lostSummary = sim.archive.lostSummary(Archive.KIND_CHRONICLE);
        check(lostSummary.contains("This record is lost"), "the fading flag reads honestly");
        // Appending while lost must not resurrect anything.
        sim.elapsedMinutes = 12L * Sim.DAY_MINUTES;
        sim.archive.appendChronicle(sim);
        check(sim.archive.contentsOf(Archive.KIND_CHRONICLE).equals(shown),
                "appending to a lost chronicle changes nothing");
        check(chron.contents.size() == linesBefore,
                "the raw contents are untouched by the loss itself");
    }

    private static void stagedChronicleRewriteRestarts() {
        System.out.println("=== staged: a rewritten chronicle restarts, no backfill ===");
        Sim sim = seededSim(20261127L);
        for (int day = 2; day <= 10; day++) appendDay(sim, day);
        sim.archive.copyRecord(sim, Archive.KIND_CHRONICLE);
        sim.archive.copyRecord(sim, Archive.KIND_CHRONICLE);
        sim.archive.loseCopyToFire(sim, Archive.KIND_CHRONICLE);
        sim.archive.loseCopyToFire(sim, Archive.KIND_CHRONICLE);
        sim.archive.loseCopyToFire(sim, Archive.KIND_CHRONICLE);
        check(sim.archive.isLost(Archive.KIND_CHRONICLE), "the chronicle is lost first");
        List<String> remembered = sim.archive.contentsOf(Archive.KIND_CHRONICLE);
        boolean rewritten = sim.archive.rewriteFromMemory(sim, Archive.KIND_CHRONICLE);
        Archive.Record chron = sim.archive.record(Archive.KIND_CHRONICLE);
        System.out.println("  rewritten=" + rewritten + " contents=" + chron.contents);
        check(rewritten, "the chronicle is rewritten from memory");
        check(chron.contents.equals(remembered),
                "the rewrite restores only the remnant, not the whole record");
        // The next day's line opens a fresh header above the fragment;
        // the forgotten span (days 3..10) is never backfilled. The new
        // day's total counts every everyday entry that day — the three
        // probe lines plus the copying/fire lines the loss itself
        // wrote — so it is computed from the log after the day is
        // appended, not hardcoded.
        String header = appendDay(sim, 11);
        int expected = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.minute >= 11L * Sim.DAY_MINUTES && e.minute < 12L * Sim.DAY_MINUTES
                    && !EventLog.isPermanentCategory(e.category)) expected++;
        }
        System.out.println("  after day 12: header=" + header + " contents=" + chron.contents);
        check(("Day 12 to day 12, " + expected + " entries kept.").equals(header),
                "the rewritten chronicle restarts from today, got: " + header);
        check(chron.contents.size() == 3, "rewritten contents are header + fragment + new line (got "
                + chron.contents.size() + ")");
        check(chron.contents.get(1).equals(remembered.get(0)),
                "the remembered fragment is kept below the fresh header");
        check(countLinesStarting(chron.contents, "Day 5:") == 0,
                "no backfill of the forgotten days (a Day 5 line reappeared)");
        check(countLinesStarting(chron.contents, "Day 12:") == 1,
                "the new day has its line");
    }

    private static void stagedSaveLoadContinues() {
        System.out.println("=== staged: save/load keeps appending without duplicating ===");
        Sim sim = seededSim(20261127L);
        for (int day = 2; day <= 49; day++) appendDay(sim, day);
        String json = sim.toJson();
        Sim reloaded = Sim.fromJson(json);
        Archive.Record chron = reloaded.archive.record(Archive.KIND_CHRONICLE);
        System.out.println("  reloaded: header=" + chron.contents.get(0)
                + " lastDay=" + reloaded.archive.chronicleLastDay
                + " total=" + reloaded.archive.chronicleTotalEntries);
        check(reloaded.archive.chronicleLastDay == 49,
                "the last appended day survives save/load (got "
                        + reloaded.archive.chronicleLastDay + ")");
        check(reloaded.archive.chronicleTotalEntries == 153,
                "the header total survives save/load (got "
                        + reloaded.archive.chronicleTotalEntries + ")");
        // Continue on the reloaded sim (its clock must be moved too).
        for (int day = 50; day <= 59; day++) {
            for (int i = 0; i < 3; i++) {
                reloaded.log.add((long) day * Sim.DAY_MINUTES + 60 + i,
                        EventLog.FOOD, -1, "Warts probe day " + (day + 1) + " entry " + i + ".");
            }
            reloaded.elapsedMinutes = (long) (day + 1) * Sim.DAY_MINUTES;
            reloaded.archive.appendChronicle(reloaded);
        }
        System.out.println("  after reload + 10 days: header=" + chron.contents.get(0));
        check("Day 1 to day 60, 183 entries kept.".equals(chron.contents.get(0)),
                "appending continues after load, got: " + chron.contents.get(0));
        check(countLinesStarting(chron.contents, "Day 30:") == 1,
                "no day is written twice across save/load (Day 30 lines: "
                        + countLinesStarting(chron.contents, "Day 30:") + ")");
        // A v1.9.0-shaped save (new keys stripped) loads with tolerant
        // defaults and seeds from its header on the first tick.
        Map<String, Object> old = Json.parseObject(json);
        @SuppressWarnings("unchecked")
        Map<String, Object> oldArchive = (Map<String, Object>) old.get("archive");
        oldArchive.remove("chronicleFirstDay");
        oldArchive.remove("chronicleLastDay");
        oldArchive.remove("chronicleTotalEntries");
        oldArchive.remove("chronicleHeaderLive");
        Sim legacy = Sim.fromJsonMap(old);
        Archive.Record legacyChron = legacy.archive.record(Archive.KIND_CHRONICLE);
        check(legacy.archive.chronicleLastDay == -1, "a v1.9.0 save loads unseeded");
        legacy.elapsedMinutes = 50L * Sim.DAY_MINUTES;
        legacy.archive.appendChronicle(legacy);
        System.out.println("  legacy v1.9.0 save after one tick: header=" + legacyChron.contents.get(0));
        check("Day 1 to day 50, 153 entries kept.".equals(legacyChron.contents.get(0)),
                "a legacy chronicle seeds from its header and resumes, got: "
                        + legacyChron.contents.get(0));
    }

    private static void liveChronicle365() {
        System.out.println("=== Live chronicle (3 seeds x 367d) ===");
        long[] seeds = {20261127L, 7L, 42L};
        int survivingWithDay366 = 0;
        int lost = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            // 367 days of advance: the last daytime tick runs during
            // day 366 (0-based) and appends day 365, so the header
            // must read "Day 1 to day 366, ...".
            sim.advance(367 * Sim.DAY_MINUTES);
            Archive.Record chron = sim.archive.record(Archive.KIND_CHRONICLE);
            if (chron == null) {
                System.out.println("  seed " + seed + ": NO chronicle created");
                continue;
            }
            String header = chron.contents.isEmpty() ? "(empty)" : chron.contents.get(0);
            System.out.println("  seed " + seed + ": alive=" + sim.aliveCount()
                    + " lost=" + chron.lost + " header=" + header
                    + " lines=" + chron.contents.size()
                    + " lastDay=" + sim.archive.chronicleLastDay
                    + " total=" + sim.archive.chronicleTotalEntries);
            if (chron.lost) {
                lost++;
                check(sim.archive.contentsOf(Archive.KIND_CHRONICLE).size() == 1,
                        "a lost chronicle in live play shows only its remnant");
                continue;
            }
            check(header.startsWith("Day 1 to day 366, "),
                    "live day-366 header starts Day 1 to day 366, got: " + header);
            check(sim.archive.chronicleTotalEntries > 141,
                    "live header total is past the v1.9.0 snapshot (got "
                            + sim.archive.chronicleTotalEntries + ")");
            check(chron.contents.size() <= 366,
                    "live contents stay bounded (got " + chron.contents.size() + ")");
            if (header.startsWith("Day 1 to day 366, ")) survivingWithDay366++;
        }
        System.out.println("  surviving with a day-366 header: " + survivingWithDay366
                + " of 3 seeds, lost: " + lost);
        check(survivingWithDay366 >= 1,
                "no live seed produced a surviving day-366 chronicle");
    }
}

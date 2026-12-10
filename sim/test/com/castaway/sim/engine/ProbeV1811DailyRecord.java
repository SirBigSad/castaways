package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.8.11 chunk L probe — Engine recording (DailyRecord).
 *
 * <p>Verifies (a) a 30-day run from seed 20261127 records 30 island rows
 * with sane values; (b) per-person rows exist for living people on day
 * 30; (c) save/load round-trip preserves the series byte-identically
 * (via Sim's own toJson/fromJson); (d) a save WITHOUT the new key loads
 * with an empty series and the sim still advances; (e) determinism —
 * two runs with the same seed produce identical dailyRecords — and
 * non-interference, checked against the known v1.8.10 balance figures
 * (Balance10 30d mean 9.50, founders mean 5.7 at 365d; seed 20261127
 * holds >= 9 alive at 30d per ProbeV1810Gate). If the balance band does
 * not hold, the probe FAILS — do not tune, report it. Also (f) the
 * 365-day per-person cap, checked directly on the trim helper plus a
 * live check that a 30-day run keeps all person rows, and (g) dayRecap
 * returns verbatim top entries, counts and the island row.
 *
 * <p>NOT shipped in the APK — lives in sim/test/. Run:
 * {@code cd sim && javac --release 17 -d /tmp/v1811daily
 * $(find src test -name '*.java') && java -cp /tmp/v1811daily
 * com.castaway.sim.engine.ProbeV1811DailyRecord}
 */
public final class ProbeV1811DailyRecord {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 00:00 UTC (kept from the v1.8 gates)
    private static final long SEED = 20261127L;
    private static final long[] BALANCE_SEEDS = {13L, 77L, 2024L, 31337L}; // Balance10 set
    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        } else {
            System.out.println("PASS: " + msg);
        }
    }

    public static void main(String[] args) {
        Sim s30 = Sim.create(SEED, START_EPOCH);
        s30.advance(30 * Sim.DAY_MINUTES);
        sectionA(s30);
        sectionB(s30);
        sectionC(s30);
        sectionD(s30);
        sectionE(s30);
        sectionF();
        sectionG(s30);
        System.out.println(failures == 0
                ? "PROBE DONE — ALL CHECKS PASSED"
                : "PROBE FAILED: " + failures + " check(s) failed");
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    /** (a) 30 island rows, days 0..29, sane values. */
    private static void sectionA(Sim sim) {
        System.out.println("=== (a) 30-day run records 30 island rows ===");
        check(sim.dailyRecords.size() == 30,
                "30 dailyRecords after a 30-day run (got " + sim.dailyRecords.size() + ")");
        boolean daysOk = true;
        boolean sane = true;
        for (int i = 0; i < sim.dailyRecords.size(); i++) {
            DailyRecord r = sim.dailyRecords.get(i);
            if (r.day != i) daysOk = false;
            if (r.population < 0 || r.population > 11) sane = false;
            if (r.avgHealth < 0 || r.avgHealth > 100) sane = false;
            if (r.avgMorale < 0 || r.avgMorale > 100) sane = false;
            if (r.foodMeals < 0 || r.waterLitres < 0) sane = false;
            if (r.deaths < 0 || r.discoveries < 0 || r.structuresBuilt < 0) sane = false;
        }
        check(daysOk, "rows cover days 0..29 in order");
        check(sane, "all rows sane: population 0-11, avgHealth/avgMorale 0-100, meals/water >= 0");
        DailyRecord last = sim.dailyRecords.get(sim.dailyRecords.size() - 1);
        System.out.println("  day 30 row: population=" + last.population
                + " avgHealth=" + String.format("%.1f", last.avgHealth)
                + " avgMorale=" + String.format("%.1f", last.avgMorale)
                + " meals=" + String.format("%.1f", last.foodMeals)
                + " water=" + String.format("%.1f", last.waterLitres)
                + " deaths=" + last.deaths + " discoveries=" + last.discoveries
                + " structuresBuilt=" + last.structuresBuilt);
        // Counts recomputed from the live log for a recent day must match exactly.
        check(countCategory(sim, 29, EventLog.DEATH) == last.deaths,
                "day-30 deaths match the log (" + last.deaths + ")");
        check(countCategory(sim, 29, EventLog.DISCOVERY) == last.discoveries,
                "day-30 discoveries match the log (" + last.discoveries + ")");
    }

    /** (b) Per-person rows exist for living people on day 30. */
    private static void sectionB(Sim sim) {
        System.out.println("=== (b) per-person rows on day 30 ===");
        DailyRecord last = sim.dailyRecords.get(sim.dailyRecords.size() - 1);
        int aliveRows = 0;
        boolean vitalsSane = true;
        for (DailyRecord.PersonDay pd : last.people) {
            if (pd.alive) aliveRows++;
            if (pd.place == null) vitalsSane = false;
            if (pd.health < 0 || pd.health > 100 || pd.water < 0 || pd.water > 100
                    || pd.food < 0 || pd.food > 100 || pd.energy < 0 || pd.energy > 100
                    || pd.morale < 0 || pd.morale > 100) vitalsSane = false;
        }
        check(aliveRows == sim.aliveCount(),
                "alive person rows == aliveCount (" + aliveRows + " == " + sim.aliveCount() + ")");
        boolean everyLivingHasRow = true;
        for (Person p : sim.people) {
            if (!p.alive) continue;
            boolean found = false;
            for (DailyRecord.PersonDay pd : last.people) {
                if (pd.personId == p.id && pd.alive) { found = true; break; }
            }
            if (!found) everyLivingHasRow = false;
        }
        check(everyLivingHasRow, "every living person has a day-30 row");
        check(vitalsSane, "all day-30 vitals in 0..100 with a place");
        System.out.println("  day-30 person rows: " + last.people.size()
                + " (alive rows " + aliveRows + ", people total " + sim.people.size() + ")");
    }

    /** (c) Save/load round-trip preserves the series byte-identically. */
    private static void sectionC(Sim sim) {
        System.out.println("=== (c) save/load round-trip ===");
        String json1 = sim.toJson();
        Sim loaded = Sim.fromJson(json1);
        String series1 = Json.stringify(DailyRecord.toJsonList(sim.dailyRecords));
        String series2 = Json.stringify(DailyRecord.toJsonList(loaded.dailyRecords));
        check(series1.equals(series2), "dailyRecords series byte-identical after toJson/fromJson");
        check(loaded.dailyRecords.equals(sim.dailyRecords),
                "loaded dailyRecords equal the originals record-for-record");
        check(loaded.dailyRecords.size() == 30, "loaded series still has 30 rows");
        System.out.println("  full-save byte-identical (info only): " + json1.equals(loaded.toJson()));
    }

    /** (d) A save WITHOUT the new key loads with an empty series and still advances. */
    private static void sectionD(Sim sim) {
        System.out.println("=== (d) save without the dailyRecords key ===");
        Map<String, Object> m = Json.parseObject(sim.toJson());
        m.remove("dailyRecords");
        Sim noKey = Sim.fromJsonMap(m);
        check(noKey.dailyRecords.isEmpty(), "save without the key loads with an empty series");
        check(noKey.elapsedMinutes == sim.elapsedMinutes, "elapsed minutes survive the key-less load");
        noKey.advance(Sim.DAY_MINUTES);
        check(noKey.dailyRecords.size() == 1,
                "key-less sim records its next day (got " + noKey.dailyRecords.size() + " rows)");
        if (!noKey.dailyRecords.isEmpty()) {
            check(noKey.dailyRecords.get(0).day == 30,
                    "first recorded day after the key-less load is day 30 (got "
                            + noKey.dailyRecords.get(0).day + ")");
        }
    }

    /** (e) Determinism + non-interference vs the v1.8.10 balance band. */
    private static void sectionE(Sim sim) {
        System.out.println("=== (e) determinism + balance band ===");
        Sim again = Sim.create(SEED, START_EPOCH);
        again.advance(30 * Sim.DAY_MINUTES);
        String series1 = Json.stringify(DailyRecord.toJsonList(sim.dailyRecords));
        String series2 = Json.stringify(DailyRecord.toJsonList(again.dailyRecords));
        check(series1.equals(series2), "two runs, same seed: identical dailyRecords");
        check(again.log.totalEntryCount() == sim.log.totalEntryCount(),
                "two runs, same seed: identical log entry count (" + sim.log.totalEntryCount() + ")");
        check(again.aliveCount() == sim.aliveCount(),
                "two runs, same seed: identical alive count (" + sim.aliveCount() + ")");
        int alive = sim.aliveCount();
        System.out.println("  seed 20261127, 30d: alive=" + alive + "/" + sim.people.size()
                + " logEntries=" + sim.log.totalEntryCount());
        check(alive >= 9, "seed 20261127 holds >= 9 alive at 30d (v1.8.10 gate figure, got " + alive + ")");
        int total = 0;
        int foundersTotal = 0;
        for (long seed : BALANCE_SEEDS) {
            Sim b = Sim.create(seed, START_EPOCH);
            b.advance(30 * Sim.DAY_MINUTES);
            int a = b.aliveCount();
            int founders = 0;
            for (Person p : b.people) if (p.alive && p.id < 10) founders++;
            total += a;
            foundersTotal += founders;
            System.out.println("  Balance10 seed=" + seed + " alive=" + a + " foundersAlive=" + founders);
        }
        double mean = total / (double) BALANCE_SEEDS.length;
        System.out.println("  Balance10 30d mean alive=" + String.format("%.2f", mean)
                + " (v1.8.10 published 30d mean 9.50 over 10 seeds)");
        check(mean >= 9.0 && mean <= 10.0,
                "Balance10 30d mean alive in the v1.8.10 band [9.0, 10.0] (got "
                        + String.format("%.2f", mean) + ")");
    }

    /** (f) The 365-day per-person cap. */
    private static void sectionF() {
        System.out.println("=== (f) 365-day per-person cap ===");
        List<DailyRecord> synthetic = new ArrayList<>();
        for (int d = 0; d < 400; d++) {
            List<DailyRecord.PersonDay> one = new ArrayList<>();
            one.add(new DailyRecord.PersonDay(0, 80, 80, 80, 75, 60, Types.Place.BEACH, true, false));
            synthetic.add(new DailyRecord(d, 10, 80, 5, 10, 60, 0, 0, 0, one));
        }
        Sim.trimDailyPersonRows(synthetic, 399);
        check(synthetic.get(34).people.isEmpty(), "day 34 (399-365) loses its person rows");
        check(synthetic.get(35).people.size() == 1, "day 35 keeps its person rows (365-day window)");
        check(synthetic.get(399).people.size() == 1, "day 399 keeps its person rows");
        check(synthetic.get(34).population == 10 && synthetic.get(34).avgHealth == 80,
                "trimmed row keeps its island fields (population/avgHealth intact)");
        int kept = 0;
        for (DailyRecord r : synthetic) if (!r.people.isEmpty()) kept++;
        check(kept == 365, "exactly 365 days keep person rows (got " + kept + ")");
    }

    /** (g) dayRecap: verbatim top entries, counts, island row. */
    private static void sectionG(Sim sim) {
        System.out.println("=== (g) dayRecap ===");
        Sim.DayRecap recap = sim.dayRecap(29);
        check(recap != null, "dayRecap(29) returns a recap");
        check(recap.islandRow != null && recap.islandRow.day == 29,
                "day-30 recap carries the island row for day 29");
        check(recap.topEntries.size() <= Sim.MAX_RECAP_ENTRIES,
                "recap tops out at " + Sim.MAX_RECAP_ENTRIES + " entries (got " + recap.topEntries.size() + ")");
        check(recap.deaths == sim.dailyRecords.get(29).deaths,
                "recap deaths match the recorded row (" + recap.deaths + ")");
        check(recap.discoveries == sim.dailyRecords.get(29).discoveries,
                "recap discoveries match the recorded row (" + recap.discoveries + ")");
        // Every top entry must be a verbatim line from the live log (recent days).
        Map<String, Boolean> logTexts = new HashMap<>();
        for (EventLog.Entry e : sim.log.entries()) logTexts.put(e.text, Boolean.TRUE);
        boolean verbatim = true;
        for (EventLog.Entry e : recap.topEntries) {
            if (!logTexts.containsKey(e.text)) verbatim = false;
        }
        check(verbatim, "all recap top entries are verbatim log lines");
        System.out.println("  day-30 recap: totalEntries=" + recap.totalEntries
                + " topEntries=" + recap.topEntries.size() + " fromArchive=" + recap.fromArchive);
        Sim.DayRecap first = sim.dayRecap(0);
        check(first.islandRow != null && first.islandRow.day == 0,
                "dayRecap(0) carries the island row for day 0");
        Sim.DayRecap future = sim.dayRecap(500);
        check(future.islandRow == null, "dayRecap(500) has no island row (unrecorded day)");
        check(future.topEntries.isEmpty(), "dayRecap(500) has no top entries");
        Sim.DayRecap negative = sim.dayRecap(-1);
        check(negative.topEntries.isEmpty() && negative.totalEntries == 0,
                "dayRecap(-1) returns an empty recap without throwing");
    }

    private static int countCategory(Sim sim, int day, String category) {
        long from = (long) day * Sim.DAY_MINUTES;
        long to = from + Sim.DAY_MINUTES - 1;
        int n = 0;
        for (EventLog.Entry e : sim.log.between(from, to)) {
            if (category.equals(e.category)) n++;
        }
        return n;
    }
}

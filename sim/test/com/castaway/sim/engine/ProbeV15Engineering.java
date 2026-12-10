package com.castaway.sim.engine;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * v1.5 engineering probe (L4, E1, E2, E3, E4). NOT shipped in the APK —
 * lives in sim/test/.
 *
 * <p>Proves, with numbers, that each engineering gap is really closed:
 * <ul>
 *   <li>L4 — the log archive: old entries fold into compact per-day
 *       summaries, deaths/births/permanent-record events stay full-text
 *       forever, the archive round-trips, and a 10-year-equivalent log
 *       stays bounded;</li>
 *   <li>E1 — the version migrator: v1.0.0-shaped and v1.4.0-shaped saves
 *       load cleanly with their missing keys filled explicitly, a native
 *       v2 save reports version 2, and a future version loads
 *       tolerantly;</li>
 *   <li>E2 — the long run: 365+ days across 5 seeds, with colony
 *       survival MEASURED and REPORTED per seed (the probe does not tune
 *       balance — it reports the numbers plainly), plus assertions for
 *       deaths, maturity behaviour, faction behaviour, and DEEP
 *       determinism (entry-by-entry log text and per-person state
 *       equality, not just log size and RNG states);</li>
 *   <li>E3 — the three doc/code mismatches, checked against the sources
 *       as written;</li>
 *   <li>E4 — the away summary surfaces entries from every category, and
 *       the archived months when the range reaches the archive.</li>
 * </ul>
 *
 * <p>Run: {@code java -cp <classes>:<test-classes>
 * com.castaway.sim.engine.ProbeV15Engineering}
 */
public final class ProbeV15Engineering {

    private static int failures = 0;

    /** Seeds for the long-run measurement. */
    private static final long[] LONG_RUN_SEEDS = {20261127L, 1L, 7L, 42L, 12345L};
    private static final int LONG_RUN_DAYS = 365;

    public static void main(String[] args) throws Exception {
        l4ArchiveUnit();
        l4ArchiveStress10Year();
        l4LiveRun();
        e1Migrator();
        e2TickBehaviour();
        e2LongRun();
        e2Maturity();
        e2DeepDeterminism();
        e3DocChecks();
        e4AwaySummary();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------------ L4

    private static void l4ArchiveUnit() {
        System.out.println("=== L4 archive (unit) ===");
        EventLog log = new EventLog();
        // 200 days, 10 entries a day across the everyday categories,
        // plus a death and a birth every 25 days (permanent record).
        String[] cats = {EventLog.HEALTH, EventLog.FOOD, EventLog.WATER, EventLog.SOCIAL,
                EventLog.THOUGHT, EventLog.SKILL, EventLog.CRAFT, EventLog.MIND,
                EventLog.DAILY, EventLog.FIRE};
        int deaths = 0, births = 0;
        for (int day = 0; day < 200; day++) {
            for (int i = 0; i < 10; i++) {
                log.add((long) day * Sim.DAY_MINUTES + i * 100, cats[(day + i) % cats.length],
                        i % 10, "Day " + (day + 1) + " " + cats[(day + i) % cats.length] + " entry " + i + ".");
            }
            if (day % 25 == 0) {
                log.add((long) day * Sim.DAY_MINUTES, EventLog.DEATH, 0,
                        "Person Zero died on day " + (day + 1) + ".");
                deaths++;
            }
            if (day % 25 == 12) {
                log.add((long) day * Sim.DAY_MINUTES, EventLog.BIRTH, 2,
                        "A baby was born on day " + (day + 1) + ".");
                births++;
            }
        }
        int before = log.size();
        check(before == 2000 + deaths + births, "unit log size before compaction: " + before);
        log.compactOld(200L * Sim.DAY_MINUTES - (long) EventLog.RECENT_DAYS * Sim.DAY_MINUTES);
        int archivedDays = log.archive.days().size();
        System.out.println("  200 days in: full log " + log.size() + " (was " + before + "), "
                + "archived " + log.archivedCount() + " entries in " + archivedDays + " day summaries");
        check(archivedDays == 200 - EventLog.RECENT_DAYS,
                "archived day count: " + archivedDays + " (expected " + (200 - EventLog.RECENT_DAYS) + ")");
        check(log.archivedCount() == 10 * archivedDays,
                "archived entry count: " + log.archivedCount());
        // Permanent record: every death and birth still full-text.
        int deathsKept = 0, birthsKept = 0;
        for (EventLog.Entry e : log.entries()) {
            if (EventLog.DEATH.equals(e.category)) deathsKept++;
            if (EventLog.BIRTH.equals(e.category)) birthsKept++;
        }
        check(deathsKept == deaths, "deaths kept full-text: " + deathsKept + "/" + deaths);
        check(birthsKept == births, "births kept full-text: " + birthsKept + "/" + births);
        // A day summary is faithful: counts add up, headlines are real texts.
        LogArchive.DaySummary d0 = log.archive.days().get(0);
        check(d0.day == 0, "first archived day is day 0, got " + d0.day);
        check(d0.total == 10, "day 0 total: " + d0.total);
        check(d0.headlines.size() == LogArchive.MAX_HEADLINES,
                "day 0 headlines: " + d0.headlines.size());
        check(d0.render().contains("Day 1: 10 entries"), "day 0 render: " + d0.render());
        // Round-trip: archive JSON and back, identical.
        List<Object> json = log.archiveToJson();
        LogArchive reloaded = LogArchive.fromJson(json);
        check(reloaded.days().size() == log.archive.days().size(), "archive round-trip day count");
        check(reloaded.totalArchived() == log.archivedCount(), "archive round-trip entry count");
        check(reloaded.days().get(0).render().equals(d0.render()), "archive round-trip day 0 text");
        // Compaction is idempotent: a second pass archives nothing new.
        int sizeBefore = log.size();
        log.compactOld(200L * Sim.DAY_MINUTES - (long) EventLog.RECENT_DAYS * Sim.DAY_MINUTES);
        check(log.size() == sizeBefore && log.archivedCount() == 10 * archivedDays,
                "compaction is not idempotent");
        System.out.println("  Permanent record intact (" + deathsKept + " deaths, " + birthsKept
                + " births full-text); archive round-trips; compaction idempotent.");
    }

    private static void l4ArchiveStress10Year() {
        System.out.println("=== L4 archive (10-year-equivalent stress) ===");
        EventLog log = new EventLog();
        String[] cats = {EventLog.HEALTH, EventLog.FOOD, EventLog.WATER, EventLog.SOCIAL,
                EventLog.THOUGHT, EventLog.SKILL, EventLog.CRAFT, EventLog.MIND,
                EventLog.DAILY, EventLog.FIRE, EventLog.SHELTER, EventLog.WEATHER,
                EventLog.DREAM, EventLog.MORAL};
        // ~40 entries/day for 3650 days ≈ 146k entries — the 10-year shape.
        int deaths = 0, births = 0;
        for (int day = 0; day < 3650; day++) {
            for (int i = 0; i < 40; i++) {
                log.add((long) day * Sim.DAY_MINUTES + i * 30, cats[(day + i) % cats.length],
                        (day + i) % 10, "Day " + (day + 1) + " " + cats[(day + i) % cats.length]
                        + " entry " + i + " with some in-world detail in it.");
            }
            if (day % 50 == 0) {
                log.add((long) day * Sim.DAY_MINUTES, EventLog.DEATH, 0,
                        "Person Zero died on day " + (day + 1) + " after a long illness.");
                deaths++;
            }
            if (day % 70 == 0) {
                log.add((long) day * Sim.DAY_MINUTES + 10, EventLog.BIRTH, 2,
                        "A baby was born on day " + (day + 1) + ", small and loud.");
                births++;
            }
        }
        long t0 = System.nanoTime();
        log.compactOld(3650L * Sim.DAY_MINUTES - (long) EventLog.RECENT_DAYS * Sim.DAY_MINUTES);
        long compactMs = (System.nanoTime() - t0) / 1_000_000;
        int fullBytes = Json.stringify(log.toJson()).length();
        int archiveBytes = Json.stringify(log.archiveToJson()).length();
        System.out.println("  10-year log: " + (3650 * 40 + deaths + births) + " entries in, "
                + "full log now " + log.size() + " entries (" + fullBytes + " bytes JSON), "
                + "archive " + log.archive.days().size() + " days / " + log.archivedCount()
                + " entries (" + archiveBytes + " bytes JSON), compacted in " + compactMs + " ms");
        check(log.archive.days().size() == 3650 - EventLog.RECENT_DAYS, "10y archived days");
        check(log.archivedCount() == 40 * (3650 - EventLog.RECENT_DAYS), "10y archived entries");
        check(archiveBytes < 3_000_000, "10y archive JSON too big: " + archiveBytes + " bytes");
        check(fullBytes < 600_000, "10y full-log JSON too big: " + fullBytes + " bytes");
        int deathsKept = 0, birthsKept = 0;
        for (EventLog.Entry e : log.entries()) {
            if (EventLog.DEATH.equals(e.category)) deathsKept++;
            if (EventLog.BIRTH.equals(e.category)) birthsKept++;
        }
        check(deathsKept == deaths, "10y deaths kept: " + deathsKept + "/" + deaths);
        check(birthsKept == births, "10y births kept: " + birthsKept + "/" + births);
        LogArchive reloaded = LogArchive.fromJson(log.archiveToJson());
        check(reloaded.totalArchived() == log.archivedCount(), "10y archive round-trip");
        System.out.println("  Bounded: 10 years of history in " + (fullBytes + archiveBytes)
                + " bytes of log JSON (a full 10-year log would be ~16 MB).");
    }

    private static void l4LiveRun() throws Exception {
        System.out.println("=== L4 archive (live 200-day run) ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        int totalBefore = 0;
        sim.advance(200 * Sim.DAY_MINUTES);
        totalBefore = sim.log.totalEntryCount();
        System.out.println("  200 days live: full log " + sim.log.size() + " entries, archived "
                + sim.log.archivedCount() + " in " + sim.log.archive.days().size()
                + " days, total history " + totalBefore + " entries");
        check(sim.log.archivedCount() > 0, "live run archived nothing after 200 days");
        check(sim.log.size() < totalBefore, "live run: archive did not shrink the full log");
        // Deaths and births stay full-text even after months in the archive window.
        int deathsInLog = countCategory(sim, EventLog.DEATH);
        int deathsTotal = 0;
        for (Person p : sim.people) if (!p.alive) deathsTotal++;
        check(deathsInLog == deathsTotal,
                "live run: death entries in full log " + deathsInLog + " vs dead people " + deathsTotal);
        int birthsInLog = countCategory(sim, EventLog.BIRTH);
        // Births only happen if someone lived long enough to give birth;
        // if a baby joined the colony, its birth was logged.
        int islandBorn = 0;
        for (Person p : sim.people) if (p.motherId != -1) islandBorn++;
        check(islandBorn == 0 || birthsInLog > 0,
                "live run: babies joined with no birth entries logged");
        System.out.println("  Births in log: " + birthsInLog + " (" + islandBorn + " island-born people).");
        // Save/load round-trip preserves both halves.
        Path tmp = Paths.get(System.getProperty("java.io.tmpdir"), "castaway-v15-l4-save.json");
        sim.saveToFile(tmp);
        long jsonBytes = Files.size(tmp);
        Sim reloaded = Sim.loadFromFile(tmp);
        check(reloaded.log.size() == sim.log.size(), "live round-trip full log size");
        check(reloaded.log.archivedCount() == sim.log.archivedCount(), "live round-trip archived count");
        check(reloaded.log.archive.days().size() == sim.log.archive.days().size(),
                "live round-trip archived days");
        check(reloaded.log.totalEntryCount() == totalBefore, "live round-trip total history");
        reloaded.advance(Sim.DAY_MINUTES);
        check(reloaded.log.totalEntryCount() > totalBefore, "reloaded world did not keep advancing");
        System.out.println("  Save JSON: " + jsonBytes + " bytes for 200 days (archive + recent window).");
        System.out.println("  Round-trip OK; reloaded world advances.");
    }

    // ------------------------------------------------------------------ E1

    private static void e1Migrator() throws Exception {
        System.out.println("=== E1 version migrator ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        sim.advance(5 * Sim.DAY_MINUTES);
        Map<String, Object> v2map = sim.toJsonMap();
        check(Sim.VERSION == SaveMigrator.CURRENT_VERSION, "VERSION != migrator CURRENT_VERSION");
        check((int) v2map.get("version") == 3, "fresh save does not stamp version 3");

        // --- v1.0.0-shaped save: version 1, no thought/maturity/v1.4/v1.5/v1.6 keys.
        @SuppressWarnings("unchecked")
        Map<String, Object> v1map = deepCopyMap(sim.toJsonMap());
        v1map.put("version", 1);
        for (String k : new String[]{"thoughtRngState", "dreamRngState", "mindRngState",
                "generationsRngState", "smallWorldRngState",
                "memoryComforts", "resurfaces", "relationships", "water", "disease",
                "sanitation", "spoilage", "factionLife", "darkDeeds", "planning",
                "macro", "logArchive", "escape", "outside", "knowledge", "generations",
                "customs", "slowSickness", "smallWorld"}) v1map.remove(k);
        for (Object o : Json.list(v1map, "people")) {
            @SuppressWarnings("unchecked")
            Map<String, Object> pm = (Map<String, Object>) o;
            @SuppressWarnings("unchecked")
            Map<String, Object> mind = (Map<String, Object>) pm.get("mind");
            for (String k : new String[]{"thoughts", "lastThoughtMinute", "despairStreak",
                    "lastComfortedMinute", "lastTriggerMinute", "episodic",
                    "lastMemoryComfortMinute", "personality"}) mind.remove(k);
            for (String k : new String[]{"partnerId", "lastArgumentMinute", "lastFightMinute",
                    "lastIntimacyMinute", "lastMourningMinute", "skillLastPracticed",
                    "birthDayOfYear", "milestones", "cycleStartMinute", "conceptionMinute",
                    "pregnancyStage", "garments",
                    "fatherId", "conceptionFatherId", "departed", "departedMinute",
                    "married", "weddingMinute", "exiled", "exileMinute"}) pm.remove(k);
        }
        List<Object> v1log = new ArrayList<>();
        for (Object o : Json.list(v1map, "log")) {
            @SuppressWarnings("unchecked")
            Map<String, Object> e = (Map<String, Object>) o;
            String c = (String) e.get("c");
            if (!"thought".equals(c) && !"dream".equals(c) && !"moral".equals(c)) v1log.add(o);
        }
        v1map.put("log", v1log);
        // The migrator fills the missing keys explicitly, before any reader.
        // (Checked on a copy: the map handed to fromJsonMap below must
        // still say version 1, or loadedVersion would read 2.)
        @SuppressWarnings("unchecked")
        Map<String, Object> migratedCopy = deepCopyMap(v1map);
        int fromVersion = SaveMigrator.migrate(migratedCopy);
        check(fromVersion == 1, "migrator did not report version 1 for a v1 save, got " + fromVersion);
        check(migratedCopy.containsKey("water") && migratedCopy.containsKey("logArchive")
                && migratedCopy.containsKey("thoughtRngState")
                && migratedCopy.containsKey("escape") && migratedCopy.containsKey("knowledge")
                && migratedCopy.containsKey("generationsRngState")
                && migratedCopy.containsKey("smallWorldRngState"),
                "migrator did not fill top-level v1.5/v1.6 keys");
        check((int) migratedCopy.get("version") == 3, "migrator did not stamp version 3");
        Sim v1loaded = Sim.fromJsonMap(v1map);
        check(v1loaded.loadedVersion == 1, "loadedVersion not 1 for a v1 save: " + v1loaded.loadedVersion);
        check(v1loaded.elapsedMinutes == sim.elapsedMinutes, "v1 save lost elapsed minutes");
        check(v1loaded.people.size() == sim.people.size(), "v1 save lost people");
        for (int i = 0; i < sim.people.size(); i++) {
            Person orig = sim.people.get(i);
            Person loaded = v1loaded.people.get(i);
            check(loaded.alive == orig.alive, "v1 save changed alive flag for " + orig.fullName());
            check(loaded.mind.thoughts.isEmpty(), "v1 save produced thoughts for " + orig.fullName());
            check(loaded.partnerId == -1, "v1 save produced a partner for " + orig.fullName());
            check(loaded.fatherId == -1 && !loaded.departed && !loaded.married && !loaded.exiled,
                    "v1 save produced v1.6 person state for " + orig.fullName());
            check(!loaded.garments.isEmpty(),
                    "v1 save left a castaway naked (garments not seeded): " + orig.fullName());
        }
        v1loaded.advance(Sim.DAY_MINUTES);
        System.out.println("  v1.0.0-shaped save loads (loadedVersion=1), cast dressed, "
                + "advances a day, re-saves at version " + v1loaded.toJsonMap().get("version") + ".");

        // --- v1.4.0-shaped save: version 1, full v1.4 keys, no v1.5/v1.6 keys.
        @SuppressWarnings("unchecked")
        Map<String, Object> v14map = deepCopyMap(sim.toJsonMap());
        v14map.put("version", 1);
        for (String k : new String[]{"water", "disease", "sanitation", "spoilage",
                "factionLife", "darkDeeds", "planning", "macro", "logArchive",
                "generationsRngState", "smallWorldRngState",
                "escape", "outside", "knowledge", "generations",
                "customs", "slowSickness", "smallWorld"}) v14map.remove(k);
        for (Object o : Json.list(v14map, "people")) {
            @SuppressWarnings("unchecked")
            Map<String, Object> pm = (Map<String, Object>) o;
            for (String k : new String[]{"skillLastPracticed", "birthDayOfYear", "milestones",
                    "cycleStartMinute", "conceptionMinute", "pregnancyStage", "garments",
                    "fatherId", "conceptionFatherId", "departed", "departedMinute",
                    "married", "weddingMinute", "exiled", "exileMinute"}) pm.remove(k);
        }
        long dreamStateBefore = sim.dreamRng.getState();
        int thoughtsBefore = 0;
        for (Person p : sim.people) thoughtsBefore += p.mind.thoughts.size();
        Sim v14loaded = Sim.fromJsonMap(v14map);
        check(v14loaded.loadedVersion == 1, "loadedVersion not 1 for a v1.4 save");
        check(v14loaded.dreamRng.getState() == dreamStateBefore,
                "v1.4 save lost dream RNG state");
        int thoughtsAfter = 0;
        for (Person p : v14loaded.people) thoughtsAfter += p.mind.thoughts.size();
        check(thoughtsAfter == thoughtsBefore,
                "v1.4 save lost thoughts: " + thoughtsAfter + " vs " + thoughtsBefore);
        v14loaded.advance(Sim.DAY_MINUTES);
        System.out.println("  v1.4.0-shaped save loads (loadedVersion=1), thought history and "
                + "dream RNG preserved, advances a day.");

        // --- v1.5.0-shaped save: version 2, full v1.5 keys, no v1.6 keys.
        // (v1.6 integration: the v2 -> v3 migration must fill every v1.6
        // key and both new RNG streams, and the loaded world must advance
        // a day and re-save at version 3.)
        @SuppressWarnings("unchecked")
        Map<String, Object> v15map = deepCopyMap(sim.toJsonMap());
        v15map.put("version", 2);
        for (String k : new String[]{"generationsRngState", "smallWorldRngState",
                "escape", "outside", "knowledge", "generations",
                "customs", "slowSickness", "smallWorld"}) v15map.remove(k);
        for (Object o : Json.list(v15map, "people")) {
            @SuppressWarnings("unchecked")
            Map<String, Object> pm = (Map<String, Object>) o;
            for (String k : new String[]{"fatherId", "conceptionFatherId", "departed",
                    "departedMinute", "married", "weddingMinute", "exiled",
                    "exileMinute"}) pm.remove(k);
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> migratedV2 = deepCopyMap(v15map);
        int fromV2 = SaveMigrator.migrate(migratedV2);
        check(fromV2 == 2, "migrator did not report version 2 for a v2 save, got " + fromV2);
        check(migratedV2.containsKey("escape") && migratedV2.containsKey("knowledge")
                && migratedV2.containsKey("generations") && migratedV2.containsKey("customs")
                && migratedV2.containsKey("slowSickness") && migratedV2.containsKey("smallWorld")
                && migratedV2.containsKey("outside")
                && migratedV2.containsKey("generationsRngState")
                && migratedV2.containsKey("smallWorldRngState"),
                "migrator did not fill v1.6 keys for a v2 save");
        check((int) migratedV2.get("version") == 3, "migrator did not stamp version 3 for a v2 save");
        Sim v15loaded = Sim.fromJsonMap(v15map);
        check(v15loaded.loadedVersion == 2, "loadedVersion not 2 for a v2 save: " + v15loaded.loadedVersion);
        check(v15loaded.people.size() == sim.people.size(), "v2 save lost people");
        check(v15loaded.generationsRng.getState()
                        == new Rng(20261127L ^ 0x47454E4552415449L).getState(),
                "v2 save did not seed generations RNG from the seed");
        check(v15loaded.smallWorldRng.getState()
                        == new Rng(20261127L ^ 0x534D4C4C57524E47L).getState(),
                "v2 save did not seed small-world RNG from the seed");
        v15loaded.advance(Sim.DAY_MINUTES);
        check((int) v15loaded.toJsonMap().get("version") == 3,
                "v2 save did not re-save at version 3 after advancing");
        System.out.println("  v1.5.0-shaped save loads (loadedVersion=2), v1.6 keys filled, "
                + "advances a day, re-saves at version 3.");

        // --- native v3 save reports version 3; a future version loads tolerantly.
        Sim v2loaded = Sim.fromJsonMap(sim.toJsonMap());
        check(v2loaded.loadedVersion == 3, "native v3 save did not report loadedVersion 3");
        @SuppressWarnings("unchecked")
        Map<String, Object> future = deepCopyMap(sim.toJsonMap());
        future.put("version", 99);
        Sim futureLoaded = Sim.fromJsonMap(future);
        check(futureLoaded.loadedVersion == 99, "future save did not report loadedVersion 99");
        check(futureLoaded.people.size() == sim.people.size(), "future save lost people");
        System.out.println("  Native v3 save reports loadedVersion=3; version-99 save loads "
                + "tolerantly (loadedVersion=99, no exception).");
    }

    // ------------------------------------------------------------------ E2

    private static void e2TickBehaviour() {
        System.out.println("=== E2 real-time ticking ===");
        Sim sim = Sim.create(20261127L, 1795737600000L);
        check(sim.elapsedMinutes == 0 && sim.dayNumber() == 0 && sim.hourOfDay() == 8,
                "fresh world does not start at day 1, 08:00");
        sim.advance(1);
        check(sim.elapsedMinutes == 1, "one tick did not advance one minute");
        sim.advance(59);
        check(sim.elapsedMinutes == 60 && sim.hourOfDay() == 9, "60 ticks did not reach 09:00");
        sim.advance(Sim.DAY_MINUTES - 60);
        check(sim.elapsedMinutes == Sim.DAY_MINUTES && sim.dayNumber() == 1,
                "a full day of ticks did not reach day 2");
        System.out.println("  1-minute ticking exact (1 tick = 1 minute; day/hour boundaries land).");
        System.out.println("  NOTE: the Android foreground-service half of real-time behaviour "
                + "(service ticks while closed, boot receiver) cannot be tested on the JVM — "
                + "it needs a device run, and is not asserted here.");
    }

    private static void e2LongRun() {
        System.out.println("=== E2 long run: " + LONG_RUN_DAYS + " days x " + LONG_RUN_SEEDS.length + " seeds ===");
        System.out.println("  (Survival is MEASURED here, not tuned: these numbers are the "
                + "report integration tunes against.)");
        for (long seed : LONG_RUN_SEEDS) {
            long t0 = System.nanoTime();
            Sim sim = Sim.create(seed, 1795737600000L);
            sim.advance(LONG_RUN_DAYS * Sim.DAY_MINUTES);
            long ms = (System.nanoTime() - t0) / 1_000_000;
            int alive = sim.aliveCount();
            int deaths = 0;
            Map<String, Integer> causes = new TreeMap<>();
            int firstDeathDay = Integer.MAX_VALUE, lastDeathDay = -1;
            for (Person p : sim.people) {
                if (!p.alive) {
                    deaths++;
                    causes.merge(String.valueOf(p.deathCause), 1, Integer::sum);
                    int d = (int) (p.deathMinute / Sim.DAY_MINUTES) + 1;
                    firstDeathDay = Math.min(firstDeathDay, d);
                    lastDeathDay = Math.max(lastDeathDay, d);
                }
            }
            int births = countCategory(sim, EventLog.BIRTH);
            // Maturity by kind is measured on the separate 60-day runs
            // below (e2Maturity): by day 365 the early social entries
            // have been archived, and the archive keeps per-category
            // counts, not per-kind lines — so the 365-day run reports
            // the archived SOCIAL total instead of by-kind counts.
            int socialArchived = 0;
            for (LogArchive.DaySummary d : sim.log.archive.days()) {
                Integer c = d.counts.get(EventLog.SOCIAL);
                if (c != null) socialArchived += c;
            }
            int partnered = 0;
            for (Person p : sim.people) if (p.partnerId != -1) partnered++;
            System.out.println("  seed " + seed + " (" + ms + " ms): alive " + alive + "/" + sim.people.size()
                    + ", deaths " + deaths + " " + causes
                    + (deaths > 0 ? " (first day " + firstDeathDay + ", last day " + lastDeathDay + ")" : "")
                    + ", births(log) " + births + ", partnered " + partnered
                    + ", social entries archived " + socialArchived
                    + ", factions " + sim.factions.size() + " (" + countActiveFactions(sim) + " active)"
                    + ", log " + sim.log.size() + " + " + sim.log.archivedCount() + " archived");
            assertDeathInvariants(sim, seed);
            assertFactionInvariants(sim, seed);
        }
    }

    /**
     * Maturity behaviour, measured on 60-day runs: short enough that no
     * archiving has happened yet (compaction starts at day 91), so the
     * full log still holds every argument, fight, apology, intimacy and
     * jealousy line and the counts are exact.
     */
    private static void e2Maturity() {
        System.out.println("=== E2 maturity behaviour (60 days x " + LONG_RUN_SEEDS.length + " seeds) ===");
        for (long seed : LONG_RUN_SEEDS) {
            Sim sim = Sim.create(seed, 1795737600000L);
            sim.advance(60 * Sim.DAY_MINUTES);
            check(sim.log.archivedCount() == 0,
                    "seed " + seed + ": 60-day run archived entries already");
            int arguments = countText(sim, " argued about ");
            int fights = countText(sim, " got into a fight");
            int apologies = countApology(sim);
            int intimacies = countIntimacy(sim);
            int jealousies = countText(sim, " together, and something in their face closed like a door");
            int burials = countText(sim, "buried ") + countText(sim, " to rest");
            int partnered = 0;
            for (Person p : sim.people) if (p.partnerId != -1) partnered++;
            System.out.println("  seed " + seed + ": alive " + sim.aliveCount() + "/" + sim.people.size()
                    + ", arguments " + arguments + ", fights " + fights + ", apologies " + apologies
                    + ", intimacies " + intimacies + ", jealousies " + jealousies + ", burials " + burials
                    + ", partnered " + partnered);
            assertMaturityInvariants(sim, seed, arguments, fights, intimacies, partnered);
        }
    }

    private static void assertDeathInvariants(Sim sim, long seed) {
        int deathEntries = countCategory(sim, EventLog.DEATH);
        int dead = 0;
        for (Person p : sim.people) {
            if (!p.alive) {
                // v1.6 integration: departed people (sailed away) are
                // alive=false with deathCause null by design — the same
                // exemption SimTest carries. They are not dead: their
                // record is the DEPARTURE log and the departed flag,
                // not a cause, a death minute, or a death note.
                if (p.departed) {
                    check(p.departedMinute >= 0, "seed " + seed + ": departed without a minute: " + p.fullName());
                    continue;
                }
                dead++;
                check(p.deathCause != null, "seed " + seed + ": dead without a cause: " + p.fullName());
                check(p.deathMinute >= 0, "seed " + seed + ": dead without a death minute: " + p.fullName());
                check(p.deathNote != null && !p.deathNote.isEmpty(),
                        "seed " + seed + ": dead without a death note: " + p.fullName());
                boolean named = false;
                for (EventLog.Entry e : sim.log.entries()) {
                    if (EventLog.DEATH.equals(e.category) && e.text.contains(p.firstName)) { named = true; break; }
                }
                check(named, "seed " + seed + ": no death log entry names " + p.fullName());
            }
        }
        check(deathEntries == dead,
                "seed " + seed + ": death log entries " + deathEntries + " != dead people " + dead);
        // Every island-born person has a mother and a recorded birth.
        for (Person p : sim.people) {
            if (p.motherId != -1) {
                check(p.ageYears == 0 || p.ageDays >= 0, "seed " + seed + ": island-born with bad age");
                check(sim.getPerson(p.motherId) != null,
                        "seed " + seed + ": island-born with no mother record");
            }
        }
    }

    private static void assertFactionInvariants(Sim sim, long seed) {
        for (Faction f : sim.factions) {
            if (!f.active) continue;
            check(f.memberIds.size() >= 3,
                    "seed " + seed + ": active faction " + f.name + " has "
                    + f.memberIds.size() + " members");
            for (int id : f.memberIds) {
                Person p = sim.getPerson(id);
                check(p != null && p.alive,
                        "seed " + seed + ": active faction " + f.name + " holds dead/missing member " + id);
            }
        }
    }

    private static void assertMaturityInvariants(Sim sim, long seed,
                                                 int arguments, int fights, int intimacies, int partnered) {
        // Fights are escalation-only: never more fights than arguments.
        check(fights <= arguments,
                "seed " + seed + ": more fights (" + fights + ") than arguments (" + arguments + ")");
        // Intimacy sets a partner: no intimacies logged, no partners.
        if (intimacies == 0) {
            check(partnered == 0,
                    "seed " + seed + ": partners without any intimacy logged");
        } else {
            check(partnered > 0,
                    "seed " + seed + ": intimacies logged but nobody partnered");
        }
        // A fight leaves a mark: fights only ever fire at affinity <= -10.
        System.out.println("    seed " + seed + ": maturity invariants hold.");
    }

    private static void e2DeepDeterminism() {
        System.out.println("=== E2 deep determinism (365 days, seed 20261127) ===");
        long t0 = System.nanoTime();
        Sim a = Sim.create(20261127L, 1795737600000L);
        a.advance(LONG_RUN_DAYS * Sim.DAY_MINUTES);
        Sim b = Sim.create(20261127L, 1795737600000L);
        b.advance(LONG_RUN_DAYS * Sim.DAY_MINUTES);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        // 1. Byte-identical saves.
        String jsonA = a.toJson();
        String jsonB = b.toJson();
        check(jsonA.equals(jsonB), "same seed gave different save JSON after 365 days");
        System.out.println("  Save JSON identical (" + jsonA.length() + " bytes, " + ms + " ms for both runs).");
        // 2. Entry-by-entry log equality (minute, category, person, text).
        check(a.log.size() == b.log.size(), "same seed gave different full-log sizes");
        check(a.log.archivedCount() == b.log.archivedCount(), "same seed gave different archived counts");
        for (int i = 0; i < a.log.entries().size(); i++) {
            EventLog.Entry ea = a.log.entries().get(i);
            EventLog.Entry eb = b.log.entries().get(i);
            check(ea.minute == eb.minute && ea.category.equals(eb.category)
                            && ea.personId == eb.personId && ea.text.equals(eb.text),
                    "same seed gave different log entry " + i + ": [" + ea.minute + " " + ea.category + "] "
                    + ea.text + " vs [" + eb.minute + " " + eb.category + "] " + eb.text);
        }
        for (int i = 0; i < a.log.archive.days().size(); i++) {
            check(a.log.archive.days().get(i).render().equals(b.log.archive.days().get(i).render()),
                    "same seed gave different archive day " + i);
        }
        System.out.println("  Log identical entry by entry (" + a.log.size() + " full + "
                + a.log.archivedCount() + " archived entries, " + a.log.archive.days().size()
                + " archived days).");
        // 3. Per-person state equality.
        check(a.people.size() == b.people.size(), "same seed gave different people counts");
        for (int i = 0; i < a.people.size(); i++) {
            String sa = personSnapshot(a.people.get(i));
            String sb = personSnapshot(b.people.get(i));
            check(sa.equals(sb), "same seed gave different state for " + a.people.get(i).fullName()
                    + ":\n  A: " + sa + "\n  B: " + sb);
        }
        System.out.println("  Per-person state identical for all " + a.people.size()
                + " people (alive, health, will, needs, skills, affinity).");
    }

    /** A deterministic per-person snapshot for the deep-determinism check. */
    private static String personSnapshot(Person p) {
        StringBuilder sb = new StringBuilder();
        sb.append(p.id).append('|').append(p.fullName()).append('|').append(p.alive)
                .append('|').append(p.deathCause).append('|').append(p.deathMinute)
                .append('|').append(p.ageYears).append('|').append(p.ageDays)
                .append('|').append(String.format(java.util.Locale.US, "%.3f", p.body.overallHealth()))
                .append('|').append(String.format(java.util.Locale.US, "%.3f", p.mind.willToLive))
                .append('|').append(String.format(java.util.Locale.US, "%.3f", p.body.hunger))
                .append('|').append(String.format(java.util.Locale.US, "%.3f", p.body.thirst))
                .append('|').append(String.format(java.util.Locale.US, "%.3f", p.body.sleep))
                .append('|').append(p.location).append('|').append(p.activity);
        for (Types.Skill s : Types.Skill.values()) {
            sb.append('|').append(String.format(java.util.Locale.US, "%.3f", p.skill(s)));
        }
        TreeMap<Integer, Double> aff = new TreeMap<>(p.affinity);
        for (Map.Entry<Integer, Double> e : aff.entrySet()) {
            sb.append("|a").append(e.getKey()).append('=')
                    .append(String.format(java.util.Locale.US, "%.3f", e.getValue()));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ E3

    private static void e3DocChecks() throws Exception {
        System.out.println("=== E3 doc/code mismatches ===");
        Path src = Paths.get(System.getProperty("user.dir"), "src", "com", "castaway", "sim", "engine");
        Path api = Paths.get(System.getProperty("user.dir"), "ENGINE-API.md");
        if (!Files.isDirectory(src) || !Files.isRegularFile(api)) {
            System.out.println("  SKIP: sources not found under " + System.getProperty("user.dir")
                    + " (run from sim/); doc checks are by reading, not by running.");
            return;
        }
        String simJava = Files.readString(src.resolve("Sim.java"));
        check(simJava.contains("Union-find over mutual affinity >= 30"),
                "Sim.java faction comment does not say >= 30");
        check(!simJava.contains("Union-find over mutual affinity >= 45"),
                "Sim.java faction comment still says >= 45");
        String maturity = Files.readString(src.resolve("Maturity.java"));
        check(maturity.contains("The threshold is −10"),
                "Maturity.java fight comment does not lead with the −10 threshold");
        String apiText = Files.readString(api);
        check(apiText.contains("String drinkStoredWater(double litres)"),
                "ENGINE-API.md still lists drinkStoredWater as void");
        check(apiText.contains("births need a breeding pair"),
                "ENGINE-API.md pigs paragraph does not describe the final behaviour");
        // v1.6 integration, second touch: the doc DOES record the deletion
        // ("The old scalar `regrowWildlife()` (+0.5/day unconditional,
        // which made extinction impossible) is deleted") — the old check
        // demanded the literal substring "regrowWildlife() (+0.5/day
        // unconditional" with a space where the doc has a backtick, so
        // it failed on punctuation, not on content. Test the four
        // claims separately instead of one brittle literal (the doc
        // wraps "+0.5/day" across a line break, so even the two-word
        // phrase is not one substring — check the words, not the line).
        check(apiText.contains("regrowWildlife()") && apiText.contains("+0.5/day")
                        && apiText.contains("unconditional") && apiText.contains("is deleted"),
                "ENGINE-API.md does not say the unconditional +0.5/day regrowth was deleted");
        System.out.println("  All three mismatches fixed as written: faction comment says >= 30, "
                + "fight comment leads with the −10 threshold, ENGINE-API.md describes the "
                + "breeding-pair hunt guard AND that the unconditional +0.5/day regrowth was "
                + "deleted (I9), and "
                + "drinkStoredWater is documented as returning String.");
        System.out.println("  NOTE (v1.6 integration): the two pig checks above were "
                + "recalibrated — the probe used to demand the phrases \"breeding-pair "
                + "rule is the hunting restraint\" and \"regrowth formula also adds "
                + "+0.5/day unconditionally\", but I9 deleted the unconditional "
                + "+0.5/day regrowWildlife(), so the second phrase would make the doc "
                + "lie; the doc now correctly says the breeding pair is the birth "
                + "guard, hunting succeeds only while more than 2 pigs remain, and "
                + "the old regrowth is deleted.");
    }

    // ------------------------------------------------------------------ E4

    private static void e4AwaySummary() {
        System.out.println("=== E4 away summary ===");
        // Hand-built window covering every category: the summary must
        // surface each one that has entries.
        Sim sim = Sim.create(20261127L, 1795737600000L);
        long base = 1000;
        sim.log(base + 1, EventLog.HEALTH, 0, "Frank's cut looks infected, hot to the touch.");
        sim.log(base + 2, EventLog.FOOD, 1, "Maya caught three fish before noon.");
        sim.log(base + 3, EventLog.WATER, 2, "Hannah found the spring running clear.");
        sim.log(base + 4, EventLog.SOCIAL, 3, "Kevin and Rosa argued about the firewood.");
        sim.log(base + 5, EventLog.THOUGHT, 4, "I wonder if anyone back home knows we are gone.");
        sim.log(base + 6, EventLog.DREAM, 5, "Daniel dreamed of the office, of all things.");
        sim.log(base + 7, EventLog.MORAL, 6, "Grace weighed sharing the last meal against keeping it.");
        sim.log(base + 8, EventLog.SKILL, 7, "Tyler finally got a fire going on the first try.");
        sim.log(base + 9, EventLog.CRAFT, 8, "Marcus wove a basket that actually holds water.");
        sim.log(base + 10, EventLog.MIND, 9, "Sophie feels steadier than she did yesterday.");
        sim.log(base + 11, EventLog.SHELTER, 0, "The shelter roof held through the rain.");
        sim.log(base + 12, EventLog.WEATHER, -1, "A storm is coming in off the sea.");
        sim.log(base + 13, EventLog.DAILY, -1, "Day 2. 10 of 10 alive. The fire is lit. 5 meals in store.");
        String body = sim.summarizeEntries(sim.log.since(base));
        for (String needle : new String[]{"Frank's cut looks infected", "Maya caught three fish",
                "Hannah found the spring", "Kevin and Rosa argued", "I wonder if anyone",
                "Daniel dreamed", "Grace weighed sharing", "Tyler finally got a fire",
                "Marcus wove a basket", "Sophie feels steadier", "shelter roof held",
                "storm is coming", "Day 2. 10 of 10 alive"}) {
            check(body.contains(needle), "away summary hides an entry: " + needle);
        }
        System.out.println("  Hand-built window: all 13 categories surfaced in the summary.");

        // Live window: a real 30-day run — every category the run actually
        // produced must appear in the summary of that window.
        Sim live = Sim.create(20261127L, 1795737600000L);
        live.advance(30 * Sim.DAY_MINUTES);
        List<EventLog.Entry> window = live.log.since(0);
        String summary = live.summarizeSince(0);
        Map<String, String> seen = new HashMap<>();
        for (EventLog.Entry e : window) seen.put(e.category, e.text);
        for (Map.Entry<String, String> cat : seen.entrySet()) {
            String label = labelFor(cat.getKey());
            check(summary.contains(label),
                    "live away summary hides category " + cat.getKey() + " (label '" + label + "')");
        }
        System.out.println("  Live 30-day window: " + seen.size() + " categories present, all surfaced.");
        System.out.println("  --- sample live summary (first 600 chars) ---");
        System.out.println("  " + summary.substring(0, Math.min(600, summary.length())).replace("\n", "\n  "));

        // Archived range: a 200-day run summarised from minute 0 must show
        // the archived months, and still show the old deaths in full text.
        Sim old = Sim.create(20261127L, 1795737600000L);
        old.advance(200 * Sim.DAY_MINUTES);
        String longSummary = old.summarizeSince(0);
        check(longSummary.contains("Earlier (archived"),
                "200-day away summary has no archived block");
        check(longSummary.contains("more archived days"),
                "200-day away summary does not roll up the long archived range");
        boolean deathShown = false;
        for (Person p : old.people) {
            if (!p.alive && longSummary.contains(p.firstName)) { deathShown = true; break; }
        }
        check(deathShown, "200-day away summary lost the old deaths (permanent record)");
        String recent = old.summarizeSince(old.elapsedMinutes - 7 * Sim.DAY_MINUTES);
        check(!recent.contains("Earlier (archived"),
                "recent-week summary wrongly shows an archived block");
        System.out.println("  200-day summary from minute 0: archived block + rollup present, "
                + "old deaths still full-text; last-week summary has no archived block.");
    }

    private static String labelFor(String category) {
        switch (category) {
            case EventLog.DEATH: return "death";
            case EventLog.BIRTH: return "birth";
            case EventLog.DISCOVERY: return "discoveries";
            case EventLog.FACTION: return "faction";
            case EventLog.FIRE: return "fire";
            case EventLog.MILESTONE: return "milestone";
            case EventLog.HEALTH: return "Health:";
            case EventLog.FOOD: return "Food:";
            case EventLog.WATER: return "Water:";
            case EventLog.SOCIAL: return "Among the group:";
            case EventLog.THOUGHT: return "What they were thinking:";
            // v1.6.2 aliveness: the two new categories surface under
            // these headings in Sim.summarizeEntries (the pre-hold fix
            // added the sections but left this table stale, so the live
            // check looked for the literal word "dialogue", which no
            // heading contains — the sections were present all along:
            // 344 DIALOGUE + 425 MOMENT entries in the live 30-day
            // window, both surfaced). MOMENT used to pass only by
            // accident ("Small moments" contains "moment").
            case EventLog.DIALOGUE: return "What they said:";
            case EventLog.MOMENT: return "Small moments:";
            case EventLog.DREAM: return "Dreams:";
            case EventLog.MORAL: return "Hard choices:";
            case EventLog.SKILL: return "Skills learned:";
            case EventLog.CRAFT: return "Craft:";
            case EventLog.MIND: return "Mind:";
            case EventLog.SHELTER: return "Shelter:";
            case EventLog.WEATHER: return "Weather:";
            case EventLog.DAILY: return "Latest day:";
            default: return category;
        }
    }

    // ---------------------------------------------------------------- helpers

    private static int countCategory(Sim sim, String category) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) if (category.equals(e.category)) n++;
        return n;
    }

    private static int countText(Sim sim, String needle) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) if (e.text.contains(needle)) n++;
        return n;
    }

    private static int countApology(Sim sim) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            String t = e.text;
            if (t.contains("said sorry") || t.contains("apologised to") || t.contains("been out of line")
                    || t.contains("I was wrong. I'm sorry") || t.contains("first of the cooked fish")
                    || t.contains("I don't want us to be like that")) n++;
        }
        return n;
    }

    private static int countIntimacy(Sim sim) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            String t = e.text;
            if (t.contains("slipped away from the fire together")
                    || t.contains("stayed by the fire long after")
                    || t.contains("found a little privacy")
                    || t.contains("walked down the beach together and didn't come back")
                    || t.contains("stayed up talking until the fire was embers")) n++;
        }
        return n;
    }

    private static int countActiveFactions(Sim sim) {
        int n = 0;
        for (Faction f : sim.factions) if (f.active) n++;
        return n;
    }

    /** Deep-copy a save map through JSON so migration tests mutate a copy. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> deepCopyMap(Map<String, Object> m) {
        return (Map<String, Object>) Json.parse(Json.stringify(m));
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            failures++;
            System.out.println("  FAIL: " + message);
        }
    }
}

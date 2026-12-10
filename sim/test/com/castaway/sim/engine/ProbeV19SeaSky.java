package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * v1.9 group 4 probe: sea's depths and sky's script (SeaSky).
 *
 * <p>Staged checks (each system forced to fire: a deep-wreck sighting
 * and dive, a strange-star apparition, an eclipse with its chronicle
 * entry, plus whale, deep shape, aurora, strange catch), live counts
 * (3 seeds x 365d), a 10-seed balance measure, save/load + old-save
 * migration, determinism, a uniqueness spot check, and a 24h
 * catch-up timing. Run on the variant copy:
 * {@code cd sim && javac --release 17 -d <variant>/classes
 * $(find src test -name '*.java') && java -cp <variant>/classes
 * com.castaway.sim.engine.ProbeV19SeaSky}
 *
 * <p>NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeV19SeaSky {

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
        stagedWreckAndDive();
        stagedDiveInjuryPath();
        stagedStrangeStar();
        stagedEclipseChronicle();
        stagedWhaleDeepShapeAuroraCatch();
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

    private static void stagedWreckAndDive() {
        System.out.println("=== staged: deep-wreck sighting + dive ===");
        Sim sim = fresh(20261127L);
        SeaSky.Wreck wreck = sim.seaSky.sightDeepWreck(sim, sim.dayNumber());
        System.out.println("  wrecks=" + sim.seaSky.wrecksSighted + " kind=" + wreck.kind
                + " depth=" + wreck.depthFathoms + " fathoms dived=" + wreck.dived);
        check(sim.seaSky.wrecksSighted == 1, "one wreck sighted");
        check(wreck.depthFathoms >= 12 && wreck.depthFathoms <= 30,
                "wreck depth 12-30 fathoms, got " + wreck.depthFathoms);
        check(wreck.kind != null && wreck.kind.length() > 5, "the wreck has a real description");
        boolean wreckLogged = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains("fathoms")) wreckLogged = true;
        }
        check(wreckLogged, "the wreck sighting is logged");
        // Dive it (the sighting itself only dives 30% of the time).
        if (!wreck.dived) sim.seaSky.diveWreck(sim, wreck);
        System.out.println("  dived=" + wreck.dived + " diver="
                + (wreck.diverId >= 0 ? sim.getPerson(wreck.diverId).firstName : "none")
                + " relic=" + wreck.relic + " injured=" + wreck.injured
                + " dives=" + sim.seaSky.dives);
        check(wreck.dived, "the wreck was dived");
        check(wreck.diverId >= 0, "the dive names a diver");
        Person diver = sim.getPerson(wreck.diverId);
        check(diver != null && diver.alive, "the diver is alive after the dive");
        check(wreck.injured || (wreck.relic != null && !wreck.relic.isEmpty()),
                "a dive ends injured or with a relic");
        if (!wreck.injured) {
            check(sim.seaSky.relicsFound == 1, "the relic is recorded");
            check(sim.seaSky.relics.size() == 1, "one relic kept");
        }
        // No free resources: the dive added no meals and no tools.
        System.out.println("  frontLine=" + sim.seaSky.frontLine(sim));
        check(sim.seaSky.frontLine(sim).contains("wreck"), "the front line names the wreck");
        System.out.println("  summary(diver)=" + sim.seaSky.summary(sim, diver));
        check(sim.seaSky.summary(sim, diver).contains("Dived the deep wreck"),
                "the diver's page names the dive");
    }

    private static void stagedDiveInjuryPath() {
        System.out.println("=== staged: dive injury path (existing injury system only) ===");
        Sim sim = fresh(20261128L);
        int injuries = 0, relics = 0, deaths = 0;
        for (int i = 0; i < 40; i++) {
            SeaSky.Wreck w = new SeaSky.Wreck("a test wreck", 15, sim.dayNumber());
            sim.seaSky.diveWreck(sim, w);
            if (w.injured) injuries++;
            if (w.relic != null && !w.relic.isEmpty()) relics++;
        }
        for (Person p : sim.people) if (!p.alive) deaths++;
        System.out.println("  40 dives: injured=" + injuries + " relics=" + relics
                + " deaths=" + deaths + " diveInjuries=" + sim.seaSky.diveInjuries);
        check(injuries >= 1, "a dive injures sometimes (0 injuries in 40 dives)");
        check(injuries <= 20, "a dive injures rarely, not usually (" + injuries + " in 40 dives)");
        check(relics >= 1, "a dive brings up a relic sometimes (0 in 40 dives)");
        check(deaths == 0, "no dive ever kills (" + deaths + " deaths in 40 dives)");
        // Every injury is a CUT or a BRUISE through the existing system.
        int badConditions = 0;
        for (Person p : sim.people) {
            for (BodyCondition c : p.body.conditions) {
                if (c.note != null && c.note.contains("deep wreck")
                        && c.type != Types.ConditionType.CUT
                        && c.type != Types.ConditionType.BRUISE) badConditions++;
            }
        }
        System.out.println("  non-cut/bruise wreck injuries=" + badConditions);
        check(badConditions == 0, "a wreck injury is a cut or a bruise, never a new kind");
    }

    private static void stagedStrangeStar() {
        System.out.println("=== staged: strange-star apparition ===");
        Sim sim = fresh(20261127L);
        sim.seaSky.forceStrangeStar(sim);
        System.out.println("  starVisible=" + sim.seaSky.starVisible + " name=" + sim.seaSky.starName
                + " nightsLeft=" + sim.seaSky.starNightsLeft + " starsSeen=" + sim.seaSky.starsSeen);
        check(sim.seaSky.starVisible, "the strange star is visible");
        check(sim.seaSky.starName != null && !sim.seaSky.starName.isEmpty(), "the star has a name");
        check(sim.seaSky.starNightsLeft >= 14 && sim.seaSky.starNightsLeft <= 35,
                "the star stays 14-35 nights, got " + sim.seaSky.starNightsLeft);
        check(!sim.seaSky.starName.toLowerCase().contains("comet"),
                "a strange star is not a comet: " + sim.seaSky.starName);
        boolean starLogged = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text != null && e.text.contains(sim.seaSky.starName)) starLogged = true;
        }
        check(starLogged, "the star's apparition is logged");
        check(sim.seaSky.frontLine(sim).contains(sim.seaSky.starName),
                "the front line names the star while it is visible");
        // It stays for weeks, then goes.
        for (int i = 0; i < 40; i++) sim.seaSky.tickDaily(sim);
        SeaSky.StarRecord rec = sim.seaSky.stars.get(sim.seaSky.stars.size() - 1);
        System.out.println("  after 40 days: starVisible=" + sim.seaSky.starVisible
                + " nightsSeen=" + rec.nightsSeen);
        check(!sim.seaSky.starVisible, "the star leaves after its nights run out");
        check(rec.nightsSeen >= 14, "the star stayed weeks (" + rec.nightsSeen + " nights)");
        boolean farewellLogged = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text == null || !e.text.contains(sim.seaSky.starName)) continue;
            // Farewell variants: "is gone", "has left", "No new star", "has faded out".
            if (e.text.contains("gone") || e.text.contains("has left")
                    || e.text.contains("No new star") || e.text.contains("faded out")) farewellLogged = true;
        }
        check(farewellLogged, "the star's leaving is logged");
    }

    private static void stagedEclipseChronicle() {
        System.out.println("=== staged: eclipse with its chronicle entry ===");
        Sim sim = fresh(20261127L);
        // SkyTime records a solar eclipse today; SeaSky's tick reads it.
        sim.skyTime.lastEclipseDay = sim.dayNumber();
        sim.skyTime.lastEclipseKind = "solar";
        int logBefore = sim.log.size();
        sim.seaSky.tickDaily(sim);
        System.out.println("  eclipsesInterpreted=" + sim.seaSky.eclipsesInterpreted
                + " notes=" + sim.seaSky.eclipseNotes.size());
        check(sim.seaSky.eclipsesInterpreted == 1, "the eclipse is interpreted once");
        check(sim.seaSky.eclipseNotes.size() == 1, "one written eclipse note");
        SeaSky.EclipseNote note = sim.seaSky.eclipseNotes.get(0);
        check("solar".equals(note.kind), "the note records the eclipse kind");
        check(note.interpretation != null && note.interpretation.contains("chronicle"),
                "the interpretation names the chronicle: " + note.interpretation);
        // The chronicle entry is a permanent MILESTONE entry: it stays
        // full-text forever, never folded into the archive.
        boolean milestoneFound = false;
        for (int i = logBefore; i < sim.log.size(); i++) {
            EventLog.Entry e = sim.log.entries().get(i);
            if (EventLog.MILESTONE.equals(e.category)
                    && e.text != null && e.text.contains("chronicle")) milestoneFound = true;
        }
        check(milestoneFound, "the eclipse interpretation is a MILESTONE chronicle entry");
        check(EventLog.isPermanentCategory(EventLog.MILESTONE),
                "MILESTONE is a permanent category (never archived away)");
        // A second tick does not interpret the same eclipse twice.
        sim.seaSky.tickDaily(sim);
        check(sim.seaSky.eclipsesInterpreted == 1, "the same eclipse is not interpreted twice");
        // A lunar eclipse gets its own note, with its own reading.
        sim.seaSky.recordEclipseInterpretation(sim, "lunar", sim.dayNumber() + 100);
        check(sim.seaSky.eclipsesInterpreted == 2, "a lunar eclipse is interpreted too");
        check(sim.seaSky.eclipseNotes.get(1).interpretation.contains("moon"),
                "the lunar reading is about the moon");
        System.out.println("  note[0]=" + note.interpretation);
        System.out.println("  note[1]=" + sim.seaSky.eclipseNotes.get(1).interpretation);
    }

    private static void stagedWhaleDeepShapeAuroraCatch() {
        System.out.println("=== staged: whale, deep shape, aurora, strange catch ===");
        Sim sim = fresh(20261127L);
        sim.seaSky.forceWhale(sim);
        sim.seaSky.forceDeepShape(sim);
        sim.seaSky.forceAurora(sim);
        Person finder = sim.getPerson(1); // Maya
        double mealsBefore = sim.island.totalMeals(sim.elapsedMinutes);
        int toolsBefore = sim.island.tools.size();
        sim.seaSky.recordStrangeCatch(sim, finder, sim.dayNumber());
        System.out.println("  whales=" + sim.seaSky.whaleSpouts + " shapes=" + sim.seaSky.deepShapes
                + " aurorae=" + sim.seaSky.aurorae + " catches=" + sim.seaSky.strangeCatchCount
                + " kind=" + sim.seaSky.strangeCatches.get(0).kind);
        check(sim.seaSky.whaleSpouts == 1, "a whale spout is recorded");
        check(sim.seaSky.deepShapes == 1, "a deep shape is recorded");
        check(sim.seaSky.aurorae == 1, "an aurora is recorded");
        check(sim.seaSky.strangeCatchCount == 1, "a strange catch is recorded");
        check(sim.seaSky.strangeCatches.get(0).finderId == finder.id, "the catch names its finder");
        check(sim.seaSky.lastCatchFinderId == finder.id, "the finder is remembered");
        // A strange catch is never food and never a tool: nothing gained.
        check(sim.island.totalMeals(sim.elapsedMinutes) == mealsBefore,
                "a strange catch adds no meals");
        check(sim.island.tools.size() == toolsBefore, "a strange catch adds no tools");
        boolean whaleLogged = false, shapeLogged = false, auroraLogged = false, catchLogged = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text == null) continue;
            if (e.text.contains("spout")) whaleLogged = true;
            if (e.text.contains("longer than the boat") || e.text.contains("below the boats")) shapeLogged = true;
            if (e.text.contains("sky burned") || e.text.contains("green light")) auroraLogged = true;
            if (e.text.contains("strange") && e.text.contains(finder.firstName)) catchLogged = true;
        }
        check(whaleLogged && shapeLogged && auroraLogged && catchLogged,
                "whale=" + whaleLogged + " shape=" + shapeLogged
                        + " aurora=" + auroraLogged + " catch=" + catchLogged);
        System.out.println("  summary(Maya)=" + sim.seaSky.summary(sim, finder));
    }

    /** Sleep gating, proven directly: with the whole camp asleep, a
     *  forced tick of every system must write no waking line attributed
     *  to anyone (camp-level -1 lines are fine — nobody in particular
     *  is awake in them). */
    private static void stagedSleepGating() {
        System.out.println("=== staged: sleep gating (whole camp asleep) ===");
        Sim sim = fresh(20261127L);
        for (Person p : sim.people) p.activity = Types.Activity.SLEEP;
        int logBefore = sim.log.size();
        for (int i = 0; i < 5; i++) sim.seaSky.tickDaily(sim);
        sim.seaSky.forceWhale(sim);
        sim.seaSky.forceDeepShape(sim);
        sim.seaSky.forceAurora(sim);
        sim.seaSky.forceStrangeStar(sim);
        sim.seaSky.sightDeepWreck(sim, sim.dayNumber());
        sim.seaSky.recordEclipseInterpretation(sim, "lunar", sim.dayNumber());
        int attributed = 0;
        for (int i = logBefore; i < sim.log.size(); i++) {
            if (sim.log.entries().get(i).personId >= 0) attributed++;
        }
        System.out.println("  new entries=" + (sim.log.size() - logBefore)
                + " person-attributed=" + attributed
                + " sleepViolations=" + sim.sleepViolations);
        check(sim.sleepViolations == 0, "a waking line landed on a sleeper with the whole camp asleep");
        check(attributed == 0, "a person-attributed line was written while everyone slept (" + attributed + ")");
        // The wreck was left alone: no diver is picked from a sleeping camp.
        SeaSky.Wreck w = sim.seaSky.wrecks.get(sim.seaSky.wrecks.size() - 1);
        check(!w.dived && w.diverId == -1, "nobody dives while the camp sleeps");
    }

    /** 30d sleep check on ProbeSleepCoherence's own 30d seeds. Asserts
     *  no SEASKY line, not a global zero: the global counter also fires
     *  on pre-existing ungated sites that this group does not own. */
    private static void sleep30d() {
        System.out.println("=== Sleep (5 seeds x 30d, SeaSky lines) ===");
        long[] seeds = {20261127L, 20261128L, 20261129L, 20261130L, 20261131L};
        int total = 0, mine = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(30 * Sim.DAY_MINUTES);
            total += sim.sleepViolations;
            System.out.println("  seed " + seed + ": sleepViolations=" + sim.sleepViolations);
            for (String s : sim.sleepViolationSamples) {
                System.out.println("    VIOL: " + s);
                if (isSeaSkyLine(s)) mine++;
            }
        }
        System.out.println("  30d sleep violations (all systems, pre-existing sites): " + total
                + ", of which SeaSky lines: " + mine);
        check(mine == 0, "a SeaSky line landed on a sleeper in 30d live play (" + mine + ")");
    }

    // ------------------------------------------------------------ live

    /** Distinctive phrases of this group's own log lines, for the live
     *  sleep check: a sampled violation containing one of these would
     *  be a SeaSky line on a sleeper. ("new star" is NOT used: SkyTime's
     *  comet line says it too. "chronicle" alone is NOT used: GreatWorks
     *  has a chronicle work.) */
    private static final String[] SEA_SKY_MARKERS = {
        "spout", "fathoms", "aurora", "strange catch", "the chronicle records",
        "written in the chronicle", "Stranger Star", "Unmoving Star", "Steady Star",
        "Lone Star", "Watcher Star", "Pale Star", "High Star", "New Star",
        "longer than the boat", "under the boats", "Something large is down there",
        "relic", "deep wreck",
    };

    private static boolean isSeaSkyLine(String s) {
        for (String m : SEA_SKY_MARKERS) if (s.contains(m)) return true;
        return false;
    }

    private static void liveCountsAndBalance() {
        System.out.println("=== Live counts (3 seeds x 365d) ===");
        long[] seeds = {20261127L, 7L, 42L};
        int whales = 0, shapes = 0, wrecks = 0, dives = 0, stars = 0, aurorae = 0,
                catches = 0, eclipses = 0, injuries = 0;
        int sleepViolations = 0, seaSkyViolations = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            sim.advance(365 * Sim.DAY_MINUTES);
            whales += sim.seaSky.whaleSpouts;
            shapes += sim.seaSky.deepShapes;
            wrecks += sim.seaSky.wrecksSighted;
            dives += sim.seaSky.dives;
            stars += sim.seaSky.starsSeen;
            aurorae += sim.seaSky.aurorae;
            catches += sim.seaSky.strangeCatchCount;
            eclipses += sim.seaSky.eclipsesInterpreted;
            injuries += sim.seaSky.diveInjuries;
            sleepViolations += sim.sleepViolations;
            for (String s : sim.sleepViolationSamples) {
                for (String m : SEA_SKY_MARKERS) {
                    if (s.contains(m)) { seaSkyViolations++; break; }
                }
            }
            System.out.println("  seed " + seed + ": alive=" + sim.aliveCount() + "/" + sim.people.size()
                    + " whales=" + sim.seaSky.whaleSpouts
                    + " shapes=" + sim.seaSky.deepShapes
                    + " wrecks=" + sim.seaSky.wrecksSighted
                    + " dives=" + sim.seaSky.dives
                    + " stars=" + sim.seaSky.starsSeen
                    + " aurorae=" + sim.seaSky.aurorae
                    + " catches=" + sim.seaSky.strangeCatchCount
                    + " eclipses=" + sim.seaSky.eclipsesInterpreted
                    + " diveInjuries=" + sim.seaSky.diveInjuries
                    + " sleepViolations=" + sim.sleepViolations);
            check(sim.seaSky.frontLine(sim) != null, "front line renders");
        }
        System.out.println("  totals: whales=" + whales + " shapes=" + shapes + " wrecks=" + wrecks
                + " dives=" + dives + " stars=" + stars + " aurorae=" + aurorae
                + " catches=" + catches + " eclipses=" + eclipses + " diveInjuries=" + injuries);
        check(whales >= 1, "a whale spout is seen in live play (0 in 3 seeds x 365d)");
        check(shapes >= 1, "something large is seen below the boats in live play (0 in 3 seeds x 365d)");
        check(wrecks >= 1, "a deep wreck is sighted in live play (0 in 3 seeds x 365d)");
        check(stars >= 1, "a strange star appears in live play (0 in 3 seeds x 365d)");
        check(aurorae >= 1, "an aurora is seen in live play (0 in 3 seeds x 365d)");
        check(catches >= 1, "a strange catch is brought in in live play (0 in 3 seeds x 365d)");
        check(eclipses >= 1, "an eclipse is interpreted in live play (0 in 3 seeds x 365d)");
        System.out.println("  365d sleep violations (all systems, pre-existing sites): "
                + sleepViolations + ", of which SeaSky lines: " + seaSkyViolations);
        check(seaSkyViolations == 0, "a SeaSky line landed on a sleeping person (" + seaSkyViolations + ")");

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
                    + " wrecks=" + sim.seaSky.wrecksSighted
                    + " dives=" + sim.seaSky.dives
                    + " diveInjuries=" + sim.seaSky.diveInjuries
                    + " stars=" + sim.seaSky.starsSeen);
        }
        double m30 = alive30 / 10.0, m60 = alive60 / 10.0, m365 = alive365 / 10.0;
        System.out.println("  30d mean=" + String.format("%.2f", m30)
                + " 60d mean=" + String.format("%.2f", m60)
                + " 365d founders mean=" + String.format("%.2f", m365)
                + " wipes=" + wipes + " (v1.8.13 reference: 365d founders mean 5.30, 0 wipes)");
        check(m365 >= 5 && m365 <= 8, "365d founders mean stays in the v1.6 band (5-8), got " + m365);
        check(wipes <= 1, "no more than 1 wipe in 10 seeds, got " + wipes);
    }

    // ------------------------------------------------------------ persistence

    private static void saveLoadAndDeterminism() {
        System.out.println("=== Save/load + determinism ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        // Force the systems so the save actually carries SeaSky state.
        sim.seaSky.forceWhale(sim);
        sim.seaSky.forceStrangeStar(sim);
        sim.seaSky.sightDeepWreck(sim, sim.dayNumber());
        sim.seaSky.recordEclipseInterpretation(sim, "lunar", sim.dayNumber());
        String json = sim.toJson();
        Sim reloaded = Sim.fromJson(json);
        check(reloaded.seaSky.whaleSpouts == sim.seaSky.whaleSpouts, "whale sightings survive save/load");
        check(reloaded.seaSky.starsSeen == sim.seaSky.starsSeen, "strange stars survive save/load");
        check(reloaded.seaSky.starVisible == sim.seaSky.starVisible, "a visible star survives save/load");
        check(reloaded.seaSky.wrecksSighted == sim.seaSky.wrecksSighted, "wrecks survive save/load");
        check(reloaded.seaSky.eclipsesInterpreted == sim.seaSky.eclipsesInterpreted, "eclipse notes survive save/load");
        check(reloaded.seaSky.eclipseNotes.size() == sim.seaSky.eclipseNotes.size()
                        && reloaded.seaSky.eclipseNotes.get(0).interpretation.equals(
                                sim.seaSky.eclipseNotes.get(0).interpretation),
                "the eclipse interpretation text survives save/load");
        String before = reloaded.toJson();
        reloaded.advance(Sim.DAY_MINUTES);
        Sim sim2 = fresh(20261127L);
        sim2.advance(30 * Sim.DAY_MINUTES);
        sim2.seaSky.forceWhale(sim2);
        sim2.seaSky.forceStrangeStar(sim2);
        sim2.seaSky.sightDeepWreck(sim2, sim2.dayNumber());
        sim2.seaSky.recordEclipseInterpretation(sim2, "lunar", sim2.dayNumber());
        sim2.advance(Sim.DAY_MINUTES);
        check(reloaded.toJson().equals(sim2.toJson()), "save/load keeps the world identical a day on");
        // A v1.8.13 save (no seaSky key, no seaSkyRngState) loads with
        // tolerant defaults and advances.
        Map<String, Object> old = Json.parseObject(json);
        old.remove("seaSky");
        old.remove("seaSkyRngState");
        Sim oldLoaded = Sim.fromJsonMap(old);
        check(oldLoaded.seaSky.whaleSpouts == 0 && oldLoaded.seaSky.wrecksSighted == 0
                        && oldLoaded.seaSky.starsSeen == 0 && oldLoaded.seaSky.eclipsesInterpreted == 0,
                "a v1.8.13 save loads with the sea and sky unstarted");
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

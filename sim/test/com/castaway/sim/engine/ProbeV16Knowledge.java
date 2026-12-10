package com.castaway.sim.engine;

import java.util.Map;

/**
 * Probe for v1.6 group 3 — knowledge that can die.
 *
 * <p>Staged checks (deterministic setups) plus live multi-seed runs.
 * Prints real numbers and ends with ALL CHECKS PASSED; exits non-zero
 * on any failure.
 *
 * <p>Measures: knowledge-loss events by craft; partial-knowledge
 * retention; relearning time from a partial copy vs from scratch vs
 * from a teacher; book preservation and book loss to rot; live loss
 * events across seeds; save migration (v1.5-format save loads and
 * seeds knowledge); determinism; 24h catch-up cost.
 */
public final class ProbeV16Knowledge {

    private static int failures = 0;

    private static void check(boolean cond, String label) {
        if (cond) {
            System.out.println("  PASS " + label);
        } else {
            failures++;
            System.out.println("  FAIL " + label);
        }
    }

    private static void checkEq(double got, double want, String label) {
        check(Math.abs(got - want) < 0.001, label + " (got " + got + ", want " + want + ")");
    }

    private static int countLog(Sim sim, String needle) {
        int n = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text.contains(needle)) n++;
        }
        return n;
    }

    /** Days until any living person knows a craft (or -1). Measures craft
     *  recovery, not one person's fate — the learner can die mid-test. */
    private static int daysToKnows(Sim sim, int personId, Knowledge.Craft c, int maxDays) {
        for (int d = 0; d < maxDays; d++) {
            if (sim.knowledge.maxLivingLevel(sim, c) >= Knowledge.KNOWS_AT) return d;
            sim.advance(Sim.DAY_MINUTES);
        }
        return sim.knowledge.maxLivingLevel(sim, c) >= Knowledge.KNOWS_AT ? maxDays : -1;
    }

    public static void main(String[] args) {
        System.out.println("== ProbeV16Knowledge: staged ==");

        // --- 1. Seeding: knowers, books, statuses -------------------------
        Sim s1 = Sim.create(1, 0);
        checkEq(s1.knowledge.level(8, Knowledge.Craft.TOOL_MAKING), 55, "Marcus starts knowing tool-making (55)");
        checkEq(s1.knowledge.level(6, Knowledge.Craft.PLANT_KNOWLEDGE), 70, "Grace starts knowing plants (70)");
        check(s1.getPerson(6).skill(Types.Skill.PLANT_KNOWLEDGE) == 8,
                "Grace plant skill is 8 while her plant knowledge is 70 (knowledge != skill)");
        check(s1.knowledge.books.size() == 3, "3 books in the wreck salvage (got " + s1.knowledge.books.size() + ")");
        check(s1.knowledge.status(s1, Knowledge.Craft.TOOL_MAKING) == Knowledge.Status.KNOWN, "tool-making KNOWN at start");
        check(s1.knowledge.status(s1, Knowledge.Craft.FIRE_MAKING) == Knowledge.Status.NEVER_KNOWN, "fire-making NEVER_KNOWN at start");
        checkEq(Knowledge.successFactor(s1, s1.getPerson(1), Knowledge.Craft.FIRE_MAKING), 1.0,
                "never-known craft is normal difficulty (factor 1.0)");

        // --- 2. Knowledge != skill: high skill, no knowledge --------------
        Sim s2 = Sim.create(2, 0);
        Person daniel = s2.getPerson(5);
        daniel.practice(Types.Skill.FISHING, 60, 0);
        s2.advance(Sim.DAY_MINUTES);
        check(daniel.skill(Types.Skill.FISHING) >= 60, "Daniel fishing skill >=60 after practice (got " + daniel.skill(Types.Skill.FISHING) + ")");
        check(s2.knowledge.level(5, Knowledge.Craft.FISHING) < 10,
                "Daniel fishing knowledge still <10 after 1 day (got " + s2.knowledge.level(5, Knowledge.Craft.FISHING) + ")");

        // --- 3. Loss when the sole knower dies; partial retention ----------
        Sim s3 = Sim.create(3, 0);
        s3.knowledge.setLevel(4, Knowledge.Craft.TOOL_MAKING, 25); // Rosa watched once
        s3.die(s3.getPerson(8), Types.DeathCause.INJURY, "test death");
        s3.advance(Sim.DAY_MINUTES);
        check(s3.knowledge.lossesLogged == 2, "2 losses logged when Marcus dies (tool-making + building, sole knower of both; got " + s3.knowledge.lossesLogged + ")");
        check(s3.knowledge.status(s3, Knowledge.Craft.TOOL_MAKING) == Knowledge.Status.PARTIAL,
                "tool-making PARTIAL after Marcus dies (Rosa holds a fragment)");
        check(s3.knowledge.partialRetentions == 1, "partial retention counted (got " + s3.knowledge.partialRetentions + ")");
        check(countLog(s3, "With Marcus gone, no one left alive knows how to make tools") == 1,
                "loss line names Marcus and the craft");
        check(countLog(s3, "Rosa watched once") == 1, "loss line names the watcher who remembers part");
        checkEq(Knowledge.successFactor(s3, s3.getPerson(1), Knowledge.Craft.TOOL_MAKING), 0.65,
                "tool-making factor 0.65 for someone with nothing, craft partial");
        checkEq(Knowledge.successFactor(s3, s3.getPerson(4), Knowledge.Craft.TOOL_MAKING), 0.85,
                "tool-making factor 0.85 for the partial holder");

        // --- 4. Loss with NO watcher: the plain line -----------------------
        Sim s4 = Sim.create(4, 0);
        s4.die(s4.getPerson(0), Types.DeathCause.INJURY, "test death"); // Frank, sole NAVIGATION knower
        s4.advance(Sim.DAY_MINUTES);
        check(s4.knowledge.lossesLogged == 1, "1 loss logged when Frank dies");
        check(s4.knowledge.status(s4, Knowledge.Craft.NAVIGATION) == Knowledge.Status.LOST,
                "navigation LOST after Frank dies (no watcher, no book)");
        check(countLog(s4, "With Frank gone, no one left alive knows how to find the way") == 1,
                "plain loss line, no watcher named");
        checkEq(Knowledge.successFactor(s4, s4.getPerson(1), Knowledge.Craft.NAVIGATION), 0.5,
                "lost craft factor 0.5");

        // --- 5. A book saves a craft when its knower dies -----------------
        Sim s5 = Sim.create(5, 0);
        s5.die(s5.getPerson(6), Types.DeathCause.INJURY, "test death"); // Grace, sole PLANT knower
        s5.advance(Sim.DAY_MINUTES);
        check(s5.knowledge.lossesLogged == 0, "no loss logged: the plant book holds the craft");
        check(s5.knowledge.booksSaved == 1, "book preservation counted (got " + s5.knowledge.booksSaved + ")");
        check(s5.knowledge.status(s5, Knowledge.Craft.PLANT_KNOWLEDGE) == Knowledge.Status.BOOK,
                "plant knowledge BOOK after Grace dies");
        check(countLog(s5, "still holds it, if anyone can read it") == 1, "book-save line logged");

        // --- 6. The book rots: the craft is then gone for good ------------
        Knowledge.Book plantBook = s5.knowledge.bookFor(Knowledge.Craft.PLANT_KNOWLEDGE);
        check(plantBook != null, "plant book found");
        plantBook.condition = 0.4; // nearly rotted already
        s5.advance(Sim.DAY_MINUTES * 3);
        check(s5.knowledge.bookFor(Knowledge.Craft.PLANT_KNOWLEDGE) == null, "plant book gone after rotting");
        check(s5.knowledge.booksLost == 1, "book loss counted (got " + s5.knowledge.booksLost + ")");
        check(s5.knowledge.status(s5, Knowledge.Craft.PLANT_KNOWLEDGE) == Knowledge.Status.LOST,
                "plant knowledge LOST once the last copy rots");
        check(countLog(s5, "has rotted away in the damp") >= 1, "book-rot line logged");

        // --- 7. Relearning from a partial copy: weeks ---------------------
        // Median over 6 staged seeds: a single seed's number is mortality
        // noise (the holder can die halfway and the camp restarts from
        // scratch), the median is the mechanism's real time.
        int[] relearnTimes = new int[6];
        for (int k = 0; k < 6; k++) {
            Sim s = Sim.create(101 + k, 0);
            s.knowledge.setLevel(1, Knowledge.Craft.NAVIGATION, 25); // Maya watched Frank
            s.die(s.getPerson(0), Types.DeathCause.INJURY, "test death");
            relearnTimes[k] = daysToKnows(s, 1, Knowledge.Craft.NAVIGATION, 200);
            System.out.println("  INFO relearning seed " + (101 + k) + ": " + relearnTimes[k] + " days");
        }
        java.util.Arrays.sort(relearnTimes);
        int relearnDays = (relearnTimes[2] + relearnTimes[3]) / 2;
        System.out.println("  INFO relearning from partial 25: median " + relearnDays + " days");
        check(relearnDays > 10 && relearnDays <= 120,
                "relearning from partial takes weeks, not days or years (median " + relearnDays + " days)");

        // --- 8. Relearning from scratch: far slower -----------------------
        Sim s8 = Sim.create(8, 0);
        s8.die(s8.getPerson(0), Types.DeathCause.INJURY, "test death"); // Frank dies, nobody holds any navigation
        s8.advance(Sim.DAY_MINUTES * 150);
        double bestNav = s8.knowledge.maxLivingLevel(s8, Knowledge.Craft.NAVIGATION);
        System.out.println("  INFO from-scratch navigation after 150 days: best level " + bestNav);
        check(bestNav < Knowledge.KNOWS_AT, "from scratch, nobody knows navigation after 150 days (best " + bestNav + ")");
        check(s8.knowledge.status(s8, Knowledge.Craft.NAVIGATION) != Knowledge.Status.KNOWN,
                "from scratch, navigation still not KNOWN after 150 days");

        // --- 9. Teaching transfers knowledge, far faster than relearning --
        Sim s9 = Sim.create(9, 0);
        s9.knowledge.setLevel(0, Knowledge.Craft.NAVIGATION, 80); // Frank teaches
        Person maya = s9.getPerson(1);
        int lessons = 0;
        while (s9.knowledge.level(1, Knowledge.Craft.NAVIGATION) < Knowledge.KNOWS_AT && lessons < 20) {
            Knowledge.noteTaught(s9, s9.getPerson(0), maya, Types.Skill.CLIMBING); // wrong skill: no craft
            Knowledge.noteTaught(s9, s9.getPerson(0), maya, null);
            lessons++;
        }
        check(s9.knowledge.level(1, Knowledge.Craft.NAVIGATION) < Knowledge.KNOWS_AT,
                "noteTaught with an unmapped skill teaches nothing (still "
                + s9.knowledge.level(1, Knowledge.Craft.NAVIGATION) + ")");
        // NAVIGATION has no mapped skill, so teach it via the craft path the
        // TEACH activity uses for a mapped craft instead: TOOL_MAKING.
        s9.knowledge.setLevel(0, Knowledge.Craft.TOOL_MAKING, 80);
        Person learner = s9.getPerson(1);
        int teachLessons = 0;
        while (s9.knowledge.level(1, Knowledge.Craft.TOOL_MAKING) < Knowledge.KNOWS_AT && teachLessons < 20) {
            Knowledge.noteTaught(s9, s9.getPerson(0), learner, Types.Skill.TOOL_MAKING);
            teachLessons++;
        }
        System.out.println("  INFO teaching tool-making to knowing took " + teachLessons + " lessons");
        check(teachLessons >= 1 && teachLessons <= 12,
                "a teacher brings a student to knowing in <=12 lessons (got " + teachLessons + ")");
        check(teachLessons < relearnDays,
                "teaching (" + teachLessons + " lessons) beats relearning (" + relearnDays + " days)");
        check(s9.knowledge.lessonsGiven == teachLessons, "lessons counted");

        // --- 10. Teaching a partial copy spreads only a partial copy ------
        Sim s10 = Sim.create(10, 0);
        s10.knowledge.setLevel(0, Knowledge.Craft.TOOL_MAKING, 30); // Frank only half-knows it
        Knowledge.noteTaught(s10, s10.getPerson(0), s10.getPerson(1), Types.Skill.TOOL_MAKING);
        double taught = s10.knowledge.level(1, Knowledge.Craft.TOOL_MAKING);
        check(taught > 0 && taught <= 30,
                "partial teaching spreads only a partial copy (got " + taught + ", cap 30)");

        // --- 11. A book teaches a reader back to knowing ------------------
        Sim s11 = Sim.create(11, 0);
        s11.die(s11.getPerson(6), Types.DeathCause.INJURY, "test death"); // Grace dies, book remains
        int bookDays = -1;
        for (int d = 0; d < 120; d++) {
            if (s11.knowledge.status(s11, Knowledge.Craft.PLANT_KNOWLEDGE) == Knowledge.Status.KNOWN) {
                bookDays = d;
                break;
            }
            s11.advance(Sim.DAY_MINUTES);
        }
        System.out.println("  INFO book-taught plant knowledge back in " + bookDays + " days");
        check(bookDays > 0 && bookDays <= 90,
                "a book teaches someone back to knowing within 90 days (got " + bookDays + ")");

        // --- 12. Grace cannot read without her glasses --------------------
        Sim s12 = Sim.create(12, 0);
        Person grace = s12.getPerson(6);
        grace.hasGlasses = false;
        s12.knowledge.setLevel(6, Knowledge.Craft.MEDICINE, 0);
        // The first-aid manual's reader must not be Grace now.
        s12.advance(Sim.DAY_MINUTES);
        check(s12.knowledge.level(6, Knowledge.Craft.MEDICINE) == 0,
                "Grace without glasses gains nothing from the first-aid manual in a day (got "
                + s12.knowledge.level(6, Knowledge.Craft.MEDICINE) + ")");

        // --- 13. Medicine loss makes wound care weaker --------------------
        Sim s13 = Sim.create(13, 0);
        s13.die(s13.getPerson(6), Types.DeathCause.INJURY, "test death");
        // Destroy the first-aid manual too, so medicine is truly lost.
        Knowledge.Book med = s13.knowledge.bookFor(Knowledge.Craft.MEDICINE);
        if (med != null) med.condition = 0;
        s13.advance(Sim.DAY_MINUTES * 2);
        check(s13.knowledge.status(s13, Knowledge.Craft.MEDICINE) == Knowledge.Status.LOST,
                "medicine LOST after Grace dies and the manual rots");
        checkEq(Knowledge.treatmentRelief(s13, s13.getPerson(1)), 2.0,
                "wound relief 2.0 when medicine is lost (was 5.0)");

        // --- 14. Round-trip + migration ------------------------------------
        Sim s14 = Sim.create(14, 0);
        s14.advance(Sim.DAY_MINUTES * 30);
        String json = s14.toJson();
        Sim loaded = Sim.fromJson(json);
        checkEq(loaded.knowledge.level(8, Knowledge.Craft.TOOL_MAKING),
                s14.knowledge.level(8, Knowledge.Craft.TOOL_MAKING),
                "round-trip keeps Marcus tool knowledge");
        check(loaded.knowledge.books.size() == s14.knowledge.books.size(), "round-trip keeps books");
        loaded.advance(Sim.DAY_MINUTES);
        check(loaded.aliveCount() == s14.aliveCount(), "reloaded world advances a day");
        // v1.5-format save: strip the knowledge key entirely.
        Map<String, Object> stripped = Json.parseObject(json);
        stripped.remove("knowledge");
        Sim migrated = Sim.fromJson(Json.stringify(stripped));
        checkEq(migrated.knowledge.level(8, Knowledge.Craft.TOOL_MAKING), 55,
                "v1.5 save (no knowledge key) seeds Marcus tool knowledge 55");
        check(migrated.knowledge.books.size() == 3, "v1.5 save seeds the 3 books");
        migrated.advance(Sim.DAY_MINUTES);
        check(true, "migrated world advances a day");

        // --- 15. Determinism ----------------------------------------------
        Sim da = Sim.create(42, 0);
        da.advance(Sim.DAY_MINUTES * 30);
        Sim db = Sim.create(42, 0);
        db.advance(Sim.DAY_MINUTES * 30);
        check(da.toJson().equals(db.toJson()), "same seed, 30 days: byte-identical JSON");

        // --- 16. 24h catch-up cost -----------------------------------------
        Sim s16 = Sim.create(16, 0);
        long t0 = System.nanoTime();
        s16.advance(Sim.DAY_MINUTES);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("  INFO 24h catch-up: " + ms + " ms");
        check(ms < 1000, "24h catch-up under 1s (got " + ms + " ms)");

        System.out.println("== ProbeV16Knowledge: live multi-seed ==");
        int totalLosses = 0, totalRecovered = 0, totalBooksLost = 0, totalLessons = 0;
        int totalDangerous = 0, totalPartial = 0, seedsWithLoss = 0;
        int aliveMin = 99, aliveMax = 0;
        for (int seed = 11; seed <= 20; seed++) {
            Sim sim = Sim.create(seed, 0);
            sim.advance(Sim.DAY_MINUTES * 365);
            int losses = sim.knowledge.lossesLogged;
            totalLosses += losses;
            totalRecovered += sim.knowledge.craftsRecovered;
            totalBooksLost += sim.knowledge.booksLost;
            totalLessons += sim.knowledge.lessonsGiven;
            totalDangerous += sim.knowledge.relearnDangerous;
            totalPartial += sim.knowledge.partialRetentions;
            if (losses > 0) seedsWithLoss++;
            aliveMin = Math.min(aliveMin, sim.aliveCount());
            aliveMax = Math.max(aliveMax, sim.aliveCount());
            System.out.println("  seed " + seed + ": alive " + sim.aliveCount() + "/" + sim.people.size()
                    + ", losses " + losses + ", recovered " + sim.knowledge.craftsRecovered
                    + ", booksLost " + sim.knowledge.booksLost + ", lessons " + sim.knowledge.lessonsGiven
                    + ", dangerousRelearns " + sim.knowledge.relearnDangerous);
        }
        System.out.println("  TOTALS 10 seeds x 365d: losses " + totalLosses + ", recovered " + totalRecovered
                + ", booksLost " + totalBooksLost + ", lessonsGiven " + totalLessons
                + ", dangerousRelearns " + totalDangerous + ", partialRetentions " + totalPartial
                + ", seeds with a loss " + seedsWithLoss + "/10, alive range " + aliveMin + "-" + aliveMax);
        check(totalLosses >= 1, "live runs: at least one knowledge loss in 10 seeds x 365d (got " + totalLosses + ")");
        check(aliveMin >= 1, "live runs: no seed wiped out (min alive " + aliveMin + ")");

        System.out.println(failures == 0 ? "ALL CHECKS PASSED" : failures + " CHECKS FAILED");
        if (failures > 0) System.exit(1);
    }
}

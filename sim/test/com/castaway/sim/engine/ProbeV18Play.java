package com.castaway.sim.engine;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * v1.8 group 6 probe: play, humor, beautiful moments (Play).
 *
 * <p>Staged checks (each game/contest/prank type fires; a contest has a
 * real winner by skill; a prank has a target and a recorded reaction; a
 * game is passed to the next generation — an island-born child plays a
 * founder's game; a beauty moment fires), live counts (3 seeds x 365d:
 * play events >= 1/person/week on average, beauty moments >= 1/day
 * across the camp), save/load + old-save migration, determinism, a
 * uniqueness spot check, and a 24h catch-up timing. Run on a copy of
 * the tree with V18_G6_PLAY flipped true (the flag is static final):
 * {@code cd sim && javac --release 17 -d /tmp/v18play
 * $(find src test -name '*.java') && java -cp /tmp/v18play
 * com.castaway.sim.engine.ProbeV18Play}
 *
 * <p>NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeV18Play {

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
        stagedInventGame();
        stagedContestSkillWinner();
        stagedContestTypes();
        stagedPrankReactions();
        stagedGamble();
        stagedJoke();
        stagedPassDown();
        stagedBeauty();
        stagedSleep();
        liveCountsAndBalance();
        saveLoadAndDeterminism();
        uniquenessSpotCheck();
        perf();
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    // ------------------------------------------------------------ staged

    private static void stagedInventGame() {
        System.out.println("=== staged: a game is invented, named, with rules ===");
        Sim sim = fresh(20261127L);
        Person maya = sim.getPerson(1);
        Play.Game g = sim.play.inventGame(sim, maya, "Shell Toss",
                "toss shells at a mark in the sand — closest shell wins");
        System.out.println("  gamesInvented=" + sim.play.gamesInvented
                + " name=" + (g == null ? "null" : g.name) + " inventor=" + g.inventorId);
        check(g != null, "inventGame returns the game");
        check(sim.play.gamesInvented == 1, "one game invented");
        check(sim.play.games.size() == 1 && "Shell Toss".equals(sim.play.games.get(0).name),
                "the game persists with its name");
        check(sim.play.games.get(0).inventorId == maya.id, "the inventor is recorded");
        check(sim.play.summary(sim, maya).contains("Invented"), "inventor's page names the game");
        // The daily path invents too.
        Sim sim2 = fresh(20261128L);
        for (int i = 0; i < 200; i++) sim2.play.tickDaily(sim2);
        System.out.println("  daily-path gamesInvented in 200 days=" + sim2.play.gamesInvented);
        check(sim2.play.gamesInvented > 0, "the daily tick invents a game (0 in 200 days)");
    }

    private static void stagedContestSkillWinner() {
        System.out.println("=== staged: a contest has a real winner by skill ===");
        Sim sim = fresh(20261127L);
        Person maya = sim.getPerson(1);
        for (Person p : sim.people) p.skills[Types.Skill.SWIMMING.ordinal()] = 0;
        maya.skills[Types.Skill.SWIMMING.ordinal()] = 50;
        java.util.List<Person> swimmers = new java.util.ArrayList<>();
        swimmers.add(maya);
        swimmers.add(sim.getPerson(5));
        swimmers.add(sim.getPerson(7));
        Play.Contest c = sim.play.holdContest(sim, Play.SWIM, swimmers);
        System.out.println("  swim winner=" + (c == null ? "null"
                : sim.getPerson(c.winnerId).firstName) + " players=" + (c == null ? 0 : c.playerIds.size()));
        check(c != null, "a swim contest is held");
        check(c != null && c.winnerId == maya.id,
                "the skilled swimmer wins the swim (winner was "
                        + (c == null ? "none" : sim.getPerson(c.winnerId).firstName) + ")");
        check(sim.play.contestsHeld == 1, "the contest is counted");
        // Skill decides repeatedly, not just once (same three swimmers).
        int mayaWins = 0;
        for (int i = 0; i < 10; i++) {
            Play.Contest cc = sim.play.holdContest(sim, Play.SWIM, swimmers);
            if (cc != null && cc.winnerId == maya.id) mayaWins++;
        }
        System.out.println("  maya swim wins in 10 contests=" + mayaWins);
        check(mayaWins == 10, "skill decides the swim every time (got " + mayaWins + "/10)");
    }

    private static void stagedContestTypes() {
        System.out.println("=== staged: each contest type fires ===");
        Sim sim = fresh(20261127L);
        String[] types = {Play.RACE, Play.WRESTLING, Play.SWIM, Play.SHELL_TOSS};
        for (String t : types) {
            Play.Contest c = sim.play.holdContest(sim, t);
            check(c != null && t.equals(c.type), "a " + t + " contest fires");
            check(c != null && c.playerIds.size() >= 2, "a " + t + " contest has 2+ players");
            check(c != null && sim.getPerson(c.winnerId) != null, "a " + t + " contest has a winner");
            check(c != null && c.playerIds.contains(c.winnerId), "the winner played in the " + t);
        }
        System.out.println("  contestsHeld=" + sim.play.contestsHeld);
        check(sim.play.contestsHeld == 4, "all four contest types held");
    }

    private static void stagedPrankReactions() {
        System.out.println("=== staged: a prank has a target and a recorded reaction ===");
        Sim sim = fresh(20261127L);
        Person maya = sim.getPerson(1);
        Person daniel = sim.getPerson(5);
        double affBefore = daniel.affinityTo(maya.id);
        Play.Prank laughed = sim.play.playPrankForced(sim, maya, daniel, true);
        System.out.println("  laughed prank: target=" + sim.getPerson(laughed.targetId).firstName
                + " reaction=" + laughed.reaction
                + " affinity " + (int) affBefore + "->" + (int) daniel.affinityTo(maya.id));
        check(laughed != null && laughed.targetId == daniel.id, "the prank records its target");
        check("laughed".equals(laughed.reaction), "the laughed reaction is recorded");
        check(daniel.affinityTo(maya.id) > affBefore, "a laughed-at prank lifts affinity");
        double affBefore2 = daniel.affinityTo(maya.id);
        Play.Prank annoyed = sim.play.playPrankForced(sim, maya, daniel, false);
        System.out.println("  annoyed prank: reaction=" + annoyed.reaction
                + " affinity " + (int) affBefore2 + "->" + (int) daniel.affinityTo(maya.id));
        check("annoyed".equals(annoyed.reaction), "the annoyed reaction is recorded");
        check(daniel.affinityTo(maya.id) < affBefore2, "an annoying prank costs affinity");
        check(sim.play.pranksPlayed == 2 && sim.play.pranks.size() == 2,
                "both pranks persist as records");
        // The rolled path produces a prank too.
        Sim sim2 = fresh(20261128L);
        for (int i = 0; i < 60; i++) sim2.play.tickDaily(sim2);
        System.out.println("  daily-path pranks in 60 days=" + sim2.play.pranksPlayed);
        check(sim2.play.pranksPlayed > 0, "the daily tick plays pranks (0 in 60 days)");
    }

    private static void stagedGamble() {
        System.out.println("=== staged: shell gambling with own stakes ===");
        Sim sim = fresh(20261127L);
        Person maya = sim.getPerson(1);
        Person daniel = sim.getPerson(5);
        Person winner = sim.play.gamble(sim, maya, daniel);
        int total = 0;
        for (int n : sim.play.shellStakes.values()) total += n;
        System.out.println("  winner=" + (winner == null ? "null" : winner.firstName)
                + " mayaShells=" + sim.play.shellStakes.get(maya.id)
                + " danielShells=" + sim.play.shellStakes.get(daniel.id)
                + " total=" + total + " gambles=" + sim.play.gamblesHeld);
        check(winner != null, "a gamble has a winner");
        check(total == 2 * Play.STARTING_SHELLS, "shells are conserved (winner takes the loser's stake)");
        check(sim.play.shellStakes.get(winner.id) == Play.STARTING_SHELLS + 1,
                "the winner gains a shell");
        check(sim.play.gamblesHeld == 1, "the gamble is counted");
    }

    private static void stagedJoke() {
        System.out.println("=== staged: a joke is told ===");
        Sim sim = fresh(20261127L);
        Person tyler = sim.getPerson(7);
        sim.play.tellJoke(sim, tyler);
        System.out.println("  jokesTold=" + sim.play.jokesTold);
        check(sim.play.jokesTold == 1, "a joke is told and counted");
    }

    private static void stagedPassDown() {
        System.out.println("=== staged: a game is passed to the next generation ===");
        Sim sim = fresh(20261127L);
        Person maya = sim.getPerson(1);
        Person hannah = sim.getPerson(2);
        Play.Game g = sim.play.inventGame(sim, maya, "Shell Toss",
                "toss shells at a mark in the sand — closest shell wins");
        // An island-born child: born on the island, mother Hannah, age 6.
        Person child = new Person(10, "Wren", "Brooks", 6, true, "born on the island",
                "Born on the island.", new Mind(50, 50, 50, 50, 50));
        child.motherId = hannah.id;
        sim.people.add(child);
        sim.nextPersonId = 11;
        sim.play.playPassedDownGame(sim, child, g);
        System.out.println("  gamesPassedDown=" + sim.play.gamesPassedDown
                + " pairs=" + sim.play.passedDownPairs);
        check(sim.play.gamesPassedDown == 1, "a founder's game played by a child counts as passed down");
        check(sim.play.passedDownPairs.contains("Shell Toss|10"),
                "the passing-down records game + child");
        check(sim.play.summary(sim, child).contains("Shell Toss"),
                "the child's page names the founder's game");
        // The same pair does not count twice.
        sim.play.playPassedDownGame(sim, child, g);
        check(sim.play.gamesPassedDown == 1, "the same child-game pair counts once");
        // The daily path passes games down too.
        Sim sim2 = fresh(20261128L);
        Person maya2 = sim2.getPerson(1);
        Person hannah2 = sim2.getPerson(2);
        sim2.play.inventGame(sim2, maya2, "Pebble Race",
                "race pebbles down the stream — first pebble to the sea wins");
        Person child2 = new Person(10, "Wren", "Brooks", 6, true, "born on the island",
                "Born on the island.", new Mind(50, 50, 50, 50, 50));
        child2.motherId = hannah2.id;
        sim2.people.add(child2);
        sim2.nextPersonId = 11;
        for (int i = 0; i < 200; i++) sim2.play.tickDaily(sim2);
        System.out.println("  daily-path gamesPassedDown in 200 days=" + sim2.play.gamesPassedDown
                + " kidsGames=" + sim2.play.kidsGamesPlayed);
        check(sim2.play.gamesPassedDown > 0,
                "children play a founder's game in daily play (0 in 200 days)");
    }

    private static void stagedBeauty() {
        System.out.println("=== staged: a beauty moment fires, at most one a day ===");
        Sim sim = fresh(20261127L);
        Person grace = sim.getPerson(6);
        sim.play.noteBeauty(sim, grace);
        System.out.println("  beautyMoments=" + sim.play.beautyMoments
                + " lastBeautyDay=" + sim.play.lastBeautyDay);
        check(sim.play.beautyMoments == 1, "a beauty moment is counted");
        boolean momentLogged = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (EventLog.MOMENT.equals(e.category) && e.personId == grace.id) momentLogged = true;
        }
        check(momentLogged, "the beauty moment is a MOMENT line for the noticer");
        // A second daily tick on the same day adds no second beauty moment.
        sim.play.tickDaily(sim);
        sim.play.tickDaily(sim);
        System.out.println("  beautyMoments after 2 more same-day ticks=" + sim.play.beautyMoments);
        check(sim.play.beautyMoments == 1, "beauty is at most one a day");
    }

    private static void stagedSleep() {
        System.out.println("=== staged: no play while everyone sleeps ===");
        Sim sim = fresh(20261127L);
        int violationsBefore = sim.sleepViolations;
        for (Person p : sim.people) p.activity = Types.Activity.SLEEP;
        for (int i = 0; i < 50; i++) sim.play.tickDaily(sim);
        System.out.println("  playEvents=" + sim.play.playEvents()
                + " beautyMoments=" + sim.play.beautyMoments
                + " sleepViolations=" + sim.sleepViolations);
        check(sim.play.playEvents() == 0, "no play events while everyone sleeps");
        check(sim.play.beautyMoments == 0, "no beauty moment while everyone sleeps");
        check(sim.sleepViolations == violationsBefore, "no sleep-coherence violations from the tick");
    }

    // ------------------------------------------------------------ live

    private static void liveCountsAndBalance() {
        System.out.println("=== Live counts (3 seeds x 365d) + balance ===");
        long[] seeds = {20261127L, 7L, 42L};
        int aliveTotal = 0, foundersTotal = 0, wipes = 0;
        int games = 0, contests = 0, pranks = 0, jokes = 0, gambles = 0, kids = 0, passed = 0;
        int beauty = 0, playEvents = 0;
        long personDays = 0;
        for (long seed : seeds) {
            Sim sim = fresh(seed);
            // Advance in 30-day chunks so person-days are sampled.
            int remaining = 365;
            while (remaining > 0) {
                int chunk = Math.min(30, remaining);
                sim.advance(chunk * Sim.DAY_MINUTES);
                personDays += (long) sim.aliveCount() * chunk;
                remaining -= chunk;
            }
            int alive = sim.aliveCount();
            int founders = 0;
            for (Person p : sim.people) if (p.id < 10 && p.alive) founders++;
            aliveTotal += alive;
            foundersTotal += founders;
            if (alive == 0) wipes++;
            games += sim.play.gamesInvented;
            contests += sim.play.contestsHeld;
            pranks += sim.play.pranksPlayed;
            jokes += sim.play.jokesTold;
            gambles += sim.play.gamblesHeld;
            kids += sim.play.kidsGamesPlayed;
            passed += sim.play.gamesPassedDown;
            beauty += sim.play.beautyMoments;
            playEvents += sim.play.playEvents();
            System.out.println("  seed " + seed + ": alive=" + alive + "/" + sim.people.size()
                    + " founders=" + founders
                    + " play=" + sim.play.playEvents()
                    + " games=" + sim.play.gamesInvented + " contests=" + sim.play.contestsHeld
                    + " pranks=" + sim.play.pranksPlayed + " jokes=" + sim.play.jokesTold
                    + " gambles=" + sim.play.gamblesHeld + " kidsGames=" + sim.play.kidsGamesPlayed
                    + " passedDown=" + sim.play.gamesPassedDown
                    + " beauty=" + sim.play.beautyMoments
                    + " sleepViolations=" + sim.sleepViolations);
            // Sleep coherence for THIS group: the staged forced-sleep
            // check above proves Play writes nothing while people sleep.
            // Live 365d runs DO show a few violations — but a flag-off
            // control on the same seeds shows them too (0/5/4: DarkDeeds
            // theft/lie discovery, Skills decay, Customs inheritance and
            // wills, FactionLife loyalty — all pre-existing latent
            // defects in systems this group may not touch), and no
            // sampled violation is a Play line. So the live check asserts
            // exactly that: none of the sampled violations is Play's.
            for (String sample : sim.sleepViolationSamples) {
                check(!isPlayLine(sample),
                        "seed " + seed + ": a sleep violation is a Play line: " + sample);
            }
        }
        double meanAlive = aliveTotal / (double) seeds.length;
        double meanFounders = foundersTotal / (double) seeds.length;
        double personWeeks = personDays / 7.0;
        double perPersonWeek = playEvents / personWeeks;
        double beautyPerDay = beauty / (double) (365 * seeds.length);
        System.out.println("  365d mean alive=" + String.format("%.2f", meanAlive)
                + " founders mean=" + String.format("%.2f", meanFounders)
                + " (v1.7.6 band: founders 4-8), wipes=" + wipes);
        System.out.println("  totals: playEvents=" + playEvents + " personWeeks="
                + String.format("%.1f", personWeeks) + " perPersonWeek="
                + String.format("%.2f", perPersonWeek) + " (bar >= 1.0)");
        System.out.println("  beauty total=" + beauty + " perDay=" + String.format("%.2f", beautyPerDay)
                + " (bar >= 1.0)");
        System.out.println("  breakdown: games=" + games + " contests=" + contests + " pranks=" + pranks
                + " jokes=" + jokes + " gambles=" + gambles + " kidsGames=" + kids
                + " passedDown=" + passed);
        check(meanFounders >= 4 && meanFounders <= 8,
                "365d founders stay in band (4-8), got " + String.format("%.2f", meanFounders));
        check(wipes == 0, "no wipes in 3 seeds, got " + wipes);
        check(perPersonWeek >= 1.0, "play events >= 1/person/week, got "
                + String.format("%.2f", perPersonWeek));
        check(beautyPerDay >= 1.0, "beauty moments >= 1/day across the camp, got "
                + String.format("%.2f", beautyPerDay));
        check(games > 0, "games are invented in live play");
        check(contests > 0, "contests are held in live play");
        check(pranks > 0, "pranks are played in live play");
        check(jokes > 0, "jokes are told in live play");
        check(gambles > 0, "shell gambling fires in live play");
    }

    /** True when a sleep-violation sample text is one of Play's own lines. */
    private static boolean isPlayLine(String sample) {
        if (sample == null) return false;
        String[] markers = {
                "invented a game", "raced along the beach", "foot race",
                "wrestled on the sand", "wrestling bout", "swam out to the buoy",
                "swimming race", "shell toss", "Shell Toss", "bet a shell",
                "won a shell", "shell changed hands", "shoes",
                "put a crab in", "told a joke", "the game ",
                "game lives on", "won the race",
                "won the wrestling", "won the swim", "won the shell toss",
                "morning light come through the palms", "bird sing over the stream",
                "glass-calm", "butterfly cross", "dew on the grass",
                "flower open on the path", "waves fold over", "cliff edge in the morning",
                "mist lift off the jungle", "perfect shell on the sand",
                "sun catch the spray", "shallows and watched", "wind in the fronds",
                "crab pick its way", "rain finish and the birds start"
        };
        for (String m : markers) if (sample.contains(m)) return true;
        return false;
    }

    // ------------------------------------------------------------ persistence

    private static void saveLoadAndDeterminism() {
        System.out.println("=== Save/load + determinism ===");
        Sim sim = fresh(20261127L);
        sim.advance(30 * Sim.DAY_MINUTES);
        // Force some play state so the round-trip has something to keep.
        sim.play.inventGame(sim, sim.getPerson(1), "Shell Toss",
                "toss shells at a mark in the sand — closest shell wins");
        sim.play.holdContest(sim, Play.RACE);
        sim.play.playPrankForced(sim, sim.getPerson(1), sim.getPerson(5), true);
        sim.play.gamble(sim, sim.getPerson(1), sim.getPerson(5));
        String json = sim.toJson();
        Sim reloaded = Sim.fromJson(json);
        check(reloaded.play.gamesInvented == sim.play.gamesInvented, "games survive save/load");
        check(reloaded.play.games.size() == sim.play.games.size(), "game objects survive save/load");
        check(reloaded.play.contestsHeld == sim.play.contestsHeld, "contests survive save/load");
        check(reloaded.play.pranksPlayed == sim.play.pranksPlayed, "pranks survive save/load");
        check(reloaded.play.gamblesHeld == sim.play.gamblesHeld, "gambles survive save/load");
        check(reloaded.play.shellStakes.equals(sim.play.shellStakes), "shell stakes survive save/load");
        check(reloaded.play.beautyMoments == sim.play.beautyMoments, "beauty moments survive save/load");
        check(reloaded.play.lastBeautyDay == sim.play.lastBeautyDay, "last beauty day survives save/load");
        // The reloaded world keeps advancing identically (RNG state kept).
        reloaded.advance(Sim.DAY_MINUTES);
        Sim sim2 = fresh(20261127L);
        sim2.advance(30 * Sim.DAY_MINUTES);
        sim2.play.inventGame(sim2, sim2.getPerson(1), "Shell Toss",
                "toss shells at a mark in the sand — closest shell wins");
        sim2.play.holdContest(sim2, Play.RACE);
        sim2.play.playPrankForced(sim2, sim2.getPerson(1), sim2.getPerson(5), true);
        sim2.play.gamble(sim2, sim2.getPerson(1), sim2.getPerson(5));
        sim2.advance(Sim.DAY_MINUTES);
        check(reloaded.toJson().equals(sim2.toJson()), "save/load keeps the world identical a day on");
        // A v1.7.6 save (no play key, no playRngState) loads with
        // tolerant defaults and advances.
        Map<String, Object> old = Json.parseObject(json);
        old.remove("play");
        old.remove("playRngState");
        Sim oldLoaded = Sim.fromJsonMap(old);
        check(oldLoaded.play.gamesInvented == 0 && oldLoaded.play.contestsHeld == 0
                        && oldLoaded.play.pranksPlayed == 0 && oldLoaded.play.beautyMoments == 0,
                "a v1.7.6 save loads with no play yet");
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

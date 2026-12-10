package com.castaway.sim.engine;

import java.util.HashSet;
import java.util.Set;

/**
 * v1.8.8 gate probe: proves the SHIPPED build is the Codex conformance
 * release — all seven v1.7 groups and six of the seven v1.8 groups
 * (G7 GreatWorks, G6 Play, G5 MindDepths, G2 SkyTime, G3 Arrivals,
 * G4 Ecology softened) actually move in live play, plus the fix
 * releases' own mechanisms (joint raft work, survival instincts,
 * jitter, run variety) — and that G1 Civilization stays GATED: the
 * v1.8.8 release is conformance + real speed controls only, and G1
 * re-queues after it. The G1 coordinator's version of this probe
 * (asserting G1 ships) is preserved at
 * suite-v188-g1-partial/ProbeV188Gate-G1.java for when G1 re-queues.
 *
 * <p>NOT shipped in the APK — lives in sim/test/. Run:
 * {@code cd sim && javac --release 17 -d /tmp/v18gate
 * $(find src test -name '*.java') && java -cp /tmp/v18gate
 * com.castaway.sim.engine.ProbeV188Gate}
 *
 * <p>When a group ships as v1.8.x, its flag flips to true in Sim.java
 * AND its assertions move out of gatedZero() into a "moves" check here
 * — the flag assertions below fail loudly if the two ever drift apart.
 */
public final class ProbeV188Gate {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 00:00 UTC (kept from v1.8.0/v1.8.1 gates — the balance bars below were measured on it)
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
        flags();
        Sim probe = fresh(7L);
        long before = probe.elapsedMinutes;
        probe.advanceToNow(START_EPOCH + 60L * 60_000L);
        check(probe.elapsedMinutes == before + 60,
                "fresh world runs at real-time 1x (60 wall-min = 60 sim-min, got "
                        + (probe.elapsedMinutes - before) + ")");
        Sim s30 = fresh(20261127L);
        s30.advance(30 * Sim.DAY_MINUTES);
        System.out.println("=== gated groups stay at zero (30d, seed 20261127) ===");
        gatedZero(s30);
        System.out.println("  alive=" + aliveCount(s30) + " logDups=" + countDups(s30));
        check(countDups(s30) == 0, "uniqueness: 0 exact duplicate log lines in 30d");
        check(aliveCount(s30) >= 9, "30d balance: at least 9 alive (got " + aliveCount(s30) + ")");

        Sim s365 = fresh(42L);
        s365.advance(365 * Sim.DAY_MINUTES);
        System.out.println("=== gated groups stay at zero (365d, seed 42) ===");
        gatedZero(s365);
        System.out.println("=== shipped groups move (365d, seed 42) ===");
        shippedMove(s365);
        System.out.println("  alive=" + aliveCount(s365) + " foundersAlive=" + foundersAliveCount(s365)
                + " logDups=" + countDups(s365));
        check(countDups(s365) == 0, "uniqueness: 0 exact duplicate log lines in 365d");
        // Single-seed range, NOT the mean band: the 5-8 band is the
        // 10-seed mean (Balance10). A single seed at 4 is established
        // variance. The range applies to FOUNDERS (ids 0-9) — births
        // and far-island strangers can push total alive above 8 on a
        // healthy seed, and that growth is the sim working, not a
        // too-gentle colony (v1.7.2/v1.7.5 correction).
        check(foundersAliveCount(s365) >= 4 && foundersAliveCount(s365) <= 8,
                "365d single-seed founders alive in 4-8 (got " + foundersAliveCount(s365)
                        + " of 10 founders, " + aliveCount(s365) + " total alive)");

        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    private static void flags() {
        System.out.println("=== release flags (Sim.java) ===");
        check(Sim.V17_G1_ENDS_OF_LIFE, "G1 EndsOfLife flag is true");
        check(Sim.V17_G2_FAITH_ART, "G2 FaithArt flag is true");
        check(Sim.V17_G3_LIVELIHOOD, "G3 Livelihood flag is true");
        check(Sim.V17_G4_ISLAND_PAST, "G4 IslandPast flag is true");
        check(Sim.V17_G5_NIGHT_SENSES, "G5 NightSenses flag is true");
        check(Sim.V17_G6_LOVE_GRIEF_POWER, "G6 LoveGriefPower flag is true");
        check(Sim.V17_G7_BEYOND_ISLAND, "G7 BeyondIsland flag is true");
        check(Sim.V18_G7_GREAT_WORKS, "G7 GreatWorks flag is true"); // v1.8.0 shipped
        check(Sim.V18_G6_PLAY, "G6 Play flag is true"); // v1.8.1 shipped
        check(Sim.V18_G5_MIND_DEPTHS, "G5 MindDepths flag is true"); // v1.8.3 shipped
        check(Sim.V18_G2_SKY_TIME, "G2 SkyTime flag is true"); // v1.8.4 shipped
        check(Sim.V18_G3_ARRIVALS, "G3 Arrivals flag is true"); // v1.8.5 shipped
        check(Sim.V18_G4_ECOLOGY, "G4 Ecology flag is true"); // v1.8.7 ships (softened)
        check(!Sim.V18_G1_CIVILIZATION, "G1 Civilization flag is false (re-queues after v1.8.8)");
    }

    /** Every gated group's tick-driven state must be exactly zero.
     *  v1.8.8: only G1 Civilization remains gated — its UI is wired
     *  behind the flag and its tick never runs, so every counter below
     *  must read zero in live play. */
    private static void gatedZero(Sim sim) {
        check(sim.civilization.lawsWritten == 0, "G1 gated: lawsWritten=0");
        check(sim.civilization.marketTrades == 0, "G1 gated: marketTrades=0");
        check(sim.civilization.festivalsHeld == 0, "G1 gated: festivalsHeld=0");
        check(sim.civilization.specialistsNamed == 0, "G1 gated: specialistsNamed=0");
        check(sim.civilization.treatiesSigned == 0, "G1 gated: treatiesSigned=0");
        check(sim.civilization.tributeCollected == 0, "G1 gated: tributeCollected=0");
        check(sim.civilization.tributeSpent == 0, "G1 gated: tributeSpent=0");
        check(sim.civilization.schoolSessions == 0, "G1 gated: schoolSessions=0");
        check(sim.civilization.resentmentEvents == 0, "G1 gated: resentmentEvents=0");
    }

    /** The shipped groups must actually do things in live play. */
    private static void shippedMove(Sim sim) {
        // v1.7 groups (carried from ProbeV170Gate — they must keep moving).
        boolean v1 = !sim.endsOfLife.states.isEmpty()
                || sim.endsOfLife.playEvents > 0 || sim.endsOfLife.teachingEvents > 0
                || sim.endsOfLife.choresEvents > 0 || sim.endsOfLife.rebellions > 0
                || sim.endsOfLife.firstLoves > 0 || sim.endsOfLife.caregivingStarts > 0
                || sim.endsOfLife.caregivingActs > 0 || sim.endsOfLife.dementiaOnsets > 0
                || sim.endsOfLife.lastWordsCount > 0;
        check(v1, "v1.7 G1 moves");
        boolean v2 = sim.faithArt.prayers > 0 || sim.faithArt.carvingsMade > 0
                || sim.faithArt.songs > 0 || sim.faithArt.shrinesBuilt > 0;
        check(v2, "v1.7 G2 moves");
        boolean v3 = sim.livelihood.kilnsBuilt > 0 || sim.livelihood.potsFired > 0
                || sim.livelihood.harvests > 0
                || sim.livelihood.toolsByTierBone + sim.livelihood.toolsByTierShell
                        + sim.livelihood.toolsByTierMetal > 0;
        check(v3, "v1.7 G3 moves");
        boolean v6 = sim.loveGriefPower.courtshipsStarted > 0
                || sim.loveGriefPower.speeches > 0
                || sim.loveGriefPower.scapegoatings > 0
                || sim.loveGriefPower.unrequitedLoves > 0
                || sim.loveGriefPower.crossFactionLoves > 0
                || sim.loveGriefPower.forgiven + sim.loveGriefPower.revenges > 0
                || sim.loveGriefPower.remarriages > 0;
        check(v6, "v1.7 G6 moves");
        boolean v5 = !sim.nightSenses.states.isEmpty() || sim.nightSenses.watchNights > 0
                || sim.nightSenses.insomniaEvents > 0 || sim.nightSenses.nightSounds > 0;
        check(v5, "v1.7 G5 moves");
        boolean v7 = sim.beyondIsland.secondIslandSighted
                || sim.beyondIsland.canoeBuilt || sim.beyondIsland.canoeProgress > 0
                || sim.beyondIsland.tripsTaken > 0 || sim.beyondIsland.sightings > 0
                || sim.beyondIsland.smokeSightings + sim.beyondIsland.beachedCanoes
                        + sim.beyondIsland.messagesFound > 0
                || sim.beyondIsland.strangersArrived > 0;
        check(v7, "v1.7 G7 moves");
        boolean v4 = sim.islandPast.ruinsFound || !sim.islandPast.carvingsFound.isEmpty()
                || sim.islandPast.bonesFound > 0 || sim.islandPast.wreckPiecesFound > 0;
        check(v4, "v1.7 G4 moves");
        // v1.8.0: G7 GreatWorks.
        boolean g7 = sim.greatWorks.projectsStarted > 0 || sim.greatWorks.projectsCompleted > 0
                || sim.greatWorks.chronicleEntries > 0 || sim.greatWorks.capsulesSealed > 0
                || !sim.greatWorks.projects.isEmpty() || !sim.greatWorks.chronicleTexts.isEmpty();
        // v1.8.1: G6 Play.
        boolean g6 = sim.play.gamesInvented > 0 || sim.play.contestsHeld > 0
                || sim.play.pranksPlayed > 0 || sim.play.beautyMoments > 0
                || sim.play.gamesPassedDown > 0 || sim.play.jokesTold > 0
                || sim.play.kidsGamesPlayed > 0 || sim.play.gamblesHeld > 0
                || !sim.play.games.isEmpty() || !sim.play.contests.isEmpty()
                || !sim.play.pranks.isEmpty();
        check(g6, "G6 moves: games=" + sim.play.gamesInvented
                + " contests=" + sim.play.contestsHeld
                + " pranks=" + sim.play.pranksPlayed
                + " beauty=" + sim.play.beautyMoments
                + " passedDown=" + sim.play.gamesPassedDown
                + " jokes=" + sim.play.jokesTold
                + " kidsGames=" + sim.play.kidsGamesPlayed
                + " gambles=" + sim.play.gamblesHeld);
        check(g7, "G7 moves: started=" + sim.greatWorks.projectsStarted
                + " completed=" + sim.greatWorks.projectsCompleted
                + " chronicle=" + sim.greatWorks.chronicleEntries
                + " capsules=" + sim.greatWorks.capsulesSealed
                + " projects=" + sim.greatWorks.projects.size()
                + " texts=" + sim.greatWorks.chronicleTexts.size());
        // v1.8.3: G5 MindDepths.
        boolean g5 = sim.mindDepths.ptsdOnsets > 0 || sim.mindDepths.postpartumOnsets > 0
                || sim.mindDepths.schizophreniaOnsets > 0 || sim.mindDepths.bipolarOnsets > 0
                || sim.mindDepths.panics > 0 || sim.mindDepths.faithHealings > 0
                || sim.mindDepths.philosophers > 0 || sim.mindDepths.debates > 0
                || sim.mindDepths.schisms > 0 || sim.mindDepths.recoveries > 0
                || sim.mindDepths.scienceTests > 0;
        check(g5, "G5 moves: ptsd=" + sim.mindDepths.ptsdOnsets
                + " postpartum=" + sim.mindDepths.postpartumOnsets
                + " schizophrenia=" + sim.mindDepths.schizophreniaOnsets
                + " bipolar=" + sim.mindDepths.bipolarOnsets
                + " panics=" + sim.mindDepths.panics
                + " healings=" + sim.mindDepths.faithHealings
                + " philosophers=" + sim.mindDepths.philosophers
                + " debates=" + sim.mindDepths.debates
                + " schisms=" + sim.mindDepths.schisms
                + " recoveries=" + sim.mindDepths.recoveries
                + " science=" + sim.mindDepths.scienceTests);
        // v1.8.4: G2 SkyTime. Solstices are the reliable mover (two a
        // year, June day 171 and December day 354); meteors run ~3 a
        // year and eclipses/comets follow their schedules. The
        // navigator check reads the named counter, not the log.
        boolean g2 = sim.skyTime.eclipsesSeen > 0 || sim.skyTime.cometsSeen > 0
                || sim.skyTime.meteorShowers > 0 || sim.skyTime.solsticesHeld > 0
                || sim.skyTime.stormsSurvived > 0 || sim.skyTime.volcanoStirrings > 0
                || sim.skyTime.newLandFormed > 0 || sim.skyTime.navigatorsNamed > 0;
        check(g2, "G2 moves: eclipses=" + sim.skyTime.eclipsesSeen
                + " comets=" + sim.skyTime.cometsSeen
                + " meteors=" + sim.skyTime.meteorShowers
                + " solstices=" + sim.skyTime.solsticesHeld
                + " storms=" + sim.skyTime.stormsSurvived
                + " volcano=" + sim.skyTime.volcanoStirrings
                + " newLand=" + sim.skyTime.newLandFormed
                + " navigators=" + sim.skyTime.navigatorsNamed);
        // v1.8.7: G3 Arrivals (shipped v1.8.5). The first arrival is scheduled day
        // 350-364, so a 365d run must have fired exactly one arrival
        // event (one per seed in the worker's 10-seed live run). The
        // nextArrivalDay arm is the fallback signal the system is
        // ticking even if the event itself had not landed.
        boolean g3 = sim.arrivals.arrivalEvents > 0
                || sim.arrivals.survivorsArrived + sim.arrivals.tradersArrived
                        + sim.arrivals.researchersArrived + sim.arrivals.missionariesArrived > 0
                || sim.arrivals.nextArrivalDay > 0;
        check(g3, "G3 moves: events=" + sim.arrivals.arrivalEvents
                + " survivors=" + sim.arrivals.survivorsArrived
                + " traders=" + sim.arrivals.tradersArrived
                + " researchers=" + sim.arrivals.researchersArrived
                + " missionaries=" + sim.arrivals.missionariesArrived
                + " patrols=" + sim.arrivals.patrolsArrived
                + " nextArrivalDay=" + sim.arrivals.nextArrivalDay);
        // v1.8.7: G4 Ecology (shipped, softened). A single 365d seed
        // need not fire every system — rats are the reliable mover
        // (arrival chance 0.012/day, ~99% in a year) — so the move
        // check is any ecology counter nonzero, with the full counts
        // printed; the 10-seed live counts in ProbeV18Ecology are the
        // per-system proof (rats/bleach/turtles >= 1 over 3 seeds).
        boolean g4 = sim.ecology.ratArrivals > 0 || sim.ecology.invasiveArrivals > 0
                || sim.ecology.predatorEvents > 0 || sim.ecology.reefBleachings > 0
                || sim.ecology.turtleSeasons > 0 || sim.ecology.whalesBeached > 0
                || sim.ecology.reefGrowths > 0 || sim.ecology.rats > 0
                || sim.ecology.saplingsRegrown > 0;
        check(g4, "G4 moves: rats=" + sim.ecology.ratArrivals
                + " invasives=" + sim.ecology.invasiveArrivals
                + " predators=" + sim.ecology.predatorEvents
                + " bleach=" + sim.ecology.reefBleachings
                + " turtles=" + sim.ecology.turtleSeasons
                + " whales=" + sim.ecology.whalesBeached
                + " reefGrowth=" + sim.ecology.reefGrowths
                + " ratPop=" + String.format("%.1f", sim.ecology.rats)
                + " saplings=" + sim.ecology.saplingsRegrown);
        // v1.8.8: G1 Civilization stays GATED (conformance-only
        // release) — its zero-counters are asserted in gatedZero().
        // v1.8.2 fix release: joint raft work fires in live play. The
        // check reads the raftJoins COUNTER, not the log — the raft is
        // a finite job and log compaction folds the early joins away
        // over a 365d run, so a log scan reads 0 on a seed whose raft
        // was finished months ago (seed 42 did exactly that).
        check(sim.escape.raftJoins > 0, "v1.8.2 joint work moves: raftJoins=" + sim.escape.raftJoins + " in 365d (seed 42)");
    }

    private static int aliveCount(Sim sim) {
        int n = 0;
        for (Person p : sim.people) if (p.alive) n++;
        return n;
    }

    /** Founders only (ids 0-9): babies and far-island strangers get
     *  ids >= 10 (Sim.nextPersonId starts at 10). */
    private static int foundersAliveCount(Sim sim) {
        int n = 0;
        for (Person p : sim.people) if (p.alive && p.id < 10) n++;
        return n;
    }

    private static int countDups(Sim sim) {
        Set<String> seen = new HashSet<>();
        int dups = 0;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text == null) continue;
            if (!seen.add(e.text)) dups++;
        }
        return dups;
    }
}

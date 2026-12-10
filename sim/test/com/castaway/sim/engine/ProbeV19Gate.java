package com.castaway.sim.engine;

import java.util.HashSet;
import java.util.Set;

/**
 * v1.9.0 gate probe: proves the SHIPPED build contains all seven v1.9
 * groups (G1 Sacred objects, G2 Last founder / new people, G3 War and
 * civilization's shadow, G4 Sea's depths and sky's script, G5 Invisible
 * world, G6 Archive and its burning, G7 World moving on) plus all
 * seven v1.8 and v1.7 groups, and that the v1.9 groups actually move
 * in live play.
 *
 * <p>NOT shipped in the APK — lives in sim/test/. Run:
 * {@code cd sim && javac --release 17 -d /tmp/v19gate
 * $(find src test -name '*.java') && java -cp /tmp/v19gate
 * com.castaway.sim.engine.ProbeV19Gate}
 *
 * <p>G2 is the quiet one: live 365d never reaches founders-gone
 * (staged only, in ProbeV19NewPeople), and coming-of-age takes years,
 * so its move check proves the tick runs by comparing
 * newPeople.foundersAlive against the live founder count — the tick
 * recomputes it every day — and prints the event counters.
 */
public final class ProbeV19Gate {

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
        Sim s30 = fresh(20261127L);
        s30.advance(30 * Sim.DAY_MINUTES);
        System.out.println("=== v1.9 groups move (30d, seed 20261127) ===");
        System.out.println("  alive=" + aliveCount(s30) + " logDups=" + countDups(s30));
        check(countDups(s30) == 0, "uniqueness: 0 exact duplicate log lines in 30d");
        check(aliveCount(s30) >= 9, "30d balance: at least 9 alive (got " + aliveCount(s30) + ")");

        Sim s365 = fresh(42L);
        s365.advance(365 * Sim.DAY_MINUTES);
        System.out.println("=== v1.9 groups move (365d, seed 42) ===");
        shippedMove(s365);
        System.out.println("  alive=" + aliveCount(s365) + " foundersAlive=" + foundersAliveCount(s365)
                + " logDups=" + countDups(s365));
        check(countDups(s365) == 0, "uniqueness: 0 exact duplicate log lines in 365d");
        // Single-seed range, NOT the mean band: the 5-8 band is the
        // 10-seed mean (Balance10). A single seed at 4 is established
        // variance. The range applies to FOUNDERS (ids 0-9).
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
        check(Sim.V18_G7_GREAT_WORKS, "G7 GreatWorks flag is true");
        check(Sim.V18_G6_PLAY, "G6 Play flag is true");
        check(Sim.V18_G5_MIND_DEPTHS, "G5 MindDepths flag is true");
        check(Sim.V18_G2_SKY_TIME, "G2 SkyTime flag is true");
        check(Sim.V18_G3_ARRIVALS, "G3 Arrivals flag is true");
        check(Sim.V18_G4_ECOLOGY, "G4 Ecology flag is true");
        check(Sim.V18_G1_CIVILIZATION, "G1 Civilization flag is true");
        check(Sim.V19_G1_SACRED, "G1 Sacred objects flag is true"); // v1.9.0 ships
        check(Sim.V19_G2_NEW_PEOPLE, "G2 Last founder / new people flag is true"); // v1.9.0 ships
        check(Sim.V19_G3_WAR_SHADOW, "G3 War and civilization's shadow flag is true"); // v1.9.0 ships
        check(Sim.V19_G4_SEA_SKY, "G4 Sea's depths and sky's script flag is true"); // v1.9.0 ships
        check(Sim.V19_G5_INVISIBLE, "G5 Invisible world flag is true"); // v1.9.0 ships
        check(Sim.V19_G6_ARCHIVE, "G6 Archive and its burning flag is true"); // v1.9.0 ships
        check(Sim.V19_G7_WORLD_ON, "G7 World moving on flag is true"); // v1.9.0 ships
    }

    /** The shipped v1.9 groups must actually do things in live play. */
    private static void shippedMove(Sim sim) {
        // G1 Sacred objects.
        boolean g1 = sim.sacredObjects.objectsFound > 0 || sim.sacredObjects.objectsMade > 0
                || sim.sacredObjects.objectsLost > 0 || sim.sacredObjects.disputes > 0
                || sim.sacredObjects.inheritances > 0 || sim.sacredObjects.tendings > 0
                || !sim.sacredObjects.objects.isEmpty();
        check(g1, "G1 moves: found=" + sim.sacredObjects.objectsFound
                + " made=" + sim.sacredObjects.objectsMade
                + " lost=" + sim.sacredObjects.objectsLost
                + " disputes=" + sim.sacredObjects.disputes
                + " inheritances=" + sim.sacredObjects.inheritances
                + " tendings=" + sim.sacredObjects.tendings
                + " alive=" + sim.sacredObjects.objects.size());
        // G2 Last founder / new people. The tick recomputes foundersAlive
        // every day, so equality with the live count proves the system
        // runs even on a seed where no founder event fires. Event
        // counters are printed, not gated — founders-gone is staged-only
        // in live 365d and coming-of-age takes years.
        int liveFounders = foundersAliveCount(sim);
        check(sim.newPeople.foundersAlive == liveFounders,
                "G2 ticks: foundersAlive tracked=" + sim.newPeople.foundersAlive
                        + " live=" + liveFounders);
        System.out.println("  G2 events: lastFounder=" + sim.newPeople.lastFounderEvents
                + " gone=" + sim.newPeople.foundersGoneEvents
                + " naming=" + sim.newPeople.namingEvents
                + " comingOfAge=" + sim.newPeople.comingOfAgeEvents
                + " reflection=" + sim.newPeople.reflectionEvents
                + " colonyName='" + sim.newPeople.colonyName + "'");
        // G3 War and civilization's shadow.
        boolean g3 = sim.warShadow.disputesOpened > 0 || sim.warShadow.disputesResolvedTrial > 0
                || sim.warShadow.disputesReconciled > 0 || sim.warShadow.tributeGrudges > 0
                || sim.warShadow.enforcements > 0 || sim.warShadow.raidsSighted > 0
                || sim.warShadow.raidsLanded > 0;
        check(g3, "G3 moves: disputes=" + sim.warShadow.disputesOpened
                + " trials=" + sim.warShadow.disputesResolvedTrial
                + " reconciled=" + sim.warShadow.disputesReconciled
                + " grudges=" + sim.warShadow.tributeGrudges
                + " enforcements=" + sim.warShadow.enforcements
                + " raidsSighted=" + sim.warShadow.raidsSighted
                + " raidsLanded=" + sim.warShadow.raidsLanded);
        // G4 Sea's depths and sky's script.
        boolean g4 = sim.seaSky.whaleSpouts > 0 || sim.seaSky.deepShapes > 0
                || sim.seaSky.wrecksSighted > 0 || sim.seaSky.aurorae > 0
                || sim.seaSky.starsSeen > 0 || sim.seaSky.eclipsesInterpreted > 0
                || sim.seaSky.strangeCatchCount > 0 || sim.seaSky.dives > 0;
        check(g4, "G4 moves: whales=" + sim.seaSky.whaleSpouts
                + " shapes=" + sim.seaSky.deepShapes
                + " wrecks=" + sim.seaSky.wrecksSighted
                + " dives=" + sim.seaSky.dives
                + " aurorae=" + sim.seaSky.aurorae
                + " stars=" + sim.seaSky.starsSeen
                + " eclipses=" + sim.seaSky.eclipsesInterpreted
                + " catches=" + sim.seaSky.strangeCatchCount);
        // G5 Invisible world.
        boolean g5 = sim.invisibleWorld.theoriesFormed > 0 || sim.invisibleWorld.taintedDiscovered > 0
                || sim.invisibleWorld.practicesLearned > 0 || sim.invisibleWorld.spiritBlames > 0
                || sim.invisibleWorld.mildFevers > 0;
        check(g5, "G5 moves: theories=" + sim.invisibleWorld.theoriesFormed
                + " confirmed=" + sim.invisibleWorld.theoriesConfirmed
                + " discarded=" + sim.invisibleWorld.theoriesDiscarded
                + " spiritBlames=" + sim.invisibleWorld.spiritBlames
                + " tainted=" + sim.invisibleWorld.taintedDiscovered
                + " practices=" + sim.invisibleWorld.practicesLearned
                + " mildFevers=" + sim.invisibleWorld.mildFevers);
        // G6 Archive and its burning.
        boolean g6 = sim.archive.recordsCreated > 0 || sim.archive.copiesMade > 0
                || sim.archive.copiesLost > 0 || sim.archive.variantErrors > 0
                || !sim.archive.records.isEmpty();
        check(g6, "G6 moves: records=" + sim.archive.recordsCreated
                + " copiesMade=" + sim.archive.copiesMade
                + " copiesLost=" + sim.archive.copiesLost
                + " fire=" + sim.archive.copiesLostToFire
                + " burned=" + sim.archive.copiesBurned
                + " variants=" + sim.archive.variantErrors
                + " rewrites=" + sim.archive.rewritesFromMemory
                + " live=" + sim.archive.records.size());
        // G7 World moving on.
        boolean g7 = sim.worldMovingOn.newsFragments > 0 || sim.worldMovingOn.passingShips > 0
                || sim.worldMovingOn.shoreChangesCount > 0 || sim.worldMovingOn.cliffFallsRecorded > 0
                || sim.worldMovingOn.smokeSightings > 0;
        check(g7, "G7 moves: news=" + sim.worldMovingOn.newsFragments
                + " war=" + sim.worldMovingOn.warNews
                + " recovery=" + sim.worldMovingOn.recoveryNews
                + " ships=" + sim.worldMovingOn.passingShips
                + " unanswered=" + sim.worldMovingOn.shipsUnanswered
                + " shore=" + sim.worldMovingOn.shoreChangesCount
                + " cliffs=" + sim.worldMovingOn.cliffFallsRecorded
                + " swallowed=" + sim.worldMovingOn.placesSwallowed);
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

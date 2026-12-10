package com.castaway.sim.engine;

/**
 * v1.8.10 gate probe: G1 Civilization stays GATED. The v1.8.9 suite
 * had no gate check at all (ProbeV189Gate asserts G1 ships, which is
 * false on this tree — G1 re-queues after v1.8.9), so this release
 * gets its own gate: the Sim.java:339 flag must stay false, the other
 * v1.7/v1.8 group flags must stay true, and every Civilization
 * counter must stay at exactly zero in live play.
 *
 * <p>When G1 ships as v1.8.x, this probe is replaced by that
 * release's gate (same pattern as ProbeV188Gate, whose G1-ships
 * version is preserved at suite-v188-g1-partial/ProbeV188Gate-G1.java).
 *
 * <p>NOT shipped in the APK — lives in sim/test/. Run:
 * {@code cd sim && javac --release 17 -d /tmp/v1810gate
 * $(find src test -name '*.java') && java -cp /tmp/v1810gate
 * com.castaway.sim.engine.ProbeV1810Gate}
 */
public final class ProbeV1810Gate {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 00:00 UTC (kept from the v1.8 gates)
    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    public static void main(String[] args) {
        flags();
        Sim s30 = Sim.create(20261127L, START_EPOCH);
        s30.advance(30 * Sim.DAY_MINUTES);
        System.out.println("=== G1 stays at zero (30d, seed 20261127) ===");
        gatedZero(s30);
        System.out.println("  alive=" + aliveCount(s30));
        check(aliveCount(s30) >= 9, "30d balance: at least 9 alive (got " + aliveCount(s30) + ")");
        System.out.println(failures == 0
                ? "PROBE DONE — ALL CHECKS PASSED"
                : "PROBE FAILED: " + failures + " check(s) failed");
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
        // v1.8.10: G1 Civilization is still gated — it re-queues after
        // v1.8.9. If this flips true, the whole probe is wrong and the
        // release's gate must be rewritten for the G1 release.
        check(!Sim.V18_G1_CIVILIZATION, "G1 Civilization flag is FALSE (gated off, Sim.java:339)");
    }

    /** Every Civilization counter must be exactly zero. */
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

    private static int aliveCount(Sim sim) {
        int n = 0;
        for (Person p : sim.people) if (p.alive) n++;
        return n;
    }
}

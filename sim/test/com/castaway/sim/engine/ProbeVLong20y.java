package com.castaway.sim.engine;

/**
 * v1.9.1 longevity 20-year smoke check (1 seed x 7300 days).
 *
 * <p>Reports, without failing on the open gate: survivors at year
 * 20 (total and founders), whether the lexicon generation turned
 * (Lexicon.GENERATION_YEARS = 20, day 7300), myth movement
 * (Generations.myth mythScore / sayingsAdopted), second-generation
 * adults present (island-born, id &ge; 10, age &ge; 18), and wall
 * time. Run on the variant tree after compiling:
 * {@code java -cp <variant>/classes com.castaway.sim.engine.ProbeVLong20y}
 *
 * <p>NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeVLong20y {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC

    public static void main(String[] args) throws Exception {
        long seed = args.length > 0 ? Long.parseLong(args[0]) : 20261127L;
        int days = args.length > 1 ? Integer.parseInt(args[1]) : 7300;
        Sim sim = Sim.create(seed, START_EPOCH);
        int genBefore = Lexicon.currentGeneration(sim);
        double mythBefore = sim.generations.myth.mythScore;
        int sayingsBefore = sim.generations.myth.sayingsAdopted;
        long t0 = System.nanoTime();
        sim.advance(days * Sim.DAY_MINUTES);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        int alive = sim.aliveCount();
        int foundersAlive = 0;
        for (Person p : sim.people) if (p.alive && p.id < 10) foundersAlive++;
        int secondGenAdults = 0;
        int secondGenTotal = 0;
        int births = 0;
        for (Person p : sim.people) {
            if (p.id >= 10) {
                secondGenTotal++;
                if (p.alive && p.ageYears >= 18) secondGenAdults++;
            }
        }
        births = sim.generations.genetics.birthsRecorded;
        System.out.println("20Y SMOKE seed=" + seed + " days=" + days
                + " wallMs=" + ms + " (" + String.format("%.1f", ms / 60000.0) + " min)");
        System.out.println("  alive=" + alive + "/" + sim.people.size()
                + " foundersAlive=" + foundersAlive + "/10");
        System.out.println("  lexiconGeneration " + genBefore + " -> " + Lexicon.currentGeneration(sim)
                + " (turns at day " + (Lexicon.GENERATION_YEARS * 365) + ")");
        System.out.println("  mythScore " + String.format("%.2f", mythBefore) + " -> "
                + String.format("%.2f", sim.generations.myth.mythScore)
                + " sayingsAdopted " + sayingsBefore + " -> " + sim.generations.myth.sayingsAdopted);
        System.out.println("  birthsRecorded=" + births + " islandBornTotal=" + secondGenTotal
                + " secondGenAdultsAlive=" + secondGenAdults);
        System.out.println("  sleepViolations=" + sim.sleepViolations);
        System.out.println("  L1 smoked=" + sim.foodPreserving.mealsSmoked
                + " cached=" + sim.foodPreserving.mealsCached
                + " raids=" + sim.foodPreserving.cachesRaided);
        System.out.println("  L2 timesBanked=" + sim.fireKeeping.timesBanked
                + " relits=" + sim.fireKeeping.timesRelitFromEmbers
                + " lost=" + sim.fireKeeping.timesLost);
        System.out.println("20Y SMOKE DONE");
    }
}

package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Wildlife as populations with behaviour (v1.5: gap I9).
 *
 * <p>Before v1.5 there were six aggregate numbers with unconditional
 * +0.5/day regrowth, so extinction was impossible: a population at
 * ~0 recovered anyway. Now every species has an age/sex structure —
 * adult males, adult females, juveniles — and a breeding season:
 *
 * <ul>
 *   <li><b>breeding</b> — births happen only in season, only when
 *       there are adult females AND at least one adult male, and only
 *       below carrying capacity;</li>
 *   <li><b>extinction floor</b> — if the females are gone, or the
 *       males are gone, or the population is at zero, there are no
 *       more births. Wipe out the pigs and there are no more pigs.
 *       The log says so when a species is lost;</li>
 *   <li><b>juveniles</b> — born young, maturing into adults over
 *       weeks; hunting takes adults first, so a hard hunt can leave
 *       only young behind;</li>
 *   <li><b>mortality</b> — a slow natural death rate, worse in the
 *       dry season, so a population left alone still turns over.</li>
 * </ul>
 *
 * <p>{@code Island.wildlife[]} stays the aggregate the UI and the old
 * code read — this class mirrors its totals into it every day. Hunting
 * and fishing go through {@link #take(Sim, Types.Wildlife, int)} so the
 * structure, not just the number, takes the hit. All randomness flows
 * through {@code sim.rng}; all state persists in JSON with tolerant
 * defaults (an older save seeds the structure from the aggregate).
 */
public final class WildlifePopulations {

    /** Carrying capacities (same as the old regrowth caps). */
    public static double capacity(Types.Wildlife w) {
        switch (w) {
            case BIRDS: return 150;
            case CRABS: return 120;
            case FISH: return 2400; // v2.0 realism: was 800
            case PIGS: return 30;
            case SNAKES: return 30;
            // v2.0 Phase 2a new stocks.
            case REEF_FISH: return 1200; // was 400
            case MUDFISH: return 600; // was 200
            case MANGROVE_CRAB: return 80;
            case FRUIT_BAT: return 100;
            default: return 12000; // INSECTS — owned by Insects, mirrored only
        }
    }

    /** Births per adult female per breeding day, by species. */
    private static double birthRate(Types.Wildlife w) {
        switch (w) {
            case BIRDS: return 0.02;
            case CRABS: return 0.05;
            case FISH: return 0.2; // reef fish breed fast — births must
            // outpace a camp that fishes every day, or the shallows
            // empty out within a season (432 -> 2 fish in 60 days at
            // 0.06, still collapsing at 0.12: a hungry camp fishes
            // ~7/day no matter how scarce the fish are, so births
            // have to beat that rate at a healthy population).
            case PIGS: return 0.06;
            case SNAKES: return 0.01;
            // v2.0 Phase 2a new stocks.
            case REEF_FISH: return 0.15;
            case MUDFISH: return 0.12;
            case MANGROVE_CRAB: return 0.04;
            case FRUIT_BAT: return 0.03;
            default: return 0;
        }
    }

    /** Days for a juvenile to become an adult, by species. */
    private static double matureDays(Types.Wildlife w) {
        switch (w) {
            case BIRDS: return 30;
            case CRABS: return 20;
            case FISH: return 40;
            case PIGS: return 120;
            case SNAKES: return 90;
            // v2.0 Phase 2a new stocks.
            case REEF_FISH: return 30;
            case MUDFISH: return 30;
            case MANGROVE_CRAB: return 25;
            case FRUIT_BAT: return 60;
            default: return 30;
        }
    }

    /** Is this species in its breeding season today? */
    public static boolean inBreedingSeason(Sim sim, Types.Wildlife w) {
        int d = (int) sim.island.seasonDay;
        switch (w) {
            case BIRDS: return d >= 0 && d < 182;      // wet + hot: nesting
            case CRABS: return true;                    // crabs breed year-round
            case FISH: return true;                     // reef fish spawn year-round
            case PIGS: return d >= 0 && d < 182;        // wet + hot: farrowing
            case SNAKES: return d >= 91 && d < 273;     // hot + dry
            // v2.0 Phase 2a new stocks.
            case REEF_FISH: return true;                // reef fish spawn year-round
            case MUDFISH: return d >= 0 && d < 182;     // wet + hot: lagoon spawning
            case MANGROVE_CRAB: return true;            // crabs breed year-round
            case FRUIT_BAT: return d >= 0 && d < 182;   // wet + hot: pups
            default: return false;
        }
    }

    /** Adult males, females, juveniles per species. Indexed by
     *  Wildlife ordinal: [males, females, juveniles]. */
    public final double[][] structure = new double[Types.Wildlife.values().length][3];
    /** Species already logged as extinct (so the log line fires once). */
    public final boolean[] extinctLogged = new boolean[Types.Wildlife.values().length];

    public WildlifePopulations() {
        seed(Types.Wildlife.BIRDS, 50, 55, 15);
        seed(Types.Wildlife.CRABS, 35, 35, 10);
        seed(Types.Wildlife.FISH, 250, 250, 100);
        seed(Types.Wildlife.PIGS, 5, 5, 2);
        seed(Types.Wildlife.SNAKES, 10, 10, 5);
        seed(Types.Wildlife.INSECTS, 4000, 4000, 2000);
        // v2.0 Phase 2a new stocks.
        seed(Types.Wildlife.REEF_FISH, 160, 160, 80);
        seed(Types.Wildlife.MUDFISH, 80, 80, 40);
        seed(Types.Wildlife.MANGROVE_CRAB, 32, 32, 16);
        seed(Types.Wildlife.FRUIT_BAT, 40, 40, 20);
    }

    private void seed(Types.Wildlife w, double males, double females, double juveniles) {
        structure[w.ordinal()][0] = males;
        structure[w.ordinal()][1] = females;
        structure[w.ordinal()][2] = juveniles;
    }

    /** Total individuals of a species. */
    public double total(Types.Wildlife w) {
        double[] s = structure[w.ordinal()];
        return s[0] + s[1] + s[2];
    }

    public double males(Types.Wildlife w) { return structure[w.ordinal()][0]; }
    public double females(Types.Wildlife w) { return structure[w.ordinal()][1]; }
    public double juveniles(Types.Wildlife w) { return structure[w.ordinal()][2]; }

    /** True when the species is extinct on the island (nobody left). */
    public boolean isExtinct(Types.Wildlife w) {
        return total(w) < 1;
    }

    /** True when the species cannot breed any more (no females, or no
     *  males) even if a few individuals remain. The threshold is 0.5,
     *  not 1: the population is modelled in fractions, and a pair
     *  worn down to 0.7 of a male by natural mortality is still a
     *  pair — a >= 1 threshold stranded recovering populations
     *  forever (pigs at 2, "cannot breed", in a 30-day run). */
    public boolean cannotBreed(Types.Wildlife w) {
        return females(w) < 0.5 || males(w) < 0.5;
    }

    /** Take n individuals (hunting/fishing). Adults go first — a hunt
     *  takes the big ones — and males before females, the way hunters
     *  pick. Returns false when there is nothing left to take, or when
     *  taking would leave the species with no breeding pair: the last
     *  pair is never hunted. */
    public boolean take(Sim sim, Types.Wildlife w, int n) {
        if (n <= 0) return false;
        // v1.6 smallworld: pigs are individuals — a hunt takes a real
        // pig, by name when it has one. The population rule (males
        // first, never the last breeding pair) is kept verbatim inside
        // SmallWorld.takePig, and the individuals are taken out to match.
        if (w == Types.Wildlife.PIGS) return sim.smallWorld.takePig(sim, n);
        double[] s = structure[w.ordinal()];
        double total = total(w);
        // Never hunt below a breeding pair (one male, one female).
        if (total - n < 2) return false;
        int left = n;
        // v2.0 Phase 2a: school fish — FISH, REEF_FISH, MUDFISH — are
        // taken in proportion across the whole population, never males
        // first (see the FISH note below). Crabs, bats, birds, pigs
        // and snakes take males first, then females, then juveniles.
        if (isSchoolFish(w)) {
            // Nets do not pick sexes: a catch comes out of the whole
            // population in proportion. (Taking males first, the way
            // a pig hunt does, stripped the male line to zero and
            // breeding stopped — the shallows emptied in a season
            // while females were still plentiful.)
            // R6-C2 (round 6, FISH take fix): takes are whole fish,
            // allocated by largest remainder. The old code rounded
            // each bucket's proportional share with Math.round and
            // decremented left by the rounded value, so take(FISH,1)
            // on 600 fish removed 1.0 fish (0.417/0.417/0.167) yet
            // returned false — the caller got nothing while the
            // population still fell (take(FISH,2) likewise removed
            // only 1.67). Now take(n) removes exactly n and returns
            // true whenever the pair floor allows it; when the floor
            // forbids a whole fish, nothing is removed at all.
            int[] whole = new int[3];
            double[] rem = new double[3];
            int assigned = 0;
            for (int i = 0; i < 3; i++) {
                // Keep at least half a male and half a female alive.
                double cap = s[i];
                if (i == 0) cap = Math.max(0, s[0] - 0.5);
                if (i == 1) cap = Math.max(0, s[1] - 0.5);
                double share = n * s[i] / total;
                whole[i] = (int) Math.min(Math.floor(share), Math.floor(cap));
                rem[i] = share - whole[i];
                assigned += whole[i];
            }
            left = n - assigned;
            while (left > 0) {
                int best = -1;
                for (int i = 0; i < 3; i++) {
                    double cap = s[i];
                    if (i == 0) cap = Math.max(0, s[0] - 0.5);
                    if (i == 1) cap = Math.max(0, s[1] - 0.5);
                    if (whole[i] + 1 > cap) continue; // no whole fish left here
                    if (best < 0 || rem[i] > rem[best]
                            || (rem[i] == rem[best] && s[i] > s[best])) best = i;
                }
                if (best < 0) break; // pair floor: no whole fish takeable
                whole[best]++;
                rem[best] = 0;
                left--;
            }
            if (left > 0) return false; // could not take the full number
            for (int i = 0; i < 3; i++) s[i] -= whole[i];
            // v1.6 smallworld: a catch may have been the big one off the
            // reef — it is one of the fish already taken, never an extra.
            // FISH only: reef fish and mudfish are not the reef's
            // notable fish. (v2.0 Phase 2a.)
            if (w == Types.Wildlife.FISH) sim.smallWorld.noteFishCaught(sim, n);
            mirror(sim);
            return true;
        }
        // Males first, then females, then juveniles.
        for (int i = 0; i < 3 && left > 0; i++) {
            double take = Math.min(s[i], left);
            // Keep at least one male and one female alive.
            if (i == 0) take = Math.min(take, Math.max(0, s[0] - 1));
            if (i == 1) take = Math.min(take, Math.max(0, s[1] - 1));
            s[i] -= take;
            left -= (int) take;
        }
        if (left > 0) return false; // could not take the full number
        mirror(sim);
        return true;
    }

    /** School fish are taken in proportion (see {@link #take}): the
     *  reef fish, the mudfish, and the lagoon fish. (v2.0 Phase 2a.) */
    public static boolean isSchoolFish(Types.Wildlife w) {
        return w == Types.Wildlife.FISH || w == Types.Wildlife.REEF_FISH
                || w == Types.Wildlife.MUDFISH;
    }

    /** Mirror the structured totals into the island aggregate the UI
     *  reads. Called after every change. */
    public void mirror(Sim sim) {
        for (Types.Wildlife w : Types.Wildlife.values()) {
            if (w == Types.Wildlife.INSECTS) continue; // Insects owns that number
            sim.island.wildlife[w.ordinal()] = total(w);
        }
    }

    /** Seed the structure from the island aggregate (older saves, or a
     *  probe that set the aggregate directly). */
    public void seedFromAggregate(Sim sim) {
        for (Types.Wildlife w : Types.Wildlife.values()) {
            double total = sim.island.wildlife(w);
            if (total <= 0) continue;
            double[] s = structure[w.ordinal()];
            if (s[0] + s[1] + s[2] > 0) continue; // already structured
            s[0] = total * 0.4;
            s[1] = total * 0.4;
            s[2] = total * 0.2;
        }
        mirror(sim);
    }

    // ------------------------------------------------------------ daily hook

    /** One sim-day: births in season, juveniles maturing, natural
     *  deaths. Called from {@code Sim.daily()} — this REPLACES the old
     *  unconditional {@code regrowWildlife} (which added +0.5/day even
     *  to a population at zero). */
    public void tickDaily(Sim sim) {
        seedFromAggregate(sim);
        for (Types.Wildlife w : Types.Wildlife.values()) {
            if (w == Types.Wildlife.INSECTS) continue;
            double[] s = structure[w.ordinal()];
            double cap = capacity(w);
            double total = total(w);
            // Births: only in season, only with both sexes, only below cap.
            if (inBreedingSeason(sim, w) && s[1] >= 0.5 && s[0] >= 0.5 && total < cap) {
                double births = s[1] * birthRate(w) * (1 - total / cap);
                // v1.8.12 W7 (research R11): depensation — regeneration
                // slows at low density (fish and crabs only; the pigs'
                // extinction floor and the birds/snakes are untouched).
                // v2.0 Phase 2a: reef fish and mudfish are the same
                // ecological class as FISH, so they share its rule.
                if (w == Types.Wildlife.FISH || w == Types.Wildlife.CRABS
                        || w == Types.Wildlife.REEF_FISH || w == Types.Wildlife.MUDFISH) {
                    births *= Research7.depensationFactor(total, cap);
                }
                births = Math.min(births, cap - total);
                s[2] += births;
            }
            // Juveniles mature into adults (split evenly by sex).
            double maturing = s[2] / matureDays(w);
            maturing = Math.min(maturing, s[2]);
            s[2] -= maturing;
            s[0] += maturing / 2;
            s[1] += maturing / 2;
            // Natural mortality: worse in the dry season.
            double mortality = Seasons.seasonIndex(sim) == 2 ? 0.004 : 0.002;
            for (int i = 0; i < 3; i++) s[i] = Math.max(0, s[i] * (1 - mortality));
            // v2.0 realism pass (Pedro 2026-12-09): an island's shallows are
            // not a sealed pond. Fish move in from the open water every day,
            // so ten people with hand lines cannot fish the sea empty.
            // (Measured before: all three fish stocks at 0-3 by year four,
            // for good, and nine people starved in one week.)
            if (isSchoolFish(w) && total(w) < cap) {
                double in = cap * 0.012;
                s[0] += in / 2;
                s[1] += in / 2;
            }
            // Extinction, said once.
            if (isExtinct(w) && !extinctLogged[w.ordinal()]) {
                extinctLogged[w.ordinal()] = true;
                sim.log(sim.elapsedMinutes, EventLog.DAILY, -1, extinctionText(w));
            } else if (!isExtinct(w) && extinctLogged[w.ordinal()]) {
                extinctLogged[w.ordinal()] = false; // a stray survivor returned — it happens
            }
            if (cannotBreed(w) && !isExtinct(w) && total < 4
                    && !extinctLogged[w.ordinal()] && sim.rng.chance(0.2)) {
                sim.log(sim.elapsedMinutes, EventLog.DAILY, -1,
                        "There are almost no " + pluralName(w) + " left, and none of them can breed. The island is losing them.");
            }
        }
        // v1.6 smallworld: the pigs are individuals — reconcile the
        // named pigs with the structure the loop just updated, so the
        // individual list and the population total never drift apart.
        sim.smallWorld.syncPigsFromStructure(sim);
        mirror(sim);
    }

    /** Plain plural name, for Codex lines and the summary.
     *  (v2.0 Phase 2a: made public for the new-stock Codex lines.) */
    public static String pluralName(Types.Wildlife w) {
        switch (w) {
            case BIRDS: return "birds";
            case CRABS: return "crabs";
            case FISH: return "fish";
            case PIGS: return "pigs";
            case SNAKES: return "snakes";
            // v2.0 Phase 2a new stocks.
            case REEF_FISH: return "reef fish";
            case MUDFISH: return "mudfish";
            case MANGROVE_CRAB: return "mangrove crabs";
            case FRUIT_BAT: return "fruit bats";
            default: return "insects";
        }
    }

    /** Plain name for one animal of a species, for Codex lines.
     *  (v2.0 Phase 2a.) */
    public static String singularName(Types.Wildlife w) {
        switch (w) {
            case BIRDS: return "bird";
            case CRABS: return "crab";
            case FISH: return "fish";
            case PIGS: return "pig";
            case SNAKES: return "snake";
            case REEF_FISH: return "reef fish";
            case MUDFISH: return "mudfish";
            case MANGROVE_CRAB: return "mangrove crab";
            case FRUIT_BAT: return "fruit bat";
            default: return "insect";
        }
    }

    private static String extinctionText(Types.Wildlife w) {
        switch (w) {
            case PIGS:
                return "The last wild pig on the island is gone. There will be no more pork — they hunted them all, and the island does not forgive that.";
            case BIRDS:
                return "The birds are gone from the island. The mornings are silent now.";
            case CRABS:
                return "There are no crabs left in the shallows. They took the last of them.";
            case FISH:
                return "The shallows are empty of fish. The nets come back with nothing, day after day.";
            case SNAKES:
                return "The snakes are gone. Nobody misses them, exactly — but the jungle feels different without them.";
            // v2.0 Phase 2a new stocks.
            case REEF_FISH:
                return "The reef fish are gone from the far beach. The shallows there are empty, and the fishing off that shore is done.";
            case MUDFISH:
                return "The mudfish are gone from the mangrove lagoon. The mud is still, and the lagoon gives nothing now.";
            case MANGROVE_CRAB:
                return "The mangrove crabs are gone. The mud flats are empty of them, and nobody finds a crab there any more.";
            case FRUIT_BAT:
                return "The fruit bats are gone from the deep jungle. The nights are quieter, and the fruit hangs uneaten.";
            default:
                return "The insects are gone. The island is quiet in a way that feels wrong.";
        }
    }

    /** One line for the island page. */
    public String summary() {
        StringBuilder sb = new StringBuilder("Wildlife: ");
        for (Types.Wildlife w : Types.Wildlife.values()) {
            if (w == Types.Wildlife.INSECTS) continue;
            sb.append(pluralName(w)).append(" ").append((int) total(w));
            if (cannotBreed(w) && !isExtinct(w)) sb.append(" (cannot breed)");
            if (isExtinct(w)) sb.append(" (gone)");
            sb.append(", ");
        }
        return sb.toString();
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> st = new ArrayList<>();
        for (double[] s : structure) {
            List<Object> row = new ArrayList<>();
            for (double v : s) row.add(v);
            st.add(row);
        }
        m.put("structure", st);
        List<Object> ex = new ArrayList<>();
        for (boolean b : extinctLogged) ex.add(b);
        m.put("extinctLogged", ex);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        List<Object> st = Json.list(m, "structure");
        for (int i = 0; i < structure.length && i < st.size(); i++) {
            if (st.get(i) instanceof List) {
                List<Object> row = (List<Object>) st.get(i);
                for (int j = 0; j < 3 && j < row.size(); j++) {
                    if (row.get(j) instanceof Number) structure[i][j] = ((Number) row.get(j)).doubleValue();
                }
            }
        }
        List<Object> ex = Json.list(m, "extinctLogged");
        for (int i = 0; i < extinctLogged.length && i < ex.size(); i++) {
            if (ex.get(i) instanceof Boolean) extinctLogged[i] = (Boolean) ex.get(i);
        }
    }
}

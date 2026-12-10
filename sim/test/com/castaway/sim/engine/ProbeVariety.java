package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * v1.8.4 run-variety gate — Pedro's run-variety rule (2026-11-28
 * ~8:38 AM): "no 2 simulation runs should be the same ... it should
 * be real and random enough that every run is a different story."
 *
 * <p>The test suite reuses the same handful of seeds on purpose, so
 * the same beats recur in the logs the team reads — Frank drowning
 * day 9 on seed 20261127 is the same seed replaying, not the sim
 * being scripted. Seeded determinism stays for the harness (same
 * seed replays identically), but different seeds must diverge
 * genuinely, and this probe proves it instead of assuming it.
 *
 * <p>Each run's "signature" is the ordered sequence of its major
 * events — deaths (person + cause + day, from the Person record),
 * births, crises (tsunami/quake/storm/eruption), factions forming,
 * departures, milestones, discoveries, romances, and (30d runs
 * only) the firsts: first fire, first shelter, first craft. The
 * day is part of every item: "Frank drowns day 9" and "Frank
 * drowns day 41" are different stories. Near-determined early
 * firsts (fire lit day 1) are honestly shared — the bar is on the
 * whole sequence, not on any one item.
 *
 * <p>Bars:
 * <ul>
 *   <li>No two runs share the same ordered major-event sequence.
 *   <li>Mean pairwise Jaccard similarity over signature sets &lt;
 *       0.50 (and no pair above 0.75) — measured on the v1.8.4
 *       tree; see the suite-v184/variety.log for the numbers.
 *   <li>Two fresh worlds from {@link Sim#createDefault()} have
 *       different seeds and different signatures — a fresh install
 *       must not play the same story. (The seed comes from wall
 *       clock time, {@code System.currentTimeMillis()}, and is
 *       persisted with the save; a save/load round-trip is checked
 *       to still carry the same seed.)
 * </ul>
 *
 * <p>365d runs use permanent-record categories only (DEATH, BIRTH,
 * FACTION, MILESTONE, DISCOVERY, DEPARTURE) — everyday entries
 * older than 90 days are folded into the archive, so firsts and
 * weather lines are not in the in-memory log by day 365.
 *
 * <p>NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeVariety {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 00:00 UTC
    private static final long[] SEEDS_30D = {20261127L, 42L, 99L, 7L, 1234L,
            20261128L, 20261129L, 20261130L};
    private static final long[] SEEDS_365D = {42L, 99L};
    private static final int DAYS_30D = 30;
    private static final int DAYS_365D = 365;

    private static final double MAX_MEAN_JACCARD = 0.50;
    private static final double MAX_PAIR_JACCARD = 0.75;

    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    private static String prefix(String text, int n) {
        if (text == null) return "";
        String t = text.replaceAll("\\s+", " ").trim();
        return t.length() <= n ? t : t.substring(0, n);
    }

    private static int dayOf(long minute) {
        return (int) (minute / Sim.DAY_MINUTES) + 1;
    }

    private static boolean containsAny(String text, String... needles) {
        if (text == null) return false;
        String t = text.toLowerCase();
        for (String n : needles) if (t.contains(n)) return true;
        return false;
    }

    /**
     * The ordered major-event signature of a run. Deaths carry the
     * cause from the Person record (matched by person id); everything
     * else comes from the log in chronological order.
     */
    static List<String> signature(Sim sim, boolean includeFirsts) {
        Map<Integer, Person> byId = new HashMap<>();
        for (Person p : sim.people) byId.put(p.id, p);
        List<String> sig = new ArrayList<>();
        boolean firstFire = false, firstShelter = false, firstCraft = false;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text == null) continue;
            int day = dayOf(e.minute);
            String cat = e.category;
            if (EventLog.DEATH.equals(cat)) {
                Person p = byId.get(e.personId);
                String cause = (p != null && p.deathCause != null)
                        ? p.deathCause.name() : "?";
                String who = (p != null) ? p.fullName() : ("#" + e.personId);
                sig.add("d" + day + "|death|" + who + "|" + cause);
            } else if (EventLog.BIRTH.equals(cat)) {
                sig.add("d" + day + "|birth|" + prefix(e.text, 50));
            } else if (EventLog.FACTION.equals(cat)) {
                sig.add("d" + day + "|faction|" + prefix(e.text, 40));
            } else if (EventLog.DEPARTURE.equals(cat)) {
                sig.add("d" + day + "|departure|" + prefix(e.text, 40));
            } else if (EventLog.MILESTONE.equals(cat)) {
                sig.add("d" + day + "|milestone|" + prefix(e.text, 40));
            } else if (EventLog.DISCOVERY.equals(cat)) {
                sig.add("d" + day + "|discovery|" + prefix(e.text, 40));
            } else if (EventLog.WEATHER.equals(cat)
                    && containsAny(e.text, "tsunami", "earthquake", "quake",
                            "storm", "eruption", "volcano", "ash column")) {
                sig.add("d" + day + "|crisis|" + prefix(e.text, 40));
            } else if (EventLog.SOCIAL.equals(cat)
                    && containsAny(e.text, "noticing", "has started between",
                            "partner", "be together", "said yes", "marri",
                            "wedding")) {
                // Courtship/partnership lines use the plain words, not
                // "courtship": "has started noticing", "Something has
                // started between", "asked to be partner", "said yes",
                // "are married again". (Checked against
                // LoveGriefPower's actual phrasing pools.)
                sig.add("d" + day + "|romance|" + prefix(e.text, 40));
            } else if (includeFirsts && !firstFire && EventLog.FIRE.equals(cat)) {
                firstFire = true;
                sig.add("d" + day + "|first-fire");
            } else if (includeFirsts && !firstShelter && EventLog.SHELTER.equals(cat)) {
                firstShelter = true;
                sig.add("d" + day + "|first-shelter");
            } else if (includeFirsts && !firstCraft && EventLog.CRAFT.equals(cat)) {
                firstCraft = true;
                sig.add("d" + day + "|first-craft|" + prefix(e.text, 40));
            }
        }
        return sig;
    }

    private static double jaccard(List<String> a, List<String> b) {
        Set<String> sa = new HashSet<>(a);
        Set<String> sb = new HashSet<>(b);
        Set<String> inter = new HashSet<>(sa);
        inter.retainAll(sb);
        Set<String> union = new HashSet<>(sa);
        union.addAll(sb);
        if (union.isEmpty()) return 1.0;
        return (double) inter.size() / union.size();
    }

    private static void reportPairwise(String label, List<List<String>> sigs, List<String> names) {
        double sum = 0;
        int pairs = 0;
        double max = 0;
        String maxPair = "";
        for (int i = 0; i < sigs.size(); i++) {
            for (int j = i + 1; j < sigs.size(); j++) {
                double v = jaccard(sigs.get(i), sigs.get(j));
                sum += v;
                pairs++;
                if (v > max) {
                    max = v;
                    maxPair = names.get(i) + " vs " + names.get(j);
                }
                if (sigs.get(i).equals(sigs.get(j))) {
                    check(false, label + ": identical major-event sequences: "
                            + names.get(i) + " and " + names.get(j));
                }
            }
        }
        double mean = pairs == 0 ? 0 : sum / pairs;
        System.out.printf("=== %s: %d runs, mean pairwise Jaccard %.3f (max %.3f: %s)%n",
                label, sigs.size(), mean, max, maxPair);
        check(mean < MAX_MEAN_JACCARD,
                label + ": mean pairwise Jaccard " + String.format("%.3f", mean)
                        + " (bar " + MAX_MEAN_JACCARD + ")");
        check(max < MAX_PAIR_JACCARD,
                label + ": max pairwise Jaccard " + String.format("%.3f", max)
                        + " on " + maxPair + " (bar " + MAX_PAIR_JACCARD + ")");
    }

    public static void main(String[] args) throws Exception {
        // ---- 30d runs: the main variety measure ----
        List<List<String>> sigs30 = new ArrayList<>();
        List<String> names30 = new ArrayList<>();
        for (long seed : SEEDS_30D) {
            Sim sim = Sim.create(seed, START_EPOCH);
            sim.advance(DAYS_30D * Sim.DAY_MINUTES);
            List<String> sig = signature(sim, true);
            sigs30.add(sig);
            names30.add("seed " + seed);
            System.out.println("=== seed " + seed + " x 30d: " + sig.size()
                    + " major events, " + sim.aliveCount() + " alive: "
                    + String.join(" ; ", sig));
        }
        reportPairwise("30d", sigs30, names30);

        // ---- 365d pair: long-run divergence (permanent record only) ----
        List<List<String>> sigs365 = new ArrayList<>();
        List<String> names365 = new ArrayList<>();
        for (long seed : SEEDS_365D) {
            Sim sim = Sim.create(seed, START_EPOCH);
            sim.advance(DAYS_365D * Sim.DAY_MINUTES);
            List<String> sig = signature(sim, false);
            sigs365.add(sig);
            names365.add("seed " + seed);
            System.out.println("=== seed " + seed + " x 365d: " + sig.size()
                    + " major events, " + sim.aliveCount() + " alive");
            for (String item : sig) System.out.println("    " + item);
        }
        reportPairwise("365d", sigs365, names365);

        // ---- fresh worlds: a new install must not replay a story ----
        Sim freshA = Sim.createDefault();
        freshA.advance(DAYS_30D * Sim.DAY_MINUTES);
        Sim freshB = Sim.createDefault();
        freshB.advance(DAYS_30D * Sim.DAY_MINUTES);
        System.out.println("=== fresh worlds: seeds " + freshA.seed + " and " + freshB.seed);
        check(freshA.seed != freshB.seed,
                "fresh worlds share a seed (" + freshA.seed + ") — every new install would play the same story");
        List<String> sigA = signature(freshA, true);
        List<String> sigB = signature(freshB, true);
        System.out.println("=== fresh A: " + sigA.size() + " major events: " + String.join(" ; ", sigA));
        System.out.println("=== fresh B: " + sigB.size() + " major events: " + String.join(" ; ", sigB));
        check(!sigA.equals(sigB), "fresh worlds share the same major-event sequence");
        double j = jaccard(sigA, sigB);
        System.out.printf("=== fresh-world Jaccard %.3f%n", j);
        check(j < MAX_PAIR_JACCARD, "fresh worlds too similar (Jaccard " + String.format("%.3f", j) + ")");

        // The seed must survive a save/load round-trip (else a reload
        // re-seeds the world and the story forks from the saved one).
        String json = freshA.toJson();
        Sim reloaded = Sim.fromJson(json);
        check(reloaded.seed == freshA.seed,
                "seed did not survive save/load (" + freshA.seed + " -> " + reloaded.seed + ")");

        System.out.println();
        if (failures == 0) {
            System.out.println("PROBE DONE ? ALL CHECKS PASSED");
        } else {
            System.out.println("PROBE DONE ? " + failures + " CHECK(S) FAILED");
            throw new AssertionError(failures + " probe check(s) failed");
        }
    }
}

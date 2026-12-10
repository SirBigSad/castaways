package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * v1.6.2 worker F probe — concurrent-activity variety.
 *
 * <p>Measures, on the current tree, how often several living people do the
 * exact same thing at the same moment. The visible defect (Pedro's device
 * screenshot, "Who's alive"): 4 of 10 people simultaneously "tries to make
 * a fire at Beach".
 *
 * <p>Duplicate key = activity + target person where the activity has one
 * (COMFORT / SOCIALIZE / ARGUE / TEACH / TEND_WOUND / CARE_FOR_BABY).
 * Place is folded into the activity: every work activity has a canonical
 * place (FORAGE = jungle, FISH / MAKE_FIRE = beach, COLLECT_WATER / SWIM
 * = stream, ...), and {@code Person.location} is stale at decide time —
 * it is set at resolve, not at start — so it cannot key either the
 * decision or an honest duplicate count. Two MAKE_FIRE people are the
 * same activity+place by construction.
 *
 * <p>Metrics, per seed (default 10 seeds 20261127–20261136, 30 days):
 * <ul>
 *   <li>dup3ShareWork — share of hourly samples where &gt;=3 living people
 *       share one identical work-activity key. Work = everything except
 *       IDLE, SLEEP, REST, WITHDRAWN, EAT, DRINK: sleep/rest/sustenance
 *       duplicates are natural (the whole camp sleeps at night) and are
 *       not what the variety rule targets. dup3ShareAll (same, but
 *       counting every non-IDLE activity) is reported alongside so the
 *       exclusion is visible, not hidden.</li>
 *   <li>maxDupWork — largest simultaneous count of one work-activity key
 *       in any hourly sample, with the key that reached it; meanMaxWork
 *       — the same largest-count averaged over samples (the variety gain
 *       in one number: it falls when crowds thin out even on samples
 *       that still trip the &gt;=3 flag).</li>
 *   <li>makeFire3Ticks — number of individual minutes in the first 3 days
 *       where &gt;=3 living people are simultaneously MAKE_FIRE (per-tick
 *       scan, 4,320 ticks). makeFireMax3d — largest simultaneous MAKE_FIRE
 *       count in those 3 days. The visible case, measured exactly.</li>
 *   <li>makeFireSamples — MAKE_FIRE person-samples over the whole run,
 *       and firstFireMinute — first minute the island fire is lit
 *       (-1 = never lit): reachability guards proving the variety rule
 *       did not price MAKE_FIRE out of the game.</li>
 *   <li>distinctActivities — distinct activities seen in hourly samples,
 *       plus per-activity person-sample counts for the main work
 *       activities: every activity must stay reachable.</li>
 * </ul>
 *
 * <p>Run: {@code java -cp <classes> com.castaway.sim.engine.ProbeV162Variety [days] [nSeeds]}
 * (days default 30, nSeeds default 10, seeds 20261127+i).
 * The same class doubles as the balance sweep: run with 60 / 365 days and
 * read the alive/death lines — no wipes, ~6 alive at 365d is the v1.6 band.
 */
public final class ProbeV162Variety {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC
    private static final long FIRST_SEED = 20261127L;

    /** Activities excluded from the "work" duplicate metric: natural mass states. */
    private static final Set<Types.Activity> NON_WORK = EnumSet.of(
            Types.Activity.IDLE, Types.Activity.SLEEP, Types.Activity.REST,
            Types.Activity.WITHDRAWN, Types.Activity.EAT, Types.Activity.DRINK);

    public static void main(String[] args) {
        int days = args.length > 0 ? Integer.parseInt(args[0]) : 30;
        int nSeeds = args.length > 1 ? Integer.parseInt(args[1]) : 10;
        double sumDup3Work = 0, sumDup3All = 0, sumMaxDupWork = 0, sumMaxDupAll = 0, sumMeanMaxWork = 0;
        double sumFire3Ticks = 0, sumFireMax3d = 0, sumFireSamples = 0;
        int sumAlive = 0, sumWipes = 0;
        Set<String> distinctAll = new HashSet<>();
        Map<String, Integer> activitySamplesAll = new TreeMap<>();
        for (int i = 0; i < nSeeds; i++) {
            long seed = FIRST_SEED + i;
            Result r = runSeed(seed, days);
            sumDup3Work += r.dup3ShareWork;
            sumDup3All += r.dup3ShareAll;
            sumMaxDupWork += r.maxDupWork;
            sumMaxDupAll += r.maxDupAll;
            sumMeanMaxWork += r.samples == 0 ? 0 : (double) r.sumMaxWork / r.samples;
            sumFire3Ticks += r.makeFire3Ticks;
            sumFireMax3d += r.makeFireMax3d;
            sumFireSamples += r.makeFireSamples;
            sumAlive += r.aliveEnd;
            if (r.aliveEnd == 0) sumWipes++;
            distinctAll.addAll(r.distinctActivities);
            for (Map.Entry<String, Integer> e : r.activitySamples.entrySet()) {
                activitySamplesAll.merge(e.getKey(), e.getValue(), Integer::sum);
            }
            System.out.println("  seed " + seed + ": alive end = " + r.aliveEnd + "/" + r.totalPeople
                    + " deaths=[" + r.deaths + "]");
            System.out.println("    samples=" + r.samples
                    + " dup3ShareWork=" + fmtPct(r.dup3ShareWork)
                    + " (dup3 samples " + r.dup3WorkSamples + ")"
                    + " dup3ShareAll=" + fmtPct(r.dup3ShareAll)
                    + " maxDupWork=" + r.maxDupWork + " (" + r.maxWorkKey + ")"
                    + " meanMaxWork=" + fmt1(r.samples == 0 ? 0 : (double) r.sumMaxWork / r.samples)
                    + " maxDupAll=" + r.maxDupAll);
            System.out.println("    MAKE_FIRE first 3d (per-tick): ticks>=3 = " + r.makeFire3Ticks
                    + " of 4320, max concurrent = " + r.makeFireMax3d
                    + " | whole run: person-samples = " + r.makeFireSamples
                    + ", first fire lit minute = " + r.firstFireMinute
                    + (r.firstFireMinute < 0 ? " (NEVER LIT)" : " (day " + (r.firstFireMinute / 1440 + 1) + ")"));
            System.out.println("    distinct activities in samples: " + r.distinctActivities.size()
                    + " " + r.distinctActivities);
            System.out.println("    top >=3 duplicate keys: " + r.topDupKeys);
        }
        System.out.println("\nMEAN of " + nSeeds + " seeds x " + days + " days:");
        System.out.println("  dup3ShareWork = " + fmtPct(sumDup3Work / nSeeds)
                + "  dup3ShareAll = " + fmtPct(sumDup3All / nSeeds)
                + "  maxDupWork = " + fmt1(sumMaxDupWork / nSeeds)
                + "  meanMaxWork = " + fmt1(sumMeanMaxWork / nSeeds)
                + "  maxDupAll = " + fmt1(sumMaxDupAll / nSeeds));
        System.out.println("  MAKE_FIRE first 3d: ticks>=3 mean = " + fmt1(sumFire3Ticks / nSeeds)
                + ", max concurrent mean = " + fmt1(sumFireMax3d / nSeeds)
                + ", person-samples mean = " + fmt1(sumFireSamples / nSeeds));
        System.out.println("  alive end mean = " + fmt1((double) sumAlive / nSeeds)
                + ", wipes = " + sumWipes + "/" + nSeeds);
        System.out.println("  distinct activities across all seeds: " + distinctAll.size() + " " + distinctAll);
        System.out.println("  work activity person-samples (all seeds): " + activitySamplesAll);
    }

    private static final class Result {
        int totalPeople, aliveEnd, samples;
        int dup3WorkSamples, dup3AllSamples, maxDupWork, maxDupAll;
        double dup3ShareWork, dup3ShareAll;
        int makeFire3Ticks, makeFireMax3d, makeFireSamples;
        long firstFireMinute = -1;
        long sumMaxWork = 0; // sum over samples of the largest work-key count (mean = variety in one number)
        String maxWorkKey = ""; // key that reached maxDupWork, with its count
        String deaths = "";
        Set<String> distinctActivities = new HashSet<>();
        Map<String, Integer> activitySamples = new TreeMap<>();
        String topDupKeys = "";
    }

    private static Result runSeed(long seed, int days) {
        Sim sim = Sim.create(seed, START_EPOCH);
        Result r = new Result();
        r.totalPeople = sim.people.size();
        long t0 = System.nanoTime();

        Map<String, Integer> dup3KeyCounts = new HashMap<>();
        Map<String, Integer> keyMax = new HashMap<>();
        int totalTicks = days * Sim.DAY_MINUTES;
        int first3dTicks = Math.min(totalTicks, 3 * Sim.DAY_MINUTES);
        int minute = 0;
        // Phase 1: first 3 days per-tick (exact MAKE_FIRE scan), sampling hourly.
        while (minute < first3dTicks) {
            sim.advance(1);
            minute++;
            if (sim.island.fireLit && r.firstFireMinute < 0) r.firstFireMinute = sim.elapsedMinutes;
            int fireNow = 0;
            for (Person p : sim.people) {
                if (p.alive && p.activity == Types.Activity.MAKE_FIRE) fireNow++;
            }
            if (fireNow >= 3) r.makeFire3Ticks++;
            if (fireNow > r.makeFireMax3d) r.makeFireMax3d = fireNow;
            if (minute % 60 == 0) sample(sim, r, dup3KeyCounts, keyMax);
        }
        // Phase 2: remaining days hourly.
        while (minute < totalTicks) {
            sim.advance(60);
            minute += 60;
            if (sim.island.fireLit && r.firstFireMinute < 0) r.firstFireMinute = sim.elapsedMinutes;
            sample(sim, r, dup3KeyCounts, keyMax);
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        r.aliveEnd = sim.aliveCount();
        r.dup3ShareWork = r.samples == 0 ? 0 : (double) r.dup3WorkSamples / r.samples;
        r.dup3ShareAll = r.samples == 0 ? 0 : (double) r.dup3AllSamples / r.samples;
        StringBuilder deaths = new StringBuilder();
        for (Person p : sim.people) {
            if (!p.alive && !p.departed) {
                deaths.append(p.firstName).append("/d").append(p.deathMinute / Sim.DAY_MINUTES + 1)
                        .append("/").append(p.deathCause).append(" ");
            } else if (!p.alive && p.departed) {
                deaths.append(p.firstName).append("/departed ");
            }
        }
        r.deaths = deaths.toString().trim();
        // Top duplicate keys by number of samples at >=3.
        List<Map.Entry<String, Integer>> top = new ArrayList<>(dup3KeyCounts.entrySet());
        top.sort((a, b) -> b.getValue() - a.getValue());
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(3, top.size()); i++) {
            if (i > 0) sb.append(", ");
            sb.append(top.get(i).getKey()).append(" x").append(top.get(i).getValue())
                    .append(" (max ").append(keyMax.getOrDefault(top.get(i).getKey(), 0)).append(")");
        }
        r.topDupKeys = sb.toString();
        System.out.println("=== seed " + seed + " (" + ms + " ms) ===");
        return r;
    }

    private static void sample(Sim sim, Result r, Map<String, Integer> dup3KeyCounts,
            Map<String, Integer> keyMax) {
        r.samples++;
        Map<String, Integer> countsAll = new HashMap<>();
        Map<String, Integer> countsWork = new HashMap<>();
        for (Person p : sim.people) {
            if (!p.alive) continue;
            if (p.activity == Types.Activity.IDLE) continue;
            String key = activityKey(p);
            countsAll.merge(key, 1, Integer::sum);
            r.distinctActivities.add(p.activity.name());
            r.activitySamples.merge(p.activity.name(), 1, Integer::sum);
            if (p.activity == Types.Activity.MAKE_FIRE) r.makeFireSamples++;
            if (!NON_WORK.contains(p.activity)) countsWork.merge(key, 1, Integer::sum);
        }
        int maxAll = 0, maxWork = 0;
        String maxWorkKey = "";
        for (Map.Entry<String, Integer> e : countsAll.entrySet()) {
            if (e.getValue() > maxAll) maxAll = e.getValue();
            if (e.getValue() >= 3) dup3KeyCounts.merge(e.getKey(), 1, Integer::sum);
            keyMax.merge(e.getKey(), e.getValue(), Math::max);
        }
        for (Map.Entry<String, Integer> e : countsWork.entrySet()) {
            if (e.getValue() > maxWork) { maxWork = e.getValue(); maxWorkKey = e.getKey(); }
        }
        r.sumMaxWork += maxWork;
        if (maxAll >= 3) r.dup3AllSamples++;
        if (maxWork >= 3) r.dup3WorkSamples++;
        if (maxAll > r.maxDupAll) r.maxDupAll = maxAll;
        if (maxWork > r.maxDupWork) { r.maxDupWork = maxWork; r.maxWorkKey = maxWorkKey + " x" + maxWork; }
    }

    /** Duplicate key: activity + target person where the activity has one.
     *  Place is folded into the activity (canonical place per activity). */
    private static String activityKey(Person p) {
        return p.activityTargetId >= 0
                ? p.activity.name() + "#T" + p.activityTargetId
                : p.activity.name();
    }

    private static String fmtPct(double v) {
        return String.format(java.util.Locale.US, "%.1f%%", v * 100);
    }

    private static String fmt1(double v) {
        return String.format(java.util.Locale.US, "%.1f", v);
    }
}

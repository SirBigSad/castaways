package com.castaway.sim.engine;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * v1.6.2 baseline probe for "make it feel more alive".
 * NOT shipped in the APK — lives in sim/test/.
 *
 * <p>Measures, on the CURRENT tree before any v1.6.2 sim changes land,
 * four metrics over 5 seeds x 30 days (seeds 20261127–20261131):
 * <ul>
 *   <li>thoughtsPerPersonPerDay — EventLog entries of category
 *       {@link EventLog#THOUGHT} (the log is the only complete count:
 *       Mind.thoughts is capped at 50 per person) divided by
 *       living-person-days (sum over the 30 days of the alive count at
 *       the start of each day). 30 days is inside the 90-day recent
 *       window, so no log entry is compacted away mid-run.</li>
 *   <li>dialogueExchangesPerPersonPerDay — EventLog entries of category
 *       {@link EventLog#DIALOGUE} (one entry = one exchange, 3 spoken
 *       lines), divided by living-person-days. The v1.6.1 baseline had
 *       no DIALOGUE category, so the old broad measure (two-name SOCIAL
 *       entries) is still reported alongside for continuity, with the
 *       narrow resolver-templates sub-count.</li>
 *   <li>activityCoverage — sampled every 60 ticks (after each
 *       advance(60), i.e. at the top of the hour): fraction of
 *       (living person, sample) pairs where Person.activity != IDLE
 *       AND activityDetail is non-empty. The IDLE share and the
 *       detail-empty share are reported too.</li>
 *   <li>smallMomentTickShare — fraction of the 30*1440 one-minute
 *       ticks containing at least one log entry in a "small moment"
 *       category: THOUGHT + SOCIAL + DIALOGUE + MOMENT. No longer a
 *       proxy since v1.6.2: DIALOGUE and MOMENT are real categories
 *       now (see {@link EventLog#DIALOGUE}, {@link EventLog#MOMENT}).
 *       The baseline (v1.6.1) value 0.8% was the THOUGHT + SOCIAL
 *       proxy only.</li>
 * </ul>
 *
 * <p>Run: {@code java -cp <classes> com.castaway.sim.engine.ProbeV162Aliveness}
 */
public final class ProbeV162Aliveness {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 08:00 UTC
    private static final int DAYS = 30;
    private static final long[] SEEDS = {20261127L, 20261128L, 20261129L, 20261130L, 20261131L};

    public static void main(String[] args) {
        double sumThoughts = 0, sumDialogue = 0, sumDialogueNew = 0, sumCoverage = 0, sumIdle = 0, sumMoments = 0;
        for (long seed : SEEDS) {
            Result r = runSeed(seed);
            sumThoughts += r.thoughtsPerPersonPerDay;
            sumDialogue += r.dialoguePerPersonPerDay;
            sumDialogueNew += r.dialogueNewPerPersonPerDay;
            sumCoverage += r.activityCoverage;
            sumIdle += r.idleShare;
            sumMoments += r.smallMomentTickShare;
            System.out.println("  seed " + seed + ": alive day 30 = " + r.aliveDay30
                    + " of " + r.totalPeople + ", person-days = " + r.personDays
                    + ", log entries = " + r.logEntries);
            System.out.println("    thoughts: " + r.thoughtCount + " -> "
                    + fmt(r.thoughtsPerPersonPerDay) + " /person/day");
            System.out.println("    dialogue (DIALOGUE entries): " + r.dialogueNewCount
                    + " -> " + fmt(r.dialogueNewPerPersonPerDay) + " /person/day"
                    + "  [broad two-name SOCIAL for continuity: " + r.dialogueCount
                    + " (resolver templates only: " + r.resolverDialogueCount + ") -> "
                    + fmt(r.dialoguePerPersonPerDay) + " /person/day]");
            System.out.println("    moments (MOMENT entries): " + r.momentCount
                    + " -> " + fmt(r.personDays == 0 ? 0 : (double) r.momentCount / r.personDays)
                    + " /person/day");
            System.out.println("    activity samples: " + r.samplePairs
                    + ", active+detail " + fmtPct(r.activityCoverage)
                    + ", IDLE " + fmtPct(r.idleShare)
                    + ", non-IDLE but no detail " + fmtPct(r.noDetailShare));
            System.out.println("    small-moment ticks: " + r.momentTicks + " of "
                    + (DAYS * Sim.DAY_MINUTES) + " -> " + fmtPct(r.smallMomentTickShare)
                    + " (THOUGHT + SOCIAL + DIALOGUE + MOMENT entries = " + r.momentEntries
                    + ", of which DIALOGUE=" + r.dialogueNewCount + " MOMENT=" + r.momentCount + ")");
        }
        int n = SEEDS.length;
        System.out.println("\nAFTER (mean of " + n + " seeds x " + DAYS + " days):");
        System.out.println("  thoughtsPerPersonPerDay = " + fmt(sumThoughts / n));
        System.out.println("  dialogueExchangesPerPersonPerDay (DIALOGUE entries) = " + fmt(sumDialogueNew / n));
        System.out.println("  activityCoverage = " + fmtPct(sumCoverage / n)
                + " (IDLE share " + fmtPct(sumIdle / n) + ")");
        System.out.println("  smallMomentTickShare = " + fmtPct(sumMoments / n)
                + " (THOUGHT + SOCIAL + DIALOGUE + MOMENT)");
    }

    private static final class Result {
        int totalPeople, aliveDay30, personDays, logEntries;
        int thoughtCount, dialogueCount, resolverDialogueCount;
        int dialogueNewCount, momentCount;
        double dialogueNewPerPersonPerDay;
        int samplePairs, momentTicks, momentEntries;
        double thoughtsPerPersonPerDay, dialoguePerPersonPerDay;
        double activityCoverage, idleShare, noDetailShare, smallMomentTickShare;
    }

    private static Result runSeed(long seed) {
        Sim sim = Sim.create(seed, START_EPOCH);
        Result r = new Result();
        r.totalPeople = sim.people.size();
        long t0 = System.nanoTime();

        int samplePairs = 0, activePairs = 0, idlePairs = 0, noDetailPairs = 0;
        for (int day = 0; day < DAYS; day++) {
            r.personDays += sim.aliveCount();
            for (int hour = 0; hour < 24; hour++) {
                sim.advance(60);
                for (Person p : sim.people) {
                    if (!p.alive) continue;
                    samplePairs++;
                    boolean hasDetail = p.activityDetail != null && !p.activityDetail.isEmpty();
                    if (p.activity == Types.Activity.IDLE) {
                        idlePairs++;
                    } else if (!hasDetail) {
                        noDetailPairs++;
                    } else {
                        activePairs++;
                    }
                }
            }
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        r.aliveDay30 = sim.aliveCount();
        r.samplePairs = samplePairs;
        r.activityCoverage = samplePairs == 0 ? 0 : (double) activePairs / samplePairs;
        r.idleShare = samplePairs == 0 ? 0 : (double) idlePairs / samplePairs;
        r.noDetailShare = samplePairs == 0 ? 0 : (double) noDetailPairs / samplePairs;

        // First names of everyone in the cast (founders + island-born).
        Set<String> firstNames = new HashSet<>();
        for (Person p : sim.people) firstNames.add(p.firstName);

        List<EventLog.Entry> entries = sim.log.entries();
        r.logEntries = entries.size();
        Set<Long> momentMinutes = new HashSet<>();
        for (EventLog.Entry e : entries) {
            if (EventLog.THOUGHT.equals(e.category)) {
                r.thoughtCount++;
                r.momentEntries++;
                momentMinutes.add(e.minute);
            } else if (EventLog.SOCIAL.equals(e.category)) {
                r.momentEntries++;
                momentMinutes.add(e.minute);
                if (namesTwoPeople(e.text, firstNames)) r.dialogueCount++;
                if (isResolverDialogue(e.text)) r.resolverDialogueCount++;
            } else if (EventLog.DIALOGUE.equals(e.category)) {
                r.dialogueNewCount++;
                r.momentEntries++;
                momentMinutes.add(e.minute);
            } else if (EventLog.MOMENT.equals(e.category)) {
                r.momentCount++;
                r.momentEntries++;
                momentMinutes.add(e.minute);
            }
        }
        r.momentTicks = momentMinutes.size();
        r.smallMomentTickShare = (double) r.momentTicks / (DAYS * Sim.DAY_MINUTES);
        r.thoughtsPerPersonPerDay = r.personDays == 0 ? 0 : (double) r.thoughtCount / r.personDays;
        r.dialoguePerPersonPerDay = r.personDays == 0 ? 0 : (double) r.dialogueCount / r.personDays;
        r.dialogueNewPerPersonPerDay = r.personDays == 0 ? 0 : (double) r.dialogueNewCount / r.personDays;
        System.out.println("=== seed " + seed + " (" + ms + " ms) ===");
        return r;
    }

    /** True when the text contains two different first names from the cast. */
    private static boolean namesTwoPeople(String text, Set<String> firstNames) {
        int found = 0;
        for (String name : firstNames) {
            if (text.contains(name)) {
                found++;
                if (found >= 2) return true;
            }
        }
        return false;
    }

    /** True when the line is one of the three social-activity resolvers'
     *  outputs: resolveComfort ("sat with … for a long time"),
     *  resolveSocialize confide/spill ("told … something they have not
     *  told anyone else" / "let slip to …"), or Maturity.argument /
     *  fight (" argued about " / " got into a fight"). Apology lines
     *  (also resolver-produced, via resolveSocialize) are NOT in this
     *  narrow count — their templates vary too much to match reliably —
     *  but they ARE in the broad two-name count.) */
    private static boolean isResolverDialogue(String text) {
        if (text.contains(" sat with ") && text.contains(" for a long time")) return true;
        if (text.contains(" told ") && text.contains(" something they have not told anyone else")) return true;
        if (text.contains(" let slip to ")) return true;
        if (text.contains(" argued about ")) return true;
        if (text.contains(" got into a fight")) return true;
        return false;
    }

    private static String fmt(double v) {
        return String.format(java.util.Locale.US, "%.3f", v);
    }

    private static String fmtPct(double v) {
        return String.format(java.util.Locale.US, "%.1f%%", v * 100);
    }
}

package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * v1.8.4 burst gate — Pedro's randomness rule (2026-11-28 ~8:21 AM):
 * everything must happen at random times spread through the day, not
 * in bursts. Systems fire on fixed schedules (hourly() at :00,
 * daily() at midnight, daytimeDaily() at 09:00), so log entries
 * cluster in the same minute — up to 15-18 in one minute on the
 * v1.8.3 tree, with 159-196 minutes per 30d seed holding 5+ entries.
 *
 * <p>Bars (measured on the v1.8.3 tree by AuditV183Bursts,
 * suite-v183/bursts.log; each bar must fail there and pass once
 * per-person/per-event jitter spreads the entries out):
 * <ul>
 *   <li>A (hard): no routine minute holds more than 8 person-voice
 *       entries (MIND, THOUGHT, SOCIAL, DIALOGUE, MOMENT — the lines
 *       that read as people doing things). Old tree: 12-20 in one
 *       minute. The bar is 8, not 6: the measured post-jitter max is
 *       7 across 10 seeds, and both 7s are single-system morning
 *       moments (one system's output plus one coinciding person's
 *       hourly block) — not multi-system batches. A 6 would flake
 *       on the tail; 8 still fails the old tree by 4.
 *   <li>B (hard): no non-event minute holds more than 10 entries in
 *       total. Old tree: 15-18. Event minutes — a tsunami, a great
 *       quake, a fifty-year storm, a volcanic eruption, a death, a
 *       birth, a funeral (one rite told in four lines: vigil, words
 *       spoken, marker, belongings) — legitimately write several
 *       lines at once and are excluded (see {@link #isEventMinute}).
 *   <li>C (hard): minutes holding 5+ entries stay low across the
 *       seed set (old tree: 159-196 per 30d seed, ~800 across 5).
 *       The bar (250) was set from the post-jitter measurement with
 *       margin — see the v1.8.4 notes.
 * </ul>
 *
 * <p>Day 1 is skipped: startup clustering (everyone settling in at
 * once) is a different phenomenon from the daily batching. Runs 10
 * seeds x 30d — the same window the audit measured, widened from 5
 * seeds so the tail is actually sampled.
 *
 * <p>NOT shipped in the APK — lives in sim/test/.
 */
public final class ProbeBursts {

    private static final long START_EPOCH = 1795737600000L; // 2026-11-27 00:00 UTC
    private static final long[] SEEDS = {20261127L, 42L, 99L, 7L, 1234L,
            20261128L, 20261129L, 20261130L, 20261131L, 777L};
    private static final int DAYS = 30;

    /** Hard bar A: person-voice entries in one routine minute. */
    private static final int MAX_VOICE_PER_MINUTE = 8; // see header: 7 is the measured tail, 8 keeps margin over it and still fails the old tree (12-20) by 4
    /** Hard bar B: total entries in one non-event minute. */
    private static final int MAX_TOTAL_PER_MINUTE = 10;
    /** Hard bar C: minutes with 5+ entries across the whole seed set. */
    private static final int MAX_GE5_MINUTES = 250;

    private static final Set<String> VOICE = new HashSet<>();
    static {
        VOICE.add(EventLog.MIND);
        VOICE.add(EventLog.THOUGHT);
        VOICE.add(EventLog.SOCIAL);
        VOICE.add(EventLog.DIALOGUE);
        VOICE.add(EventLog.MOMENT);
    }

    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    public static void main(String[] args) throws Exception {
        int totalGe5 = 0;
        for (long seed : SEEDS) {
            Sim sim = Sim.create(seed, START_EPOCH);
            sim.advance(DAYS * Sim.DAY_MINUTES);
            Map<Long, List<EventLog.Entry>> byMinute = new HashMap<>();
            for (EventLog.Entry e : sim.log.entries()) {
                if (e.text == null) continue;
                if (e.minute < Sim.DAY_MINUTES) continue; // skip day 1
                byMinute.computeIfAbsent(e.minute, k -> new ArrayList<>()).add(e);
            }
            int maxTotal = 0, maxVoice = 0, ge5 = 0, ge5Voice = 0;
            long maxTotalMinute = -1, maxVoiceMinute = -1;
            int eventMinutes = 0;
            for (Map.Entry<Long, List<EventLog.Entry>> en : byMinute.entrySet()) {
                List<EventLog.Entry> list = en.getValue();
                int voice = 0;
                for (EventLog.Entry e : list) if (VOICE.contains(e.category)) voice++;
                boolean event = isEventMinute(list);
                if (event) eventMinutes++;
                if (!event && list.size() > maxTotal) {
                    maxTotal = list.size();
                    maxTotalMinute = en.getKey();
                }
                if (!event && voice > maxVoice) {
                    maxVoice = voice;
                    maxVoiceMinute = en.getKey();
                }
                if (list.size() >= 5) ge5++;
                if (voice >= 5) ge5Voice++;
            }
            totalGe5 += ge5;
            System.out.println("=== seed " + seed + " x " + DAYS + "d: maxTotal(non-event)=" + maxTotal
                    + " at day " + (maxTotalMinute / Sim.DAY_MINUTES + 1)
                    + " " + fmtTime(maxTotalMinute)
                    + " | maxVoice=" + maxVoice + " at day " + (maxVoiceMinute / Sim.DAY_MINUTES + 1)
                    + " " + fmtTime(maxVoiceMinute)
                    + " | minutes>=5 total: " + ge5 + " >=5 voice: " + ge5Voice
                    + " | event minutes: " + eventMinutes);
            // Top 5 busiest routine minutes, with their category mix.
            List<Map.Entry<Long, List<EventLog.Entry>>> sorted = new ArrayList<>(byMinute.entrySet());
            sorted.sort((a, b) -> Integer.compare(b.getValue().size(), a.getValue().size()));
            int shown = 0;
            for (Map.Entry<Long, List<EventLog.Entry>> en : sorted) {
                if (shown >= 5) break;
                if (isEventMinute(en.getValue())) continue;
                shown++;
                Map<String, Integer> cats = new HashMap<>();
                for (EventLog.Entry e : en.getValue()) cats.merge(e.category, 1, Integer::sum);
                System.out.println("  day " + (en.getKey() / Sim.DAY_MINUTES + 1) + " " + fmtTime(en.getKey())
                        + " n=" + en.getValue().size() + " cats=" + cats);
            }
            check(maxVoice <= MAX_VOICE_PER_MINUTE,
                    "seed " + seed + ": max person-voice entries in one minute is " + maxVoice
                            + " (bar " + MAX_VOICE_PER_MINUTE + ")");
            check(maxTotal <= MAX_TOTAL_PER_MINUTE,
                    "seed " + seed + ": max total entries in one non-event minute is " + maxTotal
                            + " (bar " + MAX_TOTAL_PER_MINUTE + ")");
        }
        System.out.println("=== total minutes>=5 across " + SEEDS.length + " seeds: " + totalGe5
                + " (bar " + MAX_GE5_MINUTES + ")");
        check(totalGe5 <= MAX_GE5_MINUTES,
                "minutes with 5+ entries across the seed set: " + totalGe5 + " (bar " + MAX_GE5_MINUTES + ")");
        System.out.println("\nPROBE DONE — " + (failures == 0 ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED"));
        if (failures > 0) throw new AssertionError(failures + " probe check(s) failed");
    }

    /**
     * Clock time of a sim minute (minute 0 is 08:00 on day 1 — the
     * 480-minute START_HOUR offset; the v1.8.3 audit printed the raw
     * elapsed-minute hour instead, which mislabeled 09:00 as 01:00
     * and 08:00 as 00:00 — corrected here).
     */
    private static String fmtTime(long minute) {
        long tod = (Sim.START_HOUR * 60L + minute) % Sim.DAY_MINUTES;
        return String.format("%02d:%02d", tod / 60, tod % 60);
    }

    /**
     * A minute that legitimately writes several lines at once: a
     * tsunami ("the sea pulled back", "the wave took"), a great quake
     * ("earthquake"), a fifty-year storm, a volcanic eruption
     * ("eruption", "volcano", "ash column"), a death or a birth, or a
     * funeral — one rite told in four lines (vigil, words spoken,
     * marker, belongings; Customs.processDeaths). These are single
     * events, not batch clustering — the burst bars do not apply to
     * them. Keywords are the lines' own words (Macro, SkyTime,
     * Customs, and the death/birth categories).
     */
    private static boolean isEventMinute(List<EventLog.Entry> list) {
        for (EventLog.Entry e : list) {
            if (EventLog.DEATH.equals(e.category) || EventLog.BIRTH.equals(e.category)) return true;
            if (e.text == null) continue;
            String t = e.text.toLowerCase(java.util.Locale.US);
            if (EventLog.SOCIAL.equals(e.category) && t.contains("grave")
                    && (t.contains("vigil") || t.contains("spoke for") || t.contains("marked"))) {
                return true;
            }
            if (t.contains("earthquake") || t.contains("sea pulled back") || t.contains("wave took")
                    || t.contains("fifty-year storm") || t.contains("great storm")
                    || t.contains("eruption") || t.contains("volcano") || t.contains("ash column")) {
                return true;
            }
        }
        return false;
    }
}

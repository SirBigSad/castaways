package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Coordinator audit (NOT a ship gate): baseline measurement of log
 * clustering ("bursts") on the v1.8.3 tree, for Pedro's randomness
 * rule (2026-11-28 ~8:21 AM — everything must happen at random times
 * spread through the day, not in bursts). Systems fire on fixed
 * schedules (daytimeDaily at 09:00, daily() at midnight, hourly
 * ticks), so entries cluster in the same minute.
 *
 * <p>Counts log entries per sim minute over a 30d seed (the window
 * the v1.8.4 burst probe will use) and a 365d seed, and prints the
 * busiest minutes with their hour and category mix. The v1.8.4
 * coordinator sets the burst probe's bar from these numbers: the bar
 * must sit clearly below the current clustering, so the probe fails
 * on this tree and passes once per-person/per-event jitter spreads
 * the entries out.
 */
public final class AuditV183Bursts {
    public static void main(String[] args) {
        measure(20261127L, 30);
        measure(20261127L, 365);
        measure(42L, 30);
    }

    private static void measure(long seed, int days) {
        Sim sim = Sim.create(seed, 1795737600000L);
        sim.advance(days * Sim.DAY_MINUTES);
        Map<Long, List<EventLog.Entry>> byMinute = new HashMap<>();
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.text == null) continue;
            byMinute.computeIfAbsent(e.minute, k -> new ArrayList<>()).add(e);
        }
        int total = 0;
        int max = 0;
        long maxMinute = -1;
        int ge3 = 0, ge5 = 0, ge8 = 0, ge10 = 0;
        for (Map.Entry<Long, List<EventLog.Entry>> en : byMinute.entrySet()) {
            int n = en.getValue().size();
            total += n;
            if (n > max) { max = n; maxMinute = en.getKey(); }
            if (n >= 3) ge3++;
            if (n >= 5) ge5++;
            if (n >= 8) ge8++;
            if (n >= 10) ge10++;
        }
        System.out.println("=== seed " + seed + " x " + days + "d: entries=" + total
                + " minutesWithEntries=" + byMinute.size()
                + " maxPerMinute=" + max + " at day " + (maxMinute / Sim.DAY_MINUTES + 1)
                + " island hour " + (sim.clockMinute(maxMinute) / 60)
                + " min " + (sim.clockMinute(maxMinute) % 60)
                + " | minutes>=3: " + ge3 + " >=5: " + ge5 + " >=8: " + ge8 + " >=10: " + ge10);
        // Top 10 busiest minutes, with the hour and the categories in them.
        List<Map.Entry<Long, List<EventLog.Entry>>> sorted = new ArrayList<>(byMinute.entrySet());
        sorted.sort((a, b) -> Integer.compare(b.getValue().size(), a.getValue().size()));
        for (int i = 0; i < Math.min(10, sorted.size()); i++) {
            Map.Entry<Long, List<EventLog.Entry>> en = sorted.get(i);
            long m = en.getKey();
            Map<String, Integer> cats = new HashMap<>();
            for (EventLog.Entry e : en.getValue()) cats.merge(e.category, 1, Integer::sum);
            System.out.println("  day " + (m / Sim.DAY_MINUTES + 1) + " "
                    + String.format("%02d:%02d", sim.clockMinute(m) / 60, sim.clockMinute(m) % 60)
                    + " n=" + en.getValue().size() + " cats=" + cats);
            for (EventLog.Entry e : en.getValue()) {
                String t = e.text.length() > 90 ? e.text.substring(0, 90) + "..." : e.text;
                System.out.println("      [" + e.category + "] " + t);
            }
        }
        // How many entries land in the two fixed batch hours (09:00
        // daytimeDaily, 00:00 daily) vs the rest of the day.
        int at0900 = 0, at0000 = 0;
        for (Map.Entry<Long, List<EventLog.Entry>> en : byMinute.entrySet()) {
            long tod = en.getKey() % Sim.DAY_MINUTES;
            if (tod == 540) at0900 += en.getValue().size();
            if (tod == 0) at0000 += en.getValue().size();
        }
        System.out.println("  batch hours: entries at 09:00 = " + at0900
                + " (" + String.format("%.1f", 100.0 * at0900 / total) + "%), at 00:00 = " + at0000
                + " (" + String.format("%.1f", 100.0 * at0000 / total) + "%)");
        System.out.println("AUDIT DONE seed=" + seed + " days=" + days);
    }
}

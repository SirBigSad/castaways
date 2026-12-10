package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * v1.5 L4 — the compact archive for old log entries.
 *
 * <p>The full event log grows without bound: a 365-day run is ~18k entries,
 * a 10-year run would be ~170k, and every one of them rides in every save
 * and every load. The archive is the other half of that promise: entries
 * older than {@link EventLog#RECENT_DAYS} days are folded into one
 * {@link DaySummary} per day — per-category counts plus up to three
 * representative texts — so a decade of history costs one small object per
 * day instead of thousands of full entries.
 *
 * <p>Two guarantees, both load-bearing for every future version:
 * <ul>
 *   <li>permanent-record events (death, birth, milestone, faction,
 *       discovery — see {@link EventLog#isPermanentCategory}) are NEVER
 *       archived: they stay full-text in the log forever;</li>
 *   <li>the archive round-trips through JSON exactly (same days, same
 *       counts, same headlines) and loads tolerantly — a save with no
 *       archive key (v1.0.0–v1.4.0) simply has an empty archive.</li>
 * </ul>
 *
 * <p>The archive is deterministic: it is built only from the entries
 * themselves (no RNG), in day order, so two runs of the same seed produce
 * byte-identical archives. The UI reads it through {@link #days()} and
 * {@link #betweenDays(int, int)}; the away summary renders it through
 * {@link DaySummary#render()}.
 */
public final class LogArchive {

    /** One archived day: what happened, counted, with a few voices kept. */
    public static final class DaySummary {
        /** 0-based day number (day 1 = 0). */
        public final int day;
        /** Archived entries that day, by category. */
        public final Map<String, Integer> counts;
        /** Up to {@link LogArchive#MAX_HEADLINES} representative full texts. */
        public final List<String> headlines;
        /** Total archived entries that day (sum of {@link #counts}). */
        public final int total;

        public DaySummary(int day, Map<String, Integer> counts, List<String> headlines) {
            this.day = day;
            this.counts = new TreeMap<>(counts);
            this.headlines = new ArrayList<>(headlines);
            int n = 0;
            for (int c : counts.values()) n += c;
            this.total = n;
        }

        /** One line for the away summary: counts first, headlines follow. */
        public String render() {
            StringBuilder sb = new StringBuilder();
            sb.append("Day ").append(day + 1).append(": ").append(total)
                    .append(total == 1 ? " entry — " : " entries — ");
            // Counts biggest first, ties broken by category name so the
            // rendering is identical on every JVM.
            List<Map.Entry<String, Integer>> sorted = new ArrayList<>(counts.entrySet());
            sorted.sort((a, b) -> {
                int byCount = Integer.compare(b.getValue(), a.getValue());
                return byCount != 0 ? byCount : a.getKey().compareTo(b.getKey());
            });
            for (int i = 0; i < sorted.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(sorted.get(i).getValue()).append(' ').append(sorted.get(i).getKey());
            }
            sb.append('.');
            for (String h : headlines) sb.append("\n  - ").append(h);
            return sb.toString();
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("day", day);
            m.put("total", total);
            m.put("counts", new TreeMap<>(counts));
            m.put("headlines", new ArrayList<>(headlines));
            return m;
        }

        @SuppressWarnings("unchecked")
        public static DaySummary fromJson(Map<String, Object> m) {
            int day = Json.integer(m, "day", 0);
            Map<String, Integer> counts = new TreeMap<>();
            for (Map.Entry<String, Object> e : Json.obj(m, "counts").entrySet()) {
                if (e.getValue() instanceof Number) counts.put(e.getKey(), ((Number) e.getValue()).intValue());
            }
            List<String> headlines = new ArrayList<>();
            for (Object o : Json.list(m, "headlines")) {
                if (o instanceof String) headlines.add((String) o);
            }
            return new DaySummary(day, counts, headlines);
        }
    }

    /** Headlines kept per archived day — enough to remember the day's shape. */
    public static final int MAX_HEADLINES = 3;
    /** Headline text is capped so one long entry cannot bloat the archive. */
    public static final int MAX_HEADLINE_CHARS = 200;

    private final List<DaySummary> days = new ArrayList<>();
    private int totalArchived = 0;

    /** Archived days, oldest first. */
    public List<DaySummary> days() { return days; }

    /** Total entries folded into the archive so far. */
    public int totalArchived() { return totalArchived; }

    /** Archived days in a 0-based day range, inclusive. */
    public List<DaySummary> betweenDays(int fromDay, int toDay) {
        List<DaySummary> out = new ArrayList<>();
        for (DaySummary d : days) if (d.day >= fromDay && d.day <= toDay) out.add(d);
        return out;
    }

    /** Archived entries in a sim-minute range, counted from the day totals. */
    public int countInRange(long fromMinute, long toMinute) {
        int fromDay = (int) (fromMinute / Sim.DAY_MINUTES);
        int toDay = (int) (toMinute / Sim.DAY_MINUTES);
        int n = 0;
        for (DaySummary d : betweenDays(fromDay, toDay)) n += d.total;
        return n;
    }

    /** Add a day summary, keeping the list in ascending day order. */
    public void addDay(DaySummary d) {
        int i = 0;
        while (i < days.size() && days.get(i).day < d.day) i++;
        if (i < days.size() && days.get(i).day == d.day) {
            totalArchived += d.total - days.get(i).total;
            days.set(i, d);
            return;
        }
        days.add(i, d);
        totalArchived += d.total;
    }

    public List<Object> toJson() {
        List<Object> out = new ArrayList<>(days.size());
        for (DaySummary d : days) out.add(d.toJson());
        return out;
    }

    public static LogArchive fromJson(List<Object> raw) {
        LogArchive archive = new LogArchive();
        for (Object o : raw) {
            if (o instanceof Map) {
                @SuppressWarnings("unchecked")
                DaySummary d = DaySummary.fromJson((Map<String, Object>) o);
                archive.days.add(d);
                archive.totalArchived += d.total;
            }
        }
        return archive;
    }
}

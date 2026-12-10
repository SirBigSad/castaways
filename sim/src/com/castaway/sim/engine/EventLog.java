package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The event log. Every entry has a real timestamp (sim minute offset from the
 * sim start epoch), a category, an optional person, and plain-language text
 * in an in-world voice. Entries are compact: a minute, a short category and
 * a single string.
 *
 * <p>v1.5 L4: the log no longer grows without bound. Full text is kept for
 * the recent window ({@link #RECENT_DAYS} days) and for permanent-record
 * events forever; older everyday entries are folded into the
 * {@link LogArchive} as one compact summary per day
 * (see {@link #compactOld(long)}). A 10-year run stays bounded: the
 * in-memory log is ~90 days of entries plus the permanent record, and the
 * archive is one small object per day.
 */
public final class EventLog {
    /** Categories, kept short for compact storage. */
    public static final String BIRTH = "birth";
    public static final String DEATH = "death";
    public static final String HEALTH = "health";
    public static final String FOOD = "food";
    public static final String WATER = "water";
    public static final String FIRE = "fire";
    public static final String SHELTER = "shelter";
    public static final String WEATHER = "weather";
    public static final String DISCOVERY = "discovery";
    public static final String SOCIAL = "social";
    public static final String FACTION = "faction";
    public static final String MIND = "mind";
    /** A private inner thought (first-person text; rendered distinctly). */
    public static final String THOUGHT = "thought";
    // v1.4 consciousness: a dream dreamt while asleep (first-person text,
    // rendered distinctly, like a thought) and a moral choice weighed
    // aloud in the log (deliberation + outcome, rendered italic).
    public static final String DREAM = "dream";
    public static final String MORAL = "moral";
    // v1.6.2 aliveness: a short spoken exchange between two people
    // (display-only — no stat effects) and a small visible moment
    // (someone laughing, humming, noticing a bird). Both are everyday
    // life, not permanent record: they archive like any other entry.
    public static final String DIALOGUE = "dialogue";
    public static final String MOMENT = "moment";
    public static final String SKILL = "skill";
    public static final String CRAFT = "craft";
    public static final String DAILY = "daily";
    // v1.5 life-cycle: a birthday, a first step, a stage of growing up,
    // a death anniversary — a milestone in a life, not a daily chore.
    public static final String MILESTONE = "milestone";
    // v1.6 escape: someone sailed out of sight on the raft — not a
    // death (they may be alive), not a rescue (nobody came for them).
    public static final String DEPARTURE = "departure";

    /**
     * v1.7.3 sleep coherence: categories whose entries are something the
     * attributed person DOES while awake — talking, thinking, noticing,
     * making, learning, feeling in words, deciding, discovering, eating,
     * fetching, tending. A sleeping person produces none of these; only
     * DREAM is allowed while asleep. HEALTH is deliberately NOT here: a
     * body can catch a cold or wake with a toothache while its owner
     * sleeps. BIRTH / DEATH / FACTION / DEPARTURE / WEATHER / DAILY /
     * MILESTONE are events, not actions, and are unattributed or
     * sleep-compatible.
     */
    public static boolean isWakingCategory(String category) {
        return DIALOGUE.equals(category) || THOUGHT.equals(category)
                || MOMENT.equals(category) || CRAFT.equals(category)
                || SKILL.equals(category) || SOCIAL.equals(category)
                || MIND.equals(category) || MORAL.equals(category)
                || DISCOVERY.equals(category) || FOOD.equals(category)
                || WATER.equals(category) || FIRE.equals(category)
                || SHELTER.equals(category);
    }

    public static final class Entry {
        /** Sim minute since the sim started. */
        public final long minute;
        public final String category;
        /** Person id this entry is about, or -1. */
        public final int personId;
        public final String text;

        public Entry(long minute, String category, int personId, String text) {
            this.minute = minute;
            this.category = category;
            this.personId = personId;
            this.text = text;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("m", minute);
            m.put("c", category);
            m.put("p", personId);
            m.put("t", text);
            return m;
        }

        public static Entry fromJson(Map<String, Object> m) {
            return new Entry(Json.lng(m, "m", 0), Json.str(m, "c", ""),
                    Json.integer(m, "p", -1), Json.str(m, "t", ""));
        }
    }

    private final List<Entry> entries = new ArrayList<>();

    // v1.5 L4: full text is kept for this many recent days; older everyday
    // entries are folded into the archive. Permanent-record categories
    // (below) are never archived, however old they get.
    public static final int RECENT_DAYS = 90;

    /** The compact archive of old entries, one summary per day. */
    public final LogArchive archive = new LogArchive();

    /**
     * Categories that are part of the permanent record and stay full-text
     * forever: a death, a birth, a milestone, a faction forming or
     * falling apart, a place discovered. Everything else is everyday
     * life and may be archived once it leaves the recent window.
     */
    private static final Set<String> PERMANENT_CATEGORIES = new HashSet<>(Arrays.asList(
            DEATH, BIRTH, MILESTONE, FACTION, DISCOVERY, DEPARTURE));

    public static boolean isPermanentCategory(String category) {
        return PERMANENT_CATEGORIES.contains(category);
    }

    public void add(long minute, String category, int personId, String text) {
        entries.add(new Entry(minute, category, personId, text));
    }

    public List<Entry> entries() { return entries; }

    public int size() { return entries.size(); }

    /** Entries folded into the archive so far. */
    public int archivedCount() { return archive.totalArchived(); }

    /** Full entries still held plus archived entries (the whole history). */
    public int totalEntryCount() { return entries.size() + archive.totalArchived(); }

    /**
     * v1.5 L4: fold every non-permanent entry older than
     * {@code cutoffMinute} into the archive, grouped by day, and drop it
     * from the full-text list. Permanent-record entries stay where they
     * are, however old. Deterministic (no RNG) and order-preserving, so
     * two runs of the same seed compact identically. Called once a day
     * from {@link Sim#daily} with a cutoff 90 days back; cheap, because
     * the full-text list is bounded by the recent window plus the
     * permanent record.
     */
    public void compactOld(long cutoffMinute) {
        if (entries.isEmpty()) return;
        List<Entry> keep = new ArrayList<>(entries.size());
        Map<Integer, List<Entry>> byDay = new TreeMap<>();
        for (Entry e : entries) {
            if (e.minute < cutoffMinute && !isPermanentCategory(e.category)) {
                int day = (int) (e.minute / Sim.DAY_MINUTES);
                byDay.computeIfAbsent(day, k -> new ArrayList<>()).add(e);
            } else {
                keep.add(e);
            }
        }
        if (byDay.isEmpty()) return;
        entries.clear();
        entries.addAll(keep);
        for (Map.Entry<Integer, List<Entry>> day : byDay.entrySet()) {
            archive.addDay(summarizeDay(day.getKey(), day.getValue()));
        }
    }

    /** One day of old entries, counted per category, with a few voices kept. */
    private static LogArchive.DaySummary summarizeDay(int day, List<Entry> dayEntries) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Entry e : dayEntries) counts.merge(e.category, 1, Integer::sum);
        // Headlines: the first entry of each category in this priority
        // order — the day's shape, in the order a reader would ask about
        // it — up to three. Text is capped so one long entry cannot bloat
        // the archive.
        List<String> headlines = new ArrayList<>();
        for (String category : new String[]{
                HEALTH, SOCIAL, FOOD, WATER, SKILL, CRAFT, MIND, DREAM, MORAL,
                THOUGHT, FIRE, SHELTER, WEATHER, DAILY}) {
            if (headlines.size() >= LogArchive.MAX_HEADLINES) break;
            for (Entry e : dayEntries) {
                if (category.equals(e.category)) {
                    String text = e.text;
                    if (text.length() > LogArchive.MAX_HEADLINE_CHARS) {
                        text = text.substring(0, LogArchive.MAX_HEADLINE_CHARS) + "…";
                    }
                    headlines.add(text);
                    break;
                }
            }
        }
        return new LogArchive.DaySummary(day, counts, headlines);
    }

    /** v1.9.1: the day's summary from the entries still held in full
     *  text (the recent window), for the Archive chronicle's daily
     *  line. Permanent-record entries are excluded, exactly as
     *  {@link #compactOld} excludes them when it folds a day into the
     *  archive — so a day counted here and a day counted there mean
     *  the same thing, and a day is never counted twice. Null when the
     *  day holds no everyday entries. Deterministic (no RNG). */
    public LogArchive.DaySummary summarizeRecentDay(int day) {
        long from = (long) day * Sim.DAY_MINUTES;
        long to = from + Sim.DAY_MINUTES;
        List<Entry> dayEntries = new ArrayList<>();
        for (Entry e : entries) {
            if (e.minute >= from && e.minute < to && !isPermanentCategory(e.category)) {
                dayEntries.add(e);
            }
        }
        if (dayEntries.isEmpty()) return null;
        return summarizeDay(day, dayEntries);
    }

    /** The archive as JSON (a list of day summaries); see {@link LogArchive}. */
    public List<Object> archiveToJson() {
        return archive.toJson();
    }

    /** Replace the archive from JSON; a missing key loads as an empty archive. */
    public void archiveFromJson(List<Object> raw) {
        LogArchive loaded = LogArchive.fromJson(raw);
        archive.days().clear();
        for (LogArchive.DaySummary d : loaded.days()) archive.addDay(d);
    }

    /** All entries from a given sim minute onwards. */
    public List<Entry> since(long minute) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries) if (e.minute >= minute) out.add(e);
        return out;
    }

    /** Entries in a minute range, inclusive. */
    public List<Entry> between(long fromMinute, long toMinute) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries) if (e.minute >= fromMinute && e.minute <= toMinute) out.add(e);
        return out;
    }

    public List<Object> toJson() {
        List<Object> out = new ArrayList<>(entries.size());
        for (Entry e : entries) out.add(e.toJson());
        return out;
    }

    public static EventLog fromJson(List<Object> raw) {
        EventLog log = new EventLog();
        for (Object o : raw) {
            if (o instanceof Map) log.entries.add(Entry.fromJson((Map<String, Object>) o));
        }
        return log;
    }
}

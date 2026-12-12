package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.9 group 6 — Archive and its burning: the colony's records as
 * PHYSICAL things.
 *
 * <p>Three records, each a physical object with a place and a copy
 * count — not an abstract database:
 * <ul>
 *   <li>the law tablets ({@link Civilization} laws) — propped by the fire;</li>
 *   <li>the chronicle ({@link LogArchive} day summaries) — kept in the
 *       largest shelter;</li>
 *   <li>the maps ({@link IslandPast} — the wreck's story, the ruins,
 *       the carvings) — rolled in bark, in the keeper's shelter.</li>
 * </ul>
 *
 * <p>KEEPING / COPYING: a scribe copies a record. The scribe is the
 * school's teacher when the school has met ({@link Civilization#schoolTeacher}),
 * else the adult best at teaching — the school/specialist tie from
 * Civilization. Copying is a real task: the scribe practises teaching
 * (+0.5, the apprentice rate) and the copy count grows, capped at
 * {@link #MAX_COPIES} per record. A copy can carry a copyist's error —
 * a variant line, always parameterised (scribe, record, day, a drawn
 * number or a law name), never a fixed repeated string — and the
 * variant is stored on the record, so a later reader can dispute it.
 *
 * <p>LOSS / BURNING: two ways a copy dies. A roaring fire in dry wind
 * (the same conditions {@link Fire#maybeSpread} reads) can throw
 * sparks onto the record stored nearest the fire. And a copy can be
 * burned deliberately: when a record carries a copyist's variant,
 * someone may dispute what it says and burn the copy in anger; when
 * someone has died in the last week, a grieving person may burn a
 * copy too. Burning costs affinity between burner and keeper. At most
 * one loss a day, a fortnight between burnings, a week between fire
 * losses — the archive thins, it does not vanish overnight.
 *
 * <p>MEMORY VS FORGETTING: when the last copy of a record is lost,
 * its contents fade from the Codex. The record is flagged lost, and
 * what remains is only a remnant — what the camp still remembers
 * (the first law's name, one chronicle headline, the boat's name).
 * The Codex page says so honestly: "this record is lost; what
 * remains is...". A lost record can be rewritten from memory by a
 * scribe, but only the remnant comes back — a rewritten chronicle
 * holds one remembered day, not the whole past.
 *
 * <p>SAFETY: the archive tracks COPIES of records only. Losing a copy
 * never touches the live event log, the {@link LogArchive}, the
 * Civilization laws, or the save file. No new death paths, no free
 * resources, no food or tools move.
 *
 * <p>All chance rolls AND all phrasing variant picks flow through
 * {@code sim.archiveRng}, a dedicated stream seeded from the world
 * seed, so the archive never re-rolls the world's luck. The phrasing
 * picks deliberately do NOT use the shared {@code aliveRng} stream,
 * against the usual convention: {@code aliveRng} is not purely
 * display in this codebase — its draws gate dialogue, and dialogue
 * moves mutual affinity by &plusmn;0.5 and plants kindness memories
 * ({@link Aliveness#applyDialogueEffects}), which feed back into
 * Agent decisions and survival. The first version of this group
 * picked on {@code aliveRng} and the 10-seed balance check failed
 * (365d founders mean 4.70 vs the 5.30 flag-off reference, same
 * seeds) — the loss came through the aliveRng/dialogue channel.
 * With picks on the group's own stream the A/B should be exact.
 * The shared used-line sets are still honoured ({@link Phrasing#pick}
 * scans them), so the 7-day no-repeat rule still holds; only the
 * random start comes from the group's stream. State lives on
 * {@link Sim#archive} and persists in JSON with tolerant defaults —
 * a v1.8.13 save loads with no records yet.
 *
 * <p>Called once a day from {@link Sim#daytimeDaily()} at the slot 19
 * hook (see {@code // v1.9 archive:}).
 *
 * <p>v1.9.1 — the chronicle is a LIVING record, not a snapshot. The
 * header and day-lines {@link #chronicleContents} writes at creation
 * cover only the days archived so far, so {@link #appendChronicle}
 * (called from {@link #tickDaily}) appends one line per completed day
 * as days pass and rewrites the header in place — "Day 1 to day 366,
 * N entries kept" on day 366, with N still the honest count of
 * entries the chronicle has recorded. A day's line comes from the
 * {@link LogArchive} day summary when the day has been archived, else
 * from the live log's still-held entries for that day (see
 * {@link EventLog#summarizeRecentDay}); either way a day is written
 * exactly once, tracked by {@link #chronicleLastDay}, and nothing is
 * ever rebuilt from the live log — a lost record's forgotten days
 * stay forgotten (a rewrite restarts the chronicle from today, it
 * does not backfill). The contents stay bounded: the header plus the
 * most recent {@link #CHRONICLE_MAX_DAY_LINES} day-lines; the header
 * keeps totalling every entry ever recorded, so the count grows
 * honestly even as the oldest lines leave the bark.
 */
public final class Archive {

    /** Copies held per record at most — the archive is a shelf, not a library. */
    static final int MAX_COPIES = 3;
    /** Chance per record per day that the scribe makes a copy (when one can be made). */
    static final double COPY_CHANCE = 0.10;
    /** Chance a copy carries a copyist's error. */
    static final double VARIANT_CHANCE = 0.35;
    /** Chance per day of a fire loss while the spread conditions hold. */
    static final double FIRE_LOSS_CHANCE = 0.02;
    /** Chance per day of a deliberate burning while its gate is open. */
    static final double BURN_CHANCE = 0.012;
    /** Chance per day a lost record is rewritten from memory. */
    static final double REWRITE_CHANCE = 0.10;
    /** Days between deliberate burnings (a slow burn, not a drumbeat). */
    static final int BURN_COOLDOWN_DAYS = 14;
    /** Days between fire losses of archive copies. */
    static final int FIRE_COOLDOWN_DAYS = 7;
    /** A death this recent can drive a grieving burning. */
    static final int GRIEF_DAYS = 7;
    /** Day-lines kept in a chronicle's contents at most (plus the
     *  header line): a bark record cannot hold twenty years of daily
     *  lines, so the scribe keeps the recent year in full; the header
     *  still totals every entry the chronicle has ever recorded. */
    static final int CHRONICLE_MAX_DAY_LINES = 365;

    /** The three record kinds, in creation order. */
    public static final String KIND_LAWS = "laws";
    public static final String KIND_CHRONICLE = "chronicle";
    public static final String KIND_MAPS = "maps";

    /** One physical record: its copies, its place, its variants, its fate. */
    public static final class Record {
        public String kind;
        public String title;
        public String location;
        public int keeperId;
        /** Copies held, original included. 0 = lost. */
        public int copies;
        public long createdMinute;
        /** Contents snapshot: law names, chronicle day lines, wreck pieces. */
        public final List<String> contents = new ArrayList<>();
        /** Copyist-error variant notes, oldest first (each parameterised). */
        public final List<String> variants = new ArrayList<>();
        /** True once the last copy is gone. */
        public boolean lost;
        public long lastCopyLostMinute = -1;
        public String lostCause = "";
        /** What the camp still remembers after the loss. */
        public String remnant = "";
        /** Contents a rewrite-from-memory restores (a subset of the old contents). */
        public final List<String> rememberedContents = new ArrayList<>();
        public int copiesMade;
        public int copiesLost;

        public Record(String kind, String title, String location, int keeperId, long minute) {
            this.kind = kind;
            this.title = title;
            this.location = location;
            this.keeperId = keeperId;
            this.copies = 1;
            this.createdMinute = minute;
            this.copiesMade = 1;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("kind", kind);
            m.put("title", title);
            m.put("location", location);
            m.put("keeper", keeperId);
            m.put("copies", copies);
            m.put("createdMinute", createdMinute);
            m.put("contents", new ArrayList<>(contents));
            m.put("variants", new ArrayList<>(variants));
            m.put("lost", lost);
            m.put("lastCopyLostMinute", lastCopyLostMinute);
            m.put("lostCause", lostCause);
            m.put("remnant", remnant);
            m.put("rememberedContents", new ArrayList<>(rememberedContents));
            m.put("copiesMade", copiesMade);
            m.put("copiesLost", copiesLost);
            return m;
        }

        @SuppressWarnings("unchecked")
        public static Record fromJson(Map<String, Object> m) {
            Record r = new Record(Json.str(m, "kind", KIND_LAWS), Json.str(m, "title", "a record"),
                    Json.str(m, "location", "in the camp"), Json.integer(m, "keeper", -1),
                    Json.lng(m, "createdMinute", 0));
            r.copies = Math.max(0, Json.integer(m, "copies", 1));
            for (Object o : Json.list(m, "contents")) if (o instanceof String) r.contents.add((String) o);
            for (Object o : Json.list(m, "variants")) if (o instanceof String) r.variants.add((String) o);
            r.lost = Json.bool(m, "lost", r.copies == 0);
            r.lastCopyLostMinute = Json.lng(m, "lastCopyLostMinute", -1);
            r.lostCause = Json.str(m, "lostCause", "");
            r.remnant = Json.str(m, "remnant", "");
            for (Object o : Json.list(m, "rememberedContents")) if (o instanceof String) r.rememberedContents.add((String) o);
            r.copiesMade = Math.max(0, Json.integer(m, "copiesMade", r.copies));
            r.copiesLost = Math.max(0, Json.integer(m, "copiesLost", 0));
            return r;
        }
    }

    // ------------------------------------------------------------ state
    /** The records, oldest first. */
    public final List<Record> records = new ArrayList<>();
    /** Last deliberate burning; -100000 so the first is never blocked by the cooldown. */
    public long lastBurnMinute = -100000;
    public long lastFireLossMinute = -100000;
    /** Last burner / last scribe, for the person page. */
    public int lastBurnerId = -1;
    public long lastBurnMinuteForPerson = -1;
    public int lastScribeId = -1;
    public long lastCopyMinute = -1;

    // ------------------------------------------------------------ counters (diagnostic, persisted)
    public int recordsCreated;
    public int copiesMade;
    public int copiesLost;
    public int copiesLostToFire;
    public int copiesBurned;
    public int disputes;
    public int variantErrors;
    public int rewritesFromMemory;

    // ------------------------------------------------------------ chronicle bookkeeping (persisted)
    /** First 0-based day the living chronicle covers (-1 = never seeded,
     *  e.g. a pre-v1.9.1 save — seeded from the record on first tick). */
    public int chronicleFirstDay = -1;
    /** Last completed 0-based day whose line is written in the chronicle. */
    public int chronicleLastDay = -1;
    /** Entries the chronicle's header has counted in total. */
    public int chronicleTotalEntries = -1;
    /** True when contents[0] is the live header this chronicle is
     *  maintaining; false just after a rewrite from memory, while
     *  contents[0] is still the remembered fragment and the fresh
     *  header is written on the first new day-line. */
    public boolean chronicleHeaderLive = true;

    // ------------------------------------------------------------ accessors

    public Record record(String kind) {
        for (Record r : records) if (kind.equals(r.kind)) return r;
        return null;
    }

    /** Copies held of a record (0 when it never existed or is lost). */
    public int copiesOf(String kind) {
        Record r = record(kind);
        return r == null ? 0 : r.copies;
    }

    /** True when the record existed and its last copy is gone. */
    public boolean isLost(String kind) {
        Record r = record(kind);
        return r != null && r.lost;
    }

    public boolean hasAnything() {
        return !records.isEmpty();
    }

    /** What the Codex shows for a record: its contents while a copy
     *  survives, its remnant once it is lost. */
    public List<String> contentsOf(String kind) {
        Record r = record(kind);
        if (r == null) return new ArrayList<>();
        if (r.copies > 0) return new ArrayList<>(r.contents);
        return new ArrayList<>(r.rememberedContents);
    }

    /** The honest lost line for the Codex page. */
    public String lostSummary(String kind) {
        Record r = record(kind);
        if (r == null || !r.lost) return "";
        String cause = "fire".equals(r.lostCause) ? "burned in a fire"
                : "burned".equals(r.lostCause) ? "burned deliberately" : "lost";
        return "This record is lost — the last copy was " + cause + ". What remains is "
                + (r.remnant.isEmpty() ? "only the memory that it existed." : r.remnant + ".");
    }

    /** The scribe: the school's teacher when the school has met, else
     *  the awake adult best at teaching. Ties the copying task to the
     *  school and the specialists of Civilization. */
    public Person scribe(Sim sim) {
        Person teacher = sim.civilization.schoolTeacher(sim);
        if (teacher != null) return teacher;
        Person best = null;
        double bestSkill = 5;
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears < 18 || p.activity == Types.Activity.SLEEP) continue;
            double s = p.skill(Types.Skill.TEACHING);
            if (s > bestSkill) { bestSkill = s; best = p; }
        }
        return best;
    }

    // ------------------------------------------------------------ daily tick

    /** Once a day at the slot-19 hook (daytime content). */
    public void tickDaily(Sim sim) {
        maybeCreateRecords(sim);
        appendChronicle(sim);
        maybeCopy(sim);
        // At most one loss a day: fire first, else a deliberate burning.
        if (!maybeFireLoss(sim)) maybeBurn(sim);
        maybeRewriteFromMemory(sim);
    }

    // ------------------------------------------------------------ creation

    private void maybeCreateRecords(Sim sim) {
        if (record(KIND_LAWS) == null && !sim.civilization.laws.isEmpty()) {
            Person writer = sim.getPerson(sim.civilization.laws.get(0).writerId);
            if (writer == null || !writer.alive) writer = scribe(sim);
            createRecord(sim, KIND_LAWS, "the law tablets", "propped by the fire",
                    writer == null ? -1 : writer.id, lawContents(sim));
        }
        if (record(KIND_CHRONICLE) == null && !sim.log.archive.days().isEmpty()) {
            Person keeper = scribe(sim);
            createRecord(sim, KIND_CHRONICLE, "the chronicle", "kept in the largest shelter",
                    keeper == null ? -1 : keeper.id, chronicleContents(sim));
        }
        if (record(KIND_MAPS) == null
                && (sim.islandPast.ruinsFound || sim.islandPast.wreckPiecesFound > 0
                        || sim.islandPast.predecessorCampFound)) {
            Person keeper = sim.getPerson(sim.islandPast.ruinsDiscovererId);
            if (keeper == null || !keeper.alive) keeper = scribe(sim);
            createRecord(sim, KIND_MAPS, "the maps", "rolled in bark, in the keeper's shelter",
                    keeper == null ? -1 : keeper.id, mapContents(sim));
        }
    }

    /** Staged entry (also used by the probe): create every record whose source exists now. */
    public void createRecords(Sim sim) {
        maybeCreateRecords(sim);
    }

    private void createRecord(Sim sim, String kind, String title, String location, int keeperId,
            List<String> contents) {
        Record r = new Record(kind, title, location, keeperId, sim.elapsedMinutes);
        r.contents.addAll(contents);
        if (KIND_CHRONICLE.equals(kind)) {
            // Seed the living-chronicle bookkeeping from the same
            // archived days the opening header totals, so the first
            // append continues exactly where creation left off.
            List<LogArchive.DaySummary> days = sim.log.archive.days();
            if (!days.isEmpty()) {
                chronicleFirstDay = days.get(0).day;
                chronicleLastDay = days.get(days.size() - 1).day;
                int total = 0;
                for (LogArchive.DaySummary d : days) total += d.total;
                chronicleTotalEntries = total;
                chronicleHeaderLive = true;
            }
        }
        records.add(r);
        recordsCreated = records.size();
        Person keeper = sim.getPerson(keeperId);
        String keeperName = keeper == null ? "someone" : keeper.firstName;
        sim.log(sim.elapsedMinutes, EventLog.MILESTONE, -1, Phrasing.pick(sim, sim.archiveRng,
                "The camp has " + title + " now — " + keeperName + " set the first copy " + location + ", and it is a real thing, kept where hands can reach it.",
                title.substring(0, 1).toUpperCase() + title.substring(1) + " exist now as a thing in the camp: one copy, " + location + ", kept by " + keeperName + ".",
                "There is a first copy of " + title + " in the camp, " + location + ". " + keeperName + " is the one who keeps it.",
                keeperName + " made the first copy of " + title + " and put it " + location + " — the camp's memory, written down where it can be held.",
                "The camp's memory has a body now: " + title + ", one copy, " + location + ", in " + keeperName + "'s keeping.",
                "One copy of " + title + " sits " + location + ". It is the camp's memory made solid, and " + keeperName + " keeps it."));
    }

    private List<String> lawContents(Sim sim) {
        List<String> out = new ArrayList<>();
        for (Civilization.Law l : sim.civilization.laws) out.add(l.name + " — " + l.text);
        return out;
    }

    private List<String> chronicleContents(Sim sim) {
        List<String> out = new ArrayList<>();
        List<LogArchive.DaySummary> days = sim.log.archive.days();
        if (days.isEmpty()) return out;
        int total = 0;
        for (LogArchive.DaySummary d : days) total += d.total;
        out.add("Day " + (days.get(0).day + 1) + " to day " + (days.get(days.size() - 1).day + 1)
                + ", " + total + " entries kept.");
        for (int i = Math.max(0, days.size() - 3); i < days.size(); i++) {
            for (String h : days.get(i).headlines) out.add("Day " + (days.get(i).day + 1) + ": " + h);
        }
        return out;
    }

    private List<String> mapContents(Sim sim) {
        List<String> out = new ArrayList<>();
        if (sim.islandPast.ruinsFound) out.add("Old ruins stand in the jungle.");
        out.addAll(sim.islandPast.wreckStoryLines());
        if (sim.islandPast.messageLinesRevealed > 0) {
            out.add("The castaway's message, " + sim.islandPast.messageLinesRevealed
                    + " of " + IslandPast.PREDECESSOR_MESSAGE.length + " lines read.");
        }
        out.add(sim.islandPast.carvingsFound.size() + " old carvings found.");
        return out;
    }

    // ------------------------------------------------------------ living chronicle

    /** The scribe maintains the chronicle as a living record: one line
     *  per completed day since the last line was written, and the
     *  header rewritten in place. Staged entry (also used by the
     *  probe): appends every day up to the last completed day.
     *  Bookkeeping only — no RNG, no log lines, no sim state but the
     *  record itself — so it cannot move survival, sleep, or
     *  determinism. A lost record is never touched: its contents stay
     *  lost and only the remnant survives (see {@link #markLost}). */
    public void appendChronicle(Sim sim) {
        Record r = record(KIND_CHRONICLE);
        if (r == null || r.lost || r.copies <= 0) return;
        if (chronicleLastDay < 0) seedChronicleFromContents(sim, r);
        int lastCompleted = sim.dayNumber() - 1;
        if (lastCompleted <= chronicleLastDay) return;
        boolean advanced = false;
        for (int day = chronicleLastDay + 1; day <= lastCompleted; day++) {
            LogArchive.DaySummary s = chronicleDaySummary(sim, day);
            // A day with no everyday entries still passes: the marker
            // moves and the header advances, the total does not.
            if (s == null) { chronicleLastDay = day; advanced = true; continue; }
            r.contents.add(chronicleDayLine(s));
            chronicleTotalEntries += s.total;
            chronicleLastDay = day;
            advanced = true;
        }
        if (!advanced) return;
        if (!chronicleHeaderLive) {
            // First new line of a rewritten chronicle: the remembered
            // fragment stays below as a line of its own, and a fresh
            // header opens the record's new life above it.
            r.contents.add(0, chronicleHeader());
            chronicleHeaderLive = true;
        } else if (r.contents.isEmpty()) {
            r.contents.add(chronicleHeader());
        } else {
            r.contents.set(0, chronicleHeader());
        }
        while (r.contents.size() > 1 + CHRONICLE_MAX_DAY_LINES) r.contents.remove(1);
    }

    /** The header line, in the v1.9 format: "Day 1 to day 366,
     *  1234 entries kept." — the days the chronicle covers and the
     *  entries it has recorded in total. */
    private String chronicleHeader() {
        return "Day " + (chronicleFirstDay + 1) + " to day " + (chronicleLastDay + 1)
                + ", " + Math.max(0, chronicleTotalEntries) + " entries kept.";
    }

    /** One day-line: "Day 5: headline; headline" — the day number
     *  keeps every line distinct, so no two lines can ever repeat
     *  verbatim. A day with no headline kept still counts: it reads
     *  "Day 5: 12 entries." */
    private static String chronicleDayLine(LogArchive.DaySummary s) {
        StringBuilder sb = new StringBuilder("Day ").append(s.day + 1).append(": ");
        if (s.headlines.isEmpty()) {
            sb.append(s.total).append(s.total == 1 ? " entry." : " entries.");
        } else {
            for (int i = 0; i < s.headlines.size(); i++) {
                if (i > 0) sb.append("; ");
                sb.append(s.headlines.get(i));
            }
        }
        return sb.toString();
    }

    /** A day's summary, from the archive when the day has been folded
     *  into it, else from the live log's still-held entries for that
     *  day — a day is read from exactly one source, so it is never
     *  counted twice. Null when the day holds no everyday entries. */
    private static LogArchive.DaySummary chronicleDaySummary(Sim sim, int day) {
        for (LogArchive.DaySummary d : sim.log.archive.days()) {
            if (d.day == day) return d;
        }
        return sim.log.summarizeRecentDay(day);
    }

    /** Seed the bookkeeping for a chronicle that predates v1.9.1
     *  (a v1.9.0 save, or a record created before the fields were
     *  set). A chronicle rewritten from memory holds only its
     *  remnant: its forgotten span is never backfilled — the new life
     *  starts today. Otherwise the opening header is the seed, so a
     *  stale chronicle catches up from the archived days it already
     *  totals, and only then from the live days after them. */
    private void seedChronicleFromContents(Sim sim, Record r) {
        if (!r.rememberedContents.isEmpty() && r.contents.equals(r.rememberedContents)) {
            chronicleFirstDay = sim.dayNumber();
            chronicleLastDay = sim.dayNumber() - 1;
            chronicleTotalEntries = 0;
            chronicleHeaderLive = false;
            return;
        }
        int[] h = parseChronicleHeader(r.contents.isEmpty() ? "" : r.contents.get(0));
        if (h != null) {
            chronicleFirstDay = h[0];
            chronicleLastDay = h[1];
            chronicleTotalEntries = h[2];
            chronicleHeaderLive = true;
            return;
        }
        List<LogArchive.DaySummary> days = sim.log.archive.days();
        if (!days.isEmpty()) {
            chronicleFirstDay = days.get(0).day;
            chronicleLastDay = days.get(days.size() - 1).day;
            int total = 0;
            for (LogArchive.DaySummary d : days) total += d.total;
            chronicleTotalEntries = total;
        } else {
            chronicleFirstDay = sim.dayNumber();
            chronicleLastDay = sim.dayNumber() - 1;
            chronicleTotalEntries = 0;
        }
        chronicleHeaderLive = !r.contents.isEmpty();
    }

    /** Parse a chronicle header ("Day 1 to day 2, 9 entries kept.")
     *  into {firstDay, lastDay, totalEntries} (0-based days), or null
     *  when the line is not a header. */
    private static int[] parseChronicleHeader(String line) {
        try {
            if (line == null || !line.startsWith("Day ") || !line.contains(" to day ")
                    || !line.endsWith(" entries kept.")) return null;
            String rest = line.substring(4, line.length() - " entries kept.".length());
            int to = rest.indexOf(" to day ");
            int comma = rest.indexOf(", ", to);
            int first = Integer.parseInt(rest.substring(0, to).trim()) - 1;
            int last = Integer.parseInt(rest.substring(to + " to day ".length(), comma).trim()) - 1;
            int total = Integer.parseInt(rest.substring(comma + 2).trim());
            if (first < 0 || last < first || total < 0) return null;
            return new int[]{first, last, total};
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------ copying

    private void maybeCopy(Sim sim) {
        if (!sim.archiveRng.chance(COPY_CHANCE)) return;
        List<Record> copyable = new ArrayList<>();
        for (Record r : records) {
            if (!r.lost && r.copies > 0 && r.copies < MAX_COPIES) copyable.add(r);
        }
        if (copyable.isEmpty()) return;
        copyable.sort((a, b) -> a.kind.compareTo(b.kind));
        copyRecord(sim, copyable.get(sim.archiveRng.nextInt(copyable.size())).kind);
    }

    /** Staged entry (also used by the probe): the scribe copies this record now. */
    public boolean copyRecord(Sim sim, String kind) {
        Record r = record(kind);
        if (r == null || r.lost || r.copies <= 0 || r.copies >= MAX_COPIES) return false;
        Person scribe = scribe(sim);
        if (scribe == null) return false;
        r.copies++;
        r.copiesMade++;
        copiesMade++;
        lastScribeId = scribe.id;
        lastCopyMinute = sim.elapsedMinutes;
        scribe.practice(Types.Skill.TEACHING, 0.5, sim.elapsedMinutes);
        String schoolNote = sim.civilization.schoolSessions > 0
                ? " — the school's teacher, copying as the school teaches"
                : "";
        sim.log(sim.elapsedMinutes, EventLog.SKILL, scribe.id, Phrasing.pick(sim, sim.archiveRng,
                scribe.firstName + " copied " + r.title + " by hand, a second copy for the keeping of it" + schoolNote + ".",
                "There is another copy of " + r.title + " now. " + scribe.firstName + " wrote it out, slow and careful, and put it with the first.",
                scribe.firstName + " sat down with " + r.title + " and made a fresh copy, letter by letter, so the camp would have two.",
                "A second copy of " + r.title + " exists now — " + scribe.firstName + " copied it out by the firelight.",
                scribe.firstName + " copied " + r.title + " onto fresh bark, and now the camp holds " + r.copies + " copies.",
                "The camp's memory doubled a little today: " + scribe.firstName + " copied " + r.title + ", and there are " + r.copies + " copies now."));
        maybeCopyistError(sim, r, scribe);
        return true;
    }

    /** A copyist's error becomes a variant line — parameterised by
     *  scribe, record, day, copy number and a drawn number or law name.
     *  The drawn numbers run 2..99 (98 x 97 = 9,506 ordered pairs per
     *  kind), so two variants essentially never read alike by chance:
     *  the old 2..8 range gave only 56 ordered pairs per kind, and a
     *  20-sim uniqueness spot check collided twice. The copy number is
     *  in the note as well, so copies 2 and 3 of one record can never
     *  share a note even if the numbers agree. Display text only — no
     *  rates, mechanics or balance change. */
    private void maybeCopyistError(Sim sim, Record r, Person scribe) {
        if (!sim.archiveRng.chance(VARIANT_CHANCE)) return;
        int wrong = sim.archiveRng.nextInt(2, 99);
        int right = sim.archiveRng.nextInt(2, 99);
        if (wrong == right) wrong = wrong % 98 + 2;
        int day = sim.dayNumber() + 1;
        String detail;
        if (KIND_LAWS.equals(r.kind) && !r.contents.isEmpty()) {
            String lawName = r.contents.get(sim.archiveRng.nextInt(r.contents.size()));
            String shortName = lawName.contains(" — ") ? lawName.substring(0, lawName.indexOf(" — ")) : lawName;
            detail = "wrote " + shortName + " with the number " + wrong + " where the first copy has " + right;
        } else if (KIND_CHRONICLE.equals(r.kind)) {
            detail = "wrote day " + day + "'s count as " + wrong + " entries where the first copy has " + right;
        } else {
            detail = "drew the " + wrong + "th notch on the map where the first copy has " + right;
        }
        // r.copies is already the new copy's number (copyRecord bumps it
        // before calling here), so the note names which copy slipped.
        String note = "Copy " + r.copies + ", day " + day + ": " + scribe.firstName + " " + detail + ".";
        if (r.variants.size() >= 12) r.variants.remove(0);
        r.variants.add(note);
        variantErrors++;
        String line = Phrasing.pickLogOrNull(sim, sim.archiveRng,
                scribe.firstName + " copied " + r.title + " and " + detail + " — a small slip, and nobody noticed yet.",
                "The new copy of " + r.title + " is not quite the same as the first: " + scribe.firstName + " " + detail + ".",
                scribe.firstName + "'s copy of " + r.title + " differs in one place — " + Phrasing.subj(scribe) + " " + detail + ".",
                "A copyist's slip, day " + day + ": in " + scribe.firstName + "'s copy of " + r.title + ", " + detail + ".",
                scribe.firstName + " made a copy of " + r.title + " with one line wrong — " + detail + " — and set it with the others.",
                "The copies of " + r.title + " no longer agree: " + scribe.firstName + " " + detail + " in the new one.");
        sim.logIfPresent(sim.elapsedMinutes, EventLog.SKILL, scribe.id, line);
    }

    // ------------------------------------------------------------ fire loss

    /** Fire near the storehouse: the spread conditions Fire reads
     *  (roaring, dry, windy) can throw sparks onto the record stored
     *  nearest the fire. Hooks into the existing fire state only —
     *  Fire.java itself is untouched. */
    private boolean maybeFireLoss(Sim sim) {
        if (sim.elapsedMinutes - lastFireLossMinute < (long) FIRE_COOLDOWN_DAYS * Sim.DAY_MINUTES) return false;
        if (!sim.island.fireLit || sim.island.fireIntensity < Fire.ROARING_AT) return false;
        if (sim.island.rainMmPerHour >= 0.5 || sim.island.humidity >= 85) return false;
        if (sim.island.windKmh < 20) return false;
        if (!sim.archiveRng.chance(FIRE_LOSS_CHANCE)) return false;
        // The laws sit propped by the fire; they burn first.
        Record target = record(KIND_LAWS);
        if (target == null || target.copies <= 0) {
            List<Record> held = new ArrayList<>();
            for (Record r : records) if (r.copies > 0) held.add(r);
            if (held.isEmpty()) return false;
            held.sort((a, b) -> a.kind.compareTo(b.kind));
            target = held.get(sim.archiveRng.nextInt(held.size()));
        }
        loseCopy(sim, target, "fire");
        return true;
    }

    /** Staged entry (also used by the probe): a fire takes one copy of this record now. */
    public boolean loseCopyToFire(Sim sim, String kind) {
        Record r = record(kind);
        if (r == null || r.copies <= 0) return false;
        loseCopy(sim, r, "fire");
        return true;
    }

    private void loseCopy(Sim sim, Record r, String cause) {
        r.copies--;
        r.copiesLost++;
        copiesLost++;
        Person keeper = sim.getPerson(r.keeperId);
        String keeperName = keeper == null ? "someone" : keeper.firstName;
        if ("fire".equals(cause)) {
            copiesLostToFire++;
            lastFireLossMinute = sim.elapsedMinutes;
            String line = Phrasing.pick(sim, sim.archiveRng,
                    "Sparks from the roaring fire caught " + r.title + " where it lay " + r.location + ". " + keeperName + " grabbed for it, beat at the flames with wet leaves, and got most of it out — but one copy burned, and the ash blew across the sand.",
                    "The wind threw sparks onto " + r.title + " today. " + keeperName + " was there, and fought the fire with bare hands and wet leaves, and saved what " + Phrasing.subj(keeper) + " could — one copy is gone, burned where it lay " + r.location + ".",
                    "One copy of " + r.title + " burned today: the fire was roaring, the wind was up, and a spark found it " + r.location + " before anyone saw. " + keeperName + " stamped the rest out, coughing, and the camp stood round the blackened bark.",
                    "Fire took a copy of " + r.title + ". The wind carried a spark from the cooking fire to where it lay " + r.location + ", and by the time " + keeperName + " smelled the smoke it was too late for that copy — the others were pulled clear.",
                    "A spark, a gust, and " + r.title + " caught. " + keeperName + " beat it out with wet leaves and saved the rest, but one copy burned to ash " + r.location + ", and the smell of it hung over the camp all evening.",
                    "The roaring fire spat a spark onto " + r.title + ". " + keeperName + " got to it fast and kept the fire from spreading, but one copy was already burning, and nothing could be done for it.");
            sim.log(sim.elapsedMinutes, EventLog.FIRE, -1, line);
        }
        if (r.copies <= 0) markLost(sim, r, cause);
    }

    // ------------------------------------------------------------ deliberate burning

    private void maybeBurn(Sim sim) {
        if (sim.elapsedMinutes - lastBurnMinute < (long) BURN_COOLDOWN_DAYS * Sim.DAY_MINUTES) return;
        List<Record> held = new ArrayList<>();
        for (Record r : records) if (r.copies > 0) held.add(r);
        if (held.isEmpty()) return;
        if (!sim.archiveRng.chance(BURN_CHANCE)) return;
        // Dispute first: a record whose copies disagree is the one
        // someone burns. Else grief: someone died in the last week.
        Record target = null;
        for (Record r : held) if (!r.variants.isEmpty()) { target = r; break; }
        boolean dispute = target != null;
        if (target == null && !recentDeath(sim)) return;
        if (target == null) {
            held.sort((a, b) -> a.kind.compareTo(b.kind));
            target = held.get(sim.archiveRng.nextInt(held.size()));
        }
        Person burner = pickBurner(sim, dispute);
        if (burner == null) return;
        burnCopy(sim, target, burner, dispute);
    }

    private boolean recentDeath(Sim sim) {
        long since = sim.elapsedMinutes - (long) GRIEF_DAYS * Sim.DAY_MINUTES;
        for (Person p : sim.people) {
            if (!p.alive && !p.departed && p.deathMinute >= since) return true;
        }
        return false;
    }

    /** The burner: a grieving or resentful awake adult — lowest hope
     *  first, so the burning belongs to someone with a reason. */
    private Person pickBurner(Sim sim, boolean dispute) {
        Person best = null;
        double worst = Double.MAX_VALUE;
        for (Person p : sim.people) {
            if (!p.alive || Realism.small(p) || p.activity == Types.Activity.SLEEP) continue;
            double grief = p.mind.hope + p.mind.morale;
            if (dispute && p.mind.morale >= 40 && best != null) continue;
            if (grief < worst) { worst = grief; best = p; }
        }
        return best;
    }

    /** Staged entry (also used by the probe): this person burns one copy of this record now. */
    public boolean burnCopy(Sim sim, String kind, Person burner) {
        Record r = record(kind);
        if (r == null || r.copies <= 0 || burner == null || !burner.alive) return false;
        if (burner.activity == Types.Activity.SLEEP) return false;
        burnCopy(sim, r, burner, !r.variants.isEmpty());
        return true;
    }

    private void burnCopy(Sim sim, Record r, Person burner, boolean dispute) {
        if (dispute) disputes++;
        r.copies--;
        r.copiesLost++;
        copiesLost++;
        copiesBurned++;
        lastBurnMinute = sim.elapsedMinutes;
        lastBurnerId = burner.id;
        lastBurnMinuteForPerson = sim.elapsedMinutes;
        Person keeper = sim.getPerson(r.keeperId);
        if (keeper != null && keeper.id != burner.id) {
            burner.changeAffinity(keeper.id, -3);
            keeper.changeAffinity(burner.id, -2);
        }
        String keeperName = keeper == null ? "no one" : keeper.firstName;
        String line;
        if (dispute) {
            String variant = r.variants.isEmpty() ? "a line in it"
                    : r.variants.get(r.variants.size() - 1);
            line = Phrasing.pick(sim, sim.archiveRng,
                    burner.firstName + " was reading " + r.title + " by the fire when " + Phrasing.subj(burner) + " saw it — " + variant + " " + Phrasing.subjCap(burner) + " said it was a lie, and the camp had been living by a lie. " + keeperName + " tried to take the copy back, and " + burner.firstName + " held it over the flames until it caught, and dropped the burning bark at " + Phrasing.poss(burner) + " feet. The argument went on long after the ash cooled.",
                    "A dispute over what " + r.title + " says ended in fire today. " + burner.firstName + " read the copy out loud — " + variant + " — and said the record was wrong, and wrong records should burn. " + keeperName + " reached for it too late. One copy is ash now, and the camp is still arguing about which copy told the truth.",
                    burner.firstName + " burned a copy of " + r.title + " in anger. " + Phrasing.subjCap(burner) + " had been turning it over all day, saying the words did not match what really happened, and in the end " + Phrasing.subj(burner) + " threw it in the fire while " + keeperName + " watched. It burned fast. Nobody has said yet whether " + Phrasing.subj(burner) + " was right.",
                    "The copies of " + r.title + " do not agree, and today that cost one of them. " + burner.firstName + " held the copy up, read the wrong line aloud — " + variant + " — and burned it in front of the camp, saying a record that lies is worse than no record. " + keeperName + " did not stop " + Phrasing.obj(burner) + ".",
                    burner.firstName + " took a copy of " + r.title + " to the fire and burned it, because " + Phrasing.subj(burner) + " would not live by words " + Phrasing.subj(burner) + " believed were false. " + keeperName + " argued, and lost the argument and the copy both. The ash is still there by the fire pit.",
                    "In anger, " + burner.firstName + " burned a copy of " + r.title + ". The dispute was over " + variant + " " + keeperName + " said the copy was honest and the first copy was the one at fault, and " + burner.firstName + " would not hear it. The copy burned, and the camp went quiet.");
        } else {
            line = Phrasing.pick(sim, sim.archiveRng,
                    burner.firstName + " burned a copy of " + r.title + " today, in grief. " + Phrasing.subjCap(burner) + " had been sitting with it since the burial, turning it over, and in the end " + Phrasing.subj(burner) + " said the dead would not want to be written down like that, and fed it to the fire. " + keeperName + " did not try to stop " + Phrasing.obj(burner) + ", and nobody else did either.",
                    "Grief took a copy of " + r.title + " today. " + burner.firstName + " carried it to the fire and burned it, saying the words in it hurt too much to keep. " + keeperName + " watched it burn and said nothing. The camp let " + Phrasing.obj(burner) + " grieve.",
                    burner.firstName + " fed a copy of " + r.title + " to the flames, grieving. " + Phrasing.subjCap(burner) + " said keeping the record felt like keeping the loss, and the fire was the only way to let it go. " + keeperName + " pulled the other copies clear and let that one burn.",
                    "A copy of " + r.title + " is ash tonight because " + burner.firstName + " could not bear to read it any more. " + Phrasing.subjCap(burner) + " burned it after the burial, quietly, with no argument — just grief, and a fire, and a record that reminded " + Phrasing.obj(burner) + " of who is gone.",
                    burner.firstName + " burned a copy of " + r.title + " in grief, and the camp understood. " + keeperName + " moved the remaining copies further from the fire afterwards, and said nothing about the one that burned.",
                    "In the days after the death, " + burner.firstName + " burned a copy of " + r.title + ". " + Phrasing.subjCap(burner) + " said the record made the loss feel permanent, and fire felt like the only answer. " + keeperName + " saved the other copies, and the camp left " + Phrasing.obj(burner) + " alone with it.");
        }
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, burner.id, line);
        if (r.copies <= 0) markLost(sim, r, "burned");
    }

    // ------------------------------------------------------------ loss + memory

    private void markLost(Sim sim, Record r, String cause) {
        r.lost = true;
        r.lastCopyLostMinute = sim.elapsedMinutes;
        r.lostCause = cause;
        r.rememberedContents.clear();
        if (KIND_LAWS.equals(r.kind)) {
            String first = r.contents.isEmpty() ? "the laws" : r.contents.get(0);
            String shortFirst = first.contains(" — ") ? first.substring(0, first.indexOf(" — ")) : first;
            r.remnant = "the camp remembers there were " + r.contents.size()
                    + " laws, and the first was " + shortFirst;
            if (!r.contents.isEmpty()) r.rememberedContents.add(r.contents.get(0));
        } else if (KIND_CHRONICLE.equals(r.kind)) {
            String head = "";
            for (String c : r.contents) if (c.startsWith("Day ")) { head = c; break; }
            r.remnant = head.isEmpty()
                    ? "the camp remembers the chronicle covered the days, and nothing more"
                    : "the camp remembers the chronicle ran from the first days, and one day in it — " + head;
            if (!head.isEmpty()) r.rememberedContents.add(head);
        } else {
            if (sim.islandPast.wreckPiecesFound >= IslandPast.WRECK_PIECES.length) {
                r.remnant = "the camp remembers the boat was the MARISOL, even without the maps";
                r.rememberedContents.add("The boat was the MARISOL.");
            } else if (!r.contents.isEmpty()) {
                r.remnant = "the camp remembers " + r.contents.size()
                        + " things the maps held, and the first was: " + r.contents.get(0);
                r.rememberedContents.add(r.contents.get(0));
            } else {
                r.remnant = "the camp remembers there were maps, and nothing they said";
            }
        }
        sim.log(sim.elapsedMinutes, EventLog.MILESTONE, -1, Phrasing.pick(sim, sim.archiveRng,
                "The last copy of " + r.title + " is gone. " + capFirst(r.remnant) + ".",
                "There is no copy of " + r.title + " left in the camp. " + capFirst(r.remnant) + " — that is all the record is now.",
                r.title.substring(0, 1).toUpperCase() + r.title.substring(1) + " are lost: the last copy is gone. " + capFirst(r.remnant) + ".",
                "The camp has lost " + r.title + ". " + capFirst(r.remnant) + ", and the rest is gone with the ash.",
                "No copy of " + r.title + " survives. " + capFirst(r.remnant) + ".",
                "That was the last copy of " + r.title + ". " + capFirst(r.remnant) + " — the rest of it is only memory now."));
    }

    private static String capFirst(String s) {
        if (s == null || s.isEmpty()) return s;
        return s.substring(0, 1).toUpperCase() + s.substring(1);
    }

    // ------------------------------------------------------------ rewrite from memory

    private void maybeRewriteFromMemory(Sim sim) {
        for (Record r : records) {
            if (!r.lost || r.copies > 0) continue;
            if (sim.elapsedMinutes - r.lastCopyLostMinute < Sim.DAY_MINUTES) continue;
            if (!sourceStillExists(sim, r.kind)) continue;
            if (scribe(sim) == null) continue;
            if (!sim.archiveRng.chance(REWRITE_CHANCE)) continue;
            rewriteFromMemory(sim, r.kind);
            return; // one rewrite a day
        }
    }

    private boolean sourceStillExists(Sim sim, String kind) {
        if (KIND_LAWS.equals(kind)) return !sim.civilization.laws.isEmpty();
        if (KIND_CHRONICLE.equals(kind)) return !sim.log.archive.days().isEmpty();
        return sim.islandPast.ruinsFound || sim.islandPast.wreckPiecesFound > 0
                || sim.islandPast.predecessorCampFound;
    }

    /** Staged entry (also used by the probe): rewrite this lost record from memory now. */
    public boolean rewriteFromMemory(Sim sim, String kind) {
        Record r = record(kind);
        if (r == null || !r.lost || r.copies > 0) return false;
        Person scribe = scribe(sim);
        if (scribe == null) return false;
        r.lost = false;
        r.copies = 1;
        r.copiesMade++;
        copiesMade++;
        rewritesFromMemory++;
        lastScribeId = scribe.id;
        lastCopyMinute = sim.elapsedMinutes;
        r.contents.clear();
        r.contents.addAll(r.rememberedContents);
        if (KIND_CHRONICLE.equals(kind)) {
            // The rewritten chronicle starts a new life today: its
            // header is not live yet (contents[0] is still the
            // remembered fragment), the forgotten span is never
            // backfilled, and the first new day-line opens a fresh
            // header above the fragment (see appendChronicle).
            chronicleFirstDay = sim.dayNumber();
            chronicleLastDay = sim.dayNumber() - 1;
            chronicleTotalEntries = 0;
            chronicleHeaderLive = false;
        }
        sim.log(sim.elapsedMinutes, EventLog.MILESTONE, -1, Phrasing.pick(sim, sim.archiveRng,
                scribe.firstName + " rewrote " + r.title + " from memory — only what the camp still remembers, which is less than what was lost, but it is written down again.",
                "There is a copy of " + r.title + " again. " + scribe.firstName + " wrote out everything the camp could still remember of it, and it is thinner than the record that burned — but it exists.",
                "The camp has " + r.title + " back, in part: " + scribe.firstName + " rewrote from memory what could be remembered, and the rest is gone for good.",
                scribe.firstName + " sat down and rewrote " + r.title + " from what " + Phrasing.subj(scribe) + " could remember. It is not the whole record — it never will be again — but it is something.",
                "Memory did what the fire undid, in part: " + scribe.firstName + " rewrote " + r.title + " from memory, and the camp has one thin copy again.",
                "A new copy of " + r.title + " exists, written from memory by " + scribe.firstName + ". What was forgotten stays forgotten; what was remembered is written down."));
        return true;
    }

    // ------------------------------------------------------------ person page / front

    /** Lines for a person's page (empty when nothing applies). */
    public String summary(Sim sim, Person p) {
        if (sim == null || p == null) return "";
        StringBuilder sb = new StringBuilder();
        for (Record r : records) {
            if (r.keeperId == p.id) sb.append("Keeps ").append(r.title).append(". ");
        }
        if (p.id == lastScribeId && lastCopyMinute >= 0
                && sim.elapsedMinutes - lastCopyMinute < 30L * Sim.DAY_MINUTES) {
            sb.append("Copies the camp's records. ");
        }
        if (p.id == lastBurnerId && lastBurnMinuteForPerson >= 0
                && sim.elapsedMinutes - lastBurnMinuteForPerson < 30L * Sim.DAY_MINUTES) {
            sb.append("Burned a copy of a record. ");
        }
        return sb.toString().trim();
    }

    /** Front-page line about the archive (empty when nothing yet). */
    public String frontLine(Sim sim) {
        if (records.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("The archive holds ");
        for (int i = 0; i < records.size(); i++) {
            Record r = records.get(i);
            if (i > 0) sb.append(", ");
            if (r.lost) sb.append(r.title).append(" — lost, only memory remains");
            else sb.append(r.copies).append(r.copies == 1 ? " copy of " : " copies of ").append(r.title);
        }
        sb.append(". ");
        return sb.toString().trim();
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> recs = new ArrayList<>();
        for (Record r : records) recs.add(r.toJson());
        m.put("records", recs);
        m.put("lastBurnMinute", lastBurnMinute);
        m.put("lastFireLossMinute", lastFireLossMinute);
        m.put("lastBurnerId", lastBurnerId);
        m.put("lastBurnMinuteForPerson", lastBurnMinuteForPerson);
        m.put("lastScribeId", lastScribeId);
        m.put("lastCopyMinute", lastCopyMinute);
        m.put("recordsCreated", recordsCreated);
        m.put("copiesMade", copiesMade);
        m.put("copiesLost", copiesLost);
        m.put("copiesLostToFire", copiesLostToFire);
        m.put("copiesBurned", copiesBurned);
        m.put("disputes", disputes);
        m.put("variantErrors", variantErrors);
        m.put("rewritesFromMemory", rewritesFromMemory);
        m.put("chronicleFirstDay", chronicleFirstDay);
        m.put("chronicleLastDay", chronicleLastDay);
        m.put("chronicleTotalEntries", chronicleTotalEntries);
        m.put("chronicleHeaderLive", chronicleHeaderLive);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        records.clear();
        for (Object o : Json.list(m, "records")) {
            if (o instanceof Map) records.add(Record.fromJson((Map<String, Object>) o));
        }
        lastBurnMinute = Json.lng(m, "lastBurnMinute", -100000);
        lastFireLossMinute = Json.lng(m, "lastFireLossMinute", -100000);
        lastBurnerId = Json.integer(m, "lastBurnerId", -1);
        lastBurnMinuteForPerson = Json.lng(m, "lastBurnMinuteForPerson", -1);
        lastScribeId = Json.integer(m, "lastScribeId", -1);
        lastCopyMinute = Json.lng(m, "lastCopyMinute", -1);
        recordsCreated = Json.integer(m, "recordsCreated", 0);
        copiesMade = Json.integer(m, "copiesMade", 0);
        copiesLost = Json.integer(m, "copiesLost", 0);
        copiesLostToFire = Json.integer(m, "copiesLostToFire", 0);
        copiesBurned = Json.integer(m, "copiesBurned", 0);
        disputes = Json.integer(m, "disputes", 0);
        variantErrors = Json.integer(m, "variantErrors", 0);
        rewritesFromMemory = Json.integer(m, "rewritesFromMemory", 0);
        chronicleFirstDay = Json.integer(m, "chronicleFirstDay", -1);
        chronicleLastDay = Json.integer(m, "chronicleLastDay", -1);
        chronicleTotalEntries = Json.integer(m, "chronicleTotalEntries", -1);
        chronicleHeaderLive = Json.bool(m, "chronicleHeaderLive", true);
        if (recordsCreated == 0 && !records.isEmpty()) recordsCreated = records.size();
        if (copiesMade == 0) {
            for (Record r : records) copiesMade += r.copiesMade;
        }
    }
}

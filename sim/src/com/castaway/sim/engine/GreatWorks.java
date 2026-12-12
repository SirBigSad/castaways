package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * v1.8 group 7 — Projects no one person finishes.
 *
 * <p>A project is a real undertaking with progress that persists across
 * years and builders: a stone wall (decades), a terraced hill, a
 * founder's grove (planted by one generation, harvested by
 * grandchildren), a temple, a road, a boat built over years, a written
 * chronicle (the island's first book), and a time capsule sealed with
 * named objects and a date to open.
 *
 * <ul>
 *   <li>Progress is measured in work units; each day's work adds a
 *       little. A wall is less than half built after a year — progress
 *       is slow by design, and work on a project is a small daily
 *       share, like any other job: it takes no food, no tools and no
 *       labour away from survival, so it cannot starve the camp.</li>
 *   <li>A project can pause for years (too few living hands, or too
 *       little food) and resume when the camp recovers; pauses and
 *       resumptions are logged once per transition.</li>
 *   <li>An unfinished project outlives its starter — the builders
 *       change, the log remembers who started it, and if the starter
 *       dies before it is finished the camp notes that too.</li>
 *   <li>Completion is a camp event (a festival, a naming), logged as
 *       a milestone. The temple and the boat become real
 *       {@link Structure}s on completion (SHRINE on the hilltop, CANOE
 *       on the beach); the wall, terraced hill, road and grove have no
 *       {@link Types.StructureType} that fits them, so they stay as
 *       records of their own — deliberately, not by omission.</li>
 *   <li>The chronicle accumulates real entries, quoted from the log
 *       itself (births, deaths, discoveries, milestones, craft) — the
 *       island's own history written down, one entry every few days.
 *       When a volume reaches 40 entries it is finished as the camp's
 *       first book (or the next volume), and a new volume may begin.</li>
 *   <li>The time capsule is sealed with named objects drawn from real
 *       camp state (tools the camp actually holds, a page written by
 *       its starter) and a date to open, ten years after it is sealed.</li>
 *   <li>All chance rolls flow through {@code sim.greatWorksRng},
 *       never {@code sim.rng}. All text goes through {@link Phrasing}
 *       variant pools + {@link Sim#log}. The tick runs at 09:00 from
 *       {@code Sim.daytimeDaily()}, and every person-attributed line
 *       names someone awake — builders are picked from waking adults
 *       only, and camp-level lines carry personId -1.</li>
 * </ul>
 *
 * <p>State lives on {@link Sim#greatWorks} and persists in JSON with
 * tolerant defaults — a v1.7.6 save loads with no projects started.
 */
public final class GreatWorks {

    /** One kind of great work. */
    public enum Kind {
        STONE_WALL("stone wall", 4000, 25),
        TERRACED_HILL("terraced hill", 2600, 60),
        FOUNDERS_GROVE("founder's grove", 1400, 40),
        TEMPLE("temple", 2000, 100),
        ROAD("road", 1600, 80),
        BOAT("boat", 2200, 120),
        CHRONICLE("chronicle", 40, 14),
        TIME_CAPSULE("time capsule", 40, 150);

        /** Plain words for the project, for log lines and names. */
        public final String display;
        /** Work units for completion (entries, for the chronicle). */
        public final double workTotal;
        /** Earliest day (0-based) this kind may be started. */
        public final int minDay;

        Kind(String display, double workTotal, int minDay) {
            this.display = display;
            this.workTotal = workTotal;
            this.minDay = minDay;
        }
    }

    /** One project, started by one person, finished — maybe — by another. */
    public static final class Project {
        public Kind kind;
        /** Display name, e.g. "Frank's stone wall". */
        public String name = "";
        public int starterId = -1;
        public String starterName = "";
        public long startMinute;
        public int startDay;
        public double workDone;
        public double workTotal;
        /** Person ids who have ever worked on it, in first-work order. */
        public final List<Integer> builders = new ArrayList<>();
        /** Milestone bits logged so far: 1 = 25%, 2 = 50%, 4 = 75%. */
        public int milestonesLogged;
        /** True while the project is paused (too few hands / too little food). */
        public boolean paused;
        /** Days spent paused in total. */
        public int pausedDays;
        public boolean completed;
        public int completedDay = -1;
        public int completedById = -1;
        /** The starter died before completion, and the camp has noted it. */
        public boolean starterDeathNoted;
        /** Time-capsule contents (named objects), chosen at the start. */
        public final List<String> capsuleContents = new ArrayList<>();
        /** Day (0-based) the capsule is to be opened (-1 = not a capsule). */
        public int capsuleOpenDay = -1;
        /** The real Structure this became on completion, or null. */
        public Types.StructureType structureType;

        public double progress() {
            return workTotal <= 0 ? 0 : Math.min(1.0, workDone / workTotal);
        }
    }

    /** All projects ever started, in start order (finished ones stay listed). */
    public final List<Project> projects = new ArrayList<>();
    /** Chronicle entries, in order — quoted log lines, the book itself. */
    public final List<String> chronicleTexts = new ArrayList<>();
    /** Chronicle volume number (1 = the first book). */
    public int chronicleVolume = 1;
    /** Sim minute the next chronicle entry may be written. */
    public long nextChronicleMinute = -1;

    /** Diagnostic counters (persisted). */
    public int projectsStarted;
    public int projectsCompleted;
    public int chronicleEntries;
    public int capsulesSealed;

    /** Daily chance to start a project of each kind, once its day gate opens. */
    private static final double START_P_WALL = 0.030;
    private static final double START_P_GROVE = 0.015;
    private static final double START_P_TERRACE = 0.012;
    private static final double START_P_ROAD = 0.012;
    private static final double START_P_TEMPLE = 0.010;
    private static final double START_P_BOAT = 0.012;
    private static final double START_P_CAPSULE = 0.010;
    private static final double START_P_CHRONICLE = 0.05;
    /** Day after which a camp with no project at all starts one regardless. */
    private static final int FORCE_START_DAY = 90;
    /** Day after which a camp with no stone wall ever started begins one regardless. */
    private static final int WALL_FORCE_DAY = 120;
    /** At most this many projects work on any one day (the chronicle aside). */
    private static final int MAX_ACTIVE = 2;
    /** Entries per finished chronicle volume. */
    private static final int CHRONICLE_VOLUME_ENTRIES = 40;
    /** Days between chronicle entries. */
    private static final int CHRONICLE_GAP_DAYS = 3;
    /** Years (in days) before a sealed capsule is to be opened. */
    private static final int CAPSULE_OPEN_YEARS_DAYS = 3650;

    /** Once a day at 09:00 (daytime content). */
    public void tickDaily(Sim sim) {
        if (sim.aliveCount() == 0) return;
        maybeStartProject(sim);
        tickProjects(sim);
        tickChronicle(sim);
        noteStarterDeaths(sim);
    }

    // ------------------------------------------------------------ starting

    private void maybeStartProject(Sim sim) {
        int day = sim.dayNumber();
        int active = activeCount();
        // The chronicle is the camp's book, not a work crew: it is
        // exempt from the active-project cap, so it is never locked
        // out for a year by two slow works holding both slots.
        if (day >= Kind.CHRONICLE.minDay && !hasActive(Kind.CHRONICLE)
                && sim.greatWorksRng.chance(START_P_CHRONICLE)) {
            startProject(sim, Kind.CHRONICLE);
            return;
        }
        // A camp that has never started anything starts a wall by day 90.
        if (projectsStarted == 0 && day >= FORCE_START_DAY) {
            startProject(sim, Kind.STONE_WALL);
            return;
        }
        // The stone wall is the flagship: a year must not pass with no
        // wall ever begun, however full the camp's hands already are.
        if (day >= WALL_FORCE_DAY && !hasEver(Kind.STONE_WALL)) {
            startProject(sim, Kind.STONE_WALL);
            return;
        }
        if (active >= MAX_ACTIVE) return;
        Kind[] order = {Kind.STONE_WALL, Kind.FOUNDERS_GROVE, Kind.TERRACED_HILL,
                Kind.ROAD, Kind.TEMPLE, Kind.BOAT, Kind.TIME_CAPSULE};
        double[] p = {START_P_WALL, START_P_GROVE, START_P_TERRACE, START_P_ROAD,
                START_P_TEMPLE, START_P_BOAT, START_P_CAPSULE};
        for (int i = 0; i < order.length; i++) {
            if (day < order[i].minDay) continue;
            if (hasActive(order[i])) continue;
            if (order[i] == Kind.TIME_CAPSULE && capsulesSealed >= 2) continue;
            if (sim.greatWorksRng.chance(p[i])) {
                startProject(sim, order[i]);
                return;
            }
        }
    }

    private boolean hasActive(Kind kind) {
        for (Project p : projects) {
            if (p.kind == kind && !p.completed) return true;
        }
        return false;
    }

    private boolean hasEver(Kind kind) {
        for (Project p : projects) {
            if (p.kind == kind) return true;
        }
        return false;
    }

    private int activeCount() {
        int n = 0;
        // The chronicle does not count against the work-crew cap: it is
        // writing, not building, and runs alongside the works.
        for (Project p : projects) {
            if (!p.completed && p.kind != Kind.CHRONICLE) n++;
        }
        return n;
    }

    /** Start a project of this kind now, if none of the kind is active. Returns it, or null. */
    public Project startProject(Sim sim, Kind kind) {
        if (hasActive(kind)) return null;
        Person starter = pickBuilder(sim);
        Project p = new Project();
        p.kind = kind;
        p.startMinute = sim.elapsedMinutes;
        p.startDay = sim.dayNumber();
        p.workTotal = kind.workTotal;
        p.starterId = starter == null ? -1 : starter.id;
        p.starterName = starter == null ? "the camp" : starter.firstName;
        int sameKind = 0;
        for (Project q : projects) if (q.kind == kind) sameKind++;
        String base = kind.display;
        p.name = starter == null
                ? (sameKind == 0 ? "the " + base : "the " + ordinalWord(sameKind + 1) + " " + base)
                : (sameKind == 0 ? starter.firstName + "'s " + base
                        : starter.firstName + "'s " + ordinalWord(sameKind + 1) + " " + base);
        if (kind == Kind.TIME_CAPSULE) {
            p.capsuleOpenDay = p.startDay + CAPSULE_OPEN_YEARS_DAYS;
            chooseCapsuleContents(sim, p);
        }
        if (starter != null) p.builders.add(starter.id);
        projects.add(p);
        projectsStarted++;
        int whoId = starter == null ? -1 : starter.id;
        String lead = starter == null
                ? "The camp began a great work today"
                : starter.firstName + " began a great work today";
        String what = kind == Kind.CHRONICLE
                ? "the chronicle — the island's history, written down at last, a page at a time"
                : kind == Kind.TIME_CAPSULE
                ? "a time capsule, to be opened on day " + (p.capsuleOpenDay + 1)
                        + " — sealed with " + String.join(", ", p.capsuleContents)
                : p.name + ", a work no one person will finish alone";
        sim.log(sim.elapsedMinutes, EventLog.CRAFT, whoId, Phrasing.pick(sim, sim.greatWorksRng,
                lead + ": " + what + ".",
                lead + " — " + what + ", on day " + (p.startDay + 1) + ".",
                "A work for the years ahead began today: " + what + ". " + p.starterName + " set the first stone — or the first word — in place."));
        return p;
    }

    private void chooseCapsuleContents(Sim sim, Project p) {
        List<String> contents = new ArrayList<>();
        // Named objects drawn from real camp state: tools the camp holds.
        for (Tool t : sim.island.tools) {
            if (contents.size() >= 2) break;
            if (t == null || t.condition <= 10) continue;
            contents.add("a " + toolWords(t.type) + " (worn, but still good)");
        }
        if (contents.isEmpty()) contents.add("a sharp stone, the first tool the camp ever made");
        contents.add("a page written by " + p.starterName + ", telling whoever opens it who they were");
        contents.add("a shell from the beach where they landed");
        p.capsuleContents.addAll(contents);
    }

    private static String toolWords(Types.ToolType t) {
        switch (t) {
            case SHARP_STONE: return "sharp stone";
            case WOODEN_SPEAR: return "wooden spear";
            case FISHING_LINE: return "fishing line";
            case BASKET: return "woven basket";
            case ROPE: return "length of rope";
            case CLUB: return "wooden club";
            case DIGGING_STICK: return "digging stick";
            case TORCH: return "torch";
            default: return "tool";
        }
    }

    // ------------------------------------------------------------ daily work

    private void tickProjects(Sim sim) {
        for (Project p : projects) {
            if (p.completed) continue;
            if (p.kind == Kind.CHRONICLE) continue; // the chronicle grows by entries, below
            boolean shouldPause = shouldPause(sim);
            if (shouldPause != p.paused) {
                p.paused = shouldPause;
                if (shouldPause) {
                    sim.log(sim.elapsedMinutes, EventLog.DAILY, -1, Phrasing.pick(sim, sim.greatWorksRng,
                            "Work on " + p.name + " has stopped for now — day " + (sim.dayNumber() + 1)
                                    + ", and there are too few hands, or too little food, to spare for it. It will wait.",
                            cap(p.name) + " stands half-built and quiet on day " + (sim.dayNumber() + 1)
                                    + ". The camp has more urgent things than stone and timber just now, and the work waits."));
                } else {
                    sim.log(sim.elapsedMinutes, EventLog.DAILY, -1, Phrasing.pick(sim, sim.greatWorksRng,
                            "Work on " + p.name + " has begun again, on day " + (sim.dayNumber() + 1)
                                    + ", after " + p.pausedDays + " days standing still. The camp picked up where it left off.",
                            "After " + p.pausedDays + " days paused, hands are back on " + p.name
                                    + " on day " + (sim.dayNumber() + 1) + ". A project outlasts a hard season."));
                }
            }
            if (p.paused) {
                p.pausedDays++;
                continue;
            }
            Person builder = pickBuilder(sim);
            if (builder == null) continue; // nobody awake to work today
            if (!p.builders.contains(builder.id)) p.builders.add(builder.id);
            double work = 2.0 + sim.greatWorksRng.range(0.0, 2.0);
            if (sim.greatWorksRng.chance(0.30)) {
                Person second = pickBuilder(sim);
                if (second != null && second.id != builder.id) {
                    if (!p.builders.contains(second.id)) p.builders.add(second.id);
                    work += 2.0 + sim.greatWorksRng.range(0.0, 2.0);
                }
            }
            // v2.0: cap at the total here, where the work is done. Before,
            // only loading capped it, so a finished project's number changed
            // the first time the island was saved and reopened.
            p.workDone = Math.min(p.workTotal, p.workDone + work);
            logMilestone(sim, p, builder);
            if (p.workDone >= p.workTotal) completeProject(sim, p, builder);
        }
    }

    /** A project pauses when the camp cannot spare hands or food. */
    private boolean shouldPause(Sim sim) {
        if (sim.aliveCount() < 3) return true;
        double meals = sim.island.totalMeals(sim.elapsedMinutes);
        return meals < sim.aliveCount() * 0.5;
    }

    private void logMilestone(Sim sim, Project p, Person builder) {
        double pct = p.progress();
        int bit = pct >= 0.75 ? 4 : pct >= 0.50 ? 2 : pct >= 0.25 ? 1 : 0;
        if (bit == 0 || (p.milestonesLogged & bit) != 0) return;
        p.milestonesLogged |= bit;
        int whole = (int) Math.round(pct * 100);
        sim.log(sim.elapsedMinutes, EventLog.CRAFT, builder.id, Phrasing.pick(sim, sim.greatWorksRng,
                builder.firstName + " laid another stone on " + p.name + " today — day "
                        + (sim.dayNumber() + 1) + ", and it stands " + whole + "% done.",
                cap(p.name) + " is " + whole + "% finished on day " + (sim.dayNumber() + 1)
                        + ". " + builder.firstName + " worked on it today, as others have before.",
                "Day " + (sim.dayNumber() + 1) + ": " + p.name + " passes " + whole
                        + "% done. Slow work, but work that will outlast the hands doing it."));
    }

    private void completeProject(Sim sim, Project p, Person builder) {
        p.completed = true;
        p.completedDay = sim.dayNumber();
        p.completedById = builder.id;
        projectsCompleted++;
        int daysTaken = Math.max(1, p.completedDay - p.startDay + 1);
        String starterNote = "";
        Person starter = p.starterId >= 0 ? sim.getPerson(p.starterId) : null;
        if (starter != null && !starter.alive) {
            starterNote = " " + p.starterName + " started it and did not live to see it finished.";
        }
        if (p.kind == Kind.TEMPLE) {
            p.structureType = Types.StructureType.SHRINE;
            sim.island.structures.add(new Structure(Types.StructureType.SHRINE,
                    Types.Place.HILLTOP, sim.elapsedMinutes, "the temple the camp built stone by stone"));
        } else if (p.kind == Kind.BOAT) {
            p.structureType = Types.StructureType.CANOE;
            sim.island.structures.add(new Structure(Types.StructureType.CANOE,
                    Types.Place.BEACH, sim.elapsedMinutes, "the boat the camp built over years"));
        } else if (p.kind == Kind.TIME_CAPSULE) {
            capsulesSealed++;
        }
        String finish = p.kind == Kind.TIME_CAPSULE
                ? "The time capsule is sealed on day " + (p.completedDay + 1) + ", holding "
                        + String.join(", ", p.capsuleContents) + ", and not to be opened until day "
                        + (p.capsuleOpenDay + 1) + "."
                : cap(p.name) + " is finished on day " + (p.completedDay + 1) + ", after "
                        + daysTaken + " days and " + p.builders.size() + " builders.";
        sim.log(sim.elapsedMinutes, EventLog.MILESTONE, builder.id, Phrasing.pick(sim, sim.greatWorksRng,
                finish + " The camp feasts and names it, and nobody who worked on it will forget the day." + starterNote,
                finish + " A festival for a work no one person finished — it began with " + p.starterName
                        + " and ends with " + builder.firstName + " setting the last of it in place." + starterNote,
                finish + " It is done, and it will stand long after the hands that built it are gone." + starterNote));
    }

    // ------------------------------------------------------------ the chronicle

    private void tickChronicle(Sim sim) {
        Project book = null;
        for (Project p : projects) {
            if (p.kind == Kind.CHRONICLE && !p.completed) { book = p; break; }
        }
        if (book == null) return;
        if (sim.elapsedMinutes < nextChronicleMinute) return;
        String entry = nextUnchronicledEntry(sim);
        if (entry == null) {
            nextChronicleMinute = sim.elapsedMinutes + Sim.DAY_MINUTES;
            return;
        }
        chronicleTexts.add(entry);
        chronicleEntries++;
        book.workDone++;
        nextChronicleMinute = sim.elapsedMinutes + (long) CHRONICLE_GAP_DAYS * Sim.DAY_MINUTES;
        if (chronicleEntries % 5 == 0) {
            Person writer = pickBuilder(sim);
            int whoId = writer == null ? -1 : writer.id;
            String lead = writer == null ? "Someone added to the chronicle today"
                    : writer.firstName + " added to the chronicle today";
            sim.log(sim.elapsedMinutes, EventLog.CRAFT, whoId, Phrasing.pick(sim, sim.greatWorksRng,
                    lead + " — the book of the island now holds " + chronicleEntries
                            + " entries, the newest one from day " + (sim.dayNumber() + 1) + ".",
                    lead + ", and the chronicle grows: " + chronicleEntries
                            + " entries written down so far, so the island remembers itself."));
        }
        if (book.workDone >= book.workTotal) completeChronicleVolume(sim, book);
    }

    /** The oldest log entry worth writing down that the book does not hold yet. */
    private String nextUnchronicledEntry(Sim sim) {
        Set<String> held = new HashSet<>(chronicleTexts);
        for (EventLog.Entry e : sim.log.entries()) {
            if (e == null || e.text == null) continue;
            if (!isChronicleWorthy(e.category)) continue;
            if (held.contains(e.text)) continue;
            if (e.text.contains("chronicle")) continue;
            return e.text;
        }
        return null;
    }

    private static boolean isChronicleWorthy(String category) {
        return EventLog.BIRTH.equals(category) || EventLog.DEATH.equals(category)
                || EventLog.MILESTONE.equals(category) || EventLog.DISCOVERY.equals(category)
                || EventLog.FACTION.equals(category) || EventLog.CRAFT.equals(category)
                || EventLog.SKILL.equals(category);
    }

    private void completeChronicleVolume(Sim sim, Project book) {
        book.completed = true;
        book.completedDay = sim.dayNumber();
        Person finisher = pickBuilder(sim);
        book.completedById = finisher == null ? -1 : finisher.id;
        projectsCompleted++;
        int volume = chronicleVolume;
        chronicleVolume++;
        int whoId = finisher == null ? -1 : finisher.id;
        String lead = finisher == null ? "The chronicle's volume is finished"
                : finisher.firstName + " wrote the last page of the chronicle's volume";
        sim.log(sim.elapsedMinutes, EventLog.MILESTONE, whoId, Phrasing.pick(sim, sim.greatWorksRng,
                lead + " — volume " + volume + ", " + CHRONICLE_VOLUME_ENTRIES
                        + " entries, the island's first book, finished on day " + (book.completedDay + 1)
                        + ". The camp reads it aloud by the fire, and starts the next volume.",
                "The first book is done: volume " + volume + " of the chronicle, "
                        + CHRONICLE_VOLUME_ENTRIES + " entries of the island's own history, finished on day "
                        + (book.completedDay + 1) + ". Nobody here wrote it alone."));
        // A fresh volume may begin on a later day (the starter loop handles it).
        nextChronicleMinute = sim.elapsedMinutes + (long) CHRONICLE_GAP_DAYS * Sim.DAY_MINUTES;
    }

    // ------------------------------------------------------------ the starter's memory

    private void noteStarterDeaths(Sim sim) {
        for (Project p : projects) {
            if (p.completed || p.starterDeathNoted) continue;
            if (p.starterId < 0) continue;
            Person starter = sim.getPerson(p.starterId);
            if (starter == null || starter.alive) continue;
            p.starterDeathNoted = true;
            sim.log(sim.elapsedMinutes, EventLog.DAILY, -1, Phrasing.pick(sim, sim.greatWorksRng,
                    p.starterName + " started " + p.name + " and is gone now, on day "
                            + (sim.dayNumber() + 1) + ". The work goes on without " + Phrasing.obj(starter) + " — that is what a great work is for.",
                    cap(p.name) + " outlives its starter: " + p.starterName
                            + " is dead, and the camp keeps building on day " + (sim.dayNumber() + 1)
                            + ", because the work was never only one person's."));
        }
    }

    // ------------------------------------------------------------ helpers

    /** A living adult who is awake — never a sleeper, at generation time. */
    private static String cap(String name) {
        return name == null || name.isEmpty() ? "" : Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private Person pickBuilder(Sim sim) {
        List<Person> awake = new ArrayList<>();
        for (Person p : sim.alivePeople()) {
            if (!Realism.small(p) && p.activity != Types.Activity.SLEEP && Realism.inCamp(sim, p)) awake.add(p);
        }
        if (awake.isEmpty()) return null;
        return awake.get(sim.greatWorksRng.nextInt(awake.size()));
    }

    private static String ordinalWord(int n) {
        switch (n) {
            case 2: return "second";
            case 3: return "third";
            case 4: return "fourth";
            default: return n + "th";
        }
    }

    /** True once anything of the great works has begun. */
    public boolean hasAnything() {
        return projectsStarted > 0 || chronicleEntries > 0 || capsulesSealed > 0;
    }

    /** The active (unfinished) project of this kind, or null. */
    public Project activeProject(Kind kind) {
        for (Project p : projects) {
            if (p.kind == kind && !p.completed) return p;
        }
        return null;
    }

    /** Plain-words summary, for the front page when anything has begun. */
    public String frontLine(Sim sim) {
        StringBuilder sb = new StringBuilder();
        for (Project p : projects) {
            if (p.completed) {
                sb.append("The ").append(p.name).append(" is finished. ");
            } else if (p.paused) {
                sb.append("The ").append(p.name).append(" stands paused at ")
                        .append((int) Math.round(p.progress() * 100)).append("% done. ");
            } else {
                sb.append("The ").append(p.name).append(" is ")
                        .append((int) Math.round(p.progress() * 100)).append("% done. ");
            }
        }
        if (chronicleEntries > 0) {
            sb.append("The chronicle holds ").append(chronicleEntries).append(" entries");
            if (chronicleVolume > 1) sb.append(" across ").append(chronicleVolume - 1).append(" finished volume(s)");
            sb.append(". ");
        }
        if (capsulesSealed > 0) sb.append(capsulesSealed).append(" time capsule(s) sealed. ");
        return sb.toString().trim();
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("projectsStarted", projectsStarted);
        m.put("projectsCompleted", projectsCompleted);
        m.put("chronicleEntries", chronicleEntries);
        m.put("capsulesSealed", capsulesSealed);
        m.put("chronicleVolume", chronicleVolume);
        m.put("nextChronicleMinute", nextChronicleMinute);
        List<Object> ct = new ArrayList<>(chronicleTexts);
        m.put("chronicleTexts", ct);
        List<Object> pj = new ArrayList<>();
        for (Project p : projects) pj.add(projectToJson(p));
        m.put("projects", pj);
        return m;
    }

    private static Map<String, Object> projectToJson(Project p) {
        Map<String, Object> m = new HashMap<>();
        m.put("kind", p.kind.name());
        m.put("name", p.name);
        m.put("starterId", p.starterId);
        m.put("starterName", p.starterName);
        m.put("startMinute", p.startMinute);
        m.put("startDay", p.startDay);
        m.put("workDone", p.workDone);
        m.put("workTotal", p.workTotal);
        List<Object> b = new ArrayList<>();
        for (int id : p.builders) b.add(id);
        m.put("builders", b);
        m.put("milestonesLogged", p.milestonesLogged);
        m.put("paused", p.paused);
        m.put("pausedDays", p.pausedDays);
        m.put("completed", p.completed);
        m.put("completedDay", p.completedDay);
        m.put("completedById", p.completedById);
        m.put("starterDeathNoted", p.starterDeathNoted);
        List<Object> cc = new ArrayList<>(p.capsuleContents);
        m.put("capsuleContents", cc);
        m.put("capsuleOpenDay", p.capsuleOpenDay);
        m.put("structureType", p.structureType == null ? "" : p.structureType.name());
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        if (m == null) return;
        projectsStarted = Json.integer(m, "projectsStarted", 0);
        projectsCompleted = Json.integer(m, "projectsCompleted", 0);
        chronicleEntries = Json.integer(m, "chronicleEntries", 0);
        capsulesSealed = Json.integer(m, "capsulesSealed", 0);
        chronicleVolume = Math.max(1, Json.integer(m, "chronicleVolume", 1));
        nextChronicleMinute = Json.lng(m, "nextChronicleMinute", -1);
        chronicleTexts.clear();
        for (Object o : Json.list(m, "chronicleTexts")) {
            if (o instanceof String) chronicleTexts.add((String) o);
        }
        if (chronicleEntries != chronicleTexts.size() && !chronicleTexts.isEmpty()) {
            chronicleEntries = chronicleTexts.size();
        }
        projects.clear();
        for (Object o : Json.list(m, "projects")) {
            if (!(o instanceof Map)) continue;
            @SuppressWarnings("unchecked")
            Project p = projectFromJson((Map<String, Object>) o);
            if (p != null) projects.add(p);
        }
        // Reconcile counters with the loaded records (an old save may
        // carry counters but no project list, or vice versa).
        if (projectsStarted < projects.size()) projectsStarted = projects.size();
        int done = 0;
        for (Project p : projects) if (p.completed) done++;
        if (projectsCompleted < done) projectsCompleted = done;
    }

    private static Project projectFromJson(Map<String, Object> m) {
        Kind kind;
        try {
            kind = Kind.valueOf(Json.str(m, "kind", "STONE_WALL"));
        } catch (IllegalArgumentException e) {
            return null;
        }
        Project p = new Project();
        p.kind = kind;
        p.name = Json.str(m, "name", "the " + kind.display);
        p.starterId = Json.integer(m, "starterId", -1);
        p.starterName = Json.str(m, "starterName", "the camp");
        p.startMinute = Json.lng(m, "startMinute", 0);
        p.startDay = Json.integer(m, "startDay", 0);
        p.workDone = Math.max(0, Json.num(m, "workDone", 0));
        p.workTotal = Math.max(1, Json.num(m, "workTotal", kind.workTotal));
        p.workDone = Math.min(p.workDone, p.workTotal);
        Set<Integer> seenBuilders = new LinkedHashSet<>();
        for (Object o : Json.list(m, "builders")) {
            if (o instanceof Number) seenBuilders.add(((Number) o).intValue());
        }
        p.builders.addAll(seenBuilders);
        p.milestonesLogged = Math.max(0, Math.min(7, Json.integer(m, "milestonesLogged", 0)));
        p.paused = Json.bool(m, "paused", false);
        p.pausedDays = Math.max(0, Json.integer(m, "pausedDays", 0));
        p.completed = Json.bool(m, "completed", false);
        p.completedDay = Json.integer(m, "completedDay", -1);
        p.completedById = Json.integer(m, "completedById", -1);
        p.starterDeathNoted = Json.bool(m, "starterDeathNoted", false);
        for (Object o : Json.list(m, "capsuleContents")) {
            if (o instanceof String) p.capsuleContents.add((String) o);
        }
        p.capsuleOpenDay = Json.integer(m, "capsuleOpenDay", -1);
        String st = Json.str(m, "structureType", "");
        if (!st.isEmpty()) {
            try {
                p.structureType = Types.StructureType.valueOf(st);
            } catch (IllegalArgumentException e) {
                p.structureType = null;
            }
        }
        return p;
    }
}

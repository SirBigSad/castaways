package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Escape / rescue (v1.6 group 1): the raft, the signal fire, the SOS in
 * the sand, watching the horizon, and leaving — or trying to.
 *
 * <p>Design rules, kept deliberately narrow:
 * <ul>
 *   <li><b>The raft is a real project, not a button.</b> Four stages,
 *       each a day's work by one person, each consuming real wood and
 *       fibre the camp also needs for fire and clothes. Skill-gated on
 *       the skills that already exist (SHELTER_BUILDING, TOOL_MAKING,
 *       KNOT_TYING, SWIMMING for the voyage) — no new Skill values.
 *       Seaworthiness comes from materials + skill + craftsmanship, so
 *       a raft built in a hurry by people who have never lashed a log
 *       is a coffin with a sail.</li>
 *   <li><b>Launching is a decision, not a victory.</b> A person launches
 *       when hope is high (they believe) or desperation is high (they
 *       have nothing left to lose). The voyage takes days at sea, on
 *       provisions carried aboard, and resolves against seaworthiness,
 *       sea state and swimming skill: the raft breaks up, the current
 *       brings them back, they lose their nerve and turn back, they are
 *       lost at sea — or they sail out of sight and their fate is
 *       UNKNOWN. Nobody is ever rescued. No vessel ever turns back for
 *       them; a ship on the horizon is hope, then heartbreak, never a
 *       rescue. There is no win condition and the raft never makes the
 *       sim easier: it eats the firewood, it eats the fibre, and it
 *       eats people.</li>
 *   <li><b>Departure is not death.</b> Someone who sails out of sight
 *       leaves the island record as {@code departed} — alive flag off,
 *       death cause null, fate unknown — never as a death, never as a
 *       rescue. See {@link Sim#depart}.</li>
 *   <li><b>Ships pass on their own schedule</b> (hourly rolls, most
 *       often at night or in bad weather when nobody is looking). Most
 *       pass unseen. A sighting is a huge hope spike, then the crash a
 *       few hours later when the ship sails on. The camp can improve
 *       its odds — someone watching, a signal fire burning, SOS kept
 *       clear in the sand, a clear day — but never to certainty, and
 *       never to a rescue. <b>Planes are not rolled here:</b> group 7
 *       (OutsideWorld) owns plane flyovers (~2/year, its own hope
 *       spike and dash) — rolling planes in both places would double
 *       every flyover, so ships live here and planes live there.</li>
 *   <li><b>Escape drives decisions.</b> Hopeful people work on the raft
 *       and watch the sea; people who think it is a waste of time do
 *       not — and say so, sometimes in an argument. The raft, the
 *       signal fire and the SOS all compete for the same wood and time
 *       as survival, so every hour spent on leaving is an hour not
 *       spent on living.</li>
 * </ul>
 *
 * <p>All randomness flows through {@code sim.rng}. All state is persisted
 * in JSON with tolerant defaults, so a v1.5 save (no "escape" key) loads
 * as a camp that has never thought about leaving. Hooks in {@code Sim}:
 * one field ({@code escape}), one hourly call ({@link #tickHourly}), one
 * daily call ({@link #tickDaily}), the persistence lines, and
 * {@link Sim#depart}. Agent integration: four activities (BUILD_RAFT,
 * WATCH_SEA, TEND_SIGNAL_FIRE, MAKE_SOS), four work options in
 * {@code Agent.decide()}, four resolve cases, and the at-sea check at
 * the top of {@code Agent.tickPerson()}.
 */
public final class Escape {

    // ------------------------------------------------------------ the raft

    /** Raft build stages. 0 = not started, 4 = complete and waiting. */
    public static final int RAFT_STAGES = 4;
    /** Firewood (logs) each stage consumes. */
    private static final int[] STAGE_FIREWOOD = {14, 0, 12, 8};
    /** Fibre each stage consumes. */
    private static final int[] STAGE_FIBRE = {0, 14, 8, 6};
    /** What each stage is, in plain words. */
    private static final String[] STAGE_NAMES = {
        "cutting and shaping logs",
        "lashing the frame together",
        "decking and sealing the hull",
        "rigging a mast and stowing provisions"
    };

    /** Current raft stage (0..4). */
    public int raftStage = 0;
    /** Work sessions on the current stage (v1.8.12 W5, deep gap 17):
     *  a stage is not one successful BUILD_RAFT resolve — it takes
     *  {@link #RAFT_SESSIONS_PER_STAGE} of them, over days. */
    public static final int RAFT_SESSIONS_PER_STAGE = 3;
    /** Sessions completed on the current stage (0..2). */
    public int raftStageProgress = 0;
    /** Craftsmanship accumulated across stages, 0..100. */
    public double raftQuality = 0;
    /** Sim minute the raft was started (-1 = never). */
    public long raftStartedMinute = -1;
    /** Ids of people who have worked on the raft. */
    public final List<Integer> raftBuilderIds = new ArrayList<>();

    /** v1.8.2: raft day-summary lines wait for morning. A failed raft
     *  stage used to log "worked on the raft all day" at resolve time —
     *  often 22:00–23:00, when the 6-hour build ended, and Pedro's log
     *  showed day summaries at 11 PM. The failure is recorded here
     *  (person + text) and the line is written from the 09:00
     *  daytimeDaily tick, when the person is awake. State changes (wood
     *  lost, energy spent) still happen at resolve time; only the
     *  visible line waits. The texts are day-agnostic (no "today" /
     *  "yesterday") so an entry held past one morning — the night
     *  watcher still sleeps at 09:00 — never goes stale. Each entry:
     *  {"person": id, "text": text}. */
    public final List<Map<String, Object>> pendingRaftSummaries = new ArrayList<>();
    /** v1.8.2 joint work: how many times someone joined another person
     *  already on the raft. A counter, not a log scan — the raft is a
     *  finite job and log compaction folds the early joins away over a
     *  365d run, so the gate reads this. */
    public int raftJoins = 0;
    /** True when a rope tool was lashed into the frame (stage 2). */
    public boolean raftRopeUsed = false;
    /** Seaworthiness of the finished raft, 0..100 (0 = not finished). */
    public double raftSeaworthiness = 0;
    /** Rafts started / finished, for the record. */
    public int raftsStarted = 0;
    public int raftsCompleted = 0;

    // ------------------------------------------------------- the signal fire

    /** True once the stone ring on the hilltop/beach has been built. */
    public boolean signalBuilt = false;
    /** True while the signal fire is actually burning. */
    public boolean signalFireLit = false;
    /** Signal-fire fuel, 0..100. Burns fast — it is a big, smoky fire. */
    public double signalFuel = 0;
    public long lastSignalLogMinute = -100000;

    // ------------------------------------------------------------ SOS

    /** True while SOS letters are spelled out in the sand. */
    public boolean sosBuilt = false;
    /** How clear the letters still are, 0..100. Wind and tide erase them. */
    public double sosCondition = 0;
    public long lastSosLogMinute = -100000;

    // ------------------------------------------------------------- vessels

    /** Hourly chance a ship passes (~once per 46 days). Planes are
     *  group 7's (OutsideWorld.triggerPlane, ~2/year) — not rolled here,
     *  so a flyover is never counted twice. */
    public static final double SHIP_HOURLY_P = 0.0009;
    /** Minutes between a sighting and the crash when the ship sails on. */
    public static final long SIGHTING_CRASH_AFTER = 180;

    public int shipsPassed = 0;
    public int shipsSeen = 0;
    public long lastVesselMinute = -100000;
    /** A sighting is in progress: hope is up, the crash is still coming. */
    public boolean sightingPending = false;
    public long sightingMinute = -100000;
    public int sightingWatcherId = -1;
    /** Hope diagnostics for the probe: mean camp hope at the sighting,
     *  mean camp hope after the crash, and the swing between them. */
    public double lastSightingHopeBefore = 0;
    public double lastSightingHopeAfter = 0;
    public double lastSightingDelta = 0;
    public long lastSightingMinute = -100000;

    // ------------------------------------------------------------- voyages

    /** Ids of the people currently at sea on the raft. */
    public final List<Integer> voyageCrew = new ArrayList<>();
    public long voyageStartMinute = -1;
    public long voyageEndMinute = -1;
    /** Seaworthiness the voyage sailed with. */
    public double voyageSeaworthiness = 0;
    /** Strain accumulated at sea (rough weather, a bad lashing): eats
     *  seaworthiness before the voyage resolves. */
    public double voyageStrain = 0;
    /** Provisions carried aboard: meals and litres of water. */
    public double voyageProvisionsMeals = 0;
    public double voyageProvisionsLitres = 0;

    /** Launch resolutions, by outcome, for the record. */
    public int launchesAttempted = 0;
    public int launchesDeparted = 0;
    public int launchesLost = 0;
    public int launchesReturned = 0;
    /** People who have died at sea (overboard, thirst, hunger, lost). */
    public int seaDeaths = 0;

    // ------------------------------------------------------------ talk/watches

    public long lastEscapeArgumentMinute = -100000;
    public long lastEscapeTalkMinute = -100000;
    public long lastWatchMinute = -100000;

    // ------------------------------------------------------------- hourly

    /** One sim-hour: the signal fire burns, vessels pass on their own
     *  schedule, a pending sighting crashes, the voyage eats its
     *  provisions and — when its days are up — resolves. Called once per
     *  hour from {@code Sim.hourly()}. Cheap: a few rolls and counters. */
    public static void tickHourly(Sim sim) {
        Escape e = sim.escape;
        long now = sim.elapsedMinutes;
        signalHourly(sim);
        maybeVessel(sim);
        if (e.sightingPending && now - e.sightingMinute >= SIGHTING_CRASH_AFTER) {
            crashSighting(sim);
        }
        if (!e.voyageCrew.isEmpty()) {
            if (now >= e.voyageEndMinute) {
                resolveVoyage(sim);
            } else if (sim.hourOfDay() == 12) {
                feedVoyage(sim);
            }
        }
    }

    /** One sim-day: the SOS fades, escape talk happens, the raft is
     *  argued about, someone may decide to launch, and the voyage takes
     *  its daily strain. Called once per day from {@code Sim.daily()}. */
    public static void tickDaily(Sim sim) {
        sosDaily(sim);
        escapeTalkDaily(sim);
        raftArgumentDaily(sim);
        maybeLaunch(sim);
        voyageDaily(sim);
    }

    // ------------------------------------------------------- signal fire

    /** The signal fire burns fuel fast and goes out untended; a storm
     *  can kill it outright. A big smoky fire is not a cooking fire —
     *  it eats wood for the chance of being seen. */
    private static void signalHourly(Sim sim) {
        Escape e = sim.escape;
        if (!e.signalBuilt || !e.signalFireLit) return;
        long now = sim.elapsedMinutes;
        e.signalFuel -= 1.2;
        if (sim.island.rainMmPerHour > 2) e.signalFuel -= 1.0;
        if (e.signalFuel <= 0) {
            e.signalFuel = 0;
            e.signalFireLit = false;
            if (now - e.lastSignalLogMinute > 2 * Sim.DAY_MINUTES) {
                e.lastSignalLogMinute = now;
                sim.log(now, EventLog.FIRE, -1,
                        "The signal fire has gone out. The smoke column thins and is gone.");
            }
            return;
        }
        if (sim.island.storm && sim.rng.chance(0.10)) {
            e.signalFireLit = false;
            e.signalFuel = 0;
            sim.log(now, EventLog.FIRE, -1,
                    "The storm killed the signal fire — rain hammered it flat.");
        }
    }

    /** Where the signal fire stands: the hilltop when they know it,
     *  the beach until then. Both are visible from the sea; the hilltop
     *  is visible further. */
    public static Types.Place signalPlace(Sim sim) {
        return sim.island.isDiscovered(Types.Place.HILLTOP) ? Types.Place.HILLTOP : Types.Place.BEACH;
    }

    // ------------------------------------------------------------ vessels

    /** A ship passes on its own schedule — an hourly roll, so most
     *  pass at night or in bad weather when nobody is looking. Whether
     *  anyone notices depends on who is watching, whether the signal
     *  fire is burning, whether SOS is spelled out, and whether the sky
     *  is clear. A pass nobody notices leaves no trace at all: the camp
     *  never knew. */
    private static void maybeVessel(Sim sim) {
        Escape e = sim.escape;
        if (!sim.rng.chance(SHIP_HOURLY_P)) return;
        long now = sim.elapsedMinutes;
        e.lastVesselMinute = now;
        e.shipsPassed++;
        if (!sim.rng.chance(noticeChance(sim))) return;
        noticeVessel(sim);
    }

    /** Chance this passing ship is noticed, 0..1. Watching the
     *  horizon matters most; a burning signal fire and a clear SOS help;
     *  night and storm hide almost everything. */
    public static double noticeChance(Sim sim) {
        Escape e = sim.escape;
        boolean night = sim.isNight();
        double p = night ? 0.02 : 0.05;
        Person watcher = currentWatcher(sim);
        if (watcher != null) {
            p += 0.30;
            if (watcher.location == Types.Place.CLIFFS || watcher.location == Types.Place.HILLTOP) p += 0.10;
        }
        if (e.signalBuilt && e.signalFireLit) p += night ? 0.35 : 0.25;
        if (e.sosBuilt && e.sosCondition > 50 && !night) p += 0.15;
        if (sim.island.storm) p *= 0.5;
        if (sim.island.rainMmPerHour > 2) p *= 0.7;
        return Body.clamp(p, 0, 0.95);
    }

    /** Someone currently watching the sea, or null. */
    public static Person currentWatcher(Sim sim) {
        for (Person p : sim.people) {
            if (p.alive && !Realism.young(p) && p.activity == Types.Activity.WATCH_SEA) return p;
        }
        return null;
    }

    /** A ship has been seen. Hope spikes — most of all for the one
     *  who saw it — and the crash is scheduled a few hours out, when
     *  the ship sails on without turning. The spike is deliberately
     *  smaller than the crash that follows it (net about −4 hope):
     *  a missed sighting leaves the camp worse off than before it,
     *  which is the honest shape of it. No ship ever turns back:
     *  this sim has no rescue, only the sight of one passing by. */
    public static void noticeVessel(Sim sim) {
        Escape e = sim.escape;
        long now = sim.elapsedMinutes;
        Person watcher = currentWatcher(sim);
        e.sightingPending = true;
        e.sightingMinute = now;
        e.sightingWatcherId = watcher == null ? -1 : watcher.id;
        e.lastSightingMinute = now;
        e.lastSightingHopeBefore = meanHope(sim);
        e.shipsSeen++;
        String who = watcher == null ? "Someone" : watcher.firstName;
        sim.log(now, EventLog.WEATHER, watcher == null ? -1 : watcher.id, Maturity.var(sim,
                who + " saw a ship on the horizon — a real ship, out there, with people on it. "
                + "Everyone ran to the beach to look.",
                "A ship! " + who + " spotted it first, far out on the water, and shouted until the whole camp came running.",
                who + " stood on the beach pointing at the horizon, shouting. A ship. A real one. "
                + "For a minute nobody could believe it."));
        if (e.signalBuilt && e.signalFireLit) {
            sim.log(now, EventLog.FIRE, -1,
                    "They piled green wood on the signal fire until the smoke went up in a thick black column.");
        }
        for (Person p : sim.people) {
            if (!p.alive || Realism.young(p)) continue;
            boolean sawIt = watcher != null && p.id == watcher.id;
            p.mind.hope = Mind.clamp(p.mind.hope + (sawIt ? 15 : 8));
            p.mind.morale = Mind.clamp(p.mind.morale + (sawIt ? 6 : 3));
            p.mind.willToLive = Mind.clamp(p.mind.willToLive + (sawIt ? 2 : 1));
        }
    }

    /** The ship sails on without seeing them. The hope it raised
     *  falls further than it rose: that is the honest shape of a missed
     *  sighting, and the probe measures it. */
    private static void crashSighting(Sim sim) {
        Escape e = sim.escape;
        long now = sim.elapsedMinutes;
        e.sightingPending = false;
        Person watcher = sim.getPerson(e.sightingWatcherId);
        sim.log(now, EventLog.WEATHER, watcher == null ? -1 : watcher.id, Maturity.var(sim,
                "The ship sailed on without turning. It never saw them. "
                + "They watched it shrink to a speck and then to nothing.",
                "The ship kept going, steady on its course, and did not turn. "
                + "Nobody said anything for a long time after.",
                "It was gone. The horizon was empty again, as if it had never been there at all. "
                + "The camp went back to work, quieter than before."));
        for (Person p : sim.people) {
            if (!p.alive || Realism.young(p)) continue;
            boolean sawIt = watcher != null && p.id == watcher.id;
            p.mind.hope = Mind.clamp(p.mind.hope - (sawIt ? 20 : 12));
            p.mind.morale = Mind.clamp(p.mind.morale - (sawIt ? 8 : 5));
            p.mind.willToLive = Mind.clamp(p.mind.willToLive - (sawIt ? 3 : 2));
        }
        e.lastSightingHopeAfter = meanHope(sim);
        e.lastSightingDelta = e.lastSightingHopeAfter - e.lastSightingHopeBefore;
    }

    /** Mean hope across living adults, for the sighting diagnostics. */
    private static double meanHope(Sim sim) {
        double total = 0;
        int n = 0;
        for (Person p : sim.people) {
            if (p.alive && p.ageYears > 0) { total += p.mind.hope; n++; }
        }
        return n == 0 ? 0 : total / n;
    }

    /** Test/probe entry: force one ship pass right now (same notice
     *  roll as the hourly schedule). */
    public static void triggerVesselForTest(Sim sim) {
        Escape e = sim.escape;
        long now = sim.elapsedMinutes;
        e.lastVesselMinute = now;
        e.shipsPassed++;
        if (!sim.rng.chance(noticeChance(sim))) return;
        noticeVessel(sim);
    }

    // ------------------------------------------------------------ SOS

    /** The letters fade a little every day — wind, rain, the tide at
     *  the high-water line. Unmaintained, SOS is gone in a fortnight. */
    private static void sosDaily(Sim sim) {
        Escape e = sim.escape;
        if (!e.sosBuilt) return;
        long now = sim.elapsedMinutes;
        double decay = 6;
        if (sim.island.rainMmPerHour > 2 || sim.island.storm) decay = 12;
        e.sosCondition = Body.clamp(e.sosCondition - decay, 0, 100);
        if (e.sosCondition <= 0) {
            e.sosBuilt = false;
            sim.log(now, EventLog.SHELTER, -1,
                    "The SOS in the sand has washed away. There is nothing left of the letters but smooth sand.");
        } else if (e.sosCondition < 30 && now - e.lastSosLogMinute > 3 * Sim.DAY_MINUTES) {
            e.lastSosLogMinute = now;
            sim.log(now, EventLog.SHELTER, -1,
                    "The SOS in the sand is fading — the letters are half gone, and nobody has re-cut them.");
        }
    }

    // ------------------------------------------------------- escape talk

    /** People talk about leaving — sometimes hopeful, sometimes bleak.
     *  Talk is cheap and frequent; it is the argument below that costs
     *  something. Gated to a few times a week so the log does not fill
     *  with it. */
    private static void escapeTalkDaily(Sim sim) {
        Escape e = sim.escape;
        if (e.raftStage == 0 && !e.signalBuilt && !e.sosBuilt) return;
        long now = sim.elapsedMinutes;
        if (now - e.lastEscapeTalkMinute < 2 * Sim.DAY_MINUTES) return;
        if (!sim.rng.chance(0.3)) return;
        e.lastEscapeTalkMinute = now;
        List<Person> alive = new ArrayList<>();
        for (Person p : sim.people) if (p.alive && !Realism.young(p)) alive.add(p);
        if (alive.size() < 2) return;
        // v1.7.4 sleep coherence: supper talk needs two people actually
        // up — at 08:00 the night watcher may still be asleep.
        List<Person> awake = new ArrayList<>();
        for (Person p : alive) if (p.activity != Types.Activity.SLEEP) awake.add(p);
        if (awake.size() < 2) return;
        Person a = awake.get(sim.rng.nextInt(awake.size()));
        Person b = awake.get(sim.rng.nextInt(awake.size()));
        if (a.id == b.id) return;
        sim.log(now, EventLog.SOCIAL, a.id, Maturity.var(sim,
                "Over supper, " + a.firstName + " said the raft was the only plan that mattered. "
                + b.firstName + " said it was a pile of sticks that would kill someone.",
                a.firstName + " keeps saying someone will come. " + b.firstName
                + " keeps saying nobody is coming, and they should plan like it.",
                "\"What if nobody ever comes?\" " + a.firstName + " asked, quietly. Nobody answered for a while.",
                a.firstName + " stood at the water's edge for a long time, looking out at the horizon. "
                + b.firstName + " came and stood beside " + Phrasing.obj(a) + ", and neither of them said anything."));
    }

    /** When the raft is taking shape, someone who thinks it is a waste
     *  of wood sometimes says so to a builder's face. A real argument,
     *  through the normal machinery (cooldowns checked here, so it
     *  stays occasional), fed by hope on one side and the lack of it on
     *  the other. */
    private static void raftArgumentDaily(Sim sim) {
        Escape e = sim.escape;
        if (e.raftStage == 0 || e.raftStage >= RAFT_STAGES) return;
        long now = sim.elapsedMinutes;
        if (now - e.lastEscapeArgumentMinute < 5 * Sim.DAY_MINUTES) return;
        if (!sim.rng.chance(0.15)) return;
        Person skeptic = null;
        for (Person p : sim.people) {
            // v1.7.4 sleep coherence: the skeptic must be awake to argue.
            if (p.alive && !Realism.young(p) && p.activity != Types.Activity.SLEEP
                    && p.mind.hope < 35
                    && now - p.lastArgumentMinute >= 2L * Sim.DAY_MINUTES) {
                skeptic = p;
                break;
            }
        }
        if (skeptic == null) return;
        Person builder = null;
        for (int id : e.raftBuilderIds) {
            Person p = sim.getPerson(id);
            if (p != null && p.alive && p.id != skeptic.id
                    && p.activity != Types.Activity.SLEEP
                    && now - p.lastArgumentMinute >= 2L * Sim.DAY_MINUTES) {
                builder = p;
                break;
            }
        }
        if (builder == null) return;
        e.lastEscapeArgumentMinute = now;
        sim.log(now, EventLog.SOCIAL, skeptic.id,
                skeptic.firstName + " told " + builder.firstName
                + " the raft was a waste of good firewood and better sense.");
        Maturity.argument(sim, skeptic, builder);
    }

    // ------------------------------------------------------------ the raft

    /** Materials the next stage needs, or null when the raft is done. */
    public static int nextStageFirewood(Sim sim) {
        Escape e = sim.escape;
        if (e.raftStage >= RAFT_STAGES) return 0;
        return STAGE_FIREWOOD[e.raftStage];
    }

    public static int nextStageFibre(Sim sim) {
        Escape e = sim.escape;
        if (e.raftStage >= RAFT_STAGES) return 0;
        return STAGE_FIBRE[e.raftStage];
    }

    /** Materials one work session on the current stage consumes — a
     *  third of the stage's cost (v1.8.12 W5, deep gap 17). The stage
     *  total is unchanged; it is just paid in instalments now. */
    public static double sessionFirewood(Sim sim) {
        Escape e = sim.escape;
        if (e.raftStage >= RAFT_STAGES) return 0;
        return STAGE_FIREWOOD[e.raftStage] / (double) RAFT_SESSIONS_PER_STAGE;
    }

    public static double sessionFibre(Sim sim) {
        Escape e = sim.escape;
        if (e.raftStage >= RAFT_STAGES) return 0;
        return STAGE_FIBRE[e.raftStage] / (double) RAFT_SESSIONS_PER_STAGE;
    }

    /** True when the next stage can be worked on: unfinished, materials
     *  to hand, daylight, and a body that can do the work. */
    public static boolean raftCanWork(Sim sim, Person p) {
        Escape e = sim.escape;
        if (e.raftStage >= RAFT_STAGES) return false;
        if (sim.isNight()) return false;
        // v2.0: nobody starts the next raft the morning the last one sailed.
        // The camp waits to learn what became of it -- a season at least.
        if (e.voyageStartMinute >= 0 && sim.elapsedMinutes - e.voyageStartMinute < 120L * Sim.DAY_MINUTES) return false;
        if (p.pregnant || p.body.overallHealth() < 40 || p.body.energy < 20) return false;
        // v1.8.12 W5: the check is per session now, not per stage — a
        // camp short of a whole stage's wood can still put a session in.
        if (sim.island.resource(Types.Resource.FIREWOOD) < sessionFirewood(sim)) return false;
        if (sim.island.resource(Types.Resource.FIBRE) < sessionFibre(sim)) return false;
        return raftEnthusiasm(sim, p) >= 0.25;
    }

    /** How much this person wants to build the raft, 0.1..2.0 — the
     *  weight multiplier on the BUILD_RAFT work option. Hopeful,
     *  open, leading people throw themselves at it; hopeless people
     *  will not touch it, and that split is the point: the camp does
     *  not agree about leaving. */
    public static double raftEnthusiasm(Sim sim, Person p) {
        double e = 1.0;
        if (p.mind.hope >= 60) e += 0.5;
        else if (p.mind.hope < 30) e -= 0.5;
        if (p.mind.openness >= 60) e += 0.3;
        if (p.skill(Types.Skill.LEADERSHIP) > 20) e += 0.2;
        if (p.mind.willToLive < 40) e += 0.3; // desperation is a motive too
        if (p.body.energy < 30) e -= 0.2;
        return Body.clamp(e, 0.1, 2.0);
    }

    /** Mean of the three raft skills — the number a stage rolls against. */
    private static double raftSkill(Person p) {
        return (p.skill(Types.Skill.SHELTER_BUILDING)
                + p.skill(Types.Skill.TOOL_MAKING)
                + p.skill(Types.Skill.KNOT_TYING)) / 3.0;
    }

    /**
     * v1.8.2 joint work (Pedro): someone already building the raft right
     * now — the person a new starter joins, so two people work the same
     * job at the same time instead of each alone. Null when nobody is
     * on the raft. The join is recorded on the starter (activityTargetId
     * + detail) by Agent.startActivity; the resolve bonus lives in
     * resolveBuildRaft. A person with a vital need never starts the
     * raft at all (Agent's needs-first chain), so nobody is pulled into
     * joint work while survival is pending.
     */
    public static Person raftPartner(Sim sim, Person self) {
        for (Person q : sim.people) {
            // v1.8.12 (W1, deep gap 3): nobody away from camp is on the raft.
            if (q.alive && q.id != self.id && q.activity == Types.Activity.BUILD_RAFT
                    && !isAway(sim, q.id)) return q;
        }
        return null;
    }

    /**
     * v1.8.2 joint work: called when a person starts BUILD_RAFT (from
     * Agent.startActivity, and by ProbeV182JointWork when staging).
     * When someone is already on the raft, the starter joins them —
     * the log says so, Right Now shows them together (the detail names
     * the partner), and the resolve is stronger for two pairs of hands.
     * Returns the partner joined, or null when working alone.
     */
    public static Person maybeJoinRaftWork(Sim sim, Person p) {
        Person partner = raftPartner(sim, p);
        if (partner == null) return null;
        p.activityTargetId = partner.id;
        p.activityDetail = "works on the raft with " + partner.firstName + ".";
        sim.escape.raftJoins++;
        sim.log(sim.elapsedMinutes, EventLog.CRAFT, p.id, Phrasing.pickLog(sim,
                p.firstName + " joined " + partner.firstName + " on the raft — two pairs of hands on the same logs.",
                p.firstName + " joined " + partner.firstName + " at the raft, and the work went twice as fast.",
                p.firstName + " came to help " + partner.firstName + " on the raft — two pairs of hands on the same logs.",
                p.firstName + " joined " + partner.firstName + " on the raft, and the logs came together quicker."));
        return partner;
    }

    /**
     * v1.7.3 sleep coherence (timestamp honesty): the "has started
     * building a raft" line belongs at the minute the work STARTS, not
     * at resolution six hours later — the old code logged it from
     * resolveBuildRaft, so Pedro's log showed Sophie "starting" a raft
     * at 11:07 PM when she had begun in daylight. Called from
     * Agent.startActivity when BUILD_RAFT starts. The resolve block
     * calls it too, as a fallback for a raft already in progress when
     * this release loads (the guard makes the second call a no-op).
     */
    public static void noteRaftStarted(Sim sim, Person p) {
        Escape e = sim.escape;
        long now = sim.elapsedMinutes;
        if (e.raftStartedMinute < 0) {
            e.raftStartedMinute = now;
            e.raftsStarted++;
            // v1.8.2: the start line is a daylight fact. The resolve
            // fallback calls this for a raft already in progress when a
            // save loads — on Pedro's phone that stamped "has started
            // building a raft" at 11:08 PM. At night the start is
            // recorded silently; the raft's existence is already visible.
            int h = sim.hourOfDay();
            if (h >= 6 && h <= 17) {
                sim.log(now, EventLog.CRAFT, p.id,
                        p.firstName + " has started building a raft on the beach — logs dragged up above the high-tide line.");
            }
        }
    }

    /**
     * v1.8.2: write the previous day's failed raft stages as morning
     * summaries, from daytimeDaily at 09:00. The text was built at
     * resolve time; only the day framing is adjusted here, and the tail
     * composer (if the line repeats) draws a morning-true detail.
     */
    public static void maybeLogPendingRaftSummaries(Sim sim) {
        Escape e = sim.escape;
        if (e.pendingRaftSummaries.isEmpty()) return;
        // v1.8.2 sleep coherence: the 09:00 tick can catch the night
        // watcher still asleep (they sleep till ~10:00) — a summary
        // attributed to a sleeping person is exactly the violation
        // Pedro reported. Write only when the person is awake; hold
        // the entry for the next morning when they are not (the text
        // is day-agnostic, so holding never goes stale). Drop it if
        // the person died while it was pending.
        for (Map<String, Object> s : new ArrayList<>(e.pendingRaftSummaries)) {
            int personId = Json.integer(s, "person", -1);
            String text = Json.str(s, "text", "");
            Person p = personId >= 0 ? sim.getPerson(personId) : null;
            if (p == null || !p.alive || text.isEmpty()) {
                e.pendingRaftSummaries.remove(s);
                continue;
            }
            // v1.8.12 (W1, deep gap 3): a summary naming someone away
            // from camp waits, like a sleeping person's — the work was
            // real, but the line must not read as camp work done by
            // someone at sea. It is held, not dropped; if they never
            // come back the entry dies with the voyage record.
            if (isAway(sim, personId)) continue;
            if (p.activity == Types.Activity.SLEEP) continue;
            sim.log(sim.elapsedMinutes, EventLog.CRAFT, personId, text);
            e.pendingRaftSummaries.remove(s);
        }
    }

    /** One session of raft work, resolved when the BUILD_RAFT activity
     *  ends. A stage takes {@link #RAFT_SESSIONS_PER_STAGE} successful
     *  sessions, not one (v1.8.12 W5, deep gap 17: the old cut finished
     *  a whole stage — 14 wood of work — in a single 6-hour resolve,
     *  so Rosa built a raft in 13 hours with no tools). Success banks
     *  one session of progress and a third of the stage's
     *  craftsmanship; the stage advances — and the camp hears about
     *  it — only when the last session lands. Failure wastes half a
     *  session's wood and teaches a hard lesson. The fourth stage
     *  finishes the raft: seaworthiness is set, the raft becomes a
     *  structure the camp can see, and the whole camp knows it. */
    public static void resolveBuildRaft(Sim sim, Person p) {
        Escape e = sim.escape;
        long now = sim.elapsedMinutes;
        if (e.raftStage >= RAFT_STAGES) return;
        int stage = e.raftStage;
        double needWood = sessionFirewood(sim);
        double needFibre = sessionFibre(sim);
        if (sim.island.resource(Types.Resource.FIREWOOD) < needWood
                || sim.island.resource(Types.Resource.FIBRE) < needFibre) {
            sim.log(now, EventLog.CRAFT, p.id,
                    p.firstName + " went to work on the raft, but there is not enough "
                    + (sim.island.resource(Types.Resource.FIREWOOD) < needWood ? "wood" : "fibre")
                    + " to carry on with it.");
            return;
        }
        double chance = 0.25 + raftSkill(p) * 0.008;
        if (sim.island.storm) chance -= 0.15;
        if (sim.island.rainMmPerHour > 2) chance -= 0.08;
        if (p.body.overallHealth() < 60) chance -= 0.10;
        if (p.body.energy < 25) chance -= 0.10;
        if (p.body.pain > 50) chance -= 0.05;
        // v1.8.2 joint work: two pairs of hands on the same stage work
        // better than one. The partner is the person this builder joined
        // (activityTargetId, set at start); the bonus applies while the
        // partner is alive. A lone builder is unchanged.
        Person partner = p.activityTargetId >= 0 ? sim.getPerson(p.activityTargetId) : null;
        // v1.8.12 (W1, deep gap 3): a partner who has since sailed or
        // gone missing is not on the raft any more — no joint bonus,
        // and no completion line crediting an absent person.
        boolean joint = partner != null && partner.alive && !isAway(sim, partner.id);
        if (joint) chance += 0.15;
        chance = Body.clamp(chance, 0.03, 0.95);
        boolean ok = sim.rng.chance(chance);
        p.practice(Types.Skill.SHELTER_BUILDING, 0.30, now);
        p.practice(Types.Skill.TOOL_MAKING, 0.20, now);
        p.practice(Types.Skill.KNOT_TYING, 0.20, now);
        if (!e.raftBuilderIds.contains(p.id)) e.raftBuilderIds.add(p.id);
        // v1.7.3: normally logged at start (see noteRaftStarted) — this
        // is only the fallback for a raft already in progress.
        noteRaftStarted(sim, p);
        if (!ok) {
            // Failure wastes wood and teaches: half the session's logs are
            // cut wrong and fit for nothing but the fire.
            sim.island.addResource(Types.Resource.FIREWOOD, -needWood / 2);
            e.raftQuality = Body.clamp(e.raftQuality + 1, 0, 100);
            // v1.8.2: the day-summary line waits for morning (see
            // pendingRaftSummaries) — logging it here stamped "worked
            // on the raft all day" at 22:00–23:00. Only the state
            // changes happen now. "they said" is the person's own
            // pronoun now, not a default (v1.8.2 pronouns audit) — or
            // the plural, when two people worked the stage together.
            String who = joint ? p.firstName + " and " + partner.firstName : p.firstName;
            String said = joint ? "they said" : Phrasing.subj(p) + " said";
            String summary = Maturity.var(sim,
                    who + " worked on the raft all day and got nowhere — the lashing slipped and the frame fell apart.",
                    who + " spent the day on the raft and ruined half the logs. \"This is harder than it looks,\" " + said + ".",
                    "The raft work went badly. " + who + " cut two logs wrong and had to start that piece over.");
            Map<String, Object> pending = new HashMap<>();
            pending.put("person", p.id);
            pending.put("text", summary);
            e.pendingRaftSummaries.add(pending);
            while (e.pendingRaftSummaries.size() > 3) e.pendingRaftSummaries.remove(0);
            p.body.energy = Body.clamp(p.body.energy - 10, 0, 100);
            return;
        }
        sim.island.addResource(Types.Resource.FIREWOOD, -needWood);
        sim.island.addResource(Types.Resource.FIBRE, -needFibre);
        // One session's craftsmanship: a third of what a whole stage
        // used to bank, so the finished raft is no better than before
        // — it just takes three times as many sessions to earn it.
        e.raftQuality = Body.clamp(e.raftQuality
                + (4 + raftSkill(p) * 0.4 + sim.rng.range(0, 6) + (joint ? 2 : 0)) / RAFT_SESSIONS_PER_STAGE, 0, 100);
        e.raftStageProgress++;
        p.body.energy = Body.clamp(p.body.energy - 12, 0, 100);
        if (e.raftStageProgress < RAFT_SESSIONS_PER_STAGE) {
            // Visible progress: the reader sees the raft growing, one
            // session at a time, instead of a stage appearing whole.
            String who = joint ? p.firstName + " and " + partner.firstName : p.firstName;
            sim.log(now, EventLog.CRAFT, p.id,
                    who + " worked on the raft — " + STAGE_NAMES[stage] + " is "
                    + (e.raftStageProgress == 1 ? "a third" : "two thirds") + " done.");
            return;
        }
        e.raftStageProgress = 0;
        if (stage == 1) {
            // Lashing the frame: a rope tool, if the camp has one to
            // spare, goes into the raft and makes it far stronger.
            Tool rope = null;
            for (Tool t : sim.island.tools) {
                if (t.type == Types.ToolType.ROPE && t.condition > 10) { rope = t; break; }
            }
            if (rope != null) {
                sim.island.tools.remove(rope);
                e.raftRopeUsed = true;
                e.raftQuality = Body.clamp(e.raftQuality + 8, 0, 100);
            }
        }
        e.raftStage++;
        if (e.raftStage < RAFT_STAGES) {
            sim.log(now, EventLog.CRAFT, p.id,
                    (joint ? p.firstName + " and " + partner.firstName + " finished the " + STAGE_NAMES[stage] + " on the raft together. "
                            : p.firstName + " finished the " + STAGE_NAMES[stage] + " on the raft. ")
                    + (RAFT_STAGES - e.raftStage) + " stage" + (RAFT_STAGES - e.raftStage > 1 ? "s" : "") + " to go.");
            for (Person q : sim.people) {
                if (q.alive && q.id != p.id) q.mind.hope = Mind.clamp(q.mind.hope + 1);
            }
            p.mind.hope = Mind.clamp(p.mind.hope + 2);
        } else {
            finishRaft(sim, p);
        }
    }

    /** The raft is finished: seaworthiness from craftsmanship, skill
     *  and the rope in the frame; the raft becomes a structure on the
     *  beach, and the camp knows it is there — and what it means. */
    private static void finishRaft(Sim sim, Person p) {
        Escape e = sim.escape;
        long now = sim.elapsedMinutes;
        double skill = raftSkill(p);
        e.raftSeaworthiness = Body.clamp(
                10 + e.raftQuality * 0.35 + skill * 0.25 + (e.raftRopeUsed ? 10 : 0), 5, 90);
        e.raftsCompleted++;
        sim.island.structures.add(new Structure(Types.StructureType.RAFT, Types.Place.BEACH, now,
                "a raft of lashed logs, big enough for three"));
        sim.log(now, EventLog.CRAFT, p.id,
                p.firstName + " finished the raft. It sits on the beach above the high-tide line, "
                + "logs lashed tight, waiting for someone to decide to take it out. "
                + "It looks " + (e.raftSeaworthiness >= 60 ? "sturdy enough to trust"
                        : e.raftSeaworthiness >= 35 ? "sound, but nobody would call it safe"
                        : "fragile — held together more by hope than by rope") + ".");
        for (Person q : sim.people) {
            if (q.alive) {
                q.mind.hope = Mind.clamp(q.mind.hope + 4);
                q.mind.remember("The day the raft was finished.");
            }
        }
    }

    /** Is there a finished raft waiting on the beach? */
    public static boolean hasRaft(Sim sim) {
        if (sim.escape.raftStage < RAFT_STAGES) return false;
        for (Structure s : sim.island.structures) {
            if (s.type == Types.StructureType.RAFT && s.condition > 0) return true;
        }
        return false;
    }

    /** The finished raft's structure, or null. */
    public static Structure raftStructure(Sim sim) {
        for (Structure s : sim.island.structures) {
            if (s.type == Types.StructureType.RAFT) return s;
        }
        return null;
    }

    // ------------------------------------------------------------ watching

    /** Someone watches the horizon when they still believe a ship
     *  might come: hopeful people, in daylight, and not five at once. */
    public static boolean watchWanted(Sim sim, Person p) {
        if (sim.isNight()) return false;
        if (p.mind.hope < 40) return false;
        if (p.pregnant || p.body.energy < 20) return false;
        if (currentWatcher(sim) != null) return false;
        if (sim.elapsedMinutes - sim.escape.lastWatchMinute < 240) return false;
        return true;
    }

    /** A watch resolves quietly, most of the time: an empty horizon.
     *  The watching itself matters — it is the act of hoping, in
     *  public, where the others can see it — so it steadies hope a
     *  little even when nothing comes. */
    public static void resolveWatchSea(Sim sim, Person p) {
        Escape e = sim.escape;
        long now = sim.elapsedMinutes;
        e.lastWatchMinute = now;
        p.location = sim.island.isDiscovered(Types.Place.CLIFFS) ? Types.Place.CLIFFS : Types.Place.BEACH;
        p.mind.hope = Mind.clamp(p.mind.hope + 1);
        if (sim.rng.chance(0.25)) {
            sim.log(now, EventLog.WEATHER, p.id, Maturity.var(sim,
                    p.firstName + " spent the morning watching the horizon. Nothing came.",
                    p.firstName + " watched the sea until their eyes ached. The horizon stayed empty.",
                    p.firstName + " sat on the rocks and watched the horizon for hours, looking for a ship that never came."));
        }
    }

    // --------------------------------------------------------- signal fire

    /** Tend the signal fire — or build it, the first time. It needs
     *  wood, it needs tending, and it burns through both fast; that is
     *  the price of being seen. */
    public static boolean signalWanted(Sim sim, Person p) {
        Escape e = sim.escape;
        if (p.pregnant || p.body.energy < 20 || sim.isNight()) return false;
        if (!e.signalBuilt) {
            return p.mind.hope >= 45 && sim.island.resource(Types.Resource.FIREWOOD) >= 8;
        }
        return e.signalFireLit && e.signalFuel < 60
                && sim.island.resource(Types.Resource.FIREWOOD) >= 5;
    }

    public static void resolveTendSignalFire(Sim sim, Person p) {
        Escape e = sim.escape;
        long now = sim.elapsedMinutes;
        p.location = signalPlace(sim);
        if (!e.signalBuilt) {
            // v2.0: a signal fire is lit from the camp's fire -- no camp fire, no signal fire.
            if (!sim.island.fireLit) return;
            if (sim.island.resource(Types.Resource.FIREWOOD) < 8) return;
            sim.island.addResource(Types.Resource.FIREWOOD, -8);
            e.signalBuilt = true;
            e.signalFireLit = true;
            e.signalFuel = 60;
            sim.log(now, EventLog.FIRE, p.id,
                    p.firstName + " built a signal fire on the " + (signalPlace(sim) == Types.Place.HILLTOP ? "hilltop" : "beach")
                    + " — a big stone ring, piled high with wood. From the sea, the smoke will be visible for miles.");
            for (Person q : sim.people) {
                if (q.alive) q.mind.hope = Mind.clamp(q.mind.hope + 3);
            }
            return;
        }
        if (!e.signalFireLit) {
            // Relighting a dead signal fire takes wood and an hour.
            if (sim.island.resource(Types.Resource.FIREWOOD) < 5) return;
            sim.island.addResource(Types.Resource.FIREWOOD, -5);
            e.signalFireLit = true;
            e.signalFuel = 50;
            sim.log(now, EventLog.FIRE, p.id,
                    p.firstName + " got the signal fire going again. The smoke column rises over the island.");
            return;
        }
        if (sim.island.resource(Types.Resource.FIREWOOD) < 5) return;
        sim.island.addResource(Types.Resource.FIREWOOD, -5);
        e.signalFuel = Body.clamp(e.signalFuel + 25, 0, 100);
        if (sim.rng.chance(0.2)) {
            sim.log(now, EventLog.FIRE, p.id,
                    p.firstName + " piled wood on the signal fire and fed the smoke.");
        }
    }

    // ------------------------------------------------------------ SOS

    /** Keep the SOS letters cut in the sand — or spell them out the
     *  first time. A maintained SOS is visible from the air; a faded
     *  one is a rumour in the sand. */
    public static boolean sosWanted(Sim sim, Person p) {
        Escape e = sim.escape;
        if (sim.isNight() || p.pregnant || p.body.energy < 20) return false;
        if (!e.sosBuilt) return p.mind.hope >= 40;
        return e.sosCondition < 60;
    }

    public static void resolveMakeSos(Sim sim, Person p) {
        Escape e = sim.escape;
        long now = sim.elapsedMinutes;
        p.location = Types.Place.BEACH;
        if (!e.sosBuilt) {
            e.sosBuilt = true;
            e.sosCondition = 100;
            sim.log(now, EventLog.SHELTER, p.id,
                    p.firstName + " spelled SOS in the sand on the beach, the letters big enough to read from the air. "
                    + "They will need keeping — the wind and the tide will erase them if nobody tends them.");
            for (Person q : sim.people) {
                if (q.alive) q.mind.hope = Mind.clamp(q.mind.hope + 2);
            }
            return;
        }
        e.sosCondition = Body.clamp(e.sosCondition + 30, 0, 100);
        if (sim.rng.chance(0.3)) {
            sim.log(now, EventLog.SHELTER, p.id,
                    p.firstName + " re-cut the SOS in the sand, deepening the letters where the wind had softened them.");
        }
    }

    // ------------------------------------------------------------ launching

    /** Is this person a candidate to take the raft out? Adults only,
     *  not pregnant, not nursing a baby, not already given up, healthy
     *  enough to paddle — and either full of hope or out of it. */
    public static boolean launchCandidate(Sim sim, Person p) {
        if (!p.alive || p.ageYears < 18) return false;
        if (p.pregnant) return false;
        if (p.mind.hasGivenUp()) return false;
        if (p.body.overallHealth() < 30) return false;
        if (hasNursingBaby(sim, p)) return false;
        if (tiedToIsland(sim, p)) return false;
        if (!Realism.wouldRaft(sim, p)) return false;
        return p.mind.hope >= 60 || p.mind.willToLive <= 40;
    }

    /** v2.0 realism pass (Pedro 2026-12-09): nobody paddles away from
     *  their own child, or from a partner who is carrying one. Measured
     *  before this rule: the last adults took the raft and six children
     *  aged 1 to 10 starved on the beach. */
    static boolean tiedToIsland(Sim sim, Person p) {
        for (Person q : sim.people) {
            if (!q.alive || q.departed) continue;
            if (q.ageYears < 16 && (q.motherId == p.id || q.fatherId == p.id)) return true;
            if (q.pregnant && q.id == p.partnerId) return true;
        }
        return false;
    }

    /** Adults (18+) alive on the island and not at sea. */
    private static int adultsAshore(Sim sim) {
        int n = 0;
        for (Person q : sim.people) {
            if (q.alive && !q.departed && q.ageYears >= 18 && !isAway(sim, q.id)) n++;
        }
        return n;
    }

    private static int childrenAshore(Sim sim) {
        int n = 0;
        for (Person q : sim.people) if (q.alive && !q.departed && q.ageYears < 16) n++;
        return n;
    }

    /** True when this person has a living infant (under one) on the
     *  island — a mother does not leave a nursing baby behind. */
    private static boolean hasNursingBaby(Sim sim, Person p) {
        for (Person q : sim.people) {
            if (q.alive && q.ageYears == 0 && q.motherId == p.id) return true;
        }
        return false;
    }

    /** Once a day, when a finished raft is waiting and someone is ready
     *  to risk it, the launch may happen. The raft does not launch
     *  itself the day it is finished: people argue, hesitate, and say
     *  goodbye first — about one day in five, once someone is ready. */
    private static void maybeLaunch(Sim sim) {
        Escape e = sim.escape;
        if (!e.voyageCrew.isEmpty()) return;
        if (!hasRaft(sim)) return;
        if (!sim.rng.chance(0.20)) return;
        // v2.0 realism: after a raft has gone out, the camp does not send
        // another for three years — they watched the last one vanish.
        if (e.launchesAttempted > 0 && e.voyageStartMinute >= 0
                && sim.elapsedMinutes - e.voyageStartMinute < 3L * 365 * Sim.DAY_MINUTES) return;
        // And never when it would strip the camp: at least four adults
        // stay, and more than that when there are children to feed.
        int mustStay = Math.max(4, childrenAshore(sim));
        int canGo = adultsAshore(sim) - mustStay;
        if (canGo < 2) return;
        Person launcher = null;
        for (Person p : sim.people) {
            if (launchCandidate(sim, p)) { launcher = p; break; }
        }
        if (launcher == null) return;
        List<Person> crew = new ArrayList<>();
        crew.add(launcher);
        for (Person p : sim.people) {
            if (crew.size() >= Math.min(3, canGo)) break;
            if (!p.alive || p.id == launcher.id || p.ageYears < 18) continue;
            if (tiedToIsland(sim, p) || !Realism.wouldRaft(sim, p)) continue;
            if (p.pregnant || p.mind.hasGivenUp() || p.body.overallHealth() < 30) continue;
            if (hasNursingBaby(sim, p)) continue;
            if (p.affinityTo(launcher.id) >= 20 && p.mind.hope >= 50 && sim.rng.chance(0.5)) {
                crew.add(p);
            }
        }
        startVoyage(sim, crew);
    }

    /** The raft puts to sea. Provisions come out of the camp stores —
     *  two meals and two litres a head, or what there is — and the raft
     *  itself leaves the beach with them. The voyage lasts two to four
     *  days, and nobody on the island knows how it ends until it ends. */
    public static void startVoyage(Sim sim, List<Person> crew) {
        Escape e = sim.escape;
        long now = sim.elapsedMinutes;
        Structure raft = raftStructure(sim);
        if (raft != null) sim.island.structures.remove(raft);
        e.voyageCrew.clear();
        for (Person p : crew) e.voyageCrew.add(p.id);
        e.voyageStartMinute = now;
        e.voyageEndMinute = now + (2 + sim.rng.nextInt(3)) * Sim.DAY_MINUTES;
        e.voyageSeaworthiness = e.raftSeaworthiness;
        e.voyageStrain = 0;
        // The raft is gone with them — and so is the project. If it
        // comes back (drift, turn-back) the return restores it; if it
        // does not, the camp starts over from stage 0 and can build
        // another. A camp that loses its raft is not locked out of
        // ever building one again.
        e.raftStage = 0;
        e.raftQuality = 0;
        e.raftSeaworthiness = 0;
        e.raftRopeUsed = false;
        e.raftBuilderIds.clear();
        e.raftStartedMinute = -1;
        int heads = crew.size();
        e.voyageProvisionsMeals = takeMealsFromStores(sim, heads * 3);
        e.voyageProvisionsLitres = takeWaterFromStores(sim, heads * 6);
        e.launchesAttempted++;
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < crew.size(); i++) {
            if (i > 0) names.append(i == crew.size() - 1 ? " and " : ", ");
            names.append(crew.get(i).firstName);
        }
        sim.log(now, EventLog.DAILY, crew.get(0).id,
                names + " took the raft out at first light, paddling for the open sea. "
                + "The rest of the camp stood on the beach and watched until the raft was a speck, and then nothing. "
                + "They carried " + (int) e.voyageProvisionsMeals + " meals and "
                + Units.gallonsWhole(e.voyageProvisionsLitres) + " of water between them.");
        for (Person p : crew) {
            p.location = Types.Place.BEACH;
            p.activity = Types.Activity.IDLE;
            p.activityMinutesLeft = 0;
            p.mind.remember("The morning we took the raft out to sea.");
        }
        for (Person q : sim.people) {
            if (q.alive && !e.voyageCrew.contains(q.id)) {
                q.mind.hope = Mind.clamp(q.mind.hope - 5);
                q.mind.willToLive = Mind.clamp(q.mind.willToLive - 2);
            }
        }
    }

    /** Take up to `n` meals out of the camp stores (for the voyage). */
    private static double takeMealsFromStores(Sim sim, int n) {
        double taken = 0;
        for (FoodItem f : new ArrayList<>(sim.island.foodStores)) {
            if (taken >= n) break;
            if (f.kind == Types.FoodKind.SALVAGE_WATER || f.isSpoiled(sim.elapsedMinutes)) continue;
            double take = Math.min(f.meals, n - taken);
            f.meals -= take;
            taken += take;
            if (f.meals <= 0 && f.litres <= 0) sim.island.foodStores.remove(f);
        }
        return taken;
    }

    /** Take up to `litres` of stored water out of the camp stores. */
    private static double takeWaterFromStores(Sim sim, double litres) {
        double taken = 0;
        for (FoodItem f : new ArrayList<>(sim.island.foodStores)) {
            if (taken >= litres) break;
            if (f.kind != Types.FoodKind.SALVAGE_WATER || f.isSpoiled(sim.elapsedMinutes)) continue;
            double take = Math.min(f.litres, litres - taken);
            f.litres -= take;
            taken += take;
            if (f.litres <= 0 && f.meals <= 0) sim.island.foodStores.remove(f);
        }
        return taken;
    }

    /** Is this person at sea on the raft right now? */
    public static boolean isAtSea(Sim sim, int personId) {
        return sim.escape.voyageCrew.contains(personId);
    }

    /** v1.8.12 (W1, deep gap 3): is this person away from camp — at sea
     *  on the raft, or missing after a lost canoe trip? One gate every
     *  display and pairing system reads, so nobody at sea or missing is
     *  ever named as chatting, eating, working or watching in camp. */
    public static boolean isAway(Sim sim, int personId) {
        if (isAtSea(sim, personId)) return true;
        // v2.0 out-camp: living on the far side of the island is away from camp too.
        Person op = sim.getPerson(personId);
        if (op != null && Outpost.living(op)) return true;
        return Sim.V17_G7_BEYOND_ISLAND && BeyondIsland.isMissing(sim, personId);
    }

    /** One sim-minute for a person at sea: needs fall with nothing to
     *  answer them, the cold and the wet wear on them, and the sea
     *  itself can kill — thirst, hunger and exposure, plainly, with no
     *  camp to notice in time. Called from {@code Agent.tickPerson()}
     *  instead of the normal tick. */
    public static void tickAtSea(Sim sim, Person p) {
        Body b = p.body;
        long now = sim.elapsedMinutes;
        b.hunger = Body.clamp(b.hunger - 0.040, 0, 100);
        b.thirst = Body.clamp(b.thirst - 0.05, 0, 100);
        b.sleep = Body.clamp(b.sleep - 0.03, 0, 100);
        b.energy = Body.clamp(b.energy - 0.02, 0, 100);
        b.comfort = Body.clamp(b.comfort - 0.01, 0, 100);
        b.social = Body.clamp(b.social - 0.008, 0, 100);
        b.hygiene = Body.clamp(b.hygiene - 0.008, 0, 100);
        double warmthTarget = sim.isNight() ? 35 : 55;
        b.warmth = Body.clamp(b.warmth + (warmthTarget - b.warmth) * 0.004, 0, 100);
        if (b.thirst <= 0.5) {
            BodyCondition c = b.getCondition(Types.ConditionType.DEHYDRATION);
            if (c == null) {
                b.addCondition(new BodyCondition(Types.ConditionType.DEHYDRATION, null, 5, now,
                        "gone too long without water at sea"));
            } else {
                c.severity = Math.min(100, c.severity + 0.03);
            }
            if (c != null && c.severity >= 100) {
                dieAtSea(sim, p, Types.DeathCause.DEHYDRATION,
                        "died of thirst, adrift on the raft, days from land");
                return;
            }
        }
        if (b.hunger <= 0.5) {
            BodyCondition c = b.getCondition(Types.ConditionType.STARVATION);
            if (c == null) {
                b.addCondition(new BodyCondition(Types.ConditionType.STARVATION, null, 5, now,
                        "gone too long without food at sea"));
            } else {
                c.severity = Math.min(100, c.severity + 0.02);
            }
            if (c != null && c.severity >= 100) {
                dieAtSea(sim, p, Types.DeathCause.STARVATION,
                        "died of hunger, adrift on the raft, days from land");
                return;
            }
        }
        if (b.warmth < 15) {
            BodyCondition c = b.getCondition(Types.ConditionType.HYPOTHERMIA);
            if (c == null) {
                b.addCondition(new BodyCondition(Types.ConditionType.HYPOTHERMIA, null, 10, now,
                        "cold and wet on the open sea"));
            } else {
                c.severity = Math.min(100, c.severity + 0.02);
            }
            if (c != null && c.severity >= 100) {
                dieAtSea(sim, p, Types.DeathCause.EXPOSURE,
                        "died of cold and exposure on the open sea");
            }
        }
    }

    /** A death at sea: counted, and if the whole crew is gone the
     *  voyage ends — the raft never comes back. A voyage that ends
     *  this way counts as a launch lost, not as a launch that never
     *  resolved: the sea took them, and the record says so. */
    private static void dieAtSea(Sim sim, Person p, Types.DeathCause cause, String note) {
        Escape e = sim.escape;
        e.seaDeaths++;
        sim.die(p, cause, note);
        boolean anyoneLeft = false;
        for (int id : e.voyageCrew) {
            Person q = sim.getPerson(id);
            if (q != null && q.alive) { anyoneLeft = true; break; }
        }
        if (!anyoneLeft) {
            e.voyageCrew.clear();
            e.launchesLost++;
            sim.log(sim.elapsedMinutes, EventLog.DAILY, -1,
                    "The raft never came back. The sea kept what it took.");
        }
    }

    /** Once a day at noon, the crew eats and drinks from what they
     *  carried aboard — a meal and a litre each, while either lasts. */
    private static void feedVoyage(Sim sim) {
        Escape e = sim.escape;
        for (int id : new ArrayList<>(e.voyageCrew)) {
            Person p = sim.getPerson(id);
            if (p == null || !p.alive) continue;
            if (e.voyageProvisionsMeals >= 1) {
                e.voyageProvisionsMeals -= 1;
                p.body.hunger = Body.clamp(p.body.hunger + 35, 0, 100);
            }
            if (e.voyageProvisionsLitres >= 1) {
                e.voyageProvisionsLitres -= 1;
                p.body.thirst = Body.clamp(p.body.thirst + 40, 0, 100);
            }
        }
    }

    /** Once a day at sea: a weak raft strains in rough weather, and a
     *  rough sea can wash someone overboard. The strongest swimmer is
     *  not the one the sea takes — it takes the weakest. */
    private static void voyageDaily(Sim sim) {
        Escape e = sim.escape;
        if (e.voyageCrew.isEmpty()) return;
        long now = sim.elapsedMinutes;
        if (e.voyageSeaworthiness < 50 && sim.rng.chance(0.10)) {
            e.voyageStrain = Body.clamp(e.voyageStrain + sim.rng.range(8, 20), 0, 60);
            if (e.voyageStrain > 30 && sim.rng.chance(0.5)) {
                sim.log(now, EventLog.WEATHER, -1,
                        "Out at sea, the raft is straining — the lashings creak with every wave, and water is coming in between the logs.");
            }
        }
        if (Ocean.isRough(sim) && sim.rng.chance(0.08)) {
            Person weakest = null;
            double worstSwim = Double.MAX_VALUE;
            for (int id : e.voyageCrew) {
                Person p = sim.getPerson(id);
                if (p == null || !p.alive) continue;
                double s = p.skill(Types.Skill.SWIMMING);
                if (s < worstSwim) { worstSwim = s; weakest = p; }
            }
            if (weakest == null) return;
            if (worstSwim >= 35 || sim.rng.chance(0.5)) {
                sim.log(now, EventLog.WEATHER, weakest.id,
                        "A wave broke over the raft and nearly took " + weakest.firstName
                        + " overboard. They are still holding on — barely.");
            } else {
                dieAtSea(sim, weakest, Types.DeathCause.DROWNING,
                        "was washed overboard in rough seas and did not come back");
            }
        }
    }

    /** The voyage ends. Five honest outcomes, rolled against the raft
     *  that actually sailed (seaworthiness less the strain it took) —
     *  never a rescue, never a guaranteed anything. Public so the probe
     *  can resolve staged voyages and count the outcomes. */
    public static void resolveVoyage(Sim sim) {
        Escape e = sim.escape;
        if (e.voyageCrew.isEmpty()) return;
        long now = sim.elapsedMinutes;
        List<Person> crew = new ArrayList<>();
        for (int id : e.voyageCrew) {
            Person p = sim.getPerson(id);
            if (p != null && p.alive) crew.add(p);
        }
        double eff = Body.clamp(e.voyageSeaworthiness - e.voyageStrain, 5, 95);
        double wDepart = 0.08 + eff * 0.004;
        double wLost = 0.34 - eff * 0.0025;
        double wBreak = 0.22 - eff * 0.001;
        double wTurn = 0.12;
        double wDrift = Math.max(0.05, 1.0 - wDepart - wLost - wBreak - wTurn);
        double total = wDepart + wLost + wBreak + wTurn + wDrift;
        double roll = sim.rng.nextDouble() * total;
        String outcome;
        if (roll < wDepart) outcome = "departed";
        else if (roll < wDepart + wLost) outcome = "lost";
        else if (roll < wDepart + wLost + wBreak) outcome = "break";
        else if (roll < wDepart + wLost + wBreak + wTurn) outcome = "turnback";
        else outcome = "drift";
        e.voyageCrew.clear();
        if (crew.isEmpty()) return; // nobody left to resolve for
        switch (outcome) {
            case "departed": {
                e.launchesDeparted++;
                StringBuilder names = new StringBuilder();
                for (int i = 0; i < crew.size(); i++) {
                    if (i > 0) names.append(i == crew.size() - 1 ? " and " : ", ");
                    names.append(crew.get(i).firstName);
                }
                sim.log(now, EventLog.DAILY, crew.get(0).id,
                        names + " sailed out of sight. The last anyone saw of the raft was a speck on the horizon, "
                        + "heading for open water. Nobody on the island knows if they made it. Nobody ever will.");
                for (Person p : crew) {
                    sim.depart(p, "sailed out of sight on the raft, and was never heard from again");
                }
                break;
            }
            case "lost": {
                e.launchesLost++;
                for (Person p : crew) {
                    e.seaDeaths++;
                    boolean drowned = sim.rng.chance(0.6);
                    sim.die(p, drowned ? Types.DeathCause.DROWNING : Types.DeathCause.EXPOSURE,
                            drowned ? "was lost at sea — the raft never came back"
                                    : "was lost at sea, worn down by cold and thirst on the open water");
                }
                sim.log(now, EventLog.DAILY, -1,
                        "The raft never came back. Days passed, then weeks, and the sea gave nothing up.");
                break;
            }
            case "break": {
                e.launchesReturned++;
                for (Person p : crew) returnFromSea(sim, p, eff, true);
                sim.log(now, EventLog.DAILY, crew.get(0).id,
                        "The raft broke up not far from shore. The crew swam for the beach and made it — "
                        + "soaked, cut, and lucky to be alive. There is nothing left of the raft but driftwood.");
                break;
            }
            case "drift": {
                e.launchesReturned++;
                for (Person p : crew) returnFromSea(sim, p, eff, false);
                if (eff >= 10) {
                    Structure back = new Structure(Types.StructureType.RAFT, Types.Place.BEACH, now,
                            "a raft of lashed logs, back from the sea, worse for it");
                    back.condition = eff;
                    sim.island.structures.add(back);
                    // The raft is back, so the project is back too — it
                    // can launch again, worse for the wear.
                    e.raftStage = RAFT_STAGES;
                    e.raftSeaworthiness = eff;
                    e.raftQuality = eff;
                }
                sim.log(now, EventLog.DAILY, crew.get(0).id,
                        "The current carried the raft back to the beach. The crew came ashore exhausted and "
                        + "empty-handed, and the raft came back with them — battered, but still a raft.");
                break;
            }
            default: { // turnback
                e.launchesReturned++;
                for (Person p : crew) returnFromSea(sim, p, eff, false);
                if (eff >= 10) {
                    Structure back = new Structure(Types.StructureType.RAFT, Types.Place.BEACH, now,
                            "a raft of lashed logs, back from the sea, worse for it");
                    back.condition = eff;
                    sim.island.structures.add(back);
                    // The raft is back, so the project is back too.
                    e.raftStage = RAFT_STAGES;
                    e.raftSeaworthiness = eff;
                    e.raftQuality = eff;
                }
                sim.log(now, EventLog.DAILY, crew.get(0).id,
                        "They turned the raft around on the second day. The sea was too big, the raft too small, "
                        + "and the island — for all its hunger — was still home. They came back to the beach, ashamed and alive.");
                break;
            }
        }
    }

    /** A crew member comes back ashore: location, state, and the cost
     *  of the attempt — hope down, and for a breakup, injuries. */
    private static void returnFromSea(Sim sim, Person p, double eff, boolean brokenUp) {
        long now = sim.elapsedMinutes;
        p.location = Types.Place.BEACH;
        p.activity = Types.Activity.IDLE;
        p.activityMinutesLeft = 0;
        // v1.8.12 (W1, deep gap 4): four days at sea drain energy to 0,
        // and a person who comes ashore exhausted was sent straight to
        // SLEEP before water. Coming ashore restores enough energy to
        // stand and drink first — the thirst chain in decide() does the
        // rest. Energy only; thirst stays as it is, to be drunk away.
        p.body.energy = Body.clamp(Math.max(p.body.energy, 30), 0, 100);
        p.mind.hope = Mind.clamp(p.mind.hope - (brokenUp ? 8 : 5));
        p.mind.morale = Mind.clamp(p.mind.morale - 4);
        p.mind.remember("The day we took the raft out and came back.");
        if (brokenUp) {
            if (sim.rng.chance(0.15)) {
                BodyPart shin = sim.rng.chance(0.5) ? BodyPart.SHIN_LEFT : BodyPart.SHIN_RIGHT;
                p.body.damagePart(shin, 25);
                p.body.addCondition(new BodyCondition(Types.ConditionType.FRACTURE, shin, 40, now,
                        "shin broken when the raft broke up"));
                sim.log(now, EventLog.HEALTH, p.id, InjuryEvents.wreckFractureLine(sim, p, shin));
            } else if (sim.rng.chance(0.5)) {
                BodyPart hand = sim.rng.chance(0.5) ? BodyPart.HAND_LEFT : BodyPart.HAND_RIGHT;
                p.body.damagePart(hand, 10);
                p.body.addCondition(new BodyCondition(Types.ConditionType.BRUISE, hand, 30, now,
                        "bruised in the wreck of the raft"));
            }
        }
    }

    // ------------------------------------------------------- front-page lines

    /** The raft, in plain words, for the camp page. */
    public static String raftSummary(Sim sim) {
        Escape e = sim.escape;
        if (!e.voyageCrew.isEmpty()) {
            return "The raft is out at sea with " + e.voyageCrew.size() + " aboard.";
        }
        if (e.raftStage >= RAFT_STAGES) {
            Structure raft = raftStructure(sim);
            if (raft == null) return "The raft is gone.";
            return "A raft waits on the beach, seaworthy enough to risk (" + (int) e.raftSeaworthiness + "%).";
        }
        if (e.raftStage > 0) {
            String progress = e.raftStageProgress > 0
                    ? " (" + e.raftStageProgress + " of " + RAFT_SESSIONS_PER_STAGE + " sessions done on this stage)"
                    : "";
            return "A raft is taking shape on the beach — stage " + e.raftStage + " of " + RAFT_STAGES + progress + ".";
        }
        return "No raft yet.";
    }

    /** The signal fire, in plain words, for the front page. */
    public static String signalSummary(Sim sim) {
        Escape e = sim.escape;
        if (!e.signalBuilt) return "No signal fire.";
        if (e.signalFireLit) return "A signal fire burns on the " + (signalPlace(sim) == Types.Place.HILLTOP ? "hilltop" : "beach") + ", its smoke visible for miles.";
        return "The signal fire has gone out.";
    }

    /** The SOS, in plain words, for the front page. */
    public static String sosSummary(Sim sim) {
        Escape e = sim.escape;
        if (!e.sosBuilt) return "No SOS in the sand.";
        return "SOS is spelled out in the sand (" + (int) e.sosCondition + "% clear).";
    }

    /** Escape in one line, for the front page. */
    public static String escapeSummary(Sim sim) {
        return raftSummary(sim) + " " + signalSummary(sim) + " " + sosSummary(sim);
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("raftStage", raftStage);
        m.put("raftStageProgress", raftStageProgress);
        m.put("raftQuality", raftQuality);
        m.put("raftStartedMinute", raftStartedMinute);
        List<Object> builders = new ArrayList<>();
        for (int id : raftBuilderIds) builders.add(id);
        m.put("raftBuilderIds", builders);
        m.put("raftRopeUsed", raftRopeUsed);
        m.put("raftSeaworthiness", raftSeaworthiness);
        m.put("raftsStarted", raftsStarted);
        m.put("raftsCompleted", raftsCompleted);
        m.put("raftJoins", raftJoins);
        m.put("signalBuilt", signalBuilt);
        m.put("signalFireLit", signalFireLit);
        m.put("signalFuel", signalFuel);
        m.put("lastSignalLogMinute", lastSignalLogMinute);
        m.put("sosBuilt", sosBuilt);
        m.put("sosCondition", sosCondition);
        m.put("lastSosLogMinute", lastSosLogMinute);
        m.put("shipsPassed", shipsPassed);
        m.put("shipsSeen", shipsSeen);
        m.put("lastVesselMinute", lastVesselMinute);
        m.put("sightingPending", sightingPending);
        m.put("sightingMinute", sightingMinute);
        m.put("sightingWatcherId", sightingWatcherId);
        m.put("lastSightingHopeBefore", lastSightingHopeBefore);
        m.put("lastSightingHopeAfter", lastSightingHopeAfter);
        m.put("lastSightingDelta", lastSightingDelta);
        m.put("lastSightingMinute", lastSightingMinute);
        List<Object> crew = new ArrayList<>();
        for (int id : voyageCrew) crew.add(id);
        m.put("voyageCrew", crew);
        m.put("voyageStartMinute", voyageStartMinute);
        m.put("voyageEndMinute", voyageEndMinute);
        m.put("voyageSeaworthiness", voyageSeaworthiness);
        m.put("voyageStrain", voyageStrain);
        m.put("voyageProvisionsMeals", voyageProvisionsMeals);
        m.put("voyageProvisionsLitres", voyageProvisionsLitres);
        m.put("launchesAttempted", launchesAttempted);
        m.put("launchesDeparted", launchesDeparted);
        m.put("launchesLost", launchesLost);
        m.put("launchesReturned", launchesReturned);
        m.put("seaDeaths", seaDeaths);
        m.put("lastEscapeArgumentMinute", lastEscapeArgumentMinute);
        m.put("lastEscapeTalkMinute", lastEscapeTalkMinute);
        m.put("lastWatchMinute", lastWatchMinute);
        List<Object> pending = new ArrayList<>();
        for (Map<String, Object> s : pendingRaftSummaries) pending.add(new HashMap<>(s));
        m.put("pendingRaftSummaries", pending);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        raftStage = Json.integer(m, "raftStage", 0);
        raftStageProgress = Json.integer(m, "raftStageProgress", 0);
        raftQuality = Json.num(m, "raftQuality", 0);
        raftStartedMinute = Json.lng(m, "raftStartedMinute", -1);
        raftBuilderIds.clear();
        for (Object o : Json.list(m, "raftBuilderIds")) {
            if (o instanceof Number) raftBuilderIds.add(((Number) o).intValue());
        }
        raftRopeUsed = Json.bool(m, "raftRopeUsed", false);
        raftSeaworthiness = Json.num(m, "raftSeaworthiness", 0);
        raftsStarted = Json.integer(m, "raftsStarted", 0);
        raftsCompleted = Json.integer(m, "raftsCompleted", 0);
        raftJoins = Json.integer(m, "raftJoins", 0);
        signalBuilt = Json.bool(m, "signalBuilt", false);
        signalFireLit = Json.bool(m, "signalFireLit", false);
        signalFuel = Json.num(m, "signalFuel", 0);
        lastSignalLogMinute = Json.lng(m, "lastSignalLogMinute", -100000);
        sosBuilt = Json.bool(m, "sosBuilt", false);
        sosCondition = Json.num(m, "sosCondition", 0);
        lastSosLogMinute = Json.lng(m, "lastSosLogMinute", -100000);
        shipsPassed = Json.integer(m, "shipsPassed", 0);
        shipsSeen = Json.integer(m, "shipsSeen", 0);
        lastVesselMinute = Json.lng(m, "lastVesselMinute", -100000);
        sightingPending = Json.bool(m, "sightingPending", false);
        sightingMinute = Json.lng(m, "sightingMinute", -100000);
        sightingWatcherId = Json.integer(m, "sightingWatcherId", -1);
        lastSightingHopeBefore = Json.num(m, "lastSightingHopeBefore", 0);
        lastSightingHopeAfter = Json.num(m, "lastSightingHopeAfter", 0);
        lastSightingDelta = Json.num(m, "lastSightingDelta", 0);
        lastSightingMinute = Json.lng(m, "lastSightingMinute", -100000);
        voyageCrew.clear();
        for (Object o : Json.list(m, "voyageCrew")) {
            if (o instanceof Number) voyageCrew.add(((Number) o).intValue());
        }
        voyageStartMinute = Json.lng(m, "voyageStartMinute", -1);
        voyageEndMinute = Json.lng(m, "voyageEndMinute", -1);
        voyageSeaworthiness = Json.num(m, "voyageSeaworthiness", 0);
        voyageStrain = Json.num(m, "voyageStrain", 0);
        voyageProvisionsMeals = Json.num(m, "voyageProvisionsMeals", 0);
        voyageProvisionsLitres = Json.num(m, "voyageProvisionsLitres", 0);
        launchesAttempted = Json.integer(m, "launchesAttempted", 0);
        launchesDeparted = Json.integer(m, "launchesDeparted", 0);
        launchesLost = Json.integer(m, "launchesLost", 0);
        launchesReturned = Json.integer(m, "launchesReturned", 0);
        seaDeaths = Json.integer(m, "seaDeaths", 0);
        lastEscapeArgumentMinute = Json.lng(m, "lastEscapeArgumentMinute", -100000);
        lastEscapeTalkMinute = Json.lng(m, "lastEscapeTalkMinute", -100000);
        lastWatchMinute = Json.lng(m, "lastWatchMinute", -100000);
        pendingRaftSummaries.clear();
        for (Object o : Json.list(m, "pendingRaftSummaries")) {
            if (o instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> s = (Map<String, Object>) o;
                pendingRaftSummaries.add(new HashMap<>(s));
            }
        }
    }
}

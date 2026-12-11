package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * v1.8 group 6 — Play, humor, beautiful moments.
 *
 * <p>What people do when the day went well or there is idle time: they
 * invent games with names and rules, race, wrestle, swim, toss shells,
 * gamble a few shells on the outcome, tell jokes, play pranks on each
 * other, and — the part that matters most — children play the games
 * their parents' generation invented. And once a day, at most, someone
 * stops and notices something beautiful: a bird, the morning light, the
 * sea gone glass-calm. A quiet MOMENT line, the sim's own attention.
 *
 * <ul>
 *   <li>Invented games: a named game with rules (a shell-toss game, a
 *       race course, driftwood tag...), an inventor, and a play count.
 *       New games are rare (~1-2 a month); old games get played again.</li>
 *   <li>Contests: races, wrestling, swimming contests, shell toss. The
 *       winner is decided by skill and condition, not pure dice — a
 *       strong swimmer wins the swim, a strong back wins the wrestle —
 *       with only a small luck term on top.</li>
 *   <li>Shell gambling: shells as stakes, kept in this class's own
 *       small stake record (it must work even though G1 Civilization
 *       ships separately — nothing here reads G1 state). Two players
 *       stake a shell each on a shell toss; the winner takes both.</li>
 *   <li>Jokes and pranks: a prank is a real social event with a target
 *       and a reaction — the target laughs (a little affinity gained,
 *       a kindness remembered) or is annoyed (a little affinity lost,
 *       an argument noted in the relationship store). Both remember it.</li>
 *   <li>Children's games passed down: a game invented by one generation
 *       is played by the next. An island-born child playing a founder's
 *       game is recorded here (game name + inventor + who plays it now)
 *       — the passing-down lives in this class's state, read from
 *       Generations' facts (motherId) but never written there.</li>
 *   <li>Beauty: at most one moment a day across the whole camp, always
 *       in the morning (the tick runs at 09:00), always attributed to
 *       someone awake, always a quiet MOMENT line.</li>
 *   <li>Nothing here makes the sim easier in any way that matters: a
 *       win lifts morale by 1, a laughed-at prank by 1, a beauty moment
 *       by 1 — the same small lifts everything else pays for with time.
 *       All chance rolls flow through {@code sim.playRng}, never
 *       {@code sim.rng}. All text goes through {@link Phrasing} variant
 *       pools and {@link Sim#log}, so the uniqueness guard applies.
 *       State lives on {@link Sim#play} and persists in JSON with
 *       tolerant defaults — a v1.7.6 save loads with no games, no
 *       contests and no pranks yet.</li>
 * </ul>
 *
 * <p>Called once a day from {@link Sim#daytimeDaily()} at 09:00 (hook
 * line marked {@code // v1.8}).
 */
public final class Play {

    // ------------------------------------------------------------ game types

    /** A foot race along the beach. */
    public static final String RACE = "race";
    /** A wrestling bout on the sand. */
    public static final String WRESTLING = "wrestling";
    /** A swimming contest in the shallows. */
    public static final String SWIM = "swim";
    /** A shell-toss game: shells thrown at a mark in the sand. */
    public static final String SHELL_TOSS = "shell-toss";

    /** One invented game: its name, its rules, who invented it, when. */
    public static final class Game {
        public String name;
        public String rules;
        public int inventorId;
        public long inventedMinute;
        public int timesPlayed;

        public Game(String name, String rules, int inventorId, long inventedMinute) {
            this.name = name;
            this.rules = rules;
            this.inventorId = inventorId;
            this.inventedMinute = inventedMinute;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("name", name);
            m.put("rules", rules);
            m.put("inventor", inventorId);
            m.put("minute", inventedMinute);
            m.put("played", timesPlayed);
            return m;
        }

        public static Game fromJson(Map<String, Object> m) {
            Game g = new Game(Json.str(m, "name", ""), Json.str(m, "rules", ""),
                    Json.integer(m, "inventor", -1), Json.lng(m, "minute", 0));
            g.timesPlayed = Json.integer(m, "played", 0);
            return g;
        }
    }

    /** One contest: its kind, who took part, who won, when. */
    public static final class Contest {
        public String type;
        public int winnerId;
        public List<Integer> playerIds = new ArrayList<>();
        public long minute;

        public Contest(String type, int winnerId, List<Integer> playerIds, long minute) {
            this.type = type;
            this.winnerId = winnerId;
            this.playerIds.addAll(playerIds);
            this.minute = minute;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("type", type);
            m.put("winner", winnerId);
            List<Object> ps = new ArrayList<>();
            for (Integer id : playerIds) ps.add(id);
            m.put("players", ps);
            m.put("minute", minute);
            return m;
        }

        public static Contest fromJson(Map<String, Object> m) {
            List<Integer> ps = new ArrayList<>();
            for (Object o : Json.list(m, "players")) {
                if (o instanceof Number) ps.add(((Number) o).intValue());
            }
            return new Contest(Json.str(m, "type", RACE), Json.integer(m, "winner", -1), ps,
                    Json.lng(m, "minute", 0));
        }
    }

    /** One prank: who played it, on whom, and how the target took it. */
    public static final class Prank {
        public int pranksterId;
        public int targetId;
        /** "laughed" or "annoyed". */
        public String reaction;
        public long minute;

        public Prank(int pranksterId, int targetId, String reaction, long minute) {
            this.pranksterId = pranksterId;
            this.targetId = targetId;
            this.reaction = reaction;
            this.minute = minute;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("prankster", pranksterId);
            m.put("target", targetId);
            m.put("reaction", reaction);
            m.put("minute", minute);
            return m;
        }

        public static Prank fromJson(Map<String, Object> m) {
            return new Prank(Json.integer(m, "prankster", -1), Json.integer(m, "target", -1),
                    Json.str(m, "reaction", "laughed"), Json.lng(m, "minute", 0));
        }
    }

    // ------------------------------------------------------------ tuning
    // Live targets (DESIGN.md G6 probe): play events >= 1/person/week on
    // average and beauty moments >= 1/day across the camp, 3 seeds x 365d.
    // With ~7 alive that is ~1 play event a day camp-wide. The daily
    // chances below sum to ~1.4 events a day without children, more with
    // them (measured 0.98/person/week at 1.2/day — the bar needs the
    // margin, so the chances sit a little above one a day); beauty fires
    // every day there is someone awake to notice anything (capped at one
    // a day by lastBeautyDay).
    /** Chance a new game is invented, per day. */
    static final double INVENT_CHANCE = 0.02;
    /** Chance of a contest, per day. */
    static final double CONTEST_CHANCE = 0.45;
    /** Chance of a prank, per day. */
    static final double PRANK_CHANCE = 0.35;
    /** Chance someone tells a joke, per day. */
    static final double JOKE_CHANCE = 0.45;
    /** Chance of a shell-gambling toss, per day. */
    static final double GAMBLE_CHANCE = 0.15;
    /** Chance children play a game, per day, when a child can play. */
    static final double KIDS_GAME_CHANCE = 0.50;
    /** How much a bad camp mood (average morale under 30) damps play. */
    static final double LOW_MORALE_FACTOR = 0.5;
    /** Shells a person starts with the first time they gamble. */
    static final int STARTING_SHELLS = 3;
    /** Cap on stored contest/prank records (counters keep the totals). */
    static final int RECORD_CAP = 100;
    /** Cap on invented games kept. */
    static final int GAME_CAP = 20;

    /** Games invented, oldest first. */
    public final List<Game> games = new ArrayList<>();
    /** Contests held, oldest first (capped). */
    public final List<Contest> contests = new ArrayList<>();
    /** Pranks played, oldest first (capped). */
    public final List<Prank> pranks = new ArrayList<>();
    /** Shells held per person id — this class's own stake record. */
    public final Map<Integer, Integer> shellStakes = new HashMap<>();
    /** "game name|child id" pairs already counted as passed down. */
    public final Set<String> passedDownPairs = new HashSet<>();
    /** Day number (0-based) of the last beauty moment, or -1. */
    public int lastBeautyDay = -1;

    // ------------------------------------------------------------ counters (diagnostic, persisted)
    public int gamesInvented;
    public int contestsHeld;
    public int pranksPlayed;
    public int beautyMoments;
    public int gamesPassedDown;
    public int jokesTold;
    public int kidsGamesPlayed;
    public int gamblesHeld;

    /** All play events this run: games + contests + pranks + jokes + kids' games + gambles. */
    public int playEvents() {
        return gamesInvented + contestsHeld + pranksPlayed + jokesTold + kidsGamesPlayed + gamblesHeld;
    }

    /** True when this person can play right now: alive, awake, past
     *  babyhood — and with no vital need unmet. v1.8.2 survival
     *  instincts (Pedro): a thirsty or hungry person is never offered
     *  a game. The bar matches Agent's needs-first chain (thirst under
     *  50 drinks, hunger under 55 eats), so nobody is pulled into play
     *  while survival is pending. */
    static boolean playable(Person p) {
        return p != null && p.alive && !p.departed && !Outpost.living(p) && p.activity != Types.Activity.SLEEP && p.ageYears >= 1
                && p.body.thirst >= 50 && p.body.hunger >= 55;
    }

    /** True when this person is island-born (second generation or later). */
    static boolean islandBorn(Person p) {
        return p != null && p.motherId >= 0;
    }

    /** True when this game was invented by a founder (one of the first ten). */
    static boolean founderGame(Game g) {
        return g != null && g.inventorId >= 0 && g.inventorId < 10;
    }

    // ------------------------------------------------------------ daily tick

    /** Once a day at 09:00 (daytime content). */
    public void tickDaily(Sim sim) {
        if (sim.aliveCount() < 3) return;
        double moraleFactor = averageMorale(sim) < 30 ? LOW_MORALE_FACTOR : 1.0;
        // v2.0: nobody plays pranks on an empty stomach, or in the first
        // shocked week after the wreck.
        if (Realism.campInNeed(sim)) moraleFactor *= 0.1;
        if (sim.dayNumber() < 7) moraleFactor = 0;
        // v2.0: one bit of fun a day, not a race, a joke and a shell toss in the same minute.
        // (All five coins are still tossed, so the random stream is unchanged.)
        boolean invent = sim.playRng.chance(INVENT_CHANCE * moraleFactor);
        boolean contest = sim.playRng.chance(CONTEST_CHANCE * moraleFactor);
        boolean prank = sim.playRng.chance(PRANK_CHANCE * moraleFactor);
        boolean joke = sim.playRng.chance(JOKE_CHANCE * moraleFactor);
        boolean gamble = sim.playRng.chance(GAMBLE_CHANCE * moraleFactor);
        if (invent) maybeInventGame(sim);
        else if (contest) maybeContest(sim);
        else if (prank) maybePrank(sim);
        else if (joke) maybeJoke(sim);
        else if (gamble) maybeGamble(sim);
        if (hasPlayableChild(sim) && sim.playRng.chance(KIDS_GAME_CHANCE * moraleFactor)) {
            maybeKidsGame(sim);
        }
        maybeBeauty(sim);
    }

    /** Hourly: play is a daily thing — nothing happens by the hour. */
    public void tickHourly(Sim sim) {
    }

    private static double averageMorale(Sim sim) {
        double total = 0;
        int n = 0;
        for (Person p : sim.people) {
            if (p.alive && p.ageYears > 0) { total += p.mind.morale; n++; }
        }
        return n == 0 ? 50 : total / n;
    }

    /** Awake, playable people, in camp order. */
    private static List<Person> playablePeople(Sim sim) {
        List<Person> out = new ArrayList<>();
        for (Person p : sim.people) if (playable(p)) out.add(p);
        return out;
    }

    /** A random playable person, or null. */
    private static Person randomPlayable(Sim sim) {
        List<Person> pool = playablePeople(sim);
        if (pool.isEmpty()) return null;
        return pool.get(sim.playRng.nextInt(pool.size()));
    }

    /** A random playable person who is not {@code exclude}, or null. */
    private static Person randomPlayableOther(Sim sim, Person exclude) {
        List<Person> pool = new ArrayList<>();
        for (Person p : playablePeople(sim)) {
            if (exclude == null || p.id != exclude.id) pool.add(p);
        }
        if (pool.isEmpty()) return null;
        return pool.get(sim.playRng.nextInt(pool.size()));
    }

    private static boolean hasPlayableChild(Sim sim) {
        for (Person p : sim.people) {
            if (playable(p) && p.ageYears >= 1 && p.ageYears < 18) return true;
        }
        return false;
    }

    // ------------------------------------------------------------ invented games

    private static final String[] GAME_NAMES = {
            "Shell Toss", "Pebble Race", "Driftwood Tag", "Crab Count",
            "Palm-Frond Race", "Stone Skip", "Hide-and-Seek", "Sand Draw",
            "Tide Race", "Leaf Boat Race", "Coconut Roll", "Shadow Tag",
            "Shell Sort", "Stick Fence", "Wave Jump", "Star Count",
            "Sand Castle Siege", "Fish Tale", "Palm Ball", "Echo Call"
    };

    private static final String[] GAME_RULES = {
            "toss shells at a mark in the sand — closest shell wins",
            "race pebbles down the stream — first pebble to the sea wins",
            "one person is it, and the driftwood pile is home",
            "count the crabs on the rocks before the tide comes in — most wins",
            "race palm fronds down the beach, wind at your back",
            "skip flat stones across the shallows — most skips wins",
            "hide somewhere on the beach and stay quiet till you are found",
            "draw a picture in the sand before the tide washes it away",
            "race the incoming tide to the high-water mark and back",
            "float leaf boats in the stream — first to the bend wins",
            "roll a coconut down the hill without it splitting",
            "tag the next shadow before the sun moves it",
            "sort shells by colour and size — neatest pile wins",
            "build a fence of sticks that stands till sunset",
            "jump the waves without getting your feet wet",
            "count the first stars as they come out — most before dark wins",
            "build a sand castle and defend it from the tide",
            "tell a fish story taller than the last one — best tale wins",
            "kick a palm nut to the driftwood pile in the fewest kicks",
            "shout across the cove and count the echoes"
    };

    private void maybeInventGame(Sim sim) {
        if (games.size() >= GAME_CAP) return;
        Person inventor = randomPlayable(sim);
        if (inventor == null) return;
        // v1.7.3 sleep coherence: chance roll above stays in draw order;
        // the inventor is picked from playable (awake) people only.
        String name = unusedGameName(sim, inventor);
        String rules = GAME_RULES[sim.playRng.nextInt(GAME_RULES.length)];
        inventGame(sim, inventor, name, rules);
    }

    /** A game name nobody has invented yet; falls back to the inventor's own name. */
    private String unusedGameName(Sim sim, Person inventor) {
        List<String> free = new ArrayList<>();
        for (String n : GAME_NAMES) {
            boolean used = false;
            for (Game g : games) if (g.name.equals(n)) { used = true; break; }
            if (!used) free.add(n);
        }
        if (!free.isEmpty()) return free.get(sim.playRng.nextInt(free.size()));
        return inventor.firstName + "'s Game";
    }

    /** Staged entry (also used by the probe): invent a named game with rules. */
    public Game inventGame(Sim sim, Person inventor, String name, String rules) {
        if (inventor == null || name == null) return null;
        Game g = new Game(name, rules, inventor.id, sim.elapsedMinutes);
        games.add(g);
        gamesInvented++;
        inventor.mind.rememberEvent("I invented a game: " + name + ". " + rules + ".",
                Memory.JOY, 35, sim.elapsedMinutes);
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, inventor.id, Phrasing.pick(sim,
                inventor.firstName + " invented a game: " + name + " — " + rules + ".",
                inventor.firstName + " made up a game on the spot and called it " + name + ". The rules: " + rules + ".",
                "There is a new game on the island. " + inventor.firstName + " invented it — " + name + " — " + rules + ".",
                inventor.firstName + " taught everyone " + name + " today. " + rules.substring(0, 1).toUpperCase(Locale.US) + rules.substring(1) + "."));
        return g;
    }

    // ------------------------------------------------------------ contests

    private void maybeContest(Sim sim) {
        String[] types = {RACE, WRESTLING, SWIM, SHELL_TOSS};
        holdContest(sim, types[sim.playRng.nextInt(types.length)]);
    }

    /**
     * Staged entry (also used by the probe): hold a contest of this type
     * among the playable people. The winner is decided by skill and
     * condition, not pure dice. Returns the contest, or null when fewer
     * than two people can play.
     */
    public Contest holdContest(Sim sim, String type) {
        if (type == null) type = RACE;
        List<Person> pool = playablePeople(sim);
        if (pool.size() < 2) return null;
        // v1.7.3 sleep coherence: the pool is playable (awake) people
        // only, so every named contestant is actually up.
        int n = 2 + sim.playRng.nextInt(Math.min(3, pool.size() - 1));
        List<Person> shuffled = new ArrayList<>(pool);
        for (int i = shuffled.size() - 1; i > 0; i--) {
            int j = sim.playRng.nextInt(i + 1);
            Person t = shuffled.get(i); shuffled.set(i, shuffled.get(j)); shuffled.set(j, t);
        }
        List<Person> players = new ArrayList<>();
        for (int i = 0; i < n; i++) players.add(shuffled.get(i));
        return holdContest(sim, type, players);
    }

    /**
     * Staged entry with explicit players (also used by the probe): hold a
     * contest of this type among exactly these people. Same skill-based
     * scoring as {@link #holdContest(Sim, String)}. Returns the contest,
     * or null when fewer than two of the named people can play.
     */
    public Contest holdContest(Sim sim, String type, List<Person> named) {
        if (type == null) type = RACE;
        List<Person> players = new ArrayList<>();
        if (named != null) {
            for (Person p : named) if (playable(p)) players.add(p);
        }
        if (players.size() < 2) return null;
        Person winner = players.get(0);
        double best = contestScore(sim, winner, type);
        for (int i = 1; i < players.size(); i++) {
            double s = contestScore(sim, players.get(i), type);
            if (s > best) { best = s; winner = players.get(i); }
        }
        List<Integer> ids = new ArrayList<>();
        for (Person p : players) ids.add(p.id);
        Contest c = new Contest(type, winner.id, ids, sim.elapsedMinutes);
        contests.add(c);
        if (contests.size() > RECORD_CAP) contests.remove(0);
        contestsHeld++;
        winner.mind.morale = Mind.clamp(winner.mind.morale + 1);
        winner.mind.rememberEvent("I won the " + contestName(type) + ".",
                Memory.JOY, 30, sim.elapsedMinutes);
        if (SHELL_TOSS.equals(type)) {
            for (Game g : games) {
                if ("Shell Toss".equals(g.name)) { g.timesPlayed++; break; }
            }
        }
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, winner.id, contestLine(sim, type, players, winner));
        return c;
    }

    /** Plain words for a contest type. */
    static String contestName(String type) {
        if (WRESTLING.equals(type)) return "wrestling";
        if (SWIM.equals(type)) return "swimming race";
        if (SHELL_TOSS.equals(type)) return "shell toss";
        return "foot race";
    }

    /**
     * Contest score: skill and condition first, a small luck term on
     * top (0-8). A swimmer with skill 50 beats a non-swimmer by ~100,
     * so skill decides; two even people are decided by the luck term.
     */
    private double contestScore(Sim sim, Person p, String type) {
        double luck = sim.playRng.nextDouble() * 8;
        if (SWIM.equals(type)) {
            return p.skill(Types.Skill.SWIMMING) * 2 + p.body.overallHealth() / 10 + luck;
        }
        if (WRESTLING.equals(type)) {
            double ageBonus = (p.ageYears >= 20 && p.ageYears <= 45) ? 10 : 0;
            return p.body.overallHealth() / 5 + ageBonus + luck;
        }
        if (SHELL_TOSS.equals(type)) {
            return p.skill(Types.Skill.TOOL_MAKING) * 1.5
                    + p.skill(Types.Skill.KNOT_TYING) + luck;
        }
        // RACE: the young and the rested are quickest.
        double ageBonus = (p.ageYears >= 15 && p.ageYears <= 40) ? 15 : 0;
        return 20 + ageBonus + p.body.energy / 10 + luck;
    }

    private String contestLine(Sim sim, String type, List<Person> players, Person winner) {
        // v1.8.12 W5 (deep gap 10): the "who" list is the LOSERS only —
        // the winner cannot compete against themself ("Kevin won the
        // wrestling, though Kevin, Marcus, Grace and Sophie made him
        // work for it"). Holders always pass at least two players, so
        // the losers list is never empty here.
        List<Person> losers = new ArrayList<>();
        for (Person p : players) {
            if (p.id != winner.id) losers.add(p);
        }
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < losers.size(); i++) {
            if (i > 0) names.append(i == losers.size() - 1 ? " and " : ", ");
            names.append(losers.get(i).firstName);
        }
        String who = names.toString();
        if (RACE.equals(type)) {
            return Phrasing.pick(sim,
                    who + " raced along the beach, and " + winner.firstName + " won by a clear stretch.",
                    "A foot race on the sand: " + winner.firstName + " beat " + who + " to the driftwood line.",
                    winner.firstName + " won the race down the beach, with " + who + " close behind.");
        }
        if (WRESTLING.equals(type)) {
            return Phrasing.pick(sim,
                    who + " wrestled on the sand, and " + winner.firstName + " pinned the last of them.",
                    "A wrestling bout on the beach — " + who + " — and " + winner.firstName + " came out on top, laughing.",
                    winner.firstName + " won the wrestling, though " + who + " made " + Phrasing.obj(winner) + " work for it.");
        }
        if (SWIM.equals(type)) {
            return Phrasing.pick(sim,
                    who + " swam out to the buoy rock and back, and " + winner.firstName + " touched the sand first.",
                    "A swimming race in the shallows — " + who + " — and " + winner.firstName + " won it cleanly.",
                    winner.firstName + " won the swim, beating " + who + " back to the beach.");
        }
        return Phrasing.pick(sim,
                who + " played shell toss at the mark in the sand, and " + winner.firstName + " landed the closest shell.",
                "A shell-toss contest — " + who + " — and " + winner.firstName + "'s shell stopped nearest the mark.",
                winner.firstName + " won the shell toss, with " + who + " watching the shells land.");
    }

    // ------------------------------------------------------------ pranks and jokes

    private void maybePrank(Sim sim) {
        Person prankster = randomPlayable(sim);
        if (prankster == null) return;
        Person target = randomPlayableOther(sim, prankster);
        if (target == null) return;
        // v1.7.3 sleep coherence: both are playable (awake) people only.
        playPrank(sim, prankster, target);
    }

    /** Staged entry (also used by the probe): play a prank on a target; the reaction is rolled. */
    public Prank playPrank(Sim sim, Person prankster, Person target) {
        if (prankster == null || target == null) return null;
        boolean laughed = target.affinityTo(prankster.id) >= 0 || sim.playRng.chance(0.6);
        return playPrankForced(sim, prankster, target, laughed);
    }

    /**
     * Staged entry with a forced reaction: a prank the target laughs at
     * is a kindness remembered; one that annoys is an argument noted in
     * the relationship store. Either way both people remember it.
     */
    public Prank playPrankForced(Sim sim, Person prankster, Person target, boolean laughed) {
        if (prankster == null || target == null) return null;
        String reaction = laughed ? "laughed" : "annoyed";
        Prank pr = new Prank(prankster.id, target.id, reaction, sim.elapsedMinutes);
        pranks.add(pr);
        if (pranks.size() > RECORD_CAP) pranks.remove(0);
        pranksPlayed++;
        if (laughed) {
            prankster.changeAffinity(target.id, 2);
            target.changeAffinity(prankster.id, 2);
            prankster.mind.morale = Mind.clamp(prankster.mind.morale + 1);
            target.mind.morale = Mind.clamp(target.mind.morale + 1);
            sim.relationships.noteKindness(sim, prankster, target, 3);
            prankster.mind.rememberEvent("I played a prank on " + target.firstName
                            + ", and " + Phrasing.subj(target) + " laughed.",
                    Memory.JOY, 30, sim.elapsedMinutes, target.id);
            target.mind.rememberEvent(prankster.firstName + " played a prank on me, and I laughed.",
                    Memory.JOY, 30, sim.elapsedMinutes, prankster.id);
        } else {
            target.changeAffinity(prankster.id, -3);
            prankster.changeAffinity(target.id, -1);
            target.mind.mood = Mind.clamp(target.mind.mood - 2);
            sim.relationships.noteArgument(sim, prankster, target);
            prankster.mind.rememberEvent("I played a prank on " + target.firstName
                            + ", and " + Phrasing.subj(target) + " did not find it funny.",
                    Memory.GENERAL, 25, sim.elapsedMinutes, target.id);
            target.mind.rememberEvent(prankster.firstName + " played a prank on me, and I did not find it funny.",
                    Memory.GENERAL, 25, sim.elapsedMinutes, prankster.id);
        }
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, prankster.id, prankLine(sim, prankster, target, laughed));
        return pr;
    }

    private String prankLine(Sim sim, Person prankster, Person target, boolean laughed) {
        String a = prankster.firstName;
        String b = target.firstName;
        if (laughed) {
            return Phrasing.pick(sim,
                    a + " hid " + b + "'s shoes, and " + b + " found them in the firewood pile and laughed.",
                    a + " put a crab in " + b + "'s basket, and " + b + " shrieked and then laughed till " + Phrasing.subj(target) + " cried.",
                    a + " told " + b + " the tide was coming in backwards, and " + b + " believed " + Phrasing.obj(prankster) + " for a whole minute.",
                    a + " swapped " + b + "'s drinking shell for one with a hole in it, and " + b + " laughed when the water ran down " + Phrasing.poss(target) + " chin.",
                    a + " pretended to find a fish in " + b + "'s pocket, and " + b + " laughed so hard " + Phrasing.subj(target) + " had to sit down.",
                    a + " drew a moustache on " + b + " while " + Phrasing.subj(target) + " napped, and " + b + " wore it to dinner.",
                    a + " told " + b + " there was a snake in the shelter, and " + b + " ran out — and then laughed at " + Phrasing.refl(target) + ".",
                    a + " filled " + b + "'s shoes with sand, and " + b + " poured it out over " + a + "'s head, laughing.",
                    a + " moved " + b + "'s sleeping mat a foot to the left, and " + b + " woke up confused and laughing.",
                    a + " shouted that a ship was coming, and " + b + " ran to the beach — and laughed all the way back.",
                    a + " put a leaf in " + b + "'s hair like a feather, and " + b + " wore it all afternoon.",
                    a + " convinced " + b + " that crabs can count, and " + b + " spent an hour testing it, laughing.");
        }
        return Phrasing.pick(sim,
                a + " hid " + b + "'s shoes, and " + b + " did not find it funny at all.",
                a + " put a crab in " + b + "'s basket, and " + b + " went quiet and walked away.",
                a + " swapped " + b + "'s drinking shell for one with a hole in it, and " + b + " snapped at " + Phrasing.obj(prankster) + ".",
                a + " shouted that a ship was coming when there was no ship, and " + b + " was not amused.",
                a + " drew on " + b + " while " + Phrasing.subj(target) + " slept, and " + b + " scrubbed at it in silence.",
                a + " filled " + b + "'s shoes with sand, and " + b + " told " + Phrasing.obj(prankster) + " to grow up.");
    }

    private void maybeJoke(Sim sim) {
        Person teller = randomPlayable(sim);
        if (teller == null) return;
        tellJoke(sim, teller);
    }

    /** Staged entry (also used by the probe): tell a joke to the camp. */
    public void tellJoke(Sim sim, Person teller) {
        if (teller == null) return;
        // v1.7.3 sleep coherence: the teller is playable (awake) only.
        Person listener = randomPlayableOther(sim, teller);
        jokesTold++;
        teller.mind.morale = Mind.clamp(teller.mind.morale + 1);
        if (listener != null) listener.mind.morale = Mind.clamp(listener.mind.morale + 1);
        String joke = Phrasing.pick(sim,
                "Why did the crab cross the beach? To get to the other tide.",
                "What do you call a fish with no eyes? A fsh.",
                "Why don't oysters share their pearls? Because they're shellfish.",
                "What did the ocean say to the beach? Nothing, it just waved.",
                "Why did the coconut go to school? It wanted to be a little more well-rounded.",
                "What do you call a sleeping pig on the island? A pork chop that got away.",
                "Why did the palm tree go to the doctor? It was feeling a little frond.",
                "How do you make a tissue dance? Put a little boogie in it — and out here, the sand does the rest.",
                "What did the tide say to the sandcastle? Not so fast — I'm coming back.",
                "Why are seagulls so good at arguments? They always have a point to make, loudly.",
                "What did one wave say to the other? Nothing, they just rolled with it.",
                "Why did the hermit crab bring a spare shell? In case of a change of address.",
                "What do you call a fish that practices medicine? A sturgeon general.",
                "Why did the banana go to the island doctor? It wasn't peeling well.",
                "What did the sun say to the sea at dawn? You look beautiful today — don't let the clouds tell you otherwise.",
                "Why don't they play cards on the beach? Because the crabs keep taking the deck.",
                "What did the driftwood say to the fire? I knew we'd end up together.",
                "How does a clam answer the phone? Shello?");
        if (listener != null) {
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, teller.id, Phrasing.pick(sim,
                    teller.firstName + " told a joke — \"" + joke + "\" — and " + listener.firstName + " laughed.",
                    teller.firstName + " told " + listener.firstName + " a joke: \"" + joke + "\"",
                    "\"" + joke + "\" " + teller.firstName + " said, and " + listener.firstName + " groaned and laughed anyway."));
        } else {
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, teller.id,
                    teller.firstName + " told a joke to no one in particular: \"" + joke + "\"");
        }
    }

    // ------------------------------------------------------------ shell gambling

    private void maybeGamble(Sim sim) {
        Person a = randomPlayable(sim);
        if (a == null) return;
        Person b = randomPlayableOther(sim, a);
        if (b == null) return;
        // v1.7.3 sleep coherence: both players are playable (awake) only.
        gamble(sim, a, b);
    }

    /**
     * Staged entry (also used by the probe): two people stake one shell
     * each on a shell toss; the winner takes both. Shells are this
     * class's own counters — no dependency on G1 Civilization.
     */
    public Person gamble(Sim sim, Person a, Person b) {
        if (a == null || b == null) return null;
        ensureShells(a);
        ensureShells(b);
        if (shellStakes.get(a.id) < 1 || shellStakes.get(b.id) < 1) return null;
        double scoreA = sim.playRng.nextDouble() * 8 + a.skill(Types.Skill.TOOL_MAKING) * 1.5;
        double scoreB = sim.playRng.nextDouble() * 8 + b.skill(Types.Skill.TOOL_MAKING) * 1.5;
        Person winner = scoreA >= scoreB ? a : b;
        Person loser = winner == a ? b : a;
        shellStakes.put(winner.id, shellStakes.get(winner.id) + 1);
        shellStakes.put(loser.id, shellStakes.get(loser.id) - 1);
        gamblesHeld++;
        winner.mind.morale = Mind.clamp(winner.mind.morale + 1);
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, winner.id, Phrasing.pick(sim,
                a.firstName + " and " + b.firstName + " bet a shell each on a toss, and "
                        + winner.firstName + " took both shells.",
                winner.firstName + " won a shell off " + loser.firstName + " in a toss at the mark in the sand.",
                "A shell changed hands at the toss: " + winner.firstName + " beat " + loser.firstName
                        + " and pocketed the stake."));
        return winner;
    }

    /** A person holds shells the first time they gamble (found on the beach). */
    private void ensureShells(Person p) {
        if (!shellStakes.containsKey(p.id)) shellStakes.put(p.id, STARTING_SHELLS);
    }

    // ------------------------------------------------------------ children's games, passed down

    private void maybeKidsGame(Sim sim) {
        List<Person> children = new ArrayList<>();
        for (Person p : sim.people) {
            if (playable(p) && p.ageYears >= 1 && p.ageYears < 18) children.add(p);
        }
        if (children.isEmpty()) return;
        Person child = children.get(sim.playRng.nextInt(children.size()));
        // v1.7.3 sleep coherence: the child is playable (awake) only.
        Game game = null;
        if (!games.isEmpty()) game = games.get(sim.playRng.nextInt(games.size()));
        if (game != null) {
            game.timesPlayed++;
            kidsGamesPlayed++;
            if (islandBorn(child) && founderGame(game)) {
                playPassedDownGame(sim, child, game);
            } else {
                Person inventor = sim.getPerson(game.inventorId);
                String inventorName = inventor == null ? "someone" : inventor.firstName;
                sim.log(sim.elapsedMinutes, EventLog.SOCIAL, child.id, Phrasing.pick(sim,
                        child.firstName + " played " + game.name + " with the others — " + inventorName + "'s game.",
                        child.firstName + " spent the morning playing " + game.name + ", the game " + inventorName + " invented.",
                        "The children played " + game.name + " today, and " + child.firstName + " was the loudest of them."));
            }
        }
    }

    /**
     * Staged entry (also used by the probe): an island-born child plays a
     * founder's game. The passing-down is recorded here: game name +
     * inventor + who plays it now. A child-game pair counts once.
     */
    public void playPassedDownGame(Sim sim, Person child, Game game) {
        if (child == null || game == null) return;
        String pair = game.name + "|" + child.id;
        if (passedDownPairs.add(pair)) gamesPassedDown++;
        Person inventor = sim.getPerson(game.inventorId);
        String inventorName = inventor == null ? "someone" : inventor.firstName;
        child.mind.rememberEvent("I played " + game.name + ", the game " + inventorName + " invented.",
                Memory.JOY, 35, sim.elapsedMinutes);
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, child.id, Phrasing.pick(sim,
                child.firstName + " played " + game.name + " — the game " + inventorName + " invented, years before " + Phrasing.subj(child) + " was born.",
                child.firstName + " is playing " + game.name + " now, the game " + inventorName + " made up when the camp was new.",
                game.name + " has passed down: " + child.firstName + " plays it now, the way " + inventorName + " taught the camp to play it.",
                child.firstName + " plays " + game.name + ", and " + inventorName + "'s game lives on in " + Phrasing.poss(child) + " hands."));
    }

    // ------------------------------------------------------------ beauty

    /** One beauty moment a day, at most, for someone awake. */
    private void maybeBeauty(Sim sim) {
        int day = sim.dayNumber();
        if (lastBeautyDay == day) return;
        Person noticer = randomPlayable(sim);
        if (noticer == null) return;
        // v1.7.3 sleep coherence: the noticer is playable (awake) only.
        // No chance roll: one quiet moment a day is the design (the
        // probe's live bar is >= 1/day across the camp).
        noteBeauty(sim, noticer);
    }

    /** Staged entry (also used by the probe): someone stops and notices something beautiful. */
    public void noteBeauty(Sim sim, Person p) {
        if (p == null) return;
        lastBeautyDay = sim.dayNumber();
        beautyMoments++;
        p.mind.morale = Mind.clamp(p.mind.morale + 1);
        p.mind.rememberEvent("I stopped and looked at the island today, and it was beautiful.",
                Memory.JOY, 30, sim.elapsedMinutes);
        sim.logIfPresent(sim.elapsedMinutes, EventLog.MOMENT, p.id, Phrasing.pickLogOrNull(sim,
                p.firstName + " stopped on the way back to camp and watched the morning light come through the palms.",
                p.firstName + " stood still for a while, listening to a bird sing over the stream.",
                p.firstName + " looked out at the sea, gone glass-calm in the morning, and just stood there.",
                p.firstName + " watched a butterfly cross the clearing, slow and orange, and smiled without meaning to.",
                p.firstName + " noticed the dew on the grass, catching the sun like scattered glass.",
                p.firstName + " stopped to watch the clouds turn pink over the hilltop, and forgot what " + Phrasing.subj(p) + " was carrying.",
                p.firstName + " found a flower open on the path, white against the green, and bent down to look at it properly.",
                p.firstName + " watched the waves fold over each other on the sand, one after another, and felt quieter for it.",
                p.firstName + " stood at the cliff edge in the morning and looked at the whole island at once.",
                p.firstName + " listened to the rain finish and the birds start again, and stayed where " + Phrasing.subj(p) + " was a little longer.",
                p.firstName + " watched a crab pick its way across a rock pool, careful as anything, and laughed softly.",
                p.firstName + " saw the mist lift off the jungle as the sun came up, and stopped walking to watch it go.",
                p.firstName + " noticed how green the hill was after the rain, and stood there taking it in.",
                p.firstName + " watched a fish jump in the shallows, silver in the morning light, twice.",
                p.firstName + " stopped under a palm and listened to the wind in the fronds, like the sea overhead.",
                p.firstName + " found a perfect shell on the sand and turned it over in " + Phrasing.poss(p) + " hand, just looking at it.",
                p.firstName + " watched the sun catch the spray off the rocks, and for a minute nothing else mattered.",
                p.firstName + " stood in the shallows and watched " + Phrasing.poss(p) + " own feet in the clear water, and the small fish around " + Phrasing.obj(p) + "."));
    }

    // ------------------------------------------------------------ person page

    /** Lines for a person's page (empty when nothing applies). */
    public String summary(Sim sim, Person p) {
        if (sim == null || p == null) return "";
        StringBuilder sb = new StringBuilder();
        int invented = 0;
        for (Game g : games) if (g.inventorId == p.id) invented++;
        if (invented == 1) sb.append("Invented a game. ");
        else if (invented > 1) sb.append("Invented ").append(invented).append(" games. ");
        int won = 0;
        for (Contest c : contests) if (c.winnerId == p.id) won++;
        if (won == 1) sb.append("Has won a contest. ");
        else if (won > 1) sb.append("Has won ").append(won).append(" contests. ");
        int pranked = 0;
        for (Prank pr : pranks) if (pr.pranksterId == p.id) pranked++;
        if (pranked > 0) sb.append("Has played ").append(pranked).append(pranked == 1 ? " prank. " : " pranks. ");
        Integer shells = shellStakes.get(p.id);
        if (shells != null && shells > 0) sb.append("Holds ").append(shells).append(" shells from gambling. ");
        for (Map.Entry<String, Integer> e : passedDownPairsAsMap().entrySet()) {
            if (e.getValue() == p.id) sb.append("Plays ").append(e.getKey()).append(", a founder's game. ");
        }
        return sb.toString().trim();
    }

    /** game name -> child id, parsed back out of the stored pairs. */
    private Map<String, Integer> passedDownPairsAsMap() {
        Map<String, Integer> out = new HashMap<>();
        for (String pair : passedDownPairs) {
            int bar = pair.lastIndexOf('|');
            if (bar < 0) continue;
            try { out.put(pair.substring(0, bar), Integer.parseInt(pair.substring(bar + 1))); }
            catch (NumberFormatException ignored) {}
        }
        return out;
    }

    /** Front-page line about play on the island (empty when nothing yet). */
    public String frontLine(Sim sim) {
        StringBuilder sb = new StringBuilder();
        if (gamesInvented > 0) sb.append(gamesInvented).append(gamesInvented == 1 ? " game invented. " : " games invented. ");
        if (contestsHeld > 0) sb.append(contestsHeld).append(contestsHeld == 1 ? " contest held. " : " contests held. ");
        if (pranksPlayed > 0) sb.append(pranksPlayed).append(pranksPlayed == 1 ? " prank played. " : " pranks played. ");
        if (gamesPassedDown > 0) sb.append(gamesPassedDown).append(gamesPassedDown == 1 ? " game passed down to a child. " : " games passed down to children. ");
        if (beautyMoments > 0) sb.append(beautyMoments).append(" quiet moments noticed. ");
        return sb.toString().trim();
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> gs = new ArrayList<>();
        for (Game g : games) gs.add(g.toJson());
        m.put("games", gs);
        List<Object> cs = new ArrayList<>();
        for (Contest c : contests) cs.add(c.toJson());
        m.put("contests", cs);
        List<Object> ps = new ArrayList<>();
        for (Prank pr : pranks) ps.add(pr.toJson());
        m.put("pranks", ps);
        Map<String, Object> sh = new HashMap<>();
        for (Map.Entry<Integer, Integer> e : shellStakes.entrySet()) sh.put(String.valueOf(e.getKey()), e.getValue());
        m.put("shellStakes", sh);
        List<Object> pd = new ArrayList<>();
        for (String pair : passedDownPairs) pd.add(pair);
        m.put("passedDownPairs", pd);
        m.put("lastBeautyDay", lastBeautyDay);
        m.put("gamesInvented", gamesInvented);
        m.put("contestsHeld", contestsHeld);
        m.put("pranksPlayed", pranksPlayed);
        m.put("beautyMoments", beautyMoments);
        m.put("gamesPassedDown", gamesPassedDown);
        m.put("jokesTold", jokesTold);
        m.put("kidsGamesPlayed", kidsGamesPlayed);
        m.put("gamblesHeld", gamblesHeld);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        games.clear();
        for (Object o : Json.list(m, "games")) {
            if (o instanceof Map) games.add(Game.fromJson((Map<String, Object>) o));
        }
        contests.clear();
        for (Object o : Json.list(m, "contests")) {
            if (o instanceof Map) contests.add(Contest.fromJson((Map<String, Object>) o));
        }
        pranks.clear();
        for (Object o : Json.list(m, "pranks")) {
            if (o instanceof Map) pranks.add(Prank.fromJson((Map<String, Object>) o));
        }
        shellStakes.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "shellStakes").entrySet()) {
            try { shellStakes.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).intValue()); }
            catch (Exception ignored) {}
        }
        passedDownPairs.clear();
        for (Object o : Json.list(m, "passedDownPairs")) {
            if (o instanceof String) passedDownPairs.add((String) o);
        }
        lastBeautyDay = Json.integer(m, "lastBeautyDay", -1);
        gamesInvented = Json.integer(m, "gamesInvented", 0);
        contestsHeld = Json.integer(m, "contestsHeld", 0);
        pranksPlayed = Json.integer(m, "pranksPlayed", 0);
        beautyMoments = Json.integer(m, "beautyMoments", 0);
        gamesPassedDown = Json.integer(m, "gamesPassedDown", 0);
        jokesTold = Json.integer(m, "jokesTold", 0);
        kidsGamesPlayed = Json.integer(m, "kidsGamesPlayed", 0);
        gamblesHeld = Json.integer(m, "gamblesHeld", 0);
    }
}

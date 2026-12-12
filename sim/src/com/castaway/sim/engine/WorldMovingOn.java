package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.9 group 7 — World moving on: the island and the world beyond it
 * changing WITHOUT the survivors.
 *
 * <ul>
 *   <li>Mainland news, RUMOR-grade only: the colony hears fragments,
 *       never a full reliable picture — a trader's tale, a floating
 *       newspaper fragment, smoke on the horizon that is not theirs.
 *       Every fragment is marked hearsay in its own line ("or so they
 *       say", "if the tale is true", "nobody here can know"), and the
 *       stored fragment keeps the marker with it. News changes no
 *       facts about the world the camp can act on: a war fragment
 *       costs 1 hope, a recovery fragment gives 1, the rest cost
 *       nothing.</li>
 *   <li>Passing ships that never stop: a freighter, a trawler, a grey
 *       warship, a liner, seen far off. The camp waves; the ship sails
 *       on, unanswered — or answered with nothing but a single flashed
 *       light. Passing ships NEVER rescue and NEVER trigger arrival
 *       mechanics: this class never calls {@link Arrivals}, never
 *       touches {@code sim.arrivals}, and never checks the signal.
 *       Rescue stays gated on signal + day 540+ exactly as
 *       {@link Arrivals#rescueAvailable} defines it. The hope swing is
 *       the plane's shape, smaller: +2 on the sighting, −3 when the
 *       ship passes unseen, net −1 hope and −1 morale.</li>
 *   <li>The island itself aging: the shore is read off
 *       {@link Erosion} every day — a cliff fall (the collapse count
 *       rising) is recorded as a named shore change, and a beach that
 *       has grown or shrunk by 4 metres since the last record is
 *       recorded too. Named places are swallowed by the forest over
 *       time: the landing beach, the first campfire circle, the old
 *       lookout on the north point, the wreck's bones. A place goes
 *       standing → overgrown → swallowed (a cliff fall can also mark
 *       the lookout fallen). These are recorded state, visible in the
 *       Codex — they take nothing the camp needs and kill nobody.</li>
 *   <li>The world doesn't wait: the mainland's seasons keep turning
 *       (the front line names the mainland month), and time passing
 *       elsewhere is what the news fragments are about.</li>
 * </ul>
 *
 * <p>Balance: near-neutral by construction. No free resources, no new
 * death paths, no changes to any settled fix. The only stat effects
 * are the passing-ship net −1 hope / −1 morale (~3 ships a year) and
 * the ±1 hope on war / recovery news (~4 fragments a year, mixed
 * kinds). All chance rolls flow through {@code sim.worldMovingOnRng},
 * a dedicated stream seeded from the world seed, so this group never
 * re-rolls the world's luck; all text goes through {@link Phrasing}
 * variant pools and {@link Sim#log}, so the uniqueness guard applies.
 * State lives on {@link Sim#worldMovingOn} and persists in JSON with
 * tolerant defaults — a v1.8.13 save loads with no news heard, no
 * ship seen, and the island's named places still standing.
 *
 * <p>Called once a day from {@link Sim#daytimeDaily()} at the slot-20
 * minute (hook line marked {@code // v1.9 world moving on:}).
 * Island aging runs even on an empty island — the island ages whether
 * anyone is left to watch it or not. News and ships need living
 * people to hear or see them; a ship that passes while everyone
 * sleeps is recorded, unremarked, and sails on.
 */
public final class WorldMovingOn {

    // ------------------------------------------------------------ tuning
    /** First day mainland news can arrive. */
    static final int NEWS_FIRST_DAY = 45;
    /** Daily chance of a news fragment arriving (~4/year). */
    static final double NEWS_DAILY_P = 0.012;
    /** News at most once per fortnight — fragments, not a feed. */
    static final long NEWS_COOLDOWN_MINUTES = 14L * Sim.DAY_MINUTES;
    /** First day a passing ship can be seen. */
    static final int SHIP_FIRST_DAY = 30;
    /** Daily chance of a passing ship (~3/year). */
    static final double SHIP_DAILY_P = 0.008;
    /** Ships at most once per three weeks. */
    static final long SHIP_COOLDOWN_MINUTES = 21L * Sim.DAY_MINUTES;
    /** First day a named place can start being swallowed by forest. */
    static final int PLACE_FIRST_DAY = 120;
    /** Daily chance a named place advances one step toward swallowed. */
    static final double PLACE_DAILY_P = 0.005;
    /** Beach growth/shrink worth recording, in metres. */
    static final double SHORE_DELTA_METRES = 4.0;
    /** How many fragments / ships / shore changes are kept. */
    static final int KEEP_FRAGMENTS = 20;
    static final int KEEP_SHIPS = 20;
    static final int KEEP_SHORE = 12;

    // ------------------------------------------------------------ records

    /** One fragment of mainland news, heard as hearsay. */
    public static final class NewsFragment {
        /** "war", "recovery", "harvest", "sickness", "storm" or "ruler". */
        public String kind = "war";
        /** "a trader's tale", "a floating newspaper fragment" or "smoke on the horizon". */
        public String source = "a trader's tale";
        /** The full fragment text, hearsay marker included. */
        public String text = "";
        public long minute;

        public NewsFragment() {}

        public NewsFragment(String kind, String source, String text, long minute) {
            this.kind = kind;
            this.source = source;
            this.text = text;
            this.minute = minute;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("kind", kind);
            m.put("source", source);
            m.put("text", text);
            m.put("minute", minute);
            return m;
        }

        public static NewsFragment fromJson(Map<String, Object> m) {
            return new NewsFragment(Json.str(m, "kind", "war"), Json.str(m, "source", "a trader's tale"),
                    Json.str(m, "text", ""), Json.lng(m, "minute", 0));
        }
    }

    /** One ship that passed far off and never stopped. */
    public static final class PassingShip {
        /** "freighter", "trawler", "warship" or "liner". */
        public String kind = "freighter";
        /** "no answer", "a light flashed once", or "a faint horn". */
        public String response = "no answer";
        public int watcherId = -1;
        public long minute;

        public PassingShip() {}

        public PassingShip(String kind, String response, int watcherId, long minute) {
            this.kind = kind;
            this.response = response;
            this.watcherId = watcherId;
            this.minute = minute;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("kind", kind);
            m.put("response", response);
            m.put("watcher", watcherId);
            m.put("minute", minute);
            return m;
        }

        public static PassingShip fromJson(Map<String, Object> m) {
            return new PassingShip(Json.str(m, "kind", "freighter"), Json.str(m, "response", "no answer"),
                    Json.integer(m, "watcher", -1), Json.lng(m, "minute", 0));
        }
    }

    /** One recorded change to the shore itself. */
    public static final class ShoreChange {
        /** "cliff fall", "beach narrowed" or "beach grew". */
        public String kind = "beach narrowed";
        public String text = "";
        public long minute;

        public ShoreChange() {}

        public ShoreChange(String kind, String text, long minute) {
            this.kind = kind;
            this.text = text;
            this.minute = minute;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("kind", kind);
            m.put("text", text);
            m.put("minute", minute);
            return m;
        }

        public static ShoreChange fromJson(Map<String, Object> m) {
            return new ShoreChange(Json.str(m, "kind", "beach narrowed"),
                    Json.str(m, "text", ""), Json.lng(m, "minute", 0));
        }
    }

    /** One named place on the island, and how the forest / the cliff has treated it. */
    public static final class LostPlace {
        public String name = "";
        /** "standing", "overgrown", "swallowed" or "fallen". */
        public String status = "standing";
        public long changedMinute = -1;

        public LostPlace() {}

        public LostPlace(String name) {
            this.name = name;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("name", name);
            m.put("status", status);
            m.put("changedMinute", changedMinute);
            return m;
        }

        public static LostPlace fromJson(Map<String, Object> m) {
            LostPlace p = new LostPlace(Json.str(m, "name", ""));
            p.status = Json.str(m, "status", "standing");
            p.changedMinute = Json.lng(m, "changedMinute", -1);
            return p;
        }
    }

    // ------------------------------------------------------------ state
    /** News fragments heard, oldest first. */
    public final List<NewsFragment> news = new ArrayList<>();
    /** Ships that passed without stopping, oldest first. */
    public final List<PassingShip> ships = new ArrayList<>();
    /** Recorded shore changes, oldest first. */
    public final List<ShoreChange> shoreChanges = new ArrayList<>();
    /** The island's named places, and what has become of them. */
    public final List<LostPlace> places = new ArrayList<>();

    /** Sim minute of the last news fragment / passing ship / shore record / place change. */
    public long lastNewsMinute = -100000;
    public long lastShipMinute = -100000;
    public long lastShoreMinute = -100000;
    public long lastPlaceMinute = -100000;
    /** Beach width / collapse count / forest size at the last aging check (-1 = not yet seen). */
    public double lastBeachWidth = -1;
    public int lastCollapsesSeen = -1;
    public int lastTreeCount = -1;
    /** Who saw the last passing ship / heard the last news (-1 = no one / no one awake). */
    public int lastShipWatcherId = -1;
    public int lastNewsHearerId = -1;

    // ------------------------------------------------------------ counters (diagnostic, persisted)
    public int newsFragments;
    public int warNews;
    public int recoveryNews;
    public int passingShips;
    public int shipsUnanswered;
    public int shoreChangesCount;
    public int cliffFallsRecorded;
    public int placesOvergrown;
    public int placesSwallowed;
    public int smokeSightings;

    public WorldMovingOn() {
        seedPlaces();
    }

    private void seedPlaces() {
        places.clear();
        places.add(new LostPlace("the landing beach"));
        places.add(new LostPlace("the first campfire circle"));
        places.add(new LostPlace("the old lookout on the north point"));
        places.add(new LostPlace("the wreck's bones"));
    }

    /** A named place by name, or null. */
    public LostPlace placeNamed(String name) {
        for (LostPlace p : places) if (name.equals(p.name)) return p;
        return null;
    }

    /** Places no longer standing (overgrown, swallowed or fallen). */
    public int placesLost() {
        int n = 0;
        for (LostPlace p : places) if (!"standing".equals(p.status)) n++;
        return n;
    }

    /** Plain words for the shore, for the island page. */
    public String shoreSummary(Sim sim) {
        double w = sim.erosion.beachWidthMetres;
        String beach = w > 30 ? "a wide beach"
                : w > 15 ? "a narrowing beach" : "a thin strip of sand";
        return beach + " (" + Units.feet(w) + " at low tide), "
                + shoreChangesCount + " change" + (shoreChangesCount == 1 ? "" : "s") + " recorded.";
    }

    /** The mainland month, for the front line: the seasons turn out there too. */
    public static String outsideSeasonLine(Sim sim) {
        return "On the mainland it is " + Calendar.monthName(sim)
                + ", " + Calendar.seasonName(sim) + " there as here.";
    }

    // ------------------------------------------------------------ daily tick

    /** Once a day at the slot-20 minute (daytime content). Island aging
     *  runs even on an empty island; news and ships need living people. */
    public void tickDaily(Sim sim) {
        ageIsland(sim);
        maybeNews(sim);
        maybePassingShip(sim);
    }

    // ------------------------------------------------------------ mainland news

    /** Staged entry (also used by the probe): a fragment of this kind arrives now. */
    public void receiveNews(Sim sim, String kind) {
        receiveNews(sim, kind, pickSource(sim, kind));
    }

    /** Staged entry with an explicit source (also used by the probe). */
    public void receiveNews(Sim sim, String kind, String source) {
        long now = sim.elapsedMinutes;
        Person hearer = pickAwakeAdult(sim);
        String text = newsText(sim, kind, source);
        news.add(new NewsFragment(kind, source, text, now));
        if (news.size() > KEEP_FRAGMENTS) news.remove(0);
        newsFragments = news.size();
        if ("war".equals(kind)) warNews++;
        if ("recovery".equals(kind)) recoveryNews++;
        if ("smoke on the horizon".equals(source)) smokeSightings++;
        lastNewsMinute = now;
        lastNewsHearerId = hearer == null ? -1 : hearer.id;
        // War costs a little hope, recovery gives a little back; the
        // rest is only talk. Nobody acts on a rumour.
        if ("war".equals(kind) || "recovery".equals(kind)) {
            int delta = "war".equals(kind) ? -1 : 1;
            for (Person p : sim.people) {
                if (p.alive && p.ageYears > 0) p.mind.hope = Mind.clamp(p.mind.hope + delta);
            }
        }
        // The log line is camp-level (personId -1), deliberately, even
        // though a named hearer is recorded on the fragment: a
        // person-attributed DISCOVERY entry is read by the thoughts
        // engine (a SUCCESS thought for the named person) and by
        // dialogue (the named person becomes the third person talked
        // about), and both of those move affinity and mood — mainland
        // hearsay must not touch who lives and dies. The hearer is
        // still named in the text and on the Codex record.
        sim.log(now, EventLog.DISCOVERY, -1, text);
        // No mind.remember() here, deliberately: a remembered line
        // resurfaces (Mind.maybeResurface) and moves mood, hope and
        // will to live — that would let mainland hearsay change who
        // lives and dies. The fragment lingers in the log and the
        // Codex instead, where it cannot touch fate.
    }

    private void maybeNews(Sim sim) {
        if (sim.dayNumber() < NEWS_FIRST_DAY) return;
        if (sim.aliveCount() == 0) return;
        if (sim.elapsedMinutes - lastNewsMinute < NEWS_COOLDOWN_MINUTES) return;
        if (!sim.worldMovingOnRng.chance(NEWS_DAILY_P)) return;
        String kind = pickNewsKind(sim);
        receiveNews(sim, kind);
    }

    private String pickNewsKind(Sim sim) {
        double roll = sim.worldMovingOnRng.nextDouble();
        if (roll < 0.25) return "war";
        if (roll < 0.45) return "recovery";
        if (roll < 0.62) return "harvest";
        if (roll < 0.77) return "sickness";
        if (roll < 0.90) return "storm";
        return "ruler";
    }

    /** Where this fragment comes from. Smoke can only carry war or
     *  storm — a fire on the horizon, nothing more precise. A trader's
     *  tale needs someone who trades: a trader or stranger who has
     *  ever arrived, or first contact with the far island; otherwise
     *  the sea brings a newspaper fragment instead. */
    private String pickSource(Sim sim, String kind) {
        double roll = sim.worldMovingOnRng.nextDouble();
        boolean traderKnown = sim.arrivals.tradersArrived > 0
                || sim.arrivals.survivorsArrived > 0
                || sim.beyondIsland.farContactMade
                || !sim.beyondIsland.arrivals.isEmpty();
        if (("war".equals(kind) || "storm".equals(kind)) && roll < 0.30) return "smoke on the horizon";
        if (traderKnown && roll < 0.65) return "a trader's tale";
        return "a floating newspaper fragment";
    }

    /** One fragment text: the source is baked in, and every variant
     *  carries its hearsay marker — the colony never gets a reliable
     *  picture of the mainland, only pieces of one. */
    private String newsText(Sim sim, String kind, String source) {
        switch (kind) {
            case "recovery":
                return Phrasing.pick(sim, sim.worldMovingOnRng,
                        source + " says the mainland is mending — the roads open again, the markets full — or so they say; nobody here can know if it is true.",
                        "Word from the mainland, " + source + ": the fighting is over, they say, and people are rebuilding. If the tale is true, the world out there is healing.",
                        source + " brought word that the mainland is at peace again, and the harvests are coming in. So it is said — and so it may not be.",
                        "They heard, " + source + ", that the towns on the mainland are standing again, and the ships are sailing as they used to. A tale, and maybe a true one.",
                        source + " says the mainland has had a good year at last — full barns, quiet roads. Or so they say; a rumour is all it is, until another one comes.");
            case "harvest":
                return Phrasing.pick(sim, sim.worldMovingOnRng,
                        source + " says the mainland harvest was good this year — full barns, low prices — or so they say; nobody here can know if it is true.",
                        "Word from the mainland, " + source + ": the wheat stood tall and the fruit hung heavy. If the tale is true, they eat well out there this winter.",
                        source + " brought word of a fat harvest on the mainland, and folk putting food by for the cold months. So it is said — and so it may not be.",
                        "They heard, " + source + ", that the mainland reaped more than it could store, and the surplus rotted in the fields. A tale, and maybe a true one.",
                        source + " says the mainland's orchards bore double this year. Or so they say; a rumour is all it is, until another one comes.");
            case "sickness":
                return Phrasing.pick(sim, sim.worldMovingOnRng,
                        source + " says a sickness is moving through the mainland towns — fevers, closed doors — or so they say; nobody here can know if it is true.",
                        "Word from the mainland, " + source + ": a fever has come to the ports, and the ships keep their distance. If the tale is true, the world out there is keeping apart.",
                        source + " brought word of sickness on the mainland, whole streets ill at once. So it is said — and so it may not be.",
                        "They heard, " + source + ", that a coughing sickness walks the mainland, and the doctors are run off their feet. A tale, and maybe a true one.",
                        source + " says the mainland is sick this season, and the markets are thin of people. Or so they say; a rumour is all it is, until another one comes.");
            case "storm":
                return Phrasing.pick(sim, sim.worldMovingOnRng,
                        source + " says a great storm struck the mainland coast — roofs gone, boats smashed — or so they say; nobody here can know if it is true.",
                        "Word from the mainland, " + source + ": the sea rose and took the harbour wall, and the town with it. If the tale is true, they are rebuilding in the mud.",
                        source + " brought word of a storm on the mainland worse than any the island has seen. So it is said — and so it may not be.",
                        "They heard, " + source + ", that the mainland's north coast was drowned in a storm surge, and the fishing fleet with it. A tale, and maybe a true one.",
                        source + " says the mainland had a storm that flattened whole villages. Or so they say; a rumour is all it is, until another one comes.");
            case "ruler":
                return Phrasing.pick(sim, sim.worldMovingOnRng,
                        source + " says the mainland has a new ruler — a new face on the coins, new laws — or so they say; nobody here can know if it is true.",
                        "Word from the mainland, " + source + ": the old king is dead and a new one sits in his place, and nobody out there is sure what it means. If the tale is true, the world has turned a page.",
                        source + " brought word of a new government on the mainland, and new taxes with it. So it is said — and so it may not be.",
                        "They heard, " + source + ", that the mainland chose a new leader, and the old one's statues came down in a week. A tale, and maybe a true one.",
                        source + " says the mainland's ruler has changed, and the soldiers wear a different colour now. Or so they say; a rumour is all it is, until another one comes.");
            default: // war
                return Phrasing.pick(sim, sim.worldMovingOnRng,
                        source + " tells of a war on the mainland — towns burning, men marching — or so they say; nobody here can know if it is true.",
                        "Word from the mainland, " + source + ": two armies met on the far side of the mountains, and the roads are full of people fleeing. If the tale is true, the world out there is on fire.",
                        source + " brought word of war on the mainland — a port shelled, a fleet sunk. So it is said — and so it may not be.",
                        "They heard, " + source + ", that the mainland is at war, and the young men are all gone to it. A tale, and maybe a true one.",
                        source + " says the mainland's war drags on into another year, and the prices rise with it. Or so they say; a rumour is all it is, until another one comes.");
        }
    }

    // ------------------------------------------------------------ passing ships

    /** Staged entry (also used by the probe): a ship of this kind passes now.
     *  It never stops, never rescues, never triggers any arrival. */
    public void triggerPassingShip(Sim sim, String kind) {
        long now = sim.elapsedMinutes;
        Person watcher = pickShipWatcher(sim);
        String response = pickResponse(sim);
        ships.add(new PassingShip(kind, response, watcher == null ? -1 : watcher.id, now));
        if (ships.size() > KEEP_SHIPS) ships.remove(0);
        passingShips = ships.size();
        if ("no answer".equals(response)) shipsUnanswered++;
        lastShipMinute = now;
        lastShipWatcherId = watcher == null ? -1 : watcher.id;
        // The hope swing, plane-shaped and smaller: a spike when the
        // ship is seen, a dash when it sails on unseen. Net −1 hope.
        for (Person p : sim.people) {
            if (!p.alive || Realism.small(p)) continue;
            p.mind.hope = Mind.clamp(p.mind.hope + 2);
            p.mind.morale = Mind.clamp(p.mind.morale + 1);
        }
        if (watcher != null) {
            String shipWords = shipWords(kind);
            // Camp-level log line (personId -1), deliberately — see
            // receiveNews: a person-attributed DISCOVERY entry would
            // feed the thoughts/dialogue machinery. The watcher is
            // still named in the text and on the Codex record.
            sim.log(now, EventLog.DISCOVERY, -1, Phrasing.pick(sim, sim.worldMovingOnRng,
                    watcher.firstName + " saw " + shipWords + " far off, moving steady along the horizon — a ship, with somewhere to be that is not here.",
                    "A ship, out on the sea: " + watcher.firstName + " spotted " + shipWords + " a long way off, too far to hail, too far to hope.",
                    watcher.firstName + " was watching the sea and saw " + shipWords + " on the horizon, small and grey and going somewhere else.",
                    "There is a ship out there. " + watcher.firstName + " saw " + shipWords + " pass far off, and stood watching until it was a smudge again.",
                    watcher.firstName + " saw a ship today — " + shipWords + ", far off on the open water, on its own business.",
                    "Far off, on the horizon, " + watcher.firstName + " saw " + shipWords + " go by, steady as a thought, and gone."));
            // No mind.remember() here, deliberately — see receiveNews:
            // a remembered ship would resurface and move mood and will
            // to live. The sighting lingers in the log and the Codex.
        }
        for (Person p : sim.people) {
            if (!p.alive || Realism.small(p)) continue;
            p.mind.hope = Mind.clamp(p.mind.hope - 3);
            p.mind.morale = Mind.clamp(p.mind.morale - 2);
        }
        String respWords;
        switch (response) {
            case "a light flashed once": respWords = "a light flashed once from the ship, far off — and then nothing"; break;
            case "a faint horn": respWords = "a horn sounded, faint across the water — and then nothing"; break;
            default: respWords = "no answer came back at all"; break;
        }
        sim.log(now, EventLog.WEATHER, -1, Phrasing.pick(sim, sim.worldMovingOnRng,
                "They waved and shouted from the beach, but the ship sailed on and did not turn. " + cap(respWords) + ".",
                "The ship did not turn, did not slow. They kept waving until it was gone. " + cap(respWords) + ".",
                "They lit the beach fire high and waved, but the ship did not turn, and went on its way regardless. " + cap(respWords) + ".",
                "For a little while the whole camp stood on the sand watching the ship go, and it did not turn. " + cap(respWords) + ".",
                "The ship passed and did not turn, and the sea was empty again. " + cap(respWords) + ", and the island kept its silence.",
                "They watched the ship until it was a speck, and then nothing — it did not turn. " + cap(respWords) + " — the world sails on without them."));
    }

    private static String cap(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private String shipWords(String kind) {
        switch (kind) {
            case "trawler": return "a fishing trawler";
            case "warship": return "a grey warship";
            case "liner": return "a white liner, lit up like a town";
            default: return "a freighter, low in the water";
        }
    }

    private String pickResponse(Sim sim) {
        double roll = sim.worldMovingOnRng.nextDouble();
        if (roll < 0.70) return "no answer";
        if (roll < 0.88) return "a light flashed once";
        return "a faint horn";
    }

    private void maybePassingShip(Sim sim) {
        if (sim.dayNumber() < SHIP_FIRST_DAY) return;
        if (sim.aliveCount() == 0) return;
        if (sim.elapsedMinutes - lastShipMinute < SHIP_COOLDOWN_MINUTES) return;
        if (!sim.worldMovingOnRng.chance(SHIP_DAILY_P)) return;
        String kind = pickShipKind(sim);
        triggerPassingShip(sim, kind);
    }

    private String pickShipKind(Sim sim) {
        double roll = sim.worldMovingOnRng.nextDouble();
        if (roll < 0.45) return "freighter";
        if (roll < 0.75) return "trawler";
        if (roll < 0.90) return "warship";
        return "liner";
    }

    // ------------------------------------------------------------ island aging

    /** Staged entry (also used by the probe): force one island-aging
     *  change now — the next named place advances one step toward
     *  being swallowed, with its story told. */
    public void triggerIslandAging(Sim sim) {
        advancePlace(sim, false);
    }

    /** One sim-day of island aging: cliff falls and beach drift are
     *  read off Erosion; named places are slowly swallowed by the
     *  forest. Runs even on an empty island. */
    private void ageIsland(Sim sim) {
        long now = sim.elapsedMinutes;
        // First sight: learn the island's shape without remarking on it.
        if (lastBeachWidth < 0) lastBeachWidth = sim.erosion.beachWidthMetres;
        if (lastCollapsesSeen < 0) lastCollapsesSeen = sim.erosion.collapses;
        if (lastTreeCount < 0) lastTreeCount = sim.forest.treeCount();
        // A cliff fall since the last check: the shore itself changed.
        if (sim.erosion.collapses > lastCollapsesSeen) {
            int falls = sim.erosion.collapses - lastCollapsesSeen;
            lastCollapsesSeen = sim.erosion.collapses;
            cliffFallsRecorded += falls;
            recordCliffFall(sim, falls);
        }
        // The beach has grown or shrunk since the last record.
        double w = sim.erosion.beachWidthMetres;
        double delta = w - lastBeachWidth;
        if (Math.abs(delta) >= SHORE_DELTA_METRES) {
            lastBeachWidth = w;
            recordBeachChange(sim, delta);
        }
        lastTreeCount = sim.forest.treeCount();
        // A named place is slowly swallowed by the forest.
        if (sim.dayNumber() >= PLACE_FIRST_DAY && sim.worldMovingOnRng.chance(PLACE_DAILY_P)) {
            advancePlace(sim, true);
        }
    }

    /** A cliff fall changed the shore: record it, and tell the full
     *  story — who saw it, what they were doing, what happened next —
     *  because a cliff coming down is a major event, and it lingers:
     *  the lookout is marked fallen, and the front line keeps saying so. */
    private void recordCliffFall(Sim sim, int falls) {
        long now = sim.elapsedMinutes;
        Person watcher = pickBeachWatcher(sim);
        LostPlace lookout = placeNamed("the old lookout on the north point");
        boolean lookoutFell = lookout != null
                && ("standing".equals(lookout.status) || "overgrown".equals(lookout.status));
        if (lookoutFell) {
            lookout.status = "fallen";
            lookout.changedMinute = now;
            lastPlaceMinute = now;
        }
        String text = "Part of the cliff came down" + (falls > 1 ? " again" : "")
                + " — the shore is a different shape now, rock where the beach used to be wide"
                + (lookoutFell ? ", and the old lookout on the north point is gone with it" : "")
                + ". The island is not the island they landed on any more.";
        shoreChanges.add(new ShoreChange("cliff fall", text, now));
        if (shoreChanges.size() > KEEP_SHORE) shoreChanges.remove(0);
        shoreChangesCount = shoreChanges.size();
        lastShoreMinute = now;
        if (watcher != null) {
            String wname = watcher.firstName;
            sim.log(now, EventLog.WEATHER, watcher.id, Phrasing.pick(sim, sim.worldMovingOnRng,
                    wname + " was walking the shore when the cliff came down — a roar, and then rock everywhere, and the beach a different shape under " + Phrasing.poss(watcher) + " feet. " + Phrasing.subjCap(watcher) + " stood there a long time, looking at where the lookout used to be, and then walked back to camp to tell them.",
                    "The cliff came down while " + wname + " was on the beach below it. " + Phrasing.subjCap(watcher) + " ran clear as the rock came down in a thunder of stone, and when the dust settled the shore had changed — and the old lookout was gone. The camp came down to look, and nobody said much.",
                    wname + " heard it before " + Phrasing.subj(watcher) + " saw it: a cracking, then a roar, and the cliff came down in slabs into the sea. " + Phrasing.subjCap(watcher) + " was lucky to be clear of it. The beach is narrower now, and the north point is not the point it was.",
                    "The cliff came down, and " + wname + " saw it happen from the sand — the rock coming down in slabs, the sea boiling white where it landed. " + Phrasing.subjCap(watcher) + " went back to camp with the news, and for days after, everyone walked the shore a little further from the cliff."));
            // No mind.remember() here, deliberately — see receiveNews.
            // The fall lingers in the log, the shore record, and the Codex.
        } else {
            sim.log(now, EventLog.WEATHER, -1, text);
        }
    }

    /** The beach has grown or shrunk enough to be worth recording. */
    private void recordBeachChange(Sim sim, double delta) {
        long now = sim.elapsedMinutes;
        String kind = delta < 0 ? "beach narrowed" : "beach grew";
        String feet = Units.feet(Math.abs(delta));
        String text = delta < 0
                ? "The sea has eaten " + feet + " of the beach since the camp last measured it — the shore creeps closer to camp."
                : "The sea has given back " + feet + " of beach — sand building up where the storms used to take it.";
        shoreChanges.add(new ShoreChange(kind, text, now));
        if (shoreChanges.size() > KEEP_SHORE) shoreChanges.remove(0);
        shoreChangesCount = shoreChanges.size();
        lastShoreMinute = now;
        sim.log(now, EventLog.WEATHER, -1, Phrasing.pick(sim, sim.worldMovingOnRng,
                text,
                text + " The island is not fixed ground; it moves, a little at a time.",
                text + " Someone will have to move the fire pit one day, if it keeps on.",
                text + " The old measurements in the sand mean nothing now."));
    }

    /** Advance the next named place one step toward being swallowed:
     *  standing → overgrown → swallowed. Told in full — who noticed,
     *  what the place was, what is left of it — and it lingers in the
     *  Codex, because a place the camp named is not forgotten in a day. */
    private void advancePlace(Sim sim, boolean fromTick) {
        long now = sim.elapsedMinutes;
        LostPlace target = null;
        // Finish swallowing a place already overgrown before the forest
        // starts on a new one — one place at a time, all the way down.
        for (LostPlace p : places) {
            if ("overgrown".equals(p.status)) { target = p; break; }
        }
        if (target == null) {
            for (LostPlace p : places) {
                if ("standing".equals(p.status)) { target = p; break; }
            }
        }
        if (target == null) return;
        String next = "standing".equals(target.status) ? "overgrown" : "swallowed";
        target.status = next;
        target.changedMinute = now;
        lastPlaceMinute = now;
        if ("overgrown".equals(next)) placesOvergrown++;
        else placesSwallowed++;
        Person watcher = pickAwakeAdult(sim);
        String place = target.name;
        if ("overgrown".equals(next)) {
            if (watcher != null) {
                sim.log(now, EventLog.DAILY, watcher.id, Phrasing.pick(sim, sim.worldMovingOnRng,
                        watcher.firstName + " went down to " + place + " today and found the forest moving in — saplings in the sand, vines over the stones. It is still " + place + ", but only just.",
                        place + " is going back to the forest. " + watcher.firstName + " found young trees growing through it, and cleared a little of it away, knowing it will come back.",
                        watcher.firstName + " noticed the forest closing over " + place + " — green coming up through everything the camp laid down there. Nobody tends it any more.",
                        "The forest is taking " + place + " back, a little at a time. " + watcher.firstName + " stood there and remembered what it looked like when the camp was new."));
            } else {
                sim.log(now, EventLog.DAILY, -1,
                        "The forest is closing over " + place + " — saplings in the sand, vines over the stones.");
            }
        } else {
            if (watcher != null) {
                sim.log(now, EventLog.DAILY, watcher.id, Phrasing.pick(sim, sim.worldMovingOnRng,
                        watcher.firstName + " went looking for " + place + " and could not find it — the forest has swallowed it whole, trees where the camp used to stand. " + Phrasing.subjCap(watcher) + " stood in the green and tried to remember exactly where it had been, and could not.",
                        place + " is gone — swallowed by the forest. " + watcher.firstName + " pushed through the undergrowth to where it should have been and found only trees, and the sound of birds where people used to talk. The camp named it once, and the forest has taken the name back.",
                        "The forest has swallowed " + place + ". " + watcher.firstName + " found the spot by the shape of the ground and nothing else — no stone, no clearing, nothing left to show the camp was ever there. " + Phrasing.subjCap(watcher) + " told the others that evening, and they were quiet.",
                        watcher.firstName + " went to " + place + " for the last time, because there is nothing left to go to — the forest has swallowed the old camp, root and branch. " + Phrasing.subjCap(watcher) + " came back and said so, plainly, and the camp remembered it together."));
            } else {
                sim.log(now, EventLog.DAILY, -1,
                        "The forest has swallowed " + place + " — trees where the camp used to stand, and nothing left to show it was ever there.");
            }
        }
    }

    // ------------------------------------------------------------ watchers

    /** A living awake adult, or null when everyone sleeps. Every
     *  person-attributed line names someone awake — the sleep gate. */
    private Person pickAwakeAdult(Sim sim) {
        List<Person> awake = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.alive && !Realism.small(p) && p.activity != Types.Activity.SLEEP) awake.add(p);
        }
        if (awake.isEmpty()) return null;
        awake.sort((a, b) -> Integer.compare(a.id, b.id));
        return awake.get(sim.worldMovingOnRng.nextInt(awake.size()));
    }

    /** A living awake adult on the beach first, then anyone awake — the
     *  person most likely to have seen a ship or a cliff fall. */
    private Person pickShipWatcher(Sim sim) {
        return pickBeachWatcher(sim);
    }

    private Person pickBeachWatcher(Sim sim) {
        List<Person> onBeach = new ArrayList<>();
        List<Person> awake = new ArrayList<>();
        for (Person p : sim.people) {
            if (!p.alive || Realism.small(p) || p.activity == Types.Activity.SLEEP) continue;
            awake.add(p);
            if (p.location == Types.Place.BEACH) onBeach.add(p);
        }
        List<Person> pool = !onBeach.isEmpty() ? onBeach : awake;
        if (pool.isEmpty()) return null;
        pool.sort((a, b) -> Integer.compare(a.id, b.id));
        return pool.get(sim.worldMovingOnRng.nextInt(pool.size()));
    }

    // ------------------------------------------------------------ person page / front

    /** Lines for a person's page (empty when nothing applies). */
    public String summary(Sim sim, Person p) {
        if (sim == null || p == null) return "";
        StringBuilder sb = new StringBuilder();
        if (p.id == lastShipWatcherId && lastShipMinute >= 0
                && sim.elapsedMinutes - lastShipMinute < 30L * Sim.DAY_MINUTES) {
            sb.append("Saw the last passing ship, day ").append(lastShipMinute / Sim.DAY_MINUTES + 1).append(". ");
        }
        if (p.id == lastNewsHearerId && lastNewsMinute >= 0
                && sim.elapsedMinutes - lastNewsMinute < 30L * Sim.DAY_MINUTES) {
            sb.append("Heard the last news from the mainland. ");
        }
        return sb.toString().trim();
    }

    /** Front-page line about the world moving on — never empty: the
     *  mainland's month alone is always true, and the island is always aging. */
    public String frontLine(Sim sim) {
        StringBuilder sb = new StringBuilder();
        sb.append("The world moves on beyond the island. ");
        sb.append(outsideSeasonLine(sim)).append(" ");
        if (news.isEmpty()) {
            sb.append("No news from the mainland yet — only the sea, and the horizon. ");
        } else {
            sb.append(newsFragments).append(newsFragments == 1 ? " fragment" : " fragments")
                    .append(" of mainland news heard, all of it hearsay. ");
        }
        if (passingShips > 0) {
            sb.append(passingShips).append(passingShips == 1 ? " ship" : " ships")
                    .append(" passed far off without stopping. ");
        }
        sb.append(shoreSummary(sim)).append(" ");
        int lost = placesLost();
        if (lost == 0) {
            sb.append("The island's named places still stand. ");
        } else {
            sb.append(lost).append(lost == 1 ? " named place" : " named places")
                    .append(" lost to the forest or the cliff. ");
        }
        return sb.toString().trim();
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> nw = new ArrayList<>();
        for (NewsFragment f : news) nw.add(f.toJson());
        m.put("news", nw);
        List<Object> sh = new ArrayList<>();
        for (PassingShip s : ships) sh.add(s.toJson());
        m.put("ships", sh);
        List<Object> sc = new ArrayList<>();
        for (ShoreChange c : shoreChanges) sc.add(c.toJson());
        m.put("shoreChanges", sc);
        List<Object> pl = new ArrayList<>();
        for (LostPlace p : places) pl.add(p.toJson());
        m.put("places", pl);
        m.put("lastNewsMinute", lastNewsMinute);
        m.put("lastShipMinute", lastShipMinute);
        m.put("lastShoreMinute", lastShoreMinute);
        m.put("lastPlaceMinute", lastPlaceMinute);
        m.put("lastBeachWidth", lastBeachWidth);
        m.put("lastCollapsesSeen", lastCollapsesSeen);
        m.put("lastTreeCount", lastTreeCount);
        m.put("lastShipWatcherId", lastShipWatcherId);
        m.put("lastNewsHearerId", lastNewsHearerId);
        m.put("newsFragments", newsFragments);
        m.put("warNews", warNews);
        m.put("recoveryNews", recoveryNews);
        m.put("passingShips", passingShips);
        m.put("shipsUnanswered", shipsUnanswered);
        m.put("shoreChangesCount", shoreChangesCount);
        m.put("cliffFallsRecorded", cliffFallsRecorded);
        m.put("placesOvergrown", placesOvergrown);
        m.put("placesSwallowed", placesSwallowed);
        m.put("smokeSightings", smokeSightings);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        news.clear();
        for (Object o : Json.list(m, "news")) {
            if (o instanceof Map) news.add(NewsFragment.fromJson((Map<String, Object>) o));
        }
        ships.clear();
        for (Object o : Json.list(m, "ships")) {
            if (o instanceof Map) ships.add(PassingShip.fromJson((Map<String, Object>) o));
        }
        shoreChanges.clear();
        for (Object o : Json.list(m, "shoreChanges")) {
            if (o instanceof Map) shoreChanges.add(ShoreChange.fromJson((Map<String, Object>) o));
        }
        places.clear();
        for (Object o : Json.list(m, "places")) {
            if (o instanceof Map) places.add(LostPlace.fromJson((Map<String, Object>) o));
        }
        if (places.isEmpty()) seedPlaces(); // older save: the named places still stand
        lastNewsMinute = Json.lng(m, "lastNewsMinute", -100000);
        lastShipMinute = Json.lng(m, "lastShipMinute", -100000);
        lastShoreMinute = Json.lng(m, "lastShoreMinute", -100000);
        lastPlaceMinute = Json.lng(m, "lastPlaceMinute", -100000);
        lastBeachWidth = Json.num(m, "lastBeachWidth", -1);
        lastCollapsesSeen = Json.integer(m, "lastCollapsesSeen", -1);
        lastTreeCount = Json.integer(m, "lastTreeCount", -1);
        lastShipWatcherId = Json.integer(m, "lastShipWatcherId", -1);
        lastNewsHearerId = Json.integer(m, "lastNewsHearerId", -1);
        newsFragments = Json.integer(m, "newsFragments", 0);
        warNews = Json.integer(m, "warNews", 0);
        recoveryNews = Json.integer(m, "recoveryNews", 0);
        passingShips = Json.integer(m, "passingShips", 0);
        shipsUnanswered = Json.integer(m, "shipsUnanswered", 0);
        shoreChangesCount = Json.integer(m, "shoreChangesCount", 0);
        cliffFallsRecorded = Json.integer(m, "cliffFallsRecorded", 0);
        placesOvergrown = Json.integer(m, "placesOvergrown", 0);
        placesSwallowed = Json.integer(m, "placesSwallowed", 0);
        smokeSightings = Json.integer(m, "smokeSightings", 0);
        // Counters follow the records they count when the record exists.
        if (newsFragments == 0 && !news.isEmpty()) newsFragments = news.size();
        if (passingShips == 0 && !ships.isEmpty()) passingShips = ships.size();
        if (shoreChangesCount == 0 && !shoreChanges.isEmpty()) shoreChangesCount = shoreChanges.size();
    }
}

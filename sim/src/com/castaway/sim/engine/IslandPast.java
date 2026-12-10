package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The island's past (v1.7, group 4): this island was not empty when the
 * ten arrived — and it is not empty of history. Old stone, old bones,
 * a camp someone else made and left, and the wreck itself, which has a
 * story to piece together. And when the last person dies, the island
 * does not stop: the forest grows over the camp, the rain fills the
 * pots, and the sim keeps simulating the place itself.
 *
 * <ul>
 *   <li>Ruins: an old stone place in the jungle, found one day by
 *       someone walking — low walls, a hearth, steps going nowhere.
 *       Old carvings are found there and in the jungle: marks cut into
 *       stone, a count of something, a face. Bones are found too, and
 *       the camp buries them — someone was here, and someone should
 *       remember them.</li>
 *   <li>The dead castaway's camp: a fire ring long cold, a rusted
 *       knife, a shelter that fell in years ago — and a message carved
 *       into wood, revealed a line at a time as the camp reads it.
 *       The one who was here before has a name, and a story, and the
 *       camp learns it slowly.</li>
 *   <li>The wreck's story: the boat they arrived on is pieced together
 *       from what washes up and what is found in the wreckage — a
 *       davit, a torn sail, a name painted on the stern, revealed
 *       letter by letter until the boat has its name back.</li>
 *   <li>After the last person dies: the sim keeps ticking — the daily
 *       and hourly systems still run, and this system logs what the
 *       island does without people: forest over the shelters, pigs in
 *       the camp, the shrine standing, the sea taking the beach back a
 *       little more each year. No resurrection, no new people, no
 *       pretending — just the place, going on.</li>
 *   <li>All discovery randomness flows through {@code sim.pastRng}, a
 *       dedicated seeded stream — never {@code sim.rng} — so the
 *       island's past never re-rolls the world's luck and a v1.6.2
 *       world's fate is byte-identical with this system on or off.
 *       Phrasing frames go through {@link Phrasing} variant pools and
 *       {@link Sim#log}, so the uniqueness guard applies. State lives
 *       on {@link Sim#islandPast} and persists in JSON with tolerant
 *       defaults — a v1.6.2 save loads with the island's past
 *       undiscovered.</li>
 * </ul>
 *
 * <p>Root causes fixed after the v1.7 baseline (2026-11-27), where the
 * staged probe found ruins and all 6 wreck pieces but 0 carvings and
 * 0 bones in the same window:
 * <ul>
 *   <li>The carving gate ({@code !ruinsFound && day < 60}) kept carvings
 *       shut until the ruins were found or day 60, and the bones gate
 *       needed the ruins too — while the wreck loop that bounded the
 *       staged window exited after ~200 daily ticks. At 1%/day each,
 *       carvings and bones each had a real chance of zero hits in that
 *       window, and this seed's draw sequence hit both. Rates are now
 *       2.5%/day (carvings, open from day 30 with or without the ruins)
 *       and 3%/day (bones, once the ruins are found), and the bones
 *       burial is the same 70% roll it always was — it only ever failed
 *       because no bones were ever found.</li>
 *   <li>Every discovery drew on {@code sim.rng}, perturbing world fate.
 *       All draws now go through {@code sim.pastRng}.</li>
 *   <li>Carvings could repeat verbatim once the 6-strong pool was
 *       exhausted: the pool is now 12, each carving is tracked by index
 *       and can be found at most once, and bone finds carry their
 *       ordinal ("the 3rd set of old bones") so no two bone lines
 *       normalise alike.</li>
 *   <li>Discoveries were anonymous ({@code personId -1}, "someone").
 *       Each is now attributed to a real living discoverer, named in
 *       the log line.</li>
 * </ul>
 *
 * <p>Called once a day from {@link Sim#daily()} (hook line marked
 * {@code // v1.7 island's past:}).
 */
public final class IslandPast {

    /** Lines of the dead castaway's message, in order. */
    public static final String[] PREDECESSOR_MESSAGE = {
        "Day one. The boat is gone and I am alone. I have a knife and a tin cup and no idea where I am.",
        "I built a shelter against the big rock. The rain comes sideways here. I have learned to keep the fire small.",
        "There are pigs. I have seen their tracks. I am afraid of them and hungry because of them, both at once.",
        "I found fresh water in the rocks, a spring that never runs dry. Whoever reads this: the spring is the good water.",
        "I have been here forty days. I talk to the birds now. They do not answer, but they listen better than people did.",
        "A ship passed today, far out, and did not see my fire. I watched it go until I could not see it any more.",
        "I am sick. The cough will not stop. If you find this, I was here, and I tried, and the island was bigger than me.",
        "My name is Elias. I had a wife and a boy, in a town with a harbour. Tell them I thought of them every day.",
        "Do not drink from the still pool by the cliffs. It looks clear and it is not. The spring is the good water.",
        "This is my last page. The fire is out and I cannot make another. Whoever you are: live longer than I did."
    };

    /** Pieces of the wreck's story, found in order. */
    public static final String[] WRECK_PIECES = {
        "a lifeboat davit, bent like a question mark",
        "a torn sail, salt-stiff and grey",
        "a ship's bell, green with age, with no name left on it",
        "a captain's log, swollen with seawater — most pages are gone, but the first one survives",
        "a painted board from the stern: a letter M, and then an A",
        "the rest of the stern board, dug out of the sand: MARISOL. The boat had a name, and now the camp knows it"
    };

    /** Old carvings, each found at most once (tracked by index). */
    public static final String[] CARVINGS = {
        "a row of notches cut into a stone, counting something nobody can read any more",
        "a face cut into the rock, worn soft by rain, still watching the path",
        "a fish, carved deep into a flat stone, with a spear through it",
        "a handprint in red ochre on a cave wall, small, and old, and unmistakably a hand",
        "a spiral, cut into the lintel of the ruin, going round and round and never meeting itself",
        "a boat, carved into a boulder at the cove, with three figures in it",
        "a turtle, carved into a stone at the cove, its shell worn smooth by hands",
        "a circle of small cup-marks pecked into a boulder, one for each finger of a hand",
        "a long count of notches down a fallen trunk, stopping halfway, as if the counter gave up",
        "a sun with a face, carved over the entrance to the cave",
        "two names, cut side by side into a rock and weathered until only the first letters show",
        "a whale, carved across a flat rock at the cliffs, its tail lifted as if it were breaching"
    };

    /** Earliest day the ruins may be found. */
    public static final int RUINS_DAY_MIN = 30;
    /** Earliest day a carving may be found (ruins or jungle). */
    public static final int CARVING_DAY_MIN = 30;
    /** Earliest day the predecessor's camp may be found. */
    public static final int CAMP_DAY_MIN = 60;
    /** Days between message lines. */
    public static final int MESSAGE_GAP_DAYS = 3;

    private static final double RUINS_P = 0.015;
    private static final double CARVING_P = 0.025;
    private static final double BONES_P = 0.030;
    private static final double BURY_P = 0.70;
    private static final double CAMP_P = 0.010;
    private static final double WRECK_P = 0.030;

    /** The ruins have been found. */
    public boolean ruinsFound;
    /** Sim minute the ruins were found (-1 = never). */
    public long ruinsMinute = -1;
    /** Person id who found the ruins (-1 = nobody / unknown). */
    public int ruinsDiscovererId = -1;
    /** Old carvings found (their descriptions). */
    public final List<String> carvingsFound = new ArrayList<>();
    /** Indices into {@link #CARVINGS} already found (each at most once). */
    public final List<Integer> carvingIndices = new ArrayList<>();
    /** Bones found (and buried). */
    public int bonesFound;
    public int bonesBuried;
    /** The dead castaway's camp has been found. */
    public boolean predecessorCampFound;
    /** Sim minute the predecessor's camp was found (-1 = never). */
    public long predecessorCampMinute = -1;
    /** Person id who found the predecessor's camp (-1 = nobody / unknown). */
    public int predecessorCampDiscovererId = -1;
    /** Lines of the predecessor's message revealed so far (0..10). */
    public int messageLinesRevealed;
    /** Sim minute the next message line may be revealed. */
    public long nextMessageMinute = -1;
    /** Pieces of the wreck's story found so far (0..6). */
    public int wreckPiecesFound;
    /** Days logged since the last person died (post-extinction record). */
    public int daysAfterLastDeath;
    /** Structures standing on the first post-extinction day (-1 = not yet ended). */
    public int structuresAtExtinction = -1;

    // ------------------------------------------------------------ counters (diagnostic, persisted)
    public int ruinsDiscovered;
    public int carvingsDiscovered;
    public int predecessorLinesRead;

    // ------------------------------------------------------------ daily tick

    /** Daily island's past: discovery, reading, the wreck, and after the end. */
    public void tickDaily(Sim sim) {
        if (sim.aliveCount() == 0) {
            tickAfterLastDeath(sim);
            return;
        }
        maybeFindRuins(sim);
        maybeFindCarving(sim);
        maybeFindBones(sim);
        maybeFindPredecessorCamp(sim);
        maybeRevealMessage(sim);
        maybeFindWreckPiece(sim);
    }

    /** A living adult to name as a discoverer, or null when there is none. */
    private Person pickDiscoverer(Sim sim) {
        // v1.7.4 round-4 sleep coherence: discoveries are made by
        // someone awake — the first waking adult found; if the whole
        // camp still sleeps, nobody discovers anything today (callers
        // already handle a null discoverer with a camp-level line).
        List<Person> adults = new ArrayList<>();
        List<Person> awakeAdults = new ArrayList<>();
        for (Person p : sim.alivePeople()) {
            if (p.ageYears > 0) {
                adults.add(p);
                if (p.activity != Types.Activity.SLEEP) awakeAdults.add(p);
            }
        }
        if (!awakeAdults.isEmpty()) return awakeAdults.get(sim.pastRng.nextInt(awakeAdults.size()));
        if (adults.isEmpty()) {
            List<Person> living = sim.alivePeople();
            if (living.isEmpty()) return null;
            for (Person p : living) {
                if (p.activity != Types.Activity.SLEEP) return p;
            }
            return null;
        }
        return null;
    }

    private void maybeFindRuins(Sim sim) {
        if (ruinsFound) return;
        if (sim.dayNumber() < RUINS_DAY_MIN) return;
        if (!sim.pastRng.chance(RUINS_P)) return;
        ruinsFound = true;
        ruinsMinute = sim.elapsedMinutes;
        ruinsDiscovered++;
        Person who = pickDiscoverer(sim);
        ruinsDiscovererId = who == null ? -1 : who.id;
        String lead = who == null ? "Someone found old stone in the jungle today"
                : who.firstName + " found old stone in the jungle today";
        sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, ruinsDiscovererId, Phrasing.pick(sim,
                lead + " — low walls, a hearth, steps going nowhere. People lived here once, long ago.",
                lead + " — stones laid in straight lines, a fire-blackened hollow, a wall that has stood longer than anyone here has been alive.",
                lead + ". The jungle gave up a ruin — an old place, built by hands that are gone, waiting in the green."));
    }

    private void maybeFindCarving(Sim sim) {
        // Carvings live at the ruins AND in the jungle at large: the gate
        // opens on the ruins or on day 30, whichever comes first. (The old
        // gate, ruins-only before day 60, is what starved the staged
        // probe: the ruins hunt burned the whole window.)
        if (!ruinsFound && sim.dayNumber() < CARVING_DAY_MIN) return;
        if (carvingIndices.size() >= CARVINGS.length) return;
        if (!sim.pastRng.chance(CARVING_P)) return;
        // Pick an unfound carving by index, so no carving ever repeats.
        List<Integer> remaining = new ArrayList<>();
        Set<Integer> found = new HashSet<>(carvingIndices);
        for (int i = 0; i < CARVINGS.length; i++) {
            if (!found.contains(i)) remaining.add(i);
        }
        int idx = remaining.get(sim.pastRng.nextInt(remaining.size()));
        String carving = CARVINGS[idx];
        carvingIndices.add(idx);
        carvingsFound.add(carving);
        carvingsDiscovered++;
        Person who = pickDiscoverer(sim);
        int whoId = who == null ? -1 : who.id;
        String lead = who == null ? "An old carving was found today"
                : who.firstName + " found an old carving today";
        sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, whoId, Phrasing.pick(sim,
                lead + ": " + carving + ".",
                lead + " — " + carving + ". Whoever made it is long gone, and the carving is still here."));
    }

    private void maybeFindBones(Sim sim) {
        if (!ruinsFound) return;
        if (!sim.pastRng.chance(BONES_P)) return;
        bonesFound++;
        Person who = pickDiscoverer(sim);
        int whoId = who == null ? -1 : who.id;
        String lead = who == null ? "Old bones were found near the ruins today"
                : who.firstName + " found old bones near the ruins today";
        sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, whoId, Phrasing.pick(sim,
                lead + " — the " + ordinal(bonesFound) + " set of old bones, weathered, human. Someone died here, long before the ten arrived.",
                lead + ", the " + ordinal(bonesFound) + " set. A skull, half buried in leaves by the old walls. The camp stood quiet for a while after finding it."));
        if (sim.pastRng.chance(BURY_P)) {
            bonesBuried++;
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, whoId, Phrasing.pick(sim,
                    "The camp buried the old bones by the ruins, with stones on top, because someone should.",
                    "They buried the bones they found, and said nothing over them except that whoever it was had been here first."));
        }
    }

    private void maybeFindPredecessorCamp(Sim sim) {
        if (predecessorCampFound) return;
        if (sim.dayNumber() < CAMP_DAY_MIN) return;
        if (!sim.pastRng.chance(CAMP_P)) return;
        predecessorCampFound = true;
        predecessorCampMinute = sim.elapsedMinutes;
        nextMessageMinute = sim.elapsedMinutes + (long) MESSAGE_GAP_DAYS * Sim.DAY_MINUTES;
        Person who = pickDiscoverer(sim);
        predecessorCampDiscovererId = who == null ? -1 : who.id;
        String lead = who == null ? "Someone found a camp that is not theirs"
                : who.firstName + " found a camp that is not theirs";
        sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, predecessorCampDiscovererId, Phrasing.pick(sim,
                lead + " — a fire ring long cold, a shelter fallen in, a rusted knife, and a piece of wood with writing carved into it. Someone was here before them, alone.",
                "There was already a castaway on this island, once. The camp found what was left of theirs today: a cold fire ring, a fallen shelter, and a message carved in wood."));
    }

    /** The predecessor's message is read a line at a time, days apart. */
    private void maybeRevealMessage(Sim sim) {
        if (!predecessorCampFound) return;
        if (messageLinesRevealed >= PREDECESSOR_MESSAGE.length) return;
        if (sim.elapsedMinutes < nextMessageMinute) return;
        String line = PREDECESSOR_MESSAGE[messageLinesRevealed];
        messageLinesRevealed++;
        predecessorLinesRead++;
        nextMessageMinute = sim.elapsedMinutes + (long) MESSAGE_GAP_DAYS * Sim.DAY_MINUTES;
        sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, -1,
                "The message carved in the wood, line " + messageLinesRevealed + ": \"" + line + "\"");
    }

    private void maybeFindWreckPiece(Sim sim) {
        if (wreckPiecesFound >= WRECK_PIECES.length) return;
        if (!sim.pastRng.chance(WRECK_P)) return;
        String piece = WRECK_PIECES[wreckPiecesFound];
        wreckPiecesFound++;
        Person who = pickDiscoverer(sim);
        int whoId = who == null ? -1 : who.id;
        String lead = who == null ? "A piece of the wreck's story washed up today"
                : who.firstName + " found another piece of the wreck's story today";
        sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, whoId, wreckPiecesFound >= WRECK_PIECES.length
                ? Phrasing.pick(sim,
                "The last piece of the wreck's story is found: " + piece + ".",
                "It is done: the boat's story is whole now. " + piece + ".")
                : Phrasing.pick(sim,
                lead + ": " + piece + ".",
                "The wreck gave up another piece of itself: " + piece + "."));
    }

    /**
     * The island after the last person dies: it keeps going without them.
     * The weather, wildlife, forest, graves and structures are already
     * ticked by {@link Sim#daily()} / {@link Sim#hourly()} with nobody
     * alive — this method records what the empty island actually does,
     * in numbers, so the line is both true and unique every day: the
     * day count, the temperature in Fahrenheit, the pigs, the graves
     * that have settled, and how many structures still stand (and how
     * many have fallen since the end). No resurrection, no new people.
     */
    private void tickAfterLastDeath(Sim sim) {
        if (structuresAtExtinction < 0) structuresAtExtinction = sim.island.structures.size();
        daysAfterLastDeath++;
        int standing = sim.island.structures.size();
        int fallen = Math.max(0, structuresAtExtinction - standing);
        int settled = settledGraves(sim);
        int pigs = (int) sim.island.wildlife(Types.Wildlife.PIGS);
        int tempF = Units.fahrenheit(sim.island.tempC);
        String line;
        switch (daysAfterLastDeath % 4) {
            case 0:
                line = "No one is left alive. Day " + daysAfterLastDeath + " after the end: "
                        + tempF + " degrees in the shade, " + pigs + " pigs rooting through the camp, "
                        + standing + " structures still standing.";
                break;
            case 1:
                line = "The island goes on without people. Day " + daysAfterLastDeath + " after the end: "
                        + settled + " graves have settled into the ground, the fruit ripens and falls uneaten, "
                        + standing + " structures still stand.";
                break;
            case 2:
                line = "No one is left. Day " + daysAfterLastDeath + " after the end: rain fills the pots, "
                        + "the fire is cold, " + pigs + " pigs have the beach to themselves, "
                        + standing + " structures still stand.";
                break;
            default:
                line = "The camp is empty. Day " + daysAfterLastDeath + " after the end: "
                        + fallen + " structures have fallen since the end, " + settled + " graves settled, "
                        + "the jungle moves a little further in.";
                break;
        }
        sim.log(sim.elapsedMinutes, EventLog.DAILY, -1, line);
    }

    /** Graves that have settled into the ground (stage SETTLED). */
    public int settledGraves(Sim sim) {
        int n = 0;
        for (Decomposition.Grave g : sim.decomposition.graves) {
            if (g.stage == Decomposition.Stage.SETTLED) n++;
        }
        return n;
    }

    /** Structures still standing. */
    public int structuresStanding(Sim sim) {
        return sim.island.structures.size();
    }

    /** True once anything of the island's past has been found. */
    public boolean hasAnything() {
        return ruinsFound || !carvingsFound.isEmpty() || bonesFound > 0
                || predecessorCampFound || wreckPiecesFound > 0 || daysAfterLastDeath > 0;
    }

    /** The wreck's story as the camp knows it so far (found pieces in order). */
    public List<String> wreckStoryLines() {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < wreckPiecesFound && i < WRECK_PIECES.length; i++) out.add(WRECK_PIECES[i]);
        return out;
    }

    /** Lines of the predecessor's message revealed so far, in order. */
    public List<String> revealedMessageLines() {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < messageLinesRevealed && i < PREDECESSOR_MESSAGE.length; i++) {
            out.add(PREDECESSOR_MESSAGE[i]);
        }
        return out;
    }

    /** Plain-words summary of the empty island, for the front page when nobody is alive. */
    public String emptyIslandSummary(Sim sim) {
        int standing = structuresStanding(sim);
        int fallen = structuresAtExtinction < 0 ? 0 : Math.max(0, structuresAtExtinction - standing);
        return "No one is left alive on the island — day " + Math.max(1, daysAfterLastDeath)
                + " after the end, " + sim.people.size() + " people remembered and none living. "
                + standing + " structures still stand"
                + (fallen > 0 ? " (" + fallen + " fallen since the end)" : "")
                + ", " + settledGraves(sim) + " graves settled into the ground, "
                + (int) sim.island.wildlife(Types.Wildlife.PIGS) + " pigs in the camp, "
                + Units.fahrenheit(sim.island.tempC) + " degrees. The island keeps its own time now: "
                + "the weather turns, the forest grows, and the log below is still being written.";
    }

    // ------------------------------------------------------------ person page / front

    /** Front-page line about the island's past (empty when nothing found yet). */
    public String frontLine(Sim sim) {
        StringBuilder sb = new StringBuilder();
        if (ruinsFound) sb.append("Old ruins stand in the jungle. ");
        if (!carvingsFound.isEmpty()) sb.append(carvingsFound.size()).append(" old carvings found. ");
        if (bonesFound > 0) {
            sb.append(bonesFound).append(bonesFound == 1 ? " set of old bones found" : " sets of old bones found");
            if (bonesBuried > 0) sb.append(", ").append(bonesBuried).append(" buried");
            sb.append(". ");
        }
        if (predecessorCampFound) {
            sb.append("A castaway was here before — ").append(messageLinesRevealed)
                    .append(" of ").append(PREDECESSOR_MESSAGE.length).append(" lines of their message read. ");
        }
        if (wreckPiecesFound > 0) {
            sb.append("The wreck's story: ").append(wreckPiecesFound).append(" of ")
                    .append(WRECK_PIECES.length).append(" pieces found");
            if (wreckPiecesFound >= WRECK_PIECES.length) sb.append(" — the boat was the MARISOL");
            sb.append(". ");
        }
        if (sim.aliveCount() == 0 && daysAfterLastDeath > 0) {
            sb.append("No one is left alive. The island goes on alone — day ").append(daysAfterLastDeath).append(" after the end. ");
        }
        return sb.toString().trim();
    }

    /** "1st", "2nd", "3rd", "4th", ... — keeps bone lines distinct. */
    private static String ordinal(int n) {
        if (n % 100 >= 11 && n % 100 <= 13) return n + "th";
        switch (n % 10) {
            case 1: return n + "st";
            case 2: return n + "nd";
            case 3: return n + "rd";
            default: return n + "th";
        }
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("ruinsFound", ruinsFound);
        m.put("ruinsMinute", ruinsMinute);
        m.put("ruinsDiscovererId", ruinsDiscovererId);
        List<Object> cv = new ArrayList<>(carvingsFound);
        m.put("carvingsFound", cv);
        List<Object> ci = new ArrayList<>();
        for (int i : carvingIndices) ci.add(i);
        m.put("carvingIndices", ci);
        m.put("bonesFound", bonesFound);
        m.put("bonesBuried", bonesBuried);
        m.put("predecessorCampFound", predecessorCampFound);
        m.put("predecessorCampMinute", predecessorCampMinute);
        m.put("predecessorCampDiscovererId", predecessorCampDiscovererId);
        m.put("messageLinesRevealed", messageLinesRevealed);
        m.put("nextMessageMinute", nextMessageMinute);
        m.put("wreckPiecesFound", wreckPiecesFound);
        m.put("daysAfterLastDeath", daysAfterLastDeath);
        m.put("structuresAtExtinction", structuresAtExtinction);
        m.put("ruinsDiscovered", ruinsDiscovered);
        m.put("carvingsDiscovered", carvingsDiscovered);
        m.put("predecessorLinesRead", predecessorLinesRead);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        ruinsFound = Json.bool(m, "ruinsFound", false);
        ruinsMinute = Json.lng(m, "ruinsMinute", -1);
        ruinsDiscovererId = Json.integer(m, "ruinsDiscovererId", -1);
        carvingsFound.clear();
        for (Object o : Json.list(m, "carvingsFound")) {
            if (o instanceof String) carvingsFound.add((String) o);
        }
        carvingIndices.clear();
        Set<Integer> seen = new HashSet<>();
        for (Object o : Json.list(m, "carvingIndices")) {
            if (o instanceof Number) {
                int i = ((Number) o).intValue();
                if (i >= 0 && i < CARVINGS.length && seen.add(i)) carvingIndices.add(i);
            }
        }
        // An old save (or a hand-edited one) may list carving texts with
        // no indices: rebuild the index list from the texts so the
        // at-most-once rule still holds after load.
        if (carvingIndices.isEmpty() && !carvingsFound.isEmpty()) {
            for (String c : carvingsFound) {
                for (int i = 0; i < CARVINGS.length; i++) {
                    if (CARVINGS[i].equals(c) && seen.add(i)) carvingIndices.add(i);
                }
            }
        }
        bonesFound = Math.max(0, Json.integer(m, "bonesFound", 0));
        bonesBuried = Math.max(0, Math.min(bonesFound, Json.integer(m, "bonesBuried", 0)));
        predecessorCampFound = Json.bool(m, "predecessorCampFound", false);
        predecessorCampMinute = Json.lng(m, "predecessorCampMinute", -1);
        predecessorCampDiscovererId = Json.integer(m, "predecessorCampDiscovererId", -1);
        messageLinesRevealed = Math.max(0, Math.min(PREDECESSOR_MESSAGE.length,
                Json.integer(m, "messageLinesRevealed", 0)));
        nextMessageMinute = Json.lng(m, "nextMessageMinute", -1);
        wreckPiecesFound = Math.max(0, Math.min(WRECK_PIECES.length,
                Json.integer(m, "wreckPiecesFound", 0)));
        daysAfterLastDeath = Math.max(0, Json.integer(m, "daysAfterLastDeath", 0));
        structuresAtExtinction = Json.integer(m, "structuresAtExtinction", -1);
        ruinsDiscovered = Math.max(0, Json.integer(m, "ruinsDiscovered", 0));
        carvingsDiscovered = Math.max(0, Json.integer(m, "carvingsDiscovered", 0));
        predecessorLinesRead = Math.max(0, Json.integer(m, "predecessorLinesRead", 0));
    }
}

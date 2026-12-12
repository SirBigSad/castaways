package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.9 group 4 — Sea's depths and sky's script: the deep sea and the
 * sky as systems, and the sky as a written record.
 *
 * <p>DEEP SEA. The water beyond the reef is a place the camp watches
 * but never owns:
 * <ul>
 *   <li>whale spouts — a spout far out, seen from the beach, a rare
 *       morning sighting (camp-level, never attributed);</li>
 *   <li>something large below the boats — a shadow, a shape under a
 *       fishing canoe, never fully seen, never named with certainty;
 *       it comes and goes and is never chased;</li>
 *   <li>deep wrecks — a wreck sighted in deep water on a seeded
 *       schedule (first 60-300 days, then every 200-500). On the
 *       sighting day the camp decides: someone dives, at risk, or the
 *       wreck is left alone. A dive is rare (30% on the sighting day)
 *       and brings back only a keepsake — a brass bell, a compass, a
 *       carved figurehead — a display-only relic with no mechanical
 *       benefit, never a meal, never a tool, never a free resource.
 *       A dive can injure, rarely (15%): a cut or a bruise through
 *       the EXISTING injury system ({@link BodyCondition}), never a
 *       new death cause, never a new death path;</li>
 *   <li>strange catches — a fisher brings in something odd (a
 *       two-tailed fish, a deep fish pale as milk, a sealed bottle
 *       with a letter in a language nobody knows). It is looked at,
 *       talked about, and thrown back or kept as a curiosity. It is
 *       never eaten and never counted as food.</li>
 * </ul>
 *
 * <p>SKY AS RECORD. The sky is the camp's calendar and its history
 * book, read-only where another group owns the sky:
 * <ul>
 *   <li>aurorae — lights in the night sky nobody can name, seen only
 *       on dark-moon nights, recorded as morning observations;</li>
 *   <li>strange stars — a new star that stays for weeks (14-35
 *       nights), named by the camp, watched, argued over, and missed
 *       when it goes. This is NOT SkyTime's comet: a star has no tail
 *       and does not move against the fixed stars. Comets stay
 *       SkyTime's; this group only reads them for the Codex page;</li>
 *   <li>eclipses as written history — SkyTime owns the eclipse
 *       schedule and fires the eclipse itself; this group READS
 *       {@link SkyTime#lastEclipseDay} / {@link SkyTime#lastEclipseKind}
 *       and writes the colony's interpretation as a permanent
 *       chronicle entry. The entry goes through the existing archive
 *       path: it is logged {@link EventLog#MILESTONE}, a permanent
 *       category ({@link EventLog#isPermanentCategory}), so it stays
 *       full-text in the chronicle forever and is never folded away
 *       by {@link EventLog#compactOld} into the {@link LogArchive}
 *       day summaries the way everyday entries are. No archive logic
 *       is duplicated here — the interpretation is also kept in this
 *       group's own persisted list so the Codex page can render the
 *       written history directly.</li>
 * </ul>
 *
 * <p>Balance: near-neutral by construction. No free resources (relics
 * and strange catches are display-only), no new death paths, no stat
 * changes except a dive injury through the existing injury system and
 * a trivial +1.0 swimming practice for a completed dive. All chance
 * rolls AND all phrasing variant picks flow through
 * {@code sim.seaSkyRng}, a dedicated stream seeded from the world
 * seed, so this group never re-rolls the world's luck. The phrasing
 * picks deliberately do NOT use the shared {@code aliveRng} stream,
 * against the usual convention: {@code aliveRng} is not purely
 * display in this codebase — its draws gate dialogue, and dialogue
 * moves mutual affinity by &plusmn;0.5 and plants kindness memories
 * ({@link Aliveness#applyDialogueEffects}), which feed back into
 * Agent decisions and survival. The first version of this group
 * picked on {@code aliveRng} and the 10-seed balance check failed
 * (365d founders mean 4.60 vs the 5.30 v1.8.13 reference, same seeds
 * with the gate off) with ZERO dives on the worst seeds — the loss
 * came entirely through the aliveRng/dialogue channel (world-rng
 * state first diverges on day 11 of seed 7, first death diverges
 * day 23). With picks on the group's own stream the A/B is exact:
 * same 10 seeds, same death lists, 365d founders mean 5.30 with the
 * group on and off. The shared used-line sets are still honoured
 * ({@link Phrasing#pick} scans them), so the 7-day no-repeat rule
 * still holds; only the random start comes from the group's stream.
 * State lives on {@link Sim#seaSky} and persists in JSON with
 * tolerant defaults — a v1.8.13 save loads with the sea and sky
 * unstarted.
 *
 * <p>Called once a day from {@link Sim#dispatchDaytimeSystems} at
 * daytime slot 17. Every line this group writes is either camp-level
 * (-1) or attributed to a person checked awake at tick time; night
 * phenomena are morning observations ("last night ..."), never
 * attributed to a sleeper.
 */
public final class SeaSky {

    // ------------------------------------------------------------ tuning
    /** Whale spout sighting: daily chance, calm enough to see far out. */
    static final double WHALE_DAILY_CHANCE = 0.012;
    /** Something large below the boats: daily chance, calm water only. */
    static final double DEEP_SHAPE_DAILY_CHANCE = 0.008;
    /** Aurora: daily chance, dark-moon nights only. */
    static final double AURORA_DAILY_CHANCE = 0.01;
    /** Strange catch: daily chance a fisher brings in something odd. */
    static final double STRANGE_CATCH_DAILY_CHANCE = 0.01;
    /** First deep wreck: 60-300 days in. Gap after one: 200-500 days. */
    static final int FIRST_WRECK_MIN = 60;
    static final int FIRST_WRECK_SPAN = 240;
    static final int WRECK_GAP_MIN = 200;
    static final int WRECK_GAP_SPAN = 300;
    /** Chance the camp dives a newly sighted wreck (same day only). */
    static final double DIVE_CHANCE = 0.30;
    /** Chance a dive ends injured (cut or bruise, existing system). */
    static final double DIVE_INJURY_CHANCE = 0.15;
    /** Swimming practice gained by a completed dive. */
    static final double DIVE_SWIM_GAIN = 1.0;
    /** First strange star: 90-240 days in. Gap after one: 300-700 days. */
    static final int FIRST_STAR_MIN = 90;
    static final int FIRST_STAR_SPAN = 150;
    static final int STAR_GAP_MIN = 300;
    static final int STAR_GAP_SPAN = 400;
    /** A strange star stays 14-35 nights. */
    static final int STAR_NIGHTS_MIN = 14;
    static final int STAR_NIGHTS_SPAN = 22;
    /** Moon illumination below which an aurora can be seen. */
    static final double AURORA_DARK_MOON = 0.3;

    // ------------------------------------------------------------ records

    /** One deep wreck: what it looked like, how deep, what came of it. */
    public static final class Wreck {
        public String kind;
        public int depthFathoms;
        public long day;
        public boolean dived;
        public int diverId = -1;
        public String relic = "";
        public boolean injured;

        public Wreck(String kind, int depthFathoms, long day) {
            this.kind = kind;
            this.depthFathoms = depthFathoms;
            this.day = day;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("kind", kind);
            m.put("depthFathoms", depthFathoms);
            m.put("day", day);
            m.put("dived", dived);
            m.put("diver", diverId);
            m.put("relic", relic);
            m.put("injured", injured);
            return m;
        }

        public static Wreck fromJson(Map<String, Object> m) {
            Wreck w = new Wreck(Json.str(m, "kind", "a wreck"),
                    Json.integer(m, "depthFathoms", 15), Json.lng(m, "day", 0));
            w.dived = Json.bool(m, "dived", false);
            w.diverId = Json.integer(m, "diver", -1);
            w.relic = Json.str(m, "relic", "");
            w.injured = Json.bool(m, "injured", false);
            return w;
        }
    }

    /** One strange star: its name, when it appeared, how long it stayed. */
    public static final class StarRecord {
        public String name;
        public long startDay;
        public int nightsSeen;

        public StarRecord(String name, long startDay, int nightsSeen) {
            this.name = name;
            this.startDay = startDay;
            this.nightsSeen = nightsSeen;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("name", name);
            m.put("startDay", startDay);
            m.put("nightsSeen", nightsSeen);
            return m;
        }

        public static StarRecord fromJson(Map<String, Object> m) {
            return new StarRecord(Json.str(m, "name", "a strange star"),
                    Json.lng(m, "startDay", 0), Json.integer(m, "nightsSeen", 0));
        }
    }

    /** One eclipse, as the colony wrote it down: kind, day, interpretation. */
    public static final class EclipseNote {
        public String kind;
        public long day;
        public String interpretation;

        public EclipseNote(String kind, long day, String interpretation) {
            this.kind = kind;
            this.day = day;
            this.interpretation = interpretation;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("kind", kind);
            m.put("day", day);
            m.put("interpretation", interpretation);
            return m;
        }

        public static EclipseNote fromJson(Map<String, Object> m) {
            return new EclipseNote(Json.str(m, "kind", "lunar"),
                    Json.lng(m, "day", 0), Json.str(m, "interpretation", ""));
        }
    }

    /** One strange catch: what it was, who brought it in, when. */
    public static final class StrangeCatch {
        public String kind;
        public int finderId;
        public long day;

        public StrangeCatch(String kind, int finderId, long day) {
            this.kind = kind;
            this.finderId = finderId;
            this.day = day;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("kind", kind);
            m.put("finder", finderId);
            m.put("day", day);
            return m;
        }

        public static StrangeCatch fromJson(Map<String, Object> m) {
            return new StrangeCatch(Json.str(m, "kind", "something strange"),
                    Json.integer(m, "finder", -1), Json.lng(m, "day", 0));
        }
    }

    /** One relic brought up from a wreck: what it is, who dived for it, when. */
    public static final class Relic {
        public String name;
        public int diverId;
        public long day;

        public Relic(String name, int diverId, long day) {
            this.name = name;
            this.diverId = diverId;
            this.day = day;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("name", name);
            m.put("diver", diverId);
            m.put("day", day);
            return m;
        }

        public static Relic fromJson(Map<String, Object> m) {
            return new Relic(Json.str(m, "name", "a relic"),
                    Json.integer(m, "diver", -1), Json.lng(m, "day", 0));
        }
    }

    // ------------------------------------------------------------ state
    /** Days a whale spout was seen far out (day numbers, oldest first). */
    public final List<Long> whaleDays = new ArrayList<>();
    /** Days something large was seen below the boats (day numbers). */
    public final List<Long> deepShapeDays = new ArrayList<>();
    /** Days an aurora was seen (day numbers). */
    public final List<Long> auroraDays = new ArrayList<>();
    /** Deep wrecks sighted, oldest first. */
    public final List<Wreck> wrecks = new ArrayList<>();
    /** Relics brought up from wrecks, oldest first. */
    public final List<Relic> relics = new ArrayList<>();
    /** Strange catches, oldest first. */
    public final List<StrangeCatch> strangeCatches = new ArrayList<>();
    /** Strange stars seen, oldest first. */
    public final List<StarRecord> stars = new ArrayList<>();
    /** Eclipses as the colony interpreted them, oldest first. */
    public final List<EclipseNote> eclipseNotes = new ArrayList<>();

    /** Schedules (day numbers, -1 = unscheduled). */
    public long nextWreckDay = -1;
    public long nextStarDay = -1;
    /** The strange star now in the sky, if any. */
    public boolean starVisible;
    public String starName = "";
    public long starStartDay = -1;
    public int starNightsLeft;
    public int starNightsSeen;
    /** Last eclipse day already interpreted (-1 = none yet). */
    public long lastEclipseInterpretedDay = -1;
    /** Last diver, for the person page. */
    public int lastDiverId = -1;
    /** Last strange-catch finder, for the person page. */
    public int lastCatchFinderId = -1;

    // ------------------------------------------------------------ counters (diagnostic, persisted)
    public int whaleSpouts;
    public int deepShapes;
    public int wrecksSighted;
    public int dives;
    public int diveInjuries;
    public int relicsFound;
    public int strangeCatchCount;
    public int aurorae;
    public int starsSeen;
    public int eclipsesInterpreted;

    // ------------------------------------------------------------ daily tick

    /** Once a day at daytime slot 17. */
    public void tickDaily(Sim sim) {
        int day = sim.dayNumber();
        ensureScheduled(sim, day);
        maybeWhale(sim, day);
        maybeDeepShape(sim, day);
        maybeWreckDay(sim, day);
        maybeAurora(sim, day);
        maybeStarAppears(sim, day);
        trackStar(sim, day);
        maybeStrangeCatch(sim, day);
        maybeEclipseInterpretation(sim, day);
    }

    /** First tick: roll every schedule from the dedicated stream, so a
     *  run's deep sea and sky are fixed by its seed. */
    private void ensureScheduled(Sim sim, int day) {
        if (nextWreckDay < 0) nextWreckDay = day + FIRST_WRECK_MIN + sim.seaSkyRng.nextInt(FIRST_WRECK_SPAN);
        if (nextStarDay < 0) nextStarDay = day + FIRST_STAR_MIN + sim.seaSkyRng.nextInt(FIRST_STAR_SPAN);
    }

    // ------------------------------------------------------------ deep sea: whale + shape

    private void maybeWhale(Sim sim, int day) {
        if (Ocean.seaState(sim) > 3) return;
        if (!sim.seaSkyRng.chance(WHALE_DAILY_CHANCE)) return;
        whaleSpouts++;
        whaleDays.add((long) day);
        sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, -1, Phrasing.pickLog(sim, sim.seaSkyRng,
                "Far out past the reef, a whale blew — a tall spout of white, hanging in the air a moment, then gone. The sea out there is bigger than the camp's part of it.",
                "A whale's spout showed far out this morning, a plume of spray against the horizon, there and gone before anyone could point properly.",
                "Someone saw a whale blow beyond the reef today — a spout of water thrown up high, and then the sea flat again, as if nothing had been there.",
                "Far out, a whale spouted: white water rising and falling in the distance, the biggest thing the camp has seen in months, and it never came closer.",
                "A spout on the horizon this morning, tall and white — a whale, out in the deep water, going about its own business far from the island.",
                "The deep sea announced itself today: a whale's spout far out past the reef, a brief white fountain, and then only the empty sea again."));
    }

    /** Staged entry (also used by the probe): a whale spout is seen now. */
    public void forceWhale(Sim sim) {
        whaleSpouts++;
        whaleDays.add((long) sim.dayNumber());
        sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, -1,
                "Far out past the reef, a whale blew — a tall spout of white, hanging in the air a moment, then gone.");
    }

    private void maybeDeepShape(Sim sim, int day) {
        if (Ocean.seaState(sim) > 2) return;
        if (!sim.seaSkyRng.chance(DEEP_SHAPE_DAILY_CHANCE)) return;
        deepShapes++;
        deepShapeDays.add((long) day);
        sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, -1, Phrasing.pickLog(sim, sim.seaSkyRng,
                "Under the fishing canoe today, something large moved in the deep water — a shadow longer than the boat, sliding past below, never surfacing, never seen whole.",
                "A shape passed under the boats in the clear water, big and slow, and nobody got a good look at it. It was gone before anyone could say what it was.",
                "Something large is down there. A shadow moved beneath the fishing canoe, longer than a man, and sank back into the blue without ever breaking the surface.",
                "The fishermen came back quiet today: something huge had passed under their canoe in the deep water, a shape and nothing more, and it had not hurried at all.",
                "In the calm water off the reef, a great shadow slid underneath the boat and was gone. Whatever it was, it was bigger than anything the camp has caught.",
                "A shape below the boats — dark, slow, and long — crossed under the canoe and vanished into the deep. Nobody saw a head, or a tail, or an eye. Only the shape."));
    }

    /** Staged entry (also used by the probe): something large is seen below the boats now. */
    public void forceDeepShape(Sim sim) {
        deepShapes++;
        deepShapeDays.add((long) sim.dayNumber());
        sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, -1,
                "Under the fishing canoe today, something large moved in the deep water — a shadow longer than the boat, sliding past below, never surfacing, never seen whole.");
    }

    // ------------------------------------------------------------ deep wrecks

    private void maybeWreckDay(Sim sim, int day) {
        if (day != nextWreckDay) return;
        nextWreckDay = day + WRECK_GAP_MIN + sim.seaSkyRng.nextInt(WRECK_GAP_SPAN);
        sightDeepWreck(sim, day);
    }

    /** Staged entry (also used by the probe): a wreck is sighted in deep water now.
     *  The camp decides the same day: dive, at risk, or leave it alone. */
    public Wreck sightDeepWreck(Sim sim, int day) {
        String kind = Phrasing.pick(sim, sim.seaSkyRng,
                "a three-masted ship, lying on her side",
                "a hull with a broken mast, sails gone",
                "a canoe larger than any the camp has seen, sunk whole",
                "a ship with her sails still set below the water",
                "a wreck with a high stern and a carved rail, half-buried in sand",
                "a small ship, stove in at the bow, resting on the reef's edge");
        int depth = 12 + sim.seaSkyRng.nextInt(19);
        Wreck wreck = new Wreck(kind, depth, day);
        wrecks.add(wreck);
        wrecksSighted = wrecks.size();
        sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, -1, Phrasing.pickLog(sim, sim.seaSkyRng,
                "In the clear water beyond the reef, a wreck lies in " + depth + " fathoms — " + kind + ". It has been down there a long time, and the camp has to decide whether anyone goes down to it.",
                "A wreck has been found in the deep water: " + kind + ", in " + depth + " fathoms, her timbers green with weed. Diving to her would be dangerous, and leaving her alone would be easy.",
                "The fishermen found a wreck today, in " + depth + " fathoms past the reef — " + kind + ". Nobody knows what she carried, or who sailed her, or how she came to be there.",
                "Deep water keeps its dead: a wreck lies out there in " + depth + " fathoms, " + kind + ", and the camp stands on the beach arguing about whether it is worth a dive.",
                "A wreck in the deep water — " + kind + ", " + depth + " fathoms down. The sea has had her for years, and the sea does not give things back cheaply.",
                "They have found a wreck beyond the reef, " + depth + " fathoms down: " + kind + ". It is the first wreck anyone has seen whole, and the camp cannot stop looking at it."));
        if (sim.seaSkyRng.chance(DIVE_CHANCE)) {
            diveWreck(sim, wreck);
        } else {
            sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, -1, Phrasing.pickLog(sim, sim.seaSkyRng,
                    "Nobody dived the wreck today. " + depth + " fathoms is a long way down on one breath, and the camp decided the wreck could keep its secrets.",
                    "The wreck was left alone. It lies in " + depth + " fathoms, and no one in camp was willing to stake a life on what might be down there.",
                    "They marked where the wreck lies and left it. A dive in " + depth + " fathoms, with nothing but lungs and a rope, is a risk the camp would not take today.",
                    "No diver went down. The wreck stays where the sea put it, in " + depth + " fathoms, and the camp went back to the work that feeds them."));
        }
        return wreck;
    }

    /** Staged entry (also used by the probe): the camp's best swimmer dives a wreck now. */
    public void diveWreck(Sim sim, Wreck wreck) {
        Person diver = bestSwimmer(sim);
        if (diver == null || wreck.dived) return;
        Person helper = bestHelper(sim, diver);
        wreck.dived = true;
        wreck.diverId = diver.id;
        lastDiverId = diver.id;
        dives++;
        diver.practice(Types.Skill.SWIMMING, DIVE_SWIM_GAIN, sim.elapsedMinutes);
        long now = sim.elapsedMinutes;
        String helperName = helper == null ? null : helper.firstName;
        if (sim.seaSkyRng.chance(DIVE_INJURY_CHANCE)) {
            // Rarely, the dive injures — through the EXISTING injury
            // system only: a cut or a bruise, never a new death cause.
            boolean cut = sim.seaSkyRng.chance(0.5);
            BodyPart part = sim.seaSkyRng.chance(0.5) ? BodyPart.SHIN_RIGHT : BodyPart.HAND_LEFT;
            double severity = 15 + sim.seaSkyRng.nextInt(21);
            diver.body.addCondition(new BodyCondition(
                    cut ? Types.ConditionType.CUT : Types.ConditionType.BRUISE,
                    part, severity, now, "hurt diving the deep wreck"));
            wreck.injured = true;
            diveInjuries++;
            String wound = cut ? "a cut on " + Phrasing.poss(diver) + " " + part.displayName
                    : "a bad bruise on " + Phrasing.poss(diver) + " " + part.displayName;
            String helped = helperName == null ? "" : helperName + " hauled on the rope and dragged " + Phrasing.obj(diver) + " back over the side, and ";
            sim.log(now, EventLog.HEALTH, diver.id, Phrasing.pickLog(sim, sim.seaSkyRng,
                    diver.firstName + " dived the wreck in " + wreck.depthFathoms + " fathoms and came up too fast against a broken timber, with " + wound + ". " + helped + Phrasing.subjCap(diver) + " will be favouring it for days, and the camp will be watching it close.",
                    "The dive went wrong for " + diver.firstName + ": " + Phrasing.subj(diver) + " came up from the wreck with " + wound + ", and " + (helperName == null ? "nobody was close enough to help at once" : helperName + " was there to haul " + Phrasing.obj(diver) + " out") + ". " + Phrasing.subjCap(diver) + " is out of the water now, hurt and shaking, and the dive is over.",
                    diver.firstName + " went down to the wreck and found a jagged edge in the dark water — " + wound + ". " + (helperName == null ? Phrasing.subjCap(diver) + " got " + Phrasing.refl(diver) + " back to the boat alone, bleeding into the bilge" : helperName + " pulled " + Phrasing.obj(diver) + " up by the rope, and " + Phrasing.subj(diver) + " lay in the bottom of the canoe holding " + Phrasing.poss(diver) + " " + part.displayName) + ", and the wound will ache for days yet.",
                    "Diving the wreck cost " + diver.firstName + " " + wound + " — a broken spar under the water caught " + Phrasing.obj(diver) + " on the way up. " + (helperName == null ? "Nobody saw it happen until " + Phrasing.subj(diver) + " surfaced, gasping" : helperName + " had the rope and hauled " + Phrasing.obj(diver) + " in before it got worse") + ", and now " + Phrasing.subj(diver) + " sits on the beach with the wound bound, and the wreck keeps the rest of what it holds."));
            return;
        }
        String relicName = Phrasing.pick(sim, sim.seaSkyRng,
                "a brass bell, green with the sea but still whole",
                "a ship's compass in a brass case, its needle stuck",
                "a carved wooden figurehead, a woman with her arms out",
                "a sailor's knife with a bone handle",
                "a length of chain, heavy and rusted through",
                "a waterlogged chest, empty but for sand");
        wreck.relic = relicName;
        relics.add(new Relic(relicName, diver.id, sim.dayNumber()));
        relicsFound = relics.size();
        sim.log(now, EventLog.DISCOVERY, -1, Phrasing.pickLog(sim, sim.seaSkyRng,
                diver.firstName + " dived the wreck in " + wreck.depthFathoms + " fathoms, went down on one breath with a rope round " + Phrasing.poss(diver) + " waist, and came back up with " + relicName + ". " + (helperName == null ? "Nobody held the rope; " + Phrasing.subj(diver) + " did it alone" : helperName + " held the rope the whole time, and hauled when " + diver.firstName + " tugged twice") + ". The relic sits by the fire now, and nobody knows what it is worth — only that it came from the deep.",
                "The dive worked. " + diver.firstName + " went down to the wreck, " + wreck.depthFathoms + " fathoms under, and surfaced with " + relicName + " in " + Phrasing.poss(diver) + " hands. " + (helperName == null ? Phrasing.subjCap(diver) + " had gone down alone, and came up grinning" : helperName + " was on the rope, and the two of them got the relic aboard without dropping it back into the blue") + ". It is worth nothing the camp can eat — but it is theirs now, and it came from the deep sea.",
                diver.firstName + " dived the wreck and lived to tell it: " + wreck.depthFathoms + " fathoms down, dark water, a hand on the hull, and then up again with " + relicName + ". " + (helperName == null ? "There was no one on the rope — " + Phrasing.subj(diver) + " trusted " + Phrasing.poss(diver) + " own lungs" : helperName + " kept the rope taut and pulled " + Phrasing.obj(diver) + " up the moment " + Phrasing.subj(diver) + " signalled") + ", and the camp gathered round to look at what the deep had given up.",
                "One breath, " + wreck.depthFathoms + " fathoms, and a wreck: " + diver.firstName + " went down and came back with " + relicName + ". " + (helperName == null ? Phrasing.subjCap(diver) + " did it without a rope-holder, which nobody recommends" : helperName + " held the rope and counted the seconds until " + diver.firstName + " broke the surface again") + ". The relic is kept by the fire — a thing from another ship, another life, now part of this camp's story."));
    }

    /** Best swimmer among living awake adults (lowest id wins a tie), or null. */
    private Person bestSwimmer(Sim sim) {
        Person best = null;
        double bestSkill = -1;
        for (Person p : sim.people) {
            if (!p.alive || Realism.young(p) || p.activity == Types.Activity.SLEEP) continue;
            double s = p.skill(Types.Skill.SWIMMING);
            if (best == null || s > bestSkill) { best = p; bestSkill = s; }
        }
        return best;
    }

    /** Another awake adult to hold the rope (lowest id), or null. */
    private Person bestHelper(Sim sim, Person diver) {
        for (Person p : sim.people) {
            if (p.alive && !Realism.small(p) && p.id != diver.id && p.activity != Types.Activity.SLEEP) return p;
        }
        return null;
    }

    // ------------------------------------------------------------ sky: aurora

    private void maybeAurora(Sim sim, int day) {
        if (Moon.illumination(sim) >= AURORA_DARK_MOON) return;
        if (!sim.seaSkyRng.chance(AURORA_DAILY_CHANCE)) return;
        aurorae++;
        auroraDays.add((long) day);
        sim.log(sim.elapsedMinutes, EventLog.WEATHER, -1, Phrasing.pickLog(sim, sim.seaSkyRng,
                "Last night the sky burned. Green light moved over the northern sea like slow fire, in curtains and ribbons, and nobody in camp had ever seen the sky do that before.",
                "The northern sky was lit last night — green and gold light, shifting and rippling over the water, silent as smoke. The camp stood on the beach and watched until it faded.",
                "Lights in the sky last night, green as new leaves, waving over the far sea. No moon to outshine them, and no one could say what they were — only that the sky had put on a show.",
                "Last night the sky over the northern horizon glowed green and moved, like a curtain in a wind nobody could feel. The camp has no word for it yet.",
                "An aurora, though nobody here knows the word: green light rippling across the dark sky last night, over the sea, beautiful and a little frightening, and gone by morning.",
                "The sky caught fire last night, green and silent, over the water to the north. It moved like something alive, and the camp watched it until the dark took it back."));
    }

    /** Staged entry (also used by the probe): an aurora is seen now. */
    public void forceAurora(Sim sim) {
        aurorae++;
        auroraDays.add((long) sim.dayNumber());
        sim.log(sim.elapsedMinutes, EventLog.WEATHER, -1,
                "Last night the sky burned. Green light moved over the northern sea like slow fire, in curtains and ribbons, and nobody in camp had ever seen the sky do that before.");
    }

    // ------------------------------------------------------------ sky: strange stars

    private void maybeStarAppears(Sim sim, int day) {
        if (starVisible) return;
        if (day != nextStarDay) return;
        nextStarDay = day + STAR_GAP_MIN + sim.seaSkyRng.nextInt(STAR_GAP_SPAN);
        starVisible = true;
        starStartDay = day;
        starNightsLeft = STAR_NIGHTS_MIN + sim.seaSkyRng.nextInt(STAR_NIGHTS_SPAN);
        starNightsSeen = 0;
        starName = Phrasing.pick(sim, sim.seaSkyRng,
                "the Stranger Star", "the Unmoving Star", "the Steady Star",
                "the Lone Star", "the Watcher Star", "the Pale Star",
                "the High Star", "the New Star");
        starsSeen++;
        sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, -1, Phrasing.pickLog(sim, sim.seaSkyRng,
                "Last night a new star appeared — " + starName + ", bright and steady, where no star was before. It has no tail, like a comet, and it does not move against the others. The camp has named it, and now they watch it.",
                "There is a new star in the sky. It showed itself last night, " + starName + ", and it stays put among the old stars, bright as any of them. Nobody knows how long it will stay.",
                "A star that was not there the night before now hangs over the island — the camp calls it " + starName + ". It is not a comet: no tail, no movement, just a new light that was not there yesterday.",
                "Last night the sky gained a star. " + starName + ", the camp calls it, because it appeared from nowhere and sits there, steady, as if it had always been there and they had only just noticed.",
                "A new star, " + starName + ", burned in the sky last night where the charts of memory say there should be nothing. It is brighter than the stars around it, and it does not wander.",
                "The camp found a new star last night and named it " + starName + ". It stays in one place, night after night, which is stranger than any comet — comets at least move."));
        stars.add(new StarRecord(starName, day, 0));
    }

    /** Staged entry (also used by the probe): a strange star appears now. */
    public void forceStrangeStar(Sim sim) {
        if (starVisible) return;
        starVisible = true;
        starStartDay = sim.dayNumber();
        starNightsLeft = STAR_NIGHTS_MIN + sim.seaSkyRng.nextInt(STAR_NIGHTS_SPAN);
        starNightsSeen = 0;
        starName = "the Stranger Star";
        starsSeen++;
        stars.add(new StarRecord(starName, sim.dayNumber(), 0));
        sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, -1,
                "Last night a new star appeared — " + starName + ", bright and steady, where no star was before. It has no tail, like a comet, and it does not move against the others.");
    }

    /** Count the star's nights; a line every seventh night, a farewell on the last. */
    private void trackStar(Sim sim, int day) {
        if (!starVisible) return;
        starNightsLeft--;
        starNightsSeen++;
        if (!stars.isEmpty()) stars.get(stars.size() - 1).nightsSeen = starNightsSeen;
        if (starNightsLeft <= 0) {
            starVisible = false;
            sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, -1, Phrasing.pickLog(sim, sim.seaSkyRng,
                    starName + " is gone this morning — last night it was a faint point, and now the sky is back to the stars the camp has always known. It stayed " + starNightsSeen + " nights.",
                    "The new star has left. " + starName + " hung over the island for " + starNightsSeen + " nights and then thinned to nothing, and the sky looks emptier for it.",
                    "No new star last night. " + starName + " came, it stayed " + starNightsSeen + " nights, and it left without saying why it came.",
                    starName + " has faded out. The camp kept watch for " + starNightsSeen + " nights, and now the sky is the old sky again."));
            return;
        }
        if (starNightsSeen % 7 == 0) {
            sim.logIfPresent(sim.elapsedMinutes, EventLog.DISCOVERY, -1, Phrasing.pickLogOrNull(sim, sim.seaSkyRng,
                    starName + " is still there — " + starNightsSeen + " nights now, steady as ever, and the camp checks on it the way you check on a neighbour.",
                    "Night " + starNightsSeen + " of the new star. " + starName + " has not moved, has not dimmed, and the arguments about what it means have not settled either.",
                    "Still " + starName + ", " + starNightsSeen + " nights in. Some say it is a good sign, some say a warning, and most just like looking at it.",
                    "The strange star holds, " + starNightsSeen + " nights now. " + starName + " burns on, patient as stone, while the camp gets used to a sky with one more light in it."));
        }
    }

    // ------------------------------------------------------------ sky: strange catches

    private void maybeStrangeCatch(Sim sim, int day) {
        if (!sim.seaSkyRng.chance(STRANGE_CATCH_DAILY_CHANCE)) return;
        Person finder = randomAwakeAdult(sim);
        if (finder == null) return;
        recordStrangeCatch(sim, finder, day);
    }

    /** Staged entry (also used by the probe): an awake adult brings in a strange catch now. */
    public void recordStrangeCatch(Sim sim, Person finder, int day) {
        String kind = Phrasing.pick(sim, sim.seaSkyRng,
                "a fish with two tails",
                "a fish from the deep, pale as milk, with eyes like lanterns",
                "a sealed bottle, with a letter inside in a language nobody knows",
                "a fishhook of a metal nobody recognises, cold to the touch",
                "a crab the colour of rust, bigger than a man's hand",
                "a fish with a second mouth, small and toothed, under its jaw");
        strangeCatches.add(new StrangeCatch(kind, finder.id, day));
        strangeCatchCount = strangeCatches.size();
        lastCatchFinderId = finder.id;
        sim.log(sim.elapsedMinutes, EventLog.DISCOVERY, -1, Phrasing.pickLog(sim, sim.seaSkyRng,
                finder.firstName + " pulled up something strange today: " + kind + ". The camp gathered round to look at it, and nobody could say what it was for. It was thrown back — or kept, depending on who you ask — but it was not eaten.",
                "A strange catch for " + finder.firstName + " today — " + kind + ". " + Phrasing.subjCap(finder) + " held it up for everyone to see, and the talk went on long after the thing itself was gone.",
                finder.firstName + " brought in " + kind + " from the deep water, and the camp spent the evening arguing about it. Whatever it is, it is not food, and it is not going in the pot.",
                "The sea gave " + finder.firstName + " something odd today: " + kind + ". It was looked at from every side, and then let go — the deep keeps its own, and the camp keeps the story.",
                finder.firstName + " caught " + kind + " and did not know whether to be proud or afraid of it. The camp decided both, and the thing went back into the water, and the story stayed.",
                "Something strange came up in " + finder.firstName + "'s line today — " + kind + ". Nobody had seen its like before, and nobody has seen it since."));
    }

    /** A random living adult who is awake right now, or null. */
    private Person randomAwakeAdult(Sim sim) {
        List<Person> awake = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.alive && !Realism.small(p) && p.activity != Types.Activity.SLEEP) awake.add(p);
        }
        if (awake.isEmpty()) return null;
        return awake.get(sim.seaSkyRng.nextInt(awake.size()));
    }

    // ------------------------------------------------------------ sky as record: eclipses

    /** Read SkyTime's eclipse record and write the colony's
     *  interpretation as a permanent chronicle entry (see the class
     *  javadoc for the archive path). Fires once per eclipse, the day
     *  SkyTime records it (this tick runs at a later daytime slot). */
    private void maybeEclipseInterpretation(Sim sim, int day) {
        if (sim.skyTime == null) return;
        long eclipseDay = sim.skyTime.lastEclipseDay;
        if (eclipseDay < 0 || eclipseDay <= lastEclipseInterpretedDay) return;
        recordEclipseInterpretation(sim, sim.skyTime.lastEclipseKind, eclipseDay);
    }

    /** Staged entry (also used by the probe): interpret an eclipse of this kind now.
     *  Writes the colony's reading into the chronicle (MILESTONE, permanent)
     *  and into this group's persisted written history. */
    public void recordEclipseInterpretation(Sim sim, String kind, long day) {
        lastEclipseInterpretedDay = day;
        eclipsesInterpreted++;
        String reading = Phrasing.pick(sim, sim.seaSkyRng,
                "an omen, though nobody agrees of what",
                "the sky swallowing the light and giving it back",
                "a sign the island itself had turned its face away, briefly",
                "a warning to keep the fire lit and the stores full",
                "the moon taking a bite out of the light, and the light winning it back",
                "a reminder that the sky does what it wants, and the camp watches");
        String text;
        if ("solar".equals(kind)) {
            text = Phrasing.pickLog(sim, sim.seaSkyRng,
                    "The sun went dark at midday on day " + (day + 1) + ", and the camp has written it down: the eclipse is " + reading + ". The old light came back, but the day is marked now, and the story of it will outlive everyone who saw it.",
                    "Day " + (day + 1) + " is written in the chronicle now — the day the sun went out at noon. The camp reads it as " + reading + ", and they will tell the children about the dark midday for as long as anyone remembers.",
                    "The chronicle records a solar eclipse on day " + (day + 1) + ": the moon crossed the sun, the island went dim, and the camp's reading is that it was " + reading + ". It is written down so the future knows the sky did this once.",
                    "On day " + (day + 1) + " the sun eclipsed, and the camp wrote it in the chronicle as " + reading + ". The light returned, the day went on, but the writing stays — the sky is part of their history now.");
        } else {
            text = Phrasing.pickLog(sim, sim.seaSkyRng,
                    "The moon went blood-red on day " + (day + 1) + ", and the camp has written it down: the eclipse is " + reading + ". It is in the chronicle now, with the date, so the future knows the moon did this.",
                    "Day " + (day + 1) + " is written in the chronicle now — the night the moon turned red. The camp reads it as " + reading + ", and the red moon is part of their history from this night on.",
                    "The chronicle records a lunar eclipse on day " + (day + 1) + ": the moon darkened and reddened, and the camp's reading is that it was " + reading + ". Written down, dated, kept — the sky is part of their story now.",
                    "On day " + (day + 1) + " the moon eclipsed, red as a coal, and the camp wrote it in the chronicle as " + reading + ". The moon came back whole, but the writing stays, and the night is remembered.");
        }
        eclipseNotes.add(new EclipseNote(kind, day, text));
        sim.log(sim.elapsedMinutes, EventLog.MILESTONE, -1, text);
    }

    // ------------------------------------------------------------ person / front page

    /** Lines for a person's page (empty when nothing applies). */
    public String summary(Sim sim, Person p) {
        if (sim == null || p == null) return "";
        StringBuilder sb = new StringBuilder();
        if (lastDiverId == p.id) {
            Relic mine = null;
            for (Relic r : relics) if (r.diverId == p.id) mine = r;
            if (mine != null) sb.append("Dived the deep wreck and brought up ").append(mine.name).append(". ");
            else sb.append("Dived the deep wreck. ");
        }
        if (lastCatchFinderId == p.id && !strangeCatches.isEmpty()) {
            sb.append("Brought in ").append(strangeCatches.get(strangeCatches.size() - 1).kind).append(". ");
        }
        double swim = p.skill(Types.Skill.SWIMMING);
        if (swim >= 25) sb.append("The camp's strongest swimmer. ");
        return sb.toString().trim();
    }

    /** Front-page line about the deep sea and the sky (empty when nothing yet). */
    public String frontLine(Sim sim) {
        StringBuilder sb = new StringBuilder();
        if (starVisible) sb.append(starName).append(" hangs in the night sky. ");
        else if (!stars.isEmpty()) sb.append("The strange star ").append(stars.get(stars.size() - 1).name)
                .append(" came and went. ");
        if (sim.skyTime != null && sim.skyTime.cometVisible) sb.append("A comet, ")
                .append(sim.skyTime.cometName).append(", hangs in the sky. ");
        if (!eclipseNotes.isEmpty()) {
            EclipseNote last = eclipseNotes.get(eclipseNotes.size() - 1);
            sb.append("Last eclipse: ").append(last.kind).append(", day ").append(last.day + 1).append(". ");
        }
        if (!wrecks.isEmpty()) {
            Wreck last = wrecks.get(wrecks.size() - 1);
            sb.append("A wreck lies in ").append(last.depthFathoms)
                    .append(" fathoms beyond the reef").append(last.dived ? ", dived once." : ", left alone.").append(" ");
        }
        if (!relics.isEmpty()) sb.append(relics.size()).append(relics.size() == 1 ? " relic" : " relics")
                .append(" brought up from the deep. ");
        if (whaleSpouts > 0) sb.append(whaleSpouts).append(whaleSpouts == 1 ? " whale spout" : " whale spouts")
                .append(" seen far out. ");
        if (aurorae > 0) sb.append(aurorae).append(aurorae == 1 ? " aurora" : " aurorae").append(" seen. ");
        return sb.toString().trim();
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> wd = new ArrayList<>();
        for (Long d : whaleDays) wd.add(d);
        m.put("whaleDays", wd);
        List<Object> dd = new ArrayList<>();
        for (Long d : deepShapeDays) dd.add(d);
        m.put("deepShapeDays", dd);
        List<Object> ad = new ArrayList<>();
        for (Long d : auroraDays) ad.add(d);
        m.put("auroraDays", ad);
        List<Object> wr = new ArrayList<>();
        for (Wreck w : wrecks) wr.add(w.toJson());
        m.put("wrecks", wr);
        List<Object> rl = new ArrayList<>();
        for (Relic r : relics) rl.add(r.toJson());
        m.put("relics", rl);
        List<Object> sc = new ArrayList<>();
        for (StrangeCatch c : strangeCatches) sc.add(c.toJson());
        m.put("strangeCatches", sc);
        List<Object> st = new ArrayList<>();
        for (StarRecord s : stars) st.add(s.toJson());
        m.put("stars", st);
        List<Object> en = new ArrayList<>();
        for (EclipseNote e : eclipseNotes) en.add(e.toJson());
        m.put("eclipseNotes", en);
        m.put("nextWreckDay", nextWreckDay);
        m.put("nextStarDay", nextStarDay);
        m.put("starVisible", starVisible);
        m.put("starName", starName);
        m.put("starStartDay", starStartDay);
        m.put("starNightsLeft", starNightsLeft);
        m.put("starNightsSeen", starNightsSeen);
        m.put("lastEclipseInterpretedDay", lastEclipseInterpretedDay);
        m.put("lastDiverId", lastDiverId);
        m.put("lastCatchFinderId", lastCatchFinderId);
        m.put("whaleSpouts", whaleSpouts);
        m.put("deepShapes", deepShapes);
        m.put("wrecksSighted", wrecksSighted);
        m.put("dives", dives);
        m.put("diveInjuries", diveInjuries);
        m.put("relicsFound", relicsFound);
        m.put("strangeCatchCount", strangeCatchCount);
        m.put("aurorae", aurorae);
        m.put("starsSeen", starsSeen);
        m.put("eclipsesInterpreted", eclipsesInterpreted);
        return m;
    }

    @SuppressWarnings("unchecked")
    public void fromJson(Map<String, Object> m) {
        if (m == null) return;
        whaleDays.clear();
        for (Object o : Json.list(m, "whaleDays")) {
            if (o instanceof Number) whaleDays.add(((Number) o).longValue());
        }
        deepShapeDays.clear();
        for (Object o : Json.list(m, "deepShapeDays")) {
            if (o instanceof Number) deepShapeDays.add(((Number) o).longValue());
        }
        auroraDays.clear();
        for (Object o : Json.list(m, "auroraDays")) {
            if (o instanceof Number) auroraDays.add(((Number) o).longValue());
        }
        wrecks.clear();
        for (Object o : Json.list(m, "wrecks")) {
            if (o instanceof Map) wrecks.add(Wreck.fromJson((Map<String, Object>) o));
        }
        relics.clear();
        for (Object o : Json.list(m, "relics")) {
            if (o instanceof Map) relics.add(Relic.fromJson((Map<String, Object>) o));
        }
        strangeCatches.clear();
        for (Object o : Json.list(m, "strangeCatches")) {
            if (o instanceof Map) strangeCatches.add(StrangeCatch.fromJson((Map<String, Object>) o));
        }
        stars.clear();
        for (Object o : Json.list(m, "stars")) {
            if (o instanceof Map) stars.add(StarRecord.fromJson((Map<String, Object>) o));
        }
        eclipseNotes.clear();
        for (Object o : Json.list(m, "eclipseNotes")) {
            if (o instanceof Map) eclipseNotes.add(EclipseNote.fromJson((Map<String, Object>) o));
        }
        nextWreckDay = Json.lng(m, "nextWreckDay", -1);
        nextStarDay = Json.lng(m, "nextStarDay", -1);
        starVisible = Json.bool(m, "starVisible", false);
        starName = Json.str(m, "starName", "");
        starStartDay = Json.lng(m, "starStartDay", -1);
        starNightsLeft = Json.integer(m, "starNightsLeft", 0);
        starNightsSeen = Json.integer(m, "starNightsSeen", 0);
        lastEclipseInterpretedDay = Json.lng(m, "lastEclipseInterpretedDay", -1);
        lastDiverId = Json.integer(m, "lastDiverId", -1);
        lastCatchFinderId = Json.integer(m, "lastCatchFinderId", -1);
        whaleSpouts = Json.integer(m, "whaleSpouts", 0);
        deepShapes = Json.integer(m, "deepShapes", 0);
        wrecksSighted = Json.integer(m, "wrecksSighted", 0);
        dives = Json.integer(m, "dives", 0);
        diveInjuries = Json.integer(m, "diveInjuries", 0);
        relicsFound = Json.integer(m, "relicsFound", 0);
        strangeCatchCount = Json.integer(m, "strangeCatchCount", 0);
        aurorae = Json.integer(m, "aurorae", 0);
        starsSeen = Json.integer(m, "starsSeen", 0);
        eclipsesInterpreted = Json.integer(m, "eclipsesInterpreted", 0);
        // A save that predates a field loads with the group unstarted;
        // counters follow the records they count when the record exists.
        if (wrecksSighted == 0 && !wrecks.isEmpty()) wrecksSighted = wrecks.size();
        if (relicsFound == 0 && !relics.isEmpty()) relicsFound = relics.size();
        if (strangeCatchCount == 0 && !strangeCatches.isEmpty()) strangeCatchCount = strangeCatches.size();
        if (starsSeen == 0 && !stars.isEmpty()) starsSeen = stars.size();
        if (eclipsesInterpreted == 0 && !eclipseNotes.isEmpty()) eclipsesInterpreted = eclipseNotes.size();
    }
}

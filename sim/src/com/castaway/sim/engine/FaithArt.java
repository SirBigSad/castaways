package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Faith, art and beauty (v1.7, group 2): what people do when survival
 * is not the only question any more — they pray, they doubt, they read
 * signs in the sky, they mark the ground holy, and they make beautiful
 * things for no reason except that they are beautiful.
 *
 * <ul>
 *   <li>Faith: people with a praying habit and a faith value pray
 *       (morning or evening, a real small lift to will and hope —
 *       a bigger one at a shrine); after a death, someone may doubt —
 *       faith itself falls a little and the log says so plainly, and
 *       doubt can also come from sustained hardship with no death at
 *       all. Prayer steadies faith a little, doubt wears it down, so
 *       faith moves over a run instead of sitting fixed.</li>
 *   <li>Sacred places: a place where someone died or a baby was born
 *       can become sacred ground, and a shrine — a real structure of
 *       stacked stones, on the camp page like any other structure —
 *       can be built where someone died. Shrines are tended, not just
 *       built, and they do something: standing at a shrine lifts hope
 *       a little, prayer there counts double, and a shrine for a dead
 *       founder feeds the myth ({@link Myth} veneration) while the
 *       builder's faction takes up "honour the dead" as a saying.</li>
 *   <li>Art: carving (wood, bone, shell — a small figure, a notch for
 *       every week), songs in the evening, a drum made from a hollow
 *       log, shell jewellery worn and given, dancing when the day went
 *       well. A drum makes the singing better; a song lifts the camp
 *       a little; a carved figure is kept, and the log remembers who
 *       made it and what it was of. Making art practises tool-making
 *       and moves the camp's {@link Knowledge} of the craft, a little
 *       at a time; giving jewellery is a real kindness in the
 *       relationship store, remembered with gratitude.</li>
 *   <li>Nothing here makes the sim easier in any way that matters:
 *       prayer lifts will by 1, a song lifts morale by 2, and the
 *       costs — the time, the shells, the standing-around — are the
 *       same costs everything else pays. All chance rolls flow through
 *       {@code sim.faithArtRng}, a dedicated stream seeded from the
 *       world seed, so faith and art never re-roll the world's luck;
 *       all text goes through {@link Phrasing} variant pools and
 *       {@link Sim#log}, so the uniqueness guard applies. State lives
 *       on {@link Sim#faithArt} and persists in JSON with tolerant
 *       defaults — a v1.6.2 save loads with no prayers, no shrines
 *       and no songs yet.</li>
 * </ul>
 *
 * <p>Called once a day from {@link Sim#daily()} (hook line marked
 * {@code // v1.7 faith/art:}).
 */
public final class FaithArt {

    /** One carving: who made it, of what, when. */
    public static final class Carving {
        public int makerId;
        public String subject;
        public long minute;

        public Carving(int makerId, String subject, long minute) {
            this.makerId = makerId;
            this.subject = subject;
            this.minute = minute;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("maker", makerId);
            m.put("subject", subject);
            m.put("minute", minute);
            return m;
        }

        public static Carving fromJson(Map<String, Object> m) {
            return new Carving(Json.integer(m, "maker", -1),
                    Json.str(m, "subject", ""), Json.lng(m, "minute", 0));
        }
    }

    /** One instrument: who made it, what kind, when. */
    public static final class Instrument {
        public int makerId;
        public String kind;
        public long minute;

        public Instrument(int makerId, String kind, long minute) {
            this.makerId = makerId;
            this.kind = kind;
            this.minute = minute;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("maker", makerId);
            m.put("kind", kind);
            m.put("minute", minute);
            return m;
        }

        public static Instrument fromJson(Map<String, Object> m) {
            return new Instrument(Json.integer(m, "maker", -1),
                    Json.str(m, "kind", ""), Json.lng(m, "minute", 0));
        }
    }

    // ------------------------------------------------------------ tuning
    // Measured on the draft tree (3 live 365d seeds): TOOL_MAKING skill
    // reaches ~10 at best in year 1 (nobody reaches 20), the camp holds
    // more meals than people on ~276 days a year but 20+ meals on only
    // ~45, and doubt fires ~6 times a year off a 7-day window. The old
    // gates (skill 20 to carve, 20 meals to dance) never fired in live
    // play; these gates are set where live play actually reaches them.
    /** Tool-making skill needed to carve (year-1 live max is ~10). */
    static final double CARVE_SKILL = 3;
    /** Tool-making skill needed to make an instrument. */
    static final double INSTRUMENT_SKILL = 8;
    /** Carving chance per person per day at skill 0, + per skill point. */
    static final double CARVE_BASE_CHANCE = 0.01;
    static final double CARVE_PER_SKILL = 0.0008;
    /** Doubt: days after a death it can fire, minimum faith, chance/day. */
    static final long DOUBT_WINDOW_DAYS = 10;
    static final double DOUBT_MIN_FAITH = 45;
    static final double DOUBT_CHANCE = 0.10;
    /** Doubt from sustained hardship (hope very low, no death needed). */
    static final double DOUBT_HARDSHIP_CHANCE = 0.03;
    /** Shrine: days after a death one may be built, chance/day. The
     *  builder needs affinity 10+ to the dead — someone who cared at
     *  all (starting affinities run to +12, so this is reachable from
     *  the start; at 20, whole seeds built no shrine at all). */
    static final long SHRINE_WINDOW_DAYS = 5;
    static final double SHRINE_CHANCE = 0.30;
    /** Art-driven Knowledge of tool-making caps below knower (50). */
    static final double KNOWLEDGE_ART_CAP = 30;

    /** Sacred places, by place name: why the ground is holy. */
    public final Map<String, String> sacredPlaces = new HashMap<>();
    /** Carvings made, oldest first. */
    public final List<Carving> carvings = new ArrayList<>();
    /** Instruments made, oldest first. */
    public final List<Instrument> instruments = new ArrayList<>();
    /** Shell jewellery: wearer person id -> maker person id. */
    public final Map<Integer, Integer> jewelry = new HashMap<>();
    /** Sim minute of the last death the camp has grieved over (for doubt). */
    public long lastDeathMinute = -1;
    /** Id of the most recent dead person (for doubt lines), or -1. */
    public int lastDeadId = -1;
    /** Songs each person has sung in, by person id. */
    public final Map<Integer, Integer> songsSung = new HashMap<>();
    /** Dances each person has joined, by person id. */
    public final Map<Integer, Integer> dancesJoined = new HashMap<>();
    /** People who have built a shrine, by person id. */
    public final List<Integer> shrineBuilderIds = new ArrayList<>();
    /** Dead person ids a shrine has already been built for (one shrine
     *  per death; the ground can hold more than one shrine, but a death
     *  is only marked once). */
    public final List<Integer> shrineDeathIds = new ArrayList<>();
    /** Last person to doubt aloud, and when, for the person page. */
    public int lastDoubterId = -1;
    public long lastDoubtMinute = -1;
    /** Plain words for the last doubt ("after Kevin died"). */
    public String lastDoubtNote = "";

    // ------------------------------------------------------------ counters (diagnostic, persisted)
    public int prayers;
    public int doubts;
    public int omens;
    public int shrinesBuilt;
    public int shrinesTended;
    public int carvingsMade;
    public int songs;
    public int dances;
    /** A song / dance decided in the morning tick, waiting for nightfall
     *  (v1.8.12 W5, deep gap 7). tickDaily only runs in the morning
     *  spread, so a song logged there would stamp 08:30 with "tonight"
     *  and a fire that does not exist yet. The decision is made in the
     *  morning; eveningTick (called from the hourly hook) sings it
     *  after dark, when the fire state is real. */
    public boolean pendingSong;
    public boolean pendingSongDrum;
    public boolean pendingDance;
    public int instrumentsMade;
    public int jewelryMade;

    /** True when the camp owns a drum (songs are better with one). */
    public boolean hasDrum() {
        for (Instrument in : instruments) if ("drum".equals(in.kind)) return true;
        return false;
    }

    /** True when a place is sacred ground. */
    public boolean isSacred(Types.Place place) {
        return place != null && sacredPlaces.containsKey(place.name());
    }

    /** Why a place is sacred, or null. */
    public String sacredReason(Types.Place place) {
        return place == null ? null : sacredPlaces.get(place.name());
    }

    /** True when a shrine structure stands at this place. */
    public boolean hasShrineAt(Sim sim, Types.Place place) {
        return shrineAt(sim, place) != null;
    }

    /** The shrine structure at this place, or null. */
    public Structure shrineAt(Sim sim, Types.Place place) {
        if (sim == null || place == null) return null;
        for (Structure s : sim.island.structures) {
            if (s.type == Types.StructureType.SHRINE && s.place == place) return s;
        }
        return null;
    }

    // ------------------------------------------------------------ daily tick

    /** Daily faith and art: prayer, doubt, omens, shrines, making. */
    public void tickDaily(Sim sim) {
        long now = sim.elapsedMinutes;
        noteDeaths(sim, now);
        noteBirths(sim, now);
        for (Person p : new ArrayList<>(sim.people)) {
            if (!p.alive || Realism.small(p)) continue;
            maybePray(sim, p);
            maybeDoubt(sim, p);
            maybeCarve(sim, p);
            maybeMakeInstrument(sim, p);
            maybeMakeJewelry(sim, p);
        }
        maybeOmen(sim);
        maybeShrine(sim);
        maybeTendShrine(sim);
        maybeShrineBlessing(sim);
        maybeSong(sim);
        maybeDance(sim);
    }

    /** Remember the latest death, so doubt has a cause. */
    private void noteDeaths(Sim sim, long now) {
        for (Person p : sim.people) {
            if (!p.alive && !p.departed && p.deathMinute >= 0 && p.deathMinute > lastDeathMinute) {
                lastDeathMinute = p.deathMinute;
                lastDeadId = p.id;
            }
        }
    }

    /** A place where a baby was born can become sacred ground. A baby
     *  counts as newborn while ageDays is 0 or 1, so the daily tick
     *  sees it on the day of the birth and the day after; the mother's
     *  place is where the birth happened. */
    private void noteBirths(Sim sim, long now) {
        for (Person baby : new ArrayList<>(sim.people)) {
            if (!baby.alive || baby.ageYears != 0 || baby.ageDays > 1) continue;
            Person mother = baby.motherId >= 0 ? sim.getPerson(baby.motherId) : null;
            Types.Place place = (mother != null && mother.location != null)
                    ? mother.location : baby.location;
            if (place == null || isSacred(place)) continue;
            if (!sim.faithArtRng.chance(0.5)) continue;
            sacredPlaces.put(place.name(), baby.firstName + " was born here");
            sim.log(now, EventLog.MILESTONE, mother == null ? baby.id : mother.id, Phrasing.pick(sim,
                    "The ground where " + baby.firstName + " was born is sacred ground now. Nobody says so out loud — they just do not walk through it.",
                    "Where " + baby.firstName + " was born, the sand is different now. The camp steps around it without thinking.",
                    "They do not build or dig where " + baby.firstName + " was born. That patch of ground belongs to the baby."));
        }
    }

    private void maybePray(Sim sim, Person p) {
        double faith = p.mind.personality.faith;
        double prayer = p.mind.personality.prayer;
        if (faith < 45 || prayer < 30) return;
        if (!sim.faithArtRng.chance(0.25)) return;
        // v1.7.3 sleep coherence: the chance roll above stays in draw
        // order; a sleeping person (sick, sleeping in) does not pray,
        // and the prayer's lift does not apply while they sleep.
        if (p.activity == Types.Activity.SLEEP) return;
        prayers++;
        // Prayer steadies faith a little, so faith moves both ways over
        // a run instead of only ratcheting down through doubt.
        p.mind.personality.faith = Body.clamp(faith + 0.1, 0, 100);
        // A shrine is a real place to pray: the lift is bigger there.
        boolean atShrine = isSacred(p.location) && hasShrineAt(sim, p.location);
        p.mind.willToLive = Mind.clamp(p.mind.willToLive + (atShrine ? 2 : 1));
        p.mind.hope = Mind.clamp(p.mind.hope + (atShrine ? 2 : 1));
        if (atShrine) {
            sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, p.id, Phrasing.pickLogOrNull(sim,
                    p.firstName + " prayed at the shrine, hands on the stones, and came back steadier.",
                    p.firstName + " knelt at the shrine a while early in the morning, and the day felt more possible after.",
                    p.firstName + " said a prayer at the shrine for the people back home, and for the people here.",
                    p.firstName + " stood at the shrine a long time, saying nothing out loud, and came back quieter.",
                    p.firstName + " left a small stone at the shrine and said a prayer over it, for everyone here.",
                    p.firstName + " prayed at the shrine for the ones who are gone, and for the ones still here."));
        } else {
            sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, p.id, Phrasing.pickLogOrNull(sim,
                    p.firstName + " prayed quietly, facing the sea, early in the morning.",
                    p.firstName + " said a prayer for the people back home, and for the people here.",
                    p.firstName + " prayed over the fire, hands folded, eyes closed, unhurried.",
                    p.firstName + " prayed that the baby would be all right, and that they all would.",
                    p.firstName + " knelt in the sand and prayed — not loudly, and not for long, but properly.",
                    p.firstName + " said a quiet prayer while the camp was still asleep, and meant every word of it.",
                    p.firstName + " prayed for rain that stays gentle, and for a sea that stays kind.",
                    p.firstName + " whispered a prayer into the wind, and let the wind carry it where it would.",
                    p.firstName + " prayed with eyes open, watching the waves, as if the sea were listening too.",
                    sim.island.fireLit && sim.island.totalMeals(sim.elapsedMinutes) >= 6
                            ? p.firstName + " said a prayer of thanks — for the fire, for the food, for one more morning."
                            : p.firstName + " prayed for enough: a fire that holds, a full basket, one more morning."));
        }
    }

    private void maybeDoubt(Sim sim, Person p) {
        double faith = p.mind.personality.faith;
        if (faith < DOUBT_MIN_FAITH) return;
        boolean afterDeath = lastDeathMinute >= 0
                && sim.elapsedMinutes - lastDeathMinute <= DOUBT_WINDOW_DAYS * Sim.DAY_MINUTES;
        boolean hardship = !afterDeath && p.mind.hope < 20;
        double chance = afterDeath ? DOUBT_CHANCE : hardship ? DOUBT_HARDSHIP_CHANCE : 0;
        if (chance <= 0) return;
        if (!sim.faithArtRng.chance(chance)) return;
        // v1.7.3 sleep coherence: the chance roll above stays in draw
        // order; doubt is a waking crisis — it does not form, and its
        // faith/hope cost does not apply, while the person sleeps.
        if (p.activity == Types.Activity.SLEEP) return;
        doubts++;
        lastDoubterId = p.id;
        lastDoubtMinute = sim.elapsedMinutes;
        Person dead = afterDeath ? sim.getPerson(lastDeadId) : null;
        lastDoubtNote = dead != null ? "after " + dead.firstName + " died" : "when hope ran low";
        p.mind.personality.faith = Body.clamp(faith - 2, 0, 100);
        p.mind.hope = Mind.clamp(p.mind.hope - 2);
        // Doubt is a live inner conflict: it pulls at the person's
        // competing pulls (night-fear raises tension for fraught ones).
        sim.relationships.noteConflictEvent(sim, p, "night-fear");
        p.mind.rememberEvent(dead != null
                        ? "The days after " + dead.firstName + " died, when I stopped being sure anyone was listening."
                        : "The days when I stopped being sure anyone was listening.",
                Memory.LOSS, 55, sim.elapsedMinutes);
        if (afterDeath) {
            sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, p.id, Phrasing.pickLogOrNull(sim,
                    p.firstName + " is not sure anyone is listening any more. The prayers keep coming out anyway.",
                    p.firstName + " wondered, out loud to no one, what kind of god strands people on an island.",
                    p.firstName + " has stopped praying for now. Not angry, exactly — just tired of asking.",
                    p.firstName + " said grace over dinner and stopped halfway through, and did not finish it."));
        } else {
            sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, p.id, Phrasing.pickLogOrNull(sim,
                    p.firstName + " prayed this morning and the words felt empty, like talking to the sea.",
                    p.firstName + " is not sure what " + Phrasing.subj(p) + " believes any more. The island has not answered anything in a long time."));
        }
    }

    /** A rare sign in the sky or the sea, read as an omen. */
    private void maybeOmen(Sim sim) {
        if (!sim.faithArtRng.chance(0.006)) return;
        omens++;
        boolean good = sim.faithArtRng.chance(0.5);
        Person witness = witnessPerson(sim);
        String witnessName = witness == null ? "Someone" : witness.firstName;
        for (Person p : sim.people) {
            if (p.alive && p.ageYears > 0) {
                p.mind.hope = Mind.clamp(p.mind.hope + (good ? 2 : -2));
            }
        }
        if (witness != null) {
            witness.mind.rememberEvent(good
                            ? "The day we read a good sign in the sky, and hoped it meant something."
                            : "The day we read a bad sign, and tried not to think about it.",
                    good ? Memory.JOY : Memory.FEAR, 40, sim.elapsedMinutes);
        }
        sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, -1, good ? Phrasing.pickLogOrNull(sim,
                "A white bird circled the camp three times and flew on. " + witnessName + " says that is a good sign, and everyone wants to believe them.",
                "A shooting star crossed the sky at dusk, bright enough to see before dark. The camp took it as a promise.",
                "A fish jumped twice in the shallows, high and silver, for no reason anyone could see. " + witnessName + " says it means the sea is generous today.")
                : Phrasing.pickLogOrNull(sim,
                "A black bird sat on the shelter roof all morning and would not be shooed. Nobody said what they were thinking.",
                "The sea went flat and grey as slate, and the birds went quiet all at once. The camp kept glancing at the horizon.",
                "A snake crossed the camp at noon, slow and unbothered. " + witnessName + " says it means nothing. " + witnessName + " stayed inside for an hour."));
    }

    /** First living adult, for lines that need someone to say
     *  something — the omen lines used to name Grace, Daniel and
     *  Rosa whether they were alive or not. */
    private static Person witnessPerson(Sim sim) {
        // v1.7.4 sleep coherence: prefer someone awake — the witness
        // is named in the line, so they must actually be up to see it.
        // Fallback to the first living adult only if everyone sleeps.
        Person fallback = null;
        for (Person p : sim.people) {
            if (p.alive && p.ageYears > 0) {
                if (fallback == null) fallback = p;
                if (p.activity != Types.Activity.SLEEP) return p;
            }
        }
        return fallback;
    }

    /** A shrine where someone died. A death gets at most one shrine,
     *  but the ground can hold more than one: most deaths happen at
     *  the beach, and once the beach is sacred a blanket "already
     *  sacred" return would mean no death there ever got a shrine. */
    private void maybeShrine(Sim sim) {
        Person dead = null;
        for (Person p : sim.people) {
            if (!p.alive && !p.departed && p.deathMinute >= 0 && !shrineDeathIds.contains(p.id)
                    && sim.elapsedMinutes - p.deathMinute < SHRINE_WINDOW_DAYS * Sim.DAY_MINUTES) { dead = p; break; }
        }
        if (dead == null) return;
        if (!sim.faithArtRng.chance(SHRINE_CHANCE)) return;
        Types.Place place = dead.location;
        if (place == null) return;
        Person builder = null;
        for (Person q : sim.people) {
            // v1.7.4 sleep coherence: the builder must be awake — a
            // shrine is not built by someone asleep. Retries daily
            // within the window if nobody awake qualifies.
            if (q.alive && !Realism.small(q) && q.activity != Types.Activity.SLEEP
                    && q.affinityTo(dead.id) >= 10) { builder = q; break; }
        }
        if (builder == null) return;
        buildShrine(sim, builder, place, dead.firstName + " died here");
        shrineDeathIds.add(dead.id);
        // The dead enter the story: a shrine for a founder is
        // veneration, and the myth grows with it.
        if (sim.generations != null && sim.generations.myth != null && Myth.isFounder(dead)) {
            Myth myth = sim.generations.myth;
            double before = myth.venerationOf(dead.id);
            myth.veneration.put(dead.id, Math.min(100, before + 5));
            myth.mythScore = Math.min(100, myth.mythScore + 1);
        }
    }

    /** Staged entry (also used by the probe): build a shrine. The first
     *  reason a place is holy is the one the ground keeps; a later
     *  shrine on the same ground still stands, and still counts. */
    public void buildShrine(Sim sim, Person builder, Types.Place place, String reason) {
        if (place == null) return;
        if (!isSacred(place)) sacredPlaces.put(place.name(), reason);
        shrinesBuilt++;
        if (builder != null && !shrineBuilderIds.contains(builder.id)) shrineBuilderIds.add(builder.id);
        sim.island.structures.add(new Structure(Types.StructureType.SHRINE, place,
                sim.elapsedMinutes, "a small shrine of stacked stones, built by " + builder.firstName));
        // The builder's faction takes up honouring the dead as a saying,
        // the way factions take up sayings from the myth.
        if (builder != null) {
            Faction f = Faction.of(sim, builder);
            if (f != null && !f.beliefs.contains("honour the dead")) f.beliefs.add("honour the dead");
            builder.mind.rememberEvent("I built a shrine where "
                            + diedPhrase(reason) + " died.",
                    Memory.BELONGING, 55, sim.elapsedMinutes);
        }
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, builder.id, Phrasing.pick(sim,
                builder.firstName + " built a small shrine of stacked stones where " + diedPhrase(reason) + " died, and set a shell on top of it.",
                builder.firstName + " stacked stones where " + diedPhrase(reason) + " died, until it stood on its own. Nobody walks through it now.",
                builder.firstName + " made a shrine where " + diedPhrase(reason) + " died — stones, and a shell, and a quiet place to stand."));
    }

    /** "Kevin died here" -> "Kevin", for log lines that already say
     *  "where ... died". Anything else passes through unchanged. */
    private static String diedPhrase(String reason) {
        if (reason != null && reason.endsWith(" died here")) {
            return reason.substring(0, reason.length() - " died here".length());
        }
        return reason == null ? "someone" : reason;
    }

    /** Shrines are tended, not just built: someone straightens the
     *  stones or leaves a fresh shell, and feels steadier for it. */
    private void maybeTendShrine(Sim sim) {
        Structure shrine = null;
        for (Structure s : sim.island.structures) {
            if (s.type == Types.StructureType.SHRINE) { shrine = s; break; }
        }
        if (shrine == null) return;
        if (!sim.faithArtRng.chance(0.12)) return;
        Person tender = null;
        for (Person q : sim.people) {
            // v1.7.4 sleep coherence: the tender must be awake.
            if (q.alive && !Realism.small(q) && q.activity != Types.Activity.SLEEP
                    && q.location == shrine.place) { tender = q; break; }
        }
        if (tender == null) {
            for (Person q : sim.people) {
                if (q.alive && !Realism.small(q) && q.activity != Types.Activity.SLEEP) { tender = q; break; }
            }
        }
        if (tender == null) return;
        shrinesTended++;
        tender.mind.hope = Mind.clamp(tender.mind.hope + 1);
        tender.mind.rememberEvent("I tended the shrine today.", Memory.BELONGING, 25, sim.elapsedMinutes);
        String placeName = shrine.place.name().toLowerCase(Locale.US);
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, tender.id, Phrasing.pick(sim,
                tender.firstName + " set the fallen stones of the shrine at the " + placeName + " straight again.",
                tender.firstName + " left a fresh shell on the shrine at the " + placeName + ".",
                tender.firstName + " swept the sand clear around the shrine at the " + placeName + " and stood there a minute."));
    }

    /** Standing at a shrine steadies people a little, every day. No log
     *  line — it is a quiet effect, and the tending lines above are the
     *  visible half of it. */
    private void maybeShrineBlessing(Sim sim) {
        Set<Types.Place> shrinePlaces = new HashSet<>();
        for (Structure s : sim.island.structures) {
            if (s.type == Types.StructureType.SHRINE && s.place != null) shrinePlaces.add(s.place);
        }
        if (shrinePlaces.isEmpty()) return;
        for (Person p : sim.people) {
            if (!p.alive || Realism.small(p)) continue;
            if (!shrinePlaces.contains(p.location)) continue;
            if (!sim.faithArtRng.chance(0.20)) continue;
            p.mind.hope = Mind.clamp(p.mind.hope + 1);
        }
    }

    private void maybeCarve(Sim sim, Person p) {
        double skill = p.skill(Types.Skill.TOOL_MAKING);
        if (skill < CARVE_SKILL) return;
        if (!sim.faithArtRng.chance(CARVE_BASE_CHANCE + skill * CARVE_PER_SKILL)) return;
        // v1.7.4 sleep coherence: a sleeping person (e.g. last night's
        // watcher, sleeping in) does not carve. Chance roll above stays
        // in draw order, same pattern as maybePray/maybeDoubt (v1.7.3).
        if (p.activity == Types.Activity.SLEEP) return;
        String subject = Phrasing.pick(sim,
                "a small fish", "a little bird", "a face", "a boat", "a pig", "a turtle",
                "a palm tree", "a shell", "a hand", "a star");
        carvings.add(new Carving(p.id, subject, sim.elapsedMinutes));
        carvingsMade++;
        p.practice(Types.Skill.TOOL_MAKING, 0.2, sim.elapsedMinutes);
        noteArtKnowledge(sim, p);
        p.mind.rememberEvent("I carved " + subject + " out of driftwood, just because.",
                Memory.JOY, 30, sim.elapsedMinutes);
        sim.log(sim.elapsedMinutes, EventLog.CRAFT, p.id, sim.island.fireLit ? Phrasing.pick(sim,
                p.firstName + " carved " + subject + " out of a piece of driftwood, just because.",
                // v1.8.12 W8 (W5 leftover): tickDaily runs in the morning
                // spread, so the carving is a morning act — the old
                // "spent the evening carving" and "while the others
                // slept" wordings stamped a night scene onto a morning
                // tick. Morning wordings now.
                p.firstName + " spent the morning carving " + subject + " into a stick, and set it by the fire to be looked at.",
                p.firstName + " carved " + subject + " — small, and a bit lopsided, and the best thing " + Phrasing.subj(p) + " has made in weeks.",
                p.firstName + " carved " + subject + " while the morning was still cool, and showed it around at the fire.")
                : Phrasing.pick(sim,
                p.firstName + " carved " + subject + " out of a piece of driftwood, just because.",
                p.firstName + " carved " + subject + " — small, and a bit lopsided, and the best thing " + Phrasing.subj(p) + " has made in weeks.",
                p.firstName + " carved " + subject + " while the morning was still cool, and showed it around."));
    }

    /** Making art moves the camp's knowledge of tool-making, a little
     *  at a time — never past a partial hold (30), so art alone can
     *  never make a full knower (50); real tool-making still has to
     *  do that. */
    private void noteArtKnowledge(Sim sim, Person p) {
        if (sim.knowledge == null) return;
        Knowledge k = sim.knowledge;
        double lv = k.level(p.id, Knowledge.Craft.TOOL_MAKING);
        double after = Math.min(KNOWLEDGE_ART_CAP,
                Math.min(p.skill(Types.Skill.TOOL_MAKING), lv + 1.0));
        if (after > lv) k.setLevel(p.id, Knowledge.Craft.TOOL_MAKING, after);
    }

    private void maybeMakeInstrument(Sim sim, Person p) {
        if (p.skill(Types.Skill.TOOL_MAKING) < INSTRUMENT_SKILL) return;
        if (instruments.size() >= 3) return;
        if (!sim.faithArtRng.chance(0.03)) return;
        // v1.7.4 sleep coherence: a sleeping person does not make an
        // instrument. Chance roll above stays in draw order.
        if (p.activity == Types.Activity.SLEEP) return;
        String kind = hasDrum() ? "rattle" : "drum";
        instruments.add(new Instrument(p.id, kind, sim.elapsedMinutes));
        instrumentsMade++;
        p.practice(Types.Skill.TOOL_MAKING, 0.2, sim.elapsedMinutes);
        noteArtKnowledge(sim, p);
        p.mind.rememberEvent(kind.equals("drum")
                        ? "I made a drum from a hollow log. The camp has a drum now."
                        : "I made a rattle from a dried gourd and pebbles.",
                Memory.JOY, 35, sim.elapsedMinutes);
        sim.log(sim.elapsedMinutes, EventLog.CRAFT, p.id, kind.equals("drum")
                ? Phrasing.pick(sim,
                p.firstName + " hollowed out a log and stretched hide over it. The camp has a drum now.",
                p.firstName + " made a drum from a hollow log, and thumped it once, and grinned.")
                : Phrasing.pick(sim,
                p.firstName + " made a rattle from a dried gourd and a handful of pebbles.",
                p.firstName + " strung shells on a cord until they clicked together like a rattle."));
    }

    private void maybeMakeJewelry(Sim sim, Person p) {
        if (sim.island.resource(Types.Resource.SHELLFISH) < 5) return;
        // v2.0 first days: nobody strings a necklace in the first fortnight, parched and without a roof.
        if (sim.dayNumber() < 14) return;
        if (!sim.faithArtRng.chance(0.04)) return;
        // v1.7.4 sleep coherence: a sleeping person does not make
        // jewellery. Chance roll above stays in draw order.
        if (p.activity == Types.Activity.SLEEP) return;
        // v1.8.12 W8 (W1 leftover, at-sea guard): a maker at sea has no
        // shells to work with, and a wearer at sea cannot be given a
        // necklace on the beach. The shells are a camp resource.
        if (Escape.isAway(sim, p.id)) return;
        Person wearer = null;
        for (Person q : sim.people) {
            if (q.alive && !Realism.small(q) && !jewelry.containsKey(q.id)
                    && !Escape.isAway(sim, q.id)) { wearer = q; break; }
        }
        if (wearer == null) return;
        sim.island.addResource(Types.Resource.SHELLFISH, -2);
        jewelry.put(wearer.id, p.id);
        jewelryMade++;
        // Giving jewellery is a real kindness: gratitude forms, and
        // the giver's inner conflicts feel the helping.
        sim.relationships.noteKindness(sim, p, wearer, 5);
        // v1.8.2 reflexive (Pedro): the wearer loop picks the first
        // unjeweled person, which is often the maker themself — and
        // the old lines then read "Frank made Frank a bracelet". When
        // maker == wearer, every line is reflexive: himself/herself,
        // "I made myself", never a doubled name.
        boolean self = wearer.id == p.id;
        String selfWord = p.female ? "herself" : "himself";
        wearer.mind.rememberEvent(self
                ? "I made myself a shell necklace."
                : p.firstName + " made me a shell necklace.",
                Memory.KINDNESS_RECEIVED, 40, sim.elapsedMinutes, p.id);
        p.mind.rememberEvent(self
                ? "I made myself a necklace of shells."
                : "I made " + wearer.firstName + " a necklace of shells.",
                Memory.JOY, 30, sim.elapsedMinutes, wearer.id);
        sim.log(sim.elapsedMinutes, EventLog.CRAFT, p.id, Phrasing.pick(sim,
                self
                        ? p.firstName + " strung shells into a necklace for " + selfWord + ", and put it on at once."
                        : p.firstName + " strung shells into a necklace for " + wearer.firstName + ", who put it on at once.",
                self
                        ? p.firstName + " made " + selfWord + " a bracelet of small white shells, drilled and strung on fibre."
                        : p.firstName + " made " + wearer.firstName + " a bracelet of small white shells, drilled and strung on fibre.",
                self
                        ? wearer.firstName + " is wearing a shell necklace " + Phrasing.subj(p) + " made, and has not taken it off."
                        : wearer.firstName + " is wearing a shell necklace " + p.firstName + " made, and has not taken it off."));
    }

    private void maybeSong(Sim sim) {
        if (sim.dayNumber() < 5) return; // v2.0 first days: nobody is singing yet
        int alive = sim.aliveCount();
        if (alive < 3) return;
        double chance = hasDrum() ? 0.22 : 0.15;
        if (!sim.faithArtRng.chance(chance)) return;
        // v1.8.12 W5 (deep gap 7): songs are sung at night, but this
        // tick runs in the morning — decide now, sing at nightfall
        // (see eveningTick). Nothing is logged or remembered yet.
        pendingSong = true;
        pendingSongDrum = hasDrum();
    }

    /** The evening flush for a song decided in the morning: sung after
     *  dark, with the fire state as it is tonight — the "around the
     *  fire" lines and memory only when a fire is actually lit. */
    private void singTonight(Sim sim, long now) {
        Person starter = randomAdult(sim);
        if (starter == null) return;
        // A sleeping camp does not sing: the starter must be awake.
        if (starter.activity == Types.Activity.SLEEP) return;
        String starterName = starter.firstName;
        songs++;
        for (Person p : sim.people) {
            if (p.alive && p.ageYears > 0) {
                p.mind.morale = Mind.clamp(p.mind.morale + 2);
                songsSung.put(p.id, songsSung.getOrDefault(p.id, 0) + 1);
            }
        }
        boolean fireLit = sim.island.fireLit;
        starter.mind.rememberEvent(fireLit
                        ? "We sang around the fire tonight."
                        : "We sang a song from home tonight.",
                Memory.JOY, 30, now);
        if (fireLit) {
            sim.log(now, EventLog.SOCIAL, -1, pendingSongDrum ? Phrasing.pick(sim,
                    "They sang around the fire tonight, with the drum keeping time, and for a little while it felt almost like a party.",
                    starterName + " started a song and the drum picked it up, and by the second verse everyone was singing, even the ones who said they could not.")
                    : Phrasing.pick(sim,
                    "They sang around the fire tonight — an old song, half remembered, all the words wrong in the same places.",
                    starterName + " started humming, and one by one the others joined in, until the whole camp was singing to the dark.",
                    "They sang a song from home tonight, quietly at first, and then properly, as if the island could hear it too.",
                    "They sang the songs they knew from home, and the ones they only half knew, and it did not matter."));
        } else {
            sim.log(now, EventLog.SOCIAL, -1, Phrasing.pick(sim,
                    starterName + " started humming, and one by one the others joined in, until the whole camp was singing to the dark.",
                    "They sang a song from home tonight, quietly at first, and then properly, as if the island could hear it too.",
                    "They sang the songs they knew from home, and the ones they only half knew, and it did not matter."));
        }
    }

    private void maybeDance(Sim sim) {
        int alive = sim.aliveCount();
        if (alive < 3) return;
        // Dancing needs a full belly, not a feast: more meals in store
        // than people to feed. The old 20-meal gate fired twice a year.
        if (sim.island.totalMeals(sim.elapsedMinutes) <= alive) return;
        if (!sim.faithArtRng.chance(0.08)) return;
        // v1.8.12 W5 (deep gap 7): dances are evening things too —
        // decide in the morning, dance at nightfall (see eveningTick).
        pendingDance = true;
    }

    /** The evening flush for a dance decided in the morning. Fire
     *  lines only when a fire is actually lit tonight. */
    private void danceTonight(Sim sim, long now) {
        Person dancerA = randomAdult(sim);
        if (dancerA == null || dancerA.activity == Types.Activity.SLEEP) return;
        Person dancerB = randomAdultOther(sim, dancerA);
        String aName = dancerA.firstName;
        String bName = dancerB == null ? "someone else" : dancerB.firstName;
        dances++;
        for (Person p : sim.people) {
            if (p.alive && p.ageYears > 0) {
                p.mind.morale = Mind.clamp(p.mind.morale + 2);
                dancesJoined.put(p.id, dancesJoined.getOrDefault(p.id, 0) + 1);
            }
        }
        dancerA.mind.rememberEvent("We danced on the sand after dinner.",
                Memory.JOY, 30, now);
        if (sim.island.fireLit) {
            sim.log(now, EventLog.SOCIAL, -1, Phrasing.pick(sim,
                    "After dinner they danced on the sand — no music but clapping, no steps but the ones they made up.",
                    aName + " danced by the fire until everyone was laughing, and then " + bName + " danced too, and then it was a proper dance.",
                    "They danced barefoot on the beach, in the firelight, because the food was good and the day had gone well."));
        } else {
            sim.log(now, EventLog.SOCIAL, -1,
                    "After dinner they danced on the sand — no music but clapping, no steps but the ones they made up.");
        }
    }

    /** Hourly evening flush (called from Customs.hourly): a song or
     *  dance decided in this morning's tick is sung / danced at the
     *  first night hour, never stamped with a morning time. If the
     *  camp is somehow all asleep by nightfall, the evening passes
     *  quietly and the pending event is dropped. */
    public void eveningTick(Sim sim) {
        if (!pendingSong && !pendingDance) return;
        if (!sim.isNight()) return;
        long now = sim.elapsedMinutes;
        if (pendingSong) {
            pendingSong = false;
            singTonight(sim, now);
        }
        if (pendingDance) {
            pendingDance = false;
            danceTonight(sim, now);
        }
    }

    /** A random living adult (dedicated stream), or null. Prefers
     *  someone awake — the starter/dancer is named in the line, so
     *  they must actually be up. Falls back to any living adult only
     *  if everyone sleeps (v1.7.4 sleep coherence). */
    private Person randomAdult(Sim sim) {
        List<Person> adults = new ArrayList<>();
        List<Person> awake = new ArrayList<>();
        for (Person p : sim.people) {
            // v1.8.12 W8 (W1 leftover, at-sea guard): a singer or dancer
            // at sea is not in camp to start a song or a dance. The pool
            // is camp adults only; when none are awake, the fallback is
            // camp adults (not the whole roster, which includes the sea).
            if (p.alive && p.ageYears > 0 && !Escape.isAway(sim, p.id)) {
                adults.add(p);
                if (p.activity != Types.Activity.SLEEP) awake.add(p);
            }
        }
        List<Person> pool = awake.isEmpty() ? adults : awake;
        if (pool.isEmpty()) return null;
        return pool.get(sim.faithArtRng.nextInt(pool.size()));
    }

    /** A random living adult who is not {@code exclude}, or null. */
    private Person randomAdultOther(Sim sim, Person exclude) {
        List<Person> adults = new ArrayList<>();
        List<Person> awake = new ArrayList<>();
        for (Person p : sim.people) {
            if (p.alive && !Realism.small(p) && (exclude == null || p.id != exclude.id)
                    && !Escape.isAway(sim, p.id)) {
                adults.add(p);
                if (p.activity != Types.Activity.SLEEP) awake.add(p);
            }
        }
        List<Person> pool = awake.isEmpty() ? adults : awake;
        if (pool.isEmpty()) return null;
        return pool.get(sim.faithArtRng.nextInt(pool.size()));
    }

    // ------------------------------------------------------------ person page

    /** Lines for a person's page (empty when nothing applies). */
    public String summary(Sim sim, Person p) {
        if (sim == null || p == null) return "";
        StringBuilder sb = new StringBuilder();
        double faith = p.mind.personality.faith;
        if (faith >= 70) sb.append("Prays most days. ");
        else if (faith <= 25) sb.append("Has stopped praying. ");
        else if (p.mind.personality.prayer >= 30) sb.append("Prays now and then. ");
        if (p.id == lastDoubterId && lastDoubtMinute >= 0
                && sim.elapsedMinutes - lastDoubtMinute < 30L * Sim.DAY_MINUTES) {
            sb.append("Doubted ").append(lastDoubtNote).append(". ");
        }
        if (shrineBuilderIds.contains(p.id)) sb.append("Built a shrine of stacked stones. ");
        if (jewelry.containsKey(p.id)) {
            Person maker = sim.getPerson(jewelry.get(p.id));
            sb.append("Wears a shell necklace made by ").append(maker == null ? "someone" : maker.firstName).append(". ");
        }
        int madeFor = 0;
        for (Integer makerId : jewelry.values()) if (makerId != null && makerId == p.id) madeFor++;
        if (madeFor == 1) sb.append("Made shell jewellery for one person. ");
        else if (madeFor > 1) sb.append("Made shell jewellery for ").append(madeFor).append(" people. ");
        int mine = 0;
        for (Carving c : carvings) if (c.makerId == p.id) mine++;
        if (mine > 0) sb.append("Has carved ").append(mine).append(mine == 1 ? " figure. " : " figures. ");
        for (Instrument in : instruments) {
            if (in.makerId == p.id) sb.append("Made a ").append(in.kind).append(". ");
        }
        int sang = songsSung.getOrDefault(p.id, 0);
        if (sang == 1) sb.append("Has sung with the camp once. ");
        else if (sang > 1) sb.append("Has sung with the camp ").append(sang).append(" times. ");
        int danced = dancesJoined.getOrDefault(p.id, 0);
        if (danced == 1) sb.append("Has danced with the camp once. ");
        else if (danced > 1) sb.append("Has danced with the camp ").append(danced).append(" times. ");
        return sb.toString().trim();
    }

    /** Front-page line about the sacred ground and the art (empty when nothing yet). */
    public String frontLine(Sim sim) {
        StringBuilder sb = new StringBuilder();
        if (!sacredPlaces.isEmpty()) {
            sb.append(sacredPlaces.size()).append(sacredPlaces.size() == 1 ? " sacred place" : " sacred places");
            sb.append(" on the island");
            if (shrinesBuilt > 0) sb.append(", ").append(shrinesBuilt).append(shrinesBuilt == 1 ? " shrine" : " shrines");
            sb.append(". ");
        }
        if (carvingsMade > 0) sb.append(carvingsMade).append(" carvings made. ");
        if (instrumentsMade > 0) sb.append(instrumentsMade).append(instrumentsMade == 1 ? " instrument" : " instruments").append(" made. ");
        if (songs > 0) sb.append("They have sung together on ").append(songs).append(songs == 1 ? " night. " : " nights. ");
        if (dances > 0) sb.append("Danced together ").append(dances).append(dances == 1 ? " time. " : " times. ");
        return sb.toString().trim();
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        Map<String, Object> sacred = new HashMap<>();
        sacred.putAll(sacredPlaces);
        m.put("sacredPlaces", sacred);
        List<Object> cv = new ArrayList<>();
        for (Carving c : carvings) cv.add(c.toJson());
        m.put("carvings", cv);
        List<Object> iv = new ArrayList<>();
        for (Instrument in : instruments) iv.add(in.toJson());
        m.put("instruments", iv);
        Map<String, Object> jw = new HashMap<>();
        for (Map.Entry<Integer, Integer> e : jewelry.entrySet()) jw.put(String.valueOf(e.getKey()), e.getValue());
        m.put("jewelry", jw);
        Map<String, Object> sg = new HashMap<>();
        for (Map.Entry<Integer, Integer> e : songsSung.entrySet()) sg.put(String.valueOf(e.getKey()), e.getValue());
        m.put("songsSung", sg);
        Map<String, Object> dj = new HashMap<>();
        for (Map.Entry<Integer, Integer> e : dancesJoined.entrySet()) dj.put(String.valueOf(e.getKey()), e.getValue());
        m.put("dancesJoined", dj);
        List<Object> sb = new ArrayList<>();
        for (Integer id : shrineBuilderIds) sb.add(id);
        m.put("shrineBuilderIds", sb);
        List<Object> sd = new ArrayList<>();
        for (Integer id : shrineDeathIds) sd.add(id);
        m.put("shrineDeathIds", sd);
        m.put("lastDeathMinute", lastDeathMinute);
        m.put("lastDeadId", lastDeadId);
        m.put("lastDoubterId", lastDoubterId);
        m.put("lastDoubtMinute", lastDoubtMinute);
        m.put("lastDoubtNote", lastDoubtNote);
        m.put("prayers", prayers);
        m.put("doubts", doubts);
        m.put("omens", omens);
        m.put("shrinesBuilt", shrinesBuilt);
        m.put("shrinesTended", shrinesTended);
        m.put("carvingsMade", carvingsMade);
        m.put("songs", songs);
        m.put("dances", dances);
        m.put("pendingSong", pendingSong);
        m.put("pendingSongDrum", pendingSongDrum);
        m.put("pendingDance", pendingDance);
        m.put("instrumentsMade", instrumentsMade);
        m.put("jewelryMade", jewelryMade);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        sacredPlaces.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "sacredPlaces").entrySet()) {
            if (e.getValue() instanceof String) sacredPlaces.put(e.getKey(), (String) e.getValue());
        }
        carvings.clear();
        for (Object o : Json.list(m, "carvings")) {
            if (o instanceof Map) carvings.add(Carving.fromJson((Map<String, Object>) o));
        }
        instruments.clear();
        for (Object o : Json.list(m, "instruments")) {
            if (o instanceof Map) instruments.add(Instrument.fromJson((Map<String, Object>) o));
        }
        jewelry.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "jewelry").entrySet()) {
            try { jewelry.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).intValue()); }
            catch (Exception ignored) {}
        }
        songsSung.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "songsSung").entrySet()) {
            try { songsSung.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).intValue()); }
            catch (Exception ignored) {}
        }
        dancesJoined.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "dancesJoined").entrySet()) {
            try { dancesJoined.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).intValue()); }
            catch (Exception ignored) {}
        }
        shrineBuilderIds.clear();
        for (Object o : Json.list(m, "shrineBuilderIds")) {
            if (o instanceof Number) shrineBuilderIds.add(((Number) o).intValue());
        }
        shrineDeathIds.clear();
        for (Object o : Json.list(m, "shrineDeathIds")) {
            if (o instanceof Number) shrineDeathIds.add(((Number) o).intValue());
        }
        lastDeathMinute = Json.lng(m, "lastDeathMinute", -1);
        lastDeadId = Json.integer(m, "lastDeadId", -1);
        lastDoubterId = Json.integer(m, "lastDoubterId", -1);
        lastDoubtMinute = Json.lng(m, "lastDoubtMinute", -1);
        lastDoubtNote = Json.str(m, "lastDoubtNote", "");
        prayers = Json.integer(m, "prayers", 0);
        doubts = Json.integer(m, "doubts", 0);
        omens = Json.integer(m, "omens", 0);
        shrinesBuilt = Json.integer(m, "shrinesBuilt", 0);
        shrinesTended = Json.integer(m, "shrinesTended", 0);
        carvingsMade = Json.integer(m, "carvingsMade", 0);
        songs = Json.integer(m, "songs", 0);
        dances = Json.integer(m, "dances", 0);
        pendingSong = Json.bool(m, "pendingSong", false);
        pendingSongDrum = Json.bool(m, "pendingSongDrum", false);
        pendingDance = Json.bool(m, "pendingDance", false);
        instrumentsMade = Json.integer(m, "instrumentsMade", 0);
        jewelryMade = Json.integer(m, "jewelryMade", 0);
    }
}

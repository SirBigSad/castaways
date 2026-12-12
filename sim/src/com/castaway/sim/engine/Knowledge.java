package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Knowledge that can die — v1.6 group 3.
 *
 * <p>Every craft the camp depends on is held by <i>specific people</i>, at a
 * level — it is not a global stat. The colony's knowledge of a craft is the
 * union of what living people know:
 *
 * <ul>
 *   <li><b>KNOWS (level &ge; 50)</b> — the person can do the craft and teach it.</li>
 *   <li><b>PARTIAL (10&ndash;49)</b> — watched once, or half-remembered: much higher
 *       failure rate, slower work, and the seed relearning grows from.</li>
 *   <li><b>DOES NOT KNOW (&lt; 10)</b> — nothing usable.</li>
 * </ul>
 *
 * <p>Knowledge level and skill level are related but NOT the same thing.
 * Skill ({@code Person.skills}) is how good your hands are; knowledge is
 * whether you know the craft exists and how it is done at all. A person can
 * have high FISHING skill and the camp can still lose the knowledge of how
 * to make a fishing line (TOOL_MAKING) — the line breaks, nobody knows how
 * to twist a new one, and the skill sits idle. Learning by doing drifts
 * knowledge up toward the mapped skill (doing teaches the craft slowly);
 * teaching, watching, reading and relearning move it the other ways.
 *
 * <p>Loss: when the sole knower of a craft dies, the craft is gone — unless
 * someone who watched holds a partial copy, or a book holds it. The loss is
 * logged plainly ("With Daniel gone, no one left alive knows how to…").
 * Relearning from a partial copy takes weeks; from scratch it takes months
 * and may never finish; some attempts fail dangerously (relearning fire
 * wastes fuel, relearning medicine hurts someone). Books preserve a craft
 * after its knower dies, but books rot, get wet, and can only be read by
 * someone literate with time and light — Grace needs her glasses to read.
 *
 * <p>Balance: loss hurts (success factors drop to 0.5 when a craft is
 * truly lost) but never guarantees a wipe — food, water and shelter do not
 * depend on any single craft, and recovery is always possible, just slow.
 * All randomness flows through {@code sim.rng}; all iteration is in
 * {@code sim.people} / enum order so a run stays deterministic for a seed.
 * All state persists in JSON with tolerant defaults; a v1.5 save (no
 * "knowledge" key) is seeded from the cast bios on load.
 *
 * <p>Hooks in {@code Sim}: one field ({@code knowledge}), one daily call
 * ({@link #tickDaily}), the seed call in {@code create()}, and the
 * persistence lines. {@code Agent} calls {@link #noteTaught} from
 * {@code resolveTeach} and multiplies four success chances by
 * {@link #successFactor}; {@code WoundCare} scales wound relief by
 * {@link #treatmentRelief}.
 */
public final class Knowledge {

    /** Level at or above which a person knows a craft. */
    public static final double KNOWS_AT = 50;
    /** Level at or above which a person holds a usable fragment. */
    public static final double PARTIAL_AT = 10;
    /** How far a book alone can teach (a book gets you past knowing, barely). */
    public static final double BOOK_TEACH_CAP = 60;

    /** A craft the camp can know, lose, and relearn. */
    public enum Craft {
        FIRE_MAKING(Types.Skill.FIRE_MAKING, "fire-making", "how to make fire"),
        MEDICINE(Types.Skill.HEALING, "medicine", "how to treat a wound"),
        BUILDING(Types.Skill.SHELTER_BUILDING, "building", "how to build a shelter"),
        FISHING(Types.Skill.FISHING, "fishing", "how to catch fish"),
        PRESERVING(Types.Skill.PRESERVING, "preserving", "how to preserve food"),
        TOOL_MAKING(Types.Skill.TOOL_MAKING, "tool-making", "how to make tools"),
        WEAVING(Types.Skill.KNOT_TYING, "weaving", "how to weave fibre into cloth and cord"),
        PLANT_KNOWLEDGE(Types.Skill.PLANT_KNOWLEDGE, "plant knowledge", "which plants are safe to eat"),
        NAVIGATION(null, "navigation", "how to find the way by sun and stars");

        /** The skill doing this craft practises, or null (no skill maps). */
        public final Types.Skill skill;
        /** Plain name for the log and the person page. */
        public final String display;
        /** Phrase for the loss line: "knows how to …". */
        public final String lossVerb;

        Craft(Types.Skill skill, String display, String lossVerb) {
            this.skill = skill;
            this.display = display;
            this.lossVerb = lossVerb;
        }

        /** The craft a skill practises, or null. */
        public static Craft forSkill(Types.Skill s) {
            if (s == null) return null;
            for (Craft c : values()) if (c.skill == s) return c;
            return null;
        }
    }

    /** What the colony holds of a craft right now. */
    public enum Status {
        NEVER_KNOWN, // nobody ever knew it — learning it is normal difficulty
        KNOWN,       // at least one living person knows it
        BOOK,        // no living knower, but a book holds a copy
        PARTIAL,     // no knower and no book, but someone holds a fragment
        LOST         // it was known once; no knower, no book, no fragment
    }

    /** A written copy of a craft. Books rot, get wet, and get lost. */
    public static final class Book {
        public Craft craft;
        public String title;
        /** Condition 0..100; at 0 the book is gone. */
        public double condition;

        public Book(Craft craft, String title, double condition) {
            this.craft = craft;
            this.title = title;
            this.condition = condition;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("craft", craft.name());
            m.put("title", title);
            m.put("condition", condition);
            return m;
        }

        public static Book fromJson(Map<String, Object> m) {
            Craft c;
            try {
                c = Craft.valueOf(Json.str(m, "craft", "FIRE_MAKING"));
            } catch (IllegalArgumentException e) {
                c = Craft.FIRE_MAKING;
            }
            return new Book(c, Json.str(m, "title", "a book"), Json.num(m, "condition", 0));
        }
    }

    // --- state ----------------------------------------------------------

    /** Knowledge level per person id, per craft ordinal. */
    private final Map<Integer, double[]> levels = new HashMap<>();
    /** Written copies the camp holds. */
    public final List<Book> books = new ArrayList<>();
    /** Bitmask over Craft ordinals: crafts someone has ever known. */
    public int everKnownMask;
    /**
     * Bitmask over Craft ordinals: crafts the camp has ever held in any
     * form — a knower, a partial holder, or a book. A craft that was
     * held and is now held by nobody is LOST; one never held at all is
     * NEVER_KNOWN (learning it fresh is normal difficulty). Without
     * this, losing the last copy of a craft the camp only half-held
     * (Grace's medicine, Rosa's preserving) would silently promote it
     * back to "never known" and full effectiveness.
     */
    public int everHeldMask;
    /** Chance a failed relearning attempt is a dangerous one. */
    public static final double DANGEROUS_P = 0.12;
    /** Dead person ids whose knowledge loss has already been processed. */
    private final List<Integer> deathsHandled = new ArrayList<>();
    /** Per person id: bitmask of crafts whose "learned it" line was logged. */
    private final Map<Integer, Integer> learnedLogMask = new HashMap<>();
    /** Bitmask of crafts whose "from nothing" relearning line was logged. */
    public int scratchLogMask;
    /** Per craft: last sim minute a relearning failure was logged. */
    private final long[] lastRelearnLogMinute = new long[Craft.values().length];

    // --- diagnostic counters (persisted) ---------------------------------
    public int lossesLogged;
    public int craftsRecovered;
    public int booksLost;
    public int booksSaved;
    public int partialRetentions;
    public int relearnAttempts;
    public int relearnDangerous;
    public int lessonsGiven;

    public Knowledge() {
        for (int i = 0; i < lastRelearnLogMinute.length; i++) lastRelearnLogMinute[i] = -100000;
    }

    // --- seeding ----------------------------------------------------------

    /**
     * Day-0 knowledge, from the cast bios. A few crafts start held by one
     * plausible person each (so loss is a live possibility); most start
     * unlearned — the camp has to earn them by doing. Seeding judgement
     * calls, recorded honestly: Marcus the warehouse man knows tools and
     * building; Rosa the hairdresser knows weaving (braiding, cord) and
     * something of preserving; Grace the librarian knows plants from books
     * and a little first aid from books; Frank navigated the family road
     * trips and still reads a coastline by the sun. Nobody starts knowing
     * fire-making, fishing or medicine properly — those are earned.
     */
    public void seedInitial(Sim sim) {
        setLevel(8, Craft.TOOL_MAKING, 55);   // Marcus
        setLevel(8, Craft.BUILDING, 55);
        setLevel(4, Craft.WEAVING, 55);       // Rosa
        setLevel(4, Craft.PRESERVING, 30);
        setLevel(6, Craft.PLANT_KNOWLEDGE, 70); // Grace — book theory, skill only 8
        setLevel(6, Craft.MEDICINE, 25);
        setLevel(0, Craft.NAVIGATION, 55);    // Frank
        everKnownMask = bit(Craft.TOOL_MAKING) | bit(Craft.BUILDING) | bit(Craft.WEAVING)
                | bit(Craft.PLANT_KNOWLEDGE) | bit(Craft.NAVIGATION);
        // Held in some form at the start: the knowers above, plus Rosa's
        // partial preserving and Grace's partial medicine and its manual.
        everHeldMask = everKnownMask | bit(Craft.PRESERVING) | bit(Craft.MEDICINE);
        if (books.isEmpty()) {
            books.add(new Book(Craft.MEDICINE, "a first-aid manual from the wreck", 80));
            books.add(new Book(Craft.WEAVING, "a knot book from the wreck", 70));
            books.add(new Book(Craft.PLANT_KNOWLEDGE, "Grace's plant field guide", 60));
        }
    }

    private static int bit(Craft c) {
        return 1 << c.ordinal();
    }

    // --- reads ------------------------------------------------------------

    private double[] levelsFor(int personId) {
        double[] ls = levels.get(personId);
        if (ls == null) {
            ls = new double[Craft.values().length];
            levels.put(personId, ls);
        }
        return ls;
    }

    /** This person's knowledge level of a craft, 0..100. */
    public double level(int personId, Craft c) {
        double[] ls = levels.get(personId);
        return ls == null ? 0 : ls[c.ordinal()];
    }

    /** Set a level (probe + seeding use; the engine moves levels itself). */
    public void setLevel(int personId, Craft c, double v) {
        levelsFor(personId)[c.ordinal()] = Body.clamp(v, 0, 100);
    }

    /** Highest level any living person holds of a craft. */
    public double maxLivingLevel(Sim sim, Craft c) {
        double best = 0;
        for (Person p : sim.people) {
            if (p.alive) best = Math.max(best, level(p.id, c));
        }
        return best;
    }

    /** How many living people know this craft. */
    public int knowerCount(Sim sim, Craft c) {
        int n = 0;
        for (Person p : sim.people) {
            if (p.alive && level(p.id, c) >= KNOWS_AT) n++;
        }
        return n;
    }

    /** The living knower of a craft, or null. */
    public Person soleKnower(Sim sim, Craft c) {
        Person found = null;
        for (Person p : sim.people) {
            if (p.alive && level(p.id, c) >= KNOWS_AT) {
                if (found != null) return null; // more than one
                found = p;
            }
        }
        return found;
    }

    /** A surviving book for a craft, or null. */
    public Book bookFor(Craft c) {
        for (Book b : books) {
            if (b.craft == c && b.condition > 0) return b;
        }
        return null;
    }

    /** What the colony holds of a craft right now. */
    public Status status(Sim sim, Craft c) {
        if (knowerCount(sim, c) > 0) return Status.KNOWN;
        if (bookFor(c) != null) return Status.BOOK;
        if (maxLivingLevel(sim, c) >= PARTIAL_AT) return Status.PARTIAL;
        if ((everHeldMask & bit(c)) != 0) return Status.LOST;
        return Status.NEVER_KNOWN;
    }

    /**
     * Success multiplier for doing a craft. A craft nobody ever knew is
     * normal difficulty (1.0) — the camp is learning it fresh, as v1.5
     * balanced it. Once a craft was known and is lost, doing it is much
     * harder: 0.5 with nothing left, 0.65 with only a fragment in camp,
     * 0.85 with only a book to go by. While it is known, the knower works
     * at full rate, a partial holder at 0.9, and someone who never learned
     * it at 0.8 (they can ask the knower — but only so much).
     */
    public static double successFactor(Sim sim, Person p, Craft c) {
        Knowledge k = sim.knowledge;
        Status s = k.status(sim, c);
        switch (s) {
            case NEVER_KNOWN: return 1.0;
            case KNOWN: {
                double lv = k.level(p.id, c);
                if (lv >= KNOWS_AT) return 1.0;
                if (lv >= PARTIAL_AT) return 0.9;
                return 0.8;
            }
            case BOOK: return 0.85;
            case PARTIAL: return k.level(p.id, c) >= PARTIAL_AT ? 0.85 : 0.65;
            default: return 0.5; // LOST
        }
    }

    /** How much a dressed wound's severity falls. Full knowledge heals
     *  properly; a lost craft means guesswork bandaging. */
    public static double treatmentRelief(Sim sim, Person healer) {
        Status s = sim.knowledge.status(sim, Craft.MEDICINE);
        switch (s) {
            case LOST: return 2.0;
            case PARTIAL: case BOOK: return 3.5;
            default: return 5.0; // KNOWN or NEVER_KNOWN (learning by doing)
        }
    }

    /** One-line summary of what the camp knows, for the front page. */
    public String knowledgeSummary(Sim sim) {
        List<String> known = new ArrayList<>();
        List<String> lost = new ArrayList<>();
        for (Craft c : Craft.values()) {
            Status s = status(sim, c);
            if (s == Status.KNOWN) known.add(c.display);
            else if (s == Status.LOST) lost.add(c.display);
        }
        StringBuilder sb = new StringBuilder();
        sb.append("They know how to: ").append(known.isEmpty() ? "almost nothing yet" : String.join(", ", known)).append(".");
        if (!lost.isEmpty()) sb.append(" Lost for good, for now: ").append(String.join(", ", lost)).append(".");
        return sb.toString();
    }

    // --- teaching ---------------------------------------------------------

    /**
     * A TEACH lesson moves the craft itself, not just skill points. The
     * learner gains toward the teacher's level — a student who was taught
     * holds the craft; a student who only watched holds a weaker version
     * (watching caps at 30 and accrues slowly, see {@link #tickDaily}).
     * Teaching partial knowledge spreads partial knowledge: the gain is
     * halved and capped at the teacher's level. Called from
     * {@code Agent.resolveTeach}.
     */
    public static void noteTaught(Sim sim, Person teacher, Person learner, Types.Skill skill) {
        Craft c = Craft.forSkill(skill);
        if (c == null) return;
        Knowledge k = sim.knowledge;
        double teacherLevel = k.level(teacher.id, c);
        if (teacherLevel < PARTIAL_AT) return; // nothing to teach
        double before = k.level(learner.id, c);
        double gain = 6 + teacherLevel * 0.06;
        if (teacherLevel < KNOWS_AT) gain *= 0.5; // partial teaching is lossy
        double after = Math.min(teacherLevel, before + gain);
        k.setLevel(learner.id, c, after);
        k.lessonsGiven++;
        if (before < KNOWS_AT && after >= KNOWS_AT) {
            k.everKnownMask |= bit(c);
            k.everHeldMask |= bit(c);
            // v1.7.5 sleep coherence: the craft is learned either way
            // (the lesson happened while both were up), but the
            // announcement is only logged for someone up — the learner
            // can have gone to sleep between the lesson and its
            // resolution, and a sleeper does not announce it.
            if (learner.activity != Types.Activity.SLEEP) {
                sim.log(sim.elapsedMinutes, EventLog.SKILL, learner.id,
                        learner.firstName + " has learned " + c.lossVerb + " — " + teacher.firstName + " taught them, properly, until they could do it alone.");
            }
        }
    }

    // --- daily ------------------------------------------------------------

    /** Daily knowledge pass. Called once per day from {@code Sim.daily()}. */
    public void tickDaily(Sim sim) {
        long now = sim.elapsedMinutes;
        processDeaths(sim);
        learnByDoing(sim);
        watchKnowers(sim);
        relearnLost(sim);
        readBooks(sim);
        rotBooks(sim);
    }

    /** Deaths since yesterday: log what died with each person. */
    private void processDeaths(Sim sim) {
        for (Person dead : new ArrayList<>(sim.people)) {
            if (dead.alive || deathsHandled.contains(dead.id)) continue;
            deathsHandled.add(dead.id);
            onDeath(sim, dead);
        }
    }

    /**
     * The loss itself, also public so the probe can stage it. For every
     * craft the dead person solely knew: if a book holds a copy the craft
     * survives on paper; else the loss is logged plainly, with whoever
     * watched once named as the fragment that remains.
     */
    public void onDeath(Sim sim, Person dead) {
        long now = sim.elapsedMinutes;
        for (Craft c : Craft.values()) {
            if (level(dead.id, c) < KNOWS_AT) continue;
            if (knowerCount(sim, c) > 0) continue; // someone else still knows it
            Book book = bookFor(c);
            if (book != null) {
                booksSaved++;
                sim.log(now, EventLog.SKILL, dead.id,
                        "With " + dead.firstName + " gone, no one left alive knows " + c.lossVerb
                        + " — except that " + book.title + " still holds it, if anyone can read it.");
                continue;
            }
            lossesLogged++;
            Person watcher = bestPartialHolder(sim, c, dead.id);
            if (watcher != null) {
                partialRetentions++;
                sim.log(now, EventLog.SKILL, dead.id,
                        "With " + dead.firstName + " gone, no one left alive knows " + c.lossVerb
                        + ". " + watcher.firstName + " watched once, and remembers part of it — but only part.");
            } else {
                sim.log(now, EventLog.SKILL, dead.id,
                        "With " + dead.firstName + " gone, no one left alive knows " + c.lossVerb + ".");
            }
        }
    }

    /** Best living partial holder of a craft (level 10..49), excluding one id. */
    private Person bestPartialHolder(Sim sim, Craft c, int excludeId) {
        Person best = null;
        double bestLevel = 0;
        for (Person p : sim.people) {
            if (!p.alive || p.id == excludeId) continue;
            double lv = level(p.id, c);
            if (lv >= PARTIAL_AT && lv < KNOWS_AT && lv > bestLevel) {
                bestLevel = lv;
                best = p;
            }
        }
        return best;
    }

    /**
     * Learning by doing: practising the mapped skill drifts knowledge up
     * toward the skill. Slow (3% of the gap per day) — doing teaches the
     * craft, but a teacher teaches it far faster. This is the wire into
     * the skill system: knowledge follows skill, it is not a second copy
     * of it — and a skill can outrun the knowledge (Grace's plant skill
     * 8 against knowledge 70 is the reverse: book knowledge, no practice).
     */
    private void learnByDoing(Sim sim) {
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears == 0) continue;
            for (Craft c : Craft.values()) {
                if (c.skill == null) continue;
                double skill = p.skill(c.skill);
                if (skill < 20) continue;
                double lv = level(p.id, c);
                if (lv >= skill) continue;
                double after = Math.min(skill, lv + (skill - lv) * 0.03);
                setLevel(p.id, c, after);
                if (lv < KNOWS_AT && after >= KNOWS_AT) {
                    everKnownMask |= bit(c);
                    everHeldMask |= bit(c);
                    int mask = learnedLogMask.getOrDefault(p.id, 0);
                    if ((mask & bit(c)) == 0) {
                        learnedLogMask.put(p.id, mask | bit(c));
                        // v1.7.4 sleep coherence: the craft is learned
                        // either way (the work happened while awake), but
                        // the announcement is only logged for someone up
                        // — a sleeper does not announce it at 08:00.
                        if (p.activity != Types.Activity.SLEEP) {
                            sim.log(sim.elapsedMinutes, EventLog.SKILL, p.id,
                                    p.firstName + " has learned " + c.lossVerb + " by doing it, day after day, until it stuck.");
                        }
                    }
                }
            }
        }
    }

    /**
     * Watching: someone at the same place as a knower picks up a fragment
     * by watching — slowly, and never past 30. Watching alone never makes
     * a knower; it makes the partial copy that softens a death. The same
     * watching happens around someone <i>relearning</i> a lost craft:
     * the camp watches them try, fail and try again, and a second person
     * picks up a fragment of their own — so the relearning does not die
     * with the relearner if they die halfway through.
     */
    private void watchKnowers(Sim sim) {
        for (Craft c : Craft.values()) {
            Status s = status(sim, c);
            Person watched = null;
            double cap = 30;
            double rate = 0.4;
            if (s == Status.KNOWN) {
                watched = soleKnower(sim, c);
                if (watched == null) {
                    // More than one knower: watch the first one.
                    for (Person p : sim.people) {
                        if (p.alive && level(p.id, c) >= KNOWS_AT) { watched = p; break; }
                    }
                }
            } else if (s == Status.PARTIAL || s == Status.LOST) {
                watched = bestPartialHolder(sim, c, -1);
                cap = 20; // a fragment of a fragment
                rate = 0.2;
            }
            if (watched == null) continue;
            for (Person watcher : sim.people) {
                if (!watcher.alive || watcher.id == watched.id || Realism.small(watcher)) continue;
                if (watcher.location != watched.location) continue;
                double lv = level(watcher.id, c);
                if (lv < cap) setLevel(watcher.id, c, Math.min(cap, lv + rate));
            }
        }
    }

    /**
     * Relearning a craft nobody knows and no book holds. From a partial
     * copy it takes weeks (about 0.9 points a day from level 25 — roughly
     * a month to knowing again); from scratch it takes months (0.08 a
     * day up to the first fragment, then the partial rate). One attempt in
     * eight fails dangerously: relearning fire wastes fuel, relearning
     * medicine hurts someone, the rest waste materials.
     */
    private void relearnLost(Sim sim) {
        long now = sim.elapsedMinutes;
        for (Craft c : Craft.values()) {
            Status s = status(sim, c);
            if (s == Status.KNOWN || s == Status.BOOK || s == Status.NEVER_KNOWN) continue;
            Person learner = bestPartialHolder(sim, c, -1);
            if (learner == null) {
                // From scratch: the most skilled person in the mapped
                // skill (or the first adult) starts working it out from
                // nothing, a fragment at a time.
                learner = bestScratchLearner(sim, c);
                if (learner == null) continue;
                // v1.7.4 round-3 sleep coherence: nobody works out a
                // lost craft from nothing in their sleep; try tomorrow.
                if (learner.activity == Types.Activity.SLEEP) continue;
                if ((scratchLogMask & bit(c)) == 0) {
                    scratchLogMask |= bit(c);
                    sim.log(now, EventLog.SKILL, learner.id,
                            "Nobody remembers " + c.lossVerb + " any more. " + learner.firstName
                            + " has started trying to work it out from nothing.");
                }
                double lv = level(learner.id, c);
                if (lv < PARTIAL_AT) setLevel(learner.id, c, Math.min(PARTIAL_AT, lv + 0.08));
                continue;
            }
            // v1.7.4 round-3 sleep coherence: a sleeping relearner
            // makes no progress today; the attempt waits for waking.
            if (learner.activity == Types.Activity.SLEEP) continue;
            double lv = level(learner.id, c);
            double before = lv;
            setLevel(learner.id, c, lv + 0.5 + lv * 0.015);
            relearnAttempts++;
            if (sim.rng.chance(DANGEROUS_P)) {
                dangerousFailure(sim, c, learner);
            }
            if (before < KNOWS_AT && level(learner.id, c) >= KNOWS_AT) {
                craftsRecovered++;
                sim.log(now, EventLog.SKILL, learner.id,
                        "After weeks of trying and failing, " + learner.firstName + " can "
                        + c.lossVerb.replace("how to ", "") + " again. The camp knows how, once more.");
            }
        }
    }

    /** Best adult to relearn from scratch: highest mapped skill, else first adult. */
    private Person bestScratchLearner(Sim sim, Craft c) {
        Person best = null;
        double bestSkill = -1;
        for (Person p : sim.people) {
            if (!p.alive || Realism.young(p)) continue;
            double sk = c.skill == null ? 0 : p.skill(c.skill);
            if (sk > bestSkill) {
                bestSkill = sk;
                best = p;
            }
        }
        return best;
    }

    /** A failed relearning attempt that costs something real. */
    private void dangerousFailure(Sim sim, Craft c, Person learner) {
        long now = sim.elapsedMinutes;
        relearnDangerous++;
        switch (c) {
            case FIRE_MAKING: {
                double wood = sim.island.resource(Types.Resource.FIREWOOD);
                double wasted = Math.min(3, wood);
                if (wasted > 0) sim.island.addResource(Types.Resource.FIREWOOD, -wasted);
                if (now - lastRelearnLogMinute[c.ordinal()] > 7 * Sim.DAY_MINUTES) {
                    lastRelearnLogMinute[c.ordinal()] = now;
                    sim.log(now, EventLog.FIRE, learner.id,
                            learner.firstName + " tried to relearn fire-making and burned through dry wood for nothing but smoke.");
                }
                break;
            }
            case MEDICINE: {
                Person hurt = learner;
                for (Person p : sim.people) {
                    if (p.alive && p.ageYears > 0) { hurt = p; break; }
                }
                hurt.body.damagePart(BodyPart.HAND_LEFT, 8);
                hurt.body.addCondition(new BodyCondition(Types.ConditionType.CUT, BodyPart.HAND_LEFT, 12, now,
                        "cut while practising a treatment"));
                if (now - lastRelearnLogMinute[c.ordinal()] > 7 * Sim.DAY_MINUTES) {
                    lastRelearnLogMinute[c.ordinal()] = now;
                    sim.log(now, EventLog.HEALTH, learner.id,
                            learner.firstName + " tried a treatment they only half remembered, and it hurt "
                            + hurt.firstName + " instead of helping.");
                }
                break;
            }
            default: {
                double fibre = sim.island.resource(Types.Resource.FIBRE);
                if (fibre >= 1) sim.island.addResource(Types.Resource.FIBRE, -1);
                if (now - lastRelearnLogMinute[c.ordinal()] > 7 * Sim.DAY_MINUTES) {
                    lastRelearnLogMinute[c.ordinal()] = now;
                    sim.log(now, EventLog.CRAFT, learner.id,
                            learner.firstName + " tried to relearn " + c.display + " and wasted good material on a thing that fell apart.");
                }
                break;
            }
        }
    }

    /**
     * Reading: one reader per book per day — the literate adult closest
     * to knowing the craft already (reading sticks with one student
     * until they know it; spreading a page a day across nine people
     * would teach nobody). A book teaches 1.2 points a day — about six
     * weeks from nothing to knowing — and wears a little each reading.
     * Grace needs her glasses to read; without them she cannot be the
     * reader.
     */
    private void readBooks(Sim sim) {
        for (Book b : books) {
            if (b.condition <= 0) continue;
            Person reader = null;
            double highest = -1;
            for (Person p : sim.people) {
                if (!p.alive || Realism.young(p)) continue;
                if (p.needsGlasses && !p.hasGlasses) continue; // cannot read without glasses
                // v1.7.4 sleep coherence: a sleeping reader does not
                // read — the next-closest awake reader is picked, and
                // the book waits a day if everyone sleeps.
                if (p.activity == Types.Activity.SLEEP) continue;
                double lv = level(p.id, b.craft);
                if (lv >= KNOWS_AT) continue;
                if (lv > highest) {
                    highest = lv;
                    reader = p;
                }
            }
            if (reader == null) continue;
            Status before = status(sim, b.craft);
            double lv = level(reader.id, b.craft);
            setLevel(reader.id, b.craft, Math.min(BOOK_TEACH_CAP, lv + 1.2));
            b.condition = Body.clamp(b.condition - 0.15, 0, 100);
            if (lv < KNOWS_AT && level(reader.id, b.craft) >= KNOWS_AT) {
                everKnownMask |= bit(b.craft);
                everHeldMask |= bit(b.craft);
                if (before != Status.KNOWN) craftsRecovered++;
                sim.log(sim.elapsedMinutes, EventLog.SKILL, reader.id,
                        reader.firstName + " has learned " + b.craft.lossVerb + " from " + b.title + ".");
            }
        }
    }

    /** Books rot in the damp: a little every day, faster in rain and storms. */
    private void rotBooks(Sim sim) {
        List<Book> gone = new ArrayList<>();
        for (Book b : books) {
            double rot = 0.05;
            if (sim.island.rainMmPerHour > 2 || sim.island.storm) rot += 0.25;
            b.condition = Body.clamp(b.condition - rot, 0, 100);
            if (b.condition <= 0) gone.add(b);
        }
        for (Book b : gone) {
            books.remove(b);
            booksLost++;
            // The book was the last copy: the craft itself is lost now.
            if (knowerCount(sim, b.craft) == 0 && maxLivingLevel(sim, b.craft) < PARTIAL_AT) {
                lossesLogged++;
            }
            sim.log(sim.elapsedMinutes, EventLog.SKILL, -1,
                    b.title + " has rotted away in the damp. Whatever it held is gone now.");
        }
    }

    // --- persistence ------------------------------------------------------

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        Map<String, Object> lv = new HashMap<>();
        for (Map.Entry<Integer, double[]> e : levels.entrySet()) {
            List<Object> row = new ArrayList<>();
            for (double v : e.getValue()) row.add(v);
            lv.put(String.valueOf(e.getKey()), row);
        }
        m.put("levels", lv);
        List<Object> bs = new ArrayList<>();
        for (Book b : books) bs.add(b.toJson());
        m.put("books", bs);
        m.put("everKnownMask", everKnownMask);
        m.put("everHeldMask", everHeldMask);
        List<Object> dh = new ArrayList<>();
        for (int id : deathsHandled) dh.add(id);
        m.put("deathsHandled", dh);
        Map<String, Object> lm = new HashMap<>();
        for (Map.Entry<Integer, Integer> e : learnedLogMask.entrySet()) {
            lm.put(String.valueOf(e.getKey()), e.getValue());
        }
        m.put("learnedLogMask", lm);
        m.put("scratchLogMask", scratchLogMask);
        List<Object> rl = new ArrayList<>();
        for (long v : lastRelearnLogMinute) rl.add(v);
        m.put("lastRelearnLog", rl);
        m.put("lossesLogged", lossesLogged);
        m.put("craftsRecovered", craftsRecovered);
        m.put("booksLost", booksLost);
        m.put("booksSaved", booksSaved);
        m.put("partialRetentions", partialRetentions);
        m.put("relearnAttempts", relearnAttempts);
        m.put("relearnDangerous", relearnDangerous);
        m.put("lessonsGiven", lessonsGiven);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        if (m == null || m.isEmpty()) return; // no key: caller seeds (old save)
        levels.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "levels").entrySet()) {
            try {
                int id = Integer.parseInt(e.getKey());
                double[] row = new double[Craft.values().length];
                // The value itself is already a list of numbers.
                if (e.getValue() instanceof List) {
                    List<?> list = (List<?>) e.getValue();
                    for (int i = 0; i < row.length && i < list.size(); i++) {
                        if (list.get(i) instanceof Number) row[i] = ((Number) list.get(i)).doubleValue();
                    }
                }
                levels.put(id, row);
            } catch (Exception ignored) {
            }
        }
        books.clear();
        for (Object o : Json.list(m, "books")) {
            if (o instanceof Map) books.add(Book.fromJson((Map<String, Object>) o));
        }
        everKnownMask = Json.integer(m, "everKnownMask", 0);
        everHeldMask = Json.integer(m, "everHeldMask", everKnownMask);
        deathsHandled.clear();
        for (Object o : Json.list(m, "deathsHandled")) {
            if (o instanceof Number) deathsHandled.add(((Number) o).intValue());
        }
        learnedLogMask.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "learnedLogMask").entrySet()) {
            try {
                learnedLogMask.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).intValue());
            } catch (Exception ignored) {
            }
        }
        scratchLogMask = Json.integer(m, "scratchLogMask", 0);
        List<Object> rl = Json.list(m, "lastRelearnLog");
        for (int i = 0; i < lastRelearnLogMinute.length && i < rl.size(); i++) {
            if (rl.get(i) instanceof Number) lastRelearnLogMinute[i] = ((Number) rl.get(i)).longValue();
        }
        lossesLogged = Json.integer(m, "lossesLogged", 0);
        craftsRecovered = Json.integer(m, "craftsRecovered", 0);
        booksLost = Json.integer(m, "booksLost", 0);
        booksSaved = Json.integer(m, "booksSaved", 0);
        partialRetentions = Json.integer(m, "partialRetentions", 0);
        relearnAttempts = Json.integer(m, "relearnAttempts", 0);
        relearnDangerous = Json.integer(m, "relearnDangerous", 0);
        lessonsGiven = Json.integer(m, "lessonsGiven", 0);
    }
}

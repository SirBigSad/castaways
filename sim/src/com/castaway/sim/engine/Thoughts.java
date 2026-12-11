package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The inner voice: generates first-person thoughts from personality
 * (Mind's Big-Five-ish traits) + current state (needs, vitals, will to
 * live, health, weather, time of day) + recent events.
 *
 * <p>Key moments only, never every tick. Generation runs once per person
 * per sim-hour from {@link Sim#hourly()}, behind a cooldown (8 hours
 * normally, 3 hours while will to live is low, so the give-up voice
 * recurs when it matters) and a probability gate — a few thoughts per
 * person per day at most. All randomness flows through the sim's
 * dedicated thought RNG ({@link Sim#thoughtRng}), never the world RNG:
 * no Math.random, no wall-clock, fully deterministic, and the inner
 * voice never re-rolls the world's luck.
 *
 * <p>Thoughts drive behaviour through will to live: a despair thought
 * drops it (and a run of them drops it further), a hopeful thought or
 * the voice that answers despair lifts it. The existing withdrawal /
 * giving-up machinery in {@link Agent} keys off will to live, so a
 * person who keeps thinking "I can't do this anymore" really does
 * withdraw, eat less, work less and isolate — and a person who is
 * comforted, or who answers their own despair, can climb back.
 *
 * <p>v1.6.2 aliveness: the voice speaks several times a day per person
 *  (target 3–5/person/day), not ~1. The cooldown is shorter, the
 *  surface chance higher, and light triggers tied to what is actually
 *  happening (current work, place, companion, weather, a recent
 *  dialogue or small moment, food found) join the heavy ones. The
 *  light triggers carry NO will effect, and the net will change from
 *  thoughts per person per day is bounded to ±1.0 (see
 *  {@link #record(Sim, Person, String, String, double)}), so the
 *  louder inner voice cannot move survival balance.
 */
public final class Thoughts {

    private Thoughts() {}

    /** Recent thoughts kept per person (oldest dropped past this). */
    public static final int MAX_THOUGHTS_PER_PERSON = 50;
    /** Minimum sim-minutes between thoughts for one person.
     *  v1.6.2: 5 hours (was 10) — the voice speaks several times a day. */
    private static final long COOLDOWN_MINUTES = 300;      // 5 hours
    /** Shorter cooldown while will to live is low: despair recurs. */
    private static final long DESPAIR_COOLDOWN_MINUTES = 180; // 3 hours
    /** Chance a candidate thought actually surfaces once the cooldown passes.
     *  v1.6.2: 0.70 (was 0.45). Measured: a 5-hour cooldown at 0.70
     *  lands at ~4.4 thoughts/person/day (a 4-hour cooldown at 0.75
     *  measured 5.55 — over the 5/day cap — because the first try after
     *  the cooldown usually lands, so the mean gap is cooldown plus
     *  only ~0.4 h, not cooldown plus a full geometric wait). */
    private static final double SURFACE_CHANCE = 0.70;
    /** v1.6.2: bound on the NET will-to-live change thoughts may apply
     *  to one person in one sim day, either direction. */
    public static final double MAX_NET_WILL_PER_DAY = 1.0;
    /** Chance while will to live is low. */
    private static final double DESPAIR_SURFACE_CHANCE = 0.65;
    /** Recent-event window for trigger detection (sim-minutes). */
    private static final long RECENT_MINUTES = 360;        // 6 hours

    // ------------------------------------------------------------- triggers

    private static final String FEAR = "fear";
    private static final String DOUBT = "doubt";
    private static final String ATTRACTION = "attraction";
    private static final String RESENTMENT = "resentment";
    private static final String HOPE = "hope";
    private static final String HOMESICK = "homesickness";
    private static final String HUNGER = "hunger";
    private static final String THIRST = "thirst";
    private static final String DESPAIR = "despair";
    private static final String ANSWER = "answer";
    private static final String GRIEF = "grief";
    private static final String PREGNANCY = "pregnancy";
    private static final String SUPPLIES = "supplies";
    // v1.8.12 W3 (audit-1 gap 3): the inner voice notices the body.
    private static final String HEALTH = "health";
    private static final String COLD = "cold";
    private static final String LONELY = "lonely";
    private static final String SUCCESS = "success";
    // v1.4 consciousness: self-reflection — who they are becoming.
    private static final String REFLECTION = "reflection";
    // v1.6.2 aliveness: light triggers tied to what is actually
    // happening — no will effect, just the voice noticing the day.
    private static final String WORK = "work";
    private static final String PLACE = "place";
    private static final String COMPANION = "companion";
    private static final String WEATHER = "weather";
    private static final String DIALOGUE = "dialogue";
    private static final String MOMENT = "moment";
    private static final String FOOD = "food";
    // v1.8.12 W4 (audit-1 gaps 5, 12, 14): a "tomorrow" line from the
    // standing intent, and a habit line — the founder's own repeated
    // behaviour leaking into the inner voice, not only into moments.
    private static final String TOMORROW = "tomorrow";
    private static final String HABIT = "habit";

    /** One candidate trigger with its weight and, for social triggers,
     *  the other person the thought is about. */
    private static final class Candidate {
        final String trigger;
        final double weight;
        final Person other;      // null unless the thought names someone
        final String placeName;  // for discovery thoughts
        // v1.4 consciousness: extra detail for reflection lines — either
        // "skill:<phrase>" (what they learned to do), "recovery",
        // "regret" or "change".
        final String detail;
        Candidate(String trigger, double weight) { this(trigger, weight, null, null, null); }
        Candidate(String trigger, double weight, Person other) { this(trigger, weight, other, null, null); }
        Candidate(String trigger, double weight, Person other, String placeName) {
            this(trigger, weight, other, placeName, null);
        }
        Candidate(String trigger, double weight, Person other, String placeName, String detail) {
            this.trigger = trigger; this.weight = weight; this.other = other; this.placeName = placeName;
            this.detail = detail;
        }
    }

    /**
     * Hourly check: maybe generate one thought for this person.
     * Called from {@link Sim#hourly()}; cheap when nothing applies.
     */
    public static void maybeThink(Sim sim, Person p) {
        if (!p.alive || p.ageYears == 0) return; // babies have no inner voice yet
        // v1.7.3 sleep coherence: a sleeping person produces NOTHING
        // except dreams — no thoughts. (Dream.maybeDream is the only
        // allowed sleep content, and it gates on SLEEP itself.)
        if (p.activity == Types.Activity.SLEEP) return;
        Mind m = p.mind;
        long now = sim.elapsedMinutes;
        boolean desperate = m.willToLive < 30;
        long cooldown = desperate ? DESPAIR_COOLDOWN_MINUTES : COOLDOWN_MINUTES;
        if (now - m.lastThoughtMinute < cooldown) return;

        List<Candidate> candidates = collectCandidates(sim, p, now);
        // A trigger cannot repeat until its own cooldown passes, so one
        // stuck state cannot spam the same thought every day.
        candidates.removeIf(c -> now - lastTriggerMinute(m, c.trigger) < triggerCooldown(c.trigger));
        if (candidates.isEmpty()) return;
        double chance = desperate ? DESPAIR_SURFACE_CHANCE : SURFACE_CHANCE;
        if (!sim.thoughtRng.chance(chance)) return;

        // Weighted pick.
        double total = 0;
        for (Candidate c : candidates) total += c.weight;
        double roll = sim.thoughtRng.nextDouble() * total;
        Candidate picked = candidates.get(0);
        for (Candidate c : candidates) {
            roll -= c.weight;
            if (roll <= 0) { picked = c; break; }
        }
        String text = pickLine(sim, p, picked);
        if (text == null || text.isEmpty()) return;
        // v2.0 "their own person": often one of this person's own lines instead of the
        // shared one, and for the island-born never a thought from a world they have not seen.
        text = Self.thought(sim, p, picked.trigger, text);
        if (text == null || text.isEmpty()) return;
        // Never repeat the exact same line twice running.
        if (!m.thoughts.isEmpty()
                && m.thoughts.get(m.thoughts.size() - 1).text.equals(text)) return;

        double willDelta = willDeltaFor(picked.trigger, m);
        record(sim, p, picked.trigger, text, willDelta);
    }

    /** Record a thought: apply its will effect, keep it in the person's
     *  recent thoughts, and add it to the log (category "thought").
     *  v1.6.2: the net will effect of thoughts per person per day is
     *  bounded to ±{@link #MAX_NET_WILL_PER_DAY}. The raw delta is
     *  clamped to whatever headroom the day has left; once the day's
     *  headroom is used up, further thoughts record with willDelta 0 —
     *  the thought is still felt and still logged, it just cannot push
     *  will any further that day. The stored willDelta is the amount
     *  actually applied, so the record never lies about what happened. */
    private static void record(Sim sim, Person p, String trigger, String text, double willDelta) {
        Mind m = p.mind;
        int today = sim.dayNumber();
        if (m.thoughtWillDay != today) {
            m.thoughtWillDay = today;
            m.thoughtWillToday = 0;
        }
        if (willDelta != 0) {
            double capped = Math.max(-MAX_NET_WILL_PER_DAY - m.thoughtWillToday,
                    Math.min(MAX_NET_WILL_PER_DAY - m.thoughtWillToday, willDelta));
            willDelta = capped;
            m.thoughtWillToday += capped;
            if (capped != 0) m.willToLive = Mind.clamp(m.willToLive + capped);
        }
        if (DESPAIR.equals(trigger)) {
            m.despairStreak++;
        } else if (ANSWER.equals(trigger) || HOPE.equals(trigger) || SUCCESS.equals(trigger)) {
            m.despairStreak = 0;
        }
        m.lastThoughtMinute = sim.elapsedMinutes;
        m.lastTriggerMinute.put(trigger, sim.elapsedMinutes);
        // v1.6.2 uniqueness (worker G): claim the varied form BEFORE
        // storing it, so the thought on the person page and the thought
        // in the log are the same text — and that text is new in this
        // save. The log choke would vary it again if we stored the raw
        // line and only the log got the tail.
        text = Phrasing.varyIfUsed(sim, sim.elapsedMinutes, p.id, text);
        text = Voice.say(p, text); // v2.0 voice pass: people think in their own voice too
        m.thoughts.add(new Thought(sim.elapsedMinutes, p.id, trigger, text, willDelta));
        while (m.thoughts.size() > MAX_THOUGHTS_PER_PERSON) m.thoughts.remove(0);
        sim.log(sim.elapsedMinutes, EventLog.THOUGHT, p.id, text);
    }

    /** Per-trigger repeat cooldown (sim-minutes). Despair recurs fast —
     *  that is the point — while slow states like doubt, loneliness and
     *  homesickness get days between repeats. */
    private static long triggerCooldown(String trigger) {
        switch (trigger) {
            case DESPAIR: return 180;             // 3 hours
            case ANSWER: case SUCCESS: return 360; // 6 hours
            case FEAR: case HUNGER: case THIRST: case COLD: case HEALTH: return 720; // 12 hours
            case GRIEF: return 1440;             // 1 day
            case HOMESICK: case RESENTMENT: case ATTRACTION:
            case PREGNANCY: case SUPPLIES: case LONELY: return 2880; // 2 days
            case HOPE: return 4320;              // 3 days
            case DOUBT: return 7200;              // 5 days
            // v1.4 consciousness: reflections are slow — days between.
            case REFLECTION: return 7200;         // 5 days
            // v1.6.2 aliveness: light triggers recur within the day —
            // the work, the place and the weather are worth noticing
            // more than once, but not every hour.
            case WORK: case DIALOGUE: case MOMENT: return 360;   // 6 hours
            case PLACE: case COMPANION: case WEATHER: case FOOD:
            case TOMORROW: case HABIT: return 720; // 12 hours
            default: return 1440;
        }
    }

    private static long lastTriggerMinute(Mind m, String trigger) {
        Long v = m.lastTriggerMinute.get(trigger);
        return v == null ? -100000 : v;
    }

    /** Will-to-live effect of each trigger. Small by design: thoughts
     *  nudge the spiral, they do not decide it alone. A run of despair
     *  thoughts deepens the drop. The v1.6.2 light triggers (work,
     *  place, companion, weather, dialogue, moment, food) carry NO
     *  will effect — they are the voice noticing the day, not judging
     *  it — so they fall through to the default 0. Whatever this
     *  returns, {@link #record(Sim, Person, String, String, double)}
     *  bounds the net per person per day to ±1.0. */
    private static double willDeltaFor(String trigger, Mind m) {
        switch (trigger) {
            case DESPAIR: return m.despairStreak >= 2 ? -1.5 : -1.0;
            case ANSWER: return 1.0;
            case HOPE: case SUCCESS: return 0.5;
            // v1.4 consciousness: knowing yourself steadies you a little.
            case REFLECTION: return 0.5;
            case GRIEF: return -0.5;
            case HEALTH: return -0.3; // v1.8.12 W3: being hurt weighs on the will a little
            case FEAR: case HOMESICK: return -0.3;
            case RESENTMENT: return -0.2;
            default: return 0;
        }
    }

    // -------------------------------------------------------- candidate scan

    private static List<Candidate> collectCandidates(Sim sim, Person p, long now) {
        Mind m = p.mind;
        Body b = p.body;
        List<Candidate> out = new ArrayList<>();

        // The give-up voice, and the voice that answers it.
        if (m.willToLive < 30) {
            double despairWeight = 10 + (30 - m.willToLive) / 3.0;
            out.add(new Candidate(DESPAIR, despairWeight));
            // The answering voice is likelier when there is something to
            // answer with: hope left, or someone sat with them recently.
            boolean comfortedRecently = now - m.lastComfortedMinute < 720;
            if (m.hope > 45 || comfortedRecently) {
                out.add(new Candidate(ANSWER, comfortedRecently ? 7 : 4));
            }
        }
        // Fear at night.
        if (sim.isNight() && m.fear > 45) out.add(new Candidate(FEAR, 6));
        if (sim.isNight() && !sim.island.fireLit && m.fear > 30) out.add(new Candidate(FEAR, 3));
        // Hunger and thirst — graded (v1.8.12 W4, audit-1 gap 14): the
        // need shows while it is building (below 50), not only when it
        // is desperate (below 20). The pools split the same way.
        if (b.hunger < 20) out.add(new Candidate(HUNGER, 7));
        else if (b.hunger < 50) out.add(new Candidate(HUNGER, 2));
        if (b.thirst < 20) out.add(new Candidate(THIRST, 7));
        else if (b.thirst < 50) out.add(new Candidate(THIRST, 2));
        // Homesickness at quiet moments.
        if (m.homesickness > 70
                && (sim.isNight() || p.activity == Types.Activity.REST
                || p.activity == Types.Activity.IDLE)) {
            out.add(new Candidate(HOMESICK, 5));
        }
        // Grief after a recent death.
        EventLog.Entry death = recentEntry(sim, now, 24 * 60, EventLog.DEATH);
        if (death != null && m.grief > 40) {
            Person dead = sim.getPerson(death.personId);
            out.add(new Candidate(GRIEF, 6, dead));
        }
        // Resentment: someone they dislike is still around.
        Person disliked = mostDisliked(sim, p);
        if (disliked != null) out.add(new Candidate(RESENTMENT, 5, disliked));
        // Attraction: someone they are warming to, in the evening.
        if (sim.hourOfDay() >= 17 || sim.isNight()) {
            Person liked = mostLiked(sim, p);
            if (liked != null) out.add(new Candidate(ATTRACTION, 4, liked));
        }
        // Doubt after repeated failure: tries without skill to show for it.
        if (failingSkill(p, Types.Skill.FIRE_MAKING) || failingSkill(p, Types.Skill.FORAGING)
                || failingSkill(p, Types.Skill.FISHING)) {
            out.add(new Candidate(DOUBT, 5));
        }
        // Pregnancy: the baby, the due date, the fear of giving birth here.
        if (p.pregnant) {
            double w = 5;
            if (p.dueMinute - now < 14 * Sim.DAY_MINUTES) w = 8;
            out.add(new Candidate(PREGNANCY, w));
        }
        // v1.8.12 W3 (audit-1 gap 3): the inner voice notices the body —
        // a live injury, or the most vivid injury memory (what happened,
        // and who helped). Reads live conditions + Mind's episodic
        // record, never a copy.
        BodyCondition injury = worstInjuryCondition(p);
        Memory injuryMemory = mostVividInjuryMemory(p);
        if (injury != null || injuryMemory != null) {
            out.add(new Candidate(HEALTH, injury != null ? 5 : 3, injuryHelper(sim, injuryMemory)));
        }
        // Personal supplies running out.
        if (supplyWorry(sim, p) != null) out.add(new Candidate(SUPPLIES, 6));
        // Cold at night.
        if (b.warmth < 25 && sim.isNight()) out.add(new Candidate(COLD, 5));
        // Loneliness for the sociable.
        if (b.social < 20 && m.extraversion > 60) out.add(new Candidate(LONELY, 2));
        // Hope after a good turn: fire made, a place found, a full belly
        // by a lit fire. The success thought belongs to the person who
        // did it — the rest of the group feels it as ambient hope.
        EventLog.Entry fireMade = recentEntry(sim, now, RECENT_MINUTES, EventLog.FIRE);
        if (fireMade != null && fireMade.personId == p.id && fireMade.text.contains("got a fire going")) {
            out.add(new Candidate(SUCCESS, 6));
        }
        EventLog.Entry found = recentEntry(sim, now, RECENT_MINUTES, EventLog.DISCOVERY);
        if (found != null && found.personId == p.id) {
            out.add(new Candidate(SUCCESS, 5, null, discoveryPlaceName(found.text)));
        }
        if (sim.island.fireLit && m.hope > 70 && b.hunger > 60) {
            out.add(new Candidate(HOPE, 3));
        }
        // Comforted recently, even if will is not low: the answering voice
        // can also just be gratitude.
        if (now - m.lastComfortedMinute < 360 && m.willToLive >= 30) {
            out.add(new Candidate(ANSWER, 3));
        }
        // v1.8.12 W4 (audit-1 gap 5): a standing intent gives the inner
        // voice a tomorrow — what they will do next, in their own words.
        if (Intentions.hasIntent(p)) {
            out.add(new Candidate(TOMORROW, 2.5, null, null,
                    "intent:" + Intentions.currentIntent(p)));
        }
        // v1.8.12 W4 (audit-1 gap 12): the founder's own habits leak
        // into thoughts, not only into small moments.
        if (habitLines(p) != null) out.add(new Candidate(HABIT, 2));
        // v1.6.2 aliveness — light triggers, tied to what is actually
        // happening right now. No will effect (see willDeltaFor); they
        // exist so the voice speaks several times a day about the day
        // itself, not only about crises.
        // Work: what their hands are doing.
        if (isWorkActivity(p.activity)) out.add(new Candidate(WORK, 2));
        // Place: where they are standing.
        // v1.8.12 W8 (W1 leftover, at-sea guard): a sailor's location is
        // stale (still the beach) — a place thought about the beach
        // while at sea is incoherent. No place trigger while away; the
        // sailor still thinks about hunger, thirst, home, and the people
        // left behind through the other triggers.
        if (!Escape.isAway(sim, p.id)) out.add(new Candidate(PLACE, 1.0, null, placeName(p.location)));
        // Companion: who they are with.
        Person companion = Aliveness.companionNow(sim, p);
        if (companion != null) out.add(new Candidate(COMPANION, 1.0, companion));
        // Weather: rain, storm, hard sun.
        if (sim.island.storm) out.add(new Candidate(WEATHER, 7));
        else if (sim.island.rainMmPerHour > 2) out.add(new Candidate(WEATHER, 5));
        else if (sim.island.tempC > 33 && !sim.isNight()) out.add(new Candidate(WEATHER, 4));
        // A recent dialogue: what was just said, thought over.
        EventLog.Entry dlg = recentEntry(sim, now, RECENT_MINUTES, EventLog.DIALOGUE);
        if (dlg != null && dlg.text.contains(p.firstName + ":")) {
            // v1.7.3 dialogue coherence: a thought about a conversation
            // must quote something that was actually said — no vague
            // "what X said" with nothing behind it. The quote is the
            // partner's own line from the dialogue entry; without one,
            // there is no thought.
            String quote = dialogueQuoteFor(p, dlg.text);
            if (quote != null) {
                out.add(new Candidate(DIALOGUE, 6, dialoguePartner(sim, p), null, "quote:" + quote));
            }
        }
        // A recent small moment of their own.
        EventLog.Entry mom = recentEntry(sim, now, RECENT_MINUTES, EventLog.MOMENT);
        if (mom != null && mom.personId == p.id) out.add(new Candidate(MOMENT, 5));
        // Food found, or a full belly by a lit fire.
        EventLog.Entry food = recentEntry(sim, now, RECENT_MINUTES, EventLog.FOOD);
        if (food != null && food.personId == p.id) out.add(new Candidate(FOOD, 5));
        else if (b.hunger > 75 && sim.island.fireLit) out.add(new Candidate(FOOD, 3));
        // v1.4 consciousness — self-reflection: people think about who
        // they are becoming, drawing on their own history (skills they
        // have actually learned, despair they climbed out of, the dead
        // they remember). Read through Mind's own records, never a copy.
        Types.Skill grown = grownSkill(p);
        if (grown != null) {
            out.add(new Candidate(REFLECTION, 6, null, null, "skill:" + skillPhrase(grown)));
        }
        if (nearGiveUpRecovery(p, now)) {
            out.add(new Candidate(REFLECTION, 5, null, null, "recovery"));
        }
        Person regretted = regrettedDead(sim, p);
        if (regretted != null && m.grief > 20) {
            out.add(new Candidate(REFLECTION, 4, regretted, null, "regret"));
        } else if (sim.dayNumber() >= 7) {
            out.add(new Candidate(REFLECTION, 2, null, null, "change"));
        }
        return out;
    }

    /** The skill this person has most clearly learned by doing (real
     *  growth from ~0, not book theory): the backbone of "I used to…
     *  now I…" reflections. */
    private static Types.Skill grownSkill(Person p) {
        Types.Skill best = null;
        double bestLevel = 10;
        for (Types.Skill s : Types.Skill.values()) {
            if (p.skill(s) >= bestLevel && p.skillAttempts[s.ordinal()] >= 6) {
                best = s;
                bestLevel = p.skill(s);
            }
        }
        return best;
    }

    /** Plain phrase for a skill, fitting "I used to be the one who
     *  couldn't {phrase}" and "the others ask me to {phrase}". */
    private static String skillPhrase(Types.Skill s) {
        switch (s) {
            case FISHING: return "catch a fish";
            case FORAGING: return "find food in the jungle";
            case FIRE_MAKING: return "make a fire";
            case SHELTER_BUILDING: return "build a shelter";
            case COOKING: return "cook over a fire";
            case WATER_FINDING: return "find water";
            case TOOL_MAKING: return "make a tool";
            case HUNTING: return "hunt";
            case HEALING: return "treat a wound";
            case PLANT_KNOWLEDGE: return "tell which plants are safe";
            case SWIMMING: return "swim";
            case CLIMBING: return "climb";
            case KNOT_TYING: return "tie a knot that holds";
            case PRESERVING: return "keep food from spoiling";
            case LEADERSHIP: return "lead anyone anywhere";
            case TEACHING: return "teach anyone anything";
            default: return "do this";
        }
    }

    /** Thought about giving up recently, but will to live has climbed
     *  back and the despair streak has broken: the recovery reflection. */
    private static boolean nearGiveUpRecovery(Person p, long now) {
        Mind m = p.mind;
        return m.despairStreak == 0 && m.willToLive > 45
                && now - lastTriggerMinute(m, DESPAIR) < 5 * 24 * 60
                && lastTriggerMinute(m, DESPAIR) > -100000;
    }

    /** A dead person this person carries in their memories
     *  ("The day X died."), or null. */
    private static Person regrettedDead(Sim sim, Person p) {
        for (String mem : p.mind.memories) {
            if (mem.startsWith("The day ") && mem.endsWith(" died.")) {
                String name = mem.substring("The day ".length(), mem.length() - " died.".length());
                for (Person q : sim.people) {
                    if (q.firstName.equals(name)) return q;
                }
            }
        }
        return null;
    }

    /** Many attempts at a skill with almost nothing to show for it. */
    private static boolean failingSkill(Person p, Types.Skill s) {
        return p.skillAttempts[s.ordinal()] >= 4 && p.skill(s) < 8;
    }

    // v1.8.12 W3 (audit-1 gap 3): health-thought helpers. The worst
    // live injury (by severity), the most vivid SURVIVAL/FEAR memory,
    // and the person named in that memory (the helper, when there was
    // one) — all read from the person's own live state and episodic
    // record, so the thought is about an injury that is really there.
    private static BodyCondition worstInjuryCondition(Person p) {
        BodyCondition worst = null;
        for (BodyCondition c : p.body.conditions) {
            switch (c.type) {
                case FRACTURE: case SPRAIN: case BURN: case CUT: case BITE:
                case BRUISE: case INFECTION: case TOOTHACHE:
                    if (worst == null || c.severity > worst.severity) worst = c;
                    break;
                default:
                    break;
            }
        }
        return worst;
    }

    private static Memory mostVividInjuryMemory(Person p) {
        Memory best = null;
        for (Memory m : p.mind.episodic) {
            if (!Memory.SURVIVAL.equals(m.kind) && !Memory.FEAR.equals(m.kind)) continue;
            if (best == null || m.vividness > best.vividness) best = m;
        }
        return best;
    }

    private static Person injuryHelper(Sim sim, Memory mem) {
        if (mem == null || mem.people.isEmpty()) return null;
        Person q = sim.getPerson(mem.people.get(0));
        return q != null && q.alive ? q : null;
    }

    /** Health lines, built from the live injury and the most vivid
     *  injury memory — the part that hurts is named, and so is the
     *  person who helped, when there was one. */
    private static String[] healthPool(Sim sim, Person p, Candidate c) {
        List<String> lines = new ArrayList<>();
        BodyCondition injury = worstInjuryCondition(p);
        Memory mem = mostVividInjuryMemory(p);
        String part = null;
        if (injury != null && injury.part != null) {
            part = injury.part.displayName;
            // A sprained foot reads as an ankle, not a foot.
            if (injury.type == Types.ConditionType.SPRAIN && injury.part == BodyPart.FOOT_LEFT) part = "left ankle";
            if (injury.type == Types.ConditionType.SPRAIN && injury.part == BodyPart.FOOT_RIGHT) part = "right ankle";
        }
        if (injury != null) {
            switch (injury.type) {
                case FRACTURE:
                    lines.add("My " + part + " still throbs when I put weight on it. Every step reminds me it is broken.");
                    lines.add("I keep testing my " + part + ", like it might have healed while I was not looking. It has not.");
                    lines.add("The break in my " + part + " aches in the night and wakes me. I lie there listening to it throb.");
                    lines.add("I am so tired of this " + part + ". It hurts, and it will hurt for weeks, and there is nothing to do but wait.");
                    lines.add("The splint on my " + part + " itches and I cannot scratch under it, and the bone underneath is still mending.");
                    lines.add("I counted the days since my " + part + " broke and stopped counting. It still hurts the same.");
                    lines.add("Putting weight on my " + part + " is a mistake I keep making once a day, and it keeps teaching me.");
                    lines.add("The break feels like a stranger living in my " + part + ", and it will be there for weeks.");
                    break;
                case SPRAIN:
                    lines.add("My " + part + " is still swollen. I favour it without thinking now.");
                    lines.add("I put weight on my " + part + " and it bites back. I am learning to walk around it.");
                    lines.add("The swelling has gone down a little, but my " + part + " still catches me when I am not careful.");
                    lines.add("I turn my " + part + " wrong and the whole day stops for a second. Then it starts again, slower.");
                    lines.add("The sprain in my " + part + " is the kind of hurt that lies to me — fine when I sit, angry when I stand.");
                    lines.add("I keep pressing my " + part + " to see if it is better yet. It is not better yet.");
                    break;
                case BURN:
                    lines.add("The burn on my " + part + " still stings whenever I brush it against anything.");
                    lines.add("My " + part + " itches where the burn is healing, and I have to stop myself scratching it raw.");
                    lines.add("The burned skin on my " + part + " is tight and shiny and it pulls when I move. I move less.");
                    lines.add("I keep the burn on my " + part + " covered from the sun, and uncovered from everything else, and neither feels right.");
                    lines.add("Every time the burn on my " + part + " catches on something I hiss through my teeth like a stranger. It is my own skin.");
                    break;
                default:
                    lines.add("The " + (part == null ? "wound" : part) + " still hurts. I keep checking it, like looking at it will make it better.");
                    lines.add("I keep looking at my " + (part == null ? "wound" : part) + ", like looking at it will make it better.");
                    lines.add("Every time I move my " + (part == null ? "wound" : part) + " I am reminded it is still hurt.");
                    lines.add("My " + (part == null ? "wound" : part) + " is still tender. I press it, then wish I had not.");
                    lines.add("I keep pressing my " + (part == null ? "wound" : part) + " to see if it is any better. It is not any better.");
                    lines.add("My " + (part == null ? "wound" : part) + " twinges every time I forget about it, which is never for long.");
                    lines.add("I am sore in a way that does not go away when I sit down. It just waits.");
                    lines.add("The ache does not leave when I rest. It just waits for me to move again.");
                    lines.add("I am sore everywhere and nowhere in particular, and sitting down does not help.");
                    lines.add("My body aches in a way that sleep does not fix. It just waits.");
                    lines.add("Every part of me hurts a little, and no part hurts enough to point at.");
                    lines.add("The soreness follows me from the work to the rest and back again, like a shadow.");
                    lines.add("The soreness is in my bones today, deep down where rest cannot reach it.");
                    lines.add("I woke up sore and went to bed sore, and the day in between did not help.");
                    lines.add("My body complains about everything I ask it to do, and I ask it anyway.");
                    lines.add("The ache is a low hum underneath everything, and I have learned to work through the noise.");
                    lines.add("I am sore in places I did not know could be sore, and the island does not care.");
                    break;
            }
        }
        if (mem != null && c.other != null) {
            lines.add(c.other.firstName + " did not have to carry me, and I keep thinking about that.");
            lines.add("I keep going back to it — " + c.other.firstName + " was there, and " + Phrasing.subj(c.other) + " did not leave.");
            lines.add("What happened still sits in my head. " + c.other.firstName + " helped me, and I have not forgotten it.");
            lines.add(c.other.firstName + " stayed with me through the worst of it, and I do not have the words for what that means yet.");
            lines.add("I owe " + c.other.firstName + " more than I can say. I keep the debt in my head like a knot I do not want to untie.");
            lines.add("When it happened, " + c.other.firstName + " was the one who did not look away. I think about that most nights.");
            lines.add("I was not alone, because " + c.other.firstName + " was there, and that is the part I keep coming back to.");
            lines.add(c.other.firstName + " held the hurt with me, and I have not stopped being grateful.");
            lines.add("If " + c.other.firstName + " had not been there, I do not know what would have happened. I try not to think about that part.");
            lines.add("I keep seeing " + c.other.firstName + "'s face from that day, calm when I could not be.");
            lines.add(c.other.firstName + " did not make a fuss of it. That is why it stays with me.");
            lines.add("There are people you remember for the worst day, and " + c.other.firstName + " is one of them, for the best reason.");
        } else if (mem != null) {
            lines.add("What happened to me is still in my head. I keep replaying it.");
            lines.add("I was alone when it happened, and I keep thinking about how alone that felt.");
            lines.add("The worst of it comes back at the wrong times — mid-task, mid-sentence, out of nowhere.");
            lines.add("I tell myself it is over, and my body does not believe me yet.");
            lines.add("The memory comes back when my hands are busy, as if it were waiting for a free minute.");
            lines.add("I go over it again, looking for the part I could have done differently, and I never find it.");
            lines.add("It is the kind of day that does not end when the sun goes down. It just gets quieter.");
            lines.add("I survived it, and that is the only sentence about it that feels true.");
        }
        if (lines.isEmpty()) lines.add("I hurt, and there is nothing to do about it but keep going.");
        return lines.toArray(new String[0]);
    }

    /** A supply this person is running out of (or afraid of), or null.
     *  v1.8.12 W2 (deep gap 9): 0 pills is not "one pill left" — it is
     *  OUT, with its own pool ("metformin-out"); same for the inhaler
     *  ("inhaler-out"). The trigger list still just tests non-null. */
    private static String supplyWorry(Sim sim, Person p) {
        if (p.diabetic && p.metforminPills == 0) return "metformin-out";
        if (p.diabetic && p.metforminPills == 1) return "metformin";
        if (p.asthmatic && p.inhalerPuffs == 0) return "inhaler-out";
        if (p.asthmatic && p.inhalerPuffs <= 10) return "inhaler";
        if (p.asthmatic && p.body.hasCondition(Types.ConditionType.ASTHMA_ATTACK)) return "asthma";
        if (p.smoker && p.cigarettes <= 0
                && p.body.hasCondition(Types.ConditionType.NICOTINE_WITHDRAWAL)) return "cigarettes";
        if (p.shellfishAllergy) {
            for (FoodItem f : sim.island.foodStores) {
                if (f.kind == Types.FoodKind.SHELLFISH && f.meals > 0
                        && !f.isSpoiled(sim.elapsedMinutes)) return "shellfish";
            }
        }
        return null;
    }

    /** Most disliked living adult (affinity <= -20), or null. */
    private static Person mostDisliked(Sim sim, Person p) {
        Person worst = null;
        double worstAff = -20;
        for (Person q : sim.people) {
            if (!q.alive || q.id == p.id || q.ageYears == 0) continue;
            double aff = p.affinityTo(q.id);
            if (aff < worstAff) { worstAff = aff; worst = q; }
        }
        return worst;
    }

    /** Most liked living adult (affinity >= 40), or null. */
    private static Person mostLiked(Sim sim, Person p) {
        Person best = null;
        double bestAff = 40;
        for (Person q : sim.people) {
            if (!q.alive || q.id == p.id || q.ageYears == 0) continue;
            double aff = p.affinityTo(q.id);
            if (aff > bestAff) { bestAff = aff; best = q; }
        }
        return best;
    }

    /** Latest log entry of a category inside the window, or null.
     *  Scans backwards from the newest entry and stops at the window edge,
     *  so it is cheap. */
    private static EventLog.Entry recentEntry(Sim sim, long now, long window, String category) {
        List<EventLog.Entry> entries = sim.log.entries();
        for (int i = entries.size() - 1; i >= 0; i--) {
            EventLog.Entry e = entries.get(i);
            if (e.minute < now - window) break;
            if (category.equals(e.category)) return e;
        }
        return null;
    }

    // v1.6.2 aliveness helpers.

    /** True when the activity is hands-on work (not rest, talk or idling). */
    private static boolean isWorkActivity(Types.Activity a) {
        switch (a) {
            case FORAGE: case FISH: case COLLECT_WATER: case COLLECT_FIREWOOD:
            case MAKE_FIRE: case TEND_FIRE: case BUILD_SHELTER: case COOK:
            case HUNT: case GATHER_HERBS: case MAKE_TOOL: case MAINTAIN:
            case BUILD_RAFT: case BUILD_COLLECTOR: case DIG_LATRINE:
            case DRY_FOOD: case MAKE_SALT: case PLANT_TREE: case MAKE_SOS:
            case TEND_SIGNAL_FIRE: case MAKE_CLOTHES: case TEND_WOUND:
                return true;
            default:
                return false;
        }
    }

    /** Plain name for a place, fitting "the beach is home now" lines. */
    private static String placeName(Types.Place place) {
        if (place == null) return "the beach";
        switch (place) {
            case BEACH: return "the beach";
            case JUNGLE: return "the jungle";
            case STREAM: return "the stream";
            case SPRING: return "the spring";
            case CAVE: return "the cave";
            case HILLTOP: return "the hilltop";
            case CLIFFS: return "the cliffs";
            case COVE: return "the cove";
            case CRATER: return "the crater";
            case FAR_BEACH: return "the far beach";
            case MANGROVE: return "the mangrove";
            case VALLEY: return "the valley";
            case OLD_SETTLEMENT: return "the old settlement";
            case FALLS: return "the falls";
            case SIGNAL_POINT: return "the signal point";
            case DEEP_JUNGLE: return "the deep jungle";
            default: return "the beach";
        }
    }

    /** The other party of this person's most recent dialogue, or null. */
    private static Person dialoguePartner(Sim sim, Person p) {
        for (int i = sim.dialogues.size() - 1; i >= 0; i--) {
            Dialogue d = sim.dialogues.get(i);
            if (d == null) continue;
            if (d.speakerId == p.id) return sim.getPerson(d.listenerId);
            if (d.listenerId == p.id) return sim.getPerson(d.speakerId);
        }
        return null;
    }

    /** One spoken turn in a rendered dialogue entry: `Name: "line"`. */
    private static final Pattern DIALOGUE_LINE = Pattern.compile("([A-Z][a-z]+): \"([^\"]+)\"");

    /**
     * v1.7.3 dialogue coherence: the first line in a dialogue entry
     * spoken by someone other than p — the partner's own words, for a
     * thought that quotes them. The entry renders as
     * {@code A: "line1" B: "line2" ...}. Null when the entry has no line
     * from anyone else (should not happen — a dialogue has two voices).
     */
    private static String dialogueQuoteFor(Person p, String dialogueText) {
        if (dialogueText == null) return null;
        Matcher m = DIALOGUE_LINE.matcher(dialogueText);
        while (m.find()) {
            if (!m.group(1).equals(p.firstName)) return m.group(2);
        }
        return null;
    }

    /** "Maya found a fresh spring bubbling out of the rock." -> "a fresh spring bubbling out of the rock" */
    private static String discoveryPlaceName(String text) {
        int i = text.indexOf(" found ");
        if (i < 0) return null;
        String rest = text.substring(i + " found ".length());
        if (rest.endsWith(".")) rest = rest.substring(0, rest.length() - 1);
        return rest;
    }

    // ------------------------------------------------------------ line pools

    /** Pick a line for the trigger, in character. Personality bends the
     *  wording: high neuroticism gets the shakier variants, low
     *  neuroticism the steadier ones; person-specific lines fire first
     *  when they apply. {other} is replaced with the other person's
     *  first name. */
    private static String pickLine(Sim sim, Person p, Candidate c) {
        String[] pool = poolFor(sim, p, c);
        if (pool == null || pool.length == 0) return null;
        // Drop lines whose placeholders cannot be filled (a discovery
        // line with no place, a grief line with no one to grieve, a
        // reflection line with no skill learned).
        List<String> usable = new ArrayList<>();
        for (String line : pool) {
            if (c.other == null && line.contains("{other}")) continue;
            if (c.placeName == null && line.contains("{place}")) continue;
            if ((c.detail == null || !c.detail.startsWith("skill:")) && line.contains("{skill}")) continue;
            // v1.8.12 W4: a "tomorrow" line is only usable when the
            // candidate carries the intent it names.
            if ((c.detail == null || !c.detail.startsWith("intent:")) && line.contains("{intent}")) continue;
            // v1.7.3 dialogue coherence: a quote line is only usable when
            // the candidate carries a real quote from a real dialogue.
            if ((c.detail == null || !c.detail.startsWith("quote:")) && line.contains("{quote}")) continue;
            // v2.0: a worry is not a comfort. "The day felt lighter for it" does not go
            // with "7 meals for 15 of us."
            // And "it has been everything to me" needs words that could be: thanks, care, a kindness.
            if (line.contains("{quote}") && c.detail != null && !WARM.matcher(c.detail).find()
                    && (line.contains("everything to me") || line.contains("shape of a whole day"))) continue;
            if (line.contains("{quote}") && c.detail != null && grim(c.detail)
                    && (line.contains("lighter") || line.contains("helped more") || line.contains("shape of a whole day")
                    || line.contains("everything to me"))) continue;
            usable.add(line);
        }
        if (usable.isEmpty()) return null;
        pool = usable.toArray(new String[0]);
        // v1.8.12 W8 (uniqueness TIER 1 — the placeholder leak): the
        // pick MUST see the filled line, not the raw template. The
        // base gate (pickLogOrNull) hashes the string it is handed,
        // but the log records the FILLED line — "{other} and I shared
        // a meal" hashes differently from "Daniel and I shared a meal"
        // (names normalise to {p}, placeholders do not), so a pick on
        // the raw template never saw the use and the same companion
        // base fired 8-10x in 30 days. Fill every placeholder here,
        // before the slice and the pick, so the checked base is the
        // logged base.
        for (int i = 0; i < pool.length; i++) {
            String line = pool[i];
            if (c.other != null) {
                line = line.replace("{other}", c.other.firstName);
                // v1.6.2 uniqueness: {opro}/{oposs}/{oobj} are the other
                // person's pronouns — a bare "they" for one named person is
                // a defect ("I wonder what Grace is thinking... They have
                // gone quiet" must read "She has gone quiet").
                line = line.replace("{oproCap}", Phrasing.subjCap(c.other));
                line = line.replace("{opro}", Phrasing.subj(c.other));
                line = line.replace("{oposs}", Phrasing.poss(c.other));
                line = line.replace("{oobj}", Phrasing.obj(c.other));
            }
            if (c.placeName != null) line = line.replace("{place}", c.placeName);
            // v1.8.12 W4: the standing intent fills the "tomorrow" slot.
            if (c.detail != null && c.detail.startsWith("intent:")) {
                line = line.replace("{intent}", c.detail.substring("intent:".length()));
            }
            // v1.7.3 dialogue coherence: the quoted line from the actual
            // conversation fills the "{quote}" slot — the reader can follow
            // the referent back to the dialogue itself.
            if (c.detail != null && c.detail.startsWith("quote:")) {
                line = line.replace("{quote}", c.detail.substring("quote:".length()));
            }
            // v1.4 consciousness: the learned skill fills the "I used to… now I…" line.
            if (c.detail != null && c.detail.startsWith("skill:")) {
                line = line.replace("{skill}", c.detail.substring("skill:".length()));
            }
            pool[i] = line;
        }
        // Neuroticism bends the pick: the anxious half of the pool for
        // high-neuroticism people, the steadier half for the calm.
        int start = 0, end = pool.length;
        if (pool.length >= 4) {
            if (p.mind.neuroticism >= 55) end = (pool.length + 1) / 2;
            else if (p.mind.neuroticism <= 40) start = pool.length / 2;
        }
        String[] slice = new String[end - start];
        System.arraycopy(pool, start, slice, 0, end - start);
        // v1.8.12 W8: thoughts are logged lines, so they pick through
        // pickLogOrNull (rolling 7-day base retirement, never the
        // forever full-line gate — see Phrasing.pickLog). When the
        // whole pool was used within 7 days, the pick is null and the
        // thought is skipped (maybeThink returns) — the voice stays
        // quiet rather than repeating itself (see Phrasing.pickLogOrNull).
        String line = Phrasing.pickLogOrNull(sim, sim.thoughtRng, slice);
        // v1.8.12 W2 (deep gap 2): a slice is 2 lines of a 4-line pool —
        // once both bases are retired, prefer the rest of the pool over
        // repeating a retired line. Only when the whole pool is retired
        // does the pick come back null (the thought is skipped).
        // The extra draw is on thoughtRng (display-only), never sim.rng.
        if ((start > 0 || end < pool.length) && line == null) {
            line = Phrasing.pickLogOrNull(sim, sim.thoughtRng, pool);
        }
        return line;
    }

    /** Person-specific lines come first in each pool; generic lines follow.
     *  The caller checks the person's name / state to decide which slice
     *  applies. */
    private static String[] poolFor(Sim sim, Person p, Candidate c) {
        String trigger = c.trigger;
        switch (trigger) {
            case FEAR: return new String[]{
                "Every sound out there could be something. I keep telling myself it's just the wind, and I keep not believing it.",
                "It's so dark. Back home I never noticed how dark dark can be.",
                "I don't want to close my eyes. What if something comes while I'm asleep?",
                "If the fire goes out tonight we're just sitting here in the black with nothing.",
                "I keep listening for the boat. I know it's not coming. I keep listening anyway.",
                "The jungle sounds different at night. I don't like what it sounds like.",
                "The dark here is not like city dark. There are no streetlights to come back to.",
                "I keep my back to the fire and my eyes on the trees. It does not help much.",
                "Every crack of a twig makes my heart jump. I am so tired of jumping."};
            case HUNGER: return p.body.hunger < 20 ? hungerPool() : hungerGradedPool();
            case THIRST: return p.body.thirst < 20 ? thirstPool() : thirstGradedPool();
            case HOMESICK: return homesickPool(p);
            case DESPAIR: return new String[]{
                "What's the point? We do the same things every day and nothing gets better.",
                "I can't do this anymore. I really can't. I'm just... done.",
                "Maybe it would be easier if I just stopped. Stopped trying, stopped hoping. Just stopped.",
                "Nobody would even notice if I gave up. They've all got their own problems.",
                "I'm so tired of being scared and hungry and tired. So tired.",
                "This island doesn't want us here. I can feel it. It would be easier to let it win.",
                "I am so tired of being the strong one. I was never the strong one.",
                "Maybe nobody is coming. Maybe this is just it, forever.",
                "I do not know how much longer I can keep pretending I am all right."};
            case ANSWER: return answerPool(p);
            case HOPE: return new String[]{
                "The fire is lit and we're all fed and for once it feels like we might actually make it.",
                "I did something today I couldn't do yesterday. That's not nothing. That's something.",
                "Maybe we can build a real life here. Not just survive — actually live.",
                "Today felt like a beginning instead of an ending. I didn't expect that.",
                "We have a fire, we have food, we have each other. It is not nothing. It is almost everything.",
                "I laughed today. A real laugh. I had forgotten what that sounded like.",
                "The island is hard, but we are harder. Most days, anyway.",
                "Today I felt like we might actually be all right, and I held on to that feeling all day.",
                "Something good happened today, and I am writing it down in my head so I do not forget it."};
            case GRIEF: return new String[]{
                "{other} is gone and the island just... carries on. That feels wrong.",
                "I keep expecting to see {other} by the fire. Then I remember.",
                "I don't know what to say to anyone. There's nothing to say. They're just gone.",
                "We buried {other} and then we had to go and find food anyway. Life doesn't stop. That's the worst part.",
                "I keep setting aside a share of food for {other} before I remember. Then I have to eat it myself, and it tastes like nothing.",
                "The camp feels emptier in a way I cannot point to. It is just... quieter."};
            case RESENTMENT: return new String[]{
                "I'm sick of {other} acting like {opro} knows better. {oproCap} doesn't. None of us do.",
                "{other} took the easy job again. Of course {opro} did. And I'm the one hauling wood.",
                "I smiled at {other} today and I didn't mean it. I don't know when I started doing that.",
                "If {other} says one more thing about how we should do this, I swear.",
                "{other} left the work half done again. Of course {opro} did.",
                "I bit my tongue so hard today it bled. All because of {other}."};
            case ATTRACTION: return new String[]{
                "I caught myself watching {other} today. Just... watching. I don't know what that means yet.",
                "{other} laughed at something I said and for a second I forgot where we are.",
                "It's strange, feeling something like this here. Wrong, maybe. But it's there.",
                "I like the way {other} looks when {opro} is working. I shouldn't be thinking about that. I am anyway.",
                "When {other} smiles, the whole camp feels warmer for a second.",
                "I keep finding reasons to be near {other}. I am not fooling anyone, least of all myself.",
                "{other} caught my eye today, and I looked away too fast, and I hope nobody noticed.",
                "I like the way {other} talks when {opro} forgets to be careful. That is when {opro} is most honest.",
                "There is something about {other} that makes the island feel smaller, and warmer, and less far from home.",
                "I keep finding excuses to talk to {other}, and {opro} keeps finding excuses to answer.",
                "{other} smiled at me today and I have been thinking about it for hours. That is ridiculous. I know it is ridiculous.",
                "When {other} is near, the work feels lighter, and I do not know whether to be glad or worried about that."};
            case DOUBT: return doubtPool(p);
            case PREGNANCY: return new String[]{
                "The baby kicked today. In all of this, the baby kicked. I don't know whether to laugh or cry.",
                "I keep counting the days on my fingers like a child. It never comes out to a number I like.",
                "What if something goes wrong? There's no hospital. There's no one. There's just us and this beach.",
                "I have to stay strong for two people now. I don't get to fall apart. That's the deal I made.",
                "I wonder if the baby can hear the sea. I hope the sea sounds kind.",
                "I talk to the baby sometimes, when nobody is listening. I tell it about home.",
                "My back aches and my feet are swollen and I would not trade this for anything. That surprises me."};
            case SUPPLIES: return suppliesPool(p);
            case HEALTH: return healthPool(sim, p, c);
            case COLD: return new String[]{
                "I'm cold all the way through. Not shivery cold — deep cold, like my bones are cold.",
                "I can't get warm. I sit by the fire and I'm still cold.",
                "My teeth chattered so hard I thought they would crack.",
                "I dream of blankets. Warm, heavy blankets. I wake up cold anyway."};
            case LONELY: return new String[]{
                "I need to talk to someone. Anyone. Just hear a voice that isn't my own head.",
                "Everyone's busy and I'm just... here. Alone in a crowd.",
                "I miss hearing my own name said like it means something.",
                "I would tell a stranger my whole life story right now, just to talk.",
                "I keep starting conversations in my head and finishing them alone. It is not the same.",
                "Nobody has said my name all day, and I did not notice until now, and now I cannot stop noticing.",
                "I want to sit next to someone and say nothing at all, just so I am not alone with my thoughts.",
                "The camp is full of people and I have never felt further from anyone. That is a strange thing to feel.",
                "I miss being known — someone who knows my laugh, my bad days, my name said properly."};
            case SUCCESS:
                // A discovery and a fire are different good days.
                if (c.placeName != null) return new String[]{
                    "There's {place} out there. I found it. Maybe this island has more to give than we thought.",
                    "We found something today. It feels like the island finally gave us something back.",
                    "I keep thinking about {place}. It's ours now, in a way. We found it first.",
                    "I keep going back to {place} in my head. It is the best thing that has happened since the boat.",
                    "We found {place} and for the first time I felt lucky, not just alive."};
                return new String[]{
                    "I did it. I actually made fire. With my own hands. I didn't think I had that in me.",
                    "The fire is going and the night feels less big. I can breathe a little.",
                    "My hands did it. My hands, that used to type all day. They made fire.",
                    "I keep looking at the fire to make sure it is still there. It is. I made it. It is still there."};
            // v1.4 consciousness: self-reflection — who they are becoming.
            case REFLECTION: return reflectionPool(p, c);
            // v1.6.2 aliveness: light triggers — the voice noticing the day.
            case WORK: return workPool(p);
            case PLACE: return placePool(p);
            case COMPANION: return companionPool(p);
            case WEATHER: return weatherPool(sim, p);
            case DIALOGUE: return dialoguePool(p);
            case MOMENT: return momentPool(p);
            case FOOD: return foodPool(p);
            // v1.8.12 W4: tomorrow (from the standing intent) and habit
            // (the founder's own repeated behaviour, in the inner voice).
            case TOMORROW: return new String[]{
                "Tomorrow I'll finish {intent}. I said it out loud in my head, so now I have to.",
                "Tomorrow, {intent} first. Before anything else. I keep telling myself that.",
                "I am not done with {intent}. Tomorrow I go back to it, first thing.",
                "Tomorrow I'll get {intent} done. It is the one thing I keep coming back to.",
                "{intent} is still waiting for me. Tomorrow, it does not wait any longer.",
                "I keep putting {intent} off and then thinking about it all evening. Tomorrow, it gets done.",
                "First light tomorrow, I am back on {intent}. No excuses, no delays.",
                "I dreamed about {intent} last night — the finished version, standing there, done. Tomorrow I make it real.",
                "Tomorrow I will finally get {intent} finished, and I will stop carrying it around in my head.",
                "I keep a list in my head and {intent} is at the top of it, underlined twice. Tomorrow, top of the day.",
                "Everyone is waiting on {intent}, even if nobody says so. Tomorrow, I deliver.",
                "I have thought about {intent} so much I could build it in my sleep. Tomorrow I build it awake."};
            case HABIT: {
                return habitLines(p);
            }
            default: return null;
        }
    }

    /** Severe hunger lines (hunger below 20): the need is desperate. */
    private static String[] hungerPool() {
        return new String[]{
            "My stomach has been growling so long I stopped noticing it, and then I noticed it again.",
            "I would eat anything right now. Anything. I keep thinking about the fridge at home and I hate myself for it.",
            "I keep doing the math on how many meals we have left and the number keeps getting smaller.",
            "I'm so hungry I'm angry, and I'm angry that I'm hungry. It's not anyone's fault and that makes it worse.",
            "If I think about food too long I get angry, so I try to think about anything else.",
            "My stomach is a knot. It has been a knot for days.",
            "I would trade anything for a sandwich. Anything I own, which is nothing, but still."};
    }

    /** Thirst lines while the need is building (below 50, above 20):
     *  dry, distracted, still working — not desperate yet. */
    private static String[] thirstGradedPool() {
        return new String[]{
            "My mouth is getting dry. I keep working anyway, but my tongue sticks to my teeth.",
            "I am thirsty enough to notice it with every swallow. Not desperate yet. Just... there, all the time.",
            "My throat is dry and the work does not stop for it. I will drink soon. I keep saying that.",
            "I keep thinking about the stream. Cold water, cupped hands. It is all I want right now, and I still have work to do.",
            "My lips are dry and cracked, and I keep licking them, and it does not help at all.",
            "The water is right there, in the stream, and I am still here working. Soon. I keep saying soon.",
            "I dream of a cold drink while I am awake, which is a strange thing, and I do it anyway.",
            "Thirst is a small voice that gets louder the longer I ignore it. I hear it now, clear as anything."};
    }

    /** Hunger lines while the need is building (below 50, above 20). */
    private static String[] hungerGradedPool() {
        return new String[]{
            "My stomach is starting to complain. Not empty yet, just reminding me it exists.",
            "I am getting hungry. The work feels heavier already, and I have not even stopped.",
            "I keep thinking about dinner, and dinner is hours away. My stomach does not care about the schedule.",
            "A hollow feeling, low down. I can still work through it, but it is getting louder.",
            "My stomach growled so loud someone turned around. I pretended not to notice.",
            "Hunger is starting to make the edges of everything sharp. Food soon, or I will start snapping.",
            "I keep smelling food that is not there, and my stomach believes it every time.",
            "The hollow feeling is back, right on schedule, and dinner is still hours away."};
    }

    /** Severe thirst lines (thirst below 20). */
    private static String[] thirstPool() {
        return new String[]{
            "My mouth tastes like sand. I keep swallowing and there's nothing to swallow.",
            "Water. That's all I can think about. Just water.",
            "I dreamt about a glass of cold water last night. I woke up and my throat was on fire.",
            "I keep licking my lips and it only makes them drier.",
            "The stream sounds so close and so far away at the same time."};
    }

    /**
     * v1.8.12 W4 (audit-1 gap 12): the person's own habit, as an inner
     * thought — matched on the habit text from {@link Personality}
     * (Frank counts things, Maya hums and checks her dead phone,
     * Hannah talks to her belly, and so on for the whole cast).
     * Null when no habit maps to a thought line.
     */
    static String[] habitLines(Person p) {
        if (p == null || p.mind == null || p.mind.personality == null) return null;
        for (String habit : p.mind.personality.habits) {
            if (habit == null) continue;
            String h = habit.toLowerCase(java.util.Locale.US);
            if (h.contains("counts things")) return new String[]{
                "I counted the firewood again — forty-one logs, same as yesterday. Counting steadies me, even when there is nothing to count.",
                "I counted the meals in the store twice, then a third time, because the number did not feel real.",
                "I keep count of the days on my fingers, then lose track, then start over. Counting is the only calendar I have.",
                "I counted the people at the fire tonight, one by one, and everyone was there. That is the only count that matters."};
            if (h.contains("mental ledger")) return new String[]{
                "I keep a tally in my head of who owes what. It is not about the debt. It is about knowing where I stand with people.",
                "I ran the ledger in my head again — who carried what, who owes whom a favour. The numbers never quite balance.",
                "Somebody did me a kindness today and I wrote it down in my head, in the ledger, where I keep the things that matter.",
                "I keep the ledger in my head even when I sleep, and it never once asked me for anything back."};
            if (h.contains("hums when")) return new String[]{
                "I caught myself humming again, off-key, without noticing. It is what I do when I am nervous. I am nervous a lot, out here.",
                "I hummed while I worked and did not notice until someone smiled at me. The tune was from home, of course.",
                "A song got stuck in my head while I worked, and I hummed it until the words came back, and then I hummed it some more.",
                "I hummed a lullaby I barely remember, and the tune was older than I am, and it steadied me."};
            if (h.contains("dead phone")) return new String[]{
                "I checked my phone again. It is dead. It has been dead for days and my hand still reaches for it, like it forgot.",
                "My thumb keeps swiping at a dead screen. Old habits do not die, even when the phone does.",
                "I caught myself reaching for my phone to check the time, and laughed, because the time here is the sun.",
                "I held my dead phone in my hand for a while, just holding it, like it was a photograph of home."};
            if (h.contains("talks to her belly")) return new String[]{
                "I talked to the baby while I worked, quiet, so nobody would hear. It helps, having someone to talk to, even a small one.",
                "I told the baby about the day while I worked, like a little report. The kicking slowed, like it was listening.",
                "I rested my hand on my belly while I worked and felt the baby move, and for a second the island felt smaller.",
                "I whispered to the baby about the rain, and the sea, and the fire, like a bedtime story for two."};
            if (h.contains("organises whatever")) return new String[]{
                "I organised the firewood by size without thinking about it. Someone has to keep the small things in order, or nothing is.",
                "I lined the tools up straight without meaning to. Order is a habit, and habits are all I have left of home.",
                "I sorted the stores by size and date, twice, because straight lines make the camp feel like a place.",
                "I straightened the firewood one more time, because straight lines are the closest thing to home I have."};
            if (h.contains("plans routes")) return new String[]{
                "I keep planning routes in my head — the quickest way to the stream, the stream to the fire. There is nowhere to drive, and I still plan the roads.",
                "I mapped the walk to the cove in my head, turn by turn, like a delivery route. Old job, new island.",
                "I planned the quickest way to the stream and back, then walked it the slow way, because there is nowhere to be in a hurry.",
                "I planned the route to the spring in my head, step by step, and then I walked it, and the plan held."};
            if (h.contains("reaches for a cigarette")) return new String[]{
                "My hand reached for a cigarette that is not there. It does that ten times a day and every time it surprises me.",
                "I patted my pockets for a lighter I do not have, then laughed at myself, then wanted one anyway.",
                "The craving comes at the same times every day — after food, after work, after nothing at all. I ride it out, again.",
                "I caught myself looking for a cigarette in the dark, and laughed, because the dark is the only place left to look."};
            if (h.contains("braids grass")) return new String[]{
                "I braided grass while I thought, without noticing. My fingers need something to do while my head works.",
                "I twisted a length of grass into a cord while I thought, and it came out straight, and I kept it.",
                "My hands braided grass on their own while my head was somewhere else. They are learning faster than I am.",
                "I braided a cord from grass and tied it around my wrist, so my hands would remember the shape of it."};
            if (h.contains("takes things apart")) return new String[]{
                "I took the shelter lashing apart in my head, piece by piece, looking for the weak spot. It is how I think now.",
                "I worked out how the raft lashing comes apart, just by looking at it. I could fix it blind, if I had to.",
                "I keep taking things apart in my head — the shelter, the raft, the fire. Knowing how they come apart is knowing how they hold.",
                "I took the fire apart in my head — the stones, the wood, the air — and put it back together, better."};
            if (h.contains("talks through problems")) return new String[]{
                "I talked the problem through out loud and halfway through I heard the answer. Saying it helps, even with no one listening.",
                "I explained the problem to the sea, out loud, and halfway through I knew the answer. The sea is a good listener.",
                "I talked myself through the job out loud, step by step, and the steps came easier once they were words.",
                "I talked the day through out loud while I worked, and the work went faster with the talking."};
            if (h.contains("names plants")) return new String[]{
                "I named the plants as I passed them, out loud, like a roll call. It keeps their names in my head, where they belong.",
                "I greeted the plants by name as I passed — the ones I know, and the ones I am still learning. It keeps me honest.",
                "I said the plant names out loud as I walked, like a test, and I passed, mostly, and the jungle did not mind.",
                "I named a new plant today, one I had not seen before, and the name stuck, and now it is mine."};
            if (h.contains("shelves things")) return new String[]{
                "I lined the stores up straight, twice. If the food is in straight lines, the camp feels a little more like a place.",
                "I stacked the food in neat rows, labels out, like a shop shelf. Old habits make the camp feel like a place.",
                "I rearranged the stores until they sat straight, and the camp felt a little more like somewhere people live.",
                "I lined the water jars up in a row, full to the brim, and the sight of them steadied me."};
            if (h.contains("taps his foot") || h.contains("paces while")) return new String[]{
                "I caught myself pacing while I thought, wearing a path in the sand. Sitting still feels wrong, like waiting for something.",
                "I paced the length of the beach while I thought, and the thinking went faster with my feet moving.",
                "I caught my foot tapping while I waited, and stopped it, and then it started again on its own.",
                "I paced from the fire to the water and back, thinking, and the thinking came clearer with every lap."};
            if (h.contains("cracks his knuckles")) return new String[]{
                "I cracked my knuckles before I lifted the log, like always. It is the only warning my hands give me.",
                "I cracked my knuckles and the sound carried across the camp, and someone laughed, and I laughed too.",
                "My knuckles cracked before the heavy lift, like a starter pistol nobody else can hear.",
                "I cracked my knuckles before the climb, like always, and the sound was small and familiar and mine."};
            if (h.contains("frames scenes")) return new String[]{
                "I framed the camp with my hands, like a photograph. It would have been a good one.",
                "I held my hands up to frame the sunset, like a picture, and wished I had a camera, and then I just watched it.",
                "I framed the fire with my fingers, like a shot, and the light was perfect, and nobody else saw it but me.",
                "I framed the sea with my hands at sunset, and the picture was perfect, and I kept it in my head."};
            if (h.contains("notices what everyone else")) return new String[]{
                "I noticed the small things again — a cracked shell, a footprint that is not ours. Nobody else walks past the way I do.",
                "I spotted a footprint that is not ours, and a shell cracked in a way that means a bird got it. Small things, and I notice them all.",
                "I noticed the firewood is lower than yesterday, and the tide is higher, and nobody else seems to keep track.",
                "I noticed the tide is higher than yesterday, and the firewood is lower, and I said nothing, and I noticed."};
        }
        return null;
    }

    /** Work lines, chosen by what the person's hands are doing. */
    private static String[] workPool(Person p) {
        switch (p.activity) {
            case FORAGE: return new String[]{
                "My back aches from bending over these bushes, but the basket is filling up.",
                "Another handful of fruit. It is slow work, but it is honest work.",
                "I keep thinking I have checked this bush already. The jungle all looks the same after a while.",
                "My fingers are stained with juice and my basket is heavy. That is a good kind of tired.",
                "Every bush is a question: fruit, or nothing. I ask them all, one by one.",
                "The jungle gives, but it makes you work for it. Every meal out here is earned twice.",
                "I found a cluster nobody else had spotted, and for a minute I felt like I knew this place.",
                "Fruit, fruit, fruit. My hands are purple and my basket is full and I am not complaining."};
            case FISH: return new String[]{
                "The line tugs and my heart jumps every single time. Every single time.",
                "Patience. That is all fishing is. Patience, and wet feet.",
                "I used to buy fish in a shop. Now I stand in the sea and ask it nicely.",
                "The water is cold around my ankles and the line is tight and for once I am not thinking about anything else.",
                "A fish on the line is a promise of dinner. I hold my breath until it is in my hands.",
                "The sea does not owe me a fish. I remind myself of that every time the line stays still.",
                "I watch the float the way I used to watch a clock at work. It moves slower, and it matters more.",
                "Wet feet, salt on my lips, a fish in the bucket. This is the whole job, and it is enough."};
            case COLLECT_FIREWOOD: return new String[]{
                "Another armful. The pile never looks big enough until it is.",
                "Dry wood, wet wood — I can tell by the weight now. My hands learned before my head did.",
                "I carry wood, I stack wood, I burn wood. Some days that is the whole job, and it is enough.",
                "A blister on each hand now, matching. I wear them like I earned something.",
                "Every log I carry is a little bit of warmth for tonight. I count them that way.",
                "The woodpile is the one thing here that grows when I work and shrinks when I rest. Fair, I suppose."};
            case MAKE_FIRE: return new String[]{
                "Come on. Catch. I have done this before — I can do it again.",
                "My arms are tired from the bow drill. One more try. Just one more.",
                "Smoke! That is smoke. I am not imagining it. That is real smoke.",
                "My knees hurt from crouching and my lungs hurt from blowing, but the smoke is there. It is really there.",
                "Fire is the one thing I cannot fake. It either catches or it does not, and my hands know the difference.",
                "I talk to the tinder while I work. Encouragement, mostly. It does not seem to mind."};
            case TEND_FIRE: return new String[]{
                "The fire is the one thing here that does what I ask, most days.",
                "Feed it, watch it, keep it alive. It is almost like looking after a person.",
                "The fire sounds like someone breathing. Slow, steady. I like that sound.",
                "If the fire dies on my watch, everyone knows. That is a lot of pressure for a pile of sticks.",
                "A little more wood, a little less smoke. Keeping a fire is a conversation, not a chore.",
                "The embers glow when I stir them, like they were only sleeping. I like that they wait for me."};
            case BUILD_RAFT: return new String[]{
                "Every lashing I tie is a little bit of home, pulling closer.",
                "This raft has to hold. I keep checking the knots twice, just to be sure.",
                "One day this pile of logs is a boat. I have to believe that, or the work means nothing.",
                "The lashings are tighter than yesterday. My hands remember the knots now, even when my head forgets.",
                "I picture the raft on the water and my hands work faster. Hope is a good tool.",
                "Every log is a decision: this one holds, this one does not. I am getting better at choosing."};
            case WATCH_SEA: return new String[]{
                "Nothing on the horizon. Again. I will look again in an hour. I always do.",
                "The sea is so big. Somewhere out there, people are having ordinary days.",
                "I keep my eyes on the horizon and my hopes somewhere smaller, where they cannot get hurt.",
                "Another hour, another empty sea. I will look again anyway. That is the job.",
                "The horizon is a line that never changes, and I watch it like it might blink.",
                "Somewhere out there is a ship that does not know we are here. I watch for it anyway."};
            case COOK: return new String[]{
                "The pot smells like dinner. Real dinner. I forgot how good that smells.",
                "Stir, taste, stir again. Cooking over a fire is harder than a stove, and better, somehow.",
                "Everyone is waiting on this pot. No pressure. Just hunger.",
                "I burned the last batch a little. Nobody said anything. Everyone ate it anyway.",
                "Cooking for ten people over a fire is a different job than cooking for one in a kitchen. I am learning it.",
                "The smell of food pulls everyone to the fire like a bell. I like being the bell."};
            case EXPLORE: return new String[]{
                "Every step is somewhere no one from home has ever stood. That is a strange feeling.",
                "I keep expecting the jungle to end. It does not end. It just changes.",
                "There could be anything past these trees. Fruit, water, a way home. I have to look.",
                "Every new path feels like the first one. My legs are tired and my eyes are not.",
                "I mark the trees as I go, so I can find my way back. The island is big and I am small and careful.",
                "Every clearing feels like a secret the island kept until I was ready for it."};
            case GATHER_HERBS: return new String[]{
                "Grace said this one helps with pain. I hope Grace is right. Grace is usually right.",
                "I pick the leaves carefully, like they matter. They do matter. That is the point.",
                "One wrong leaf and someone gets sick. I check every one twice, then once more.",
                "The right leaf smells different from the wrong one, and I am learning the difference with my nose.",
                "Herbs are the island's medicine cabinet, and I am still learning where everything is kept.",
                "I carry the leaves like they are eggs. Break one and someone stays in pain."};
            case BUILD_SHELTER: return new String[]{
                "A roof that does not leak. That is the dream now. A dry place to sleep.",
                "Every wall I raise is a promise: we are staying, and we are staying dry.",
                "The roof leaks in one corner still. I know exactly which corner. It mocks me.",
                "A shelter is just sticks and leaves until the rain comes. Then it is everything.",
                "I test the roof with my hand, pressing for soft spots, like a doctor checking a patient.",
                "Every lashing I tie is a night someone sleeps dry. That is worth doing properly."};
            default: return new String[]{
                "One log, one stone, one fish at a time. That is how a camp gets built.",
                "My hands hurt and my back hurts and I am still going. That has to count for something.",
                "This work never ends, but neither do I. Not today, anyway.",
                "My hands know things now that my head never learned. The island teaches whether I want it to or not.",
                "I keep count of what I have done today, and the list is longer than I thought.",
                "Sweat in my eyes, dirt under my nails, and the job half done. That is a good day, out here.",
                "The work is the same every day and different every day, and I have stopped trying to explain that.",
                "My shoulders ache and my hands are rough and the camp is a little better than it was this morning.",
                "I do the work in front of me and the work behind me is already done. That is the whole trick.",
                "Some days the work feels endless. Then I look at what we have built, and it feels like a beginning."};
        }
    }

    /** Place lines, chosen by where the person is standing. */
    private static String[] placePool(Person p) {
        switch (p.location) {
            case BEACH: return new String[]{
                "The beach is home now. That still sounds strange, even to me.",
                "The waves come in and go out and come in again. Nothing here hurries, except us.",
                "Sand everywhere. In my shoes, in my hair, in my food. I have stopped minding.",
                "The tide line is full of things the sea did not want. I pick through them slowly, looking for anything useful.",
                "The beach at low tide smells of salt and seaweed and something old. I have learned to like it.",
                "I can tell the tide by the sound of it now, without looking. That still surprises me.",
                "Footprints in the wet sand, mine and everyone else's, all going the same small places.",
                "The sea gives and the sea takes, and the beach is where the argument happens.",
                "The sand is warm under my feet at noon and cool at dusk, and I know the difference by heart now.",
                "I found a piece of driftwood shaped like a bird, and I kept it, because the island makes art when I am not looking.",
                "The beach is where we landed and where we live, and I have stopped thinking of it as a waiting room.",
                "Gulls argue over the tide line every morning, same as ever, and it is the most normal thing in the world.",
                "The sea at dawn is pink and gold and impossible, and I watch it every day like it might not happen again.",
                "I walk the beach at the end of the day and count what the sea brought in, like checking the mail."};
            case JUNGLE: return new String[]{
                "The jungle smells green and damp and alive. It never stops growing.",
                "It is so loud in here — birds, insects, leaves. The jungle never shuts up.",
                "Every shadow in here could be food or something that eats food. I walk carefully.",
                "A vine caught my ankle and I went down hard. The jungle does not apologise.",
                "The light in here is green and strange, like being underwater. I keep my eyes on the ground.",
                "Something rustled ahead of me and I froze, and it was only a bird, and my heart took a minute to believe it."};
            case STREAM: return new String[]{
                "The stream sounds like a tap left running. I could listen to it all day.",
                "Cold, clear water. The best thing on this island, and it was here all along.",
                "I cup my hands and drink, and for a second everything is simple.",
                "The water is so cold it makes my teeth ache. I drink it anyway, twice.",
                "The stream never stops, even when everything else does. There is something steady about that.",
                "I washed my face in the stream and the cold woke me up better than any coffee ever did."};
            case CAVE: return new String[]{
                "The cave is cool and dark and quiet. It feels like the island holding its breath.",
                "I like it in here. The world outside can wait a little while.",
                "My voice echoes in here in a way it does not anywhere else. I talk to myself, just to hear it.",
                "The cave walls are cold against my back. It is the only cool place on the island, and I guard it.",
                "Something drips in the dark here, slow and steady, like the island counting."};
            case HILLTOP: return new String[]{
                "From up here the whole island fits in one look. It is smaller than it feels, and bigger than it looks.",
                "The wind up here is cleaner. I can see the sea on every side, and for a moment I am not afraid of it.",
                "From up here the camp looks small and tidy, like a toy village. Then I remember it is all we have.",
                "The hilltop is the only place I can see the whole sea at once, and the only place I feel small in a good way.",
                "Up here the wind takes my worries and does not bring them back. I should come up here more."};
            case CLIFFS: return new String[]{
                "The cliffs drop straight into the sea. It is beautiful and it is frightening, both at once.",
                "I stand back from the edge. The view is just as good from here.",
                "A gull rode the wind right past my face, close enough to touch. It did not even look at me.",
                "The waves hit the cliffs below and the spray comes all the way up. The sea is showing off.",
                "I threw a stone off the cliff and counted until the splash. It took longer than I thought."};
            case COVE: return new String[]{
                "The cove is the calmest water on the island. It feels like a secret the sea kept for us.",
                "The tide leaves little pools here, full of tiny things. A whole world in a puddle.",
                "The water in the cove is so clear I can see my own feet on the bottom, and the fish ignoring me.",
                "The cove is where the sea is gentle. I come here when I need to remember that it can be.",
                "Little fish dart between the rocks in the cove, quick as thoughts, gone before I can point."};
            case CRATER: return new String[]{
                "The crater is black rock and heat, like the island is still being made under my feet.",
                "I stood in the crater and felt the ground warm through my shoes. The volcano is not done, only sleeping.",
                "Obsidian, sharp as broken glass, everywhere. The island keeps its best tools where it is hottest."};
            case FAR_BEACH: return new String[]{
                "The far beach is ours too, and nobody has ever walked it but us. That feels like a beginning.",
                "Turtles come ashore here. I watched one dig her nest and thought about how old this island is.",
                "It is a long walk to the far beach, but the fishing is different there, and the quiet is worth it."};
            case MANGROVE: return new String[]{
                "The mangrove is all roots and still water. The crabs are fat here, and the insects are worse.",
                "Reeds taller than me, and water that is neither sea nor river. I cut a bundle and my arms itched for an hour.",
                "The lagoon smells of mud and salt. Nothing here is for drinking, but everything else is useful."};
            case VALLEY: return new String[]{
                "The valley terraces are the best ground I have seen on this island. If we ever grow food, it will be here.",
                "I stood in the valley and imagined rows of green where now there is only grass. It is not a plan yet. It is a wish.",
                "The soil in the valley is dark and soft between my fingers. The jungle gives; the valley could give more."};
            case OLD_SETTLEMENT: return new String[]{
                "People lived here before us. Their walls are fallen and their fires are cold, and I keep wondering what happened to them.",
                "I found a broken pot in the old settlement and held it for a long time. Someone made this. Someone ate from it.",
                "The old settlement is quiet in a way the jungle never is. It feels like a warning and a promise at once."};
            case FALLS: return new String[]{
                "The falls are the coldest water on the island, and the loudest. I stood under the spray and felt clean for the first time in weeks.",
                "Fresh water, falling out of the hills, more than we could ever drink. If the stream ever fails, we know where to go.",
                "The pool below the falls is deep and clear. I want to swim in it, and I am a little afraid to."};
            case SIGNAL_POINT: return new String[]{
                "From the signal point I could see the whole sea, and no ship in it. I watched anyway. Watching is the job now.",
                "The wind up here never stops. It is the best place on the island to be seen from, and the loneliest place to stand.",
                "I stood on the signal point and shouted at the empty sea, just to hear my own voice come back."};
            case DEEP_JUNGLE: return new String[]{
                "The deep jungle is darker than the jungle at camp, and the fruit here is bigger. Everything here is bigger, including the snakes.",
                "I went further in than I meant to, and the trees closed behind me. I found my way back by the sound of the falls.",
                "The deep jungle smells of rot and flowers, and something rustled ahead of me that I never saw. I walked carefully home."};
            default: return new String[]{
                "Every part of this island feels different. I am still learning its moods.",
                "{place} is where I am, and where I am is where the work is.",
                "I am learning the shape of this place the way you learn a face — slowly, and then all at once.",
                "Somewhere on this island is everything we need. I have to keep believing that."};
        }
    }

    /** Companion lines: who they are with, and what that feels like. */
    private static String[] companionPool(Person p) {
        return new String[]{
            "I keep checking that {other} is still there, like {opro} might vanish if I look away.",
            "{other} is the only person here I would follow into the jungle. I hope {opro} never asks me to.",
            "When {other} goes quiet, I worry. {oproCap} is quiet a lot, and I worry a lot.",
            "I do not know what I would do if something happened to {other}. I try not to think about it, and I think about it anyway.",
            "{other} is braver than I am, and it scares me a little, how much I lean on that.",
            "I like working next to {other}. The day goes faster that way.",
            "{other} hums while {opro} works. I never noticed that before.",
            "I wonder what {other} is thinking about right now. {oproCap} has gone quiet.",
            "It is easier, with {other} here. Everything is easier with someone beside you.",
            "I keep glancing over at {other} to check {opro} is all right. {oproCap} is. I check anyway.",
            "{other} makes this place feel less like the end of the world.",
            "Working beside {other} feels normal, almost. I hold on to the almost.",
            "{other} asked me how I was doing today, and meant it. I did not know what to say.",
            "I watch {other} work and think: we are still here. All of us. Still here.",
            "{other} has a way of making the hard jobs feel smaller, just by being in them.",
            "I caught {other} smiling at nothing today, and it made the whole morning better.",
            "If {other} were not here, I would notice the quiet. I do not say that out loud.",
            "{other} and I fell into a rhythm today, no talking, just working. It felt like the old world for a minute.",
            "I keep meaning to tell {other} something kind, and then the moment passes. I will say it tomorrow.",
            "{other} knows things I do not, and does not make a show of it. That is rarer than it sounds.",
            "When {other} laughs, the camp laughs with {oobj}. Even the birds seem to pause.",
            "I like the way {other} holds {oposs} tools, like they belong in {oposs} hands. Some people are just made for this.",
            "{other} said something funny and I am still smiling about it, hours later.",
            "Working with {other} is the closest thing to normal I have felt since the boat.",
            "I trust {other} with the hard jobs, and that is not something I say lightly.",
            "{other} remembers things I forget, and forgets things I remember. Between us, we make one whole person.",
            "If I had to pick one person to be stuck on this island with, it would be {other}. I would not say it out loud, but it is true.",
            "{other} and I shared a meal in silence today, and it was the best conversation I have had in weeks.",
            "I like the sound of {other}'s laugh. It is the most normal sound on this island.",
            "{other} taught me something today without even trying, just by doing it right in front of me.",
            "When the day is hard, I look for {other}, and {opro} is usually right there, working.",
            "There are few people I would follow anywhere, and {other} is one of them."};
    }

    /** Weather lines, chosen by the sky right now. */
    private static String[] weatherPool(Sim sim, Person p) {
        if (sim.island.storm) return new String[]{
            "The wind sounds angry tonight. I hope the shelter holds.",
            "A storm out here is not like a storm back home. There is nowhere to go inside from it.",
            "Hold on, little fire. Hold on.",
            "The rain comes sideways in a storm. There is no dry side of anything.",
            "The storm is shouting at the island and the island is shouting back. I just hold on.",
            "Thunder shakes the ground under my feet. I have never felt so small, or so awake."};
        if (sim.island.rainMmPerHour > 2) return new String[]{
            "Rain on the leaves. It sounds like the whole island drinking.",
            "I am soaked through, and I do not even mind. The rain means water, and water means living.",
            "Wet clothes, wet hair, wet everything. At least the collectors are filling.",
            "I wring out my shirt and it is wet again before I have finished. The rain does not care.",
            "The rain drums on the leaves like fingers on a table, patient and endless.",
            "Rain on my face, rain on my shoulders. I stand in it a minute longer than I have to."};
        return new String[]{
            "The sun is brutal today. Shade, water, and no rushing — that is the plan.",
            "Heat like this makes the air shimmer. I drink, I rest, I drink again.",
            "The sun does not care how tired I am. It just keeps shining, so I keep going.",
            "My skin is browner than it has ever been. Back home I would have paid for this tan.",
            "The heat sits on my shoulders like a hand, heavy and warm, and it does not let go.",
            "Shade is the best thing on this island at noon, and I guard my patch of it like treasure."};
    }

    /**
     * Lines about a conversation just had — what was said, thought over.
     * v1.7.3 dialogue coherence: every line quotes the partner's actual
     * words ({quote}, filled from the dialogue entry itself), so the
     * reader can follow the referent. The old lines ("what {other}
     * said", "{other} asked about home today") invented a conversation
     * the reader never saw and are gone.
     */
    private static final java.util.regex.Pattern GRIM = java.util.regex.Pattern.compile(
            "\\b(meals?|store|hungry|bare|nothing|won't|will not|can't|cannot|sick|fever|dead|died|worse|afraid|not yet|did not|didn't|not a bite)\\b",
            java.util.regex.Pattern.CASE_INSENSITIVE);

    private static final java.util.regex.Pattern WARM = java.util.regex.Pattern.compile(
            "\\b(thank|glad|sorry|proud|counts|care|here for|did well|good work|well done|rest|with you|not alone|brave|kind)",
            java.util.regex.Pattern.CASE_INSENSITIVE);

    private static boolean grim(String quote) { return GRIM.matcher(quote).find(); }

    private static String[] dialoguePool(Person p) {
        return new String[]{
            "{other} said \"{quote}\" and I keep turning it over in my head.",
            "I keep thinking about what {other} said — \"{quote}\" — and it will not leave me alone.",
            "\"{quote}\" That is what {other} said today, and it has been sitting with me ever since.",
            "Talking to {other} helped more than I expected. \"{quote}\" I should do that more.",
            "It is strange how a few words from {other} can change the shape of a whole day. \"{quote}\"",
            "A few words with {other} today, and the day felt lighter for it. \"{quote}\"",
            "{other} said \"{quote}\" so plainly, like it was nothing, and it has been everything to me since.",
            "I keep hearing {other}'s voice in my head — \"{quote}\" — even when I am alone."};
    }

    /** Lines about a small moment of their own — a laugh, a bird, a song. */
    private static String[] momentPool(Person p) {
        return new String[]{
            "That bird, crossing the sky like it owned it. I watched it until it was gone.",
            "I caught myself laughing today. Really laughing. It surprised me.",
            "A song from home got stuck in my head. I hummed it all afternoon.",
            "For one minute today, I forgot where I was. Just the sea, and the sun, and nothing to do.",
            "Something small happened today — a feather, a shell, a laugh — and it felt like enough.",
            "A butterfly landed on my hand today and stayed there, like it trusted me.",
            "The sea was so calm this morning it looked like glass. I stood and stared like an idiot.",
            "A crab waved its claw at me today, like it was saying hello, and I waved back before I could stop myself.",
            "I found a shell the colour of a sunset and kept it in my pocket all day, just to have something beautiful.",
            "The clouds today were shaped like things from home — a dog, a house, a boat — and I watched them drift by like old friends.",
            "A gull stole a fish right off the drying rack and I could not even be angry. It was too good.",
            "I watched the sunset paint the whole sea gold, and for a minute nothing else mattered at all.",
            "A tiny crab climbed onto my foot and just sat there, like it owned the place. Maybe it does.",
            "I heard a song I have not heard since home, and I sang along, and nobody told me to stop."};
    }

    /** Lines about food found, or a full belly. */
    private static String[] foodPool(Person p) {
        return new String[]{
            "A full belly changes everything. The island looks different on a full stomach.",
            "We found food today. Real food. I keep thinking about the basket, full.",
            "Dinner tonight tasted like the best meal I have ever had. It was fish and fruit.",
            "I am not hungry right now. That is a small miracle, and I am going to enjoy it.",
            "The smell of the cooking fire is the best smell in the world right now.",
            "I ate until I was full today. Full. I had forgotten what that felt like.",
            "Food tastes better when you found it yourself, and cooked it yourself, and earned it yourself.",
            "The basket is full and the fire is lit and tonight, for once, nobody goes to bed hungry.",
            "I keep thinking about the fruit we found today, sweet and cold, and my mouth waters all over again.",
            "A good meal after hard work is the best thing on this island, and I would argue with anyone who says otherwise.",
            "The fish we caught today was fat and silver, and the whole camp ate well, and that felt like a victory.",
            "I saved the sweetest fruit for last, and it was worth the wait, and I would do it again tomorrow."};
    }

    /** Reflection lines, chosen by what the person's own history says:
     *  a skill they have actually learned, a despair they climbed out
     *  of, a death they carry, or just the slow change of the island. */
    private static String[] reflectionPool(Person p, Candidate c) {
        String detail = c.detail == null ? "change" : c.detail;
        if (detail.startsWith("skill:")) return new String[]{
            "I used to be the one who couldn't {skill}. Now I do it most days and nobody thinks twice. When did that happen?",
            "A month ago I didn't know how to {skill}. Now my hands just know. I'm not the person who washed up on this beach.",
            "I used to be useless at this. Now the others ask me to {skill}. I don't know whether to be proud or scared of what that means.",
            "I used to watch the others {skill} and think: that's not me. Now it is me. It is, and I don't know when it became me.",
            "I used to think {skill} was something other people did. Now I do it, and it is just... what I do.",
            "The first time I tried to {skill}, I failed. The tenth time, I did not. That is the whole story."};
        if ("recovery".equals(detail)) return new String[]{
            "I almost gave up. I was so close I could feel it letting go. And then I didn't. I don't know what changed. I just know I'm still here.",
            "There was a day — not long ago — when I was ready to stop. I can still taste that feeling. But I kept going, and now I wonder what I was so sure about.",
            "I used to think giving up would feel like peace. Now I think it would have felt like nothing at all, and I'm glad I never found out.",
            "I was ready to stop, and then I did not, and the days kept coming anyway. Good days, even.",
            "Giving up felt so close I could touch it. I am glad my hands were busy."};
        if ("regret".equals(detail)) return new String[]{
            "{other} is gone, and I keep thinking about the things I didn't say. I was so busy surviving I forgot to be kind when it mattered.",
            "I wish I'd sat with {other} more. I wish I'd listened. The island doesn't give you those days back.",
            "I keep replaying my last days with {other} and finding all the moments I wasted. I was here, and I wasn't really here.",
            "I keep thinking about the last thing I said to {other}. It was nothing. It should have been something.",
            "If I could have one day back with {other}, I would not waste a minute of it."};
        switch (p.firstName) {
            case "Frank": return new String[]{
                "I used to sit at a desk and add up other people's numbers. Now I add up fish and firewood, and it matters more.",
                "I came here a man who counted things. I'm still counting things. The things are just different now, and so am I.",
                "My knees hurt every morning and I get up anyway. That is new. I used to stay in bed."};
            case "Daniel": return new String[]{
                "I used to solve problems by typing. Now I solve them with my hands, and the problems bite back.",
                "I used to think everything had a pattern if you looked hard enough. The island hasn't got a pattern. It just has weather, and hunger, and us.",
                "I debugged code for a living. The island does not have error messages. It just has consequences."};
            case "Rosa": return new String[]{
                "I used to be the one everyone came to for comfort. Now I need it myself sometimes, and that's the hardest thing to admit.",
                "I was a mother before I was anything else on this island. I'm still a mother. The island hasn't taken that from me. It can't.",
                "I used to fix everyone's hair and listen to everyone's problems. Out here I still do. Some things do not change."};
            case "Grace": return new String[]{
                "I spent my life reading about the world in books. Now I'm living in the part of the book nobody wrote down.",
                "I used to know things. Now I know how little I knew, and somehow that feels like knowing more.",
                "The books said the island would provide. The books never said how hard you have to ask."};
            default: return new String[]{
                "I don't recognize myself some days. The island is making me into someone else, and I'm not sure I mind.",
                "I came here soft. I'm not soft anymore. I don't know if that's a good thing or just a thing.",
                "Back home I knew who I was. Out here I'm still finding out, one day at a time.",
                "I used to be the one who waited for someone else to handle it. Now there's nobody else. There's just me, and it turns out that's enough, most days.",
                "I keep finding out I can do things I never tried. I wonder how much of my old life was just never trying."};
        }
    }

    private static String[] homesickPool(Person p) {
        switch (p.firstName) {
            case "Rosa": return new String[]{
                "My kids. God, my kids. I hope they know I didn't just leave.",
                "I miss my kitchen. I miss cutting someone's hair and them telling me about their week.",
                "I wonder if anyone back home knows we're missing yet.",
                "I keep thinking about my kids' birthdays. I was supposed to be there for every one."};
            case "Maya": return new String[]{
                "I keep reaching for my phone. It's dead. It has been dead for days and I keep reaching for it.",
                "I miss my bed. I miss it so much it feels stupid to say, but I miss my bed.",
                "What day is it back home? Are they all just... carrying on?",
                "I miss fast food. I miss it so much it is embarrassing. A burger, fries, a milkshake."};
            case "Frank": return new String[]{
                "I keep thinking about my kitchen table. Forty years of mornings at that table.",
                "I miss my wife's cooking. I miss her telling me I'm doing the crossword wrong.",
                "Forty years of mornings, and now I wake up on sand. She would laugh at that. Then she would worry."};
            case "Hannah": return new String[]{
                "I want my own bed and my own doctor and my mum on the phone telling me it'll be fine.",
                "My classroom. My kids at school. I wonder if someone told them where I am.",
                "I miss the sound of thirty pencils writing at once. It was the best quiet I knew."};
            default: return new String[]{
                "I wonder if anyone back home knows we're missing yet.",
                "I miss my bed. I miss it so much it feels stupid to say, but I miss my bed.",
                "What day is it back home? Are they all just... carrying on?",
                "I keep picturing my own front door. The colour of it, the sound it makes. I can see it so clearly."};
        }
    }

    private static String[] answerPool(Person p) {
        // v1.8.2 facts: the baby lines are true only while Hannah is
        // still pregnant. After the birth she thinks the default
        // lines — "this baby is coming" for a mother holding her
        // child is a false statement, the Hannah's-children class.
        if (p.firstName.equals("Hannah") && p.pregnant) {
            return new String[]{
                "This baby is coming whether I'm ready or not. So I'd better be ready.",
                "No. Not yet. I'm still here, and while I'm still here I can still try.",
                "One more day. Just one more. I can do one more day.",
                "This baby does not care that we are on an island. It just keeps growing, like it knows something I do not."};
        }
        return new String[]{
            "No. Not yet. I'm still here, and while I'm still here I can still try.",
            "One more day. Just one more. I can do one more day.",
            "They need me. Even if it's only a little, they need me, and that's a reason.",
            "I've survived every bad day I've ever had so far. Every single one. That's a fact.",
            "Okay. Okay. Breathe. Eat something. Drink something. One thing at a time.",
            "Someone sat with me today. That has to mean something. That has to be enough for now.",
            "I have made it this far. That has to count for something.",
            "Not today. Today I keep going. Tomorrow can worry about itself."};
    }

    private static String[] doubtPool(Person p) {
        switch (p.firstName) {
            case "Daniel": return new String[]{
                "There's a system here. There has to be. I just haven't found the pattern yet.",
                "I keep doing the same thing and getting the same nothing. Maybe I'm just not cut out for this.",
                "Back home I fixed bugs by reading the error. Out here the error is silence, and silence tells me nothing.",
                "I keep looking for the manual, the docs, the readme. There is no readme. There is only the island.",
                "Every problem here has a hundred variables and no stack trace. I am learning to live with that."};
            case "Grace": return new String[]{
                "I read about all of this in books. The books never mentioned how hard your hands would hurt.",
                "Everyone else seems to be figuring this out. I'm still guessing at everything.",
                "I knew the Latin names of half these plants. I did not know which ones you can eat.",
                "I studied this for years and the island still surprises me every single day. Humbling, in a word.",
                "The books said to stay calm and observe. The books never had to do it while hungry."};
            default: return new String[]{
                "I have tried to make a fire so many times now. My hands know what to do and it still won't catch.",
                "Everyone else seems to be figuring this out. I'm still guessing at everything.",
                "I keep doing the same thing and getting the same nothing. Maybe I'm just not cut out for this.",
                "I used to be good at things. I used to know things. Out here I'm useless.",
                "I watch the others and copy what they do, and it still doesn't work for me. What am I missing?",
                "Another day, another thing I failed at. I'm starting to expect it.",
                "Maybe the island is not the problem. Maybe I am the problem.",
                "I keep waiting for someone to tell me what to do. Nobody tells me. Nobody knows either.",
                "I failed at the same thing three times today, and each time I told myself it was the last time.",
                "The island does not care how hard I try. It only cares what I do, and I keep doing it wrong.",
                "I am starting to think the island is teaching me something, and I am too stubborn to learn it.",
                "Every time I get something right, I get two things wrong. The maths of this place is cruel."};
        }
    }

    private static String[] suppliesPool(Person p) {
        // supplyWorry needs the sim; the pool is keyed off the person's
        // own state only, which is enough to pick the right worry.
        String worry = supplyWorryName(p);
        if ("metformin".equals(worry)) return new String[]{
            "One pill left. After that, my blood sugar is on its own, and I don't trust it.",
            "I keep patting my pocket to check the pills are still there. They are. There's just not many of them.",
            "After the pills, it is diet and luck. I am not good at either."};
        // v1.8.12 W2 (deep gap 9): out of pills entirely — none of the
        // lines above may fire at 0, or Frank thinks "one pill left"
        // days after the last one.
        if ("metformin-out".equals(worry)) return new String[]{
            "The pills are gone now. From here on, my blood sugar is on its own, and I don't trust it.",
            "I keep patting my pocket for the pills out of habit. There is nothing there anymore.",
            "No pills left. Diet and luck from here on, and I am not good at either."};
        if ("inhaler".equals(worry)) return new String[]{
            "I'm counting puffs now. Every breath I take, I'm counting what's left.",
            // v1.8.12 W2 (deep gap 9): no hardcoded count — the old
            // "Twenty-five puffs" line asserted 25 whatever was left.
            "The inhaler felt endless on the first day. It doesn't feel endless now.",
            "I take the smallest puff I can and hold it like it is gold. It is gold, out here."};
        // v1.8.12 W2 (deep gap 9): same family as the pills — at 0 puffs
        // there is nothing left to count, so the counting lines must not fire.
        if ("inhaler-out".equals(worry)) return new String[]{
            "The inhaler is empty. Every breath now is just a breath, and I have to make it enough.",
            "I press the inhaler and nothing comes out. I keep pressing it anyway, like it might change its mind.",
            "No puffs left. If my chest closes up now, there is nothing to open it with."};
        if ("asthma".equals(worry)) return new String[]{
            "I can't breathe. I can't breathe and the inhaler is almost gone and I can't breathe.",
            "My chest is so tight. I just need it to loosen. Just a little.",
            "Breathing should not be work. It is work now, and I am tired of working at it."};
        if ("cigarettes".equals(worry)) return new String[]{
            "I would kill for a cigarette. I know that's a stupid thing to say out here. I still want one.",
            "My hands don't know what to do without one. Fourteen years of holding one and now nothing.",
            "I chew on a stick like it is a cigarette. It is not a cigarette. My hands do not care."};
        if ("shellfish".equals(worry)) return new String[]{
            "There's shellfish in the stores. One bite and my throat closes. I have to remember that every single time.",
            "I keep checking what's in the pot before I eat. One mistake and that's it for me.",
            "Everyone else eats shellfish like it is nothing. For me it is the one thing on this island that can kill me fast."};
        return new String[]{
            "I keep checking my pockets for things that aren't there anymore."};
    }

    /** Person-only version of the supply worry (no island access needed):
     *  used to pick the right line pool once the candidate gate has
     *  already confirmed the worry applies. v1.8.12 W2 (deep gap 9):
     *  0 is OUT, not "one left" — see {@link #supplyWorry}. */
    private static String supplyWorryName(Person p) {
        if (p.diabetic && p.metforminPills == 0) return "metformin-out";
        if (p.diabetic && p.metforminPills == 1) return "metformin";
        if (p.asthmatic && p.inhalerPuffs == 0) return "inhaler-out";
        if (p.asthmatic && p.inhalerPuffs <= 10) return "inhaler";
        if (p.asthmatic && p.body.hasCondition(Types.ConditionType.ASTHMA_ATTACK)) return "asthma";
        if (p.smoker && p.cigarettes <= 0
                && p.body.hasCondition(Types.ConditionType.NICOTINE_WITHDRAWAL)) return "cigarettes";
        if (p.shellfishAllergy) return "shellfish";
        return null;
    }
}

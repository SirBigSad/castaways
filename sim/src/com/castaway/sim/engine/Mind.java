package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A person's mind: Big-Five-ish personality, emotional state, will to live,
 * and memories. All values 0..100 unless noted.
 */
public final class Mind {
    // Big Five
    public double openness;
    public double conscientiousness;
    public double extraversion;
    public double agreeableness;
    public double neuroticism;

    // Emotional state
    public double mood = 60;          // 0 = miserable, 100 = content
    public double stress = 20;
    public double fear = 15;
    public double hope = 65;
    public double morale = 60;
    public double homesickness = 40;
    public double grief = 0;

    /**
     * Will to live, 0..100. It can fall. Below ~30 a person withdraws: they
     * stop seeking food and company. Below ~15 they stop trying. If it stays
     * very low while the body is failing, they can die of giving up.
     */
    public double willToLive = 80;

    /** Memories: short plain-language recollections, newest last. Capped. */
    public final List<String> memories = new ArrayList<>();

    public static final int MAX_MEMORIES = 200;

    /** Recent inner thoughts, newest last. Capped at
     *  {@link Thoughts#MAX_THOUGHTS_PER_PERSON}. Private: only the log
     *  and this person's page ever show them. Absent in v1.0.0 saves,
     *  which load with an empty list. */
    public final List<Thought> thoughts = new ArrayList<>();
    /** Sim minute of the last thought (for the generation cooldown).
     *  v1.0.0 saves default to a long-past minute. */
    public long lastThoughtMinute = -100000;
    // v1.6.2 aliveness: the net will-to-live change thoughts have
    // applied to this person TODAY. Thoughts speak several times a day
    // now, so without a bound they could drag (or lift) will far
    // faster than the old ~1/day voice ever did. The net per person
    // per day stays within ±1.0 (see Thoughts.record): once the day's
    // headroom is used up, further thoughts record with willDelta 0.
    // The day is the sim day number; a save without these keys loads
    // with day -1 (unknown), which resets the accumulator on next use.
    /** Sim day number the accumulator below belongs to (-1 = unset). */
    public int thoughtWillDay = -1;
    /** Net thought willDelta applied so far on {@link #thoughtWillDay}. */
    public double thoughtWillToday = 0;
    /** Consecutive despair thoughts with no hopeful thought between
     *  them. A run of them deepens the will-to-live drop. */
    public int despairStreak = 0;
    /** Sim minute someone last sat with this person and comforted them
     *  (drives the answering voice). v1.0.0 saves default to long-past. */
    public long lastComfortedMinute = -100000;
    /** Last sim minute each trigger fired, by trigger name. A trigger
     *  cannot repeat until its own cooldown passes, so one stuck state
     *  (a skill that will not grow, a low social need) cannot spam the
     *  same thought every day. Absent in v1.0.0 saves. */
    public final Map<String, Long> lastTriggerMinute = new HashMap<>();

    // ------------------------------------------------------- v1.4 personality/memory
    /** The rest of the person beyond the Big Five: values, fears,
     *  desires, regrets, habits, coping styles, attachment, trauma
     *  marks. Seeded from the cast bio for the ten castaways
     *  (Personality.forCastMember); absent in v1.3.0 saves, which load
     *  with the same seed (see Person.fromJson). */
    public Personality personality = new Personality();
    /** Episodic memories: real records (text, kind, people, weight,
     *  vividness, retells) that the sim READS — they resurface, get
     *  retold, and change what people do. Capped; faded ones leave
     *  (the plain-language list below keeps the record). Absent in
     *  v1.3.0 saves, which load empty and start recording. */
    public final List<Memory> episodic = new ArrayList<>();
    public static final int MAX_EPISODIC = 200;
    /** Sim minute of the last MEMORY-driven comfort (a sitting-with
     *  decided by a memory read, Sim.memoryDrivenComfort). Kept
     *  separate from lastComfortedMinute, which Agent's ordinary
     *  comfort activity resets constantly — otherwise the memory
     *  path would never get a 6-hour gap to fire in. Absent in
     *  v1.3.0 saves (long-past default). */
    public long lastMemoryComfortMinute = -100000;

    // ------------------------------------------------- v1.8.12 W6 research
    /** Durable beliefs from nightly reflection (R2). Capped at
     *  {@link Beliefs#MAX_BELIEFS}. Absent in older saves, which
     *  load with no beliefs yet. */
    public final List<Belief> beliefs = new ArrayList<>();
    /** Sim minute of the last nightly reflection (-100000 = never). */
    public long lastReflectionMinute = -100000;
    /** Stress as an integral of history (R3), 0..100. Rises per
     *  event, decays slowly over days–weeks. Absent in older saves. */
    public double stressLoad = 20;
    /** Breakdowns suffered (R3) — stress history become identity. */
    public int breakdowns = 0;
    /** Sim minute of the last breakdown (-100000 = never). */
    public long lastBreakdownMinute = -100000;
    /** Guilt carried from moral acts (R13), 0..100. Decays slowly. */
    public double guilt = 0;

    public Mind(double openness, double conscientiousness, double extraversion,
                double agreeableness, double neuroticism) {
        this.openness = openness;
        this.conscientiousness = conscientiousness;
        this.extraversion = extraversion;
        this.agreeableness = agreeableness;
        this.neuroticism = neuroticism;
    }

    public void remember(String memory) {
        if (memory == null || memory.isEmpty()) return;
        memories.add(memory);
        while (memories.size() > MAX_MEMORIES) memories.remove(0);
        // v1.4: mirror the recollection into the episodic record so it is
        // readable, fades, resurfaces and can be retold. The minute is
        // unknown here (-1); the daily tick stamps it within a day.
        String kind = Memory.classify(memory);
        episodic.add(new Memory(memory, kind, Memory.classifyWeight(kind), -1));
        while (episodic.size() > MAX_EPISODIC) episodic.remove(0);
    }

    // ------------------------------------------------------- v1.4 personality/memory

    /** Record an episodic memory explicitly: what happened, what kind of
     *  event it was, how much it mattered, when, and who was involved.
     *  Also mirrors into the plain-language list, so the two records
     *  never disagree. */
    public void rememberEvent(String text, String kind, double weight, long minute, int... peopleIds) {
        if (text == null || text.isEmpty()) return;
        Memory mem = new Memory(text, kind, weight, minute);
        for (int id : peopleIds) mem.people.add(id);
        episodic.add(mem);
        while (episodic.size() > MAX_EPISODIC) episodic.remove(0);
        memories.add(text);
        while (memories.size() > MAX_MEMORIES) memories.remove(0);
    }

    /** Record a fully formed memory (e.g. reloaded or constructed by a
     *  test). Also mirrors into the plain-language list. */
    public void rememberMemory(Memory mem) {
        if (mem == null) return;
        episodic.add(mem);
        while (episodic.size() > MAX_EPISODIC) episodic.remove(0);
        memories.add(mem.text);
        while (memories.size() > MAX_MEMORIES) memories.remove(0);
    }

    /** Gratitude toward one person, 0..100: the present weight of every
     *  kindness they showed this person, discounted by how vividly each
     *  is still remembered. This is READ by decisions — it is how a
     *  kindness gets repaid weeks later. */
    public double gratitudeTo(int otherId) {
        double total = 0;
        for (Memory m : episodic) {
            if (Memory.KINDNESS_RECEIVED.equals(m.kind) && m.people.contains(otherId)) {
                total += m.presentWeight();
            }
        }
        return clamp(total);
    }

    /** Resentment toward one person, 0..100: betrayals at full weight,
     *  arguments and fights at half. This is READ by decisions — it is
     *  how a betrayal is remembered weeks later. */
    public double resentmentTo(int otherId) {
        double total = 0;
        for (Memory m : episodic) {
            if (!m.people.contains(otherId)) continue;
            if (Memory.BETRAYAL.equals(m.kind)) total += m.presentWeight();
            else if (Memory.CONFLICT.equals(m.kind)) total += m.presentWeight() * 0.5;
        }
        return clamp(total);
    }

    /** How inclined this person is to help one other person, 0..100.
     *  Deterministic (no RNG): personality, trust, and — the point —
     *  the memories. Gratitude lifts it; resentment drags it down.
     *  Threshold 55 to act; below 25 they refuse outright. */
    public double helpScore(Person self, int otherId) {
        double s = 25;
        s += agreeableness * 0.25;
        s += personality.kindness * 0.20;
        s += self.trustTo(otherId) * 0.30;
        s += gratitudeTo(otherId) * 0.45;
        s -= resentmentTo(otherId) * 0.55;
        s += personality.caretaking * 0.12;
        s -= personality.withdrawal * 0.15;
        // v1.5 A: family pulls toward helping kin — a parent helps their
        // own child, a child helps their mother, whatever the score says.
        if (otherId == self.babyId || otherId == self.motherId) {
            s += personality.family * 0.15;
        }
        s -= stress * 0.05;
        // v1.8.12 W6 (R2/R13): what they have concluded about this
        // person, and the guilt they carry, move the score too — a
        // believed-in friend is helped sooner, a guilty person helps
        // more, trying to make amends.
        s += Beliefs.trustBias(self, otherId);
        s += guilt * 0.08;
        if (isWithdrawing()) s -= 15; // cannot give what you do not have
        return clamp(s);
    }

    /** Would this person help that person, right now? The memory read
     *  decides: a remembered kindness can tip a reluctant person into
     *  helping, a remembered betrayal can tip a willing one into
     *  refusing. Draws only from the mind RNG, never the world RNG. */
    public boolean willHelp(Person self, Person other, Sim sim) {
        if (other == null) return false;
        return sim.mindRng.nextDouble() * 100 < helpScore(self, other.id);
    }

    /** Would this person refuse that person outright? True when the
     *  remembered resentment has sunk the score below the floor. */
    public boolean willRefuse(Person self, Person other, Sim sim) {
        if (other == null) return false;
        return helpScore(self, other.id) < 25;
    }

    /** Recall a memory involving one other person, weighted toward the
     *  vivid ones. Null when nothing involving them is still vivid. */
    public Memory recallAbout(int otherId, Rng rng) {
        double total = 0;
        for (Memory m : episodic) {
            if (m.people.contains(otherId) && m.vividness > 5) {
                total += m.vividness * (0.5 + m.weight / 100.0);
            }
        }
        if (total <= 0) return null;
        double roll = rng.nextDouble() * total;
        for (Memory m : episodic) {
            if (m.people.contains(otherId) && m.vividness > 5) {
                roll -= m.vividness * (0.5 + m.weight / 100.0);
                if (roll <= 0) return m;
            }
        }
        return null;
    }

    /** The most vivid memory this person holds right now, or null. */
    public Memory mostVividMemory() {
        Memory best = null;
        for (Memory m : episodic) {
            if (best == null || m.vividness > best.vividness) best = m;
        }
        return best;
    }

    /** A memory resurfaces. Called hourly from Sim; the chance gate
     *  keeps it to about one resurfacing per person per day, weighted
     *  toward vivid memories. Retelling keeps a memory alive (vividness
     *  bump, retell count up) and retold memories come back phrased
     *  differently. The memory moves the person a little — warmth for a
     *  kindness, a sting for a betrayal — and nudges how they feel
     *  about the person in it. */
    public void maybeResurface(Sim sim, Person self) {
        // v1.7.3 sleep coherence: a memory resurfacing is a waking
        // thought — a sleeping person produces nothing except dreams.
        if (self == null || self.activity == Types.Activity.SLEEP) return;
        if (episodic.isEmpty()) return;
        if (!sim.mindRng.chance(0.05)) return;
        double total = 0;
        for (Memory m : episodic) total += m.vividness;
        if (total <= 0) return;
        double roll = sim.mindRng.nextDouble() * total;
        Memory picked = null;
        for (Memory m : episodic) {
            roll -= m.vividness;
            if (roll <= 0) { picked = m; break; }
        }
        if (picked == null) picked = episodic.get(episodic.size() - 1);
        picked.retell();
        sim.resurfaces++;
        // v1.8.12 W8 (uniqueness TIER 1 — the prefix leak): the old code
        // picked a PREFIX through pickLogOrNull and then logged
        // firstName + prefix + memory + suffix. The gate hashed the
        // prefix alone, but the log records the FULL line — so the gate
        // never saw the use and the same retell base ("Kevin still
        // remembers '...'") fired 4x in 30 days. The pick must see the
        // exact string that gets logged: build the three full candidate
        // lines (one per prefix) and pick among them. Null when all
        // three were used within 7 days — the retell is skipped (the
        // memory still moves them, below) rather than repeating.
        String suffix = "";
        switch (picked.kind) {
            // v1.6.2 uniqueness: the suffixes are about this one person
            // (self), never a bare singular "they" — "It still warms
            // them" for Daniel must read "It still warms him."
            case Memory.KINDNESS_RECEIVED: suffix = " It still warms " + Phrasing.obj(self) + "."; break;
            case Memory.BETRAYAL: suffix = " It still stings."; break;
            case Memory.LOSS: suffix = " It still aches."; break;
            case Memory.JOY: suffix = " It still makes " + Phrasing.obj(self) + " smile."; break;
            case Memory.CONFLICT: suffix = " " + Phrasing.subjCap(self) + " is still annoyed about it."; break;
            case Memory.REPAIR: suffix = " " + Phrasing.subjCap(self) + " is glad it mended."; break;
            default: break;
        }
        String[] prefixes;
        if (picked.retellCount <= 1) prefixes = new String[]{
                " keeps thinking about ", " cannot stop thinking about ",
                " keeps turning over in mind: "};
        else if (picked.retellCount <= 3) prefixes = new String[]{
                " still remembers ", " has not forgotten ",
                " keeps coming back to "};
        else prefixes = new String[]{
                " tells the story again: ", " brings it up again: ",
                " goes back to it again: "};
        String[] candidates = new String[prefixes.length];
        for (int i = 0; i < prefixes.length; i++) {
            candidates[i] = self.firstName + prefixes[i] + "\"" + picked.text + "\"" + suffix;
        }
        // v2.0 voice pass: a memory surfaces as something the person says,
        // half to themself — never as a quoted file label. Only first-person
        // memories can be spoken; internal labels ("Seeing vs. looking away")
        // and third-person bookkeeping are not shown at all.
        String mt = picked.text == null ? "" : picked.text.trim();
        boolean firstPerson = (mt.startsWith("I ") || mt.contains(" me ") || mt.contains(" me.") || mt.contains(" my ")
                || mt.contains(" I ")) && !mt.contains(" vs. ") && !mt.contains(self.firstName)
                && !Memory.REGRET.equals(picked.kind) && mt.endsWith(".") && self.ageYears >= 4;
        if (!firstPerson) {
            candidates = new String[0];
        } else {
            String body = mt.endsWith(".") ? mt.substring(0, mt.length() - 1) : mt;
            String said = Voice.say(self, body);
            String refl = Phrasing.refl(self);
            candidates = new String[]{
                "\"" + said + ",\" " + self.firstName + " said, half to " + refl + "." + suffix,
                "\"" + said + ",\" " + self.firstName + " said to nobody in particular." + suffix,
                self.firstName + " went quiet for a while, and then: \"" + said + ".\"" + suffix};
        }
        String retellLine = candidates.length == 0 ? null : Phrasing.pickLogOrNull(sim, candidates);
        if (retellLine != null) {
            sim.log(sim.elapsedMinutes, EventLog.MIND, self.id, retellLine);
        }
        // The memory moves them, a little, and moves how they feel
        // about the person in it.
        int otherId = picked.people.isEmpty() ? -1 : picked.people.get(0);
        Person other = otherId < 0 ? null : sim.getPerson(otherId);
        switch (picked.kind) {
            case Memory.KINDNESS_RECEIVED:
                mood = clamp(mood + 2);
                willToLive = clamp(willToLive + 0.5);
                if (other != null && other.alive) {
                    self.changeAffinity(otherId, 1);
                    self.changeTrust(otherId, 0.5);
                }
                break;
            case Memory.BETRAYAL:
                mood = clamp(mood - 2);
                stress = clamp(stress + 2);
                if (other != null && other.alive) self.changeAffinity(otherId, -1);
                break;
            case Memory.CONFLICT:
                mood = clamp(mood - 1);
                if (other != null && other.alive) self.changeAffinity(otherId, -0.5);
                break;
            case Memory.LOSS:
                grief = clamp(grief + 1);
                willToLive = clamp(willToLive - 0.5);
                mood = clamp(mood - 1);
                break;
            case Memory.JOY:
                mood = clamp(mood + 3);
                hope = clamp(hope + 1);
                break;
            case Memory.REPAIR:
                mood = clamp(mood + 2);
                if (other != null && other.alive) self.changeAffinity(otherId, 1);
                break;
            case Memory.INTIMACY:
                mood = clamp(mood + 2);
                break;
            case Memory.BELONGING:
                morale = clamp(morale + 2);
                break;
            case Memory.SURVIVAL:
                hope = clamp(hope + 1);
                willToLive = clamp(willToLive + 0.5);
                break;
            case Memory.FEAR:
                fear = clamp(fear + 2);
                stress = clamp(stress + 1);
                break;
            case Memory.REGRET:
                mood = clamp(mood - 1);
                break;
            default:
                break;
        }
    }

    /** Daily upkeep, called once a day from Sim: memories fade unless
     *  retold (faded ones leave the episodic list), legacy memories
     *  recorded without a minute get stamped, and the personality
     *  drifts with what the person has lived through. */
    public void dailyMemoryUpkeep(Sim sim, Person self) {
        for (Memory m : episodic) {
            if (m.minuteFormed < 0) m.minuteFormed = sim.elapsedMinutes;
            m.fadeOneDay();
        }
        episodic.removeIf(Memory::isFaded);
        personality.driftDaily(sim, self);
    }

    public boolean isWithdrawing() { return willToLive < 30; }
    public boolean hasGivenUp() { return willToLive < 15; }

    public static double clamp(double v) {
        return v < 0 ? 0 : (v > 100 ? 100 : v);
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("openness", openness);
        m.put("conscientiousness", conscientiousness);
        m.put("extraversion", extraversion);
        m.put("agreeableness", agreeableness);
        m.put("neuroticism", neuroticism);
        m.put("mood", mood);
        m.put("stress", stress);
        m.put("fear", fear);
        m.put("hope", hope);
        m.put("morale", morale);
        m.put("homesickness", homesickness);
        m.put("grief", grief);
        m.put("willToLive", willToLive);
        m.put("memories", new ArrayList<>(memories));
        // v1.4 personality/memory: absent in v1.3.0 saves.
        m.put("personality", personality.toJson());
        List<Object> ep = new ArrayList<>();
        for (Memory mem : episodic) ep.add(mem.toJson());
        m.put("episodic", ep);
        m.put("lastMemoryComfortMinute", lastMemoryComfortMinute);
        // v1.8.12 W6 research (R2/R3/R13): beliefs, reflection minute,
        // stress integral, breakdowns, guilt. Absent in older saves.
        List<Object> bl = new ArrayList<>();
        for (Belief b : beliefs) bl.add(b.toJson());
        m.put("beliefs", bl);
        m.put("lastReflectionMinute", lastReflectionMinute);
        m.put("stressLoad", stressLoad);
        m.put("breakdowns", breakdowns);
        m.put("lastBreakdownMinute", lastBreakdownMinute);
        m.put("guilt", guilt);
        List<Object> th = new ArrayList<>();
        for (Thought t : thoughts) th.add(t.toJson());
        m.put("thoughts", th);
        m.put("lastThoughtMinute", lastThoughtMinute);
        // v1.6.2 aliveness: per-day thought-will accumulator.
        m.put("thoughtWillDay", thoughtWillDay);
        m.put("thoughtWillToday", thoughtWillToday);
        m.put("despairStreak", despairStreak);
        m.put("lastComfortedMinute", lastComfortedMinute);
        m.put("lastTriggerMinute", new HashMap<>(lastTriggerMinute));
        return m;
    }

    public static Mind fromJson(Map<String, Object> m) {
        Mind mind = new Mind(
                Json.num(m, "openness", 50), Json.num(m, "conscientiousness", 50),
                Json.num(m, "extraversion", 50), Json.num(m, "agreeableness", 50),
                Json.num(m, "neuroticism", 50));
        mind.mood = Json.num(m, "mood", 60);
        mind.stress = Json.num(m, "stress", 20);
        mind.fear = Json.num(m, "fear", 15);
        mind.hope = Json.num(m, "hope", 65);
        mind.morale = Json.num(m, "morale", 60);
        mind.homesickness = Json.num(m, "homesickness", 40);
        mind.grief = Json.num(m, "grief", 0);
        mind.willToLive = Json.num(m, "willToLive", 80);
        for (Object o : Json.list(m, "memories")) {
            if (o instanceof String) mind.memories.add((String) o);
        }
        // v1.4 personality/memory: absent in v1.3.0 saves. A missing
        // personality loads blank here; Person.fromJson re-seeds it
        // from the cast bio when the key is absent.
        mind.personality = Personality.fromJson(Json.obj(m, "personality"));
        for (Object o : Json.list(m, "episodic")) {
            if (o instanceof Map) mind.episodic.add(Memory.fromJson((Map<String, Object>) o));
        }
        mind.lastMemoryComfortMinute = Json.lng(m, "lastMemoryComfortMinute", -100000);
        // v1.8.12 W6 research (R2/R3/R13): absent in older saves — a
        // camp that has not grown these systems yet starts with no
        // beliefs, baseline stress load, no breakdowns, no guilt.
        for (Object o : Json.list(m, "beliefs")) {
            if (o instanceof Map) mind.beliefs.add(Belief.fromJson((Map<String, Object>) o));
        }
        mind.lastReflectionMinute = Json.lng(m, "lastReflectionMinute", -100000);
        mind.stressLoad = Json.num(m, "stressLoad", 20);
        mind.breakdowns = Json.integer(m, "breakdowns", 0);
        mind.lastBreakdownMinute = Json.lng(m, "lastBreakdownMinute", -100000);
        mind.guilt = Json.num(m, "guilt", 0);
        // Thoughts: absent in v1.0.0 saves — loads as an empty history.
        for (Object o : Json.list(m, "thoughts")) {
            if (o instanceof Map) mind.thoughts.add(Thought.fromJson((Map<String, Object>) o));
        }
        mind.lastThoughtMinute = Json.lng(m, "lastThoughtMinute", -100000);
        // v1.6.2 aliveness: absent in older saves — day -1 resets the
        // accumulator the first time a thought is recorded.
        mind.thoughtWillDay = Json.integer(m, "thoughtWillDay", -1);
        mind.thoughtWillToday = Json.num(m, "thoughtWillToday", 0);
        mind.despairStreak = Json.integer(m, "despairStreak", 0);
        mind.lastComfortedMinute = Json.lng(m, "lastComfortedMinute", -100000);
        // Per-trigger last-fired minutes: absent in v1.0.0 saves.
        for (Map.Entry<String, Object> e : Json.obj(m, "lastTriggerMinute").entrySet()) {
            if (e.getValue() instanceof Number) {
                mind.lastTriggerMinute.put(e.getKey(), ((Number) e.getValue()).longValue());
            }
        }
        return mind;
    }
}

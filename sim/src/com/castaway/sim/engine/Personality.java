package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The rest of a person, beyond the Big Five on {@link Mind}: what they
 * value, what they fear, what they want, what they regret, their habits,
 * how they cope when things get hard, how they attach to other people —
 * and the marks life on the island leaves on them.
 *
 * <p>No one is one thing: a person can be generous and cruel when scared,
 * brave and frozen. These fields are the raw material for that — the
 * contradictions live here, not in a single trait.
 *
 * <p>Personality DRIFTS. {@link #driftDaily(Sim, Person)} runs once a day
 * and nudges the Big Five, the values and the attachment style from what
 * the person has actually lived through, and leaves trauma marks that
 * later decisions can read. Nobody stays who they were on day one.
 */
public final class Personality {

    // --- values, 0..100 ---------------------------------------------------
    public double family = 50;
    public double faith = 50;
    public double loyalty = 50;
    public double ambition = 50;
    public double freedom = 50;
    public double kindness = 50;

    /** What they are afraid of, in their own words. */
    public final List<String> fears = new ArrayList<>();
    /** What they want, in their own words. */
    public final List<String> desires = new ArrayList<>();
    /** What they wish they had done differently. */
    public final List<String> regrets = new ArrayList<>();
    /** Small repeated behaviours. */
    public final List<String> habits = new ArrayList<>();

    // --- coping styles, 0..100: how they handle it when things get hard ---
    public double humor = 30;
    public double withdrawal = 30;
    public double anger = 30;
    public double caretaking = 30;
    public double prayer = 30;
    public double denial = 30;

    /** Attachment style: "secure", "anxious", "avoidant" or "fearful". */
    public String attachment = "secure";

    /** Trauma marks: things that happened and left a mark. A mark's weight
     *  fades slowly over weeks; while it is heavy it colours later
     *  decisions (see {@link #markWeight(String)}). */
    public final List<Mark> marks = new ArrayList<>();

    /** One mark left by experience. */
    public static final class Mark {
        public String text;
        public long minuteFormed;
        /** 0..100; fades ~0.4/day, gone below 5. */
        public double weight;

        public Mark(String text, long minuteFormed, double weight) {
            this.text = text == null ? "" : text;
            this.minuteFormed = minuteFormed;
            this.weight = Mind.clamp(weight);
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("x", text);
            m.put("m", minuteFormed);
            m.put("w", weight);
            return m;
        }

        public static Mark fromJson(Map<String, Object> m) {
            return new Mark(
                    Json.str(m, "x", ""),
                    Json.lng(m, "m", -1),
                    Json.num(m, "w", 50));
        }
    }

    public Personality() {}

    // ---------------------------------------------------------- cast seeds

    /**
     * Seed a castaway's inner life from their bio. Ids are the cast order
     * in {@link Sim#buildCast()}; any other id (island-born babies, future
     * arrivals) gets a blank child personality that drift shapes from
     * scratch.
     */
    public static Personality forCastMember(int id) {
        Personality p = new Personality();
        switch (id) {
            case 0: // Frank Delgado, 63, retired accountant, bad knees, diabetes
                p.family = 85; p.faith = 55; p.loyalty = 80; p.ambition = 35; p.freedom = 50; p.kindness = 65;
                p.fears.add("being a burden on the others");
                p.fears.add("his knees giving out when he is needed");
                p.fears.add("never seeing his grandchildren again");
                p.desires.add("to be useful, even if he cannot walk far");
                p.desires.add("to see his family again");
                p.regrets.add("working too much when the kids were small");
                p.habits.add("counts things when he is nervous");
                p.habits.add("keeps a mental ledger of who owes what");
                p.humor = 40; p.withdrawal = 25; p.anger = 20; p.caretaking = 75; p.prayer = 35; p.denial = 55;
                p.attachment = "secure";
                break;
            case 1: // Maya Thompson, 19, fast-food worker
                p.family = 60; p.faith = 40; p.loyalty = 55; p.ambition = 60; p.freedom = 85; p.kindness = 65;
                p.fears.add("being alone in the dark");
                p.fears.add("everyone realising she cannot do any of this");
                p.desires.add("to prove she can handle this");
                p.desires.add("music, and her phone back");
                p.regrets.add("never learning to cook a real meal");
                p.habits.add("hums when she is nervous");
                p.habits.add("checks her dead phone without thinking");
                p.humor = 70; p.withdrawal = 45; p.anger = 30; p.caretaking = 45; p.prayer = 20; p.denial = 40;
                p.attachment = "anxious";
                break;
            case 2: // Hannah Brooks, 29, teacher, seven months pregnant
                p.family = 95; p.faith = 60; p.loyalty = 80; p.ambition = 55; p.freedom = 45; p.kindness = 85;
                p.fears.add("losing the baby");
                p.fears.add("giving birth out here with no hospital");
                p.desires.add("a safe birth");
                p.desires.add("to teach again one day");
                p.regrets.add("not telling her students goodbye properly");
                p.habits.add("talks to her belly");
                p.habits.add("organises whatever is in front of her");
                p.humor = 45; p.withdrawal = 20; p.anger = 15; p.caretaking = 90; p.prayer = 60; p.denial = 25;
                p.attachment = "secure";
                break;
            case 3: // Kevin Osei, 34, rideshare driver, asthma
                p.family = 70; p.faith = 50; p.loyalty = 80; p.ambition = 60; p.freedom = 60; p.kindness = 65;
                p.fears.add("an asthma attack with no inhaler left");
                p.fears.add("being useless to the group");
                p.desires.add("to get home to his family");
                p.desires.add("to be the one who keeps things moving");
                p.regrets.add("never learning anything practical");
                p.habits.add("plans routes in his head, even here");
                p.humor = 55; p.withdrawal = 30; p.anger = 25; p.caretaking = 55; p.prayer = 40; p.denial = 50;
                p.attachment = "secure";
                break;
            case 4: // Rosa Jimenez, 45, hairdresser, mom of two, smoker
                p.family = 95; p.faith = 65; p.loyalty = 85; p.ambition = 45; p.freedom = 50; p.kindness = 85;
                p.fears.add("her kids growing up without her");
                p.fears.add("the cravings getting the better of her");
                p.desires.add("to hold her kids again");
                p.desires.add("one more cigarette, and then never again");
                p.regrets.add("starting smoking in the first place");
                p.habits.add("reaches for a cigarette that is not there");
                p.habits.add("braids grass when she is thinking");
                p.humor = 60; p.withdrawal = 25; p.anger = 30; p.caretaking = 85; p.prayer = 55; p.denial = 35;
                p.attachment = "secure";
                break;
            case 5: // Daniel Park, 27, software developer
                p.family = 55; p.faith = 35; p.loyalty = 60; p.ambition = 80; p.freedom = 60; p.kindness = 55;
                p.fears.add("failing at something practical in front of everyone");
                p.fears.add("looking stupid");
                p.desires.add("to figure this out like a system");
                p.desires.add("to build something that actually works");
                p.regrets.add("never going camping, not once");
                p.habits.add("takes things apart in his head");
                p.habits.add("talks through problems out loud");
                p.humor = 35; p.withdrawal = 60; p.anger = 20; p.caretaking = 40; p.prayer = 15; p.denial = 30;
                p.attachment = "avoidant";
                break;
            case 6: // Grace Whitfield, 58, retired librarian
                p.family = 70; p.faith = 60; p.loyalty = 75; p.ambition = 40; p.freedom = 55; p.kindness = 80;
                p.fears.add("losing her glasses");
                p.fears.add("forgetting what she knows");
                p.desires.add("to be the one who knows the plants");
                p.desires.add("a quiet corner and a book, someday");
                p.regrets.add("never travelling while she could");
                p.habits.add("names plants out loud as she passes them");
                p.habits.add("shelves things in straight lines");
                p.humor = 40; p.withdrawal = 35; p.anger = 15; p.caretaking = 60; p.prayer = 60; p.denial = 25;
                p.attachment = "secure";
                break;
            case 7: // Tyler Nguyen, 23, barista, college dropout
                p.family = 55; p.faith = 30; p.loyalty = 50; p.ambition = 50; p.freedom = 90; p.kindness = 50;
                p.fears.add("being stuck in one place");
                p.fears.add("boredom, more than danger");
                p.desires.add("to move, to do something, anything");
                p.desires.add("a real coffee");
                p.regrets.add("dropping out of college");
                p.habits.add("taps his foot when he has to wait");
                p.habits.add("paces while he thinks");
                p.humor = 50; p.withdrawal = 30; p.anger = 55; p.caretaking = 30; p.prayer = 15; p.denial = 35;
                p.attachment = "avoidant";
                break;
            case 8: // Marcus Webb, 38, warehouse worker, quick temper
                p.family = 65; p.faith = 45; p.loyalty = 85; p.ambition = 55; p.freedom = 55; p.kindness = 40;
                p.fears.add("losing his temper and hurting someone");
                p.fears.add("being seen as a bully");
                p.desires.add("to be respected, not feared");
                p.desires.add("to lift the heavy things so nobody else has to");
                p.regrets.add("the things he said when he was hungry and angry");
                p.habits.add("cracks his knuckles before he lifts anything");
                p.habits.add("goes quiet instead of shouting, most days");
                p.humor = 30; p.withdrawal = 50; p.anger = 75; p.caretaking = 45; p.prayer = 30; p.denial = 30;
                p.attachment = "fearful";
                break;
            case 9: // Sophie Laurent, 31, wedding photographer, shellfish allergy
                p.family = 65; p.faith = 40; p.loyalty = 70; p.ambition = 65; p.freedom = 70; p.kindness = 65;
                p.fears.add("one wrong bite of shellfish");
                p.fears.add("losing her eye for detail");
                p.desires.add("to remember all of this in pictures");
                p.desires.add("to take one more wedding photo");
                p.regrets.add("never printing her favourite photographs");
                p.habits.add("frames scenes with her hands");
                p.habits.add("notices what everyone else walks past");
                p.humor = 55; p.withdrawal = 45; p.anger = 20; p.caretaking = 50; p.prayer = 25; p.denial = 30;
                p.attachment = "secure";
                break;
            default: // island-born babies and anyone else: a blank page
                p.family = 50; p.faith = 50; p.loyalty = 50;
                p.ambition = 50; p.freedom = 50; p.kindness = 50;
                p.humor = 30; p.withdrawal = 30; p.anger = 30;
                p.caretaking = 30; p.prayer = 30; p.denial = 30;
                p.attachment = "secure";
                break;
        }
        return p;
    }

    // ------------------------------------------------------------ marks

    /** Weight of the heaviest mark whose text contains the given word
     *  (0 if none). Later decisions read this: a "nearly starved" mark
     *  still weighs on how someone thinks about food. */
    public double markWeight(String word) {
        double best = 0;
        if (word == null) return 0;
        String w = word.toLowerCase(java.util.Locale.US);
        for (Mark m : marks) {
            if (m.text.toLowerCase(java.util.Locale.US).contains(w) && m.weight > best) {
                best = m.weight;
            }
        }
        return best;
    }

    public boolean hasMark(String word) {
        return markWeight(word) > 0;
    }

    /** Leave a mark, unless the same mark was left in the last 30 days.
     *  Returns true if a new mark was left (and logged). */
    public boolean addMark(Sim sim, Person self, String text, double weight) {
        long now = sim.elapsedMinutes;
        for (Mark m : marks) {
            if (m.text.equals(text) && now - m.minuteFormed < 30L * Sim.DAY_MINUTES) return false;
        }
        marks.add(new Mark(text, now, weight));
        // v1.7.3 sleep coherence: the mark is still recorded (it is
        // state, and the person carries it when they wake), but no MIND
        // line is written for a sleeping person.
        if (self.activity != Types.Activity.SLEEP) {
            String line = "Something in " + self.firstName + " has shifted. " + markLine(self, text) + ".";
            // v1.8.12 W8 (uniqueness TIER 1): the same mark text for
            // different people is the same base (names normalise to {p}),
            // so a shared mark ("Hunger like that does not leave a person
            // unchanged") repeats within 7 days. The mark is still
            // recorded; only the visible line is withheld when its base
            // was used within 7 days.
            if (!Phrasing.baseUsed(sim, line)) sim.log(now, EventLog.MIND, self.id, line);
        }
        return true;
    }

    private static String markLine(Person self, String text) {
        // v1.8.12 (W8): every "they" here is this one person — use their
        // own pronouns, with verbs agreeing ("he knows", "she was").
        switch (text) {
            case "nearly gave up": return Phrasing.subjCap(self) + " came close to stopping trying, and " + Phrasing.subj(self) + " knows it";
            case "lost someone": return "The loss sits with " + Phrasing.obj(self) + " now, part of who " + Phrasing.subj(self) + " is";
            case "nearly starved": return "Hunger like that does not leave a person unchanged";
            case "nearly died": return Phrasing.subjCap(self) + " was close to the edge and came back from it";
            case "gave birth on the island": return "Bringing a child into this place changed what matters to " + Phrasing.obj(self);
            default: return "It stays with " + Phrasing.obj(self);
        }
    }

    // ------------------------------------------------------------ drift

    /**
     * One day of living, applied to the person: traits and values drift
     * with experience, marks are left and fade, attachment can shift.
     * Called once per day per living adult from {@link Sim#daily()}.
     * Every nudge is small — a few points over months, not a new person
     * overnight — but they add up: people harden, soften, break, heal.
     */
    public void driftDaily(Sim sim, Person p) {
        Mind m = p.mind;
        Body b = p.body;

        // Despair hardens and closes a person off; coming back from it
        // leaves the deepest mark of all.
        if (m.willToLive < 20) {
            m.neuroticism = Mind.clamp(m.neuroticism + 0.12);
            m.extraversion = Mind.clamp(m.extraversion - 0.08);
            ambition = Mind.clamp(ambition - 0.05);
            freedom = Mind.clamp(freedom - 0.05);
            addMark(sim, p, "nearly gave up", 60);
        } else if (m.willToLive < 50) {
            m.neuroticism = Mind.clamp(m.neuroticism + 0.05);
        }
        // Grief closes people off a little and leaves its mark.
        if (m.grief > 60) {
            m.agreeableness = Mind.clamp(m.agreeableness - 0.05);
            m.neuroticism = Mind.clamp(m.neuroticism + 0.06);
            addMark(sim, p, "lost someone", 55);
        }
        // Sustained comfort and safety soften: less fear, more openness.
        if (b.hunger > 60 && b.thirst > 60 && m.morale > 65) {
            m.neuroticism = Mind.clamp(m.neuroticism - 0.08);
            m.extraversion = Mind.clamp(m.extraversion + 0.04);
        }
        // Being sat with and comforted opens a person up and grows kindness.
        if (sim.elapsedMinutes - m.lastComfortedMinute < Sim.DAY_MINUTES) {
            m.agreeableness = Mind.clamp(m.agreeableness + 0.08);
            kindness = Mind.clamp(kindness + 0.12);
        }
        // Learning to do things opens the mind.
        double bestSkill = 0;
        for (Types.Skill s : Types.Skill.values()) {
            if (p.skill(s) > bestSkill) bestSkill = p.skill(s);
        }
        if (bestSkill > 25) {
            m.openness = Mind.clamp(m.openness + 0.03);
            m.conscientiousness = Mind.clamp(m.conscientiousness + 0.02);
        }
        // Real hunger sharpens the edge and leaves a mark.
        if (b.hunger < 20) {
            m.agreeableness = Mind.clamp(m.agreeableness - 0.08);
            addMark(sim, p, "nearly starved", 50);
        }
        // Nearly dying changes what a person believes in.
        if (b.overallHealth() < 35) {
            addMark(sim, p, "nearly died", 70);
            if (prayer > 40) faith = Mind.clamp(faith + 0.10);
            else loyalty = Mind.clamp(loyalty + 0.08);
        }
        // Becoming a parent reorders what matters. This mark is left
        // once, ever — giving birth is not a monthly event.
        if (p.babyId != -1) {
            family = Mind.clamp(family + 0.10);
            m.conscientiousness = Mind.clamp(m.conscientiousness + 0.03);
            if (!hasMark("gave birth")) addMark(sim, p, "gave birth on the island", 80);
        }
        // A caretaker who keeps giving grows into it; a withdrawer who
        // keeps pulling away grows into that instead.
        if (caretaking > 60 && m.agreeableness > 60) {
            kindness = Mind.clamp(kindness + 0.05);
        }
        if (withdrawal > 60 && m.extraversion < 45) {
            m.extraversion = Mind.clamp(m.extraversion - 0.03);
        }

        // Marks fade slowly. A faded mark is gone — the person has, for
        // better or worse, moved past it.
        for (Mark mark : marks) mark.weight -= 0.4;
        marks.removeIf(mark -> mark.weight < 5);

        // Attachment shifts, rarely and only on strong evidence.
        // Betrayal remembered vividly makes a secure person wary.
        double worstResentment = 0;
        for (Person q : sim.people) {
            if (q.id == p.id) continue;
            worstResentment = Math.max(worstResentment, m.resentmentTo(q.id));
        }
        if (worstResentment > 50 && "secure".equals(attachment) && sim.mindRng.chance(0.10)) {
            attachment = "anxious";
            // v1.8.1 sleep coherence: the line is a waking reflection,
            // and daytimeDaily runs at 09:00 — a night watcher can still
            // be asleep then. The inner change stands; only the visible
            // line waits for a day the person is awake to think it.
            if (p.activity != Types.Activity.SLEEP) {
                // v1.8.12 W8 (uniqueness TIER 1): one fixed base — an
                // attachment can flip back and forth, so the same line
                // can fire twice within 7 days. Withhold it when its
                // base was used within 7 days; the change itself stands.
                String line = p.firstName + " does not trust easily any more. Something broke, and it has not mended.";
                if (!Phrasing.baseUsed(sim, line)) sim.log(sim.elapsedMinutes, EventLog.MIND, p.id, line);
            }
        }
        // Sustained kindness can bring a guarded person back.
        double bestGratitude = 0;
        for (Person q : sim.people) {
            if (q.id == p.id) continue;
            bestGratitude = Math.max(bestGratitude, m.gratitudeTo(q.id));
        }
        if (bestGratitude > 50 && ("avoidant".equals(attachment) || "fearful".equals(attachment))
                && sim.mindRng.chance(0.10)) {
            attachment = "secure";
            // v1.8.1 sleep coherence: same as above — the reflection is
            // only written when the person is awake to think it.
            if (p.activity != Types.Activity.SLEEP) {
                // v1.8.12 W8 (uniqueness TIER 1): one fixed base — a
                // guarded person can open up, close again, and open up
                // within a week. Withhold the repeat; the change stands.
                String line = p.firstName + " has started letting people in again. It took a while.";
                if (!Phrasing.baseUsed(sim, line)) sim.log(sim.elapsedMinutes, EventLog.MIND, p.id, line);
            }
        }
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        m.put("family", family);
        m.put("faith", faith);
        m.put("loyalty", loyalty);
        m.put("ambition", ambition);
        m.put("freedom", freedom);
        m.put("kindness", kindness);
        m.put("fears", new ArrayList<>(fears));
        m.put("desires", new ArrayList<>(desires));
        m.put("regrets", new ArrayList<>(regrets));
        m.put("habits", new ArrayList<>(habits));
        m.put("humor", humor);
        m.put("withdrawal", withdrawal);
        m.put("anger", anger);
        m.put("caretaking", caretaking);
        m.put("prayer", prayer);
        m.put("denial", denial);
        m.put("attachment", attachment);
        List<Object> mk = new ArrayList<>();
        for (Mark mark : marks) mk.add(mark.toJson());
        m.put("marks", mk);
        return m;
    }

    public static Personality fromJson(Map<String, Object> m) {
        Personality p = new Personality();
        p.family = Json.num(m, "family", 50);
        p.faith = Json.num(m, "faith", 50);
        p.loyalty = Json.num(m, "loyalty", 50);
        p.ambition = Json.num(m, "ambition", 50);
        p.freedom = Json.num(m, "freedom", 50);
        p.kindness = Json.num(m, "kindness", 50);
        for (Object o : Json.list(m, "fears")) if (o instanceof String) p.fears.add((String) o);
        for (Object o : Json.list(m, "desires")) if (o instanceof String) p.desires.add((String) o);
        for (Object o : Json.list(m, "regrets")) if (o instanceof String) p.regrets.add((String) o);
        for (Object o : Json.list(m, "habits")) if (o instanceof String) p.habits.add((String) o);
        p.humor = Json.num(m, "humor", 30);
        p.withdrawal = Json.num(m, "withdrawal", 30);
        p.anger = Json.num(m, "anger", 30);
        p.caretaking = Json.num(m, "caretaking", 30);
        p.prayer = Json.num(m, "prayer", 30);
        p.denial = Json.num(m, "denial", 30);
        p.attachment = Json.str(m, "attachment", "secure");
        for (Object o : Json.list(m, "marks")) {
            if (o instanceof Map) p.marks.add(Mark.fromJson((Map<String, Object>) o));
        }
        return p;
    }
}

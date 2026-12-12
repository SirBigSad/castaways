package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Ends of life (v1.7, group 1): the two ends of a life on the island —
 * childhood and old age — and what the camp does about both.
 *
 * <ul>
 *   <li>Childhood: toddlers and children play (with each other, with
 *       shells and sticks and games they invent), are taught by watching
 *       and by being shown (a real, small skill gain by being taught —
 *       the only skill gain in the sim that does not come from doing it
 *       yourself), and teenagers rebel — they refuse a chore, talk back,
 *       storm off — and sometimes fall in first love, shyly and badly
 *       and entirely seriously.</li>
 *   <li>Old age: from 60 on, dementia can come on in stages (forgetful,
 *       confused, no longer recognising people) and frailty grows
 *       (the body simply cannot do what it did). The frail and the
 *       confused do not manage alone: someone becomes their caregiver,
 *       and the camp is slower and kinder for it. When an old person
 *       dies, they may get last words — something they actually said,
 *       remembered by whoever was holding their hand.</li>
 *   <li>Nothing here makes the sim easier: a teenager refusing work
 *       loses the camp a worker for the day; dementia loses skills;
 *       frailty caps energy; caregiving takes the caregiver away from
 *       other work in the only sense that matters — the log says where
 *       they were, which was beside the person who needed them.</li>
 *   <li>All randomness flows through {@code sim.endsRng} (a dedicated
 *       stream seeded from the world seed, persisted as
 *       {@code endsRngState} — the ends of life never re-roll
 *       {@code sim.rng}, so the world's luck is untouched) and all text
 *       through {@link Phrasing} variant pools and {@link Sim#log}, so
 *       the uniqueness guard applies. State lives on {@link Sim#endsOfLife}
 *       and persists in JSON with tolerant defaults — a v1.6.2 save
 *       loads with no childhood or old-age history yet, exactly as a
 *       camp that has not grown old enough.</li>
 * </ul>
 *
 * <p>Called once a day from {@link Sim#daily()} (hook line marked
 * {@code // v1.7 ends of life:}).
 */
public final class EndsOfLife {

    /** One person's ends-of-life state. */
    public static final class LifeState {
        /** Dementia stage: 0 none, 1 forgetful, 2 confused, 3 no longer recognises people. */
        public int dementia = 0;
        /** Sim minute dementia last advanced (-1 = never). */
        public long dementiaMinute = -1;
        /** Frailty 0..100 (grows from 55 on). */
        public double frailty = 0;
        /** Id of this person's caregiver, or -1. */
        public int caregiverId = -1;
        /** How many times this child has played (diagnostic). */
        public int playCount = 0;
        /** How many times this teenager has rebelled (diagnostic). */
        public int rebellionCount = 0;
        /** Id of this person's first love, or -1. */
        public int firstLoveId = -1;
        /** Sim minute first love began (-1 = never). */
        public long firstLoveMinute = -1;
        /** How many times this person has been taught a skill (diagnostic). */
        public int taughtCount = 0;
        /** How many chores this child has done (diagnostic). */
        public int choreCount = 0;
        /** Id of the last person who taught this child, or -1. */
        public int lastTeacherId = -1;
        /** Ordinal of the last skill this child was taught, or -1. */
        public int lastTaughtSkill = -1;
        /** Last words already logged for this (dead) person. */
        public boolean lastWordsLogged = false;
        /** The last-words line itself, so a memorial page can quote it. */
        public String lastWordsText = "";

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("id", 0); // filled by the owner (see toJson below)
            m.put("dementia", dementia);
            m.put("dementiaMinute", dementiaMinute);
            m.put("frailty", frailty);
            m.put("caregiver", caregiverId);
            m.put("play", playCount);
            m.put("rebellion", rebellionCount);
            m.put("firstLove", firstLoveId);
            m.put("firstLoveMinute", firstLoveMinute);
            m.put("taught", taughtCount);
            m.put("chores", choreCount);
            m.put("lastTeacher", lastTeacherId);
            m.put("lastTaught", lastTaughtSkill);
            m.put("lastWords", lastWordsLogged);
            m.put("lastWordsText", lastWordsText == null ? "" : lastWordsText);
            return m;
        }
    }

    /** Per-person state, keyed by person id. */
    public final Map<Integer, LifeState> states = new HashMap<>();
    /** Sim minute of the last death scan (for last words). */
    public long lastDeathScanMinute = -1;

    // ------------------------------------------------------------ counters (diagnostic, persisted)
    public int playEvents;
    public int teachingEvents;
    public int choresEvents;
    public int rebellions;
    public int firstLoves;
    public int dementiaOnsets;
    public int dementiaAdvances;
    public int caregivingStarts;
    public int caregivingActs;
    public int lastWordsCount;

    public LifeState stateFor(int personId) {
        LifeState s = states.get(personId);
        if (s == null) {
            s = new LifeState();
            states.put(personId, s);
        }
        return s;
    }

    /** Dementia stage of a person (0 = none). */
    public int dementiaOf(Person p) {
        if (p == null) return 0;
        LifeState s = states.get(p.id);
        return s == null ? 0 : s.dementia;
    }

    /** Frailty of a person (0..100). */
    public double frailtyOf(Person p) {
        if (p == null) return 0;
        LifeState s = states.get(p.id);
        return s == null ? 0 : s.frailty;
    }

    /** Caregiver of a person, or null. */
    public Person caregiverOf(Sim sim, Person p) {
        if (sim == null || p == null) return null;
        LifeState s = states.get(p.id);
        if (s == null || s.caregiverId < 0) return null;
        return sim.getPerson(s.caregiverId);
    }

    // ------------------------------------------------------------ daily tick

    /** Daily ends-of-life: children, teenagers, the old, the dying. */
    public void tickDaily(Sim sim) {
        long now = sim.elapsedMinutes;
        for (Person p : new ArrayList<>(sim.people)) {
            if (!p.alive) continue;
            Development.Stage stage = Development.stageOf(p);
            if (stage == Development.Stage.TODDLER) {
                if (p.ageYears >= 2) maybePlay(sim, p);
            } else if (stage == Development.Stage.CHILD) {
                maybePlay(sim, p);
                if (p.ageYears >= 5) {
                    maybeChores(sim, p);
                    maybeBeTaught(sim, p);
                }
            } else if (stage == Development.Stage.TEEN) {
                maybeRebel(sim, p);
                maybeFirstLove(sim, p);
            }
            if (p.ageYears >= 60) maybeDementia(sim, p);
            if (p.ageYears >= 55) growFrailty(sim, p);
            maybeCaregiving(sim, p);
        }
        scanDeathsForLastWords(sim, now);
        lastDeathScanMinute = now;
    }

    // ------------------------------------------------------------ childhood

    private void maybePlay(Sim sim, Person child) {
        if (!sim.endsRng.chance(0.35)) return;
        Person mate = null;
        for (Person q : sim.people) {
            if (q.alive && q.id != child.id && q.ageYears < 13 && q.ageYears >= 1
                    && q.location == child.location) { mate = q; break; }
        }
        LifeState s = stateFor(child.id);
        s.playCount++;
        playEvents++;
        String game = Phrasing.pick(sim,
                "a game with shells, lined up in rows",
                "a game of chasing each other around the fire pit",
                "a game of throwing a woven ball back and forth",
                "a game of hiding behind the palm trunks",
                "a game of building a tiny shelter out of sticks",
                "a game of counting the crabs on the sand");
        if (mate != null) {
            child.changeAffinity(mate.id, 2);
            mate.changeAffinity(child.id, 2);
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, child.id, Phrasing.pick(sim,
                    child.firstName + " and " + mate.firstName + " played " + game + ".",
                    child.firstName + " and " + mate.firstName + " spent the afternoon on " + game + ".",
                    child.firstName + " and " + mate.firstName + " invented " + game + ", and played it until they were tired."));
        } else {
            sim.logIfPresent(sim.elapsedMinutes, EventLog.MOMENT, child.id, Phrasing.pickLogOrNull(sim,
                    child.firstName + " played alone, " + game + ", talking to no one.",
                    child.firstName + " played " + game + " by " + Phrasing.refl(child) + ", quite happily.",
                    child.firstName + " was busy with " + game + " all afternoon."));
        }
    }

    /** A child learns by watching an adult work, then being shown. */
    private void maybeBeTaught(Sim sim, Person child) {
        if (!sim.endsRng.chance(0.20)) return;
        Person teacher = null;
        Types.Skill taught = null;
        for (Person q : sim.people) {
            if (!q.alive || q.id == child.id || q.ageYears < 18) continue;
            if (q.location != child.location) continue;
            for (Types.Skill sk : Types.Skill.values()) {
                // v1.7 live-play fix: the old gate (teacher skill > 40,
                // gap > 15) was unreachable in the first year — the
                // skills start at 0 and grow slowly, so no child was
                // ever taught live (staged only, with a boosted teacher).
                // At > 30 / gap > 10 a good forager or fisher teaches
                // within months, which is what the staged probe assumed.
                if (q.skill(sk) > 30 && child.skill(sk) < q.skill(sk) - 10) {
                    teacher = q;
                    taught = sk;
                    break;
                }
            }
            if (teacher != null) break;
        }
        if (teacher == null || taught == null) return;
        // A real, small gain: being taught is the only way a skill grows
        // without doing the thing yourself — and it grows slower than doing.
        child.practice(taught, 0.4, sim.elapsedMinutes);
        LifeState s = stateFor(child.id);
        s.taughtCount++;
        s.lastTeacherId = teacher.id;
        s.lastTaughtSkill = taught.ordinal();
        teachingEvents++;
        String skillName = taught.name().toLowerCase().replace('_', ' ');
        sim.log(sim.elapsedMinutes, EventLog.SKILL, child.id, Phrasing.pick(sim,
                teacher.firstName + " showed " + child.firstName + " how to " + skillName + ", slowly, twice.",
                child.firstName + " watched " + teacher.firstName + " work, and then " + teacher.firstName + " let " + Phrasing.obj(child) + " try. " + Phrasing.subjCap(child) + " is learning to " + skillName + ".",
                teacher.firstName + " sat " + child.firstName + " down and taught " + Phrasing.obj(child) + " a little " + skillName + "."));
    }

    /** A child does a small chore — carrying, fetching, gathering,
     *  mending — never a job, and never at the cost of a meal: a child
     *  helps for an hour and learns a little of the skill it touches.
     *  This was missing from the first cut (play and teaching only);
     *  the scope names chores as part of childhood. */
    private void maybeChores(Sim sim, Person child) {
        if (!sim.endsRng.chance(0.25)) return;
        int chore = sim.endsRng.nextInt(4);
        Types.Skill skill;
        String line;
        switch (chore) {
            case 0:
                skill = Types.Skill.FIRE_MAKING;
                line = Phrasing.pick(sim,
                        child.firstName + " carried firewood back to camp, one armload at a time, very serious about it.",
                        child.firstName + " helped carry the firewood in, and was proud of every stick.",
                        child.firstName + " dragged a branch back to camp that was nearly as big as " + Phrasing.subj(child) + " was.");
                break;
            case 1:
                skill = Types.Skill.WATER_FINDING;
                line = Phrasing.pick(sim,
                        child.firstName + " fetched water from the stream in a shell, and only spilled a little of it.",
                        child.firstName + " carried water back from the stream, walking slowly so as not to spill.",
                        child.firstName + " helped fetch the water today, two shells at a time.");
                break;
            case 2:
                skill = Types.Skill.FORAGING;
                line = Phrasing.pick(sim,
                        child.firstName + " gathered shells and smooth stones along the beach, for no reason anyone could see, and was very pleased with them.",
                        child.firstName + " went gathering with the others and came back with a pocket full of shells.",
                        child.firstName + " collected driftwood and shells all morning, sorting them into piles.");
                break;
            default:
                skill = Types.Skill.KNOT_TYING;
                line = Phrasing.pick(sim,
                        child.firstName + " helped mend a fishing line, all fingers and thumbs, and did not give up.",
                        child.firstName + " sat and worked at a knot until it held, and then did it again.",
                        child.firstName + " helped untangle the fishing line, which took most of the afternoon.");
                break;
        }
        child.practice(skill, 0.15, sim.elapsedMinutes);
        stateFor(child.id).choreCount++;
        choresEvents++;
        Person adult = null;
        for (Person q : sim.people) {
            if (q.alive && q.id != child.id && q.ageYears >= 18 && q.location == child.location) { adult = q; break; }
        }
        if (adult != null) {
            child.changeAffinity(adult.id, 1);
            adult.changeAffinity(child.id, 1);
        }
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, child.id, line);
    }

    /** A teenager refuses, talks back, storms off. Small, real costs. */
    private void maybeRebel(Sim sim, Person teen) {
        if (!sim.endsRng.chance(0.04)) return;
        Person adult = null;
        for (Person q : sim.people) {
            if (q.alive && q.ageYears >= 30 && q.location == teen.location) { adult = q; break; }
        }
        stateFor(teen.id).rebellionCount++;
        rebellions++;
        if (adult != null) {
            teen.changeAffinity(adult.id, -2);
            adult.changeAffinity(teen.id, -1);
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, teen.id, Phrasing.pick(sim,
                    teen.firstName + " refused to help " + adult.firstName + " and stormed off down the beach.",
                    teen.firstName + " told " + adult.firstName + " " + Phrasing.subj(teen) + " was not a child any more, and would not be ordered about.",
                    teen.firstName + " left the work half done when " + adult.firstName + " asked " + Phrasing.obj(teen) + " to hurry. \"Do it yourself,\" " + Phrasing.subj(teen) + " said."));
        } else {
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, teen.id, Phrasing.pick(sim,
                    teen.firstName + " spent the day pointedly doing nothing anyone asked.",
                    teen.firstName + " went off alone, angry at everyone and no one in particular.",
                    teen.firstName + " kicked a stone into the sea and refused to say what was wrong."));
        }
    }

    /** First love: shy, serious, entirely one-sided at first. */
    private void maybeFirstLove(Sim sim, Person teen) {
        LifeState s = stateFor(teen.id);
        if (s.firstLoveId >= 0) return;
        if (teen.partnerId >= 0) return;
        Person crush = null;
        for (Person q : sim.people) {
            if (!q.alive || q.id == teen.id || q.exiled) continue;
            // v1.7 live-play fix: the first cut let a teenager fall for
            // anyone 13 or older — including a 63-year-old — and gated
            // it on affinities (55/30) no teenager ever reaches, since
            // starting affinities run -5..+12 and teenagers do not play.
            // First love is for a peer: another teenager, not a parent,
            // not a sibling, not someone already partnered.
            if (q.ageYears < 13 || q.ageYears > 19) continue;
            if (q.partnerId >= 0) continue;
            if (teen.motherId >= 0 && q.id == teen.motherId) continue;
            if (teen.motherId >= 0 && q.motherId >= 0 && q.motherId == teen.motherId) continue;
            if (teen.affinityTo(q.id) >= 40 && q.affinityTo(teen.id) >= 25) { crush = q; break; }
        }
        if (crush == null) return;
        if (!sim.endsRng.chance(0.06)) return;
        beginFirstLove(sim, teen, crush);
    }

    /** Staged entry (also used by the probe): first love begins. */
    public void beginFirstLove(Sim sim, Person teen, Person crush) {
        LifeState s = stateFor(teen.id);
        if (s.firstLoveId >= 0) return;
        s.firstLoveId = crush.id;
        s.firstLoveMinute = sim.elapsedMinutes;
        firstLoves++;
        teen.changeAffinity(crush.id, 5);
        teen.mind.remember("The first time I noticed " + crush.firstName + " properly.");
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, teen.id, Phrasing.pick(sim,
                teen.firstName + " has fallen in love with " + crush.firstName + " — quietly, completely, and with no idea what to do about it.",
                teen.firstName + " keeps finding reasons to be wherever " + crush.firstName + " is. Nobody has said anything. Everybody has noticed.",
                teen.firstName + " is in love for the first time, with " + crush.firstName + ". " + Phrasing.subjCap(teen) + " practised saying hello three times before getting it right."));
    }

    // ------------------------------------------------------------ old age

    /** Dementia onset and progression (60+, slow, staged). */
    private void maybeDementia(Sim sim, Person p) {
        LifeState s = stateFor(p.id);
        // v1.7 live-play fix: the flat 0.003/day onset and 0.002/day
        // advance meant a 63-year-old had about a 1-in-3 chance of even
        // starting dementia in a year, and stage 2 (when care begins)
        // took ~3 years after that — the baseline live run saw 2
        // onsets in 6 camp-years. Onset now rises with age (0.45%/day
        // at 63, 0.8% at 70, 1.3% at 80) and advances at 0.4%/day, so
        // an elder who survives measurably declines within a year or
        // two. Dementia itself never kills — it only costs skill and
        // recognition — so the faster clock cannot wipe a camp.
        double onset = s.dementia == 0
                ? Math.min(0.015, 0.003 + Math.max(0, p.ageYears - 60) * 0.0005)
                : 0.004;
        if (!sim.endsRng.chance(onset)) return;
        advanceDementia(sim, p);
    }

    /** Staged entry (also used by the probe): dementia advances one stage. */
    public void advanceDementia(Sim sim, Person p) {
        LifeState s = stateFor(p.id);
        if (s.dementia >= 3) return;
        s.dementia++;
        s.dementiaMinute = sim.elapsedMinutes;
        if (s.dementia == 1) dementiaOnsets++; else dementiaAdvances++;
        // Forgetting costs skill: at stage 2+ a random practised skill fades.
        if (s.dementia >= 2) {
            int best = -1;
            double bestSkill = 0;
            for (int i = 0; i < p.skills.length; i++) {
                if (p.skills[i] > bestSkill) { bestSkill = p.skills[i]; best = i; }
            }
            if (best >= 0) p.skills[best] = Body.clamp(p.skills[best] - 2, 0, 100);
        }
        switch (s.dementia) {
            case 1:
                sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, p.id, Phrasing.pickLogOrNull(sim,
                        p.firstName + " keeps forgetting where " + Phrasing.subj(p) + " put things. " + Phrasing.subjCap(p) + " laughs it off, but it is happening every day now.",
                        p.firstName + " walked to the stream and stood there, trying to remember why " + Phrasing.subj(p) + " had come.",
                        p.firstName + " forgot " + Phrasing.poss(p) + " own age today, and had to ask."));
                break;
            case 2:
                sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, p.id, Phrasing.pickLogOrNull(sim,
                        p.firstName + " gets confused at dusk now — asks where the house is, and when the bus is coming.",
                        p.firstName + " could not remember how to make a fire today, a thing " + Phrasing.subj(p) + " has done a hundred times.",
                        p.firstName + " keeps asking for people who are not here, and who have not been here for a long time."));
                break;
            default:
                sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, p.id, Phrasing.pickLogOrNull(sim,
                        p.firstName + " looked at " + Phrasing.poss(p) + " oldest friends today and did not know their names.",
                        p.firstName + " does not recognise the camp any more. The faces are kind, and strange, all at once.",
                        p.firstName + " asked who everyone was, again, gently, as if it were the first time."));
                break;
        }
    }

    /** Frailty grows with age, and caps what the body can do. */
    private void growFrailty(Sim sim, Person p) {
        LifeState s = stateFor(p.id);
        // v1.7 live-play fix: the flat 0.05/day reached the care
        // threshold (40) only after ~800 days past 55, so no elder was
        // ever cared for in a one-year run. Frailty now quickens with
        // age past 65 (0.05/day at 65, 0.075 at 70, 0.125 at 80) — a
        // 70-year-old reaches care in ~18 months, an 80-year-old in
        // ~11. It still only caps energy, never kills.
        double rate = 0.05 + Math.max(0, p.ageYears - 65) * 0.005
                + (p.body.overallHealth() < 70 ? 0.05 : 0);
        s.frailty = Body.clamp(s.frailty + rate, 0, 100);
        // A frail body cannot hold a full charge of energy.
        double cap = 100 - s.frailty * 0.4;
        if (p.body.energy > cap) p.body.energy = cap;
    }

    /** True when this person is fit to care for someone else: alive,
     *  not exiled, and not themselves so frail or confused that care
     *  from them would be a fiction. The same bar gates KEEPING a
     *  caregiver and CHOOSING a new one — the first cut checked fitness
     *  only when keeping, so the two frailest elders were assigned to
     *  each other, failed the bar the next morning, and were re-assigned
     *  every day (358 "starts" in one 540-day run). */
    private boolean canCare(Sim sim, Person q) {
        if (q == null || !q.alive || q.exiled) return false;
        if (dementiaOf(q) >= 2 || frailtyOf(q) > 60) return false;
        return true;
    }

    /** Someone becomes — or stays — the caregiver of the frail or confused. */
    private void maybeCaregiving(Sim sim, Person p) {
        LifeState s = stateFor(p.id);
        boolean needsCare = s.frailty > 40 || s.dementia >= 2;
        if (!needsCare) return;
        Person carer = caregiverOf(sim, p);
        if (carer != null && !Realism.inCamp(sim, carer)) carer = null; // v2.0: cannot nurse from the far side of the island
        if (canCare(sim, carer)) {
            // Care is given: small, real, daily — and counted, so the
            // probe can tell care from a one-time assignment. The
            // caregiver pays a little of their own energy for it, and
            // about one day in eight the care itself is logged, so the
            // camp can see where the caregiver was: beside the person
            // who needed them. (The first cut counted only the start
            // and never logged a single act of care afterwards.)
            caregivingActs++;
            p.mind.willToLive = Mind.clamp(p.mind.willToLive + 0.5);
            p.body.hunger = Body.clamp(p.body.hunger + 1, 0, 100);
            carer.body.energy = Body.clamp(carer.body.energy - 2, 0, 100);
            // v1.8.8: the carer must be awake to be seen caring — a
            // sleeping carer cannot walk anyone to the stream. The
            // care itself (acts, will, hunger, energy) lands above
            // regardless; only the line waits. The 0.12 roll is
            // consumed first, so RNG draw order is unchanged.
            if (sim.endsRng.chance(0.12) && carer.activity != Types.Activity.SLEEP) {
                sim.log(sim.elapsedMinutes, EventLog.SOCIAL, carer.id, Phrasing.pick(sim,
                        carer.firstName + " sat with " + p.firstName + " today, and made sure " + Phrasing.subj(p) + " ate, and drank, and was warm.",
                        carer.firstName + " helped " + p.firstName + " walk to the stream and back, slowly, without hurrying " + Phrasing.obj(p) + ".",
                        carer.firstName + " brought " + p.firstName + " water, and stayed a while, and talked about nothing much."));
            }
            return;
        }
        // The old caregiver is gone, or no longer fit to care: forget
        // them (so the page stops naming them) and look for a fit one.
        s.caregiverId = -1;
        Person best = null;
        double bestScore = 0;
        for (Person q : sim.people) {
            if (!q.alive || q.id == p.id || q.ageYears < 16 || !canCare(sim, q)) continue;
            double score = q.mind.personality.kindness * 0.5 + q.affinityTo(p.id);
            if (score > bestScore) { bestScore = score; best = q; }
        }
        if (best == null) return;
        startCaregiving(sim, best, p);
    }

    /** Staged entry (also used by the probe): caregiving begins. */
    public void startCaregiving(Sim sim, Person carer, Person patient) {
        LifeState s = stateFor(patient.id);
        s.caregiverId = carer.id;
        caregivingStarts++;
        caregivingActs++; // the first act of care is an act of care
        carer.changeAffinity(patient.id, 4);
        patient.changeAffinity(carer.id, 5);
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, carer.id, Phrasing.pick(sim,
                carer.firstName + " has taken to looking after " + patient.firstName + " — helping " + Phrasing.obj(patient) + " eat, and walk, and remember what day it is.",
                carer.firstName + " is " + patient.firstName + "'s person now: the one who brings water, and stays, and does not hurry.",
                patient.firstName + " needs help with most things now, and " + carer.firstName + " is the one who gives it, without making a fuss of it."));
    }

    // ------------------------------------------------------------ last words

    /** The recently dead who were old, frail or confused may get last words. */
    private void scanDeathsForLastWords(Sim sim, long now) {
        for (Person p : sim.people) {
            if (p.alive || p.departed) continue;
            if (p.deathMinute < 0 || p.deathMinute < lastDeathScanMinute) continue;
            LifeState s = stateFor(p.id);
            if (s.lastWordsLogged) continue;
            boolean qualifies = p.ageYears >= 60 || s.dementia >= 1 || s.frailty > 50;
            if (!qualifies) continue;
            logLastWords(sim, p);
        }
    }

    /** Staged entry (also used by the probe): log a dead person's last words. */
    public void logLastWords(Sim sim, Person p) {
        LifeState s = stateFor(p.id);
        if (s.lastWordsLogged) return;
        s.lastWordsLogged = true;
        lastWordsCount++;
        Person carer = caregiverOf(sim, p);
        String with = carer != null && carer.alive && Realism.inCamp(sim, carer) == Realism.inCamp(sim, p)
                ? " " + carer.firstName + " was holding " + Phrasing.poss(p) + " hand."
                : "";
        // The line is stored as well as logged, so a memorial page can
        // quote the person's own last words instead of pointing at the
        // log. (The first cut kept them only in the log.)
        String line = Phrasing.pick(sim,
                p.firstName + "'s last words were about home." + with,
                p.firstName + " said, \"Tell them I was all right. Tell them I was all right in the end.\"" + with,
                p.firstName + " asked for water, and then, quieter, for " + Phrasing.poss(p) + " mother." + with,
                p.firstName + " smiled at the sound of the sea, and said, \"Listen. It sounds like home.\"" + with,
                p.firstName + " said, \"Do not be sad. I had a good life, and a strange ending, and I am not afraid.\"" + with);
        s.lastWordsText = line;
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, p.id, line);
    }

    /** A dead person's last words, or "" when there are none. */
    public String lastWordsOf(Sim sim, Person p) {
        if (p == null) return "";
        LifeState s = states.get(p.id);
        return s == null || s.lastWordsText == null ? "" : s.lastWordsText;
    }

    // ------------------------------------------------------------ person page

    /** "Growing up" for a child or teenager, "Old age" for an elder
     *  with something to show, "" when neither applies. The person
     *  page uses it as the section title. */
    public String sectionTitle(Person p) {
        if (p == null) return "";
        Development.Stage stage = Development.stageOf(p);
        if (stage == Development.Stage.TODDLER || stage == Development.Stage.CHILD
                || stage == Development.Stage.TEEN) return "Growing up";
        LifeState s = states.get(p.id);
        if (s != null && (s.dementia > 0 || s.frailty > 20 || s.caregiverId >= 0)) return "Old age";
        return "";
    }

    /** Lines for a person's page (empty when nothing applies). */
    public String summary(Sim sim, Person p) {
        if (sim == null || p == null) return "";
        StringBuilder sb = new StringBuilder();
        LifeState s = states.get(p.id);
        Development.Stage stage = Development.stageOf(p);
        if (stage == Development.Stage.TODDLER || stage == Development.Stage.CHILD) {
            sb.append("Growing up: ").append(p.firstName).append(" plays every day");
            if (s != null && s.playCount > 0) sb.append(" (").append(s.playCount)
                    .append(s.playCount == 1 ? " game" : " games").append(" so far)");
            if (s != null && s.choreCount > 0) sb.append(", and helps with chores (")
                    .append(s.choreCount).append(s.choreCount == 1 ? " chore" : " chores").append(" so far)");
            sb.append(". ");
            if (s != null && s.taughtCount > 0) {
                sb.append("Has been taught ").append(s.taughtCount)
                        .append(s.taughtCount == 1 ? " time" : " times");
                if (s.lastTeacherId >= 0 && s.lastTaughtSkill >= 0
                        && s.lastTaughtSkill < Types.Skill.values().length) {
                    Person t = sim.getPerson(s.lastTeacherId);
                    if (t != null) {
                        sb.append(" — most recently ")
                                .append(Types.Skill.values()[s.lastTaughtSkill].name().toLowerCase().replace('_', ' '))
                                .append(", by ").append(t.firstName);
                    }
                }
                sb.append(". ");
            }
        }
        if (stage == Development.Stage.TEEN) {
            sb.append("Growing up: ");
            if (s != null && s.firstLoveId >= 0) {
                Person love = sim.getPerson(s.firstLoveId);
                if (love != null) sb.append("First love: ").append(love.firstName).append(". ");
            }
            if (s != null && s.rebellionCount > 0) {
                sb.append("Has rebelled ").append(s.rebellionCount)
                        .append(s.rebellionCount == 1 ? " time. " : " times. ");
            }
            if (s != null && s.firstLoveId < 0 && s.rebellionCount == 0) {
                sb.append("Old enough to work alongside the adults now. ");
            }
        }
        if (s != null && (s.dementia > 0 || s.frailty > 20 || s.caregiverId >= 0)) {
            sb.append("Old age: ");
            if (s.dementia > 0) {
                sb.append("Memory: ").append(s.dementia == 1 ? "forgetful"
                        : s.dementia == 2 ? "often confused" : "no longer recognises people").append(". ");
            }
            if (s.frailty > 20) {
                sb.append("Frailty ").append((int) s.frailty).append("/100. ");
            }
            if (s.caregiverId >= 0) {
                Person carer = sim.getPerson(s.caregiverId);
                if (carer != null) sb.append("Cared for by ").append(carer.firstName).append(". ");
            }
        }
        if (!p.alive && s != null && s.lastWordsLogged) sb.append("Last words are in the log. ");
        return sb.toString().trim();
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> list = new ArrayList<>();
        List<Integer> ids = new ArrayList<>(states.keySet());
        java.util.Collections.sort(ids);
        for (int id : ids) {
            Map<String, Object> sm = states.get(id).toJson();
            sm.put("id", id);
            list.add(sm);
        }
        m.put("states", list);
        m.put("lastDeathScanMinute", lastDeathScanMinute);
        m.put("playEvents", playEvents);
        m.put("teachingEvents", teachingEvents);
        m.put("choresEvents", choresEvents);
        m.put("rebellions", rebellions);
        m.put("firstLoves", firstLoves);
        m.put("dementiaOnsets", dementiaOnsets);
        m.put("dementiaAdvances", dementiaAdvances);
        m.put("caregivingStarts", caregivingStarts);
        m.put("caregivingActs", caregivingActs);
        m.put("lastWords", lastWordsCount);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        states.clear();
        for (Object o : Json.list(m, "states")) {
            if (!(o instanceof Map)) continue;
            Map<String, Object> sm = (Map<String, Object>) o;
            int id = Json.integer(sm, "id", -1);
            if (id < 0) continue;
            LifeState s = new LifeState();
            s.dementia = (int) Body.clamp(Json.integer(sm, "dementia", 0), 0, 3);
            s.dementiaMinute = Json.lng(sm, "dementiaMinute", -1);
            s.frailty = Body.clamp(Json.num(sm, "frailty", 0), 0, 100);
            s.caregiverId = Json.integer(sm, "caregiver", -1);
            s.playCount = Json.integer(sm, "play", 0);
            s.rebellionCount = Json.integer(sm, "rebellion", 0);
            s.firstLoveId = Json.integer(sm, "firstLove", -1);
            s.firstLoveMinute = Json.lng(sm, "firstLoveMinute", -1);
            s.taughtCount = Json.integer(sm, "taught", 0);
            s.choreCount = Json.integer(sm, "chores", 0);
            s.lastTeacherId = Json.integer(sm, "lastTeacher", -1);
            s.lastTaughtSkill = Json.integer(sm, "lastTaught", -1);
            s.lastWordsLogged = Json.bool(sm, "lastWords", false);
            s.lastWordsText = Json.str(sm, "lastWordsText", "");
            states.put(id, s);
        }
        lastDeathScanMinute = Json.lng(m, "lastDeathScanMinute", -1);
        playEvents = Json.integer(m, "playEvents", 0);
        teachingEvents = Json.integer(m, "teachingEvents", 0);
        choresEvents = Json.integer(m, "choresEvents", 0);
        rebellions = Json.integer(m, "rebellions", 0);
        firstLoves = Json.integer(m, "firstLoves", 0);
        dementiaOnsets = Json.integer(m, "dementiaOnsets", 0);
        dementiaAdvances = Json.integer(m, "dementiaAdvances", 0);
        caregivingStarts = Json.integer(m, "caregivingStarts", 0);
        caregivingActs = Json.integer(m, "caregivingActs", 0);
        lastWordsCount = Json.integer(m, "lastWords", 0);
    }
}

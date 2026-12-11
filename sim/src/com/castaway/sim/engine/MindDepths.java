package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.8 group 5 — Mind's depths and meaning. Spec: DESIGN.md
 * "## v1.8 — design", section G5. PTSD, postpartum depression,
 * schizophrenia and bipolar as systems; mass hysteria, moral panics
 * and shared delusions; faith healing / placebo; the first
 * philosopher, debates, schisms, and the first real science.
 *
 * <p>TONE — handled with realism and dignity: conditions, not
 * caricatures; no jokes at anyone's expense. Every condition's lines
 * are plain, respectful descriptions of experience. A person with a
 * condition is still a full person: skills, relationships and agency
 * are untouched — the systems move mood, stress, fear, hope and
 * will-to-live by small amounts only, and never touch skills,
 * affinity, or the death rate. Conditions recover slowly with care
 * (being sat with, time, safety); schizophrenia and bipolar are
 * carried, not cured.
 *
 * <p>Hooks (read, never edit the owning class): nightmares go through
 * the {@link Dream} system — PTSD lowers will and raises fear and
 * grief, which is exactly what Dream reads when it chooses a
 * nightmare, and this class counts those nights; the camp's ritual
 * response to a person hearing voices reaches for a shrine through
 * {@link FaithArt}; a panic that settles becomes a shared belief, and
 * the camp's largest faction takes it up the way FaithArt's shrines
 * give a faction "honour the dead".
 *
 * <p>Called once a day from {@link Sim#daytimeDaily} at 09:00 when
 * V18_G5_MIND_DEPTHS is true. All chance rolls flow through
 * {@code sim.mindDepthsRng}, never {@code sim.rng}. All text goes
 * through {@link Phrasing} variant pools + {@link Sim#log}, so the
 * uniqueness guard applies. Sleep coherence: every attributed line
 * is written only for someone awake (activity != SLEEP) at
 * generation time.
 */
public final class MindDepths {

    // ------------------------------------------------------------ kinds
    public static final String PTSD = "PTSD";
    public static final String POSTPARTUM = "POSTPARTUM";
    public static final String SCHIZOPHRENIA = "SCHIZOPHRENIA";
    public static final String BIPOLAR = "BIPOLAR";

    // ------------------------------------------------------------ tuning
    // A death a person cared about can leave a mark: close bonds
    // (affinity 10+) carry the higher chance, others the lower one.
    // A death is rolled once per person, in the days after it happens.
    // v1.8.3 balance lever (first lever, per the G5 worker): the
    // 10-seed founders audit came in at 4.50 (band 5-8) against 5.20
    // with G5 off — a broad-based -0.7 founders/seed, not one wipe —
    // so the onset chances are cut ~30% (close 0.10 -> 0.07, other
    // 0.03 -> 0.02). The child-loss chance (0.30) is untouched: a
    // parent losing a child should carry the highest chance.
    static final double PTSD_CLOSE_CHANCE = 0.07;
    static final double PTSD_OTHER_CHANCE = 0.02;
    static final double PTSD_CHILD_CHANCE = 0.30;
    /** Days after a death during which it can still leave its mark. */
    static final long PTSD_TRAUMA_WINDOW_DAYS = 7;
    /** A severe injury of one's own can also leave its mark. */
    static final double PTSD_INJURY_CHANCE = 0.08;
    static final double PTSD_INJURY_SEVERITY = 50;
    /** A new mother is assessed once, in the baby's first days. */
    static final double POSTPARTUM_CHANCE = 0.30;
    /** Schizophrenia and bipolar are rare: about one onset each in
     *  ~3 camp-years at these rates. */
    static final double SCHIZOPHRENIA_CHANCE = 0.00012;
    static final double BIPOLAR_CHANCE = 0.00015;
    /** A fear takes hold of the camp about once every two years. */
    static final double PANIC_CHANCE = 0.0015;
    /** A healing rite, when someone is ill and the camp has a shrine
     *  or a person of strong faith. */
    static final double FAITH_HEALING_CHANCE = 0.015;
    /** A rite helps a little more often than not — belief is real,
     *  and it is not magic. */
    static final double FAITH_HEALING_HELPED = 0.55;
    /** The first philosopher needs a settled camp and a month in. */
    static final int PHILOSOPHER_MIN_DAY = 30;
    static final int PHILOSOPHER_MIN_ALIVE = 6;
    static final double PHILOSOPHER_CHANCE = 0.01;
    static final double DEBATE_CHANCE = 0.04;
    /** A schism needs a real disagreement and a faction big enough
     *  to split without dissolving. */
    static final double SCHISM_CHANCE = 0.003;
    /** A schism needs time to become thinkable again after one. */
    static final long SCHISM_COOLDOWN_DAYS = 180;
    static final int SCHISM_MIN_MEMBERS = 5;
    /** Once the camp has counted three rites, someone may test one. */
    static final double SCIENCE_CHANCE = 0.25;

    // ------------------------------------------------------------ records

    /** One person's condition: onset, severity, phase, recovery. */
    public static final class Condition {
        public int personId;
        public String kind;
        public long onsetMinute;
        /** 0..100; PTSD/postpartum recover at 0, schizophrenia and
         *  bipolar are carried (severity waxes and wanes instead). */
        public double severity;
        /** Bipolar only: 0 = low weeks, 1 = high-energy weeks. */
        public int phase;
        /** Bipolar only: days left in the current phase. */
        public int phaseDaysLeft;
        public long lastSymptomMinute = -1;
        /** Last minute someone sat with this person (care). */
        public long lastCareMinute = -1;
        /** How the camp first answered schizophrenia: care, fear, or
         *  ritual. Only meaningful for SCHIZOPHRENIA. */
        public String response = "";
        public boolean recovered;
        public long recoveryMinute = -1;

        public Condition(int personId, String kind, long onsetMinute, double severity) {
            this.personId = personId;
            this.kind = kind;
            this.onsetMinute = onsetMinute;
            this.severity = severity;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("person", personId);
            m.put("kind", kind);
            m.put("onset", onsetMinute);
            m.put("severity", severity);
            m.put("phase", phase);
            m.put("phaseDays", phaseDaysLeft);
            m.put("lastSymptom", lastSymptomMinute);
            m.put("lastCare", lastCareMinute);
            m.put("response", response);
            m.put("recovered", recovered);
            m.put("recoveryMinute", recoveryMinute);
            return m;
        }

        public static Condition fromJson(Map<String, Object> m) {
            Condition c = new Condition(Json.integer(m, "person", -1),
                    Json.str(m, "kind", PTSD), Json.lng(m, "onset", 0),
                    Json.num(m, "severity", 0));
            c.phase = Json.integer(m, "phase", 0);
            c.phaseDaysLeft = Json.integer(m, "phaseDays", 0);
            c.lastSymptomMinute = Json.lng(m, "lastSymptom", -1);
            c.lastCareMinute = Json.lng(m, "lastCare", -1);
            c.response = Json.str(m, "response", "");
            c.recovered = Json.bool(m, "recovered", false);
            c.recoveryMinute = Json.lng(m, "recoveryMinute", -1);
            return c;
        }
    }

    /** A fear that spreads through the camp and then fades. */
    public static final class Panic {
        public String topic;
        public String place;
        public long startMinute;
        public long endMinute = -1;
        public int durationDays;
        public boolean active = true;
        public boolean riteHeld;
        /** The shared belief the panic leaves behind, if any. */
        public String belief = "";

        public Panic(String topic, String place, long startMinute, int durationDays) {
            this.topic = topic;
            this.place = place;
            this.startMinute = startMinute;
            this.durationDays = durationDays;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("topic", topic);
            m.put("place", place);
            m.put("start", startMinute);
            m.put("end", endMinute);
            m.put("durationDays", durationDays);
            m.put("active", active);
            m.put("riteHeld", riteHeld);
            m.put("belief", belief);
            return m;
        }

        public static Panic fromJson(Map<String, Object> m) {
            Panic p = new Panic(Json.str(m, "topic", ""), Json.str(m, "place", ""),
                    Json.lng(m, "start", 0), Json.integer(m, "durationDays", 4));
            p.endMinute = Json.lng(m, "end", -1);
            p.active = Json.bool(m, "active", false);
            p.riteHeld = Json.bool(m, "riteHeld", false);
            p.belief = Json.str(m, "belief", "");
            return p;
        }
    }

    /** One healing rite, and what came of it — the sim records both
     *  kinds of outcome. */
    public static final class FaithHealing {
        public int patientId;
        public int healerId;
        public long minute;
        public boolean helped;
        public String rite;

        public FaithHealing(int patientId, int healerId, long minute, boolean helped, String rite) {
            this.patientId = patientId;
            this.healerId = healerId;
            this.minute = minute;
            this.helped = helped;
            this.rite = rite;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("patient", patientId);
            m.put("healer", healerId);
            m.put("minute", minute);
            m.put("helped", helped);
            m.put("rite", rite);
            return m;
        }

        public static FaithHealing fromJson(Map<String, Object> m) {
            return new FaithHealing(Json.integer(m, "patient", -1),
                    Json.integer(m, "healer", -1), Json.lng(m, "minute", 0),
                    Json.bool(m, "helped", false), Json.str(m, "rite", ""));
        }
    }

    /** The first person to ask why, and the question they asked. */
    public static final class Philosopher {
        public int personId;
        public long minute;
        public String question;

        public Philosopher(int personId, long minute, String question) {
            this.personId = personId;
            this.minute = minute;
            this.question = question;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("person", personId);
            m.put("minute", minute);
            m.put("question", question);
            return m;
        }

        public static Philosopher fromJson(Map<String, Object> m) {
            return new Philosopher(Json.integer(m, "person", -1),
                    Json.lng(m, "minute", 0), Json.str(m, "question", ""));
        }
    }

    /** One debate: two people, one question. */
    public static final class Debate {
        public int aId;
        public int bId;
        public long minute;
        public String question;

        public Debate(int aId, int bId, long minute, String question) {
            this.aId = aId;
            this.bId = bId;
            this.minute = minute;
            this.question = question;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("a", aId);
            m.put("b", bId);
            m.put("minute", minute);
            m.put("question", question);
            return m;
        }

        public static Debate fromJson(Map<String, Object> m) {
            return new Debate(Json.integer(m, "a", -1), Json.integer(m, "b", -1),
                    Json.lng(m, "minute", 0), Json.str(m, "question", ""));
        }
    }

    /** One schism: a faction split over a belief. */
    public static final class Schism {
        public long minute;
        public int fromFactionId;
        public int toFactionId;
        public String belief;
        public final List<Integer> leavers = new ArrayList<>();

        public Schism(long minute, int fromFactionId, int toFactionId, String belief) {
            this.minute = minute;
            this.fromFactionId = fromFactionId;
            this.toFactionId = toFactionId;
            this.belief = belief;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("minute", minute);
            m.put("from", fromFactionId);
            m.put("to", toFactionId);
            m.put("belief", belief);
            List<Object> lv = new ArrayList<>();
            for (Integer id : leavers) lv.add(id);
            m.put("leavers", lv);
            return m;
        }

        public static Schism fromJson(Map<String, Object> m) {
            Schism s = new Schism(Json.lng(m, "minute", 0),
                    Json.integer(m, "from", -1), Json.integer(m, "to", -1),
                    Json.str(m, "belief", ""));
            for (Object o : Json.list(m, "leavers")) {
                if (o instanceof Number) s.leavers.add(((Number) o).intValue());
            }
            return s;
        }
    }

    // ------------------------------------------------------------ state

    /** Every condition ever, recovered ones included (the record). */
    public final List<Condition> conditions = new ArrayList<>();
    /** Every panic, active or faded. */
    public final List<Panic> panicsList = new ArrayList<>();
    /** Every healing rite, helped or not. */
    public final List<FaithHealing> healings = new ArrayList<>();
    /** The first philosopher, if one has asked yet. */
    public Philosopher philosopher;
    /** Debates held, oldest first. */
    public final List<Debate> debatesList = new ArrayList<>();
    /** Schisms, oldest first. */
    public final List<Schism> schismsList = new ArrayList<>();
    /** Deaths already assessed for trauma (one roll per person). */
    public final List<Integer> traumaSeenDeathIds = new ArrayList<>();
    /** Mothers already assessed for postpartum (one roll each). */
    public final List<Integer> postpartumAssessedMothers = new ArrayList<>();
    /** Sim minute of the last schism (cooldown between schisms). */
    public long lastSchismMinute = -1;
    /** Sim minute of the last death the camp has lived through. */
    public long lastDeathMinute = -1;
    /** Sim minute up to which DREAM entries were scanned for PTSD
     *  nightmares (Dream-system hook, read-only). */
    public long lastNightmareScanMinute = -1;
    /** What the first test found, once someone has tested a claim. */
    public String scienceFindings = "";

    // ------------------------------------------------------------ counters (diagnostic, persisted)
    public int ptsdOnsets;
    public int postpartumOnsets;
    public int schizophreniaOnsets;
    public int bipolarOnsets;
    public int panics;
    public int faithHealings;
    public int philosophers;
    public int debates;
    public int schisms;
    /** Days a PTSD symptom showed. */
    public int ptsdSymptomDays;
    /** Days a postpartum symptom showed. */
    public int postpartumSymptomDays;
    /** Days a schizophrenia symptom showed. */
    public int schizophreniaSymptomDays;
    /** Bipolar days spent in a high-energy phase / a low phase. */
    public int bipolarHighDays;
    public int bipolarLowDays;
    /** Bipolar phase changes. */
    public int bipolarPhaseChanges;
    /** Conditions that recovered with care and time. */
    public int recoveries;
    /** Times someone sat with a person who was struggling. */
    public int careSessions;
    /** Times another adult stepped in to help a struggling mother
     *  with the baby. */
    public int postpartumStepIns;
    /** Nights a person carrying trauma dreamt badly (Dream-system
     *  hook: counted from DREAM entries while will is low or grief
     *  is high — the states in which Dream writes nightmares). */
    public int ptsdNightmares;
    /** Times the camp avoided a place during a panic. */
    public int panicAvoidances;
    /** Claims someone tested and counted, and what they found. */
    public int scienceTests;

    // ------------------------------------------------------------ queries

    /** The person's active (unrecovered) condition of this kind, or null. */
    public Condition conditionOf(int personId, String kind) {
        for (Condition c : conditions) {
            if (c.personId == personId && kind.equals(c.kind) && !c.recovered) return c;
        }
        return null;
    }

    /** True when the person carries this condition now. */
    public boolean hasCondition(int personId, String kind) {
        return conditionOf(personId, kind) != null;
    }

    /** The person's active condition of any kind, or null. */
    public Condition anyCondition(int personId) {
        for (Condition c : conditions) {
            if (c.personId == personId && !c.recovered) return c;
        }
        return null;
    }

    /** The panic currently holding the camp, or null. */
    public Panic activePanic() {
        for (Panic p : panicsList) if (p.active) return p;
        return null;
    }

    /** True when the camp holds a shrine anywhere (FaithArt hook). */
    public boolean hasShrine(Sim sim) {
        for (Structure s : sim.island.structures) {
            if (s.type == Types.StructureType.SHRINE) return true;
        }
        return false;
    }

    // ------------------------------------------------------------ daily tick

    /** Once a day at 09:00 (daytime content). */
    public void tickDaily(Sim sim) {
        long now = sim.elapsedMinutes;
        noteTrauma(sim, now);
        noteBirths(sim, now);
        for (Person p : new ArrayList<>(sim.people)) {
            if (!p.alive || p.ageYears == 0) continue;
            maybeOnset(sim, p);
            Condition c = anyCondition(p.id);
            if (c != null) dailyCondition(sim, p, c);
        }
        countPtsdNightmares(sim, now);
        maybePanic(sim, now);
        maybeFaithHealing(sim, now);
        maybePhilosopher(sim, now);
        maybeDebate(sim, now);
        maybeSchism(sim, now);
        maybeScience(sim, now);
    }

    /** Hourly: nothing the mind needs every hour — the daily pass
     *  carries it. Kept for the coordinator's wiring. */
    public void tickHourly(Sim sim) {
    }

    // ------------------------------------------------------------ trauma

    /**
     * A death, or a severe injury of one's own, can leave its mark.
     * Each death is assessed once per living adult, in the week after
     * it happens; a parent who loses a child carries the highest
     * chance. The mark is PTSD: intrusive memories, startle,
     * avoidance, bad nights — and slow recovery with care.
     */
    private void noteTrauma(Sim sim, long now) {
        for (Person dead : sim.people) {
            if (dead.alive || dead.departed || dead.deathMinute < 0) continue;
            if (dead.deathMinute > lastDeathMinute) lastDeathMinute = dead.deathMinute;
            if (traumaSeenDeathIds.contains(dead.id)) continue;
            if (now - dead.deathMinute > PTSD_TRAUMA_WINDOW_DAYS * Sim.DAY_MINUTES) {
                traumaSeenDeathIds.add(dead.id);
                continue;
            }
            traumaSeenDeathIds.add(dead.id);
            for (Person p : new ArrayList<>(sim.people)) {
                if (!p.alive || p.ageYears == 0 || p.id == dead.id) continue;
                if (hasCondition(p.id, PTSD)) continue;
                boolean lostChild = dead.motherId == p.id || p.babyId == dead.id;
                double chance = lostChild ? PTSD_CHILD_CHANCE
                        : p.affinityTo(dead.id) >= 10 ? PTSD_CLOSE_CHANCE : PTSD_OTHER_CHANCE;
                if (sim.mindDepthsRng.chance(chance)) {
                    inducePtsd(sim, p, dead.firstName + " died");
                }
            }
        }
        // A severe injury of one's own, in the days after it happens.
        for (Person p : new ArrayList<>(sim.people)) {
            if (!p.alive || p.ageYears == 0 || hasCondition(p.id, PTSD)) continue;
            for (BodyCondition bc : p.body.conditions) {
                if (bc.severity >= PTSD_INJURY_SEVERITY
                        && now - bc.onsetMinute <= 3 * Sim.DAY_MINUTES
                        && (bc.type == Types.ConditionType.FRACTURE
                        || bc.type == Types.ConditionType.BURN
                        || bc.type == Types.ConditionType.INFECTION
                        || bc.type == Types.ConditionType.BITE)) {
                    if (sim.mindDepthsRng.chance(PTSD_INJURY_CHANCE)) {
                        inducePtsd(sim, p, "the injury");
                    }
                    break;
                }
            }
        }
    }

    /** Staged entry (also used by the probe): PTSD takes hold. */
    public Condition inducePtsd(Sim sim, Person p, String cause) {
        if (p == null || hasCondition(p.id, PTSD)) return conditionOf(p.id, PTSD);
        Condition c = new Condition(p.id, PTSD, sim.elapsedMinutes,
                sim.mindDepthsRng.range(45, 65));
        conditions.add(c);
        ptsdOnsets++;
        p.mind.fear = Mind.clamp(p.mind.fear + 5);
        p.mind.grief = Mind.clamp(p.mind.grief + 5);
        p.mind.rememberEvent("What happened after " + cause + " has stayed with me. "
                + "It comes back when I am not expecting it.",
                Memory.FEAR, 60, sim.elapsedMinutes);
        if (awake(p)) {
            sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, p.id, Phrasing.pickLogOrNull(sim, sim.mindDepthsRng,
                    p.firstName + " has not been the same since " + cause + ". "
                            + Phrasing.subjCap(p) + " startles easily now, and goes quiet without warning.",
                    p.firstName + " keeps reliving what happened after " + cause + ". "
                            + Phrasing.subjCap(p) + " is trying to carry it, and some days it is heavier than others.",
                    "Since " + cause + ", " + p.firstName + " flinches at sudden sounds and needs a moment before answering.",
                    p.firstName + " is carrying what happened after " + cause + ". "
                            + Phrasing.subjCap(p) + " sleeps badly and wakes tired, and says little about it.",
                    "What happened after " + cause + " left its mark on " + p.firstName + ". "
                            + Phrasing.subjCap(p) + " avoids the place where it happened, when " + Phrasing.subj(p) + " can.",
                    p.firstName + " goes still sometimes, mid-task, as if " + Phrasing.subj(p) + " were somewhere else for a moment. "
                            + "Then " + Phrasing.subj(p) + " comes back, and carries on."));
        }
        return c;
    }

    // ------------------------------------------------------------ postpartum

    /**
     * A new mother is assessed once, in the baby's first days. When
     * it takes hold, the mother struggles — low mood, withdrawal,
     * difficulty bonding — and the baby's care is shared: other
     * adults step in, the way the camp already feeds a motherless
     * baby from its stores.
     */
    private void noteBirths(Sim sim, long now) {
        for (Person mother : new ArrayList<>(sim.people)) {
            if (!mother.alive || mother.ageYears == 0 || mother.babyId < 0) continue;
            if (postpartumAssessedMothers.contains(mother.id)) continue;
            Person baby = sim.getPerson(mother.babyId);
            if (baby == null || !baby.alive || baby.ageDays > 2) continue;
            postpartumAssessedMothers.add(mother.id);
            if (hasCondition(mother.id, POSTPARTUM)) continue;
            if (sim.mindDepthsRng.chance(POSTPARTUM_CHANCE)) {
                inducePostpartum(sim, mother);
            }
        }
    }

    /** Staged entry (also used by the probe): postpartum depression takes hold. */
    public Condition inducePostpartum(Sim sim, Person mother) {
        if (mother == null || hasCondition(mother.id, POSTPARTUM)) return conditionOf(mother.id, POSTPARTUM);
        Condition c = new Condition(mother.id, POSTPARTUM, sim.elapsedMinutes,
                sim.mindDepthsRng.range(30, 45));
        conditions.add(c);
        postpartumOnsets++;
        mother.mind.mood = Mind.clamp(mother.mind.mood - 5);
        mother.mind.rememberEvent("After the baby came, the days went grey. "
                + "I love my baby and I am struggling, and both of those things are true.",
                Memory.GENERAL, 60, sim.elapsedMinutes);
        if (awake(mother)) {
            sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, mother.id, Phrasing.pickLogOrNull(sim, sim.mindDepthsRng,
                    mother.firstName + " is struggling since the baby came. "
                            + Phrasing.subjCap(mother) + " is quieter than usual, and the days feel long to " + Phrasing.obj(mother) + ".",
                    "Since the birth, " + mother.firstName + " has found it hard to feel the joy "
                            + Phrasing.subj(mother) + " expected to feel. " + Phrasing.subjCap(mother) + " is doing " + Phrasing.poss(mother) + " best.",
                    mother.firstName + " loves the baby and is having a hard time all the same. "
                            + Phrasing.subjCap(mother) + " sits a little apart, and needs more rest than " + Phrasing.subj(mother) + " gets.",
                    mother.firstName + " is finding the first days with the baby harder than anyone expected. "
                            + Phrasing.subjCap(mother) + " is tired in a way sleep does not fix.",
                    "The baby is doing well, and " + mother.firstName + " is struggling. "
                            + Phrasing.subjCap(mother) + " holds the baby close and still feels far away sometimes.",
                    mother.firstName + " has gone quiet since the birth. "
                            + Phrasing.subjCap(mother) + " cares for the baby carefully, and finds the rest of the day hard to face."));
        }
        return c;
    }

    // ------------------------------------------------------------ rare onsets

    /** Rare onsets: schizophrenia and bipolar, per adult per day. */
    private void maybeOnset(Sim sim, Person p) {
        if (!hasCondition(p.id, SCHIZOPHRENIA)
                && sim.mindDepthsRng.chance(SCHIZOPHRENIA_CHANCE)) {
            induceSchizophrenia(sim, p);
        }
        if (!hasCondition(p.id, BIPOLAR)
                && sim.mindDepthsRng.chance(BIPOLAR_CHANCE)) {
            induceBipolar(sim, p);
        }
    }

    /**
     * Staged entry (also used by the probe): schizophrenia takes hold.
     * Rare. The person hears voices no one else hears, or holds
     * beliefs others do not share. The camp answers with fear, care,
     * or ritual — and the person stays a full person, skills and
     * relationships intact: this system never touches either.
     */
    public Condition induceSchizophrenia(Sim sim, Person p) {
        if (p == null || hasCondition(p.id, SCHIZOPHRENIA)) return conditionOf(p.id, SCHIZOPHRENIA);
        Condition c = new Condition(p.id, SCHIZOPHRENIA, sim.elapsedMinutes,
                sim.mindDepthsRng.range(30, 45));
        conditions.add(c);
        schizophreniaOnsets++;
        String[] responses = {"care", "fear", "ritual"};
        c.response = responses[sim.mindDepthsRng.nextInt(responses.length)];
        p.mind.rememberEvent("Sometimes I hear things no one else hears. "
                + "I am still me. I just have to sort out which voices are real.",
                Memory.GENERAL, 55, sim.elapsedMinutes);
        if (awake(p)) {
            sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, p.id, Phrasing.pickLogOrNull(sim, sim.mindDepthsRng,
                    p.firstName + " hears voices sometimes that no one else can hear. "
                            + Phrasing.subjCap(p) + " listens, sorts through them, and carries on with the day.",
                    p.firstName + " has started saying things the others do not understand — calmly, and certain. "
                            + "The camp is still learning how to listen.",
                    "Sometimes " + p.firstName + " answers a voice no one else heard. "
                            + Phrasing.subjCap(p) + " is steady about it, and still the same person " + Phrasing.subj(p) + " was.",
                    p.firstName + " holds beliefs the others do not share, and holds them quietly. "
                            + "Nobody has found a way to argue " + Phrasing.obj(p) + " out of them, and nobody has stopped caring for " + Phrasing.obj(p) + ".",
                    p.firstName + " spends some mornings talking to someone who is not there. "
                            + "By the afternoon " + Phrasing.subj(p) + " is back at work, as capable as ever.",
                    p.firstName + " sees meanings in things the others miss. Some of them are kind, some of them frighten "
                            + Phrasing.obj(p) + ". " + Phrasing.subjCap(p) + " tells someone when it gets frightening."));
        }
        respondToVoices(sim, p, c);
        return c;
    }

    /** The camp's first answer to a person hearing voices. */
    private void respondToVoices(Sim sim, Person p, Condition c) {
        Person other = randomAwakeAdultOther(sim, p);
        if (other == null) return;
        if ("care".equals(c.response)) {
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, other.id, Phrasing.pick(sim, sim.mindDepthsRng,
                    other.firstName + " sat with " + p.firstName + " for a while, and listened without arguing. "
                            + "That seemed to help more than advice.",
                    other.firstName + " has taken to checking in on " + p.firstName + " in the mornings, quietly, without making a fuss of it.",
                    other.firstName + " told " + p.firstName + " that the voices do not change anything between them. "
                            + p.firstName + " believed " + Phrasing.obj(other) + "."));
            p.mind.willToLive = Mind.clamp(p.mind.willToLive + 1);
        } else if ("fear".equals(c.response)) {
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, other.id, Phrasing.pick(sim, sim.mindDepthsRng,
                    other.firstName + " is frightened of what " + p.firstName + " hears, and keeps a little distance. "
                            + "It is fear, not cruelty — and it hurts " + p.firstName + " all the same.",
                    "Some of the camp keeps their distance from " + p.firstName + " now. "
                            + "Not everyone. But enough that " + p.firstName + " has noticed.",
                    other.firstName + " does not know what to say to " + p.firstName + " any more, and so says less. "
                            + "The silence is its own kind of distance."));
            p.mind.willToLive = Mind.clamp(p.mind.willToLive - 1);
        } else {
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, other.id, Phrasing.pick(sim, sim.mindDepthsRng,
                    other.firstName + " led a small rite for " + p.firstName + " at the fire, to quiet the voices. "
                            + p.firstName + " sat through it calmly.",
                    "The camp held a quiet rite for " + p.firstName + ", asking the island to leave " + Phrasing.obj(p) + " in peace. "
                            + "Whether it helped is hard to say.",
                    other.firstName + " set a stone aside for " + p.firstName + " at the shrine, and said a few words over it. "
                            + p.firstName + " kept the stone."));
            p.mind.hope = Mind.clamp(p.mind.hope + 1);
        }
    }

    /**
     * Staged entry (also used by the probe): bipolar takes hold.
     * Mood cycles — high-energy weeks and low weeks — tracked as a
     * condition with phases, never as a judgement on the person.
     */
    public Condition induceBipolar(Sim sim, Person p) {
        if (p == null || hasCondition(p.id, BIPOLAR)) return conditionOf(p.id, BIPOLAR);
        Condition c = new Condition(p.id, BIPOLAR, sim.elapsedMinutes, 40);
        c.phase = sim.mindDepthsRng.chance(0.5) ? 1 : 0;
        c.phaseDaysLeft = sim.mindDepthsRng.nextInt(7, 21);
        conditions.add(c);
        bipolarOnsets++;
        p.mind.rememberEvent("My moods have started to run in seasons. "
                + "Some weeks I can do anything; some weeks getting up is the whole day's work. "
                + "Both weeks are mine.",
                Memory.GENERAL, 55, sim.elapsedMinutes);
        if (awake(p)) {
            sim.log(sim.elapsedMinutes, EventLog.MIND, p.id, c.phase == 1
                    ? Phrasing.pick(sim, sim.mindDepthsRng,
                    p.firstName + " is in a bright, fast week — full of plans, talking more, sleeping less. "
                            + "The camp is keeping an eye out, kindly.",
                    p.firstName + " has more energy than " + Phrasing.subj(p) + " knows what to do with this week. "
                            + "Everything feels possible, and a little too fast.",
                    p.firstName + " is buzzing this week: up before everyone, full of ideas, already halfway through the next task.")
                    : Phrasing.pick(sim, sim.mindDepthsRng,
                    p.firstName + " is in a low week — quiet, slow to start, keeping to " + Phrasing.refl(p) + ". "
                            + "Nobody is pushing " + Phrasing.obj(p) + ".",
                    p.firstName + " has gone quiet this week. The energy is gone for now, and the camp is giving " + Phrasing.obj(p) + " room.",
                    p.firstName + " is moving slowly this week, and saying little. " + Phrasing.subjCap(p) + " is still here, and still counted."));
        }
        return c;
    }

    // ------------------------------------------------------------ daily life with a condition

    /** One day of living with a condition: symptoms, effects, recovery. */
    private void dailyCondition(Sim sim, Person p, Condition c) {
        long now = sim.elapsedMinutes;
        boolean caredFor = (now - p.mind.lastComfortedMinute <= 3 * Sim.DAY_MINUTES)
                || (now - c.lastCareMinute <= 3 * Sim.DAY_MINUTES);
        boolean safeTime = lastDeathMinute < 0 || now - lastDeathMinute > 30 * Sim.DAY_MINUTES;
        switch (c.kind) {
            case PTSD: {
                if (c.severity > 25 && awake(p) && sim.mindDepthsRng.chance(0.25)) {
                    ptsdSymptomDays++;
                    c.lastSymptomMinute = now;
                    p.mind.mood = Mind.clamp(p.mind.mood - 1);
                    p.mind.stress = Mind.clamp(p.mind.stress + 1);
                    p.mind.fear = Mind.clamp(p.mind.fear + 0.5);
                    sim.logIfPresent(now, EventLog.MIND, p.id, Phrasing.pickLogOrNull(sim, sim.mindDepthsRng,
                            p.firstName + " stopped mid-task today, suddenly back in the worst of it. "
                                    + Phrasing.subjCap(p) + " breathed through it and carried on.",
                            "A sound — a branch cracking, nothing more — sent " + p.firstName + " bolt upright, heart hammering. "
                                    + "It took a minute to come back.",
                            p.firstName + " could not go back to the place where it happened today. "
                                    + Phrasing.subjCap(p) + " worked somewhere else, and nobody asked why.",
                            p.firstName + " woke tired again. The night had brought it all back, and the day started heavy.",
                            p.firstName + " flinched at a raised voice and then laughed it off, embarrassed. Nobody laughed back unkindly.",
                            p.firstName + " sat by the fire a long time after dinner, staring at nothing, turning it over again.",
                            p.firstName + " dreamed badly and said so, plainly, in the morning. The others listened, and did not try to fix it.",
                            p.firstName + " keeps checking the tree line, as if something might come out of it. "
                                    + "It is a habit now, not a fear anyone can argue away."));
                }
                c.severity -= 0.4 + (caredFor ? 1.0 : 0) + (safeTime ? 0.3 : 0);
                if (c.severity <= 0) recover(sim, p, c, "the worst of it has loosened its hold");
                break;
            }
            case POSTPARTUM: {
                p.mind.mood = Mind.clamp(p.mind.mood - 0.3);
                if (awake(p) && sim.mindDepthsRng.chance(0.20)) {
                    postpartumSymptomDays++;
                    c.lastSymptomMinute = now;
                    sim.logIfPresent(now, EventLog.MIND, p.id, Phrasing.pickLogOrNull(sim, sim.mindDepthsRng,
                            p.firstName + " held the baby and felt far away from " + Phrasing.obj(p) + " at the same time. "
                                    + "It frightened " + Phrasing.obj(p) + " more than " + Phrasing.subj(p) + " would say.",
                            p.firstName + " is finding it hard to bond with the baby the way " + Phrasing.subj(p) + " hoped to. "
                                    + "The love is there; the feeling is slow to follow.",
                            p.firstName + " cried quietly today, for no one reason and every reason. The baby slept through it.",
                            p.firstName + " handed the baby to someone else and went to sit alone for a while. "
                                    + "It was not rejection — it was exhaustion, and needing a minute.",
                            p.firstName + " keeps wondering if " + Phrasing.subj(p) + " is doing it wrong. "
                                    + "Nobody here thinks so, and they keep saying so.",
                            p.firstName + " is withdrawing a little, day by day. The baby is fed and held — mostly by other hands now — and "
                                    + Phrasing.subj(p) + " watches, grateful and guilty at once."));
                }
                if (awake(p) && sim.mindDepthsRng.chance(0.30)) {
                    Person helper = randomAwakeAdultOther(sim, p);
                    if (helper != null) {
                        postpartumStepIns++;
                        p.mind.willToLive = Mind.clamp(p.mind.willToLive + 0.5);
                        p.mind.mood = Mind.clamp(p.mind.mood + 0.5);
                        sim.log(now, EventLog.SOCIAL, helper.id, Phrasing.pick(sim, sim.mindDepthsRng,
                                helper.firstName + " took the baby for a while so " + p.firstName + " could rest. "
                                        + "The baby did not mind at all.",
                                helper.firstName + " is looking after the baby this morning, giving " + p.firstName + " time to breathe.",
                                helper.firstName + " held the baby while " + p.firstName + " slept — properly slept, for the first time in days.",
                                helper.firstName + " has quietly taken over the night feeds so " + p.firstName + " can recover. Nobody made a speech about it."));
                    }
                }
                c.severity -= 0.8 + (caredFor ? 1.0 : 0);
                if (c.severity <= 0) recover(sim, p, c, "the grey days are lifting");
                break;
            }
            case SCHIZOPHRENIA: {
                // Carried, not cured: severity waxes and wanes.
                c.severity = Body.clamp(c.severity + sim.mindDepthsRng.range(-1.5, 1.5), 15, 65);
                if (c.severity > 30 && awake(p) && sim.mindDepthsRng.chance(0.12)) {
                    schizophreniaSymptomDays++;
                    c.lastSymptomMinute = now;
                    p.mind.stress = Mind.clamp(p.mind.stress + 0.5);
                    sim.logIfPresent(now, EventLog.MIND, p.id, Phrasing.pickLogOrNull(sim, sim.mindDepthsRng,
                            p.firstName + " heard the voices again today. " + Phrasing.subjCap(p) + " waited them out, and got back to work.",
                            "The voices were loud this morning, and " + p.firstName + " asked someone to sit nearby until the voices quieted.",
                            p.firstName + " is sure the island is trying to tell " + Phrasing.obj(p) + " something. "
                                    + "The others listen, and do not pretend to hear it too.",
                            p.firstName + " talked to the empty air for a while, then apologised — though nobody had asked " + Phrasing.obj(p) + " to.",
                            p.firstName + " is having a hard day with the voices. " + Phrasing.subjCap(p) + " is still here, still working, still " + Phrasing.refl(p) + ".",
                            "Today " + p.firstName + " could not tell which voice was real and which was not, and said so. "
                                    + "Someone stayed close, just in case.",
                            p.firstName + " believes something the camp does not believe. " + Phrasing.subjCap(p) + " holds it gently, and it does not stop "
                                    + Phrasing.obj(p) + " being good company.",
                            p.firstName + " spent the morning sorting the real from the unreal, out loud, patiently. It is tiring work, and " + Phrasing.subj(p) + " does it well."));
                }
                break;
            }
            case BIPOLAR: {
                if (c.phase == 1) {
                    bipolarHighDays++;
                    p.mind.mood = Mind.clamp(p.mind.mood + 0.5);
                    p.mind.stress = Mind.clamp(p.mind.stress + 0.5);
                    p.mind.willToLive = Mind.clamp(p.mind.willToLive + 0.15);
                    if (awake(p) && sim.mindDepthsRng.chance(0.15)) {
                        c.lastSymptomMinute = now;
                        sim.logIfPresent(now, EventLog.MIND, p.id, Phrasing.pickLogOrNull(sim, sim.mindDepthsRng,
                                p.firstName + " is full of plans today — three at once, all of them started. "
                                        + "The others are helping " + Phrasing.obj(p) + " finish one before starting the next.",
                                p.firstName + " talked late into the evening, fast and bright, about everything the camp could build.",
                                p.firstName + " is moving fast this week and sleeping little. Someone made sure " + Phrasing.subj(p) + " ate.",
                                p.firstName + " has taken on more than anyone can do in a day, cheerfully. The camp is quietly sharing the load.",
                                p.firstName + " is buzzing with energy and ideas, and also a little reckless with them. "
                                        + "A friend is walking beside " + Phrasing.obj(p) + ", not behind."));
                    }
                } else {
                    bipolarLowDays++;
                    p.mind.mood = Mind.clamp(p.mind.mood - 0.5);
                    p.mind.willToLive = Mind.clamp(p.mind.willToLive - 0.15);
                    if (awake(p) && sim.mindDepthsRng.chance(0.12)) {
                        c.lastSymptomMinute = now;
                        sim.logIfPresent(now, EventLog.MIND, p.id, Phrasing.pickLogOrNull(sim, sim.mindDepthsRng,
                                p.firstName + " is low this week, and moving slowly. The camp has given " + Phrasing.obj(p) + " the lighter work, without a fuss.",
                                p.firstName + " barely spoke today. It is the low weeks that do that, and the camp knows it will pass.",
                                p.firstName + " stayed by the fire most of the day, not sad exactly — just flat, and tired in the bones.",
                                p.firstName + " could not find the energy for much today. Someone sat with " + Phrasing.obj(p) + " anyway, and that was enough."));
                    }
                }
                if (--c.phaseDaysLeft <= 0) {
                    c.phase = 1 - c.phase;
                    c.phaseDaysLeft = sim.mindDepthsRng.nextInt(7, 21);
                    bipolarPhaseChanges++;
                    // v2.0: not on a day that already said how they are ("full of plans" and "slowing down" in one minute).
                    if (awake(p) && c.lastSymptomMinute != now) {
                        sim.logIfPresent(now, EventLog.MIND, p.id, c.phase == 1
                                ? Phrasing.pickLogOrNull(sim, sim.mindDepthsRng,
                                p.firstName + " has turned bright again — the fast weeks are back, and so is the energy.",
                                p.firstName + " woke up with the energy back, all at once, like a tide coming in.")
                                : Phrasing.pickLogOrNull(sim, sim.mindDepthsRng,
                                p.firstName + " has gone quiet again — the low weeks are back, and the camp is making room for them.",
                                p.firstName + " is slowing down again. The low weeks come and go, and this one will pass too."));
                    }
                }
                break;
            }
            default:
                break;
        }
    }

    /** A plain name for the faction a schism leaves behind. */
    private static String schismFactionName(Faction.Belief split) {
        switch (split) {
            case CAUTION: return "The Cautious";
            case BOLDNESS: return "The Bold";
            case SHARING: return "The Sharers";
            case SELF_RELIANCE: return "The Self-Reliant";
            case CARE_FOR_WEAK: return "The Caring";
            case LOYALTY: return "The Loyal";
            case WORK_FIRST: return "The Workers";
            default: return "The Apart";
        }
    }

    /** Recovery: PTSD and postpartum, with care and time. */
    private void recover(Sim sim, Person p, Condition c, String how) {
        c.recovered = true;
        c.recoveryMinute = sim.elapsedMinutes;
        c.severity = 0;
        recoveries++;
        p.mind.willToLive = Mind.clamp(p.mind.willToLive + 2);
        p.mind.hope = Mind.clamp(p.mind.hope + 2);
        p.mind.rememberEvent("It took time, and people sitting with me, but " + how + ". "
                + "I am not the same as before, and I am all right.",
                Memory.GENERAL, 60, sim.elapsedMinutes);
        if (awake(p)) {
            sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, p.id, Phrasing.pickLogOrNull(sim, sim.mindDepthsRng,
                    p.firstName + " is doing better now. " + how.substring(0, 1).toUpperCase() + how.substring(1)
                            + ", and the days are easier than they were.",
                    "Something has eased in " + p.firstName + ". " + Phrasing.subjCap(p) + " is sleeping better, and laughing more.",
                    p.firstName + " has come through the worst of it — slowly, and with help, and for good, as far as anyone can tell."));
        }
    }

    /**
     * Someone sits with a person who is struggling. The staged entry
     * (also used by the probe): real care, a real small lift, and a
     * real step toward recovery.
     */
    public void careFor(Sim sim, Person p) {
        if (p == null || !p.alive) return;
        Condition c = anyCondition(p.id);
        Person companion = randomAwakeAdultOther(sim, p);
        careSessions++;
        p.mind.lastComfortedMinute = sim.elapsedMinutes;
        if (c != null) c.lastCareMinute = sim.elapsedMinutes;
        if (c != null && (PTSD.equals(c.kind) || POSTPARTUM.equals(c.kind))) {
            c.severity = Math.max(0, c.severity - 6);
            if (c.severity <= 0) {
                recover(sim, p, c, "the worst of it has loosened its hold");
                return;
            }
        }
        p.mind.willToLive = Mind.clamp(p.mind.willToLive + 1);
        p.mind.mood = Mind.clamp(p.mind.mood + 1);
        if (awake(p) && companion != null) {
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, companion.id, Phrasing.pick(sim, sim.mindDepthsRng,
                    companion.firstName + " sat with " + p.firstName + " for a while today. No advice, no fuss — just company.",
                    companion.firstName + " spent the afternoon beside " + p.firstName + ", quiet, so " + p.firstName + " would not have to be alone with it.",
                    companion.firstName + " sat with " + p.firstName + " until " + p.firstName + " felt steadier. It took a while, and it was worth it.",
                    companion.firstName + " checked in on " + p.firstName + " and stayed. Sometimes that is the whole of the help there is.",
                    companion.firstName + " sat with " + p.firstName + " by the fire and listened. " + p.firstName + " talked, and then did not need to any more."));
        }
    }

    // ------------------------------------------------------------ nightmares (Dream hook)

    /**
     * Dream-system hook (read-only): count the nights a person
     * carrying trauma dreamt badly. Dream writes a nightmare when
     * will is low or grief is high after a death; this scans the
     * DREAM entries since the last scan and counts the ones that
     * belong to a PTSD person in one of those states. The Dream
     * class itself is never edited.
     */
    private void countPtsdNightmares(Sim sim, long now) {
        long from = lastNightmareScanMinute;
        lastNightmareScanMinute = now;
        if (from < 0) return;
        for (EventLog.Entry e : sim.log.entries()) {
            if (e.minute <= from || e.minute > now) continue;
            if (!EventLog.DREAM.equals(e.category) || e.personId < 0) continue;
            Condition c = conditionOf(e.personId, PTSD);
            if (c == null) continue;
            Person p = sim.getPerson(e.personId);
            if (p == null) continue;
            if (p.mind.willToLive < 35 || p.mind.grief > 30) ptsdNightmares++;
        }
    }

    // ------------------------------------------------------------ panic

    /**
     * Mass hysteria and moral panics: a fear spreads through the camp
     * — a sound in the jungle, a shape in the water, a sickness, the
     * volcano stirring. People avoid a place; fear rises a little;
     * then a rite calms it, the fear fades, and the rumour settles
     * into a shared belief the camp keeps telling.
     */
    private void maybePanic(Sim sim, long now) {
        Panic active = activePanic();
        if (active == null) {
            if (sim.aliveCount() >= 3 && sim.mindDepthsRng.chance(PANIC_CHANCE)) {
                startPanic(sim);
            }
            return;
        }
        for (Person p : sim.people) {
            if (p.alive && p.ageYears > 0) p.mind.fear = Mind.clamp(p.mind.fear + 0.5);
        }
        if (awakeAny(sim) && sim.mindDepthsRng.chance(0.30)) {
            Person avoider = randomAwakeAdult(sim);
            if (avoider != null) {
                panicAvoidances++;
                sim.log(now, EventLog.SOCIAL, avoider.id, Phrasing.pick(sim, sim.mindDepthsRng,
                        avoider.firstName + " will not go near the " + placeName(active.place) + " today. Not since " + active.topic + ".",
                        avoider.firstName + " took the long way round to avoid the " + placeName(active.place) + ". Nobody teased " + Phrasing.obj(avoider) + " for it.",
                        "Nobody is going to the " + placeName(active.place) + " today. " + avoider.firstName + " said so first, and the rest agreed without a word.",
                        avoider.firstName + " keeps glancing toward the " + placeName(active.place) + " and then looking away. The fear is catching."));
            }
        }
        long days = (now - active.startMinute) / Sim.DAY_MINUTES;
        if (days >= active.durationDays) fadePanic(sim, now, active);
    }

    /** Staged entry (also used by the probe): a fear takes hold. */
    public Panic startPanic(Sim sim) {
        String[] topics = {
                "a sound in the jungle no one could name",
                "a shape moving in the water at dusk",
                "a sickness that came on fast",
                "the ground trembling underfoot",
                "a bird that cried all night without stopping",
                "lights seen out at sea that answered no signal",
        };
        String topic = topics[sim.mindDepthsRng.nextInt(topics.length)];
        Types.Place[] places = Types.Place.values();
        Types.Place place = places[sim.mindDepthsRng.nextInt(places.length)];
        return startPanic(sim, topic, place);
    }

    /** Staged entry with a chosen fear and place. */
    public Panic startPanic(Sim sim, String topic, Types.Place place) {
        if (activePanic() != null) return activePanic();
        Panic p = new Panic(topic, place == null ? "" : place.name(),
                sim.elapsedMinutes, sim.mindDepthsRng.nextInt(3, 6));
        panicsList.add(p);
        panics++;
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, -1, Phrasing.pick(sim, sim.mindDepthsRng,
                "A fear is spreading through the camp: " + topic + ". Nobody can say quite what it is, and that is the worst of it.",
                "The camp is frightened — " + topic + " — and the fear is passing from person to person faster than any news ever has.",
                "It started with one person, and now everyone is watching for it: " + topic + ". The camp is holding its breath."));
        // The fear's first visible act: someone avoids the place.
        Person avoider = randomAwakeAdult(sim);
        if (avoider != null) {
            panicAvoidances++;
            sim.log(sim.elapsedMinutes, EventLog.SOCIAL, avoider.id, Phrasing.pick(sim, sim.mindDepthsRng,
                    avoider.firstName + " will not go near the " + placeName(p.place) + " today. Not since " + topic + ".",
                    avoider.firstName + " took the long way round to avoid the " + placeName(p.place) + ". Nobody teased " + Phrasing.obj(avoider) + " for it.",
                    "Nobody is going to the " + placeName(p.place) + " today. " + avoider.firstName + " said so first, and the rest agreed without a word."));
        }
        return p;
    }

    /** The panic fades: a rite calms it, and the rumour becomes a
     *  shared belief the camp keeps (Myth/Lexicon hook — the largest
     *  faction takes it up as a saying, the way FaithArt's shrines
     *  give a faction "honour the dead"). */
    private void fadePanic(Sim sim, long now, Panic active) {
        active.active = false;
        active.endMinute = now;
        active.riteHeld = true;
        Person leader = randomAwakeAdult(sim);
        String belief = "beware the " + placeName(active.place);
        active.belief = belief;
        Faction largest = null;
        for (Faction f : sim.factions) {
            if (f.active && (largest == null || f.memberIds.size() > largest.memberIds.size())) largest = f;
        }
        if (largest != null && !largest.beliefs.contains(belief)) largest.beliefs.add(belief);
        for (Person p : sim.people) {
            if (p.alive && p.ageYears > 0) p.mind.fear = Mind.clamp(p.mind.fear - 2);
        }
        if (leader != null) {
            sim.log(now, EventLog.SOCIAL, leader.id, Phrasing.pick(sim, sim.mindDepthsRng,
                    leader.firstName + " led a quiet rite at the fire to calm the fear. It worked, slowly — the camp breathed out together.",
                    "The fear broke today. " + leader.firstName + " gathered everyone at the fire, and they talked it through until it was only a story.",
                    leader.firstName + " said the words that needed saying, and the panic loosened. The camp still says '" + belief + "' — but now it is a saying, not a fear."));
        } else {
            sim.log(now, EventLog.SOCIAL, -1,
                    "The fear broke today. The camp talked it through at the fire until it was only a story — '" + belief + "' — and not a fear any more.");
        }
    }

    // ------------------------------------------------------------ faith healing

    /**
     * Faith healing / placebo: when someone is ill and the camp has
     * a shrine or a person of strong faith, a healing rite is held.
     * Sometimes belief genuinely helps — a real small lift. Sometimes
     * it does not. The sim records both, and never pretends to know
     * which it will be beforehand.
     */
    private void maybeFaithHealing(Sim sim, long now) {
        Person patient = null;
        for (Person p : sim.people) {
            if (p.alive && p.ageYears > 0 && (p.body.overallHealth() < 85
                    || !"healthy".equals(p.worstConditionText()))) { patient = p; break; }
        }
        if (patient == null) return;
        Person healer = null;
        double bestFaith = 60;
        for (Person p : sim.people) {
            if (p.alive && p.ageYears > 0 && p.id != patient.id && awake(p)
                    && p.mind.personality.faith >= bestFaith) { healer = p; bestFaith = p.mind.personality.faith; }
        }
        if (healer == null && !hasShrine(sim)) return;
        if (!sim.mindDepthsRng.chance(FAITH_HEALING_CHANCE)) return;
        performFaithHealing(sim, patient, healer);
    }

    /** Staged entry (also used by the probe): hold a healing rite. Returns true when it helped. */
    public boolean performFaithHealing(Sim sim, Person patient, Person healer) {
        if (patient == null) return false;
        String[] rites = {"a laying-on of hands at the fire", "a prayer over the sickbed",
                "a rite with water from the spring", "a quiet vigil through the night",
                "a song sung low over the patient", "a circle of hands, and silence"};
        String rite = rites[sim.mindDepthsRng.nextInt(rites.length)];
        boolean helped = sim.mindDepthsRng.chance(FAITH_HEALING_HELPED);
        healings.add(new FaithHealing(patient.id, healer == null ? -1 : healer.id,
                sim.elapsedMinutes, helped, rite));
        faithHealings++;
        if (helped) {
            patient.mind.mood = Mind.clamp(patient.mind.mood + 2);
            patient.mind.willToLive = Mind.clamp(patient.mind.willToLive + 1);
            patient.mind.hope = Mind.clamp(patient.mind.hope + 1);
            patient.mind.rememberEvent("The rite helped, a little. I felt steadier after it, "
                    + "whether it was the prayer or the people around me.",
                    Memory.JOY, 35, sim.elapsedMinutes);
        }
        String healerName = healer == null ? "Someone" : healer.firstName;
        if (awake(patient)) {
            sim.log(sim.elapsedMinutes, EventLog.MIND, patient.id, helped
                    ? Phrasing.pick(sim, sim.mindDepthsRng,
                    healerName + " held " + rite + " for " + patient.firstName + ", and " + patient.firstName + " felt steadier after. A small lift, and a real one.",
                    patient.firstName + " was prayed over — " + rite + " — and woke the next morning feeling a little stronger. Nobody claims to know why.",
                    healerName + " held " + rite + " for " + patient.firstName + ", and it helped. Not a cure. Just enough to make the day easier.",
                    patient.firstName + " says the rite did something — " + rite + " — and " + Phrasing.subj(patient) + " believes it. The body agrees, a little.")
                    : Phrasing.pick(sim, sim.mindDepthsRng,
                    healerName + " held " + rite + " for " + patient.firstName + ", and it did not help. " + patient.firstName + " was grateful for the trying, even so.",
                    healerName + " held " + rite + " for " + patient.firstName + ", and nothing changed. The camp does not pretend otherwise — and they will try again if asked.",
                    patient.firstName + " was prayed over — " + rite + " — and felt no different after. It was kindly meant, and it was not enough.",
                    "The rite for " + patient.firstName + " — " + rite + " — brought comfort, but no healing. The camp sat with that honestly."));
        }
        return helped;
    }

    // ------------------------------------------------------------ philosopher, debates, schisms, science

    /** The first philosopher: someone asks why. */
    private void maybePhilosopher(Sim sim, long now) {
        if (philosopher != null) return;
        if (sim.dayNumber() < PHILOSOPHER_MIN_DAY || sim.aliveCount() < PHILOSOPHER_MIN_ALIVE) return;
        if (!sim.mindDepthsRng.chance(PHILOSOPHER_CHANCE)) return;
        Person best = null;
        double bestOpen = -1;
        for (Person p : sim.people) {
            if (p.alive && p.ageYears > 0 && awake(p) && p.mind.openness > bestOpen) {
                best = p; bestOpen = p.mind.openness;
            }
        }
        if (best != null) makePhilosopher(sim, best);
    }

    /** Staged entry (also used by the probe): this person asks why. */
    public Philosopher makePhilosopher(Sim sim, Person p) {
        if (p == null) return philosopher;
        if (philosopher != null) return philosopher;
        String question = Phrasing.pick(sim, sim.mindDepthsRng,
                "why are we here, and not somewhere else?",
                "what makes a life a good one?",
                "do the dead watch us, or are they only remembered?",
                "is the island punishing us, or is it only an island?",
                "what do we owe each other, now that no one else is coming?",
                "why does the sea give, and then take away?",
                "are we still the people we were before the wreck?",
                "what will the children believe, who never knew the world we came from?");
        philosopher = new Philosopher(p.id, sim.elapsedMinutes, question);
        philosophers++;
        p.mind.rememberEvent("I asked the camp " + question + " Nobody had an answer. "
                + "That was the beginning of something.",
                Memory.GENERAL, 60, sim.elapsedMinutes);
        if (awake(p)) {
            sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, p.id, Phrasing.pickLogOrNull(sim, sim.mindDepthsRng,
                    p.firstName + " asked the camp a question no one had asked before: " + question,
                    "Around the fire, " + p.firstName + " asked: " + question + " The camp went quiet, thinking.",
                    p.firstName + " has started asking why — " + question + " — and the camp has started answering, badly and honestly.",
                    "It was " + p.firstName + " who first asked it out loud: " + question));
        }
        return philosopher;
    }

    /** Debates: two people, one question, talked through properly. */
    private void maybeDebate(Sim sim, long now) {
        if (philosopher == null) return;
        if (!sim.mindDepthsRng.chance(DEBATE_CHANCE)) return;
        Person a = randomAwakeAdult(sim);
        Person b = randomAwakeAdultOther(sim, a);
        if (a == null || b == null) return;
        holdDebate(sim, a, b);
    }

    /** Staged entry (also used by the probe): a debate between two people. */
    public Debate holdDebate(Sim sim, Person a, Person b) {
        if (a == null || b == null) return null;
        String question = Phrasing.pick(sim, sim.mindDepthsRng,
                "whether the island has a will of its own, or only weather",
                "whether the old world's rules still bind them here",
                "whether the rites heal, or only comfort",
                "whether they should keep waiting for rescue, or build as if no one is coming",
                "whether the dead are gone, or still somehow with them",
                "what fairness means when there is barely enough to go round",
                "whether a life here can be a good life, or only a long wait",
                "whether the children should be told the whole truth about the wreck");
        Debate d = new Debate(a.id, b.id, sim.elapsedMinutes, question);
        debatesList.add(d);
        debates++;
        a.mind.rememberEvent("I argued with " + b.firstName + " about " + question + ". "
                + "Neither of us won. Both of us thought harder.",
                Memory.GENERAL, 40, sim.elapsedMinutes, b.id);
        // SOCIAL, not DIALOGUE: this is a narrative summary of a debate,
        // not a quoted exchange — ProbeSleepCoherence requires every
        // DIALOGUE entry to carry >= 2 quoted lines, and this text has
        // none. SOCIAL is still a waking category, so the sleep probe
        // still checks the attributed person was awake (both debaters
        // are picked awake by construction, and the tick runs at 09:00).
        sim.log(sim.elapsedMinutes, EventLog.SOCIAL, a.id, Phrasing.pick(sim, sim.mindDepthsRng,
                a.firstName + " and " + b.firstName + " argued about " + question + ", properly and without rancour, until the fire burned low.",
                a.firstName + " said one thing about " + question + ", and " + b.firstName + " said the opposite, and both listened to the end.",
                "A long debate by the fire: " + a.firstName + " against " + b.firstName + ", on " + question + ". Nobody won. Everyone stayed.",
                a.firstName + " and " + b.firstName + " talked the morning through about " + question + ". They disagreed, and liked each other more for it."));
        return d;
    }

    /**
     * A schism: a disagreement hardens, and a faction splits. The
     * leavers take the belief the old faction would not hold, and
     * the two factions carry a tension between them.
     */
    private void maybeSchism(Sim sim, long now) {
        if (debates < 2) return;
        if (lastSchismMinute >= 0 && now - lastSchismMinute < SCHISM_COOLDOWN_DAYS * Sim.DAY_MINUTES) return;
        if (!sim.mindDepthsRng.chance(SCHISM_CHANCE)) return;
        causeSchism(sim);
    }

    /** Staged entry (also used by the probe): split a faction over a belief. */
    public Schism causeSchism(Sim sim) {
        Faction source = null;
        for (Faction f : sim.factions) {
            if (f.active && f.memberIds.size() >= SCHISM_MIN_MEMBERS) { source = f; break; }
        }
        if (source == null) return null;
        Faction.Belief held = null;
        for (String label : source.beliefs) {
            Faction.Belief b = Faction.Belief.fromLabel(label);
            if (b != null) { held = b; break; }
        }
        Faction.Belief split = null;
        if (held != null) {
            for (Faction.Belief b : Faction.Belief.values()) {
                if (Faction.Belief.opposite(held, b)) { split = b; break; }
            }
        }
        if (split == null) split = Faction.Belief.CAUTION;
        List<Integer> leavers = new ArrayList<>();
        List<Integer> members = new ArrayList<>(source.memberIds);
        int take = Math.min(2, members.size() - 3);
        for (int i = members.size() - 1; i >= 0 && leavers.size() < take; i--) {
            leavers.add(members.get(i));
        }
        if (leavers.isEmpty()) return null;
        Faction next = new Faction(sim.nextFactionId++, schismFactionName(split), sim.elapsedMinutes);
        next.memberIds.addAll(leavers);
        next.beliefs.clear();
        next.addBelief(split);
        for (Integer id : leavers) source.memberIds.remove(id);
        source.tensions.put(next.id, "split over '" + split.label + "'");
        next.tensions.put(source.id, "split over '" + split.label + "'");
        sim.factions.add(next);
        Schism s = new Schism(sim.elapsedMinutes, source.id, next.id, split.label);
        s.leavers.addAll(leavers);
        schismsList.add(s);
        schisms++;
        lastSchismMinute = sim.elapsedMinutes;
        Person first = sim.getPerson(leavers.get(0));
        sim.log(sim.elapsedMinutes, EventLog.FACTION, first == null ? -1 : first.id, Phrasing.pick(sim, sim.mindDepthsRng,
                "The camp has split. " + (first == null ? "Some" : first.firstName + " and the ones who agree with " + Phrasing.obj(first))
                        + " hold '" + split.label + "' now, and will not be argued out of it.",
                "A schism: " + source.name + " has lost " + leavers.size() + " to a new faction, over '" + split.label + "'. "
                        + "They still share the fire. They do not share the belief any more.",
                "They could not agree, so they parted — kindly, mostly. '" + split.label + "' is the belief the new faction carries, and the old one does not."));
        return s;
    }

    /**
     * The first real science: someone tests a claim. The rite is
     * the natural first claim — does it actually heal? — so the test
     * counts the rites on record, helped against not, and the camp
     * learns what the count says: sometimes, not always.
     */
    private void maybeScience(Sim sim, long now) {
        if (scienceTests > 0 || healings.size() < 3) return;
        if (!sim.mindDepthsRng.chance(SCIENCE_CHANCE)) return;
        testClaim(sim);
    }

    /** Staged entry (also used by the probe): test the rite, and count. */
    public String testClaim(Sim sim) {
        int helped = 0;
        for (FaithHealing h : healings) if (h.helped) helped++;
        int total = healings.size();
        scienceFindings = "of " + total + " healing rites counted, " + helped + " helped and "
                + (total - helped) + " did not";
        scienceTests++;
        Person tester = randomAwakeAdult(sim);
        if (tester != null) {
            tester.mind.rememberEvent("I counted the rites, one by one. " + scienceFindings
                    + ". That is the first true thing we know about healing.",
                    Memory.GENERAL, 60, sim.elapsedMinutes);
            sim.logIfPresent(sim.elapsedMinutes, EventLog.MIND, tester.id, Phrasing.pickLogOrNull(sim, sim.mindDepthsRng,
                    tester.firstName + " kept count of the healing rites — " + scienceFindings
                            + " — and said so plainly. The camp listened. It was the first time anyone had tested a belief instead of only holding it.",
                    tester.firstName + " counted, and counted honestly: " + scienceFindings
                            + ". The rite helps sometimes. Knowing that is worth more than believing it always does.",
                    tester.firstName + " wrote the count in the sand where everyone could see it: " + scienceFindings
                            + ". Nobody argued with the numbers."));
        } else {
            sim.log(sim.elapsedMinutes, EventLog.MIND, -1,
                    "Someone kept count of the healing rites: " + scienceFindings + ". The rite helps sometimes. Knowing that is worth more than believing it always does.");
        }
        return scienceFindings;
    }

    // ------------------------------------------------------------ helpers

    private static boolean awake(Person p) {
        return p != null && p.alive && p.ageYears > 0 && p.activity != Types.Activity.SLEEP;
    }

    private static boolean awakeAny(Sim sim) {
        for (Person p : sim.people) if (awake(p)) return true;
        return false;
    }

    private Person randomAwakeAdult(Sim sim) {
        List<Person> pool = new ArrayList<>();
        for (Person p : sim.people) if (awake(p)) pool.add(p);
        if (pool.isEmpty()) return null;
        return pool.get(sim.mindDepthsRng.nextInt(pool.size()));
    }

    private Person randomAwakeAdultOther(Sim sim, Person exclude) {
        List<Person> pool = new ArrayList<>();
        for (Person p : sim.people) {
            if (awake(p) && (exclude == null || p.id != exclude.id)) pool.add(p);
        }
        if (pool.isEmpty()) return null;
        return pool.get(sim.mindDepthsRng.nextInt(pool.size()));
    }

    private static String placeName(String place) {
        if (place == null || place.isEmpty()) return "jungle";
        return place.toLowerCase().replace('_', ' ');
    }

    // ------------------------------------------------------------ person page

    /** Lines for a person's page (empty when nothing applies). */
    public String summary(Sim sim, Person p) {
        if (sim == null || p == null) return "";
        StringBuilder sb = new StringBuilder();
        Condition c = anyCondition(p.id);
        if (c != null) {
            switch (c.kind) {
                case PTSD:
                    sb.append("Carries what happened after a death on the island. Startles easily, and is slowly recovering with time and company. ");
                    break;
                case POSTPARTUM:
                    sb.append("Struggling since the baby came — low days, and difficulty bonding. Others are helping with the baby. ");
                    break;
                case SCHIZOPHRENIA:
                    sb.append("Hears voices no one else hears, sometimes. Still the same person — same skills, same place in the camp. ");
                    break;
                case BIPOLAR:
                    sb.append(c.phase == 1 ? "In a high-energy stretch — full of plans, sleeping less. " : "In a low stretch — quiet, moving slowly. ");
                    break;
                default:
                    break;
            }
        }
        for (Condition old : conditions) {
            if (old.personId == p.id && old.recovered && PTSD.equals(old.kind)) {
                sb.append("Came through a hard time after a death, with help. ");
                break;
            }
        }
        if (philosopher != null && philosopher.personId == p.id) {
            sb.append("The first to ask the camp why. ");
        }
        return sb.toString().trim();
    }

    /** Front-page line (empty when nothing yet). */
    public String frontLine(Sim sim) {
        StringBuilder sb = new StringBuilder();
        int active = 0;
        for (Condition c : conditions) if (!c.recovered) active++;
        if (active > 0) sb.append(active).append(active == 1 ? " person is " : " people are ")
                .append("carrying something hard in their mind. ");
        if (activePanic() != null) sb.append("A fear is moving through the camp. ");
        if (philosophers > 0) sb.append("Someone has started asking why. ");
        if (debates > 0) sb.append(debates).append(debates == 1 ? " debate" : " debates").append(" held. ");
        if (schisms > 0) sb.append(schisms).append(schisms == 1 ? " schism." : " schisms. ");
        if (scienceTests > 0) sb.append("The first claim has been tested and counted. ");
        return sb.toString().trim();
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> cs = new ArrayList<>();
        for (Condition c : conditions) cs.add(c.toJson());
        m.put("conditions", cs);
        List<Object> ps = new ArrayList<>();
        for (Panic p : panicsList) ps.add(p.toJson());
        m.put("panicsList", ps);
        List<Object> hs = new ArrayList<>();
        for (FaithHealing h : healings) hs.add(h.toJson());
        m.put("healings", hs);
        m.put("philosopher", philosopher == null ? null : philosopher.toJson());
        List<Object> ds = new ArrayList<>();
        for (Debate d : debatesList) ds.add(d.toJson());
        m.put("debatesList", ds);
        List<Object> ss = new ArrayList<>();
        for (Schism s : schismsList) ss.add(s.toJson());
        m.put("schismsList", ss);
        List<Object> td = new ArrayList<>();
        for (Integer id : traumaSeenDeathIds) td.add(id);
        m.put("traumaSeenDeathIds", td);
        List<Object> pa = new ArrayList<>();
        for (Integer id : postpartumAssessedMothers) pa.add(id);
        m.put("postpartumAssessedMothers", pa);
        m.put("lastDeathMinute", lastDeathMinute);
        m.put("lastSchismMinute", lastSchismMinute);
        m.put("lastNightmareScanMinute", lastNightmareScanMinute);
        m.put("scienceFindings", scienceFindings);
        m.put("ptsdOnsets", ptsdOnsets);
        m.put("postpartumOnsets", postpartumOnsets);
        m.put("schizophreniaOnsets", schizophreniaOnsets);
        m.put("bipolarOnsets", bipolarOnsets);
        m.put("panics", panics);
        m.put("faithHealings", faithHealings);
        m.put("philosophers", philosophers);
        m.put("debates", debates);
        m.put("schisms", schisms);
        m.put("ptsdSymptomDays", ptsdSymptomDays);
        m.put("postpartumSymptomDays", postpartumSymptomDays);
        m.put("schizophreniaSymptomDays", schizophreniaSymptomDays);
        m.put("bipolarHighDays", bipolarHighDays);
        m.put("bipolarLowDays", bipolarLowDays);
        m.put("bipolarPhaseChanges", bipolarPhaseChanges);
        m.put("recoveries", recoveries);
        m.put("careSessions", careSessions);
        m.put("postpartumStepIns", postpartumStepIns);
        m.put("ptsdNightmares", ptsdNightmares);
        m.put("panicAvoidances", panicAvoidances);
        m.put("scienceTests", scienceTests);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        if (m == null) return;
        conditions.clear();
        for (Object o : Json.list(m, "conditions")) {
            if (o instanceof Map) conditions.add(Condition.fromJson((Map<String, Object>) o));
        }
        panicsList.clear();
        for (Object o : Json.list(m, "panicsList")) {
            if (o instanceof Map) panicsList.add(Panic.fromJson((Map<String, Object>) o));
        }
        healings.clear();
        for (Object o : Json.list(m, "healings")) {
            if (o instanceof Map) healings.add(FaithHealing.fromJson((Map<String, Object>) o));
        }
        Object ph = m.get("philosopher");
        philosopher = ph instanceof Map ? Philosopher.fromJson((Map<String, Object>) ph) : null;
        debatesList.clear();
        for (Object o : Json.list(m, "debatesList")) {
            if (o instanceof Map) debatesList.add(Debate.fromJson((Map<String, Object>) o));
        }
        schismsList.clear();
        for (Object o : Json.list(m, "schismsList")) {
            if (o instanceof Map) schismsList.add(Schism.fromJson((Map<String, Object>) o));
        }
        traumaSeenDeathIds.clear();
        for (Object o : Json.list(m, "traumaSeenDeathIds")) {
            if (o instanceof Number) traumaSeenDeathIds.add(((Number) o).intValue());
        }
        postpartumAssessedMothers.clear();
        for (Object o : Json.list(m, "postpartumAssessedMothers")) {
            if (o instanceof Number) postpartumAssessedMothers.add(((Number) o).intValue());
        }
        lastDeathMinute = Json.lng(m, "lastDeathMinute", -1);
        lastSchismMinute = Json.lng(m, "lastSchismMinute", -1);
        lastNightmareScanMinute = Json.lng(m, "lastNightmareScanMinute", -1);
        scienceFindings = Json.str(m, "scienceFindings", "");
        ptsdOnsets = Json.integer(m, "ptsdOnsets", 0);
        postpartumOnsets = Json.integer(m, "postpartumOnsets", 0);
        schizophreniaOnsets = Json.integer(m, "schizophreniaOnsets", 0);
        bipolarOnsets = Json.integer(m, "bipolarOnsets", 0);
        panics = Json.integer(m, "panics", 0);
        faithHealings = Json.integer(m, "faithHealings", 0);
        philosophers = Json.integer(m, "philosophers", 0);
        debates = Json.integer(m, "debates", 0);
        schisms = Json.integer(m, "schisms", 0);
        ptsdSymptomDays = Json.integer(m, "ptsdSymptomDays", 0);
        postpartumSymptomDays = Json.integer(m, "postpartumSymptomDays", 0);
        schizophreniaSymptomDays = Json.integer(m, "schizophreniaSymptomDays", 0);
        bipolarHighDays = Json.integer(m, "bipolarHighDays", 0);
        bipolarLowDays = Json.integer(m, "bipolarLowDays", 0);
        bipolarPhaseChanges = Json.integer(m, "bipolarPhaseChanges", 0);
        recoveries = Json.integer(m, "recoveries", 0);
        careSessions = Json.integer(m, "careSessions", 0);
        postpartumStepIns = Json.integer(m, "postpartumStepIns", 0);
        ptsdNightmares = Json.integer(m, "ptsdNightmares", 0);
        panicAvoidances = Json.integer(m, "panicAvoidances", 0);
        scienceTests = Json.integer(m, "scienceTests", 0);
    }
}

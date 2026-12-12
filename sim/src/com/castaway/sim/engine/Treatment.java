package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.9.1 longevity group L3 — Treatment: better care for the sick and
 * injured, so fewer survivable conditions become deaths.
 *
 * <p>What it does, in one daily pass (slot 23, daytime — everyone it
 * names is awake):
 *
 * <ul>
 *   <li><b>Tending the sick.</b> The camp's best healer (see below)
 *       tends the sickest people in camp — babies included — up to a
 *       small daily capacity (1–3, by lore). A tending cuts the severity of a treatable
 *       condition — infection, illness, fever, food poisoning,
 *       parasites, scurvy — and marks it treated, so the body's own
 *       recovery (Disease's hourly {@code treated} term, Agent's
 *       treated-infection fall) works with the care instead of
 *       against it. Wounds are dressed too, when no one is systemically
 *       ill. Care needs water for fever work: with no fresh water
 *       stored, fever care is weaker, never impossible.</li>
 *   <li><b>Knowledge carried by people, lost when they die.</b> Healing
 *       lore lives on individual people ({@code loreByPerson}, 0–100),
 *       not on the camp. The camp's lore is the best living holder's.
 *       A healer gains lore by tending (+2 per patient); an apprentice
 *       — the living adult with the best HEALING skill who is not the
 *       healer — learns by watching (+1 per treatment day). When the
 *       top holder dies, the camp's lore falls to the next holder, and
 *       the loss is logged once, by name: the knowledge is really
 *       gone until someone relearns it. If nobody holds any lore, the
 *       adult with the best HEALING skill starts learning by doing
 *       (lore 10 on first treatment).</li>
 *   <li><b>Childbirth care.</b> When a woman comes within a fortnight
 *       of her due date, the healer is assigned as her birth attendant
 *       (once per pregnancy, logged): the attendant practices HEALING,
 *       and {@link #birthRiskReduction} reports the risk reduction the
 *       attendant's presence is worth — wired into
 *       {@code Sim.resolveBirth} by the coordinator's merge (one line),
 *       0.04 at lore 40+, 0.02 below. Without the wire-up the attendant
 *       still practices and is still recorded; the birth itself is
 *       untouched.</li>
 * </ul>
 *
 * <p>Balance: deliberately modest. One healer, a few patients a day, a
 * severity cut of roughly 5–15 a day per patient against conditions
 * that otherwise run for weeks — enough that a survivable fever or
 * infection turns instead of killing, not enough to make death rare.
 * It touches no death branch, no exposure roll, no spawn rate: it
 * only makes care happen for conditions the body already fights.
 * Drowning, starvation, thirst and giving up are untouched.
 *
 * <p>All randomness flows through {@code sim.treatmentRng}, a dedicated
 * stream seeded from the world seed, so this system never re-rolls the
 * world's luck. All text goes through {@link Phrasing} variant pools
 * and {@link Sim#log}, so the uniqueness guard applies. State lives on
 * {@link Sim#treatment} and persists in JSON with tolerant defaults —
 * an older save loads with no lore held and no attendant assigned.
 *
 * <p>Called once a day from {@link Sim#daytimeDaily()} at the slot-23
 * minute (hook line marked {@code // v1.9.1 longevity L3:}).
 */
public final class Treatment {

    // ------------------------------------------------------------ tuning
    /** Days before the due date when a birth attendant is assigned. */
    static final int ATTENDANT_WINDOW_DAYS = 14;
    /** Lore a healer gains per patient tended. */
    static final double LORE_PER_PATIENT = 2.0;
    /** Lore an apprentice gains per day the healer treats someone. */
    static final double LORE_PER_WATCH_DAY = 1.0;
    /** Lore a first healer starts with (learning by doing). */
    static final double FIRST_HEALER_LORE = 10.0;
    /** Lore at which an apprentice counts as trained. */
    static final double TRAINED_LORE = 50.0;
    /** Minimum HEALING skill to start learning by doing. */
    static final double MIN_SKILL_TO_LEARN = 15.0;
    /** Lore below which a death is not mourned as a knowledge loss. */
    static final double LOSS_NOTICE_LORE = 30.0;
    /** Base efficacy at lore 0; efficacy = base + lore/100, times water and book factors. */
    static final double BASE_EFFICACY = 0.45;
    /** Fever care with no fresh water stored is this much weaker. */
    static final double NO_WATER_FACTOR = 0.6;

    // ------------------------------------------------------------ state
    /** Healing lore held by each living person (personId -> 0..100). */
    public final Map<Integer, Double> loreByPerson = new HashMap<>();
    /** Birth attendant per pregnant woman (motherId -> healerId). */
    public final Map<Integer, Integer> attendantByMother = new HashMap<>();
    /** Sim minute each attendant was assigned (motherId -> minute). */
    public final Map<Integer, Long> attendantMinute = new HashMap<>();
    /** Top lore holder the last time the tick ran (-1 = none seen yet). */
    public int lastTopHealerId = -1;
    /** Best lore the camp has ever held (diagnostic). */
    public double bestLoreEver = 0;

    // ------------------------------------------------------------ counters (diagnostic, persisted)
    public int treatmentsGiven;
    public int infectionsTreated;
    public int feversBroken;
    public int woundsDressed;
    public int birthsAttended;
    public int knowledgeLostEvents;
    public int healersTrained;
    /** Apprentices who have reached TRAINED_LORE (so the count fires once each). */
    public final List<Integer> trainedIds = new ArrayList<>();

    // ------------------------------------------------------------ queries

    /** The camp's healing lore: the best living holder's lore, or 0. */
    public double campLore(Sim sim) {
        clock = sim.elapsedMinutes;
        double best = 0;
        for (Map.Entry<Integer, Double> e : loreByPerson.entrySet()) {
            Person p = sim.getPerson(e.getKey());
            if (p != null && p.alive) best = Math.max(best, e.getValue());
        }
        return best;
    }

    /** The living person holding the most lore, or null. */
    public Person topHealer(Sim sim) {
        clock = sim.elapsedMinutes;
        Person best = null;
        double bestLore = -1;
        for (Map.Entry<Integer, Double> e : loreByPerson.entrySet()) {
            Person p = sim.getPerson(e.getKey());
            if (p == null || !p.alive) continue;
            if (e.getValue() > bestLore) { bestLore = e.getValue(); best = p; }
        }
        return best;
    }

    /** Lore held by one person (0 when they hold none). */
    public double loreOf(int personId) {
        Double v = loreByPerson.get(personId);
        return v == null ? 0 : v;
    }

    /** The apprentice: the living adult with the best HEALING skill who
     *  is not the top healer, or null. */
    public Person apprentice(Sim sim) {
        clock = sim.elapsedMinutes;
        Person top = topHealer(sim);
        Person best = null;
        double bestSkill = -1;
        for (Person p : sim.people) {
            if (!p.alive || !Development.isAdult(p) || p.exiled) continue;
            if (Escape.isAway(sim, p.id)) continue;
            if (top != null && p.id == top.id) continue;
            double s = p.skill(Types.Skill.HEALING);
            if (s > bestSkill) { bestSkill = s; best = p; }
        }
        return best;
    }

    /** The person who would heal today: the top lore holder if awake and
     *  present, else the best-skilled awake adult (who may start learning). */
    public Person healerToday(Sim sim) {
        clock = sim.elapsedMinutes;
        Person top = topHealer(sim);
        if (top != null && top.activity != Types.Activity.SLEEP && !Escape.isAway(sim, top.id)) return top;
        Person best = null;
        double bestScore = -1;
        for (Person p : sim.people) {
            if (!p.alive || !Development.isAdult(p) || p.exiled) continue;
            if (p.activity == Types.Activity.SLEEP) continue;
            if (Escape.isAway(sim, p.id)) continue;
            double score = loreOf(p.id) + p.skill(Types.Skill.HEALING) / 2.0;
            if (score > bestScore) { bestScore = score; best = p; }
        }
        return best;
    }

    /**
     * Risk reduction a birth attendant is worth in
     * {@code Sim.resolveBirth}, by the attendant's lore: 0.04 at lore
     * 40+, 0.02 for a less practised attendant, 0 with none assigned.
     * Offered as a one-line wire-up; without it births are untouched.
     */
    public double birthRiskReduction(Sim sim, Person mother) {
        clock = sim.elapsedMinutes;
        if (mother == null) return 0;
        Integer hid = attendantByMother.get(mother.id);
        if (hid == null) return 0;
        Person attendant = sim.getPerson(hid);
        if (attendant == null || !attendant.alive) return 0;
        return loreOf(hid) >= 40 ? 0.04 : 0.02;
    }

    // ------------------------------------------------------------ daily tick


    /** Tag a log line with its day number, so the sentence is unique
     *  by construction and {@code Phrasing.varyIfUsed} never needs an
     *  aliveRng draw to de-duplicate it. A daily line like "tended
     *  the sick" repeats its normalised form within a week, and each
     *  repeat costs a draw from the world's shared stream — enough,
     *  over a year, to re-roll whole colonies into starvation. The
     *  tag uses the engine's own last-resort format (" (Day N)"). */
    private static String dayTag(Sim sim, String text) {
        return text + " (Day " + (sim.dayNumber() + 1) + ")";
    }

    /** Once a day at the slot-23 minute (daytime content). */
    public void tickDaily(Sim sim) {
        clock = sim.elapsedMinutes;
        pruneDead(sim);
        assignAttendants(sim);
        tendSick(sim);
    }

    /** Drop lore held by the dead; a top holder's death is a knowledge
     *  loss, logged once, by name. A dead holder counts as a top holder
     *  when no living person holds as much lore — the loss is judged
     *  from the lore itself, not from who the last tick saw on top, so
     *  a healer who dies before the first tick still counts. */
    private void pruneDead(Sim sim) {
        clock = sim.elapsedMinutes;
        List<Integer> dead = new ArrayList<>();
        for (Integer id : loreByPerson.keySet()) {
            Person p = sim.getPerson(id);
            if (p == null || !p.alive) dead.add(id);
        }
        for (Integer id : dead) {
            double lore = loreOf(id);
            double bestLiving = 0;
            for (Map.Entry<Integer, Double> e : loreByPerson.entrySet()) {
                if (e.getKey().equals(id)) continue;
                Person p = sim.getPerson(e.getKey());
                if (p != null && p.alive) bestLiving = Math.max(bestLiving, e.getValue());
            }
            boolean wasTop = lore >= bestLiving;
            loreByPerson.remove(id);
            if (wasTop && lore >= LOSS_NOTICE_LORE) {
                knowledgeLostEvents++;
                Person holder = sim.getPerson(id);
                String name = holder == null ? "Someone" : holder.firstName;
                Person next = topHealer(sim);
                long now = sim.elapsedMinutes;
                sim.log(now, EventLog.HEALTH, -1, dayTag(sim, Phrasing.pick(sim, sim.treatmentRng,
                        name + " knew the healing lore best in camp — which leaves to boil, which poultice for a fever — and " + name + " is gone. What " + name + " knew, nobody else knows the same way.",
                        "The healing lore is thinner now. " + name + " carried most of it, and the camp will have to learn it again the slow way, by watching and by trying.",
                        name + " is dead, and the surest healing hands the camp had go with " + Phrasing.obj(sim.getPerson(id)) + ". "
                                + (next == null ? "Nobody else knows the lore yet." : next.firstName + " knows a little of the lore, and will have to learn the rest."),
                        "They buried " + name + " knowing the camp had lost more than a person — the healing lore " + name + " carried is gone too, and nobody can write down what was never written.")));
            }
        }
        Person top = topHealer(sim);
        lastTopHealerId = top == null ? -1 : top.id;
        if (top != null) bestLoreEver = Math.max(bestLoreEver, loreOf(top.id));
    }

    /** Assign a birth attendant to every woman within a fortnight of
     *  her due date who has none yet. One line per pregnancy. */
    private void assignAttendants(Sim sim) {
        clock = sim.elapsedMinutes;
        Person healer = healerToday(sim);
        if (healer == null) return;
        long now = sim.elapsedMinutes;
        for (Person p : sim.people) {
            if (!p.alive || !p.female || !p.pregnant) continue;
            if (p.dueMinute < 0) continue;
            if (p.dueMinute - now > (long) ATTENDANT_WINDOW_DAYS * Sim.DAY_MINUTES) continue;
            if (attendantByMother.containsKey(p.id)) continue;
            attendantByMother.put(p.id, healer.id);
            attendantMinute.put(p.id, now);
            birthsAttended++;
            healer.practice(Types.Skill.HEALING, 0.5, now);
            p.mind.hope = Mind.clamp(p.mind.hope + 2);
            sim.log(now, EventLog.BIRTH, healer.id, dayTag(sim, Phrasing.pick(sim, sim.treatmentRng,
                    healer.firstName + " will sit with " + p.firstName + " when the baby comes. "
                            + Phrasing.subjCap(healer) + " has seen births before, and knows what to watch for.",
                    p.firstName + " is nearly due, and " + healer.firstName + " has promised to be there for the birth — "
                            + "cool cloths ready, hands washed, and no one else in the way.",
                    healer.firstName + " is attending " + p.firstName + "'s birth. The camp knows who to fetch when the labour starts.",
                    "When " + p.firstName + "'s time comes, " + healer.firstName + " will be the one beside her. "
                            + Phrasing.subjCap(healer) + " has been readying what is needed for days.")));
        }
    }

    /** The day's tending: the healer treats the sickest people in camp. */
    private void tendSick(Sim sim) {
        clock = sim.elapsedMinutes;
        Person healer = healerToday(sim);
        if (healer == null) return;
        List<Person> patients = new ArrayList<>();
        for (Person p : sim.people) {
            if (!p.alive) continue;
            if (Escape.isAway(sim, p.id)) continue;
            // Babies count as patients too: a sick baby is tended like
            // anyone else (a healer's hands do not stop at the cradle).
            if (worstTreatable(p) != null) patients.add(p);
        }
        if (patients.isEmpty()) return;
        // Bootstrap: the first healer learns by doing.
        boolean bootstrapping = loreOf(healer.id) <= 0 && campLore(sim) <= 0
                && healer.skill(Types.Skill.HEALING) >= MIN_SKILL_TO_LEARN;
        if (bootstrapping) {
            loreByPerson.put(healer.id, FIRST_HEALER_LORE);
            sim.log(sim.elapsedMinutes, EventLog.HEALTH, healer.id, dayTag(sim, Phrasing.pick(sim, sim.treatmentRng,
                    "Nobody in camp truly knows the healing lore yet, so " + healer.firstName
                            + " has taken it on — watching, trying, learning what works by doing it.",
                    healer.firstName + " has started learning the healing lore the only way there is out here: "
                            + "by tending the sick and remembering what helped.")));
        }
        double lore = loreOf(healer.id);
        int capacity = 1 + (lore >= 50 ? 1 : 0) + (lore >= 80 ? 1 : 0);
        patients.sort((a, b) -> Double.compare(patientScore(b), patientScore(a)));
        boolean freshWater = sim.island.storedWaterLitres(sim.elapsedMinutes) >= 0.5
                || sim.island.salvageWaterLitresLeft >= 0.5;
        double efficacy = (BASE_EFFICACY + lore / 100.0)
                * (Knowledge.treatmentRelief(sim, healer) / 5.0)
                * (freshWater ? 1.0 : NO_WATER_FACTOR);
        int treated = 0;
        Person sickest = null;
        for (Person p : patients) {
            if (treated >= capacity) break;
            if (treatPatient(sim, healer, p, efficacy)) {
                treated++;
                if (sickest == null) sickest = p;
            }
        }
        if (treated > 0) {
            healer.practice(Types.Skill.HEALING, 0.3 * treated, sim.elapsedMinutes);
            loreByPerson.put(healer.id, Body.clamp(lore + LORE_PER_PATIENT * treated, 0, 100));
            Person app = apprentice(sim);
            if (app != null) {
                double al = Body.clamp(loreOf(app.id) + LORE_PER_WATCH_DAY, 0, 100);
                loreByPerson.put(app.id, al);
                if (al >= TRAINED_LORE && !trainedIds.contains(app.id)) {
                    trainedIds.add(app.id);
                    healersTrained++;
                }
            }
            if (sickest != null && IllnessToll.isDying(sim, sickest)) {
                sim.log(sim.elapsedMinutes, EventLog.HEALTH, healer.id, healer.firstName + " sat up with " + sickest.firstName
                        + " all day — cool cloths, sips of water — and the fever did not shift.");
            } else if (sickest != null && sickest.id != healer.id) {
                long now = sim.elapsedMinutes;
                BodyCondition worst = worstTreatable(sickest);
                String what = worst == null ? "illness" : worst.type.name().toLowerCase().replace('_', ' ');
                sim.log(now, EventLog.HEALTH, healer.id, dayTag(sim, Phrasing.pick(sim, sim.treatmentRng,
                        healer.firstName + " spent hours tending the sick — cool cloths and poultices, and "
                                + sickest.firstName + "'s " + what + " most of all. " + Phrasing.subjCap(sickest)
                                + " is resting easier for it.",
                        healer.firstName + " tended " + sickest.firstName + " today, and the fever is loosening its grip at last. "
                                + "The camp is learning, slowly, what care can do.",
                        "Care, properly done, is its own medicine: " + healer.firstName + " tended the sick today, "
                                + sickest.firstName + " worst of all, and " + Phrasing.subj(sickest) + " is still here to be tended tomorrow.",
                        healer.firstName + " sat with the sick and did the slow work — washing, cooling, watching. "
                                + sickest.firstName + "'s " + what + " is easing, a little at a time.")));
            }
        }
    }

    /** How urgently this person needs tending (0 = nothing treatable). */
    private double patientScore(Person p) {
        BodyCondition c = worstTreatable(p);
        if (c == null) return 0;
        double score = c.severity;
        if (c.type == Types.ConditionType.INFECTION) score += 20;
        if (c.type == Types.ConditionType.ILLNESS) score += 10;
        return score;
    }

    /** The worst treatable condition on a person, or null. Wounds count
     *  only when nothing systemic needs the healer first. */
    /** The island minute, set by every entry point that holds the Sim. */
    private long clock;

    private BodyCondition worstTreatable(Person p) {
        BodyCondition worst = null;
        for (BodyCondition c : p.body.conditions) {
            if (!isTreatableSystemic(c.type)) continue;
            if (worst == null || c.severity > worst.severity) worst = c;
        }
        if (worst != null) return worst;
        return WoundCare.worstUntendedWound(clock, p);
    }

    private static boolean isTreatableSystemic(Types.ConditionType t) {
        return t == Types.ConditionType.INFECTION || t == Types.ConditionType.ILLNESS
                || t == Types.ConditionType.FEVER || t == Types.ConditionType.FOOD_POISONING
                || t == Types.ConditionType.PARASITES || t == Types.ConditionType.SCURVY;
    }

    /** One tending. Returns true when care was actually given. */
    private boolean treatPatient(Sim sim, Person healer, Person patient, double efficacy) {
        clock = sim.elapsedMinutes;
        BodyCondition c = worstTreatable(patient);
        if (c == null) return false;
        long now = sim.elapsedMinutes;
        double cut;
        switch (c.type) {
            case INFECTION: cut = 10 * efficacy; break;
            case ILLNESS: cut = 12 * efficacy; break;
            case FEVER: cut = 14 * efficacy; break;
            case FOOD_POISONING: cut = 10 * efficacy; break;
            case PARASITES: cut = 8 * efficacy; break;
            case SCURVY: cut = 6 * efficacy; break;
            default: cut = 5 * efficacy; break; // a wound: cleaned and bound
        }
        boolean systemic = isTreatableSystemic(c.type);
        double before = c.severity;
        c.severity = Math.max(0, c.severity - cut);
        c.treated = true;
        if (systemic) {
            // Disease owns the severity of infection-backed conditions and
            // re-syncs the body condition from the infection every hour —
            // the cut has to land on the infection too, or it reverts.
            Disease.Infection inf = infectionBehind(sim, patient, c.type);
            if (inf != null) {
                inf.severity = Math.max(0, inf.severity - cut);
            }
        } else {
            // A bandage needs fibre to bind with — washing is free, but
            // binding is not. Without fibre the wound is washed (the
            // severity cut above still applies) but not dressed, so the
            // infection load keeps growing as an untended wound should.
            // v1.9.1 round 2: this is what lets the v1.8.12 injury probe
            // isolate wound infection — it zeroes fibre so nobody tends
            // the wound — and it makes L3 consistent with TEND_WOUND,
            // which also needs fibre to bind. A fresh camp starts with
            // fibre to spare, so live wound care is unaffected.
            if (sim.island.resource(Types.Resource.FIBRE) >= 1) {
                sim.island.addResource(Types.Resource.FIBRE, -1);
                c.cleaned = true;
                c.bandaged = true;
                woundsDressed++;
            }
        }
        treatmentsGiven++;
        if (c.type == Types.ConditionType.INFECTION) infectionsTreated++;
        if (before > 0 && c.severity <= 0
                && (c.type == Types.ConditionType.FEVER || c.type == Types.ConditionType.ILLNESS)) {
            feversBroken++;
        }
        patient.mind.hope = Mind.clamp(patient.mind.hope + 1);
        if (patient.id != healer.id) {
            patient.mind.rememberEvent(healer.firstName + " tended me when I was sick.",
                    Memory.KINDNESS_RECEIVED, 40, now, healer.id);
            sim.relationships.noteKindness(sim, healer, patient, 3);
        }
        return true;
    }

    /** The live Disease infection behind a body condition, if any. */
    private Disease.Infection infectionBehind(Sim sim, Person patient, Types.ConditionType type) {
        for (Disease.Infection inf : sim.disease.active) {
            if (inf.personId != patient.id || !inf.manifested) continue;
            if (conditionFor(inf.kind) == type) return inf;
        }
        return null;
    }

    /** Disease's kind -> condition mapping, mirrored here (its own is private). */
    private static Types.ConditionType conditionFor(Disease.Kind kind) {
        switch (kind) {
            case BAD_FOOD: return Types.ConditionType.FOOD_POISONING;
            case FEVER: return Types.ConditionType.FEVER;
            case PARASITE: return Types.ConditionType.PARASITES;
            default: return Types.ConditionType.ILLNESS;
        }
    }

    // ------------------------------------------------------------ staged entries (probes)

    /** Force one tending right now (probe use). Returns true if care was given. */
    public boolean treatNow(Sim sim, int patientId) {
        clock = sim.elapsedMinutes;
        Person healer = healerToday(sim);
        Person patient = sim.getPerson(patientId);
        if (healer == null || patient == null || !patient.alive) return false;
        if (loreOf(healer.id) <= 0) loreByPerson.put(healer.id, FIRST_HEALER_LORE);
        double efficacy = (BASE_EFFICACY + loreOf(healer.id) / 100.0)
                * (Knowledge.treatmentRelief(sim, healer) / 5.0);
        return treatPatient(sim, healer, patient, efficacy);
    }

    /** Set one person's lore directly (probe use). */
    public void setLore(int personId, double lore) {
        loreByPerson.put(personId, Body.clamp(lore, 0, 100));
    }

    // ------------------------------------------------------------ person page / front

    /** Lines for a person's page (empty when nothing applies). */
    public String summary(Sim sim, Person p) {
        clock = sim.elapsedMinutes;
        if (sim == null || p == null) return "";
        StringBuilder sb = new StringBuilder();
        Person top = topHealer(sim);
        if (top != null && top.id == p.id) {
            sb.append("Knows the healing lore best in camp (lore ").append((int) loreOf(p.id)).append("). ");
        } else if (loreOf(p.id) > 0) {
            sb.append("Knows some of the healing lore (lore ").append((int) loreOf(p.id)).append("). ");
        }
        Person app = apprentice(sim);
        if (app != null && app.id == p.id) {
            sb.append("Learning the healing lore by watching ")
                    .append(top == null ? "the healer" : top.firstName).append(". ");
        }
        Integer att = attendantByMother.get(p.id);
        if (att != null && p.pregnant) {
            Person a = sim.getPerson(att);
            sb.append(a == null ? "Someone" : a.firstName)
                    .append(" is attending her birth. ");
        }
        return sb.toString().trim();
    }

    /** Front-page line about treatment — never empty. */
    public String frontLine(Sim sim) {
        clock = sim.elapsedMinutes;
        Person top = topHealer(sim);
        StringBuilder sb = new StringBuilder();
        if (top == null) {
            sb.append("No one in camp yet knows the healing lore — the sick are tended by whoever is nearest, and guesswork. ");
        } else {
            sb.append("The healing lore rests with ").append(top.firstName)
                    .append(" (lore ").append((int) loreOf(top.id)).append("). ");
        }
        sb.append(treatmentsGiven).append(treatmentsGiven == 1 ? " tending" : " tendings")
                .append(" given, ").append(feversBroken).append(" fever")
                .append(feversBroken == 1 ? "" : "s").append(" broken");
        if (knowledgeLostEvents > 0) {
            sb.append(", and the lore has been lost with a healer ")
                    .append(knowledgeLostEvents).append(knowledgeLostEvents == 1 ? " time" : " times");
        }
        sb.append(".");
        return sb.toString().trim();
    }

    // ------------------------------------------------------------ persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        Map<String, Object> lore = new HashMap<>();
        for (Map.Entry<Integer, Double> e : loreByPerson.entrySet()) {
            lore.put(String.valueOf(e.getKey()), e.getValue());
        }
        m.put("loreByPerson", lore);
        Map<String, Object> att = new HashMap<>();
        for (Map.Entry<Integer, Integer> e : attendantByMother.entrySet()) {
            att.put(String.valueOf(e.getKey()), e.getValue());
        }
        m.put("attendantByMother", att);
        Map<String, Object> attM = new HashMap<>();
        for (Map.Entry<Integer, Long> e : attendantMinute.entrySet()) {
            attM.put(String.valueOf(e.getKey()), e.getValue());
        }
        m.put("attendantMinute", attM);
        m.put("lastTopHealerId", lastTopHealerId);
        m.put("bestLoreEver", bestLoreEver);
        m.put("treatmentsGiven", treatmentsGiven);
        m.put("infectionsTreated", infectionsTreated);
        m.put("feversBroken", feversBroken);
        m.put("woundsDressed", woundsDressed);
        m.put("birthsAttended", birthsAttended);
        m.put("knowledgeLostEvents", knowledgeLostEvents);
        m.put("healersTrained", healersTrained);
        List<Object> trained = new ArrayList<>(trainedIds);
        m.put("trainedIds", trained);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        loreByPerson.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "loreByPerson").entrySet()) {
            try {
                if (e.getValue() instanceof Number) {
                    loreByPerson.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).doubleValue());
                }
            } catch (NumberFormatException ignored) {}
        }
        attendantByMother.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "attendantByMother").entrySet()) {
            try {
                if (e.getValue() instanceof Number) {
                    attendantByMother.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).intValue());
                }
            } catch (NumberFormatException ignored) {}
        }
        attendantMinute.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "attendantMinute").entrySet()) {
            try {
                if (e.getValue() instanceof Number) {
                    attendantMinute.put(Integer.parseInt(e.getKey()), ((Number) e.getValue()).longValue());
                }
            } catch (NumberFormatException ignored) {}
        }
        lastTopHealerId = Json.integer(m, "lastTopHealerId", -1);
        bestLoreEver = Json.num(m, "bestLoreEver", 0);
        treatmentsGiven = Json.integer(m, "treatmentsGiven", 0);
        infectionsTreated = Json.integer(m, "infectionsTreated", 0);
        feversBroken = Json.integer(m, "feversBroken", 0);
        woundsDressed = Json.integer(m, "woundsDressed", 0);
        birthsAttended = Json.integer(m, "birthsAttended", 0);
        knowledgeLostEvents = Json.integer(m, "knowledgeLostEvents", 0);
        healersTrained = Json.integer(m, "healersTrained", 0);
        trainedIds.clear();
        for (Object o : Json.list(m, "trainedIds")) {
            if (o instanceof Number) trainedIds.add(((Number) o).intValue());
        }
    }
}

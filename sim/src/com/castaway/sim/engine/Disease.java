package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Microbes and disease vectors (v1.5: gaps M2, H15).
 *
 * <p>Before v1.5 there was no pathogen model: {@code ILLNESS} was dead
 * code, infections came only from a person's own untreated cut, and ten
 * people sharing a shelter could not pass anything to each other. Now
 * sickness has a cause and a history:
 *
 * <ul>
 *   <li><b>Pathogen types</b> with transmission routes and incubation:
 *       bad water (2–4 days), bad food (6–18 hours), insect bites
 *       (3–7 days), grave ground / corpses (2–5 days), colds (1–3 days)
 *       and fevers (1–2 days). A fever arrives because someone drank
 *       bad water three days ago, and the log says so.</li>
 *   <li><b>Contagion</b> (H15): a manifested, contagious illness can
 *       spread to anyone at the same place — more likely at night,
 *       sharing a shelter, or when hygiene is poor. Food poisoning
 *       does not spread person to person; everything else can.</li>
 *   <li><b>Immunity</b>: surviving an illness leaves resistance to
 *       that kind (later exposures are ~70% less likely to take). A
 *       person does not get the same sickness the same way forever.</li>
 *   <li><b>Corpses</b>: a fresh grave near camp is a disease risk for
 *       about ten days; the risk fades as the ground settles.</li>
 *   <li><b>Insects</b>: bites in the jungle, or at night without
 *       shelter, can carry a fever — the disease role of the island's
 *       insects, at population level.</li>
 * </ul>
 *
 * <p>Exposure is silent (incubation); manifestation is a condition
 * ({@code ILLNESS} / {@code FOOD_POISONING} / {@code FEVER}) with a
 * note naming the source, plus a log line in plain language. Severity
 * is driven here, not by the generic condition decay: the body fights
 * back when healthy, loses ground when weak, and a severe untreated
 * illness can kill (see the {@code ILLNESS} death check in
 * {@code Agent.checkDeath}). All randomness flows through
 * {@code sim.rng}; all state persists in JSON with tolerant defaults.
 */
public final class Disease {

    /** Pathogen kinds. Each has its own route, incubation and symptoms. */
    public enum Kind {
        BAD_WATER, BAD_FOOD, INSECT, CORPSE, COLD, FEVER,
        // v1.6 slowsick: parasites from raw fish and raw meat (appended at the end only).
        PARASITE
    }

    /** One infection, incubating or manifested, on one person. */
    public static final class Infection {
        public Kind kind;
        public int personId;
        public long exposedMinute;
        public long onsetMinute;
        public double severity;
        /** Plain words for where it came from, e.g. "the stream water
         *  after the rain" or "caught from Maya". */
        public String source;
        public boolean manifested;

        public Infection(Kind kind, int personId, long exposedMinute, long onsetMinute,
                         double severity, String source) {
            this.kind = kind;
            this.personId = personId;
            this.exposedMinute = exposedMinute;
            this.onsetMinute = onsetMinute;
            this.severity = severity;
            this.source = source;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("kind", kind.name());
            m.put("personId", personId);
            m.put("exposedMinute", exposedMinute);
            m.put("onsetMinute", onsetMinute);
            m.put("severity", severity);
            m.put("source", source);
            m.put("manifested", manifested);
            return m;
        }

        public static Infection fromJson(Map<String, Object> m) {
            Kind k;
            try {
                k = Kind.valueOf(Json.str(m, "kind", "COLD"));
            } catch (IllegalArgumentException e) {
                k = Kind.COLD;
            }
            Infection inf = new Infection(k, Json.integer(m, "personId", -1),
                    Json.lng(m, "exposedMinute", 0), Json.lng(m, "onsetMinute", 0),
                    Json.num(m, "severity", 20), Json.str(m, "source", "unknown"));
            inf.manifested = Json.bool(m, "manifested", false);
            return inf;
        }
    }

    /** A grave site that is still a disease risk. */
    public static final class Corpse {
        public int personId;
        public Types.Place place;
        public long deathMinute;

        public Corpse(int personId, Types.Place place, long deathMinute) {
            this.personId = personId;
            this.place = place;
            this.deathMinute = deathMinute;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new HashMap<>();
            m.put("personId", personId);
            m.put("place", place.name());
            m.put("deathMinute", deathMinute);
            return m;
        }

        public static Corpse fromJson(Map<String, Object> m) {
            Types.Place p;
            try {
                p = Types.Place.valueOf(Json.str(m, "place", "BEACH"));
            } catch (IllegalArgumentException e) {
                p = Types.Place.BEACH;
            }
            return new Corpse(Json.integer(m, "personId", -1), p, Json.lng(m, "deathMinute", 0));
        }
    }

    public final List<Infection> active = new ArrayList<>();
    /** personId -> kinds recovered from (immunity). */
    public final Map<Integer, Set<String>> immunity = new HashMap<>();
    public final List<Corpse> corpses = new ArrayList<>();
    /** Diagnostic counters, persisted. */
    public int exposures;
    public int infections;
    public int contagions;
    public int recoveries;

    // ------------------------------------------------------------ exposure

    /** Base chance a full-strength exposure takes, before health,
     *  hygiene and immunity modify it. */
    private static double baseChance(Kind kind) {
        // v1.6 integration: quartered from the v1.5 values in two steps
        // (see the halving note above — the first halving moved d365
        // only 0.9 -> 2.3 with ILLNESS still 4-8/seed, so the load had
        // to come down again). The exposure routes are unchanged; each
        // exposure is a quarter as likely to take hold as in v1.5.
        switch (kind) {
            case BAD_WATER: return 0.125;
            case BAD_FOOD: return 0.15;
            case INSECT: return 0.1;
            case CORPSE: return 0.09;
            case COLD: return 0.075;
            case FEVER: return 0.1;
            case PARASITE: return 0.125; // v1.6 slowsick: raw fish / raw meat
            default: return 0.075;
        }
    }

    /** Incubation in sim-minutes, rolled on the world RNG. */
    private static long incubationMinutes(Sim sim, Kind kind) {
        switch (kind) {
            case BAD_WATER: return sim.rng.nextInt(2 * 1440, 4 * 1440);
            case BAD_FOOD: return sim.rng.nextInt(360, 1080);
            case INSECT: return sim.rng.nextInt(3 * 1440, 7 * 1440);
            case CORPSE: return sim.rng.nextInt(2 * 1440, 5 * 1440);
            case COLD: return sim.rng.nextInt(1440, 3 * 1440);
            case FEVER: return sim.rng.nextInt(1440, 2 * 1440);
            case PARASITE: return sim.rng.nextInt(7 * 1440, 21 * 1440); // v1.6 slowsick: a week or three in the gut before it shows
            default: return 1440;
        }
    }

    private boolean hasImmunity(int personId, Kind kind) {
        Set<String> set = immunity.get(personId);
        return set != null && set.contains(kind.name());
    }

    /** Expose a person to a pathogen. Silent while it incubates — the
     *  fever arrives days later, with the source attached. */
    public void expose(Sim sim, Person p, Kind kind, String source, double dose) {
        if (p == null || !p.alive || p.ageYears == 0) return;
        for (Infection i : active) {
            if (i.personId == p.id && i.kind == kind) return; // already carrying it
        }
        double chance = dose * baseChance(kind);
        if (hasImmunity(p.id, kind)) chance *= 0.3;
        if (p.body.overallHealth() < 60) chance *= 1.5;
        if (p.body.hygiene < 30) chance *= 1.3;
        if (p.body.hygiene > 70) chance *= 0.7;
        exposures++;
        if (!sim.rng.chance(Body.clamp(chance, 0, 0.9))) return;
        infect(sim, p, kind, source);
    }

    /** Create the infection directly (no roll). Used by expose() after
     *  the roll, and by probes that need a guaranteed case. */
    public Infection infect(Sim sim, Person p, Kind kind, String source) {
        long now = sim.elapsedMinutes;
        Infection inf = new Infection(kind, p.id, now, now + incubationMinutes(sim, kind),
                25 + sim.rng.range(0, 15), source);
        active.add(inf);
        infections++;
        return inf;
    }

    /** Is this person carrying a manifested infection that presents as
     *  ILLNESS? The condition model ({@code Agent.progressConditions})
     *  decays ILLNESS on its own clock, but an infection-backed ILLNESS
     *  is owned by this class (see {@link #syncCondition}): decaying it
     *  there would fight the hourly sync and, worse, shave it below 100
     *  in the same minute {@code Agent.checkDeath} runs — the ILLNESS
     *  death branch could never fire for infection-backed illness, so
     *  the severely ill lingered for months at severity ~100 instead of
     *  dying (measured v1.6: day-180 survivors carrying 4-5 infections
     *  at severity 100, health pinned 57-60, wiping by year 2-3). */
    public boolean hasIllnessInfection(Person p) {
        for (Infection inf : active) {
            if (inf.personId == p.id && inf.manifested
                    && conditionFor(inf.kind) == Types.ConditionType.ILLNESS) return true;
        }
        return false;
    }
    public boolean hasActive(Person p, Kind kind) {
        for (Infection i : active) {
            if (i.personId == p.id && i.kind == kind) return true;
        }
        return false;
    }

    // ------------------------------------------------------------ hourly

    /** One sim-hour: incubations come due, illnesses progress or heal,
     *  contagion spreads, insects bite, grave ground sickens. */
    public void tickHourly(Sim sim) {
        long now = sim.elapsedMinutes;
        for (Infection inf : new ArrayList<>(active)) {
            Person p = sim.getPerson(inf.personId);
            if (p == null || !p.alive) {
                active.remove(inf);
                continue;
            }
            if (!inf.manifested && now >= inf.onsetMinute) manifest(sim, p, inf);
            if (inf.manifested) {
                // The body fights back when healthy and loses ground when
                // weak; treatment helps a lot; a severe illness runs away.
                double delta;
                if (p.body.overallHealth() > 80) delta = -0.15;
                else if (p.body.overallHealth() < 60) delta = 0.06; // v1.6 integration: was 0.12 (0.20 before v1.5) — at +2.9/day a weak body still lost every infection in ~2-3 weeks with no treatment path, and after the ILLNESS death branch was fixed (see hasIllnessInfection) that spiral alone killed 4-6/seed/year even at quarter-strength onset (d365 3.1). +0.06 (+1.4/day) still loses ground, but gives a weak body weeks — time for rest, food, treatment, or health to climb back above 60 — instead of days.
                else delta = -0.05; // v1.6 integration: was +0.02 — the middle band worsened too, so ANYONE below peak health slowly lost to every infection, and once two infections coincided health could never climb back above 80: a permanent sick equilibrium (measured: day-180 survivors carrying 4-5 infections at severity 100, health pinned 57-60, wiping by year 2-3). A moderately healthy body with food, water and rest fights an infection off slowly; the weak band below 60 still worsens, and the severe term still applies.
                if (inf.severity > 70 && p.body.overallHealth() < 60) delta += 0.07; // v1.6 integration: was unconditional +0.07 (and +0.15 before that) — the severe term outweighed the middle-band heal (-0.05), so ANY infection past severity 70 could never clear without treatment even in a moderately healthy body: the trap that pinned the colony at severity 100. The runaway is a weak-body phenomenon — a body at 60-80 fights even a bad infection off slowly; below 60 it still spirals.
                BodyCondition cond = p.body.getCondition(conditionFor(inf.kind));
                if (cond != null && cond.treated) delta -= 0.20;
                inf.severity = Body.clamp(inf.severity + delta, 0, 100);
                // A bad fever sweats water out of a person.
                if (inf.severity > 50) {
                    p.body.thirst = Body.clamp(p.body.thirst - 0.05, 0, 100);
                }
                syncCondition(p, inf);
                if (inf.severity <= 0) recover(sim, p, inf);
            }
        }
        spreadHourly(sim);
        // v1.5 M1: insects now own the biting — Insects.tickHourly,
        // called from Sim.hourly, sets bite pressure by place and
        // weather and feeds INSECT exposures through this class. The
        // old insectHourly pass below is retired so nobody is bitten twice.
        corpseHourly(sim);
        // A grave stops being a risk after about two weeks.
        corpses.removeIf(c -> now - c.deathMinute > 14 * Sim.DAY_MINUTES);
    }

    private static Types.ConditionType conditionFor(Kind kind) {
        switch (kind) {
            case BAD_FOOD: return Types.ConditionType.FOOD_POISONING;
            case FEVER: return Types.ConditionType.FEVER;
            case PARASITE: return Types.ConditionType.PARASITES; // v1.6 slowsick
            default: return Types.ConditionType.ILLNESS;
        }
    }

    /** Keep the body's condition in step with the infection's severity.
     *  This class owns the severity; the generic per-minute condition
     *  decay in Agent is overwritten here each hour. */
    private void syncCondition(Person p, Infection inf) {
        Types.ConditionType type = conditionFor(inf.kind);
        BodyCondition cond = p.body.getCondition(type);
        if (cond == null) {
            cond = new BodyCondition(type, null, inf.severity, inf.onsetMinute,
                    "sick: " + inf.source);
            p.body.addCondition(cond);
        } else {
            cond.severity = inf.severity;
            cond.note = "sick: " + inf.source;
        }
    }

    /** The incubation ends: the person is visibly ill, and the log says
     *  where it came from. */
    private void manifest(Sim sim, Person p, Infection inf) {
        inf.manifested = true;
        syncCondition(p, inf);
        String text;
        switch (inf.kind) {
            case BAD_WATER:
                text = Maturity.var(sim,
                        p.firstName + " has come down with stomach cramps and a fever. The water, most likely — " + inf.source + ".",
                        p.firstName + " is doubled over with cramps and burning up. It started a few days after drinking " + inf.source + ".",
                        p.firstName + " can barely keep water down. Whatever was in " + inf.source + " has caught up with them.");
                break;
            case BAD_FOOD:
                text = Maturity.var(sim,
                        p.firstName + " is sick after eating food that had turned.",
                        p.firstName + " threw up all night. The food had gone bad and they ate it anyway.",
                        p.firstName + " is pale and shaking after eating food that smelled off.");
                break;
            case INSECT:
                text = Maturity.var(sim,
                        p.firstName + " is burning with fever, covered in insect bites.",
                        p.firstName + " has a fever that came on with the bites. They are hot, aching, and miserable.",
                        p.firstName + " is shivering one minute and sweating the next. The bites, most likely.");
                break;
            case CORPSE:
                text = Maturity.var(sim,
                        p.firstName + " has fallen ill. The grave ground near camp, perhaps — " + inf.source + ".",
                        p.firstName + " is sick, and nobody likes to say why. The ground where they buried the dead is too close to camp.",
                        p.firstName + " has caught something from the burial ground. Fever, cramps, the works.");
                break;
            case COLD:
                text = Maturity.var(sim,
                        p.firstName + " has caught a cold — sneezing, sore throat, miserable.",
                        p.firstName + " is sniffling and coughing. A cold, passed along camp.",
                        p.firstName + " woke up with a sore throat and a head full of cotton wool.");
                break;
            case PARASITE: // v1.6 slowsick: raw fish / raw meat, weeks in the gut
                sim.slowSickness.parasiteCases++;
                text = Maturity.var(sim,
                        p.firstName + " has stomach cramps that will not go away, and is losing weight though " + Phrasing.subj(p) + " eats. Something is living in " + Phrasing.poss(p) + " gut — the raw fish, most likely.",
                        p.firstName + " is wasting away. " + Phrasing.subjCap(p) + " eats and eats and still gets thinner, and " + Phrasing.poss(p) + " gut cramps day and night. Parasites, from food eaten raw.",
                        p.firstName + " has parasites. The cramps never stop, and " + Phrasing.subj(p) + " is hungry all the time no matter how much " + Phrasing.subj(p) + " eats.");
                break;
            case FEVER:
            default:
                text = Maturity.var(sim,
                        p.firstName + " has come down with a fever. " + inf.source + ".",
                        p.firstName + " is burning up. " + inf.source + ".",
                        p.firstName + " has a fever that will not break. " + inf.source + ".");
                break;
        }
        sim.log(sim.elapsedMinutes, EventLog.HEALTH, p.id, text);
        p.mind.remember("The time " + p.firstName + " fell ill (" + inf.source + ").");
    }

    /** The illness runs its course: the person recovers, and keeps some
     *  resistance to that kind afterwards. */
    private void recover(Sim sim, Person p, Infection inf) {
        active.remove(inf);
        p.body.removeCondition(conditionFor(inf.kind));
        if (inf.kind == Kind.INSECT) p.body.removeCondition(Types.ConditionType.FEVER);
        immunity.computeIfAbsent(p.id, k -> new HashSet<>()).add(inf.kind.name());
        recoveries++;
        sim.log(sim.elapsedMinutes, EventLog.HEALTH, p.id,
                p.firstName + " is on the mend at last. The fever broke overnight.");
    }

    // ------------------------------------------------------------ contagion

    /** Person-to-person spread (H15): a manifested, contagious illness
     *  can pass to anyone at the same place — likelier at night in a
     *  shared shelter, likelier still when hygiene is poor. Food
     *  poisoning does not spread this way. */
    private void spreadHourly(Sim sim) {
        for (Infection inf : new ArrayList<>(active)) {
            if (!inf.manifested || inf.severity < 15) continue;
            if (inf.kind == Kind.BAD_FOOD) continue;
            // v1.6 slowsick: parasites do not spread like a cold — they
            // spread through a fouled camp (see SlowSickness).
            if (inf.kind == Kind.PARASITE) continue;
            Person sick = sim.getPerson(inf.personId);
            if (sick == null || !sick.alive) continue;
            Kind spreadKind = inf.kind == Kind.COLD ? Kind.COLD : Kind.FEVER;
            for (Person q : sim.people) {
                if (!q.alive || q.id == sick.id || q.ageYears == 0) continue;
                if (q.location != sick.location) continue;
                double chance = 0.00075; // same place, daytime (v1.6 integration: was 0.0015 — even after the v1.5 halving, contagious FEVER pile-ups were still the leading killer: 24 of 51 deaths at 365d in the v1.6 baseline sweep, with 21 active infections among 6 alive on one seed. Halved again; re-sweep to confirm.)
                if (sim.isNight() && sim.island.hasShelter()) chance = 0.002; // was 0.004
                if (q.body.hygiene < 30) chance *= 1.5;
                if (sim.rng.chance(chance)) {
                    contagions++;
                    expose(sim, q, spreadKind, "caught from " + sick.firstName, 0.8);
                }
            }
        }
    }

    // ------------------------------------------------------------ insects

    /** Insect bites (M2 vector): in the jungle, or at night without
     *  shelter, bites can carry a fever. */
    private void insectHourly(Sim sim) {
        for (Person p : sim.people) {
            if (!p.alive || p.ageYears == 0) continue;
            boolean exposed = p.location == Types.Place.JUNGLE
                    || (sim.isNight() && !sim.island.hasShelter());
            if (!exposed) continue;
            double chance = 0.002;
            if (p.body.hygiene < 30) chance *= 2;
            if (sim.island.wildlife(Types.Wildlife.INSECTS) > 5000) chance *= 1.5;
            if (!sim.rng.chance(chance)) continue;
            BodyPart part = sim.rng.chance(0.5) ? BodyPart.HAND_LEFT : BodyPart.HAND_RIGHT;
            p.body.addCondition(new BodyCondition(Types.ConditionType.BITE, part, 15,
                    sim.elapsedMinutes, "insect bites"));
            sim.log(sim.elapsedMinutes, EventLog.HEALTH, p.id, Maturity.var(sim,
                    p.firstName + " was bitten half a dozen times by insects in the night.",
                    p.firstName + " is covered in itchy bites. The insects found " + Phrasing.obj(p) + ".",
                    p.firstName + " spent the night swatting at insects and woke up bitten all over.",
                    p.firstName + " woke up with new bites all over " + Phrasing.poss(p) + " arms. The insects had a feast.",
                    p.firstName + " has angry red bites from the night. The insects are relentless."));
            expose(sim, p, Kind.INSECT, "insect bites", 0.35);
        }
    }

    // ------------------------------------------------------------ corpses

    /** A death near camp leaves a grave that sickens (M2 corpse route).
     *  Called from {@link Sim#die()}. */
    public void noteDeath(Sim sim, Person p) {
        for (Corpse c : corpses) {
            if (c.personId == p.id) return;
        }
        corpses.add(new Corpse(p.id, p.location, sim.elapsedMinutes));
    }

    /** Grave-ground exposure: fresh graves near camp are the worst, and
     *  a fouled camp makes it worse. */
    private void corpseHourly(Sim sim) {
        long now = sim.elapsedMinutes;
        for (Corpse c : corpses) {
            long age = now - c.deathMinute;
            if (age > 10 * Sim.DAY_MINUTES) continue;
            double freshness = 1.0 - (age / (10.0 * Sim.DAY_MINUTES));
            for (Person p : sim.people) {
                if (!p.alive || p.ageYears == 0) continue;
                if (p.location != c.place) continue;
                double chance = 0.004 * freshness;
                if (sim.sanitation.campContamination > 50) chance *= 2;
                if (sim.rng.chance(chance)) {
                    expose(sim, p, Kind.CORPSE, "the grave ground near camp", 0.4);
                }
            }
        }
    }

    // ------------------------------------------------------------- persistence

    public Map<String, Object> toJson() {
        Map<String, Object> m = new HashMap<>();
        List<Object> acts = new ArrayList<>();
        for (Infection i : active) acts.add(i.toJson());
        m.put("active", acts);
        Map<String, Object> imm = new HashMap<>();
        for (Map.Entry<Integer, Set<String>> e : immunity.entrySet()) {
            List<Object> kinds = new ArrayList<>();
            for (String k : e.getValue()) kinds.add(k);
            imm.put(String.valueOf(e.getKey()), kinds);
        }
        m.put("immunity", imm);
        List<Object> corps = new ArrayList<>();
        for (Corpse c : corpses) corps.add(c.toJson());
        m.put("corpses", corps);
        m.put("exposures", exposures);
        m.put("infections", infections);
        m.put("contagions", contagions);
        m.put("recoveries", recoveries);
        return m;
    }

    public void fromJson(Map<String, Object> m) {
        active.clear();
        for (Object o : Json.list(m, "active")) {
            if (o instanceof Map) active.add(Infection.fromJson((Map<String, Object>) o));
        }
        immunity.clear();
        for (Map.Entry<String, Object> e : Json.obj(m, "immunity").entrySet()) {
            try {
                Set<String> set = new HashSet<>();
                if (e.getValue() instanceof List) {
                    for (Object v : (List<Object>) e.getValue()) {
                        if (v instanceof String) set.add((String) v);
                    }
                }
                immunity.put(Integer.parseInt(e.getKey()), set);
            } catch (Exception ignored) {
                // A bad immunity entry is dropped, not fatal.
            }
        }
        corpses.clear();
        for (Object o : Json.list(m, "corpses")) {
            if (o instanceof Map) corpses.add(Corpse.fromJson((Map<String, Object>) o));
        }
        exposures = Json.integer(m, "exposures", 0);
        infections = Json.integer(m, "infections", 0);
        contagions = Json.integer(m, "contagions", 0);
        recoveries = Json.integer(m, "recoveries", 0);
    }
}
